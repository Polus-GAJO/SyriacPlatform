// Separate operator-only create-once PUT, and bounded GET/list shared by
// verification. Never expose credentials or accept arbitrary keys/URLs.
import {createHash,createHmac} from 'node:crypto';
import {production as p} from './deployment-identity.mjs';
import {boundedText} from './held-wire.mjs';
import {digest,hashHex} from './publication-envelope.mjs';
import {fullObjectResponseFailure} from './runtime-config.mjs';
const hostname=p.accountId+'.r2.cloudflarestorage.com';
const check=(v,m)=>{if(!v)throw Error(m);};
const keyOk=v=>typeof v==='string'&&(/^(?:occasion-(?:370|379)-[a-f0-9]{64}\.zip|catalog-v1-[a-f0-9]{64}-[a-f0-9]{64}\.json)$/.test(v));
const hmac=(k,v)=>createHmac('sha256',k).update(v).digest();
export function publicationRequest({accessKeyId,secretAccessKey,method,key,body,now=new Date()}){
  check(typeof accessKeyId==='string'&&/^[a-f0-9]{32}$/.test(accessKeyId)&&hashHex(secretAccessKey),'R2 credential shape refused.');
  check(['GET','PUT','LIST'].includes(method)&&(method==='LIST'?key===undefined:keyOk(key))&&
    (method==='PUT'?Buffer.isBuffer(body)&&body.length>0&&body.length<=128*1024*1024:body===undefined),'Publication request refused.');
  if(method==='PUT'){
    const expected=key.endsWith('.zip')?key.slice(-68,-4):key.slice(-69,-5);
    check(digest(body)===expected,'Object bytes do not match content-addressed key.');
  }
  const path='/'+p.bucket+(key?'/'+key:''),query=method==='LIST'?'list-type=2&max-keys=4':'',verb=method==='LIST'?'GET':method;
  const stamp=now.toISOString().replace(/[-:]|\.\d{3}/g,''),day=stamp.slice(0,8);
  const headers={'host':hostname,'x-amz-content-sha256':digest(body??''),'x-amz-date':stamp};
  if(method==='PUT')Object.assign(headers,{'content-length':String(body.length),'content-type':key.endsWith('.zip')?'application/zip':'application/json','if-none-match':'*'});
  const names=Object.keys(headers).sort(),signed=names.join(';'),scope=day+'/auto/s3/aws4_request';
  const canonical=[verb,path,query,names.map(n=>n+':'+headers[n]+'\n').join(''),signed,headers['x-amz-content-sha256']].join('\n');
  const k=hmac(hmac(hmac(hmac('AWS4'+secretAccessKey,day),'auto'),'s3'),'aws4_request');
  const signature=hmac(k,['AWS4-HMAC-SHA256',stamp,scope,digest(canonical)].join('\n')).toString('hex');
  delete headers.host;
  headers.Authorization='AWS4-HMAC-SHA256 Credential='+accessKeyId+'/'+scope+', SignedHeaders='+signed+', Signature='+signature;
  // Request original bytes; Accept-Encoding is not an x-amz signed header.
  if(method==='GET')headers['accept-encoding']='identity';
  return {url:'https://'+hostname+path+(query?'?'+query:''),options:{method:verb,headers,redirect:'error',signal:AbortSignal.timeout(method==='LIST'?30000:300000),...(method==='PUT'?{body}:{})}};
}
// Reject unknown, duplicate, extra, escaped or truncated keys. The approved
// keys are strictly ASCII; no XML entity decoding or arbitrary filename use.
export function publicationInventory(xml){
  const singles=tag=>[...xml.matchAll(new RegExp('<'+tag+'>([^<]*)</'+tag+'>','g'))].map(m=>m[1]);
  const keys=singles('Key'),size=singles('Size'),count=singles('KeyCount'),blocks=[...xml.matchAll(/<Contents>([\s\S]*?)<\/Contents>/g)];
  const exactOne=(tag,value)=>{const a=singles(tag);return a.length===1&&a[0]===value;};
  check(/<ListBucketResult(?:\s[^>]*)?>/.test(xml)&&xml.trimEnd().endsWith('</ListBucketResult>')&&
    exactOne('Name',p.bucket)&&exactOne('IsTruncated','false')&&count.length===1&&count[0]===String(keys.length)&&
    keys.length<=3&&blocks.length===keys.length&&size.length===keys.length&&new Set(keys).size===keys.length&&
    !/<(?:CommonPrefixes|Error)(?:\s|\/|>)/.test(xml),'Production bucket inventory refused.');
  return blocks.map((m,i)=>{
    check(keyOk(keys[i])&&/^[1-9][0-9]{0,8}$/.test(size[i])&&m[1].includes('<Key>'+keys[i]+'</Key>')&&m[1].includes('<Size>'+size[i]+'</Size>'),
      'Unknown object or size in production bucket.');
    return {key:keys[i],size:Number(size[i])};
  });
}
export function createPublicationStorage(credentials,{fetchImpl=globalThis.fetch,now=()=>new Date(),allowPut=false}={}){
  async function send(method,key,body){
    const req=publicationRequest({...credentials,method,key,body,now:now()});
    try{return await fetchImpl(req.url,req.options);}catch(e){
      const code=e?.cause?.code??e?.code;
      const known=['UND_ERR_CONNECT_TIMEOUT','UND_ERR_HEADERS_TIMEOUT','UND_ERR_BODY_TIMEOUT','UND_ERR_SOCKET','UND_ERR_REQ_CONTENT_LENGTH_MISMATCH','ECONNRESET','ETIMEDOUT','ECONNREFUSED','ENOTFOUND','EAI_AGAIN'].includes(code);
      throw Error('R2 '+method+' transport refused'+(known?' ('+code+')':'')+'.');
    }
  }
  const cancel=async r=>{try{await r.body?.cancel();}catch{}};
  async function httpFailure(method,r){
    // Cloudflare error XML may contain request information. Never propagate
    // the body, only HTTP status and a small explicit S3 error-code allowlist.
    let code='';
    try{
      const xml=await boundedText(r.body,8192);
      const v=/<Code>([A-Za-z]+)<\/Code>/.exec(xml)?.[1];
      if(['AccessDenied','SignatureDoesNotMatch','InvalidAccessKeyId','ExpiredToken','InvalidToken','RequestTimeTooSkewed','BadDigest','InvalidArgument','InvalidRequest','XAmzContentSHA256Mismatch','NotImplemented','InternalError','SlowDown','NoSuchKey','NoSuchBucket','PreconditionFailed'].includes(v))code=' ('+v+')';
    }catch{await cancel(r);}
    throw Error('R2 '+method+' HTTP '+r.status+code+'.');
  }
  return Object.freeze({
    async inventory(){
      const r=await send('LIST');if(r.status!==200)await httpFailure('LIST',r);
      return publicationInventory(await boundedText(r.body,32768));
    },
    async put(key,body){
      check(allowPut===true,'Read-only publication storage.');
      const r=await send('PUT',key,body);
      // A concurrent/retried create is not accepted until the exact existing
      // object has been read and fully hashed by the caller.
      if(r.status!==200&&r.status!==412)await httpFailure('PUT',r);
      await cancel(r);
    },
    async open(key,expectedBytes){
      check(Number.isSafeInteger(expectedBytes)&&expectedBytes>0&&expectedBytes<=128*1024*1024,'Publication size refused.');
      const r=await send('GET',key);
      if(r.status!==200)await httpFailure('GET',r);
      const failure=fullObjectResponseFailure(r,expectedBytes);
      if(failure){await cancel(r);throw Error('Production object GET refused ('+failure+').');}
      return r.body;
    }
  });
}
export async function verifyObject(storage,key,size,sha,{retain=false}={}){
  const stream=await storage.open(key,size),h=createHash('sha256');let n=0;
  const chunks=[];
  try{
    for await(const b of stream){
      check(b instanceof Uint8Array&&b.length>0&&b.length<=size-n,'Object size refused.');n+=b.length;h.update(b);
      if(retain)chunks.push(Buffer.from(b));
    }
    check(n===size&&h.digest('hex')===sha,'Object digest refused.');
    return retain?Buffer.concat(chunks,n):null;
  }finally{try{await stream.cancel();}catch{}}
}
