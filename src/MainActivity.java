package com.mehedy.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import android.widget.EditText;

public class MainActivity extends Activity {
    private static final String DEFAULT_URL = "https://pipefitter.in/";
    private WebView web;
    private SharedPreferences prefs;
    private String automationScript;
    private boolean injectedForCurrentLoad = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getPreferences(MODE_PRIVATE);
        String crash = prefs.getString("crash", null);
        if (crash != null) {
            prefs.edit().remove("crash").apply();
            new AlertDialog.Builder(this).setTitle("Last crash").setMessage(crash)
                    .setPositiveButton("OK", null).show();
        }
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            prefs.edit().putString("crash", android.util.Log.getStackTraceString(e)).commit();
            old.uncaughtException(t, e);
        });
        try {
            automationScript = readAsset("0.js");
        } catch (Exception e) {
            Log.e("MehedyBrowser", "Unable to load automation script", e);
            automationScript = null;
        }
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                // A fresh document load gets one content-script execution, like the CRX.
                injectedForCurrentLoad = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // WebView's evaluateJavascript runs in the page's MAIN JavaScript world.
                // Match the CRX's document_idle timing and host permissions.
                if (injectedForCurrentLoad || !url.equals(view.getUrl()) || !isPipefitterUrl(url)) {
                    return;
                }
                if (automationScript == null || automationScript.isEmpty()) {
                    Log.e("MehedyBrowser", "Automation script is missing from assets/0.js");
                    return;
                }
                injectedForCurrentLoad = true;
                view.evaluateJavascript(automationScript, result ->
                        Log.d("MehedyBrowser", "Pipefitter automation injected"));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }

            private boolean handleUrl(String url) {
                android.net.Uri uri = android.net.Uri.parse(url);
                String host = uri.getHost();
                boolean isWeb = url.startsWith("http://") || url.startsWith("https://");
                if (isWeb && !"t.me".equals(host) && !"telegram.me".equals(host)) return false;
                try {
                    android.content.Intent i;
                    if (url.startsWith("intent:")) {
                        i = android.content.Intent.parseUri(url, android.content.Intent.URI_INTENT_SCHEME);
                        i.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
                        i.setComponent(null);
                        i.setSelector(null);
                    } else {
                        i = new android.content.Intent(android.content.Intent.ACTION_VIEW, uri);
                    }
                    startActivity(i);
                } catch (Exception e) {
                    android.widget.Toast.makeText(MainActivity.this, "App not found",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.addView(makeButton("\u21BB", v -> web.reload()));
        bar.addView(makeButton("Clear", v -> confirmClear()));

        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(web);
        root.addView(bar, new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.END));
        setContentView(root);
        web.loadUrl(prefs.getString("url", DEFAULT_URL));
    }


    private boolean isPipefitterUrl(String url) {
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || scheme == null) return false;
            host = host.toLowerCase(java.util.Locale.ROOT);
            boolean allowedScheme = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            return allowedScheme && ("pipefitter.in".equals(host) || host.endsWith(".pipefitter.in"));
        } catch (Exception ignored) {
            return false;
        }
    }

    private String readAsset(String name) throws Exception {
        try (InputStream in = getAssets().open(name);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private android.widget.Button makeButton(String text, android.view.View.OnClickListener action) {
        android.widget.Button b = new android.widget.Button(this);
        b.setText(text);
        b.setAlpha(0.7f);
        b.setOnClickListener(action);
        return b;
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
            .setTitle("Clear storage?")
            .setMessage("Login and saved site data will be removed.")
            .setPositiveButton("Clear", (d, w) -> {
                android.webkit.WebStorage.getInstance().deleteAllData();
                web.clearCache(true);
                web.clearHistory();
                android.webkit.CookieManager.getInstance().removeAllCookies(
                        done -> web.loadUrl(prefs.getString("url", DEFAULT_URL)));
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private boolean leftApp = false;

    @Override
    protected void onStop() {
        super.onStop();
        leftApp = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (leftApp) {
            leftApp = false;
            web.reload();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    // Three-finger touch opens the Change URL box
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_DOWN
                && e.getPointerCount() == 3) {
            showUrlDialog();
        }
        return super.dispatchTouchEvent(e);
    }

    private void showUrlDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(prefs.getString("url", DEFAULT_URL));
        new AlertDialog.Builder(this)
            .setTitle("Change URL")
            .setView(input)
            .setPositiveButton("OK", (d, w) -> {
                String url = input.getText().toString().trim();
                if (url.isEmpty()) return;
                if (!url.startsWith("http")) url = "https://" + url;
                prefs.edit().putString("url", url).apply();
                web.loadUrl(url);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
