# Optional Google integrations: ABRP 7.1.12 / 6050 and 8.0.4 / 6166

The JavaScript overlay is `AbrpGoogleHermesPatch`. It composes **after** the
existing appearance/layout/TTS patch, with two independent options:

- `disableGooglePlayServices`: native Google login availability, Play Billing
  initialization and purchase/restore UI, Firebase Cloud Messaging startup/token
  processing/listeners, and the Play-delivered modern barcode scanner.
- `disableGoogleAnalytics`: ABRP's four central Firebase Analytics forwarding
  functions (events, screens, user properties, runtime collection/user ID).

Both options default to false. No overlay bytes are changed or copied in this
case. Enabled options require the exact supported original **7.1.12 / 6050**
or **8.0.4 / 6166**; each profile has its own pinned edit table (9 Play Services
and 4 Analytics edits). The overlay explicitly rejects 7.1.7 and 7.1.8 instead
of claiming an untested port. Existing options and outputs for those versions remain available.

This is one layer of the feature. Manifest policy is implemented by
`AbrpGooglePolicyUtil`, and native bridge guards by `AbrpGoogleNativePolicy`;
the installation engine composes and verifies all three layers. The existing
Android GPS patch remains independent.

## ABRP 8.0.4 / 6166 table

The 8.0.4 bundle is Hermes v99 (22,846,760 bytes, SHA-256
`4c3b84a018fb7658f437813fb836dd07cc4db551c167001b30f29fa481993e7b`; provenance in
[HERMES804.md](HERMES804.md)). The 7.1.12 tables are unchanged. Equivalent 8.0.4
functions, found by name, callers and body identity rather than by offset:

| Edit | 7.1.12 | 8.0.4 |
| --- | --- | --- |
| Google sign-in availability | #12147 | #13250 `isGoogleSignInAvailable` |
| Play purchase/restore UI gate | #15873 | #25399 (also feeds the new `redeemPromo`, which then uses the `chargebee` provider) |
| FCM background handler | #1116 `+0x51` | #1189 `+0x51` |
| FCM foreground listener / cleanup | #54618 / #62969 | #62647 `t0` `+0x3c` (`Jmp`) / #72119 |
| FCM token effect | #59121 | #67745 `+0x44` (target `+0xfb`) |
| Subscriptions initialization | #58340 | #66495 `+0x26f` (`JmpLong` to `+0x20e`) |
| Scanner capability | #6287 / #38184 | #7112 `+0x224` / #44933 `+0x16` |
| Firebase Analytics | #16345-#16348 | #27097-#27100 |

Hermes v99 renumbers some opcodes compared with v98 (`Jmp` `0xae` → `0xaf`,
`JmpLong` `0xaf` → `0xb0`, `JStrictEqualLong` `0xd4` → `0xd5`; the constant loads
and returns used here are unchanged), so the jump replacement bytes differ even
where the intent is identical. 8.0.4 also adds the
ML Kit document scanner activity; it is deliberately not part of the policy
(only its caller `scanDocumentAsync` reaches it, and no app code calls it). The
new Billing call sites (`startPromoTrial`, `getUnfinishedPurchases`,
`ownsSubscription`) are not patched, as their 7.1.12 equivalents are not. The
light-map option is 7.1.12-only; 8.0.4 has its own low-detail map setting.

## Artifact and evidence

The supplied original `base.apk` has SHA-256
`bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf`.
Its Hermes v98 member is 19,124,588 bytes, SHA-256
`7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8`.
Archive provenance and the legacy edits are documented in [HERMES7112.md](HERMES7112.md).

Existing REA Android evidence informed the integration analysis:

- Package: `ev_dd625192e8d77ad69fd179518489acff0a4e2f78b81afa84dc529dfb1ffd1b39`.
- FCM native `getToken`: `ev_bf75047fb443400aa18fbeba359fec662f6868d55f18f61d85f8480157e5fc32`.
- Native Billing initialization: `ev_e67f0f00ca15506721f52da43bcb5366b7fb8efb6623a5574ec549abdde56851`.
- Native sign-in activity: `ev_c22eb117a7c39ee306f14cc91c5e366e95d2c0c4e8eb47c5be9e1b8d5c0e3c6e`.

The Hermes mapping is complementary static disassembly using the same pinned
`P1sec/hermes-dec` revision as the legacy profile. That tool warns that recent
v98 bytecode is not formally supported. Selected complete bodies and branch
boundaries were checked independently; this is not an observation of execution.
Local analysis files are ignored under `app/build/abrp-no-gms/`.

## Reviewed JavaScript contracts

