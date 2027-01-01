package com.subhadip.shieldlite;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.RequestTypeMapper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** ShieldLite's native, lightweight WebView browser UI. */
public final class MainActivity extends Activity {
    private static final String HOME_URL = "https://www.google.com";
    private static final int MAX_TABS = 20;
    private static final int REQUEST_FILE_CHOOSER = 7301;
    private static final int REQUEST_UNKNOWN_APP_SOURCES = 7302;
    private static final String BRIDGE_NAME = "__shieldlite_native__";
    private static final long INITIALIZATION_TIMEOUT_MS = 20000L;

    /*
     * The bridge only returns public filter decisions for the current page. It
     * does not expose cookies, history, files, or any other native capability.
     * Document-start injection is used when the installed WebView supports it;
     * onPageFinished retries as a compatibility fallback.
     */
    private static final String DOCUMENT_START_SCRIPT =
            "(function(){try{" +
            "if(window.__shieldliteCosmeticApplied)return;" +
            "var p=location.protocol;if(p!=='http:'&&p!=='https:')return;" +
            "var b=window.__shieldlite_native__;" +
            "if(!b||!b.isProtectionEnabled||!b.getCosmeticResources)return;" +
            "if(!b.isProtectionEnabled(location.href))return;" +
            "var raw=b.getCosmeticResources(location.href);if(!raw)return;" +
            "var d=JSON.parse(raw);" +
            "var install=function(){var root=document.documentElement;if(!root)return false;" +
            "if(d.css){var style=document.getElementById('__shieldlite_cosmetic');" +
            "if(!style){style=document.createElement('style');style.id='__shieldlite_cosmetic';root.appendChild(style);}" +
            "style.textContent=d.css;}return true;};" +
            "if(!install()){var observer=new MutationObserver(function(){if(install())observer.disconnect();});" +
            "observer.observe(document,{childList:true,subtree:true});}" +
            "if(d.js){try{(0,eval)(d.js);}catch(e){}}" +
            "window.__shieldliteCosmeticApplied=true;" +
            "}catch(e){}})();";

    private static final byte[] TRANSPARENT_GIF = android.util.Base64.decode(
            "R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==",
            android.util.Base64.DEFAULT);

    private final List<Tab> tabs = new ArrayList<>();
    private final Map<WebView, Tab> tabLookup =
            Collections.synchronizedMap(new IdentityHashMap<WebView, Tab>());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BrowserData data;
    private AdblockManager adblock;
    private LinearLayout root;
    private LinearLayout topBar;
    private LinearLayout navigationBar;
    private FrameLayout webContainer;
    private EditText addressBar;
    private ProgressBar progressBar;
    private Button backButton;
    private Button forwardButton;
    private Button reloadButton;
    private Button addressButton;
    private Button tabsButton;
    private Button shieldButton;
    private Button menuButton;
    private Tab activeTab;
    private boolean addressFocused;
    private boolean topBarVisible = true;
    private boolean engineInitializationComplete;
    private boolean engineWasReady;
    private boolean loadedWithoutProtection;
    private boolean destroying;
    private volatile String lastPageUrl = "";
    private String findQuery = "";
    private ValueCallback<Uri[]> filePathCallback;
    private boolean updateCheckRunning;
    private boolean updateReceiverRegistered;
    private AppUpdateChecker.UpdateInfo pendingUpdate;
    private long pendingDownloadId = -1L;
    private File pendingApkFile;

