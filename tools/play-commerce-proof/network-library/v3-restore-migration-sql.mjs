// Worker-safe fixed SQL; no crypto or application authority imports.
export const LEGACY_DB='445d1ac4-8d31-4160-96bc-540cf79015b6';
// Separate, fixed allowlist. Never add these statements to the old Worker
// or ordinary commerce RPC. The SELECTs must run against the old primary in
// a single read-only batch. No token, order number or account is persisted.
export const V3_MIGRATION_SQL=Object.freeze({
  legacyIdentity:'SELECT target_db,runtime_subject FROM network_fixture_bridge_identity WHERE singleton=1',
  legacyPin:'SELECT config_hash,ack_attempted FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1',
  legacySources:'SELECT source_id,scope_id,state,ack_attempts FROM occasion_commerce_v1_sources LIMIT 2',
  legacyDecisions:'SELECT scope_id,verdict,decision_sequence FROM occasion_commerce_v1_decisions LIMIT 2',
  markerSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v3_test_migration(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1), admitted INTEGER NOT NULL CHECK(admitted=1)
  ) STRICT`,
  // CHECK failure, duplicate marker, or any subsequent INSERT failure aborts
  // the entire primary transaction. This is a one-shot seed, not upsert.
  markerInsert:`INSERT INTO occasion_commerce_v3_test_migration(singleton,admitted)
    VALUES(1,COALESCE((SELECT 1 WHERE
      EXISTS(SELECT 1 FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db=? AND runtime_subject=?)
      AND EXISTS(SELECT 1 FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED')
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_decisions)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_origins)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_entitled_bindings)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_bindings)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_challenges)
    ),0))`,
  sourceInsert:`INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state,ack_attempts)
    VALUES(?,?,'ACKNOWLEDGED',1)`,
  originInsert:`INSERT INTO occasion_commerce_restore_v1_origins(source_id,scope_id,installation_fingerprint)
    VALUES(?,?,?)`,
  decisionInsert:`INSERT INTO occasion_commerce_v1_decisions(scope_id,verdict,decision_sequence)
    VALUES(?,'CONFIRMED_OWNED',1)`
});

// Separate temporary original-installation proof table on the seed target.
// No public input can select a source; only the one reviewed migration runs.
export const MIGRATION_CHALLENGE_SQL=Object.freeze({
  migrationChallengeSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v3_migration_challenges(
    challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL) STRICT`,
  migrationExpire:'DELETE FROM occasion_commerce_v3_migration_challenges WHERE expires_at<=?',
  migrationIssue:`INSERT INTO occasion_commerce_v3_migration_challenges(challenge_hash,binding_hash,expires_at)
    SELECT ?,?,? WHERE NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources)
      AND (SELECT count(*) FROM occasion_commerce_v3_migration_challenges)<16`,
  migrationConsume:`DELETE FROM occasion_commerce_v3_migration_challenges
    WHERE challenge_hash=? AND binding_hash=? AND expires_at>?
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources)`
});
