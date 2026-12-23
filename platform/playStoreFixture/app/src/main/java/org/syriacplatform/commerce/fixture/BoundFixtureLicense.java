package org.syriacplatform.commerce.fixture;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;

/** Exact synthetic license domain. Never interpret it as a production entitlement. */
final class BoundFixtureLicense {
    static final String AUTHORITY_SPKI = "3059301306072a8648ce3d020106082a8648ce3d0301070342000403e9deae607b7ecea1c54ac1c5b6f5ed1383b045a3af07ae411eab1626304c7492a830ae2a58411dfc63ae45613d38693750e9cf47093718b8e1d7179e8fe072";
    static final String DOMAIN = "SyriacPlatform/Commerce/BoundFixtureLicense/v1";
    static final String DOWNLOAD = "SyriacPlatform/Commerce/BoundFixtureDownload/v1";
    static final String OBJECT = "commerce/bound-fixture-v1.txt";
    static final String CONTENT = "SyriacPlatform bound commerce fixture v1\n";
    static final String ZERO = "0000000000000000000000000000000000000000000000000000000000000000";
    final String body, signature, state, nonce, grant;
    final int sequence;

    private BoundFixtureLicense(String body, String signature, String[] fields) {
        this.body = body; this.signature = signature;
        sequence = Integer.parseInt(fields[8]); state = fields[9]; nonce = fields[10]; grant = fields[11];
    }

    static String artifactSHA() throws Exception {
        return BoundFixtureKey.hex(BoundFixtureKey.digest(CONTENT.getBytes(StandardCharsets.US_ASCII)));
    }
    static BoundFixtureLicense verify(String body, String signature, String fingerprint, String expectedNonce) throws Exception {
        if (body == null || body.length() > 1024 || signature == null || !signature.matches("([a-f0-9]{2}){8,80}"))
            throw new IllegalArgumentException("license format");
        String[] f = body.split("\n", -1);
        if (f.length != 12 || !DOMAIN.equals(f[0]) || !"SANDBOX".equals(f[1])
                || !BoundFixtureKey.PACKAGE.equals(f[2]) || !BoundFixtureKey.PRODUCT.equals(f[3])
                || !BoundFixtureKey.OPTION.equals(f[4]) || !OBJECT.equals(f[5]) || !artifactSHA().equals(f[6])
                || !BoundFixtureKey.hex64(fingerprint) || !fingerprint.equals(f[7]) || !BoundFixtureKey.hex64(f[10])
                || (expectedNonce != null && !expectedNonce.equals(f[10])) || !BoundFixtureKey.hex64(f[11])
                || !("OWNED_TEST".equals(f[9]) && "1".equals(f[8]) && !ZERO.equals(f[11])
                    || "DENIED_TEST".equals(f[9]) && ("1".equals(f[8]) || "2".equals(f[8])) && ZERO.equals(f[11])))
            throw new IllegalArgumentException("license scope");
        PublicKey authority = KeyFactory.getInstance("EC").generatePublic(
            new X509EncodedKeySpec(BoundFixtureKey.unhex(AUTHORITY_SPKI)));
        Signature checker = Signature.getInstance("SHA256withECDSA");
        checker.initVerify(authority); checker.update(body.getBytes(StandardCharsets.US_ASCII));
        if (!checker.verify(BoundFixtureKey.unhex(signature))) throw new IllegalArgumentException("license signature");
        return new BoundFixtureLicense(body, signature, f);
    }

    static byte[] downloadBytes(String fingerprint, String grant) throws Exception {
        if (!BoundFixtureKey.hex64(fingerprint) || !BoundFixtureKey.hex64(grant) || ZERO.equals(grant))
            throw new IllegalArgumentException("grant");
        return String.join("\n", DOWNLOAD, "SANDBOX", BoundFixtureKey.PACKAGE, BoundFixtureKey.PRODUCT,
            BoundFixtureKey.OPTION, OBJECT, artifactSHA(), fingerprint, grant).getBytes(StandardCharsets.US_ASCII);
    }

    boolean owned() { return "OWNED_TEST".equals(state); }
}
