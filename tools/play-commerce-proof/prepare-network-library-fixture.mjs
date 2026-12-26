// Generates ONLY synthetic public assets, using an ephemeral catalog publisher.
// No real content, cloud write, credential, purchase or private key output.
// The separate authority public SPKI comes from the trusted operator.
import {createHash,generateKeyPairSync,sign} from 'node:crypto';
import {deflateRawSync} from 'node:zlib';
import {mkdirSync,writeFileSync,realpathSync,readFileSync} from 'node:fs';
import {resolve,dirname,join} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {keyInfo} from '../../services/occasion-commerce/installation-request.mjs';
import {sandboxBinding} from '../../services/occasion-commerce/sandbox-authority.mjs';

const sha=v=>createHash('sha256').update(v).digest('hex');
const json=v=>Buffer.from(JSON.stringify(v),'utf8');
const hex=v=>v.toString('hex');
// Standard ZIP CRC-32, portable to Cloud Shell Node versions.
function crc32(bytes){
  let c=0xffffffff;
  for(const b of bytes){c^=b;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}
  return (c^0xffffffff)>>>0;
}
// Same 1px synthetic notation marker used in the accepted offline archive.
const pixel=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+XlYQAAAAASUVORK5CYII=','base64');

// Exact ZIP32 profile: UTF-8 names, no extra fields, descriptors, comments,
// directory entries, links or ZIP64, fixed timestamps and regular mode.
function zip32(files){
  const locals=[],centrals=[];let offset=0;
  for(const [name,bytes] of files){
    const n=Buffer.from(name,'utf8'),z=deflateRawSync(bytes),crc=crc32(bytes);
    const local=Buffer.alloc(30);local.writeUInt32LE(0x04034b50);local.writeUInt16LE(20,4);
    local.writeUInt16LE(0x800,6);local.writeUInt16LE(8,8);local.writeUInt16LE(0x5d97,12);
    local.writeUInt32LE(crc,14);local.writeUInt32LE(z.length,18);local.writeUInt32LE(bytes.length,22);
    local.writeUInt16LE(n.length,26);
    const central=Buffer.alloc(46);central.writeUInt32LE(0x02014b50);central.writeUInt16LE(0x314,4);
    central.writeUInt16LE(20,6);central.writeUInt16LE(0x800,8);central.writeUInt16LE(8,10);
    central.writeUInt16LE(0x5d97,14);central.writeUInt32LE(crc,16);
    central.writeUInt32LE(z.length,20);central.writeUInt32LE(bytes.length,24);central.writeUInt16LE(n.length,28);
    central.writeUInt32LE(0x81a40000,38);central.writeUInt32LE(offset,42);
    locals.push(local,n,z);centrals.push(central,n);offset+=local.length+n.length+z.length;
  }
  const cd=Buffer.concat(centrals),end=Buffer.alloc(22);end.writeUInt32LE(0x06054b50);
  end.writeUInt16LE(files.length,8);end.writeUInt16LE(files.length,10);
  end.writeUInt32LE(cd.length,12);end.writeUInt32LE(offset,16);
  return Buffer.concat([...locals,cd,end]);
}

