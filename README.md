# ShieldLite

**ShieldLite** is a small Android browser built on the Android System WebView already available on the phone. It aims to keep the app package light while blocking many common advertising and tracking requests.

## Features

- Lightweight native Android interface with an address/search bar.
- Host-based ad and tracker request blocking.
- A built-in starter blocklist that works immediately.
- Optional downloadable and locally cached hosts blocklist.
- Per-site exceptions, protection on/off control, and a blocked-request counter.
- Third-party cookies disabled, Android Safe Browsing enabled where supported, and mixed-content loading disabled.
- Downloads through Android Download Manager.
- Clear cookies, cache, form data, and browsing history from the menu.

## Get the APK

The GitHub Actions workflow builds an installable debug APK on every push to `main` and can also be run manually.

1. Open this repository's **Actions** tab.
2. Select **Build ShieldLite Android APK** and open the latest successful run.
3. Download the `ShieldLite-APK` artifact. A copy is also attached to the workflow's GitHub Release.

## Build locally

Open the repository in Android Studio with JDK 17 and Android SDK 35, then run the Gradle task `assembleDebug`.

Output: `app/build/outputs/apk/debug/app-debug.apk`.

## APK size

ShieldLite does not bundle Chromium or another browser engine. It uses Android System WebView supplied by the phone, and has no third-party runtime libraries. Around 5 MB is a design target, not a guaranteed size; the actual APK size is determined by the generated build.

## Ad-blocking limits

ShieldLite uses WebView request interception and host-based rules. It starts with a small built-in list and can download the [StevenBlack hosts list](https://github.com/StevenBlack/hosts) to broaden coverage. The downloaded list is cached on the device and refreshed approximately once per day when the browser is opened.

This is **not** Brave's native Shields engine. It does not implement full Adblock Plus/uBlock filter syntax, cosmetic filtering, scriptlets, or browser-engine-level anti-fingerprinting. It blocks many third-party ad and tracker hosts, but cannot reliably remove ads served from the same domain as the page (including some video-platform ads). Some sites may need a per-site exception or protection turned off.

The hosts list is downloaded at runtime and is not bundled into the APK.

## Privacy

- No analytics or advertising SDK is included.
- The app requests internet and network-state access only.
- Website content is rendered by Android System WebView.
- The filter list is fetched from the upstream URL visible in the source.

## Attribution

- [StevenBlack/hosts](https://github.com/StevenBlack/hosts) — optional external hosts blocklist, downloaded at runtime.
- ShieldLite is independent and is not affiliated with Brave Software.
