// Public resource identifiers only, verified from the operator's actual
// bootstrap receipts. NOT an Android trust pin or permission to publish.
export const production=Object.freeze({
  project:'syriacplatform-commerce-prod',projectNumber:'879756913301',region:'europe-west1',
  runtimeEmail:'syriac-occasion-runtime@syriacplatform-commerce-prod.iam.gserviceaccount.com',
  runtimeSubject:'106981370180677340134',
  builderSubject:'115632079206333635337',
  playReadSubject:'107253850214374860027',playAckSubject:'111050060540464393672',
  secret:'syriac-occasion-production-authority-v1',secretVersion:1,
  authoritySpkiHex:'3059301306072a8648ce3d020106082a8648ce3d0301070342000422b2b86d38efc569b9b8045a9ddf4ef5175795c3791b91e1786ed1634958d979a45354f6d5d6973fa8f6e999a5bb13a7902b023cc5504626820ee80c12dc491e',
  authoritySha256:'f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd',
  accountId:'fd9f2e4fe4c195f9cd5d08340037b5e0',databaseName:'syriacplatform-commerce-production',
  databaseId:'18dd4f4c-20a6-414a-ac5e-e46c6085c18d',bucket:'syriacplatform-occasions-production',
  worker:'syriac-occasion-production-bridge',workerUrl:'https://syriac-occasion-production-bridge.poles-gajuo.workers.dev/probe',
  service:'syriac-occasion-production',phase:'HELD_V1'
});
export const identityRow=Object.freeze({target_db:production.databaseId,runtime_subject:production.runtimeSubject,
  authority_sha256:production.authoritySha256,phase:production.phase});
export const identityTable='occasion_production_bridge_identity_v1';
export const identityRead='SELECT target_db,runtime_subject,authority_sha256,phase FROM '+identityTable;
export const identityCreate='CREATE TABLE '+identityTable+' AS SELECT '+
  Object.entries(identityRow).map(([k,v])=>"'"+v+"' AS "+k).join(',');
export const identityMatches=rows=>Array.isArray(rows)&&rows.length===1&&
  Object.keys(rows[0]??{}).length===Object.keys(identityRow).length&&Object.entries(identityRow).every(([k,v])=>rows[0][k]===v);
export const publicPinText='PRODUCTION_AUTHORITY_SPKI_HEX='+production.authoritySpkiHex+'\nPRODUCTION_AUTHORITY_SPKI_SHA256='+production.authoritySha256;
export const heldHealth=Object.freeze({status:'PRODUCTION_HELD_READY',databaseId:production.databaseId,
  authoritySha256:production.authoritySha256,r2Empty:true,commerceEnabled:false});

// Exact public unique ID confirmed by the operator after isolated creation.
// Not accepted for the legacy held, staged or paid-capable RPC routes.
export const firstFreeRuntime=Object.freeze({
  email:'syriac-occasion-free@'+production.project+'.iam.gserviceaccount.com',
  subject:'102675293657294803433',
  service:'syriac-occasion-library-free',
  origin:'https://syriac-occasion-library-free-'+production.projectNumber+'.'+production.region+'.run.app'
});
