package com.subhadip.shieldlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.mlm.adblock.AdblockEngine;
import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.CosmeticResources;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Brave adblock-rust integration with uBlock-style network and cosmetic filters.
 *
 * The engine is kept alive while a replacement is built, so a failed download or
 * parse never leaves the browser without its previous protection. The small
 * built-in list is installed immediately when no cached engine exists.
 */
public final class AdblockManager {
    private static final String ENGINE_VERSION = "adblock-rust-0.13-wrapper-0.1.3-brave-level4";
    private static final long UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_FILTER_FILE_BYTES = 20 * 1024 * 1024;
    private static final int MAX_TOTAL_FILTER_CHARS = 80 * 1024 * 1024;
    private static final String KEY_GLOBAL_PROTECTION = "protection_enabled";

    /*
     * This is the default Brave/uBlock family, plus optional mobile, privacy,
     * annoyance and safety lists already shipped by the original project.
     * Lists are downloaded at runtime rather than making the APK larger.
     */
    private static final FilterSource[] FILTER_SOURCES = new FilterSource[] {
            new FilterSource("ublock-filters",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters.txt"),
            new FilterSource("ublock-2020",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2020.txt"),
            new FilterSource("ublock-2021",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2021.txt"),
            new FilterSource("ublock-2022",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2022.txt"),
            new FilterSource("ublock-2023",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2023.txt"),
            new FilterSource("ublock-2024",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2024.txt"),
            new FilterSource("ublock-2025",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2025.txt"),
            new FilterSource("ublock-2026",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2026.txt"),
            new FilterSource("ublock-2027",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-2027.txt"),
            new FilterSource("ublock-general",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-general.txt"),
            new FilterSource("ublock-mobile",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/filters-mobile.txt"),
            new FilterSource("ublock-quick-fixes",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/quick-fixes.txt"),
            new FilterSource("ublock-unbreak",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/unbreak.txt"),
            new FilterSource("ublock-privacy",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/privacy.txt"),
            new FilterSource("ublock-privacy-removeparam",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/privacy-removeparam.txt"),
            new FilterSource("ublock-annoyances",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/annoyances.txt"),
            new FilterSource("ublock-annoyances-cookies",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/annoyances-cookies.txt"),
            new FilterSource("ublock-annoyances-others",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/annoyances-others.txt"),
            new FilterSource("ublock-badware",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/badware.txt"),
            new FilterSource("ublock-resource-abuse",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/resource-abuse.txt"),
            new FilterSource("ublock-link-shorteners",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/ubo-link-shorteners.txt"),
            new FilterSource("ublock-ubol",
                    "https://ublockorigin.github.io/uAssetsCDN/filters/ubol-filters.txt"),
            // EasyList family.
            new FilterSource("easylist", "https://easylist.to/easylist/easylist.txt"),
            new FilterSource("easyprivacy", "https://easylist.to/easylist/easyprivacy.txt"),
            new FilterSource("easylist-cookie", "https://easylist.to/easylist/easylist-cookie.txt"),
            // Additional mobile-oriented and annoyance coverage.
            new FilterSource("adguard-base", "https://filters.adtidy.org/android/filters/2_optimized.txt"),
            new FilterSource("adguard-tracking", "https://filters.adtidy.org/android/filters/3_optimized.txt"),
            new FilterSource("adguard-annoyances", "https://filters.adtidy.org/android/filters/14_optimized.txt"),
            new FilterSource("adguard-social", "https://filters.adtidy.org/android/filters/4_optimized.txt"),
            new FilterSource("fanboy-annoyance", "https://secure.fanboy.co.nz/fanboy-annoyance.txt"),
            new FilterSource("fanboy-cookiemonster", "https://secure.fanboy.co.nz/fanboy-cookiemonster.txt"),
            new FilterSource("fanboy-mobile-notifications",
                    "https://secure.fanboy.co.nz/fanboy-mobile-notifications.txt"),
            // Brave-maintained first-party, unbreak and platform rules.
            new FilterSource("brave-unbreak",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-unbreak.txt"),
            new FilterSource("brave-specific",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-specific.txt"),
            new FilterSource("brave-social",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-social.txt"),
            new FilterSource("brave-firstparty-cname",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-firstparty-cname.txt"),
            new FilterSource("brave-android-specific",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-android-specific.txt"),
            new FilterSource("brave-firstparty",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-firstparty.txt"),
            new FilterSource("brave-firstparty-regional",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-firstparty-regional.txt"),
            new FilterSource("brave-cookie-specific",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-cookie-specific.txt"),
            new FilterSource("brave-sugarcoat",
                    "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-sugarcoat.txt"),
            // Safety and a hosts-to-ABP converted community list.
            new FilterSource("urlhaus",
                    "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-agh-online.txt"),
            new FilterSource("peter-lowe",
                    "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=0&mimetype=plaintext")
    };

    private static final String FALLBACK_FILTERS =
            // Core Google / DoubleClick.
            "||doubleclick.net^\n" +
            "||googlesyndication.com^\n" +
            "||googleadservices.com^\n" +
            "||adservice.google.com^\n" +
            "||pagead2.googlesyndication.com^\n" +
            "||tpc.googlesyndication.com^\n" +
            "||googletagservices.com^\n" +
            // Major ad networks.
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
            // Tracking / analytics commonly used for ads.
            "||hotjar.com^\n" +
            "||fullstory.com^\n" +
            "||mouseflow.com^\n" +
            "||mixpanel.com^\n" +
            "||segment.io^\n" +
            "||segment.com^\n" +
            "||app-measurement.com^\n" +
            // Extra common ad / tracking domains.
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
            "||agkn.com^\n" +
            // Useful offline cosmetic rules. Full lists add many more when online.
            "www.youtube.com##.ytp-ad-module\n" +
            "www.youtube.com##.ytp-ad-overlay-container\n" +
            "www.youtube.com##.ytp-ad-text\n" +
            "www.youtube.com##.ytp-ad-player-overlay\n" +
            "www.youtube.com##ytd-promoted-sparkles-web-renderer\n" +
            "www.youtube.com##ytd-display-ad-renderer\n" +
            // Additional Brave/uBlock rules for first-party and site-specific ads.
            "youtube.com##.masthead-ad-control,.ad-div,.pyv-afc-ads-container\n" +
            "youtube.com###promotion-shelf\n" +
            "youtube.com##ytd-video-masthead-ad-advertiser-info-renderer,ytm-promoted-sparkles-web-renderer\n" +
            "||googlevideo.com/initplayback?source=youtube&*c=TVHTML5&*oad=$xhr,domain=youtube.com\n" +
            "||wl.spotify.com^$image,script\n" +
            "||spotify.com/ads/\n" +
            "open.spotify.com###leaderboard-ad-element\n" +
            "open.spotify.com##.ads-container\n" +
            "open.spotify.com##[href^=\"https://adclick.g.doubleclick.net/\"]\n";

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
    private final AtomicLong sessionBlockedCount = new AtomicLong(0L);
    private final ConcurrentHashMap<String, BlockDecision> decisionCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> cosmeticCache = new ConcurrentHashMap<>();

    private volatile AdblockEngine engine;
    private volatile boolean ready = false;
    private volatile boolean updating = false;
    private volatile boolean closed = false;

    public AdblockManager(Context context) {
        app = context.getApplicationContext();
        preferences = app.getSharedPreferences("shieldlite_settings", Context.MODE_PRIVATE);
        File root = new File(app.getFilesDir(), "advanced-adblock");
        filtersDirectory = new File(root, "filters");
        engineFile = new File(root, "engine.bin");
        blockedCount.set(preferences.getLong("total_blocked", 0L));
    }

    public boolean isReady() {
        return ready;
    }

    public boolean isUpdating() {
        return updating;
    }

    public int getFilterSourceCount() {
        int count = 0;
        for (FilterSource source : FILTER_SOURCES) {
            if (new File(filtersDirectory, source.id + ".txt").isFile()) count++;
        }
        return count;
    }

    public long getBlockedCount() {
        return blockedCount.get();
    }

    public long getSessionBlockedCount() {
        return sessionBlockedCount.get();
    }

    public void resetSessionCounter() {
        sessionBlockedCount.set(0L);
    }

    public void onBlocked() {
        long count = blockedCount.incrementAndGet();
        sessionBlockedCount.incrementAndGet();
        if (count % 100L == 0L) preferences.edit().putLong("total_blocked", count).apply();
    }

    public void flushCounters() {
        preferences.edit().putLong("total_blocked", blockedCount.get()).apply();
    }

    public boolean isGloballyEnabled() {
        return preferences.getBoolean(KEY_GLOBAL_PROTECTION, true);
    }

    public void setGloballyEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_GLOBAL_PROTECTION, enabled).apply();
        decisionCache.clear();
        cosmeticCache.clear();
    }

    /** Per-site Shield state, keyed by registrable-looking host string (host only). */
    public boolean isProtectionEnabled(String pageUrl) {
        if (!isGloballyEnabled()) return false;
        String host = host(pageUrl);
        return host.isEmpty() || preferences.getBoolean("site_" + host, true);
    }

    public void setProtectionEnabled(String pageUrl, boolean enabled) {
        String host = host(pageUrl);
        if (host.isEmpty()) return;
        preferences.edit().putBoolean("site_" + host, enabled).apply();
        decisionCache.clear();
        cosmeticCache.clear();
    }

    public String getProtectionHost(String pageUrl) {
        return host(pageUrl);
    }

    public void initialize(ReadyListener listener) {
        worker.execute(() -> {
            if (closed) return;
            // Capture these before buildAndInstallEngine() updates the version preference.
            String cachedVersion = preferences.getString("engine_version", "");
            boolean versionChanged = !ENGINE_VERSION.equals(cachedVersion);
            long lastUpdate = preferences.getLong("filter_lists_updated", 0L);
            boolean stale = System.currentTimeMillis() - lastUpdate > UPDATE_INTERVAL_MS;
            boolean restored = restoreEngine();
            boolean available;
            if (restored) {
                available = true;
                notifyReady(listener, true, "Advanced ad blocking is ready");
            } else {
                // Build from cached lists/fallback before doing any network I/O.
                available = buildAndInstallEngine();
                if (available) {
                    notifyReady(listener, true,
                            "Built-in protection is ready • updating filter lists");
                } else {
                    notifyReady(listener, false,
                            "Advanced filter engine could not start; browsing is still available");
                }
            }

            if (!restored || !available || stale || versionChanged) {
                updating = true;
                try {
                    downloadFilterLists(!hasAnyFilterFiles() || versionChanged);
                    boolean built = buildAndInstallEngine();
                    if (built) {
                        notifyReady(listener, true,
                                "Advanced protection ready • " + getFilterSourceCount() + " filter lists");
                    } else if (!available) {
                        notifyReady(listener, false,
                                "Using built-in rules; filter update is unavailable");
                    }
                } catch (Throwable error) {
                    if (!available) {
                        notifyReady(listener, false,
                                "Using built-in rules; filter update is unavailable");
                    }
                } finally {
                    updating = false;
                }
            }
        });
    }

    public void refresh(UpdateListener listener) {
        if (updating) {
            postUpdate(listener, false, "A filter update is already running");
            return;
        }
        worker.execute(() -> {
            if (closed) {
                postUpdate(listener, false, "Ad blocker is closed");
                return;
            }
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
        if (listener != null && !closed) {
            mainHandler.post(() -> listener.onReady(value, message));
        }
    }

    private void postUpdate(UpdateListener listener, boolean value, String message) {
        if (listener != null && !closed) {
            mainHandler.post(() -> listener.onComplete(value, message));
        }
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
            loadResources(candidate);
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

            // Scriptlets and redirect resources are separate from the serialized engine.
            loadResources(candidate);

            File parent = engineFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("Could not create adblock cache directory");
            }
            boolean serialized = candidate.serializeTo(engineFile);
            if (serialized) {
                preferences.edit()
                        .putString("engine_version", ENGINE_VERSION)
                        .putLong("engine_built_at", System.currentTimeMillis())
                        .apply();
            } else {
                preferences.edit().remove("engine_version").apply();
            }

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

    private void loadResources(AdblockEngine target) {
        try {
            String resources = readResourcesJson();
            if (resources != null && !resources.isEmpty()) target.loadResources(resources);
        } catch (Throwable ignored) {
            // Network and CSS filtering still work if scriptlet resources are unavailable.
        }
    }

    private void installEngine(AdblockEngine replacement) {
        engineLock.writeLock().lock();
        try {
            AdblockEngine old = engine;
            engine = replacement;
            ready = true;
            decisionCache.clear();
            cosmeticCache.clear();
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
            if (closed) break;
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
                connection.setRequestProperty("User-Agent", "ShieldLite/1.2 Android adblock");
                connection.setRequestProperty("Accept", "text/plain,*/*;q=0.8");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.connect();

                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Filter source HTTP " + connection.getResponseCode());
                }
                if (connection.getContentLengthLong() > MAX_FILTER_FILE_BYTES) {
                    throw new IOException("Filter source exceeds size limit");
                }

                try (InputStream input = new BufferedInputStream(connection.getInputStream());
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[8192];
                    int n;
                    int total = 0;
                    while ((n = input.read(buffer)) != -1) {
                        total += n;
                        if (total > MAX_FILTER_FILE_BYTES) {
                            throw new IOException("Filter source exceeds size limit");
                        }
                        output.write(buffer, 0, n);
                    }
                    output.flush();
                }

                if (temporary.length() == 0L) throw new IOException("Empty filter source");
                if (target.exists() && !target.delete()) {
                    throw new IOException("Could not replace cached filter");
                }
                if (!temporary.renameTo(target)) {
                    throw new IOException("Could not save filter source");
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
        } catch (IOException missingAsset) {
            return null;
        }
    }

    /**
     * Returns null for an allowed request. A matched request is handled by the
     * WebView client, which turns this decision into a response or rewrite.
     */
    public BlockDecision checkNetworkRequest(String url, String sourceUrl, String requestType) {
        if (closed || !ready || engine == null || !isGloballyEnabled()) return null;
        if (sourceUrl != null && !sourceUrl.isEmpty() && !isProtectionEnabled(sourceUrl)) return null;

        String type = requestType == null ? "other" : requestType;
        String source = sourceUrl == null ? "" : sourceUrl;
        String key = type + '\n' + source + '\n' + url;
        BlockDecision cached = decisionCache.get(key);
        if (cached != null) return cached;

        BlockDecision result;
        engineLock.readLock().lock();
        try {
            AdblockEngine current = engine;
            if (current == null) return null;
            result = current.checkNetworkRequest(url, source, type);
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

    /** Synchronous variant used by the document-start JavaScript bridge. */
    public CosmeticResources getCosmeticResourcesSync(String pageUrl) {
        if (pageUrl == null) pageUrl = "";
        if (closed || !ready || engine == null || !isProtectionEnabled(pageUrl)) return null;
        CosmeticResources result;
        engineLock.readLock().lock();
        try {
            AdblockEngine current = engine;
            if (current == null) return null;
            result = current.cosmeticResources(pageUrl);
        } catch (Throwable ignored) {
            result = null;
        } finally {
            engineLock.readLock().unlock();
        }
        return result;
    }

    /** JSON consumed by the tiny document-start script injected into each frame. */
    public String getCosmeticResourcesJson(String pageUrl) {
        if (pageUrl == null) pageUrl = "";
        if (closed || !ready || engine == null || !isProtectionEnabled(pageUrl)) return "";
        String cached = cosmeticCache.get(pageUrl);
        if (cached != null) return cached.isEmpty() ? "" : cached;

        CosmeticResources result;
        engineLock.readLock().lock();
        try {
            AdblockEngine current = engine;
            if (current == null) return "";
            result = current.cosmeticResources(pageUrl);
        } catch (Throwable ignored) {
            result = null;
        } finally {
            engineLock.readLock().unlock();
        }

        String json = "";
        if (result != null) {
            try {
                JSONObject object = new JSONObject();
                object.put("css", result.css() == null ? "" : result.css());
                object.put("js", result.getJs() == null ? "" : result.getJs());
                json = object.toString();
            } catch (Throwable ignored) {
                json = "";
            }
        }
        if (cosmeticCache.size() < 512) cosmeticCache.put(pageUrl, json);
        return json;
    }

    public void getCosmeticResources(String pageUrl, CosmeticListener listener) {
        cosmeticWorker.execute(() -> {
            CosmeticResources result = getCosmeticResourcesSync(pageUrl);
            if (listener != null && !closed) {
                mainHandler.post(() -> listener.onResult(result));
            }
        });
    }

    public static String buildDocumentStartScript(CosmeticResources resources) {
        if (resources == null) return "";
        String css = resources.css();
        String scriptlets = resources.getJs();
        if ((css == null || css.isEmpty()) && (scriptlets == null || scriptlets.isEmpty())) return "";

        StringBuilder script = new StringBuilder(256 + (css == null ? 0 : css.length())
                + (scriptlets == null ? 0 : scriptlets.length()));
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

    private static String host(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            String value = Uri.parse(url).getHost();
            return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT);
        } catch (Throwable ignored) {
            return "";
        }
    }

    public void close() {
        closed = true;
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
            cosmeticCache.clear();
        } finally {
            engineLock.writeLock().unlock();
        }
        flushCounters();
    }
}
