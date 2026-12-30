// Source-contract checks only; actual Gradle graph/compilation is verified on Windows.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const settings=read('platform/settings.gradle.kts');
const shared=read('platform/shared/build.gradle.kts');
const app=read('platform/androidApp/build.gradle.kts');
const policy=settings.slice(settings.indexOf('// Real-app production internal candidate:'));

test('production internal modes permit only mutually exclusive exact compile or unsigned AAB task',()=>{
  assert.match(policy,/gradleProperty\("occasionProductionCompileCheck"\)/);
  assert.ok(policy.includes('productionCompileFlag == "true" && productionBundleFlag == null'));
  assert.ok(policy.includes('productionBundleFlag == "true" && productionCompileFlag == null'));
  assert.ok(policy.includes('compileOnly && requested == listOf("androidApp:compileReleaseKotlin")'));
  assert.ok(policy.includes('bundleOnly && requested == listOf("androidApp:bundleRelease")'));
  assert.ok(policy.includes('conflicts.isEmpty()'));
  assert.ok(policy.includes('android.injected.signing.store.password'));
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
test('general release packaging stays blocked, including APK and install in internal unsigned mode',()=>{
  const block=app.slice(app.indexOf('// General release packaging remains held'));
  assert.match(block,/tasks\.register\("refuseOccasionsReleasePackaging"\)/);
  assert.match(block,/doLast \{\s*throw GradleException\(/);
  const match=block.match(/val heldOccasionsReleaseTasks = setOf\(([\s\S]+?)\)\s*val internalUnsignedBundleTasks/);
  assert.ok(match);
  const tasks=[...match[1].matchAll(/"([^"]+)"/g)].map(x=>x[1]);
  for(const name of ['packageRelease','packageReleaseBundle','signReleaseBundle','assembleRelease',
    'bundleRelease','installRelease'])assert.ok(tasks.includes(name),name);
  assert.ok(tasks.every(name=>!name.includes('Debug')&&!name.includes('compile')&&!name.includes('Manifest')));
  assert.ok(block.includes('if (name in heldOccasionsReleaseTasks && !(internalBundleOnly && name in internalUnsignedBundleTasks))'));
  assert.deepEqual([...block.match(/val internalUnsignedBundleTasks = setOf[(]([^)]*)[)]/)[1].matchAll(/"([^"]+)"/g)].map(x=>x[1]),['bundleRelease','packageReleaseBundle','signReleaseBundle','buildReleasePreBundle']);
  assert.ok(app.includes('if (internalBundleOnly) signingConfig = null'));
});

test('native production Integrity SDK included only in guarded modes; prior wire tests selected',()=>{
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

test('real-app version 3 is release-only, without a live endpoint',()=>{
  assert.match(app,/onVariants\(selector\(\)\.withBuildType\("release"\)\) \{ variant ->\s*variant\.outputs\.forEach \{ output ->\s*if \(billingInternalBundle\) \{\s*output\.versionCode\.set\(6\)[\s\S]*?\} else if \(firstFreeLibraryUiBundle\) \{\s*output\.versionCode\.set\(5\)[\s\S]*?\} else if \(firstFreeLibraryCompile\) \{\s*output\.versionCode\.set\(4\)[\s\S]*?\} else \{\s*output\.versionCode\.set\(3\)/);
  const client=read('platform/androidApp/src/release/kotlin/org/syriacplatform/ProductionInternalIntegrityClient.kt');
  const owner=read('platform/shared/src/occasionProductionIntegrity/kotlin/org/syriacplatform/content/library/AndroidNativeProductionOccasionOwner.kt');
  assert.match(client,/tokenSource\.prepare\(\)[\s\S]*post\("\/internal-integrity\/challenge"[\s\S]*tokenSource\.requestToken\(internalAppRequestHash\(id\)\)[\s\S]*post\("\/internal-integrity\/verify"/);
  assert.match(client,/instanceFollowRedirects = false/);
  assert.match(client,/body\.opt\("productionAdmission"\) == false && body\.opt\("commerceEnabled"\) == false/);
  assert.match(owner,/fun createNativeInternalAppIntegrityTokenSource[\s\S]*879756913301L, setOf\(3L\)[\s\S]*isReviewedProductionOccasionHost\(app, localCheck\)/);
});


test('verification launcher selected only in guarded modes and ordinary release remains held',()=>{
  assert.ok(app.includes('if (internalVerification) "src/productionInternalCompile/kotlin" else "src/heldRelease/kotlin"'));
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


test('new real-app internal bundle excludes development staging and uses explicit verification-only manifest',()=>{
  for(const marker of ['val productionSdk','val productionCompileCheck']) {
    const start=shared.indexOf(marker);
    assert.ok(shared.slice(start,start+250).includes('gradleProperty("occasionProductionInternalBundle").orNull == "true"'));
  }
  assert.match(app,/if \(internalVerification\) \{\s*sourceSets.getByName\("release"\).manifest.srcFile\(\s*if \(billingInternalBundle\) "src\/productionBillingInternal\/AndroidManifest.xml"\s*else "src\/productionInternalCompile\/AndroidManifest.xml"\s*\)/);
  const manifest=read('platform/androidApp/src/productionInternalCompile/AndroidManifest.xml');
  assert.ok(manifest.includes('android.permission.INTERNET'));
  assert.ok(manifest.includes('android:name="com.android.vending.BILLING" tools:node="remove"'));
  assert.ok(manifest.includes('android:allowBackup="false" android:usesCleartextTraffic="false"'));
  assert.ok(manifest.includes('tools:replace="android:allowBackup"'));
});
test('one operator action builds exact real-app unsigned bundle in clean detached worktree and retains inventory',()=>{
  const script=read('tools/occasion-production/Build-HeldRealAppInternalV3.ps1');
  for(const p of ['worktree add --detach $candidate $head','ls-files --others --ignored --exclude-standard',
    "':androidApp:bundleRelease' '-PoccasionProductionInternalBundle=true'","'--no-build-cache'","'--no-configuration-cache'",
    'UNSIGNED_AAB_SHA256=','REVIEW BEFORE SIGNING / NOT UPLOADED','com.android.vending.BILLING',
    '[ValidateRange(1,10)][int]$Attempt = 1','if ($Attempt -gt 1) { $candidateName += "-$Attempt" }'])assert.ok(script.includes(p),p);
  for(const p of ['jarsigner.exe','keytool.exe','gcloud','curl.exe','Publish-','Remove-Item'])assert.ok(!script.includes(p),p);
});

test('V3 signing uses the exact reviewed original and pinned existing upload identity',()=>{
  const script=read('tools/occasion-production/Sign-HeldRealAppV3.ps1');
  const audit=read('tools/occasion-production/HeldRealAppV3SignedAudit.java');
  for(const pin of ['95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa',
    '99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd','15025022']){
    assert.ok(script.includes(pin));assert.ok(audit.includes(pin));
  }
  assert.match(audit,/e4c068d2276436c7c2b3d6c9b55bbec7152fc9684dd2adfe6c87abb44128953b/);
  assert.match(audit,/getCodeSigners\(\)/);
  assert.match(audit,/sha\(b\)\)\.equals\(mf\.getAttributes/);
  assert.ok(audit.includes('chain.size()==1&&Arrays.equals(chain.get(0).getEncoded(),der)'));
  assert.ok(audit.includes('jar.size()==all.size()'));
});
test('V3 signing is explicitly confirmed, performs read-only review and moves only verified separate output',()=>{
  const script=read('tools/occasion-production/Sign-HeldRealAppV3.ps1');
  assert.match(script,/Read-Host 'Type SIGN HELD MADDONO V3 INTERNAL AAB to continue'/);
  assert.match(script,/& \$audit \| Out-Null/);
  assert.match(script,/-signedjar \$pending \$bundle \$alias/);
  assert.match(script,/& \$java \$signedAudit \$bundle \$pending \$cert/);
  assert.match(script,/\[IO\.File\]::Move\(\$pending,\$signed\)/);
  assert.doesNotMatch(script,/-storepass|-keypass|gradlew|Invoke-WebRequest|gcloud |wrangler /i);
});
