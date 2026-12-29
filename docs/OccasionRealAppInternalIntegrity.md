# M'ad'dono — real-app internal Integrity checkpoint (MO.6.13t, 2026-12-29)

The prior v1/v2 internal track, upload certificate, private staged assets and
temporary IAM cleanup remain accepted as previously recorded. No repeat of the
standalone diagnostic is required. The actual app is `platform/androidApp`
(`org.syriacplatform`); its release-only candidate metadata now reserves
versionCode 3, versionName 1.0-internal. Debug metadata and the unconditional
release packaging hold are unchanged.

## Implemented in source

- `ProductionInternalIntegrityClient` in the actual app's release sources:
  explicitly initiated, prepares the existing native SDK before obtaining a
  server challenge, calculates a domain-separated SHA-256 request hash, sends
  the opaque Standard token via HTTPS and handles only bounded observations.
  No file transport, external private key, raw logging, new app/module or
  persistence.
- The native adapter in the guarded production compile source set uses project
  879756913301, version 3, and the previously observed **local** PQC signer on
  the enrolled phone as a local-only restriction. This is not the eventual
  production verdict certificate-set policy.
- The server handler factory exposes only two prospective POST paths:
  /internal-integrity/challenge and /internal-integrity/verify.
  Its configuration accepts a digest of a privately issued 256-bit tester
  capability, with at most 15 minutes authorization and a single challenge
  valid for at most two minutes. One attempt is consumed before provider
  access. Only sanitized status, stage and numeric HTTP status (when known)
  leave on provider failure. Positive observations contain only the observed
  signing digests and explicit false admission/commerce fields, and require
  matching request, freshness, reviewed package/version, genuine response,
  Play recognition, license and device integrity. The known Play certificate
  inventory is only an observation filter, not a production exact-set pin.
- The existing admission transport reuses the same bounded Google decoder and
  rejects test overrides. Production authorization is otherwise unchanged.

## Hold / next integration

No listener, actual endpoint, IAM grant, credentials, deployment, production
configuration pin, launcher invocation, real reader binding, or released app
was created by this checkpoint. The real release launcher still fails closed.
The source-only handler is single-process, not durable across restarts or
replicas; it must not be deployed as is to a multi-instance public service.
Before wiring the launcher, review a narrowly authenticated HTTPS ingress
with durable one-use checks, bounded request/time/traffic limits and scoped
server-owned Google access. Do not expose the existing private staged host,
and do not embed or persist the tester capability. The first real-app internal
candidate needs the exact version, runtime/manifest/exclusion and signing
reviews, a separately approved internal build path, and the accepted reader UI
composition. No publication, download, purchase, or real entitlement before
the relevant independent gates have been accepted.

Acceptance in this checkpoint is source-level only: synthetic Node tests cover
the request frame, one-use transport, stage classification, invalid inputs,
genuine verdict requirements and existing admission regression. Actual
Android compilation, network and Play response remain unverified.
