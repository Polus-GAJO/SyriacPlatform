// MO.6.4D.3(a): isolated server request/proof-binding experiment.
// ONLY synthetic tokens and injected fake provider. No HTTP endpoint,
// real Google access, identity/account enrollment, signing of licenses,
// acknowledgement, actual entitlement or download authorization.
import { DatabaseSync } from 'node:sqlite';
import { createHash, createHmac, createPublicKey, randomBytes, verify } from 'node:crypto';
import { simulatedFixtureLifecycle } from './simulated-fixture-lifecycle.mjs';
import { FIXTURE_PACKAGE, FIXTURE_PRODUCT, FIXTURE_OPTION, verifyFixturePurchase } from './verify-fixture-purchase.mjs';

const hex64 = /^[a-f0-9]{64}$/;
const syntheticToken = /^synthetic-play-proof-[a-f0-9]{64}$/;
const fpPattern = /^sha256:[a-f0-9]{64}$/;
const spkiPrefix = Buffer.from('3059301306072a8648ce3d020106082a8648ce3d03010703420004','hex');
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
const hmac = (key, bytes) => createHmac('sha256',key).update(bytes).digest('hex');
const randomId = () => randomBytes(32).toString('hex');
const ttlMillis = 300_000;
const bytes = x => x instanceof Uint8Array ? Buffer.from(x) : null;
const validToken = t => typeof t === 'string' && syntheticToken.test(t);
const validId = t => typeof t === 'string' && hex64.test(t);
const result = status => Object.freeze({status, simulated:true, grantsEntitlement:false,
  permitsAcknowledgement:false, permitsDownload:false});

function p256(spki) {
  const raw = bytes(spki);
  if (!raw || raw.length !== 91 || !raw.subarray(0,27).equals(spkiPrefix)) throw new Error('invalid key');
  const key = createPublicKey({key:raw,format:'der',type:'spki'});
  if (key.asymmetricKeyType !== 'ec' || key.asymmetricKeyDetails?.namedCurve !== 'prime256v1' ||
      !key.export({format:'der',type:'spki'}).equals(raw)) throw new Error('invalid key');
  return {raw,key,fingerprint:'sha256:'+hash(raw)};
}

// Exact ASCII request canonicalization (separate domain from signed license).
// DER ECDSA signatures follow the previously accepted Android JCA format.
export function fixtureRequestBytes({intentId,nonce,fingerprint,token}) {
  if (!validId(intentId) || !validId(nonce) || typeof fingerprint !== 'string' ||
      !fpPattern.test(fingerprint) || !validToken(token)) throw new Error('invalid synthetic request');
  return Buffer.from([
    'SyriacPlatform/Commerce/FixtureProofRequest/v1','SANDBOX','CLAIM_OR_RECHECK',
    FIXTURE_PACKAGE,FIXTURE_PRODUCT,FIXTURE_OPTION,intentId,nonce,fingerprint,hash(token),
  ].join('\n'),'ascii');
}

export function openSimulatedFixtureProofBinding(path = ':memory:', options = {}) {
  return openBinding(path,options,false);
}

// Separate fresh database: do not reinterpret an accepted binding-only
// database as a fulfilled simulated right. Neither mode is live.
export function openSimulatedFixtureLifecycle(path = ':memory:', options = {}) {
  return openBinding(path,options,true);
}

