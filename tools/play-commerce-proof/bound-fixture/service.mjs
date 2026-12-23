// Candidate app-facing test-only proof service. Do not deploy without approval.
// Pairing secret gates all operations. Full test-only fulfillment is explicit; no production rights.
import {createServer} from 'node:http';
import {randomBytes} from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {installation,validPairing,verifyRequest,sourceOf} from './protocol.mjs';
import {createBoundProvider} from './provider.mjs';
import {createTestAuthority,verifyDownload} from './license.mjs';
import {createTestFulfillment} from './fulfillment.mjs';
import {CONTENT} from './artifact.mjs';
import {ENDPOINT,canonicalCommand,audience,flags} from './ledger-wire.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {runtimeAccessToken} from '../cloud-run-fixture/server.mjs';

const meta='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
const answer=(status,extra={})=>({status,...extra,...flags});
const isRecord=o=>o!==null&&typeof o==='object'&&!Array.isArray(o);
const exact=(o,keys)=>isRecord(o)&&Object.keys(o).length===keys.length&&keys.every(k=>Object.hasOwn(o,k));
const ledgerStatuses=new Set(['CHALLENGE_ISSUED','CHALLENGE_REFUSED','CHALLENGE_CONSUMED','CHALLENGE_FINISHED',
  'BOUND_TEST_OBSERVATION_RECORDED','OBSERVATION_REFUSED','PENDING','INDETERMINATE',
  'ARTIFACT_READY','TEST_RECEIPT_COMMITTED','FULFILLMENT_REFUSED','ACK_ATTEMPT_RECORDED','ACK_ATTEMPT_REFUSED',
  'TEST_GRANT_ISSUED','GRANT_REFUSED','TEST_CONTENT_DOWNLOADED','DOWNLOAD_REFUSED']);
