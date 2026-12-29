# Tailora

Full-screen remote control for your own computers on Android, over [Tailscale](https://tailscale.com).

Tailora is a thin Android shell around the web client bundled with [TailRemote](https://github.com/LewisOrton/tailremote): streaming, touch, keyboard and file transfer all stay in the web page, while the app adds the phone-native parts — immersive full screen, rotation, keep-awake, a floating settings ball, live stats and a device list.

## Features

- **Multiple computers** — the home screen shows each one's name, last picture and online state; group them, or set one to connect automatically on launch.
- **Two ways to add** — scan the QR code shown in the TailRemote window on your computer, or paste its link.
- **Full-screen picture** — landscape or portrait, screen stays awake while connected, and short trips to the background do not drop the session.
- **Floating ball** — drags and snaps to either edge, opens settings without leaving the session.
- **Live stats** — fps, round trip, decode time, bitrate and packet loss, placeable in six positions.
- **Background keep-alive** — the session stays connected for up to 5 minutes after switching apps.

## Security posture

- Only `https://*.ts.net` addresses are accepted; cleartext HTTP is blocked and certificate problems cancel the connection — there is no "proceed anyway".
- The web view may only reach the computer you are connected to; external links you tap open in the system browser.
- No native JavaScript bridge is exposed to the page; camera/microphone permission requests from the page are denied.
- No analytics, ads or third-party reporting; system backup is disabled. Computer addresses and thumbnails never leave the phone.
- The session disconnects after more than 5 minutes in the background.

## Build

Needs JDK 17+ and the Android SDK (`platforms;android-37.0`, `build-tools;37.0.0`).

```sh
export ANDROID_HOME=<SDK dir>
./gradlew testDebugUnitTest assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`. The test build uses the package `dev.tailora.test`, so it can be installed beside a release build.

For a release build, sign with your own key kept outside the repo, e.g.:

```sh
keytool -genkeypair -v -keystore ~/.android-keystores/tailora.jks -alias tailora -keyalg RSA -keysize 4096 -validity 10000
```

## License

AGPL-3.0 — see [LICENSE](LICENSE). Tailora is a derivative of [TailRemote-for-Android](https://github.com/ThermalEX/TailRemote-for-Android) by ThermalEX, Copyright © 2026 ThermalEX; see [NOTICE](app/src/main/assets/upstream/NOTICE.txt). Dependencies: ZXing core, androidx.webkit and Kotlin, all Apache License 2.0.
