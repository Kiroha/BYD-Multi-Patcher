# ABRP Cerence language regressions

Run from the repository root with a JDK:

```sh
out=$(mktemp -d)
javac -d "$out" app/abrpsharedsrc/com/bydmultipatcher/abrp/CerenceLanguageConfig.java app/abrpdirecthooksrc/com/iternio/abrpapp/aivi/CerenceVoiceSelector.java tests/abrp/CerenceVoiceSelectorTest.java tests/abrp/CerenceLanguageConfigTest.java
java -cp "$out" com.iternio.abrpapp.aivi.CerenceVoiceSelectorTest
java -cp "$out" com.bydmultipatcher.abrp.CerenceLanguageConfigTest
```

These run the production selector and shared configuration contract: all offered locales, ISO language/country equivalents, strict region matching, missing/invalid metadata or IDs, diagnostics, config validation and ZIP asset round trips. They also exercise the production native voice activation adapter, including a rejected `setTtsVoiceId` result. They do not run the Android patch installer or verify a car's installed voices/audio. The installer additionally verifies the selected asset value in the generated base APK, and requires the asset to be absent when native TTS is off.

The OEM cases come from the supplied firmware's `UpdateFull.zip/update.zip/navisub.zip`, under `navi/ota_common_res/tts/TelenavTTS/prompter/vocalizer/languages/*/speech/ve/*.hdr`. These headers explicitly pair `language`, `langcode` and `langietf`: French/FRF/fr-FR, American English/ENU/en-US, German/GED/de-DE, Spanish/SPE/es-ES, Italian/ITI/it-IT, Portuguese/PTP/pt-PT. The French fixture uses the actual `frf_audrey-ml_embedded-pro_2-0-0_female` voice configuration name and its `frf` language value. This regression fails against the previous production selector because it only recognized regional ISO tags. A name such as `French` identifies France here through that vendor header; generic ISO `fr`, Canadian French and other regions remain rejected. No British English or Brazilian Portuguese header was found in that firmware; their menu options retain ISO metadata support without invented OEM names.

On the car, enable native Cerence TTS, choose a language/region, patch and reinstall ABRP, set ABRP navigation language to match, and preview a guidance instruction. Repeat with another installed region/language and confirm that the choice survives reopening the patcher and rotation. Confirm the selector is disabled when native TTS is off or patching is busy. If the requested voice is absent or native voice activation fails, initialization fails explicitly under `BYD-ABRP-TTS`; missing voice errors include the requested tag and installed voice inventory. No voice is advertised before successful initialization, and there is no cross-region/language fallback. Routine tracing is disabled in production, so audio must be verified by listening. Existing `native`/`en` IDs remain compatibility identifiers and always use the configured synthesis locale, including when RN-TTS sends legacy language calls. Old patched APKs without a config asset keep the French (France) default; malformed explicit configs fail initialization. Firmware archive contents establish that the French pack is provided by the OTA, not that it is already installed and readable on a particular car.


## Supported original ABRP variants

The source validator automatically selects the exact 7.1.7 (5980) / 7.1.8 (6013) universal APKMirror profiles (36 APKs), or the 7.1.12 (6050) ARM profile (34 APKs). The complete architecture/density/language split set is checked for each profile. Bundle metadata, original base APK SHA-256 and manifest version must agree; changing an APKM filename or metadata cannot enable an unsupported release. Native and Hermes edits retain their own exact input assertions.

The opt-in `com.bydspotifymanager.app.AbrpOriginalIntegrationTest` desktop test accepts the local original APKM and an output directory, optionally followed by `all` (default) or a single option mask `0..63`, then `--keep` to retain successful outputs. Bits 1/2/4 select direct battery, automatic day/night and native TTS; bits 8/16 disable Google Play integrations and Firebase Analytics independently, and bit 32 selects the light map without 3D buildings in the embedded ABRP standard day/night styles (7.1.12 only for bits 8/16/32). Run it with the desktop test runtime classpath after `:desktop:testClasses`. It patches all 64 combinations on 7.1.12, or the eight legacy combinations on older supported profiles, validates each production output, verifies all selected APK signatures through the desktop service, checks preserved manifest version and French locale assets, and rejects mixed, unknown and fake pinned metadata. It creates a new isolated test directory and signing key below the supplied output directory. By default, verified results are deleted after each option combination to bound disk usage; a compact per-version report is retained. Failed outputs are retained for diagnosis. Cleanup only removes paths created under the isolated test directory; existing user files are untouched. No original bundle is committed, and listening on the vehicle remains necessary.

## 7.1.12 telemetry runtime ABI

The pinned 7.1.12 base APK merges app code into two DEX files and obfuscates/inlines the OkHttp/Okio API used by the telemetry hook. Its separate `app/abrpdirecthook7112src` variant retains the existing SSE writer, battery reader and URL filtering, while using the shipped network ABI directly. Older releases retain the original hook. Compile-only declarations live in `app/abrpdirecthook7112stubs`; they must never be included in the injected DEX.

After `:app:dexAbrpDirectHook7112`, validate the actual compiled hook against the original shipped APK:

```sh
python3 tests/abrp/check_hook_7112_abi.py \
  /path/to/original-7.1.12/base.apk \
  app/build/generated/abrpDirectHook7112Assets/abrp_direct_hook_7112/classes.dex
```

This independent standard-library DEX reader checks the exact original fixture SHA-256, resolves all compiled network class/method/field references against stock definitions, checks public access and static/instance kinds, checks interface/concrete kinds and the sole stock chain implementation, and rejects leaked compile-only classes. The original 7.1.7/7.1.8 hook fails this check against 7.1.12, confirming that an unmapped hook is rejected. The real-original integration harness also compares injected hook bytes with the selected profile's packaged asset and checks that the output DEX set has no missing or unexpected slots. These are static and packaging checks; live SSE traffic, battery readings and audio still require the vehicle.

## 8.0.4 telemetry runtime ABI

8.0.4 (6166) again renames the R8 network classes (now top-level, unnamed-package) and keeps the hook in `classes4.dex`. `app/abrpdirecthook804src` / `app/abrpdirecthook804stubs` hold its source and compile-only stubs (never injected). Validate the compiled hook after `:app:dexAbrpDirectHook804`:

```sh
python3 tests/abrp/check_hook_804_abi.py \
  /path/to/original-8.0.4/base.apk \
  app/build/generated/abrpDirectHook804Assets/abrp_direct_hook_804/classes.dex
```

Same static checks as the 7.1.12 checker (exact fixture SHA-256, every referenced member resolves to a public stock member, sole chain implementation, no leaked stubs). The OkHttp factory is installed through reflection/Proxy, so this is static only: live SSE on 8.0.4 still needs an on-car/emulator smoke test, and R8 must stay off the hook DEX.
