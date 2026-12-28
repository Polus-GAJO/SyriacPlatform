// Local first-catalog signing only. No cloud, Play, upload or activation.
// The author must first finish translations/rights review and verify that
// there is no prior production history. Do not run --sign as a test.
import {createHash} from 'node:crypto';
import {lstatSync,readFileSync,writeFileSync,mkdirSync,realpathSync,existsSync} from 'node:fs';
import {resolve,dirname,join} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {isDeepStrictEqual} from 'node:util';
import {spawnSync} from 'node:child_process';
import {loadCatalogReview,parseReviewArguments,catalogReviewDirectoryName} from './prepare-occasion-catalog-draft.mjs';
import {validateFirstMapping} from './occasion-production/publication-envelope.mjs';
import {readProductionPublisherPinCandidate,verifyProductionCatalogReview,validateUnsignedFirstProductionPayload} from '../services/occasion-commerce/production-catalog-review.mjs';

const keyId='occasion-production-publisher-v1';
const hash=b=>createHash('sha256').update(b).digest('hex');
const check=(v,m)=>{if(!v)throw Error(m);};
const decode=b=>JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(b));
const tools=dirname(fileURLToPath(import.meta.url));
function readPlain(p,limit){
  const s=lstatSync(p);
  check(s.isFile()&&!s.isSymbolicLink()&&s.size>0&&s.size<=limit,'Invalid local file.');
  const b=readFileSync(p);
  check(b.length===s.size,'Local file changed while reading.');
  return b;
}
function plainDir(p){
  const s=lstatSync(p);
  check(s.isDirectory()&&!s.isSymbolicLink(),'Invalid local directory.');
  check(realpathSync(p).toLowerCase()===resolve(p).toLowerCase(),'Redirected directory is not allowed.');
}

/** Only fresh local verified evidence, the exact current approved mapping
 * and a sequence-one production catalog can become a signing request.
 * This is not a rights approval or permission to publish. */
export function firstCatalogPayload(retained,reconstructed){
  check(isDeepStrictEqual(retained,reconstructed),'Retained review differs from exact reconstructed archive review.');
  check(retained?.kind==='UNSIGNED_PUBLICATION_CATALOG_REVIEW_ONLY'&&
    retained.reviewEvidence==='LOCAL_BUILD_VERIFICATION_ONLY'&&retained.authorApprovalRequired===true&&
    retained.publisherSignaturePresent===false&&retained.productionEnabled===false&&
    retained.proposedStoreAppId==='org.syriacplatform','Expected fresh unsigned local review.');
  const c=retained.catalog;
  check(c?.schemaVersion===1&&c.channel==='PRODUCTION'&&c.catalogSequence===1&&
    c.entries?.length===2&&
    c.entries[0].revision?.occasionId===370&&c.entries[0].accessType==='FREE'&&c.entries[0].androidProductId==null&&
    c.entries[1].revision?.occasionId===379&&c.entries[1].accessType==='PAID'&&c.entries[1].androidProductId==='occasion_379'&&
    c.entries.every(e=>e.releaseNumber===1&&e.availability==='AVAILABLE'&&e.iosProductId==null),
    'Unexpected first production catalog mapping.');
  const payload=Buffer.from(JSON.stringify(reconstructed.catalog),'utf8');
  check(payload.length>0&&payload.length<=2*1024*1024,'Catalog size refused.');
  validateFirstMapping(validateUnsignedFirstProductionPayload(payload));
  return payload;
}
export function signingArguments(args){
  check((args.length===4&&args[0]==='--prepare')||
    (args.length===5&&args[0]==='--sign'&&/^[0-9a-f]{64}$/.test(args[4])),
    'Use --prepare RUN_ID SHA370 SHA379; sign only after final author approval with --sign RUN_ID SHA370 SHA379 PAYLOAD_SHA256.');
  return {sign:args[0]==='--sign',options:parseReviewArguments(['--local-verified-run',...args.slice(1,4)]),
    approvedHash:args[4]};
}

