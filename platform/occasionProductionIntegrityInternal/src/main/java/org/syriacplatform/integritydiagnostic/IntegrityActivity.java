package org.syriacplatform.integritydiagnostic;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowInsets;
import android.widget.*;
import com.google.android.play.core.integrity.IntegrityManagerFactory;
import com.google.android.play.core.integrity.StandardIntegrityManager;
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest;
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest;
import com.google.android.play.core.integrity.StandardIntegrityException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import org.json.JSONObject;

/** One explicit diagnostic request, no server URL, account, content or entitlement. */
public final class IntegrityActivity extends Activity {
    private static final String APP = "org.syriacplatform";
    private static final long PROJECT = 879756913301L;
    private static final int OPEN = 101, SAVE = 102;
    private static final long WINDOW = 20 * 60 * 1000L;
    private TextView status;
    private Button load;
    private boolean busy;
    private int attempt;
    private boolean providerPending;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private byte[] envelope;
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.rgb(246, 240, 226));
        int margin = dp(24);
        column.setPadding(margin, margin, margin, margin);
        if (Build.VERSION.SDK_INT >= 30)
            scroll.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                column.setPadding(margin + bars.left, margin + bars.top, margin + bars.right, margin + bars.bottom);
                return insets;
            });
        scroll.setFillViewport(true);
        scroll.addView(column);
        add(column, "ܡܥܕܥܕܢܐ - M'ad'dono", 26);
        add(column, "Internal Play Integrity diagnostic · v2", 19);
        add(column, "No content, download, purchase or restore. Only an encrypted diagnostic export; server verdict not established here.", 16);
        add(column, "Local evidence only:\n" + identity(), 15);
        status = add(column, "Select the public challenge from your own Cloud Shell diagnostic session.", 16);
        load = new Button(this);
        load.setText("Select challenge and request");
        column.addView(load);
        load.setEnabled(isPlayV2());
        load.setOnClickListener(view -> select());
        if (!isPlayV2()) status.setText("STOP: not the expected Play-installed version 2.");
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private TextView add(LinearLayout column, String value, int size) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(Color.rgb(53,40,31));
        t.setPadding(0,0,0,dp(16)); t.setTextIsSelectable(true); column.addView(t); return t;
    }

    @SuppressWarnings("deprecation")
    private PackageInfo pkg() throws Exception {
        return getPackageManager().getPackageInfo(getPackageName(),
            Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES);
    }
    @SuppressWarnings("deprecation")
    private long version(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }
    @SuppressWarnings("deprecation")
    private String installer() throws Exception {
        return Build.VERSION.SDK_INT >= 30 ? getPackageManager().getInstallSourceInfo(getPackageName()).getInstallingPackageName()
            : getPackageManager().getInstallerPackageName(getPackageName());
    }
    private boolean isPlayV2() {
        try { return APP.equals(getPackageName()) && version(pkg()) == 2 && "com.android.vending".equals(installer()); }
        catch (Exception e) { return false; }
    }
    @SuppressWarnings("deprecation")
    private String identity() {
        try {
            PackageInfo p = pkg();
            Signature[] signers = Build.VERSION.SDK_INT >= 28 && p.signingInfo != null
                ? p.signingInfo.getApkContentsSigners() : p.signatures;
            TreeSet<String> hashes = new TreeSet<>();
            if (signers != null) for (Signature s : signers) hashes.add(ProofEnvelope.hexHash(s.toByteArray()));
            return "Package: " + p.packageName + "\nVersion: " + version(p) + " (" + p.versionName + ")\nInstaller: "
                + installer() + "\nCurrent APK signer SHA-256:\n" + String.join("\n", hashes);
        } catch (Exception e) { return "Installation identity unavailable."; }
    }
    private void select() {
        if (busy || !isPlayV2()) return;
        busy = true; attempt++; load.setEnabled(false);
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/json");
            startActivityForResult(i, OPEN);
        } catch (Exception e) { finishAttempt("Challenge selection unavailable."); }
    }
    private void finishAttempt(String message) {
        if (envelope != null) { Arrays.fill(envelope,(byte)0); envelope = null; }
        providerPending = false; busy = false; attempt++; load.setEnabled(isPlayV2()); status.setText(message);
    }
    private byte[] readBounded(InputStream stream, int cap) throws IOException {
        if (stream == null) throw new IOException("Missing input");
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) != -1;) {
                if (out.size() + n > cap) throw new IOException("Input exceeds bound");
                out.write(b, 0, n);
            }
            return out.toByteArray();
        }
    }
    private void request(byte[] raw) throws Exception {
        if (!isPlayV2()) throw new SecurityException("Local installation");
        JSONObject j = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        Set<String> fields = new HashSet<>();
        j.keys().forEachRemaining(fields::add);
        if (!fields.equals(new HashSet<>(Arrays.asList("kind","packageName","versionCode","projectNumber","id","issuedAt","expiresAt","receiverKey")))
                || !"MADDONO_INTEGRITY_CHALLENGE_V2".equals(j.getString("kind"))
                || !APP.equals(j.getString("packageName")) || !"2".equals(j.getString("versionCode"))
                || !Long.toString(PROJECT).equals(j.getString("projectNumber"))
                || !j.getString("id").matches("[0-9a-f]{64}")) throw new SecurityException("Challenge identity");
        long issued = j.getLong("issuedAt"), expires = j.getLong("expiresAt"), now = System.currentTimeMillis();
        if (issued <= 0 || now < issued-30000 || expires-issued != WINDOW || now > expires)
            throw new SecurityException("Challenge lifetime");
        RSAPublicKey receiver = ProofEnvelope.publicKey(j.getString("receiverKey"));
        String hash = ProofEnvelope.hexHash(raw);
        final int activeAttempt = attempt;
        providerPending = true;
        handler.postDelayed(() -> {
            if (activeAttempt == attempt && providerPending) finishAttempt("STOP: Play Integrity timed out. No verdict; review before retry.");
        }, 120000);
        status.setText("Preparing Play Integrity. Please wait…");
        StandardIntegrityManager manager = IntegrityManagerFactory.createStandard(getApplicationContext());
        manager.prepareIntegrityToken(PrepareIntegrityTokenRequest.builder().setCloudProjectNumber(PROJECT).build())
            .addOnSuccessListener(this, provider -> {
                if (isFinishing() || isDestroyed() || !busy || activeAttempt != attempt || !providerPending) return;
                if (System.currentTimeMillis() > expires) { finishAttempt("Challenge expired. Request a new challenge."); return; }
                status.setText("Requesting Play Integrity…");
                try { provider.request(StandardIntegrityTokenRequest.builder().setRequestHash(hash).build())
                    .addOnSuccessListener(this, response -> {
                        if (isFinishing() || isDestroyed() || !busy || activeAttempt != attempt || !providerPending) return;
                        try {
                            if (System.currentTimeMillis() > expires) throw new SecurityException();
                            envelope = ProofEnvelope.seal(response.token(), hash, receiver);
                            providerPending = false;
                            status.setText("Encrypted response ready. Save only to a local device folder; no verdict yet.");
                            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                            save.addCategory(Intent.CATEGORY_OPENABLE); save.setType("application/json");
                            save.putExtra(Intent.EXTRA_TITLE, "maddono-integrity-proof.json");
                            startActivityForResult(save, SAVE);
                        } catch (Exception e) { finishAttempt("STOP: encrypted export refused."); }
                    })
                    .addOnFailureListener(this, e -> { if (activeAttempt == attempt && providerPending) providerFailure(e); });
                } catch (Exception e) { finishAttempt("STOP: Play Integrity request refused."); }
            })
            .addOnFailureListener(this, e -> { if (activeAttempt == attempt && providerPending) providerFailure(e); });
    }
    private void providerFailure(Exception e) {
        String code = e instanceof StandardIntegrityException ? Integer.toString(((StandardIntegrityException)e).getErrorCode()) : "unknown";
        finishAttempt("STOP: Play Integrity request failed (code " + code + "). No verdict. Review before retry.");
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (!busy || (code != OPEN && code != SAVE)) return;
        if (result != RESULT_OK || data == null || data.getData() == null ||
            !"content".equals(data.getData().getScheme())) { finishAttempt("Cancelled. No verdict."); return; }
        try {
            if (code == OPEN) request(readBounded(getContentResolver().openInputStream(data.getData()),4096));
            else {
                if (envelope == null) throw new IOException("No response");
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    if (out == null) throw new IOException("No output");
                    out.write(envelope);
                }
                finishAttempt("Encrypted proof saved. Transfer it to the original private Cloud Shell session for verification. No verdict yet.");
            }
        } catch (Exception e) { finishAttempt("STOP: challenge or export refused. No verdict."); }
    }
    @Override protected void onDestroy() {
        if (envelope != null) Arrays.fill(envelope,(byte)0);
        envelope = null; busy = false; providerPending = false; handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
