package com.subhadip.shieldlite;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.URLUtil;

import org.json.JSONArray;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebResponse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String PREFS = "shieldlite_settings";
    private static final String HOME_URL = "https://start.duckduckgo.com";
    private static final String UBLOCK_PATH = "resource://android/assets/ublock/";
    private static final String UBLOCK_ID = "uBlock0@raymondhill.net";

    private static final int BG = Color.rgb(10, 15, 29);
    private static final int SURFACE = Color.rgb(22, 30, 49);
    private static final int TEXT = Color.rgb(245, 247, 252);
    private static final int MUTED = Color.rgb(151, 165, 190);
    private static final int ACCENT = Color.rgb(115, 230, 185);

    private static GeckoRuntime runtime;
    private final ArrayList<BrowserTab> tabs = new ArrayList<>();
    private final ArrayList<String> history = new ArrayList<>();

    private GeckoView geckoView;
    private BrowserTab activeTab;
    private EditText addressBar;
    private ProgressBar progressBar;
    private TextView shieldStatus;
    private boolean blockerInstalled;
    private boolean switchingTab;

    private static final class BrowserTab {
        final GeckoSession session;
        String url = HOME_URL;
        String title = "New tab";
        boolean canGoBack;
        boolean canGoForward;

        BrowserTab(GeckoSession session) {
            this.session = session;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);

        loadHistory();
        buildBrowserUi();
        initializeGecko();
    }

    private void initializeGecko() {
        try {
            if (runtime == null) {
                GeckoRuntimeSettings settings = new GeckoRuntimeSettings.Builder()
                        .javaScriptEnabled(true)
                        .consoleOutput(false)
                        .build();
                runtime = GeckoRuntime.create(getApplicationContext(), settings);
            }
            runtime.getWebExtensionController()
                    .ensureBuiltIn(UBLOCK_PATH, UBLOCK_ID)
                    .accept(extension -> runOnUiThread(() -> {
                        blockerInstalled = extension != null;
                        updateShieldStatus();
                        startFirstTab();
                    }), error -> runOnUiThread(() -> {
                        blockerInstalled = false;
                        updateShieldStatus();
                        Toast.makeText(this,
                                "uBlock Origin could not be installed. Check your connection and restart ShieldLite.",
                                Toast.LENGTH_LONG).show();
                        startFirstTab();
                    }));
        } catch (Throwable error) {
            Toast.makeText(this, "Browser engine could not start: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startFirstTab() {
        if (!tabs.isEmpty()) return;
        openNewTab(HOME_URL);
    }

    private void buildBrowserUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(12), dp(8), dp(12), dp(4));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), dp(4), dp(2), dp(10));

        TextView logo = new TextView(this);
        logo.setText("⬡");
        logo.setTextColor(ACCENT);
        logo.setTextSize(25);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(round(SURFACE, dp(13), 0, Color.TRANSPARENT));
        header.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(10), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText("ShieldLite");
        name.setTextColor(TEXT);
        name.setTextSize(17);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView subtitle = new TextView(this);
        subtitle.setText("PRIVATE  •  FAST  •  AD-FREE");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(9);
        brand.addView(name);
        brand.addView(subtitle);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

        shieldStatus = new TextView(this);
        shieldStatus.setTextSize(10);
        shieldStatus.setGravity(Gravity.CENTER);
        shieldStatus.setPadding(dp(10), dp(8), dp(10), dp(8));
        shieldStatus.setTextColor(ACCENT);
        shieldStatus.setBackground(round(SURFACE, dp(20), 0, Color.TRANSPARENT));
        header.addView(shieldStatus);
        root.addView(header);

        LinearLayout addressRow = new LinearLayout(this);
        addressRow.setGravity(Gravity.CENTER_VERTICAL);
        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setTextColor(TEXT);
        addressBar.setHintTextColor(MUTED);
        addressBar.setHint("Search or enter website");
        addressBar.setTextSize(14);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressBar.setPadding(dp(14), 0, dp(10), 0);
        addressBar.setSelectAllOnFocus(true);
        addressBar.setBackground(round(SURFACE, dp(16), dp(1), Color.rgb(43, 55, 78)));
        addressRow.addView(addressBar, new LinearLayout.LayoutParams(0, dp(48), 1));

        TextView go = button("GO", ACCENT, BG, this::navigateFromBar);
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(dp(54), dp(48));
        goParams.leftMargin = dp(8);
        addressRow.addView(go, goParams);
        root.addView(addressRow);

        addressBar.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigateFromBar();
                return true;
            }
            return false;
        });

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(SURFACE));
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(3)));

        geckoView = new GeckoView(this);
        geckoView.setBackgroundColor(BG);
        root.addView(geckoView, new LinearLayout.LayoutParams(-1, 0, 1));

        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(34, 44, 65));
        root.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);
        navigation.setPadding(0, dp(4), 0, 0);
        navigation.addView(navButton("‹", "Back", this::goBack));
        navigation.addView(navButton("›", "Forward", this::goForward));
        navigation.addView(navButton("⌂", "Home", () -> loadUrl(HOME_URL)));
        navigation.addView(navButton("▢", "Tabs", this::showTabs));
        navigation.addView(navButton("⬡", "Protection", this::showProtection));
        navigation.addView(navButton("⋯", "More", this::showMenu));
        root.addView(navigation, new LinearLayout.LayoutParams(-1, dp(54)));
        setContentView(root);
        updateShieldStatus();
    }

    private GeckoSession createSession() {
        GeckoSessionSettings settings = new GeckoSessionSettings.Builder()
                .allowJavascript(true)
                .usePrivateMode(false)
                .build();
        GeckoSession session = new GeckoSession(settings);

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession source, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions,
                    Boolean hasUserGesture) {
                BrowserTab tab = findTab(source);
                if (tab == null || url == null) return;
                tab.url = url;
                if (source == activeSession()) {
                    addressBar.setText(url);
                }
            }

            @Override
            public void onCanGoBack(GeckoSession source, boolean canGoBack) {
                BrowserTab tab = findTab(source);
                if (tab != null) tab.canGoBack = canGoBack;
            }

            @Override
            public void onCanGoForward(GeckoSession source, boolean canGoForward) {
                BrowserTab tab = findTab(source);
                if (tab != null) tab.canGoForward = canGoForward;
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession source, String uri) {
                if (tabs.size() >= 8) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this,
                            "Close a tab before opening another", Toast.LENGTH_SHORT).show());
                    return null;
                }
                BrowserTab tab = createTabObject();
                tabs.add(tab);
                runOnUiThread(() -> switchToTab(tab));
                return GeckoResult.fromValue(tab.session);
            }
        });

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession source, String url) {
                BrowserTab tab = findTab(source);
                if (tab != null) tab.url = url;
                if (source == activeSession()) {
                    progressBar.setProgress(5);
                    progressBar.setVisibility(View.VISIBLE);
                    addressBar.setText(url);
                }
            }

            @Override
            public void onProgressChange(GeckoSession source, int progress) {
                if (source == activeSession()) {
                    progressBar.setProgress(progress);
                    progressBar.setVisibility(progress >= 100 ? View.GONE : View.VISIBLE);
                }
            }

            @Override
            public void onPageStop(GeckoSession source, boolean success) {
                BrowserTab tab = findTab(source);
                if (source == activeSession()) {
                    progressBar.setVisibility(View.GONE);
                    if (tab != null) addressBar.setText(tab.url);
                }
                if (success && tab != null) {
                    saveHistory(tab.url);
                }
            }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession source, String title) {
                BrowserTab tab = findTab(source);
                if (tab != null && title != null && !title.trim().isEmpty()) {
                    tab.title = title;
                    if (source == activeSession()) updateShieldStatus();
                }
            }

            @Override
            public void onExternalResponse(GeckoSession source, WebResponse response) {
                startDownload(response);
            }

            @Override
            public void onCrash(GeckoSession source) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this,
                        "A page stopped unexpectedly. Reload it to continue.", Toast.LENGTH_LONG).show());
            }
        });

        session.open(runtime);
        return session;
    }

    private BrowserTab createTabObject() {
        return new BrowserTab(createSession());
    }

    private GeckoSession activeSession() {
        return activeTab == null ? null : activeTab.session;
    }

    private BrowserTab findTab(GeckoSession session) {
        for (BrowserTab tab : tabs) if (tab.session == session) return tab;
        return null;
    }

    private void openNewTab(String url) {
        if (tabs.size() >= 8) {
            Toast.makeText(this, "Maximum 8 tabs. Close one first.", Toast.LENGTH_SHORT).show();
            return;
        }
        BrowserTab tab = createTabObject();
        tabs.add(tab);
        switchToTab(tab);
        tab.session.loadUri(url);
    }

    private void switchToTab(BrowserTab tab) {
        if (tab == null || switchingTab) return;
        switchingTab = true;
        try {
            if (activeTab != null && activeTab != tab) {
                activeTab.session.setActive(false);
                activeTab.session.setFocused(false);
                runtime.getWebExtensionController().setTabActive(activeTab.session, false);
            }
            if (geckoView != null) geckoView.releaseSession();
            activeTab = tab;
            tab.session.setActive(true);
            tab.session.setFocused(true);
            geckoView.setSession(tab.session);
            runtime.getWebExtensionController().setTabActive(tab.session, true);
            addressBar.setText(tab.url);
            updateShieldStatus();
        } catch (Throwable error) {
            Toast.makeText(this, "Could not switch tab", Toast.LENGTH_SHORT).show();
        } finally {
            switchingTab = false;
        }
    }

    private void navigateFromBar() {
        String value = addressBar.getText().toString().trim();
        if (value.isEmpty()) return;
        String url;
        if (value.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) {
            url = value;
        } else if (value.contains(" ") || !value.contains(".")) {
            url = "https://html.duckduckgo.com/html/?q=" + Uri.encode(value);
        } else {
            url = "https://" + value;
        }
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(addressBar.getWindowToken(), 0);
        addressBar.clearFocus();
        loadUrl(url);
    }

    private void loadUrl(String url) {
        if (activeTab == null) {
            openNewTab(url);
            return;
        }
        activeTab.url = url;
        activeTab.session.loadUri(url);
    }

    private void goBack() {
        if (activeTab != null && activeTab.canGoBack) activeTab.session.goBack();
    }

    private void goForward() {
        if (activeTab != null && activeTab.canGoForward) activeTab.session.goForward();
    }

    private void showTabs() {
        if (tabs.isEmpty()) return;
        String[] names = new String[tabs.size() + 1];
        for (int i = 0; i < tabs.size(); i++) {
            BrowserTab tab = tabs.get(i);
            String title = tab.title == null ? "New tab" : tab.title;
            names[i] = (tab == activeTab ? "✓  " : "") + title;
        }
        names[tabs.size()] = "+  New tab";
        new AlertDialog.Builder(this).setTitle("Open tabs (" + tabs.size() + "/8)")
                .setItems(names, (dialog, which) -> {
                    if (which == tabs.size()) openNewTab(HOME_URL);
                    else switchToTab(tabs.get(which));
                })
                .setNegativeButton("Close current", (dialog, which) -> closeCurrentTab())
                .show();
    }

    private void closeCurrentTab() {
        if (activeTab == null) return;
        BrowserTab closing = activeTab;
        tabs.remove(closing);
        if (geckoView != null) geckoView.releaseSession();
        activeTab = null;
        try { closing.session.close(); } catch (Throwable ignored) { }
        if (tabs.isEmpty()) {
            openNewTab(HOME_URL);
        } else {
            switchToTab(tabs.get(Math.max(0, tabs.size() - 1)));
        }
    }

    private void showMenu() {
        String[] options = {"New tab", "History", "Downloads", "Protection status"};
        new AlertDialog.Builder(this).setTitle("ShieldLite")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) openNewTab(HOME_URL);
                    else if (which == 1) showHistory();
                    else if (which == 2) showDownloads();
                    else showProtection();
                }).show();
    }

    private void showHistory() {
        if (history.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("History")
                    .setMessage("Your browsing history will appear here.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] entries = history.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Recent history")
                .setItems(entries, (dialog, which) -> loadUrl(entries[which]))
                .setNeutralButton("Clear history", (dialog, which) -> {
                    history.clear();
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("history").apply();
                    Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void showDownloads() {
        try {
            Intent intent = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(this, "Downloads are saved in your Downloads folder",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void showProtection() {
        String message = blockerInstalled
                ? "uBlock Origin is installed and active in the Gecko browser engine. Its filter lists block ads, trackers, popups and many cosmetic annoyances across websites."
                : "uBlock Origin is not active yet. Check your internet connection and restart ShieldLite.";
        new AlertDialog.Builder(this).setTitle("Shield protection")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .setNeutralButton("Reload page", (dialog, which) -> {
                    if (activeSession() != null) activeSession().reload();
                }).show();
    }

    private void startDownload(WebResponse response) {
        try {
            String url = response.uri;
            String disposition = response.headers == null ? null
                    : response.headers.get("Content-Disposition");
            String mime = response.headers == null ? null : response.headers.get("Content-Type");
            String filename = URLUtil.guessFileName(url, disposition, mime);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(filename);
            request.setDescription("Downloading with ShieldLite");
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
            request.setAllowedOverMetered(true);
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            manager.enqueue(request);
            Toast.makeText(this, "Download started: " + filename, Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(this, "Could not start this download", Toast.LENGTH_SHORT).show();
        } finally {
            if (response.body != null) {
                try { response.body.close(); } catch (Exception ignored) { }
            }
        }
    }

    private void loadHistory() {
        String data = getSharedPreferences(PREFS, MODE_PRIVATE).getString("history", "[]");
        try {
            JSONArray array = new JSONArray(data);
            for (int i = 0; i < array.length(); i++) history.add(array.getString(i));
        } catch (Exception ignored) { }
    }

    private void saveHistory(String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        history.remove(url);
        history.add(0, url);
        while (history.size() > 80) history.remove(history.size() - 1);
        JSONArray array = new JSONArray();
        for (String item : history) array.put(item);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("history", array.toString()).apply();
    }

    private void navigateToHistory(String url) {
        loadUrl(url);
    }

    private void updateShieldStatus() {
        if (shieldStatus == null) return;
        shieldStatus.setText(blockerInstalled ? "⬡ uBlock ON" : "⬡ Starting");
        shieldStatus.setTextColor(blockerInstalled ? ACCENT : MUTED);
    }

    private TextView navButton(String glyph, String description, Runnable action) {
        TextView view = new TextView(this);
        view.setText(glyph);
        view.setTextSize(23);
        view.setTextColor(description.equals("Protection") ? ACCENT : TEXT);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setBackground(round(Color.TRANSPARENT, dp(14), 0, Color.TRANSPARENT));
        view.setOnClickListener(v -> action.run());
        view.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1));
        return view;
    }

    private TextView button(String label, int background, int foreground, Runnable action) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(13);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setTextColor(foreground);
        view.setGravity(Gravity.CENTER);
        view.setBackground(round(background, dp(14), 0, Color.TRANSPARENT));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private GradientDrawable round(int color, int radius, int stroke, int strokeColor) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        if (stroke > 0) shape.setStroke(stroke, strokeColor);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() {
        if (activeTab != null && activeTab.canGoBack) {
            activeTab.session.goBack();
        } else if (tabs.size() > 1) {
            closeCurrentTab();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onPause() {
        if (activeSession() != null) activeSession().setFocused(false);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (activeSession() != null) activeSession().setFocused(true);
    }

    @Override
    protected void onDestroy() {
        if (geckoView != null) geckoView.releaseSession();
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            try { tab.session.close(); } catch (Throwable ignored) { }
        }
        tabs.clear();
        activeTab = null;
        super.onDestroy();
    }
}
