import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { openSimulatedFixtureLedger } from './simulated-fixture-ledger.mjs';

const a = 'sim-subject-a', b = 'sim-subject-b';
const one = 'sim-source-one', two = 'sim-source-two';
const purchased = 'PURCHASED_UNACKNOWLEDGED', ack = 'PURCHASED_ALREADY_ACKNOWLEDGED';
const input = (state, sequence = 1, sourceId = one, subjectId = a) =>
  ({state, sequence, sourceId, subjectId});
function check(r, status, decision = 'NO_DECISION', seq = null) {
  assert.deepEqual(r, {status, simulatedDecision: decision, decisionSequence: seq,
    simulated: true, grantsEntitlement: false, permitsAcknowledgement: false, permitsDownload: false});
}
const owned = 'SIMULATED_OWNED', denied = 'SIMULATED_DENIED';
function withLedger(fn) {
  const l = openSimulatedFixtureLedger();
  try { fn(l); } finally { l.close(); }
}

test('pending and indeterminate never create a positive or negative decision', () => withLedger(l => {
  check(l.apply(input('PENDING')), 'PRESERVED');
  check(l.apply(input('INDETERMINATE', 2)), 'PRESERVED');
  check(l.read(a), 'READ');
}));
test('strictly synthetic input, no raw proof or token', () => withLedger(l => {
  for (const bad of [
    null, {}, input('API_OBSERVED_PURCHASED_UNACKNOWLEDGED'),
    input(purchased, 0), input(purchased, 1.5),
    input(purchased, Number.MAX_SAFE_INTEGER + 1), input(purchased, 1, 'raw-token'),
    input(purchased, 1, one, 'actual-account'), {...input(purchased), purchaseToken: 'x'},
  ]) check(l.apply(bad), 'REJECTED_INPUT');
  check(l.read(a), 'READ');
}));
test('positive and acknowledged are observations only; retransmission is idempotent', () => withLedger(l => {
  check(l.apply(input(purchased)), 'RECORDED', owned, 1);
  check(l.apply(input(purchased)), 'DUPLICATE', owned, 1);
  check(l.apply(input(ack, 2)), 'UNCHANGED', owned, 1);
  check(l.read(a), 'READ', owned, 1);
}));
test('same identity cannot be bound across subjects', () => withLedger(l => {
  l.apply(input(purchased));
  check(l.apply(input(purchased, 2, one, b)), 'REJECTED_BINDING');
  check(l.read(b), 'READ');
  check(l.read(a), 'READ', owned, 1);
}));
test('unknown result preserves existing decision but cannot mask a newer authoritative cancellation', () => withLedger(l => {
  l.apply(input(purchased));
  check(l.apply(input('INDETERMINATE', 3)), 'PRESERVED', owned, 1);
  check(l.apply(input('CANCELLED', 2)), 'RECORDED', denied, 2);
  check(l.apply(input('PENDING', 4)), 'PRESERVED', denied, 2);
  check(l.apply(input('CANCELLED', 5)), 'UNCHANGED', denied, 2);
}));
test('newer indeterminate prevents older positive evidence from creating a decision', () => withLedger(l => {
  check(l.apply(input('INDETERMINATE', 2)), 'PRESERVED');
  check(l.apply(input(purchased, 1)), 'STALE');
}));
test('same observation sequence with different state is rejected', () => withLedger(l => {
  l.apply(input(purchased));
  check(l.apply(input('CANCELLED')), 'CONFLICT', owned, 1);
  check(l.read(a), 'READ', owned, 1);
}));
test('refund causes durable denial; stale and terminal source cannot restore', () => withLedger(l => {
  l.apply(input(purchased));
  check(l.apply(input('CANCELLED', 2)), 'RECORDED', denied, 2);
  check(l.apply(input(purchased)), 'STALE', denied, 2);
  check(l.apply(input(purchased, 3)), 'REJECTED_CANCELLED_SOURCE', denied, 2);
  check(l.apply(input('CANCELLED', 4)), 'UNCHANGED', denied, 2);
  check(l.apply(input(ack, 1, two)), 'RECORDED', owned, 3);
}));
test('aggregate right persists while another independent source remains active', () => withLedger(l => {
  l.apply(input(purchased));
  check(l.apply(input(ack, 1, two)), 'UNCHANGED', owned, 1);
  check(l.apply(input('CANCELLED', 2)), 'UNCHANGED', owned, 1);
  check(l.apply(input('CANCELLED', 2, two)), 'RECORDED', denied, 2);
}));
test('cancelled first observation establishes denial, not ownership', () => withLedger(l => {
  check(l.apply(input('CANCELLED')), 'RECORDED', denied, 1);
  check(l.apply(input('PENDING', 2)), 'PRESERVED', denied, 1);
}));
test('restart retains uniqueness and decision sequence', () => {
  const dir = mkdtempSync(join(tmpdir(), 'fixture-ledger-'));
  try {
    const path = join(dir, 'simulation.sqlite');
    let l = openSimulatedFixtureLedger(path);
    try { l.apply(input(purchased)); l.apply(input('CANCELLED', 2)); } finally { l.close(); }
    l = openSimulatedFixtureLedger(path);
    try {
      check(l.read(a), 'READ', denied, 2);
      check(l.apply(input(purchased)), 'STALE', denied, 2);
      check(l.apply(input(purchased, 3, one, b)), 'REJECTED_BINDING');
      check(l.apply(input(purchased, 1, two)), 'RECORDED', owned, 3);
    } finally { l.close(); }
  } finally { rmSync(dir, {recursive: true, force: true}); }
});
test('database failure rolls back source claim and aggregate together', () => {
  const dir = mkdtempSync(join(tmpdir(), 'fixture-ledger-'));
  try {
    const path = join(dir, 'simulation.sqlite');
    const l = openSimulatedFixtureLedger(path);
    const inspect = new DatabaseSync(path);
    try {
      inspect.exec(`CREATE TRIGGER fail_decision BEFORE INSERT ON simulated_decisions
        BEGIN SELECT RAISE(ABORT, 'simulated failure'); END;`);
      check(l.apply(input(purchased)), 'STORAGE_ERROR');
      assert.equal(inspect.prepare('SELECT COUNT(*) AS n FROM simulated_sources').get().n, 0);
      check(l.read(a), 'READ');
      inspect.exec('DROP TRIGGER fail_decision');
      check(l.apply(input(purchased)), 'RECORDED', owned, 1);
    } finally { inspect.close(); l.close(); }
  } finally { rmSync(dir, {recursive: true, force: true}); }
});
test('database unavailable fails closed without leaking error detail', () => {
  const l = openSimulatedFixtureLedger();
  l.close();
  check(l.read(a), 'STORAGE_ERROR');
  check(l.apply(input(purchased)), 'STORAGE_ERROR');
});
