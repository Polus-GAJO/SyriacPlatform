import test from "node:test";
import assert from "node:assert/strict";
import { createHash, createHmac } from "node:crypto";
import { readFileSync } from "node:fs";
import worker, { handleGrantRequest, signExactGet } from "./worker.mjs";

// Synthetic inputs only. No Cloudflare connection, real token, or real credential.
const anchor = JSON.parse(readFileSync(new URL("../../tools/R2SandboxOccasion370.json", import.meta.url), "utf8"));
const target = {
    channel: "SANDBOX",
    catalogSequence: 2,
    revision: {
        packageId: anchor.packageId,
        occasionId: anchor.occasionId,
        contentVersion: anchor.contentVersion,
    },
    entitlementId: "sandbox-preview-370",
    releaseNumber: 1,
    archiveSha256: anchor.archiveSha256,
};
const fakeToken = "a".repeat(64);
const env = {
    SANDBOX_ENABLED: "true",
    SANDBOX_TOKEN_SHA256: createHash("sha256").update(fakeToken).digest("hex"),
    R2_ACCOUNT_ID: "1".repeat(32),
    R2_ACCESS_KEY_ID: "2".repeat(32),
    R2_SECRET_ACCESS_KEY: "3".repeat(64),
};
const route = "https://sandbox.example/v1/download-grants";
const fixed = new Date("2026-12-20T11:12:13.987Z");
const body = () => ({ schemaVersion: 1, target: structuredClone(target) });

function request({ url = route, method = "POST", authorization = "Bearer " + fakeToken,
    data = JSON.stringify(body()), headers = {} } = {}) {
    const opts = { method, headers: { "content-type": "application/json", ...headers } };
    if (authorization !== null) opts.headers.authorization = authorization;
    if (!["GET", "HEAD"].includes(method)) opts.body = data;
    if (data instanceof ReadableStream) opts.duplex = "half";
    return new Request(url, opts);
}

async function refusal(req, status, code, config = env, clock = () => fixed) {
    const res = await handleGrantRequest(req, config, clock);
    assert.equal(res.status, status);
    assert.match(res.headers.get("cache-control"), /no-store/);
    assert.equal(res.headers.has("access-control-allow-origin"), false);
    assert.deepEqual(await res.json(), { schemaVersion: 1, error: code });
}

test("public AWS SigV4 query-signing vector", async () => {
    const url = await signExactGet({
        host: "examplebucket.s3.amazonaws.com", path: "/test.txt", region: "us-east-1",
        accessKeyId: "AKIAIOSFODNN7EXAMPLE",
        secretAccessKey: "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
        date: new Date("2013-05-24T00:00:00Z"), seconds: 86400,
    });
    assert.equal(new URL(url).searchParams.get("X-Amz-Signature"),
        "aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404");
});

test("exact approved target and 300-second scoped HTTPS GET (independent Node HMAC)", async () => {
    const res = await handleGrantRequest(request(), env, () => fixed);
    assert.equal(res.status, 200);
    assert.match(res.headers.get("cache-control"), /no-store/);
    assert.equal(res.headers.has("access-control-allow-origin"), false);
    const grant = await res.json();
    assert.deepEqual(grant.target, target);
    assert.equal(grant.schemaVersion, 1);
    assert.equal(grant.expiresAt, "2026-12-20T11:17:13.000Z");
    assert.equal(grant.expiresInSeconds, 300);
    assert.deepEqual(Object.keys(grant).sort(), ["expiresAt", "expiresInSeconds", "schemaVersion", "target", "url"]);
    const url = new URL(grant.url);
    assert.equal(url.protocol, "https:");
    assert.equal(url.host, env.R2_ACCOUNT_ID + ".r2.cloudflarestorage.com");
    assert.equal(url.pathname, "/syriacplatform-sandbox/" + anchor.objectKey);
    assert.equal(url.username + url.password + url.hash, "");
    const params = url.searchParams;
    assert.equal(params.size, 6);
    assert.equal(params.get("X-Amz-Date"), "20261220T111213Z");
    assert.equal(params.get("X-Amz-Expires"), "300");
    assert.equal(params.get("X-Amz-Credential"), env.R2_ACCESS_KEY_ID + "/20261220/auto/s3/aws4_request");
    assert.equal(params.get("X-Amz-SignedHeaders"), "host");
    assert.equal(params.get("X-Amz-Algorithm"), "AWS4-HMAC-SHA256");
    const canonicalQuery = url.search.slice(1).split("&X-Amz-Signature=")[0];
    const canonical = ["GET", url.pathname, canonicalQuery, "host:" + url.host, "", "host", "UNSIGNED-PAYLOAD"].join("\n");
    const hash = createHash("sha256").update(canonical).digest("hex");
    const key = ["20261220", "auto", "s3", "aws4_request"].reduce(
        (k, v) => createHmac("sha256", k).update(v).digest(), Buffer.from("AWS4" + env.R2_SECRET_ACCESS_KEY));
    const signature = createHmac("sha256", key).update(
        ["AWS4-HMAC-SHA256", "20261220T111213Z", "20261220/auto/s3/aws4_request", hash].join("\n")).digest("hex");
    assert.equal(params.get("X-Amz-Signature"), signature);
    assert.ok(!JSON.stringify(grant).includes(env.R2_SECRET_ACCESS_KEY));
    assert.ok(!JSON.stringify(grant).includes(fakeToken));
    assert.ok(!JSON.stringify(grant).includes(env.SANDBOX_TOKEN_SHA256));
});

