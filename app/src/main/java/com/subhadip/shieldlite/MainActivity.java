package com.subhadip.shieldlite;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.ScriptHandler;
import androidx.webkit.ServiceWorkerClientCompat;
import androidx.webkit.ServiceWorkerControllerCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.CosmeticResources;
import org.mlm.adblock.RequestTypeMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public class MainActivity extends android.app.Activity {
    private static final String PREFS = "shieldlite_settings";
    private static final String BLOCKLIST_URL =
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts";
    private static final String HOME_URL = "https://start.duckduckgo.com";

    private static final int BG = Color.rgb(11, 16, 32);
    private static final int SURFACE = Color.rgb(21, 29, 49);
    private static final int TEXT = Color.rgb(244, 247, 255);
    private static final int MUTED = Color.rgb(151, 165, 190);
    private static final int ACCENT = Color.rgb(119, 224, 181);

    private final Set<String> downloadedHosts = ConcurrentHashMap.newKeySet();
    private final Set<String> allowedSites = ConcurrentHashMap.newKeySet();
    private final Set<String> starterBlocklist = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "adnxs.com", "adform.net", "adsrvr.org",
            "criteo.com", "taboola.com", "outbrain.com", "rubiconproject.com",
            "pubmatic.com", "openx.net", "casalemedia.com", "smartadserver.com",
            "advertising.com", "scorecardresearch.com", "quantserve.com",
            "zedo.com", "popads.net", "popcash.net", "exoclick.com",
            "trafficjunky.net", "adsterra.com", "propellerads.com",
            "onclkds.com", "juicyads.com", "mgid.com", "revcontent.com",
            "bidswitch.net", "serving-sys.com", "flashtalking.com",
            "eyeota.net", "bluekai.com", "demdex.net", "krxd.net",
            "rlcdn.com", "33across.com", "adroll.com", "everesttech.net",
            "agkn.com", "hotjar.com", "fullstory.com", "mouseflow.com",
            "mixpanel.com", "segment.io", "segment.com", "app-measurement.com",
            "adjust.com", "appsflyer.com", "branch.io", "kochava.com",
            "doubleverify.com", "adsafeprotected.com", "moatads.com",
            "innovid.com", "adblade.com", "yieldmanager.com", "yieldmo.com",
            "loopme.com", "inmobi.com", "applovin.com", "vungle.com",
            "chartboost.com", "pagead2.googlesyndication.com"
    ));

    private final AtomicInteger blockedCount = new AtomicInteger(0);
    private final ExecutorService listExecutor = Executors.newSingleThreadExecutor();
    private final Pattern domainPattern = Pattern.compile("(?i)^[a-z0-9][a-z0-9.-]*[a-z0-9]$");

    private SharedPreferences preferences;
    private WebView webView;
    private final java.util.ArrayList<Bundle> tabStates = new java.util.ArrayList<>();
    private final java.util.ArrayList<String> tabUrls = new java.util.ArrayList<>();
    private final java.util.ArrayList<String> tabTitles = new java.util.ArrayList<>();
    private int activeTabIndex = 0;
    private EditText addressBar;
    private TextView shieldStatus;
    private ProgressBar progressBar;
    private boolean blockingEnabled = true;
    private volatile boolean updatingList = false;
    private volatile String currentPageHost = "";
    private volatile String currentPageUrl = "";
    private AdblockManager adblockManager;
    private ScriptHandler documentStartScriptHandler;
    private int navigationGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        blockingEnabled = preferences.getBoolean("blocking_enabled", true);
        Set<String> savedAllowed = preferences.getStringSet("allowed_sites", new HashSet<>());
        if (savedAllowed != null) allowedSites.addAll(savedAllowed);

        loadCachedBlocklist();
        adblockManager = new AdblockManager(this);
        buildBrowserUi();
        adblockManager.initialize((ready, message) -> {
            updateShieldStatus();
            if (ready && webView != null) {
                String activeUrl = webView.getUrl();
                loadUrl(activeUrl == null ? HOME_URL : activeUrl);
            }
            if (!ready) {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
        loadUrl(HOME_URL);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void buildBrowserUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(12), dp(8), dp(12), dp(4));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(dp(12) + bars.left, dp(8) + bars.top,
                    dp(12) + bars.right, dp(4) + bars.bottom);
            return windowInsets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setPadding(dp(2), dp(4), dp(2), dp(10));

        TextView mark = new TextView(this);
        mark.setText("⬡");
        mark.setTextColor(ACCENT);
        mark.setTextSize(27);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(roundDrawable(SURFACE, dp(13), 0, Color.TRANSPARENT));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout brandColumn = new LinearLayout(this);
        brandColumn.setOrientation(LinearLayout.VERTICAL);
        brandColumn.setPadding(dp(10), 0, 0, 0);
        TextView brand = new TextView(this);
        brand.setText("ShieldLite");
        brand.setTextColor(TEXT);
        brand.setTextSize(17);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        TextView tagline = new TextView(this);
        tagline.setText("PRIVATE • LIGHT • FAST");
        tagline.setTextColor(MUTED);
        tagline.setTextSize(9);
        brandColumn.addView(brand);
        brandColumn.addView(tagline);
        header.addView(brandColumn, new LinearLayout.LayoutParams(0, -2, 1));

        shieldStatus = new TextView(this);
        shieldStatus.setTextSize(10);
        shieldStatus.setGravity(Gravity.CENTER);
        shieldStatus.setPadding(dp(10), dp(8), dp(10), dp(8));
        shieldStatus.setBackground(roundDrawable(SURFACE, dp(20), 0, Color.TRANSPARENT));
        header.addView(shieldStatus);
        updateShieldStatus();
        root.addView(header);

        LinearLayout addressRow = new LinearLayout(this);
        addressRow.setGravity(Gravity.CENTER_VERTICAL);
        addressRow.setOrientation(LinearLayout.HORIZONTAL);

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setTextColor(TEXT);
        addressBar.setHintTextColor(MUTED);
        addressBar.setHint("Search or enter website");
        addressBar.setTextSize(14);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        addressBar.setPadding(dp(14), 0, dp(10), 0);
        addressBar.setBackground(roundDrawable(SURFACE, dp(16), dp(1), Color.rgb(43, 55, 78)));
        addressRow.addView(addressBar, new LinearLayout.LayoutParams(0, dp(48), 1));

        TextView goButton = makeButton("GO", ACCENT, BG, this::navigateFromBar);
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(dp(54), dp(48));
        goParams.leftMargin = dp(8);
        addressRow.addView(goButton, goParams);
        root.addView(addressRow);

        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigateFromBar();
                return true;
            }
            return false;
        });

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(SURFACE));
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(3)));

        webView = new WebView(this);
        webView.setBackgroundColor(BG);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) settings.setSafeBrowsingEnabled(true);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return interceptAdRequest(request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (request.isForMainFrame() && ("http".equalsIgnoreCase(scheme)
                        || "https".equalsIgnoreCase(scheme))) {
                    loadUrl(uri.toString());
                    return true;
                }
                return handleNavigationScheme(uri.toString());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                Uri uri = Uri.parse(url);
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    loadUrl(url);
                    return true;
                }
                return handleNavigationScheme(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                addressBar.setText(url);
                if (activeTabIndex < tabUrls.size()) tabUrls.set(activeTabIndex, url);
                Uri parsed = Uri.parse(url);
                currentPageUrl = url;
                currentPageHost = parsed.getHost() == null ? "" : parsed.getHost().toLowerCase(Locale.ROOT);
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(8);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                addressBar.setText(url);
                if (activeTabIndex < tabUrls.size()) tabUrls.set(activeTabIndex, url);
                recordHistory(url);
                progressBar.setProgress(100);
                progressBar.setVisibility(View.GONE);
                updateShieldStatus();
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                        && blockingEnabled && adblockManager != null && adblockManager.isReady()) {
                    final String finishedUrl = url;
                    adblockManager.getCosmeticResources(finishedUrl, resources -> {
                        if (resources != null && webView != null
                                && finishedUrl.equals(currentPageUrl)) {
                            String script = buildPageProtectionScript(resources, finishedUrl);
                            if (!script.isEmpty()) webView.evaluateJavascript(script, null);
                        }
                    });
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) {
                    Toast.makeText(MainActivity.this, "This page could not be loaded", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler,
                                           android.net.http.SslError error) {
                handler.cancel();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.trim().isEmpty() && activeTabIndex < tabTitles.size()) {
                    tabTitles.set(activeTabIndex, title);
                }
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                String filename = URLUtil.guessFileName(url, contentDisposition, mimeType);
                request.setTitle(filename);
                request.setDescription("Downloading with ShieldLite");
                request.setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
                request.setAllowedOverMetered(true);
                DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                manager.enqueue(request);
                Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show();
            } catch (Exception exception) {
                Toast.makeText(this, "Unable to start download", Toast.LENGTH_SHORT).show();
            }
        });

        if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) {
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(
                    new ServiceWorkerClientCompat() {
                        @Override
                        public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                            return interceptAdRequest(request);
                        }
                    });
        }

        tabStates.add(new Bundle());
        tabUrls.add(HOME_URL);
        tabTitles.add("New tab");
        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1));
        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(34, 44, 65));
        root.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setPadding(0, dp(4), 0, 0);
        navigation.addView(navButton("‹", "Back", () -> {
            if (webView.canGoBack()) webView.goBack();
        }));
        navigation.addView(navButton("›", "Forward", () -> {
            if (webView.canGoForward()) webView.goForward();
        }));
        navigation.addView(navButton("⌂", "Home", () -> loadUrl(HOME_URL)));
        navigation.addView(navButton("▢", "Tabs", this::showTabs));
        navigation.addView(navButton("⬡", "Protection", this::showShieldDialog));
        navigation.addView(navButton("⋯", "Menu", this::showMenu));
        root.addView(navigation, new LinearLayout.LayoutParams(-1, dp(54)));
        setContentView(root);
    }

    private TextView navButton(String label, String description, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(23);
        button.setTextColor(description.equals("Protection") ? ACCENT : TEXT);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setBackground(roundDrawable(Color.TRANSPARENT, dp(14), 0, Color.TRANSPARENT));
        button.setOnClickListener(v -> action.run());
        button.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1));
        return button;
    }

    private TextView makeButton(String label, int background, int foreground, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(foreground);
        button.setTextSize(13);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(roundDrawable(background, dp(15), 0, Color.TRANSPARENT));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private GradientDrawable roundDrawable(int color, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) drawable.setStroke(strokeWidth, strokeColor);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void navigateFromBar() {
        String input = addressBar.getText().toString().trim();
        if (input.isEmpty()) return;
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(addressBar.getWindowToken(), 0);
        addressBar.clearFocus();

        String destination;
        if (input.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) {
            destination = input;
        } else if (input.matches("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(:[0-9]+)?(/.*)?$")) {
            destination = "https://" + input;
        } else {
            destination = "https://www.google.com/search?q=" + Uri.encode(input);
        }
        loadUrl(destination);
    }

    private void loadUrl(String url) {
        if (webView == null) return;
        final int generation = ++navigationGeneration;
        currentPageUrl = url;
        if (activeTabIndex < tabUrls.size()) tabUrls.set(activeTabIndex, url);
        Uri uri = Uri.parse(url);
        currentPageHost = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);

        if (documentStartScriptHandler != null) {
            try { documentStartScriptHandler.remove(); } catch (Throwable ignored) { }
            documentStartScriptHandler = null;
        }

        if (!blockingEnabled || isCurrentSiteAllowed() || adblockManager == null
                || !adblockManager.isReady()
                || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                || !"http".equalsIgnoreCase(uri.getScheme())
                    && !"https".equalsIgnoreCase(uri.getScheme())) {
            webView.loadUrl(url);
            return;
        }

        adblockManager.getCosmeticResources(url, resources -> {
            if (webView == null || generation != navigationGeneration) return;
            String script = buildPageProtectionScript(resources, finishedUrl);
            if (!script.isEmpty()) {
                try {
                    String origin = uri.getScheme() + "://" + uri.getAuthority();
                    documentStartScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                            webView, script, Collections.singleton(origin));
                } catch (Throwable ignored) {
                    documentStartScriptHandler = null;
                }
            }
            webView.loadUrl(url);
        });
    }

    private String buildPageProtectionScript(CosmeticResources resources, String pageUrl) {
        String script = AdblockManager.buildDocumentStartScript(resources);
        try {
            Uri page = Uri.parse(pageUrl);
            String host = page.getHost();
            if (host == null) return script;
            host = host.toLowerCase(Locale.ROOT);
            if (!(host.equals("youtube.com") || host.endsWith(".youtube.com"))) return script;

            // Hide ad-only visual slots and overlays. This does not interfere with
            // googlevideo playback URLs or the YouTube Music player itself.
            String css = "#player-ads,#masthead-ad,ytd-ad-slot-renderer,"
                    + "ytd-display-ad-renderer,ytd-promoted-sparkles-web-renderer,"
                    + "ytd-promoted-video-renderer,ytd-in-feed-ad-layout-renderer,"
                    + ".ytp-ad-overlay-container,.ytp-ad-overlay-slot,"
                    + "ytmusic-mealbar-promo-renderer,ytmusic-ad-slot-renderer,"
                    + "ytmusic-promoted-shelf-renderer{display:none!important;}";
            script += "(function(){var css=" + org.json.JSONObject.quote(css) + ";"
                    + "function add(){var root=document.documentElement;if(!root)return false;"
                    + "var s=document.getElementById('__shieldlite_youtube_ads');"
                    + "if(!s){s=document.createElement('style');s.id='__shieldlite_youtube_ads';root.appendChild(s);}"
                    + "s.textContent=css;return true;}"
                    + "if(!add()){var o=new MutationObserver(function(){if(add())o.disconnect();});"
                    + "o.observe(document,{childList:true,subtree:true});}"
                    + "})();";
        } catch (Throwable ignored) { }
        return script;
    }

    private WebResourceResponse interceptAdRequest(WebResourceRequest request) {
        if (!blockingEnabled || request == null || request.isForMainFrame()
                || isCurrentSiteAllowed()) return null;

        Uri uri = request.getUrl();
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) return null;

        String host = uri.getHost();
        String url = uri.toString();
        if (host == null || url.isEmpty()) return null;

        // YouTube's ad-init handshake can be served from googlevideo.com,
        // so block only the narrowly identified ad handshake, never video streams.
        if (isYouTubeAdRequest(url, currentPageUrl)) {
            blockedCount.incrementAndGet();
            if (adblockManager != null) adblockManager.onBlocked();
            runOnUiThread(this::updateShieldStatus);
            return blockedResponse();
        }

        if (adblockManager == null || !adblockManager.isReady()) {
            return isBlockedHost(host) ? blockedResponse() : null;
        }

        String accept = request.getRequestHeaders() == null
                ? null : request.getRequestHeaders().get("Accept");
        String requestType;
        try {
            requestType = RequestTypeMapper.INSTANCE.from(uri, accept);
        } catch (Throwable ignored) {
            requestType = "other";
        }

        BlockDecision decision = adblockManager.checkNetworkRequest(
                url, currentPageUrl, requestType);
        if (decision == null) {
            return isBlockedHost(host) ? blockedResponse() : null;
        }

        if (decision.getRedirect() != null && !decision.getRedirect().isEmpty()) {
            String redirect = decision.getRedirect();
            if (redirect.startsWith("data:")) return dataUriResponse(redirect);
            return redirectResponse(redirect);
        }

        if (decision.getRewrittenUrl() != null
                && !decision.getRewrittenUrl().isEmpty()
                && !decision.getRewrittenUrl().equals(url)) {
            return redirectResponse(decision.getRewrittenUrl());
        }

        boolean shouldBlock = decision.getImportant()
                || (decision.getMatched() && !decision.getException());
        if (shouldBlock) {
            blockedCount.incrementAndGet();
            adblockManager.onBlocked();
            runOnUiThread(this::updateShieldStatus);
            return blockedResponse();
        }
        return null;
    }

    private boolean isYouTubeAdRequest(String requestUrl, String pageUrl) {
        try {
            Uri page = Uri.parse(pageUrl);
            String pageHost = page.getHost();
            if (pageHost == null) return false;
            pageHost = pageHost.toLowerCase(Locale.ROOT);
            if (!(pageHost.equals("youtube.com") || pageHost.endsWith(".youtube.com"))) return false;

            Uri request = Uri.parse(requestUrl);
            String requestHost = request.getHost();
            if (requestHost == null) return false;
            requestHost = requestHost.toLowerCase(Locale.ROOT);
            if (!(requestHost.equals("googlevideo.com") || requestHost.endsWith(".googlevideo.com"))) return false;
            if (!"/initplayback".equals(request.getPath())) return false;

            return "youtube".equalsIgnoreCase(request.getQueryParameter("source"))
                    && request.getQueryParameter("oad") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private WebResourceResponse blockedResponse() {
        return new WebResourceResponse(
                "text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse redirectResponse(String location) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Location", location);
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(
                "text/plain", "UTF-8", 302, "Found", headers,
                new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse dataUriResponse(String dataUrl) {
        try {
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return blockedResponse();
            String metadata = dataUrl.substring(5, comma);
            String mime = "text/plain";
            String encoding = "UTF-8";
            boolean base64 = metadata.endsWith(";base64");
            String[] metaParts = metadata.split(";");
            if (metaParts.length > 0 && metaParts[0].contains("/")) mime = metaParts[0];
            for (String part : metaParts) {
                if (part.startsWith("charset=")) encoding = part.substring(8);
            }
            String payload = dataUrl.substring(comma + 1);
            byte[] bytes = base64
                    ? android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                    : Uri.decode(payload).getBytes(StandardCharsets.UTF_8);
            return new WebResourceResponse(mime, encoding,
                    new ByteArrayInputStream(bytes));
        } catch (Throwable ignored) {
            return blockedResponse();
        }
    }

    private boolean handleNavigationScheme(String url) {
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (scheme == null || scheme.equals("http") || scheme.equals("https")
                || scheme.equals("about") || scheme.equals("javascript")) return false;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception ignored) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private boolean isSameSite(String requestHost, String pageHost) {
        if (requestHost == null || pageHost == null || pageHost.isEmpty()) return false;
        String request = requestHost.toLowerCase(Locale.ROOT);
        String page = pageHost.toLowerCase(Locale.ROOT);
        return request.equals(page) || request.endsWith("." + page) || page.endsWith("." + request);
    }

    private boolean isCurrentSiteAllowed() {
        for (String allowed : allowedSites) {
            if (currentPageHost.equals(allowed) || currentPageHost.endsWith("." + allowed)) return true;
        }
        return false;
    }

    private boolean isBlockedHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return matchesDomainSet(normalized, starterBlocklist)
                || matchesDomainSet(normalized, downloadedHosts);
    }

    private boolean matchesDomainSet(String host, Set<String> domains) {
        String candidate = host;
        while (!candidate.isEmpty()) {
            if (domains.contains(candidate)) return true;
            int dot = candidate.indexOf('.');
            if (dot < 0) break;
            candidate = candidate.substring(dot + 1);
        }
        return false;
    }

    private void showShieldDialog() {
        String site = currentPageHost.isEmpty() ? "No website open" : currentPageHost;
        boolean siteAllowed = !currentPageHost.isEmpty() && isCurrentSiteAllowed();
        String engineState = adblockManager != null && adblockManager.isReady()
                ? "Brave adblock-rust ready" : "Loading advanced filters";
        String message = "Protection: " + (blockingEnabled ? "ON" : "OFF")
                + "\nEngine: " + engineState
                + "\nFilter lists: " + (adblockManager == null ? 0 : adblockManager.getFilterSourceCount())
                + "\nBlocked requests this session: " + blockedCount.get()
                + "\nBlocked requests total: " + (adblockManager == null ? 0 : adblockManager.getBlockedCount())
                + "\nCurrent website: " + site
                + "\n\nNetwork rules, cosmetic filters and supported scriptlets are enabled. "
                + "YouTube ads can still return when YouTube changes its delivery or anti-adblock code.";
        new AlertDialog.Builder(this)
                .setTitle("Shield protection")
                .setMessage(message)
                .setNegativeButton("Close", null)
                .setNeutralButton(siteAllowed ? "Remove site exception" : "Allow ads on this site",
                        (dialog, which) -> toggleCurrentSiteAllowance())
                .setPositiveButton(blockingEnabled ? "Turn protection off" : "Turn protection on",
                        (dialog, which) -> {
                            blockingEnabled = !blockingEnabled;
                            preferences.edit().putBoolean("blocking_enabled", blockingEnabled).apply();
                            updateShieldStatus();
                            if (webView != null) webView.reload();
                        })
                .show();
    }

    private void toggleCurrentSiteAllowance() {
        if (currentPageHost.isEmpty()) return;
        String host = currentPageHost.toLowerCase(Locale.ROOT);
        if (allowedSites.contains(host)) allowedSites.remove(host);
        else allowedSites.add(host);
        preferences.edit().putStringSet("allowed_sites", new HashSet<>(allowedSites)).apply();
        updateShieldStatus();
        if (webView != null) webView.reload();
        Toast.makeText(this, "Website exception updated", Toast.LENGTH_SHORT).show();
    }

    private void showMenu() {
        String[] choices = {
                "New tab", "Switch tabs", "Browsing history", "Close current tab",
                "Reload page", "Update ad-block list", "Clear browsing data",
                "Share current page", "About ShieldLite"
        };
        new AlertDialog.Builder(this).setTitle("Browser menu")
                .setItems(choices, (dialog, which) -> {
                    switch (which) {
                        case 0: createTab(); break;
                        case 1: showTabs(); break;
                        case 2: showHistory(); break;
                        case 3: closeCurrentTab(); break;
                        case 4: if (webView != null) webView.reload(); break;
                        case 5: updateBlocklist(true); break;
                        case 6: clearBrowsingData(); break;
                        case 7: shareCurrentPage(); break;
                        case 8: showAbout(); break;
                    }
                }).show();
    }

    private void saveActiveTab() {
        if (webView == null || activeTabIndex >= tabStates.size()) return;
        Bundle state = new Bundle();
        webView.saveState(state);
        tabStates.set(activeTabIndex, state);
        if (webView.getUrl() != null) tabUrls.set(activeTabIndex, webView.getUrl());
    }

    private void createTab() {
        saveActiveTab();
        tabStates.add(new Bundle());
        tabUrls.add(HOME_URL);
        tabTitles.add("New tab");
        activeTabIndex = tabStates.size() - 1;
        currentPageUrl = HOME_URL;
        currentPageHost = "";
        addressBar.setText("");
        loadUrl(HOME_URL);
        Toast.makeText(this, "New tab opened", Toast.LENGTH_SHORT).show();
    }

    private void showTabs() {
        saveActiveTab();
        String[] labels = new String[tabStates.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i == activeTabIndex ? "✓  " : "") + tabTitles.get(i) + "\n" + tabUrls.get(i);
        }
        new AlertDialog.Builder(this).setTitle("Open tabs • " + labels.length)
                .setItems(labels, (dialog, which) -> switchTab(which))
                .setPositiveButton("New tab", (dialog, which) -> createTab())
                .setNegativeButton("Close", null).show();
    }

    private void switchTab(int index) {
        if (index < 0 || index >= tabStates.size() || index == activeTabIndex) return;
        saveActiveTab();
        activeTabIndex = index;
        webView.stopLoading();
        webView.restoreState(tabStates.get(index));
        currentPageUrl = tabUrls.get(index);
        Uri uri = Uri.parse(currentPageUrl);
        currentPageHost = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        addressBar.setText(currentPageUrl.equals(HOME_URL) ? "" : currentPageUrl);
        updateShieldStatus();
    }

    private void closeCurrentTab() {
        if (tabStates.size() == 1) {
            loadUrl(HOME_URL);
            return;
        }
        tabStates.remove(activeTabIndex);
        tabUrls.remove(activeTabIndex);
        tabTitles.remove(activeTabIndex);
        activeTabIndex = Math.min(activeTabIndex, tabStates.size() - 1);
        webView.stopLoading();
        webView.restoreState(tabStates.get(activeTabIndex));
        currentPageUrl = tabUrls.get(activeTabIndex);
        Uri uri = Uri.parse(currentPageUrl);
        currentPageHost = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        addressBar.setText(currentPageUrl.equals(HOME_URL) ? "" : currentPageUrl);
    }

    private void recordHistory(String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(preferences.getString("browsing_history", "[]"));
            org.json.JSONArray next = new org.json.JSONArray();
            next.put(url);
            for (int i = 0; i < old.length() && next.length() < 100; i++) {
                String item = old.optString(i);
                if (!url.equals(item)) next.put(item);
            }
            preferences.edit().putString("browsing_history", next.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void showHistory() {
        try {
            org.json.JSONArray data = new org.json.JSONArray(preferences.getString("browsing_history", "[]"));
            if (data.length() == 0) {
                new AlertDialog.Builder(this).setTitle("History").setMessage("No browsing history yet.")
                        .setPositiveButton("OK", null).show();
                return;
            }
            String[] items = new String[data.length()];
            for (int i = 0; i < data.length(); i++) items[i] = data.optString(i);
            new AlertDialog.Builder(this).setTitle("Browsing history")
                    .setItems(items, (dialog, which) -> loadUrl(items[which]))
                    .setNeutralButton("Clear history", (dialog, which) -> {
                        preferences.edit().remove("browsing_history").apply();
                        Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show();
                    }).setNegativeButton("Close", null).show();
        } catch (Exception ignored) { }
    }

    private void clearBrowsingData() {
        new AlertDialog.Builder(this)
                .setTitle("Clear browsing data?")
                .setMessage("This clears cookies, cached files and browsing history stored by this browser.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (dialog, which) -> {
                    if (webView != null) {
                        webView.clearCache(true);
                        webView.clearHistory();
                        webView.clearFormData();
                    }
                    preferences.edit().remove("browsing_history").apply();
                    tabStates.clear();
                    tabUrls.clear();
                    tabTitles.clear();
                    tabStates.add(new Bundle());
                    tabUrls.add(webView == null || webView.getUrl() == null ? HOME_URL : webView.getUrl());
                    tabTitles.add("Current tab");
                    activeTabIndex = 0;
                    CookieManager.getInstance().removeAllCookies(value -> { });
                    CookieManager.getInstance().flush();
                    WebStorage.getInstance().deleteAllData();
                    Toast.makeText(this, "Browsing data cleared", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void shareCurrentPage() {
        if (webView == null || webView.getUrl() == null) return;
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, webView.getUrl());
        startActivity(Intent.createChooser(share, "Share page"));
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("ShieldLite")
                .setMessage("A lightweight Android browser built on Android System WebView. "
                        + "It uses local host rules and a downloadable hosts blocklist to filter many "
                        + "ad and tracker requests. It does not bundle Chromium and is not the same "
                        + "as Brave Shields.")
                .setPositiveButton("OK", null).show();
    }

    private void updateShieldStatus() {
        if (shieldStatus == null) return;
        boolean engineReady = adblockManager != null && adblockManager.isReady();
        shieldStatus.setText((blockingEnabled ? "SHIELD ON" : "SHIELD OFF")
                + "  •  " + (engineReady ? blockedCount.get() + " blocked" : "LOADING FILTERS"));
        shieldStatus.setTextColor(blockingEnabled ? ACCENT : MUTED);
    }

    private void updateBlocklist(boolean showMessage) {
        if (adblockManager == null) return;
        if (showMessage) Toast.makeText(this, "Updating uBlock-style filter lists…", Toast.LENGTH_SHORT).show();
        adblockManager.refresh((success, message) -> {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            updateShieldStatus();
            if (success && webView != null) loadUrl(webView.getUrl() == null ? HOME_URL : webView.getUrl());
        });
    }

    private String parseHostsEntry(String line) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return null;
        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) return null;
        String ip = parts[0];
        if (!(ip.equals("0.0.0.0") || ip.equals("127.0.0.1")
                || ip.equals("::") || ip.equals("::1") || ip.equals("0"))) return null;
        String domain = parts[1].toLowerCase(Locale.ROOT);
        if (domain.startsWith("#") || domain.equals("localhost")
                || domain.equals("localhost.localdomain") || domain.equals("broadcasthost")
                || !domain.contains(".") || !domainPattern.matcher(domain).matches()) return null;
        return domain;
    }

    private void loadCachedBlocklist() {
        File saved = new File(getFilesDir(), "hosts.txt");
        if (!saved.exists()) return;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(saved), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String domain = parseHostsEntry(line);
                if (domain != null) downloadedHosts.add(domain);
            }
        } catch (Exception ignored) {
            downloadedHosts.clear();
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.setWebChromeClient(null);
            webView.setWebViewClient(null);
            webView.destroy();
            webView = null;
        }
        if (documentStartScriptHandler != null) {
            try { documentStartScriptHandler.remove(); } catch (Throwable ignored) { }
            documentStartScriptHandler = null;
        }
        listExecutor.shutdownNow();
        if (adblockManager != null) adblockManager.close();
        super.onDestroy();
    }
}
