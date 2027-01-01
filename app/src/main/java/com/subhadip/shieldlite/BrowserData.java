package com.subhadip.shieldlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small, dependency-free store for the browser's persistent Chrome-like features. */
final class BrowserData {
    private static final String PREFS_NAME = "shieldlite_browser";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_BOOKMARKS = "bookmarks";
    private static final String KEY_DOWNLOADS = "downloads";
    private static final String KEY_SEARCH_ENGINE = "search_engine";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final int MAX_HISTORY = 500;
    private static final int MAX_DOWNLOADS = 100;

    static final class Entry {
        final String title;
        final String url;
        final long time;

        Entry(String title, String url, long time) {
            this.title = title == null || title.trim().isEmpty() ? url : title;
            this.url = url;
            this.time = time;
        }
    }

    private final SharedPreferences preferences;

    BrowserData(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    List<Entry> getHistory() {
        return readEntries(KEY_HISTORY, MAX_HISTORY);
    }

    void addHistory(String title, String url) {
        if (!isWebUrl(url)) return;
        List<Entry> entries = getHistory();
        entries.removeIf(entry -> entry.url.equals(url));
        entries.add(0, new Entry(title, url, System.currentTimeMillis()));
        while (entries.size() > MAX_HISTORY) entries.remove(entries.size() - 1);
        writeEntries(KEY_HISTORY, entries);
    }

    void removeHistory(String url) {
        List<Entry> entries = getHistory();
        entries.removeIf(entry -> entry.url.equals(url));
        writeEntries(KEY_HISTORY, entries);
    }

    void clearHistory() {
        preferences.edit().remove(KEY_HISTORY).apply();
    }

    List<Entry> getBookmarks() {
        return readEntries(KEY_BOOKMARKS, Integer.MAX_VALUE);
    }

    boolean isBookmarked(String url) {
        for (Entry entry : getBookmarks()) {
            if (entry.url.equals(url)) return true;
        }
        return false;
    }

    boolean addBookmark(String title, String url) {
        if (!isWebUrl(url) || isBookmarked(url)) return false;
        List<Entry> entries = getBookmarks();
        entries.add(0, new Entry(title, url, System.currentTimeMillis()));
        writeEntries(KEY_BOOKMARKS, entries);
        return true;
    }

    void removeBookmark(String url) {
        List<Entry> entries = getBookmarks();
        entries.removeIf(entry -> entry.url.equals(url));
        writeEntries(KEY_BOOKMARKS, entries);
    }

    List<Entry> getDownloads() {
        return readEntries(KEY_DOWNLOADS, MAX_DOWNLOADS);
    }

    void addDownload(String title, String url) {
        List<Entry> entries = getDownloads();
        entries.removeIf(entry -> entry.url.equals(url));
        entries.add(0, new Entry(title, url, System.currentTimeMillis()));
        while (entries.size() > MAX_DOWNLOADS) entries.remove(entries.size() - 1);
        writeEntries(KEY_DOWNLOADS, entries);
    }

    void clearDownloads() {
        preferences.edit().remove(KEY_DOWNLOADS).apply();
    }

    String getSearchEngine() {
        return preferences.getString(KEY_SEARCH_ENGINE, "google");
    }

    void setSearchEngine(String engine) {
        preferences.edit().putString(KEY_SEARCH_ENGINE, engine).apply();
    }

    boolean isDarkMode() {
        return preferences.getBoolean(KEY_DARK_MODE, true);
    }

    void setDarkMode(boolean dark) {
        preferences.edit().putBoolean(KEY_DARK_MODE, dark).apply();
    }

    /** Converts an omnibox value to a web URL, using the selected search engine for text. */
    String urlFromInput(String input) {
        if (input == null) return null;
        String value = input.trim();
        if (value.isEmpty()) return null;

        if (value.startsWith("//")) return "https:" + value;
        if (value.matches("(?i)^https?://.*")) return value;
        if (value.matches("(?i)^[a-z][a-z0-9+.-]*://.*")
                || value.matches("(?i)^(mailto|tel|geo|magnet|intent|market|about|file|data|javascript):.*")) {
            // Keep non-web schemes available to the external-link handler.
            return value;
        }

        String candidate = value;
        if (!candidate.contains("/") && !candidate.contains(":")
                && (candidate.equals("localhost") || candidate.matches("(?i)^.*\\..*"))) {
            candidate = "https://" + candidate;
        } else if (candidate.matches("(?i)^localhost(:[0-9]+)?(/.*)?$")
                || candidate.matches("(?i)^[0-9]+\\.[0-9]+\\.[0-9]+\\.[0-9]+(:[0-9]+)?(/.*)?$")) {
            candidate = "https://" + candidate;
        } else if (candidate.matches("(?i)^[^\\s/]+\\.[^\\s/]+(/.*)?$")) {
            candidate = "https://" + candidate;
        }

        if (isWebUrl(candidate)) return candidate;
        return searchUrl(value);
    }

    String searchUrl(String query) {
        String engine = getSearchEngine();
        String base;
        if ("duckduckgo".equals(engine)) {
            base = "https://duckduckgo.com/?q=";
        } else if ("bing".equals(engine)) {
            base = "https://www.bing.com/search?q=";
        } else {
            base = "https://www.google.com/search?q=";
        }
        try {
            return base + URLEncoder.encode(query == null ? "" : query, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            return base + query;
        }
    }

    static boolean isWebUrl(String url) {
        if (url == null) return false;
        String scheme = Uri.parse(url).getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    }

    static String host(String url) {
        if (url == null) return "";
        String host = Uri.parse(url).getHost();
        return host == null ? "" : host.toLowerCase(Locale.ROOT);
    }

    static String displayUrl(String url) {
        if (url == null || url.isEmpty()) return "New tab";
        String host = host(url);
        if (host.isEmpty()) return url;
        String path = Uri.parse(url).getPath();
        return host + (path == null ? "" : path);
    }

    private List<Entry> readEntries(String key, int limit) {
        List<Entry> result = new ArrayList<>();
        String json = preferences.getString(key, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length() && result.size() < limit; i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                String url = object.optString("url", "");
                if (url.isEmpty()) continue;
                result.add(new Entry(object.optString("title", url), url,
                        object.optLong("time", 0L)));
            }
        } catch (JSONException ignored) {
            // A damaged preference should not prevent the browser from opening.
        }
        return result;
    }

    private void writeEntries(String key, List<Entry> entries) {
        JSONArray array = new JSONArray();
        for (Entry entry : entries) {
            JSONObject object = new JSONObject();
            try {
                object.put("title", entry.title);
                object.put("url", entry.url);
                object.put("time", entry.time);
                array.put(object);
            } catch (JSONException ignored) {
                // All values are non-null strings/longs; this is only a safeguard.
            }
        }
        preferences.edit().putString(key, array.toString()).apply();
    }
}
