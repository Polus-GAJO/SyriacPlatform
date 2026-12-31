// A tiny, separate SQLite snapshot, committed to a single generation-guarded
// object before returning a mutating batch. No production D1, no R2 writes.
// Storage API reference: https://cloud.google.com/storage/docs/request-preconditions
import {DatabaseSync} from 'node:sqlite';
import {mkdtemp,readFile,rm,writeFile} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {INTERNAL_TEST_SQL as SQL} from './internal-test-purchase-authority.mjs';

export const TEST_LEDGER_BUCKET='syriacplatform-maddono-paid-test-879756913301';
export const TEST_LEDGER_OBJECT='ledger-v1.sqlite';
const MAX=1024*1024, PRODUCTION='18dd4f4c-20a6-414a-ac5e-e46c6085c18d';
const marker='maddono_internal_test_bootstrap_v1';
const schema=Object.entries(SQL).filter(([k])=>k.endsWith('Schema')).map(([,s])=>s);
const allowed=new Set(Object.values(SQL));
const readOnly=new Set([SQL.pinRead,SQL.sourceRead,SQL.decisionRead,SQL.checkoutClear]);
const markerSchema='CREATE TABLE '+marker+'(singleton INTEGER PRIMARY KEY CHECK(singleton=1), database_id TEXT NOT NULL, run_pin TEXT NOT NULL) STRICT';
const exactSchemas=new Map([[marker,markerSchema],...schema.map(s=>[s.match(/CREATE TABLE IF NOT EXISTS (\w+)/)[1],
  s.replace('CREATE TABLE IF NOT EXISTS ','CREATE TABLE ')])]);
const declaredTables=[...exactSchemas.keys()].sort();
const check=v=>{if(!v)throw Error('Isolated test ledger refused');};
const uuid=v=>typeof v==='string'&&/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(v)&&v!==PRODUCTION;
const hash=v=>typeof v==='string'&&/^[0-9a-f]{64}$/.test(v);
const generation=v=>typeof v==='string'&&/^[1-9][0-9]{0,29}$/.test(v);
const plain=bytes=>Buffer.isBuffer(bytes)&&bytes.length>=4096&&bytes.length<=MAX&&
  bytes.subarray(0,16).toString('latin1')==='SQLite format 3\0';
