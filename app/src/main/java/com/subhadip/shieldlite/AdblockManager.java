package com.subhadip.shieldlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceResponse;

import org.json.JSONObject;
import org.mlm.adblock.AdblockEngine;
import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.CosmeticResources;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Brave adblock-rust integration with uBlock-style network and cosmetic filters. */
public final class AdblockManager {
    private static final String ENGINE_VERSION = "adblock-rust-0.13-wrapper-0.1.3-brave-level2";
    private static final long UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_FILTER_FILE_BYTES = 20 * 1024 * 1024;
    private static final int MAX_TOTAL_FILTER_CHARS = 80 * 1024 * 1024;

    private static final FilterSource[] FILTER_SOURCES = new FilterSource[] {
            // Core uBlock Origin
            new FilterSource("ublock-filters",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters.txt"),
            new FilterSource("ublock-general",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters-general.txt"),
            new FilterSource("ublock-mobile",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters-mobile.txt"),
            new FilterSource("ublock-quick-fixes",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/quick-fixes.txt"),
            new FilterSource("ublock-unbreak",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/unbreak.txt"),
            new FilterSource("ublock-privacy",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt"),
            new FilterSource("ublock-lite",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/ubol-filters.txt"),
            new FilterSource("ublock-annoyances",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/annoyances.txt"),
            new FilterSource("ublock-badware",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt"),
            new FilterSource("ublock-resource-abuse",
                    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/resource-abuse.txt"),
            // EasyList family
            new FilterSource("easylist",
                    "https://easylist.to/easylist/easylist.txt"),
            new FilterSource("easyprivacy",
                    "https://easylist.to/easylist/easyprivacy.txt"),
            new FilterSource("easylist-cookie",
                    "https://easylist.to/easylist/easylist-cookie.txt"),
            // AdGuard (optimized for mobile)
            new FilterSource("adguard-base",
                    "https://filters.adtidy.org/android/filters/2_optimized.txt"),
            new FilterSource("adguard-tracking",
                    "https://filters.adtidy.org/android/filters/3_optimized.txt"),
            new FilterSource("adguard-annoyances",
                    "https://filters.adtidy.org/android/filters/14_optimized.txt"),
            new FilterSource("adguard-social",
                    "https://filters.adtidy.org/android/filters/4_optimized.txt"),
            // Fanboy / additional annoyance lists (Brave-like coverage)
            new FilterSource("fanboy-annoyance",
                    "https://secure.fanboy.co.nz/fanboy-annoyance.txt"),
            new FilterSource("fanboy-cookiemonster",
                    "https://secure.fanboy.co.nz/fanboy-cookiemonster.txt"),
            // Peter Lowe + extra
            new FilterSource("peter-lowe",
                    "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=0&mimetype=plaintext")
    };

    private static final String FALLBACK_FILTERS =
            // Core Google / DoubleClick
            "||doubleclick.net^\n" +
            "||googlesyndication.com^\n" +
            "||googleadservices.com^\n" +
            "||adservice.google.com^\n" +
            "||pagead2.googlesyndication.com^\n" +
            "||tpc.googlesyndication.com^\n" +
            // Major ad networks
            "||adnxs.com^\n" +
            "||taboola.com^\n" +
            "||outbrain.com^\n" +
            "||criteo.com^\n" +
            "||scorecardresearch.com^\n" +
            "||rubiconproject.com^\n" +
            "||pubmatic.com^\n" +
            "||openx.net^\n" +
            "||casalemedia.com^\n" +
            "||smartadserver.com^\n" +
            "||advertising.com^\n" +
            "||quantserve.com^\n" +
            "||zedo.com^\n" +
            "||popads.net^\n" +
            "||popcash.net^\n" +
            "||exoclick.com^\n" +
            "||trafficjunky.net^\n" +
            "||adsterra.com^\n" +
            "||propellerads.com^\n" +
            "||juicyads.com^\n" +
            "||mgid.com^\n" +
            "||revcontent.com^\n" +
            "||bidswitch.net^\n" +
            "||serving-sys.com^\n" +
            "||flashtalking.com^\n" +
            "||innovid.com^\n" +
            "||moatads.com^\n" +
            "||doubleverify.com^\n" +
            "||adsafeprotected.com^\n" +
            // Tracking / analytics commonly used for ads
            "||hotjar.com^\n" +
            "||fullstory.com^\n" +
            "||mouseflow.com^\n" +
            "||mixpanel.com^\n" +
            "||segment.io^\n" +
            "||segment.com^\n" +
            "||app-measurement.com^\n" +
            // Extra common ad / tracking domains
            "||adsrvr.org^\n" +
            "||adform.net^\n" +
            "||eyeota.net^\n" +
            "||bluekai.com^\n" +
            "||demdex.net^\n" +
            "||krxd.net^\n" +
            "||rlcdn.com^\n" +
            "||33across.com^\n" +
            "||adroll.com^\n" +
            "||everesttech.net^\n" +
            "||agkn.com^\n";

    public interface ReadyListener {
        void onReady(boolean ready, String message);
    }
    public interface CosmeticListener {
        void onResult(CosmeticResources resources);
    }
    public interface UpdateListener {
        void onComplete(boolean success, String message);
    }

    private static final class FilterSource {
        final String id;
        final String url;
        FilterSource(String id, String url) {
            this.id = id;
            this.url = url;
        }
    }

    private final Context app;
    private final SharedPreferences preferences;
    private final File filtersDirectory;
    private final File engineFile;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService cosmeticWorker = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ReentrantReadWriteLock engineLock = new ReentrantReadWriteLock();
    private final AtomicLong blockedCount = new AtomicLong(0L);
    private final ConcurrentHashMap<String, BlockDecision> decisionCache = new ConcurrentHashMap<>();

    private volatile AdblockEngine engine;
    private volatile boolean ready = false;
    private volatile boolean updating = false;

    public AdblockManager(Context context) {
        app = context.getApplicationContext();
        preferences = app.getSharedPreferences("shieldlite_settings", Context.MODE_PRIVATE);
        File root = new File(app.getFilesDir(), "advanced-adblock");
        filtersDirectory = new File(root, "filters");
        engineFile = new File(root, "engine.bin");
        blockedCount.set(preferences.getLong("total_blocked", 0L));
    }

    public boolean isReady() { return ready; }
    public boolean isUpdating() { return updating; }

    public int getFilterSourceCount() {
        int count = 0;
        for (FilterSource source : FILTER_SOURCES) {
            if (new File(filtersDirectory, source.id + ".txt").isFile()) count++;
        }
        return count;
    }

    public long getBlockedCount() { return blockedCount.get(); }

    public void onBlocked() {
        long count = blockedCount.incrementAndGet();
        if (count % 100L == 0L) {
            preferences.edit().putLong("total_blocked", count).apply();
        }
    }

    public void flushCounters() {
        preferences.edit().putLong("total_blocked", blockedCount.get()).apply();
    }

    public void initialize(ReadyListener listener) {
        worker.execute(() -> {
            boolean loaded = restoreEngine();
            if (loaded) notifyReady(listener, true, "Advanced ad blocking is ready");

            String cachedEngineVersion = preferences.getString("engine_version", "");
            boolean engineVersionChanged = !ENGINE_VERSION.equals(cachedEngineVersion);
            long lastUpdate = preferences.getLong("filter_lists_updated", 0L);
            boolean stale = System.currentTimeMillis() - lastUpdate > UPDATE_INTERVAL_MS;
            if (!loaded || stale) {
                // A new app build should fetch the latest quick-fix rules immediately,
                // rather than rebuilding from a still-fresh but outdated cached list.
                downloadFilterLists(!hasAnyFilterFiles() || engineVersionChanged);
                boolean built = buildAndInstallEngine();
                if (built) {
                    notifyReady(listener, true,
                            "Advanced protection ready • " + getFilterSourceCount() + " filter lists");
                } else if (!loaded) {
                    notifyReady(listener, false,
                            "Advanced filter engine could not start; built-in fallback rules remain active");
                }
            }
            if (!loaded && engine == null) {
                notifyReady(listener, false, "Advanced protection is unavailable");
            }
        });
    }

    public void refresh(UpdateListener listener) {
        worker.execute(() -> {
            if (updating) {
                postUpdate(listener, false, "A filter update is already running");
                return;
            }
            updating = true;
            try {
                downloadFilterLists(true);
                boolean built = buildAndInstallEngine();
                postUpdate(listener, built,
                        built ? "Updated " + getFilterSourceCount() + " filter lists"
                                : "Could not update filters; the previous engine remains active");
            } catch (Throwable error) {
                postUpdate(listener, false, "Filter update failed; the previous engine remains active");
            } finally {
                updating = false;
            }
        });
    }

    private void notifyReady(ReadyListener listener, boolean value, String message) {
        if (listener != null) mainHandler.post(() -> listener.onReady(value, message));
    }

    private void postUpdate(UpdateListener listener, boolean value, String message) {
        if (listener != null) mainHandler.post(() -> listener.onComplete(value, message));
    }

    private boolean restoreEngine() {
        if (!engineFile.isFile()
                || !ENGINE_VERSION.equals(preferences.getString("engine_version", ""))) return false;

        AdblockEngine candidate = null;
        try {
            candidate = AdblockEngine.Companion.create();
            if (!candidate.deserializeFrom(engineFile)) {
                candidate.close();
                return false;
            }
            if (!candidate.loadResources(readResourcesJson())) {
                candidate.close();
                return false;
            }
            installEngine(candidate);
            return true;
        } catch (Throwable error) {
            if (candidate != null) {
                try { candidate.close(); } catch (Throwable ignored) { }
            }
            return false;
        }
    }

    private boolean buildAndInstallEngine() {
        AdblockEngine candidate = null;
        try {
            String rules = readAllFilterFiles();
            rules = (rules.isEmpty() ? "" : rules + "\n") + FALLBACK_FILTERS;

            candidate = AdblockEngine.Companion.create();
            boolean filtersLoaded = candidate.loadFilterList(rules);
            if (!filtersLoaded) {
                candidate.close();
                candidate = AdblockEngine.Companion.create();
                if (!candidate.loadFilterList(FALLBACK_FILTERS)) {
                    candidate.close();
                    return false;
                }
            }

            // uBlock's +js(...) scriptlets and redirect resources are separate
            // from the serialized filter engine and must be loaded each time.
            candidate.loadResources(readResourcesJson());

            File parent = engineFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IllegalStateException("Could not create adblock cache directory");
            }
            candidate.serializeTo(engineFile);
            preferences.edit()
                    .putString("engine_version", ENGINE_VERSION)
                    .putLong("engine_built_at", System.currentTimeMillis())
                    .apply();

            installEngine(candidate);
            candidate = null;
            return true;
        } catch (Throwable error) {
            return false;
        } finally {
            if (candidate != null) {
                try { candidate.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private void installEngine(AdblockEngine replacement) {
        engineLock.writeLock().lock();
        try {
            AdblockEngine old = engine;
            engine = replacement;
            ready = true;
            decisionCache.clear();
            if (old != null && old != replacement) {
                try { old.close(); } catch (Throwable ignored) { }
            }
        } finally {
            engineLock.writeLock().unlock();
        }
    }

    private boolean hasAnyFilterFiles() {
        if (!filtersDirectory.isDirectory()) return false;
        File[] files = filtersDirectory.listFiles();
        if (files == null) return false;
        for (File file : files) {
            if (file.isFile() && file.length() > 0L) return true;
        }
        return false;
    }

    private int downloadFilterLists(boolean force) {
        if (!filtersDirectory.exists() && !filtersDirectory.mkdirs()) return 0;
        int downloaded = 0;

        for (FilterSource source : FILTER_SOURCES) {
            File target = new File(filtersDirectory, source.id + ".txt");
            if (!force && target.isFile()
                    && System.currentTimeMillis() - target.lastModified() < UPDATE_INTERVAL_MS) continue;

            File temporary = new File(filtersDirectory, source.id + ".tmp");
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(source.url).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "ShieldLite/1.1 Android adblock");
                connection.setRequestProperty("Accept", "text/plain,*/*;q=0.8");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.connect();

                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("Filter source HTTP " + connection.getResponseCode());
                }
                if (connection.getContentLengthLong() > MAX_FILTER_FILE_BYTES) {
                    throw new IllegalStateException("Filter source exceeds size limit");
                }

                try (InputStream input = new BufferedInputStream(connection.getInputStream());
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[8192];
                    int n;
                    int total = 0;
                    while ((n = input.read(buffer)) != -1) {
                        total += n;
                        if (total > MAX_FILTER_FILE_BYTES) {
                            throw new IllegalStateException("Filter source exceeds size limit");
                        }
                        output.write(buffer, 0, n);
                    }
                    output.flush();
                }

                if (temporary.length() == 0L) throw new IllegalStateException("Empty filter source");
                if (target.exists() && !target.delete()) {
                    throw new IllegalStateException("Could not replace cached filter");
                }
                if (!temporary.renameTo(target)) {
                    throw new IllegalStateException("Could not save filter source");
                }
                target.setLastModified(System.currentTimeMillis());
                downloaded++;
            } catch (Exception error) {
                if (temporary.exists()) temporary.delete();
                // Keep the previous valid list if an upstream is temporarily unavailable.
            } finally {
                if (connection != null) connection.disconnect();
            }
        }

        if (downloaded > 0) {
            preferences.edit().putLong("filter_lists_updated", System.currentTimeMillis()).apply();
        }
        return downloaded;
    }

    private String readAllFilterFiles() throws Exception {
        if (!filtersDirectory.isDirectory()) return "";
        StringBuilder all = new StringBuilder();
        for (FilterSource source : FILTER_SOURCES) {
            File file = new File(filtersDirectory, source.id + ".txt");
            if (!file.isFile() || file.length() == 0L) continue;

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (all.length() + line.length() > MAX_TOTAL_FILTER_CHARS) {
                        throw new IllegalStateException("Combined filter lists exceed size limit");
                    }
                    all.append(line).append('\n');
                }
            }
        }
        return all.toString();
    }

    private String readResourcesJson() throws Exception {
        try (InputStream input = app.getAssets().open("adblock/resources.json");
             BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder result = new StringBuilder();
            char[] buffer = new char[8192];
            int n;
            while ((n = reader.read(buffer)) != -1) {
                result.append(buffer, 0, n);
                if (result.length() > 4 * 1024 * 1024) {
                    throw new IllegalStateException("Scriptlet resources exceed the size limit");
                }
            }
            return result.toString();
        }
    }

    public BlockDecision checkNetworkRequest(String url, String sourceUrl, String requestType) {
        if (!ready || engine == null) return null;
        String key = requestType + '\n' + sourceUrl + '\n' + url;
        BlockDecision cached = decisionCache.get(key);
        if (cached != null) return cached;

        BlockDecision result;
        engineLock.readLock().lock();
        try {
            AdblockEngine current = engine;
            if (current == null) return null;
            result = current.checkNetworkRequest(url, sourceUrl, requestType);
        } catch (Throwable error) {
            return null;
        } finally {
            engineLock.readLock().unlock();
        }

        if (result != null) {
            if (decisionCache.size() > 4096) decisionCache.clear();
            decisionCache.put(key, result);
        }
        return result;
    }

    public void getCosmeticResources(String pageUrl, CosmeticListener listener) {
        cosmeticWorker.execute(() -> {
            CosmeticResources result = null;
            engineLock.readLock().lock();
            try {
                AdblockEngine current = engine;
                if (ready && current != null) result = current.cosmeticResources(pageUrl);
            } catch (Throwable ignored) {
                result = null;
            } finally {
                engineLock.readLock().unlock();
            }
            CosmeticResources finalResult = result;
            mainHandler.post(() -> listener.onResult(finalResult));
        });
    }

    public static String buildDocumentStartScript(CosmeticResources resources) {
        if (resources == null) return "";
        String css = resources.css();
        String scriptlets = resources.getJs();
        if ((css == null || css.isEmpty()) && (scriptlets == null || scriptlets.isEmpty())) return "";

        StringBuilder script = new StringBuilder(256 + css.length() + scriptlets.length());
        script.append("(function(){'use strict';");
        if (css != null && !css.isEmpty()) {
            script.append("var css=").append(JSONObject.quote(css)).append(';');
            script.append("var installStyle=function(){");
            script.append("var root=document.documentElement;");
            script.append("if(!root){return false;}");
            script.append("var style=document.getElementById('__shieldlite_cosmetic');");
            script.append("if(!style){style=document.createElement('style');style.id='__shieldlite_cosmetic';root.appendChild(style);}");
            script.append("style.textContent=css;return true;};");
            script.append("if(!installStyle()){");
            script.append("var observer=new MutationObserver(function(){if(installStyle()){observer.disconnect();}});");
            script.append("observer.observe(document,{childList:true,subtree:true});}");
        }
        if (scriptlets != null && !scriptlets.isEmpty()) {
            script.append("try{(0,eval)(").append(JSONObject.quote(scriptlets)).append(");}catch(e){}");
        }
        script.append("})();");
        return script.toString();
    }

    public void close() {
        worker.shutdownNow();
        cosmeticWorker.shutdownNow();
        engineLock.writeLock().lock();
        try {
            if (engine != null) {
                try { engine.close(); } catch (Throwable ignored) { }
                engine = null;
            }
            ready = false;
            decisionCache.clear();
        } finally {
            engineLock.writeLock().unlock();
        }
        flushCounters();
    }
}
