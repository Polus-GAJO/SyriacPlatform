// MO.6.4D.2(a): LOCAL synthetic SQLite ledger. No live adapter or authority.
// Synthetic subjects represent an already established trusted binding; they
// are NOT a proposal to add user accounts. Never feed this from a client,
// a live proof result or a purchase token. No endpoint, signing, ack or grant.
import { DatabaseSync } from 'node:sqlite';

const observations = new Set([
  'PURCHASED_UNACKNOWLEDGED', 'PURCHASED_ALREADY_ACKNOWLEDGED',
  'PENDING', 'CANCELLED', 'INDETERMINATE',
]);
const sourcePattern = /^sim-source-[a-z0-9]{1,48}$/;
const subjectPattern = /^sim-subject-[a-z0-9]{1,48}$/;
const validSequence = n => Number.isSafeInteger(n) && n > 0;
const isPositive = value => value === 'PURCHASED_UNACKNOWLEDGED' ||
  value === 'PURCHASED_ALREADY_ACKNOWLEDGED';

const result = (status, row = undefined) => Object.freeze({
  status,
  simulatedDecision: row?.verdict ?? 'NO_DECISION',
  decisionSequence: row?.decision_sequence ?? null,
  simulated: true,
  grantsEntitlement: false,
  permitsAcknowledgement: false,
  permitsDownload: false,
});

export function openSimulatedFixtureLedger(path = ':memory:') {
  const db = new DatabaseSync(path);
  try {
    db.exec(`
      CREATE TABLE IF NOT EXISTS simulated_sources (
        source_id TEXT PRIMARY KEY,
        subject_id TEXT NOT NULL,
        observation_sequence INTEGER NOT NULL CHECK (observation_sequence > 0),
        observation TEXT NOT NULL CHECK (observation IN (
          'PURCHASED_UNACKNOWLEDGED','PURCHASED_ALREADY_ACKNOWLEDGED',
          'PENDING','CANCELLED','INDETERMINATE'
        )),
        source_verdict TEXT NOT NULL CHECK (source_verdict IN ('NONE','OWNED','DENIED')),
        authoritative_sequence INTEGER NOT NULL CHECK (authoritative_sequence >= 0 AND
          authoritative_sequence <= observation_sequence)
      ) STRICT;
      CREATE INDEX IF NOT EXISTS simulated_subject_verdict
        ON simulated_sources(subject_id, source_verdict);
      CREATE TABLE IF NOT EXISTS simulated_decisions (
        subject_id TEXT PRIMARY KEY,
        verdict TEXT NOT NULL CHECK (verdict IN ('SIMULATED_OWNED','SIMULATED_DENIED')),
        decision_sequence INTEGER NOT NULL CHECK (decision_sequence > 0)
      ) STRICT;
    `);
  } catch (e) {
    db.close();
    throw e;
  }
  const getSource = db.prepare('SELECT * FROM simulated_sources WHERE source_id = ?');
  const getDecision = db.prepare('SELECT * FROM simulated_decisions WHERE subject_id = ?');
  const writeSource = db.prepare(`
    INSERT INTO simulated_sources VALUES (?, ?, ?, ?, ?, ?)
    ON CONFLICT(source_id) DO UPDATE SET
      observation_sequence = excluded.observation_sequence,
      observation = excluded.observation,
      source_verdict = excluded.source_verdict,
      authoritative_sequence = excluded.authoritative_sequence
  `);
  const active = db.prepare(`
    SELECT EXISTS(SELECT 1 FROM simulated_sources
      WHERE subject_id = ? AND source_verdict = 'OWNED') AS owned
  `);
  const writeDecision = db.prepare(`
    INSERT INTO simulated_decisions VALUES (?, ?, ?)
    ON CONFLICT(subject_id) DO UPDATE SET
      verdict = excluded.verdict, decision_sequence = excluded.decision_sequence
  `);

  function apply(observation) {
    // Allow only the exact synthetic input shape, no real identifiers/proof.
    if (!observation || typeof observation !== 'object' ||
        Object.keys(observation).length !== 4 ||
        !['sourceId','subjectId','sequence','state'].every(k => Object.hasOwn(observation, k))) {
      return result('REJECTED_INPUT');
    }
    const {sourceId, subjectId, sequence, state} = observation;
    if (typeof sourceId !== 'string' || !sourcePattern.test(sourceId) ||
        typeof subjectId !== 'string' || !subjectPattern.test(subjectId) ||
        !validSequence(sequence) || !observations.has(state)) return result('REJECTED_INPUT');
    // Local single SQLite writer transaction. D1 does NOT expose BEGIN;
    // its future adapter must implement equivalent conditional atomic writes.
    let began = false;
    try {
      db.exec('BEGIN IMMEDIATE');
      began = true;
      const previous = getSource.get(sourceId);
      const current = () => getDecision.get(subjectId);
      const done = (status, row) => {
        db.exec('COMMIT');
        began = false;
        return result(status, row);
      };
      if (previous && previous.subject_id !== subjectId) return done('REJECTED_BINDING');
      // A late, authoritative cancellation that postdates the last
      // authoritative observation must not be masked by a newer uncertainty.
      const lateCancellation = previous && state === 'CANCELLED' &&
        sequence < previous.observation_sequence &&
        sequence > previous.authoritative_sequence;
      if (previous && sequence < previous.observation_sequence && !lateCancellation) {
        return done('STALE', current());
      }
      if (previous && sequence === previous.observation_sequence) {
        return done(previous.observation === state ? 'DUPLICATE' : 'CONFLICT', current());
      }
      if (previous?.source_verdict === 'DENIED' && isPositive(state)) {
        return done('REJECTED_CANCELLED_SOURCE', current());
      }
      let verdict = previous?.source_verdict ?? 'NONE';
      if (isPositive(state)) verdict = 'OWNED';
      if (state === 'CANCELLED') verdict = 'DENIED';
      // Record the latest trusted observation watermark, even when uncertain,
      // without replacing the last authoritative source verdict.
      const authoritative = isPositive(state) || state === 'CANCELLED';
      writeSource.run(sourceId, subjectId,
        lateCancellation ? previous.observation_sequence : sequence,
        lateCancellation ? previous.observation : state,
        verdict, authoritative ? sequence : (previous?.authoritative_sequence ?? 0));
      const before = current();
      if (!isPositive(state) && state !== 'CANCELLED') return done('PRESERVED', before);
      const effective = active.get(subjectId).owned ? 'SIMULATED_OWNED' : 'SIMULATED_DENIED';
      if (before?.verdict === effective) return done('UNCHANGED', before);
      const next = (before?.decision_sequence ?? 0) + 1;
      if (!validSequence(next)) throw new Error('decision sequence exhausted');
      writeDecision.run(subjectId, effective, next);
      return done('RECORDED', current());
    } catch {
      if (began) {
        try { db.exec('ROLLBACK'); } catch { /* no database detail returned */ }
      }
      return result('STORAGE_ERROR');
    }
  }

  function read(subjectId) {
    if (typeof subjectId !== 'string' || !subjectPattern.test(subjectId)) return result('REJECTED_INPUT');
    try { return result('READ', getDecision.get(subjectId)); }
    catch { return result('STORAGE_ERROR'); }
  }
  return Object.freeze({ apply, read, close: () => db.close() });
}
