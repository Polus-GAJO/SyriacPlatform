// Operator-only diagnostic of ONE already-cancelled test order. No purchase,
// acknowledgement, refund, ledger, secret, deployment or production gate write.
// Reuse existing single-permission role, conditional on the read account only.
// Credentials, order ID and raw provider responses stay in process memory.
import {execFileSync} from 'node:child_process';
import {createInterface} from 'node:readline/promises';
import {readFileSync,writeFileSync,lstatSync} from 'node:fs';
import {homedir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createHash,randomUUID} from 'node:crypto';
import {isDeepStrictEqual as same} from 'node:util';

const project='syriacplatform-commerce-prod',projectNumber='879756913301';
const account='syriac-occasion-play-read@'+project+'.iam.gserviceaccount.com';
const subject='107253850214374860027';
const role='projects/'+project+'/roles/maddonoPaidTestTokenMintV1';
const runtime='serviceAccount:syriac-occasion-paid-test@'+project+'.iam.gserviceaccount.com';
const fp='sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c';
const app='org.syriacplatform',product='occasion_379',option='occasion-379-buy';
const scope='https://www.googleapis.com/auth/androidpublisher';
const iam='https://iam.googleapis.com/v1/projects/'+project+'/serviceAccounts/'+subject;
const publisher='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+app;
const dir=join(homedir(),'.syriac-occasion-production-v1','internal-paid-test-v1');
const check=(v,reason)=>{if(!v)throw Error(reason);};
const safeToken=v=>typeof v==='string'&&/^[!-~]{20,4096}$/.test(v)&&!v.startsWith('GPA.');
const enumValue=(v,allowed)=>typeof v==='string'&&allowed.includes(v)?v:v===undefined?'MISSING':'OTHER';
const has=(o,k)=>o!=null&&Object.hasOwn(o,k);
export function summarizePurchase(b){
  const lines=b?.productLineItem, line=Array.isArray(lines)&&lines.length===1?lines[0]:null, o=line?.productOfferDetails;
  const correlation=createHash('sha256').update(['SyriacPlatform/Occasions/InternalTestCheckout/v1',app,product,option,
    'org.syriacplatform.occasion379','379','occasion-379','CH',fp].join('\n'),'ascii').digest('hex');
  return {TEST_MARKER:enumValue(b?.testPurchaseContext?.fopType,['TEST','FOP_TYPE_UNSPECIFIED']),
    CORRELATION_MATCH:b?.obfuscatedExternalAccountId===correlation,
    CORRELATION_PRESENT:typeof b?.obfuscatedExternalAccountId==='string',
    ONE_LINE:Array.isArray(lines)&&lines.length===1,PRODUCT_MATCH:line?.productId===product,OPTION_MATCH:o?.purchaseOptionId===option,
    QUANTITY_ONE:o?.quantity===1,OFFER_ID_PRESENT:has(o,'offerId'),RENT_PRESENT:has(o,'rentOfferDetails'),PREORDER_PRESENT:has(o,'preorderOfferDetails'),
    REGION_MATCH:b?.regionCode==='CH',REGION_PRESENT:typeof b?.regionCode==='string',
    PURCHASE_STATE:enumValue(b?.purchaseStateContext?.purchaseState,['PURCHASED','PENDING','CANCELLED','PURCHASE_STATE_UNSPECIFIED']),
    ACK_STATE:enumValue(b?.acknowledgementState,['ACKNOWLEDGEMENT_STATE_PENDING','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED','ACKNOWLEDGEMENT_STATE_UNSPECIFIED']),
    CONSUMPTION_STATE:enumValue(o?.consumptionState,['CONSUMPTION_STATE_YET_TO_BE_CONSUMED','CONSUMPTION_STATE_CONSUMED','CONSUMPTION_STATE_UNSPECIFIED']),
    REFUNDABLE_QUANTITY:o?.refundableQuantity===0?0:o?.refundableQuantity===1?1:o?.refundableQuantity===undefined?'MISSING':'OTHER',
    COMPLETION_PRESENT:typeof b?.purchaseCompletionTime==='string',
    COMPLETION_FORMAT_OK:typeof b?.purchaseCompletionTime==='string'&&/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3}(?:\d{3}(?:\d{3})?)?)?Z$/.test(b.purchaseCompletionTime)&&Number.isFinite(Date.parse(b.purchaseCompletionTime))};
}
function gcloud(...args){try{return execFileSync('gcloud',[...args,'--project='+project,'--quiet','--verbosity=error'],
  {encoding:'utf8',timeout:60000,maxBuffer:1024*1024,stdio:['ignore','pipe','pipe']}).trim();}catch{throw Error('GCLOUD_READ_REFUSED');}}
