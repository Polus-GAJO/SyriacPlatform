import test from 'node:test';
import assert from 'node:assert/strict';
import {
  FIXTURE_PACKAGE, FIXTURE_PRODUCT, FIXTURE_OPTION, verifyFixturePurchase,
} from './verify-fixture-purchase.mjs';

const TOKEN = 'synthetic-token-not-a-real-purchase';
const good = () => ({
  productLineItem: [{
    productId: FIXTURE_PRODUCT,
    productOfferDetails: {
      purchaseOptionId: FIXTURE_OPTION,
      quantity: 1,
      refundableQuantity: 1,
      consumptionState: 'CONSUMPTION_STATE_YET_TO_BE_CONSUMED',
    },
  }],
  purchaseStateContext: {purchaseState: 'PURCHASED'},
  testPurchaseContext: {fopType: 'TEST'},
  purchaseCompletionTime: '2026-12-22T12:53:07.123456789Z',
  acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING',
});
const offer = b => b.productLineItem[0].productOfferDetails;
const respond = body => async () => ({status: 200, body: JSON.stringify(body)});
function expect(result, status) {
  assert.deepEqual(result, {
    status, simulated: true, grantsEntitlement: false, permitsAcknowledgement: false,
  });
  assert.equal(JSON.stringify(result).includes(TOKEN), false);
  assert.ok(Object.isFrozen(result));
}

test('fixed package, opaque token, read only unacknowledged proof', async () => {
  let calls = 0;
  const result = await verifyFixturePurchase(TOKEN, async request => {
    calls++;
    assert.deepEqual(request, {packageName: FIXTURE_PACKAGE, token: TOKEN});
    assert.ok(Object.isFrozen(request));
    return {status: 200, body: JSON.stringify(good())};
  });
  assert.equal(calls, 1);
  expect(result, 'SIMULATED_PURCHASED_UNACKNOWLEDGED');
});

