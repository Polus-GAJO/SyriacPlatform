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
