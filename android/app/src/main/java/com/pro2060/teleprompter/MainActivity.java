package com.pro2060.teleprompter;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;

import androidx.browser.customtabs.CustomTabsIntent;

public class MainActivity extends Activity {
    private static final String APP_URL = "https://pro2060.github.io/teleprompter-pro/";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CustomTabsIntent browserTab = new CustomTabsIntent.Builder()
                .setToolbarColor(Color.BLACK)
                .setShowTitle(false)
                .setUrlBarHidingEnabled(true)
                .build();
        browserTab.launchUrl(this, Uri.parse(APP_URL));
        finish();
    }
}

