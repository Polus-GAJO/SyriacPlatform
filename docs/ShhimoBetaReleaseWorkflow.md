# Shhimo Beta Release Workflow

## 1. Purpose

This document defines the controlled workflow for building, versioning, signing, verifying, and archiving Shhimo beta APK releases.

The beta release workflow is independent of the daily development and content preview workflow.

## 2. Available Scripts

### Daily development preview

`shhimo-preview.ps1`

Responsibilities:

- Build the Shhimo package from the latest Author Database export.

- Include the required media assets.

- Prepare the Android debug assets.

- Install the application on the connected development device.

- Preserve the current application version.

Usage:

```powershell

.\shhimo-preview.ps1

```

Package preparation without device installation:

```powershell

.\shhimo-preview.ps1 -BuildOnly

```

### Controlled beta release

`shhimo-export.ps1`

Responsibilities:

- Identify the current beta version.

- Calculate the next beta version and version code.

- Request explicit user confirmation.

- Verify the previous release signing certificate.

- Build a fresh Shhimo content package.

- Update the application version.

- Build the debug APK without installing it.

- Verify Gradle APK output metadata.

- Verify the new APK signing certificate.

- Archive the APK and release information.

- Restore the previous version if the export fails.

Usage:

```powershell

.\shhimo-export.ps1

```

The script does not automatically commit or push changes to Git.

## 3. Versioning Policy

Application ID:

`org.syriacplatform.shhimo`

Current distributed beta baseline:

- Version name: `0.1.0-beta.2`

- Version code: `3`

Next planned beta release:

- Version name: `0.1.0-beta.3`

- Version code: `4`

Each successful beta export increments the beta suffix and version code by one.

Daily development previews do not increment the version.

Cancelled or failed exports must not consume a version number.

## 4. Release Archive

Default archive location:

`D:\ShhimoReleases`

Each new beta release has its own directory:

```text

ShhimoReleases/

    0.1.0-beta.3/

        Shhimo-0.1.0-beta.3.apk

        release-info.txt

        SHA256.txt

        package-manifest.json

```

Existing release directories must not be overwritten.

The previously distributed beta.2 APK remains available in the original flat archive structure.

## 5. Signing Policy

Current beta releases use the existing Android Debug signing key.

The signing certificate must remain consistent across beta releases to preserve Android update compatibility.

Trusted certificate SHA-256 fingerprint:

```text

2b983f9ae746954c8d2aa3fda2556f3466025206f990eeee7403f8aaee4ffdba

```

The export script verifies the previous and new APK signatures using Android apksigner.

A certificate mismatch must reject the release.

The private signing key and its backups must remain outside the Git repository.

A local backup of the current signing key has been created and verified using SHA-256 file hashes.

An additional encrypted external backup is recommended.

The debug signing key is intended only for the current beta distribution workflow. Production signing will require a separate policy.

## 6. Failure Handling

If an export fails after the version configuration has been modified:

- Restore the original Gradle configuration.

- Remove the incomplete temporary release directory.

- Preserve previously archived releases.

- Do not commit or push changes automatically.

The refreshed development assets and intermediate build outputs are not rolled back.

## 7. Distribution Procedure

1. Complete the latest Author Database export.

2. Run the daily preview when content verification is required.

3. Test the application on the development device.

4. Run the controlled beta export script.

5. Review the proposed version and confirm the export.

6. Verify the generated release archive.

7. Test the archived APK, including installation as an update over the previous beta.

8. Review and commit the intended version changes.

9. Distribute the archived APK to beta testers.

## 8. Validation Status

Validated:

- PowerShell script syntax.

- Current version detection.

- Next version calculation.

- Export cancellation.

- Version preservation after cancellation.

- Compatibility with Gradle output metadata.

- APK signing certificate extraction.

- Trusted certificate comparison.

- Local signing key certificate identity.

- Signing key backup integrity.

Pending:

- First complete controlled beta export.

- End-to-end archive validation.

- Failure recovery during a complete export.

- Installation of the exported APK as an update over beta.2.

The first complete controlled export is planned for beta.3 when a new distributable content or application update is ready.
 
## 9. Local development signing — 2026-12-09

Shhimo debug signing optionally uses Gradle property shhimoBetaKeystore
(171985f). Without it the normal local debug key is used. On Surface Pro 11,
set the following in user-level ~/.gradle/gradle.properties (not project Git):

    shhimoBetaKeystore=D:/SyriacPlatformSigning/shhimo-beta.keystore

Use the actual local key path on other machines. Sync Android Studio and verify
:shhimoApp:signingReport and APK apksigner SHA-256 against section 5 before
installing with adb install -r. Never approve uninstall to resolve signing
mismatch if user data must be retained. The property itself does not enforce
the trusted fingerprint. Official exports remain on the primary computer.
Same-version update verified with user data retained; controlled beta.3
export/archive/update and production signing remain pending.