    private final BroadcastReceiver updateDownloadReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                return;
            }
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (id == pendingDownloadId) onUpdateDownloadComplete(id);
        }
    };

    private final Runnable initializationTimeout = () -> {
        if (destroying || engineInitializationComplete) return;
        engineInitializationComplete = true;
        loadPendingTabs();
        showToast("Ad blocker is still updating; available rules are active");
    };

    private static final class Tab {
        final WebView webView;
        final boolean privateTab;
        volatile String title = "New tab";
        volatile String url = "";
        volatile String pageUrl = "";
        String pendingUrl;

        Tab(WebView webView, boolean privateTab) {
            this.webView = webView;
            this.privateTab = privateTab;
        }
    }

    private static final class BrowserListItem {
        final String title;
        final String subtitle;
        final String meta;
        final boolean privateTab;
        final boolean openable;
        final Tab tab;
        final BrowserData.Entry entry;

        BrowserListItem(Tab tab) {
            this.tab = tab;
            this.entry = null;
            this.privateTab = tab.privateTab;
            this.openable = true;
            this.title = tab.title == null || tab.title.trim().isEmpty()
                    ? BrowserData.displayUrl(tab.url) : tab.title;
            this.subtitle = BrowserData.displayUrl(tab.url);
            this.meta = tab.privateTab ? "Incognito" : "Normal tab";
        }

        BrowserListItem(BrowserData.Entry entry) {
            this(entry, true);
        }

        BrowserListItem(BrowserData.Entry entry, boolean openable) {
            this.tab = null;
            this.entry = entry;
            this.privateTab = false;
            this.openable = openable;
            this.title = entry.title;
            this.subtitle = BrowserData.displayUrl(entry.url);
            this.meta = entry.time > 0L
                    ? android.text.format.DateFormat.format("MMM d, h:mm a", entry.time).toString()
                    : "";
        }
    }

    private final class BrowserListAdapter extends ArrayAdapter<BrowserListItem> {
        private AlertDialog dialog;

        BrowserListAdapter(List<BrowserListItem> items) {
            super(MainActivity.this, R.layout.list_item_browser, items);
        }

        void setDialog(AlertDialog dialog) {
            this.dialog = dialog;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            if (row == null) {
                row = LayoutInflater.from(getContext()).inflate(
                        R.layout.list_item_browser, parent, false);
            }
            BrowserListItem item = getItem(position);
            if (item == null) return row;

            boolean dark = data.isDarkMode();
            int primary = dark ? Color.WHITE : Color.rgb(20, 25, 35);
            int secondary = dark ? Color.rgb(176, 186, 204) : Color.rgb(90, 100, 115);
            int metaColor = item.privateTab
                    ? dark ? Color.rgb(197, 168, 255) : Color.rgb(103, 80, 164)
                    : secondary;
            TextView title = row.findViewById(R.id.item_title);
            TextView subtitle = row.findViewById(R.id.item_subtitle);
            TextView meta = row.findViewById(R.id.item_meta);
            title.setText(item.title);
            subtitle.setText(item.subtitle);
            meta.setText(item.meta);
            title.setTextColor(primary);
            subtitle.setTextColor(secondary);
            meta.setTextColor(metaColor);
            row.setBackgroundColor(dark ? Color.rgb(24, 32, 48) : Color.WHITE);

            Button close = row.findViewById(R.id.item_close);
            close.setVisibility(item.tab == null ? View.GONE : View.VISIBLE);
            close.setTextColor(primary);
            close.setContentDescription(item.privateTab ? "Close incognito tab" : "Close tab");
            if (item.tab == null) {
                close.setOnClickListener(null);
            } else {
                close.setOnClickListener(view -> {
                    closeTab(item.tab);
                    if (dialog != null) dialog.dismiss();
                });
            }
            return row;
        }
    }

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        data = new BrowserData(this);
        adblock = new AdblockManager(this);
        registerUpdateDownloadReceiver();
        buildUi();
        applyTheme();
        setupServiceWorker();

        String initialUrl = getIntent() != null && getIntent().getDataString() != null
                ? getIntent().getDataString() : HOME_URL;
        if (!BrowserData.isWebUrl(initialUrl)) {
            openExternal(initialUrl);
            initialUrl = HOME_URL;
        }
        Tab first = addTab(false, null, true);
        if (first != null) loadTabUrl(first, initialUrl);

        adblock.initialize((ready, message) -> {
            if (destroying) return;
            boolean becameReady = ready && !engineWasReady;
            engineWasReady = ready;
            engineInitializationComplete = true;
            loadPendingTabs();
            boolean fullFilterSetReady = ready && message != null
                    && message.startsWith("Advanced protection ready");
            if ((becameReady && loadedWithoutProtection || fullFilterSetReady)
                    && activeTab != null && BrowserData.isWebUrl(activeTab.url)
                    && activeTab.webView.getUrl() != null) {
                loadedWithoutProtection = false;
                activeTab.webView.reload();
            }
            updateShieldButton();
            updateNavigationState();
            if (!ready) showToast(message);
        });
        mainHandler.postDelayed(initializationTimeout, INITIALIZATION_TIMEOUT_MS);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null || intent.getDataString() == null) return;
        String url = intent.getDataString();
        if (BrowserData.isWebUrl(url) && activeTab != null) {
            loadTabUrl(activeTab, url);
        } else {
            openExternal(url);
        }
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(11, 16, 32));

        // Chrome-style address bar. It collapses while the page is scrolled down.
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(2), dp(6), dp(2));

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressBar.setHint("Search or enter address");
        addressBar.setTextSize(16);
        addressBar.setMinHeight(dp(48));
        addressBar.setSelectAllOnFocus(true);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setContentDescription("Search or enter address");
        addressBar.setOnFocusChangeListener((view, focused) -> {
            addressFocused = focused;
            if (focused) {
                setTopBarVisible(true);
                addressBar.selectAll();
            }
        });
        addressBar.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                submitAddress();
                return true;
            }
            return false;
        });
        topBar.addView(addressBar, new LinearLayout.LayoutParams(0, dp(48), 1.0f));

        shieldButton = makeButton("Shield On", "Shield settings");
        shieldButton.setTextSize(12);
        shieldButton.setOnClickListener(view -> showShield());
        topBar.addView(shieldButton, new LinearLayout.LayoutParams(dp(78), dp(48)));
        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        webContainer = new FrameLayout(this);
        root.addView(webContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        // Persistent bottom navigation, similar to Chrome's mobile toolbar.
        navigationBar = new LinearLayout(this);
        navigationBar.setOrientation(LinearLayout.HORIZONTAL);
        navigationBar.setGravity(android.view.Gravity.CENTER);
        navigationBar.setPadding(dp(2), dp(2), dp(2), dp(2));

        backButton = makeBottomButton("Back", "Back");
        backButton.setOnClickListener(view -> goBack());
        navigationBar.addView(backButton, navParams());

        forwardButton = makeBottomButton("Forward", "Forward");
        forwardButton.setOnClickListener(view -> goForward());
        navigationBar.addView(forwardButton, navParams());

        reloadButton = makeBottomButton("Reload", "Reload");
        reloadButton.setOnClickListener(view -> reloadOrStop());
        navigationBar.addView(reloadButton, navParams());

        addressButton = makeBottomButton("Address", "Show address bar");
        addressButton.setOnClickListener(view -> showAddressBar());
        navigationBar.addView(addressButton, navParams());

        tabsButton = makeBottomButton("Tabs 1", "Tabs");
        tabsButton.setOnClickListener(view -> showTabs());
        navigationBar.addView(tabsButton, navParams());

        menuButton = makeBottomButton("Menu", "Open browser menu");
        menuButton.setOnClickListener(view -> showMenu());
        navigationBar.addView(menuButton, navParams());
        root.addView(navigationBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        applySystemWindowInsets();
    }

    private void applySystemWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void setTopBarVisible(boolean visible) {
        if (topBar == null || topBarVisible == visible) return;
        topBarVisible = visible;
        topBar.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible && addressBar != null) addressBar.clearFocus();
    }

    private void showAddressBar() {
        setTopBarVisible(true);
        if (addressBar != null) {
            addressBar.requestFocus();
            addressBar.selectAll();
        }
    }

    private void onWebViewScroll(WebView webView, int scrollY, int oldScrollY) {
        if (destroying || addressFocused || tabFor(webView) != activeTab) return;
        if (scrollY <= dp(8) || scrollY < oldScrollY) {
            setTopBarVisible(true);
        } else if (scrollY > oldScrollY + dp(12)) {
            setTopBarVisible(false);
        }
    }

    private LinearLayout.LayoutParams navParams() {
        return new LinearLayout.LayoutParams(0, dp(56), 1.0f);
    }

    private Button makeButton(String text, String description) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setGravity(android.view.Gravity.CENTER);
        button.setContentDescription(description);
        return button;
    }

    private Button makeBottomButton(String text, String description) {
        Button button = makeButton(text, description);
        button.setTextSize(11);
        button.setMinWidth(0);
        button.setPadding(dp(2), 0, dp(2), 0);
        return button;
    }

    private GradientDrawable roundedBackground(int fill, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(10));
        background.setColor(fill);
        background.setStroke(dp(1), stroke);
        return background;
    }

    private void styleButton(Button button, boolean dark) {
        if (button == null) return;
        button.setBackground(roundedBackground(
                dark ? Color.rgb(24, 32, 48) : Color.WHITE,
                dark ? Color.rgb(45, 55, 75) : Color.rgb(215, 222, 230)));
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 25, 35));
    }

    private void styleBottomButton(Button button, boolean dark) {
        if (button == null) return;
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 25, 35));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void setupServiceWorker() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ServiceWorkerController controller = ServiceWorkerController.getInstance();
                controller.setServiceWorkerClient(new ServiceWorkerClient() {
                    @Override
                    public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                        return interceptRequest(request, null);
                    }
                });
            }
        } catch (Throwable ignored) {
            // Regular WebView interception remains active on older providers.
        }
    }

    private WebView createWebView() {
        WebView webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setSupportZoom(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                WebSettingsCompat.setSafeBrowsingEnabled(settings, true);
            }
        } catch (Throwable ignored) {
            // Safe Browsing is enabled by the WebView provider when supported.
        }
        applyWebTheme(webView);

        webView.setWebChromeClient(new BrowserChromeClient());
        webView.setWebViewClient(new BrowserWebViewClient());
        webView.setDownloadListener(this::download);
        webView.addJavascriptInterface(new ShieldLiteBridge(webView), BRIDGE_NAME);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);
        installDocumentStartScript(webView);
        webView.setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) ->
                onWebViewScroll(webView, scrollY, oldScrollY));
        return webView;
    }

    private void installDocumentStartScript(WebView webView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(webView, DOCUMENT_START_SCRIPT,
                        Collections.singleton("*"));
            }
        } catch (Throwable ignored) {
            // The onPageFinished fallback below still applies cosmetic rules.
        }
    }

    private Tab addTab(boolean privateTab, String url, boolean select) {
        if (tabs.size() >= MAX_TABS) {
            showToast("Tab limit reached (" + MAX_TABS + ")");
            return null;
        }
        WebView webView = createWebView();
        Tab tab = new Tab(webView, privateTab);
        tab.title = privateTab ? "Incognito" : "New tab";
        tabs.add(tab);
        if (privateTab) showToast("Incognito tab opened — history is not saved");
        tabLookup.put(webView, tab);
        if (select) setActiveTab(tab);
        if (url != null && !url.isEmpty()) loadTabUrl(tab, url);
        updateTabButton();
        return tab;
    }

    private void setActiveTab(Tab tab) {
        if (tab == null || destroying) return;
        if (activeTab != null && activeTab.webView.getParent() instanceof ViewGroup) {
            ((ViewGroup) activeTab.webView.getParent()).removeView(activeTab.webView);
        }
        activeTab = tab;
        setTopBarVisible(true);
        webContainer.removeAllViews();
        webContainer.addView(tab.webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!addressFocused) addressBar.setText(tab.url);
        updateTabButton();
        updateShieldButton();
        updateNavigationState();
    }

    private Tab tabFor(WebView webView) {
        if (webView == null) return null;
        synchronized (tabLookup) {
            return tabLookup.get(webView);
        }
    }

    private void loadTabUrl(Tab tab, String url) {
        if (tab == null || url == null || url.trim().isEmpty()) return;
        String value = url.trim();
        tab.url = value;
        tab.pageUrl = value;
        tab.title = BrowserData.displayUrl(value);
        lastPageUrl = value;
        if (tab == activeTab) {
            setTopBarVisible(true);
            if (!addressFocused) addressBar.setText(value);
        }
        if (!engineInitializationComplete) {
            tab.pendingUrl = value;
            updateNavigationState();
            return;
        }
        tab.pendingUrl = null;
        if (!adblock.isReady()) loadedWithoutProtection = true;
        try {
            tab.webView.loadUrl(value);
        } catch (Throwable error) {
            showToast("Could not open this address");
        }
    }

    private void loadPendingTabs() {
        for (Tab tab : tabs) {
            if (tab.pendingUrl == null) continue;
            String url = tab.pendingUrl;
            tab.pendingUrl = null;
            if (!adblock.isReady()) loadedWithoutProtection = true;
            try {
                tab.webView.loadUrl(url);
            } catch (Throwable ignored) {
                // Keep the address so the user can retry.
            }
        }
    }

    private void submitAddress() {
        if (activeTab == null) return;
        setTopBarVisible(true);
        String url = data.urlFromInput(addressBar.getText().toString());
        addressBar.clearFocus();
        if (url == null) return;
        if (BrowserData.isWebUrl(url)) {
            loadTabUrl(activeTab, url);
        } else {
            openExternal(url);
        }
    }

    private void goBack() {
        if (activeTab != null && activeTab.webView.canGoBack()) activeTab.webView.goBack();
    }

    private void goForward() {
        if (activeTab != null && activeTab.webView.canGoForward()) activeTab.webView.goForward();
    }

    private void goHome() {
        if (activeTab != null) loadTabUrl(activeTab, HOME_URL);
    }

    private void reloadOrStop() {
        if (activeTab == null) return;
        if (activeTab.webView.getProgress() < 100) activeTab.webView.stopLoading();
        else activeTab.webView.reload();
    }

    private void updateNavigationState() {
        if (backButton == null) return;
        boolean hasTab = activeTab != null;
        setButtonEnabled(backButton, hasTab && activeTab.webView.canGoBack());
        setButtonEnabled(forwardButton, hasTab && activeTab.webView.canGoForward());
        setButtonEnabled(reloadButton, hasTab);
        setButtonEnabled(addressButton, hasTab);
        setButtonEnabled(shieldButton, hasTab);
        if (hasTab && !addressFocused) addressBar.setText(activeTab.url);
    }

    private void setButtonEnabled(Button button, boolean enabled) {
        if (button == null) return;
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1.0f : 0.45f);
    }

    private void updateTabButton() {
        if (tabsButton == null) return;
        boolean incognito = activeTab != null && activeTab.privateTab;
        tabsButton.setText(incognito ? "Incognito" : "Tabs " + tabs.size());
        tabsButton.setContentDescription(incognito
                ? "Incognito tab. Open tab switcher"
                : tabs.size() + " open tabs");
        if (addressBar != null) {
            addressBar.setHint(incognito
                    ? "Incognito tab — search or enter address"
                    : "Search or enter address");
        }
        boolean dark = data != null && data.isDarkMode();
        tabsButton.setTextColor(incognito
                ? dark ? Color.rgb(197, 168, 255) : Color.rgb(103, 80, 164)
                : dark ? Color.WHITE : Color.rgb(20, 25, 35));
    }

    private int shieldColor(boolean enabled) {
        boolean dark = data != null && data.isDarkMode();
        if (enabled) return dark ? Color.rgb(119, 224, 181) : Color.rgb(0, 120, 80);
        return dark ? Color.rgb(255, 120, 120) : Color.rgb(180, 50, 50);
    }

    private void updateShieldButton() {
        if (shieldButton == null || adblock == null) return;
        boolean enabled = activeTab != null && adblock.isProtectionEnabled(activeTab.pageUrl);
        shieldButton.setText(enabled ? "Shield On" : "Shield Off");
        shieldButton.setTextColor(shieldColor(enabled));
        shieldButton.setContentDescription(enabled
                ? "Shield is on for this site. Open Shield settings"
                : "Shield is off for this site. Open Shield settings");
    }

    private void applyTheme() {
        if (root == null || data == null) return;
        boolean dark = data.isDarkMode();
        int background = dark ? Color.rgb(11, 16, 32) : Color.rgb(245, 247, 250);
        int foreground = dark ? Color.WHITE : Color.rgb(20, 25, 35);
        root.setBackgroundColor(background);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        int systemUiVisibility = getWindow().getDecorView().getSystemUiVisibility();
        if (!dark) {
            systemUiVisibility |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                systemUiVisibility |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            systemUiVisibility &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                systemUiVisibility &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        getWindow().getDecorView().setSystemUiVisibility(systemUiVisibility);
        if (topBar != null) topBar.setBackgroundColor(background);
        if (navigationBar != null) {
            navigationBar.setBackgroundColor(dark ? Color.rgb(15, 23, 42) : Color.rgb(232, 238, 244));
        }
        if (addressBar != null) {
            addressBar.setTextColor(foreground);
            addressBar.setHintTextColor(dark ? Color.rgb(160, 170, 190) : Color.GRAY);
            addressBar.setBackground(roundedBackground(
                    dark ? Color.rgb(24, 32, 48) : Color.WHITE,
                    dark ? Color.rgb(45, 55, 75) : Color.rgb(215, 222, 230)));
            addressBar.setPadding(dp(12), dp(4), dp(12), dp(4));
        }
        styleButton(shieldButton, dark);
        for (Button button : new Button[]{backButton, forwardButton, reloadButton,
                addressButton, tabsButton, menuButton}) {
            styleBottomButton(button, dark);
        }
        for (Tab tab : tabs) applyWebTheme(tab.webView);
        updateShieldButton();
        updateTabButton();
    }

    private void applyWebTheme(WebView webView) {
        if (webView == null || data == null) return;
        boolean dark = data.isDarkMode();
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                WebSettingsCompat.setForceDark(webView.getSettings(), dark
                        ? WebSettingsCompat.FORCE_DARK_ON : WebSettingsCompat.FORCE_DARK_OFF);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.getSettings(), dark);
            }
        } catch (Throwable ignored) {
            // The native dark app theme still applies if a provider lacks dark mode.
        }
    }

    private void registerUpdateDownloadReceiver() {
        try {
            ContextCompat.registerReceiver(this, updateDownloadReceiver,
                    new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            updateReceiverRegistered = true;
        } catch (Throwable ignored) {
            // onResume also checks the download status if receiver registration is unavailable.
        }
    }

    private String currentVersionName() {
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return version == null || version.isEmpty() ? "unknown" : version;
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private boolean canInstallPackages() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || getPackageManager().canRequestPackageInstalls();
    }

    private void checkForAppUpdate() {
        if (updateCheckRunning) {
            showToast("An update check is already running");
            return;
        }
        updateCheckRunning = true;
        showToast("Checking for updates…");
        AppUpdateChecker.check(currentVersionName(), (update, error) -> runOnUiThread(() -> {
            updateCheckRunning = false;
            if (destroying) return;
            if (error != null || update == null) {
                showUpdateCheckError(error);
            } else if (!update.newer) {
                showUpToDate(update);
            } else {
                showUpdateAvailable(update);
            }
        }));
    }

    private void showUpdateCheckError(String error) {
        String detail = error == null || error.trim().isEmpty()
                ? "The update service could not be reached" : error;
        new AlertDialog.Builder(this)
                .setTitle("Update check failed")
                .setMessage("Could not check for the latest ShieldLite version.\n" + detail
                        + "\n\nYou can still open the releases page.")
                .setPositiveButton("Open releases", (dialog, which) ->
                        openExternal(AppUpdateChecker.RELEASES_PAGE))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showUpToDate(AppUpdateChecker.UpdateInfo update) {
        String latest = update.tag == null || update.tag.isEmpty() ? "unknown" : update.tag;
        new AlertDialog.Builder(this)
                .setTitle("ShieldLite is up to date")
                .setMessage("Installed version: " + currentVersionName()
                        + "\nLatest release: " + latest)
                .setPositiveButton("OK", null)
                .setNeutralButton("Release page", (dialog, which) ->
                        openExternal(update.releaseUrl))
                .show();
    }

    private void showUpdateAvailable(AppUpdateChecker.UpdateInfo update) {
        String latest = update.tag == null || update.tag.isEmpty() ? "latest release" : update.tag;
        String message = "Installed version: " + currentVersionName()
                + "\nLatest release: " + latest + "\n\n";
        if (update.apkUrl.isEmpty()) {
            message += "This release does not contain a downloadable APK. Open the release page to get it.";
        } else {
            message += "Download the latest APK and open Android's installer? You will confirm the installation.";
        }
        new AlertDialog.Builder(this)
                .setTitle("Update ShieldLite")
                .setMessage(message)
                .setPositiveButton(update.apkUrl.isEmpty() ? "Open release" : "Download & install",
                        (dialog, which) -> {
                            if (update.apkUrl.isEmpty()) openExternal(update.releaseUrl);
                            else requestUpdateDownload(update);
                        })
                .setNeutralButton("Release page", (dialog, which) -> openExternal(update.releaseUrl))
                .setNegativeButton("Later", null)
                .show();
    }

    private void requestUpdateDownload(AppUpdateChecker.UpdateInfo update) {
        if (update == null || update.apkUrl == null || update.apkUrl.isEmpty()) {
            if (update != null) openExternal(update.releaseUrl);
            return;
        }
        if (pendingDownloadId >= 0) {
            showToast("An update download is already in progress");
            return;
        }
        pendingUpdate = update;
        pendingApkFile = null;
        if (!canInstallPackages()) {
            requestUnknownAppSources();
        } else {
            startApkDownload(update);
        }
    }

    private void requestUnknownAppSources() {
        if (canInstallPackages()) {
            if (pendingDownloadId < 0 && pendingApkFile != null && pendingApkFile.isFile()) {
                installDownloadedApk();
            } else if (pendingUpdate != null) {
                startApkDownload(pendingUpdate);
            }
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQUEST_UNKNOWN_APP_SOURCES);
        } catch (Throwable error) {
            showToast("Allow unknown app installation in system settings, then try again");
        }
    }

    private void startApkDownload(AppUpdateChecker.UpdateInfo update) {
        if (update == null || pendingDownloadId >= 0) return;
        File directory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) {
            showToast("Download storage is unavailable; open the release page instead");
            clearPendingUpdate();
            return;
        }
        if (!directory.exists() && !directory.mkdirs()) {
            showToast("Could not create the update download folder");
            clearPendingUpdate();
            return;
        }

        String name = update.apkName == null || update.apkName.isEmpty()
                ? "ShieldLite-update.apk" : update.apkName;
        name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) name += ".apk";
        File target = new File(directory, name);
        if (target.exists() && !target.delete()) {
            showToast("Could not replace the previous update file");
            clearPendingUpdate();
            return;
        }

        DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            showToast("Downloads are unavailable");
            clearPendingUpdate();
            return;
        }

        try {
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(update.apkUrl));
            request.setMimeType("application/vnd.android.package-archive");
            request.addRequestHeader("User-Agent", "ShieldLite-App-Updater");
            request.setTitle("ShieldLite update");
            request.setDescription(update.tag);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(true);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            pendingApkFile = target;
            pendingDownloadId = manager.enqueue(request);
            showToast("Downloading ShieldLite " + update.tag + "…");
        } catch (Throwable error) {
            clearPendingUpdate();
            showToast("Could not start the update download");
        }
    }

    private void onUpdateDownloadComplete(long id) {
        if (id != pendingDownloadId) return;
        pendingDownloadId = -1L;
        installDownloadedApk();
    }

    /** Covers devices where the download-complete receiver was not registered. */
    private void checkPendingDownloadStatus() {
        if (pendingDownloadId < 0) return;
        DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) return;
        android.database.Cursor cursor = null;
        try {
            cursor = manager.query(new DownloadManager.Query().setFilterById(pendingDownloadId));
            if (cursor == null || !cursor.moveToFirst()) return;
            int statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
            if (statusIndex < 0) return;
            int status = cursor.getInt(statusIndex);
            if (status == DownloadManager.STATUS_FAILED) {
                showToast("The update download failed; try again or use the release page");
                clearPendingUpdate();
            } else if (status == DownloadManager.STATUS_SUCCESSFUL) {
                pendingDownloadId = -1L;
                installDownloadedApk();
            }
        } catch (Throwable ignored) {
            // Keep the pending download so a later resume can retry the status check.
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private void installDownloadedApk() {
        if (destroying) return;
        File file = pendingApkFile;
        if (file == null || !file.isFile() || file.length() == 0L) {
            showToast("The update download is incomplete");
            clearPendingUpdate();
            return;
        }
        if (!canInstallPackages()) {
            requestUnknownAppSources();
            return;
        }

        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("ShieldLite update", uri));
            startActivity(intent);
            showToast("Confirm the update in the installer");
            clearPendingUpdate();
        } catch (Throwable error) {
            AppUpdateChecker.UpdateInfo update = pendingUpdate;
            clearPendingUpdate();
            String releaseUrl = update == null ? AppUpdateChecker.RELEASES_PAGE : update.releaseUrl;
            new AlertDialog.Builder(this)
                    .setTitle("Installer unavailable")
                    .setMessage("Android could not open the package installer. You can download the APK from the release page instead.")
                    .setPositiveButton("Open release page", (dialog, which) -> openExternal(releaseUrl))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void clearPendingUpdate() {
        pendingUpdate = null;
        pendingApkFile = null;
        pendingDownloadId = -1L;
    }

    private void showBrowserList(String title, List<BrowserListItem> items,
                                 String positiveText, Runnable positiveAction,
                                 String neutralText, Runnable neutralAction) {
        ListView listView = new ListView(this);
        listView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));
        listView.setDividerHeight(dp(1));
        boolean dark = data.isDarkMode();
        listView.setBackgroundColor(dark ? Color.rgb(17, 25, 40) : Color.rgb(245, 247, 250));
        BrowserListAdapter adapter = new BrowserListAdapter(items);
        listView.setAdapter(adapter);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(listView)
                .setNegativeButton("Close", null);
        if (positiveText != null) {
            builder.setPositiveButton(positiveText, (ignored, which) -> {
                if (positiveAction != null) positiveAction.run();
            });
        }
        if (neutralText != null) {
            builder.setNeutralButton(neutralText, (ignored, which) -> {
                if (neutralAction != null) neutralAction.run();
            });
        }
        AlertDialog dialog = builder.create();
        adapter.setDialog(dialog);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            BrowserListItem item = items.get(position);
            if (item.tab == null && !item.openable) return;
            dialog.dismiss();
            if (item.tab != null) {
                setActiveTab(item.tab);
            } else if (item.entry != null && item.openable && activeTab != null) {
                loadTabUrl(activeTab, item.entry.url);
            }
        });
        dialog.show();
    }

    private void showMenu() {
        String currentUrl = activeTab == null ? "" : activeTab.url;
        String bookmarkAction = currentUrl != null && data.isBookmarked(currentUrl)
                ? "Remove bookmark" : "Add bookmark";
        String[] items = {
                "New tab", "New incognito tab", "Tabs", bookmarkAction, "Bookmarks", "History",
                "Downloads", "Find in page", "Share", "Settings", "Update app",
                "Clear browsing data", "Home", "Shield settings"
        };
        new AlertDialog.Builder(this)
                .setTitle("ShieldLite")
                .setItems(items, (dialog, which) -> {
                    String action = items[which];
                    switch (action) {
                        case "New tab":
                            addTab(false, HOME_URL, true);
                            break;
                        case "New incognito tab":
                            addTab(true, HOME_URL, true);
                            break;
                        case "Tabs":
                            showTabs();
                            break;
                        case "Add bookmark":
                        case "Remove bookmark":
                            toggleBookmark();
                            break;
                        case "Bookmarks":
                            showBookmarks();
                            break;
                        case "History":
                            showHistory();
                            break;
                        case "Downloads":
                            showDownloads();
                            break;
                        case "Find in page":
                            showFindDialog();
                            break;
                        case "Share":
                            shareCurrentPage();
                            break;
                        case "Settings":
                            showSettings();
                            break;
                        case "Update app":
                            checkForAppUpdate();
                            break;
                        case "Clear browsing data":
                            showClearDataDialog();
                            break;
                        case "Home":
                            goHome();
                            break;
                        case "Shield settings":
                            showShield();
                            break;
                        default:
                            break;
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showTabs() {
        List<BrowserListItem> items = new ArrayList<>();
        for (Tab tab : tabs) items.add(new BrowserListItem(tab));
        showBrowserList("Tabs (" + tabs.size() + ")", items,
                "New tab", () -> addTab(false, HOME_URL, true),
                "Incognito", () -> addTab(true, HOME_URL, true));
    }

    private void closeTab(Tab tab) {
        if (tab == null || destroying) return;
        if (tabs.size() == 1) {
            tab.url = "";
            tab.pageUrl = "";
            tab.title = tab.privateTab ? "Incognito" : "New tab";
            tab.pendingUrl = null;
            if (!addressFocused) addressBar.setText("");
            tab.webView.loadUrl("about:blank");
            updateShieldButton();
            updateNavigationState();
            return;
        }
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        tabs.remove(index);
        tabLookup.remove(tab.webView);
        if (activeTab == tab) {
            Tab next = tabs.get(Math.max(0, index - 1));
            setActiveTab(next);
        }
        tab.webView.stopLoading();
        tab.webView.destroy();
        updateTabButton();
        updateShieldButton();
    }

    private void toggleBookmark() {
        if (activeTab == null || !BrowserData.isWebUrl(activeTab.url)) {
            showToast("Open a web page first");
            return;
        }
        String url = activeTab.url;
        if (data.isBookmarked(url)) {
            data.removeBookmark(url);
            showToast("Bookmark removed");
        } else {
            data.addBookmark(activeTab.title, url);
            showToast("Bookmark saved");
        }
    }

    private void showBookmarks() {
        List<BrowserData.Entry> bookmarks = data.getBookmarks();
        if (bookmarks.isEmpty()) {
            showToast("No bookmarks yet");
            return;
        }
        List<BrowserListItem> items = new ArrayList<>();
        for (BrowserData.Entry entry : bookmarks) items.add(new BrowserListItem(entry));
        showBrowserList("Bookmarks", items, "Add current", () -> {
            if (activeTab != null) data.addBookmark(activeTab.title, activeTab.url);
        }, "Remove current", () -> {
            if (activeTab != null) data.removeBookmark(activeTab.url);
        });
    }

    private void showHistory() {
        List<BrowserData.Entry> history = data.getHistory();
        if (history.isEmpty()) {
            showToast("No browsing history");
            return;
        }
        List<BrowserListItem> items = new ArrayList<>();
        for (BrowserData.Entry entry : history) items.add(new BrowserListItem(entry));
        showBrowserList("History", items, null, null, "Clear history", () -> {
            data.clearHistory();
            showToast("History cleared");
        });
    }

    private void showDownloads() {
        List<BrowserData.Entry> downloads = data.getDownloads();
        if (downloads.isEmpty()) {
            showToast("No downloads yet");
            return;
        }
        List<BrowserListItem> items = new ArrayList<>();
        for (BrowserData.Entry entry : downloads) items.add(new BrowserListItem(entry, false));
        showBrowserList("Downloads", items, null, null, "Clear list", () -> {
            data.clearDownloads();
            showToast("Download list cleared");
        });
    }

    private void showShield() {
        if (activeTab == null) return;
        String url = activeTab.pageUrl;
        String host = adblock.getProtectionHost(url);
        boolean enabled = adblock.isProtectionEnabled(url);
        String message = (host.isEmpty() ? "No web page selected" : host)
                + "\nShield: " + (enabled ? "ON" : "OFF")
                + "\nBlocked this session: " + adblock.getSessionBlockedCount()
                + "\nTotal blocked: " + adblock.getBlockedCount()
                + "\nCached filter lists: " + adblock.getFilterSourceCount()
                + (adblock.isUpdating() ? "\nFilter update in progress…" : "");
        new AlertDialog.Builder(this)
                .setTitle("Shield")
                .setMessage(message)
                .setPositiveButton(enabled ? "Turn off for site" : "Turn on for site",
                        (dialog, which) -> toggleSiteProtection())
                .setNeutralButton("Update filters", (dialog, which) -> updateFilters())
                .setNegativeButton("Close", null)
                .show();
    }

    private void toggleSiteProtection() {
        if (activeTab == null || !BrowserData.isWebUrl(activeTab.pageUrl)) {
            showToast("Open a web page first");
            return;
        }
        if (!adblock.isGloballyEnabled()) {
            adblock.setGloballyEnabled(true);
            adblock.setProtectionEnabled(activeTab.pageUrl, true);
        } else {
            boolean enabled = adblock.isProtectionEnabled(activeTab.pageUrl);
            adblock.setProtectionEnabled(activeTab.pageUrl, !enabled);
        }
        activeTab.webView.reload();
        updateShieldButton();
        showToast(adblock.isProtectionEnabled(activeTab.pageUrl)
                ? "Shield turned on for this site" : "Shield turned off for this site");
    }

    private void showSettings() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        layout.setPadding(padding, padding / 2, padding, 0);

        CheckBox shield = new CheckBox(this);
        shield.setText("Block ads and trackers");
        shield.setChecked(adblock.isGloballyEnabled());
        shield.setOnCheckedChangeListener((view, checked) -> {
            adblock.setGloballyEnabled(checked);
            if (activeTab != null) activeTab.webView.reload();
            updateShieldButton();
        });
        layout.addView(shield);

        CheckBox dark = new CheckBox(this);
        dark.setText("Dark theme");
        dark.setChecked(data.isDarkMode());
        dark.setOnCheckedChangeListener((view, checked) -> {
            data.setDarkMode(checked);
            applyTheme();
        });
        layout.addView(dark);

        android.widget.TextView searchLabel = new android.widget.TextView(this);
        searchLabel.setText("Search engine");
        searchLabel.setPadding(0, dp(12), 0, 0);
        layout.addView(searchLabel);

        Spinner search = new Spinner(this);
        String[] engines = {"Google", "DuckDuckGo", "Bing"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, engines);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        search.setAdapter(adapter);
        String selected = data.getSearchEngine();
        search.setSelection("duckduckgo".equals(selected) ? 1 : "bing".equals(selected) ? 2 : 0);
        search.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                data.setSearchEngine(position == 1 ? "duckduckgo" : position == 2 ? "bing" : "google");
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        layout.addView(search);

        Button update = new Button(this);
        update.setText("Update filter lists");
        update.setOnClickListener(view -> {
            update.setEnabled(false);
            adblock.refresh((success, message) -> {
                update.setEnabled(true);
                showToast(message);
                if (success && activeTab != null && BrowserData.isWebUrl(activeTab.url)) {
                    activeTab.webView.reload();
                }
                updateShieldButton();
            });
        });
        layout.addView(update);

        Button appUpdate = new Button(this);
        appUpdate.setText("Update app");
        appUpdate.setOnClickListener(view -> checkForAppUpdate());
        layout.addView(appUpdate);

        Button clear = new Button(this);
        clear.setText("Clear browsing data");
        clear.setOnClickListener(view -> showClearDataDialog());
        layout.addView(clear);

        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setView(layout)
                .setPositiveButton("Done", null)
                .show();
    }

    private void updateFilters() {
        if (adblock.isUpdating()) {
            showToast("A filter update is already running");
            return;
        }
        showToast("Updating filter lists…");
        adblock.refresh((success, message) -> {
            showToast(message);
            if (success && activeTab != null && BrowserData.isWebUrl(activeTab.url)) {
                activeTab.webView.reload();
            }
            updateShieldButton();
        });
    }

    private void showClearDataDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        layout.setPadding(padding, padding / 2, padding, 0);
        CheckBox history = new CheckBox(this);
        history.setText("Browsing history");
        history.setChecked(true);
        layout.addView(history);
        CheckBox cookies = new CheckBox(this);
        cookies.setText("Cookies and site data");
        cookies.setChecked(true);
        layout.addView(cookies);
        CheckBox cache = new CheckBox(this);
        cache.setText("Cached images and files");
        cache.setChecked(true);
        layout.addView(cache);

        new AlertDialog.Builder(this)
                .setTitle("Clear browsing data")
                .setView(layout)
                .setPositiveButton("Clear", (dialog, which) -> {
                    if (history.isChecked()) data.clearHistory();
                    if (cookies.isChecked()) {
                        CookieManager.getInstance().removeAllCookies(null);
                        for (Tab tab : tabs) {
                            tab.webView.clearFormData();
                            tab.webView.clearSslPreferences();
                        }
                    }
                    if (cache.isChecked()) {
                        for (Tab tab : tabs) tab.webView.clearCache(true);
                    }
                    showToast("Browsing data cleared");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showFindDialog() {
        if (activeTab == null) return;
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Find in page");
        input.setText(findQuery);
        input.selectAll();
        new AlertDialog.Builder(this)
                .setTitle("Find in page")
                .setView(input)
                .setPositiveButton("Find", (dialog, which) -> {
                    findQuery = input.getText().toString();
                    if (!findQuery.isEmpty()) activeTab.webView.findAllAsync(findQuery);
                })
                .setNeutralButton("Next", (dialog, which) -> {
                    if (!findQuery.isEmpty()) activeTab.webView.findNext(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareCurrentPage() {
        if (activeTab == null || !BrowserData.isWebUrl(activeTab.url)) {
            showToast("Open a web page first");
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, activeTab.title);
        share.putExtra(Intent.EXTRA_TEXT, activeTab.url);
        try {
            startActivity(Intent.createChooser(share, "Share link"));
        } catch (ActivityNotFoundException error) {
            showToast("No sharing app is available");
        }
    }

    private void openExternal(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            if (intent.resolveActivity(getPackageManager()) != null) startActivity(intent);
            else showToast("No app can open this link");
        } catch (ActivityNotFoundException error) {
            showToast("No app can open this link");
        }
    }

    private boolean handleUrl(String url) {
        if (url == null) return true;
        if (BrowserData.isWebUrl(url) || url.startsWith("about:") || url.startsWith("data:")) {
            return false;
        }
        if (url.startsWith("javascript:") || url.startsWith("file:")) return true;
        openExternal(url);
        return true;
    }

    private WebResourceResponse interceptRequest(WebResourceRequest request, WebView view) {
        if (request == null || request.getUrl() == null || adblock == null) return null;
        try {
            String url = request.getUrl().toString();
            if (!BrowserData.isWebUrl(url)) return null;
            Tab tab = tabFor(view);
            String pageUrl = tab == null ? lastPageUrl : tab.pageUrl;
            Map<String, String> headers = request.getRequestHeaders();
            String referer = header(headers, "Referer");
            String origin = header(headers, "Origin");
            String source = BrowserData.isWebUrl(pageUrl) ? pageUrl : "";
            if (source.isEmpty() && BrowserData.isWebUrl(referer)) source = referer;
            if (source.isEmpty() && BrowserData.isWebUrl(origin)) source = origin;
            if (request.isForMainFrame()) source = url;

            if (!adblock.isProtectionEnabled(source)) return null;
            String accept = header(headers, "Accept");
            String type = requestType(request, headers, accept);
            if (request.isForMainFrame()) type = "document";
            BlockDecision decision = adblock.checkNetworkRequest(url, source, type);
            if (decision == null) return null;
            if (decision.getException() && !decision.getImportant()) return null;

            String rewritten = decision.getRewrittenUrl();
            if (rewritten != null && !rewritten.isEmpty() && !rewritten.equals(url)) {
                WebResourceResponse rewriteResponse = fetchRewrittenRequest(request, rewritten);
                if (rewriteResponse != null) return rewriteResponse;
            }

            String redirect = decision.getRedirect();
            if (redirect != null && !redirect.isEmpty()) {
                WebResourceResponse dataResponse = responseFromDataUrl(redirect);
                if (dataResponse != null) {
                    if (decision.getMatched()) adblock.onBlocked();
                    return dataResponse;
                }
                if (BrowserData.isWebUrl(redirect)) {
                    WebResourceResponse redirectResponse = fetchRewrittenRequest(request, redirect);
                    if (redirectResponse != null) {
                        if (decision.getMatched()) adblock.onBlocked();
                        return redirectResponse;
                    }
                }
            }

            if (decision.getMatched()) {
                adblock.onBlocked();
                return emptyResponse(type);
            }
            return null;
        } catch (Throwable ignored) {
            // Fail open for an unusual WebView request rather than breaking browsing.
            return null;
        }
    }

    private static String requestType(WebResourceRequest request, Map<String, String> headers,
                                      String accept) {
        String destination = header(headers, "Sec-Fetch-Dest");
        if (destination != null) {
            switch (destination.toLowerCase(java.util.Locale.ROOT)) {
                case "script": return "script";
                case "image": return "image";
                case "style": return "stylesheet";
                case "font": return "font";
                case "video":
                case "audio": return "media";
                case "document": return "document";
                case "iframe": return "subdocument";
                case "empty": {
                    String requestedWith = header(headers, "X-Requested-With");
                    String mode = header(headers, "Sec-Fetch-Mode");
                    if ("XMLHttpRequest".equalsIgnoreCase(requestedWith)
                            || "cors".equalsIgnoreCase(mode)) return "xmlhttprequest";
                    break;
                }
                default:
                    break;
            }
        }
        if ("XMLHttpRequest".equalsIgnoreCase(header(headers, "X-Requested-With"))) {
            return "xmlhttprequest";
        }
        return RequestTypeMapper.INSTANCE.from(request.getUrl(), accept);
    }

    private static String header(Map<String, String> headers, String name) {
        if (headers == null) return null;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private WebResourceResponse emptyResponse(String type) {
        if ("image".equals(type)) {
            return new WebResourceResponse("image/gif", "UTF-8",
                    new ByteArrayInputStream(TRANSPARENT_GIF));
        }
        return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse responseFromDataUrl(String value) {
        if (value == null || !value.startsWith("data:")) return null;
        try {
            int comma = value.indexOf(',');
            if (comma < 0) return null;
            String metadata = value.substring(5, comma);
            String payload = value.substring(comma + 1);
            boolean base64 = metadata.toLowerCase(java.util.Locale.ROOT).contains(";base64");
            byte[] bytes = base64
                    ? android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                    : Uri.decode(payload).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String mime = metadata.split(";", 2)[0];
            if (mime == null || mime.isEmpty()) mime = "text/plain";
            String charset = "UTF-8";
            for (String part : metadata.split(";")) {
                if (part.toLowerCase(java.util.Locale.ROOT).startsWith("charset=")) {
                    charset = part.substring(part.indexOf('=') + 1);
                }
            }
            return new WebResourceResponse(mime, charset, new ByteArrayInputStream(bytes));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Follows $removeparam/$redirect-rule rewrites without recursively calling WebView. */
    private WebResourceResponse fetchRewrittenRequest(WebResourceRequest request, String url) {
        if (!BrowserData.isWebUrl(url)) return null;
        String method = request.getMethod();
        if (method != null && !"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            return null;
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestMethod(method == null ? "GET" : method.toUpperCase(java.util.Locale.ROOT));
            Map<String, String> headers = request.getRequestHeaders();
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    String name = entry.getKey();
                    if (name == null || name.equalsIgnoreCase("Host")
                            || name.equalsIgnoreCase("Content-Length")
                            || name.equalsIgnoreCase("Connection")) continue;
                    connection.setRequestProperty(name, entry.getValue());
                }
            }
            connection.setRequestProperty("Accept-Encoding", "identity");
            int status = connection.getResponseCode();
            String contentType = connection.getContentType();
            String mime = mimeType(contentType, url);
            String charset = charset(contentType);
            Map<String, String> responseHeaders = new HashMap<>();
            for (Map.Entry<String, List<String>> entry : connection.getHeaderFields().entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) continue;
                responseHeaders.put(entry.getKey(), entry.getValue().get(0));
            }
            InputStream raw = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (raw == null) raw = new ByteArrayInputStream(new byte[0]);
            final HttpURLConnection opened = connection;
            InputStream stream = new FilterInputStream(raw) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        opened.disconnect();
                    }
                }
            };
            String reason = connection.getResponseMessage();
            return new WebResourceResponse(mime, charset, status,
                    reason == null ? "Response" : reason, responseHeaders, stream);
        } catch (Throwable ignored) {
            if (connection != null) connection.disconnect();
            return null;
        }
    }

    private static String mimeType(String contentType, String url) {
        if (contentType != null && contentType.contains(";")) contentType = contentType.split(";", 2)[0];
        if (contentType != null && !contentType.trim().isEmpty()) return contentType.trim();
        String path = Uri.parse(url).getPath();
        if (path != null) {
            String lower = path.toLowerCase(java.util.Locale.ROOT);
            if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript";
            if (lower.endsWith(".css")) return "text/css";
            if (lower.endsWith(".png")) return "image/png";
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
            if (lower.endsWith(".gif")) return "image/gif";
            if (lower.endsWith(".webp")) return "image/webp";
            if (lower.endsWith(".svg")) return "image/svg+xml";
            if (lower.endsWith(".mp4")) return "video/mp4";
            if (lower.endsWith(".webm")) return "video/webm";
            if (lower.endsWith(".mp3")) return "audio/mpeg";
            if (lower.endsWith(".json")) return "application/json";
        }
        return "application/octet-stream";
    }

    private static String charset(String contentType) {
        if (contentType != null) {
            for (String part : contentType.split(";")) {
                if (part.trim().toLowerCase(java.util.Locale.ROOT).startsWith("charset=")) {
                    return part.substring(part.indexOf('=') + 1).trim();
                }
            }
        }
        return "UTF-8";
    }

    private void download(String url, String userAgent, String contentDisposition,
                          String mimeType, long contentLength) {
        if (!BrowserData.isWebUrl(url)) {
            showToast("This download type is not supported by Download Manager");
            return;
        }
        try {
            String fileName = fileName(url, contentDisposition, mimeType);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            if (mimeType != null && !mimeType.isEmpty()) request.setMimeType(mimeType);
            if (userAgent != null && !userAgent.isEmpty()) {
                request.addRequestHeader("User-Agent", userAgent);
            }
            request.setTitle(fileName);
            request.setDescription("ShieldLite download");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, fileName);
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                showToast("Downloads are unavailable");
                return;
            }
            manager.enqueue(request);
            data.addDownload(fileName, url);
            showToast("Download started: " + fileName);
        } catch (Throwable error) {
            showToast("Could not start download");
        }
    }

    private static String fileName(String url, String disposition, String mimeType) {
        String name = null;
        if (disposition != null) {
            for (String part : disposition.split(";")) {
                String value = part.trim();
                if (value.toLowerCase(java.util.Locale.ROOT).startsWith("filename=")) {
                    name = value.substring(value.indexOf('=') + 1).replace("\"", "").trim();
                }
            }
        }
        if (name == null || name.isEmpty()) name = Uri.parse(url).getLastPathSegment();
        if (name == null || name.isEmpty()) name = "download";
        name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!name.contains(".") && mimeType != null) {
            String extension = android.webkit.MimeTypeMap.getSingleton()
                    .getExtensionFromMimeType(mimeType.split(";", 2)[0]);
            if (extension != null) name += "." + extension;
        }
        return name;
    }

    private void showToast(String message) {
        if (message != null && !message.isEmpty() && !destroying) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onBackPressed() {
        if (addressBar != null && addressBar.hasFocus()) {
            addressBar.clearFocus();
            return;
        }
        if (activeTab != null && activeTab.webView.canGoBack()) {
            activeTab.webView.goBack();
            return;
        }
        if (tabs.size() > 1 && activeTab != null) {
            closeTab(activeTab);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Tab tab : tabs) tab.webView.onResume();
        checkPendingDownloadStatus();
    }

    @Override
    protected void onPause() {
        for (Tab tab : tabs) tab.webView.onPause();
        if (adblock != null) adblock.flushCounters();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroying = true;
        mainHandler.removeCallbacks(initializationTimeout);
        if (updateReceiverRegistered) {
            try {
                unregisterReceiver(updateDownloadReceiver);
            } catch (Throwable ignored) {
            }
            updateReceiverRegistered = false;
        }
        clearPendingUpdate();
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        for (Tab tab : tabs) {
            try {
                tab.webView.stopLoading();
                tab.webView.destroy();
            } catch (Throwable ignored) {
            }
        }
        tabs.clear();
        tabLookup.clear();
        if (adblock != null) adblock.close();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        if (requestCode == REQUEST_UNKNOWN_APP_SOURCES) {
            if (!canInstallPackages()) {
                showToast("Allow unknown app installation to update ShieldLite");
                clearPendingUpdate();
            } else if (pendingDownloadId < 0 && pendingApkFile != null && pendingApkFile.isFile()) {
                installDownloadedApk();
            } else if (pendingUpdate != null) {
                startApkDownload(pendingUpdate);
            }
            return;
        }
        if (requestCode != REQUEST_FILE_CHOOSER || filePathCallback == null) return;
        Uri[] results = null;
        if (resultCode == RESULT_OK && intent != null) {
            if (intent.getClipData() != null) {
                int count = intent.getClipData().getItemCount();
                results = new Uri[count];
                for (int i = 0; i < count; i++) results[i] = intent.getClipData().getItemAt(i).getUri();
            } else if (intent.getData() != null) {
                results = new Uri[]{intent.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    /** Minimal synchronous bridge used only for filter resources at document start. */
    public final class ShieldLiteBridge {
        private final WebView owner;

        ShieldLiteBridge(WebView owner) {
            this.owner = owner;
        }

        private String pageUrl(String fallback) {
            Tab tab = tabFor(owner);
            if (tab != null && BrowserData.isWebUrl(tab.pageUrl)) return tab.pageUrl;
            return fallback;
        }

        @JavascriptInterface
        public boolean isProtectionEnabled(String url) {
            return adblock != null && adblock.isProtectionEnabled(pageUrl(url));
        }

        @JavascriptInterface
        public String getCosmeticResources(String url) {
            if (adblock == null) return "";
            return adblock.getCosmeticResourcesJson(pageUrl(url));
        }
    }

    private final class BrowserWebViewClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return handleUrl(request.getUrl().toString());
        }

        @Override
        @Deprecated
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handleUrl(url);
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            return interceptRequest(request, view);
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            Tab tab = tabFor(view);
            if (tab == null) return;
            tab.url = url;
            tab.pageUrl = url;
            lastPageUrl = url;
            if (tab == activeTab) {
                if (!addressFocused) addressBar.setText(url);
                progressBar.setProgress(0);
                progressBar.setVisibility(View.VISIBLE);
            }
            updateNavigationState();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            Tab tab = tabFor(view);
            if (tab == null) return;
            tab.url = url;
            tab.pageUrl = url;
            if (!tab.privateTab && BrowserData.isWebUrl(url)) {
                data.addHistory(tab.title, url);
            }
            if (tab == activeTab) {
                if (!addressFocused) addressBar.setText(url);
                progressBar.setProgress(100);
                progressBar.setVisibility(View.GONE);
            }
            // Retry if the engine finished initializing after document start.
            view.evaluateJavascript(DOCUMENT_START_SCRIPT, null);
            updateNavigationState();
            updateShieldButton();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request.isForMainFrame()) {
                showToast("Could not load page: " + error.getDescription());
            }
        }

        @Override
        public void onReceivedSslError(WebView view,
                                       android.webkit.SslErrorHandler handler,
                                       android.net.http.SslError error) {
            handler.cancel();
            showToast("SSL certificate error blocked");
        }
    }

    private final class BrowserChromeClient extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int progress) {
            super.onProgressChanged(view, progress);
            if (tabFor(view) != activeTab) return;
            progressBar.setProgress(progress);
            progressBar.setVisibility(progress >= 100 ? View.GONE : View.VISIBLE);
            updateNavigationState();
        }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            super.onReceivedTitle(view, title);
            Tab tab = tabFor(view);
            if (tab == null) return;
            tab.title = title == null || title.trim().isEmpty()
                    ? BrowserData.displayUrl(tab.url) : title;
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                      Message resultMsg) {
            if (destroying) return false;
            Tab source = tabFor(view);
            Tab tab = addTab(source != null && source.privateTab, null, true);
            if (tab == null) return false;
            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(tab.webView);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView view) {
            super.onCloseWindow(view);
            closeTab(tabFor(view));
        }

        @Override
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                                         FileChooserParams params) {
            if (MainActivity.this.filePathCallback != null) {
                MainActivity.this.filePathCallback.onReceiveValue(null);
            }
            MainActivity.this.filePathCallback = filePathCallback;
            try {
                Intent intent = params.createIntent();
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(intent, "Select file"), REQUEST_FILE_CHOOSER);
            } catch (Throwable error) {
                MainActivity.this.filePathCallback.onReceiveValue(null);
                MainActivity.this.filePathCallback = null;
                showToast("File picker is unavailable");
            }
            return true;
        }
    }
}
