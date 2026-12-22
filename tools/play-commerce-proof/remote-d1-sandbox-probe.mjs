// MO.6.4D.2(c): isolated loopback Worker diagnostic for ONE synthetic-only
// remote D1 database. No token, user input for writes, store/R2 integration,
// public deployment, actual entitlement or acknowledgement.
import { createSimulatedD1FixtureLedger } from './simulated-d1-fixture-ledger.mjs';
const validId = id => typeof id === 'string' && /^[a-f0-9]{32}$/.test(id);
const subject = (id, suffix) => 'sim-subject-' + id + suffix;
const source = (id, suffix) => 'sim-source-' + id + suffix;
const own = 'PURCHASED_UNACKNOWLEDGED', ack = 'PURCHASED_ALREADY_ACKNOWLEDGED';
const owned = 'SIMULATED_OWNED', denied = 'SIMULATED_DENIED';
const flags = Object.freeze({grantsEntitlement:false, permitsAcknowledgement:false, permitsDownload:false});

function requireResult(out, status, state = 'NO_DECISION', sequence = null) {
  if (out?.status !== status || out.simulated !== true || out.simulatedDecision !== state ||
      out.decisionSequence !== sequence || Object.entries(flags).some(([key,value]) => out[key] !== value)) {
    throw new Error('unexpected synthetic result');
  }
}
function insist(ok) { if (!ok) throw new Error('unexpected diagnostic result'); }
const clean = (status, runId, checks, failedCheck = undefined) => ({
  status, runId, checks, ...(failedCheck ? {failedCheck} : {}), ...flags,
});

export async function runSyntheticD1Probe(db, runId) {
  if (!validId(runId)) return clean('FAILED', null, [], 'RUN_ID');
  const checks = [];
  let stage = 'INITIALIZE';
  const step = async (name, fn) => { stage = name; await fn(); checks.push(name); };
  const l = createSimulatedD1FixtureLedger(db);
  const a = subject(runId,'a'), b = subject(runId,'b'), c = subject(runId,'c'), d = subject(runId,'d');
  const s = source(runId,'s'), t = source(runId,'t'), u = source(runId,'u'), v = source(runId,'v');
  const input = (state, sequence, sourceId=s, subjectId=a) => ({state,sequence,sourceId,subjectId});
  try {
    await step('INITIALIZE', async () => {
      await l.initialize();
      const result = await db.batch([db.prepare(`CREATE TABLE IF NOT EXISTS simulated_d1_rollback_probe (
        probe_key TEXT PRIMARY KEY, quantity INTEGER NOT NULL CHECK(quantity >= 0)
      ) STRICT`).bind()]);
      insist(result.length === 1 && result[0].success === true);
      requireResult(await l.read(a), 'READ');
    });
    await step('PENDING_NO_RIGHT', async () => {
      requireResult(await l.apply(input('PENDING',1)), 'PRESERVED');
    });
    await step('FIRST_DURABLE_SIMULATED_DECISION', async () => {
      requireResult(await l.apply(input(own,2)), 'RECORDED',owned,1);
      requireResult(await l.read(a), 'READ',owned,1);
    });
    await step('DUPLICATE_CONFLICT_AND_BINDING', async () => {
      requireResult(await l.apply(input(own,2)), 'DUPLICATE',owned,1);
      requireResult(await l.apply(input(ack,2)), 'CONFLICT',owned,1);
      requireResult(await l.apply(input(own,3,s,b)), 'REJECTED_BINDING');
      requireResult(await l.read(b), 'READ');
    });
    await step('LATE_CANCEL_NOT_MASKED_BY_UNCERTAINTY', async () => {
      requireResult(await l.apply(input('INDETERMINATE',4)), 'PRESERVED',owned,1);
      requireResult(await l.apply(input('CANCELLED',3)), 'RECORDED',denied,2);
      requireResult(await l.apply(input(own,2)), 'STALE',denied,2);
      requireResult(await l.apply(input(own,5)), 'REJECTED_CANCELLED_SOURCE',denied,2);
    });
    await step('INDEPENDENT_SOURCE_RESTORE_AND_AGGREGATE', async () => {
      requireResult(await l.apply(input(own,1,t)), 'RECORDED',owned,3);
      requireResult(await l.apply(input(ack,1,u)), 'UNCHANGED',owned,3);
      requireResult(await l.apply(input('CANCELLED',2,t)), 'UNCHANGED',owned,3);
      requireResult(await l.apply(input('CANCELLED',2,u)), 'RECORDED',denied,4);
    });
    await step('COMPETING_BATCHES_ONE_BINDING', async () => {
      const other = createSimulatedD1FixtureLedger(db);
      const pair = await Promise.all([l.apply(input(own,1,v,c)),other.apply(input(own,1,v,d))]);
      const firstWon = pair[0].status === 'RECORDED';
      requireResult(pair[firstWon ? 0 : 1], 'RECORDED',owned,1);
      requireResult(pair[firstWon ? 1 : 0], 'REJECTED_BINDING');
      requireResult(await l.read(firstWon ? c : d), 'READ',owned,1);
      requireResult(await l.read(firstWon ? d : c), 'READ');
    });
    await step('ATOMIC_CONSTRAINT_ROLLBACK', async () => {
      let rejected = false;
      try {
        const responses = await db.batch([
          db.prepare('INSERT INTO simulated_d1_rollback_probe VALUES (?,?)').bind(runId+'a',1),
          db.prepare('INSERT INTO simulated_d1_rollback_probe VALUES (?,?)').bind(runId+'b',-1),
        ]);
        rejected = responses.some(r => r?.success === false);
      } catch { rejected = true; }
      insist(rejected);
      const rows = await db.batch([db.prepare(
        'SELECT COUNT(*) AS n FROM simulated_d1_rollback_probe WHERE probe_key IN (?,?)'
      ).bind(runId+'a',runId+'b')]);
      insist(rows[0]?.success === true && rows[0]?.results?.[0]?.n === 0);
    });
    await step('DURABLE_READ', async () => {
      const result = await checkSyntheticD1Probe(db,runId);
      insist(result.status === 'PASS');
    });
    return clean('PASS',runId,checks);
  } catch {
    return clean('FAILED',runId,checks,stage);
  }
}

