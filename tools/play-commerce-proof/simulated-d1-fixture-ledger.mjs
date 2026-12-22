// MO.6.4D.2(b): synthetic-only D1 batch contract. No deployment, real
// purchase tokens, identity inference, signing, acknowledgement or grants.
// db is an injected D1Database-shaped binding, not a client request field.

export const SCHEMA = [
  `CREATE TABLE IF NOT EXISTS simulated_d1_sources (
    source_id TEXT PRIMARY KEY,
    subject_id TEXT NOT NULL,
    observation_sequence INTEGER NOT NULL CHECK (observation_sequence BETWEEN 1 AND 9007199254740991),
    observation TEXT NOT NULL CHECK (observation IN (
      'PURCHASED_UNACKNOWLEDGED','PURCHASED_ALREADY_ACKNOWLEDGED','PENDING','CANCELLED','INDETERMINATE'
    )),
    source_verdict TEXT NOT NULL CHECK (source_verdict IN ('NONE','OWNED','DENIED')),
    authoritative_sequence INTEGER NOT NULL CHECK (authoritative_sequence BETWEEN 0 AND observation_sequence)
  ) STRICT`,
  `CREATE INDEX IF NOT EXISTS simulated_d1_subject_verdict
    ON simulated_d1_sources(subject_id, source_verdict)`,
  `CREATE TABLE IF NOT EXISTS simulated_d1_decisions (
    subject_id TEXT PRIMARY KEY,
    verdict TEXT NOT NULL CHECK (verdict IN ('SIMULATED_OWNED','SIMULATED_DENIED')),
    decision_sequence INTEGER NOT NULL CHECK (decision_sequence BETWEEN 1 AND 9007199254740991)
  ) STRICT`,
];

const getSource = 'SELECT * FROM simulated_d1_sources WHERE source_id = ?';
const getDecision = 'SELECT * FROM simulated_d1_decisions WHERE subject_id = ?';
const sourceWrite = `
  INSERT INTO simulated_d1_sources VALUES (?, ?, ?, ?, ?, ?)
  ON CONFLICT(source_id) DO UPDATE SET
    observation_sequence = MAX(simulated_d1_sources.observation_sequence, excluded.observation_sequence),
    observation = CASE WHEN excluded.observation_sequence > simulated_d1_sources.observation_sequence
      THEN excluded.observation ELSE simulated_d1_sources.observation END,
    source_verdict = CASE WHEN excluded.source_verdict = 'NONE'
      THEN simulated_d1_sources.source_verdict ELSE excluded.source_verdict END,
    authoritative_sequence = CASE WHEN excluded.authoritative_sequence = 0
      THEN simulated_d1_sources.authoritative_sequence ELSE excluded.authoritative_sequence END
  WHERE simulated_d1_sources.subject_id = excluded.subject_id
    AND NOT (simulated_d1_sources.source_verdict = 'DENIED' AND excluded.source_verdict = 'OWNED')
    AND (
      excluded.observation_sequence > simulated_d1_sources.observation_sequence
      OR (excluded.observation = 'CANCELLED'
        AND excluded.observation_sequence < simulated_d1_sources.observation_sequence
        AND excluded.observation_sequence > simulated_d1_sources.authoritative_sequence)
    )`;

// The aggregate is recalculated only after matching authoritative evidence
// is in the source row. It is in the same atomic batch as the guarded write.
// Replaying identical evidence can only reproduce the already-derived
// aggregate; it never increases the sequence unless the verdict changes.
// No reliance on client-side read/modify/write or a previous batch's changes().
const decisionWrite = `
  INSERT INTO simulated_d1_decisions(subject_id, verdict, decision_sequence)
  SELECT ?, CASE WHEN EXISTS (
    SELECT 1 FROM simulated_d1_sources WHERE subject_id = ? AND source_verdict = 'OWNED'
  ) THEN 'SIMULATED_OWNED' ELSE 'SIMULATED_DENIED' END, 1
  WHERE EXISTS (
    SELECT 1 FROM simulated_d1_sources
    WHERE source_id = ? AND subject_id = ? AND authoritative_sequence = ?
      AND source_verdict = ? AND source_verdict <> 'NONE'
  )
  ON CONFLICT(subject_id) DO UPDATE SET
    verdict = excluded.verdict, decision_sequence = simulated_d1_decisions.decision_sequence + 1
  WHERE simulated_d1_decisions.verdict <> excluded.verdict`;

