package com.mehedy.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

public class MainActivity extends Activity {
    private static final String DEFAULT_URL = "https://aincradmod.com/getkey";
    private static final String SCRIPT_FILE = "0.js";

    private WebView web;
    private SharedPreferences prefs;
    private String pipefitterScript;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long pageGeneration = 0;
    private long injectedGeneration = -1;
    private String activePageUrl;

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
        } catch (IOException e) {
            pipefitterScript = null;
            Toast.makeText(this, "Automation script could not be loaded", Toast.LENGTH_LONG).show();
        }

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(view, request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(view, url);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageGeneration++;
                activePageUrl = url;
                final long generation = pageGeneration;

                // Begin checking as soon as Pipefitter navigation starts. Inject
                // when the DOM becomes interactive instead of waiting for the
                // page-finished callback, which may miss redirect timers.
                if (isPipefitterUrl(url) && hasPipefitterScript()) {
                    waitForDomAndInject(view, url, generation, 0);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // Fallback injection if DOM readiness polling did not complete.
                if (url != null && url.equals(activePageUrl)
                        && isPipefitterUrl(url) && hasPipefitterScript()) {
                    injectScriptOnce(view, url, pageGeneration);
                }
            }
        });

        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        bar.addView(makeButton("\u21BB", v -> web.reload()));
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

    private void waitForDomAndInject(WebView view, String url, long generation, int attempt) {
        if (generation != pageGeneration || injectedGeneration == generation
                || url == null || !url.equals(activePageUrl)
                || !isPipefitterUrl(url) || !hasPipefitterScript()) {
            return;
        }

        view.evaluateJavascript("(function(){return document.readyState;})()", value -> {
            if (generation != pageGeneration || injectedGeneration == generation) {
                return;
            }

            if ("\"interactive\"".equals(value) || "\"complete\"".equals(value)) {
                injectScriptOnce(view, url, generation);
            } else if (attempt < 60) {
                mainHandler.postDelayed(
                        () -> waitForDomAndInject(view, url, generation, attempt + 1),
                        100
                );
            }
        });
    }

    private void injectScriptOnce(WebView view, String url, long generation) {
        if (generation != pageGeneration || injectedGeneration == generation
                || url == null || !url.equals(activePageUrl)
                || !isPipefitterUrl(url) || !hasPipefitterScript()) {
            return;
        }

        injectedGeneration = generation;
        view.evaluateJavascript(pipefitterScript, null);
    }

    private String readAsset(String name) throws IOException {
        try (InputStream in = getAssets().open(name);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private boolean isPipefitterUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            String host = uri.getHost();
            return host != null && (host.equalsIgnoreCase("pipefitter.in")
                    || host.toLowerCase(java.util.Locale.US).endsWith(".pipefitter.in"));
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean handleUrl(WebView view, String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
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
                Intent intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                intent.setComponent(null);
                intent.setSelector(null);
                startActivity(intent);
            } catch (Exception e) {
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
        } catch (Exception e) {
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
                    CookieManager.getInstance().removeAllCookies(done -> web.loadUrl(DEFAULT_URL));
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

    // Three-finger touch opens the Change URL dialog.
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
                    String url = input.getText().toString().trim();
                    if (url.isEmpty()) return;
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        url = "https://" + url;
                    }
                    prefs.edit().putString("url", url).apply();
                    web.loadUrl(url);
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
