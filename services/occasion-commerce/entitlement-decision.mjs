// Server-side counterpart of the existing Kotlin Occasion entitlement v1.
// No HTTP handler, provider lookup, production configuration or download authority.
import { createPrivateKey, sign } from 'node:crypto';

const DOMAIN = 'SyriacPlatform/Occasions/EntitlementDecision/v1';
const MAX_LONG = 9223372036854775807n;
const scopes = ['channel', 'store', 'storeAppId', 'productId', 'kind', 'packageId',
  'occasionId', 'entitlementId', 'installationKeyFingerprint'];
const channels = ['SANDBOX', 'PRODUCTION'];
const stores = ['GOOGLE_PLAY', 'APPLE_APP_STORE'];
const verdicts = ['CONFIRMED_OWNED', 'CONFIRMED_DENIED'];
const exact = (value, keys) => value !== null && typeof value === 'object' && !Array.isArray(value) &&
  Object.keys(value).length === keys.length && keys.every(key => Object.hasOwn(value, key));
const identifier = value => typeof value === 'string' && /^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/.test(value) && !value.includes('..');
const nonceValid = value => typeof value === 'string' && /^[a-f0-9]{64}$/.test(value);

function positiveLong(value) {
  if (typeof value === 'number' && !Number.isSafeInteger(value)) throw Error('Invalid decision integer');
  if (!['number', 'bigint', 'string'].includes(typeof value)) throw Error('Invalid decision integer');
  const raw = String(value);
  if (!/^[1-9][0-9]{0,18}$/.test(raw) || BigInt(raw) > MAX_LONG) throw Error('Invalid decision integer');
  return raw;
}

function canonicalScope(value, channel) {
  if (!exact(value, scopes) || value.channel !== channel || !channels.includes(channel) ||
      !stores.includes(value.store) || value.kind !== 'NON_CONSUMABLE' ||
      ![value.storeAppId, value.productId, value.packageId, value.entitlementId].every(identifier) ||
      typeof value.installationKeyFingerprint !== 'string' || !/^sha256:[a-f0-9]{64}$/.test(value.installationKeyFingerprint)) {
    throw Error('Invalid entitlement scope');
  }
  return Object.freeze({ ...value, occasionId: positiveLong(value.occasionId) });
}

function sameScope(left, right) {
  return scopes.every(key => left[key] === right[key]);
}

/** Internal signing boundary. The caller must already have authenticated the installation,
 * resolved the store/binding from trusted server catalog history and consumed a fresh challenge.
 * readCommittedDecision must read the current aggregate from the authoritative durable ledger,
 * not from a request, raw store state, client cache, or test table reused for production.
 * Null = no authoritative decision; do not sign a denial or a positive on uncertainty.
 * Pin a separate authority key and ledger for each environment. No HTTP or grant is exposed here.
 */
export function createOccasionDecisionIssuer({ channel, keyId, privateKey, readCommittedDecision }) {
  if (!channels.includes(channel) || typeof keyId !== 'string' || !/^[A-Za-z0-9_-]{1,64}$/.test(keyId) ||
      typeof readCommittedDecision !== 'function') throw Error('Invalid entitlement issuer configuration');
  const key = privateKey?.type === 'private' ? privateKey : createPrivateKey(privateKey);
  if (key.type !== 'private' || key.asymmetricKeyType !== 'ec' || key.asymmetricKeyDetails?.namedCurve !== 'prime256v1') {
    throw Error('Expected dedicated P-256 entitlement authority');
  }
  return async function issue(request) {
    if (!exact(request, ['scope', 'requestNonce'])) throw Error('Invalid entitlement decision request');
    const { scope, requestNonce } = request;
    const expected = canonicalScope(scope, channel);
    if (!nonceValid(requestNonce)) throw Error('Invalid entitlement nonce');
    // A request can never choose a sequence or a verdict. Never default to OWNED or DENIED.
    const decision = await readCommittedDecision(expected);
    if (decision === null) return null;
    if (!exact(decision, ['scope', 'decisionSequence', 'check']) || !verdicts.includes(decision.check)) {
      throw Error('Invalid committed entitlement decision');
    }
    const actual = canonicalScope(decision.scope, channel);
    if (!sameScope(expected, actual)) throw Error('Committed entitlement scope mismatch');
    const sequence = positiveLong(decision.decisionSequence);
    const payload = Buffer.from(['1', ...scopes.map(field => expected[field]), sequence, decision.check, requestNonce].join('\n'), 'ascii');
    if (payload.length > 2048) throw Error('Entitlement payload limit');
    const input = Buffer.concat([Buffer.from(`${DOMAIN}\n${channel}\n${keyId}\n`, 'ascii'), payload]);
    const signature = sign('sha256', input, { key, dsaEncoding: 'der' });
    if (signature.length < 8 || signature.length > 80) throw Error('Entitlement signature limit');
    return { keyId, payload: payload.toString('hex'), signature: signature.toString('hex') };
  };
}
