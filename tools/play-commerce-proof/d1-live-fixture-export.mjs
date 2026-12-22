// Operator-only evidence export from the already acknowledged test order.
// No write to Play, no new purchase, no actual receipt ID/token exported.
import {createHash,createHmac,createPrivateKey,createPublicKey,generateKeyPairSync,sign} from 'node:crypto';
import {existsSync,lstatSync,readFileSync,writeFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import {homedir} from 'node:os';
import {join} from 'node:path';
import {pathToFileURL} from 'node:url';
import {verifyFixturePurchase} from './verify-fixture-purchase.mjs';
import {createFixtureTransport} from './live-fixture-operator.mjs';
import {audience,pkg,sku,option,parseChallenge,evidenceBytes,validSpki} from './d1-live-fixture-evidence.mjs';
const sha=b=>createHash('sha256').update(b).digest('hex');
const mac=(key,domain,value)=>createHmac('sha256',key).update(domain+'\n'+pkg+'\n'+value).digest('hex');

export async function exportEvidence({challenge,orderId,token,privateKey,hmacKey,receiptDb,lookup,now=Date.now}){
  const {databaseId,nonce}=parseChallenge(challenge);
  if(typeof orderId!=='string'||!/^GPA\.\d{4}-\d{4}-\d{4}-\d{5}$/.test(orderId)||
    typeof token!=='string'||!/^[\x21-\x7e]{1,4096}$/.test(token)||token==='.'||token==='..'||
    !(hmacKey instanceof Uint8Array)||hmacKey.length!==32||typeof lookup!=='function')throw new Error('invalid input');
  const marker=receiptDb.prepare('SELECT key_marker FROM actual_fixture_meta WHERE id=1').get();
  if(marker?.key_marker!==mac(hmacKey,'SyriacPlatform/OperatorFixture/Key/v1','marker'))throw new Error('wrong fixture ledger');
  // The existing operator record limits the eligible Console order only.
  // It is not sufficient evidence: a fresh Google GET is mandatory.
  const row=receiptDb.prepare(`SELECT r.verdict,r.outbox,r.attempts,r.receipt_id
    FROM actual_fixture_receipts r JOIN actual_fixture_ack_scope s ON s.source_id=r.source_id
    WHERE s.id=1 AND r.source_id=? AND r.order_id_hmac=?`).get(
      mac(hmacKey,'SyriacPlatform/OperatorFixture/Source/v1',token),
      mac(hmacKey,'SyriacPlatform/OperatorFixture/Order/v1',orderId));
  if(!row?.receipt_id||row.verdict!=='FULFILLED'||row.outbox!=='CONFIRMED'||row.attempts!==1)
    throw new Error('not the accepted single test order');
  const pub=createPublicKey(privateKey).export({format:'der',type:'spki'});
  if(!validSpki(pub.toString('hex')))throw new Error('P-256 key required');
  let matched=false;
  const p=await verifyFixturePurchase(token,async scope=>{
    const reply=await lookup(scope);
    if(reply?.status===200&&typeof reply.body==='string'&&reply.body.length<=65536){
      try{matched=JSON.parse(reply.body)?.orderId===orderId;}catch{}
    }
    return reply;
  });
  if(!matched||!['SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED','CANCELLED'].includes(p.status))
    throw new Error('authoritative evidence refused');
  const evidence={version:1,audience,databaseId,nonce,issuer:sha(pub),packageName:pkg,productId:sku,optionId:option,
    // Separate non-reversible, target-scoped identifiers, not old DB IDs.
    source:mac(hmacKey,'SyriacPlatform/D1Fixture/Source/v1',databaseId+'\n'+token),
    order:mac(hmacKey,'SyriacPlatform/D1Fixture/Order/v1',databaseId+'\n'+orderId),
    observedAt:now(),state:p.status==='CANCELLED'?'CANCELLED_TEST':'ACKNOWLEDGED_TEST',testOnly:true};
  const signature=sign('sha256',evidenceBytes(evidence),{key:privateKey,dsaEncoding:'ieee-p1363'}).toString('hex');
  return {evidence,signature};
}
function privateFile(path){
  const s=lstatSync(path);if(!s.isFile()||s.uid!==process.getuid()||(s.mode&0o077)!==0||s.nlink!==1)
    throw new Error('private regular file required');
}
function issuerStore(dir,prepare){
  const stat=lstatSync(dir);
  if(!stat.isDirectory()||stat.uid!==process.getuid()||(stat.mode&0o077)!==0)
    throw new Error('private directory required');
  const path=join(dir,'d1-test-issuer.pkcs8');
  if(!existsSync(path)){
    if(!prepare)throw new Error('prepare key first');
    const {privateKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    writeFileSync(path,privateKey.export({format:'der',type:'pkcs8'}),{flag:'wx',mode:0o600});
  }
  privateFile(path);
  return createPrivateKey({key:readFileSync(path),format:'der',type:'pkcs8'});
}
async function readInputs(){
  if(process.stdin.isTTY)throw new Error('use hidden shell wrapper');
  const chunks=[];let size=0;
  for await(const c of process.stdin){size+=c.length;if(size>4400)throw new Error('input limit');chunks.push(c);}
  const p=new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)).split('\n');
  if(p.length!==4||p[3]!=='')throw new Error('invalid inputs');
  return {challenge:p[0],orderId:p[1],token:p[2]};
}
async function main(){
  const mode=process.argv[2];
  if(process.argv.length!==3||!['prepare','export'].includes(mode))throw new Error('invalid mode');
  process.umask(0o077);
  const dir=join(homedir(),'.syriacplatform-commerce-fixture');
  const privateKey=issuerStore(dir,mode==='prepare');
  if(mode==='prepare'){
    const pub=createPublicKey(privateKey).export({format:'der',type:'spki'});
    console.log('ISSUER_PUBLIC_SPKI='+pub.toString('hex'));
    return;
  }
  const input=await readInputs();
  const keyPath=join(dir,'fixture-hmac.key'),dbPath=join(dir,'fixture-receipts.sqlite');
  privateFile(keyPath);privateFile(dbPath);
  const hmacKey=readFileSync(keyPath),receiptDb=new DatabaseSync(dbPath,{readOnly:true});
  try{
    const {lookup}=await createFixtureTransport();
    console.log(JSON.stringify(await exportEvidence({...input,privateKey,hmacKey,receiptDb,lookup})));
  }finally{receiptDb.close();hmacKey.fill(0);}
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  main().catch(()=>{console.error('D1 TEST EVIDENCE STOPPED / NO PROOF EXPORTED');process.exitCode=2;});
}
