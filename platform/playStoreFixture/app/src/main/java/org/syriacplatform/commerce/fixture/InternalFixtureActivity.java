package org.syriacplatform.commerce.fixture;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryProductDetailsResult;
import com.android.billingclient.api.UnfetchedProduct;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Explicit foreground setup/close or one configured product read. No purchase or authority. */
public final class InternalFixtureActivity extends Activity {
    private static final String PRODUCT_ID = "fixture_occasion_370";
    private static final String OPTION_ID = "fixture-buy";
    private static final String PRODUCT_TYPE = BillingClient.ProductType.INAPP;
    private enum Stage { CONNECT, PRODUCT }
    private final Handler owner = new Handler(Looper.getMainLooper());
    private BillingClient active;
    private Runnable timeout;
    private Button check, product;
    private TextView status;
    private boolean permitted, foreground, closeFailed;
    private long attempt;
    private Stage stage;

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
        status.setTextIsSelectable(true);
        check = new Button(this);
        check.setText("Check Google Play connection");
        check.setOnClickListener(v -> begin(false));
        product = new Button(this);
        product.setText("Read test product and price");
        product.setOnClickListener(v -> begin(true));
        layout.addView(title);
        layout.addView(check);
        layout.addView(product);
        layout.addView(status);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
        permitted = isolated();
        status.setText(permitted
            ? "Internal diagnostic only. No purchases, content or ownership."
            : "Fixture isolation check failed.");
        updateButtons();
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

    // Installer attribution is an additional diagnostic gate, not purchase verification.
    @SuppressWarnings("deprecation")
    private boolean installedFromPlay() {
        try {
            return "com.android.vending".equals(
                getPackageManager().getInstallerPackageName(getPackageName()));
        } catch (Exception ignored) { return false; }
    }

    private void updateButtons() {
        boolean enabled = permitted && foreground && !closeFailed && active == null;
        check.setEnabled(enabled);
        product.setEnabled(enabled);
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        updateButtons();
    }

    private boolean current(long id, Stage expected) {
        return foreground && id == attempt && active != null && stage == expected;
    }

    private void armTimeout(long id, Stage expected, String message) {
        if (timeout != null) owner.removeCallbacks(timeout);
        timeout = () -> {
            if (current(id, expected)) finishAttempt(id, message);
        };
        owner.postDelayed(timeout, 12000);
    }

