// MO.6.4D.1(a): isolated simulated proof contract. No live adapter,
// endpoint, credential, ledger, acknowledgement, consumption or grant.
export const FIXTURE_PACKAGE = 'org.syriacplatform.commerce.fixture';
export const FIXTURE_PRODUCT = 'fixture_occasion_370';
export const FIXTURE_OPTION = 'fixture-buy';

const record = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const has = (object, key) => Object.hasOwn(object, key);
const outcome = status => Object.freeze({
  status,
  simulated: true,
  grantsEntitlement: false,
  permitsAcknowledgement: false,
});

// Google's generated timestamps use UTC and 0/3/6/9 fractional digits.
function validCompletionTime(value) {
  if (typeof value !== 'string' ||
      !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3}(?:\d{3}(?:\d{3})?)?)?Z$/.test(value)) {
    return false;
  }
  const millis = Date.parse(value);
  return Number.isFinite(millis) &&
    new Date(millis).toISOString().slice(0, 19) === value.slice(0, 19);
}

function evaluate(body) {
  if (!record(body)) return outcome('INDETERMINATE_RESPONSE');
  // The binding to the package comes from the trusted lookup invocation,
  // never from a caller assertion or a package field in the response.
  if (!record(body.testPurchaseContext) || body.testPurchaseContext.fopType !== 'TEST') {
    return outcome('REJECTED_NOT_TEST_CARD');
  }
  const lines = body.productLineItem;
  if (!Array.isArray(lines) || lines.length !== 1 || !record(lines[0])) {
    return outcome('REJECTED_LINE_ITEMS');
  }
  const line = lines[0];
  const offer = line.productOfferDetails;
  if (line.productId !== FIXTURE_PRODUCT || !record(offer) ||
      offer.purchaseOptionId !== FIXTURE_OPTION || offer.quantity !== 1 ||
      has(offer, 'offerId') || has(offer, 'rentOfferDetails') || has(offer, 'preorderOfferDetails')) {
    return outcome('REJECTED_FIXTURE_SCOPE');
  }
  const state = record(body.purchaseStateContext) ? body.purchaseStateContext.purchaseState : undefined;
  if (state === 'PENDING') return outcome('PENDING');
  if (state === 'CANCELLED') return outcome('CANCELLED');
  if (state !== 'PURCHASED') return outcome('INDETERMINATE_PURCHASE_STATE');

  // A successful-looking purchase is not enough: require the entire
  // original quantity to remain unrefunded, unconsumed and completed.
  if (offer.refundableQuantity !== 1 ||
      offer.consumptionState !== 'CONSUMPTION_STATE_YET_TO_BE_CONSUMED' ||
      !validCompletionTime(body.purchaseCompletionTime)) {
    return outcome('REJECTED_COMPLETION_EVIDENCE');
  }

  switch (body.acknowledgementState) {
    case 'ACKNOWLEDGEMENT_STATE_PENDING':
      return outcome('SIMULATED_PURCHASED_UNACKNOWLEDGED');
    case 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':
      return outcome('SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED');
    default:
      return outcome('INDETERMINATE_ACKNOWLEDGEMENT');
  }
}

// The injected lookup belongs to the trusted server boundary and must not
// accept client-provided response bodies. For this milestone it is a
// local fake only: no real Google access and no authority is established.
// Lookup contract: async ({packageName, token}) => {status, body}, where
// body is raw JSON text from the simulated API, and status is HTTP status.
export async function verifyFixturePurchase(token, lookup) {
  if (typeof token !== 'string' || !/^[\x21-\x7e]{1,4096}$/.test(token) ||
      typeof lookup !== 'function') {
    return outcome('REJECTED_INPUT');
  }
  try {
    const response = await lookup(Object.freeze({packageName: FIXTURE_PACKAGE, token}));
    if (!record(response) || response.status !== 200) return outcome('INDETERMINATE_TRANSPORT');
    if (typeof response.body !== 'string' || response.body.length > 65536) {
      return outcome('INDETERMINATE_RESPONSE');
    }
    let body;
    try {
      body = JSON.parse(response.body);
    } catch {
      return outcome('INDETERMINATE_RESPONSE');
    }
    return evaluate(body);
  } catch {
    // Never propagate provider exceptions, URLs, purchase tokens or bodies.
    return outcome('INDETERMINATE_TRANSPORT');
  }
}
