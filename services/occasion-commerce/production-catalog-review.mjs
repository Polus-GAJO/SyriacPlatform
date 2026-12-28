// Offline verifier for publisher-authenticated catalog history. No networking,
// deployment, R2 signer, entitlement authority, checkout or production startup.
import {createHash,createPublicKey,verify} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {exact,identifier} from './scope.mjs';

const verifiedReviews=new WeakSet();
const verifiedProductionReviews=new WeakSet();
// Only an actual verified snapshot, never a client-supplied lookalike.
export const isVerifiedSandboxCatalogReview=value=>verifiedReviews.has(value)&&value.catalog.channel==='SANDBOX';
// Only the fixed real production pin can create this brand. It still grants
// no download; independent publication and installation admission are required.
export const isVerifiedProductionCatalogReview=value=>verifiedProductionReviews.has(value);

const maxPayload=2*1024*1024, maxHistory=64, maxHistoryBytes=32*1024*1024;
const maxEntries=2048, maxRetained=10000;
const keyIdPattern=/^[A-Za-z0-9_-]{1,64}$/;
const hashPattern=/^sha256:[a-f0-9]{64}$/;
const productionKeyId='occasion-production-publisher-v1';
const productionSpkiDigest='sha256:65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc';
const check=(ok,message)=>{if(!ok)throw Error(message);};
const hash=b=>'sha256:'+createHash('sha256').update(b).digest('hex');
const digest=v=>typeof v==='string'&&hashPattern.test(v);
const positive=v=>Number.isSafeInteger(v)&&v>0;
const nonnegative=v=>Number.isSafeInteger(v)&&v>=0;
const string=v=>typeof v==='string'&&v.isWellFormed();
const notBlank=v=>string(v)&&v.trim().length>0;
const strictText=v=>notBlank(v)&&v===v.trim();
const optionalId=v=>v==null||identifier(v);
const previewId=v=>/^org\.syriacplatform\.(?:preview|sandbox)\./i.test(v);

function shape(v,required,optional=[]){
  const allowed=new Set([...required,...optional]);
  return v!==null&&typeof v==='object'&&!Array.isArray(v)&&
    required.every(k=>Object.hasOwn(v,k))&&Object.keys(v).every(k=>allowed.has(k));
}
function freeze(value){
  if(value&&typeof value==='object'){
    for(const child of Object.values(value))freeze(child);
    Object.freeze(value);
  }
  return value;
}
function unique(values){check(new Set(values).size===values.length,'Duplicate catalog identity.');}
function publicKey(spki){
  check(Buffer.isBuffer(spki)&&spki.length===91,'Expected canonical P-256 SPKI.');
  const key=createPublicKey({key:spki,format:'der',type:'spki'});
  check(key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails.namedCurve==='prime256v1'&&
    key.export({format:'der',type:'spki'}).equals(spki),'Expected canonical P-256 SPKI.');
  return key;
}

export function readProductionPublisherPinCandidate(){
  const pin=JSON.parse(readFileSync(new URL('./production-publisher-pin.json',import.meta.url),'utf8'));
  check(exact(pin,['kind','channel','keyId','algorithm','publicKeySpkiHex','spkiSha256','productionTrustEnabled'])&&
    pin.kind==='PRODUCTION_CONTENT_PUBLISHER_PUBLIC_PIN_CANDIDATE'&&pin.channel==='PRODUCTION'&&
    pin.keyId===productionKeyId&&pin.algorithm==='ECDSA_P256_SHA256_DER'&&pin.productionTrustEnabled===false&&
    typeof pin.publicKeySpkiHex==='string'&&/^[a-f0-9]{182}$/.test(pin.publicKeySpkiHex)&&
    pin.spkiSha256===productionSpkiDigest,'Unexpected production publisher pin candidate.');
  const spki=Buffer.from(pin.publicKeySpkiHex,'hex');
  check(hash(spki)===productionSpkiDigest,'Production publisher SPKI digest mismatch.');
  publicKey(spki);
  return Object.freeze(pin);
}

/** Exact contract shared with the Kotlin remoteCatalogSigningInput. */
export function catalogSigningInput(channel,keyId,payload){
  check(['SANDBOX','PRODUCTION'].includes(channel)&&typeof keyId==='string'&&keyIdPattern.test(keyId)&&
    Buffer.isBuffer(payload)&&payload.length>0&&payload.length<=maxPayload,'Invalid catalog signing input.');
  return Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\n'+channel+'\n'+keyId+'\n','ascii'),payload]);
}

function revisionValid(r){
  return exact(r,['packageId','occasionId','contentVersion'])&&identifier(r.packageId)&&
    positive(r.occasionId)&&digest(r.contentVersion);
}
const sameRevision=(a,b)=>a.packageId===b.packageId&&a.occasionId===b.occasionId&&a.contentVersion===b.contentVersion;
const sameArtifact=(a,b)=>a.format===b.format&&a.archiveSha256===b.archiveSha256&&
  a.downloadSizeBytes===b.downloadSizeBytes&&a.installedSizeBytes===b.installedSizeBytes;
