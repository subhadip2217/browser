# ShieldLite

ShieldLite is a lightweight Android browser built on Android System WebView and Brave's native `adblock-rust` engine. It combines network blocking, cosmetic filtering, supported uBlock scriptlets, per-site Shield controls, and Chrome-like browser controls in one ARM64 APK.

## Ad blocking

The app uses the `adblock-rust` engine through `io.github.mlm-games:adblock:0.1.3`; it is not just a hosts file. The runtime filter set includes:

- **uBlock Origin / uAssets**: core and yearly filters, general, mobile, quick-fixes, unbreak, privacy, removeparam, annoyances, badware, resource-abuse, link-shortener, and uBOL lists
- **EasyList family**: EasyList, EasyPrivacy, and EasyList Cookie
- **AdGuard**: mobile-optimized Base, Tracking, Annoyances, and Social lists
- **Fanboy**: Annoyance and Cookie Monster lists
- **Brave-maintained lists**: unbreak, specific, social, Android-specific, first-party, regional first-party, first-party/CNAME-derived, cookie, and sugarcoat rules
- **Additional blocking list**: Fanboy mobile-notification rules
- **Site-specific fallback rules**: Brave/uBlock YouTube ad slots and Spotify ad elements/endpoints; normal Spotify playback streams are not blocked
- **Safety/community lists**: URLhaus and Peter Lowe's converted adserver list

A small built-in network and cosmetic fallback is installed immediately when no cached engine exists. Cached filters and a serialized engine are reused on later launches. Lists are refreshed in the background about once per day, and **Shield → Update filters** / **Settings → Update filter lists** starts an immediate update. A failed update keeps the previous engine active.

WebView requests are checked with their page URL and request type. Matched requests can be blocked, given a transparent/empty response, or served from a filter redirect. `$removeparam`/URL rewrites are followed for GET and HEAD requests. Cosmetic CSS and supported scriptlets are injected at document start through AndroidX WebKit when the installed WebView supports it, with a page-finished compatibility fallback. Service Worker requests are intercepted through Android's `ServiceWorkerController` where available.

### Per-site controls and counters

Tap the Shield button to see the current site's protection state, session/lifetime blocked-request counters, cached list count, and filter-update action. Shield can be turned off for one site without disabling the rest of the browser. The global ad/tracker switch is in **Settings**.

### YouTube and extension compatibility

YouTube-specific uBlock rules and supported cosmetic/scriptlet rules are included. This is a strong in-browser attempt at Brave/uBlock-style blocking, not a guarantee that every ad or anti-adblock mechanism will be stopped: WebView is not a full browser extension host, and sites can change their players, requests, or markup. Use the in-app filter update action if a site changes.

## App and filter updates

**Update app** is available in the main menu and **Settings**. It checks the repository's latest public GitHub release, shows the installed and latest versions, and offers to download the newer APK. After the download completes, Android's package installer opens for your confirmation. On Android 8.0+, you may need to allow installation from unknown sources first. The app does not silently replace itself.

This is separate from **Update filter lists**, which refreshes the adblock rules without replacing the app.

## Browser features

- Native omnibox with URL detection and Google, DuckDuckGo, or Bing search
- Multiple tabs, incognito tabs, a Chrome-style tab switcher, and incognito-aware new windows
- Incognito pages are excluded from browsing history and clearly labeled in the UI
- Chrome-style title/URL rows for tabs, bookmarks, history, and downloads
- Chrome-style collapsible address bar with a persistent bottom toolbar
- Scroll down to hide the address bar; scroll up or tap Address to bring it back
- Back, forward, reload/stop, tabs, menu, home, and Android back navigation
- Persistent browsing history and bookmarks
- Downloads through Android Download Manager (HTTP/HTTPS downloads)
- Find in page, share current link, and external app links
- File picker for WebView file inputs
- Per-site Shield controls, global protection switch, and blocked counters
- Dark theme and optional WebView dark mode
- Clear history, cookies/site data, and cache
- Third-party cookies disabled and Safe Browsing/SSL error protection where supported
- HTTP/HTTPS links can be opened directly from other apps

## APK build

GitHub Actions builds an ARM64 debug APK on pushes to `main` and through **workflow dispatch**. To build manually, use JDK 21, Android Gradle Plugin 9.1.1, Gradle 9.3.1, and Android SDK 37.

1. Open the repository's **Actions** tab.
2. Run **Build ShieldLite Android APK** with this branch selected, or push to `main`.
3. Open the latest successful run and download the **ShieldLite-Advanced-APK** artifact or its GitHub Release.

The app supports Android 8.0 (API 26) or later because the native adblock wrapper requires API 26. The APK packages ARM64 native code only. The first online filter download/build can take longer than a normal browser launch; the built-in fallback and cached engine keep subsequent launches fast.

## Dependencies and attribution

- [Brave adblock-rust](https://github.com/brave/adblock-rust), via [mlm-games/adblock-rs-kt-wrapper](https://github.com/mlm-games/adblock-rs-kt-wrapper).
- [uBlock Origin uAssets](https://github.com/uBlockOrigin/uAssets) filter lists.
- [EasyList](https://easylist.to/) and [EasyPrivacy](https://easylist.to/).
- [AndroidX WebKit](https://developer.android.com/jetpack/androidx/releases/webkit).

ShieldLite is independent and is not affiliated with Brave Software, Google, or the uBlock Origin project.
