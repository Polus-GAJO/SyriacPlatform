package org.syriacplatform.commerce.fixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.text.InputType;
import android.text.InputFilter;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryPurchasesParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryProductDetailsResult;
import com.android.billingclient.api.UnfetchedProduct;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Second isolated fixture. Only the paired server may verify/acknowledge; synthetic file only. */
public final class InternalFixtureActivity extends Activity {
    private static final String PRODUCT_ID = BoundFixtureKey.PRODUCT;
    private static final String OLD_PRODUCT = "fixture_occasion_370";
    private static final String OPTION_ID = BoundFixtureKey.OPTION;
    private static final String PRODUCT_TYPE = BillingClient.ProductType.INAPP;
    private enum Action { CHECK, PRODUCT, INVENTORY, CHECKOUT, VERIFY }
    private enum Stage { CONNECT, PRODUCT, INVENTORY, PAIR, CONFIRM, CHECKOUT, VERIFY }
    private static final String NO_RIGHT = "\nNo new test right from this client observation. Not verified ownership.";
    private final Handler owner = new Handler(Looper.getMainLooper());
    private BillingClient active;
    private Runnable timeout;
    private Button check, product, inventory, checkout, verify, offline;
    private EditText pairing;
    private BoundFixtureClient bound;
    private BoundFixtureKey checkoutKey;
    private String checkoutPair;
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private boolean offlineBusy;
    private AlertDialog confirmation;
    private TextView status;
    private boolean permitted, foreground, resumed, closeFailed, checkoutBlocked;
    private Action action;
    private long attempt;
    private Stage stage;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        bound = new BoundFixtureClient(getApplicationContext());
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setText("SyriacPlatform Bound Test v4");
        title.setTextSize(24);
        status = new TextView(this);
        status.setTextSize(18);
        status.setTextIsSelectable(true);
        check = new Button(this);
        check.setText("Check Google Play connection");
        check.setOnClickListener(v -> begin(Action.CHECK));
        product = new Button(this);
        product.setText("Read test product and price");
        product.setOnClickListener(v -> begin(Action.PRODUCT));
        inventory = new Button(this);
        inventory.setText("Read test purchase state");
        inventory.setOnClickListener(v -> begin(Action.INVENTORY));
        checkout = new Button(this);
        checkout.setText("Open test checkout");
        checkout.setOnClickListener(v -> begin(Action.CHECKOUT));
        pairing = new EditText(this);
        pairing.setHint("Temporary pairing code");
        pairing.setSingleLine(true);
        pairing.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pairing.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        pairing.setSaveEnabled(false);
        verify = new Button(this);
        verify.setText("Verify and download test purchase");
        verify.setOnClickListener(v -> begin(Action.VERIFY));
        offline = new Button(this);
        offline.setText("Read downloaded test offline");
        offline.setOnClickListener(v -> readOffline());
        layout.addView(title);
        layout.addView(pairing);
        layout.addView(check);
        layout.addView(product);
        layout.addView(inventory);
        layout.addView(checkout);
        layout.addView(verify);
        layout.addView(offline);
        layout.addView(status);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
        permitted = isolated();
        checkoutBlocked = true;
        status.setText(permitted
            ? "Enter the temporary pairing code. Read test purchase state first. Use the approved license tester and mock payment instrument only. No real entitlement."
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
                && Arrays.asList(permissions).contains("android.permission.INTERNET");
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
        boolean enabled = permitted && foreground && resumed && !closeFailed && active == null && !offlineBusy;
        check.setEnabled(enabled);
        product.setEnabled(enabled);
        inventory.setEnabled(enabled);
        checkout.setEnabled(enabled && !checkoutBlocked);
        pairing.setEnabled(enabled);
        verify.setEnabled(enabled);
        offline.setEnabled(enabled);
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        updateButtons();
    }

    private boolean current(long id, Stage expected) {
        return id == attempt && active != null && stage == expected
            && (foreground || expected == Stage.CHECKOUT || expected == Stage.VERIFY);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        updateButtons();
    }

    @Override protected void onPause() {
        resumed = false;
        updateButtons();
        super.onPause();
    }

    private void armTimeout(long id, Stage expected, String message) {
        armTimeout(id, expected, message, 12000);
    }

    private void armTimeout(long id, Stage expected, String message, long millis) {
        if (timeout != null) owner.removeCallbacks(timeout);
        timeout = () -> {
            if (current(id, expected)) finishAttempt(id, message);
        };
        owner.postDelayed(timeout, millis);
    }

