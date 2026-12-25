package com.mehedy.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String DEFAULT_URL = "https://aincradmod.com/getkey";
    private static final String SCRIPT_FILE = "0.js";
    private static final int MAX_PIPEFITTER_RUNS = 3;

    private WebView web;
    private SharedPreferences prefs;
    private String pipefitterScript;
    private long pageGeneration = 0;
    private long injectedGeneration = -1;
    private String activePageUrl;
    private int pipefitterRuns = 0;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getPreferences(MODE_PRIVATE);

        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            prefs.edit().putString("crash", android.util.Log.getStackTraceString(error)).commit();
            if (old != null) old.uncaughtException(thread, error);
        });

        String previousCrash = prefs.getString("crash", null);
        if (previousCrash != null) {
            prefs.edit().remove("crash").apply();
            new AlertDialog.Builder(this)
                    .setTitle("Last crash")
                    .setMessage(previousCrash)
                    .setPositiveButton("OK", null)
                    .show();
        }

        try {
            pipefitterScript = readAsset(SCRIPT_FILE);
        } catch (IOException error) {
            pipefitterScript = null;
            Toast.makeText(this, "Automation script could not be loaded", Toast.LENGTH_LONG).show();
            android.util.Log.e("MehedyBrowser", "Could not read assets/0.js", error);
        }

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);

        // Keep cookies and web storage in this same WebView session while the
        // GetKey page and Pipefitter pages navigate between their own origins.
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageGeneration++;
                activePageUrl = url;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);

                // Match the supplied Chrome extension's document_idle timing.
                // Inject only into the top-level Pipefitter document, once per
                // document, and stop after the three intended page runs.
                if (url == null || !url.equals(view.getUrl())
                        || !url.equals(activePageUrl)
                        || !isPipefitterUrl(url)
                        || !hasPipefitterScript()
                        || injectedGeneration == pageGeneration
                        || pipefitterRuns >= MAX_PIPEFITTER_RUNS) {
                    return;
                }

                final long generation = pageGeneration;
                injectedGeneration = generation;
                pipefitterRuns++;
                view.evaluateJavascript(pipefitterScript, result ->
                        android.util.Log.d("MehedyBrowser", "Pipefitter script executed for page "
                                + pipefitterRuns + " of " + MAX_PIPEFITTER_RUNS));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (android.os.Build.VERSION.SDK_INT >= 24 && !request.isForMainFrame()) {
                    return false;
                }
                return handleUrl(request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }
        });

        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        bar.addView(makeButton("\u21BB", v -> reloadCurrentPage()));
        bar.addView(makeButton("Clear", v -> confirmClear()));

        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(web, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(bar, new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.END));
        setContentView(root);

        String startUrl = prefs.getString("url", DEFAULT_URL);
        if (startUrl == null || startUrl.trim().isEmpty()) startUrl = DEFAULT_URL;
        web.loadUrl(startUrl);
    }

    private boolean hasPipefitterScript() {
        return pipefitterScript != null && !pipefitterScript.trim().isEmpty();
    }

    private String readAsset(String name) throws IOException {
        try (InputStream input = getAssets().open(name);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private boolean isPipefitterUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return false;
            boolean webScheme = "http".equalsIgnoreCase(scheme)
                    || "https".equalsIgnoreCase(scheme);
            host = host.toLowerCase(Locale.ROOT);
            boolean allowedHost = "pipefitter.in".equals(host)
                    || host.endsWith(".pipefitter.in");
            return webScheme && allowedHost;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isGetKeyUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "aincradmod.com".equalsIgnoreCase(uri.getHost())
                    && "/getkey".equals(uri.getPath());
        } catch (Exception ignored) {
            return false;
        }
    }

    private void reloadCurrentPage() {
        if (web == null) return;
        // A deliberate reload of GetKey starts a fresh three-page run.
        if (isGetKeyUrl(web.getUrl())) {
            pipefitterRuns = 0;
            injectedGeneration = -1;
        }
        web.reload();
    }

    private boolean handleUrl(String value) {
        if (value == null) return false;
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        String host = uri.getHost();

        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            if ("t.me".equalsIgnoreCase(host) || "telegram.me".equalsIgnoreCase(host)) {
                openExternal(uri);
                return true;
            }
            return false;
        }

        if ("intent".equalsIgnoreCase(scheme)) {
            try {
                Intent intent = Intent.parseUri(value, Intent.URI_INTENT_SCHEME);
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                intent.setComponent(null);
                intent.setSelector(null);
                startActivity(intent);
            } catch (Exception error) {
                Toast.makeText(this, "Required app not found", Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        openExternal(uri);
        return true;
    }

    private void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception error) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
        }
    }

    private android.widget.Button makeButton(String text, android.view.View.OnClickListener action) {
        android.widget.Button button = new android.widget.Button(this);
        button.setText(text);
        button.setAlpha(0.7f);
        button.setOnClickListener(action);
        return button;
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Clear storage?")
                .setMessage("Login, cookies and saved site data will be removed.")
                .setPositiveButton("Clear", (dialog, which) -> {
                    android.webkit.WebStorage.getInstance().deleteAllData();
                    web.clearCache(true);
                    web.clearHistory();
                    CookieManager.getInstance().removeAllCookies(done -> {
                        pipefitterRuns = 0;
                        injectedGeneration = -1;
                        web.loadUrl(DEFAULT_URL);
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                            | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_DOWN
                && event.getPointerCount() == 3) {
            showUrlDialog();
        }
        return super.dispatchTouchEvent(event);
    }

    private void showUrlDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(prefs.getString("url", DEFAULT_URL));
        new AlertDialog.Builder(this)
                .setTitle("Change URL")
                .setView(input)
                .setPositiveButton("OK", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) return;
                    if (!value.startsWith("http://") && !value.startsWith("https://")) {
                        value = "https://" + value;
                    }
                    prefs.edit().putString("url", value).apply();
                    if (isGetKeyUrl(value)) {
                        pipefitterRuns = 0;
                        injectedGeneration = -1;
                    }
                    web.loadUrl(value);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
