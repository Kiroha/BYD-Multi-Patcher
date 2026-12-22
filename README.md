# BYD Multi Patcher v2.1

BYD Multi Patcher modifies supported Spotify, Waze and A Better Routeplanner builds for BYD Android head units.

The project started as BYD Spotify Patcher. Version 2.X expands it into one patcher for Spotify, Waze and ABRP.

## What changed in v2.1

- Added **BYD instrument-cluster track display** for Spotify 8.9 and 9.1. The feature is enabled by default and can be turned off if required.
- Added a separate **Patch & Save APKM** option for supported apps. Patched APKMs are timestamped and saved to:
**Downloads/BYD-Multi-Patcher/** They can then be copied to another vehicle or reinstalled using an APKM-capable file manager such as CX File Explorer.
- Added a separate **Waze 5.9** profile. This older version may work better on slower BYD hardware.
- Fixed **ABRP BYD Cerence TTS language support**. Cerence TTS is no longer limited to English and can now use the selected supported navigation language.
- Added a **built-in APK/APKM file browser**, particularly for older DiLink systems such as DiLink 3 where the Android system file picker may not work correctly. The option to use an external file manager such as CX File Explorer is still available.
Thanks to **lexwah** for contributing.
- Added an optional **Debug Mode** for Waze 5.24, Waze 5.9 and ABRP. It is disabled by default. If an app is not working correctly, enable Debug Mode before patching and install the debug version. The app will collect diagnostic information for approximately 5 minutes and save the log to:
**Downloads/BYD-Multi-Patcher/** The log can then be shared with me to help investigate the problem. Debug logging is designed to exclude location and other personal data. 

## What changed in v2

- Added **ABRP**, **Waze** patching.
- Updated **Spotify 9.1** version.
- Project now uses APKM files instead of APK. APKMs are smaller and easier to find.
- Renamed the project from **BYD Spotify Patcher** to **BYD Multi Patcher**.

## Supported profiles

- **Spotify 9.1.82.2161**
- **Spotify 8.9.76.538**
- **Waze 5.25.5.0 / 5.24.0.1**
- **ABRP 7.1.7 / 7.1.8 / 7.1.12 / 8.0.4**

![app](docs/images/app.png)

## Spotify 9.1 options

Spotify 9.1 currently supports:

- BYD wide-screen layout fixes
- Interface scale: 100%-150%
- 115% default interface scale
- Player position: LHS or RHS
- Custom visible app name
- Launcher icon hue adjustment
- Optional `+` launcher badge
- Optional optimised performance profile
- v2 Improved playback restoration after vehicle restart

![Spotify 9.1 on BYD](docs/images/spotify-9.1.png)

## Spotify 8.9 options (recommended for slower BYD hardware)

Spotify 8.9 currently supports:

- Stock, Moderate or Large font size
- Left / LHD side panel
- Right / RHD side panel
- BYD landscape/orientation fix
- Custom visible app name
- Launcher icon hue adjustment
- Optional `+` launcher badge
- v2 Improved playback restoration after vehicle restart

![Spotify 8.9 on BYD](docs/images/08-app-list2.jpg)

## Waze

Waze is patched specifically for the wide BYD display rather than simply scaling the normal phone/tablet interface.

Main changes include:

- Centres the map and car position for the full-width display.
- Repositions the speedometer around the vehicle marker.
- Resizes the navigation instruction panel.
- Moves the top navigation controls down so they sit correctly on the BYD screen.
- Adjusts route-preview and active-navigation map positioning.
- Reduces the bottom drawer height to leave more map visible.
- Hides the Waze audio/music button by default.
- Applies EV defaults including CCS2.
- Optional microphone button removal.
- Waze 5.25.5.0: Android native GPS and location checks, independent of Google Play Services. Android location permissions and GPS must remain enabled. See [native location](docs/WAZE_NATIVE_LOCATION.md).
- Waze 5.25.5.0: optional **BYD compatibility without Google Play Services**, available in Android and Windows after verifying the exact bundle. Disables FCM push, Google advertising ID, Google sign-in and Google credential backup; shared Firebase services, server integrity and Waze network services remain. See [scope and checks](docs/WAZE_GOOGLE_COMPATIBILITY.md).

![Waze 1 on BYD](docs/images/waze-map.png)

![Waze 2 on BYD](docs/images/waze-navigation.png)

## ABRP

ABRP 7.1.7 / 7.1.8 / 7.1.12 / 8.0.4 gets direct integration with the BYD head unit. Source detection is exact: 7.1.7 (5980) and 7.1.8 (6013) use the 36-APK universal bundles; 7.1.12 (6050) uses the 34-APK ARM bundle (arm64-v8a + armeabi-v7a). All three contain 7 densities and 24 languages. 8.0.4 (6166) uses the 28-APK arm64-v8a bundle with the 480-640dpi (xxhdpi/xxxhdpi) densities and 24 languages; it requires **Android 10+** (minSdk 29) and ships no 32-bit ARM or x86 split. Other variants are rejected.

Main changes include:

- Centres the map and car position for the full-width display.
- Resizes the navigation instruction panel. Adjusts buttons so they are not blocked by BYD top and bottom panels
- Reads the BYD traction-battery SOC directly from the car — no separate link app or OBD adapter required.
- Uses the native BYD/Telenav **Cerence** TTS engine for navigation instructions.
- **ABRP 7.1.12 only:** optional **light standard map** disables decorative 3D buildings in the embedded ABRP day/night styles. Camera perspective, roads, labels, chargers, GPS and battery updates remain intact. Satellite and remote custom Mapbox styles are outside its scope. Off by default; repatch and reinstall to apply. Vehicle performance gains must be measured. See [scope and validation](docs/ABRP_LIGHT_MAP.md). ABRP 8.0.4 no longer embeds those map styles and has its own low-detail map setting, so the option is not offered there.
- **ABRP 7.1.12 and 8.0.4:** two independent, opt-in switches disable Google Play Services integrations (Firebase push, native Google sign-in, Google Play purchases, Google code scanner) and Firebase Analytics. Both default to off. The ordinary ABRP account, navigation and BYD features remain available; Google SDKs remain embedded and this does not block every Google network connection. Repatch and reinstall to change the options. 7.1.7 / 7.1.8 keep their existing behavior and cannot enable these options.
- Choose the **Cerence voice language** in the ABRP patch menu: French (France, default), English (US/UK), German (Germany), Spanish (Spain), Italian (Italy), or Portuguese (Portugal/Brazil). The choice is saved and embedded when patching ABRP; change it by patching and reinstalling ABRP again. The car must contain an installed voice explicitly matching the selected language **and region** (including ISO equivalents and verified Cerence names/codes); missing voices produce an error without switching languages. Availability depends on the car firmware. Set ABRP navigation language to match as well: TTS does not translate guidance text.
- Retains the internal voice ID `en` for compatibility with existing ABRP settings and the fixed-size fresh-install patch; the advertised voice locale and actual synthesis follow the language selected in the patch menu. If the voice is missing or its language metadata is unrecognized, TTS initialization fails and logs the installed voice IDs/languages in its initialization error (`BYD-ABRP-TTS`). Voice availability and audio output must be verified on the target car.
- Cerence uses vendor language names as well as locale tags. The BYD `13.1.33.2602030.1` firmware includes French **Audrey** (`French` / `FRF` / `fr-FR`) in its navigation resources. The patch recognizes these metadata forms; it uses the installed voice data and does not bundle firmware voice files.
- Removes the reliance on Google location services and switches to using native Android location instead. This change resolves the location lag issue that the original application experienced when installed on BYD systems.
- Defaults Appearance to **Automatic (Day/Night)** on a fresh install.
- Keeps live BYD battery data available to ABRP while driving.

![ABRP 1 on BYD](docs/images/abrp-home.png)

![ABRP 2 on BYD](docs/images/abrp-navigation.png)

## Building a signed release

Use JDK 17 and Android SDK platform 35. Configure the SDK with `ANDROID_HOME` or `local.properties`, then run `bash gradlew :app:assembleRelease :app:lintRelease`.

Release signing is enabled when the root `keystore.properties` file contains `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. `storeFile` is resolved from the project root; this local setup uses `signing/byd-multi-patcher-release.jks` and alias `release`. Keep the keystore and properties file private: both are ignored by Git. Without `keystore.properties`, the release remains unsigned.

The signed APK is generated at `app/build/outputs/apk/release/app-release.apk`. Back up the keystore **and** `keystore.properties` securely outside this checkout: future updates must use the same signing key. A release signed with a new key cannot update a previously installed APK signed with another key, including a debug build; removing that installation first also removes its local app data.

## Windows desktop edition

The portable Windows x64 edition patches the original Spotify 9.1/8.9, Waze and ABRP bundles on the PC using the same patch engines as the Android app. Extract the complete `BYD-Multi-Patcher-Windows-x64.zip` and open `BYD Multi Patcher.exe`. Java is included; no Android SDK or .NET installation is required on the user's PC.

Select the original supported APKM from a writable folder, the vehicle's architecture and screen density, and the output folder. ABRP includes the Cerence language selector, with French (France) as the default. The result contains signed APK splits, a `.apks` archive, and installation instructions. All required splits must be installed together; patching does not install anything on the vehicle.

The desktop signing key is created locally under `%LOCALAPPDATA%\BYD Multi Patcher`. Back up `signing.p12` and `signing.properties`; the key is different from the Android app's local key, so it cannot directly update APKs signed by that app.

To build the Windows package, install JDK 17+, Android SDK platform 35/build tools, .NET SDK 8 and Python 3, then run `bash gradlew buildPatcherWindows` with `ANDROID_HOME` configured. On Windows, use `gradlew.bat buildPatcherWindows`. The package is written to `desktop/build/distributions/`. Build tooling downloads the Windows Java runtime from Eclipse Adoptium and verifies its SHA-256 before packaging; no project signing keys or original application APKs are shipped.

## Installation

1. Download the latest **BYD Multi Patcher APK** from the [Releases](../../releases) section and install it on your unlocked BYD infotainment system.

2. Make sure you have a non-stock browser and a file manager installed

   The stock BYD browser will block APK/APKM downloads.

   I recommend **Firefox**
   https://www.apkmirror.com/apk/mozilla/firefox/firefox-fast-private-browser-158-0-release/firefox-fast-private-browser-158-0-3-android-apk-download/
   
   And **Cx File Explorer**
   https://www.apkmirror.com/apk/cx-file-explorer/cx-file-explorer/cx-file-explorer-2-8-1-release/cx-file-explorer-2-8-1-3-android-apk-download/
   
4. Open **BYD Multi Patcher**.

   At the top you will see the available profiles:

   - Spotify 9.1
   - Spotify 8.9
   - Waze
   - ABRP

5. Select the profile you want to patch.

   Each profile has a button linking to APKMirror for the exact supported app version.

   Supported versions:

   - **Spotify 9.1.82.2161**  
     https://www.apkmirror.com/apk/spotify-ab/spotify-music-podcasts/spotify-music-and-podcasts-9-1-82-2161-release/spotify-music-and-podcasts-9-1-82-2161-android-apk-download/

   - **Spotify 8.9.76.538**  
     https://www.apkmirror.com/apk/spotify-ab/spotify-music-podcasts/spotify-music-and-podcasts-8-9-76-538-release/spotify-music-and-podcasts-8-9-76-538-android-apk-download/

   - **Waze 5.25.5.0 / 5.24.0.1**
     https://www.apkmirror.com/apk/waze/waze-gps-maps-traffic-alerts-live-navigation/waze-navigation-live-traffic-5-25-5-0-release/waze-navigation-live-traffic-5-25-5-0-2-android-apk-download/

   - **ABRP 7.1.7 / 7.1.8 / 7.1.12**
     https://www.apkmirror.com/apk/rivian-llc/a-better-routeplanner-abrp/a-better-routeplanner-abrp-7-1-12-release/a-better-routeplanner-abrp-7-1-12-android-apk-download/

   - **ABRP 8.0.4 (6166)** - choose the **arm64-v8a, 480-640dpi, Android 10+** variant
     https://www.apkmirror.com/apk/rivian-llc/a-better-routeplanner-abrp/a-better-routeplanner-abrp-8-0-4-release/a-better-routeplanner-abrp-8-0-4-android-apk-download/

6. Download the required APKM.

   You can either:

   - download it directly on the BYD system using Firefox, or
   - download it on another device or PC, copy it to a USB drive and connect the USB drive to the car.

7. Return to **BYD Multi Patcher** and press **Open APKM**.

   Select the file you downloaded. The patcher will verify that the app and version are supported.

8. Once verification passes, press **Install selected APK**.

   The patcher will first create the patched version of the app.

9. The first time you do this, Android will ask you to allow BYD Multi Patcher to install unknown apps.

   Enable **Allow from this source**, then return to BYD Multi Patcher.

10. Press **Install selected APK** again.

   The app will be patched and the standard Android installation window will appear.

11. Press **Install**.

    BYD may show the usual warning about installing third-party applications. Continue with the installation.

Once installation is complete, the patched Spotify, Waze or ABRP app is ready to use.

> **Important:** Use the exact app versions listed above. The patcher checks the source APK/APKM and will reject unsupported versions.
