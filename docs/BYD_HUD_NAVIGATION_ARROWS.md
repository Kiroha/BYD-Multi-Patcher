# BYD HUD navigation arrows: consolidated findings and code examples

Consolidated on 25 October 2026 from the local DashCast investigation, OEM reverse-engineering notes, incident reports and implementation. This is a technical record of the work already done, not a report of new vehicle tests.

The underlying implementation is in the neighbouring `app_byd/MyBYDApp` checkout. BYD Multi Patcher does not currently implement these HUD outputs. Examples below use DashCast APIs and require that project's classes, Android environment and connected proxy; they are not standalone programs for this repository.

## 1. What we established

There are two separate navigation destinations:

| Destination | Established output path | Evidence and limits |
|---|---|---|
| DiLink 3 windshield HUD | BYDAuto instrument guidance writes, consumed by the MCU/CAN-driven display | Recorded bench video shows straight, left and right arrows with changing distances. This does not validate every rare maneuver on every car. |
| Instrument cluster navigation widget | AutoContainer navigation-mode activation, then `sendInfo2(4, NaviInfo)` | Source records vehicle confirmations on DL3 SX326 and DL5.0 SW155. Current automatic output selection remains more restrictive than that historical transport evidence. |
| Newer SOME/IP HUD profiles | Separately investigated Binder/SOME-IP contract | An inactive transport foundation exists. Current production routing does not construct it; no universal DL5 windshield-HUD support is established. |

The key distinction is that **CAN maneuver IDs and native cluster/AMap maneuver IDs are different namespaces**. For example, a CAN right turn is `2`, whereas the cluster expects `3`. Sending `2` unchanged to the cluster draws a left turn.

Another distinction is between accepting a command and displaying it. A successful Binder call, SDK return code, or application `DELIVERED` result reports transport progress. Physical rendering needs a photograph, video or direct vehicle observation.

Sources: [historical handoff][handoff], [current controller][controller], [cluster writer][cluster], [SOME/IP transport][someip].

## 2. The architecture we recovered

```mermaid
flowchart TD
    M[Maps or Waze navigation notification] --> P[Acquire maneuver, distance and route data]
    P --> G[Source, session, freshness and destination checks]
    G --> R[Rendering snapshot and roundabout direction policy]
    R --> C[BYDAuto CAN guidance through proxy daemon]
    C --> H[DL3 MCU and windshield HUD]
    R --> N[Translate CAN semantics to native cluster IDs]
    N --> F[NaviInfo FlatBuffer]
    F --> A[AutoContainer navigation mode and sendInfo2]
    A --> I[Instrument cluster renderer]
    R --> B[Optional OEM AMap broadcast bridge]
    B --> O[AmapService]
    O --> C
    O --> A
```

On the investigated DL3 system, the windshield HUD is a hardware display with firmware-selected icons and text fields. The investigation found no separate Android HUD rendering surface. That conclusion concerns this DL3 architecture; it should not be generalized to all later BYD HUD hardware.

The cluster has a separate native navigation renderer. Its OEM Qt/QML resources were used to correct the icon table, including right U-turns and roundabout direction.

The optional AMap receiver writes **both CAN and cluster guidance**. It cannot serve as an isolated cluster-only fallback. Current code uses it only when both destinations are selected and the maneuver is supported by that bridge.

Sources: [handoff][handoff], [controller][controller], [cluster writer][cluster].

## 3. DL3 windshield-HUD controls and guidance registers

HUD settings and navigation content are separate operations. Changing brightness or display mode does not supply a maneuver.

### HUD settings

These settings were recovered from OEM settings-app logs and are reflected in `CanWriteVerbs`:

| Setting | Feature ID | Value contract |
|---|---|---|
| HUD switch | `0x4C10E023` | **1 = on, 2 = off** |
| HUD mode | `0x4C10E025` | OEM display-mode selection; do not guess its enum |
| ADAS / option-display overlay | `0x4C10E030` | `1` observed for enabled |
| Brightness | `0x4C10E018` | Integer level; observed levels do not establish a universal range |
| Height | `0x4C10E010` | Integer level |
| Angle | `0x4C10E02C` | Double-valued angle; the observed adjustment step was about 0.4 degrees |

In particular, HUD off is **not zero**. The DL3 switch values must not be replaced with a conventional Boolean encoding.

