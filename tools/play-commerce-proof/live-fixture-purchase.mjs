// MO.6.4D.1(b): operator-only, keyless, read-only live diagnostic.
// Never expose this as an endpoint or interpret its result as entitlement.
import {execFileSync} from 'node:child_process';
import {pathToFileURL} from 'node:url';
import {FIXTURE_PACKAGE, verifyFixturePurchase} from './verify-fixture-purchase.mjs';

const PROJECT = 'syriacplatform-commerce-test';
const SERVICE_ACCOUNT = 'syriac-commerce-verifier@' + PROJECT + '.iam.gserviceaccount.com';
const IAM_URL = 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' +
  SERVICE_ACCOUNT + ':generateAccessToken';
const PLAY_URL = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' +
  FIXTURE_PACKAGE + '/purchases/productsv2/tokens/';
const SCOPE = 'https://www.googleapis.com/auth/androidpublisher';
const MAX_BODY = 65536;
const validSecret = value => typeof value === 'string' && /^[\x21-\x7e]{1,4096}$/.test(value);

async function boundedBody(response) {
  if (!response.body) return '';
  const reader = response.body.getReader();
  let size = 0;
  const chunks = [];
  try {
    while (true) {
      const {done, value} = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > MAX_BODY) throw new Error('body limit');
      chunks.push(Buffer.from(value));
    }
    return new TextDecoder('utf-8', {fatal: true}).decode(Buffer.concat(chunks));
  } finally {
    // Also cancel if the body exceeded the limit or could not be decoded.
    try { await reader.cancel(); } catch { /* diagnostic only */ }
    reader.releaseLock();
  }
}
async function discard(response) {
  try { await response.body?.cancel(); } catch { /* no provider error output */ }
}
const headers = token => ({Authorization: 'Bearer ' + token, Accept: 'application/json'});
const statusOnly = value => Number.isInteger(value) && value >= 100 && value <= 599 ? value : null;

// The injected dependencies are exclusively for trusted local tests.
// The operator CLI uses the platform's actual TLS fetch and gcloud identity.
export async function readLiveFixturePurchase(purchaseToken, {
  fetchImpl = globalThis.fetch,
  getOperatorAccessToken = () => execFileSync('gcloud', [
    'auth', 'print-access-token', '--project', PROJECT,
  ], {encoding: 'utf8', timeout: 30000, maxBuffer: 65536,
      stdio: ['ignore', 'pipe', 'pipe']}).trim(),
} = {}) {
  let authentication = 'NOT_ATTEMPTED';
  let iamHttpStatus = null;
  let playHttpStatus = null;
  const proof = await verifyFixturePurchase(purchaseToken, async ({packageName, token}) => {
    if (packageName !== FIXTURE_PACKAGE || !validSecret(token) || token === '.' || token === '..') {
      return {status: 400};
    }
    authentication = 'FAILED';
    const operatorToken = await getOperatorAccessToken();
    if (!validSecret(operatorToken)) return {status: 401};
    const iam = await fetchImpl(IAM_URL, {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(20000),
      headers: {...headers(operatorToken), 'Content-Type': 'application/json'},
      body: JSON.stringify({scope: [SCOPE], lifetime: '600s'}),
    });
    iamHttpStatus = statusOnly(iam.status);
    if (iamHttpStatus !== 200) {
      await discard(iam);
      return {status: iamHttpStatus};
    }
    const auth = JSON.parse(await boundedBody(iam));
    if (!validSecret(auth?.accessToken)) return {status: 401};
    authentication = 'SCOPED_TOKEN_OBTAINED';
    const response = await fetchImpl(PLAY_URL + encodeURIComponent(token), {
      method: 'GET', redirect: 'error', signal: AbortSignal.timeout(20000),
      headers: headers(auth.accessToken),
    });
    playHttpStatus = statusOnly(response.status);
    if (playHttpStatus !== 200) {
      await discard(response);
      return {status: playHttpStatus};
    }
    return {status: 200, body: await boundedBody(response)};
  });
  // Reuse the exact simulated classifier but label positive evidence as an
  // API observation, not ownership. No authorization or mutation is possible.
  const classification = proof.status.startsWith('SIMULATED_PURCHASED_')
    ? proof.status.replace('SIMULATED_', 'API_OBSERVED_') : proof.status;
  return Object.freeze({
    authentication, iamHttpStatus, playHttpStatus, classification,
    grantsEntitlement: false, permitsAcknowledgement: false,
  });
}

// Read a single token on stdin, supplied by a hidden shell prompt.
// No token argument, environment variable or TTY echo is used. The operator
// must use the hidden prompt pipe, not a file or a command containing the token.
async function main() {
  if (process.argv.length !== 2 || process.stdin.isTTY) {
    console.error('Use the documented hidden input pipe; no token arguments.');
    process.exitCode = 2;
    return;
  }
  try {
    const chunks = [];
    let length = 0;
    for await (const chunk of process.stdin) {
      length += chunk.length;
      if (length > 4096) throw new Error('token limit');
      chunks.push(chunk);
    }
    const token = new TextDecoder('utf-8', {fatal: true}).decode(Buffer.concat(chunks));
    const result = await readLiveFixturePurchase(token);
    console.log(JSON.stringify(result, null, 2));
    if (result.playHttpStatus !== 200 || ![
      'CANCELLED', 'PENDING', 'API_OBSERVED_PURCHASED_UNACKNOWLEDGED',
      'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED',
    ].includes(result.classification)) process.exitCode = 2;
  } catch {
    console.error('READ ONLY DIAGNOSTIC FAILED / NO ENTITLEMENT');
    process.exitCode = 2;
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) await main();
