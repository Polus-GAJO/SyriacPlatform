// Operator-local production upload identity only. Never signs an APK/AAB,
// reads the Play signing private key, connects to the network or changes D1.
import { X509Certificate, createHash, randomUUID } from 'node:crypto';
import { constants, copyFileSync, existsSync, lstatSync, mkdirSync, readFileSync,
  realpathSync, rmSync, rmdirSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, join, relative, resolve, isAbsolute, delimiter } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createInterface } from 'node:readline/promises';

export const uploadIdentity = Object.freeze({
  appId: 'org.syriacplatform',
  folder: 'OccasionsProductionUpload',
  key: 'occasions-production-upload.p12',
  certificate: 'occasions-production-upload.cer',
  alias: 'occasionsproductionupload',
  subject: 'CN=SyriacPlatform Occasions Production Upload'
});
const check = (value, message) => { if (!value) throw Error(message); };
const plainFile = path => {
  const s = lstatSync(path, {throwIfNoEntry:false});
  return !!s && s.isFile() && !s.isSymbolicLink();
};
const present = path => lstatSync(path, {throwIfNoEntry:false}) !== undefined;
const outside = (root, path) => {
  const rel = relative(root, path);
  return rel === '..' || rel.startsWith('..'+(process.platform==='win32'?'\\':'/')) || isAbsolute(rel);
};
const same = (a,b) => process.platform==='win32' ? a.toLowerCase()===b.toLowerCase() : a===b;
const hash = bytes => createHash('sha256').update(bytes).digest('hex');

