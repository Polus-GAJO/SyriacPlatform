// Local schema rehearsal and read-only exact-prefix verification for the separately
// guarded operator migration.
// Never connects to D1, opens the RPC gate, initializes mode/authority pins,
// creates entitlement rows, or invokes a production commerce handler.
import {DatabaseSync} from 'node:sqlite';
import {createHash} from 'node:crypto';
import {isDeepStrictEqual} from 'node:util';
import {production as p,identityCreate,identityRead,identityMatches} from './deployment-identity.mjs';
import {mutations,inventory,gateRead,nonceRead,gateRow,verifyClosedSchema} from './prepare-closed-ledger.mjs';
import {statements} from './rpc-vocabulary.mjs';
import {vocabulary} from './generate-rpc-vocabulary.mjs';

const check=(v,m)=>{if(!v)throw Error(m);};
// Explicit order and exact vocabulary, including the held checkout tables.
// Deliberately omit the ledger-mode and authority INSERTs, nonces, and all
// business statements. A later reviewed schema transition may use this plan
// only against the exact already-closed first-production baseline.
const ids=Object.freeze([
  'productionSourcesSchema','sourcesIndex','decisionsSchema','productionLedgerModeSchema',
  'restoreOriginSchema','entitledBindingSchema','entitledBindingIndex',
  'authority_schema','purchaseChallengeSchema','purchaseChallengeIndex',
  'downloadChallengeSchema','downloadChallengeIndex','free_schema','free_index',
  'restoreBindingSchema','restoreChallengeSchema','restoreChallengeIndex',
  'installation_challengeSchema','installation_challengeIndex',
  'installation_admissionSchema','installation_admissionIndex','checkout_schema','checkout_index'
]);
function reviewedDdl(){
  check(isDeepStrictEqual(statements,vocabulary),'RPC vocabulary differs from authority modules.');
  const schemaIds=Object.keys(statements).filter(id=>/(Schema|Index|_schema|_index)$/.test(id));
  check(ids.length===schemaIds.length&&new Set(ids).size===ids.length&&ids.every(id=>schemaIds.includes(id)),
    'Held commerce schema vocabulary changed; review required.');
  return Object.freeze(ids.map(id=>{
    const sql=statements[id];
    check(/^CREATE (?:TABLE|INDEX) IF NOT EXISTS occasion_commerce_[a-z0-9_]+\b/.test(sql)&&!sql.includes(';'),
      'Non-schema statement refused.');
    return Object.freeze({id,sql});
  }));
}
const normal=rows=>rows.map(r=>({name:r.name,type:r.type,tbl_name:r.tbl_name,sql:r.sql?.replace(/\s+/g,' ').trim()}));
const read=db=>normal(db.prepare(inventory).all());
function freshBaseline(){
  const db=new DatabaseSync(':memory:');
  try{
    db.exec('PRAGMA foreign_keys=ON');
    db.exec(identityCreate);
    for(const sql of mutations)db.exec(sql);
    return db;
  }catch(e){db.close();throw e;}
}
function plan(){
  const ddl=reviewedDdl(),db=freshBaseline();
  try{
    const before=read(db);
    const prefixes=[before];
    db.exec('BEGIN IMMEDIATE');
    try{
      for(const {sql} of ddl){
        db.exec(sql);
        const prior=prefixes.at(-1),next=read(db);
        check(next.length===prior.length+1&&prior.every(r=>next.some(n=>isDeepStrictEqual(r,n))),
          'Unexpected schema prefix delta.');
        prefixes.push(next);
      }
      db.exec('COMMIT');
    }catch(e){db.exec('ROLLBACK');throw e;}
    const after=prefixes.at(-1);
    const added=after.filter(r=>!before.some(b=>b.name===r.name));
    check(added.length===ddl.length&&before.every(b=>after.some(a=>isDeepStrictEqual(a,b)))&&added.every(r=>
      ['table','index'].includes(r.type)&&/^occasion_commerce_[a-z0-9_]+$/.test(r.name)),'Unexpected schema delta.');
    const tables=added.filter(r=>r.type==='table').map(r=>r.name);
    const indexes=added.filter(r=>r.type==='index').map(r=>r.name);
    for(const name of tables)check(db.prepare('SELECT count(*) AS n FROM '+name).get().n===0,'Unexpected local commerce row.');
    check(db.prepare(gateRead).get().enabled===0&&db.prepare(nonceRead).get().n===0,'Local gate changed.');
    const sha256=createHash('sha256').update(JSON.stringify(after)).digest('hex');
    return {ddl,after,tables,indexes,sha256,prefixes};
  }finally{db.close();}
}
// Only returns reviewed DDL. The separately guarded operator migration
// owns remote execution, intent recording and strict prefix recovery.
export function heldCommerceDdl(){return reviewedDdl();}
const prefixTables=(prefix,baseline)=>prefix.filter(r=>r.type==='table'&&!baseline.some(b=>b.name===r.name)).map(r=>r.name);
function countQuery(name){
  check(/^occasion_commerce_[a-z0-9_]+$/.test(name),'Unexpected commerce count table.');
  return 'SELECT count(*) AS n FROM '+name;
}
// Fixed SELECT allowlist: caller/provider data cannot become SQL. Use one
// SELECT per reviewed table, not a compound UNION ALL across the prefix.
export function heldCommercePrefixQueries(){
  const {tables}=plan();
  return Object.freeze([inventory,identityRead,gateRead,nonceRead,...tables.map(countQuery)]);
}
// Describe only locally known schema identities; never log provider SQL
// or arbitrary object names. This does not establish a valid closed state.
export function heldCommerceInventoryEvidence(rows,pending=null){
  const {prefixes}=plan(),snapshot=normal(rows);
  const prefix=prefixes.findIndex(x=>isDeepStrictEqual(x,snapshot));
  check(pending===null||(Number.isInteger(pending)&&pending>=0&&pending<prefixes.length-1),'Unexpected pending schema index.');
  let pendingObject=null;
  if(pending!==null){
    const expected=prefixes[pending+1].find(r=>!prefixes[pending].some(a=>a.name===r.name));
    const actual=snapshot.filter(r=>r.name===expected.name);
    pendingObject=Object.freeze({name:expected.name,present:actual.length>0,
      definitionMatches:actual.length===1&&isDeepStrictEqual(actual[0],expected)});
  }
  return Object.freeze({prefix:prefix<0?null:prefix,pendingObject});
}
export async function inspectHeldCommercePrefix(query,{log=()=>{}}={}){
  const {prefixes,sha256}=plan();
  // Labels come only from locally reviewed definitions, never a provider
  // error body, dynamic inventory name, or returned SQL.
  async function read(sql,label){
    try{return await query(sql);}
    catch(e){log('HELD SCHEMA SELECT FAILED: '+label);throw e;}
  }
  async function controls(){
    const [identity,gate,nonces]=await Promise.all([
      read(identityRead,'IDENTITY'),read(gateRead,'GATE'),read(nonceRead,'NONCES')]);
    check(identityMatches(identity)&&gate.length===1&&isDeepStrictEqual({...gate[0]},gateRow)&&
      nonces.length===1&&nonces[0].n===0,'Production identity, closed gate or nonce state differs.');
  }
  await controls();
  const snapshot=normal(await read(inventory,'INVENTORY')),prefix=prefixes.findIndex(x=>isDeepStrictEqual(x,snapshot));
  check(prefix>=0,'Unexpected commerce schema prefix; preserve it.');
  const tables=prefixTables(prefixes[prefix],prefixes[0]);
  // Bound remote concurrency to the same maximum as the control checks.
  // Every count must be exactly one row with the numeric value zero.
  for(let i=0;i<tables.length;i+=3){
    await Promise.all(tables.slice(i,i+3).map(async name=>{
      const rows=await read(countQuery(name),'COUNT '+name);
      if(!Array.isArray(rows)||rows.length!==1||!isDeepStrictEqual({...rows[0]},{n:0})){
        log('HELD SCHEMA COUNT REFUSED: '+name);
        throw Error('Nonempty or unexpected commerce table.');
      }
    }));
  }
  await controls();
  check(isDeepStrictEqual(normal(await read(inventory,'FINAL INVENTORY')),snapshot),'Commerce schema changed during verification.');
  return Object.freeze({prefix,total:prefixes.length-1,schemaSha256:sha256,tableCount:tables.length,
    indexCount:prefix-tables.length,gateEnabled:false,nonceCount:0,commerceRows:0});
}
export async function verifyHeldCommerceSchema(query){
  const {after,tables,indexes,sha256}=plan();
  check(identityMatches(await query(identityRead)),'Production sentinel differs.');
  check(isDeepStrictEqual(normal(await query(inventory)),after),'Held commerce schema differs.');
  const gate=await query(gateRead),nonces=await query(nonceRead);
  check(gate.length===1&&isDeepStrictEqual({...gate[0]},gateRow)&&nonces.length===1&&nonces[0].n===0,
    'Held gate or replay state differs.');
  for(const name of tables){
    const rows=await query('SELECT count(*) AS n FROM '+name);
    check(rows.length===1&&rows[0].n===0,'Nonempty held commerce table.');
  }
  // Repeat the schema and control checks after the count checks. A future
  // live operator must also maintain an isolated, closed migration window;
  // multiple read statements alone are not a transactional remote snapshot.
  const endGate=await query(gateRead),endNonce=await query(nonceRead);
  check(identityMatches(await query(identityRead))&&isDeepStrictEqual(normal(await query(inventory)),after)&&
    endGate.length===1&&isDeepStrictEqual({...endGate[0]},gateRow)&&endNonce.length===1&&endNonce[0].n===0,
    'Held schema or gate changed during verification.');
  return Object.freeze({databaseId:p.databaseId,ddlCount:tables.length+indexes.length,tableCount:tables.length,
    indexCount:indexes.length,schemaSha256:sha256,gateEnabled:false,nonceCount:0,commerceRows:0});
}
export async function rehearseHeldCommerceSchema(){
  const db=freshBaseline();
  try{
    const query=async sql=>db.prepare(sql).all();
    await verifyClosedSchema(query);
    db.exec('BEGIN IMMEDIATE');
    try{
      for(const {sql} of reviewedDdl())db.exec(sql);
      const summary=await verifyHeldCommerceSchema(query);
      db.exec('COMMIT');
      return summary;
    }catch(e){db.exec('ROLLBACK');throw e;}
  }finally{db.close();}
}
