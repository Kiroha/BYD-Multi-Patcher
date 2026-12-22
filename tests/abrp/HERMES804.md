# ABRP 8.0.4 / 6166 Hermes profile

This profile accepts the exact supplied original bytecode, separately from the
retained 7.1.7, 7.1.8 and 7.1.12 implementations (their edits, pins and outputs
are untouched). Unknown, altered, and already patched bundles are rejected,
including alterations with a correctly regenerated footer. Dispatch is by exact
bundle length (22,846,760), which differs from 7.1.12 (19,124,588) and
7.1.7/7.1.8 (21,850,384).

## Artifact and analysis provenance

- Original `base.apk` SHA-256:
  `92df8cf6915b5086bcb97ca4ca8b3b622da67121179ab1a2f575cca2716c0b26`
  (versionCode 6166, minSdk 29, targetSdk 36).
- `assets/index.android.bundle`: 22,846,760 bytes, Hermes v99 (header length field
  at offset 32 equals the file length), SHA-256
  `4c3b84a018fb7658f437813fb836dd07cc4db551c167001b30f29fa481993e7b`.
- Static disassembly: `P1sec/hermes-dec` (supports v99). Every edit is mapped by
  function identity, callers, shapes and literal buffers, then re-disassembled
  after patching: same instruction starts, only the intended operands differ, every
  branch target still lands on an instruction start, filler registers are unused
  in the original function and below its frame size.
- Mapping specs (offsets, before/after bytes, rationale, checker output and an
  independent second derivation per area) were produced as ignored local analysis
  files, one folder per area: `hermes-layout-width`, `hermes-layout-insets`,
  `hermes-settings`, `hermes-optional`. Proprietary APKs and bytecode are not
  repository fixtures. These are static observations; none was executed in a car.

## Function and literal mapping (8.0.4 versus 7.1.12)

| Purpose | 7.1.12 | 8.0.4 | Change |
| --- | --- | --- | --- |
| Exported `BOTTOM_SHEET_MAX_WIDTH` | #4518 `+0x168` | #2721 `+0x20f` (`0xa8ef43`), getter #27040, env slot 2 | 460 → 360 dp |
| Settings panel width | #36667 `+0x19b`, inline literal | Module #6392 `+0x284` (`0xba4551`), env slot 28, read only by `SettingsNavigationView` #41983 `+0x1ea` | 460 → 360 dp (module constant, not a use site) |
| Map-padding width fallback | #54573 `+0xe4` | `t16` #62608 `+0x133` (`0x11f02f4`) | 460 → 360 dp |
| Second fallback | none | `t16` `+0x37a` (`0x11f053b`), same `panelWidth ?? 460` value | 460 → 360 dp (8.0.4 only; kept for consistency) |
| Left/right camera padding | #54573 `+0x14e/+0x194` | `t16` `+0x19d/+0x1e3`, `Mov r13,r25` → `Mov r13,r19` (dominating `LoadConstZero`) | zero padding |
| Rotating camera bias | #22957 `+0x2b` | `DEFAULT_FOLLOW_PADDING_RATIO` env slot 40, set at #2619 `+0x120e` (`0xa8266f`), default of `buildSetCameraOptions` #25809 | 0.8 → 0.6 |
| `useCustomSafeAreaInsets` | #26836, three edits | #30327 `+0x137/+0x13e/+0x21a` | both Android minimums 76 dp; Automotive zero inset 76 dp |
| Landscape speed base | #38834 `+0x563` | `MapOverlays` #45466 `+0xb40` | `theme.lg` → 76 dp (both Add arms) |
| Landscape pills row bottom | none | `MapOverlays` `+0x9f4` (`drivingLandscapeBottom`, `r44 = Automotive ? hook.bottom : theme.lg`) | → 76 dp (8.0.4 only) |
| Driving content stylesheet | #4630 `+0x561/+0x570` | stylesheet module 5130 factory #5137 `+0x38f/+0x39e` (`CompanionLandscapeSheet` container) | shape 2181 `{flex,paddingTop}` → 2858 `{flex,paddingBottom}`; padding 76 dp |
| Fresh settings | shape 1329, 67 fields, literal 453683 | shape 991, 75 fields, literal 413030 (`0x83aa06..0x83aa5b`), initializer #2686 | see below |

All edits preserve byte lengths and function boundaries. Layout edits are
always applied (14 edits); appearance and TTS are optional and independent.

## Non-parity with 7.1.12 (deliberate or unavoidable)

- **Collapsed-snap edits (3) are gone.** The 8.0.4 string table has no
  `setHeights`, `getDrivingInitialSnapVisualExtra`, `getDrivingSectionOffset` or
  `companionContainer`, and nothing reads `rowGap`. `DrivingContentBody` uses
  `peek`/`auto` detents. Its peek-height bottom clearance (native inset, not the
  custom hook) is an unported, device-unverified gap.