### Guidance writes

| Purpose | Feature ID | Value used by the current implementation |
|---|---|---|
| Navigation status | `0x43E0003A` | `2` active, `4` stopped |
| Navigation screen activation | `0x4C10E015` | `3` at navigation start; SettingDevice |
| Primary maneuver | `0x43F01010` | CAN icon ID |
| Distance before maneuver | `0x43F01018` | Metres |
| Next street | `0x43FA1008` | UTF-8 bytes |
| Remaining route distance | `0x43F02028` | Metres |
| Remaining duration: hours | `0x43F02010` | Duration component |
| Remaining duration: minutes | `0x43F02018` | Duration component |
| Remaining seconds register | `0x43F0201E` | Current split-duration batch writes `0` |
| Secondary maneuver | `0x43F08010` | Current notification path clears it with `-1` |
| Secondary distance | `0x43F08018` | Current notification path clears it with `-1` |

The wall-clock arrival family is separate: day/hour/minute/second use `0x43F09010`, `0x43F09018`, `0x43F09020`, `0x43F09028`. The final zero-second write commits the group in the OEM sequence. Remaining duration and arrival time must not be confused, despite older comments calling both “ETA”.

**Removed experiment:** `0x43F01030` was once written as an extra guidance register. OEM parity analysis did not support that write, and vehicle logs showed repeated SDK refusals even on cars displaying arrows correctly. It is absent from the current contract and should not be reintroduced as a required “second display” write.

Sources: [authoritative constants][verbs], [ordered CAN batches][batches]. Earlier hexadecimal comments were corrected against a live feature-ID scrape; use the current constants rather than reconstructing IDs from old notes.

## 4. Starting, updating and clearing CAN arrows

The established sequence is:

1. Select a validated DL3/non-AAOS output and open a tracked session.
2. Request HUD on when the windshield output is selected.
3. Set navigation active and activate the navigation screen lane.
4. On each fresh guidance update, reassert navigation status and write changed maneuver/distance values.
5. Clear guidance on route stop, source/session invalidation or expiry.

The active status is a per-frame heartbeat in the OEM implementation. Deduplicating maneuver values should not accidentally remove this behavior from an actual output update.

### Low-level example: a right turn at 300 metres

This example is deliberately below the production controller. Call it only from a serial worker after platform validation and proxy connection. Its caller must own exception handling, session expiry and eventual cleanup. Connecting the proxy alone does not validate the platform.

```kotlin
import com.byd.dashcast.proxy.daemon.CanWriteVerbs
import com.byd.dashcast.system.CanBusController

fun startValidatedDl3WindshieldGuidance() {
    CanBusController.setSettingFeature(
        CanWriteVerbs.SET_HUD_SWITCH,
        CanWriteVerbs.HUD_SWITCH_ON
    )
    CanBusController.setNaviActive(true)
}

fun showRightTurn(distanceMeters: Int) {
    require(distanceMeters >= 0)
    CanBusController.sendNaviStatusHeartbeat()
    CanBusController.sendSimpleGuidance(
        CanBusController.ICON_TURN_RIGHT, // CAN ID 2
        distanceMeters
    )
    CanBusController.sendSecondaryGuidance(-1, -1)
    CanBusController.sendNextStreetName("Example Road")
}

fun stopValidatedDl3WindshieldGuidance() {
    CanBusController.setNaviActive(false)
}

// Session start: startValidatedDl3WindshieldGuidance()
// Fresh maneuver: showRightTurn(300)
// Later update:   showRightTurn(100)
// Session end:    stopValidatedDl3WindshieldGuidance()
```

`setNaviActive(false)` is an ordered clear batch: stopped status, primary icon `0`, primary distance `-1`, empty street bytes, remaining distance `-1`, and zeroed duration components. This CAN clear encoding differs from the native cluster clear encoding below. The normal controller also clears unsupported secondary guidance during updates.

Navigation stop leaves the HUD power switch on in the current implementation. Clearing navigation and switching off the entire HUD are distinct operations.

### Production controller entry point

Inside DashCast, retain the existing notification/source router and call the controller with an already validated, fresh snapshot:

