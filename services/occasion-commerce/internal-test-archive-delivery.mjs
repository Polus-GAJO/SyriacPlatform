// Exact first paid archive, temporarily usable only by the separate
// internal-test authority. Real publisher metadata remains PRODUCTION
// metadata, but this delivery policy is not a production entitlement or
// publication-policy brand. The operator keeps the parent R2 secret;
// the runtime receives a finite pool of exact, short-lived GET signatures.
import {createHash} from 'node:crypto';
import {exact} from './scope.mjs';
import {canonicalTarget,targetParts,createExactR2Signer} from './paid-download.mjs';
import {isVerifiedProductionCatalogReview} from './production-catalog-review.mjs';
import {verifyExactArchiveReadback} from './production-archive-publication.mjs';

export const INTERNAL_TEST_ARCHIVE=Object.freeze({
  accountId:'fd9f2e4fe4c195f9cd5d08340037b5e0',bucket:'syriacplatform-occasions-production',
  catalogPayloadSha:'88a1a0ab46f2a6d9c66ba71eb064db76f6f933b05cefc4e79d9d53f049836b8b',
  archiveSha:'193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b',bytes:76775490
});
const A=INTERNAL_TEST_ARCHIVE,archiveKey='occasion-379-'+A.archiveSha+'.zip',kind='INTERNAL_TEST_379_GET_CAPABILITIES_V1';
const sha=v=>createHash('sha256').update(v).digest('hex');
const assert=v=>{if(!v)throw Error('Internal test archive refused');};
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[a-f0-9]+$/.test(v);
const safeMs=t=>Number.isSafeInteger(t)&&t>0&&t<=253402300799000;
const safeSeconds=t=>Number.isSafeInteger(t)&&t>0&&t<253402300679;
const sameTarget=(a,b)=>targetParts(a).every((v,i)=>v===targetParts(b)[i]);
const policies=new WeakSet();
export const isInternalTestArchiveDelivery=v=>policies.has(v);

export function exactInternalTestArchive(review){
  assert(isVerifiedProductionCatalogReview(review)&&review.catalog.catalogSequence===1&&
    sha(JSON.stringify(review.catalog))===A.catalogPayloadSha);
  const e=review.catalog.entries.find(x=>x.revision.occasionId===379);
  assert(e?.revision.packageId==='org.syriacplatform.occasion379'&&e.entitlementId==='occasion-379'&&
    e.androidProductId==='occasion_379'&&e.accessType==='PAID'&&e.availability==='AVAILABLE'&&e.releaseNumber===1&&
    e.artifact.format==='ZIP'&&e.artifact.archiveSha256==='sha256:'+A.archiveSha&&e.artifact.downloadSizeBytes===A.bytes);
  const target=canonicalTarget({channel:'PRODUCTION',catalogSequence:'1',
    revision:{packageId:e.revision.packageId,occasionId:'379',contentVersion:e.revision.contentVersion},
    entitlementId:e.entitlementId,releaseNumber:'1',archiveSha256:e.artifact.archiveSha256},'PRODUCTION');
  return Object.freeze({target,artifact:e.artifact});
}
function prefix(accessKeyId,seconds){
  const stamp=new Date(seconds*1000).toISOString().replace(/[-:]|\.\d{3}/g,''),day=stamp.slice(0,8);
  return 'https://'+A.accountId+'.r2.cloudflarestorage.com/'+A.bucket+'/'+archiveKey+
    '?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential='+encodeURIComponent(accessKeyId+'/'+day+'/auto/s3/aws4_request')+
    '&X-Amz-Date='+stamp+'&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=';
}
// Operator-side only. No network I/O, publication or runtime secret write.
// The packed pool does not contain the original secret access key.
export function buildInternalTestArchiveCapabilities({approved,review,r2,expiresAtMs,nowMs=Date.now()}={}){
  assert(approved===true&&r2?.accountId===A.accountId&&r2.bucket===A.bucket&&hex(r2.accessKeyId,32)&&
    hex(r2.secretAccessKey,64)&&safeMs(nowMs)&&safeMs(expiresAtMs)&&expiresAtMs-nowMs>=300000&&expiresAtMs-nowMs<=86400000);
  const {target}=exactInternalTestArchive(review),start=Math.floor(nowMs/60000)*60,
    last=Math.floor((expiresAtMs-120000)/60000)*60,count=(last-start)/60+1;
  assert(safeSeconds(start)&&count>=1&&count<=1440);
  const signer=createExactR2Signer(r2),signatures=[];
  for(let t=start;t<=last;t+=60){
    const url=signer(target,t),p=prefix(r2.accessKeyId,t);
    assert(url.startsWith(p)&&hex(url.slice(p.length),64));
    signatures.push(Buffer.from(url.slice(p.length),'hex'));
  }
  const raw=JSON.stringify({kind,accountId:A.accountId,bucket:A.bucket,target,accessKeyId:r2.accessKeyId,
    start,count,expiresAtMs,signatures:Buffer.concat(signatures).toString('base64')});
  assert(Buffer.byteLength(raw)<=65536);
  return raw;
}
function parsePool(raw,target,expiresAtMs){
  assert(typeof raw==='string'&&Buffer.byteLength(raw)<=65536);
  const v=JSON.parse(raw);
  assert(Buffer.from(JSON.stringify(v)).equals(Buffer.from(raw))&&
    exact(v,['kind','accountId','bucket','target','accessKeyId','start','count','expiresAtMs','signatures'])&&v.kind===kind&&
    v.accountId===A.accountId&&v.bucket===A.bucket&&sameTarget(canonicalTarget(v.target,'PRODUCTION'),target)&&
    hex(v.accessKeyId,32)&&safeSeconds(v.start)&&v.start%60===0&&Number.isSafeInteger(v.count)&&v.count>0&&v.count<=1440&&
    safeMs(v.expiresAtMs)&&v.expiresAtMs===expiresAtMs&&(v.start+(v.count-1)*60+120)*1000<=expiresAtMs&&
    expiresAtMs-v.start*1000<=86460000&&typeof v.signatures==='string');
  const packed=Buffer.from(v.signatures,'base64');
  assert(packed.length===v.count*32&&packed.toString('base64')===v.signatures);
  return t=>{
    assert(safeMs(t)&&t<expiresAtMs);
    const seconds=Math.floor(t/1000),index=Math.min(Math.floor((seconds-v.start)/60),v.count-1),at=v.start+index*60,
      endsAtMs=(at+120)*1000;
    assert(index>=0&&at<=seconds&&endsAtMs-t>=30000&&endsAtMs<=expiresAtMs);
    return Object.freeze({url:prefix(v.accessKeyId,at)+packed.subarray(index*32,index*32+32).toString('hex'),
      expiresAtMs:endsAtMs});
  };
}