    private void begin(Action requested) {
        if (!foreground || !resumed || !permitted || closeFailed || active != null || offlineBusy) return;
        if (requested == Action.CHECKOUT && checkoutBlocked) return;
        if ((requested==Action.CHECKOUT || requested==Action.VERIFY)
                && !BoundFixtureKey.hex64(pairing.getText().toString())) {
            status.setText("Enter the 64-character temporary pairing code.");
            return;
        }
        if (requested != Action.CHECK && !installedFromPlay()) {
            status.setText("Operation refused: install the fixture from Google Play Internal testing.");
            return;
        }
        action = requested;
        check.setEnabled(false);
        product.setEnabled(false);
        inventory.setEnabled(false);
        checkout.setEnabled(false);
        pairing.setEnabled(false);
        verify.setEnabled(false);
        offline.setEnabled(false);
        status.setText("Checking Google Play connection...");
        final long id = ++attempt;
        stage = Stage.CONNECT;
        try {
            active = BillingClient.newBuilder(getApplicationContext())
                .setListener((result, purchases) -> owner.post(() -> onPurchaseUpdate(id, result, purchases)))
                .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts().build())
                .build();
            armTimeout(id, Stage.CONNECT, "Connection check timed out.");
            active.startConnection(new BillingClientStateListener() {
                @Override public void onBillingSetupFinished(BillingResult result) {
                    owner.post(() -> onSetup(id, result));
                }
                @Override public void onBillingServiceDisconnected() {
                    owner.post(() -> {
                        if (stage != Stage.VERIFY) finishAttempt(id, stage == Stage.CHECKOUT
                            ? "Play service disconnected. Checkout outcome unknown. Read test purchase state." + NO_RIGHT
                            : "Play service disconnected.");
                    });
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

    private void onSetup(long id, BillingResult result) {
        if (!current(id, Stage.CONNECT)) return;
        if (result == null || result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            finishAttempt(id, "Play setup unavailable or refused." + responseCode(result));
        } else if (action == Action.CHECK) {
            finishAttempt(id, "Play setup OK. Not a purchase or ownership check.");
        } else if (action == Action.INVENTORY || action == Action.CHECKOUT || action == Action.VERIFY) {
            readInventory(id);
        } else {
            readProduct(id);
        }
    }

    private void readInventory(long id) {
        stage = Stage.INVENTORY;
        status.setText("Reading Play purchase state (not verified ownership)...");
        try {
            armTimeout(id, Stage.INVENTORY, "Purchase state query timed out." + NO_RIGHT);
            QueryPurchasesParams request = QueryPurchasesParams.newBuilder()
                .setProductType(PRODUCT_TYPE).build();
            active.queryPurchasesAsync(request, (reply, purchases) ->
                owner.post(() -> onInventory(id, reply, purchases)));
        } catch (Exception ignored) {
            finishAttempt(id, "Purchase state query failed." + NO_RIGHT);
        }
    }

    private void onInventory(long id, BillingResult reply, List<Purchase> purchases) {
        if (!current(id, Stage.INVENTORY)) return;
        try {
            List<Purchase> target = selectTarget(purchases, true);
            boolean ok = reply != null && reply.getResponseCode() == BillingClient.BillingResponseCode.OK;
            boolean empty = ok && target != null && target.isEmpty();
            if (action == Action.VERIFY && ok && target != null && target.size()==1
                    && target.get(0).getPurchaseState()==Purchase.PurchaseState.PURCHASED) {
                checkoutBlocked = true;
                verifyPurchase(id,target.get(0),"RECHECK");
                return;
            }
            if (action == Action.CHECKOUT && empty && !bound.receiptPresent()) {
                readProduct(id);
                return;
            }
            if (empty && bound.receiptPresent()) {
                // Existing local test right is suspended on a successful empty Play read.
                // Never allow a second independent purchase in this one-source fixture.
                checkoutBlocked=true;
                bound.suspendMissing();
                finishAttempt(id,"No test purchase returned. Local test receipt suspended, not an authoritative revocation.");
                return;
            }
            if (action == Action.INVENTORY && empty) checkoutBlocked = false;
            else checkoutBlocked = true;
            String observed = describePurchases(reply, target, true);
            finishAttempt(id, action == Action.CHECKOUT
                ? "Checkout refused.\n" + observed : observed);
        } catch (Exception ignored) {
            checkoutBlocked = true;
            finishAttempt(id, "Unexpected purchase state." + NO_RIGHT);
        }
    }

    private void readProduct(long id) {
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

    private void onProduct(long id, BillingResult reply, QueryProductDetailsResult details) {
        if (!current(id, Stage.PRODUCT)) return;
        try {
            ProductRead result = inspectProduct(reply, details);
            if (action != Action.CHECKOUT || result.detail == null) {
                finishAttempt(id, result.message);
                return;
            }
            // Restrict checkout to the exact accepted Swiss fixture price,
            // never substitute this constant for the returned display price.
            if (!"CHF".equals(result.option.getPriceCurrencyCode())
                    || result.option.getPriceAmountMicros() != 1000000L
                    || !plainText(result.option.getOfferToken(), 8192)) {
                finishAttempt(id, "Checkout refused: unexpected currency, price or offer token." + NO_RIGHT);
                return;
            }
            prepareCheckout(id, result);
        } catch (Exception ignored) {
            finishAttempt(id, "Unexpected product details. No checkout accepted.");
        }
    }

    private static String responseCode(BillingResult result) {
        return result == null ? "" : " (response code " + result.getResponseCode() + ")";
    }

    // Display only the exact configured product/ordinary buy option with a positive price.
    // No fallback to a hardcoded price, tokens, SDK payloads, persistence or entitlement.
    static String describeProduct(BillingResult reply, QueryProductDetailsResult details) {
        return inspectProduct(reply, details).message;
    }

    private static final class ProductRead {
        final String message;
        final ProductDetails detail;
        final ProductDetails.OneTimePurchaseOfferDetails option;
        ProductRead(String message) { this(message, null, null); }
        ProductRead(String message, ProductDetails detail, ProductDetails.OneTimePurchaseOfferDetails option) {
            this.message = message;
            this.detail = detail;
            this.option = option;
        }
    }

    private static ProductRead inspectProduct(BillingResult reply, QueryProductDetailsResult details) {
        if (reply == null || reply.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            return new ProductRead("Product query unavailable or refused." + responseCode(reply));
        }
        if (details == null) return new ProductRead("No product details. No price accepted.");
        List<ProductDetails> fetched = details.getProductDetailsList();
        List<UnfetchedProduct> unfetched = details.getUnfetchedProductList();
        if (fetched == null || unfetched == null) return new ProductRead("Incomplete product reply. No price accepted.");
        if (fetched.isEmpty() && unfetched.size() == 1) {
            UnfetchedProduct item = unfetched.get(0);
            if (item != null && PRODUCT_ID.equals(item.getProductId())
                    && PRODUCT_TYPE.equals(item.getProductType())) {
                return new ProductRead("Test product unavailable (status code " + item.getStatusCode()
                    + "). No price accepted.");
            }
        }
        if (fetched.size() != 1 || !unfetched.isEmpty()) {
            return new ProductRead("Unexpected product count or unfetched product. No price accepted.");
        }
        ProductDetails detail = fetched.get(0);
        if (detail == null || !PRODUCT_ID.equals(detail.getProductId())
                || !PRODUCT_TYPE.equals(detail.getProductType())) {
            return new ProductRead("Unexpected product identity. No price accepted.");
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
            return new ProductRead("Expected one purchase option. No price accepted.");
        }
        if (option == null || !OPTION_ID.equals(option.getPurchaseOptionId())
                || (option.getOfferId() != null && !option.getOfferId().isEmpty())
                || option.getRentalDetails() != null || option.getPreorderDetails() != null
                || option.getDiscountDisplayInfo() != null || option.getFullPriceMicros() != null
                || option.getValidTimeWindow() != null) {
            return new ProductRead("Unexpected purchase option or offer. No price accepted.");
        }
        String name = detail.getName();
        String formatted = option.getFormattedPrice();
        String currency = option.getPriceCurrencyCode();
        long micros = option.getPriceAmountMicros();
        if (!plainText(name, 256) || !plainText(formatted, 128)
                || currency == null || !currency.matches("[A-Z]{3}") || micros <= 0) {
            return new ProductRead("Missing or invalid product name or price. No price accepted.");
        }
        return new ProductRead("Product details OK (read-only).\n"
            + "Product ID: " + PRODUCT_ID + "\n"
            + "Purchase option: " + OPTION_ID + "\n"
            + "Name: " + name + "\n"
            + "Play price: " + formatted + "\n"
            + "Currency: " + currency + "\n"
            + "Price micros: " + micros + "\n"
            + "No purchase or ownership check.", detail, option);
    }

    private void prepareCheckout(long id, ProductRead result) {
        stage=Stage.PAIR;
        String code=pairing.getText().toString();
        status.setText("Checking paired test server and private test object...");
        armTimeout(id, Stage.PAIR, "Pairing timed out. No purchase started.", 60000);
        NETWORK.execute(() -> {
            try {
                BoundFixtureKey key=BoundFixtureKey.open();
                BoundFixtureClient.challenge(code,key,true);
                owner.post(() -> {
                    if (!current(id,Stage.PAIR)) return;
                    checkoutKey=key;checkoutPair=code;
                    confirmCheckout(id,result);
                });
            } catch(Exception refused) {
                owner.post(() -> {if(current(id,Stage.PAIR))finishAttempt(id,"Test server or pairing refused. No purchase started.");});
            }
        });
    }

    private void confirmCheckout(long id, ProductRead result) {
        if (!foreground || !resumed || !installedFromPlay()) {
            finishAttempt(id, "Checkout refused: fixture not in foreground or not installed by Play." + NO_RIGHT);
            return;
        }
        stage = Stage.CONFIRM;
        status.setText("Review the test-only checkout confirmation.");
        armTimeout(id, Stage.CONFIRM, "Checkout confirmation expired. No purchase started.", 30000);
        confirmation = new AlertDialog.Builder(this)
            .setTitle("License tester only")
            .setMessage("Fixture: " + PRODUCT_ID + "\n"
                + "Play price: " + result.option.getFormattedPrice() + "\n\n"
                + "One approved test purchase only. Select Test card, always approves. "
                + "Check the account and test-purchase notice. Never choose a real payment method. "
                + "This app cannot tell whether Play will use a test instrument. "
                + "The paired server verifies test mode, then stores a test receipt before acknowledging and downloading one synthetic text object.")
            .setNegativeButton("Cancel", (d, w) ->
                finishAttempt(id, "Checkout canceled before launch."))
            .setPositiveButton("Open Play dialog", (d, w) ->
                launchCheckout(id, result))
            .create();
        confirmation.setOnCancelListener(d ->
            finishAttempt(id, "Checkout canceled before launch."));
        confirmation.show();
    }

    private void launchCheckout(long id, ProductRead result) {
        if (!current(id, Stage.CONFIRM)) return;
        if (!resumed || !foreground || !installedFromPlay() || checkoutKey==null || checkoutPair==null) {
            finishAttempt(id, "Checkout refused: not ready in foreground." + NO_RIGHT);
            return;
        }
        confirmation = null;
        stage = Stage.CHECKOUT;
        checkoutBlocked = true; // Require an explicit empty inventory read before another checkout.
        status.setText("Play checkout requested. Confirm test notice and test card only.");
        try {
            BillingFlowParams.ProductDetailsParams item =
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(result.detail)
                    .setOfferToken(result.option.getOfferToken())
                    .build();
            BillingFlowParams request = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(item))
                .setObfuscatedAccountId(checkoutKey.correlation).build();
            armTimeout(id, Stage.CHECKOUT,
                "No checkout result received. Outcome unknown. Read test purchase state." + NO_RIGHT, 180000);
            BillingResult launched = active.launchBillingFlow(this, request);
            if (launched == null || launched.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                finishAttempt(id, "Play checkout launch not confirmed." + responseCode(launched)
                    + "\nRead test purchase state." + NO_RIGHT);
            }
        } catch (Exception ignored) {
            finishAttempt(id, "Checkout launch failed or outcome unknown. Read test purchase state." + NO_RIGHT);
        }
    }

    private void onPurchaseUpdate(long id, BillingResult reply, List<Purchase> purchases) {
        if (!current(id, Stage.CHECKOUT)) return;
        String observed;
        try {
            if (reply != null && reply.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED
                    && (purchases == null || purchases.isEmpty())) {
                observed = "Play checkout canceled (USER_CANCELED)." + NO_RIGHT;
            } else {
                List<Purchase> target=selectTarget(purchases,false);
                if (reply!=null && reply.getResponseCode()==BillingClient.BillingResponseCode.OK
                        && target!=null && target.size()==1 && target.get(0).getPurchaseState()==Purchase.PurchaseState.PURCHASED) {
                    verifyPurchase(id,target.get(0),"CLAIM");
                    return;
                }
                observed = describePurchases(reply, target, false);
            }
        } catch (Exception ignored) {
            observed = "Unexpected checkout callback. Outcome unknown." + NO_RIGHT;
        }
        finishAttempt(id, observed + "\nRead test purchase state before another checkout.");
    }

    // Inventory may include ONLY the one known old test SKU, which is ignored.
    // A callback never ignores another SKU. No mixed-cart, duplicates or quantity >1.
    @SuppressWarnings("deprecation")
    private static List<Purchase> selectTarget(List<Purchase> purchases,boolean inventory) {
        if(purchases==null)return null;
        List<Purchase> selected=new ArrayList<>();
        boolean old=false;
        for(Purchase item:purchases) {
            if(item==null || !BoundFixtureKey.PACKAGE.equals(item.getPackageName()) || item.getQuantity()!=1)return null;
            if(Collections.singletonList(PRODUCT_ID).equals(item.getProducts())) {
                if(!selected.isEmpty())return null;
                selected.add(item);
            } else if(inventory&&!old&&Collections.singletonList(OLD_PRODUCT).equals(item.getProducts()))old=true;
            else return null;
        }
        return selected;
    }

    private void verifyPurchase(long id,Purchase purchase,String operation) {
        stage=Stage.VERIFY;
        String code=checkoutPair!=null?checkoutPair:pairing.getText().toString();
        final String token=purchase.getPurchaseToken();
        status.setText("Verifying test purchase on server. Please wait...");
        armTimeout(id,Stage.VERIFY,"Server result unknown. Do not buy again; use Verify and download.",420000);
        NETWORK.execute(() -> {
            String outcome;
            try {
                BoundFixtureKey key=BoundFixtureKey.open();
                outcome=bound.verifyAndDownload(code,key,token,operation);
            } catch(Exception refused) {
                outcome="Test verification or download not confirmed. No new local right saved. Read test purchase state and retry Verify, not checkout.";
            }
            final String message=outcome;
            owner.post(() -> {if(current(id,Stage.VERIFY))finishAttempt(id,message);});
        });
    }

    private void readOffline() {
        if(active!=null||offlineBusy||!permitted)return;
        offlineBusy=true;updateButtons();
        NETWORK.execute(() -> {
            String outcome;
            try { outcome=bound.offline(BoundFixtureKey.open()); }
            catch(Exception unavailable) {outcome="No valid offline test receipt for this installation.";}
            final String message=outcome;
            owner.post(() -> {
                if(isDestroyed())return;
                offlineBusy=false;status.setText(message);updateButtons();
            });
        });
    }

    // Strict display-only observation. No token, order ID, raw JSON, logs, persistence
    // or assertion of account identity/test mode. Empty inventory is not authority.
    @SuppressWarnings("deprecation")
    static String describePurchases(BillingResult reply, List<Purchase> purchases, boolean inventory) {
        String prefix = inventory ? "Play inventory: " : "Play checkout callback: ";
        if (reply == null || reply.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            return prefix + "not confirmed." + responseCode(reply) + NO_RIGHT;
        }
        if (purchases == null) return prefix + "missing result." + NO_RIGHT;
        if (purchases.isEmpty()) return prefix
            + (inventory ? "no purchase returned." : "no purchase returned; outcome unknown.") + NO_RIGHT;
        if (purchases.size() != 1) return prefix + "unexpected purchase count." + NO_RIGHT;
        Purchase item = purchases.get(0);
        if (item == null || !"org.syriacplatform.commerce.fixture".equals(item.getPackageName())
                || !Collections.singletonList(PRODUCT_ID).equals(item.getProducts())
                || item.getQuantity() != 1) {
            return prefix + "unexpected purchase identity or quantity." + NO_RIGHT;
        }
        int state = item.getPurchaseState();
        if (state == Purchase.PurchaseState.PENDING && !item.isAcknowledged()) {
            return prefix + "PENDING (payment not completed)." + NO_RIGHT;
        }
        if (state == Purchase.PurchaseState.PURCHASED) {
            return prefix + "PURCHASED (client observation only).\nAcknowledged: "
                + (item.isAcknowledged() ? "yes" : "no") + NO_RIGHT;
        }
        return prefix + "unexpected purchase state." + NO_RIGHT;
    }

    private static boolean plainText(String value, int maxLength) {
        if (value == null || value.length() > maxLength || value.trim().isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) return false;
        }
        return true;
    }

    private void finishAttempt(long id, String message) {
        if (id != attempt || active == null || (!foreground && stage != Stage.CHECKOUT && stage != Stage.VERIFY)) return;
        retire();
        status.setText(closeFailed ? "Play close failed. Restart fixture." : message + "\nConnection closed.");
        updateButtons();
    }

    private void retire() {
        ++attempt;
        stage = null;
        action = null;
        checkoutKey=null;checkoutPair=null;
        AlertDialog dialog = confirmation;
        confirmation = null;
        if (dialog != null) {
            try { dialog.dismiss(); }
            catch (Exception ignored) { /* Activity may already be destroyed. */ }
        }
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
        resumed = false;
        // Play checkout can cover this Activity. Keep the one bounded connection
        // until a result, timeout or destruction, not until the next onStop.
        if (active != null && (stage == Stage.CHECKOUT || stage == Stage.VERIFY)) {
            updateButtons();
            super.onStop();
            return;
        }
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
        resumed = false;
        retire();
        owner.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}

