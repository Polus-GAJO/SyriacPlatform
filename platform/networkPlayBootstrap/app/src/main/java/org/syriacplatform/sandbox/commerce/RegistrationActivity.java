package org.syriacplatform.sandbox.commerce;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/** First internal release only; no network, purchase, or library operations. */
public final class RegistrationActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        text.setPadding(padding, padding, padding, padding);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(20);
        text.setText("Syriac Commerce Network Test\n\nInternal registration only.\nNo checkout or downloads.\nInstall the separate internal app sharing test APK to run the exercise.");
        setContentView(text);
    }
}
