# My Launcher

My Launcher is a lightweight Android home screen with a Qin-style layout for keypad phones and touch phones. It has an English interface, no ads, no tracking and no account. It works offline except for update checks.

## Using the launcher

- **Home:** A large clock, Gregorian and Hebrew dates, and shortcuts for Messages, Call History and Contacts. Long-press a shortcut to change it. Android's Phone app opens instead if the device doesn't expose a separate call history screen.
- **App pages:** Swipe left or right to move between pages. On a keypad, use the D-pad to move between icons and across page edges; press the center key to open the focused app. Press Back to return to the clock page.
- **All apps:** Open the drawer with the **All apps** button or the Home screen menu. Search by app name. Opening the drawer normally leaves the keyboard closed until you tap Search.
- **Hidden and extra apps:** Double-tap empty space on Home to open Hidden space. Swipe up on Home to open the extra apps panel. Choose apps for either panel in Launcher Settings. Hidden apps are hidden within My Launcher, not in Android's own screens.
- **Settings:** Open **All apps > Settings**, or long-press empty space on Home and choose **Launcher settings**. You can change the wallpaper, manage the two app panels and check for updates. If My Launcher is not your default home app, you can set it there.

## Self-update

Like the owner's other apps, My Launcher updates itself from this repo's GitHub Releases:

- On launch it fetches `version.json` from the latest release (`releases/latest/download/version.json`) and compares `version_code` with its own, at most once a day. A manual check is in Launcher Settings > About and updates.
- When a newer version exists it shows an update prompt in English with the release notes for the newest version only. On approval it downloads `MYLAUNCHER.apk`, verifies its SHA-256, and installs it in place - every release is signed with the same key.
- If the check fails (no network, no release yet), the app just continues normally.

## Releases

Releases are built by the `release` workflow (workflow_dispatch with a version input) in `.github/workflows/release.yml`. It decrypts the signing keystore from `keystore/keystore.p12.enc` in the repo (openssl aes-256-cbc with salt + pbkdf2, committed by the one-off `bootstrap` workflow) using the repo secrets `KEYSTORE_PASSWORD` / `KEY_PASSWORD`, and fails loudly if the encrypted file or the secrets are missing, so a release is never signed with a debug key. It publishes `MYLAUNCHER.apk` and `version.json` (version_code/versionCode, version_name/versionName, apk_url/apkUrl, sha256, size_bytes/size, notes) from the matching section of `RELEASE_NOTES.md`.

## Build

Kotlin, package `com.mylauncher.app`, minSdk 23 (Android 6.0, for Qin and other old/low-memory phones; newer APIs are guarded at runtime), targetSdk 34, AGP 8.5.2, Kotlin 2.0.20. No AndroidX and no third-party libraries - plain Android framework plus Kotlin stdlib, so the APK stays tiny and fast. Code is organized for easy future updates: `Prefs.kt` (settings, presets, Hebrew date), `Apps.kt` (app discovery, icons, launching), `Ui.kt` (drawing helpers), `MainActivity.kt` (home screen), `DrawerActivity.kt` (app drawer), `SettingsActivity.kt` (all customization), `Extras.kt` (hidden space, profiles, app lock, quick panel, letter gestures), `Services.kt` (badges, lock service, update file provider), `Updater.kt` (self-update).
