package org.syriacplatform.integritydiagnostic;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

// Standard JCA primitives only. Never writes or exposes the unwrapped token.
final class ProofEnvelope {
    static final String KIND = "MADDONO_INTEGRITY_ENVELOPE_V2";
    static final int TOKEN_CAP = 65536;
    static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    static String hexHash(byte[] data) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder result = new StringBuilder(64);
        for (byte b : digest) result.append(String.format(Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    static RSAPublicKey publicKey(String encoded) throws GeneralSecurityException {
        if (encoded.length() > 1024 || !encoded.matches("[A-Za-z0-9_-]+"))
            throw new GeneralSecurityException("Invalid receiver key");
        byte[] der = Base64.getUrlDecoder().decode(encoded);
        if (!B64.encodeToString(der).equals(encoded))
            throw new GeneralSecurityException("Invalid receiver key");
        PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        if (!(key instanceof RSAPublicKey)) throw new GeneralSecurityException("Receiver key type");
        RSAPublicKey rsa = (RSAPublicKey) key;
        if (rsa.getModulus().bitLength() != 3072 || !rsa.getPublicExponent().equals(java.math.BigInteger.valueOf(65537)))
            throw new GeneralSecurityException("Receiver key parameters");
        return rsa;
    }

    static byte[] seal(String token, String hash, RSAPublicKey key) throws GeneralSecurityException {
        if (token == null || token.length() > TOKEN_CAP || !token.matches("[!-~]+")
                || !hash.matches("[0-9a-f]{64}"))
            throw new GeneralSecurityException("Invalid proof input");
        SecureRandom random = new SecureRandom();
        byte[] aes = new byte[32], iv = new byte[12], plain = token.getBytes(StandardCharsets.US_ASCII);
        random.nextBytes(aes); random.nextBytes(iv);
        try {
            Cipher wrap = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            wrap.init(Cipher.ENCRYPT_MODE, key, new OAEPParameterSpec("SHA-256", "MGF1",
                MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
            byte[] wrapped = wrap.doFinal(aes);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aes, "AES"), new GCMParameterSpec(128, iv));
            cipher.updateAAD(hash.getBytes(StandardCharsets.US_ASCII));
            byte[] sealed = cipher.doFinal(plain);
            String json = "{\"kind\":\"" + KIND + "\",\"requestHash\":\"" + hash
                + "\",\"wrappedKey\":\"" + B64.encodeToString(wrapped)
                + "\",\"iv\":\"" + B64.encodeToString(iv)
                + "\",\"ciphertext\":\"" + B64.encodeToString(sealed) + "\"}";
            return json.getBytes(StandardCharsets.UTF_8);
        } finally { Arrays.fill(aes, (byte) 0); Arrays.fill(plain, (byte) 0); }
    }
}
