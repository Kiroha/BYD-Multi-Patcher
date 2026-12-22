# ABRP Hermes profile evidence and regression checks

The supported profiles are exact binary versions (7.1.7, 7.1.8, 7.1.12 and 8.0.4;
the 7.1.12 and 8.0.4 profiles are documented in [HERMES7112.md](HERMES7112.md) and
[HERMES804.md](HERMES804.md)). Hermes dispatch in `AbrpPatchUtil` is by exact
bundle length; the lengths 19,124,588 (7.1.12), 21,850,384 (7.1.7/7.1.8) and
22,846,760 (8.0.4) are distinct. A future ABRP release must be
analysed separately; finding the same integers or strings does not establish that
the surrounding function still performs the same operation.

## Original 7.1.8 / 6013 supplied for this port

- Original `base.apk` SHA-256:
  `5e030c0a8d5fd4633a68b20ef28c02715a93edbdaea23829d6e2c1ffb670de69`.
- Embedded `assets/index.android.bundle`: 19,064,304 bytes, Hermes version 98,
  SHA-256 `1d3a0067b6afe50d2c46d99d272559f62f95922becb945ad33c29511127b67a9`.
- Original HBC SHA-1 footer: `1112cebf644ea43cfdc07af9d08a9adf42f839be`;
  it matches SHA-1 of the file excluding its final 20 bytes.
- REA archive extraction evidence:
  `ev_28bc9278d3ad908507f56970bb39efd634a01aaebe98630c5370d56fea843737`.
  Complete root-session evidence is retained locally in
  `app/build/abrp718/rea-root-bundle.json`. REA package declarations, including
  target SDK 36, are recorded in `app/build/abrp718/rea-package.json`.

REA's Android code analysis does not decode the embedded Hermes bytecode. The
complementary static disassembly used
[P1sec/hermes-dec](https://github.com/P1sec/hermes-dec) at commit
`2e796663e1fedb93dca51060797ebf3327b3fedb`, acquired under ignored build output.
Its decoder warns that v98 is a development/recent version and is not formally
supported. Every selected function was nevertheless decoded to its exact byte
boundary; original branch targets were checked against the patched instruction
boundaries. These are static observations, not an observation of ABRP running.

The complete original disassembly, selected original/patched functions, independent
patch specification and audit are local ignored analysis outputs under
`app/build/abrp718/` (`index.android.hasm`, `new-*.hasm`,
`patched-selected.hasm`, `patchspec.json`, `hermes-audit.json`). Proprietary
bytecode and APKs are not added as test fixtures to the repository.

## Control-flow mapping for 7.1.8

| Function / data | Identity | Result |
| --- | --- | --- |
| Bottom sheet constants | Function 4508, `0x8fe4f5`, 491 bytes | Maximum large-screen width 460 → 360 dp. |
| `SettingsNavigationView` | Function 36626, `0xcb4d7c`, 1,877 bytes | Runtime panel width 460 → 360 dp. |
| Settings style initializer | Function 5880, shape 3191, value-buffer index 8223 | `largeScreenPanel` width 460 → 360 dp. |
| Map padding callback | Function 54539, `0xeab027`, 688 bytes | Width fallback 360 dp; left/right overlay padding sources become existing zero registers r16/r14. |
| `buildSetCameraOptions` | Function 21364, `0xac9db8`, 316 bytes | Rotating camera bias 0.8 → 0.6; other framing unchanged. |
| `useCustomSafeAreaInsets` | Function 26828, `0xb2900f`, 700 bytes | Both Android bottom minimum branches become 76 dp; Automotive zero-inset fallback becomes 76 dp. |
| `MapOverlays` | Function 38792, `0xd16723`, 3,639 bytes | New stock logic uses the custom hook's bottom inset for button stacks. The separate landscape speed style still needs a 76 dp base at `+0x563`, shared by its left/right placement branches. |
| Driving content style initializer | Function 4620, `0x909f06`, 1,656 bytes | Replace shape 2304 `{flex, paddingTop}` with existing shape 3190 `{flex, paddingBottom}` and set the padding to 76 dp. |
| Collapsed driving sheet | Function 51224 `t2`, `0xe68857`, 132 bytes | Subtract 16 dp from only the first snap height; preserve other snap calculations. |
| Device-settings initializer | Shape 1271, 69 fields, value-buffer index 192129 | Optional fresh defaults only: system 37672 → automatic 612; null engine/voice → native 37769 / en 36919. |

The map-padding zero-register definitions dominate their edited `Mov`
instructions. The filler registers r26 (safe-area function, frame 27), r42
(map overlays, frame 43), r21
(content initializer, frame 22), and r19 (snap callback, frame 20) have no
explicit references in the corresponding original function bodies. All edits
preserve their byte footprints, function frame sizes, and function offsets.
Across all four variants, all 304 original branch targets in the eight modified
functions remain valid instruction starts after disassembly.

The 7.1.8 native-TTS literal tail is 22 bytes, unlike the 24-byte 7.1.7 tail.
An extended two-byte Null run and a null `releaseNotesVersion` preserve its size
while adding two short-string voice aliases. The independently decoded settings
test checks all 69 fields, including the unmodified final
`autoPlayDrivingOrientation` field and the exact end of the literal buffer.
`en` is an existing compatibility identifier; the injected facade advertises and
uses the Cerence locale selected by the user, such as `fr-FR`.

`AbrpHermes718` pins the authentic complete input and all four complete output
SHA-256 values, checks the full edited instructions/literal runs, validates the
HBC header and regenerates/verifies the footer. Unknown, already patched, or
modified bundles are rejected, including modifications with a repaired footer.

## Running the real-fixture tests

Use a JDK and an original 7.1.8 `base.apk` extracted from the supplied APKM:

```sh
out=$(mktemp -d)
javac -d "$out" \
  app/src/main/java/com/bydspotifymanager/app/AbrpPatchUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes718.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes7112.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes804.java \
  app/src/main/java/com/bydspotifymanager/app/BinaryStringPoolUtil.java \
  app/src/main/java/com/bydspotifymanager/app/Spotify89BinaryUtil.java \
  tests/abrp/HermesProfileTest.java
java -cp "$out" com.bydspotifymanager.app.HermesProfileTest /path/to/718/base.apk
```

The tests run all four appearance/TTS combinations, check both landscape speed
placement calculations with and without extra button clearance, independently parse the
device-settings literals, check exact approved edit bounds, preserve the input,
verify output hashes and footers, reject wrong options/repatching/corruption and
run all four manifest telemetry/TTS combinations. The four HBC variants change
67, 79, 69 and 81 bytes respectively, including their footer, ordered by
`(automatic ? 2 : 0) | (nativeTts ? 1 : 0)`.

Two optional arguments exercise the older regression fixture: the known supplied
patched 7.1.7 `base.apk`, followed by a directory containing the pre-change
compiled patcher classes. The test reverses only the documented prior edits,
checks that reapplying them exactly reproduces the supplied patched bundle, and
compares all four options byte for byte against the preserved pre-change code.
This reconstruction is **not** independently obtained stock 7.1.7 input and does
**not** establish a stock 7.1.7 APKM end-to-end test. The original 7.1.7 production
patch path and offsets are retained.

Device audio, rendering, permissions, and direct vehicle telemetry still require
validation in the car; disassembly and build tests cannot establish those runtime
behaviours.