export async function checkSyntheticD1Probe(db,runId) {
  if (!validId(runId)) return clean('FAILED',null,[],'RUN_ID');
  try {
    const l = createSimulatedD1FixtureLedger(db);
    requireResult(await l.read(subject(runId,'a')), 'READ',denied,4);
    requireResult(await l.read(subject(runId,'b')), 'READ');
    const c = await l.read(subject(runId,'c')), d = await l.read(subject(runId,'d'));
    const firstWon = c.simulatedDecision === owned;
    requireResult(firstWon ? c : d, 'READ',owned,1);
    requireResult(firstWon ? d : c, 'READ');
    return clean('PASS',runId,['PERSISTED_DENIAL_AND_UNIQUE_BINDING']);
  } catch { return clean('FAILED',runId,[],'DURABLE_READ'); }
}

// Bind exclusively to loopback via the supplied temporary Wrangler config;
// never deploy. Only fixed synthetic operations. No real inputs accepted.
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.hostname !== '127.0.0.1' || request.method !== 'POST' ||
        request.headers.get('origin')) {
      return new Response('Not found', {status:404});
    }
    // Some HTTP runtimes represent an empty POST as a zero-length body.
    // Accept that representation, but do not accept any payload.
    if (request.body !== null) {
      const reader = request.body.getReader();
      try {
        const first = await reader.read();
        if (!first.done) {
          await reader.cancel();
          return new Response('Not found',{status:404});
        }
      } catch { return new Response('Not found',{status:404}); }
      finally { reader.releaseLock(); }
    }
    let outcome;
    if (url.pathname === '/run' && url.search === '') {
      outcome = await runSyntheticD1Probe(env.SANDBOX_DB,crypto.randomUUID().replaceAll('-',''));
    } else if (url.pathname === '/check' && [...url.searchParams.keys()].join(',') === 'run' &&
               validId(url.searchParams.get('run'))) {
      outcome = await checkSyntheticD1Probe(env.SANDBOX_DB,url.searchParams.get('run'));
    } else return new Response('Not found',{status:404});
    return Response.json(outcome, {status:outcome.status === 'PASS' ? 200 : 500,
      headers:{'Cache-Control':'no-store'}});
  },
};
