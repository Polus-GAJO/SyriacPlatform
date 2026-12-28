// Source-level tests; Android compilation and merged artifact checks remain separate.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,existsSync} from 'node:fs';
import {createHash} from 'node:crypto';
const root=new URL('../',import.meta.url);
const read=p=>readFileSync(new URL(p,root),'utf8');
const app='platform/androidApp/src/';
const activity='kotlin/org/syriacplatform/MainActivity.kt';
test('release launcher does not fall through to the debug/author reader',()=>{
  assert.equal(existsSync(new URL(app+'main/'+activity,root)),false);
  const debug=read(app+'debug/'+activity),release=read(app+'release/'+activity);
  assert.match(debug,/hasPreviewCatalog\(applicationContext\)/);
  assert.match(debug,/DefaultPlatformDependencies\.create\(\)/);
  assert.match(release,/class MainActivity : ComponentActivity\(\)/);
  assert.doesNotMatch(release,/hasPreviewCatalog|DefaultPlatformDependencies|OfflineCommerceOwner|AndroidOccasionCommerceRuntime|assets\.open/);
  assert.match(read('platform/androidApp/build.gradle.kts'),/dependsOn\(refuseOccasionsReleasePackaging\)/);
});
test('Android catalog review and local signing use the same dedicated publisher pin',()=>{
  const pin=JSON.parse(read('services/occasion-commerce/production-publisher-pin.json'));
  const android=read('platform/shared/src/androidMain/kotlin/org/syriacplatform/content/library/AndroidProductionOccasionCatalog.kt');
  const java=read('tools/publication/SignFirstOccasionCatalog.java');
  assert.ok(android.includes('"'+pin.keyId+'"')&&android.includes('"'+pin.publicKeySpkiHex+'"')&&android.includes('"'+pin.spkiSha256+'"'));
  const digest=createHash('sha256').update(Buffer.from(pin.publicKeySpkiHex,'hex')).digest('hex');
  assert.ok(java.includes('"'+digest+'"'));
  assert.match(android,/OccasionCatalogHistory\(DistributionChannel\.PRODUCTION, verifier, 1L, minimumCurrentSequence\)/);
  assert.match(java,/System\.console\(\)/);
  assert.match(java,/console\.readPassword\(/);
  assert.match(java,/StandardOpenOption\.CREATE_NEW/);
  assert.match(java,/APPROVE FIRST PRODUCTION CATALOG/);
});
