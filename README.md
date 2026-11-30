# Arena AI — Native Android WebView Wrapper

A native Android (Kotlin + Material 3) WebView wrapper project for `https://arena.ai/`.

## Implemented Native Capabilities

- **Cloudflare & OAuth Persistent Session**: Sanitizes `; wv` from the default User-Agent so Cloudflare Turnstile, Google Sign-In, GitHub OAuth, and Hugging Face auth succeed, enables third-party cookies, and flushes cookies across lifecycle pauses.
- **OAuth & Consent Popups**: `AppChromeClient.onCreateWindow` opens `window.open()` flows inside an in-app modal WebView sharing `CookieManager`.
- **File Uploads & Camera Capture**: `onShowFileChooser` supports multi-file selection, document pickers, and direct camera photo capture via `FileProvider`.
- **Blob & HTTP Downloads**: Intercepts both standard HTTP downloads (`DownloadManager`) and in-browser `blob:`/`data:` exports (`BlobDownloadBridge` via `MediaStore.Downloads`).
- **Live Audio & Camera Permissions**: Bridges `WebChromeClient.onPermissionRequest` to Android runtime `RECORD_AUDIO` and `CAMERA` permissions.
- **Edge-to-Edge & IME Resizing**: Uses `enableEdgeToEdge()` + `WindowInsetsCompat` with `adjustResize` so the bottom prompt composer stays visible above the keyboard.
- **Smart Pull-to-Refresh & Back Stack**: Prevents pull-to-refresh when `webView.scrollY > 0`; handles predictive back through WebView history and popup dialogs.
- **Offline Error Screen & Auto-Reconnect**: `NetworkMonitor` displays a native retry screen when offline and reloads automatically when connectivity returns.

## Building the APK

### Option 1: GitHub Actions (No Android Studio Required)
1. Push this project to a GitHub repository (ensure the `.github/workflows/build-apk.yml` file is at `.github/workflows/build-apk.yml`).
2. Open the **Actions** tab and wait for **Build Android APK** to finish.
3. Download `arena-ai-debug-apk` from **Artifacts** and unzip to get `app-debug.apk`.

### Option 2: Android Studio
1. Open this folder in **Android Studio** (Ladybug / Meerkat or newer).
2. Let Gradle Sync download dependencies automatically.
3. Choose **Build > Build Bundle(s) / APK(s) > Build APK(s)** or click **Run**.
4. Output APK path: `app/build/outputs/apk/debug/app-debug.apk`.

### Option 3: Command Line (JDK 17 + Gradle 8.11+ + Android SDK)
```bash
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