const json=(...args)=>JSON.parse(gcloud(...args,'--format=json'));
async function api(token,url,method='GET',body){
  check(safeToken(token),'TOKEN_REFUSED');
  const r=await fetch(url,{method,redirect:'error',signal:AbortSignal.timeout(20000),headers:{Authorization:'Bearer '+token,
    'Content-Type':'application/json'},...(body===undefined?{}:{body:JSON.stringify(body)})});
  if(r.status!==200){await r.body?.cancel();const e=Error('HTTP_'+r.status);e.status=r.status;throw e;}
  const reader=r.body.getReader(),parts=[];let n=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;n+=value.length;check(n<=262144,'BODY_LIMIT');parts.push(value);}
    return JSON.parse(Buffer.concat(parts).toString('utf8'));}finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
const getPolicy=t=>api(t,iam+':getIamPolicy','POST',{options:{requestedPolicyVersion:3}});
const setPolicy=(t,p,bindings)=>api(t,iam+':setIamPolicy','POST',{policy:{version:3,etag:p.etag,bindings}});
const exactPolicy=(p,bindings)=>p?.version===3&&typeof p.etag==='string'&&!!p.etag&&
  Object.keys(p).every(k=>['version','etag','bindings'].includes(k))&&Array.isArray(p.bindings)&&p.bindings.length===bindings.length&&bindings.every(b=>p.bindings.some(x=>same(x,b)));
function readReceipt(){const st=lstatSync(dir),path=join(dir,'receipt.json'),f=lstatSync(path);
  check(st.isDirectory()&&!st.isSymbolicLink()&&st.uid===process.getuid()&&(st.mode&0o077)===0&&
    f.isFile()&&!f.isSymbolicLink()&&f.nlink===1&&f.uid===process.getuid()&&(f.mode&0o077)===0&&f.size<32768,'RECEIPT_REFUSED');
  const r=JSON.parse(readFileSync(path,'utf8'));
  check(r.status==='READY'&&r.tester===fp&&r.publicConfigSha256==='dbf8accf96f2f41c7838c11fff5c46543d4fa579a8834121d628ae4f7a7dca99'&&
    Number.isSafeInteger(r.expiresAtMs)&&r.expiresAtMs-Date.now()>20*60_000&&r.expiresAtMs-Date.now()<86400000,'LEASE_REFUSED');return r;}
