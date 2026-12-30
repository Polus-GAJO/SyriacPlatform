// Source-contract checks; actual Android Gradle compile is still required.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const app=read('platform/androidApp/build.gradle.kts');
const settings=read('platform/settings.gradle.kts');
const base='platform/shared/src/androidMain/kotlin/org/syriacplatform/content/library/';
const runtime=read(base+'AndroidOccasionCommerceRuntime.kt');
const config=read(base+'AndroidProductionOccasionRuntimeConfig.kt');
const policy=read(base+'FirstFreeLibraryPolicy.kt');
const owner=read('platform/shared/src/occasionProductionFreeLibrary/kotlin/org/syriacplatform/content/library/AndroidFirstFreeLibraryOwner.kt');
const ui=read('platform/androidApp/src/productionFreeLibraryCompile/kotlin/org/syriacplatform/OccasionReleaseContent.kt');
test('V4 is separate compile-only selection, existing V3 bundle path remains unchanged',()=>{
  assert.match(settings,/firstFreeLibraryCompileFlag == "true" &&\s*productionCompileFlag == "true" && productionBundleFlag == null &&\s*gradle.startParameter.taskNames.map \{ it.trimStart\(':\'\) \} == listOf\("androidApp:compileReleaseKotlin"\)/);
  assert.match(app,/if \(firstFreeLibraryCompile\) "src\/productionFreeLibraryCompile\/kotlin"/);
  assert.match(app,/output.versionCode.set\(4\)[\s\S]*output.versionCode.set\(3\)/);
});
test('exact reviewed history and exact free target are fenced before durable update and online admission',()=>{
  const wire=read('tools/occasion-production/staged-wire.mjs');
  for(const sha of [...policy.matchAll(/(?:sha256:)?([a-f0-9]{64})"/g)].map(m=>m[1]))assert.ok(wire.includes(sha));
  assert.match(policy,/history.single\(\)/);
  assert.match(policy,/occasionId == 370L/);
  assert.match(runtime,/requireFirstFreeLibraryHistory\(source\)[\s\S]*history.authenticateExtension\(stored.orEmpty\(\), source\)[\s\S]*historyStore.write\(source\)/);
  assert.match(runtime,/requireFirstFreeLibraryHistory\(next\)[\s\S]*history.authenticateExtension\(envelopes, next\)/);
  assert.equal([...runtime.matchAll(/\(firstFreeOnly && !isFirstFreeLibraryTarget\(target\)\) \|\| !allowOnlineAction\(\)/g)].length,2);
});
test('no paid coordinator, receipt verifier, paid media, native price or checkout in first free owner',()=>{
  assert.match(config,/require\(pin == null && receiptSpkiSha256 == null && priceReader == null &&\s*checkoutPort == null/);
  assert.match(config,/override fun verify[^\n]*= false/);
  assert.match(runtime,/if \(firstFreeOnly\) null else owner\(scope\)/);
  assert.match(runtime,/if \(firstFreeOnly\) return OccasionAuthorityOutcome.REFUSED/);
  assert.match(runtime,/allowPaid = activeNetwork != null && !firstFreeOnly/);
  assert.match(owner,/receiptSpki = null, receiptSpkiSha256 = null, inventory = \{ null \}/);
  assert.match(owner,/priceReader = null, checkoutPort = null, firstFreeOnly = true/);
});
test('same reader owner, explicit enrollment, public ID only and Standard Integrity, no diagnostic transfer',()=>{
  assert.match(owner,/879756913301L, setOf\(4L\)/);
  assert.match(owner,/createStandardOccasionIntegrityProvider/);
  assert.match(owner,/openReviewedProduction/);
  assert.match(owner,/com.android.vending.BILLING/);
  assert.match(ui,/run\(app, reader, enroll = false, open = true\)/);
  assert.match(ui,/run\(app, reader, enroll = true, open = false\)/);
  assert.match(ui,/reader.start\(app, commerceBinding = host\)/);
  assert.match(ui,/OccasionLibraryPreviewContent\(reader\)/);
  assert.doesNotMatch(ui,/challenge\.json|proof\.json|receiver-private|ProductionInternalIntegrityClient/);
});
