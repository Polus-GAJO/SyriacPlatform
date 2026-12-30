// Production-only app/device attestation, not an account, payment, receipt,
// entitlement or download URL. Durable admission is short-lived; installed
// offline rights remain exclusively governed by the signed entitlement.
import {createHash,randomBytes,verify} from 'node:crypto';
import {exact,nonceValid} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {isProductionPaidPolicy,PRODUCTION_STORE_APP} from './production-paid-policy.mjs';
import {isProductionFreeLibraryPolicy} from './production-free-library-policy.mjs';
import {installationAdmissionInput,isProductionInstallationIntegrityAdmission} from './play-integrity-admission.mjs';

const CHANNEL='PRODUCTION', CHALLENGE_TTL=120, ADMISSION_TTL=900, MAX_VERIFY_SECONDS=60;
const fingerprintValid=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const digest=v=>createHash('sha256').update(v).digest('hex');
const refused=()=>Object.freeze({status:'INSTALLATION_REFUSED',expiresAt:null});
const rowsValid=(rows,n)=>Array.isArray(rows)&&rows.length===n&&rows.every(r=>r?.success===true&&Array.isArray(r.results));
const requireRows=(rows,n)=>{if(!rowsValid(rows,n))throw Error('Installation admission storage refused');return rows;};
const resultRow=r=>r?.results?.length===1?r.results[0]:null;