- **Large-screen style width is gone.** `settingsLargeScreen` is
  `{position, zIndex}`; the width is the inline style value `panelWidth`, covered
  by the module constant above.
- **Portrait driving ratio stays 0.7.** `getFrame` #62759 supplies
  `DRIVING_FOLLOW_PADDING_RATIO` (0.7) only when driving, not large-screen and not
  landscape. A head unit (landscape/large) uses the patched 0.6 default; portrait
  phones keep 0.7.
- **Light map stays 7.1.12-only.** The bundle no longer embeds the ABRP map styles
  (`building-3d`, `abrp_day_v9`, ... are absent from the bundle and all splits);
  ABRP 8.0.4 has its own `lowDetailDayMap`/`lowDetailNightMap` setting.
  `AbrpPerformanceHermesPatch` rejects `lightMap=true` for 8.0.4 with a clear message.
- **Automotive inset formula.** 8.0.4 computes `bottom > 0 ? bottom + lg : lg`
  (7.1.12: `bottom || lg`). Only the zero arm becomes 76; a nonzero native inset
  keeps the upstream `bottom + lg`.
- `StoryPlayer` (module #7306, new in 8.0.4) keeps its own 460 width; #28264 and
  the `{default:460, large:300}` literal stay unpatched, as their counterparts do in 7.1.12.

## Device-settings literal

Shape 991 (`initialState`, `NewObjectWithBufferLong` in #2686 `+0x10e`) has 75
fields. Appearance is field 12 `displayMode`: stock `system` (33913) → `automatic`
(5966) at `0x83aa18`. The TTS rewrite replaces 18 bytes at `0x83aa36` (fields
37..53): field 37 `releaseNotesVersion` becomes null (freeing four bytes),
fields 38..51 are re-encoded unchanged, fields 52/53 `voiceEngine`/`voiceId`
become `native` (32981) / `en` (32729). Persisted settings still win.

Hermes deduplicates literal-buffer suffixes: the null-run header at `0x83aa47` is
also the first byte of #51734's 6-value literal (index 413095, shape 5395). That
consumer's operand at `0x10d6fde` is therefore repointed to index 232306 (the
only other identical decode, `null,null,false,false,false,null`); this edit is
applied exactly when native TTS is. The test decodes both consumers before and
after. Nothing else reads the changed bytes; the 7.1.12 `TileBucket` collateral
change has no 8.0.4 equivalent.

## Pins

The authentic input and all four complete output SHA-256 values are pinned in
`AbrpHermes804`, ordered by `(automatic ? 2 : 0) | (nativeTts ? 1 : 0)`. The pins
were also computed independently by applying the area spec JSON edits to the
original bundle in Python and recomputing the footer SHA-1; they agree with the
Java output. The variants change 59, 80, 61 and 82 bytes including the footer.
The Google overlay variants (16 total) are pinned in `GoogleHermesTest`.

## Running the real-fixture checks

```sh
out=$(mktemp -d)
javac --release 17 -d "$out" \
  app/src/main/java/com/bydspotifymanager/app/AbrpVersionProfile.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpGoogleHermesPatch.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpPerformanceHermesPatch.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpPatchUtil.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes718.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes7112.java \
  app/src/main/java/com/bydspotifymanager/app/AbrpHermes804.java \
  app/src/main/java/com/bydspotifymanager/app/BinaryStringPoolUtil.java \
  app/src/main/java/com/bydspotifymanager/app/Spotify89BinaryUtil.java \
  tests/abrp/Hermes804Test.java tests/abrp/GoogleHermesTest.java
java -cp "$out" com.bydspotifymanager.app.Hermes804Test /path/to/804/base.apk
java -Xmx512m -cp "$out" com.bydspotifymanager.app.GoogleHermesTest \
  /path/to/7112/base.apk /path/to/718/base.apk - /path/to/804/base.apk
```

`Hermes804Test` accepts the 8.0.4 `base.apk` or the raw bundle. It checks all four
appearance/TTS options, independent output hashes, input preservation, exact edit
bounds, footer integrity, all 75 settings fields, the shared literal consumer,
layout semantics (360 dp constants, 0.6 bias, r19 zero padding, 76 dp insets, shape
2858), light-map rejection, and tamper/repatch/wrong-version/unknown rejection.
`GoogleHermesTest` covers all 16 Play/Analytics combinations on every base variant
for both 7.1.12 and 8.0.4 (see [GOOGLE-OPTIONS.md](GOOGLE-OPTIONS.md)).

Audio, rendering, permissions, direct vehicle telemetry, the head-unit layouts
(especially which landscape speed row is live), the unported sheet peek clearance
and the `nativeBydTts` behaviour at targetSdk 28 (needs an on-car install check)
require validation in the car.
