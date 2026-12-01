# ShieldLite

A lightweight Android browser based on the device's Android System WebView and Brave's native `adblock-rust` engine.

## Advanced ad blocking

ShieldLite replaces the original hosts-only blocker with Brave's native `adblock-rust` engine. It downloads and combines these maintained filter sources (Brave-level coverage):

- **uBlock Origin**: core, general, mobile, quick-fixes, unbreak, privacy, annoyances, badware, resource-abuse and uBOL-compatible lists
- **EasyList family**: EasyList, EasyPrivacy, EasyList Cookie
- **AdGuard**: Base, Tracking Protection, Annoyances, Social Media
- **Fanboy**: Annoyance + Cookie Monster lists
- **Peter Lowe’s** Ad and tracking server list
- Large built-in fallback domain list for offline / first-run protection

The engine evaluates WebView subresource requests using the page URL and request type. It supports network rules, exceptions, redirects/rewrites, cosmetic CSS and supported uBlock-style scriptlets. Where supported by the installed WebView provider, AndroidX WebKit injects cosmetic/scriptlet code at document start and intercepts Service Worker requests.

Filter lists are downloaded at runtime and refreshed about once per day. The engine cache is versioned so the expanded filter set is rebuilt after this update. Larger lists require more initial download time and storage. A compiled engine is cached locally, reducing repeated parsing on later launches. The initial filter download/build needs an internet connection and may take longer than normal browser startup.

### YouTube

ShieldLite loads YouTube-specific rules from the uBlock Origin feeds into adblock-rust, applies supported scriptlets, and injects aggressive cosmetic CSS to hide ad slots, overlays, promoted content and companion ads.

This is a serious attempt at in-browser YouTube ad blocking (closer to Brave’s aggressiveness), not a guarantee. YouTube can change its ad delivery, playback requests, player code or anti-adblock checks; some rules also depend on WebView features and filter-engine compatibility. Use the in-app filter update action if ads return.

WebView is not a full desktop browser extension host, so not every uBlock Origin feature or browser API can be reproduced exactly.

## Browser features

- Native address/search bar and Android WebView
- Back, forward, home, reload and external-link handling
- Per-site protection exceptions and protection on/off
- Session and lifetime blocked-request counters
- Filter-list update action
- Downloads through Android Download Manager
- Clear browsing data
- Third-party cookies disabled and Android Safe Browsing enabled where supported

## APK build

GitHub Actions builds an ARM64 debug APK on pushes to `main`.

1. Open the repository's **Actions** tab.
2. Open the latest successful **Build ShieldLite Android APK** run.
3. Download the `ShieldLite-Advanced-APK` artifact or use the GitHub Release attached to that run.

Build requirements: JDK 21, Android Gradle Plugin 9.1.1, Gradle 9.3.1 and Android SDK 37. The app targets Android 8.0 (API 26) or later because the native adblock wrapper requires API 26. The APK packages ARM64 native code only.

## Dependencies and attribution

- [Brave adblock-rust](https://github.com/brave/adblock-rust), via [mlm-games/adblock-rs-kt-wrapper](https://github.com/mlm-games/adblock-rs-kt-wrapper).
- [uBlock Origin uAssets](https://github.com/uBlockOrigin/uAssets) filter lists.
- [EasyList](https://easylist.to/) and [EasyPrivacy](https://easylist.to/).
- [AndroidX WebKit](https://developer.android.com/jetpack/androidx/releases/webkit).

ShieldLite is independent and is not affiliated with Brave Software or the uBlock Origin project.