```kotlin
import android.content.Context
import com.byd.dashcast.hud.HudController
import com.byd.dashcast.hud.HudNavigationData
import com.byd.dashcast.system.CanBusController

fun deliverFreshRightTurn(context: Context): Boolean {
    val step = HudNavigationData(
        iconId = CanBusController.ICON_TURN_RIGHT,
        distanceMeters = 300,
        roadName = "Example Road",
        remainingDistanceMeters = 1200,
        remainingTimeSeconds = 300,
        etaHour = null,
        etaMinute = null
    )
    return HudController.updateNavigation(context, step)
}

fun endOwnedGuidance(context: Context) {
    HudController.closeNavigation(context)
}
```

Selected output preferences determine which destinations receive the frame. A `true` return means a selected output accepted delivery according to the controller, not visual confirmation. This entry point does not replace the upstream source authentication and freshness checks.

Sources: [controller][controller], [CAN helpers][can], [ordered batches][batches].

## 5. The icon translation that prevents incorrect arrows

The current native table follows firmware renderer analysis. CAN values are the application's internal maneuver constants and the windshield guidance values; native values are used in `NaviInfo.nextTurnIcon` and AMap `NEW_ICON`.

| Maneuver | CAN ID | Native cluster / AMap ID |
|---|---:|---:|
| Left | 1 | 2 |
| Right | 2 | 3 |
| Slight left / alternate | 3 / 4 | 4 |
| Slight right / alternate | 5 / 6 | 5 |
| Sharp left | 7 | 6 |
| Sharp right | 8 | 7 |
| Left U-turn | 9 | 8 |
| Right U-turn | 10 | **19** |
| Straight, solid | 11 | 9 |
| Continue on current road, dotted | 12 | **20** |
| Detour right / left | 13 / 14 | 5 / 4 |
| Service area | 46 | 13 |
| Toll booth | 47 | 14 |
| Destination | 48 | 15 |
| Tunnel | 49 | 16 |

Native icon `0` is a **no-op** in the investigated cluster renderer: it preserves the previous glyph. An older mapping of right U-turn to zero therefore left a stale arrow. Native zero must not be used as the general clear icon.

The production `ClusterNavPusher.toAmapIcon` also has legacy cases and an unknown-value fallback to native straight `9`. That fallback is not evidence of a straight maneuver. Input parsing must reject unknown directions before output translation rather than relying on it.

Source: [cluster translation table][cluster], [CAN constants][can].

## 6. Instrument cluster activation and the NaviInfo payload

The recovered OEM 1for2 sequence is:

```text
AutoContainer.sendInfo(5, 0, "")       # enter navigation mode
AutoContainer.sendInfo2(4, naviBytes)  # native NaviInfo content
```

Entering navigation mode was decisive: content could be accepted while nothing appeared until `sendInfo(5,0,"")` ran. Activation must also be invalidated when the proxy/session changes. The current writer rearms navigation mode on the replacement proxy and resends the still-fresh frame at most once.

For this established path, the payload is the **NaviInfo FlatBuffer itself**. An earlier consolidation discussed a `QnxIviCluster` envelope used elsewhere in the OEM stack. Do not add that envelope to this `sendInfo2(4, ...)` contract: both the recovered 1for2 call and the current writer pass NaviInfo directly.

### Complete recovered field layout

Vtable offsets below identify fields within a FlatBuffer table; they are not fixed absolute positions in every packet. Field index is `(vtableOffset - 4) / 2`. Preserve the OEM misspellings in the wire/schema-facing names.

| Index | Vtable offset | Field | Type / meaning |
|---:|---:|---|---|
| 0 | `0x04` | `naviState` | int; current writer uses 1 guiding, 9 stopped |
| 1 | `0x06` | `nextRouteName` | string |
| 2 | `0x08` | `curToSegmentDist` | int, metres to maneuver |
| 3 | `0x0A` | `forwardState` | string |
| 4 | `0x0C` | `nextTurnIcon` | int, **native** icon namespace |
| 5 | `0x0E` | `routeRemainTime` | int, seconds |
| 6 | `0x10` | `routeRemainDist` | int, metres |
| 7 | `0x12` | `stringEtaArrivalTime` | string |
| 8 | `0x14` | `exitNameInfo` | string |
| 9 | `0x16` | `exitDirectionInfo` | string |
| 10 | `0x18` | `routrRemainDisAuto` | formatted remaining distance |
| 11 | `0x1A` | `routrRemainTimeAuto` | formatted remaining duration |
| 12 | `0x1C` | `SegRemainDisAuto` | formatted maneuver distance |
| 13 | `0x1E` | `nextNextTurnIcon` | int, secondary native icon |
| 14 | `0x20` | `nextToSegmentDist` | int, secondary distance |
| 15 | `0x22` | `nextNextRouteName` | string |
| 16 | `0x24` | `roungAboutNum` | int, roundabout exit ordinal |
| 17 | `0x26` | `nextRoungAboutNum` | int, secondary exit ordinal |

