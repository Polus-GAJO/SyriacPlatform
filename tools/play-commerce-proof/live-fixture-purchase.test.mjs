import test from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {readLiveFixturePurchase} from './live-fixture-purchase.mjs';

const OPERATOR = 'fake-operator-access-token';
const ACCESS = 'fake-scoped-access-token';
const PURCHASE = 'fake/purchase+token';
const body = (state = 'CANCELLED') => ({
  purchaseStateContext: {purchaseState: state},
  testPurchaseContext: {fopType: 'TEST'},
  acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING',
  productLineItem: [{productId: 'fixture_occasion_370', productOfferDetails: {
    purchaseOptionId: 'fixture-buy', quantity: 1,
    refundableQuantity: state === 'PURCHASED' ? 1 : 0,
    consumptionState: 'CONSUMPTION_STATE_YET_TO_BE_CONSUMED',
  }}],
  ...(state === 'PURCHASED' ? {purchaseCompletionTime: '2026-12-22T12:53:07Z'} : {}),
});
const response = (payload, status = 200) => new Response(JSON.stringify(payload), {status});
function fake(iam, play) {
  const calls = [];
  return {
    calls,
    deps: {
      getOperatorAccessToken: async () => OPERATOR,
      fetchImpl: async (url, options) => {
        calls.push({url, options});
        return calls.length === 1 ? iam() : play();
      },
    },
  };
}
function safe(result, expected) {
  assert.equal(result.classification, expected);
  assert.equal(result.grantsEntitlement, false);
  assert.equal(result.permitsAcknowledgement, false);
  for (const secret of [OPERATOR, ACCESS, PURCHASE])
    assert.equal(JSON.stringify(result).includes(secret), false);
}
test('cancelled authentic-response shape, exact endpoints, scope, GET only and no redirects', async () => {
  const {calls, deps} = fake(() => response({accessToken: ACCESS}), () => response(body()));
  const result = await readLiveFixturePurchase(PURCHASE, deps);
  safe(result, 'CANCELLED');
  assert.equal(result.authentication, 'SCOPED_TOKEN_OBTAINED');
  assert.equal(result.iamHttpStatus, 200);
  assert.equal(result.playHttpStatus, 200);
  assert.equal(calls.length, 2);
  assert.equal(calls[0].url, 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken');
  assert.deepEqual(JSON.parse(calls[0].options.body), {
    scope: ['https://www.googleapis.com/auth/androidpublisher'], lifetime: '600s',
  });
  assert.equal(calls[0].options.headers.Authorization, 'Bearer ' + OPERATOR);
  assert.equal(calls[0].options.method, 'POST');
  assert.equal(calls[1].url, 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform.commerce.fixture/purchases/productsv2/tokens/fake%2Fpurchase%2Btoken');
  assert.equal(calls[1].options.headers.Authorization, 'Bearer ' + ACCESS);
  assert.equal(calls[1].options.method, 'GET');
  assert.equal(calls[1].options.body, undefined);
  for (const call of calls) {
    assert.equal(call.options.redirect, 'error');
    assert.ok(call.options.signal instanceof AbortSignal);
  }
});
for (const [name, make, expected] of [
  ['pending', () => body('PENDING'), 'PENDING'],
  ['completed but unacknowledged observation', () => body('PURCHASED'), 'API_OBSERVED_PURCHASED_UNACKNOWLEDGED'],
  ['already acknowledged observation', () => ({...body('PURCHASED'), acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'}), 'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED'],
  ['refunded completed purchase', () => {const b = body('PURCHASED'); b.productLineItem[0].productOfferDetails.refundableQuantity = 0; return b;}, 'REJECTED_COMPLETION_EVIDENCE'],
  ['not test purchase', () => {const b = body('PURCHASED'); delete b.testPurchaseContext; return b;}, 'REJECTED_NOT_TEST_CARD'],
  ['wrong product', () => {const b = body('PURCHASED'); b.productLineItem[0].productId = 'other'; return b;}, 'REJECTED_FIXTURE_SCOPE'],
]) {
  test(name, async () => {
    const {deps} = fake(() => response({accessToken: ACCESS}), () => response(make()));
    safe(await readLiveFixturePurchase(PURCHASE, deps), expected);
  });
}
for (const status of [401, 403, 404, 429, 500]) {
  test('Play HTTP ' + status + ' remains indeterminate', async () => {
    const {deps} = fake(() => response({accessToken: ACCESS}), () => response({error: PURCHASE}, status));
    const result = await readLiveFixturePurchase(PURCHASE, deps);
    safe(result, 'INDETERMINATE_TRANSPORT');
    assert.equal(result.playHttpStatus, status);
  });
}
test('IAM refused does not contact Play', async () => {
  const {calls, deps} = fake(() => response({error: OPERATOR}, 403), () => {throw new Error('must not call');});
  const result = await readLiveFixturePurchase(PURCHASE, deps);
  safe(result, 'INDETERMINATE_TRANSPORT');
  assert.equal(result.authentication, 'FAILED');
  assert.equal(result.iamHttpStatus, 403);
  assert.equal(result.playHttpStatus, null);
  assert.equal(calls.length, 1);
});
test('IAM malformed token does not contact Play', async () => {
  const {calls, deps} = fake(() => response({accessToken: 'invalid\nvalue'}), () => {throw new Error('must not call');});
  safe(await readLiveFixturePurchase(PURCHASE, deps), 'INDETERMINATE_TRANSPORT');
  assert.equal(calls.length, 1);
});
test('oversized Play body is not accepted', async () => {
  const {deps} = fake(() => response({accessToken: ACCESS}), () => new Response('x'.repeat(65537)));
  safe(await readLiveFixturePurchase(PURCHASE, deps), 'INDETERMINATE_TRANSPORT');
});
test('network error redacted', async () => {
  const {deps} = fake(() => response({accessToken: ACCESS}), () => {throw new Error(ACCESS + PURCHASE);});
  safe(await readLiveFixturePurchase(PURCHASE, deps), 'INDETERMINATE_TRANSPORT');
});
test('bad purchase tokens do not authenticate or contact Google', async () => {
  const {calls, deps} = fake(() => response({accessToken: ACCESS}), () => response(body()));
  for (const token of ['', 'x\ny', '..', '.']) {
    const result = await readLiveFixturePurchase(token, deps);
    assert.equal(result.authentication, 'NOT_ATTEMPTED');
    assert.equal(result.grantsEntitlement, false);
  }
  assert.equal(calls.length, 0);
});
test('CLI rejects token arguments without echoing them', () => {
  const result = spawnSync(process.execPath, [fileURLToPath(new URL('./live-fixture-purchase.mjs', import.meta.url)), PURCHASE], {encoding:'utf8'});
  assert.equal(result.status, 2);
  assert.equal((result.stdout + result.stderr).includes(PURCHASE), false);
});
