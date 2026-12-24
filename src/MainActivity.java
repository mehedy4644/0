package com.test.v1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;

public class MainActivity extends Activity {
    private static final String DEFAULT_URL = "https://www.example.com";
    private WebView web;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getPreferences(MODE_PRIVATE);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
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
        setContentView(web);
        web.loadUrl(prefs.getString("url", DEFAULT_URL));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Change URL");
        menu.add(0, 2, 0, "Reload");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 2) {
            web.reload();
            return true;
        }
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
        return true;
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
