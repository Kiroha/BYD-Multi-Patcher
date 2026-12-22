# ABRP 7.1.12 / 6050 Hermes profile

This profile accepts the exact supplied original bytecode, separately from the
retained 7.1.7 and 7.1.8 implementations. Unknown, altered, and already patched
bundles are rejected, including alterations with a correctly regenerated footer.

## Artifact and analysis provenance

- Supplied original `base.apk` SHA-256:
  `bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf`.
- REA archive extraction evidence:
  `ev_4c6c3d86a0c06d5d7f144fb6e360d53b1154842d8e4e807eece571678623af98`.
- `assets/index.android.bundle`: 19,124,588 bytes, Hermes v98, SHA-256
  `7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8`.
- Its original SHA-1 footer is
  `c05cb2271a23c19bf7e76334c9acbe54c68da10f`, matching the entire file except
  the final 20 bytes.

REA supplies the archive provenance; its Android code tools do not decode
embedded Hermes bytecode. The complementary static disassembly uses
[P1sec/hermes-dec](https://github.com/P1sec/hermes-dec) commit
`2e796663e1fedb93dca51060797ebf3327b3fedb`. That tool warns that development/recent
v98 bytecode is not formally supported. The selected functions nevertheless
consume their complete declared byte boundaries, and all original branch targets
remain valid instruction starts in every patched variant.

Ignored local analysis files are under `app/build/abrp7112/`:
`index.android.hasm`, selected `*.hasm` functions, `literal-metadata.json`,
`patchspec.json`, `make_patchspec.py`, `audit_hermes.py`, `hermes-audit.json`, and
four independently prepared `expected-*-*.bundle` outputs. Proprietary APKs and
bytecode are not repository test fixtures. Those files establish static
observations and reconstruction checks; they do not establish execution in a car.

## Function and literal mapping

| Function/data | Original identity | Change |
| --- | --- | --- |
| Bottom sheet constants | Function 4518, `0x9038e1`, 491 bytes, `+0x168` | Exported maximum width 460 → 360 dp. |
| `SettingsNavigationView` | Function 36667, `0xcc2284`, 1,897 bytes, `+0x19b` | Runtime panel width 460 → 360 dp. |
| Settings stylesheet | Function 5890, `0x972846`, shape 3194, literal index 694710 | `{position, width, zIndex}` width 460 → 360 dp. |
| Map padding callback | Function 54573, `0xeba2cf`, 688 bytes | Width fallback 360 dp; camera overlay padding sources use dominating zero registers r16/r14. |
| `buildSetCameraOptions` | Function 22957, `0xaf156c`, 316 bytes, `+0x2b` | Rotating camera bias 0.8 → 0.6. |
| `useCustomSafeAreaInsets` | Function 26836, `0xb3371a`, 700 bytes | Both Android minimum branches 76 dp; Automotive zero-inset fallback 76 dp, preserving nonzero native insets. |
| `MapOverlays` | Function 38834, `0xd24390`, 3,647 bytes | Button stacks inherit the custom bottom inset; the separate landscape speed base at `+0x563` becomes 76 dp for both placement branches. |
| Driving content stylesheet | Function 4630, `0x90f935`, 1,740 bytes | At `+0x561`, shape 2308 `{flex,paddingTop}` → existing shape 3193 `{flex,paddingBottom}`; padding at `+0x570` becomes 76 dp. |
| Collapsed driving sheet | Function 51256 `t2`, `0xe7730f`, 132 bytes, called from `Driving` 34566 | Only first snap height loses the original 16 dp row gap. Higher heights retain their existing additions. |
| Fresh device settings | Shape 1329, 67 fields, literal index 453683 at `0x69180b` | Optional appearance and native voice defaults, with every other field preserved apart from the equivalent first-run `releaseNotesVersion=null`. |

Unlike a mechanical offset translation, this mapping follows the new functions
and their data. Several functions and literal references changed size. The
settings shape dropped `loadedPlanId` and `useV1Plan`; blindly retaining the
7.1.8 field positions would change unrelated settings.

The safe-area, overlay, content, and snap filler registers r26/r42/r21/r19 have
no explicit references in their original function bodies and remain within their
original frame sizes. All edits preserve byte lengths and function boundaries.
Across the eight modified functions, all 304 original branch targets remain
valid instruction starts in all four variants.

## Bottom inset and speed placement

The `MapOverlays` initializer is module 6452 (factory 6459). Dependency index 10
is module 3378 (factory 3385), which exports `useCustomSafeAreaInsets` 26836.
Its imported value is stored in environment slot 9 at initializer
`+0x1ba..+0x1e2`; `MapOverlays` calls it at `+0x12b..+0x134`.

At `+0x13d`, the hook's `bottom` enters r12. When positive, `+0x15d` copies it to
r29. Both button-stack sides and their alternative placements write that r29
into the `bottom` slot (`+0x235`, `+0x286`, `+0x2ce`, `+0x361`). They therefore
receive the patched 76 dp minimum without the obsolete 7.1.7 direct stack edits.

Speed placement has a separate path. The replacement load at `+0x563` supplies
r27 = 76, and the actual `Add` instructions at `+0x58d` and `+0x5e5` both combine
that base with r12's extra button clearance. The Java regression test exercises
both encoded paths with zero and 56 dp extra clearance. It also checks the
stack dataflow, both Android minimum branches, Automotive inset preservation,
content shape/value slots, and the lowered first snap expression.

## Device-settings preservation

The settings literal ends at its original `0x691855` boundary. Field 11 changes
from stock string `system` (37618) to `automatic` (605) only when that option is
selected. These are fresh-state defaults; ordinary persisted settings still win.

The TTS rewrite covers only fields 35..65, exactly 22 bytes at `0x69183c`.
An extended two-byte null run represents fields 35/36. Field 36
`releaseNotesVersion` becomes null, and fields 48/49 `voiceEngine`/`voiceId`
become existing short strings `native` (37716) / `en` (36895). All other values,
including final field 66 `autoPlayDrivingOrientation='left'`, remain unchanged.
The independently decoded Java and Hermes-parser tests compare every one of
these 67 fields. The `en` identifier remains an existing compatibility alias;
the injected facade speaks and advertises the selected Cerence locale,
including `fr-FR`.

The authentic input and four complete output SHA-256 values are pinned in the
production helper and the independent fixture checks. Output order is
`(automatic ? 2 : 0) | (nativeTts ? 1 : 0)`. The four variants change 67, 79, 69,
and 81 bytes including the regenerated SHA-1 footer.

## Running real-fixture checks

Use a JDK, the original 7.1.12 `base.apk` extracted from the supplied APKM, and
optionally the original 7.1.8 / known patched 7.1.7 fixtures:

```sh
out=$(mktemp -d)
javac -d "$out" \
  app/src/main/java/com/bydspotifymanager/app/AbrpPatchUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes718.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes7112.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes804.java \
  app/src/main/java/com/bydspotifymanager/app/BinaryStringPoolUtil.java \
  app/src/main/java/com/bydspotifymanager/app/Spotify89BinaryUtil.java \
  tests/abrp/HermesProfileTest.java \
  tests/abrp/Hermes7112Test.java
java -cp "$out" com.bydspotifymanager.app.Hermes7112Test /path/to/7112/base.apk
```

The test verifies all four appearance/TTS options, independent output hashes,
input preservation, exact edit bounds, footer integrity, all settings fields,
layout semantics, tamper/repatch/unknown rejection, and four production manifest
telemetry/TTS options. Optional arguments are original 7.1.8 `base.apk`, known
patched 7.1.7 `base.apk`, and a directory of patcher classes preserved before the
7.1.12 change. With all three supplied, the four real 7.1.8 outputs and four
reconstructed 7.1.7 outputs are compared byte for byte with that baseline.

The 7.1.7 input is reconstructed by reversing only the documented existing
edits; it exactly reproduces the supplied known patched bundle on reapplication.
It is not an independently obtained stock 7.1.7 APKM end-to-end fixture.
Audio, rendering, permissions, and direct vehicle telemetry require subsequent
validation in the car.
