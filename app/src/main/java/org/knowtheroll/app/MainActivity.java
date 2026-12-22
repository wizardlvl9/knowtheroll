package org.knowtheroll.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Shows knowtheroll.org. Every other link opens in the phone's own browser, dialer or email app. */
public class MainActivity extends Activity {
    private static final String HOME = "https://knowtheroll.org/";
    private static final long STALE_MS = 3 * 60 * 60 * 1000L;

    private FrameLayout root;
    private WebView web;
    private View offline;
    private ProgressBar bar;
    private boolean savedCopy;
    private boolean failed;
    private long loadedAt;
    private Object backCallback;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.navy));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            return v.onApplyWindowInsets(in);
        });
        if (Build.VERSION.SDK_INT < 30) root.setFitsSystemWindows(true);
        offline = offlineView();
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(offline, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bar, new FrameLayout.LayoutParams(-1, dp(4), Gravity.TOP));
        setContentView(root);
        addWeb();
        if (state == null || web.restoreState(state) == null) web.loadUrl(HOME);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void addWeb() {
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.navy));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setUserAgentString(s.getUserAgentString() + " KnowTheRollApp/" + BuildConfig.VERSION_NAME);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                bar.setProgress(p);
                bar.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }
        });
        root.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
    }

    private class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            String host = u.getHost() == null ? "" : u.getHost();
            if ("https".equals(u.getScheme()) && (host.equals("knowtheroll.org") || host.equals("www.knowtheroll.org"))) return false;
            open(u);
            return true;
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap icon) {
            failed = false;
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            if (failed) return;
            loadedAt = savedCopy ? 0 : SystemClock.elapsedRealtime();
            offline.setVisibility(View.GONE);
            v.setVisibility(View.VISIBLE);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (!r.isForMainFrame()) return;
            failed = true;
            v.setVisibility(View.INVISIBLE);
            if (!savedCopy) {
                // No connection: show the copy saved on the phone, if there is one.
                savedCopy = true;
                v.getSettings().setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
                v.post(() -> v.loadUrl(r.getUrl().toString()));
            } else {
                offline.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
            updateBack();
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            root.removeView(v);
            v.destroy();
            addWeb();
            web.loadUrl(HOME);
            updateBack();
            return true;
        }
    }

    private void open(Uri u) {
        String s = u.getScheme() == null ? "" : u.getScheme();
        Intent i;
        switch (s) {
            case "http":
            case "https":
                i = new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE);
                break;
            case "tel":
                i = new Intent(Intent.ACTION_DIAL, u);
                break;
            case "mailto":
                i = new Intent(Intent.ACTION_SENDTO, u);
                break;
            default:
                return;
        }
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show();
        }
    }

    private void reload() {
        savedCopy = false;
        web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        String url = web.getUrl();
        if (url == null || !url.startsWith(HOME)) web.loadUrl(HOME);
        else web.reload();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // The records are updated every night, so refresh a page that was left open.
        if (web.getUrl() != null && (savedCopy || loadedAt > 0 && SystemClock.elapsedRealtime() - loadedAt > STALE_MS)) reload();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    /** Back moves through the pages first and leaves the app from the first one. */
    private void updateBack() {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (web.canGoBack() && backCallback == null) {
            OnBackInvokedCallback c = () -> {
                if (web.canGoBack()) web.goBack();
                else finish();
            };
            d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
            backCallback = c;
        } else if (!web.canGoBack() && backCallback != null) {
            d.unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private View offlineView() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(32), dp(32), dp(32), dp(32));
        l.setBackgroundColor(getColor(R.color.navy));
        l.addView(text(R.string.offline_title, 22, R.color.ink));
        l.addView(text(R.string.offline_text, 16, R.color.soft));
        Button b = new Button(this);
        b.setText(R.string.retry);
        b.setAllCaps(false);
        b.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.gold)));
        b.setTextColor(getColor(R.color.navy));
        b.setPadding(dp(24), 0, dp(24), 0);
        b.setOnClickListener(v -> reload());
        l.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(56)));
        l.setVisibility(View.GONE);
        return l;
    }

    private TextView text(int id, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(id);
        t.setTextSize(sp);
        t.setTextColor(getColor(color));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(16));
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
