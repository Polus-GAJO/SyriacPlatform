// Isolated, immutable single-installation integration candidate. No listener,
// deployment, production configuration, credentials or automatic activation.
import {createHash,createPrivateKey,createPublicKey,verify,sign} from 'node:crypto';
import {createGooglePlayOccasionResolver} from './catalog-binding.mjs';
import {createGooglePlayPurchaseReader} from './google-play-read.mjs';
import {createOccasionLedger} from './occasion-ledger.mjs';
import {createGooglePlayPurchaseReconciler} from './reconcile-purchase.mjs';
import {createInstallationRequestGate,keyInfo} from './installation-request.mjs';
import {createPaidDownloadGate} from './paid-download.mjs';
import {createCommerceHttpBoundary} from './http-boundary.mjs';
import {exact,sameScope,nonceValid} from './scope.mjs';

export const sandboxApp='org.syriacplatform.sandbox.commerce';
export const sandboxBinding=Object.freeze({
  occasionId:990012,packageId:'org.syriacplatform.sandbox.library.990012',
  entitlementId:'sandbox-library-990012',productId:'fixture_library_990012',
  purchaseOptionId:'fixture-library-buy'
});
const sha=v=>createHash('sha256').update(v).digest('hex');
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[0-9a-f]+$/.test(v);
const keyIdValid=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,64}$/.test(v);
const contentHash=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const requireTest=(value)=>{if(!value)throw Error('Sandbox authority configuration refused');};

