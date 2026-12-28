import {SQL} from './commerce-sql.mjs';
// Internal Google Play paid-download authority. Not deployed or an HTTP handler.
// currentCatalog() must return the server's current authenticated, anti-rollback
// catalog (not a client payload). No acknowledgement, entitlement signing or upload.
import {createHash,createHmac,randomBytes,verify} from 'node:crypto';
import {channels,canonicalScope,exact,fields,identifier,nonceValid,positiveLong,sameScope} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {isVerifiedGoogleObservation,isProductionPurchaseReader} from './google-play-read.mjs';
import {isProductionPaidPolicy} from './production-paid-policy.mjs';
import {isProductionOccasionLedger} from './occasion-ledger.mjs';

const digest=v=>createHash('sha256').update(v).digest('hex');
const sha=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const targetKeys=['channel','catalogSequence','revision','entitlementId','releaseNumber','archiveSha256'];
const revisionKeys=['packageId','occasionId','contentVersion'];
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const decimal=v=>{if(typeof v!=='string')throw Error('Expected decimal string');return positiveLong(v);};
const ttl=120;
export function canonicalTarget(t,channel) {
  if(!exact(t,targetKeys)||t.channel!==channel||!channels.includes(channel)||!exact(t.revision,revisionKeys)||
    !identifier(t.revision.packageId)||!identifier(t.entitlementId)||!sha(t.revision.contentVersion)||!sha(t.archiveSha256))
    throw Error('Invalid download target');
  return Object.freeze({channel,catalogSequence:decimal(t.catalogSequence),
    revision:Object.freeze({packageId:t.revision.packageId,occasionId:decimal(t.revision.occasionId),contentVersion:t.revision.contentVersion}),
    entitlementId:t.entitlementId,releaseNumber:decimal(t.releaseNumber),archiveSha256:t.archiveSha256});
}
export const targetParts=t=>[t.channel,t.catalogSequence,t.revision.packageId,t.revision.occasionId,t.revision.contentVersion,
  t.entitlementId,t.releaseNumber,t.archiveSha256];
const sameTarget=(a,b)=>targetParts(a).every((v,i)=>v===targetParts(b)[i]);
export function downloadRequestInput(scope,target,challenge,nonce,tokenHash) {
  const s=canonicalScope(scope,scope?.channel),t=canonicalTarget(target,s.channel);
  if(s.store!=='GOOGLE_PLAY'||t.revision.packageId!==s.packageId||t.revision.occasionId!==s.occasionId||
    t.entitlementId!==s.entitlementId||![challenge,nonce,tokenHash].every(nonceValid))throw Error('Scope or proof mismatch');
  return Buffer.from(['SyriacPlatform/Occasions/DownloadRequest/v1',...fields.map(k=>s[k]),...targetParts(t),
    challenge,nonce,tokenHash].join('\n'),'ascii');
}

export function selectPaidOccasionTarget(catalog,target,resolver,fingerprint) {
  if(catalog?.schemaVersion!==1||catalog.channel!==target.channel||
    positiveLong(catalog.catalogSequence)!==target.catalogSequence||!Array.isArray(catalog.entries)||catalog.entries.length>2048)
    throw Error('Stale catalog target');
  const matching=catalog.entries.filter(e=>positiveLong(e.revision.occasionId)===target.revision.occasionId);
  if(matching.length!==1)throw Error('Unknown target');
  const e=matching[0],a=e.artifact;
  const actual=canonicalTarget({channel:catalog.channel,catalogSequence:positiveLong(catalog.catalogSequence),
    revision:{packageId:e.revision.packageId,occasionId:positiveLong(e.revision.occasionId),contentVersion:e.revision.contentVersion},
    entitlementId:e.entitlementId,releaseNumber:positiveLong(e.releaseNumber),archiveSha256:a?.archiveSha256},catalog.channel);
  if(!sameTarget(actual,target)||e.accessType!=='PAID'||e.availability!=='AVAILABLE'||a?.format!=='ZIP')
    throw Error('Target unavailable');
  const bytes=positiveLong(a.downloadSizeBytes),installed=positiveLong(a.installedSizeBytes);
  if(BigInt(bytes)<22n||BigInt(bytes)>2147483648n||BigInt(installed)>17179869184n)throw Error('Artifact limit');
  const route=resolver.resolve({occasionId:target.revision.occasionId,installationKeyFingerprint:fingerprint,operation:'RECHECK'});
  const scope=canonicalScope(route?.scope,target.channel);
  if(scope.store!=='GOOGLE_PLAY'||scope.installationKeyFingerprint!==fingerprint||
    scope.occasionId!==target.revision.occasionId||scope.packageId!==target.revision.packageId||
    scope.entitlementId!==target.entitlementId||scope.productId!==e.androidProductId)throw Error('Reviewed mapping mismatch');
  return {scope,bytes,installed,artifact:a,purchaseOptionId:route.purchaseOptionId};
}
const refuse=()=>Object.freeze({status:'DOWNLOAD_REFUSED',grant:null});
const check=(rows,n)=>{if(!Array.isArray(rows)||rows.length!==n||rows.some(r=>r?.success!==true))throw Error('Challenge storage');return rows;};

