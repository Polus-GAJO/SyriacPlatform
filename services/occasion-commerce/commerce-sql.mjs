// Exact statements shared by authority and its restricted D1 adapter.
// No request-provided SQL is executed.
export const SQL=Object.freeze({
  sourcesSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_sources (
    source_id TEXT PRIMARY KEY, scope_id TEXT NOT NULL,
    state TEXT NOT NULL CHECK(state IN ('UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED')),
    ack_attempts INTEGER NOT NULL DEFAULT 0 CHECK(ack_attempts IN (0,1))
  ) STRICT`,
  sourcesIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_scope ON occasion_commerce_v1_sources(scope_id,state)`,
  decisionsSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_decisions (
    scope_id TEXT PRIMARY KEY,
    verdict TEXT NOT NULL CHECK(verdict IN ('CONFIRMED_OWNED','CONFIRMED_DENIED')),
    decision_sequence INTEGER NOT NULL CHECK(decision_sequence BETWEEN 1 AND 9007199254740991)
  ) STRICT`,
  // Immutable ledger mode. RESTORED may initialize only an empty new ledger;
  // DIRECT includes the earlier diagnostic origin mode. Never mix hosts.
  ledgerModeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_mode(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1), mode TEXT NOT NULL CHECK(mode IN ('DIRECT','RESTORED'))
  ) STRICT`,
  productionLedgerModeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_mode(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1), mode TEXT NOT NULL CHECK(mode='PRODUCTION_RESTORED')
  ) STRICT`,
  ledgerModeInsert:`INSERT OR IGNORE INTO occasion_commerce_v1_mode(singleton,mode)
    SELECT 1,? WHERE ?='DIRECT' OR (
      NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources) AND
      NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_decisions))`,
  ledgerModeRead:`SELECT mode FROM occasion_commerce_v1_mode WHERE singleton=1`,
  sourceRead:`SELECT source_id,scope_id,state,ack_attempts FROM occasion_commerce_v1_sources WHERE source_id=?`,
  decisionRead:`SELECT scope_id,verdict,decision_sequence FROM occasion_commerce_v1_decisions WHERE scope_id=?`,
  sourceWrite:`INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state)
  SELECT ?,?,? WHERE ?<>'ACKNOWLEDGED' OR EXISTS(
    SELECT 1 FROM occasion_commerce_v1_sources WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED')
  ON CONFLICT(source_id) DO UPDATE SET state=excluded.state
  WHERE occasion_commerce_v1_sources.scope_id=excluded.scope_id
    AND (excluded.state='REVOKED' OR
      (occasion_commerce_v1_sources.state='UNACKNOWLEDGED' AND excluded.state='ACKNOWLEDGED'))`,
  decisionWrite:`INSERT INTO occasion_commerce_v1_decisions(scope_id,verdict,decision_sequence)
  SELECT ?, CASE WHEN EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE scope_id=? AND state='ACKNOWLEDGED')
    THEN 'CONFIRMED_OWNED' ELSE 'CONFIRMED_DENIED' END,1
  WHERE EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE source_id=? AND scope_id=? AND state=?)
    AND EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE scope_id=? AND state IN ('ACKNOWLEDGED','REVOKED'))
  ON CONFLICT(scope_id) DO UPDATE SET verdict=excluded.verdict,decision_sequence=occasion_commerce_v1_decisions.decision_sequence+1
  WHERE occasion_commerce_v1_decisions.verdict<>excluded.verdict`,
  sourceReserve:`UPDATE occasion_commerce_v1_sources SET ack_attempts=1
          WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED' AND ack_attempts=0`,
  purchaseChallengeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_challenges(
  challenge_hash TEXT PRIMARY KEY, binding_hash TEXT NOT NULL UNIQUE,
  expires_at INTEGER NOT NULL
) STRICT`,
  purchaseChallengeIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_challenge_expiry ON occasion_commerce_v1_challenges(expires_at)`,
  purchaseExpire:`DELETE FROM occasion_commerce_v1_challenges WHERE expires_at<=?`,
  purchaseIssue:`INSERT INTO occasion_commerce_v1_challenges(challenge_hash,binding_hash,expires_at)
            SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_challenges)<4096`,
  purchaseConsume:`DELETE FROM occasion_commerce_v1_challenges
          WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,
  downloadChallengeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_download_challenges(
      challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL) STRICT`,
  downloadChallengeIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_download_expiry ON occasion_commerce_v1_download_challenges(expires_at)`,
  downloadExpire:`DELETE FROM occasion_commerce_v1_download_challenges WHERE expires_at<=?`,
  downloadIssue:`INSERT INTO occasion_commerce_v1_download_challenges(challenge_hash,binding_hash,expires_at)
          SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_download_challenges)<4096`,
  downloadConsume:`DELETE FROM occasion_commerce_v1_download_challenges
          WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,
  pinReserve:`UPDATE occasion_commerce_v1_sandbox_authority_pin SET ack_attempted=1 WHERE singleton=1 AND config_hash=? AND ack_attempted=0`,
  pinSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_sandbox_authority_pin(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),config_hash TEXT NOT NULL,
    ack_attempted INTEGER NOT NULL CHECK(ack_attempted IN (0,1))) STRICT`,
  pinInsert:`INSERT OR IGNORE INTO occasion_commerce_v1_sandbox_authority_pin(singleton,config_hash,ack_attempted) VALUES (1,?,0)`,
  pinRead:`SELECT config_hash,ack_attempted FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1`,
});

// Separate production-only SQL set; not visible to the existing fixture RPC.
export const PRODUCTION_LEDGER_SQL=Object.freeze({
  // Production only: retry a still-unacknowledged source after a cooldown.
  // Separate schema; sandbox's single durable attempt remains unchanged.
  productionSourcesSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_sources (
    source_id TEXT PRIMARY KEY, scope_id TEXT NOT NULL,
    state TEXT NOT NULL CHECK(state IN ('UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED')),
    ack_attempts INTEGER NOT NULL DEFAULT 0 CHECK(ack_attempts BETWEEN 0 AND 9007199254740991),
    ack_last_attempt INTEGER NOT NULL DEFAULT 0 CHECK(ack_last_attempt BETWEEN 0 AND 9007199254740991),
    CHECK((ack_attempts=0 AND ack_last_attempt=0) OR (ack_attempts>0 AND ack_last_attempt>0))
  ) STRICT`,
  productionAckSchemaCheck:`SELECT ack_last_attempt FROM occasion_commerce_v1_sources LIMIT 0`,
  // The atomic reservation is committed before any provider POST.
  // A fresh provider read and a new signed request are required EVERY time.
  productionSourceReserve:`UPDATE occasion_commerce_v1_sources
    SET ack_attempts=ack_attempts+1,ack_last_attempt=?
    WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED'
      AND ack_attempts<9007199254740991
      AND (ack_attempts=0 OR ack_last_attempt<=?)`,
});

