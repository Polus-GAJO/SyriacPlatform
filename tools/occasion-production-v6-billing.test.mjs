// V6 product registration only. No Android/device, Play or cloud operations.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync, writeFileSync, mkdtempSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {spawnSync} from 'node:child_process';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const settings=read('platform/settings.gradle.kts');
const app=read('platform/androidApp/build.gradle.kts');
const oldManifest=read('platform/androidApp/src/productionInternalCompile/AndroidManifest.xml');
const manifest=read('platform/androidApp/src/productionBillingInternal/AndroidManifest.xml');
const owner=read('platform/shared/src/occasionProductionFreeLibrary/kotlin/org/syriacplatform/content/library/AndroidFirstFreeLibraryOwner.kt');
const shared=read('platform/shared/build.gradle.kts');
const audit=read('tools/occasion-production/HeldRealAppV6Audit.java');
const build=read('tools/occasion-production/Build-HeldRealAppInternalV6.ps1');
const sign=read('tools/occasion-production/Sign-HeldRealAppV6.ps1');
const marker='V6 BASELINE MATCH / BILLING PERMISSION ONLY MANIFEST POLICY CHANGE / SAME DEPENDENCIES, NATIVE, RESOURCES AND ASSETS';
const parchment='a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89';

test('V6 inherits the exact guarded V5 mode; only the manifest permission and version change',()=>{
  assert.match(settings,/billingInternalFlag == null \|\| \(billingInternalFlag == "true" &&\s*firstFreeLibraryUiFlag == "true" &&/);
  assert.ok(settings.includes(parchment));
  assert.match(app,/if \(billingInternalBundle\) "src\/productionBillingInternal\/AndroidManifest.xml"\s*else "src\/productionInternalCompile\/AndroidManifest.xml"/);
  assert.match(app,/if \(billingInternalBundle\) \{\s*output.versionCode.set\(6\)\s*output.versionName.set\("1.0-internal-library-billing"\)/);
  assert.equal(manifest.split('\n').filter(l=>!l.includes('<!--')).join('\n'),
    oldManifest.replace(' tools:node="remove"','').split('\n').filter(l=>!l.includes('<!--')).join('\n'));
  assert.match(shared,/if \(playHost \|\| playDevice \|\| checkoutHost \|\| networkFixture \|\| productionSdk\) \{\s*implementation\(libs.play.billing\)/);
});
test('V6 admission checks the same installed Play signer; Billing is declaration only, not online admission or checkout',()=>{
  assert.match(owner,/setOf\(4L, 5L, 6L\)/);
  assert.match(owner,/require\(isReviewedProductionOccasionHost\(it, playPolicy\)\)/);
  assert.match(owner,/require\(billingDeclared == \(version == 6L\)\)/);
  assert.match(owner,/if \(version != 6L\) \{\s*require\(it.checkSelfPermission/);
  assert.match(owner,/receiptSpki = null, receiptSpkiSha256 = null, inventory = \{ null \}/);
  assert.match(owner,/priceReader = null, checkoutPort = null, firstFreeOnly = true/);
  assert.doesNotMatch(owner,/launchBillingFlow|createNativeProductionOccasionOwner|purchaseToken/);
});
test('V6 build and signing recheck exact V5 baseline and never upload',()=>{
  for(const s of [build,sign,audit]) assert.ok(s.includes(marker));
  for(const s of [build,audit]) assert.ok(s.includes('6c35e1299079fffcdc967f2d1093d5b577f772ab9fa18281e1c8c76642935a7e'));
  assert.match(build,/worktree add --detach \$candidate \$head/);
  assert.match(build,/-PoccasionProductionBillingInternalBundle=true/);
  assert.match(build,/\$permissions -cnotcontains 'com.android.vending.BILLING'/);
  assert.match(sign,/& \$java \$audit \$bundle \$unsignedPin \(\[string\]\$unsignedBytes\) \$v5 \$parchmentSha[\s\S]*Read-Host 'Type SIGN HELD MADDONO V6 INTERNAL AAB[\s\S]*& \$keytool -exportcert[\s\S]*& \$jarsigner[\s\S]*& \$java \$signedAudit/);
  assert.match(audit,/com.android.billingclient:billing:9.1.0/);
  assert.match(audit,/Lcom\/android\/billingclient\/api\/BillingClient;/);
  assert.doesNotMatch(build,/-storepass|-keypass|jarsigner|gcloud|Invoke-WebRequest/);
  assert.doesNotMatch(sign,/-storepass|-keypass|gradlew|gcloud|Invoke-WebRequest/);
});

// Tiny synthetic AAPT2 protobuf manifests exercise the actual Java
// normalizer. The real signed content / artifact pins are not replaced.
const v=n=>{const a=[];while(n>=128){a.push(n%128+128);n=Math.floor(n/128)}a.push(n);return Buffer.from(a)};
const field=(n,b)=>{b=Buffer.from(b);return Buffer.concat([v(n*8+2),v(b.length),b])};
const android='http://schemas.android.com/apk/res/android';
const attr=([k,value])=>Buffer.concat([
  ...(k.startsWith('android:')?[field(1,android)]:[]),
  field(2,k.replace(/^android:/,'')),field(3,value)
]);
const el=(name,attrs=[],children=[])=>field(1,Buffer.concat([field(3,name),
  ...attrs.map(a=>field(4,attr(a))),...children.map(c=>field(5,c))]));
const perm=(name,extra=[])=>el('uses-permission',[['android:name',name],...extra]);
const billing=perm('com.android.vending.BILLING');
const internet=perm('android.permission.INTERNET');
const appEl=(backup='false')=>el('application',[['android:allowBackup',backup],['android:usesCleartextTraffic','false']],[
  el('activity',[['android:name','org.syriacplatform.MainActivity'],['android:exported','true']])
]);
const m=(ver,perms,backup='false')=>el('manifest',[['package','org.syriacplatform'],
  ['android:versionCode',String(ver)],['android:versionName',ver===5?'1.0-internal-library-ui':'1.0-internal-library-billing']],
  [el('uses-sdk',[['android:minSdkVersion','26'],['android:targetSdkVersion','36']]),...perms,appEl(backup)]);
test('actual V6 manifest normalizer accepts one precise permission and rejects all other structural changes',()=>{
  const dir=mkdtempSync(join(tmpdir(),'maddono-v6-manifest-'));
  try{
    const cases=[m(5,[internet]),m(6,[internet,billing]),m(6,[internet]),
      m(6,[internet,billing,billing]),m(6,[internet,perm('com.android.vending.BILLING',[['android:maxSdkVersion','35']])]),
      m(6,[internet,billing,perm('android.permission.CAMERA')]),m(6,[internet,billing],'true'),m(5,[internet,billing])];
    const paths=cases.map((x,i)=>{const p=join(dir,i+'.pb');writeFileSync(p,x);return p;});
    const helper=`
public class V6ManifestProbe {
    public static void main(String[] args)throws Exception {
        var base=HeldRealAppV6Audit.normalizedManifest(Files.readAllBytes(Path.of(args[0])),"5","1.0-internal-library-ui",false);
        for(int i=1;i<args.length;i++){
            boolean ok=false;
            try{ok=base.equals(HeldRealAppV6Audit.normalizedManifest(Files.readAllBytes(Path.of(args[i])),"6","1.0-internal-library-billing",true));}
            catch(IllegalArgumentException ignored){}
            if(ok!=(i==1))throw new AssertionError("Unexpected manifest result "+i);
        }
        System.out.println("V6 MANIFEST DELTA VERIFIED");
    }
}
`;
    const source=join(dir,'V6ManifestProbe.java');
    writeFileSync(source,audit.replace('public final class HeldRealAppV6Audit',helper+'final class HeldRealAppV6Audit'));
    const r=spawnSync('java',[source,...paths],{encoding:'utf8',timeout:60000});
    assert.equal(r.error,undefined,r.error?.message);
    assert.equal(r.status,0,r.stderr);
    assert.match(r.stdout,/V6 MANIFEST DELTA VERIFIED/);
  }finally{rmSync(dir,{recursive:true,force:true})}
});