const sameCompatibility=(a,b)=>a.targetSchemaVersion===b.targetSchemaVersion&&a.minimumCoreVersion===b.minimumCoreVersion;
const sameBytes=(a,b)=>sameRevision(a.revision,b.revision)&&sameArtifact(a.artifact,b.artifact)&&sameCompatibility(a.compatibility,b.compatibility);

function decodeCatalog(payload,channel){
  // Deliberately restrict this new offline publisher pipeline to the exact
  // compact JSON encoding emitted by JSON.stringify (not RFC 8785). This
  // rejects duplicate names/escaped aliases, ambiguous numbers, BOM and
  // trailing data even if a signer accidentally signed such a payload.
  // It is a safe subset of the existing Kotlin signed catalog contract.
  const source=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(payload);
  const c=JSON.parse(source);
  check(JSON.stringify(c)===source,'Catalog payload is not the required compact JSON encoding.');
  check(exact(c,['schemaVersion','channel','catalogSequence','entries'])&&c.schemaVersion===1&&
    c.channel===channel&&positive(c.catalogSequence)&&Array.isArray(c.entries)&&c.entries.length<=maxEntries,'Invalid catalog payload.');
  for(const e of c.entries){
    check(shape(e,['revision','entitlementId','title','displayOrder','releaseNumber','artifact','compatibility','accessType','availability'],
      ['description','androidProductId','iosProductId'])&&revisionValid(e.revision)&&
      (channel!=='PRODUCTION'||!previewId(e.revision.packageId))&&
      identifier(e.entitlementId)&&notBlank(e.title)&&nonnegative(e.displayOrder)&&positive(e.releaseNumber)&&
      (e.description==null||string(e.description))&&optionalId(e.androidProductId)&&optionalId(e.iosProductId)&&
      ['FREE','PAID'].includes(e.accessType)&&['AVAILABLE','WITHDRAWN'].includes(e.availability)&&
      (e.accessType!=='PAID'||e.androidProductId!=null||e.iosProductId!=null),'Invalid catalog entry.');
    check(exact(e.artifact,['format','archiveSha256','downloadSizeBytes','installedSizeBytes'])&&
      e.artifact.format==='ZIP'&&digest(e.artifact.archiveSha256)&&positive(e.artifact.downloadSizeBytes)&&
      positive(e.artifact.installedSizeBytes),'Invalid catalog artifact.');
    check(exact(e.compatibility,['targetSchemaVersion','minimumCoreVersion'])&&
      strictText(e.compatibility.targetSchemaVersion)&&strictText(e.compatibility.minimumCoreVersion),'Invalid catalog compatibility.');
  }
  for(const select of [e=>e.revision.packageId,e=>e.revision.occasionId,e=>e.entitlementId,e=>e.displayOrder,
    e=>e.androidProductId,e=>e.iosProductId])unique(c.entries.map(select).filter(v=>v!=null));
  return freeze(c);
}

/** Shape check only, prior to touching the offline publisher. No trust or
 * authorization is implied by an unsigned payload. */
export function validateUnsignedFirstProductionPayload(payload){
  check(Buffer.isBuffer(payload)&&payload.length>0&&payload.length<=maxPayload,'Invalid signing payload size.');
  const c=decodeCatalog(payload,'PRODUCTION');
  check(c.catalogSequence===1&&c.entries.length>0,'Expected first production catalog.');
  return c;
}

function successor(old,e){
  check(old.revision.packageId===e.revision.packageId&&old.revision.occasionId===e.revision.occasionId&&
    old.entitlementId===e.entitlementId,'Retained catalog identity remapped.');
  check((old.androidProductId==null||old.androidProductId===e.androidProductId)&&
    (old.iosProductId==null||old.iosProductId===e.iosProductId)&&old.accessType===e.accessType&&
    e.releaseNumber>=old.releaseNumber,'Retained product, access or release changed invalidly.');
  if(old.releaseNumber===e.releaseNumber||sameRevision(old.revision,e.revision)||
    old.artifact.archiveSha256===e.artifact.archiveSha256)
    check(sameBytes(old,e),'Retained release, content fingerprint or archive changed bytes.');
}

/** Pure verifier with explicitly provided trusted pins, for shared contract
 * tests and offline tooling only. Live production callers must use a pinned
 * production owner, not accept key or sequence-floor arguments from clients.
 * History and floor are supplied by an independent trusted source; this module
 * is not durable storage or independent freshness proof. */