export function reviewedUploadCertificate(bytes) {
  const cert = new X509Certificate(bytes);
  check(cert.raw.equals(bytes) && cert.subject === uploadIdentity.subject &&
    cert.issuer === uploadIdentity.subject && cert.publicKey.asymmetricKeyType === 'rsa' &&
    cert.publicKey.asymmetricKeyDetails?.modulusLength === 3072 && cert.verify(cert.publicKey),
    'Unexpected upload certificate.');
  return hash(cert.raw);
}
// Native PowerShell recovery does the password prompts itself. This
// companion reviews only a bounded temporary PUBLIC DER export, never a
// PKCS12 file, credential or alternate path.
export function inspectLocalPublicExport(folder,name) {
  check(typeof name==='string'&&/^public-[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\.tmp$/.test(name),
    'Unexpected public export name.');
  const file=join(folder,name);
  check(plainFile(file)&&lstatSync(file).size>0&&lstatSync(file).size<=65536,'Unexpected public export file.');
  return reviewedUploadCertificate(readFileSync(file));
}
// Exact identity and local storage; paths may not be supplied by the CLI.
export function uploadKeyFolder(localAppData, repoRoot, {create=true}={}) {
  check(isAbsolute(localAppData), 'Absolute LOCALAPPDATA required.');
  const data = realpathSync(localAppData), root = realpathSync(repoRoot);
  const parent = join(data, 'SyriacPlatform'), folder = join(parent, uploadIdentity.folder);
  check(outside(root, folder), 'Upload identity must be outside repository.');
  for (const dir of [parent,folder]) {
    if (!present(dir) && create) mkdirSync(dir);
    const stat = lstatSync(dir);
    check(stat.isDirectory() && !stat.isSymbolicLink() && same(realpathSync(dir),dir),
      'Unexpected upload identity directory; preserve it.');
  }
  return folder;
}

export function findKeytool(env=process.env) {
  const exe=process.platform==='win32'?'keytool.exe':'keytool';
  const candidates=[
    ...(env.JAVA_HOME?[join(env.JAVA_HOME,'bin',exe)]:[]),
    ...(env.ProgramFiles?[join(env.ProgramFiles,'Android','Android Studio','jbr','bin',exe)]:[]),
    ...(env.PATH??'').split(delimiter).filter(x=>isAbsolute(x)).map(x=>join(x,exe))
  ];
  const tool=candidates.find(p=>isAbsolute(p)&&existsSync(p)&&lstatSync(realpathSync(p)).isFile());
  check(tool,'keytool missing. Use the Android Studio JDK.');
  return realpathSync(tool);
}

export async function prepareProductionUploadKey({folder, mode='create', run, confirm, log=console.log}) {
  check(['create','resume-certificate','verify'].includes(mode) && typeof run==='function','Unexpected upload-key operation.');
  const key=join(folder,uploadIdentity.key), cert=join(folder,uploadIdentity.certificate), lock=join(folder,'.upload-key.lock');
  check(!present(lock),'Upload identity lock exists; preserve it.');
  mkdirSync(lock);
  let temp;
  try {
    const hasKey=present(key), hasCert=present(cert);
    check((!hasKey||plainFile(key))&&(!hasCert||plainFile(cert)),'Unexpected local upload identity objects.');
    if (mode==='create') {
      check(!hasKey&&!hasCert,'Production upload identity already exists; do not overwrite.');
      log('Create the dedicated local key for '+uploadIdentity.appId+'. No signing or upload.');
      check(typeof confirm==='function' && await confirm()==='CREATE MADDONO PRODUCTION UPLOAD KEY','Cancelled.');
      check(!present(key)&&!present(cert),'Upload identity changed; preserve it.');
      log('Enter a new strong keystore password at the keytool prompt. Never put it in a command or chat.');
      await run(['-genkeypair','-alias',uploadIdentity.alias,'-keystore',key,'-storetype','PKCS12',
        '-keyalg','RSA','-keysize','3072','-sigalg','SHA256withRSA','-validity','10000','-dname',uploadIdentity.subject]);
      check(plainFile(key),'Key generation not confirmed.');
    } else {
      check(hasKey&&(mode==='verify'?hasCert:!hasCert),'Existing upload identity state refused; preserve it.');
    }
    log('Enter the keystore password to export only the public certificate.');
    temp=join(folder,'public-'+randomUUID()+'.tmp');
    check(!present(temp),'Unexpected temporary certificate.');
    await run(['-exportcert','-alias',uploadIdentity.alias,'-keystore',key,'-storetype','PKCS12','-file',temp]);
    check(plainFile(key)&&plainFile(temp),'Public export refused.');
    const bytes=readFileSync(temp), fingerprint=reviewedUploadCertificate(bytes);
    if(mode==='verify') {
      check(plainFile(cert)&&readFileSync(cert).equals(bytes),'Existing certificate differs from keystore; preserve both.');
    } else {
      check(!present(cert),'Public certificate already exists; preserve it.');
      copyFileSync(temp,cert,constants.COPYFILE_EXCL);
      check(plainFile(cert)&&readFileSync(cert).equals(bytes),'Public certificate readback refused.');
    }
    log('PRODUCTION APP ID: '+uploadIdentity.appId);
    log('PRODUCTION PUBLIC UPLOAD CERTIFICATE SHA256: '+fingerprint);
    log('PRODUCTION PUBLIC CERTIFICATE: '+cert);
    log('PRODUCTION PRIVATE KEY LOCAL ONLY: '+key);
    log('MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE');
    return Object.freeze({fingerprint,key,cert});
  } finally {
    if(temp && plainFile(temp)) rmSync(temp);
    rmdirSync(lock);
  }
}
async function main() {
  check(process.platform==='win32','Use the isolated Windows occasions worktree.');
  const flags=process.argv.slice(2);
  const root=resolve(dirname(fileURLToPath(import.meta.url)),'../..');
  if(flags.length===2&&flags[0]==='--inspect-local-public-export'){
    const folder=uploadKeyFolder(process.env.LOCALAPPDATA??'',root,{create:false});
    console.log(inspectLocalPublicExport(folder,flags[1]));
    return;
  }
  check(process.stdin.isTTY&&process.stdout.isTTY,'Interactive terminal required.');
  const mode=flags.length===0?'create':
    flags.length===1&&flags[0]==='--resume-public-certificate'?'resume-certificate':
    flags.length===1&&flags[0]==='--verify'?'verify':null;
  check(mode,'No argument except --resume-public-certificate or --verify accepted.');
  const folder=uploadKeyFolder(process.env.LOCALAPPDATA??'',root);
  check(!present(join(dirname(folder),'OccasionsProductionUploadRecovery.lock')), 'Native recovery lock exists; preserve it.');
  const keytool=findKeytool();
  await prepareProductionUploadKey({folder,mode,
    confirm:async()=>{
      const rl=createInterface({input:process.stdin,output:process.stdout});
      try{return await rl.question('Type CREATE MADDONO PRODUCTION UPLOAD KEY to continue: ');}
      finally{rl.close();process.stdin.pause();}
    },
    run:args=>{
      const r=spawnSync(keytool,args,{stdio:'inherit',shell:false});
      check(!r.error&&r.status===0,'Local key operation refused.');
    }});
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(()=>{console.error('STOP: Production upload identity preparation refused. Preserve any existing local key, certificate and lock; do not retry blindly.');process.exitCode=1;});
