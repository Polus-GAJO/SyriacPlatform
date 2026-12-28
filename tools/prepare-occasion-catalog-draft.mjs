// Local, unsigned review only. Reads the already verified author ZIPs.
// No upload, signing key, credentials, app registration or purchase.
import {createHash} from 'node:crypto';
import {readFileSync,lstatSync,mkdirSync,writeFileSync} from 'node:fs';
import {resolve,join,dirname} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {inflateRawSync} from 'node:zlib';
import {createGooglePlayOccasionResolver} from '../services/occasion-commerce/catalog-binding.mjs';

const ids=[370,379], sha=b=>'sha256:'+createHash('sha256').update(b).digest('hex');
const digestPattern=/^sha256:[a-f0-9]{64}$/;
const revisionPattern=/^[a-f0-9]{32}$/;
const maxMetadata=2*1024*1024;
const decoder=new TextDecoder('utf-8',{fatal:true});
function requireCondition(ok,message){if(!ok)throw Error(message);}
function positive(v,max=Number.MAX_SAFE_INTEGER){return Number.isSafeInteger(v)&&v>0&&v<=max;}
function exactlyTwo(list){
  return Array.isArray(list)&&list.length===2&&ids.every(id=>list.filter(e=>e?.occasionId===id).length===1);
}
function exactArchiveName(a){return 'occasion-'+a.occasionId+'-'+a.archiveSha256.slice(7)+'.zip';}
function readJsonFile(path){const stat=lstatSync(path);requireCondition(stat.isFile()&&!stat.isSymbolicLink()&&positive(stat.size,maxMetadata),'Invalid review metadata file');return JSON.parse(decoder.decode(readFileSync(path)));}

// These are the exact already host-verified Java ZIP32 archive bytes, pinned
// by the operator's separately reported digest. Read central metadata and
// two small JSON entries only. This is not an extraction routine, nor a
// replacement for the full Android archive/manifest/content validation.
function readZipMetadata(zip,record){
  const need=(ok)=>requireCondition(ok,'Verified ZIP metadata mismatch for OccN '+record.occasionId);
  need(Buffer.isBuffer(zip)&&zip.length>=22&&zip.length===record.downloadSizeBytes&&sha(zip)===record.archiveSha256);
  const end=zip.length-22;
  need(zip.readUInt32LE(end)===0x06054b50&&zip.readUInt16LE(end+4)===0&&zip.readUInt16LE(end+6)===0&&zip.readUInt16LE(end+20)===0);
  const count=zip.readUInt16LE(end+10),offset=zip.readUInt32LE(end+16),length=zip.readUInt32LE(end+12);
  need(count>=1&&count<=20000&&zip.readUInt16LE(end+8)===count&&offset>0&&offset+length===end);
  const names=new Set(),metadata=new Map();
  let pos=offset,total=0,media=0;
  for(let i=0;i<count;i++){
    need(pos+46<=end&&zip.readUInt32LE(pos)===0x02014b50);
    const flag=zip.readUInt16LE(pos+8),method=zip.readUInt16LE(pos+10),compressed=zip.readUInt32LE(pos+20),size=zip.readUInt32LE(pos+24);
    const n=zip.readUInt16LE(pos+28),extra=zip.readUInt16LE(pos+30),comment=zip.readUInt16LE(pos+32),disk=zip.readUInt16LE(pos+34),local=zip.readUInt32LE(pos+42);
    need((flag===0x800||flag===0x808)&&method===8&&disk===0&&n>=1&&n<=1024&&pos+46+n+extra+comment<=end&&local+30<=offset);
    const nameBytes=zip.subarray(pos+46,pos+46+n),name=decoder.decode(nameBytes);
    need(!names.has(name)&&(name==='manifest.json'||name.startsWith('content/')||name.startsWith('media/'))&&!name.includes('\\')&&name.split('/').every(x=>x&&x!=='.'&&x!=='..'));
    names.add(name);total+=size;if(name.startsWith('media/'))media++;
    need(total<=record.installedSizeBytes);
    const localName=zip.readUInt16LE(local+26),localExtra=zip.readUInt16LE(local+28);
    const start=local+30+localName+localExtra;
    need(zip.readUInt32LE(local)===0x04034b50&&zip.readUInt16LE(local+6)===flag&&zip.readUInt16LE(local+8)===method&&localName===n&&start+compressed<=offset&&nameBytes.equals(zip.subarray(local+30,local+30+n)));
    if(name==='manifest.json'||name==='content/occasions.json'){
      need(positive(size,maxMetadata));
      const data=inflateRawSync(zip.subarray(start,start+compressed),{maxOutputLength:size});
      need(data.length===size);
      metadata.set(name,JSON.parse(decoder.decode(data)));
    }
    pos+=46+n+extra+comment;
  }
  need(pos===end&&total===record.installedSizeBytes&&media===record.mediaFileCount&&metadata.size===2);
  const m=metadata.get('manifest.json'),occasions=metadata.get('content/occasions.json')?.items;
  need(m?.packageId===record.proposedPackageId&&m.contentVersion===record.contentVersion&&
      m.application?.id==='org.syriacplatform'&&typeof m.profile==='string'&&m.profile.toLowerCase()==='occasion'&&
      m.compatibility?.targetSchemaVersion===record.targetSchemaVersion&&m.compatibility?.minimumCoreVersion===record.minimumCoreVersion&&
      Array.isArray(occasions)&&occasions.length===1&&occasions[0].id===record.occasionId&&occasions[0].name===record.title&&m.packageName===record.title);
  return {title:record.title,description:occasions[0].description};
}

