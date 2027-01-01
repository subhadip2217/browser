package com.subhadip.shieldlite;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks the repository's public GitHub releases without storing any credentials. */
final class AppUpdateChecker {
    static final String RELEASES_PAGE = "https://github.com/subhadip2217/browser/releases";
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/subhadip2217/browser/releases/latest";
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    interface Listener {
        /** Called on a worker thread. The activity should marshal UI work to the main thread. */
        void onResult(UpdateInfo update, String error);
    }

    static final class UpdateInfo {
        final String tag;
        final String releaseUrl;
        final String apkUrl;
        final String apkName;
        final boolean newer;

        UpdateInfo(String tag, String releaseUrl, String apkUrl, String apkName, boolean newer) {
            this.tag = tag;
            this.releaseUrl = releaseUrl;
            this.apkUrl = apkUrl;
            this.apkName = apkName;
            this.newer = newer;
        }
    }

    private AppUpdateChecker() {
    }

    static void check(String currentVersionName, Listener listener) {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            UpdateInfo result = null;
            String error = null;
            try {
                result = fetchLatest(currentVersionName);
            } catch (Exception exception) {
                error = exception.getMessage();
                if (error == null || error.trim().isEmpty()) {
                    error = "The update service could not be reached";
                }
            } finally {
                worker.shutdown();
            }
            if (listener != null) listener.onResult(result, error);
        });
    }

    private static UpdateInfo fetchLatest(String currentVersionName) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(LATEST_RELEASE_API).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "ShieldLite-App-Updater");
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");

            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub returned HTTP " + status);
            }
            String body = readBody(connection.getInputStream());
            JSONObject release = new JSONObject(body);
            String tag = release.optString("tag_name", release.optString("name", ""));
            String releaseUrl = release.optString("html_url", RELEASES_PAGE);
            if (!isHttpsUrl(releaseUrl, "github.com")) releaseUrl = RELEASES_PAGE;

            String apkUrl = "";
            String apkName = "";
            JSONArray assets = release.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) continue;
                    String name = asset.optString("name", "");
                    String url = asset.optString("browser_download_url", "");
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")
                            || !isHttpsUrl(url, "github.com")) continue;
                    // Prefer the ShieldLite-named artifact if a release contains several APKs.
                    if (apkUrl.isEmpty() || name.toLowerCase(Locale.ROOT).contains("shieldlite")) {
                        apkUrl = url;
                        apkName = name;
                    }
                }
            }

            boolean newer = compareVersions(currentVersionName, tag) > 0;
            return new UpdateInfo(tag, releaseUrl, apkUrl, apkName, newer);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readBody(InputStream input) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = stream.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) throw new IOException("Update response is too large");
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static boolean isHttpsUrl(String value, String expectedHost) {
        try {
            URL url = new URL(value);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && expectedHost.equalsIgnoreCase(url.getHost());
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Compares numeric release components, so v1.2-38 and 1.2.38 are equivalent. */
    static int compareVersions(String current, String latest) {
        List<Integer> currentParts = versionParts(current);
        List<Integer> latestParts = versionParts(latest);
        int length = Math.max(currentParts.size(), latestParts.size());
        for (int i = 0; i < length; i++) {
            int currentPart = i < currentParts.size() ? currentParts.get(i) : 0;
            int latestPart = i < latestParts.size() ? latestParts.get(i) : 0;
            if (currentPart < latestPart) return -1;
            if (currentPart > latestPart) return 1;
        }
        return 0;
    }

    private static List<Integer> versionParts(String value) {
        List<Integer> parts = new ArrayList<>();
        if (value == null) return parts;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\d+").matcher(value);
        while (matcher.find()) {
            try {
                parts.add(Integer.valueOf(matcher.group()));
            } catch (NumberFormatException ignored) {
                // Ignore an unusually large component instead of failing the update check.
            }
        }
        return parts;
    }
}