const cases = [
  ['acknowledged evidence for reconciliation only', b => b.acknowledgementState = 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED', 'SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED'],
  ['pending payment', b => {b.purchaseStateContext.purchaseState = 'PENDING'; delete b.purchaseCompletionTime;}, 'PENDING'],
  ['cancelled payment', b => {b.purchaseStateContext.purchaseState = 'CANCELLED'; delete b.purchaseCompletionTime;}, 'CANCELLED'],
  ['production payment', b => delete b.testPurchaseContext, 'REJECTED_NOT_TEST_CARD'],
  ['null test context', b => b.testPurchaseContext = null, 'REJECTED_NOT_TEST_CARD'],
  ['unknown test instrument', b => b.testPurchaseContext.fopType = 'FOP_TYPE_UNSPECIFIED', 'REJECTED_NOT_TEST_CARD'],
  ['wrong product', b => b.productLineItem[0].productId = 'occasion_370', 'REJECTED_FIXTURE_SCOPE'],
  ['wrong option', b => offer(b).purchaseOptionId = 'other-buy', 'REJECTED_FIXTURE_SCOPE'],
  ['missing option', b => delete offer(b).purchaseOptionId, 'REJECTED_FIXTURE_SCOPE'],
  ['quantity two', b => offer(b).quantity = 2, 'REJECTED_FIXTURE_SCOPE'],
  ['quantity string', b => offer(b).quantity = '1', 'REJECTED_FIXTURE_SCOPE'],
  ['missing quantity', b => delete offer(b).quantity, 'REJECTED_FIXTURE_SCOPE'],
  ['discount offer', b => offer(b).offerId = 'discount', 'REJECTED_FIXTURE_SCOPE'],
  ['rental', b => offer(b).rentOfferDetails = {}, 'REJECTED_FIXTURE_SCOPE'],
  ['preorder', b => offer(b).preorderOfferDetails = {}, 'REJECTED_FIXTURE_SCOPE'],
  ['multiple line items', b => b.productLineItem.push(b.productLineItem[0]), 'REJECTED_LINE_ITEMS'],
  ['empty line items', b => b.productLineItem = [], 'REJECTED_LINE_ITEMS'],
  ['missing line items', b => delete b.productLineItem, 'REJECTED_LINE_ITEMS'],
  ['null line item', b => b.productLineItem = [null], 'REJECTED_LINE_ITEMS'],
  ['consumed', b => offer(b).consumptionState = 'CONSUMPTION_STATE_CONSUMED', 'REJECTED_COMPLETION_EVIDENCE'],
  ['unknown consumption', b => offer(b).consumptionState = 'CONSUMPTION_STATE_UNSPECIFIED', 'REJECTED_COMPLETION_EVIDENCE'],
  ['missing consumption', b => delete offer(b).consumptionState, 'REJECTED_COMPLETION_EVIDENCE'],
  ['fully refunded quantity', b => offer(b).refundableQuantity = 0, 'REJECTED_COMPLETION_EVIDENCE'],
  ['missing refundable quantity', b => delete offer(b).refundableQuantity, 'REJECTED_COMPLETION_EVIDENCE'],
  ['impossible refundable quantity', b => offer(b).refundableQuantity = 2, 'REJECTED_COMPLETION_EVIDENCE'],
  ['missing completion time', b => delete b.purchaseCompletionTime, 'REJECTED_COMPLETION_EVIDENCE'],
  ['invalid completion time', b => b.purchaseCompletionTime = 'yesterday', 'REJECTED_COMPLETION_EVIDENCE'],
  ['impossible calendar date', b => b.purchaseCompletionTime = '2026-02-30T12:53:07Z', 'REJECTED_COMPLETION_EVIDENCE'],
  ['unknown state', b => b.purchaseStateContext.purchaseState = 'PURCHASE_STATE_UNSPECIFIED', 'INDETERMINATE_PURCHASE_STATE'],
  ['missing state', b => delete b.purchaseStateContext, 'INDETERMINATE_PURCHASE_STATE'],
  ['unknown acknowledgement', b => b.acknowledgementState = 'ACKNOWLEDGEMENT_STATE_UNSPECIFIED', 'INDETERMINATE_ACKNOWLEDGEMENT'],
  ['missing acknowledgement', b => delete b.acknowledgementState, 'INDETERMINATE_ACKNOWLEDGEMENT'],
];
for (const [name, mutate, expected] of cases) {
  test(name, async () => {
    const body = good();
    mutate(body);
    expect(await verifyFixturePurchase(TOKEN, respond(body)), expected);
  });
}
for (const status of [201, 301, 400, 401, 403, 404, 429, 500, 503]) {
  test(`HTTP ${status} cannot establish purchase`, async () => {
    expect(await verifyFixturePurchase(TOKEN, async () => ({
      status, body: JSON.stringify(good()),
    })), 'INDETERMINATE_TRANSPORT');
  });
}

for (const [name, body] of [
  ['malformed JSON', '{broken'], ['null JSON', 'null'], ['array JSON', '[]'],
  ['object instead of JSON text', good()], ['oversized body', 'x'.repeat(65537)],
]) {
  test(name, async () => {
    expect(await verifyFixturePurchase(TOKEN, async () => ({status: 200, body})),
      'INDETERMINATE_RESPONSE');
  });
}
test('exception redacted', async () => {
  expect(await verifyFixturePurchase(TOKEN, async () => {throw new Error(TOKEN);}),
    'INDETERMINATE_TRANSPORT');
});
test('bad inputs never reach transport', async () => {
  let calls = 0;
  const lookup = async () => {calls++;};
  for (const token of ['', ' ', 'x\ny', null, {}, 'a'.repeat(4097)]) {
    expect(await verifyFixturePurchase(token, lookup), 'REJECTED_INPUT');
  }
  expect(await verifyFixturePurchase(TOKEN, null), 'REJECTED_INPUT');
  assert.equal(calls, 0);
});
test('client fields do not replace authoritative lookup scope or evidence', async () => {
  const body = good();
  body.packageName = 'attacker-supplied-package';
  body.grantsEntitlement = true;
  body.purchaseToken = TOKEN;
  delete body.testPurchaseContext;
  expect(await verifyFixturePurchase(TOKEN, respond(body)), 'REJECTED_NOT_TEST_CARD');
});
