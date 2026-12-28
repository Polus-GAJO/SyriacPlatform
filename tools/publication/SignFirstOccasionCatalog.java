// Invoked only by sign-occasion-production-catalog.mjs after exact archive
// verification. No private material or password is emitted.
import java.io.Console;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Arrays;

public class SignFirstOccasionCatalog {
    private static final String ID = "occasion-production-publisher-v1";
    private static final String PIN = "65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc";
    private static final String FRAME = "SyriacPlatform/Occasions/RemoteCatalog/v1\nPRODUCTION\n" + ID + "\n";

    private static void require(boolean condition) {
        if (!condition) throw new IllegalArgumentException("Invalid signing input.");
    }
    private static String digest(byte[] bytes) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder(64);
        for (byte b : hash) {
            hex.append(Character.forDigit((b & 255) >>> 4, 16));
            hex.append(Character.forDigit(b & 15, 16));
        }
        return hex.toString();
    }
    private static void writeNew(Path path, byte[] bytes) throws Exception {
        try (FileChannel f = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer b = ByteBuffer.wrap(bytes);
            while (b.hasRemaining()) f.write(b);
            f.force(true);
        }
    }
    private static void reserve(Path key, String hash) throws Exception {
        // Local first-sequence reservation, not proof of global publication
        // history. Never sign different genesis bytes with this local key.
        Path path = key.resolveSibling("first-production-catalog-payload.sha256");
        byte[] expected = (hash + "\n").getBytes(StandardCharsets.US_ASCII);
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            writeNew(path, expected);
        }
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) &&
            Files.size(path) == expected.length &&
            MessageDigest.isEqual(Files.readAllBytes(path), expected));
    }
    private static void sign(Path key, byte[] payload, String hash, Path output, char[] password) throws Exception {
        require(Files.isRegularFile(key, LinkOption.NOFOLLOW_LINKS) &&
            Files.size(key) > 0 && Files.size(key) <= 1024 * 1024 &&
            Files.notExists(output, LinkOption.NOFOLLOW_LINKS));
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(key)) {
            store.load(input, password);
        }
        require(store.size() == 1 && store.isKeyEntry(ID));
        java.security.Key privateKey = store.getKey(ID, password);
        require(privateKey instanceof PrivateKey && "EC".equals(privateKey.getAlgorithm()));
        var certificate = store.getCertificate(ID);
        require(certificate != null && "EC".equals(certificate.getPublicKey().getAlgorithm()) &&
            PIN.equals(digest(certificate.getPublicKey().getEncoded())));
        reserve(key, hash);
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign((PrivateKey) privateKey);
        signer.update(FRAME.getBytes(StandardCharsets.US_ASCII));
        signer.update(payload);
        byte[] signature = signer.sign();
        signer.initVerify(certificate.getPublicKey());
        signer.update(FRAME.getBytes(StandardCharsets.US_ASCII));
        signer.update(payload);
        require(signature.length >= 8 && signature.length <= 80 && signer.verify(signature));
        writeNew(output, signature);
    }
    public static void main(String[] args) {
        char[] password = null;
        boolean success = false;
        try {
            require(args.length == 4 && args[2].matches("[0-9a-f]{64}"));
            Path key = Path.of(args[0]), payloadPath = Path.of(args[1]), output = Path.of(args[3]);
            require(Files.isRegularFile(payloadPath, LinkOption.NOFOLLOW_LINKS) &&
                Files.size(payloadPath) > 0 && Files.size(payloadPath) <= 2 * 1024 * 1024);
            byte[] payload = Files.readAllBytes(payloadPath);
            require(args[2].equals(digest(payload)) &&
                Files.notExists(output, LinkOption.NOFOLLOW_LINKS));
            Console console = System.console();
            require(console != null);
            String confirmation = console.readLine("Type APPROVE FIRST PRODUCTION CATALOG to sign, or anything else to cancel: ");
            require("APPROVE FIRST PRODUCTION CATALOG".equals(confirmation));
            password = console.readPassword("Existing CONTENT publisher keystore password: ");
            require(password != null && password.length > 0);
            sign(key, payload, args[2], output, password);
            success = true;
            System.out.println("LOCAL PUBLISHER SIGNATURE WRITTEN / NO CLOUD WRITE");
        } catch (Exception e) {
            System.err.println("STOP: Signing refused or not confirmed. Check exact payload, publisher, reservation and output; preserve existing files.");
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
        if (!success) System.exit(1);
    }
}
