package org.syriacplatform.commerce.fixture;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import java.util.Arrays;

/** User-requested setup/close check only. No query, purchase, content or authority. */
public final class InternalFixtureActivity extends Activity {
    private final Handler owner = new Handler(Looper.getMainLooper());
    private BillingClient active;
    private Runnable timeout;
    private Button check;
    private TextView status;
    private boolean permitted, foreground, closeFailed;
    private long attempt;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setText("SyriacPlatform Commerce Test");
        title.setTextSize(24);
        status = new TextView(this);
        status.setTextSize(18);
        check = new Button(this);
        check.setText("Check Google Play connection");
        check.setOnClickListener(v -> begin());
        layout.addView(title);
        layout.addView(status);
        layout.addView(check);
        setContentView(layout);
        permitted = isolated();
        status.setText(permitted
            ? "Internal diagnostic only. No purchases, content or ownership."
            : "Fixture isolation check failed.");
        check.setEnabled(false);
    }

    @SuppressWarnings("deprecation")
    private boolean isolated() {
        try {
            int flags = getApplicationInfo().flags;
            String[] permissions = getPackageManager().getPackageInfo(
                getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
            return "org.syriacplatform.commerce.fixture".equals(getPackageName())
                && (flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                && (flags & ApplicationInfo.FLAG_ALLOW_BACKUP) == 0
                && permissions != null
                && Arrays.asList(permissions).contains("com.android.vending.BILLING")
                && !Arrays.asList(permissions).contains("android.permission.INTERNET");
        } catch (Exception ignored) { return false; }
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        check.setEnabled(permitted && !closeFailed && active == null);
    }

    private void begin() {
        if (!foreground || !permitted || closeFailed || active != null) return;
        check.setEnabled(false);
        status.setText("Checking...");
        final long current = ++attempt;
        try {
            active = BillingClient.newBuilder(getApplicationContext())
                .setListener((result, purchases) -> { /* Ignore every update. */ })
                .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts().build())
                .build();
            timeout = () -> finishAttempt(current, "Connection check timed out.");
            owner.postDelayed(timeout, 12000);
            active.startConnection(new BillingClientStateListener() {
                @Override public void onBillingSetupFinished(BillingResult result) {
                    final boolean ok = result.getResponseCode() == BillingClient.BillingResponseCode.OK;
                    owner.post(() -> finishAttempt(current, ok
                        ? "Play setup OK. Not a purchase or ownership check."
                        : "Play setup unavailable or refused."));
                }
                @Override public void onBillingServiceDisconnected() {
                    owner.post(() -> finishAttempt(current, "Play service disconnected."));
                }
            });
        } catch (Exception ignored) {
            if (active != null) finishAttempt(current, "Connection check failed.");
            else {
                retire();
                status.setText("Connection check failed.");
                check.setEnabled(foreground && permitted && !closeFailed);
            }
        }
    }

    private void finishAttempt(long current, String message) {
        if (!foreground || current != attempt || active == null) return;
        retire();
        status.setText(closeFailed ? "Play close failed. Restart fixture." : message + " Connection closed.");
        check.setEnabled(permitted && foreground && !closeFailed);
    }

    private void retire() {
        ++attempt;
        if (timeout != null) owner.removeCallbacks(timeout);
        timeout = null;
        BillingClient client = active;
        active = null;
        if (client != null) {
            try { client.endConnection(); }
            catch (Exception ignored) { closeFailed = true; }
        }
    }

    @Override protected void onStop() {
        foreground = false;
        boolean interrupted = active != null;
        retire();
        owner.removeCallbacksAndMessages(null);
        check.setEnabled(false);
        if (closeFailed) status.setText("Play close failed. Restart fixture.");
        else if (interrupted) status.setText("Connection check stopped.");
        super.onStop();
    }
    @Override protected void onDestroy() {
        foreground = false;
        retire();
        owner.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