const states = new Set([
  'PURCHASED_UNACKNOWLEDGED','PURCHASED_ALREADY_ACKNOWLEDGED','PENDING','CANCELLED','INDETERMINATE',
]);
const isPositive = s => s === 'PURCHASED_UNACKNOWLEDGED' || s === 'PURCHASED_ALREADY_ACKNOWLEDGED';
const subjectPattern = /^sim-subject-[a-z0-9]{1,48}$/;
const sourcePattern = /^sim-source-[a-z0-9]{1,48}$/;
const validSubject = s => typeof s === 'string' && subjectPattern.test(s);
const validSequence = n => Number.isSafeInteger(n) && n > 0;
const verdicts = new Set(['SIMULATED_OWNED', 'SIMULATED_DENIED']);
const result = (status, row) => Object.freeze({
  status, simulatedDecision: row?.verdict ?? 'NO_DECISION',
  decisionSequence: row?.decision_sequence ?? null,
  simulated: true, grantsEntitlement: false, permitsAcknowledgement: false, permitsDownload: false,
});
const checkedRows = response => {
  if (response?.success !== true || !Array.isArray(response.results)) throw new Error('invalid batch response');
  return response.results;
};
const one = (response, valid) => {
  const rows = checkedRows(response);
  if (rows.length > 1 || (rows.length === 1 && !valid(rows[0]))) throw new Error('invalid row');
  return rows[0];
};
const validSourceRow = r => r && typeof r.source_id === 'string' && validSubject(r.subject_id) &&
  validSequence(r.observation_sequence) && states.has(r.observation) &&
  ['NONE','OWNED','DENIED'].includes(r.source_verdict) &&
  Number.isSafeInteger(r.authoritative_sequence) && r.authoritative_sequence >= 0 &&
  r.authoritative_sequence <= r.observation_sequence &&
  (r.source_verdict === 'NONE') === (r.authoritative_sequence === 0);
const validDecisionRow = r => r && validSubject(r.subject_id) && verdicts.has(r.verdict) &&
  validSequence(r.decision_sequence);

function classify(previous, state, seq, subjectId) {
  if (previous?.subject_id !== undefined && previous.subject_id !== subjectId) return 'REJECTED_BINDING';
  if (previous && seq < previous.observation_sequence &&
      !(state === 'CANCELLED' && seq > previous.authoritative_sequence)) return 'STALE';
  if (previous && seq === previous.observation_sequence) {
    return previous.observation === state ? 'DUPLICATE' : 'CONFLICT';
  }
  if (previous?.source_verdict === 'DENIED' && isPositive(state)) return 'REJECTED_CANCELLED_SOURCE';
  return 'ACCEPTED';
}

export function createSimulatedD1FixtureLedger(db) {
  const bound = (sql, ...params) => db.prepare(sql).bind(...params);

  async function initialize() {
    const response = await db.batch(SCHEMA.map(sql => bound(sql)));
    if (!Array.isArray(response) || response.length !== SCHEMA.length) throw new Error('schema failed');
    response.forEach(checkedRows);
  }

  async function apply(observation) {
    if (!observation || typeof observation !== 'object' || Object.keys(observation).length !== 4 ||
        !['sourceId','subjectId','sequence','state'].every(k => Object.hasOwn(observation,k))) {
      return result('REJECTED_INPUT');
    }
    const {sourceId, subjectId, sequence, state} = observation;
    if (typeof sourceId !== 'string' || !sourcePattern.test(sourceId) || !validSubject(subjectId) ||
        !validSequence(sequence) || !states.has(state)) return result('REJECTED_INPUT');
    const sourceVerdict = isPositive(state) ? 'OWNED' : state === 'CANCELLED' ? 'DENIED' : 'NONE';
    try {
      // All reads and conditional mutations occur within ONE D1 transaction.
      const rows = await db.batch([
        bound(getSource, sourceId),
        bound(getDecision, subjectId),
        bound(sourceWrite, sourceId, subjectId, sequence, state, sourceVerdict,
          sourceVerdict === 'NONE' ? 0 : sequence),
        bound(decisionWrite, subjectId, subjectId, sourceId, subjectId, sequence, sourceVerdict),
        bound(getSource, sourceId),
        bound(getDecision, subjectId),
      ]);
      if (!Array.isArray(rows) || rows.length !== 6) throw new Error('invalid batch response');
      const before = one(rows[0], r => validSourceRow(r) && r.source_id === sourceId);
      const prior = one(rows[1], r => validDecisionRow(r) && r.subject_id === subjectId);
      checkedRows(rows[2]); checkedRows(rows[3]);
      const after = one(rows[4], r => validSourceRow(r) && r.source_id === sourceId);
      const final = one(rows[5], r => validDecisionRow(r) && r.subject_id === subjectId);
      const classification = classify(before, state, sequence, subjectId);
      if (classification === 'REJECTED_BINDING') return result(classification);
      if (classification !== 'ACCEPTED') return result(classification, final);
      if (!after || after.subject_id !== subjectId ||
          after.observation_sequence !== Math.max(sequence, before?.observation_sequence ?? 0)) {
        throw new Error('write postcondition failed');
      }
      if (sourceVerdict === 'NONE') return result('PRESERVED', final);
      if (after.authoritative_sequence !== sequence || after.source_verdict !== sourceVerdict || !final) {
        throw new Error('authoritative write postcondition failed');
      }
      return result(prior?.verdict === final.verdict ? 'UNCHANGED' : 'RECORDED', final);
    } catch {
      // Transaction might have committed but the response been lost: retry
      // identical trusted input, not a new purchase or a new sequence.
      return result('STORAGE_ERROR');
    }
  }

  async function read(subjectId) {
    if (!validSubject(subjectId)) return result('REJECTED_INPUT');
    try {
      const response = await db.batch([bound(getDecision, subjectId)]);
      if (!Array.isArray(response) || response.length !== 1) throw new Error('invalid response');
      return result('READ', one(response[0], r => validDecisionRow(r) && r.subject_id === subjectId));
    } catch { return result('STORAGE_ERROR'); }
  }
  return Object.freeze({initialize, apply, read});
}
