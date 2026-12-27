// Original-phone-only admission for the existing one-shot migration.
// The opaque Play inventory token is sent only over HTTPS to the test host,
// never printed, logged, stored or supplied to an operator. No receipt/grant.
import {createHash,randomBytes,verify} from 'node:crypto';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {nonceValid,exact} from '../../../services/occasion-commerce/scope.mjs';
import {MIGRATION_CHALLENGE_SQL as SQL} from './v3-restore-migration-sql.mjs';
const digest=v=>createHash('sha256').update(v).digest('hex');
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const refuse=()=>Object.freeze({status:'V3_MIGRATION_REFUSED',grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
export function migrationRequestInput(originalInstallationSpki,challenge,requestNonce,tokenHash){
  const {fingerprint}=keyInfo(originalInstallationSpki);
  if(![challenge,requestNonce,tokenHash].every(nonceValid))throw Error('Migration proof refused');
  return Buffer.from(['SyriacPlatform/Occasions/V3MigrationRequest/v1','SANDBOX','GOOGLE_PLAY',
    'org.syriacplatform.sandbox.commerce','fixture_library_990012','990012',fingerprint,
    challenge,requestNonce,tokenHash].join('\n'),'ascii');
}
export function createRestoreMigrationGate({targetDb,originalInstallationSpki,migration,now=()=>Math.floor(Date.now()/1000)}){
  if(typeof targetDb?.prepare!=='function'||typeof targetDb?.batch!=='function'||typeof migration?.migrate!=='function'||typeof now!=='function')
    throw Error('Migration gate configuration refused');
  const {key}=keyInfo(originalInstallationSpki),q=(sql,...p)=>targetDb.prepare(sql).bind(...p);
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<0||t>253402300679)throw Error('Clock');return t;};
  const checked=(rows,n)=>{if(!Array.isArray(rows)||rows.length!==n||rows.some(r=>r?.success!==true||!Array.isArray(r.results)))throw Error('Migration storage refused');return rows;};
  return Object.freeze({
    async initialize(){checked(await targetDb.batch([q(SQL.migrationChallengeSchema)]),1);},
    async issue(request){
      try{
        if(!exact(request,['publicKeySpki','requestNonce','tokenHash'])||request.publicKeySpki!==originalInstallationSpki||
          !nonceValid(request.requestNonce)||!nonceValid(request.tokenHash))return null;
        const t=seconds(),challenge=randomBytes(32).toString('hex'),expiresAt=t+120;
        const message=migrationRequestInput(originalInstallationSpki,challenge,request.requestNonce,request.tokenHash);
        const rows=checked(await targetDb.batch([q(SQL.migrationExpire,t),q(SQL.migrationIssue,digest(challenge),digest(message),expiresAt)]),2);
        return rows[1].meta?.changes===1?Object.freeze({challenge,expiresAt}):null;
      }catch{return null;}
    },
    async submit(request){
      try{
        if(!exact(request,['publicKeySpki','requestNonce','challenge','token','signature'])||
          request.publicKeySpki!==originalInstallationSpki||!tokenValid(request.token)||
          typeof request.signature!=='string'||!/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature))return refuse();
        const message=migrationRequestInput(originalInstallationSpki,request.challenge,request.requestNonce,digest(request.token));
        if(!verify('sha256',message,key,Buffer.from(request.signature,'hex')))return refuse();
        const rows=checked(await targetDb.batch([q(SQL.migrationConsume,digest(request.challenge),digest(message),seconds())]),1);
        if(rows[0].meta?.changes!==1)return refuse();
        const result=await migration.migrate(request.token);
        return Object.freeze({...refuse(),status:result?.status==='V3_TEST_SOURCE_MIGRATED'?'V3_TEST_SOURCE_MIGRATED':'V3_MIGRATION_REFUSED'});
      }catch{return refuse();}
    }
  });
}