| Function | Change and preserved contract |
| --- | --- |
| 12147 `isGoogleSignInAvailable`, `0xa25919` | Returns synchronous `false`, as its existing callers expect; never invokes the native login bridge. |
| 15873 no-Play selector combiner, `0xa6942a` | Returns `true` for the existing Premium/AccountScreen no-Play UI. Its only two consumers do not change server entitlements or the global platform. |
| Module 1116, `0x7dd323 + 0x51` | Exits after setting exports/imports, before background FCM registration and `getMessaging`. Its exported headless-token function was already a no-op. |
| 54618 notification effect, `0xebb33b + 0x3e` | Jumps to existing cleanup creation at `+0x8b`; keeps the preceding Expo local-notification handler and response listener. |
| 62969 cleanup, `0xfd1723 + 0x03` | Skips the absent FCM unsubscribe, while keeping the existing Expo subscription's `remove()`. |
| 59121 FCM token generator, `0xf706b1 + 0x44` | Redirects initial state to existing terminal block `+0xf2`, which stores completed state and returns `{value: undefined, done: true}`. Its untouched `spawnAsync` wrapper still resolves a Promise. No token/refresh registration occurs. |
| 58340 subscriptions generator, `0xf4de73 + 0x235` | After the environment and `rejectWithValue` are initialized, jumps to existing rejection completion at `+0x1c4`. Redux receives a rejected thunk; no `initConnection` or `getSubscriptions` is performed. |
| Module 6287 Camera capability, `0x99ce51 + 0x21e` | Static `isModernBarcodeScannerAvailable` is false. |
| 38184 `getSupportedFeatures`, `0xd0baec + 0x16` | Reports the same modern scanner capability false without changing CameraView or its bundled detector. The stock modern launch/dismiss guards remain. |
| 16345–16348, `0xa6f961`, `0xa6f9c2`, `0xa6fa0b`, `0xa6faea` | Return undefined synchronously before forwarding Firebase screen/event/user-property operations or initializing/re-enabling Analytics and setting its user ID. |

All changes preserve original file/function lengths, function metadata and
register frames. Prefix replacements cover complete instructions and use valid
unreachable filler. New and original branch destinations in all touched bodies
remain valid instruction starts. Verification checks the HBC SHA-1 footer,
restores exactly the enabled overlay edits, and invokes the legacy verifier's
complete SHA-256 pin on the normalized result. An unrelated mutation remains
rejected even if its footer is regenerated. Wrong option flags and a repeated
patch are also rejected.

These options do not remove every Google SDK, block all Google domains, alter
ABRP account/server Premium rights, or disable other analytics providers. Camera
and bundled barcode code are retained; the exact ABRP scanning flow still needs
runtime validation. Google web login/external browser links are distinct from
native Google Play Services integrations.

## Native and manifest policy

The no-Play option disables the sixteen declared FCM, Play-backed credentials
and native Google sign-in, Billing UI, GMS barcode scanner, Google API resolution
and Play Core components. It sets both FCM auto-init/delegation metadata false
and empties `com.google.mlkit.vision.DEPENDENCIES=barcode_ui` so the Play-delivered
barcode UI is not requested. It also disables Analytics advertising-ID and
SSAID collection even when the separate Analytics option remains off.

Only the two **FCM-specific** ComponentDiscoveryService registrar metadata
elements are removed. This prevents FCM eager construction even when a previous
installation persisted auto-init=true. The shared Firebase providers, component
discovery service and other registrars remain. In particular,
FirebaseInitProvider, ReactNativeFirebaseAppInitProvider, MlKitInitProvider,
the embedded BarcodeRegistrar, AndroidX startup/WorkManager and Mapbox
initializers are preserved. Local Expo notifications remain available.

Removing the FCM registrar alone would break the React Native bridge:
`ReactNativeFirebaseMessagingModule.getConstants()` performs three
FirebaseMessaging lookups. The native guard instead constructs the same HashMap
with `isAutoInitEnabled`, `isDeliveryMetricsExportToBigQueryEnabled` and
`isNotificationDelegationEnabled` all false, without looking up FCM. Its
constructor only attaches the activity listener and initializes local state.
This was a concrete startup hazard found during independent review, not a
runtime test. REA evidence:

- Constants: `ev_5111cb607721a09fec3b76f6a5785a9bcbd46d5750266a8555be34e8e6fd8bfb`.
- Constructor: `ev_8c650ffdb7b248acc356094e2690726d7233887057fb75ce1a9c4ec2fc0982bf`.

Two other native guards reinforce the JavaScript gates. Billing
`RNIapModule.initConnection(Promise)` takes its **existing unavailable-services
rejection** with `E_NOT_PREPARED`, before querying Google availability or creating
a Billing connection. No successful purchase or entitlement is fabricated.
`HybridSignInTemplate.isGoogleSignInAvailable()` returns false before checking
Google services. REA evidence:

