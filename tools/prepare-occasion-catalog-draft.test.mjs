import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {deflateRawSync} from 'node:zlib';
import {prepareCatalogReview,catalogReviewDirectoryName,localDraftAnchor,parseReviewArguments} from './prepare-occasion-catalog-draft.mjs';
import {firstCatalogPayload,signingArguments} from './sign-occasion-production-catalog.mjs';
import {crc32,packageContentVersion} from './play-commerce-proof/network-library/archive-traceability.mjs';

// Java ZipOutputStream-like ZIP32: UTF8 + signed data descriptors.
function zip32(files){
  const locals=[],centrals=[];let offset=0;
  for(const [name,bytes] of files){
    const n=Buffer.from(name),z=deflateRawSync(bytes),crc=crc32(bytes);
    const l=Buffer.alloc(30),d=Buffer.alloc(16),c=Buffer.alloc(46);
    l.writeUInt32LE(0x04034b50);l.writeUInt16LE(20,4);l.writeUInt16LE(0x808,6);l.writeUInt16LE(8,8);l.writeUInt16LE(n.length,26);
    d.writeUInt32LE(0x08074b50);d.writeUInt32LE(crc,4);d.writeUInt32LE(z.length,8);d.writeUInt32LE(bytes.length,12);
    c.writeUInt32LE(0x02014b50);c.writeUInt16LE(20,4);c.writeUInt16LE(20,6);c.writeUInt16LE(0x808,8);c.writeUInt16LE(8,10);
    c.writeUInt32LE(crc,16);c.writeUInt32LE(z.length,20);c.writeUInt32LE(bytes.length,24);c.writeUInt16LE(n.length,28);c.writeUInt32LE(offset,42);
    locals.push(l,n,z,d);centrals.push(c,n);offset+=l.length+n.length+z.length+d.length;
  }
  const cd=Buffer.concat(centrals),end=Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50);end.writeUInt16LE(files.length,8);end.writeUInt16LE(files.length,10);end.writeUInt32LE(cd.length,12);end.writeUInt32LE(offset,16);
  return Buffer.concat([...locals,cd,end]);
}
function fixture(){
  const runId='a'.repeat(32),plan={kind:'LOCAL_PUBLICATION_PLAN_ONLY',occasions:[{occasionId:370,proposedAccess:'PAID'},{occasionId:379,proposedAccess:'FREE'}]};
  const anchor={kind:'OPERATOR_VERIFIED_PUBLICATION_ARCHIVE_ANCHOR',runId,archives:[]};
  const report={kind:'LOCAL_PUBLICATION_REVIEW_ONLY',runId,archives:[]},archives=new Map();
  for(const occasionId of [370,379]){
    const title='Synthetic rite '+occasionId,proposedPackageId='org.syriacplatform.occasion'+occasionId;
    const files=[['content/occasions.json',Buffer.from(JSON.stringify({items:[{id:occasionId,name:title}]}))],['media/test.bin',Buffer.from([1,2,3])]];
    const contentVersion=packageContentVersion(files);
    files.push(['manifest.json',Buffer.from(JSON.stringify({packageId:proposedPackageId,packageName:title,contentVersion,profile:'Occasion',
      application:{id:'org.syriacplatform'},compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'}}))]);
    files.sort(([a],[b])=>a.localeCompare(b));
    const zip=zip32(files),hash=createHash('sha256').update(zip).digest('hex'),archiveSha256='sha256:'+hash;
    const archiveFile='occasion-'+occasionId+'-'+hash+'.zip';
    const a={occasionId,archiveSha256,downloadSizeBytes:zip.length,mediaFileCount:1};
    anchor.archives.push(a);report.archives.push({...a,proposedPackageId,title,contentVersion,archiveFile,
      installedSizeBytes:files.reduce((n,[,b])=>n+b.length,0),targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'});
    archives.set(archiveFile,zip);
  }
  return {anchor,plan,report,archives,readArchive:name=>archives.get(name)};
}

test('provisional real catalog review resolves exactly the paid product and never enables publishing',()=>{
  const review=prepareCatalogReview(fixture());
  assert.equal(review.kind,'UNSIGNED_PUBLICATION_CATALOG_REVIEW_ONLY');
  assert.equal(review.productionEnabled,false);assert.equal(review.publisherSignaturePresent,false);
  assert.deepEqual(review.catalog.entries.map(e=>[e.revision.occasionId,e.accessType,e.androidProductId??null]),[[370,'PAID','occasion_370'],[379,'FREE',null]]);
  assert.deepEqual(review.proposedBindings.map(b=>b.occasionId),[370]);
});
test('swapping access before publication does not change archive identity or bytes',()=>{
  const f=fixture(),before=prepareCatalogReview(f);
  f.plan.occasions[0].proposedAccess='FREE';f.plan.occasions[1].proposedAccess='PAID';
  const after=prepareCatalogReview(f);
  assert.deepEqual(after.catalog.entries.map(e=>e.artifact),before.catalog.entries.map(e=>e.artifact));
  assert.deepEqual(after.catalog.entries.map(e=>e.revision),before.catalog.entries.map(e=>e.revision));
  assert.deepEqual(after.proposedBindings.map(b=>b.productId),['occasion_379']);
});
test('exact operator anchor refuses edited reports, archives and mismatched draft run',()=>{
  for(const edit of [
    f=>{f.report.runId='b'.repeat(32);},
    f=>{f.report.archives[0].archiveSha256='sha256:'+'0'.repeat(64);},
    f=>{f.report.archives[0].mediaFileCount++;},
    f=>{f.report.archives[0].archiveFile='../wrong.zip';},
    f=>{f.archives.get(f.report.archives[0].archiveFile)[60]^=1;}
  ]){const f=fixture();edit(f);assert.throws(()=>prepareCatalogReview(f));}
});
test('manifest and authored title must match the verified local report',()=>{
  for(const edit of [
    f=>{f.report.archives[0].title='Other title';},
    f=>{f.report.archives[0].contentVersion='sha256:'+'a'.repeat(64);},
    f=>{f.report.archives[0].installedSizeBytes++;},
    f=>{f.report.archives[0].proposedPackageId='org.syriacplatform.preview.occasion370';}
  ]){const f=fixture();edit(f);assert.throws(()=>prepareCatalogReview(f));}
});

test('current author plan resolves only 379 as paid and has distinct review output from old proposal',()=>{
  const f=fixture(),old=prepareCatalogReview(f);
  f.plan=JSON.parse(readFileSync(new URL('./OccasionPublicationDraftPlan.json',import.meta.url),'utf8'));
  const current=prepareCatalogReview(f);
  assert.deepEqual(current.catalog.entries.map(e=>[e.revision.occasionId,e.accessType,e.androidProductId??null]),[[370,'FREE',null],[379,'PAID','occasion_379']]);
  assert.deepEqual(current.proposedBindings.map(b=>[b.occasionId,b.productId,b.purchaseOptionId]),[[379,'occasion_379','occasion-379-buy']]);
  assert.equal(catalogReviewDirectoryName(current),'catalog-review-370-free-379-paid');
  assert.notEqual(catalogReviewDirectoryName(current),catalogReviewDirectoryName(old));
  assert.equal(current.productionEnabled,false);
  assert.equal(current.publisherSignaturePresent,false);
  assert.throws(()=>catalogReviewDirectoryName({catalog:{entries:[{revision:{occasionId:370},accessType:'../bad'}]}}));
});

test('fresh local run uses independently checked hashes and remains unsigned review only',()=>{
  const f=fixture(),hashes=f.anchor.archives.map(a=>a.archiveSha256.slice(7));
  const options=parseReviewArguments(['--local-verified-run',f.report.runId,...hashes]);
  assert.equal(options.historical,false);
  const anchor=localDraftAnchor({...options,report:f.report});
  assert.equal(anchor.kind,'LOCAL_VERIFIED_DRAFT_ANCHOR_ONLY');
  const review=prepareCatalogReview({...f,anchor});
  assert.equal(review.reviewEvidence,'LOCAL_BUILD_VERIFICATION_ONLY');
  assert.equal(review.authorApprovalRequired,true);
  assert.equal(review.publisherSignaturePresent,false);
  assert.equal(review.productionEnabled,false);
  assert.equal(review.runId,f.report.runId);
  assert.throws(()=>localDraftAnchor({...options,hashes:[hashes[1],hashes[0]],report:f.report}));
  assert.throws(()=>localDraftAnchor({...options,runId:'b'.repeat(32),report:f.report}));
  assert.throws(()=>localDraftAnchor({...options,report:{...f.report,archives:[f.report.archives[0]]}}));
  const tampered=structuredClone(f.report);tampered.archives[0].archiveSha256='sha256:'+'0'.repeat(64);
  assert.throws(()=>localDraftAnchor({...options,report:tampered}));
});
test('no implicit historical fallback or unsafe run path',()=>{
  assert.throws(()=>parseReviewArguments([]));
  assert.throws(()=>parseReviewArguments(['--local-verified-run','../outside','0'.repeat(64),'0'.repeat(64)]));
  assert.throws(()=>parseReviewArguments(['--local-verified-run','a'.repeat(32),'0'.repeat(64)]));
  assert.equal(parseReviewArguments(['--historical-checkpoint']).historical,true);
});

test('first production signing request reconstructs exact approved mapping and refuses older or altered reviews',()=>{
  const f=fixture();
  f.plan.occasions[0].proposedAccess='FREE';f.plan.occasions[1].proposedAccess='PAID';
  f.anchor.kind='LOCAL_VERIFIED_DRAFT_ANCHOR_ONLY';
  const review=prepareCatalogReview(f);
  const payload=firstCatalogPayload(structuredClone(review),review);
  assert.deepEqual(JSON.parse(payload),review.catalog);
  assert.equal(payload.toString(),JSON.stringify(review.catalog));
  for(const edit of [
    r=>r.reviewEvidence='HISTORICAL_OPERATOR_ANCHOR_ONLY',
    r=>r.catalog.catalogSequence=2,
    r=>r.catalog.entries[1].androidProductId='occasion_370',
    r=>r.catalog.entries[0].artifact.archiveSha256='sha256:'+'0'.repeat(64),
    r=>r.productionEnabled=true
  ]){
    const changed=structuredClone(review);edit(changed);
    assert.throws(()=>firstCatalogPayload(changed,review));
  }
  const historical=structuredClone(review);historical.reviewEvidence='HISTORICAL_OPERATOR_ANCHOR_ONLY';
  assert.throws(()=>firstCatalogPayload(historical,historical));
  const invalid=structuredClone(review);invalid.catalog.entries[0].title='';
  assert.throws(()=>firstCatalogPayload(invalid,invalid));
});
test('signing is explicit and separately requires the exact proposed payload hash',()=>{
  const args=['a'.repeat(32),'b'.repeat(64),'c'.repeat(64)];
  assert.equal(signingArguments(['--prepare',...args]).sign,false);
  assert.equal(signingArguments(['--sign',...args,'d'.repeat(64)]).sign,true);
  for(const bad of [args,['--sign',...args],['--sign',...args,'bad'],['--historical-checkpoint']])
    assert.throws(()=>signingArguments(bad));
});
