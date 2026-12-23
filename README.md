# ola-s1-evnavwrapper

Lightweight (~36.5 KB), zero-dependency Android wrapper (`org.evnavwrapper`) that binds `com.olaelectric.olaevnavigation`'s exported `NavigationService` so search, entry screens (Free Roam, Hypercharger, etc.), and Light/Dark/Auto theming work without the stock HMI.

> **Known Issue — First launch may fail:** On a cold start, the first attempt to launch navigation may fail. If it does, simply tap a destination tile again to retry. This notice is also displayed at the top of the app UI.

---

## Why not launch `OlaEVNavigation` directly?

Although `com.olaelectric.olaevnavigation` exposes a launcher activity, opening it directly skips binding `com.olaelectric.navigation.service.NavigationService`. In `v5.0.1`, that causes several issues:

1. **Search does not work:** `NavigationService.onBind()` is where `OlaEVNavigation` binds `ProfileManagerService` (for the maps token / UUID) and `VehicleParserService`. Without that bind, the token refresh callback never arrives and search hangs or fails.
2. **No way to enter Free Roam or other entry screens:** Launching directly only opens the default screen — there is no UI to jump into **Free Roam**, **Hypercharger**, **Recents**, **Saved**, or **Received**.
3. **No theme control:** There is no built-in way to push **Light**, **Dark**, or scheduled **Auto** day/night switching to `OlaEVNavigation`.

This wrapper stays minimal: 5 pure Android framework Java source files with zero third-party libraries and a lightweight foreground service (`NavBridgeService`) that binds `NavigationService`, registers exit/home callbacks, applies the theme, opens the chosen screen, and immediately closes the picker UI to save RAM. When navigation exits or returns Home (or when you tap **Release RAM**), the bridge unbinds and stops itself.

---

## Features

- **Quick-pick 2×3 destination grid:** `Search`, `Recents`, `Saved`, `Received`, `Hypercharger`, and `Free Roam` (`GEOFENCE` and `TPMS` are intentionally omitted).
- **Inline theme selector:** `Light`, `Dark`, or `Auto (set time)` — defaults to **Auto** (`06:00` Light / `18:00` Dark), editable via time pickers and supporting overnight schedules.
- **Resolution-independent 5:3 layout:** Scales proportionally from live container bounds rather than fixed `dp`/`px`, rendering consistently across `1280×768` and `800×480` displays regardless of DPI.
- **Low memory footprint:** Zero AndroidX/AppCompat/Kotlin/Material dependencies, programmatic `View` + `Canvas` vector icons, `START_NOT_STICKY` foreground service, and automatic unbind/stop on Exit or Home (with duplicate `onHomeBtnClicked` suppression right after `onExitBtnClicked`).
- **Top retry notice:** Banner reminding users that the first launch may fail and to tap again to retry.
- **Edge-to-edge fullscreen (overlay-safe):** Applies XML + runtime immersive sticky fullscreen, transparent system bars, `enforceStatusBarContrast`/`enforceNavigationBarContrast = false`, display-cutout extension (`ALWAYS` on Android 11+, `SHORT_EDGES` on Android 10), and a delayed post-transition reapply. Uses visible-only `WindowInsets` fallback padding so controls never clip under a pinned bar, and intentionally does **not** hide third-party overlay windows.

---

## Known Limitations

- **Gen 3 (Android 13) top bar / stripped notification shade:** If the firmware's SystemUI leaves a persistent shade-handle bar pinned above app windows, Android 13 does not allow unprivileged apps to hide or draw over it. The wrapper prevents its own UI from clipping under reported insets, but `com.olaelectric.olaevnavigation` manages its own separate window and cannot be forced fullscreen by this wrapper without modifying the target APK or firmware SystemUI config.
- **First launch may fail:** Tap any destination tile again to retry.

---

## Latest Release (`v1.0.2`)