- Billing original method: `ev_5e1c8e0473834b006a48eddc64cce618bc2735e5649c01e158d585900cc28ae6`.
- Billing rejection helper: `ev_adbf0ce4223f3a4e91fd6358572e347dc222722592c103d1cad20d939ef05bfb`.
- Its delegated helper calls `Promise.reject(code, message, null)`:
  `ev_58a3753158c4813fa7098a2a4685b80749464f4c42fa2571d504d6538b74ed24`.
- Native Google availability: `ev_c2388faea16ed5512ea1a312403f2204548ff657bcf34e1378f29f9217e195ae`.

The separate Analytics option sets
`firebase_analytics_collection_deactivated=true`, so persisted or later collection
preferences cannot reactivate it. It sets collection, advertising/SSAID,
automatic-screen and default storage/personalization consent metadata false,
and disables the three AppMeasurement receiver/services. It leaves shared Firebase
initialization and non-Analytics app functions intact.

Manifest edits retain the complete original string pool, resource map and their
indices. Existing boolean attributes are updated; missing `android:enabled`
attributes are inserted in resource-ID order with positional id/class/style
indices adjusted. Namespace/resource identities, node bounds, expected unique
declarations and resulting policy are checked. Unrelated XML nodes are copied
without change.

Native edits are restricted to the original 7.1.12 `classes.dex` and
`classes2.dex` layouts. Method owner/name/prototype, declaring class data,
code offset, complete code-item SHA-256, register frame, zero try-count and
reused HashMap/Boolean/key/rejection references are guarded. No method size,
frame, debug offset, try region or reference index changes; checksums are repaired.
The FCM stub replaces its entire instruction region and fills the remainder with
NOPs, avoiding partial unreachable instructions. Native verification restores
only the enabled edits and compares the complete original code-item hash.

The options do not act as a network firewall. Install Referrer, web/browser
Google links and other SDKs are not claimed to be removed or globally blocked.
Analytics can operate independently of Play Services; selecting no-Play alone
keeps that explicit user choice.

## Real-fixture checks

No proprietary APK or Hermes bundle is committed. With a JDK and local original
fixtures, the standalone test can be compiled without Android/Gradle:

```sh
google_test_classes=$(mktemp -d)
javac --release 17 -d "$google_test_classes" \
  app/src/main/java/com/bydspotifymanager/app/AbrpVersionProfile.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpGoogleHermesPatch.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpPatchUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes718.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes7112.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes804.java \
  app/src/main/java/com/bydspotifymanager/app/BinaryStringPoolUtil.java \
  app/src/main/java/com/bydspotifymanager/app/Spotify89BinaryUtil.java \
  tests/abrp/GoogleHermesTest.java
java -Xmx512m -cp "$google_test_classes" \
  com.bydspotifymanager.app.GoogleHermesTest /path/to/7112/base.apk \
  /path/to/718/base.apk /tmp/google-options-both.bundle \
  /path/to/804/base.apk /tmp/google-options-both-804.bundle
```

Only the first fixture argument is required; `-` skips the 7.1.8 or output
argument, and the optional fourth/fifth arguments add the 8.0.4 original and its
all-options output. Raw extracted bundle paths are also accepted. The test checks
all sixteen appearance/TTS/Google-option combinations (for each of 7.1.12 and, when
supplied, 8.0.4) against independently prepared complete output hashes, input and
edit-bound preservation, side-effect-free availability returns, the FCM/Redux
completion and Expo cleanup contracts, wrong-option/repatch/tamper rejection,
unsupported-version rejection, and optional byte-identical 7.1.8 defaults.

No app, emulator or vehicle was launched for these standalone tests. Cold start,
account login, billing-unavailable presentation, camera flow, navigation, Cerence
audio and BYD telemetry require runtime confirmation on the target system.

The separate real-fixture manifest/native checks are:

```sh
native_policy_classes=$(mktemp -d)
javac --release 17 -d "$native_policy_classes" \
  app/src/main/java/com/bydspotifymanager/app/Spotify89BinaryUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpGooglePolicyUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpGoogleNativePolicy.java \
  tests/abrp/GooglePolicyTest.java
java -cp "$native_policy_classes" com.bydspotifymanager.app.GooglePolicyTest \
  /path/to/7112/base.apk /tmp/abrp-native-policy-fixtures
```

They check all four manifest combinations, independent preservation of shared
providers/embedded barcode and unrelated components, source APK/DEX immutability,
exact off-option identity, edit bounds, checksum verification and rejection of
malformed XML, altered Android resource identity, re-enabled components,
repatching, changed native bodies and unsupported DEX layouts. The supplied
original fixture passes 517 assertions.
