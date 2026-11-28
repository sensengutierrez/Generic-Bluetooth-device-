# BlueTimpla

Android app para sa kahit anong Bluetooth device: connect, timpla ng sound, at analyse.

## Features
- **Devices:** Bluetooth on/off, scan (Classic + BLE), pair / connect / disconnect / unpair, signal (dBm, bars, approx distance), battery %, profiles, BLE GATT inspect.
- **Timpla:** media volume, presets, equalizer, Bass Boost, 3D/Surround, Loudness. Works on the global output (session 0) or on a music app's own audio session.
- **Analyse:** live spectrum + waveform, RMS/peak level, clipping warning, bass/mid/treble balance, speaker test tone (left/right, 20 Hz–20 kHz sweep).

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

APK: `app/build/outputs/apk/debug/app-debug.apk`. Every push to `main` also builds the APK in GitHub Actions (download it from the run's artifacts).

Kotlin + Jetpack Compose, minSdk 26, targetSdk 35.