| Field | Value |
| :--- | :--- |
| Package | `org.evnavwrapper` (`versionCode 3`, `versionName 1.0.2`) |
| Min / Target SDK | API 29 (Android 10) / API 33 (Android 13) |
| Artifact | `EVNavWrapper.apk` (`37,412` bytes / ~36.5 KB) |
| APK SHA-256 | `428548AAEA2A3EB662F296CAD14A90F41914A53D5EC693E4E6B67DD64504E26D` |
| Signing cert | `CN=EV Nav Wrapper` (RSA 4096-bit, `apksigner` v3 scheme) |
| Cert SHA-256 | `9c86a9fa5980c228bed7076b09cc471806712117302f55c1b343c3510a87bf47` |

### Verification Status
- Built and verified statically (`aapt2 dump badging`, `apksigner verify --verbose` v3 scheme) against `com.olaelectric.olaevnavigation` v5.0.1 Binder transaction IDs and enum ordinals.
- Maps launching via the wrapper has been confirmed working on hardware; `v1.0.2` fullscreen/inset changes are awaiting live confirmation on Gen 3 Android 13. If navigation fails to launch, capture logs with:
  ```bash
  adb logcat -s OlaNav_ProfileManagerRepository OlaNav_VehicleRepository "OlaMapNavigation -> NavigationService" AndroidRuntime
  ```

---

## Installing

```bash
adb install -r EVNavWrapper.apk
```

---

## Building from Source

### Requirements
- JDK 17+ (`javac`, `keytool`)
- Android SDK `platform` (`android-33` or `android-34`+) and `build-tools` (`aapt2`, `d8`, `zipalign`, `apksigner`)

### Windows (PowerShell)

```powershell
.\build.ps1
```

Outputs `EVNavWrapper.apk` (~29 KB with the default 2048-bit debug key, ~36.5 KB with a 4096-bit release key).

#### Release signing (optional)
By default, `build.ps1` generates and uses a local, gitignored `debug.keystore` (`CN=Android Debug,O=Android,C=US`). To sign with your own release keystore without committing credentials, set environment variables before running `build.ps1`:

```powershell
$env:KEYSTORE_PATH  = "path\to\your-release.jks"
$env:KEYSTORE_ALIAS = "your-alias"
$env:KEYSTORE_PASS  = "your-store-password"
$env:KEY_PASS       = "your-key-password" # optional; defaults to KEYSTORE_PASS
.\build.ps1
```

### Linux / macOS
The build uses only standard Android SDK CLI tools (no Gradle required):
1. `aapt2 compile --dir app/src/main/res -o build/res.zip`
2. `aapt2 link -I $ANDROID_JAR --manifest app/src/main/AndroidManifest.xml --java build/gen -o build/unsigned.apk build/res.zip`
3. `javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$LAMBDA_STUBS" -classpath $ANDROID_JAR -d build/classes $(find app/src/main/java build/gen -name '*.java')`
4. `d8 --min-api 29 --lib $ANDROID_JAR --output build/dex $(find build/classes -name '*.class')`
5. Add `build/dex/classes.dex` to `build/unsigned.apk` as `classes.dex`
6. `zipalign -f -p 4` followed by `apksigner sign` and `apksigner verify`

---

## Legal Disclaimer

This project is strictly an independent, clean-room **interoperability wrapper** designed to launch and bind an already-installed, unmodified copy of `com.olaelectric.olaevnavigation`.

- **No proprietary IP is shipped in this repository.** It contains **no** APKs, **no** decompiled source code, **no** proprietary AARs/SDKs, **no** third-party assets or icons, and **no** API keys, tokens, or signing keys.
- It does **not** modify, patch, redistribute, crack, or bypass authentication, DRM, or Android permission checks in the target application.
- This is an unofficial community project and is **not** affiliated with, endorsed by, sponsored by, or connected to Ola Electric Mobility or any other company or project. All trademarks belong to their respective owners.
- Provided **"AS IS"** under the [MIT License](LICENSE), without warranty of any kind. Users are responsible for complying with applicable local laws and terms of service, and for operating their vehicle safely (do not interact with the display while riding).
