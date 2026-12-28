import {production as p} from './deployment-identity.mjs';
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
export const exact=(v,keys)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&
  Object.keys(v).length===keys.length&&keys.every(k=>Object.hasOwn(v,k));
export function canonicalProbe(v){
  if(!exact(v,['version','phase','databaseId','authoritySha256','nonce','at'])||v.version!==1||
    v.phase!==p.phase||v.databaseId!==p.databaseId||v.authoritySha256!==p.authoritySha256||
    !hex(v.nonce)||!Number.isSafeInteger(v.at)||v.at<0)throw Error('Probe refused.');
  return JSON.stringify({version:1,phase:p.phase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:v.nonce,at:v.at});
}
export const fresh=(v,now)=>Number.isSafeInteger(now)&&v.at>=now-60000&&v.at<=now+5000;
export async function audience(raw){
  const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(raw));
  return p.workerUrl+'?sha256='+Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
}
export async function boundedText(stream,limit){
  if(!stream)throw Error('No stream.');
  const reader=stream.getReader(),decoder=new TextDecoder('utf-8',{fatal:true});
  let size=0,text='';
  try{
    for(;;){const {done,value}=await reader.read();if(done)break;
      size+=value.byteLength;if(size>limit)throw Error('Body too large.');text+=decoder.decode(value,{stream:true});}
    return text+decoder.decode();
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
