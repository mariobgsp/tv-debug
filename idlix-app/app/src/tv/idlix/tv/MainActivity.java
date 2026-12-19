package tv.idlix.tv;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String[] MIRRORS = {
            "https://z4.idlixku.com",
            "https://z3.idlixku.com",
            "https://z2.idlixku.com",
            "https://z1.idlixku.com",
            "https://idlixian.com",
            "https://idlix.com"
    };

    /** Local UI served under the site origin so /api calls stay same-origin. */
    private static final String UI_PREFIX = "/__idlix_tv__/";

    private static final String[] BLOCKED_HOSTS = {
            "googletagmanager.com",
            "google-analytics.com",
            "cloudflareinsights.com",
            "xyzchat.net",
            "popcash.net",
            "popads.net",
            "propellerads.com",
            "propeller-network.com",
            "monetag.com",
            "adsterra.com",
            "exoclick.com",
            "exosrv.com",
            "exdynsrv.com",
            "realsrv.com",
            "juicyads.com",
            "clickadu.com",
            "clickaine.com",
            "evadav.com",
            "hilltopads.net",
            "revenuegate.com",
            "bit.ly",
            "cutt.ly",
            "blogger.googleusercontent.com"
    };

    private static final String SKIP_SCRIPT =
            "(function(){try{return !!(window.IdlixTV&&window.IdlixTV.handleBack&&window.IdlixTV.handleBack())}catch(e){return false}})()";

    private static final String UI_BACK_SCRIPT =
            "(function(){try{return !!(window.IdlixUI&&window.IdlixUI.handleBack&&window.IdlixUI.handleBack())}catch(e){return false}})()";

    private static final String PAUSE_SCRIPT =
            "(function(){try{document.querySelectorAll('video').forEach(function(v){try{v.pause();v.muted=true;}catch(e){}})}catch(e){}})()";

    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private FrameLayout fullscreenLayer;
    private WebView web;
    private NativeBridge bridge;
    private ProgressStore store;

    private View splash;
    private ProgressBar splashProgress;
    private TextView splashStatus;
    private Button splashRetry;
    private View progressLine;
    private int progressLineWidth = 1;

    private int mirrorIndex = 0;
    private int mirrorFailures = 0;
    private boolean pageLoaded = false;
    private long splashShownAt = 0;
    private String lastUrl = "";
    private String uiBase = MIRRORS[0] + UI_PREFIX;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyImmersive();

        store = new ProgressStore(this);
        bridge = new NativeBridge(this, store);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        buildProgressLine();
        buildWebView();
        buildSplash();
        buildFullscreenLayer();
        bridge.setUiReadyCallback(new Runnable() {
            @Override
            public void run() {
                hideSplashSoon();
            }
        });
        bridge.setPlayerBackCallback(new Runnable() {
            @Override
            public void run() {
                returnToUi();
            }
        });

        splashShownAt = System.currentTimeMillis();
        String start = store.getLastMirror();
        if (start == null || start.isEmpty()) start = MIRRORS[0];
        uiBase = mirrorRoot(start) + UI_PREFIX;
        lastUrl = uiBase;
        web.loadUrl(lastUrl);
    }

    private void buildWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHorizontalScrollBarEnabled(false);
        web.setVerticalScrollBarEnabled(false);
        if (Build.VERSION.SDK_INT >= 23) {
            web.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setSupportZoom(false);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSaveFormData(false);
        s.setGeolocationEnabled(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        String ua = s.getUserAgentString();
        if (ua != null && !ua.contains("IDLIXTV")) {
            s.setUserAgentString(ua + " IDLIXTV/3.0");
        }

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (request.isForMainFrame()) {
                    if (isLocalScheme(uri) || isSiteUri(uri)) return false;
                    toast("Link eksternal diblokir");
                    return true;
                }
                return !isLocalScheme(uri) && !isSiteUri(uri) && !isAllowedSubresource(uri);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                lastUrl = url;
                pageLoaded = false;
                if (!url.startsWith("http")) return;
                progressLine.setVisibility(View.VISIBLE);
                if (isSitePage(url)) showPlayerSplash();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                lastUrl = url;
                pageLoaded = true;
                progressLine.setVisibility(View.GONE);
                if (url == null || !url.startsWith("http")) {
                    showError("Halaman tidak bisa dimuat.");
                    return;
                }
                if (isUiUrl(url)) {
                    bridge.clearPendingPlay();
                    hideSplashSoon();
                    return;
                }
                Uri uri = Uri.parse(url);
                if (uri.getHost() != null) {
                    store.setLastMirror(uri.getScheme() + "://" + uri.getHost());
                    String landed = uri.getScheme() + "://" + uri.getHost();
                    if (landed.toLowerCase(Locale.US).endsWith(".idlixku.com")) {
                        uiBase = mirrorRoot(landed) + UI_PREFIX;
                    }
                    for (int i = 0; i < MIRRORS.length; i++) {
                        if (MIRRORS[i].contains(uri.getHost())) {
                            mirrorIndex = i;
                            mirrorFailures = 0;
                            break;
                        }
                    }
                }
                injectAssets();
                hideSplashSoon();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) {
                    int code = error.getErrorCode();
                    if (code == ERROR_UNSUPPORTED_SCHEME || code == -3) return;
                    pageLoaded = false;
                    retryMirror(request.getUrl());
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                super.onReceivedHttpError(view, request, response);
                if (request.isForMainFrame() && response.getStatusCode() >= 500) {
                    pageLoaded = false;
                    retryMirror(request.getUrl());
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                showError("Sertifikat server tidak valid.");
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isUiAsset(uri)) {
                    return serveUiAsset(uri);
                }
                String host = uri.getHost();
                if (host != null && isBlockedHost(host.toLowerCase(Locale.US))) {
                    return emptyResponse();
                }
                if (isUiApiRequest(uri, request)) {
                    WebResourceResponse proxied = proxyApiRequest(request);
                    if (proxied != null) return proxied;
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                recreateWebView();
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                return false;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                fullscreenLayer.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                fullscreenLayer.setVisibility(View.VISIBLE);
                web.setVisibility(View.GONE);
                applyImmersive();
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                fullscreenLayer.removeAllViews();
                fullscreenLayer.setVisibility(View.GONE);
                web.setVisibility(View.VISIBLE);
                customView = null;
                if (customViewCallback != null) {
                    customViewCallback.onCustomViewHidden();
                    customViewCallback = null;
                }
                applyImmersive();
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                super.onProgressChanged(view, newProgress);
                ViewGroup.LayoutParams lp = progressLine.getLayoutParams();
                lp.width = Math.max(1, progressLineWidth * newProgress / 100);
                progressLine.setLayoutParams(lp);
            }

            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage consoleMessage) {
                android.util.Log.d("IDLIX-TV", consoleMessage.message()
                        + " @" + consoleMessage.lineNumber());
                return true;
            }
        });

        web.addJavascriptInterface(bridge, "IdlixNative");
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void recreateWebView() {
        if (web != null) {
            root.removeView(web);
            web.setWebChromeClient(null);
            web.setWebViewClient(null);
            web.removeJavascriptInterface("IdlixNative");
            web.destroy();
            web = null;
        }
        buildWebView();
        web.loadUrl(lastUrl == null || lastUrl.isEmpty() ? MIRRORS[0] + "/" : lastUrl);
    }

    private void buildProgressLine() {
        progressLine = new View(this);
        GradientDrawable red = new GradientDrawable();
        red.setColor(0xffe50914);
        progressLine.setBackground(red);
        progressLine.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(1, dp(3), Gravity.TOP | Gravity.START);
        root.addView(progressLine, lp);
    }

    private void buildSplash() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.BLACK);
        box.setPadding(dp(48), dp(32), dp(48), dp(32));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.banner);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(320), dp(180));
        box.addView(logo, logoLp);

        splashProgress = new ProgressBar(this);
        splashProgress.setIndeterminate(true);
        splashProgress.setIndeterminateTintList(ColorStateList.valueOf(0xffe50914));
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(dp(120), dp(4));
        progressLp.topMargin = dp(14);
        box.addView(splashProgress, progressLp);

        splashStatus = new TextView(this);
        splashStatus.setText("Menyiapkan IDLIX TV…");
        splashStatus.setTextColor(0xff9a9aa5);
        splashStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        splashStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(14);
        box.addView(splashStatus, statusLp);

        splashRetry = new Button(this);
        splashRetry.setText("Coba lagi");
        splashRetry.setAllCaps(false);
        splashRetry.setTextColor(Color.WHITE);
        splashRetry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        GradientDrawable buttonBg = new GradientDrawable();
        buttonBg.setColor(0xffe50914);
        buttonBg.setCornerRadius(dp(8));
        splashRetry.setBackground(buttonBg);
        splashRetry.setPadding(dp(24), dp(10), dp(24), dp(10));
        splashRetry.setVisibility(View.GONE);
        splashRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startLoadingAgain();
            }
        });
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retryLp.topMargin = dp(18);
        box.addView(splashRetry, retryLp);

        splash = box;
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildFullscreenLayer() {
        fullscreenLayer = new FrameLayout(this);
        fullscreenLayer.setBackgroundColor(Color.BLACK);
        fullscreenLayer.setVisibility(View.GONE);
        root.addView(fullscreenLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void injectAssets() {
        try {
            String css = readAsset("tv.css");
            String js = readAsset("tv.js");
            String cssScript = "(function(){try{var id='idlix-tv-style';var s=document.getElementById(id);" +
                    "if(!s){s=document.createElement('style');s.id=id;(document.head||document.documentElement).appendChild(s);}" +
                    "s.textContent=" + JSONObject.quote(css) + ";}catch(e){}})();";
            web.evaluateJavascript(cssScript, null);
            web.evaluateJavascript(js, null);
        } catch (Exception e) {
            android.util.Log.e("IDLIX-TV", "inject failed", e);
        }
    }

    private String readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    private void hideSplashSoon() {
        long elapsed = System.currentTimeMillis() - splashShownAt;
        long delay = Math.max(250, 650 - elapsed);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (splash == null || splash.getVisibility() != View.VISIBLE) return;
                splash.animate().alpha(0f).setDuration(260).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        splash.setVisibility(View.GONE);
                        splash.setAlpha(1f);
                    }
                });
            }
        }, delay);
    }

    private void showPlayerSplash() {
        if (splash == null) return;
        splashShownAt = System.currentTimeMillis();
        splash.animate().cancel();
        splash.setAlpha(1f);
        splash.setVisibility(View.VISIBLE);
        splashProgress.setVisibility(View.VISIBLE);
        splashStatus.setText("Menyiapkan pemutar…");
        splashRetry.setVisibility(View.GONE);
    }

    private void showError(String message) {
        if (splash == null) return;
        splash.setVisibility(View.VISIBLE);
        splash.setAlpha(1f);
        splashProgress.setVisibility(View.GONE);
        splashStatus.setText(message);
        splashRetry.setVisibility(View.VISIBLE);
        progressLine.setVisibility(View.GONE);
    }

    private void startLoadingAgain() {
        splashProgress.setVisibility(View.VISIBLE);
        splashStatus.setText("Menyiapkan IDLIX TV…");
        splashRetry.setVisibility(View.GONE);
        splashShownAt = System.currentTimeMillis();
        mirrorIndex = 0;
        mirrorFailures = 0;
        web.loadUrl(uiBase);
    }

    private void retryMirror(Uri failed) {
        if (!Network.isOnline(this)) {
            showError("Tidak ada koneksi internet.");
            return;
        }
        mirrorFailures++;
        if (mirrorFailures > MIRRORS.length) {
            showError("Semua mirror IDLIX tidak bisa dihubungi.\nCoba lagi nanti.");
            return;
        }
        String path = "/";
        String query = null;
        if (failed != null) {
            path = failed.getEncodedPath();
            query = failed.getEncodedQuery();
        }
        mirrorIndex = (mirrorIndex + 1) % MIRRORS.length;
        String next = MIRRORS[mirrorIndex] + (path == null ? "/" : path);
        if (query != null && !query.isEmpty()) next += "?" + query;
        lastUrl = next;
        web.loadUrl(next);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
            return;
        }
        if (web == null) {
            finish();
            return;
        }
        String url = web.getUrl();
        if (url != null && isUiUrl(url)) {
            web.evaluateJavascript(UI_BACK_SCRIPT, new android.webkit.ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    if ("true".equals(value)) return;
                    finish();
                }
            });
            return;
        }
        web.evaluateJavascript(SKIP_SCRIPT, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                boolean handled = "true".equals(value);
                if (handled) return;
                returnToUi();
            }
        });
    }

    /** Pop back to the last local-UI history entry, skipping any site pages. */
    private void returnToUi() {
        if (web == null) return;
        bridge.clearPendingPlay();
        // The site page can survive in the back/forward cache. Stop its media
        // before navigating so audio never plays behind the local UI.
        web.evaluateJavascript(PAUSE_SCRIPT, null);
        int delta = Integer.MIN_VALUE;
        try {
            android.webkit.WebBackForwardList list = web.copyBackForwardList();
            if (list != null) {
                int current = list.getCurrentIndex();
                for (int i = current - 1; i >= 0; i--) {
                    android.webkit.WebHistoryItem item = list.getItemAtIndex(i);
                    String url = item == null ? null : item.getUrl();
                    if (isUiUrl(url)) {
                        delta = i - current;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        final int backDelta = delta;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (web == null) return;
                if (backDelta != Integer.MIN_VALUE) web.goBackOrForward(backDelta);
                else web.loadUrl(uiBase);
            }
        }, 120);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && bridge.isPlayerActive()) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP) {
                web.evaluateJavascript("window.IdlixTV&&window.IdlixTV.nudgeSubtitle(-250)", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN) {
                web.evaluateJavascript("window.IdlixTV&&window.IdlixTV.nudgeSubtitle(250)", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_PROG_RED) {
                web.evaluateJavascript("window.IdlixTV&&window.IdlixTV.nudgeSubtitle(-250)", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_PROG_GREEN) {
                web.evaluateJavascript("window.IdlixTV&&window.IdlixTV.nudgeSubtitle(250)", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                web.evaluateJavascript("window.IdlixTV&&window.IdlixTV.togglePlay()", null);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.onPause();
            web.evaluateJavascript("(function(){try{document.querySelectorAll('video').forEach(function(v){if(!v.paused)v.pause()})}catch(e){}})()", null);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (web != null) web.onResume();
        applyImmersive();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            root.removeView(web);
            web.removeJavascriptInterface("IdlixNative");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private void applyImmersive() {
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private boolean isSiteUri(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        scheme = scheme.toLowerCase(Locale.US);
        if (!scheme.equals("https") && !scheme.equals("http")) return false;
        String host = uri.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.US);
        return host.equals("idlix.com")
                || host.endsWith(".idlix.com")
                || host.equals("idlixian.com")
                || host.endsWith(".idlixian.com")
                || host.equals("idlixku.com")
                || host.endsWith(".idlixku.com");
    }

    private String mirrorRoot(String mirror) {
        try {
            Uri uri = Uri.parse(mirror);
            String host = uri.getHost();
            // The API lives on the z* hosts; idlix.com/idlixian.com are
            // redirect fronts and would make /api a cross-origin call.
            if (host != null && isSiteUri(uri) && host.toLowerCase(Locale.US).endsWith(".idlixku.com")) {
                String h = host.toLowerCase(Locale.US);
                // z1-z3 are dead: they 301 to z4, and XL's DNS on the TV
                // network resolves them to a blockpage IP whose TLS closes.
                if (h.equals("z1.idlixku.com") || h.equals("z2.idlixku.com")
                        || h.equals("z3.idlixku.com")) {
                    return MIRRORS[0];
                }
                return uri.getScheme() + "://" + host;
            }
        } catch (Exception ignored) {
        }
        return MIRRORS[0];
    }

    private boolean isUiUrl(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return isSiteUri(uri) && path != null && path.startsWith(UI_PREFIX);
    }

    private boolean isSitePage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        if (!isSiteUri(uri)) return false;
        String path = uri.getPath();
        if (path == null) return false;
        return !path.startsWith(UI_PREFIX) && !path.startsWith("/api/");
    }

    private boolean isUiAsset(Uri uri) {
        if (uri == null) return false;
        if (!isSiteUri(uri)) return false;
        String path = uri.getPath();
        return path != null && path.startsWith(UI_PREFIX);
    }

    private boolean isUiApiRequest(Uri uri, WebResourceRequest request) {
        if (uri == null || !isSiteUri(uri)) return false;
        if (!"GET".equalsIgnoreCase(request.getMethod())) return false;
        String path = uri.getPath();
        if (path == null || !path.startsWith("/api/")) return false;
        try {
            for (java.util.Map.Entry<String, String> h : request.getRequestHeaders().entrySet()) {
                if ("Referer".equalsIgnoreCase(h.getKey())
                        && h.getValue() != null
                        && h.getValue().contains(UI_PREFIX)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // The mirrors now answer /api with a 301 to the current host (z3 -> z4).
    // That redirect carries no CORS headers, so a browser fetch() following
    // it cross-origin rejects with "TypeError: Failed to fetch". Following
    // redirects here and returning the body as same-origin keeps the local
    // UI working whatever host the site currently fronts.
    private WebResourceResponse proxyApiRequest(WebResourceRequest request) {
        String url = request.getUrl().toString();
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop <= 5; hop++) {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestMethod("GET");
                for (java.util.Map.Entry<String, String> h : request.getRequestHeaders().entrySet()) {
                    String key = h.getKey();
                    if (key == null || h.getValue() == null) continue;
                    if (key.equalsIgnoreCase("Accept-Encoding")
                            || key.equalsIgnoreCase("Cookie")
                            || key.equalsIgnoreCase("Host")
                            || key.equalsIgnoreCase("Content-Length")) {
                        continue;
                    }
                    conn.setRequestProperty(key, h.getValue());
                }
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null && !cookie.isEmpty()) {
                    conn.setRequestProperty("Cookie", cookie);
                }
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) break;
                    url = new URL(new URL(url), location).toString();
                    InputStream err = conn.getErrorStream();
                    if (err != null) err.close();
                    conn.disconnect();
                    conn = null;
                    continue;
                }
                String contentType = conn.getContentType();
                String mime = "application/json";
                if (contentType != null && !contentType.isEmpty()) {
                    mime = contentType.split(";", 2)[0].trim();
                }
                InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                if (in == null) in = new ByteArrayInputStream(new byte[0]);
                java.util.Map<String, String> headers = new java.util.HashMap<>();
                headers.put("Access-Control-Allow-Origin", "*");
                headers.put("Cache-Control", "no-store");
                String reason = conn.getResponseMessage();
                return new WebResourceResponse(mime, "utf-8", code,
                        reason == null || reason.isEmpty() ? "OK" : reason, headers, in);
            }
        } catch (Exception e) {
            android.util.Log.e("IDLIX-TV", "api proxy failed for " + url, e);
            if (conn != null) conn.disconnect();
            return null;
        }
        return null;
    }

    private WebResourceResponse serveUiAsset(Uri uri) {
        String path = uri.getPath();
        if (path == null) return notFoundResponse();
        String rel = path.substring(UI_PREFIX.length());
        if (rel.isEmpty()) rel = "index.html";
        if (rel.contains("..") || rel.startsWith("/")) return notFoundResponse();
        String mime = mimeType(rel);
        boolean text = mime.startsWith("text/") || mime.contains("javascript")
                || mime.contains("json") || mime.contains("svg");
        try {
            java.io.InputStream in = getAssets().open("ui/" + rel);
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Cache-Control", "no-store");
            headers.put("Access-Control-Allow-Origin", "*");
            return new WebResourceResponse(mime, text ? "utf-8" : null, 200, "OK", headers, in);
        } catch (Exception e) {
            return notFoundResponse();
        }
    }

    private WebResourceResponse notFoundResponse() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private String mimeType(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    private boolean isLocalScheme(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if (scheme == null) return true;
        scheme = scheme.toLowerCase(Locale.US);
        return scheme.equals("about") || scheme.equals("blob") || scheme.equals("data")
                || scheme.equals("javascript") || scheme.equals("chrome");
    }

    private boolean isAllowedSubresource(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.US);
        return isSiteUri(uri)
                || host.equals("majorplay.net")
                || host.endsWith(".majorplay.net")
                || host.equals("image.tmdb.org")
                || host.endsWith(".tmdb.org")
                || host.equals("gstatic.com")
                || host.endsWith(".gstatic.com")
                || host.equals("google.com")
                || host.endsWith(".google.com");
    }

    private boolean isBlockedHost(String host) {
        for (String blocked : BLOCKED_HOSTS) {
            if (host.equals(blocked) || host.endsWith("." + blocked)) return true;
        }
        return false;
    }

    private WebResourceResponse emptyResponse() {
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                Collections.singletonMap("Access-Control-Allow-Origin", "*"),
                new ByteArrayInputStream(new byte[0]));
    }

    private void toast(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }
}