// Runtime-side. Independently read the full exact private object and check
// SHA-256 and declared size, with a finite capability and no parent R2 key.
// The caller must provide the current reviewed catalog and explicit approval.
// This proof permits no client download by itself.
export async function prepareInternalTestArchiveDelivery({approved,review,currentReview,rawCapabilities,
  expiresAtMs,fetchImpl,now=Date.now}={}){
  assert(approved===true&&typeof currentReview==='function'&&currentReview()===review&&typeof fetchImpl==='function'&&
    typeof now==='function'&&safeMs(expiresAtMs)&&safeMs(now())&&expiresAtMs>now()&&expiresAtMs-now()<=86400000);
  const {target,artifact}=exactInternalTestArchive(review),get=parsePool(rawCapabilities,target,expiresAtMs);
  const live=()=>{try{return currentReview()===review&&!!get(now());}catch{return false;}};
  assert(live());
  const first=get(now()),signal=AbortSignal.timeout(300000);
  const res=await fetchImpl(first.url,{method:'GET',redirect:'error',headers:{'Accept-Encoding':'identity'},signal});
  try{
    const length=res.headers.get('content-length'),encoding=res.headers.get('content-encoding');
    assert(res.status===200&&!res.headers.has('content-range')&&(length===null||length===String(A.bytes))&&
      (encoding===null||encoding==='identity')&&res.body);
    await verifyExactArchiveReadback({artifact,declaredBytes:A.bytes,body:res.body,signal});
  }finally{try{await res.body?.cancel();}catch{}}
  assert(live());
  const matches=wanted=>{try{return sameTarget(canonicalTarget(wanted,'PRODUCTION'),target)&&live();}catch{return false;}};
  const policy=Object.freeze({target,expiresAtMs,configurationDigest:sha(rawCapabilities),
    isCurrent:live,matches,
    // Internal only. The purchase authority must make its own authenticated,
    // fresh acknowledged-source + ledger check before obtaining a capability.
    getExactCapability(wanted){assert(matches(wanted));return get(now());}
  });
  policies.add(policy);return policy;
}
