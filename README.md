# My Launcher

My Launcher is a plain, normal, full Android home screen launcher - made to be the best one: many ready-made layouts, everything customizable, fast and light on every kind of phone, including Qin keypad phones (small screen, D-pad, low RAM) and normal touch phones. English UI. No ads, no tracking, no account. Works offline except updates.

## Layouts

One tap in Launcher Settings > Layout presets applies a whole setup, and everything stays editable afterwards:

- **Qin** - big clock, Gregorian date and Hebrew date, three big buttons (Messages, Call History, Contacts, all customizable), then 3x3 pages of big icons with page dots, on a dark blue gradient. Full D-pad navigation with a big focus highlight.
- **Classic** - 4x5 grid, dock, swipe up for all apps.
- **Pixel** - 5x5, round icons, search bar at the bottom, clock at a glance.
- **Samsung** - 4x5 squircle icons, dock with apps button, search on top.
- **Minimal** - few big icons, no labels, no search bar.
- **Big Icons** - huge icons and text for accessibility.
- **Kids / Simple** - 3x3 big icons, no clutter.
- **Compact** - 6x7 small icons, list drawer, for power users.
- **Elegant Dark** - dark gradient, teardrop icons, analog clock.

## Features

- Real HOME launcher with a first-run screen to set it as the default home app.
- Multiple home pages, swipe or D-pad between them, page indicator dots/line/numbers.
- App drawer: swipe up or All apps button, alphabetical, search at the top, letter fast-scroll, All / Frequent / New tabs, grid or list, recent and frequent rows. Search can also find contacts, launcher settings and files.
- Dock with customizable favorite apps, folders (drag app onto app, rename, preview grid), drag and drop between home, dock, folders and pages, long-press menus (app info, uninstall, remove, rename, change icon from gallery, per-icon size, swipe-up secondary app, hide app, app shortcuts).
- Widgets: standard Android widgets hosted in a widget area, add/resize/remove, optional widget stack (swipe sideways through widgets), plus built-in clock/date header (big digital, digital, analog, minimal) with optional Hebrew date and battery percent.
- Wallpaper from gallery, system picker, gradients or colors, dim, transparent status/navigation bars, hide status bar and full-screen mode.
- Notification badges (dot or count) with optional notification access.
- Customization: grid columns/rows (home, drawer and per page), icon size, text size, labels on/off and color, dock on/off/size/labels, search bar on/off/position, icon shape (circle/squircle/square/teardrop/system), icon packs (standard appfilter format), light/dark/system theme, accent color, drawer style and animation, page transitions (slide/fade/cube), folder cover styles, extra-large text and high contrast.
- Gestures, all assignable: swipe up/down/left/right, swipe up from the bottom edge, double-tap, pinch, two-finger swipe, corner swipe, long-press empty space, draw a letter (L, C, O, S, V, Z, I), edge swipe to go back inside the launcher. Actions include drawer, search, notifications, lock screen, flashlight, camera, quick panel, hidden space, extra panel, profile switch, screenshot, agenda, music and any chosen app.
- Hidden space: double-tap opens a hidden panel with apps that do not show anywhere else, optional PIN. Extra apps panel: a second drawer for favorites. Disguised folders that look like a normal app icon. Hide apps with optional PIN.
- Profiles: save whole setups (Work / Home / Kids) and switch by gesture or button.
- App lock with PIN or fingerprint for chosen apps, smart folders (Games, Social, Tools...), quick settings panel (flashlight, brightness, Wi-Fi/Bluetooth panels, volume, music, timer, stopwatch, calendar agenda, clipboard).
- Backup/restore the whole setup to a file, share the setup file, optional auto-backup.
- Qin/keypad support: visible D-pad focus everywhere, center key opens, Back goes back, Menu key opens menus, optional number-key shortcuts, scrollable settings, nothing cut off on small screens. Lightweight: no third-party libraries, icon cache, fast cold start.

Honest limits: Android only lets an app lock the screen or take a screenshot through an accessibility service the user turns on (\"My Launcher lock screen\" reads nothing). Wi-Fi and Bluetooth cannot be toggled directly by apps anymore, so the quick panel opens the system panels. Edge-swipe Back works inside the launcher; the system gesture bar outside it is controlled by Android. Widgets live in a resizable widget area (with optional stack), not free-form grid cells yet.

## Self-update

Like the owner's other apps, My Launcher updates itself from this repo's GitHub Releases:

- On launch it fetches `version.json` from the latest release (`releases/latest/download/version.json`) and compares `version_code` with its own, at most once a day. A manual check is in Launcher Settings > About and updates.
- When a newer version exists it shows an update prompt in English with the release notes for the newest version only. On approval it downloads `MYLAUNCHER.apk`, verifies its SHA-256, and installs it in place - every release is signed with the same key.
- If the check fails (no network, no release yet), the app just continues normally.

## Releases

Releases are built by the `release` workflow (workflow_dispatch with a version input) in `.github/workflows/release.yml`. It decrypts the signing keystore from `keystore/keystore.p12.enc` in the repo (openssl aes-256-cbc with salt + pbkdf2, committed by the one-off `bootstrap` workflow) using the repo secrets `KEYSTORE_PASSWORD` / `KEY_PASSWORD`, and fails loudly if the encrypted file or the secrets are missing, so a release is never signed with a debug key. It publishes `MYLAUNCHER.apk` and `version.json` (version_code/versionCode, version_name/versionName, apk_url/apkUrl, sha256, size_bytes/size, notes) from the matching section of `RELEASE_NOTES.md`.

## Build

Kotlin, package `com.mylauncher.app`, minSdk 23 (Android 6.0, for Qin and other old/low-memory phones; newer APIs are guarded at runtime), targetSdk 34, AGP 8.5.2, Kotlin 2.0.20. No AndroidX and no third-party libraries - plain Android framework plus Kotlin stdlib, so the APK stays tiny and fast. Code is organized for easy future updates: `Prefs.kt` (settings, presets, Hebrew date), `Apps.kt` (app discovery, icons, launching), `Ui.kt` (drawing helpers), `MainActivity.kt` (home screen), `DrawerActivity.kt` (app drawer), `SettingsActivity.kt` (all customization), `Extras.kt` (hidden space, profiles, app lock, quick panel, letter gestures), `Services.kt` (badges, lock service, update file provider), `Updater.kt` (self-update).
