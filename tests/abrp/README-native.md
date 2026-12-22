# ABRP native DEX version regressions

These checks use the supplied original ABRP 7.1.8, 7.1.12 and 8.0.4 `base.apk` files.
They validate the production `AbrpDexUtil` helpers independently of Android,
Gradle and signing. Pass one or more fixture APKs in any order:

```sh
out=$(mktemp -d)
javac --release 17 -d "$out" \
  app/src/main/java/com/bydspotifymanager/app/DexUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpDexUtil.java \
  tests/abrp/AbrpNativeDexTest.java
java -cp "$out" com.bydspotifymanager.app.AbrpNativeDexTest \
  /path/to/original-8.0.4/base.apk \
  /path/to/original-7.1.12/base.apk \
  /path/to/original-7.1.8/base.apk \
  /path/to/previously-patched-7.1.7/base.apk
```

The 7.1.7 patched APK is optional. No stock 7.1.7 fixture was supplied; its
stock native edits are reconstructed by reversing only the documented
instruction, class flag and TTS descriptor replacements. Reapplying the
production helpers must reproduce that artifact's native DEX files byte for
byte. This does not establish that an original 7.1.7 APKM was tested.

Checks cover the MainApplication subclass flag, every GPS replacement, method
ownership/prototype and code-item anchors, field identities and string indexes,
stock/patched TTS validation, all fifteen TTS method reference signatures,
preservation of DEX lengths and unrelated bytes, SHA-1/Adler32 repair, original
input preservation, rejection of repatching, altered anchors and unknown native
DEX lengths.

## 7.1.12 layout and instruction changes

The supplied 7.1.12 (6050) base APK has SHA-256
`bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf`.
Its R8 build contains only `classes.dex` and `classes2.dex`. MainApplication,
Mapbox/Nitro location and the fifteen stock TextToSpeech method references
share the 9,153,268-byte `classes2.dex` (SHA-256
`4bc06f6c71a6867c4b0dc615757d35bde7c0c99cba8ca092d77511566ed9ab05`).
The engine selects these DEX entries from the validated version profile. It
must apply the selected edits sequentially to the same byte array, then place
its runtime hook in the next contiguous slot, `classes3.dex`.

The fixture test applies all six possible orders of MainApplication, location
and TTS edits, requires byte-identical final DEX files, verifies every feature
on that combined DEX, and separately checks the GPS-only and no-native-TTS
cases. Helpers depend on exact layouts and method/instruction identities;
the source validator additionally requires the exact original base APK hash
before any production patch starts.

| Native target | Instruction offset | Method index | Original code item |
| --- | --- | --- | --- |
| Mapbox `getDeviceLocationProvider(Context, Type, Request, String, Looper)` | `0x2d836c` | `0x4fe9` | 129 words, 10 registers, 6 arguments |
| Nitro `selectAndroidProviderRoute` | `0x335b50` | `0x6caa` | 15 words, 3 registers, 2 arguments |
| Nitro `isGooglePlayServicesAvailable` | `0x345cd0` | `0x7267` | 16 words, 3 registers, 1 argument |
| Background `startNativeLocationUpdates` | `0x352160` | `0x74cc` | 196 words, 6 registers, 1 argument |

Mapbox's incoming type and provider-name registers are now **v6 and v8**.
The old v5/v7 replacement would overwrite the context and location request.
The 7.1.12 prologue explicitly loads ANDROID into v6, `gps` into v8, and false
into v1, preserving the original jump to the provider selector. Nitro returns
PLATFORM and false. Its background selector's `if-ne` at `0x352184` becomes
two NOPs, selecting the existing Android LocationManager path. Native method
ownership, parameter/return descriptors, code-item dimensions, ANDROID/PLATFORM
field identities and the `gps`/`LocationService` string identities are checked
before trusting those offsets. The 7.1.7 and 7.1.8 layouts remain separate.

The TTS replacement still changes only the equal-length descriptor
`Landroid/speech/tts/TextToSpeech;` to
`Landroid/speech/tts/TextToSpeeci;`, preserving all type and method indexes.
The exact fifteen constructor/method signatures match the existing Cerence
facade; the test decodes the actual method and prototype tables before and
after redirection. Selecting French still uses the shared Cerence language
asset and voice selector.

## 8.0.4 layout and instruction changes

The supplied 8.0.4 (6166) base APK has SHA-256
`92df8cf6915b5086bcb97ca4ca8b3b622da67121179ab1a2f575cca2716c0b26`.
It ships three stock DEX files (`classes.dex` 10,020,088 B, `classes2.dex`
8,824,140 B, `classes3.dex` 4,092,628 B). MainApplication (class_def #1016, flags
`0x11` -> `0x01` at `0x126174`), Mapbox/Nitro location and the fifteen stock
TextToSpeech method references are all in `classes2.dex` (SHA-256
`d1759d6a987a1f9f27a7a7d924c829474cc467501c75d390637fb21a8ca5b57a`). The other
two DEX files only carry type ids for these classes. The engine applies the three
edits sequentially to `classes2.dex` and must place its runtime hook in the next
free slot, **`classes4.dex`** (7.1.12 used `classes3.dex`, which is a stock DEX
here and must never be overwritten).

The test applies all six edit orders, requires identical bytes, verifies every
feature, and checks the GPS-only and no-native-TTS cases, repatch, tampered
anchors/patched words, and a resized (unknown-length) DEX, exactly as for 7.1.12.

