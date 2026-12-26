import {randomBytes} from 'node:crypto';
import {textBounded,RUNTIME_EMAIL} from '../runtime-d1-fixture/wire.mjs';
import {workerUrl,ORIGINAL_DB,uuid,canonicalBatch,encodeStatements,audience,projectRows} from './d1-wire.mjs';

const META='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
async function meta(fetchImpl,suffix){
  const res=await fetchImpl(META+suffix,{method:'GET',headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
  if(res.status!==200||res.headers.get('Metadata-Flavor')!=='Google'){try{await res.body?.cancel();}catch{}throw Error('Metadata refused');}
  return textBounded(res.body,8192);
}
export function createNetworkD1Client({targetDb,generation=1,fetchImpl=globalThis.fetch,now=Date.now,onStage=()=>{}}={}){
  const endpoint=workerUrl(generation);
  if(!uuid(targetDb)||(generation===2&&targetDb===ORIGINAL_DB))throw Error('Database identity refused');
  const owned=new WeakSet();
  return Object.freeze({
    prepare(sql){return Object.freeze({bind(...params){
      const entry=Object.freeze({sql,params:Object.freeze(params)});owned.add(entry);return entry;
    }});},
    async batch(statements){
      if(!Array.isArray(statements)||!statements.every(s=>owned.has(s)))throw Error('Untrusted statement');
      const raw=canonicalBatch({version:1,targetDb,nonce:randomBytes(32).toString('hex'),at:now(),statements:encodeStatements(statements)});
      onStage('D1_METADATA_EMAIL');
      if((await meta(fetchImpl,'email')).trim()!==RUNTIME_EMAIL)throw Error('Runtime refused');
      onStage('D1_METADATA_IDENTITY');
      const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await audience(raw,generation)));
      if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Identity refused');
      onStage('D1_WORKER_CALL');
      const response=await fetchImpl(endpoint,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
        headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
      onStage('D1_WORKER_HTTP_'+response.status);
      if(response.status!==200){try{await response.body?.cancel();}catch{}throw Error('D1 batch refused or uncertain');}
      onStage('D1_WORKER_RESPONSE');
      const body=JSON.parse(await textBounded(response.body,16384));
      if(body?.status!=='BATCH_COMMITTED'||Object.keys(body).length!==2)throw Error('D1 reply refused');
      return projectRows(body.rows,statements.length);
    }
  });
}
