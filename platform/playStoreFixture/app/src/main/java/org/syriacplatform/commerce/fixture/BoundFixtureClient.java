package org.syriacplatform.commerce.fixture;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** No caller-controlled URLs, token logging, cloud credentials or real content. */
final class BoundFixtureClient {
    static final String ROOT = "https://syriac-commerce-bound-fixture-686953482788.europe-west1.run.app";
    private final AtomicFile receipt;
    BoundFixtureClient(Context context) {
        receipt = new AtomicFile(new File(context.getNoBackupFilesDir(), "bound-fixture-receipt-v1.json"));
    }

    private static byte[] limited(InputStream in, int limit) throws Exception {
        try (InputStream src=in; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[1024];
            for (int n;(n=src.read(b))!=-1;) {
                if (out.size()+n>limit) throw new IllegalStateException("response limit");
                out.write(b,0,n);
            }
            return out.toByteArray();
        }
    }

    private static JSONObject post(String route, JSONObject payload) throws Exception {
        if (!("/challenge".equals(route)||"/verify".equals(route)||"/download".equals(route)))
            throw new IllegalArgumentException("route");
        HttpsURLConnection con = (HttpsURLConnection)new URL(ROOT+route).openConnection();
        try {
            con.setRequestMethod("POST"); con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(10000); con.setReadTimeout(240000); con.setUseCaches(false);
            con.setDoOutput(true); con.setRequestProperty("Content-Type","application/json");
            byte[] raw=payload.toString().getBytes(StandardCharsets.UTF_8);
            if (raw.length>8192) throw new IllegalArgumentException("request limit");
            con.setFixedLengthStreamingMode(raw.length);
            try (java.io.OutputStream out=con.getOutputStream()) {out.write(raw);}
            int code=con.getResponseCode();
            if (code!=200 && !(code==409 && "/verify".equals(route))) throw new IllegalStateException("test endpoint refused");
            JSONObject v=new JSONObject(new String(limited(code==200?con.getInputStream():con.getErrorStream(),16384),StandardCharsets.UTF_8));
            if (!Boolean.FALSE.equals(v.opt("grantsRealEntitlement")) ||
                !Boolean.FALSE.equals(v.opt("permitsAcknowledgement")) ||
                !Boolean.FALSE.equals(v.opt("permitsOccasionDownload"))) throw new IllegalStateException("scope");
            return v;
        } finally { con.disconnect(); }
    }
    private static JSONObject paired(String code, BoundFixtureKey key) throws Exception {
        if (!BoundFixtureKey.hex64(code)) throw new IllegalArgumentException("pairing code");
        key.provePossession();
        return new JSONObject().put("pairingCode",code).put("spki",key.publicSpki());
    }
    static String challenge(String code, BoundFixtureKey key, boolean requireCheckout) throws Exception {
        JSONObject r=post("/challenge",paired(code,key));
        String nonce=r.getString("nonce");
        if (!"CHALLENGE_ISSUED".equals(r.getString("status")) || !key.correlation.equals(r.getString("correlation"))
                || !BoundFixtureKey.hex64(nonce) || requireCheckout && !Boolean.TRUE.equals(r.opt("checkoutReady")))
            throw new IllegalStateException("challenge");
        return nonce;
    }
    boolean receiptPresent() {
        return receipt.getBaseFile().exists();
    }
    private JSONObject read() throws Exception {
        return new JSONObject(new String(limited(receipt.openRead(),8192),StandardCharsets.UTF_8));
    }
    private BoundFixtureLicense validate(JSONObject record,BoundFixtureKey key) throws Exception {
        BoundFixtureLicense l=BoundFixtureLicense.verify(record.getString("license"),record.getString("signature"),key.fingerprint,null);
        if (!record.getString("content").equals(l.owned()?BoundFixtureLicense.CONTENT:""))
            throw new IllegalArgumentException("local content mismatch");
        key.provePossession();
        return l;
    }
    private synchronized void save(BoundFixtureLicense l,String content,BoundFixtureKey key) throws Exception {
        if (receipt.getBaseFile().exists()) {
            JSONObject old=read();
            BoundFixtureLicense before=validate(old,key);
            if (before.sequence>l.sequence || before.sequence==l.sequence && !before.state.equals(l.state))
                throw new IllegalStateException("older or conflicting receipt");
        }
        JSONObject next=new JSONObject().put("license",l.body).put("signature",l.signature).put("content",content).put("suspended",false);
        validate(next,key);
        write(next);
    }
    private void write(JSONObject next) throws Exception {
        FileOutputStream stream=null;
        try {
            stream=receipt.startWrite();
            stream.write(next.toString().getBytes(StandardCharsets.UTF_8));
            receipt.finishWrite(stream); stream=null;
        } finally { if(stream!=null)receipt.failWrite(stream); }
    }

