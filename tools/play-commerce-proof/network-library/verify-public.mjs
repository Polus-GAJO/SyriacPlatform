// Public asset/operator identity verification, no writes.
import {readFileSync,readdirSync,statSync} from 'node:fs';
import {resolve,join} from 'node:path';
import {pathToFileURL} from 'node:url';
import {createHash,verify} from 'node:crypto';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {HOST} from './d1-wire.mjs';
import {verifyNetworkArchive} from './archive-traceability.mjs';
const sha=b=>createHash('sha256').update(b).digest('hex');
const check=v=>{if(!v)throw Error('Public fixture refused');};
export function verifyPublicDirectory(root){
  const dir=resolve(root),asset=join(dir,'app-assets','commerce-network');
  const names=['catalog-signature.hex','catalog.json','config.json','free-archive.base64'];
  check(readdirSync(join(dir,'app-assets')).join()==='commerce-network'&&readdirSync(asset).sort().join()===names.join());
  const read=n=>{const f=join(asset,n);check(statSync(f).isFile()&&statSync(f).size<=90000);return readFileSync(f);};
  const cfg=JSON.parse(read('config.json')),payload=read('catalog.json'),cat=JSON.parse(payload);
  check(cfg.authorityHost===HOST&&cfg.bucket==='syriacplatform-sandbox'&&/^[a-f0-9]{32}\.r2\.cloudflarestorage\.com$/.test(cfg.r2Host)&&
    sha(payload)===cfg.catalogSha256&&cat.schemaVersion===1&&cat.channel==='SANDBOX'&&cat.catalogSequence===1&&cat.entries?.length===2);
  const {key}=keyInfo(cfg.publisherSpki);keyInfo(cfg.decisionSpki);
  const sig=read('catalog-signature.hex').toString();
  check(/^(?:[a-f0-9]{2}){8,80}$/.test(sig)&&verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+cfg.publisherKeyId+'\n'),payload]),key,Buffer.from(sig,'hex')));
  const [free,paid]=cat.entries;
  check(free.revision.occasionId===990011&&free.accessType==='FREE'&&paid.revision.occasionId===990012&&paid.accessType==='PAID'&&
    paid.androidProductId==='fixture_library_990012'&&/^sha256:[a-f0-9]{64}$/.test(paid.artifact.archiveSha256));
  const paidObject='occasion-990012-'+paid.artifact.archiveSha256.slice(7)+'.zip';
  check(readdirSync(dir).sort().join()===['app-assets',paidObject].sort().join());
  const paidFile=join(dir,paidObject);check(statSync(paidFile).isFile()&&statSync(paidFile).size<=65536);
  const freeBytes=Buffer.from(read('free-archive.base64').toString(),'base64'),paidBytes=readFileSync(paidFile);
  check(freeBytes.length===free.artifact.downloadSizeBytes&&'sha256:'+sha(freeBytes)===free.artifact.archiveSha256&&
    paidBytes.length===paid.artifact.downloadSizeBytes&&'sha256:'+sha(paidBytes)===paid.artifact.archiveSha256);
  verifyNetworkArchive(freeBytes,free);
  verifyNetworkArchive(paidBytes,paid);
  return {accountId:cfg.r2Host.split('.')[0],paidObject,catalogSha256:cfg.catalogSha256,decisionSpki:cfg.decisionSpki};
}
if(process.argv[1]&&import.meta.url===pathToFileURL(resolve(process.argv[1])).href){
  try{console.log(JSON.stringify(verifyPublicDirectory(process.argv[2])));}catch(e){console.error(e?.message==='FIXTURE_CONTENT_FINGERPRINT_MISMATCH'?
    'PUBLIC FIXTURE REFUSED / CONTENT FINGERPRINT MISMATCH':'PUBLIC FIXTURE REFUSED');process.exitCode=1;}
}