export function verifySignedCatalogHistory({channel,keyId,spki,initialSequence,minimumCurrentSequence,envelopes}){
  check(['SANDBOX','PRODUCTION'].includes(channel)&&typeof keyId==='string'&&keyIdPattern.test(keyId)&&
    positive(initialSequence)&&positive(minimumCurrentSequence)&&minimumCurrentSequence>=initialSequence&&
    Array.isArray(envelopes)&&envelopes.length>=1&&envelopes.length<=maxHistory,'Invalid trusted catalog history configuration.');
  const key=publicKey(spki);
  const byId=new Map(),byPackage=new Map(),byEntitlement=new Map(),byAndroid=new Map(),byIos=new Map(),
    byContent=new Map(),byArchive=new Map();
  let previous=null,total=8;
  for(const env of envelopes){
    check(exact(env,['keyId','payload','signature'])&&env.keyId===keyId&&Buffer.isBuffer(env.payload)&&
      env.payload.length>0&&env.payload.length<=maxPayload&&Buffer.isBuffer(env.signature)&&
      env.signature.length>=8&&env.signature.length<=80,'Invalid signed catalog envelope.');
    total+=env.payload.length+env.signature.length+keyId.length+12;
    check(total<=maxHistoryBytes,'Catalog history capacity exceeded.');
    const payload=Buffer.from(env.payload),signature=Buffer.from(env.signature);
    check(verify('sha256',catalogSigningInput(channel,keyId,payload),key,signature),'Catalog signature verification failed.');
    const c=decodeCatalog(payload,channel);
    check(c.catalogSequence===(previous===null?initialSequence:previous.catalogSequence+1),'Catalog sequence gap or rollback.');
    for(const e of c.entries){
      const id=e.revision.occasionId,contentKey=id+':'+e.revision.contentVersion,archiveKey=id+':'+e.artifact.archiveSha256;
      for(const old of [byId.get(id),byPackage.get(e.revision.packageId),byEntitlement.get(e.entitlementId),
        byAndroid.get(e.androidProductId),byIos.get(e.iosProductId)].filter(Boolean))successor(old,e);
      for(const old of [byContent.get(contentKey),byArchive.get(archiveKey)].filter(Boolean))
        check(sameBytes(old,e),'Previously verified content/archive changed bytes.');
      byId.set(id,e);byPackage.set(e.revision.packageId,e);byEntitlement.set(e.entitlementId,e);
      if(e.androidProductId!=null)byAndroid.set(e.androidProductId,e);
      if(e.iosProductId!=null)byIos.set(e.iosProductId,e);
      byContent.set(contentKey,e);byArchive.set(archiveKey,e);
      check(byId.size<=maxRetained&&byContent.size<=maxRetained&&byArchive.size<=maxRetained,'Retained catalog history capacity exceeded.');
    }
    previous=c;
  }
  check(previous.catalogSequence>=minimumCurrentSequence,'Catalog below the trusted current sequence.');
  const catalog=previous;
  // A free selection descriptor is metadata only. No link/delivery or
  // authorization. Paid/withdrawn/stale/unknown requests return null.
  function freeTarget(request){
    if(!exact(request,['channel','catalogSequence','revision','entitlementId','releaseNumber','archiveSha256'])||
      request.channel!==channel||request.catalogSequence!==catalog.catalogSequence||!revisionValid(request.revision)||
      !identifier(request.entitlementId)||!positive(request.releaseNumber)||!digest(request.archiveSha256))return null;
    const e=catalog.entries.find(e=>e.revision.occasionId===request.revision.occasionId);
    if(!e||e.accessType!=='FREE'||e.availability!=='AVAILABLE'||!sameRevision(e.revision,request.revision)||
      e.entitlementId!==request.entitlementId||e.releaseNumber!==request.releaseNumber||
      e.artifact.archiveSha256!==request.archiveSha256)return null;
    return freeze({channel,catalogSequence:catalog.catalogSequence,revision:e.revision,entitlementId:e.entitlementId,
      releaseNumber:e.releaseNumber,artifact:e.artifact,grantsDownload:false});
  }
  // Keep every historical Android paid identity even after omission.
  // Options are separately reviewed store configuration, not signed prices.
  const retainedAndroidPaid=freeze([...byId.values()]
    .filter(e=>e.accessType==='PAID'&&e.androidProductId!=null)
    .map(e=>({occasionId:e.revision.occasionId,packageId:e.revision.packageId,
      entitlementId:e.entitlementId,productId:e.androidProductId})));
  const reviewed=Object.freeze({catalog,freeTarget,retainedAndroidPaid,grantsDownload:false});
  verifiedReviews.add(reviewed);
  return reviewed;
}

/** Real backed-up publisher public key; still a review-only entry point.
 * No service route, credentials, signing, or production authorization. */
export function verifyProductionCatalogReview({initialSequence,minimumCurrentSequence,envelopes}){
  check(initialSequence===1,'Production history must begin at sequence one.');
  const pin=readProductionPublisherPinCandidate();
  const reviewed=verifySignedCatalogHistory({channel:'PRODUCTION',keyId:pin.keyId,
    spki:Buffer.from(pin.publicKeySpkiHex,'hex'),initialSequence,minimumCurrentSequence,envelopes});
  const result=Object.freeze({...reviewed,kind:'AUTHENTICATED_PRODUCTION_CATALOG_REVIEW_ONLY',productionTrustEnabled:false});
  verifiedProductionReviews.add(result);
  return result;
}
