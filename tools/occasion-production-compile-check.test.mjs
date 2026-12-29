// Source-contract checks only; actual Gradle graph/compilation is verified on Windows.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const settings=read('platform/settings.gradle.kts');
const shared=read('platform/shared/build.gradle.kts');
const app=read('platform/androidApp/build.gradle.kts');
const policy=settings.slice(settings.indexOf('// Production Occasions compile only:'));

test('production compile check permits exactly one non-packaging release task',()=>{
  assert.match(policy,/gradleProperty\("occasionProductionCompileCheck"\)/);
  assert.match(policy,/flag == "true" && requested == listOf\("androidApp:compileReleaseKotlin"\) && conflicts\.isEmpty\(\)/);
  for(const prop of ['occasionId','occasionReaderCompileCheck','occasionCommerceReaderIntegration',
    'remoteSandboxDevicePreview','occasionCommerceNetworkSandbox','occasionCommerceRestoreSdk',
    'publicationDraftRunId','publicationDraftSourceRoot','libraryPreviewOccasionIds','remoteCatalogContractTest']){
    assert.ok(policy.includes('"'+prop+'"'),prop);
  }
});
test('explicit shell compile never stages the existing development package',()=>{
  assert.match(shared,/val productionCompileCheck = providers\.gradleProperty\("occasionProductionCompileCheck"\)\.orNull == "true"/);
  assert.match(shared,/val developmentContentEnabled =\s*!productionCompileCheck &&/);
  assert.match(shared,/if \(\s*!productionCompileCheck && readerCompileCheck == null && !readerIntegrationEnabled && androidAppRequested/);
  assert.match(shared,/if \(developmentContentEnabled\) \{\s*customDirectory\(/);
});
test('Occasions APK and AAB packaging tasks depend on an unconditional failing guard',()=>{
  const block=app.slice(app.indexOf('// The release MainActivity is an isolated held entry point'));
  assert.match(block,/tasks\.register\("refuseOccasionsReleasePackaging"\)/);
  assert.match(block,/doLast \{\s*throw GradleException\(/);
  const match=block.match(/val heldOccasionsReleaseTasks = setOf\(([\s\S]+?)\)\s*tasks\.configureEach/);
  assert.ok(match);
  const tasks=[...match[1].matchAll(/"([^"]+)"/g)].map(x=>x[1]);
  for(const name of ['packageRelease','packageReleaseBundle','signReleaseBundle','assembleRelease',
    'bundleRelease','installRelease'])assert.ok(tasks.includes(name),name);
  assert.ok(tasks.every(name=>!name.includes('Debug')&&!name.includes('compile')&&!name.includes('Manifest')));
  assert.match(block,/if \(name in heldOccasionsReleaseTasks\) \{\s*dependsOn\(refuseOccasionsReleasePackaging\)/);
});

test('native production Integrity SDK included only in guarded compile; both prior wire tests actually selected',()=>{
  assert.match(shared,/val productionSdk = providers\.gradleProperty\("occasionProductionCompileCheck"\)\.orNull == "true"/);
  assert.match(shared,/if \(restoreSdk \|\| productionSdk\) \{\s*getByName\("androidMain"\)\.kotlin\.srcDir\("src\/occasionIntegritySdk\/kotlin"\)/);
  assert.match(shared,/if \(productionSdk\) \{\s*getByName\("androidMain"\)\.kotlin\.srcDir\("src\/occasionProductionIntegrity\/kotlin"\)/);
  assert.match(shared,/if \(restoreSdk \|\| productionSdk\) \{\s*implementation\(libs\.play\.integrity\)/);
  for(const name of ['OccasionProductionRestoreWireTest','OccasionProductionInstallationAdmissionTest','ProductionOccasionOnlineAdmissionTest'])
    assert.ok(shared.includes('filter.includeTestsMatching("org.syriacplatform.content.library.'+name+'")'));
});

test('only guarded native production and existing sandbox SDK modes include shared billing projection; no sandbox checkout in production',()=>{
  assert.match(shared,/if \(playHost \|\| playDevice \|\| checkoutHost \|\| networkFixture \|\| productionSdk\) \{\s*getByName\("androidMain"\)\.kotlin\.srcDir\("src\/playBillingSdkProjection\/kotlin"\)/);
  assert.match(shared,/if \(playHost \|\| playDevice \|\| checkoutHost \|\| networkFixture \|\| productionSdk\) \{\s*implementation\(libs\.play\.billing\)/);
  assert.match(shared,/if \(playHost \|\| playDevice \|\| checkoutHost \|\| networkFixture\) \{\s*getByName\("androidMain"\)\.kotlin\.srcDir\("src\/playBillingReadOnly\/kotlin"\)/);
  assert.match(shared,/if \(checkoutHost \|\| networkFixture\) \{\s*getByName\("androidMain"\)\.kotlin\.srcDir\("src\/occasionCommerceCheckout\/kotlin"\)/);
  assert.match(shared,/filter\.includeTestsMatching\("org\.syriacplatform\.content\.library\.ProductionOccasionInventoryReaderTest"\)/);
});

test('real-app version 3 is release-only, without a live endpoint or SDK packaging change',()=>{
  assert.match(app,/onVariants\(selector\(\)\.withBuildType\("release"\)\) \{ variant ->\s*variant\.outputs\.forEach \{ output ->\s*output\.versionCode\.set\(3\)/);
  const client=read('platform/androidApp/src/release/kotlin/org/syriacplatform/ProductionInternalIntegrityClient.kt');
  const owner=read('platform/shared/src/occasionProductionIntegrity/kotlin/org/syriacplatform/content/library/AndroidNativeProductionOccasionOwner.kt');
  assert.match(client,/tokenSource\.prepare\(\)[\s\S]*post\("\/internal-integrity\/challenge"[\s\S]*tokenSource\.requestToken\(internalAppRequestHash\(id\)\)[\s\S]*post\("\/internal-integrity\/verify"/);
  assert.match(client,/instanceFollowRedirects = false/);
  assert.match(client,/body\.opt\("productionAdmission"\) == false && body\.opt\("commerceEnabled"\) == false/);
  assert.match(owner,/fun createNativeInternalAppIntegrityTokenSource[\s\S]*879756913301L, setOf\(3L\)[\s\S]*isReviewedProductionOccasionHost\(app, localCheck\)/);
});


test('verification launcher is selected only in exact compile mode and does not unlock packaging',()=>{
  assert.ok(app.includes('if (internalCompile) "src/productionInternalCompile/kotlin" else "src/heldRelease/kotlin"'));
  const launch=read('platform/androidApp/src/productionInternalCompile/kotlin/org/syriacplatform/OccasionReleaseContent.kt');
  const held=read('platform/androidApp/src/heldRelease/kotlin/org/syriacplatform/OccasionReleaseContent.kt');
  const activity=read('platform/androidApp/src/release/kotlin/org/syriacplatform/MainActivity.kt');
  assert.match(activity,/OccasionReleaseContent\(\)/);
  assert.ok(launch.includes('https://syriac-occasion-integrity-internal-879756913301.europe-west1.run.app'));
  assert.ok(launch.includes('PasswordVisualTransformation()'));
  assert.ok(launch.includes('capability = ""'));
  assert.ok(launch.includes('ProductionInternalIntegrityClient(origin, source).check(oneTime)'));
  assert.ok(!launch.includes('rememberSaveable')&&!launch.includes('LaunchedEffect'));
  assert.ok(!held.includes('ProductionInternalIntegrityClient')&&!held.includes('https://'));
});
