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
test('V4 is a separate exact compile or unsigned bundle selection; existing V3 path is unchanged',()=>{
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
  assert.match(runtime,/return \(!firstFreeOnly \|\| isFirstFreeLibraryTarget\(target\)\) && allowOnlineAction\(\)/);
  assert.equal([...runtime.matchAll(/if \(!permitsAcquisition\(target\)\) onlineRefused\(\)/g)].length,2);
});
test('no paid coordinator, receipt verifier, paid media, native price or checkout in first free owner',()=>{
  assert.match(config,/require\(pin == null && receiptSpkiSha256 == null && priceReader == null &&\s*checkoutPort == null/);
  assert.match(config,/override fun verify[^\n]*= false/);
  assert.match(runtime,/if \(firstFreeOnly\) null else owner\(scope\)/);
  assert.match(runtime,/if \(firstFreeOnly\) return OccasionAuthorityOutcome.REFUSED/);
  assert.match(runtime,/allowPaid = activeNetwork != null && \(!firstFreeOnly \|\| internalPaidTest != null\)/);
  const firstFreeOwner=owner.split('private const val INTERNAL_PAID_HOST')[0];
  assert.doesNotMatch(firstFreeOwner,/isolatedPaidFactory|AndroidInternalTestOccasionPaidPort/);
  assert.match(config,/require\(isolatedPaidFactory == null \|\| firstFreeOnly\)/);
  assert.match(owner,/receiptSpki = null, receiptSpkiSha256 = null, inventory = \{ null \}/);
  assert.match(owner,/priceReader = null, checkoutPort = null, firstFreeOnly = true/);
});
test('same reader owner, explicit enrollment, public ID only and Standard Integrity, no diagnostic transfer',()=>{
  assert.match(owner,/879756913301L, setOf\(4L, 5L, 6L\)/);
  assert.match(owner,/createStandardOccasionIntegrityProvider/);
  assert.match(owner,/openReviewedProduction/);
  assert.match(owner,/com.android.vending.BILLING/);
  assert.match(ui,/run\(app, reader, enroll = false, open = true\)/);
  assert.match(ui,/run\(app, reader, enroll = true, open = false\)/);
  assert.match(ui,/reader.start\(app, commerceBinding = host\)/);
  assert.match(ui,/OccasionLibraryPreviewContent\(reader\)/);
  assert.doesNotMatch(ui,/challenge\.json|proof\.json|receiver-private|ProductionInternalIntegrityClient/);
});

test('V4 unsigned bundle is a separate explicit flag and produces a binary reviewed inventory before signing',()=>{
  assert.match(settings,/firstFreeLibraryBundleFlag == "true" &&\s*firstFreeLibraryCompileFlag == null && productionBundleFlag == "true" && productionCompileFlag == null/);
  assert.match(app,/gradleProperty\("occasionProductionFreeLibraryInternalBundle"\)\.orNull == "true"/);
  const build=read('tools/occasion-production/Build-HeldRealAppInternalV4.ps1');
  const audit=read('tools/occasion-production/HeldRealAppV4Audit.java');
  assert.ok(build.includes("':androidApp:bundleRelease' '-PoccasionProductionInternalBundle=true' '-PoccasionProductionFreeLibraryInternalBundle=true'"));
  assert.ok(build.includes('worktree add --detach $candidate $head'));
  assert.match(build,/HeldRealAppV4Audit.java[\s\S]*& \$java \$audit \$aab.FullName \$hash/);
  assert.match(audit,/expect\(m,"android:versionCode","4"\)/);
  for(const name of ['FirstFreeLibraryStartupModel','AndroidFirstFreeLibraryOwnerKt','OccasionLibraryPreviewModel','StandardIntegrityManager'])assert.ok(audit.includes(name));
  assert.doesNotMatch(build,/-storepass|-keypass|jarsigner|gcloud|Invoke-WebRequest/);
});

test('V4 signing requires exact observed retained AAB and V3 policy/assets baseline before password prompts',()=>{
  const sign=read('tools/occasion-production/Sign-HeldRealAppV4.ps1');
  const audit=read('tools/occasion-production/HeldRealAppV4Audit.java');
  const signed=read('tools/occasion-production/HeldRealAppV4SignedAudit.java');
  for(const h of ['52835237bfb94afa5c7d98e881c7b6010d22d78359da755bd51f9d6ddddc1aa7','5aa07507bad25f5b67db349c090edfaf6390fba2c343471ed02ad6a5b9eaa5a0']){
    for(const code of [sign,audit,signed])assert.ok(code.includes(h));
  }
  assert.match(audit,/normalizedManifest\(b,"3","1.0-internal"\)/);
  assert.match(audit,/require\(before.equals\(after\)/);
  assert.match(audit,/require\(changes.isEmpty\(\)/);
  assert.match(sign,/& \$java \$audit \$bundle \$unsignedPin '15029551' \$v3[\s\S]*Read-Host 'Type SIGN HELD MADDONO V4 INTERNAL AAB[\s\S]*& \$keytool -exportcert[\s\S]*& \$jarsigner/);
  assert.doesNotMatch(sign,/-storepass|-keypass|gradlew|gcloud|Invoke-WebRequest/);
  assert.match(signed,/getCodeSigners\(\)/);
});

test('only the two observed DEX-dependent ART profile changes may differ in retained V4',()=>{
  const audit=read('tools/occasion-production/HeldRealAppV4Audit.java');
  assert.match(audit,/static final String PROFILE="BUNDLE-METADATA\/com.android.tools.build.profiles\/baseline.prof";/);
  assert.match(audit,/static final String PROFILE_METADATA="BUNDLE-METADATA\/com.android.tools.build.profiles\/baseline.profm";/);
  assert.match(audit,/REVIEWED_PROFILES=Set.of\(PROFILE,PROFILE_METADATA\)/);
  assert.match(audit,/else if\(REVIEWED_PROFILES.contains\(name\)\)\{[\s\S]*checkProfile\(name,b\)[\s\S]*checkProfile\(name,updated\)/);
  assert.match(audit,/require\(changedProfiles.equals\(REVIEWED_PROFILES\)/);
  assert.match(audit,/require\(changes.isEmpty\(\)/);
});

test('V5 preserves guarded V4 identity and accepts only the author-confirmed visual asset',()=>{
  assert.match(settings,/firstFreeLibraryUiFlag == "true" &&[\s\S]*firstFreeLibraryBundleFlag == "true" && productionBundleFlag == "true"/);
  assert.match(settings,/parchment.length\(\) == 404122L[\s\S]*MessageDigest.getInstance\("SHA-256"\)/);
  assert.match(app,/if \(firstFreeLibraryUiBundle\) \{[\s\S]*assets.directories.add\([\s\S]*held-v5-ui-assets/);
  assert.match(app,/output.versionCode.set\(5\)[\s\S]*output.versionCode.set\(4\)[\s\S]*output.versionCode.set\(3\)/);
  const build=read('tools/occasion-production/Build-HeldRealAppInternalV5.ps1');
  const audit=read('tools/occasion-production/HeldRealAppV5Audit.java');
  for(const code of [settings,build,audit])assert.ok(code.includes('a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7'));
  assert.match(build,/Assert-Parchment \$image[\s\S]*\[IO.File\]::Copy\(\$image,\$stagedImage,\$false\)[\s\S]*Assert-Parchment \$stagedImage/);
  assert.match(build,/& \$java \$audit \$aab.FullName \$hash[\s\S]*held-v5-review.json/);
  assert.match(audit,/normalizedManifest\(bytes,"4","1.0-internal-library"\)/);
  assert.match(audit,/!seen.contains\(n\)&&!n.equals\(PARCHMENT\)/);
  assert.match(audit,/require\(unexpected.isEmpty\(\)/);
  assert.doesNotMatch(build,/-storepass|-keypass|jarsigner|gcloud|Invoke-WebRequest/);
});

test('V5 signed copy is tied to the retained audited receipt and existing upload certificate',()=>{
  const sign=read('tools/occasion-production/Sign-HeldRealAppV5.ps1');
  const signed=read('tools/occasion-production/HeldRealAppV5SignedAudit.java');
  assert.match(sign,/\(Hash \$receipt\) -cne \$receiptHash/);
  assert.match(sign,/& \$java \$audit \$bundle \$unsignedPin \(\[string\]\$unsignedBytes\) \$v4 \$parchmentSha[\s\S]*Read-Host 'Type SIGN HELD MADDONO V5 INTERNAL AAB[\s\S]*& \$keytool -exportcert[\s\S]*& \$jarsigner[\s\S]*& \$java \$signedAudit \$bundle \$pending \$cert \$unsignedPin \(\[string\]\$unsignedBytes\) \$payloadPin/);
  assert.match(signed,/getCodeSigners\(\)/);
  assert.match(signed,/equals\(PAYLOAD\)/);
  assert.doesNotMatch(sign,/-storepass|-keypass|gradlew|gcloud|Invoke-WebRequest/);
});
