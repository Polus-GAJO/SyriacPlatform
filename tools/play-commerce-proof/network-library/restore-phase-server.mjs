// Deliberately separate entrypoint; the existing Dockerfile/server stays
// unchanged. Deployment tooling must explicitly select one reviewed phase.
// No default phase, old-service fallback, acknowledgement or purchase access.
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {initializeRestoreMigration} from './restore-migration-host.mjs';
import {initializeRestoreRuntime,createRestorePhaseHttpServer} from './restore-runtime-host.mjs';
import {validTarget} from './restore-seed-wire.mjs';
const check=v=>{if(!v)throw Error('Restore phase refused');};
export function readRestorePhaseConfig(env){
  const phase=env.RESTORE_TEST_PHASE,targetDb=env.RESTORE_TARGET_DB;
  check(['QUIESCE','MIGRATION','RUNTIME'].includes(phase)&&
    (env.NETWORK_ACK_UNTIL===undefined||env.NETWORK_ACK_UNTIL==='0'));
  // The quiescent revision has no keys, no database identity and no
  // application handler. It can never initialize a worker or provider client.
  if(phase==='QUIESCE'){
    check(targetDb===undefined&&env.RESTORE_LEGACY_QUIESCED===undefined&&
      env.RESTORE_ORIGINAL_SPKI===undefined&&env.RESTORE_REVIEWED_CERTIFICATE_SET===undefined);
    return {phase,options:{}};
  }
  check(validTarget(targetDb));
  if(phase==='MIGRATION'){
    check(env.RESTORE_LEGACY_QUIESCED==='OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED'&&
      typeof env.RESTORE_ORIGINAL_SPKI==='string'&&/^[a-f0-9]{182}$/.test(env.RESTORE_ORIGINAL_SPKI)&&
      env.RESTORE_REVIEWED_CERTIFICATE_SET===undefined);
    return {phase,options:{targetDb,originalInstallationSpki:env.RESTORE_ORIGINAL_SPKI,legacyQuiesced:true}};
  }
  check(env.RESTORE_LEGACY_QUIESCED===undefined&&env.RESTORE_ORIGINAL_SPKI===undefined&&
    typeof env.RESTORE_REVIEWED_CERTIFICATE_SET==='string'&&env.RESTORE_REVIEWED_CERTIFICATE_SET.length<=512);
  return {phase,options:{targetDb,reviewedCertificateSet:JSON.parse(env.RESTORE_REVIEWED_CERTIFICATE_SET)}};
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{
    const {phase,options}=readRestorePhaseConfig(process.env),dir=new URL('./public-assets/',import.meta.url);
    let handler=()=>{throw Error('Quiescent handler must never be invoked');};
    if(phase!=='QUIESCE'){
      const assets={config:readFileSync(new URL('config.json',dir)),catalog:readFileSync(new URL('catalog.json',dir)),
        signature:readFileSync(new URL('catalog-signature.hex',dir),'utf8')};
      const secret=JSON.parse(readFileSync('/run/secrets/network-fixture/config.json','utf8'));
      handler=await (phase==='MIGRATION'?initializeRestoreMigration:initializeRestoreRuntime)({...options,assets,secret});
    }
    const server=createRestorePhaseHttpServer(handler,phase);
    server.once('error',()=>{console.error('RESTORE TEST HTTP LISTEN REFUSED');process.exitCode=1;});
    server.listen(Number(process.env.PORT??8080),'0.0.0.0');
  }catch{console.error('RESTORE TEST STARTUP REFUSED');process.exitCode=1;}
}

