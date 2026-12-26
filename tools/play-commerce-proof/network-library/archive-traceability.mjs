// Independent preflight for the small synthetic fixture ZIP32 profile.
// Mirrors PackageTraceability and DirectoryOccasionSnapshotStorage:
// sorted UTF-8 names, big-endian 4-byte name length and 8-byte file length,
// exact content/media bytes, never manifest.json.
import {createHash} from 'node:crypto';
import {inflateRawSync} from 'node:zlib';

export function packageContentVersion(files){
  const hash=createHash('sha256');
  for(const [name,bytes] of [...files].filter(([name])=>name.startsWith('content/')||name.startsWith('media/'))
      .sort(([a],[b])=>a<b?-1:a>b?1:0)){
    const path=Buffer.from(name,'utf8'),prefix=Buffer.alloc(4),size=Buffer.alloc(8);
    prefix.writeUInt32BE(path.length);size.writeBigUInt64BE(BigInt(bytes.length));
    hash.update(prefix).update(path).update(size).update(bytes);
  }
  return 'sha256:'+hash.digest('hex');
}
export function crc32(bytes){
  let c=0xffffffff;
  for(const b of bytes){c^=b;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}
  return (c^0xffffffff)>>>0;
}

const check=v=>{if(!v)throw Error('Fixture ZIP32 refused');};
const sha=b=>'sha256:'+createHash('sha256').update(b).digest('hex');
const decoder=new TextDecoder('utf-8',{fatal:true});
// This is deliberately NOT a general-purpose ZIP reader. It accepts only
// generated fixture archives, not user uploads or other package profiles.
export function verifyNetworkArchive(archive,entry){
  const a=entry.artifact;
  check(Buffer.isBuffer(archive)&&archive.length>=22&&archive.length<=65536&&
    archive.length===a.downloadSizeBytes&&sha(archive)===a.archiveSha256&&
    Number.isSafeInteger(a.installedSizeBytes)&&a.installedSizeBytes>=1&&a.installedSizeBytes<=65536);
  const end=archive.length-22,count=archive.readUInt16LE(end+10),offset=archive.readUInt32LE(end+16);
  check(archive.readUInt32LE(end)===0x06054b50&&archive.readUInt32LE(end+4)===0&&
    archive.readUInt16LE(end+8)===count&&count>=1&&count<=32&&archive.readUInt16LE(end+20)===0&&
    offset>0&&offset<end&&archive.readUInt32LE(end+12)===end-offset);
  let local=0,central=offset,total=0;
  const files=new Map();
  for(let i=0;i<count;i++){
    check(central+46<=end&&local+30<=offset);
    const c=archive.subarray(central,central+46),l=archive.subarray(local,local+30);
    const n=c.readUInt16LE(28),compressed=c.readUInt32LE(20),size=c.readUInt32LE(24),crc=c.readUInt32LE(16);
    check(c.readUInt32LE()===0x02014b50&&c.readUInt16LE(6)===20&&c.readUInt16LE(8)===0x800&&c.readUInt16LE(10)===8&&
      c.readUInt32LE(30)===0&&c.readUInt16LE(34)===0&&c.readUInt32LE(38)===0x81a40000&&c.readUInt32LE(42)===local&&
      n>=1&&n<=255&&central+46+n<=end&&local+30+n+compressed<=offset&&
      size<=a.installedSizeBytes-total);
    check(l.readUInt32LE()===0x04034b50&&l.readUInt16LE(4)===20&&l.readUInt16LE(6)===0x800&&l.readUInt16LE(8)===8&&
      l.readUInt32LE(14)===crc&&l.readUInt32LE(18)===compressed&&l.readUInt32LE(22)===size&&
      l.readUInt16LE(26)===n&&l.readUInt16LE(28)===0);
    const nameBytes=archive.subarray(central+46,central+46+n),name=decoder.decode(nameBytes);
    check(nameBytes.equals(archive.subarray(local+30,local+30+n))&&
      /^(?:manifest\.json|(?:content|media)\/[a-z0-9_-]+(?:[./][a-z0-9_-]+)+)$/.test(name)&&!files.has(name));
    const start=local+30+n,bytes=inflateRawSync(archive.subarray(start,start+compressed),{maxOutputLength:Math.max(1,size)});
    check(bytes.length===size&&crc32(bytes)===crc);
    files.set(name,bytes);total+=size;local=start+compressed;central+=46+n;
  }
  check(local===offset&&central===end&&total===a.installedSizeBytes&&files.has('manifest.json'));
  const manifest=JSON.parse(decoder.decode(files.get('manifest.json')));
  const fingerprint=packageContentVersion(files);
  if(fingerprint!==entry.revision.contentVersion||fingerprint!==manifest.contentVersion)
    throw Error('FIXTURE_CONTENT_FINGERPRINT_MISMATCH');
  check(manifest.packageId===entry.revision.packageId&&manifest.profile==='occasion');
  return fingerprint;
}