// The host supplies an independently reviewed exact payload digest and publisher
// SPKI, not a client's catalog. Require this fixture's canonical UTF-8 JSON
// representation (also excludes duplicate members, whitespace/escape aliases).
// No catalog update or production path in this one-run integration authority.
function openCatalog({payload,payloadSha256,signature,publisherSpki,publisherKeyId}) {
  requireTest(Buffer.isBuffer(payload)&&payload.length>0&&payload.length<=16384&&
    hex(payloadSha256,64)&&sha(payload)===payloadSha256&&
    Buffer.isBuffer(signature)&&signature.length>=8&&signature.length<=80&&keyIdValid(publisherKeyId));
  const {key}=keyInfo(publisherSpki);
  const bytes=Buffer.from(payload);
  requireTest(verify('sha256',Buffer.concat([Buffer.from(
    'SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+publisherKeyId+'\n','ascii'),bytes]),key,signature));
  const text=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(bytes),cat=JSON.parse(text);
  requireTest(JSON.stringify(cat)===text&&exact(cat,['schemaVersion','channel','catalogSequence','entries'])&&
    cat.schemaVersion===1&&cat.channel==='SANDBOX'&&cat.catalogSequence===1&&
    Array.isArray(cat.entries)&&cat.entries.length===2);
  for(const [i,e] of cat.entries.entries()) {
    const id=990011+i,paid=i===1;
    const fields=['revision','entitlementId','title','displayOrder','releaseNumber','artifact','compatibility','accessType','availability'];
    if(paid) fields.push('androidProductId');
    requireTest(exact(e,fields)&&exact(e.revision,['packageId','occasionId','contentVersion'])&&
      e.revision.occasionId===id&&e.revision.packageId==='org.syriacplatform.sandbox.library.'+id&&
      contentHash(e.revision.contentVersion)&&e.entitlementId==='sandbox-library-'+id&&
      e.title===(paid?'Paid network test rite':'Free network test rite')&&e.displayOrder===id&&e.releaseNumber===1&&
      e.accessType===(paid?'PAID':'FREE')&&e.availability==='AVAILABLE'&&
      (!paid||e.androidProductId===sandboxBinding.productId)&&
      exact(e.artifact,['format','archiveSha256','downloadSizeBytes','installedSizeBytes'])&&
      e.artifact.format==='ZIP'&&contentHash(e.artifact.archiveSha256)&&
      Number.isSafeInteger(e.artifact.downloadSizeBytes)&&e.artifact.downloadSizeBytes>=22&&e.artifact.downloadSizeBytes<=65536&&
      Number.isSafeInteger(e.artifact.installedSizeBytes)&&e.artifact.installedSizeBytes>0&&e.artifact.installedSizeBytes<=65536&&
      exact(e.compatibility,['targetSchemaVersion','minimumCoreVersion'])&&
      e.compatibility.targetSchemaVersion==='1.0'&&e.compatibility.minimumCoreVersion==='1.0.0');
  }
  requireTest(cat.entries[0].artifact.archiveSha256!==cat.entries[1].artifact.archiveSha256);
  return cat; // private parsed copy, not exported or refreshed from the request
}

const fixtureTable='occasion_commerce_v1_sandbox_authority_pin';
function checkRows(rows,count){
  requireTest(Array.isArray(rows)&&rows.length===count&&rows.every(x=>x?.success===true&&Array.isArray(x.results)));
  return rows;
}

/** Trusted initializer. It accepts one independently enrolled P-256 public
 * key and one exact signed synthetic catalog. The same dedicated D1 primary
 * must be retained; operator must check its ID before wiring a remote adapter.
 * admit MUST be a trusted host admission/budget implementation. No default.
 * Acknowledgement defaults OFF and may only be enabled for the approved test.
 * fetchImpl/getAccessToken are explicitly supplied by the host. */
export async function createSandboxCommerceAuthority({
  authorityHost,db,catalog,approvedInstallationSpki,keyId,privateKey,sourceKey,r2,
  getAccessToken,fetchImpl,admit,acknowledgementEnabled=false,now=()=>Math.floor(Date.now()/1000)
}) {
  requireTest(typeof db?.prepare==='function'&&typeof db?.batch==='function'&&
    typeof admit==='function'&&typeof getAccessToken==='function'&&typeof fetchImpl==='function'&&typeof now==='function'&&
    typeof acknowledgementEnabled==='boolean'&&keyIdValid(keyId)&&Buffer.isBuffer(sourceKey)&&sourceKey.length===32&&
    typeof authorityHost==='string'&&/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/.test(authorityHost)&&
    r2?.bucket==='syriacplatform-sandbox');
  const accepted=openCatalog(catalog),installation=keyInfo(approvedInstallationSpki);
  const decisionKey=privateKey?.type==='private'?privateKey:createPrivateKey(privateKey);
  requireTest(decisionKey.type==='private'&&decisionKey.asymmetricKeyType==='ec'&&
    decisionKey.asymmetricKeyDetails?.namedCurve==='prime256v1');
  const decisionSpki=createPublicKey(decisionKey).export({type:'spki',format:'der'}).toString('hex');
  requireTest(decisionSpki!==catalog.publisherSpki&&decisionSpki!==approvedInstallationSpki&&
    catalog.publisherSpki!==approvedInstallationSpki);
  // Pin all stable identity/trust inputs across cold starts. Source key changes
  // would hide earlier token bindings; a fresh DB or resetting its rows is NOT
  // a migration. Credential rotation for the same read-only R2 bucket is allowed.
  const pin=sha(JSON.stringify([sandboxApp,sandboxBinding,authorityHost,catalog.payloadSha256,
    catalog.publisherSpki,catalog.publisherKeyId,installation.fingerprint,keyId,decisionSpki,
    sha(sourceKey),r2.accountId,r2.bucket]));
  const q=(sql,...params)=>db.prepare(sql).bind(...params);
  const base=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:sandboxApp,
    acceptedCatalog:accepted,retainedBindings:[sandboxBinding]});
  const resolver=Object.freeze({resolve(request){
    if(request?.installationKeyFingerprint!==installation.fingerprint)return null;
    return base.resolve(request);
  }});
  const allowed=resolver.resolve({occasionId:sandboxBinding.occasionId,
    installationKeyFingerprint:installation.fingerprint,operation:'CLAIM'}).scope;
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey,getAccessToken,fetchImpl});
  const ledger=createOccasionLedger({db,channel:'SANDBOX'});
  // Only the reconciler calls this, after two authoritative TEST reads and
  // the durable per-source acknowledgement reservation. Global test budget
  // is also durably consumed before contacting Google. No retry/release.
  const acknowledge=acknowledgementEnabled?async({scope,token})=>{
    if(!sameScope(scope,allowed)||!tokenValid(token))return;
    const auth=await getAccessToken();
    if(!tokenValid(auth))return;
    const rows=checkRows(await db.batch([q(
      `UPDATE ${fixtureTable} SET ack_attempted=1 WHERE singleton=1 AND config_hash=? AND ack_attempted=0`,pin)]),1);
    if(rows[0].meta?.changes!==1)return;
    const url='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+
      encodeURIComponent(sandboxApp)+'/purchases/products/'+encodeURIComponent(sandboxBinding.productId)+
      '/tokens/'+encodeURIComponent(token)+':acknowledge';
    const response=await fetchImpl(url,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{Authorization:'Bearer '+auth,'Content-Type':'application/json'},body:'{}'});
    try{await response.body?.cancel();}catch{}
    // No HTTP status, even 204, can grant a right. Reconciler independently re-reads.
  }:null;
  const reconcile=createGooglePlayPurchaseReconciler({reader,ledger,channel:'SANDBOX',keyId,
    privateKey:decisionKey,acknowledge});
  const purchaseGate=createInstallationRequestGate({channel:'SANDBOX',db,resolver,reconcile,now});
  const downloadGate=createPaidDownloadGate({channel:'SANDBOX',db,resolver,currentCatalog:()=>accepted,reader,ledger,r2,now});
  // The phone asks before displaying a quote AND before launch. This does
  // not reserve, acknowledge, establish rights or call Google. A signed
  // response binds the exact immutable configuration and fresh random nonce.
  const catalogDigest=catalog.payloadSha256;
  const fixtureReadiness=async request=>{
    if(!acknowledgementEnabled||!exact(request,['publicKeySpki','nonce','catalogSha256','signature'])||
      request.publicKeySpki!==approvedInstallationSpki||!nonceValid(request.nonce)||
      request.catalogSha256!==catalogDigest||typeof request.signature!=='string'||
      !/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature))return null;
    const payload=Buffer.from([sandboxApp,installation.fingerprint,catalogDigest,request.nonce].join('\n'),'ascii');
    const input=Buffer.concat([Buffer.from('SyriacPlatform/Occasions/FixtureReadyRequest/v1\n'),payload]);
    if(!verify('sha256',input,installation.key,Buffer.from(request.signature,'hex')))return null;
    const rows=checkRows(await db.batch([q(
      `SELECT config_hash,ack_attempted FROM ${fixtureTable} WHERE singleton=1`)]),1);
    if(rows[0].results.length!==1||rows[0].results[0].config_hash!==pin||rows[0].results[0].ack_attempted!==0)return null;
    const proof=Buffer.concat([Buffer.from('SyriacPlatform/Occasions/FixtureReadyResponse/v1\n'+keyId+'\n'),payload]);
    return {keyId,payload:payload.toString('hex'),signature:sign('sha256',proof,decisionKey).toString('hex')};
  };
  const handler=createCommerceHttpBoundary({authorityHost,purchaseGate,downloadGate,admit,fixtureReadiness});
  // Initialization completes before a handler can escape. A conflicting pin
  // is never overwritten, even when explicitly enabling acknowledgement later.
  const rows=checkRows(await db.batch([q(`CREATE TABLE IF NOT EXISTS ${fixtureTable}(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),config_hash TEXT NOT NULL,
    ack_attempted INTEGER NOT NULL CHECK(ack_attempted IN (0,1))) STRICT`),
    q(`INSERT OR IGNORE INTO ${fixtureTable}(singleton,config_hash,ack_attempted) VALUES (1,?,0)`,pin),
    q(`SELECT config_hash,ack_attempted FROM ${fixtureTable} WHERE singleton=1`)]),3);
  requireTest(rows[2].results.length===1&&rows[2].results[0].config_hash===pin&&
    [0,1].includes(rows[2].results[0].ack_attempted));
  await ledger.initialize();
  await purchaseGate.initialize();
  await downloadGate.initialize();
  return handler;
}
