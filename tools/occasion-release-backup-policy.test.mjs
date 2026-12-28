// Strict source-contract test. The final merged manifest, resource compilation and
// real backup/restore behavior must still be checked on the Android release.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=path=>readFileSync(new URL('../'+path,import.meta.url),'utf8');
const base='platform/androidApp/src/release/';
const normalize=xml=>xml.replace(/^\uFEFF/,'').replace(/<\?xml[^?]*\?>/,'').replace(/<!--[\s\S]*?-->/g,'')
  .replace(/>\s+</g,'><').replace(/\s+/g,' ').replace(/\s+\/>/g,'/>').trim();
const prefs='<include domain="sharedpref" path="syriacplatform.user.preferences.v1.xml"/>';
const favorites='<include domain="file" path="favorites-v1.json"/>';

test('release overlay points to both platform versions; no preview or Shhimo change',()=>{
  assert.equal(normalize(read(base+'AndroidManifest.xml')),
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:fullBackupContent="@xml/occasions_release_backup" android:dataExtractionRules="@xml/occasions_release_data_extraction"/></manifest>');
  for(const path of ['platform/androidApp/src/main/AndroidManifest.xml',
    'platform/androidApp/src/r2Sandbox/AndroidManifest.xml',
    'platform/androidApp/src/commerceReaderIntegration/AndroidManifest.xml',
    'platform/shhimoApp/src/main/AndroidManifest.xml']){
    assert.doesNotMatch(read(path),/occasions_release_(?:backup|data_extraction)/);
  }
});
test('legacy, cloud and device-transfer configurations include only the exact two UI stores',()=>{
  assert.equal(normalize(read(base+'res/xml/occasions_release_backup.xml')),
    '<full-backup-content>'+prefs+favorites+'</full-backup-content>');
  assert.equal(normalize(read(base+'res/xml/occasions_release_data_extraction.xml')),
    '<data-extraction-rules><cloud-backup>'+prefs+favorites+'</cloud-backup><device-transfer>'+prefs+favorites+'</device-transfer></data-extraction-rules>');
});
test('allowlisted filenames correspond to the source UI stores, protected runtime uses no-backup storage',()=>{
  assert.match(read('platform/androidApp/src/main/kotlin/org/syriacplatform/user/storage/AndroidUserPreferencesStore.kt'),
    /preferencesFileName: String = "syriacplatform\.user\.preferences\.v1"/);
  assert.match(read('platform/shared/src/androidMain/kotlin/org/syriacplatform/user/storage/AndroidFavoritesPersistence.kt'),
    /applicationContext\.filesDir, "favorites-v1\.json"/);
  for(const name of ['AndroidOccasionCommerceRuntime','AndroidOccasionCatalogHistory','AndroidOccasionDecisionPersistence','AndroidOccasionCheckoutGuard']){
    assert.match(read('platform/shared/src/androidMain/kotlin/org/syriacplatform/content/library/'+name+'.kt'),/noBackupFilesDir/);
  }
});
