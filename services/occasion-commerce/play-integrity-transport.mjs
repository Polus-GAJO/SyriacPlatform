// Isolated Standard Integrity transport. No commerce policy or runtime dependency.
const MAX_RESPONSE_BYTES=65536;
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const opaque=(v,max)=>typeof v==='string'&&v.length>0&&v.length<=max&&/^[\x21-\x7e]+$/.test(v);

// Google supplies web-safe base64 cert digests, optionally padded. Configuration
// uses the 64 lowercase hex digits of the Play APP SIGNING certificate(s),
// never the upload certificate, installation key or content publisher key.
export function certificate(v) {
  if(typeof v!=='string'||!/^[A-Za-z0-9_-]{43}=?$/.test(v))return null;
  const b=Buffer.from(v,'base64url');
  return b.length===32&&b.toString('base64url')===v.replace(/=$/,'')?b.toString('hex'):null;
}
// A configured Play Console test response is never production evidence.
export function genuineIntegrityResponse(payload) {
  return record(payload)&&(!Object.hasOwn(payload,'testingDetails')||
    (record(payload.testingDetails)&&Object.keys(payload.testingDetails).length===1&&Object.hasOwn(payload.testingDetails,'isTestingResponse')&&payload.testingDetails.isTestingResponse===false));
}
async function boundedJson(res) {
  const reader=res.body?.getReader();
  if(!reader)throw Error('Missing provider body');
  const chunks=[];let total=0;
  try {
    for(;;) {
      const {done,value}=await reader.read();
      if(done)break;
      total+=value.byteLength;
      if(total>MAX_RESPONSE_BYTES)throw Error('Provider body limit');
      chunks.push(Buffer.from(value));
    }
    return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));
  } finally {try{await reader.cancel();}catch{}reader.releaseLock();}
}

// Shared Standard API transport. Only bounded stage/status leaves this helper
// on failure; provider response bodies, exception text and tokens never do.
export async function decodeStandardIntegrityResponse({storeAppId,integrityToken,getAccessToken,fetchImpl}) {
  const failure=(stage,httpStatus=null)=>Object.freeze({ok:false,stage,httpStatus});
  if(!['org.syriacplatform.sandbox.commerce','org.syriacplatform'].includes(storeAppId)||!opaque(integrityToken,32768))return failure('INPUT');
  let auth;
  try {auth=await getAccessToken();}catch(error){
    // The existing guarded mint adapter emits exactly this sanitized status.
    const match=typeof error?.message==='string'&&/^Provider HTTP ([1-5][0-9]{2})$/.exec(error.message);
    return failure('TOKEN_MINT',match?Number(match[1]):null);
  }
  if(!opaque(auth,4096))return failure('TOKEN_MINT');
  try {
    const res=await fetchImpl('https://playintegrity.googleapis.com/v1/'+storeAppId+':decodeIntegrityToken',{
      method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{Authorization:'Bearer '+auth,Accept:'application/json','Content-Type':'application/json'},
      body:JSON.stringify({integrity_token:integrityToken})
    });
    if(res.status!==200){
      try{await res.body?.cancel();}catch{}
      return failure('PLAY_DECODE',Number.isInteger(res.status)&&res.status>=100&&res.status<=599?res.status:null);
    }
    return {ok:true,body:await boundedJson(res)};
  }catch{return failure('PLAY_DECODE');}
}

