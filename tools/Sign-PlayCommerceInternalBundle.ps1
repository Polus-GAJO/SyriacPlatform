#Requires -Version 5.1
# Isolated retained Play Commerce fixture only. No rebuild/install/upload.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)]
    [ValidatePattern('^[0-9a-fA-F]{64}$')]
    [string]$ExpectedUnsignedSha256,

    [Parameter(Mandatory=$true)]
    [ValidatePattern('^[0-9a-fA-F]{64}$')]
    [string]$ExpectedCertificateSha256
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ExpectedUnsignedSha256 = $ExpectedUnsignedSha256.ToLowerInvariant()
$ExpectedCertificateSha256 = $ExpectedCertificateSha256.ToLowerInvariant()

function Get-Sha256([string]$Path) {
    (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

$root = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot)).TrimEnd('\') + '\'
$fixture = Join-Path $root 'platform\playStoreFixture'
$dir = Join-Path $fixture 'app\build\outputs\bundle\release'
$found = @(@('app-release.aab', 'app-release-unsigned.aab') | ForEach-Object {
    Join-Path $dir $_
} | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf })
if ($found.Count -ne 1) { throw 'Expected exactly one retained unsigned fixture AAB.' }
$bundle = $found[0]
$destination = Join-Path $dir 'app-release-v4-signed.aab'
if (Test-Path -LiteralPath $destination) { throw 'Signed output already exists. No overwrite.' }

if ((Get-Sha256 $bundle) -cne $ExpectedUnsignedSha256) {
    throw 'Unsigned AAB fingerprint mismatch. Stop.'
}