// Separate domain/table from checkout/reconciliation. A grant is bound to
// the exact revision, catalog sequence, protected key, nonce and opaque token.
export function createPaidDownloadGate(config) {
  if(config?.channel!=='SANDBOX')throw Error('Production paid download requires reviewed policy');
  return createGate(config,null,null);
}
export function createProductionPaidDownloadGate({policy,db,reader,ledger,r2,installationAdmitted,now}={}){
  if(!isProductionPaidPolicy(policy)||!isProductionOccasionLedger(ledger,policy,db)||!isProductionPurchaseReader(reader,policy)||
    r2?.accountId!==policy.accountId||r2?.bucket!==policy.bucket||typeof installationAdmitted!=='function')
    throw Error('Production paid download disabled');
  return createGate({channel:'PRODUCTION',db,resolver:policy.resolver,currentCatalog:()=>policy.review.catalog,
    reader,ledger,r2,enableRestoredDownloads:true,now},policy,installationAdmitted);
}
function createGate({channel,db,resolver,currentCatalog,reader,ledger,r2,enableRestoredDownloads=false,now=()=>Math.floor(Date.now()/1000)},policy,installationAdmitted) {
  if(!channels.includes(channel)||typeof db?.prepare!=='function'||typeof db?.batch!=='function'||
    typeof resolver?.resolve!=='function'||typeof currentCatalog!=='function'||typeof reader?.read!=='function'||
    typeof ledger?.record!=='function'||typeof ledger?.readDownloadDecision!=='function')throw Error('Invalid download config');
  if(typeof enableRestoredDownloads!=='boolean'||(enableRestoredDownloads&&(
    (!policy&&(channel!=='SANDBOX'||r2?.bucket!=='syriacplatform-sandbox'))||ledger.restoreEntitlementsEnabled!==true||
    typeof reader.locateRestoreSource!=='function'||typeof ledger.resolveDownloadSource!=='function'||
    typeof ledger.readRestoredDecision!=='function')))throw Error('Invalid restored download configuration');
  const presign=createExactR2Signer(r2);
  const q=(sql,...args)=>db.prepare(sql).bind(...args);
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<0||t>253402300679)throw Error('Invalid clock');return t;};
  function resolve(request) {
    const target=canonicalTarget(request.target,channel),{key,fingerprint}=keyInfo(request.publicKeySpki);
    if(!nonceValid(request.requestNonce))throw Error('Invalid nonce');
    const selected=selectPaidOccasionTarget(currentCatalog(),target,resolver,fingerprint);
    if(policy?(!policy.acceptsScope(selected.scope)||!policy.permitsArchive(target,selected.artifact)):
      enableRestoredDownloads&&selected.scope.storeAppId!=='org.syriacplatform.sandbox.commerce')throw Error('Wrong restore app or unverified archive');
    return {target,key,fingerprint,...selected};
  }
  const admitted=async selected=>!policy||await installationAdmitted(Object.freeze({
    channel,storeAppId:selected.scope.storeAppId,installationKeyFingerprint:selected.fingerprint
  }))===true;
  return Object.freeze({
    async initialize(){if(policy)await ledger.checkMode();check(await db.batch([q(SQL.downloadChallengeSchema),
      q(SQL.downloadChallengeIndex)]),2);},
    async issue(request) {
      try {
        if(!exact(request,['target','publicKeySpki','requestNonce','tokenHash'])||!nonceValid(request.tokenHash))return null;
        const selected=resolve(request),{scope,target}=selected;
        if(policy)await ledger.checkMode();
        if(!await admitted(selected))return null;
        const t=seconds(),challenge=randomBytes(32).toString('hex');
        const bytes=downloadRequestInput(scope,target,challenge,request.requestNonce,request.tokenHash);
        const rows=check(await db.batch([q(SQL.downloadExpire,t),
          q(SQL.downloadIssue,
          digest(challenge),digest(bytes),t+ttl)]),2);
        return rows[1].meta?.changes===1?Object.freeze({challenge,expiresAt:t+ttl}):null;
      }catch{return null;}
    },
    async submit(request) {
      try {
        if(!exact(request,['target','publicKeySpki','requestNonce','challenge','token','signature'])||
          !nonceValid(request.challenge)||!tokenValid(request.token)||typeof request.signature!=='string'||
          !/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature))return refuse();
        const selected=resolve(request),{scope,target,key,fingerprint}=selected;
        const message=downloadRequestInput(scope,target,request.challenge,request.requestNonce,digest(request.token));
        if(!verify('sha256',message,key,Buffer.from(request.signature,'hex')))return refuse();
        if(policy)await ledger.checkMode();
        const startedAt=seconds();
        const consumed=check(await db.batch([q(SQL.downloadConsume,digest(request.challenge),digest(message),startedAt)]),1);
        if(consumed[0].meta?.changes!==1||!await admitted(selected))return refuse();
        let purchaseScope=scope,sourceId=null;
        if(enableRestoredDownloads){
          const candidate=reader.locateRestoreSource({occasionId:scope.occasionId,
            installationKeyFingerprint:fingerprint,operation:'RECHECK',token:request.token});
          if(!nonceValid(candidate?.sourceId)||!sameScope(scope,candidate.scope))return refuse();
          sourceId=candidate.sourceId;
          purchaseScope=await ledger.resolveDownloadSource(scope,sourceId);
          if(!purchaseScope)return refuse();
        }
        const read=await reader.read({occasionId:purchaseScope.occasionId,
          installationKeyFingerprint:purchaseScope.installationKeyFingerprint,operation:'RECHECK',token:request.token});
        const e=read?.evidence;
        if(!isVerifiedGoogleObservation(e)||e.state!==read.state||!sameScope(purchaseScope,e.scope)||
          (sourceId!==null&&e.sourceId!==sourceId))return refuse();
        // Record terminal revocation even when the catalog changed while reading.
        if(['CANCELLED','REFUNDED'].includes(e.state)){await ledger.record(e);return refuse();}
        if(e.state!=='PURCHASED_ACKNOWLEDGED')return refuse();
        // This path cannot create a receipt or acknowledge. The exact source
        // and aggregate must already be durably owned on the primary.
        const decision=sameScope(scope,purchaseScope)?await ledger.readDownloadDecision(e):
          await ledger.readRestoredDecision(e,scope);
        if(decision?.check!=='CONFIRMED_OWNED'||!sameScope(scope,decision.scope))return refuse();
        const latest=selectPaidOccasionTarget(currentCatalog(),target,resolver,fingerprint);
        if(!sameScope(scope,latest.scope)||latest.bytes!==selected.bytes||latest.installed!==selected.installed)return refuse();
        if(policy&&(!policy.permitsArchive(target,latest.artifact)||!await admitted(selected)))return refuse();
        const issuedAt=seconds();
        if(enableRestoredDownloads&&(issuedAt<startedAt||issuedAt-startedAt>60))return refuse();
        const url=presign(target,issuedAt);
        return Object.freeze({status:'DOWNLOAD_GRANTED',grant:Object.freeze({schemaVersion:1,target,
          installationKeyFingerprint:fingerprint,requestNonce:request.requestNonce,url,
          expiresAt:new Date((issuedAt+ttl)*1000).toISOString(),expiresInSeconds:ttl})});
      }catch{return refuse();} // never echo errors, tokens, signing keys or URLs on refusal
    }
  });
}