export function createLedgerBridge({fetchImpl=globalThis.fetch,now=Date.now}={}){
  return async function command(op,p,nonce,source='',state=''){
    const raw=canonicalCommand({version:1,op,fingerprint:p.fingerprint,nonce,source,state,at:now()});
    const aud=await audience(raw);
    const identity=await fetchImpl(meta+'identity?audience='+encodeURIComponent(aud),{method:'GET',
      headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
    if(identity.status!==200||identity.headers.get('Metadata-Flavor')!=='Google'){try{await identity.body?.cancel();}catch{}throw Error('metadata');}
    const jwt=await textBounded(identity.body,8192);
    if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('identity');
    const res=await fetchImpl(ENDPOINT,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
    if(res.status!==200){try{await res.body?.cancel();}catch{}throw Error('ledger');}
    const v=JSON.parse(await textBounded(res.body,2048));
    if(!ledgerStatuses.has(v?.status)||Object.keys(flags).some(k=>v[k]!==false)||
      !['NONE','PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED'].includes(v.observedState)||
      !Number.isSafeInteger(v.evidenceCount)||v.evidenceCount<0)throw Error('ledger');
    if(v.status==='TEST_RECEIPT_COMMITTED'&&(!['READY','ATTEMPTED','CONFIRMED','REFUSED'].includes(v.outbox)||
      !Number.isSafeInteger(v.attempts)||v.attempts<0||![1,2].includes(v.sequence)))throw Error('receipt');
    if(v.status==='TEST_CONTENT_DOWNLOADED'&&v.content!==CONTENT)throw Error('artifact');
    return v;
  };
}
export function createBoundFixtureServer({pairingHash,pairingExpires,authority=null,ackEnabled=false,now=Date.now,
    fetchImpl=globalThis.fetch,
    ledger=createLedgerBridge({fetchImpl,now}),
    provider=createBoundProvider({fetchImpl,getRuntimeAccessToken:()=>runtimeAccessToken(fetchImpl)})}={}){
  // Fixed, finite operator pairing. Must not deploy as a general customer API.
  if(typeof pairingHash!=='string'||! /^[a-f0-9]{64}$/.test(pairingHash)||
      !Number.isSafeInteger(pairingExpires)||pairingExpires<=now()||pairingExpires>now()+86400000)throw Error('pairing unavailable');
  const fulfill=authority?createTestFulfillment({ledger,provider,authority,ackEnabled,now}):null;
  function json(res,http,v){if(res.destroyed||res.headersSent)return;res.writeHead(http,{
    'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(v));}
  return createServer({headersTimeout:10000,requestTimeout:15000,maxHeaderSize:8192},async(req,res)=>{
    try{
      if(req.url==='/health'&&req.method==='GET'){req.resume();return json(res,200,answer('BOUND_TEST_HEALTH'));}
      if(req.method!=='POST'||!['/challenge','/verify','/download'].includes(req.url)||req.headers.origin||req.headers['content-encoding']||
        req.headers['content-type']!=='application/json'){req.resume();return json(res,400,answer('REJECTED_REQUEST'));}
      const chunks=[];let size=0;for await(const chunk of req){size+=chunk.length;if(size>8192)throw Error('limit');chunks.push(chunk);}
      const v=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));
      if(!validPairing(v?.pairingCode,pairingHash,pairingExpires,now()))return json(res,401,answer('PAIRING_REFUSED'));
      if(req.url==='/download'){
        if(!fulfill||!exact(v,['pairingCode','spki','grant','signature']))return json(res,400,answer('REJECTED_REQUEST'));
        const p=verifyDownload(v);if(!p)return json(res,400,answer('INVALID_INSTALLATION_PROOF'));
        const r=await ledger('DOWNLOAD',p,v.grant);
        return json(res,r.status==='TEST_CONTENT_DOWNLOADED'?200:409,answer(r.status,
          r.status==='TEST_CONTENT_DOWNLOADED'?{content:r.content}:{}));
      }
      if(req.url==='/challenge'){
        if(!exact(v,['pairingCode','spki']))return json(res,400,answer('REJECTED_REQUEST'));
        let p;try{p=installation(v.spki);}catch{return json(res,400,answer('INVALID_INSTALLATION_KEY'));}
        const nonce=randomBytes(32).toString('hex');
        // For full mode confirm the actual fixed private R2 object before
        // reporting checkout readiness. The endpoint never returns its data.
        const checkoutReady=!!fulfill&&ackEnabled&&(await ledger('PROBE',p,nonce)).status==='ARTIFACT_READY';
        const s=await ledger('ISSUE',p,nonce);
        return json(res,s.status==='CHALLENGE_ISSUED'?200:409,
          answer(s.status,s.status==='CHALLENGE_ISSUED'?{nonce,correlation:p.correlation,checkoutReady}:{}));
      }
      if(!exact(v,['pairingCode','spki','operation','nonce','token','signature']))return json(res,400,answer('REJECTED_REQUEST'));
      const p=verifyRequest(v);
      if(!p)return json(res,400,answer('INVALID_INSTALLATION_PROOF'));
      const consumed=await ledger('CONSUME',p,v.nonce);
      if(consumed.status!=='CHALLENGE_CONSUMED')return json(res,409,answer('CHALLENGE_REFUSED'));
      if(fulfill){
        const r=await fulfill(p,v.nonce,v.token);
        return json(res,['BOUND_TEST_RIGHT_READY','TEST_PURCHASE_CANCELLED'].includes(r.status)?200:409,r);
      }
      let receipt;
      try{receipt=await provider.read(v.token,p.correlation);}
      catch{receipt={state:'INDETERMINATE',http:null};}
      if(receipt.http!==200||!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','PENDING','CANCELLED'].includes(receipt.state)){
        await ledger('FINISH',p,v.nonce);
        return json(res,409,answer('PURCHASE_NOT_VERIFIED'));
      }
      const recorded=await ledger('OBSERVE',p,v.nonce,sourceOf(v.token),receipt.state);
      return json(res,recorded.status==='BOUND_TEST_OBSERVATION_RECORDED'?200:409,answer(recorded.status,{
        playHttpStatus:200,observedState:recorded.observedState,evidenceCount:recorded.evidenceCount}));
    }catch{return json(res,503,answer('INDETERMINATE'));}
  });
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  const authority=createTestAuthority(process.env.FIXTURE_AUTHORITY_KEY,process.env.FIXTURE_AUTHORITY_SPKI);
  createBoundFixtureServer({pairingHash:process.env.FIXTURE_PAIRING_HASH,
    pairingExpires:Number(process.env.FIXTURE_PAIRING_EXPIRES),authority,ackEnabled:process.env.FIXTURE_ACK_ENABLED==='true'})
    .listen(Number(process.env.PORT??8080),'0.0.0.0');
}