function openBinding(path, {key, lookup, now = Date.now}, lifecycleMode) {
  const secret = bytes(key);
  if (!secret || secret.length !== 32 || typeof lookup !== 'function' || typeof now !== 'function') {
    throw new Error('synthetic boundary requires test key and fake provider');
  }
  const db = new DatabaseSync(path);
  let lifecycle;
  try {
    db.exec(`
      CREATE TABLE IF NOT EXISTS simulated_proof_meta (id INTEGER PRIMARY KEY CHECK(id=1), key_check TEXT NOT NULL) STRICT;
      CREATE TABLE IF NOT EXISTS simulated_proof_intents (
        intent_id TEXT PRIMARY KEY, public_key BLOB NOT NULL, fingerprint TEXT NOT NULL
      ) STRICT;
      CREATE TABLE IF NOT EXISTS simulated_proof_nonces (
        nonce TEXT PRIMARY KEY, intent_id TEXT NOT NULL REFERENCES simulated_proof_intents(intent_id),
        expires_at INTEGER NOT NULL, consumed INTEGER NOT NULL CHECK(consumed IN (0,1))
      ) STRICT;
      CREATE TABLE IF NOT EXISTS simulated_proof_bindings (
        source_hmac TEXT PRIMARY KEY, intent_id TEXT UNIQUE NOT NULL REFERENCES simulated_proof_intents(intent_id),
        fingerprint TEXT NOT NULL
      ) STRICT;
    `);
    db.exec('PRAGMA foreign_keys=ON');
    const marker = hmac(secret,'SyriacPlatform/FixtureProofBinding/KeyCheck/v1');
    db.prepare('INSERT OR IGNORE INTO simulated_proof_meta VALUES (1,?)').run(marker);
    if (db.prepare('SELECT key_check FROM simulated_proof_meta WHERE id=1').get()?.key_check !== marker) {
      throw new Error('wrong test key for persistent ledger');
    }
    db.exec('CREATE TABLE IF NOT EXISTS simulated_proof_mode (id INTEGER PRIMARY KEY CHECK(id=1), mode TEXT NOT NULL) STRICT');
    const mode=lifecycleMode?'LIFECYCLE':'BINDING_ONLY';
    // Existing proof-binding files predate this marker. They cannot migrate
    // into lifecycle mode: association alone is not durable fulfillment.
    const existingMode=db.prepare('SELECT mode FROM simulated_proof_mode WHERE id=1').get();
    if (!existingMode && lifecycleMode && db.prepare('SELECT EXISTS(SELECT 1 FROM simulated_proof_intents) AS present').get().present)
      throw new Error('fresh lifecycle database required');
    db.prepare('INSERT OR IGNORE INTO simulated_proof_mode VALUES(1,?)').run(mode);
    if (db.prepare('SELECT mode FROM simulated_proof_mode WHERE id=1').get()?.mode!==mode)
      throw new Error('wrong simulated storage mode');
    if (lifecycleMode) lifecycle=simulatedFixtureLifecycle(db);
  } catch (e) {db.close();secret.fill(0);throw e;}
  const getIntent = db.prepare('SELECT * FROM simulated_proof_intents WHERE intent_id=?');
  const createIntent = db.prepare('INSERT INTO simulated_proof_intents VALUES (?,?,?)');
  const createNonce = db.prepare('INSERT INTO simulated_proof_nonces VALUES (?,?,?,0)');
  const getNonce = db.prepare(`SELECT n.*,i.public_key,i.fingerprint FROM simulated_proof_nonces n
    JOIN simulated_proof_intents i ON i.intent_id=n.intent_id WHERE n.nonce=?`);
  const consume = db.prepare('UPDATE simulated_proof_nonces SET consumed=1 WHERE nonce=? AND consumed=0 AND expires_at>?');
  const getSource = db.prepare('SELECT * FROM simulated_proof_bindings WHERE source_hmac=?');
  const getBinding = db.prepare('SELECT * FROM simulated_proof_bindings WHERE intent_id=?');
  const insert = db.prepare('INSERT INTO simulated_proof_bindings VALUES (?,?,?)');

  // Internal fixture harness registration only. The opaque intent is sent
  // to the fake checkout provider, not a Google user/account identifier.
  function issueIntent(publicKey) {
    const p = p256(publicKey);
    const intentId = randomId();
    createIntent.run(intentId,p.raw,p.fingerprint);
    return Object.freeze({intentId,fingerprint:p.fingerprint});
  }

  function issueChallenge(intentId,publicKey) {
    if (!validId(intentId)) return null;
    try {
      const p = p256(publicKey), intent = getIntent.get(intentId);
      if (!intent || intent.fingerprint !== p.fingerprint || !Buffer.from(intent.public_key).equals(p.raw)) return null;
      const nonce = randomId(), stamp = now();
      if (!Number.isSafeInteger(stamp) || stamp<0 || !Number.isSafeInteger(stamp+ttlMillis)) return null;
      const expiresAt = stamp+ttlMillis;
      createNonce.run(nonce,intentId,expiresAt);
      return Object.freeze({intentId,nonce,fingerprint:p.fingerprint,expiresAt});
    } catch { return null; }
  }

  async function submit(request) {
    if (!request || typeof request !== 'object' || Object.keys(request).length !== 3 ||
        !['nonce','token','signature'].every(k=>Object.hasOwn(request,k)) ||
        !validId(request.nonce) || !validToken(request.token)) return result('REJECTED_INPUT');
    const {nonce,token} = request;
    const signature = bytes(request.signature);
    if (!signature || signature.length<8 || signature.length>72) return result('REJECTED_SIGNATURE');
    let record, sourceId, sequence;
    try {
      record = getNonce.get(nonce);
      if (!record || record.consumed) return result('REJECTED_NONCE');
      const stamp = now();
      if (!Number.isSafeInteger(stamp) || stamp<0 || stamp>=record.expires_at) return result('REJECTED_NONCE');
      const p = p256(record.public_key);
      if (p.fingerprint !== record.fingerprint || !verify('sha256',fixtureRequestBytes({
        intentId:record.intent_id,nonce,fingerprint:record.fingerprint,token,
      }),p.key,signature)) return result('REJECTED_SIGNATURE');
      // Single atomic claim before any provider call. A valid signed attempt
      // consumes the nonce even if the provider later fails or says PENDING.
      if (consume.run(nonce,stamp).changes !== 1) return result('REJECTED_NONCE');
      sourceId = hmac(secret,'SyriacPlatform/FixtureProofSource/v1\n'+FIXTURE_PACKAGE+'\n'+token);
      if (lifecycle) {
        const prior=getBinding.get(record.intent_id);
        if (prior && prior.source_hmac!==sourceId) return result('REJECTED_INTENT_REUSE');
        const owner=getSource.get(sourceId);
        if (owner && owner.intent_id!==record.intent_id) return result('REJECTED_SOURCE_BINDING');
        sequence=lifecycle.reserve(record.intent_id,sourceId);
      }
    } catch { return result('INDETERMINATE'); }

    let providerIntentMatches = false;
    const evidence = await verifyFixturePurchase(token,async scope=>{
      const response = await lookup(scope);
      if (response?.status===200 && typeof response.body==='string' && response.body.length<=65536) {
        try {
          providerIntentMatches = JSON.parse(response.body)?.obfuscatedExternalAccountId===record.intent_id;
        } catch { /* classifier rejects malformed body */ }
      }
      return response;
    });
    if (lifecycle) {
      // One transaction for evidence application, binding, decision and
      // outbox. No asynchronous operation inside the transaction.
      let began=false;
      try {
        db.exec('BEGIN IMMEDIATE');began=true;
        const source=getSource.get(sourceId), existing=getBinding.get(record.intent_id);
        const same=source?.intent_id===record.intent_id && source.fingerprint===record.fingerprint;
        let status;
        if (source && !same) status='REJECTED_SOURCE_BINDING';
        else if (existing && existing.source_hmac!==sourceId) status='REJECTED_INTENT_REUSE';
        else {
          const classified=['SIMULATED_PURCHASED_UNACKNOWLEDGED','SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED',
            'PENDING','CANCELLED'].includes(evidence.status);
          const state=!classified?'INDETERMINATE':!providerIntentMatches?'REJECTED_PROVIDER_INTENT':evidence.status;
          status=lifecycle.settle(record.intent_id,sourceId,sequence,state,{
            isBound:same,bind:()=>insert.run(sourceId,record.intent_id,record.fingerprint),stamp:now(),
          });
        }
        db.exec('COMMIT');began=false;
        return result(status);
      } catch {
        if(began) try{db.exec('ROLLBACK');}catch{}
        return result('INDETERMINATE');
      }
    }
    if (!['SIMULATED_PURCHASED_UNACKNOWLEDGED','SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED',
          'PENDING','CANCELLED'].includes(evidence.status)) return result('PROVIDER_REJECTED_OR_INDETERMINATE');
    if (!providerIntentMatches) return result('REJECTED_PROVIDER_INTENT');
    if (evidence.status==='PENDING' || evidence.status==='CANCELLED') return result(evidence.status);

    // This records association only, not a positive entitlement. A second
    // token for one intent and a second intent for one token are disallowed.
    // No production restore: a new device key has no right on this basis.
    let began = false;
    try {
      db.exec('BEGIN IMMEDIATE'); began=true;
      const source = getSource.get(sourceId), existing = getBinding.get(record.intent_id);
      const same = source?.intent_id===record.intent_id && source.fingerprint===record.fingerprint;
      let status;
      if (source && !same) status='REJECTED_SOURCE_BINDING';
      else if (existing && existing.source_hmac!==sourceId) status='REJECTED_INTENT_REUSE';
      else if (evidence.status==='SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED') {
        status=same?'SIMULATED_RECONCILIATION_ONLY':'REJECTED_UNBOUND_ACKNOWLEDGED';
      } else if (same) status='SIMULATED_BINDING_ALREADY_RECORDED';
      else {
        insert.run(sourceId,record.intent_id,record.fingerprint);
        status='SIMULATED_BINDING_RECORDED';
      }
      db.exec('COMMIT');began=false;
      return result(status);
    } catch {
      if (began) try {db.exec('ROLLBACK');} catch { /* no raw errors */ }
      return result('INDETERMINATE');
    }
  }
  return Object.freeze({issueIntent,issueChallenge,submit,
    ...(lifecycle?{
      inspectLifecycle(intent){return lifecycle.inspect(intent);},
      recordSimulatedDispatchAttempt(intent){try{return lifecycle.recordAttempt(intent,now());}catch{return false;}},
    }:{}),
    close(){db.close();secret.fill(0);}});

}
