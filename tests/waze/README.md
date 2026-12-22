# Waze production patch regression

Build `:desktop:installDist` first, then run `validate.ps1 -Apkm <original APKM> -JavaHome <JDK 17+ directory>`.
The script compiles its harness against the installed production Desktop jars and calls `patchBaseApk` with
force fallback **disabled**, using the exact profile selected from the source.
It checks all eight EV + CCS2 / microphone-removal / Google-compatibility combinations. Results are
unsigned test APKs (`base.patched.0.apk` through `base.patched.7.apk`), with the
untouched original (`base.stock.apk`); they are not installation artifacts.
Mask bit 0 enables EV + CCS2; bit 1 removes the microphone; bit 2 enables the optional exact-profile Google Play Services compatibility policy.

For the supplied **5.25.5.0 / 1030738** APKM, expect **22/22** layout regions
without EV and **24/24** with EV. The microphone helper must redirect the two
voice enum branches to the existing no-action path. The profile checks the
complete original base and each of its three DEX hashes before editing;
force mode cannot override these checks. `WazeProfileGuardTest` rejects
modified base/DEX fixtures and checks that all seven previous stable/beta
patch tables remain byte-for-byte identical.

For the stable **5.24.0.1** profile, the run must also locate the `ReportsMenuLayout.kt:447`
action lambda in `classes7.dex` and raise its trailing submenu spacer from 8dp to 64dp
(`assertReportBottomClearance`).

With Python 3, check all emitted APK/DEX headers, exact changed bytes, real
method boundaries, references, move-result adjacency and branch targets.
The checker also resolves the VehicleTypePill 20dp padding overload by its
full DEX prototype and requires the historical object/scalar mismatch to fail:

```sh
python3 tests/waze/check_5255.py <results>/base.stock.apk <results>
python3 tests/waze/check_ev_5255.py <results>/base.stock.apk <results>/base.patched.3.apk
python3 tests/waze/google_policy_check.py <results>
```

The second check interprets the actual EV prefix instructions to verify the
runtime `CCS_TYPE2` string, persisted enabled flag/connector, and initial
state, while preserving the original string table, Citroën CC21 literal and
reactive tail. `5255-patchmap.json` records the frozen original/new bytes and
method ownership independently of the production Java tables.

The earlier exact **5.24.0.1** profile retains its **20/20** layout and **27/27**
EV regions. Its original APKM was unavailable for this port, so only table
preservation was checked here; this is not an additional old-version E2E test.
Final geometry, voice controls and EV behaviour still require a vehicle test.


The launch-crash fix selects `padding-3ABfNKs(Modifier,float)` for that 20dp
constant. The previous `padding(Modifier,PaddingValues)` method-id existed
and decoded correctly but was incompatible with the argument type. APK/DEX
checksums, valid branch targets and successful signing do not prove Android
verification or application startup. See the version port notes for the
recorded diagnosis and the separate ART checks.

For an independent Android ART check, supply an already accessible Android
runtime with `dex2oat` and the locally generated original/patched base APKs:

```sh
python3 tests/waze/verify_art.py --serial emulator-5554 \
  --output app/build/waze-art-check \
  /path/to/base.stock.apk /path/to/base.patched.3.apk
```

The probe creates and removes its own remote temporary directory, without
installing or launching Waze. It records the runtime identity and only the
compiler process's logs. It checks hard verifier rejections even when the
compiler returns exit code zero, and requires a completed compiler run.
Soft resolution failures for newer Android APIs are retained in the logs;
compare them with the original on the same runtime. This is a bytecode
verification check, not a complete application startup or vehicle test.


`google_policy_check.py` checks masks 4..7 against their corresponding unchanged
masks 0..3: only four pinned DEX edits and seven precise manifest subtrees may
differ. It interprets the actual Ads coroutine branch, validates the normal UID
cancellation call/prototype/receiver, and checks null Block Store and skipped FCM
startup contracts. Restoring any of the four Google entry points must fail.
It preserves FirebaseInitProvider, Remote Config, Installations and App Check.
`WazeGooglePolicyTest` also rejects corrupt method preimages, repeated/missing
manifest targets and unsupported profiles before writing an APK. For the final
ART check use `base.patched.7.apk`, including every optional edit. These checks
are separate from full application startup or car tests.