// Exact primary-only SQL vocabulary. Never persist raw integrity tokens,
// raw public keys, signatures, device metadata, store account or purchase
// identifiers. Cleanup runs only on online admission; no offline rights expire.
export const PRODUCTION_INSTALLATION_SQL=Object.freeze({
  challengeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_installation_challenges(
    challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL
  ) STRICT`,
  challengeIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_installation_challenge_expiry
    ON occasion_commerce_v1_installation_challenges(expires_at)`,
  expireChallenges:`DELETE FROM occasion_commerce_v1_installation_challenges WHERE expires_at<=?`,
  issue:`INSERT INTO occasion_commerce_v1_installation_challenges(challenge_hash,binding_hash,expires_at)
    SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_installation_challenges)<4096`,
  consume:`DELETE FROM occasion_commerce_v1_installation_challenges
    WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,
  admissionSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_installation_admissions(
    fingerprint TEXT PRIMARY KEY,config_hash TEXT NOT NULL,issued_at INTEGER NOT NULL,expires_at INTEGER NOT NULL
    CHECK(expires_at=issued_at+900)
  ) STRICT`,
  admissionIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_installation_admission_expiry
    ON occasion_commerce_v1_installation_admissions(expires_at)`,
  expireAdmissions:`DELETE FROM occasion_commerce_v1_installation_admissions WHERE expires_at<=?`,
  upsert:`INSERT INTO occasion_commerce_v1_installation_admissions(fingerprint,config_hash,issued_at,expires_at)
    SELECT ?,?,?,? WHERE EXISTS(SELECT 1 FROM occasion_commerce_v1_installation_admissions WHERE fingerprint=?)
      OR (SELECT count(*) FROM occasion_commerce_v1_installation_admissions)<65536
    ON CONFLICT(fingerprint) DO UPDATE SET issued_at=excluded.issued_at,expires_at=excluded.expires_at
    WHERE occasion_commerce_v1_installation_admissions.config_hash=excluded.config_hash
      AND occasion_commerce_v1_installation_admissions.issued_at<=excluded.issued_at`,
  read:`SELECT issued_at,expires_at FROM occasion_commerce_v1_installation_admissions
    WHERE fingerprint=? AND config_hash=? AND issued_at<=? AND expires_at>?`
});

/** Dependencies are server-owned. The outer HTTPS handler must budget
 * anonymous challenge issuance and integrity decoding before parsing input.
 * live() checks the pinned production host/primary and current catalog.
 * installationAllowed is an additional independently managed host deny gate,
 * never evidence of attestation and never an alternative to it.
 */
export function createProductionInstallationAdmission({policy,db,authorityPin,integrity,live,installationAllowed,
    now=()=>Math.floor(Date.now()/1000)}={}){
  if(!(isProductionPaidPolicy(policy)||isProductionFreeLibraryPolicy(policy))||!isProductionInstallationIntegrityAdmission(integrity,policy)||
      !nonceValid(authorityPin)||typeof db?.prepare!=='function'||typeof db?.batch!=='function'||
      ![live,installationAllowed,now].every(f=>typeof f==='function'))throw Error('Production installation admission disabled');
  const sql=PRODUCTION_INSTALLATION_SQL;
  const q=(s,...args)=>db.prepare(s).bind(...args);
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<1||t>253402300679-ADMISSION_TTL)throw Error('Clock');return t;};
  const identity=fingerprint=>Object.freeze({channel:CHANNEL,storeAppId:PRODUCTION_STORE_APP,installationKeyFingerprint:fingerprint});
  const validIdentity=v=>exact(v,['channel','storeAppId','installationKeyFingerprint'])&&
    v.channel===CHANNEL&&v.storeAppId===PRODUCTION_STORE_APP&&fingerprintValid(v.installationKeyFingerprint);
  const allowed=async v=>validIdentity(v)&&policy.isCurrent()&&await live()===true&&
    await installationAllowed(v)===true&&policy.isCurrent()&&await live()===true;
  const binding=(fingerprint,challenge,requestNonce)=>Object.freeze({...identity(fingerprint),challenge,requestNonce});
  return Object.freeze({
    async initialize(){
      if(!await live())throw Error('Production installation host pin refused');
      requireRows(await db.batch([q(sql.challengeSchema),q(sql.challengeIndex),q(sql.admissionSchema),q(sql.admissionIndex)]),4);
    },
    async issue(request){
      try{
        if(!exact(request,['publicKeySpki','requestNonce'])||!nonceValid(request.requestNonce))return null;
        const {fingerprint}=keyInfo(request.publicKeySpki);
        if(!await allowed(identity(fingerprint)))return null;
        const t=seconds(),challenge=randomBytes(32).toString('hex');
        const message=installationAdmissionInput(binding(fingerprint,challenge,request.requestNonce));
        const rows=requireRows(await db.batch([q(sql.expireChallenges,t),q(sql.issue,digest(challenge),digest(message),t+CHALLENGE_TTL)]),2);
        return rows[1].meta?.changes===1&&await allowed(identity(fingerprint))?Object.freeze({challenge,expiresAt:t+CHALLENGE_TTL}):null;
      }catch{return null;}
    },
    async submit(request){
      try{
        if(!exact(request,['publicKeySpki','requestNonce','challenge','signature','integrityToken'])||
          !nonceValid(request.requestNonce)||!nonceValid(request.challenge)||
          typeof request.signature!=='string'||!/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature)||
          typeof request.integrityToken!=='string'||!/^[\x21-\x7e]{1,32768}$/.test(request.integrityToken))return refused();
        const {key,fingerprint}=keyInfo(request.publicKeySpki),id=identity(fingerprint);
        const b=binding(fingerprint,request.challenge,request.requestNonce);
        const message=installationAdmissionInput(b);
        if(!verify('sha256',message,key,Buffer.from(request.signature,'hex'))||!await allowed(id))return refused();
        const start=seconds();
        const consumed=requireRows(await db.batch([q(sql.consume,digest(request.challenge),digest(message),start)]),1);
        if(consumed[0].meta?.changes!==1)return refused();
        const observed=await integrity.verify(b,request.integrityToken);
        if(observed?.status!=='INSTALLATION_APP_INTEGRITY_VERIFIED'||!observed.proof||
          !await allowed(id))return refused();
        const end=seconds();
        if(end<start||end-start>MAX_VERIFY_SECONDS||!integrity.consume(observed.proof,b))return refused();
        const expiry=end+ADMISSION_TTL;
        const rows=requireRows(await db.batch([q(sql.expireAdmissions,end),q(sql.upsert,fingerprint,authorityPin,end,expiry,fingerprint),
          q(sql.read,fingerprint,authorityPin,end,end)]),3);
        const row=resultRow(rows[2]);
        if(rows[1].meta?.changes!==1||row?.issued_at!==end||row?.expires_at!==expiry||!await allowed(id))return refused();
        return Object.freeze({status:'INSTALLATION_ADMITTED',expiresAt:expiry});
      }catch{return refused();}
    },
    async isAdmitted(id){
      try{
        if(!await allowed(id))return false;
        const t=seconds();
        const rows=requireRows(await db.batch([q(sql.read,id.installationKeyFingerprint,authorityPin,t,t)]),1);
        const row=resultRow(rows[0]);
        if(!row||!Number.isSafeInteger(row.issued_at)||!Number.isSafeInteger(row.expires_at)||
            row.issued_at>t||row.expires_at!==row.issued_at+ADMISSION_TTL||row.expires_at<=t)return false;
        if(!await allowed(id))return false;
        const checked=seconds();return checked>=t&&checked<row.expires_at;
      }catch{return false;}
    }
  });
}
