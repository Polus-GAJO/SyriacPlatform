// Source contracts only. The actual Kotlin guarded installer/reader host
// test must pass on the Android toolchain before any candidate is built.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const shared='platform/shared/src/';
const library=s=>shared+s+'/kotlin/org/syriacplatform/content/library/';
const runtime=read(library('androidMain')+'AndroidOccasionCommerceRuntime.kt');
const rights=read(library('commonMain')+'RemoteOccasionLibraryRights.kt');
const lib=read(library('commonMain')+'RemoteOccasionCommerceLibrary.kt');
const port=read(library('occasionProductionIntegrity')+'AndroidInternalTestOccasionPaidPort.kt');
const owner=read(library('occasionProductionFreeLibrary')+'AndroidFirstFreeLibraryOwner.kt');
const config=read(library('androidMain')+'AndroidProductionOccasionRuntimeConfig.kt');
const ui=read(shared+'androidMain/kotlin/org/syriacplatform/presentation/library/AndroidOccasionCommerceManagementDialog.kt');
const v6=read('platform/androidApp/src/productionFreeLibraryCompile/kotlin/org/syriacplatform/OccasionReleaseContent.kt');

test('isolated composition is explicitly V7 only; V6 startup and ordinary paid authority remain closed',()=>{
  assert.match(owner,/setOf\(7L\)/);
  assert.match(owner,/require\(AndroidProductionInstallationEnrollment.prepare\(app, testPolicy, false\) == INTERNAL_PAID_TESTER\)/);
  assert.match(owner,/AndroidOccasionCommerceHttps\(INTERNAL_PAID_HOST\).internalTestEndpoint\(\)/);
  assert.match(owner,/firstFreeOnly = true,\s*isolatedPaidFactory =/);
  assert.match(config,/require\(isolatedPaidFactory == null \|\| firstFreeOnly\)/);
  assert.match(v6,/openFirstFreeLibraryReader\(app\)/);
  assert.doesNotMatch(v6,/openInternalPaidLibraryReader/);
  assert.match(runtime,/if \(firstFreeOnly\) null else owner\(scope\)/);
  assert.match(rights,/if \(isolatedPaidAccess != null\) return null/);
  assert.match(runtime,/check\(!firstFreeOnly\)\s*OccasionAuthorityReconciliation/);
});
test('exact target and current receipt gate paid reader and final archive publication; free reads remain independent',()=>{
  assert.match(rights,/if \(entry.accessType == OccasionAccessType.FREE\) return@withLock RemoteOccasionReadAccess.FREE/);
  assert.match(rights,/test.evaluate\(scope, target\).takeUnless \{ it == RemoteOccasionReadAccess.FREE \}/);
  assert.match(rights,/test.evaluate\(expected, target\) == RemoteOccasionReadAccess.OWNED &&\s*test.permitsArchive\(selection, expected\)/);
  assert.match(rights,/val \(current, scope\) = selectPaid\(selection.target\)\s*check\(current.artifact == selection.artifact && scope == expected\)\s*publish\(\)/);
  assert.match(lib,/rights.commitPaid\(selection, scope, publish\)/);
  assert.match(port,/selection.artifact.downloadSizeBytes == 76_775_490L/);
  assert.match(port,/check\(canCommit\(selection\) && System.currentTimeMillis\(\) < grant.expiresAtMs\)/);
  assert.match(runtime,/check\(!isInternalPaidTest\) \{ "Retired free download/);
  assert.match(runtime,/occasion-commerce-runtime-production-v1/);
});
test('explicit price and checkout only, single RECHECK, not production admission or live purchase labels',()=>{
  assert.match(runtime,/pendingCheckout !== quote/);
  assert.match(runtime,/if \(test != null\) test.price\(target\)/);
  assert.match(runtime,/val launched = test.launch\(quote, metadata\)[\s\S]*reconcileLocked\(quote.target.revision, OccasionAuthorityOperation.RECHECK, allowEmptyReset = false\)/);
  assert.match(runtime,/if \(operation != OccasionAuthorityOperation.RECHECK\) return OccasionAuthorityOutcome.REFUSED/);
  assert.match(ui,/val realCheckout = runtime.isProduction && !runtime.isInternalPaidTest/);
  assert.match(ui,/productionCheckout = realCheckout/);
  assert.match(ui,/Cancel if real payment is shown/);
});

test('isolated paid synchronous media resolution checks live receipt on both sides of URI lookup',()=>{
  const media=read(library('commonMain')+'OccasionReaderMediaLease.kt');
  const actualTest=read(library('androidHostTest')+'RemoteOccasionInstallerIntegrationTest.kt');
  assert.match(rights,/suspend fun mediaResolutionFence\(revision: OccasionPackageRevision\): \(\) -> Boolean/);
  assert.match(rights,/val test = isolatedPaidAccess \?: return \{ true \}/);
  assert.match(rights,/if \(entry.accessType == OccasionAccessType.FREE\) return@withLock \(\{ true \}\)/);
  assert.match(rights,/val epoch = isolatedMediaEpoch.value[\s\S]*isolatedMediaEpoch.value === epoch &&\s*test.supports\(scope, target\) &&\s*test.evaluate\(scope, target\) == RemoteOccasionReadAccess.OWNED &&\s*isolatedMediaEpoch.value === epoch/);
  assert.match(rights,/suspend fun disable\(\) = catalogMutex.withLock \{\s*isolatedMediaEpoch.value = Any\(\)/);
  assert.match(media,/val canResolve = rights.mediaResolutionFence\(revision\)/);
  assert.match(media,/if \(!canResolve\(\)\) return refused\(\)[\s\S]*val uri = requireNotNull\(resolveUri\(record, mediaAsset\)\)\s*if \(canResolve\(\)\) Result.Success/);
  assert.match(actualTest,/access = RemoteOccasionReadAccess.SUSPENDED\s*assertIs<Result.Failure>\(lease.resolve\(asset\)\)/);
  assert.match(actualTest,/expireDuringResolve = true\s*assertIs<Result.Failure>\(lease.resolve\(asset\)\)/);
  assert.match(actualTest,/assertIs<Result.Success<MediaResource>>\(freeLease.resolve\(freeAsset\)\)/);
  assert.match(actualTest,/rights.disable\(\)\s*assertIs<Result.Failure>\(newLease.resolve\(asset\)\)/);
});
