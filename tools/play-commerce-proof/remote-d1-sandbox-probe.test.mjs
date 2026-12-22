import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import worker, {runSyntheticD1Probe,checkSyntheticD1Probe} from './remote-d1-sandbox-probe.mjs';
function binding() {
  const sql = new DatabaseSync(':memory:');
  return {
    sql,
    prepare(statement) {return {bind:(...params)=>({statement,params})};},
    async batch(statements) {
      sql.exec('BEGIN IMMEDIATE');
      try {
        const out = statements.map(({statement,params})=>({
          success:true,results:sql.prepare(statement).all(...params),
        }));
        sql.exec('COMMIT');
        return out;
      } catch (e) {sql.exec('ROLLBACK');throw e;}
    },
  };
}
const id = '1'.repeat(32);
test('remote probe full fixed sequence via local D1-shaped binding',async()=>{
  const db=binding();
  try {
    const out=await runSyntheticD1Probe(db,id);
    assert.equal(out.status,'PASS',JSON.stringify(out));
    assert.equal(out.checks.length,9);
    assert.equal(out.grantsEntitlement,false);
    assert.equal(out.permitsAcknowledgement,false);
    assert.equal(out.permitsDownload,false);
    assert.equal((await checkSyntheticD1Probe(db,id)).status,'PASS');
    assert.equal((await checkSyntheticD1Probe(db,'2'.repeat(32))).status,'FAILED');
    assert.equal((await runSyntheticD1Probe(db,id)).status,'FAILED');
    assert.equal(db.sql.prepare('SELECT COUNT(*) AS n FROM simulated_d1_rollback_probe').get().n,0);
  } finally {db.sql.close();}
});
test('probe rejects arbitrary identifiers and fails closed for unavailable binding',async()=>{
  assert.equal((await runSyntheticD1Probe(null,'arbitrary')).failedCheck,'RUN_ID');
  assert.equal((await runSyntheticD1Probe(null,id)).failedCheck,'INITIALIZE');
  assert.equal((await checkSyntheticD1Probe(null,id)).status,'FAILED');
});
test('loopback Worker rejects external host, method, body, origin and query inputs',async()=>{
  const bad=[
    new Request('https://example.com/run',{method:'POST'}),
    new Request('http://127.0.0.1:8791/run'),
    new Request('http://127.0.0.1:8791/run',{method:'POST',body:'not-allowed'}),
    new Request('http://127.0.0.1:8791/run',{method:'POST',headers:{Origin:'https://example.com'}}),
    new Request('http://127.0.0.1:8791/run?x=y',{method:'POST'}),
    new Request('http://127.0.0.1:8791/check?run=wrong',{method:'POST'}),
    new Request('http://127.0.0.1:8791/check?run='+id+'&run='+id,{method:'POST'}),
  ];
  for (const request of bad) assert.equal((await worker.fetch(request,{})).status,404);
});
test('loopback Worker run and check routes only accept fixed operations',async()=>{
  const db=binding();
  try {
    const result=await worker.fetch(new Request('http://127.0.0.1:8791/run',{method:'POST'}),{SANDBOX_DB:db});
    assert.equal(result.status,200);
    const out=await result.json();
    assert.match(out.runId,/^[0-9a-f]{32}$/);
    assert.equal(out.status,'PASS');
    const check=await worker.fetch(new Request('http://127.0.0.1:8791/check?run='+out.runId,{method:'POST'}),{SANDBOX_DB:db});
    assert.equal(check.status,200);
    assert.equal((await check.json()).status,'PASS');
  } finally {db.sql.close();}
});
