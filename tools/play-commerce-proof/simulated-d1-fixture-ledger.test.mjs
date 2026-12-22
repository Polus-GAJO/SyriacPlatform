import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { mkdtempSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { createSimulatedD1FixtureLedger } from './simulated-d1-fixture-ledger.mjs';
import { openSimulatedFixtureLedger } from './simulated-fixture-ledger.mjs';

// Small local DB.batch emulation: execute exact adapter SQL in a transaction.
// Not Cloudflare, network, distributed consistency or a production mock API.
function binding(path = ':memory:') {
  const sql = new DatabaseSync(path);
  let failAt = -1, dropResponse = false, malformedResponse = false;
  const db = {
    prepare(statement) {
      assert.doesNotMatch(statement, /^\s*(BEGIN|COMMIT|ROLLBACK|SAVEPOINT)\b/i);
      return {bind: (...params) => ({statement, params})};
    },
    async batch(statements) {
      sql.exec('BEGIN IMMEDIATE');
      let results;
      try {
        results = statements.map(({statement, params}, i) => {
          if (i === failAt) throw new Error('injected failure');
          const prepared = sql.prepare(statement);
          return {success: true, results: prepared.all(...params)};
        });
        sql.exec('COMMIT');
      } catch (e) {
        sql.exec('ROLLBACK');
        throw e;
      }
      if (dropResponse) { dropResponse = false; throw new Error('response lost'); }
      if (malformedResponse) { malformedResponse = false; return [{success: false}]; }
      return results;
    },
  };
  return {db, sql, failAt: n => {failAt = n;}, loseReply: () => {dropResponse = true;},
    malformReply: () => {malformedResponse = true;}, close: () => sql.close()};
}
const own = 'PURCHASED_UNACKNOWLEDGED', ack = 'PURCHASED_ALREADY_ACKNOWLEDGED';
const a = 'sim-subject-a', b = 'sim-subject-b', s = 'sim-source-one', t = 'sim-source-two';
const input = (state, sequence = 1, sourceId = s, subjectId = a) => ({state, sequence, sourceId, subjectId});
const check = (r, status, verdict = 'NO_DECISION', decisionSequence = null) => assert.deepEqual(r, {
  status, simulatedDecision: verdict, decisionSequence, simulated: true,
  grantsEntitlement: false, permitsAcknowledgement: false, permitsDownload: false,
});
const owned = 'SIMULATED_OWNED', denied = 'SIMULATED_DENIED';
async function use(fn) {
  const db = binding();
  const l = createSimulatedD1FixtureLedger(db.db);
  try { await l.initialize(); await fn(l, db); } finally { db.close(); }
}

test('D1 pending and failures do not authorize', async () => use(async l => {
  check(await l.apply(input('PENDING')), 'PRESERVED');
  check(await l.apply(input('INDETERMINATE', 2)), 'PRESERVED');
  check(await l.apply(input(own, 1)), 'STALE');
  check(await l.read(a), 'READ');
}));
test('D1 strict inputs and negative results', async () => use(async l => {
  for (const v of [null, {}, input('API_OBSERVED_PURCHASED_UNACKNOWLEDGED'),
    input(own, 0), input(own, 1, 'not-fixture'), {...input(own), token:'no'}]) {
    check(await l.apply(v), 'REJECTED_INPUT');
  }
  check(await l.apply(input('CANCELLED')), 'RECORDED', denied, 1);
}));
test('D1 duplicate, conflicting and cross-subject source claims', async () => use(async l => {
  check(await l.apply(input(own)), 'RECORDED', owned, 1);
  check(await l.apply(input(own)), 'DUPLICATE', owned, 1);
  check(await l.apply(input(ack)), 'CONFLICT', owned, 1);
  check(await l.apply(input(own, 2, s, b)), 'REJECTED_BINDING');
  check(await l.read(b), 'READ');
}));
test('D1 late cancellation is not masked by uncertainty', async () => use(async l => {
  await l.apply(input(own));
  check(await l.apply(input('INDETERMINATE', 4)), 'PRESERVED', owned, 1);
  check(await l.apply(input('CANCELLED', 3)), 'RECORDED', denied, 2);
  check(await l.apply(input(own, 5)), 'REJECTED_CANCELLED_SOURCE', denied, 2);
  check(await l.apply(input(ack, 1, t)), 'RECORDED', owned, 3);
}));
test('D1 multiple active independent sources aggregate', async () => use(async l => {
  await l.apply(input(own));
  check(await l.apply(input(ack, 1, t)), 'UNCHANGED', owned, 1);
  check(await l.apply(input('CANCELLED', 2)), 'UNCHANGED', owned, 1);
  check(await l.apply(input('CANCELLED', 2, t)), 'RECORDED', denied, 2);
}));
test('D1 source and aggregate rollback together after injected late failure', async () => use(async (l, db) => {
  db.failAt(5);
  check(await l.apply(input(own)), 'STORAGE_ERROR');
  assert.equal(db.sql.prepare('SELECT COUNT(*) AS n FROM simulated_d1_sources').get().n, 0);
  assert.equal(db.sql.prepare('SELECT COUNT(*) AS n FROM simulated_d1_decisions').get().n, 0);
  db.failAt(-1);
  check(await l.apply(input(own)), 'RECORDED', owned, 1);
}));
test('D1 lost committed response recovers by identical retry', async () => use(async (l, db) => {
  db.loseReply();
  check(await l.apply(input(own)), 'STORAGE_ERROR');
  check(await l.apply(input(own)), 'DUPLICATE', owned, 1);
  db.malformReply();
  check(await l.apply(input('CANCELLED', 2)), 'STORAGE_ERROR');
  check(await l.apply(input('CANCELLED', 2)), 'DUPLICATE', denied, 2);
}));
test('D1 two clients issue competing calls via atomic batch', async () => use(async (l, db) => {
  const second = createSimulatedD1FixtureLedger(db.db);
  const [first, competing, replay] = await Promise.all([
    l.apply(input(own)), second.apply(input(own, 1, s, b)), second.apply(input(own)),
  ]);
  check(first, 'RECORDED', owned, 1);
  check(competing, 'REJECTED_BINDING');
  check(replay, 'DUPLICATE', owned, 1);
}));
test('D1 persistent state survives binding restart', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'd1-fixture-'));
  try {
    const path = join(dir, 'fixture.sqlite');
    let next = binding(path);
    try {
      const l = createSimulatedD1FixtureLedger(next.db);
      await l.initialize();
      await l.apply(input(own));
      await l.apply(input('CANCELLED', 2));
    } finally {next.close();}
    next = binding(path);
    try {
      const l = createSimulatedD1FixtureLedger(next.db);
      await l.initialize();
      check(await l.read(a), 'READ', denied, 2);
      check(await l.apply(input(own, 1, t)), 'RECORDED', owned, 3);
    } finally {next.close();}
  } finally {rmSync(dir,{recursive:true,force:true});}
});
test('D1 reference parity across 300 deterministic adversarial observations', async () => use(async l => {
  const reference = openSimulatedFixtureLedger();
  try {
    let seed = 0xcafe1234;
    const draw = n => { seed = (Math.imul(seed,1664525)+1013904223)>>>0; return (seed >>> 16) % n; };
    const states = [own, ack, 'PENDING','CANCELLED','INDETERMINATE'];
    for (let i = 0; i < 300; i++) {
      const observation = input(states[draw(states.length)], 1+draw(30),
        'sim-source-n'+draw(12), draw(2) ? a : b);
      assert.deepEqual(await l.apply(observation), reference.apply(observation), JSON.stringify(observation));
      assert.deepEqual(await l.read(a),reference.read(a));
      assert.deepEqual(await l.read(b),reference.read(b));
    }
  } finally {reference.close();}
}));
