# Waze 5.25.5.0 / 1030738 exact profile

Original supplied APKMirror bundle: Android 10+, arm64-v8a, 480/640 dpi,
28 APKs. Base SHA-256:
`c06f037edcd02dea627270109d1a1bfebc702acb11879afd5cb6deb0a4a77f98`.
The previous stable profile fails the first region without force; the new
profile never permits force to bypass original base or DEX hash checks.

`Waze5255Profile` ports all 20 stable layout changes as 22 instruction-aligned
regions. The original main-map region crossed several method code items;
it is split into the actual copy-default change (`height / 5`) and the
left-margin getter. The Speedometer trace start/end are separate regions,
while the intervening new compiler-generated lambda and dirty-bit tail stay
in place. Compose references and registers are taken from this original,
including the changed side-inset comparison and the pre-drive compass
landscape parameter. The speedometer keeps the stable -12/-24 dp offset.

EV uses two regions rather than the former seven. A new startup prefix
builds `CCS_TYPE2` from nine chars, persists EV enabled and that connector,
then creates the initial selected state and rejoins the unchanged reactive
pipeline. The connector default factory remains stock empty; startup sets
it before constructing state. The string table, diagnostic log literal and
Citroën `CC21` model identifier are preserved. The exact bytecode is
interpreted by `tests/waze/check_ev_5255.py`.

The existing microphone helper finds `SearchFieldIdleAction` in
`com.waze.aa.a.e.aj.H` and redirects only the two voice branches at
`0x1CAAC6` and `0x1CAACA` to the no-action group at `0x1CAAA0`.

## Evidence and checks

REA static original package evidence: `ev_8913d3daaee11a7e1f252d8c564b06272474b9eed82a1151c5ca8d95397b52b3`.
Map copy: `ev_2d076da92941cb5c186dff6e4103012712f51994f6dab0b2eb9dee1b24186204`.
Mid-drive over-map: `ev_1c3ee86f04af66c5fb9ed7cdd2eeb9246c606bcf203061493703e067d10781bf`.
Pre-drive map side: `ev_a872995f05f729d2f46e29275bfcbd0249f6893177ba405891dc0f6d21d8e745`.
Original EV startup: `ev_469c960c70259cb4dc67c1ff089a04cf0299318daf63067829546731936ac236`.
Patched EV startup: `ev_5b57f8770ee6037eb9101b82c3f0ea62276b0c4de4f88f31cc7a978c4fe7eb17`.
Mic: `ev_07f987138de552dc0884868b021359fcbbbe85e602606fe2cfd03b3aed2f43d3`.

Production unsigned patching and desktop signing/export passed all four
EV/mic combinations with force disabled (22/22 or 24/24 recognised regions,
all 28 APK splits signed). Native fixture checks preserve every byte outside
approved regions/DEX checksums, decode changed methods, validate pool
references and move-result adjacency, and check 573–604 branch destinations
per combination. Strict guards reject altered original data even when
force is requested. Seven frozen patch-table fingerprints prove earlier
5.24 stable/beta tables are unchanged; their original bundles were unavailable
for an additional E2E run.

These checks establish the recorded byte edits and DEX structure; they do not
establish ART type validity or successful app startup. No vehicle display,
EV service result or microphone interaction was observed in this port.


## Launch-crash correction

The original 5.25.5.0 profile selected the wrong overload for the 20dp
`VehicleTypePill` padding change at `classes6.dex:0x3b9bd4`. Its invoke at
`0x3b9bda` referenced method `0x036d`,
`PaddingKt.padding(Modifier, PaddingValues)`. Register v1 instead contained
`0x41a00000`, the scalar float value 20dp. A valid method reference and valid
instruction boundaries did not catch this object/primitive argument mismatch.
A whole class can be rejected during ART verification even when that widget
is not yet displayed.

The correction changes only that invoke reference to method `0x036e`,
`PaddingKt.padding-3ABfNKs(Modifier, float)`. It preserves the modifier in v10,
20dp in v1, the returned modifier in v3, every method boundary, and the EV and
microphone options. This unconditional layout defect exists with either
optional feature enabled or disabled.

REA historical bad-method evidence:
`ev_b66de56b0b6db74e19cfdb6cc35dbedcf63ae21e0dad78b6384893866f56ccd6`.
The complete decompiled method contains the erroneous
`PaddingKt.padding(modifier, 1101004800)` call. Resolving the actual DEX method
prototype identifies the mismatch; decompilation alone did not reject it.

`tests/waze/check_5255.py` now resolves this call's complete prototype and
checks the caller's scalar argument/register contract. It also reconstructs
the historical wrong overload by its descriptor and requires rejection. This
regression fails on all four previously emitted fixtures and passes on all
four corrected production fixtures. Structural checks, original identity
checks, prior-table preservation and the EV bytecode interpreter also pass.
The Android 10 arm64 ART verifier reproduced the historical defect on the
full previously released patched base: it reported register v1 as an
imprecise constant where `PaddingValues` was required, at code-unit `0x4d`
in `com.waze.main_screen.ac.a.a.a`, and rejected that class in `classes6.dex`.
The recorded report is
`app/build/waze-crash/runtime/dex2oat-patched3-live.txt`.
This is actual Android bytecode verification, separate from full application
or vehicle startup. Corrected verification results are recorded by the
runtime probe; neither static decompilation nor signing establishes startup.

The corrected EV+microphone-removal base completed that same Android 10
arm64 ART verification with no hard verifier rejection. The previous base
returned compiler exit code zero despite the rejected class, so the probe
also inspects verifier diagnostics and requires a completed run. Logs are
retained under `app/build/waze-crash/art-final/`; the committed reproduction
wrapper is `tests/waze/verify_art.py`. This still does not constitute a full
Waze launch or a vehicle test.