### Build and decode a concrete frame

This uses the existing builder and generated accessor. It constructs bytes only and issues no vehicle command.

```kotlin
import java.nio.ByteBuffer
import byd.fbs.naviInfo.NaviInfo
import com.byd.dashcast.hud.ClusterNavPusher
import com.byd.dashcast.hud.NaviInfoPayloadBuilder
import com.byd.dashcast.system.CanBusController

val bytes = NaviInfoPayloadBuilder.build(
    naviState = 1,
    nextRouteName = "Example Road",
    curToSegmentDist = 300,
    nextTurnIcon = ClusterNavPusher.toAmapIcon(
        CanBusController.ICON_TURN_RIGHT
    ), // native 3, not CAN 2
    routeRemainTime = 300,
    routeRemainDist = 1200,
    routrRemainDisAuto = "1.2 km",
    routrRemainTimeAuto = "5 min",
    segRemainDisAuto = "300 m"
)

val decoded = NaviInfo.getRootAsNaviInfo(ByteBuffer.wrap(bytes))
check(decoded.naviState() == 1)
check(decoded.nextTurnIcon() == 3)
check(decoded.curToSegmentDist() == 300)
check(decoded.nextRouteName() == "Example Road")
```

The builder creates child strings before starting the parent table, finishes the root, and returns `sizedByteArray()`. The accessor sets little-endian ordering and initializes the FlatBuffers table through `__reset`; assigning buffer fields without initializing the runtime's vtable cache previously caused silent missing-field reads.

For live cluster delivery, the existing `ClusterNavPusher.push(step)` owns activation and frame construction. Calling it directly bypasses the higher-level route selection, so application integrations should normally retain `HudController`.

### Formatted distances and unknown values

OEM NaviInfo carries both numbers and text. The October correction populated the three formatted distance/duration fields alongside their numeric counterparts:

| Input | Serialized display text |
|---|---|
| 0 metres | `"0 m"` |
| 300 metres | `"300 m"` |
| 1200 metres | `"1.2 km"` |
| 300 seconds | `"5 min"` |
| 3900 seconds | `"1h 5m"` |
| Absent or negative optional value | `"-1"` |

Formatting uses `Locale.US` for the decimal separator even on a French or Arabic Android locale. Route distance and duration are independently optional. In the current live writer, absent numeric route totals remain the existing zero default, while their text fields use `"-1"`; do not mistake that numeric default for source knowledge.

The OEM contract supports sending these strings. It does not by itself prove that each target firmware requires them or displays every field.

### Correct native cluster clear

```kotlin
val clearBytes = NaviInfoPayloadBuilder.build(
    naviState = 9,
    nextRouteName = "",
    curToSegmentDist = -1,
    nextTurnIcon = -1,
    routeRemainTime = -1,
    routeRemainDist = -1,
    routrRemainDisAuto = "-1",
    routrRemainTimeAuto = "-1",
    segRemainDisAuto = "-1"
)
// The existing ClusterNavPusher.stop() sends this shape through sendInfo2(4, ...)
// and invalidates activation for the next route.
```

Native state `0` is not the established stopped state, native icon `0` is not a clear, and distance `0` is a legitimate maneuver distance. These distinctions explain several stale-arrow failure modes.

Sources: [cluster writer][cluster], [payload builder][builder], [generated accessor][schema], [formatted-distance investigation][formatted].

## 7. Roundabouts: circulation, geometry and exit number

Roundabouts require more than a left/right label. The implementation distinguishes circulation, exit geometry and known exit ordinal.