async function local(bytes,fn){
  const dir=await mkdtemp(join(tmpdir(),'maddono-test-ledger-'));
  const path=join(dir,'ledger.sqlite');
  let db;
  try{
    if(bytes!==null)await writeFile(path,bytes,{flag:'wx',mode:0o600});
    db=new DatabaseSync(path,{enableForeignKeyConstraints:true,allowExtension:false});
    db.exec('PRAGMA trusted_schema=OFF; PRAGMA journal_mode=DELETE; PRAGMA synchronous=FULL;');
    const value=await fn(db);
    db.close();db=null;
    return {value,bytes:await readFile(path)};
  }finally{try{db?.close();}finally{await rm(dir,{recursive:true,force:true});}}
}
// Called solely in an operator-side bootstrap. It does not access a cloud API.
// The marker binds the object to this exact test run even before the authority
// initializes its independent configuration pin.
export async function createInternalTestLedgerSeed(databaseId,runPin){
  check(uuid(databaseId)&&hash(runPin));
  const {bytes}=await local(null,db=>{
    db.exec(markerSchema);
    db.prepare('INSERT INTO '+marker+' VALUES(1,?,?)').run(databaseId,runPin);
    for(const s of schema)db.exec(s);
  });
  check(plain(bytes));return bytes;
}
function inspect(db,databaseId,runPin){
  const rows=db.prepare("SELECT name,type,sql FROM sqlite_schema WHERE name NOT LIKE 'sqlite_%' ORDER BY name").all();
  check(rows.length===declaredTables.length&&rows.every((r,i)=>r.name===declaredTables[i]&&r.type==='table'&&
    r.sql===exactSchemas.get(r.name)));
  const bootstrap=db.prepare('SELECT * FROM '+marker).all();
  check(bootstrap.length===1&&bootstrap[0].singleton===1&&bootstrap[0].database_id===databaseId&&bootstrap[0].run_pin===runPin);
  check(db.prepare('PRAGMA quick_check').get()?.quick_check==='ok');
}
// The object backend only supports read + conditionally replace, never
// automatic creation, deletion, listing, or a fallback to memory. All batch
// descriptors must have been produced by this exact adapter.
export function createInternalTestSnapshotDb({databaseId,runPin,read,replace}={}){
  check(uuid(databaseId)&&hash(runPin)&&typeof read==='function'&&typeof replace==='function');
  const ops=new WeakMap();
  let tail=Promise.resolve();
  async function run(stmts){
    check(Array.isArray(stmts)&&stmts.length>=1&&stmts.length<=8&&stmts.every(s=>ops.has(s)));
    const commands=stmts.map(s=>ops.get(s)),snapshot=await read();
    check(generation(snapshot?.generation)&&plain(snapshot.bytes));
    const {value,bytes}=await local(snapshot.bytes,db=>{
      inspect(db,databaseId,runPin);
      db.exec('BEGIN IMMEDIATE');
      try{
        const results=commands.map(({sql,args})=>{
          const st=db.prepare(sql);
          return st.columns().length?{success:true,results:st.all(...args),meta:{changes:0}}:
            {success:true,results:[],meta:{changes:Number(st.run(...args).changes)}};
        });
        db.exec('COMMIT');
        return results;
      }catch(e){try{db.exec('ROLLBACK');}catch{}throw e;}
    });
    check(plain(bytes));
    if(commands.some(c=>!readOnly.has(c.sql))){
      const next=await replace(snapshot.generation,bytes);
      check(generation(next)&&next!==snapshot.generation);
    }
    return value;
  }
  return Object.freeze({databaseId,
    prepare(sql){
      check(allowed.has(sql));
      return Object.freeze({bind(...args){
        check(args.length===(sql.match(/\?/g)??[]).length&&args.length<=8&&args.every(v=>typeof v==='string'&&v.length<=2048||Number.isSafeInteger(v)));
        const op=Object.freeze({});ops.set(op,{sql,args});return op;
      }});
    },
    batch(stmts){
      // Serialize local requests too. A second instance still cannot overwrite
      // a concurrent committed generation. Ambiguous commits are NOT retried.
      const p=tail.then(()=>run(stmts));tail=p.catch(()=>{});return p;
    }
  });
}
async function responseBytes(r,max){
  check(r.status===200&&r.body);
  const reader=r.body.getReader(),parts=[];let n=0;
  try{
    while(true){const {done,value}=await reader.read();if(done)break;n+=value.length;check(n<=max);parts.push(value);}
    return Buffer.concat(parts,n);
  }finally{try{await reader.cancel();}catch{}}
}
function objectMeta(v){
  check(v?.bucket===TEST_LEDGER_BUCKET&&v.name===TEST_LEDGER_OBJECT&&generation(v.generation)&&
    typeof v.size==='string'&&/^[1-9][0-9]{0,6}$/.test(v.size)&&Number(v.size)>=4096&&Number(v.size)<=MAX);
  return v;
}
// The JSON API object identity is hardcoded: no caller-supplied bucket/URL.
// Generation preconditions protect against races even across restarts.
// A trusted deployment must separately pin the dedicated bucket and IAM.
export function createInternalTestGcsBackend({getAccessToken,fetchImpl=globalThis.fetch}={}){
  check(typeof getAccessToken==='function'&&typeof fetchImpl==='function');
  const path='/storage/v1/b/'+TEST_LEDGER_BUCKET+'/o/'+TEST_LEDGER_OBJECT;
  const endpoint='https://storage.googleapis.com';
  async function call(url,method='GET',body){
    const token=await getAccessToken();
    check(typeof token==='string'&&/^[!-~]{20,4096}$/.test(token));
    const r=await fetchImpl(url,{method,redirect:'error',signal:AbortSignal.timeout(10000),
      headers:{Authorization:'Bearer '+token,...(body?{'Content-Type':'application/octet-stream'}:{})},...(body?{body}:{})});
    if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Isolated test storage refused');}
    return r;
  }
  return Object.freeze({
    async read(){
      const meta=objectMeta(JSON.parse(await responseBytes(await call(endpoint+path),8192)));
      const bytes=await responseBytes(await call(endpoint+path+'?alt=media&ifGenerationMatch='+meta.generation),MAX);
      check(bytes.length===Number(meta.size)&&plain(bytes));
      return {generation:meta.generation,bytes};
    },
    async replace(previous,bytes){
      check(generation(previous)&&plain(bytes));
      const url=endpoint+'/upload/storage/v1/b/'+TEST_LEDGER_BUCKET+'/o?uploadType=media&name='+TEST_LEDGER_OBJECT+'&ifGenerationMatch='+previous;
      const meta=objectMeta(JSON.parse(await responseBytes(await call(url,'POST',bytes),8192)));
      check(Number(meta.size)===bytes.length&&meta.generation!==previous);
      return meta.generation;
    }
  });
}
