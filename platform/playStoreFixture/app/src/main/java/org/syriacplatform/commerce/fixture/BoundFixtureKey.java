package org.syriacplatform.commerce.fixture;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;

/**
 * Isolated second fixture only. Public SPKI and obfuscated checkout correlation
 * never constitute ownership. The installation private key is generated in
 * AndroidKeyStore, not serialized, and no fallback software/file key is used.
 * Only used by the isolated version 4 test fixture.
 */
final class BoundFixtureKey {
    static final String PACKAGE = "org.syriacplatform.commerce.fixture";
    static final String PRODUCT = "fixture_bound_occasion_370";
    static final String OPTION = "fixture-bound-buy";
    static final String DOMAIN = "SyriacPlatform/Commerce/BoundFixture/v1";
    private static final String ALIAS = "syriac_bound_fixture_v1";
    private static final String PREFIX = "3059301306072a8648ce3d020106082a8648ce3d03010703420004";
    private final KeyStore store;
    private final byte[] spki;
    final String fingerprint;
    final String correlation;

    private BoundFixtureKey(KeyStore store, byte[] spki) throws Exception {
        this.store = store;
        this.spki = spki.clone();
        if (spki.length != 91 || !hex(spki).startsWith(PREFIX)) {
            throw new IllegalStateException("unsupported installation key");
        }
        fingerprint = hex(digest(spki));
        byte[] prefix = (DOMAIN + "\ncheckout\n").getBytes(StandardCharsets.US_ASCII);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(prefix);
        correlation = hex(sha.digest(spki));
    }

    static synchronized BoundFixtureKey open() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build());
            generator.generateKeyPair();
        }
        if (!keyStore.isKeyEntry(ALIAS) || keyStore.getCertificate(ALIAS) == null) {
            throw new IllegalStateException("installation key unavailable");
        }
        return new BoundFixtureKey(keyStore, keyStore.getCertificate(ALIAS).getPublicKey().getEncoded());
    }

    String publicSpki() { return hex(spki); }

    // Domain and LF layout exactly match bound-fixture/protocol.mjs.
    static byte[] signingInput(String operation, String nonce, String fingerprint, String token) throws Exception {
        if (!("CLAIM".equals(operation) || "RECHECK".equals(operation))
                || !hex64(nonce) || !hex64(fingerprint) || !validToken(token)) {
            throw new IllegalArgumentException("bad fixture proof input");
        }
        return String.join("\n", DOMAIN, "SANDBOX", operation, PACKAGE, PRODUCT, OPTION,
            nonce, fingerprint, hex(digest(token.getBytes(StandardCharsets.US_ASCII))))
            .getBytes(StandardCharsets.US_ASCII);
    }

    String sign(String operation, String nonce, String token) throws Exception {
        return hex(signBytes(signingInput(operation, nonce, fingerprint, token)));
    }

    byte[] signBytes(byte[] input) throws Exception {
        PrivateKey key = (PrivateKey)store.getKey(ALIAS, null);
        if (key == null || key.getEncoded() != null) throw new IllegalStateException("protected key unavailable");
        if (!MessageDigest.isEqual(spki, store.getCertificate(ALIAS).getPublicKey().getEncoded())) {
            throw new IllegalStateException("installation key changed");
        }
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(key);
        signer.update(input);
        byte[] signature = signer.sign();
        if (signature.length < 8 || signature.length > 80) throw new IllegalStateException("invalid signature");
        return signature;
    }

    void provePossession() throws Exception {
        byte[] challenge = new byte[32];
        new java.security.SecureRandom().nextBytes(challenge);
        Signature check = Signature.getInstance("SHA256withECDSA");
        check.initVerify(store.getCertificate(ALIAS).getPublicKey());
        check.update(challenge);
        if (!check.verify(signBytes(challenge))) throw new IllegalStateException("key proof refused");
    }
    static byte[] unhex(String value) {
        if (value == null || !value.matches("([a-f0-9]{2})+")) throw new IllegalArgumentException("hex");
        byte[] result = new byte[value.length()/2];
        for (int i=0;i<result.length;i++) result[i]=(byte)Integer.parseInt(value.substring(i*2,i*2+2),16);
        return result;
    }
    static boolean hex64(String s) { return s != null && s.matches("[a-f0-9]{64}"); }
    private static boolean validToken(String s) {
        return s != null && s.matches("[!-~]{1,4096}") && !s.equals(".")
            && !s.equals("..") && !s.startsWith("GPA.");
    }
    static byte[] digest(byte[] input) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(input);
    }
    static String hex(byte[] bytes) {
        final char[] alphabet = "0123456789abcdef".toCharArray();
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; ++i) {
            int b = bytes[i] & 255;
            result[2 * i] = alphabet[b >>> 4];
            result[2 * i + 1] = alphabet[b & 15];
        }
        return new String(result);
    }
}