// Bucket/path are server configuration + exact immutable content hash; no
// client URLs, arbitrary object keys or external writes. Separate read-only
// R2 credential/bucket per environment; credential provisioning is not included.
export function createExactR2Signer({accountId,bucket,accessKeyId,secretAccessKey}={}) {
  if(!/^[a-f0-9]{32}$/.test(accountId??'')||!/^([a-z0-9][a-z0-9-]{1,61}[a-z0-9])$/.test(bucket??'')||
    !/^[a-f0-9]{32}$/.test(accessKeyId??'')||!(/^[a-f0-9]{64}$/).test(secretAccessKey??''))throw Error('Invalid R2 configuration');
  const host=accountId+'.r2.cloudflarestorage.com';
  const hmac=(k,v)=>createHmac('sha256',k).update(v).digest();
  return (raw,t)=>{
    const target=canonicalTarget(raw,raw?.channel);
    const path='/'+bucket+'/occasion-'+target.revision.occasionId+'-'+target.archiveSha256.slice(7)+'.zip';
    const stamp=new Date(t*1000).toISOString().replace(/[-:]|\.\d{3}/g,''),day=stamp.slice(0,8);
    const scope=day+'/auto/s3/aws4_request';
    const query='X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential='+encodeURIComponent(accessKeyId+'/'+scope)+
      '&X-Amz-Date='+stamp+'&X-Amz-Expires='+ttl+'&X-Amz-SignedHeaders=host';
    const canonical=['GET',path,query,'host:'+host,'','host','UNSIGNED-PAYLOAD'].join('\n');
    const message=['AWS4-HMAC-SHA256',stamp,scope,digest(canonical)].join('\n');
    const keys=[Buffer.from('AWS4'+secretAccessKey)];
    try{for(const v of [day,'auto','s3','aws4_request',message])keys.push(hmac(keys.at(-1),v));
      return 'https://'+host+path+'?'+query+'&X-Amz-Signature='+keys.at(-1).toString('hex');}
    finally{keys.forEach(k=>k.fill(0));}
  };
}
