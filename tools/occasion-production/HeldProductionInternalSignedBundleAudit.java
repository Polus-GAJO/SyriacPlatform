// Read-only proof of the exact retained AAB signed by the dedicated upload
// certificate. No keystore, password, network, extraction or signing access.
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

public final class HeldProductionInternalSignedBundleAudit {
    static final String UNSIGNED = "63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79";
    static final String UPLOAD_CERT = "99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd";
    static final long UNSIGNED_BYTES = 6710, CAP = 1024 * 1024;
    static final Map<String,Long> PAYLOAD = Map.of(
        "BundleConfig.pb",628L,
        "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb",97L,
        "BUNDLE-METADATA/com.android.tools.build.gradle/app-metadata.properties",56L,
        "BUNDLE-METADATA/com.android.tools/d8.json",78L,
        "base/dex/classes.dex",6532L,
        "base/root/META-INF/com/android/build/gradle/app-metadata.properties",56L,
        "base/root/META-INF/version-control-info.textproto",46L,
        "base/manifest/AndroidManifest.xml",2000L,
        "base/resources.pb",148L);
    static final Set<String> SIGNATURE = Set.of("META-INF/MANIFEST.MF",
        "META-INF/MADDONO.SF","META-INF/MADDONO.RSA");

    static void require(boolean ok, String why) { if (!ok) throw new IllegalArgumentException(why); }
    static void plain(Path p, long cap) throws IOException {
        require(Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(p)
            && Files.size(p) > 0 && Files.size(p) <= cap, "Unexpected local file");
    }
    static byte[] sha(byte[] b) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(b);
    }
    static String hex(byte[] b) throws Exception { return HexFormat.of().formatHex(sha(b)); }
    static String fileHash(Path p, long cap) throws Exception {
        plain(p,cap);
        try (InputStream in = Files.newInputStream(p)) {
            byte[] bytes = in.readNBytes((int)cap+1);
            require(bytes.length <= cap,"File exceeds bound");
            return hex(bytes);
        }
    }
    static byte[] entry(ZipFile zip, ZipEntry e, long expected, long cap) throws IOException {
        require(e != null && !e.isDirectory() && e.getSize() > 0 && e.getSize() <= cap
            && (expected < 0 || e.getSize() == expected), "Unexpected entry size/type");
        byte[] bytes;
        try (InputStream in = zip.getInputStream(e)) { bytes = in.readNBytes((int)e.getSize()+1); }
        CRC32 crc = new CRC32(); crc.update(bytes);
        require(bytes.length == e.getSize() && crc.getValue() == e.getCrc(), "Entry readback/CRC refused");
        return bytes;
    }
    record Result(String digest, long bytes) {}
    // Internal parameters permit isolated test certificates and synthetic ZIPs.
    // The CLI below has NO override for the reviewed production pins.
    static Result verifyPair(Path original, Path signed, Path publicCert,
                             String expectedOriginal, long originalSize, String expectedCert) throws Exception {
        plain(original,CAP); plain(signed,CAP); plain(publicCert,65536);
        require(!Files.isSameFile(original,signed) && !Files.isSameFile(original,publicCert)
            && !Files.isSameFile(signed,publicCert), "Input/output must be distinct");
        require(Files.size(original) == originalSize && fileHash(original,CAP).equals(expectedOriginal),
            "Original AAB pin mismatch");
        long size = Files.size(signed);
        String before = fileHash(signed,CAP);
        byte[] der;
        try (InputStream in = Files.newInputStream(publicCert)) { der = in.readNBytes(65537); }
        require(der.length <= 65536 && hex(der).equals(expectedCert),"Upload certificate pin mismatch");
        X509Certificate certificate = (X509Certificate)CertificateFactory.getInstance("X.509")
            .generateCertificate(new ByteArrayInputStream(der));
        require(Arrays.equals(certificate.getEncoded(),der) && certificate.getPublicKey() instanceof RSAPublicKey rsa
            && rsa.getModulus().bitLength() == 3072
            && certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal()),
            "Unexpected upload certificate encoding/key");
        certificate.checkValidity();
        certificate.verify(certificate.getPublicKey());
        try (ZipFile u = new ZipFile(original.toFile());
             JarFile s = new JarFile(signed.toFile(),true)) {
            require(u.size() == PAYLOAD.size() && s.size() == PAYLOAD.size()+SIGNATURE.size(),
                "Wrong original/signed entry count");
            Set<String> seen = new HashSet<>();
            for (var entries = u.entries(); entries.hasMoreElements();) {
                ZipEntry e = entries.nextElement();
                require(PAYLOAD.containsKey(e.getName()) && seen.add(e.getName()),"Unexpected/duplicate original entry");
            }
            require(seen.equals(PAYLOAD.keySet()),"Original inventory mismatch");
            seen.clear();
            Set<String> expected = new HashSet<>(PAYLOAD.keySet()); expected.addAll(SIGNATURE);
            for (var entries = s.entries(); entries.hasMoreElements();) {
                JarEntry e = entries.nextElement();
                require(expected.contains(e.getName()) && seen.add(e.getName()) && !e.isDirectory(),
                    "Unexpected/duplicate signed entry");
            }
            require(seen.equals(expected),"Signed inventory mismatch");
            Manifest mf = s.getManifest();
            require(mf != null && mf.getEntries().keySet().equals(PAYLOAD.keySet()),"Signed manifest inventory mismatch");
            for (String n : SIGNATURE) entry(s,s.getJarEntry(n),-1,65536);
            for (var pair : PAYLOAD.entrySet()) {
                String n = pair.getKey(); long length = pair.getValue();
                JarEntry e = s.getJarEntry(n);
                byte[] oldBytes = entry(u,u.getEntry(n),length,CAP);
                byte[] newBytes = entry(s,e,length,CAP); // full read activates JarFile cryptographic verification
                require(Arrays.equals(oldBytes,newBytes),"Payload mismatch: "+n);
                require(Base64.getEncoder().encodeToString(sha(newBytes))
                    .equals(mf.getAttributes(n).getValue("SHA-256-Digest")),"Manifest SHA-256 mismatch: "+n);
                CodeSigner[] signers = e.getCodeSigners();
                require(signers != null && signers.length == 1,"Missing/multiple signature: "+n);
                var chain = signers[0].getSignerCertPath().getCertificates();
                require(chain.size() == 1 && Arrays.equals(chain.get(0).getEncoded(),der),
                    "Wrong upload signer: "+n);
                require(signers[0].getTimestamp() == null,"Unexpected timestamp signer");
            }
        }
        require(fileHash(original,CAP).equals(expectedOriginal) && Files.size(original) == originalSize
            && fileHash(publicCert,65536).equals(expectedCert) && fileHash(signed,CAP).equals(before)
            && Files.size(signed) == size,"File changed during signed audit");
        return new Result(before,size);
    }

    public static void main(String[] args) {
        try {
            require(args.length == 3,"Provide the exact unsigned AAB, signed AAB and public DER paths");
            Path original=Path.of(args[0]), signed=Path.of(args[1]), cert=Path.of(args[2]);
            require(original.toString().endsWith(".aab") && signed.toString().endsWith(".aab")
                && cert.toString().endsWith(".cer"),"Unexpected artifact file type");
            Result r=verifyPair(original,signed,cert,UNSIGNED,UNSIGNED_BYTES,UPLOAD_CERT);
            System.out.println("SIGNED AAB: EXACT 9 PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER");
            System.out.println("UPLOAD_CERT_SHA256="+UPLOAD_CERT);
            System.out.println("SIGNED_AAB_SHA256="+r.digest());
            System.out.println("SIGNED_AAB_BYTES="+r.bytes());
        } catch (Exception e) {
            System.err.println("STOP: Held signed bundle audit refused. "+e.getMessage());
            System.exit(1);
        }
    }
}