| Native target | Instruction offset | Method index | Original code item |
| --- | --- | --- | --- |
| Mapbox `getDeviceLocationProvider(Context, Type, Request, String, Looper)` | `0x31bd7c` | `0x357d` | 123 words, 9 registers, 6 arguments |
| Nitro `selectAndroidProviderRoute` | `0x3795f4` | `0x52f1` | 15 words, 3 registers, 2 arguments |
| Nitro `isGooglePlayServicesAvailable` | `0x38bd8c` | `0x59ee` | 16 words, 2 registers, 1 argument |
| Background `startNativeLocationUpdates(Long)` | `0x39af08` (+`0xbc` = `0x39afc4`) | `0x5d1d` | 221 words, 15 registers, 2 arguments |

Differences from the 7.1.12 edits (all per-profile fields of the layout, so the
7.1.x edits stay byte-for-byte unchanged):

- Mapbox registers are `this`=v3 (reused by R8 as the `LocationService` tag,
  first word `0x031a`), type v5, provider name v7, Looper v8, and the Google
  availability flag is **v0**. The prologue becomes
  `const-string v3 "LocationService"; sget-object v5 ANDROID; const-string v7 "gps";
  const/4 v0 #0; nop; goto +9`. The 7.1.x `const/4 v1` would leave v0 unassigned at
  the later `if-eqz v0`.
- Route is identical to 7.1.12 (`sget-object v0 PLATFORM; return-object v0; 12 nop`).
  `isGooglePlayServicesAvailable` has 2 registers (`this`=v1), so the same
  `const/4 v0 #0; return v0; 14 nop` is safe.
- The background selector's `if-ne v0,v3,+0xe` (`0x3033 0x000e`, 188 bytes after the
  code start instead of 36) becomes two NOPs; the method prototype is now
  `(Ljava/lang/Long;)V` with 2 argument registers.
- TTS: string #13115 at `0x659089`, edit byte `0x6590a9` (`h` -> `i`); the sort window
  between `TextToSpeech$OnInitListener;` and `UtteranceProgressListener;` still holds,
  and the same fifteen method references match the facade.

### 8.0.4 native Google guards (`AbrpGoogleNativePolicy`)

Guards are selected by exact DEX entry **and** length, so only the three that match
the given DEX are applied or verified, and an entry that carries guards but has an
unknown length fails closed.

| Guard | DEX | Method index | Code offset | Registers / words | Edit |
| --- | --- | --- | --- | --- | --- |
| Billing `RNIapModule.initConnection` | `classes.dex` | `13166` | `0x58acb0` | 7 / 145 | words 3..10 (iget, iget, invoke, move-result) -> `const/4 v0 #1` + 7 nops (7.1.12: words 5..12) |
| `HybridSignInTemplate.isGoogleSignInAvailable` | `classes2.dex` | `26137` | `0x3b953c` | 4 / 26 | words 0..1 -> `const/4 v0 #0; return v0` |
| `ReactNativeFirebaseMessagingModule.getConstants` | `classes2.dex` | `41487` | `0x4424f8` | 3 / 64 | whole body: HashMap with the three keys, all `Boolean.FALSE` |

The obfuscated rejection helper is `Lr4d;.c(Promise,String,String)V` (7.1.12:
`LNg/p;.l`) and its identity, the `E_NOT_PREPARED` string and every HashMap /
Boolean / key-string index are pinned in the guard. Run the guard test with
`GooglePolicyTest <base.apk> <out-dir> --native-only` when the manifest policy of
that profile is covered elsewhere.

## Not verified for 8.0.4

Static validation only (dexdump and structural/branch checks by the mapping and
verification passes, byte equality of the production output with the verified
patched `classes2.dex`). No ART verifier/dex2oat run and no on-car test of
location or TTS. `nativeBydTts` keeps `targetSdk` 28 for the Cerence facade, which
still needs an on-car install check on this minSdk 29 / targetSdk 36 build.

## Static evidence and remaining runtime checks

REA JADX evidence for the supplied 7.1.12 base APK is retained under
`app/build/abrp7112/` (generated local analysis, not redistributed APK contents):

- Mapbox provider semantics: `rea-mapbox-overload0.json`, evidence
  `ev_15381fec9ee33a6a0f0aeae822717e5a4978e453ca0d1093142e00487fd6dab8`.
- Nitro route: `rea-nitro-route.json`, evidence
  `ev_640d8bf348f2022d8277d8f403ebf27a019ac0743a5693ebd0a7a6f6a7624a27`.
- GMS availability: `rea-nitro-gms.json`, evidence
  `ev_1060a0d90f8333676fca53e812c45134907ca8654bfeed07a8924d9967d81305`.
- Background selector: `rea-background.json`, evidence
  `ev_4cd5ba2c5779d120d1c876765e9626c2df4ce9e4a3bb4d2e3dd12358386b8a6a`.
- MainApplication entry: `rea-oncreate.json`, evidence
  `ev_e940d0a0d83e6af80051b3f2730fa4c0cc36b7c4f85802b395c9af415ecedf53`.
- RN TTS module: `rea-tts-module.json`, evidence
  `ev_3ff83ae3a91c532159ce8a6717481cf775ecf140c747d90eb8b53e917b52e948`.

Raw DEX table inventories and instruction offsets in `native-inventory.json`
are independent binary parsing, rather than REA evidence. Static analysis does
not execute the APK, test Android verification, locate a car or synthesize
audio. Full profile integration additionally requires the original APKM and
all eight telemetry/day-night/TTS option combinations. Vehicle testing is
still needed for live location, telemetry and French audio.