| Meaning | CAN representation | Native representation |
|---|---|---|
| Counter-clockwise, numbered exit 1–10 | `25..34` | icon `11`, `roungAboutNum = CAN - 24` |
| Clockwise, numbered exit 1–10 | `35..44` | icon `17`, `roungAboutNum = CAN - 34` |
| Generic counter-clockwise with no known exit | Explicit generic semantic; no verified physical CAN icon | icon `11`, exit `0` |
| Generic clockwise with no known exit | Explicit generic semantic; no verified physical CAN icon | icon `17`, exit `0` |

The native mapping is **11 = right-hand traffic / counter-clockwise**, **17 = left-hand traffic / clockwise**. OEM resource names such as `enter_right_roundabout` describe the traffic side, not clockwise motion. Earlier interpretations based on those names were inverted.

For the audited generic CAN geometry pairs:

| Geometry | Counter-clockwise CAN | Clockwise CAN |
|---|---:|---:|
| Left exit geometry | 15 | 16 |
| Right exit geometry | 18 | 17 |
| Straight exit geometry | 20 | 19 |
| U-turn exit geometry | 22 | 21 |

IDs `23/24` do not have a confirmed circulation pair and remain unchanged by the preference policy. Legacy constant suffixes containing `LEFT` or `RIGHT` are insufficient to infer circulation.

### Example: third exit, then force left-hand traffic

```kotlin
val ccwThirdExit = 27
check(ClusterNavPusher.toAmapIcon(ccwThirdExit) == 11)
check(ClusterNavPusher.roundaboutExitNum(ccwThirdExit) == 3)

val cwThirdExit = ccwThirdExit + 10 // 37: preserves ordinal 3
check(ClusterNavPusher.toAmapIcon(cwThirdExit) == 17)
check(ClusterNavPusher.roundaboutExitNum(cwThirdExit) == 3)
```

Production applies `RoundaboutDirectionPolicy` to a separate rendering snapshot after source/freshness/destination checks. The source values and Satellite wire values remain intact; changing the preference does not replay a saved maneuver or refresh its age.

Traffic side is independent of steering-wheel location. The settings support source direction, right-hand traffic and left-hand traffic.

A newer distinction in the current code is a generic roundabout with known circulation but no exit geometry. It must not be turned into a fabricated numbered CAN exit. Native cluster output can represent it with exit zero; the legacy CAN path clears any previously owned physical maneuver instead, and this generic frame is withheld from the AMap bridge because that bridge would translate it back into a guessed CAN maneuver.

Sources: [roundabout evidence and correction][roundabouts], [rendering policy][policy], [current controller][controller], [cluster writer][cluster].

## 8. Acquiring the maneuver from Maps and Waze

An output bench and an automatic navigation session test different parts of the system. A bench can render arrows while the notification listener is disconnected or rejects every incoming notification.

The October SEAL investigation isolated two independent failures:

- The small notification icon was the generic Maps logo `maps_2025`, while the **large icon** was a 54 × 54 white left-turn bitmap on transparency. Most notification text contained distance and road information without a direction. A text/small-icon parser could therefore receive notifications successfully and still produce no maneuver.
- After a process stop, the listener could remain disconnected despite notification access being granted. “Granted” did not mean an active listener connection, and the successful output bench did not repair or validate listener recovery.

The current source tree includes `MapsManeuverImage`, `MapsManeuverReferences` and a navigation-image test corpus. The earlier “large icon not read” reports describe the diagnosed historical builds, not an assertion that the current tree still lacks image parsing.

The implementation constraints established by those incidents remain useful:

1. Identify the maneuver from the same fresh notification/session as its distance.
2. Inspect maneuver image evidence when the small icon is an application logo.
3. Include image changes in notification identity/deduplication; identical text can accompany a different arrow.
4. Reject unknown or ambiguous maneuver evidence. A distance and road name alone do not imply straight ahead.
5. Keep source acquisition diagnostics separate from output acceptance and visual observation.

Sources: [maneuver-image diagnosis][image1], [image capture and listener diagnosis][image2], [current image parser][imagecode].

## 9. Freshness, deduplication and cleanup

The current controller's stale interval is **12,000 ms**. Its purpose is to clear a latched arrow when fresh navigation input stops. This is an implementation value, not a universal OEM timeout.

However, a long motorway step can legitimately produce repeated identical notifications. Treating every duplicate as “nothing happened” caused a valid arrow to expire. The recovered distinction is:

- **Content change:** may require new register values.
- **Fresh observation of identical active guidance:** can maintain session liveness without rewriting the same content.
- **Cached frame or preference change:** must not renew freshness or replay an old route.

The controller also separates “session opened” from “CAN activation acknowledged”. Previously, failed activation could prevent the session/watchdog flag from being set while later guidance writes still ran. Cleanup then short-circuited and could leave an arrow latched. The current controller opens the tracked session first, records activation acceptance separately and retries activation at a bounded cadence.

Output changes close the resources owned by the previous session. Cluster-only routing does not start or stop CAN or the AMap bridge. Cluster activation follows the current proxy identity instead of a process-lifetime Boolean.

Source: [controller lifecycle, retries and watchdog][controller], [cluster activation][cluster].

## 10. Firmware findings and the hypotheses we corrected

The historical handoff contains successive conclusions and contradictory older paragraphs. Its later dated corrections and the current implementation should take precedence over an isolated early statement.

| Earlier hypothesis | Later evidence / present interpretation |
|---|---|
| Injected arrows require an SX326-or-newer HUD | Injection also rendered on SX245 and SX309. Do not infer a minimum SX threshold from that hypothesis. |
| An OTA “V2.2.2” statement defines our CAN capability gate | The investigation interpreted it as concerning OEM navigation behavior. OTA package versions and SX revisions are different namespaces; no one-to-one correlation was established. |
| A run of failed benches proves a code regression | The same build/firmware alternated success/failure, and later builds rendered successfully. The proposed always-on-listener regression was dropped. |
| SDK return code zero proves compatibility | DL5.1 HUD-setting attempts returned zero without the reported physical effect. Platform-specific validation remains necessary. |
| CAN and cluster arrows use the same IDs | Firmware analysis established separate namespaces and corrected the mapping. |

The video proof cited in the handoff shows the **windshield HUD** rendering CAN icons `11 → 1 → 2`, corresponding to straight, left and right, with distances changing around 300 to 100 metres. This is stronger evidence than a return code, but it does not prove every maneuver or every DL3 firmware.

The changing bench tallies in the handoff are historical snapshots of a growing dataset. They should not be added together or presented as independent trials from identical controlled conditions. The evidence justifies broadening the DL3 investigation beyond a guessed SX cutoff; it does not establish universal reliability.

Current automatic legacy routing checks DL3 and excludes AAOS. Historical cluster success on DL5.0 is transport evidence, not a reason to bypass the current route selector for all DL5 vehicles.

Source: [historical handoff and dated corrections][handoff], [current route selection][controller].

## 11. What we know about newer SOME/IP HUD paths

The local interop investigation and inactive transport establish a client-side Binder surface:

| Operation | Transaction | Request body after interface token |
|---|---:|---|
| Start service | 4 | `long serviceId` |
| Stop service | 5 | `long serviceId` |
| Fire event | 6 | `int 1`, `long topicId`, `long 0`, `int payloadSize`, `byte[] payload` |

Interface descriptor: `ts.car.someip.sdk.ISomeIpServerInterface`.

The explicit payload size and Parcel's byte-array length are **both** written. The meaning of the fixed `1` and `0L` is not established by this client contract, and service/topic IDs must remain 64-bit values.

The transport verifies interface identity, handles Binder death and invalidates late callbacks after close. Binding success still does not establish service-profile compatibility, permission acceptance or rendering. The receiver ACL and the full target-specific payload contract require separate evidence. No speculative service/topic IDs or live send example are provided here.

The BYD `ICarHudService` investigation also identified switch, mode, theme, height, brightness, angle and fusion settings. Those control methods are not themselves a maneuver-content protocol.

Current `SomeIpHudTransport` is explicitly inactive in production routing. Its `close()` releases the binding without automatically stopping an OEM service, since the ownership and impact of that stop have not been established.

Sources: [interop investigation][interop], [SOME/IP transport][someip], [Binder wire contract][binder], [OEM decoding note][decode].

## 12. Practical diagnosis and vehicle validation

