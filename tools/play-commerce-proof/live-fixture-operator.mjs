// Cloud Shell operator CLI. No service account key files, no public endpoint,
// no token arguments or environment variables, no raw API body/error output.
import {execFileSync} from 'node:child_process';
import {randomBytes} from 'node:crypto';
import {mkdirSync,lstatSync,readFileSync,writeFileSync,existsSync} from 'node:fs';
import {homedir} from 'node:os';
import {join} from 'node:path';
import {pathToFileURL} from 'node:url';
import {FIXTURE_PACKAGE,FIXTURE_PRODUCT,FIXTURE_OPTION} from './verify-fixture-purchase.mjs';
import {openOperatorFixture} from './live-fixture-fulfillment.mjs';

const project='syriacplatform-commerce-test';
const serviceAccount='syriac-commerce-verifier@'+project+'.iam.gserviceaccount.com';
const iamUrl='https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+serviceAccount+':generateAccessToken';
const base='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+FIXTURE_PACKAGE;
const validSecret=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&v!=='.'&&v!=='..';
const scope='https://www.googleapis.com/auth/androidpublisher';
const headers=s=>({Authorization:'Bearer '+s,Accept:'application/json'});
const bounded=async r=>{
  if(!r.body)return '';
  const reader=r.body.getReader();let size=0;const chunks=[];
  try{
    while(true){const {done,value}=await reader.read();if(done)break;
      size+=value.byteLength;if(size>65536)throw new Error('body limit');
      chunks.push(Buffer.from(value));}
    return new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks));
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
};
const discard=async r=>{try{await r.body?.cancel();}catch{}};

export async function createFixtureTransport({fetchImpl=globalThis.fetch,
  getOperatorAccessToken=()=>execFileSync('gcloud',['auth','print-access-token','--project',project],
    {encoding:'utf8',timeout:30000,maxBuffer:65536,stdio:['ignore','pipe','pipe']}).trim()}={}){
  const operator=await getOperatorAccessToken();
  if(!validSecret(operator))throw new Error('operator authentication failed');
  const iam=await fetchImpl(iamUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(20000),
    headers:{...headers(operator),'Content-Type':'application/json'},
    body:JSON.stringify({scope:[scope],lifetime:'600s'})});
  if(iam.status!==200){await discard(iam);throw new Error('IAM refusal');}
  const auth=JSON.parse(await bounded(iam));
  if(!validSecret(auth?.accessToken))throw new Error('scoped token unavailable');
  return Object.freeze({
    lookup:async({packageName,token})=>{
      if(packageName!==FIXTURE_PACKAGE||!validSecret(token))return {status:400};
      const r=await fetchImpl(base+'/purchases/productsv2/tokens/'+encodeURIComponent(token),
        {method:'GET',redirect:'error',signal:AbortSignal.timeout(15000),headers:headers(auth.accessToken)});
      if(r.status!==200){await discard(r);return {status:r.status};}
      return {status:200,body:await bounded(r)};
    },
    acknowledge:async({packageName,productId,purchaseOptionId,token})=>{
      if(packageName!==FIXTURE_PACKAGE||productId!==FIXTURE_PRODUCT||purchaseOptionId!==FIXTURE_OPTION||
        !validSecret(token))return {status:400};
      const r=await fetchImpl(base+'/purchases/products/'+FIXTURE_PRODUCT+'/tokens/'+encodeURIComponent(token)+':acknowledge',
        {method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
          headers:{...headers(auth.accessToken),'Content-Type':'application/json'},body:'{}'});
      const status=r.status;await discard(r);return {status};
    },
  });
}

function privateStore(){
  process.umask(0o077);
  const dir=join(homedir(),'.syriacplatform-commerce-fixture');
  mkdirSync(dir,{mode:0o700});
  return dir;
}
// The shell wrapper creates/checks the directory and holds flock before the
// Node process. Keep file checks here too, to refuse symlinks/open access.
function getStore(){
  const dir=join(homedir(),'.syriacplatform-commerce-fixture');
  if(!existsSync(dir))privateStore();
  const ds=lstatSync(dir);
  if(!ds.isDirectory()||(ds.mode&0o077)!==0||ds.uid!==process.getuid())throw new Error('private directory required');
  const keyPath=join(dir,'fixture-hmac.key'), path=join(dir,'fixture-receipts.sqlite');
  if(!existsSync(keyPath)){
    if(existsSync(path))throw new Error('missing existing fixture key');
    writeFileSync(keyPath,randomBytes(32),{flag:'wx',mode:0o600});
  }
  for(const p of [keyPath,path]){
    if(existsSync(p)){const s=lstatSync(p);
      if(!s.isFile()||s.uid!==process.getuid()||(s.mode&0o077)!==0||s.nlink!==1)
        throw new Error('private regular file required');}
  }
  const key=readFileSync(keyPath);if(key.length!==32)throw new Error('invalid fixture key');
  return {key,path};
}

async function readPair(){
  if(process.stdin.isTTY)throw new Error('use hidden input wrapper');
  const chunks=[];let size=0;
  for await(const chunk of process.stdin){size+=chunk.length;if(size>4200)throw new Error('input limit');chunks.push(chunk);}
  const parts=new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)).split('\n');
  if(parts.length!==3||parts[2]!=='')throw new Error('invalid input');
  return {orderId:parts[0],token:parts[1]};
}

async function main(){
  const mode=process.argv[2];
  if(process.argv.length!==3||!['prepare','read-only','ack-test'].includes(mode))throw new Error('invalid mode');
  process.umask(0o077);
  const pair=mode==='prepare'?null:await readPair();
  const transport=await createFixtureTransport();
  const store=getStore();
  const ledger=openOperatorFixture(store.path,{key:store.key,lookup:transport.lookup,
    ...(mode==='ack-test'?{acknowledge:transport.acknowledge}:{})});
  store.key.fill(0);
  try{
    if(mode==='prepare'){
      console.log(JSON.stringify({status:'READY_FOR_ONE_FIXTURE_TEST',authentication:'SCOPED_TOKEN_OBTAINED',
        durablePrivateStorage:true,grantsRealEntitlement:false,playWriteAttempted:false},null,2));
      return;
    }
    const output=await ledger.run({...pair,allowAcknowledgement:mode==='ack-test'});
    console.log(JSON.stringify(output,null,2));
    if(mode==='ack-test'&&output.status!=='ACKNOWLEDGEMENT_CONFIRMED')process.exitCode=2;
  }finally{ledger.close();}
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  main().catch(()=>{console.error('OPERATOR FIXTURE STOPPED / NO UNVERIFIED ACKNOWLEDGEMENT');process.exitCode=2;});
}
