// Restricted first-time preparation of credentials for the HELD production host.
// No deployment, IAM grant, Play call, R2 write, or secret rotation.
import {createHash,createHmac,randomBytes} from 'node:crypto';
import {spawnSync} from 'node:child_process';
import {readFileSync,writeFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {production as p} from './deployment-identity.mjs';
import {exact,boundedText} from './held-wire.mjs';

export const secretName='syriac-occasion-production-runtime-v1';
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[a-f0-9]+$/.test(v);
const hash=v=>createHash('sha256').update(v).digest('hex');
const hmac=(k,v)=>createHmac('sha256',k).update(v).digest();
const hostname=p.accountId+'.r2.cloudflarestorage.com';
function signedGet(accessKeyId,secretAccessKey,path,query,now){
  if(!hex(accessKeyId,32)||!hex(secretAccessKey,64))throw Error('Invalid R2 credential shape');
  const stamp=now.toISOString().replace(/[-:]|\.\d{3}/g,''),day=stamp.slice(0,8);
  const payload=hash(''),scope=day+'/auto/s3/aws4_request',signed='host;x-amz-content-sha256;x-amz-date';
  const canonical=['GET',path,query,'host:'+hostname+'\nx-amz-content-sha256:'+payload+'\nx-amz-date:'+stamp+'\n',signed,payload].join('\n');
  const k=hmac(hmac(hmac(hmac('AWS4'+secretAccessKey,day),'auto'),'s3'),'aws4_request');
  const signature=hmac(k,['AWS4-HMAC-SHA256',stamp,scope,hash(canonical)].join('\n')).toString('hex');
  return {url:'https://'+hostname+path+(query?'?'+query:''),headers:{'x-amz-content-sha256':payload,'x-amz-date':stamp,
    Authorization:'AWS4-HMAC-SHA256 Credential='+accessKeyId+'/'+scope+', SignedHeaders='+signed+', Signature='+signature}};
}
export function signedEmptyList(accessKeyId,secretAccessKey,now=new Date()){
  return signedGet(accessKeyId,secretAccessKey,'/'+p.bucket,'list-type=2&max-keys=1',now);
}
export function signedArchiveGet(accessKeyId,secretAccessKey,objectKey,now=new Date()){
  if(typeof objectKey!=='string'||!/^occasion-[1-9][0-9]{0,18}-[a-f0-9]{64}\.zip$/.test(objectKey))throw Error('Archive key refused');
  return signedGet(accessKeyId,secretAccessKey,'/'+p.bucket+'/'+objectKey,'',now);
}
// HTTP/1.1 chunked and HTTP/2 streamed responses can omit Content-Length.
// The reviewed archive size is authoritative: every consumer must count the
// actual bytes and check the full SHA-256 before accepting the object. If a
// length IS supplied it must agree; no range or transformed body is accepted.
export function fullObjectResponseFailure(response,expectedBytes){
  if(response.status!==200)return 'HTTP_STATUS';
  if(response.headers.has('content-range'))return 'CONTENT_RANGE';
  const encoding=response.headers.get('content-encoding');
  if(encoding!==null&&encoding.toLowerCase().trim()!=='identity')return 'CONTENT_ENCODING';
  const length=response.headers.get('content-length');
  if(length!==null&&length!==String(expectedBytes))return 'CONTENT_LENGTH_MISMATCH';
  if(typeof response.body?.[Symbol.asyncIterator]!=='function')return 'BODY_MISSING';
  return null;
}
export async function verifyEmptyR2(accessKeyId,secretAccessKey,{fetchImpl=globalThis.fetch,now=new Date()}={}){
  const req=signedEmptyList(accessKeyId,secretAccessKey,now);
  const r=await fetchImpl(req.url,{method:'GET',headers:req.headers,redirect:'error',signal:AbortSignal.timeout(15000)});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('R2 read refused');}
  const xml=await boundedText(r.body,16384);
  // Expected fixed empty ListObjectsV2 response; no object key is logged.
  const named=(tag,value)=>xml.split('<'+tag+'>'+value+'</'+tag+'>').length===2&&
    (xml.match(new RegExp('<'+tag+'>','g'))??[]).length===1;
  if(!/<ListBucketResult(?:\s[^>]*)?>/.test(xml)||!xml.trimEnd().endsWith('</ListBucketResult>')||
    !named('Name',p.bucket)||!named('KeyCount','0')||!named('IsTruncated','false')||/<(?:Contents|CommonPrefixes|Error)(?:\s|\/|>)/.test(xml))throw Error('R2 emptiness refused');
}
export function validateRuntimeConfig(v){
  if(!exact(v,['schemaVersion','databaseId','authoritySha256','r2','sourceKeyHex'])||v.schemaVersion!==1||
    v.databaseId!==p.databaseId||v.authoritySha256!==p.authoritySha256||!exact(v.r2,['accountId','bucket','accessKeyId','secretAccessKey'])||
    v.r2.accountId!==p.accountId||v.r2.bucket!==p.bucket||!hex(v.r2.accessKeyId,32)||!hex(v.r2.secretAccessKey,64)||!hex(v.sourceKeyHex,64))
    throw Error('Runtime config identity refused');
  return v;
}
export async function prepareRuntimeConfig(accessKeyId,secretAccessKey,opts){
  await verifyEmptyR2(accessKeyId,secretAccessKey,opts);
  return validateRuntimeConfig({schemaVersion:1,databaseId:p.databaseId,authoritySha256:p.authoritySha256,r2:{accountId:p.accountId,bucket:p.bucket,accessKeyId,secretAccessKey},sourceKeyHex:randomBytes(32).toString('hex')});
}
export function assertSecretMetadata(v){
  if(v?.name!=='projects/'+p.projectNumber+'/secrets/'+secretName||
    v.labels?.purpose!=='occasion-runtime'||v.labels?.environment!=='production'||
    v.replication?.userManaged?.replicas?.length!==1||v.replication.userManaged.replicas[0]?.location!==p.region)throw Error('Runtime secret metadata refused');
}
export function assertSecretVersions(v){
  if(!Array.isArray(v)||v.length!==1||v[0]?.name!=='projects/'+p.projectNumber+'/secrets/'+secretName+'/versions/1'||v[0].state!=='ENABLED')throw Error('Runtime secret version refused');
}
function gcloud(args,input){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet'],{input,encoding:'utf8',maxBuffer:1024*1024});
  if(r.error||r.status!==0)throw Error('Cloud command refused');
  return r.stdout;
}
const readJson=args=>JSON.parse(gcloud(args));
const verifyProject=()=>{
  const v=readJson(['projects','describe',p.project,'--format=json']);
  if(v.projectId!==p.project||String(v.projectNumber)!==p.projectNumber||v.lifecycleState!=='ACTIVE'||
    v.labels?.environment!=='production'||v.labels?.purpose!=='occasions')throw Error('Production project refused');
};
const inventory=()=>{
  const rows=readJson(['secrets','list','--format=json']);
  if(!Array.isArray(rows)||rows.some(r=>typeof r?.name!=='string'))throw Error('Secret inventory refused');
  const names=rows.filter(r=>r.name.endsWith('/secrets/'+secretName)||r.name===secretName);
  if(names.length>1)throw Error('Ambiguous inventory');
  return names.length;
};
function readVersion(){
  assertSecretMetadata(readJson(['secrets','describe',secretName,'--format=json']));
  assertSecretVersions(readJson(['secrets','versions','list',secretName,'--format=json']));
  return validateRuntimeConfig(JSON.parse(gcloud(['secrets','versions','access','1','--secret='+secretName])));
}
// Operator-side independent staging audit, after the bucket is no longer
// empty. Preserve the exact original secret version and source key.
export function readVerifiedRuntimeConfig(receipt){
  verifyProject();
  if(inventory()!==1)throw Error('Runtime secret missing');
  const reviewed=readVersion();
  if(hash(JSON.stringify(reviewed))!==readFileSync(receipt,'utf8').trim())throw Error('Runtime secret identity changed');
  return reviewed;
}
async function main(){
  const mode=process.argv[2],receipt=process.argv[3];
  if(!['create','verify'].includes(mode)||!receipt||process.argv.length!==4)throw Error('Invalid invocation');
  verifyProject();
  const count=inventory();
  if(mode==='create'){
    if(count!==0)throw Error('Existing runtime secret; do not rotate or adopt');
    // Stdin contains credentials only; NEVER print them, use args or log provider responses.
    const input=readFileSync(0,'utf8');
    if(input.length>128)throw Error('Credential input refused');
    const parts=input.trimEnd().split('\n');
    if(parts.length!==2)throw Error('Credential input refused');
    const config=await prepareRuntimeConfig(...parts);
    if(inventory()!==0)throw Error('Runtime secret inventory changed');
    const data=JSON.stringify(config);
    gcloud(['secrets','create',secretName,'--replication-policy=user-managed','--locations='+p.region,
      '--labels=environment=production,purpose=occasion-runtime','--data-file=-'],data);
    const checked=readVersion();
    if(JSON.stringify(checked)!==data)throw Error('Runtime secret readback refused');
    writeFileSync(receipt,hash(data)+'\n',{mode:0o600,flag:'wx'});
  }else{
    const reviewed=readVerifiedRuntimeConfig(receipt);
    await verifyEmptyR2(reviewed.r2.accessKeyId,reviewed.r2.secretAccessKey);
  }
  console.log('PRODUCTION RUNTIME SECRET VERSION 1 VERIFIED / R2 EMPTY READ OK / SOURCE KEY RETAINED');
  console.log('NO CLOUD RUN DEPLOY / NO IAM GRANT / NO R2 WRITE / NO PLAY WRITE');
}
if(process.argv[1]&&pathToFileURL(process.argv[1]).href===import.meta.url){
  try{await main();}catch{console.error('STOP: Runtime credential preparation refused. Preserve existing secret and token; do not rotate or retry until reviewed.');process.exitCode=1;}
}