    String verifyAndDownload(String pairing, BoundFixtureKey key, String token, String operation) throws Exception {
        String nonce=challenge(pairing,key,false);
        JSONObject req=paired(pairing,key).put("operation",operation).put("nonce",nonce).put("token",token)
            .put("signature",key.sign(operation,nonce,token));
        JSONObject r=post("/verify",req);
        String status=r.getString("status");
        if (java.util.Arrays.asList("ACK_NOT_READY","ACK_NOT_CONFIRMED","TEST_RECEIPT_COMMITTED_ACK_DISABLED",
            "FULFILLMENT_REFUSED","GRANT_REFUSED","PURCHASE_NOT_VERIFIED","TEST_PAYMENT_PENDING","INDETERMINATE","CHALLENGE_REFUSED").contains(status))
            return "SERVER: "+status+" / NO NEW LOCAL RIGHT / DO NOT BUY AGAIN";
        BoundFixtureLicense l=BoundFixtureLicense.verify(r.getString("license"),r.getString("signature"),key.fingerprint,nonce);
        if ("TEST_PURCHASE_CANCELLED".equals(r.getString("status")) && !l.owned()) {
            save(l,"",key);return "SIGNED TEST DENIAL STORED / NO TEST CONTENT ACCESS";
        }
        if (!"BOUND_TEST_RIGHT_READY".equals(r.getString("status")) || !l.owned()
                || !Boolean.TRUE.equals(r.opt("acknowledgementConfirmed")))
            throw new IllegalStateException("receipt");
        JSONObject dl=post("/download",paired(pairing,key).put("grant",l.grant)
            .put("signature",BoundFixtureKey.hex(key.signBytes(BoundFixtureLicense.downloadBytes(key.fingerprint,l.grant)))));
        if (!"TEST_CONTENT_DOWNLOADED".equals(dl.getString("status")) || !BoundFixtureLicense.CONTENT.equals(dl.getString("content")))
            throw new IllegalStateException("download");
        save(l,dl.getString("content"),key);
        return "BOUND TEST RIGHT VERIFIED\nPLAY ACKNOWLEDGEMENT CONFIRMED\nPRIVATE R2 TEST OBJECT DOWNLOADED\nSIGNED LOCAL TEST RECEIPT SAVED\nNO REAL ENTITLEMENT";
    }
    // A successful empty inventory is not a signed revocation. Suspend the cached
    // test right locally until an authoritative recheck, rather than invent ownership.
    synchronized void suspendMissing() throws Exception {
        if (!receiptPresent())return;
        JSONObject stored=read();
        stored.put("suspended",true);write(stored);
    }
    synchronized String offline(BoundFixtureKey key) throws Exception {
        JSONObject stored=read();BoundFixtureLicense l=validate(stored,key);
        if(!l.owned())return "SIGNED TEST DENIAL / NO CONTENT ACCESS";
        if(!Boolean.FALSE.equals(stored.opt("suspended")))return "LOCAL TEST RECEIPT SUSPENDED / SERVER RECHECK NEEDED";
        return "OFFLINE TEST RECEIPT VERIFIED\nINSTALLATION KEY PROOF OK\n"+stored.getString("content")+"NO REAL ENTITLEMENT";
    }
}
