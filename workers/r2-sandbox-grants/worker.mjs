// MO.6.3E.2: isolated, author-only grant issuer. No production or paid access.
const approvedTarget = Object.freeze({
  "channel": "SANDBOX",
  "catalogSequence": 2,
  "revision": Object.freeze({
    "packageId": "org.syriacplatform.preview.occasion370",
    "occasionId": 370,
    "contentVersion": "sha256:f1e56b2c4e44db35e9f2f17d45cd0e99e7ddf14363680ef44fd9b1f5e1a0f4e5"
  }),
  "entitlementId": "sandbox-preview-370",
  "releaseNumber": 1,
  "archiveSha256": "sha256:3f09fe512cdc901640dcca666cd93df301630bf4409daadd20cea8e7145fd9d3"
});
const approvedEntry = Object.freeze({
    target: approvedTarget,
    availability: "AVAILABLE",
    accessType: "FREE",
    objectKey: "occasion-370-3f09fe512cdc901640dcca666cd93df301630bf4409daadd20cea8e7145fd9d3.zip",
});
const bucket = "syriacplatform-sandbox";
const ttl = 300;
const maxBodyBytes = 2048;
const utf8 = new TextEncoder();
const hex = bytes => Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, "0")).join("");
const sha256 = async bytes => hex(await crypto.subtle.digest("SHA-256", bytes));
const isHex = (v, n) => typeof v === "string" && v.length === n && /^[0-9a-f]+$/.test(v);

function reply(status, body, extra = {}) {
    return new Response(JSON.stringify(body), {
        status,
        headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "no-store, private",
            "Pragma": "no-cache",
            "X-Content-Type-Options": "nosniff",
            ...extra,
        },
    });
}

function reject(status, code, headers) {
    return reply(status, { schemaVersion: 1, error: code }, headers);
}

function matchesExactly(actual, expected) {
    if (expected === null || typeof expected !== "object") return actual === expected;
    return actual !== null && typeof actual === "object" && !Array.isArray(actual) &&
        Object.keys(actual).length === Object.keys(expected).length &&
        Object.keys(expected).every(key =>
            Object.hasOwn(actual, key) && matchesExactly(actual[key], expected[key]));
}

// All allowed field names in this small, fixed wire schema are globally unique.
// JSON.parse first establishes JSON syntax; this scanner also rejects duplicate
// decoded names (including escaped spellings) instead of accepting last-wins.
function parseUnambiguous(text) {
    const value = JSON.parse(text);
    const keys = new Set();
    for (const match of text.matchAll(/"(?:[^"\\]|\\[\s\S])*"/g)) {
        if (!text.slice(match.index + match[0].length).trimStart().startsWith(":")) continue;
        const key = JSON.parse(match[0]);
        if (keys.has(key)) throw new Error("Duplicate key");
        keys.add(key);
    }
    return value;
}

async function readRequest(request) {
    const length = request.headers.get("content-length");
    if (length !== null && (!/^\d{1,10}$/.test(length) || Number(length) > maxBodyBytes)) {
        return { tooLarge: true };
    }
    if (!request.body) throw new Error("Missing request body");
    const reader = request.body.getReader();
    const bytes = new Uint8Array(maxBodyBytes);
    let size = 0;
    try {
        while (true) {
            const { value, done } = await reader.read();
            if (done) break;
            if (size + value.byteLength > maxBodyBytes) {
                // Do not wait for a remote sender to finish an oversized body.
                void reader.cancel().catch(() => {});
                return { tooLarge: true };
            }
            bytes.set(value, size);
            size += value.byteLength;
        }
    } finally {
        reader.releaseLock();
    }
    return { value: parseUnambiguous(new TextDecoder("utf-8", { fatal: true, ignoreBOM: true })
        .decode(bytes.subarray(0, size))) };
}

