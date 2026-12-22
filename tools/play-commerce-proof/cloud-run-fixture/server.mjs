// Private IAM-gated Cloud Run service; not an Android/public API.
// No mutable Google Play calls, durable rights or downloads. Optional isolated D1 observation only.
// Deployment MUST keep Cloud Run Invoker IAM checking enabled and private.
import {createServer} from 'node:http';
import {pathToFileURL} from 'node:url';
import {readLiveFixturePurchase} from '../live-fixture-purchase.mjs';
import {sendRuntimeObservation} from '../runtime-d1-fixture/send.mjs';
import {validEndpoint} from '../runtime-d1-fixture/wire.mjs';

export const RUNTIME_ACCOUNT =
  'syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com';
const METADATA =
  'http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
const IAM = 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' +
  'syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken';
const SCOPE = 'https://www.googleapis.com/auth/androidpublisher';
const MAX_BODY = 8192;
const allowedToken = token =>
  typeof token === 'string' && /^[\x21-\x7e]{1,4096}$/.test(token) &&
  token !== '.' && token !== '..';
const noRights = Object.freeze({
  grantsRealEntitlement: false,
  permitsAcknowledgement: false,
  permitsOccasionDownload: false,
});
function status(value) {
  return Number.isInteger(value) && value >= 100 && value <= 599 ? value : null;
}
async function metadataText(fetchImpl, suffix) {
  const response = await fetchImpl(METADATA + suffix, {
    method: 'GET', headers: {'Metadata-Flavor': 'Google'},
    redirect: 'error', signal: AbortSignal.timeout(5000),
  });
  if (response.status !== 200 || response.headers.get('Metadata-Flavor') !== 'Google') {
    try { await response.body?.cancel(); } catch {}
    throw new Error('metadata refused');
  }
  return boundedResponse(response);
}
async function boundedResponse(response) {
  if (!response.body) throw new Error('credential response missing');
  const reader = response.body.getReader();
  const chunks = [];
  let size = 0;
  try {
    while (true) {
      const {done, value} = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > MAX_BODY) throw new Error('metadata limit');
      chunks.push(Buffer.from(value));
    }
    return new TextDecoder('utf-8', {fatal: true}).decode(Buffer.concat(chunks));
  } finally {
    try { await reader.cancel(); } catch {}
    reader.releaseLock();
  }
}
export async function runtimeAccessToken(fetchImpl = globalThis.fetch) {
  // Fail closed if the deployed identity is not the dedicated runtime account.
  const email = await metadataText(fetchImpl, 'email');
  if (email.trim() !== RUNTIME_ACCOUNT) throw new Error('unexpected identity');
  const value = JSON.parse(await metadataText(fetchImpl, 'token'));
  if (!allowedToken(value?.access_token) || value.token_type !== 'Bearer' ||
      !Number.isFinite(value.expires_in) || value.expires_in <= 0) {
    throw new Error('invalid metadata credential');
  }
  return value.access_token;
}
async function checkScopedReadiness(fetchImpl) {
  const token = await runtimeAccessToken(fetchImpl);
  const response = await fetchImpl(IAM, {
    method:'POST', redirect:'error', signal:AbortSignal.timeout(20000),
    headers:{Authorization:'Bearer '+token, 'Content-Type':'application/json', Accept:'application/json'},
    body:JSON.stringify({scope:[SCOPE],lifetime:'600s'}),
  });
  if(response.status !== 200) {
    try { await response.body?.cancel(); } catch {}
    throw new Error('IAM refused');
  }
  const result=JSON.parse(await boundedResponse(response));
  if(!allowedToken(result?.accessToken)) throw new Error('invalid scoped credential');
}
const classifications = new Set([
  'PENDING', 'CANCELLED',
  'API_OBSERVED_PURCHASED_UNACKNOWLEDGED',
  'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED',
  'REJECTED_NOT_TEST_CARD','REJECTED_LINE_ITEMS','REJECTED_FIXTURE_SCOPE',
  'REJECTED_COMPLETION_EVIDENCE','INDETERMINATE_PURCHASE_STATE',
  'INDETERMINATE_ACKNOWLEDGEMENT','INDETERMINATE_RESPONSE',
  'INDETERMINATE_TRANSPORT','REJECTED_INPUT',
]);
function json(res, code, value) {
  if (res.destroyed || res.headersSent) return;
  res.writeHead(code, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff',
  });
  res.end(JSON.stringify({...value, ...noRights}));
}
async function readToken(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY) throw new Error('request too large');
    chunks.push(chunk);
  }
  const text = new TextDecoder('utf-8', {fatal: true}).decode(Buffer.concat(chunks));
  // Accept exactly one property and a JSON string (including escaped
  // characters); no duplicate keys or caller-provided scope/authority.
  if (!/^\s*\{\s*"purchaseToken"\s*:\s*"(?:[^"\\\x00-\x1f]|\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4}))*"\s*\}\s*$/.test(text))
    throw new Error('invalid request');
  const value = JSON.parse(text);
  if (!allowedToken(value.purchaseToken)) throw new Error('invalid token');
  return value.purchaseToken;
}
export function createFixtureServer({fetchImpl = globalThis.fetch, bridgeEndpoint = null} = {}) {
  const server = createServer({maxHeaderSize: 16384, requestTimeout: 15000,
    headersTimeout: 10000, keepAliveTimeout: 5000}, async (req,res) => {
    const reject = (code = 400) => json(res, code, {status:'REJECTED_REQUEST'});
    try {
      if (req.headers.origin || req.headers['content-encoding']) {
        req.resume(); return reject();
      }
      if (req.method === 'GET' && req.url === '/health') {
        req.resume(); return json(res, 200, {status:'PRIVATE_FIXTURE_READY'});
      }
      if (req.method === 'GET' && req.url === '/ready') {
        req.resume();
        await checkScopedReadiness(fetchImpl);
        return json(res,200,{status:'KEYLESS_SCOPED_RUNTIME_READY'});
      }
      const bridge = req.url === '/verify-and-record';
      if (req.method !== 'POST' || (req.url !== '/verify' && !bridge)) {
        req.resume(); return reject(404);
      }
      if (!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type'] ?? '') ||
          (req.headers['content-length'] !== undefined &&
          (!/^\d{1,5}$/.test(req.headers['content-length']) ||
          Number(req.headers['content-length']) > MAX_BODY))) {
        req.resume(); return reject();
      }
      if (bridge && !validEndpoint(bridgeEndpoint)) {
        req.resume(); return json(res,503,{status:'BRIDGE_NOT_CONFIGURED'});
      }
      let token;
      try { token = await readToken(req); } catch { return reject(); }
      const proof = await readLiveFixturePurchase(token, {
        fetchImpl, getOperatorAccessToken: () => runtimeAccessToken(fetchImpl),
      });
      if (bridge) {
        const recorded = await sendRuntimeObservation({
          endpoint:bridgeEndpoint,purchaseToken:token,receipt:proof,fetchImpl,
          metadataIdentity:async audience => metadataText(fetchImpl,'identity?audience='+encodeURIComponent(audience)),
        });
        return json(res,recorded.status==='RUNTIME_TEST_EVIDENCE_RECORDED'?200:409,{
          ...recorded,playHttpStatus:status(proof.playHttpStatus),
          classification:classifications.has(proof.classification)?proof.classification:'INDETERMINATE_RESPONSE',
        });
      }
      const classification = classifications.has(proof.classification) ?
        proof.classification : 'INDETERMINATE_RESPONSE';
      return json(res, 200, {
        status: 'READ_ONLY_FIXTURE_OBSERVATION',
        authentication: proof.authentication === 'SCOPED_TOKEN_OBTAINED'
          ? 'SCOPED_TOKEN_OBTAINED' : 'NOT_OBTAINED',
        iamHttpStatus: status(proof.iamHttpStatus),
        playHttpStatus: status(proof.playHttpStatus), classification,
      });
    } catch {
      // Never log or emit raw provider exceptions/URLs, body or token.
      return json(res, 503, {status:'INDETERMINATE'});
    }
  });
  server.maxRequestsPerSocket = 25;
  return server;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT ?? '8080');
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('invalid port');
  createFixtureServer({bridgeEndpoint:process.env.FIXTURE_BRIDGE_ENDPOINT??null}).listen(port, '0.0.0.0');
}
