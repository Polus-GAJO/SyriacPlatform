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
