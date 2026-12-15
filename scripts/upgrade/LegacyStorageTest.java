package com.aureus.moneytracking;

import static org.junit.Assert.fail;

import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class LegacyStorageTest {
    @Test
    public void seed() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            awaitStorage(app, true);
            // Only the old app writes the mirrors. Require it to hydrate and persist the seed.
            app.onActivity(activity -> activity.getBridge().getWebView().reload());
            awaitStorage(app, false);
            // WebView batches localStorage commits. The separate cold launch proves durability.
            SystemClock.sleep(6000);
        }
    }

    @Test
    public void verifyColdStart() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            awaitStorage(app, false);
        }
    }

    private void awaitStorage(ActivityScenario<MainActivity> app, boolean seed) throws Exception {
        String fixture;
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("legacy-storage.json")) {
            fixture = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        String script = String.format("""
            (() => {
              if (location.origin !== 'https://localhost' || !document.querySelector('#root main')) return false;
              const { initial, expected } = %s;
              const matches = values => Object.entries(values).every(([key, value]) => localStorage.getItem(key) === value);
              if (%b) {
                if (!matches(initial) || localStorage.length !== 4 || !localStorage.getItem('theme')) return false;
                for (const key of ['aureusLedgerV6', 'theme', 'transactionTableFilter']) {
                  localStorage.setItem(key, expected[key]);
                }
                return true;
              }
              return matches(expected) && document.documentElement.classList.contains(expected.theme)
                && document.querySelector('#root main').textContent.includes('Kopi & Roti');
            })()
            """, fixture, seed);
        long deadline = SystemClock.elapsedRealtime() + 45000;
        do {
            CompletableFuture<String> result = new CompletableFuture<>();
            app.onActivity(activity -> activity.getBridge().getWebView().evaluateJavascript(script, result::complete));
            if ("true".equals(result.get(10, TimeUnit.SECONDS))) return;
            SystemClock.sleep(200);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail(seed ? "Expected a fresh v2.5.6 WebView" : "Legacy ledger, mirrors, theme or category did not match");
    }
}