function synthetic(paid){
  const id=paid?990012:990011,title=paid?'Paid network test rite':'Free network test rite';
  const packageId='org.syriacplatform.sandbox.library.'+id,seq=4252021918007700+(paid?2:1);
  const items=(...objects)=>json({items:objects});
  const files=[
    ['content/entry-points.json',items({id,name:title,type:'occasion',targetId:id,default:true})],
    ['content/occasions.json',items({id,name:title,prayerSequenceIds:[seq]})],
    ['content/prayers.json',items({id:401,name:'Synthetic test prayer'})],
    ['content/prayer-sequences.json',items({id:seq,prayerId:401,liturgicalItemIds:[501]})],
    ['content/liturgical-items.json',items({id:501,type:'text',targetId:601})],
    ['content/texts.json',items({id:601,syriac:paid?'ܫܠܡܐ ܠܟ':'ܫܠܡܐ'})],
    ['content/media-assets.json',items({id:701,type:'image',path:'media/notation/test.png'})],
    ['media/notation/test.png',pixel]
  ];
  // Fixture content identity: deterministic digest of named synthetic bytes.
  const contentVersion='sha256:'+sha(json(files.map(([name,b])=>[name,sha(b)])));
  const compatibility={targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'};
  const manifest={packageId,packageName:title,schemaVersion:'1.0',packageVersion:'0.1.0',contentVersion,
    application:{id:'network-fixture',name:'Network fixture',platform:'test',defaultLanguage:'syr'},profile:'occasion',
    build:{generatedAt:'2026-12-26T00:00:00Z',buildTool:'test',buildVersion:'1.0.0',buildRevision:'network-fixture'},
    compatibility:{minimumCoreVersion:'1.0.0',targetSchemaVersion:'1.0',supportedFeatures:[]}};
  files.push(['manifest.json',json(manifest)]);
  const archive=zip32(files),archiveSha256='sha256:'+sha(archive);
  const entry={revision:{packageId,occasionId:id,contentVersion},entitlementId:'sandbox-library-'+id,title,
    displayOrder:id,releaseNumber:1,artifact:{format:'ZIP',archiveSha256,downloadSizeBytes:archive.length,
      installedSizeBytes:files.reduce((v,[,b])=>v+b.length,0)},compatibility,accessType:paid?'PAID':'FREE',
    availability:'AVAILABLE',...(paid?{androidProductId:sandboxBinding.productId}:{})};
  return {archive,entry};
}

export function prepareNetworkLibraryFixture({authorityHost,r2AccountId,decisionKeyId,decisionSpki}){
  if(typeof authorityHost!=='string'||!(/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/).test(authorityHost)||
    !/^[a-f0-9]{32}$/.test(r2AccountId??'')||!(/^[A-Za-z0-9_-]{1,64}$/).test(decisionKeyId??'')||
    decisionKeyId==='network-library-publisher-v1')throw Error('Public runtime configuration required');
  keyInfo(decisionSpki);
  const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const publisherKeyId='network-library-publisher-v1',
    publisherSpki=hex(publisher.publicKey.export({type:'spki',format:'der'}));
  const free=synthetic(false),paid=synthetic(true);
  const catalog=json({schemaVersion:1,channel:'SANDBOX',catalogSequence:1,entries:[free.entry,paid.entry]});
  const signature=sign('sha256',Buffer.concat([Buffer.from(
    'SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+publisherKeyId+'\n'),catalog]),publisher.privateKey);
  const config={authorityHost,r2Host:r2AccountId+'.r2.cloudflarestorage.com',bucket:'syriacplatform-sandbox',
    publisherKeyId,publisherSpki,decisionKeyId,decisionSpki,catalogSha256:sha(catalog)};
  return {assets:{'config.json':json(config),'catalog.json':catalog,'catalog-signature.hex':Buffer.from(hex(signature)),
    'free-archive.base64':Buffer.from(free.archive.toString('base64'))},
    paidArchive:paid.archive,paidObject:'occasion-990012-'+paid.entry.artifact.archiveSha256.slice(7)+'.zip'};
}

function main(){
  const [destination,authorityHost,r2AccountId,decisionKeyId,decisionSpkiFile,...extra]=process.argv.slice(2);
  if(!destination||!authorityHost||!r2AccountId||!decisionKeyId||!decisionSpkiFile||extra.length)
    throw Error('Usage: node prepare-network-library-fixture.mjs NEW_OUTPUT_DIR AUTHORITY_HOST R2_ACCOUNT_ID DECISION_KEY_ID PUBLIC_SPKI_HEX_FILE');
  const out=resolve(destination),repo=realpathSync(fileURLToPath(new URL('../../',import.meta.url)));
  const parent=realpathSync(dirname(out)),target=join(parent,out.split(/[\\/]/).at(-1));
  if(target===repo||target.startsWith(repo+ (process.platform==='win32'?'\\':'/')))throw Error('Use a new directory outside the repository');
  const data=prepareNetworkLibraryFixture({authorityHost,r2AccountId,decisionKeyId,
    decisionSpki:readFileSync(decisionSpkiFile,'utf8').trim()});
  mkdirSync(target); // never overwrite or regenerate an existing trust configuration
  const assets=join(target,'app-assets','commerce-network');
  mkdirSync(assets,{recursive:true});
  for(const [name,bytes] of Object.entries(data.assets))writeFileSync(join(assets,name),bytes,{flag:'wx'});
  writeFileSync(join(target,data.paidObject),data.paidArchive,{flag:'wx'});
  process.stdout.write('PUBLIC FIXTURE ASSETS READY / PAID ZIP SEPARATE / NO UPLOAD OR PURCHASE\n');
}
if(process.argv[1]&&import.meta.url===pathToFileURL(resolve(process.argv[1])).href)main();