export function prepareCatalogReview({anchor,plan,report,readArchive}){
  requireCondition(['OPERATOR_VERIFIED_PUBLICATION_ARCHIVE_ANCHOR','LOCAL_VERIFIED_DRAFT_ANCHOR_ONLY'].includes(anchor?.kind)&&revisionPattern.test(anchor.runId)&&exactlyTwo(anchor.archives),'Invalid archive anchor');
  requireCondition(plan?.kind==='LOCAL_PUBLICATION_PLAN_ONLY'&&exactlyTwo(plan.occasions)&&plan.occasions.every(e=>['FREE','PAID'].includes(e.proposedAccess)),'Invalid local access plan');
  requireCondition(report?.kind==='LOCAL_PUBLICATION_REVIEW_ONLY'&&report.runId===anchor.runId&&exactlyTwo(report.archives),'Invalid Android draft verification report');
  const bindings=[],entries=[];
  const proposedStoreAppId='org.syriacplatform';
  for(const id of ids){
    const a=anchor.archives.find(e=>e.occasionId===id),r=report.archives.find(e=>e.occasionId===id),p=plan.occasions.find(e=>e.occasionId===id);
    requireCondition(digestPattern.test(a.archiveSha256)&&positive(a.downloadSizeBytes,2**31)&&positive(a.mediaFileCount,20000)&&
      a.archiveSha256===r.archiveSha256&&a.downloadSizeBytes===r.downloadSizeBytes&&a.mediaFileCount===r.mediaFileCount&&
      r.proposedPackageId==='org.syriacplatform.occasion'+id&&digestPattern.test(r.contentVersion)&&
      positive(r.installedSizeBytes,16*2**30)&&typeof r.title==='string'&&r.title.trim().length>0&&
      r.targetSchemaVersion==='1.0'&&r.minimumCoreVersion==='1.0.0'&&r.archiveFile===exactArchiveName(a),
      'Draft metadata differs from verified anchor for OccN '+id);
    const meta=readZipMetadata(readArchive(r.archiveFile,a.downloadSizeBytes),r);
    const entitlementId='occasion-'+id;
    const entry={revision:{packageId:r.proposedPackageId,occasionId:id,contentVersion:r.contentVersion},
      entitlementId,title:meta.title,displayOrder:entries.length,releaseNumber:1,
      artifact:{format:'ZIP',archiveSha256:a.archiveSha256,downloadSizeBytes:a.downloadSizeBytes,installedSizeBytes:r.installedSizeBytes},
      compatibility:{targetSchemaVersion:r.targetSchemaVersion,minimumCoreVersion:r.minimumCoreVersion},
      accessType:p.proposedAccess,availability:'AVAILABLE'};
    if(typeof meta.description==='string'&&meta.description.trim())entry.description=meta.description;
    if(p.proposedAccess==='PAID'){
      entry.androidProductId='occasion_'+id;
      bindings.push({occasionId:id,packageId:r.proposedPackageId,entitlementId,productId:entry.androidProductId,purchaseOptionId:'occasion-'+id+'-buy'});
    }
    entries.push(entry);
  }
  const catalog={schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries};
  // Exercise only the local resolver with provisional bindings; no Play or authority call.
  const resolver=createGooglePlayOccasionResolver({channel:'PRODUCTION',storeAppId:proposedStoreAppId,acceptedCatalog:catalog,retainedBindings:bindings});
  for(const e of entries){
    for(const operation of ['CLAIM','RECHECK']){
      const result=resolver.resolve({occasionId:e.revision.occasionId,operation,installationKeyFingerprint:'sha256:'+'0'.repeat(64)});
      requireCondition(e.accessType==='FREE'?result===null:
        result?.scope.productId===e.androidProductId&&result.scope.entitlementId===e.entitlementId,'Provisional commerce map mismatch');
    }
  }
  // Deliberately a review wrapper, NOT a deployable catalog payload or authority config.
  return {kind:'UNSIGNED_PUBLICATION_CATALOG_REVIEW_ONLY',runId:anchor.runId,
    authorApprovalRequired:true,publisherSignaturePresent:false,productionEnabled:false,
    reviewEvidence:anchor.kind==='LOCAL_VERIFIED_DRAFT_ANCHOR_ONLY'?'LOCAL_BUILD_VERIFICATION_ONLY':'HISTORICAL_OPERATOR_ANCHOR_ONLY',
    proposedStoreAppId,catalog,proposedBindings:bindings};
}
// Keep earlier review artifacts immutable when the author changes the proposal.
// The suffix is based only on the validated canonical catalog order.
export function catalogReviewDirectoryName(review){
  const entries=review?.catalog?.entries;
  requireCondition(Array.isArray(entries)&&entries.length===ids.length&&
    entries.every((e,i)=>e.revision?.occasionId===ids[i]&&['FREE','PAID'].includes(e.accessType)),
    'Invalid review directory identity');
  return 'catalog-review-'+entries.map(e=>e.revision.occasionId+'-'+e.accessType.toLowerCase()).join('-');
}
// A new run must be explicit and independently hashed by the local build script.
// This anchor is deliberately ephemeral and is NOT publisher or rights approval.
export function localDraftAnchor({runId,hashes,report}){
  requireCondition(typeof runId==='string'&&revisionPattern.test(runId)&&
    Array.isArray(hashes)&&hashes.length===2&&hashes.every(h=>typeof h==='string'&&/^[a-f0-9]{64}$/.test(h)),
    'Invalid local verified run or archive digests');
  requireCondition(report?.kind==='LOCAL_PUBLICATION_REVIEW_ONLY'&&report.runId===runId&&exactlyTwo(report.archives),
    'Invalid local verification report');
  return {kind:'LOCAL_VERIFIED_DRAFT_ANCHOR_ONLY',runId,archives:ids.map((id,index)=>{
    const r=report.archives.find(e=>e.occasionId===id);
    requireCondition(r.archiveSha256==='sha256:'+hashes[index]&&positive(r.downloadSizeBytes,2**31)&&
      positive(r.mediaFileCount,20000),'Local verified archive digest or metadata mismatch for OccN '+id);
    return {occasionId:id,downloadSizeBytes:r.downloadSizeBytes,mediaFileCount:r.mediaFileCount,
      archiveSha256:'sha256:'+hashes[index]};
  })};
}
export function parseReviewArguments(args){
  if(args.length===1&&args[0]==='--historical-checkpoint')return {historical:true};
  requireCondition(args.length===4&&args[0]==='--local-verified-run'&&revisionPattern.test(args[1])&&
    args.slice(2).every(h=>/^[a-f0-9]{64}$/.test(h)),
    'Use the current draft build with -PrepareCatalogReview, or explicitly request --historical-checkpoint.');
  return {historical:false,runId:args[1],hashes:args.slice(2)};
}
/** Reconstruct a review using the exact retained ZIPs plus the explicit local digests. */
export function loadCatalogReview(options){
  if(!options?.historical)parseReviewArguments(['--local-verified-run',options?.runId,...(options?.hashes??[])]);
  const tools=dirname(fileURLToPath(import.meta.url)),root=resolve(tools,'..');
  const historical=options.historical?readJsonFile(join(tools,'OccasionPublicationArchiveAnchor.json')):null;
  if(options.historical)requireCondition(historical?.kind==='OPERATOR_VERIFIED_PUBLICATION_ARCHIVE_ANCHOR'&&revisionPattern.test(historical.runId),'Invalid historical run anchor');
  const runId=options.historical?historical.runId:options.runId;
  const plan=readJsonFile(join(tools,'OccasionPublicationDraftPlan.json'));
  const runRoot=join(root,'buildtools','build','publication-drafts',runId),verified=join(runRoot,'verified');
  for(const p of [runRoot,verified]){const stat=lstatSync(p);requireCondition(stat.isDirectory()&&!stat.isSymbolicLink(),'Invalid retained draft directory');}
  const report=readJsonFile(join(verified,'draft-artifacts.json'));
  const anchor=options.historical?historical:localDraftAnchor({runId,hashes:options.hashes,report});
  const review=prepareCatalogReview({anchor,plan,report,readArchive:(name,size)=>{
    const path=join(verified,name),stat=lstatSync(path);
    requireCondition(stat.isFile()&&!stat.isSymbolicLink()&&stat.size===size&&size<=128*1024*1024,'Invalid anchored archive');
    return readFileSync(path);
  }});
  return {runRoot,review};
}
function run(){
  const {runRoot,review}=loadCatalogReview(parseReviewArguments(process.argv.slice(2)));
  const output=join(runRoot,catalogReviewDirectoryName(review));
  mkdirSync(output); // Refuse existing output; no replacement.
  const path=join(output,'unsigned-publication-review.json');
  writeFileSync(path,JSON.stringify(review,null,2)+'\n',{encoding:'utf8',flag:'wx'});
  for(const e of review.catalog.entries)console.log('REVIEW OccN='+e.revision.occasionId+' access='+e.accessType+' SKU='+(e.androidProductId??'NONE')+' bytes='+e.artifact.downloadSizeBytes);
  console.log('REVIEW EVIDENCE: '+review.reviewEvidence+' / AUTHOR APPROVAL REQUIRED');
  console.log('UNSIGNED REVIEW: '+path);
  console.log('CATALOG REVIEW READY / EXACT ARCHIVES VERIFIED / NO SIGNATURE OR UPLOAD / NO PURCHASE');
}
if(process.argv[1]&&pathToFileURL(resolve(process.argv[1])).href===import.meta.url){
  try{run();}catch(e){console.error('STOP: '+e.message);process.exitCode=1;}
}
