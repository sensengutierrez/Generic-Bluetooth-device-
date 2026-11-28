# BlueTimpla

Android app para sa kahit anong Bluetooth device: connect, timpla ng sound, at analyse.

## Features
- **Devices:** Bluetooth on/off, scan (Classic + BLE), pair / connect / disconnect / unpair, signal (dBm, bars, approx distance), battery %, profiles, BLE GATT inspect.
- **Timpla:** media volume, presets, equalizer, Bass Boost, 3D/Surround, Loudness. Works on the global output (session 0) or on a music app's own audio session.
- **Analyse:** live spectrum + waveform, RMS/peak level, clipping warning, bass/mid/treble balance, speaker test tone (left/right, 20 Hz–20 kHz sweep).

- **Device type:** tells if it's earbuds, headphones, speaker, soundbar, car audio, smartwatch, keyboard, controller, TV, etc. (from Bluetooth class, BLE appearance, name and profiles), and shows where the sound is playing right now.
- **App:** Dark / Light / Auto theme, Exit button (closes the app and turns sound effects off), auto-update from GitHub releases.

## Releases and auto-update
Bump `versionCode` and `versionName` in `app/build.gradle.kts` and merge to `main`. GitHub Actions builds the signed APK and publishes release `v<versionName>`. The app checks the latest release on launch (and from menu > Check for update) and offers to download and install it.

Every release APK must be signed with the same key, or it can't update the installed app. The key is not in this repo. CI reads it from two repository secrets:
- `SIGNING_KEYSTORE_B64`: the keystore file, base64-encoded
- `SIGNING_PASSWORD`: its password

Without them CI still builds a (debug-signed) APK but publishes no release. Local signed build: `SIGNING_KEYSTORE=/path/bluetimpla.jks SIGNING_PASSWORD=... ./gradlew assembleRelease`.

## Android limits
- Android 13+: apps can't turn Bluetooth off directly, so the app opens Bluetooth Settings. Turning on shows a system popup.
- Direct audio connect uses a hidden API; if the phone blocks it, Bluetooth Settings opens.
- Global EQ (session 0) does not work on every phone. Play music in Spotify / YT Music / VLC and pick that app in the Timpla tab.
- The analyser needs the Microphone permission to read the phone's output audio (Visualizer API). It does not record.

## Build
Requires JDK 17+ and the Android SDK (platform 35).

```
./gradlew assembleDebug
```

Signed APK: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`. Tests: `./gradlew testReleaseUnitTest`.

Kotlin + Jetpack Compose, minSdk 26, targetSdk 35.
