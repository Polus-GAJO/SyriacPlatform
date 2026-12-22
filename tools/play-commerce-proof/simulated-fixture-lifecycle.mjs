// MO.6.4D.3(b). Internal SQLite helper, synthetic proof binding only.
// No live transport, no acknowledgement call, no actual entitlement.
// Use the SAME database transaction as the proof association, not a second DB.
export function simulatedFixtureLifecycle(db) {
  const readyWindowMillis=30_000;
  const validClock=n=>Number.isSafeInteger(n)&&n>=0;
  db.exec(`
    CREATE TABLE IF NOT EXISTS simulated_proof_lifecycle (
      intent_id TEXT NOT NULL REFERENCES simulated_proof_intents(intent_id),
      source_hmac TEXT NOT NULL,
      attempt_sequence INTEGER NOT NULL CHECK(attempt_sequence>0),
      applied_sequence INTEGER NOT NULL CHECK(applied_sequence>=0 AND applied_sequence<=attempt_sequence),
      verdict TEXT NOT NULL CHECK(verdict IN ('NONE','OWNED','DENIED')),
      decision_sequence INTEGER NOT NULL CHECK(decision_sequence>=0),
      outbox TEXT NOT NULL CHECK(outbox IN ('NONE','READY','BLOCKED','AWAITING_CONFIRMATION','CONFIRMED','CANCELLED')),
      dispatch_count INTEGER NOT NULL CHECK(dispatch_count>=0),
      checked_at INTEGER NOT NULL CHECK(checked_at>=0),
      PRIMARY KEY(intent_id,source_hmac)
    ) STRICT;
  `);
  const reserve = db.prepare(`INSERT INTO simulated_proof_lifecycle
    VALUES(?,?,1,0,'NONE',0,'NONE',0,0) ON CONFLICT(intent_id,source_hmac)
    DO UPDATE SET attempt_sequence=attempt_sequence+1 RETURNING attempt_sequence`);
  const read = db.prepare('SELECT * FROM simulated_proof_lifecycle WHERE intent_id=? AND source_hmac=?');
  const update = db.prepare(`UPDATE simulated_proof_lifecycle SET applied_sequence=?,verdict=?,
    decision_sequence=?,outbox=?,checked_at=? WHERE intent_id=? AND source_hmac=?`);
  const bound = db.prepare(`SELECT l.* FROM simulated_proof_lifecycle l
    JOIN simulated_proof_bindings b ON b.intent_id=l.intent_id AND b.source_hmac=l.source_hmac
    WHERE l.intent_id=?`);
  const dispatch = db.prepare(`UPDATE simulated_proof_lifecycle
    SET outbox='AWAITING_CONFIRMATION',dispatch_count=dispatch_count+1
    WHERE intent_id=? AND source_hmac=? AND verdict='OWNED' AND outbox='READY'
      AND applied_sequence=attempt_sequence AND checked_at<=? AND checked_at>?`);
  const view = row => Object.freeze({
    simulated:true, simulatedDecision:row?.verdict==='OWNED'?'SIMULATED_OWNED':
      row?.verdict==='DENIED'?'SIMULATED_DENIED':'NO_DECISION',
    decisionSequence:row?.decision_sequence||null, outbox:row?.outbox??'NONE',
    simulatedDispatchCount:row?.dispatch_count??0,
    grantsEntitlement:false,permitsAcknowledgement:false,permitsDownload:false,
  });
  return Object.freeze({
    reserve(intent,source) {return reserve.get(intent,source).attempt_sequence;},
    // A sequence is a server-start fence, not a provider event clock.
    // Drop old positives, even if the newer lookup has not returned.
    // A matching cancellation is terminal, conservatively even if late.
    settle(intent,source,sequence,state,{isBound,bind,stamp}) {
      if (!validClock(stamp)) throw new Error('invalid simulated clock');
      const row=read.get(intent,source);
      if (!row) throw new Error('missing lifecycle fence');
      if (row.verdict==='DENIED') return 'SIMULATED_TERMINAL_DENIAL';
      if (state!=='CANCELLED' && sequence!==row.attempt_sequence) return 'SIMULATED_STALE_LOOKUP';
      let verdict=row.verdict, outbox=row.outbox;
      let status;
      if (state==='CANCELLED') {
        verdict='DENIED';outbox='CANCELLED';status='CANCELLED';
      } else if (state==='SIMULATED_PURCHASED_UNACKNOWLEDGED') {
        // Once provider-confirmed, an inconsistent unacknowledged read
        // cannot reopen this outbox or replace its confirmed evidence.
        if (row.outbox==='CONFIRMED') return 'SIMULATED_ACK_CONTRADICTION';
        if (!isBound) bind();
        verdict='OWNED';outbox='READY';
        status=isBound?'SIMULATED_BINDING_ALREADY_RECORDED':'SIMULATED_BINDING_RECORDED';
      } else if (state==='SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED') {
        if (!isBound || row.verdict!=='OWNED') return 'REJECTED_UNBOUND_ACKNOWLEDGED';
        outbox='CONFIRMED';status='SIMULATED_RECONCILIATION_ONLY';
      } else {
        if (verdict==='OWNED' && outbox!=='CONFIRMED') outbox='BLOCKED';
        status=state==='PENDING'?'PENDING':
          state==='REJECTED_PROVIDER_INTENT'?state:'PROVIDER_REJECTED_OR_INDETERMINATE';
      }
      const next=row.decision_sequence+(verdict===row.verdict?0:1);
      update.run(Math.max(row.applied_sequence,sequence),verdict,next,outbox,stamp,intent,source);
      return status;
    },
    // Operator harness read: only an existing association. A denial for an
    // unbound token is a tombstone, not an entitlement linked to this intent.
    inspect(intent) {return view(bound.get(intent));},
    // Purely a durable simulation of recording a dispatch attempt. No
    // provider invocation. A lost response never establishes confirmation.
    recordAttempt(intent,stamp) {
      if (!validClock(stamp)) return false;
      const row=bound.get(intent);
      if (!row) return false;
      return dispatch.run(intent,row.source_hmac,stamp,stamp-readyWindowMillis).changes===1;
    },
  });
}
