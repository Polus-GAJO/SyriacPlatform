package org.syriacplatform.internaldiagnostic;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.TreeSet;

/** Public, local installation evidence only. No permission request, networking,
 * token, simulated verdict, receipt, library, account, or entitlement. */
public final class IdentityActivity extends Activity {
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.rgb(246, 240, 226));
        int margin = dp(24);
        column.setPadding(margin, margin, margin, margin);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                column.setPadding(margin + bars.left, margin + bars.top, margin + bars.right, margin + bars.bottom);
                return insets;
            });
        }
        scroll.setFillViewport(true);
        scroll.addView(column);
        add(column, "ܡܥܕܥܕܢܐ - M'ad'dono", 26, false);
        add(column, "Internal installation identity check", 18, false);
        add(column, "No content, download, purchase or restore is enabled.", 16, false);
        add(column, "Local evidence only — not a Play Integrity verdict.", 16, false);
        add(column, readIdentity(), 15, true);
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private void add(LinearLayout column, String value, int size, boolean selectable) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(Color.rgb(53, 40, 31));
        text.setPadding(0, 0, 0, dp(16));
        text.setTextIsSelectable(selectable);
        column.addView(text);
    }

    @SuppressWarnings("deprecation")
    private String readIdentity() {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo info = pm.getPackageInfo(getPackageName(),
                Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES);
            long version = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            String installer = Build.VERSION.SDK_INT >= 30
                ? pm.getInstallSourceInfo(getPackageName()).getInstallingPackageName()
                : pm.getInstallerPackageName(getPackageName());
            Signature[] signers = Build.VERSION.SDK_INT >= 28 && info.signingInfo != null
                ? info.signingInfo.getApkContentsSigners() : info.signatures;
            if (!"org.syriacplatform".equals(info.packageName) || signers == null || signers.length == 0)
                return "Installation identity unavailable.";
            TreeSet<String> digests = new TreeSet<>();
            for (Signature signature : signers) {
                byte[] bytes = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray());
                StringBuilder hex = new StringBuilder(64);
                for (byte b : bytes) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
                digests.add(hex.toString());
            }
            return "Package: " + info.packageName + "\nVersion code: " + version +
                "\nVersion: " + info.versionName + "\nInstaller: " + (installer == null ? "unknown" : installer) +
                "\n\nCurrent installed APK signer SHA-256:\n" + String.join("\n", digests);
        } catch (Exception e) {
            return "Installation identity unavailable. No authorization was attempted.";
        }
    }
}
