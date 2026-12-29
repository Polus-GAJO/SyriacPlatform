// Local disposable test keys only. Never uses production credentials or network.
import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, writeFileSync, copyFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';

const root=join(dirname(fileURLToPath(import.meta.url)),'..');
const dir=join(root,'tools','occasion-production');
const source=join(dir,'HeldProductionInternalSignedBundleAudit.java');
const temp=mkdtempSync(join(tmpdir(),'held-signature-test-'));
const file=(n)=>join(temp,n);
const original=file('unsigned.aab'), signed=file('valid.aab'), cert=file('test.cer');
const otherCert=file('wrong.cer'), otherSigned=file('wrong-signer.aab');
const password='disposable-test-only';
const sha=p=>createHash('sha256').update(readFileSync(p)).digest('hex');
let unsignedHash, unsignedSize, certHash;
function run(cmd,args,ok=true){
  const r=spawnSync(cmd,args,{encoding:'utf8',timeout:60000});
  assert.ifError(r.error);
  if(ok) assert.equal(r.status,0,r.stdout+r.stderr);
  return r;
}
function java(args,ok=true){return run('java',args,ok)}
function driver(args,ok=true){return java(['-cp',temp,'DisposableSignatureDriver',...args],ok)}
function key(name,path) {
  const p=file(name+'.p12');
  run('keytool',['-genkeypair','-alias',name,'-keystore',p,'-storetype','PKCS12','-storepass',password,
    '-keyalg','RSA','-keysize','3072','-sigalg','SHA256withRSA','-validity','7','-dname','CN=Disposable '+name]);
  run('keytool',['-exportcert','-alias',name,'-keystore',p,'-storetype','PKCS12','-storepass',password,'-file',path]);
}
function sign(input,output,name='test'){
  java(['-m','jdk.jartool/sun.security.tools.jarsigner.Main','-keystore',file(name+'.p12'),
    '-storetype','PKCS12','-storepass',password,'-sigfile','MADDONO','-sigalg','SHA256withRSA',
    '-digestalg','SHA-256','-signedjar',output,input,name]);
}
function verify(u,s,c=cert,pin=certHash,ok=true){
  return driver(['verify',u,s,c,unsignedHash,String(unsignedSize),pin],ok);
}
function refused(r,reason){
  assert.notEqual(r.status,0,r.stdout+r.stderr);
  if(reason) assert.match(r.stderr,reason);
}
before(()=>{
  writeFileSync(file('DisposableSignatureDriver.java'),`
import java.nio.file.*;
import java.util.zip.*;
class DisposableSignatureDriver {
 public static void main(String[] a) throws Exception {
  if (a[0].equals("verify")) {
   System.out.println(HeldProductionInternalSignedBundleAudit.verifyPair(
     Path.of(a[1]),Path.of(a[2]),Path.of(a[3]),a[4],Long.parseLong(a[5]),a[6])); return;
  }
  try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(Path.of(a[1])))) {
   if (a[0].equals("make")) {
    for (var pair:HeldProductionInternalSignedBundleAudit.PAYLOAD.entrySet()) {
     out.putNextEntry(new ZipEntry(pair.getKey())); out.write(new byte[pair.getValue().intValue()]); out.closeEntry();
    }
   } else {
    try (ZipFile z=new ZipFile(a[2])) {
     var entries=z.entries(); while(entries.hasMoreElements()) {
      ZipEntry e=entries.nextElement();
      if(a[0].equals("remove") && e.getName().equals("META-INF/MADDONO.RSA")) continue;
      out.putNextEntry(new ZipEntry(e.getName()));
      byte[] b; try(var in=z.getInputStream(e)){b=in.readAllBytes();}
      if(a[0].equals("tamper") && e.getName().equals("base/dex/classes.dex")) b[0]^=1;
      out.write(b); out.closeEntry();
     }
    }
    if(a[0].equals("extra")) {out.putNextEntry(new ZipEntry("base/assets/forbidden"));out.write(1);out.closeEntry();}
   }
  }
 }
}
`);
  java(['-m','jdk.compiler/com.sun.tools.javac.Main','-d',temp,source,file('DisposableSignatureDriver.java')]);
  // Optional read-only actual AAB rehearsal input, never stored in repository.
  if(process.env.HELD_TEST_UNSIGNED_AAB) {
    copyFileSync(process.env.HELD_TEST_UNSIGNED_AAB,original);
    assert.equal(sha(original),'63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79');
  } else driver(['make',original]);
  unsignedHash=sha(original); unsignedSize=readFileSync(original).length;
  key('test',cert);key('other',otherCert);certHash=sha(cert);
  sign(original,signed);sign(original,otherSigned,'other');
});
after(()=>rmSync(temp,{recursive:true,force:true}));
test('valid disposable signature on every exact payload entry, original unchanged',()=>{
  assert.match(verify(original,signed).stdout,/Result\[digest=/);
  assert.equal(sha(original),unsignedHash);
});
test('wrong public DER pin refused',()=>{
  refused(verify(original,signed,otherCert,certHash,false),/certificate pin mismatch/);
});
test('valid signature with different signer refused',()=>{
  refused(verify(original,otherSigned,cert,certHash,false),/Wrong upload signer/);
});
test('unsigned archive refused',()=>{
  refused(verify(original,original,cert,certHash,false),/distinct/);
  copyFileSync(original,file('unsigned-copy.aab'));
  refused(verify(original,file('unsigned-copy.aab'),cert,certHash,false),/entry count/);
});
test('changed original refused',()=>{
  const b=readFileSync(original); b[0]^=1;writeFileSync(file('changed-original.aab'),b);
  refused(verify(file('changed-original.aab'),signed,cert,certHash,false),/Original AAB pin mismatch/);
});
test('changed signed payload refused',()=>{
  driver(['tamper',file('tampered.aab'),signed]);
  refused(verify(original,file('tampered.aab'),cert,certHash,false),/digest|Payload mismatch|signature/i);
});
test('extra unsigned payload refused',()=>{
  driver(['extra',file('extra.aab'),signed]);
  refused(verify(original,file('extra.aab'),cert,certHash,false),/entry count/);
});
test('missing signature block refused',()=>{
  driver(['remove',file('no-rsa.aab'),signed]);
  refused(verify(original,file('no-rsa.aab'),cert,certHash,false),/entry count/);
});
test('new valid signature on modified payload still refused',()=>{
  driver(['tamper',file('modified-unsigned.aab'),original]);
  sign(file('modified-unsigned.aab'),file('modified-signed.aab'));
  refused(verify(original,file('modified-signed.aab'),cert,certHash,false),/Payload mismatch/);
});
test('production CLI never accepts a disposable certificate or unpinned original',()=>{
  refused(java([source,original,signed,cert],false),/pin mismatch/);
});
test('wrapper has explicit confirmation, native prompts, no password flags or build/deploy commands',()=>{
  const ps=readFileSync(join(dir,'Sign-HeldProductionInternalCandidate.ps1'),'utf8');
  assert.match(ps,/Read-Host 'Type SIGN HELD MADDONO INTERNAL AAB to continue'/);
  assert.match(ps,/-signedjar \$pending \$bundle \$alias/);
  assert.match(ps,/\[IO\.File\]::Move\(\$pending,\$signed\)/);
  assert.match(ps,/\& \$audit/);assert.match(ps,/\& \$java \$signedAudit \$bundle \$pending \$cert/);
  assert.doesNotMatch(ps,/-storepass|-keypass|gradlew|Invoke-WebRequest|gcloud |wrangler /i);
});