if (-not $env:LOCALAPPDATA) { throw 'LOCALAPPDATA is missing.' }
$keyDir = [IO.Path]::GetFullPath((Join-Path $env:LOCALAPPDATA 'SyriacPlatform\PlayCommerceFixtureUpload'))
if (($keyDir.TrimEnd('\') + '\').StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Dedicated upload key must be outside the repository.'
}
$key = Join-Path $keyDir 'commerce-fixture-upload.p12'
$certificate = Join-Path $keyDir 'commerce-fixture-upload.cer'
$alias = 'commercefixtureupload'
foreach ($file in @($key, $certificate)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Required local file missing: $file" }
}
if ((Get-Sha256 $certificate) -cne $ExpectedCertificateSha256) {
    throw 'Dedicated public certificate fingerprint mismatch. Stop.'
}

# Explicitly use the JDK already selected for Android Studio on this computer.
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to the Android Studio JDK.' }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$jarsigner = Join-Path $env:JAVA_HOME 'bin\jarsigner.exe'
foreach ($file in @($java, $jarsigner)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Required JDK tool missing: $file" }
}

# Re-run every existing gate against the retained, exact unsigned artifact.
$inspector = Join-Path $PSScriptRoot 'Inspect-PlayCommerceInternalBundle.ps1'
if (-not (Test-Path -LiteralPath $inspector -PathType Leaf)) { throw 'Existing inspector missing.' }
& $inspector -ExpectedSha256 $ExpectedUnsignedSha256
if ((Get-Sha256 $bundle) -cne $ExpectedUnsignedSha256) { throw 'Unsigned AAB changed during inspection.' }

# Re-use the exact pinned tool already verified by the inspector.
$toolVersion = '1.18.3'
$toolHash = 'a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29'
$jar = Join-Path $fixture "app\build\inspection-tools\bundletool-all-$toolVersion.jar"
if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) { throw 'Pinned bundletool missing.' }
if ((Get-Sha256 $jar) -cne $toolHash) { throw 'Pinned bundletool digest mismatch.' }

$work = Join-Path $dir ('signing-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work -ErrorAction Stop | Out-Null
try {
    $pending = Join-Path $work 'pending.aab'
    $verifySource = Join-Path $work 'VerifyFixtureSignature.java'
    # JarFile checks each regular payload entry after fully consuming its stream.
    # Pin the actual signer on every entry and compare all payload names and hashes.
    # The self-signed dedicated certificate is intentionally pinned, not publicly trusted.
    @'
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

class VerifyFixtureSignature {
    static final String MANIFEST = "META-INF/MANIFEST.MF";
    static final String SF = "META-INF/COMMERCF.SF";
    static final String RSA = "META-INF/COMMERCF.RSA";
    static final Set<String> SIGNING = Set.of(MANIFEST, SF, RSA);

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
    static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
    static String sha(byte[] bytes) throws Exception {
        return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    static String payloadHash(InputStream stream) throws Exception {
        try (InputStream in = stream) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1;) md.update(buffer, 0, n);
            return hex(md.digest());
        }
    }
    static boolean signatureLike(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        if (!upper.startsWith("META-INF/")) return false;
        String leaf = upper.substring(9);
        return !leaf.contains("/") && (leaf.equals("MANIFEST.MF")
            || leaf.startsWith("SIG-") || leaf.endsWith(".SF")
            || leaf.endsWith(".RSA") || leaf.endsWith(".DSA") || leaf.endsWith(".EC"));
    }
    static Map<String,String> scan(String path, boolean signed, String expected) throws Exception {
        Map<String,String> payload = new HashMap<>();
        Set<String> names = new HashSet<>();
        Set<String> metadata = new HashSet<>();
        try (JarFile jar = new JarFile(new File(path), signed)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                require(names.add(name), "Duplicate ZIP entry: " + name);
                if (signatureLike(name)) {
                    require(name.equals(MANIFEST) || (signed && SIGNING.contains(name)),
                        "Unexpected signing metadata: " + name);
                    require(!entry.isDirectory(), "Invalid signing metadata");
                    metadata.add(name);
                    continue;
                }
                String hash = payloadHash(jar.getInputStream(entry));
                if (entry.isDirectory()) {
                    require(entry.getSize() == 0, "Nonempty directory: " + name);
                    if (!name.equals("META-INF/")) payload.put(name, hash);
                    continue;
                }
                if (signed) {
                    CodeSigner[] signers = entry.getCodeSigners();
                    require(signers != null && signers.length == 1, "Expected one signer: " + name);
                    var chain = signers[0].getSignerCertPath().getCertificates();
                    require(chain.size() == 1, "Unexpected certificate chain: " + name);
                    require(sha(chain.get(0).getEncoded()).equals(expected),
                        "Wrong signer: " + name);
                }
                payload.put(name, hash);
            }
        }
        if (signed) require(metadata.equals(SIGNING), "Missing expected signing metadata");
        require(payload.containsKey("BundleConfig.pb"), "Missing bundle payload");
        return payload;
    }
    public static void main(String[] args) throws Exception {
        require(args.length == 4, "Expected unsigned, signed, certificate and SHA256");
        String expected = args[3].toLowerCase(Locale.ROOT);
        byte[] der = Files.readAllBytes(Path.of(args[2]));
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
            .generateCertificate(new ByteArrayInputStream(der));
        require(sha(der).equals(expected) && sha(cert.getEncoded()).equals(expected),
            "Public certificate fingerprint mismatch");
        require(cert.getSubjectX500Principal().equals(cert.getIssuerX500Principal()),
            "Expected self-issued certificate");
        cert.verify(cert.getPublicKey());
        cert.checkValidity();
        Map<String,String> original = scan(args[0], false, expected);
        Map<String,String> result = scan(args[1], true, expected);
        require(original.equals(result), "Unsigned/signed ZIP payload mismatch");
        System.out.println("PLAY INTERNAL ALL PAYLOAD ENTRIES MATCH / SINGLE EXPECTED SIGNER");
        System.out.println("PLAY INTERNAL ACTUAL SIGNER SHA256: " + expected);
    }
}
'@ | Set-Content -LiteralPath $verifySource -Encoding Ascii

    if ((Get-Sha256 $certificate) -cne $ExpectedCertificateSha256) { throw 'Certificate changed.' }
    if ((Get-Sha256 $bundle) -cne $ExpectedUnsignedSha256) { throw 'Unsigned AAB changed before signing.' }
    Write-Host 'PLAY INTERNAL UNSIGNED AAB AND PUBLIC CERTIFICATE READY'
    Write-Host 'Enter the existing dedicated keystore password at the jarsigner prompt.'
    Write-Host 'Never paste the password into PowerShell or send it in chat.'

    # Do not provide a password via command line, environment, or file.
    & $jarsigner '-keystore' $key '-storetype' 'PKCS12' '-sigfile' 'COMMERCF' '-sigalg' 'SHA256withRSA' '-digestalg' 'SHA-256' '-signedjar' $pending $bundle $alias
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $pending -PathType Leaf)) {
        throw 'Signing not confirmed. No signed output published.'
    }
    $signedSha = Get-Sha256 $pending

    # A self-signed certificate may produce the ordinary certificate-chain warning.
    # No trust or payload checks are waived: the independent verifier below checks
    # every file cryptographically and requires the exact pinned certificate.
    & $jarsigner '-verify' $pending
    if ($LASTEXITCODE -ne 0) { throw 'jarsigner verification failed.' }

    & $java $verifySource $bundle $pending $certificate $ExpectedCertificateSha256
    if ($LASTEXITCODE -ne 0) { throw 'Independent signature/payload verification failed.' }

    if ((Get-Sha256 $jar) -cne $toolHash) { throw 'Pinned bundletool changed.' }
    & $java '-jar' $jar 'validate' "--bundle=$pending"
    if ($LASTEXITCODE -ne 0) { throw 'Signed bundletool validation failed.' }
    Write-Host 'PLAY INTERNAL SIGNED BUNDLETOOL VALIDATE OK'

    if ((Get-Sha256 $bundle) -cne $ExpectedUnsignedSha256) { throw 'Unsigned AAB changed.' }
    if ((Get-Sha256 $certificate) -cne $ExpectedCertificateSha256) { throw 'Certificate changed.' }
    if ((Get-Sha256 $pending) -cne $signedSha) { throw 'Signed AAB changed during verification.' }
    if (Test-Path -LiteralPath $destination) { throw 'Signed output already exists. No overwrite.' }
    # Same-volume move; this overload fails if the destination already exists.
    [IO.File]::Move($pending, $destination)

    Write-Host "PLAY INTERNAL RETAINED UNSIGNED SHA256: $ExpectedUnsignedSha256"
    Write-Host "PLAY INTERNAL SIGNED SHA256: $signedSha"
    Write-Host "PLAY INTERNAL SIGNER CERTIFICATE SHA256: $ExpectedCertificateSha256"
    Write-Host "PLAY INTERNAL SIGNED BUNDLE: $destination"
    Write-Host 'PLAY INTERNAL SIGNED AND VERIFIED / NOT UPLOADED'
} finally {
    if (Test-Path -LiteralPath $work -PathType Container) {
        Remove-Item -LiteralPath $work -Recurse -Force
    }
}

