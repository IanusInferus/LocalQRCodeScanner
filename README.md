# Local QR Code Scanner

A small, standalone Android app for offline QR scanning and generation.
Only **android.permission.CAMERA** is requested.

- Scan standard QR codes with CameraX, autofocus and a torch.
- Adjust zoom with a slider while scanning. An empty stopped camera view is black.
- Pinch with two fingers on the live camera preview to zoom; the slider and ratio
  stay synchronized with the camera.
- Zoom text and slider share one row. START/STOP and TORCH sit above IMPORT and PASTE.
- Preview starts at 3:4 in portrait (4:3 in landscape), then follows the camera's actual upright aspect ratio.
  Captured and imported images keep their own proportions without cropping.
- Keep the captured camera image visible with its result; Start camera resumes
  scanning. The captured image stays in memory only.
- Import a QR image through Android's system document picker.
- Copy an image and tap **PASTE** on the Scan tab, or share a single image
  from another app to **Local QR Code Scanner** to scan it immediately.
- Imported images remain visible in the preview, including images with no QR.
- Read and copy results, or explicitly share them with another app.
- Successful scans open a separate result screen. Back returns to the retained
  image; RESULT reopens the decoded text and its actions.
- For HTTP/HTTPS links, **OPEN** uses Android's default handler. **OPEN WITH**
  shows the native chooser with app icons and dynamically discovered URL handlers.
- Generate QR codes from text, preview them, save PNG through the system
  document picker, and share PNG using a temporary FileProvider grant.
- No persistent history, automatic actions, forwarding, Bluetooth, Wi-Fi
  configuration, Internet access, location, vibration or broad storage access.
- Generation and image import work without granting camera access.

Android 5.0 (API 21) or newer. Scanning and generation happen locally.
QR data is inert until you press a button. Android's picker may offer cloud
providers, and a chosen browser or sharing destination has its own permissions.

## Build

Install JDK 17 or 21 and Android SDK 36. Set `ANDROID_HOME` or put
`sdk.dir=/path/to/android/sdk` in your untracked `local.properties`.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
.\gradlew.bat assembleDebug assembleRelease lintDebug testDebugUnitTest
python scripts/check_apk_permissions.py app/build/outputs/apk/debug/app-debug.apk
python scripts/check_apk_permissions.py app/build/outputs/apk/release/app-release-unsigned.apk
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.
The release APK is intentionally unsigned; use your own release signing key
before distributing it. Application ID: `org.localqrcodescanner` for both debug and release.

With a test device or emulator attached:
```powershell
.\gradlew.bat connectedDebugAndroidTest
```

Device tests exercise native Unicode QR round trips, non-QR rejection and
oversized payloads. Unit tests check the URL allowlist.

## Privacy

Local QR Code Scanner performs QR decoding and generation on the device. It has no
Internet permission, telemetry, advertisements, scan forwarding or persistent
scan history. Android backup is disabled.

The only requested permission is CAMERA, requested when you press Start camera.
Image import and generation work without camera permission. Camera access stops
when leaving the scanning screen or the app.

Import uses Android's system document picker and accesses only the selected URI.
Paste reads the clipboard only when you tap **PASTE**. Paste and incoming
shares use Android content URIs. Copied text and web links are never fetched.
PNG export uses the system Save as picker. Image sharing writes a PNG in the
app's private cache and grants the chosen recipient temporary read access.
The most recently shared PNG may remain cached until Android clears the cache
or you clear the app's data.

Copy explicitly sends content to the system clipboard. Share explicitly sends
content to your chosen application. Open in browser explicitly sends the HTTP
or HTTPS URL to a browser. These destination applications and document providers
may access the network under their own permissions.

Input and current results may be retained temporarily by Android when restoring
the current screen after rotation or process recreation; they are not a history.
The current captured camera frame or imported image remains only in memory while
the app is running, including across rotation. Starting another scan or importing
another image replaces it; it is not saved as scan history.

## Dependencies

Local QR Code Scanner is a standalone Android application.

- **CameraX 1.4.2** supplies the camera preview, analysis frames, zoom, torch and
  camera lifecycle management. It is provided by AndroidX under Apache 2.0.
- **ZXing-C++ Android wrapper v3.0.2.7** supplies QR decoding and generation.
  Gradle resolves `com.github.markusfisch:zxing-cpp:v3.0.2.7` through JitPack.
  Source: https://github.com/markusfisch/zxing-cpp/tree/v3.0.2.7
  This dependency includes the Kotlin/JNI wrapper and native libraries.
- **AndroidX AppCompat, Activity and Lifecycle** provide Android UI and lifecycle
  support. Kotlin and kotlinx.coroutines support the application implementation.

The declared dependencies and versions are in [app/build.gradle.kts](app/build.gradle.kts). No local AAR
file is used or bundled as a build input.

The build uses JDK 17 or 21, Gradle 8.11.1, Android Gradle Plugin 8.10.0,
Kotlin 2.2.10 and Android SDK 36.

Copyright and license notices are retained in [LICENSE](LICENSE) and the
[third-party notices](#third-party-notices) below. Required notices and full
license texts are also included in the application's About screen.

## Third-party notices

ZXing-C++ and the Android wrapper — Apache License 2.0.
Source and copyright notices: https://github.com/markusfisch/zxing-cpp/tree/v3.0.2.7

AndroidX (including CameraX), Kotlin and kotlinx.coroutines — Apache License 2.0.
Sources: https://android.googlesource.com/platform/frameworks/support/
and https://github.com/JetBrains/kotlin

The full [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)
is available online and in the application's About screen.
