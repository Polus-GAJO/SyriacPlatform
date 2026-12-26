// Local-only encrypted publisher backup. No password, signing or network.
import { createHash, createPublicKey } from 'node:crypto';
import { existsSync, lstatSync, mkdirSync, readFileSync, readdirSync, realpathSync, writeFileSync } from 'node:fs';
import { dirname, join, parse, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { createInterface } from 'node:readline/promises';
import { execFileSync } from 'node:child_process';

const keyId = 'occasion-production-publisher-v1';
const keyName = keyId + '.p12';
const pinName = keyId + '-public.json';
const backupName = 'SyriacPlatform-PrivatePublisherBackup-v1';
const expectedSpki = 'sha256:65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc';
const digest = bytes => 'sha256:' + createHash('sha256').update(bytes).digest('hex');
const requireCondition = (ok, message) => { if (!ok) throw Error(message); };
const plainDirectory = path => {
  const st = lstatSync(path);
  requireCondition(st.isDirectory() && !st.isSymbolicLink(), 'Expected a plain directory.');
};

function checkAncestors(path, rejectGit = false) {
  let current = resolve(path);
  while (true) {
    plainDirectory(current);
    if (rejectGit) requireCondition(!existsSync(join(current, '.git')), 'Backup must be outside Git repositories.');
    const parent = dirname(current);
    if (parent === current) break;
    current = parent;
  }
}
function snapshot(path, limit) {
  const st = lstatSync(path);
  requireCondition(st.isFile() && !st.isSymbolicLink() && st.size > 0 && st.size <= limit, 'Invalid publisher file.');
  const bytes = readFileSync(path);
  requireCondition(bytes.length === st.size, 'Publisher file changed while reading.');
  return bytes;
}

export function verifyPublicPin(bytes, expectedDigest) {
  const pin = JSON.parse(new TextDecoder('utf-8', {fatal: true}).decode(bytes));
  const keys = ['kind','channel','keyId','algorithm','publicKeySpkiHex','spkiSha256','productionTrustEnabled'];
  requireCondition(pin && Object.keys(pin).length === keys.length && keys.every(k => Object.hasOwn(pin,k)), 'Unexpected public pin format.');
  requireCondition(pin.kind === 'PRODUCTION_CONTENT_PUBLISHER_PUBLIC_PIN_CANDIDATE' &&
    pin.channel === 'PRODUCTION' && pin.keyId === keyId && pin.algorithm === 'ECDSA_P256_SHA256_DER' &&
    pin.productionTrustEnabled === false && pin.spkiSha256 === expectedDigest &&
    typeof pin.publicKeySpkiHex === 'string' && /^[a-f0-9]{182}$/.test(pin.publicKeySpkiHex), 'Public pin differs from the accepted identity.');
  const spki = Buffer.from(pin.publicKeySpkiHex, 'hex');
  requireCondition(digest(spki) === expectedDigest, 'Public pin digest mismatch.');
  const publicKey = createPublicKey({key:spki, format:'der', type:'spki'});
  requireCondition(publicKey.asymmetricKeyType === 'ec' &&
    publicKey.asymmetricKeyDetails.namedCurve === 'prime256v1' &&
    publicKey.export({format:'der',type:'spki'}).equals(spki), 'Expected canonical P-256 public SPKI.');
  return pin;
}

// Only compares and copies the already encrypted PKCS12 bytes. No password or
// new possession proof. Caller must choose a truly independent backup disk.
export function backupPublisher({sourceDir, destinationParent, expectedDigest}) {
  sourceDir = resolve(sourceDir);
  destinationParent = resolve(destinationParent);
  checkAncestors(sourceDir);
  checkAncestors(destinationParent, true);
  const folder = join(destinationParent, backupName);
  requireCondition(folder !== sourceDir && destinationParent !== sourceDir, 'Backup cannot be the original publisher directory.');
  const sourceKey = snapshot(join(sourceDir, keyName), 1024*1024);
  const sourcePin = snapshot(join(sourceDir, pinName), 8192);
  const pin = verifyPublicPin(sourcePin, expectedDigest);
  if (!existsSync(folder)) mkdirSync(folder, {mode:0o700});
  checkAncestors(folder,true);
  requireCondition(readdirSync(folder).every(name => name === keyName || name === pinName), 'Backup directory contains unexpected files.');
  const entries = [[keyName,sourceKey,1024*1024],[pinName,sourcePin,8192]];
  // Refuse mismatch before writing either file. Identical existing files can
  // be retained after an interrupted first run.
  for (const [name, bytes, limit] of entries) {
    const target = join(folder,name);
    if (existsSync(target)) requireCondition(snapshot(target,limit).equals(bytes), 'Existing backup differs; no overwrite.');
  }
  for (const [name, bytes] of entries) {
    const target = join(folder,name);
    if (!existsSync(target)) writeFileSync(target,bytes,{flag:'wx',mode:0o600});
  }
  for (const [name, bytes, limit] of entries) {
    requireCondition(snapshot(join(folder,name),limit).equals(bytes) &&
      snapshot(join(sourceDir,name),limit).equals(bytes), 'Backup or original changed; do not rely on it.');
  }
  return {folder,pin};
}

function localDrivePath(input) {
  requireCondition(typeof input === 'string' && /^[a-zA-Z]:[\\/]/.test(input), 'Use the full path to an existing local drive folder, not a network path.');
  const full = resolve(input);
  requireCondition(realpathSync(full).toLowerCase() === full.toLowerCase(), 'Redirected folder path is not allowed.');
  return full;
}

async function run() {
  requireCondition(process.platform === 'win32' && process.argv.length <= 3 && process.env.LOCALAPPDATA, 'Run from the Windows author machine.');
  const local = localDrivePath(process.env.LOCALAPPDATA);
  const sourceDir = join(local,'SyriacPlatform','OccasionProductionPublisher-v1');
  let input = process.argv[2];
  if (!input) {
    const rl = createInterface({input:process.stdin,output:process.stdout});
    try {
      console.log('Use a separate secure offline USB drive or external disk; do not use a synchronized folder.');
      input = (await rl.question('Full path to an existing folder on that disk (e.g. E:\\): ')).trim();
    } finally { rl.close(); }
  }
  const destinationParent = localDrivePath(input);
  requireCondition(parse(destinationParent).root.toLowerCase() !== parse(local).root.toLowerCase(), 'Backup needs a different drive from the original Windows profile.');
  requireCondition(!/(^|[\\/])(?:OneDrive[^\\/]*|Dropbox[^\\/]*|Google Drive[^\\/]*|iCloud[^\\/]*)([\\/]|$)/i.test(destinationParent), 'Do not use a cloud-synchronized folder.');
  const targetRoot = parse(destinationParent).root;
  const type = execFileSync('powershell.exe', ['-NoProfile','-NonInteractive','-Command',
    "([System.IO.DriveInfo]::new('" + targetRoot + "')).DriveType.ToString()"],
    {encoding:'utf8',timeout:15000,windowsHide:true}).trim();
  requireCondition(type === 'Removable' || type === 'Fixed', 'Backup target must be a local removable or fixed disk, not a mapped network drive.');
  // Drive letters alone do not establish separate physical media; the operator
  // must select the offline disk. This command never uploads or signs anything.
  const {folder,pin} = backupPublisher({sourceDir,destinationParent,expectedDigest:expectedSpki});
  console.log('BACKUP VERIFIED: ' + folder);
  console.log('PUBLIC PUBLISHER SPKI SHA256: ' + pin.spkiSha256);
  console.log('PUBLIC PUBLISHER SPKI HEX: ' + pin.publicKeySpkiHex);
  console.log('ENCRYPTED PUBLISHER BACKUP BYTE-IDENTICAL / NO CATALOG SIGNED / NO CLOUD WRITE');
}

if (process.argv[1] && pathToFileURL(resolve(process.argv[1])).href === import.meta.url) {
  run().catch(e => { console.error('STOP: ' + e.message); process.exitCode = 1; });
}
