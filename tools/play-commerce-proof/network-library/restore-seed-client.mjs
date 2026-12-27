import {randomBytes} from 'node:crypto';
import {textBounded,RUNTIME_EMAIL} from '../runtime-d1-fixture/wire.mjs';
import {ENDPOINT,validTarget,canonicalBatch,encodeStatements,audience,projectRows,INIT_PATTERN,SEED_SQL} from './restore-seed-wire.mjs';
const META='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
async function meta(fetchImpl,suffix){
  const res=await fetchImpl(META+suffix,{method:'GET',headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
  if(res.status!==200||res.headers.get('Metadata-Flavor')!=='Google'){try{await res.body?.cancel();}catch{}throw Error('Metadata refused');}
  return textBounded(res.body,8192);
}
export function createRestoreSeedClients({targetDb,fetchImpl=globalThis.fetch,now=Date.now}={}){
  if(!validTarget(targetDb))throw Error('Restore target refused');
  function adapter(kind){
    const owned=new WeakSet();
    return Object.freeze({
      prepare(sql){return Object.freeze({bind(...params){
        const entry=Object.freeze({sql,params:Object.freeze(params)});owned.add(entry);return entry;
      }});},
      async batch(statements){
        if(!Array.isArray(statements)||!statements.every(s=>owned.has(s)))throw Error('Untrusted migration statement');
        const encoded=encodeStatements(statements);
        const raw=canonicalBatch({version:2,targetDb,kind,nonce:randomBytes(32).toString('hex'),at:now(),statements:encoded});
        if((await meta(fetchImpl,'email')).trim()!==RUNTIME_EMAIL)throw Error('Runtime refused');
        const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await audience(raw)));
        if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Identity refused');
        const res=await fetchImpl(ENDPOINT,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
          headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
        if(res.status!==200){try{await res.body?.cancel();}catch{}throw Error('Migration batch refused or uncertain');}
        const body=JSON.parse(await textBounded(res.body,16384));
        if(body?.status!=='BATCH_COMMITTED'||Object.keys(body).length!==2)throw Error('Migration reply refused');
        return projectRows(body.rows,encoded);
      }
    });
  }
  return Object.freeze({legacyDb:adapter('LEGACY_READ'),targetDb:adapter('TARGET')});
}
export async function initializeRestoreSeedTarget(db){
  const rows=await db.batch(INIT_PATTERN.map(id=>db.prepare(SEED_SQL[id]).bind(...(id==='ledgerModeInsert'?['RESTORED','RESTORED']:[]))));
  const read=rows[INIT_PATTERN.indexOf('ledgerModeRead')];
  if(rows.length!==INIT_PATTERN.length||rows.some(r=>r?.success!==true)||read.results.length!==1||read.results[0].mode!=='RESTORED')throw Error('Restore target mode refused');
}