function javaPath(){
  const bins=[process.env.JAVA_HOME&&join(process.env.JAVA_HOME,'bin'),
    process.env.ProgramFiles&&join(process.env.ProgramFiles,'Android','Android Studio','jbr','bin')].filter(Boolean);
  const explicit=bins.map(b=>join(b,'java.exe')).find(existsSync);
  return explicit??'java.exe';
}
function run(){
  const {sign,options,approvedHash}=signingArguments(process.argv.slice(2));
  const pin=readProductionPublisherPinCandidate();
  const {runRoot,review}=loadCatalogReview(options);
  plainDir(runRoot);
  const reviewDir=join(runRoot,catalogReviewDirectoryName(review));
  plainDir(reviewDir);
  const retained=decode(readPlain(join(reviewDir,'unsigned-publication-review.json'),2*1024*1024));
  const payload=firstCatalogPayload(retained,review),digest=hash(payload);
  const folder=join(runRoot,'first-production-catalog-signing');
  const payloadFile=join(folder,'catalog.json');
  const signatureFile=join(folder,'signature.der');
  const envelopeFile=join(folder,'signed-catalog-envelope.json');
  if(!sign){
    mkdirSync(folder); // Never overwrite or silently replace a prior signing request.
    writeFileSync(payloadFile,payload,{flag:'wx',mode:0o600});
    console.log('EXACT PRODUCTION CATALOG SIGNING REQUEST: '+payloadFile);
    console.log('CATALOG PAYLOAD SHA256: '+digest);
    console.log('UNSIGNED / AUTHOR APPROVAL REQUIRED / NO KEY ACCESS OR CLOUD WRITE');
    return;
  }
  check(process.platform==='win32'&&process.env.LOCALAPPDATA&&process.stdin.isTTY&&process.stdout.isTTY,
    'Use the interactive Windows author terminal, not Cloud Shell or redirected input.');
  check(digest===approvedHash,'The approved payload digest differs from the reconstructed review.');
  plainDir(folder);
  check(readPlain(payloadFile,2*1024*1024).equals(payload),'Prepared catalog bytes differ.');
  check(!existsSync(signatureFile)&&!existsSync(envelopeFile),'Existing signature or envelope; retain for review.');
  const keyDir=join(resolve(process.env.LOCALAPPDATA),'SyriacPlatform','OccasionProductionPublisher-v1');
  plainDir(keyDir);
  const localPin=decode(readPlain(join(keyDir,keyId+'-public.json'),8192));
  check(isDeepStrictEqual(localPin,pin),'Local public pin is not the accepted backed-up publisher.');
  const keyPath=join(keyDir,keyId+'.p12');
  const k=lstatSync(keyPath);check(k.isFile()&&!k.isSymbolicLink()&&k.size>0&&k.size<=1024*1024,'Invalid key file.');
  console.log('RUN: '+review.runId+' / APP: '+review.proposedStoreAppId);
  for(const e of review.catalog.entries)console.log('OccN='+e.revision.occasionId+' '+e.accessType+' '+e.artifact.archiveSha256);
  console.log('PAYLOAD SHA256: '+digest);
  console.log('Only continue if all content/translation permissions and the exact free/paid archives are approved,');
  console.log('the publisher backup is retained and there is no existing production catalog history.');
  const result=spawnSync(javaPath(),[join(tools,'publication','SignFirstOccasionCatalog.java'),keyPath,
    payloadFile,digest,signatureFile],{stdio:'inherit',windowsHide:false});
  check(result.status===0,'Signing not confirmed. Retain any reservation/signature; do not regenerate the publisher.');
  const signature=readPlain(signatureFile,80);
  const reviewed=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,
    envelopes:[{keyId,payload,signature}]});
  check(isDeepStrictEqual(reviewed.catalog,review.catalog),'Signed catalog mismatch.');
  const envelope={keyId,payloadHex:payload.toString('hex'),signatureHex:signature.toString('hex')};
  writeFileSync(envelopeFile,JSON.stringify(envelope)+'\n',{flag:'wx',mode:0o600});
  console.log('SIGNED CATALOG ENVELOPE: '+envelopeFile);
  console.log('PRODUCTION PUBLISHER SIGNATURE VERIFIED LOCALLY / NO UPLOAD / NO SERVICE OR PURCHASE ENABLED');
}
if(process.argv[1]&&pathToFileURL(resolve(process.argv[1])).href===import.meta.url){
  try{run();}catch(e){console.error('STOP: '+e.message);process.exitCode=1;}
}