    private void begin(boolean readProduct) {
        if (!foreground || !permitted || closeFailed || active != null) return;
        if (readProduct && !installedFromPlay()) {
            status.setText("Product read refused: install the fixture from Google Play Internal testing.");
            return;
        }
        check.setEnabled(false);
        product.setEnabled(false);
        status.setText("Checking Google Play connection...");
        final long id = ++attempt;
        stage = Stage.CONNECT;
        try {
            active = BillingClient.newBuilder(getApplicationContext())
                .setListener((result, purchases) -> { /* Ignore every purchase update. */ })
                .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts().build())
                .build();
            armTimeout(id, Stage.CONNECT, "Connection check timed out.");
            active.startConnection(new BillingClientStateListener() {
                @Override public void onBillingSetupFinished(BillingResult result) {
                    owner.post(() -> onSetup(id, readProduct, result));
                }
                @Override public void onBillingServiceDisconnected() {
                    owner.post(() -> finishAttempt(id, "Play service disconnected."));
                }
            });
        } catch (Exception ignored) {
            if (active != null) finishAttempt(id, "Connection check failed.");
            else {
                retire();
                status.setText("Connection check failed.");
                updateButtons();
            }
        }
    }

    private void onSetup(long id, boolean readProduct, BillingResult result) {
        if (!current(id, Stage.CONNECT)) return;
        if (result == null || result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            finishAttempt(id, "Play setup unavailable or refused." + responseCode(result));
        } else if (!readProduct) {
            finishAttempt(id, "Play setup OK. Not a purchase or ownership check.");
        } else {
            stage = Stage.PRODUCT;
            status.setText("Play setup OK. Reading configured test product...");
            try {
                armTimeout(id, Stage.PRODUCT, "Product details query timed out.");
                QueryProductDetailsParams request = QueryProductDetailsParams.newBuilder()
                    .setProductList(Collections.singletonList(
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(PRODUCT_ID).setProductType(PRODUCT_TYPE).build()))
                    .build();
                active.queryProductDetailsAsync(request, (reply, details) ->
                    owner.post(() -> onProduct(id, reply, details)));
            } catch (Exception ignored) {
                finishAttempt(id, "Product details query failed.");
            }
        }
    }

    private void onProduct(long id, BillingResult reply, QueryProductDetailsResult details) {
        if (!current(id, Stage.PRODUCT)) return;
        String message;
        try {
            message = describeProduct(reply, details);
        } catch (Exception ignored) {
            message = "Unexpected product details. No price accepted.";
        }
        finishAttempt(id, message);
    }

    private static String responseCode(BillingResult result) {
        return result == null ? "" : " (response code " + result.getResponseCode() + ")";
    }

    // Display only the exact configured product/ordinary buy option with a positive price.
    // No fallback to a hardcoded price, tokens, SDK payloads, persistence or entitlement.
    static String describeProduct(BillingResult reply, QueryProductDetailsResult details) {
        if (reply == null || reply.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            return "Product query unavailable or refused." + responseCode(reply);
        }
        if (details == null) return "No product details. No price accepted.";
        List<ProductDetails> fetched = details.getProductDetailsList();
        List<UnfetchedProduct> unfetched = details.getUnfetchedProductList();
        if (fetched == null || unfetched == null) return "Incomplete product reply. No price accepted.";
        if (fetched.isEmpty() && unfetched.size() == 1) {
            UnfetchedProduct item = unfetched.get(0);
            if (item != null && PRODUCT_ID.equals(item.getProductId())
                    && PRODUCT_TYPE.equals(item.getProductType())) {
                return "Test product unavailable (status code " + item.getStatusCode()
                    + "). No price accepted.";
            }
        }
        if (fetched.size() != 1 || !unfetched.isEmpty()) {
            return "Unexpected product count or unfetched product. No price accepted.";
        }
        ProductDetails detail = fetched.get(0);
        if (detail == null || !PRODUCT_ID.equals(detail.getProductId())
                || !PRODUCT_TYPE.equals(detail.getProductType())) {
            return "Unexpected product identity. No price accepted.";
        }
        List<ProductDetails.OneTimePurchaseOfferDetails> options =
            detail.getOneTimePurchaseOfferDetailsList();
        ProductDetails.OneTimePurchaseOfferDetails option;
        if (options == null) {
            // Some single-option replies expose only the backward-compatible option.
            // It must pass exactly the same checks, including its purchase option ID.
            option = detail.getOneTimePurchaseOfferDetails();
        } else if (options.size() == 1) {
            option = options.get(0);
        } else {
            return "Expected one purchase option. No price accepted.";
        }
        if (option == null || !OPTION_ID.equals(option.getPurchaseOptionId())
                || (option.getOfferId() != null && !option.getOfferId().isEmpty())
                || option.getRentalDetails() != null || option.getPreorderDetails() != null
                || option.getDiscountDisplayInfo() != null || option.getFullPriceMicros() != null
                || option.getValidTimeWindow() != null) {
            return "Unexpected purchase option or offer. No price accepted.";
        }
        String name = detail.getName();
        String formatted = option.getFormattedPrice();
        String currency = option.getPriceCurrencyCode();
        long micros = option.getPriceAmountMicros();
        if (!plainText(name, 256) || !plainText(formatted, 128)
                || currency == null || !currency.matches("[A-Z]{3}") || micros <= 0) {
            return "Missing or invalid product name or price. No price accepted.";
        }
        return "Product details OK (read-only).\n"
            + "Product ID: " + PRODUCT_ID + "\n"
            + "Purchase option: " + OPTION_ID + "\n"
            + "Name: " + name + "\n"
            + "Play price: " + formatted + "\n"
            + "Currency: " + currency + "\n"
            + "Price micros: " + micros + "\n"
            + "No purchase or ownership check.";
    }

    private static boolean plainText(String value, int maxLength) {
        if (value == null || value.length() > maxLength || value.trim().isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) return false;
        }
        return true;
    }

    private void finishAttempt(long id, String message) {
        if (!foreground || id != attempt || active == null) return;
        retire();
        status.setText(closeFailed ? "Play close failed. Restart fixture." : message + "\nConnection closed.");
        updateButtons();
    }

    private void retire() {
        ++attempt;
        stage = null;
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
        updateButtons();
        if (closeFailed) status.setText("Play close failed. Restart fixture.");
        else if (interrupted) status.setText("Diagnostic stopped.");
        super.onStop();
    }
    @Override protected void onDestroy() {
        foreground = false;
        retire();
        owner.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
