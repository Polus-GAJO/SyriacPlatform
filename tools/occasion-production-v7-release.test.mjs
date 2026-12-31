// Local source contracts and actual Java audit checks only; no Android/Play/cloud.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,writeFileSync,mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {spawnSync} from 'node:child_process';
import {createHash,generateKeyPairSync} from 'node:crypto';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const base='tools/occasion-production/';
const audit=read(base+'HeldRealAppV7Audit.java');
const signed=read(base+'HeldRealAppV7SignedAudit.java');
const build=read(base+'Build-HeldRealAppInternalV7.ps1');
const sign=read(base+'Sign-HeldRealAppV7.ps1');
const pin='fd71fa3c3d15c3f70731af44e9a6827130685bd168b8178064dd2d8b5012955b';
const accepted='abf921784166485227ea099ca3638c309670c612';
const marker='V7 BASELINE MATCH / SAME MANIFEST POLICY, DEPENDENCIES, NATIVE, RESOURCES AND PRIOR ASSETS / EXACT PUBLIC TEST CONFIG ADDED';
const sha=b=>createHash('sha256').update(b).digest('hex');
test('V7 build and signing retain exact V6, native tested platform and only public config',()=>{
  for(const source of [audit,build,sign])assert.ok(source.includes(marker));
  for(const source of [audit,build])assert.ok(source.includes(pin));
  for(const source of [build,sign])assert.ok(source.includes(accepted));
  assert.match(build,/git -C \$repo diff --quiet \$accepted \$head -- platform/);
  assert.match(sign,/git -C \$repo diff --quiet \$acceptedAudit \$head -- platform/);
  assert.match(build,/worktree add --detach \$candidate \$head/);
  assert.match(build,/\[IO.File\]::Copy\(\$PublicConfigPath,\$stagedConfig,\$false\)/);
  assert.match(build,/-PoccasionProductionPaidLibraryInternalBundle=true.*-PoccasionProductionPaidPublicConfigSha256=/);
  assert.match(build,/publicConfigSha256=\$PublicConfigSha256/);
  assert.match(sign,/\$proof = @\(& \$java \$audit \$bundle \$unsignedPin \(\[string\]\$unsignedBytes\) \$v6 \$parchmentSha \$configPin\)/);
  assert.match(sign,/\$java \$audit '--config-only' \$stagedConfig \$configPin[\s\S]*& \$jarsigner[\s\S]*& \$java \$signedAudit/);
  assert.match(audit,/Lorg\/syriacplatform\/PaidLibraryStartupModel;/);
  assert.match(audit,/Lorg\/syriacplatform\/content\/library\/AndroidInternalTestOccasionPaidPort;/);
  assert.match(signed,/result.containsKey\("base\/assets\/maddono-internal-paid.properties"\)/);
  assert.doesNotMatch(build,/-storepass|-keypass|jarsigner|gcloud|Invoke-WebRequest/);
  assert.doesNotMatch(sign,/-storepass|-keypass|gradlew|gcloud|Invoke-WebRequest/);
});
test('actual Java V7 audit accepts only canonical live config and exact version-only manifest change',()=>{
  const dir=mkdtempSync(join(tmpdir(),'v7-release-audit-'));
  try{
    const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'});
    const tester='sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c';
    const expiry=Date.now()+3600000;
    const cfg=['schema=1','versionCode=7','host=syriac-occasion-library-paid-test-879756913301.europe-west1.run.app',
      'tester='+tester,'receiptSpkiHex='+key.toString('hex'),'receiptPin=sha256:'+sha(key),'expiresAtMs='+expiry,''].join('\n');
    const configs=[cfg,cfg.replace('versionCode=7','versionCode=6'),cfg.replace(String(expiry),String(Date.now()-1000)),
      cfg.replace(sha(key),'0'.repeat(64)),cfg+'secret=forbidden\n',cfg.replaceAll('\n','\r\n')];
    const cpaths=configs.map((v,i)=>{const p=join(dir,'config'+i);writeFileSync(p,v);return p;});
    const vari=n=>{const a=[];while(n>=128){a.push(n%128+128);n=Math.floor(n/128)}a.push(n);return Buffer.from(a)};
    const field=(n,b)=>{b=Buffer.from(b);return Buffer.concat([vari(n*8+2),vari(b.length),b])};
    const android='http://schemas.android.com/apk/res/android';
    const attr=([k,value])=>Buffer.concat([...(k.startsWith('android:')?[field(1,android)]:[]),
      field(2,k.replace(/^android:/,'')),field(3,value)]);
    const el=(name,attrs=[],children=[])=>field(1,Buffer.concat([field(3,name),...attrs.map(a=>field(4,attr(a))),...children.map(c=>field(5,c))]));
    const perm=name=>el('uses-permission',[['android:name',name]]);
    const m=(ver,perms,backup='false')=>el('manifest',[['package','org.syriacplatform'],['android:versionCode',String(ver)],
      ['android:versionName',ver===6?'1.0-internal-library-billing':'1.0-internal-library-paid-test']],
      [...perms,el('application',[['android:allowBackup',backup],['android:usesCleartextTraffic','false']])]);
    const internet=perm('android.permission.INTERNET'),billing=perm('com.android.vending.BILLING');
    const cases=[m(6,[internet,billing]),m(7,[internet,billing]),m(7,[internet]),m(7,[internet,billing,billing]),
      m(7,[internet,billing,perm('android.permission.CAMERA')]),m(7,[internet,billing],'true')];
    const paths=cases.map((v,i)=>{const p=join(dir,'manifest'+i);writeFileSync(p,v);return p;});
    const helper=`
public class V7AuditProbe {
    public static void main(String[] args)throws Exception {
        for(int i=0;i<6;i++){
            byte[] b=Files.readAllBytes(Path.of(args[i]));
            boolean ok=false;
            try{HeldRealAppV7Audit.validateConfig(b,HeldRealAppV7Audit.hash(b));ok=true;}catch(Exception ignored){}
            if(ok!=(i==0))throw new AssertionError("Unexpected config result "+i);
        }
        boolean digestOk=false;
        try{HeldRealAppV7Audit.validateConfig(Files.readAllBytes(Path.of(args[0])),"0".repeat(64));digestOk=true;}catch(Exception ignored){}
        if(digestOk)throw new AssertionError("Accepted wrong config digest");
        var base=HeldRealAppV7Audit.normalizedManifest(Files.readAllBytes(Path.of(args[6])),"6","1.0-internal-library-billing",true);
        for(int i=7;i<args.length;i++){
            boolean ok=false;
            try{ok=base.equals(HeldRealAppV7Audit.normalizedManifest(Files.readAllBytes(Path.of(args[i])),"7","1.0-internal-library-paid-test",true));}
            catch(Exception ignored){}
            if(ok!=(i==7))throw new AssertionError("Unexpected manifest result "+i);
        }
        System.out.println("V7 PUBLIC CONFIG AND MANIFEST VERIFIED");
    }
}
`;
    const file=join(dir,'V7AuditProbe.java');
    writeFileSync(file,audit.replace('public final class HeldRealAppV7Audit',helper+'final class HeldRealAppV7Audit'));
    const r=spawnSync('java',[file,...cpaths,...paths],{encoding:'utf8',timeout:60000});
    assert.equal(r.error,undefined,r.error?.message);
    assert.equal(r.status,0,r.stderr);
    assert.match(r.stdout,/V7 PUBLIC CONFIG AND MANIFEST VERIFIED/);
  }finally{rmSync(dir,{recursive:true,force:true});}
});