// Separate opt-in allowlist: do not extend the existing transport SQL set.
export const RESTORE_SQL=Object.freeze({
  // Opt-in sandbox restore-only tables. Original source and decision identity
  // cannot be reassigned; no change to normal decision/download SQL.
  restoreOriginSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_restore_v1_origins(
    source_id TEXT PRIMARY KEY, scope_id TEXT NOT NULL, installation_fingerprint TEXT NOT NULL,
    FOREIGN KEY(source_id) REFERENCES occasion_commerce_v1_sources(source_id)
  ) STRICT`,
  restoreOriginWrite:`INSERT OR IGNORE INTO occasion_commerce_restore_v1_origins(source_id,scope_id,installation_fingerprint)
    SELECT source_id,scope_id,? FROM occasion_commerce_v1_sources
    WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED'`,
  restoreOriginRead:`SELECT s.source_id,s.scope_id,s.state,o.installation_fingerprint
    FROM occasion_commerce_v1_sources s JOIN occasion_commerce_restore_v1_origins o
    ON o.source_id=s.source_id AND o.scope_id=s.scope_id WHERE s.source_id=?`,
  restoreBindingSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_restore_v1_bindings(
    source_id TEXT NOT NULL, scope_id TEXT NOT NULL, original_scope_id TEXT NOT NULL,
    PRIMARY KEY(source_id,scope_id), FOREIGN KEY(source_id) REFERENCES occasion_commerce_restore_v1_origins(source_id)
  ) STRICT`,
  restoreBindingWrite:`INSERT OR IGNORE INTO occasion_commerce_restore_v1_bindings(source_id,scope_id,original_scope_id)
    SELECT s.source_id,?,s.scope_id FROM occasion_commerce_v1_sources s
    JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
    JOIN occasion_commerce_v1_decisions d ON d.scope_id=s.scope_id
    WHERE s.source_id=? AND s.scope_id=? AND o.installation_fingerprint=?
      AND s.state='ACKNOWLEDGED' AND d.verdict='CONFIRMED_OWNED'`,
  restoreBindingRead:`SELECT b.source_id,b.scope_id,b.original_scope_id,s.state
    FROM occasion_commerce_restore_v1_bindings b
    JOIN occasion_commerce_v1_sources s ON s.source_id=b.source_id AND s.scope_id=b.original_scope_id
    JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
    WHERE b.source_id=? AND b.scope_id=?`,
  // Separate entitled associations: old diagnostic associations are never
  // automatically promoted. Only the fresh authenticated restore gate links.
  entitledBindingSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_restore_v1_entitled_bindings(
    source_id TEXT NOT NULL, scope_id TEXT NOT NULL, original_scope_id TEXT NOT NULL,
    PRIMARY KEY(source_id,scope_id), FOREIGN KEY(source_id) REFERENCES occasion_commerce_restore_v1_origins(source_id)
  ) STRICT`,
  entitledBindingIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_restore_v1_entitled_scope ON occasion_commerce_restore_v1_entitled_bindings(scope_id)`,
  entitledBindingWrite:`INSERT OR IGNORE INTO occasion_commerce_restore_v1_entitled_bindings(source_id,scope_id,original_scope_id)
    SELECT s.source_id,?,s.scope_id FROM occasion_commerce_v1_sources s
    JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
    JOIN occasion_commerce_v1_decisions d ON d.scope_id=s.scope_id
    WHERE s.source_id=? AND s.scope_id=? AND o.installation_fingerprint=?
      AND s.state='ACKNOWLEDGED' AND d.verdict='CONFIRMED_OWNED'`,
  entitledBindingRead:`SELECT b.source_id,b.scope_id,b.original_scope_id,s.state,o.installation_fingerprint
    FROM occasion_commerce_restore_v1_entitled_bindings b
    JOIN occasion_commerce_v1_sources s ON s.source_id=b.source_id AND s.scope_id=b.original_scope_id
    JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
    WHERE b.source_id=? AND b.scope_id=?`,
  // One aggregate/sequence per installation scope, across direct and restored
  // sources. Run in the same transaction as source state change or link insert.
  // A mismatched/stale observation cannot refresh any scope.
  unifiedDecisionWrite:`WITH verified AS (
    SELECT source_id,scope_id FROM occasion_commerce_v1_sources WHERE source_id=? AND scope_id=? AND state=?
  ), affected AS (
    SELECT scope_id FROM verified UNION SELECT b.scope_id FROM occasion_commerce_restore_v1_entitled_bindings b
    JOIN verified v ON v.source_id=b.source_id AND v.scope_id=b.original_scope_id
  ), projected AS (
    SELECT s.scope_id,s.state FROM occasion_commerce_v1_sources s JOIN affected a ON a.scope_id=s.scope_id
    UNION ALL
    SELECT b.scope_id,s.state FROM occasion_commerce_restore_v1_entitled_bindings b
    JOIN affected a ON a.scope_id=b.scope_id
    JOIN occasion_commerce_v1_sources s ON s.source_id=b.source_id AND s.scope_id=b.original_scope_id
    JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
  ), aggregate AS (
    SELECT scope_id,CASE WHEN MAX(state='ACKNOWLEDGED')=1 THEN 'CONFIRMED_OWNED' ELSE 'CONFIRMED_DENIED' END verdict
    FROM projected WHERE state IN ('ACKNOWLEDGED','REVOKED') GROUP BY scope_id
  )
  INSERT INTO occasion_commerce_v1_decisions(scope_id,verdict,decision_sequence)
    SELECT scope_id,verdict,1 FROM aggregate WHERE 1
  ON CONFLICT(scope_id) DO UPDATE SET verdict=excluded.verdict,decision_sequence=occasion_commerce_v1_decisions.decision_sequence+1
    WHERE occasion_commerce_v1_decisions.verdict<>excluded.verdict`,
  restoreChallengeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_restore_v1_challenges(
    challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL
  ) STRICT`,
  restoreChallengeIndex:`CREATE INDEX IF NOT EXISTS occasion_commerce_restore_v1_expiry ON occasion_commerce_restore_v1_challenges(expires_at)`,
  restoreExpire:`DELETE FROM occasion_commerce_restore_v1_challenges WHERE expires_at<=?`,
  restoreIssue:`INSERT INTO occasion_commerce_restore_v1_challenges(challenge_hash,binding_hash,expires_at)
    SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_restore_v1_challenges)<4096`,
  restoreConsume:`DELETE FROM occasion_commerce_restore_v1_challenges
    WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,
});