| Symptom | First evidence to inspect |
|---|---|
| Bench works; automatic navigation does not | Listener connection, observed notification count, maneuver rejection reasons, selected source |
| U-turn works; ordinary turns do not | Whether U-turn text is recognized while other directions exist only in the large icon |
| Every cluster arrow looks left | CAN IDs sent unchanged, or a constant `NEW_ICON=2` |
| Right U-turn leaves the previous arrow | Old native `0` mapping instead of `19` |
| Bytes accepted; no cluster widget | Missing navigation-mode activation, stale proxy activation, wrong destination/profile |
| Arrow remains after route stop | Wrong native clear values, cleanup skipped after activation failure, disconnected proxy |
| Valid arrow disappears on a long unchanged step | Deduplication discarding fresh-input liveness |
| Roundabout circulation is inverted | Native 11/17 interpretation and traffic-side preference; avoid inference from resource names |
| Return code zero but no physical HUD response | Platform mismatch or unvalidated physical behavior |

For a controlled visual bench, park the vehicle, record model/platform/firmware, output preferences and HUD mode, and keep competing OEM guidance off. Test straight, left and right with decreasing known distances. Record the actual destination: windshield HUD and cluster are different displays. Then test ordinary turns, both U-turns, roundabouts with known exit numbers, and cleanup.

Test the automatic navigation path **before** running the bench as well: bench activation can initialize state and mask a missing start step. Check numeric and formatted distances, fresh identical notifications, source changes, route stop and expiry. Confirm physical disappearance of the arrow; a logged clear request alone is insufficient.

The snippets in this document were checked against the local API definitions and recovered contracts. This documentation task did not execute vehicle commands, compile the examples or produce new physical validation.

## 13. Source map

Links below refer to neighbouring local evidence and source files, rather than copies of private reports. They resolve in this workspace layout; when sharing the Markdown independently, preserve the relevant relative source layout or replace them with repository permalinks.

- [Historical DL3 handoff: video evidence, settings controls and superseded hypotheses][handoff].
- [OEM NaviInfo decoding consolidation][decode].
- [CAN feature IDs and daemon implementation][verbs].
- [CAN constants and high-level helpers][can].
- [Ordered activation, heartbeat, guidance and clear batches][batches].
- [Current output routing, lifecycle, AMap bridge and watchdog][controller].
- [Native cluster mapping, activation, serialization and clear][cluster].
- [NaviInfo payload builder][builder] and [generated FlatBuffers accessor][schema].
- [Formatted-distance correction and validation limits][formatted].
- [Roundabout evidence][roundabouts] and [rendering policy][policy].
- [Maps maneuver diagnosis][image1], [image/listener capture][image2] and [current image parser][imagecode].
- [OpenBYD interop investigation][interop], [inactive SOME/IP transport][someip] and [Binder wire contract][binder].

[handoff]: ../../app_byd/MyBYDApp/docs/HUD_DILINK3_HANDOFF.md
[decode]: ../../app_byd/doc_api/HUD_navigation_guidance_decode.md
[verbs]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/proxy/daemon/CanWriteVerbs.kt
[can]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/system/CanBusController.kt
[batches]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/system/CanNavigationBatches.kt
[controller]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/HudController.kt
[cluster]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/ClusterNavPusher.kt
[builder]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/NaviInfoPayloadBuilder.kt
[schema]: ../../app_byd/MyBYDApp/app/src/main/java/byd/fbs/naviInfo/NaviInfo.java
[formatted]: ../../app_byd/MyBYDApp/docs/incidents/INC-20261010-SENDINFO2-FORMATTED-DISTANCES.md
[roundabouts]: ../../app_byd/MyBYDApp/docs/ROUNDABOUT_TRAFFIC_SIDE.md
[policy]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/RoundaboutDirectionPolicy.kt
[image1]: ../../app_byd/MyBYDApp/docs/incidents/INC-20261009-134002-MAPS-MANEUVER-IMAGE.md
[image2]: ../../app_byd/MyBYDApp/docs/incidents/INC-20261009-180213-SEAL-MAPS-IMAGE-AND-LISTENER.md
[imagecode]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/MapsManeuverImage.kt
[interop]: ../../app_byd/MyBYDApp/docs/openbyd-2.5/OPENBYD_2_5_HUD_INTEROP.md
[someip]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/SomeIpHudTransport.kt
[binder]: ../../app_byd/MyBYDApp/app/src/main/java/com/byd/dashcast/hud/SomeIpHudBinderProtocol.kt