function identity(){const p=json('projects','describe',project),a=json('iam','service-accounts','describe',account),r=json('iam','roles','describe','maddonoPaidTestTokenMintV1'),
  config=json('config','list'),user=gcloud('auth','list','--filter=status:ACTIVE','--format=value(account)');
  check(p.projectId===project&&String(p.projectNumber)===projectNumber&&p.lifecycleState==='ACTIVE'&&a.email===account&&String(a.uniqueId)===subject&&a.disabled!==true&&
    r.name===role&&r.stage==='GA'&&!r.deleted&&same(r.includedPermissions,['iam.serviceAccounts.getAccessToken'])&&
    /^[A-Za-z0-9._+%-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/.test(user)&&!user.endsWith('.gserviceaccount.com')&&config.core?.account===user&&
    !config.auth?.impersonate_service_account&&!config.auth?.access_token_file&&!config.auth?.credential_file_override&&
    !process.env.CLOUDSDK_AUTH_IMPERSONATE_SERVICE_ACCOUNT&&!process.env.CLOUDSDK_AUTH_ACCESS_TOKEN&&!process.env.CLOUDSDK_AUTH_ACCESS_TOKEN_FILE&&!process.env.CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE,'IDENTITY_REFUSED');return user;}
async function main(){
  process.umask(0o077);check(process.stdin.isTTY&&process.stdout.isTTY&&process.argv.length===2,'INTERACTIVE_ONLY');
  const r=readReceipt(),user=identity(),opToken=()=>gcloud('auth','print-access-token','--account='+user);
  const retained={role,members:[runtime],condition:{title:'maddono_paid_test_v1',description:'Expires with the isolated test lease.',expression:'request.time < timestamp("'+new Date(r.expiresAtMs).toISOString()+'")'}};
  const before=await getPolicy(opToken());check(exactPolicy(before,[retained]),'EXISTING_READ_POLICY_REFUSED');
  console.log('Existing isolated test read binding verified. No production gate, ACK account, or secret changes.');
  console.log('Temporarily add only the existing single mint permission for the read account to the active operator (15 minutes maximum). Mint one 120-second Android Publisher token; read only the cancelled order and its ProductPurchaseV2. Remove this exact binding afterward.');
  const rl=createInterface({input:process.stdin,output:process.stdout});let order;
  try{check(await rl.question('Type READ CANCELLED MADDONO TEST ORDER to continue: ')==='READ CANCELLED MADDONO TEST ORDER','CANCELLED');
    order=(await rl.question('Enter the cancelled test order ID locally (GPA...): ')).trim();check(/^GPA\.\d{4}-\d{4}-\d{4}-\d{5}$/.test(order),'ORDER_ID_REFUSED');}finally{rl.close();}
  check(identity()===user&&same(readReceipt(),r),'PREFLIGHT_CHANGED');
  const fresh=await getPolicy(opToken());check(exactPolicy(fresh,[retained])&&fresh.etag===before.etag,'POLICY_CHANGED');
  const id=randomUUID(),expiry=Date.now()+15*60_000,temp={role,members:['user:'+user],condition:{title:'maddono_order_diag_'+id,description:'Single cancelled order read; expires automatically.',expression:'request.time < timestamp("'+new Date(expiry).toISOString()+'")'}};
  const plan=join(dir,'order-diagnostic-'+id+'.json');
  // Preserve just the exact grant plan, not the order identifier or any credential.
  writeFileSync(plan,JSON.stringify({retained,temp,expiresAtMs:expiry})+'\n',{flag:'wx',mode:0o600});
  console.log('TEMPORARY_READ_GRANT_EXPIRES_AT='+new Date(expiry).toISOString());
  let phase='GRANT';
  try{
    check(exactPolicy(await setPolicy(opToken(),fresh,[retained,temp]),[retained,temp]),'GRANT_READBACK_REFUSED');
    check(exactPolicy(await getPolicy(opToken()),[retained,temp]),'GRANT_READBACK_REFUSED');
    phase='MINT';let minted;
    // IAM propagation only: bounded retries for permission-denied mint, never retry a Play read.
    for(let i=0;i<12;i++){try{minted=await api(opToken(),'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+encodeURIComponent(account)+':generateAccessToken','POST',{scope:[scope],lifetime:'120s'});break;}
      catch(e){if(e.status!==403||i===11||Date.now()+10000>=expiry)throw e;await new Promise(r=>setTimeout(r,5000));}}
    check(safeToken(minted?.accessToken)&&Date.parse(minted.expireTime)>Date.now()+15000,'MINT_REFUSED');
    const access=minted.accessToken;phase='ORDER';
    const o=await api(access,publisher+'/orders/'+encodeURIComponent(order)+'?fields=orderId,state,purchaseToken,lineItems(productId,oneTimePurchaseDetails)');
    console.log('ORDER_HTTP=200');
    check(o.orderId===order&&Array.isArray(o.lineItems)&&o.lineItems.length===1&&o.lineItems[0].productId===product&&safeToken(o.purchaseToken),'ORDER_BINDING_REFUSED');
    console.log('ORDER_STATE='+enumValue(o.state,['PROCESSED','CANCELED','CANCELLED','REFUNDED','PENDING','PARTIALLY_REFUNDED']));
    phase='PRODUCT';const p=await api(access,publisher+'/purchases/productsv2/tokens/'+encodeURIComponent(o.purchaseToken));
    console.log('PRODUCT_HTTP=200');check(p.orderId===order,'PRODUCT_ORDER_REFUSED');
    for(const [k,v] of Object.entries(summarizePurchase(p)))console.log(k+'='+v);
    console.log('ORDER DIAGNOSTIC COMPLETE / NO PLAY WRITE');
  }catch(e){console.error('STOP_PHASE='+phase+' / '+(/^HTTP_[1-5]\d\d$|^[A-Z_]+_REFUSED$/.test(e.message??'')?e.message:'DIAGNOSTIC_REFUSED'));process.exitCode=1;}
  finally{
    try{const now=await getPolicy(opToken());if(exactPolicy(now,[retained,temp]))check(exactPolicy(await setPolicy(opToken(),now,[retained]),[retained]),'REMOVE_REFUSED');
      else check(exactPolicy(now,[retained]),'REMOVE_REFUSED');
      check(exactPolicy(await getPolicy(opToken()),[retained]),'REMOVE_READBACK_REFUSED');console.log('TEMPORARY READ GRANT REMOVED / ORIGINAL RUNTIME BINDING UNCHANGED');}
    catch{console.error('STOP: TEMPORARY GRANT CLEANUP UNCONFIRMED; PRESERVE GRANT PLAN. CONDITIONAL EXPIRY='+new Date(expiry).toISOString());process.exitCode=1;}
  }
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))main().catch(e=>{console.error('STOP: '+(/^[A-Z_]+$/.test(e.message??'')?e.message:'DIAGNOSTIC_REFUSED'));process.exitCode=1;});