test("missing, wrong, malformed and query-string credentials refused", async () => {
    for (const authorization of [null, "", "Bearer " + "b".repeat(64), fakeToken, "Bearer abc",
        "Bearer " + fakeToken + ", Bearer " + fakeToken]) {
        await refusal(request({ authorization }), 401, "UNAUTHORIZED");
    }
    await refusal(request({ url: route + "?token=" + fakeToken }), 404, "NOT_FOUND");
});

test("disabled or incomplete secret configuration fails closed", async () => {
    for (const changes of [
        { SANDBOX_ENABLED: undefined }, { SANDBOX_ENABLED: "false" }, { SANDBOX_TOKEN_SHA256: "" },
        { R2_ACCOUNT_ID: "another.example" }, { R2_ACCESS_KEY_ID: undefined }, { R2_SECRET_ACCESS_KEY: "x" },
    ]) await refusal(request(), 503, "SANDBOX_UNAVAILABLE", { ...env, ...changes });
    await refusal(request(), 503, "SANDBOX_UNAVAILABLE", undefined, () => new Date(NaN));
});

test("refuse production, stale/future sequence, altered identities and unsupported rights", async () => {
    const mutations = [
        t => t.channel = "PRODUCTION", t => t.catalogSequence = 1, t => t.catalogSequence = 3,
        t => t.revision.occasionId = 379, t => t.revision.packageId += ".other",
        t => t.revision.contentVersion = "sha256:" + "0".repeat(64),
        t => t.entitlementId = "other", t => t.releaseNumber = 2,
        t => t.archiveSha256 = "sha256:" + "0".repeat(64),
        t => t.catalogSequence = "2", t => delete t.releaseNumber,
        t => t.accessType = "PAID", t => t.availability = "WITHDRAWN",
        t => t.owned = true, t => t.bucket = "production", t => t.objectKey = "../other.zip",
        t => t.url = "https://other.example/", t => t.expiresInSeconds = 3600,
        t => t.revision.extra = true,
    ];
    for (const mutate of mutations) {
        const b = body();
        mutate(b.target);
        await refusal(request({ data: JSON.stringify(b) }), 403, "TARGET_NOT_ALLOWED");
    }
    for (const b of [null, [], {}, { ...body(), schemaVersion: 2 }, { ...body(), extra: true }])
        await refusal(request({ data: JSON.stringify(b) }), 403, "TARGET_NOT_ALLOWED");
});

test("reject malformed, duplicate decoded keys, invalid UTF-8 and oversized streams", async () => {
    const valid = JSON.stringify(body());
    for (const data of ["", "{", valid.replace('"schemaVersion":1', '"schemaVersion":0,"schemaVersion":1'),
        valid.replace('"occasionId":370', '"occasionId":379,"occasion\\u0049d":370'),
        new Uint8Array([0xc3, 0x28]), "\ufeff" + valid]) {
        await refusal(request({ data }), 400, "INVALID_REQUEST");
    }
    await refusal(request({ data: valid, headers: { "content-length": "2049" } }), 413, "REQUEST_TOO_LARGE");
    let cancelled = false;
    const stream = new ReadableStream({
        start(controller) {
            controller.enqueue(new Uint8Array(1024));
            controller.enqueue(new Uint8Array(1025));
        },
        cancel() { cancelled = true; },
    });
    await refusal(request({ data: stream }), 413, "REQUEST_TOO_LARGE");
    assert.equal(cancelled, true);
});

test("only HTTPS POST exact route and UTF-8 JSON", async () => {
    for (const url of ["http://sandbox.example/v1/download-grants", route + "/", route + "?x=1",
        "https://sandbox.example/", "https://sandbox.example/v1/catalog"]) {
        await refusal(request({ url }), 404, "NOT_FOUND");
    }
    for (const method of ["GET", "PUT", "OPTIONS", "DELETE"]) {
        await refusal(request({ method }), 405, "METHOD_NOT_ALLOWED");
    }
    for (const headers of [{ "content-type": "text/plain" }, { "content-type": "application/json; charset=latin1" },
        { "content-encoding": "gzip" }])
        await refusal(request({ headers }), 415, "UNSUPPORTED_MEDIA_TYPE");
    // Key order and insignificant whitespace need not match; duplicate names do.
    const res = await handleGrantRequest(request({ data: JSON.stringify({ target, schemaVersion: 1 }, null, 2),
        headers: { "content-type": "application/json; charset=utf-8" } }), env, () => fixed);
    assert.equal(res.status, 200);
});

test("Worker entry point refuses disabled sandbox, no live network", async () => {
    const res = await worker.fetch(request(), {});
    assert.equal(res.status, 503);
});