// Same SigV4 framing as the previously live-tested PowerShell signer.
// Only fixed, URI-safe object paths are supported; no general URL signing.
// Exported solely to exercise the public AWS test vector locally.
export async function signExactGet({ host, path, region, accessKeyId, secretAccessKey, date, seconds }) {
    if (!/^[a-z0-9.-]+$/.test(host) || !/^\/[a-zA-Z0-9._/-]+$/.test(path) ||
        path.split("/").some(segment => segment === "." || segment === "..") ||
        !/^[a-z0-9-]+$/.test(region) || !/^[a-zA-Z0-9]+$/.test(accessKeyId) ||
        !Number.isInteger(seconds) || seconds < 1 || seconds > 604800) throw new Error("Signing input rejected");
    const stamp = date.toISOString().replace(/[-:]|\.\d{3}/g, "");
    const day = stamp.slice(0, 8);
    const scope = day + "/" + region + "/s3/aws4_request";
    const query = "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=" +
        encodeURIComponent(accessKeyId + "/" + scope) + "&X-Amz-Date=" + stamp +
        "&X-Amz-Expires=" + seconds + "&X-Amz-SignedHeaders=host";
    const canonical = ["GET", path, query, "host:" + host, "", "host", "UNSIGNED-PAYLOAD"].join("\n");
    const toSign = ["AWS4-HMAC-SHA256", stamp, scope, await sha256(utf8.encode(canonical))].join("\n");
    const hmac = async (key, message) => {
        const imported = await crypto.subtle.importKey("raw", key, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
        return new Uint8Array(await crypto.subtle.sign("HMAC", imported, utf8.encode(message)));
    };
    const buffers = [utf8.encode("AWS4" + secretAccessKey)];
    try {
        for (const part of [day, region, "s3", "aws4_request", toSign]) {
            buffers.push(await hmac(buffers[buffers.length - 1], part));
        }
        return "https://" + host + path + "?" + query + "&X-Amz-Signature=" + hex(buffers[buffers.length - 1]);
    } finally {
        for (const b of buffers) b.fill(0);
    }
}

function configured(env) {
    return env?.SANDBOX_ENABLED === "true" &&
        isHex(env.SANDBOX_TOKEN_SHA256, 64) &&
        isHex(env.R2_ACCOUNT_ID, 32) &&
        isHex(env.R2_ACCESS_KEY_ID, 32) &&
        isHex(env.R2_SECRET_ACCESS_KEY, 64);
}

async function authorized(request, env) {
    const auth = request.headers.get("authorization") || "";
    const token = auth.startsWith("Bearer ") ? auth.slice(7) : "";
    if (!isHex(token, 64)) return false;
    const digest = await sha256(utf8.encode(token));
    // Compare all fixed-length digest characters, without early mismatch exit.
    let difference = 0;
    for (let i = 0; i < 64; i++) difference |= digest.charCodeAt(i) ^ env.SANDBOX_TOKEN_SHA256.charCodeAt(i);
    return difference === 0;
}

// The clock is injectable for local deterministic tests; never a request input.
export async function handleGrantRequest(request, env, now = () => new Date()) {
    try {
        const url = new URL(request.url);
        if (url.protocol !== "https:" || url.pathname !== "/v1/download-grants" || url.search || url.hash) {
            return reject(404, "NOT_FOUND");
        }
        if (request.method !== "POST") return reject(405, "METHOD_NOT_ALLOWED", { Allow: "POST" });
        if (!configured(env)) return reject(503, "SANDBOX_UNAVAILABLE");
        if (!await authorized(request, env)) return reject(401, "UNAUTHORIZED");
        const type = request.headers.get("content-type") || "";
        const encoding = request.headers.get("content-encoding");
        if (!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(type) ||
            (encoding !== null && encoding.toLowerCase() !== "identity")) {
            return reject(415, "UNSUPPORTED_MEDIA_TYPE");
        }
        let body;
        try {
            body = await readRequest(request);
        } catch {
            return reject(400, "INVALID_REQUEST");
        }
        if (body.tooLarge) return reject(413, "REQUEST_TOO_LARGE");
        if (!matchesExactly(body.value, { schemaVersion: 1, target: approvedEntry.target }) ||
            approvedEntry.availability !== "AVAILABLE" || approvedEntry.accessType !== "FREE") {
            return reject(403, "TARGET_NOT_ALLOWED");
        }
        const date = new Date(Math.floor(now().getTime() / 1000) * 1000);
        const signedUrl = await signExactGet({
            host: env.R2_ACCOUNT_ID + ".r2.cloudflarestorage.com",
            path: "/" + bucket + "/" + approvedEntry.objectKey,
            region: "auto",
            accessKeyId: env.R2_ACCESS_KEY_ID,
            secretAccessKey: env.R2_SECRET_ACCESS_KEY,
            date,
            seconds: ttl,
        });
        return reply(200, {
            schemaVersion: 1,
            target: approvedEntry.target,
            url: signedUrl,
            expiresAt: new Date(date.getTime() + ttl * 1000).toISOString(),
            expiresInSeconds: ttl,
        });
    } catch {
        // Never propagate exceptions or log headers, requests, URLs or secrets.
        return reject(503, "SANDBOX_UNAVAILABLE");
    }
}

export default {
    fetch(request, env) { return handleGrantRequest(request, env); },
};
