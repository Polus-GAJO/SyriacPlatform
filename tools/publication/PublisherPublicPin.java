// Local publisher provisioning helper; no catalog or network operation.
// Run with a JDK source launcher. The only file emitted is a public pin.
import java.io.Console;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.AlgorithmParameters;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.util.Arrays;
import javax.security.auth.x500.X500Principal;

public class PublisherPublicPin {
    private static final String KEY_ID = "occasion-production-publisher-v1";
    private static final X500Principal SUBJECT =
        new X500Principal("CN=SyriacPlatform Occasion Production Content Publisher v1");

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            result.append(Character.forDigit((b & 255) >>> 4, 16));
            result.append(Character.forDigit(b & 15, 16));
        }
        return result.toString();
    }
    private static boolean correctCurve(ECPublicKey key) throws Exception {
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec p = parameters.getParameterSpec(ECParameterSpec.class);
        ECParameterSpec k = key.getParams();
        return p.getCurve().equals(k.getCurve()) && p.getGenerator().equals(k.getGenerator())
            && p.getOrder().equals(k.getOrder()) && p.getCofactor() == k.getCofactor();
    }

    private static void exportPublicPin(Path keyPath, Path pinPath, char[] password) throws Exception {
        require(Files.isRegularFile(keyPath, LinkOption.NOFOLLOW_LINKS), "Invalid publisher key file.");
        require(Files.notExists(pinPath, LinkOption.NOFOLLOW_LINKS), "Public pin already exists.");
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keyPath)) {
            store.load(in, password);
        }
        require(store.size() == 1 && store.isKeyEntry(KEY_ID), "Unexpected publisher key alias or inventory.");
        java.security.Key key = store.getKey(KEY_ID, password);
        require(key instanceof PrivateKey && "EC".equals(key.getAlgorithm()), "Expected private EC key.");
        java.security.cert.Certificate cert = store.getCertificate(KEY_ID);
        require(cert instanceof X509Certificate, "Missing publisher certificate.");
        X509Certificate x509 = (X509Certificate) cert;
        require(SUBJECT.equals(x509.getSubjectX500Principal()) &&
                SUBJECT.equals(x509.getIssuerX500Principal()), "Unexpected publisher certificate identity.");
        require(x509.getPublicKey() instanceof ECPublicKey, "Expected EC public key.");
        ECPublicKey publicKey = (ECPublicKey) x509.getPublicKey();
        require(correctCurve(publicKey), "Expected P-256 public key.");
        x509.verify(publicKey);
        // Verify possession on a random, domain-separated proof, never a catalog payload.
        byte[] nonce = new byte[32];
        new SecureRandom().nextBytes(nonce);
        byte[] domain = "SyriacPlatform/Occasions/PublisherProvisioningProof/v1\n".getBytes(StandardCharsets.UTF_8);
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign((PrivateKey) key);
        signature.update(domain);
        signature.update(nonce);
        byte[] proof = signature.sign();
        signature.initVerify(publicKey);
        signature.update(domain);
        signature.update(nonce);
        require(signature.verify(proof), "Publisher key possession check failed.");

        byte[] spki = publicKey.getEncoded();
        String digest = "sha256:" + hex(MessageDigest.getInstance("SHA-256").digest(spki));
        String json = "{\n"
            + "  \"kind\": \"PRODUCTION_CONTENT_PUBLISHER_PUBLIC_PIN_CANDIDATE\",\n"
            + "  \"channel\": \"PRODUCTION\",\n"
            + "  \"keyId\": \"" + KEY_ID + "\",\n"
            + "  \"algorithm\": \"ECDSA_P256_SHA256_DER\",\n"
            + "  \"publicKeySpkiHex\": \"" + hex(spki) + "\",\n"
            + "  \"spkiSha256\": \"" + digest + "\",\n"
            + "  \"productionTrustEnabled\": false\n"
            + "}\n";
        Files.write(pinPath, json.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        System.out.println("PUBLIC PUBLISHER SPKI SHA256: " + digest);
        System.out.println("PUBLISHER KEY POSSESSION VERIFIED / PUBLIC PIN CANDIDATE ONLY");
    }

    public static void main(String[] args) {
        if (args.length != 2) {
            System.err.println("STOP: Expected local key and new public pin paths.");
            System.exit(1);
        }
        Console console = System.console();
        if (console == null) {
            System.err.println("STOP: Use an interactive terminal; no password arguments or pipes accepted.");
            System.exit(1);
        }
        char[] password = console.readPassword("Publisher keystore password: ");
        if (password == null || password.length == 0) {
            System.err.println("STOP: No password supplied.");
            System.exit(1);
        }
        boolean success = false;
        try {
            exportPublicPin(Path.of(args[0]), Path.of(args[1]), password);
            success = true;
        } catch (Exception e) {
            // Do not print stack traces, passwords, keys or provider internals.
            System.err.println("STOP: Publisher pin not confirmed. Check password, key identity, curve and output path.");
        } finally {
            Arrays.fill(password, '\0');
        }
        if (!success) System.exit(1);
    }
}
