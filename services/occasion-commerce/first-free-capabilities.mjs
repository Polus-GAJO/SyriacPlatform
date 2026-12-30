// A finite capability set for the first internal free download. The operator
// retains the parent R2 credential. The service receives only exact GET
// signatures for 370, each with the existing 120s URL lifetime.
import {createExactR2Signer} from './paid-download.mjs';
import {exact} from './scope.mjs';
export const FREE_R2_ACCOUNT='fd9f2e4fe4c195f9cd5d08340037b5e0';
export const FREE_R2_BUCKET='syriacplatform-occasions-production';
export const FREE_ARCHIVE_SHA='b81e1fdf4548339097e80f20c33fa328933b55156a222fb2f4e43ebaeb5c7672';
export const FREE_ARCHIVE_BYTES=51789468;
export const FREE_ARCHIVE_KEY='occasion-370-'+FREE_ARCHIVE_SHA+'.zip';
const issued=new WeakSet(),assert=(ok)=>{if(!ok)throw Error('First free capabilities refused');};
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[a-f0-9]+$/.test(v);
const targetOk=t=>exact(t,['channel','catalogSequence','revision','entitlementId','releaseNumber','archiveSha256'])&&
  t.channel==='PRODUCTION'&&t.catalogSequence==='1'&&t.releaseNumber==='1'&&t.entitlementId==='occasion-370'&&
  t.archiveSha256==='sha256:'+FREE_ARCHIVE_SHA&&exact(t.revision,['packageId','occasionId','contentVersion'])&&
  t.revision.packageId==='org.syriacplatform.occasion370'&&t.revision.occasionId==='370'&&
  typeof t.revision.contentVersion==='string'&&/^sha256:[a-f0-9]{64}$/.test(t.revision.contentVersion);
const targetKey=t=>JSON.stringify([t.channel,t.catalogSequence,t.revision.packageId,t.revision.occasionId,t.revision.contentVersion,t.entitlementId,t.releaseNumber,t.archiveSha256]);
const seconds=t=>Number.isSafeInteger(t)&&t>0&&t<253402300000;
function urlPrefix(accessKeyId,t){
  const stamp=new Date(t*1000).toISOString().replace(/[-:]|\.\d{3}/g,''),day=stamp.slice(0,8);
  return 'https://'+FREE_R2_ACCOUNT+'.r2.cloudflarestorage.com/'+FREE_R2_BUCKET+'/'+FREE_ARCHIVE_KEY+
    '?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential='+encodeURIComponent(accessKeyId+'/'+day+'/auto/s3/aws4_request')+
    '&X-Amz-Date='+stamp+'&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=';
}
export function buildFirstFreeCapabilities({r2,target,expiresAtMs,nowMs=Date.now()}){
  assert(r2?.accountId===FREE_R2_ACCOUNT&&r2.bucket===FREE_R2_BUCKET&&hex(r2.accessKeyId,32)&&hex(r2.secretAccessKey,64)&&targetOk(target));
  assert(Number.isSafeInteger(expiresAtMs)&&expiresAtMs-nowMs>=300000&&expiresAtMs-nowMs<=86400000);
  const start=Math.floor(nowMs/60000)*60,last=Math.floor((expiresAtMs-120000)/60000)*60,count=(last-start)/60+1;
  assert(seconds(start)&&count>=1&&count<=1440);
  const sign=createExactR2Signer(r2),signatures=[];
  for(let t=start;t<=last;t+=60){
    const url=sign(target,t),prefix=urlPrefix(r2.accessKeyId,t);
    assert(url.startsWith(prefix)&&hex(url.slice(prefix.length),64));
    signatures.push(Buffer.from(url.slice(prefix.length),'hex'));
  }
  // Base64 packed signatures fits one Secret Manager version (<64 KiB).
  const v={kind:'FIRST_FREE_GET_CAPABILITIES_V1',accountId:FREE_R2_ACCOUNT,bucket:FREE_R2_BUCKET,target,
    accessKeyId:r2.accessKeyId,start,count,expiresAtMs,signatures:Buffer.concat(signatures).toString('base64')};
  const raw=JSON.stringify(v);
  assert(Buffer.byteLength(raw)<=65536);return raw;
}
export function readFirstFreeCapabilities(raw,target){
  assert(typeof raw==='string'&&Buffer.byteLength(raw)<=65536&&targetOk(target));
  const v=JSON.parse(raw);assert(exact(v,['kind','accountId','bucket','target','accessKeyId','start','count','expiresAtMs','signatures'])&&
    v.kind==='FIRST_FREE_GET_CAPABILITIES_V1'&&v.accountId===FREE_R2_ACCOUNT&&v.bucket===FREE_R2_BUCKET&&targetOk(v.target)&&
    targetKey(v.target)===targetKey(target)&&hex(v.accessKeyId,32)&&seconds(v.start)&&v.start%60===0&&
    Number.isSafeInteger(v.count)&&v.count>0&&v.count<=1440&&Number.isSafeInteger(v.expiresAtMs)&&
    (v.start+(v.count-1)*60+120)*1000<=v.expiresAtMs&&v.expiresAtMs-v.start*1000<=86460000&&typeof v.signatures==='string');
  const packed=Buffer.from(v.signatures,'base64');assert(packed.length===v.count*32&&packed.toString('base64')===v.signatures);
  const targetId=targetKey(target);
  function sign(t,wanted){
    assert(targetOk(wanted)&&targetKey(wanted)===targetId&&seconds(t)&&t*1000<v.expiresAtMs);
    const index=Math.min(Math.floor((t-v.start)/60),v.count-1),at=v.start+index*60;
    assert(index>=0&&index<v.count&&at<=t&&at+120-t>=30);
    return Object.freeze({url:urlPrefix(v.accessKeyId,at)+packed.subarray(index*32,index*32+32).toString('hex'),issuedAt:at});
  }
  const pool=Object.freeze({accountId:v.accountId,bucket:v.bucket,expiresAtMs:v.expiresAtMs,
    available:t=>{try{sign(t,target);return true;}catch{return false;}},sign:(want,t)=>sign(t,want),
    async openPrivateObject(req,{fetchImpl=globalThis.fetch,now=()=>Math.floor(Date.now()/1000)}={}){
      assert(exact(req,['accountId','bucket','objectKey','expectedBytes','signal'])&&req.accountId===v.accountId&&req.bucket===v.bucket&&
        req.objectKey===FREE_ARCHIVE_KEY&&req.expectedBytes===FREE_ARCHIVE_BYTES&&req.signal instanceof AbortSignal);
      const {url}=sign(now(),target),r=await fetchImpl(url,{method:'GET',headers:{'Accept-Encoding':'identity'},redirect:'error',signal:req.signal});
      const length=r.headers.get('content-length'),encoding=r.headers.get('content-encoding');
      if(r.status!==200||r.headers.has('content-range')||(length!==null&&length!==String(FREE_ARCHIVE_BYTES))||
        (encoding!==null&&encoding!=='identity')||!r.body){try{await r.body?.cancel();}catch{}throw Error('First free archive read refused');}
      return Object.freeze({objectKey:req.objectKey,declaredBytes:FREE_ARCHIVE_BYTES,body:r.body});
    }});
  issued.add(pool);return pool;
}
export const isFirstFreeCapabilities=v=>issued.has(v);
