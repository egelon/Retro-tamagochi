# 23 — Battery/power management and memory/performance management

> **Scope.** How Wear OS manages power and memory, which APIs a watch app should use for background and periodic work, which official rules apply (app quality, Play vitals), and how to measure. Everything is applied to our project: a retro virtual pet that must seem to "live" around the clock on a **Samsung Galaxy Watch 5 Pro**, plus a phone companion app. The state described is as of **2026-12-15**.
>
> **Related files.** `10-implementation-spec.md` (time model, offline catch-up, LCD rendering) and `22-wearos-install-flash-and-debug.md` (ADB over Wi-Fi, profiling setup, Play distribution). This file does not repeat their content; it builds on them.
>
> **Evidence tags.** Each non-trivial claim carries one of these tags:
>
> | Tag | Meaning |
> |---|---|
> | **[OFFICIAL]** | Google (developer.android.com, source.android.com) or Samsung (samsung.com, developer.samsung.com, news.samsung.com) documentation, read for this file |
> | **[RELEASE-NOTES]** | AndroidX / Android / Android Studio release notes and Maven metadata |
> | **[SAMPLE]** | Official sample code (code shown in official docs counts as [OFFICIAL]) |
> | **[SECONDARY]** | Tutorial, blog, forum or press article. Plausible, not authoritative |
> | **[INFERENCE]** | Our own reasoning from the above. Verify before relying on it |

---

## TL;DR

- **The battery is small and the screen is the biggest lever.** The Galaxy Watch 5 Pro has a 590 mAh battery, a 1.4″ 450×450 Super AMOLED display, an Exynos W920 SoC (dual-core Cortex-A55 up to 1.18 GHz, Mali-G68 GPU, 5 nm, with a separate low-power processor that drives the Always-On Display) and 1.5 GB RAM + 16 GB storage **[OFFICIAL]** (Samsung Newsroom + Samsung Semiconductor). Google ranks network access as "very high" battery impact, and screen-on/interactive mode, GPS and high CPU as "high" **[OFFICIAL]**. §2, §3.8.
- **On Wear OS 6+ (our watch today), an app that targets API 36 is "always-on" by default.** When the screen dims, the activity **stays visible and RESUMED**, and updates may come only once a minute **[OFFICIAL]**. So `onPause`/lifecycle-aware collection does **not** stop our animation loop in ambient. We must observe ambient explicitly with `LocalAmbientModeManager` (Wear Compose 1.6.0+, March 2026) and freeze animations **[OFFICIAL]** + **[INFERENCE]**. §3.2, §4.
- **Do not keep the app running to simulate the pet.** No foreground service, no wake lock, no Ongoing Activity for "the pet is alive". The pet's state is a pure function of (last saved state, elapsed time). Recompute it on resume, on tile/complication requests, and when an alarm fires. This is exactly the catch-up design in `10-implementation-spec.md` §3.6 **[OFFICIAL]** (power guidance) + **[INFERENCE]**. §7.
- **"Your pet needs you" alerts need a deliberate alarm choice.** A care call has a **14-minute window** (spec G08). Inexact alarms may arrive up to **1 hour late** (Android 12+), windowed alarms are clipped to **≥10 minutes**, and regular alarms are deferred in Doze **[OFFICIAL]**. Only `setExactAndAllowWhileIdle()` reliably hits the window. It needs **`SCHEDULE_EXACT_ALARM`**, which the user must grant (not pre-granted since API 33). `USE_EXACT_ALARM` is for alarm-clock/calendar apps under Play policy **[OFFICIAL]**. Build an exact path plus a graceful inexact fallback. §5.3, §7.3.
- **Tiles and complications must be cheap.** For a tile, either disable automatic refresh or refresh every **≥2 hours** **[OFFICIAL]**. Complications: `UPDATE_PERIOD_SECONDS` must be `0` or **≥300 s**, and you shouldn't push more often than every **5 min on average** **[OFFICIAL]**. Because our simulation is deterministic when nobody touches it, we can precompute a **timeline** of future states. The system then switches the tile/complication content at the right minute without waking our app **[INFERENCE]** built on official timeline APIs. §5.7, §7.4.
- **Phone ↔ watch traffic costs power on both ends.** Every Data Layer message wakes the receiver. Send **state changes only**. Don't ping. Use `CapabilityClient` for presence. Leave `DataItem`s non-urgent: the system may batch them for **up to 30 minutes** **[OFFICIAL]**. §5.8.
- **Ambient screen rules.** Keep **≥85 % of pixels black** (≤15 % on-pixel ratio). Use outlines, not fills. Remove animations. Show `--` for stale live values. Keep content 10 px from the edge for burn-in shifting **[OFFICIAL]**. App quality **WO-V13** requires a **black background** for apps and tiles **[OFFICIAL]**. The light-green "LCD card" palette from spec §9.6 should therefore be an *interactive-only* option. Default to dark. §4.3, §10.
- **Memory: 1.5 GB shared with the OS, aggressive LMK.** Cached processes can be killed at any time. A swiped-away app is killed "a few minutes" later **[OFFICIAL]**. Persist game state to disk (DataStore/Room) after every action. `SavedStateHandle` does **not** survive a user dismissal/`finish()` **[OFFICIAL]**. In `onTrimMemory`, handle only `TRIM_MEMORY_UI_HIDDEN` and `TRIM_MEMORY_BACKGROUND`. The other levels are no longer delivered since Android 14 and were deprecated in Android 15 **[OFFICIAL]**. §8.
- **Performance basics for Wear Compose.** Use R8 (`isMinifyEnabled` + `isShrinkResources`), Baseline Profiles (+ optional Startup Profile), and Compose ≥1.8. Measure only release/benchmark builds on the real watch **[OFFICIAL]**. Verify with `adb shell dumpsys package dexopt` (`status=speed-profile`) **[OFFICIAL]**. §8.8–8.9, §9.
- **Current versions (2026-12-15).** Latest Wear OS is **7.1** (API 37.2, emulator released 2 Dec 2026). Our watch runs **Wear OS 6** (API 36); One UI 9 Watch (Wear OS 7) is expected but not confirmed for it. Stable libraries: Wear Compose **1.7.2** (18 Nov 2026), Tiles **1.6.2**, ProtoLayout **1.4.2**, `androidx.wear:wear` **1.4.0**, wear-ongoing **1.1.1**, Health Services client **1.1.0**, WorkManager **2.12.0**, DataStore **1.3.0**, Room **2.8.5**, Benchmark **1.5.0**, Compose BOM **2026.12.00**. Android Studio stable is **Rabbit 3 (2026.2.3)** **[RELEASE-NOTES]** / **[SECONDARY]**. §1.

---

## 1. Platform and library snapshot (2026-12-15)

### 1.1 Wear OS versions that matter

| Wear OS | Android base / API | Power- or memory-relevant changes | Tag |
|---|---|---|---|
| 4 | Android 13 / 33 | Notification runtime permission (notifications **off by default** for new installs). Apps can land in the **restricted** App Standby Bucket. **App hibernation** after months of non-use. | [OFFICIAL] |
| 5 | Android 14 / 34 | When targeting 34: **always-on apps are moved to the background** after a user-configurable time in ambient. Exercise apps must use the **`health`** foreground-service type. Android 14 rules: exact alarms **denied by default**, context-registered broadcasts queued while cached. | [OFFICIAL] |
| 5.1 | Android 15 / 35 | Minimum target for Wear OS apps on Play from 31 Aug 2026. | [OFFICIAL] |
| 6 | Android 16 / 36 | **Consistent always-on**: the top activity stays visible and **resumed** in system ambient mode. Apps targeting 36 are always-on by default ("Global AOD"). Granular health permissions (`READ_HEART_RATE`, ...). Tile enter/leave events batched. Android 16 **job quota** changes (active bucket and FGS no longer unlimited). | [OFFICIAL] |
| 7 | Android 17 / 37.0 | **Wear Widgets** (Glance Wear + Remote Compose) replace full-screen tiles on devices with partial-height support, *e.g. Galaxy Watch*. **Live Updates** are the recommended successor to Ongoing Activities. Android 17 adds **app memory limits** (Memory Limiter) and background-audio hardening. | [OFFICIAL] |
| 7.1 | Android 17 QPR2 / 37.2 | No target-SDK breaking changes. **Self-broadcasts** are deferred for cached/frozen processes, so don't use them as timers or keep-alives. New **app memory budgets** (`<memory-budget>`, `MemoryBudgetManager`). Emulator image released **2 Dec 2026** (build `CP4A.261205.006.E1`). Building against 37.2 needs Android Studio **Quail 4 (2026.1.4)+** and AGP **9.4.0+** (9.5.0+ for per-process budgets). | [OFFICIAL] |

**Our device.** The Galaxy Watch 5 Pro shipped with Wear OS 3.5 / One UI Watch 4.5 (Aug 2022) **[OFFICIAL]** (Samsung). Since December 2025 it runs **One UI 8 Watch = Wear OS 6** (US rollout 9 Dec 2025) **[SECONDARY]** (SamMobile, Droid-Life). File 22 records build R920XXS2DZG3 dated 2026-08-24. Press reports expect **One UI 9 Watch (Wear OS 7)** for the Watch 5 series "before the end of 2026", but Samsung has not published an official list **[SECONDARY]**. **Design for Wear OS 6 behaviour now and Wear OS 7 behaviour soon.**

**Play target API.** From **31 Aug 2026**, new Wear OS apps and updates must target **API 35+**; phone apps must target **API 36+** **[OFFICIAL]**. Because of the always-on behaviour above, target **36** on the watch deliberately and handle ambient (§4) **[INFERENCE]**.

### 1.2 Library versions (stable unless stated)

| Library (artifact) | Version | Date | Relevance here | Tag |
|---|---|---|---|---|
| `androidx.wear.compose:compose-*` | **1.7.2** (1.8.0-alpha05) | 18 Nov 2026 (alpha05: 2 Dec 2026) | `LocalAmbientModeManager`, `AmbientTickEffect` (since 1.6.0, 25 Mar 2026), `TimeText` ambient-aware | [RELEASE-NOTES] |
| `androidx.wear:wear` | **1.4.0** | 25 Feb 2026 | `AmbientLifecycleObserver` (View/Activity API, since 1.3.0) | [RELEASE-NOTES] |
| `androidx.wear:wear-ongoing` | **1.1.1** | 2 Dec 2026 | Ongoing Activity API | [RELEASE-NOTES] |
| `androidx.wear.tiles:tiles` | **1.6.2** | 29 Jul 2026 | Tiles, `Material3TileService` (suspend API), `setFreshnessIntervalMillis`, `requestUpdate(..., tileId)` | [RELEASE-NOTES] |
| `androidx.wear.protolayout:*` | **1.4.2** | 29 Jul 2026 | Tile layouts, dynamic expressions | [RELEASE-NOTES] |
| `androidx.glance.wear:wear` | **1.0.0-alpha24** (alpha only) | 2 Dec 2026 | Wear Widgets (Wear OS 7) | [RELEASE-NOTES] |
| `androidx.health:health-services-client` | **1.1.0** | 23 Sep 2026 | Passive/exercise data with batching | [RELEASE-NOTES] |
| `androidx.work:work-runtime` | **2.12.0** | 23 Sep 2026 | Deferrable background work | [RELEASE-NOTES] |
| `androidx.datastore:*` | **1.3.0** | 21 Oct 2026 | State persistence | [RELEASE-NOTES] |
| `androidx.room:*` | **2.8.5** | 9 Sep 2026 | State/history persistence | [RELEASE-NOTES] |
| `androidx.lifecycle:*` | **2.11.1** | — | `SavedStateHandle`, `collectAsStateWithLifecycle` | [RELEASE-NOTES] |
| `androidx.benchmark:*` (Macrobenchmark, Baseline Profile plugin) | **1.5.0** (1.6.0-alpha03) | 9 Sep 2026 (alpha03: 2 Dec 2026) | Startup/jank measurement, profile generation | [RELEASE-NOTES] |
| `androidx.profileinstaller` | **1.4.1** | 2 Oct 2024 | Installs baseline profiles on sideloaded builds | [RELEASE-NOTES] |
| `androidx.compose:compose-bom` | **2026.12.00** | — | Compose ≥1.8 is the documented minimum for Wear perf | [RELEASE-NOTES] (Maven) |
| `com.google.android.gms:play-services-wearable` | **20.0.1** | — | Data Layer | [RELEASE-NOTES] (Maven) |
| `com.google.android.horologist:*` | **0.7.15** stable; **0.8.4-alpha** (10 Aug 2026) | — | Optional helpers | [RELEASE-NOTES] (Maven Central) |
| Android Studio | **Rabbit 3 (2026.2.3)** stable; supports AGP 7.1–9.5 | — | Profilers, Background Task Inspector | [RELEASE-NOTES] |

### 1.3 Deprecated or superseded (what to avoid)

| Old | Replacement | Since | Tag |
|---|---|---|---|
| `AmbientModeSupport` (+ `WearableActivity.setAmbientEnabled()` from the old Wearable Support Library) | `AmbientLifecycleObserver` (Views); `LocalAmbientModeManager` / `rememberAmbientModeManager` (Compose) | Deprecated in `androidx.wear` 1.3.0 (9 Aug 2023); Compose API added in wear-compose 1.6.0 (25 Mar 2026) | [RELEASE-NOTES] / [OFFICIAL] |
| `onTrimMemory` levels other than `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` (`RUNNING_*`, `MODERATE`, `COMPLETE`) | Handle only the two remaining levels | Not delivered since Android 14 (Wear OS 5); deprecated in Android 15 | [OFFICIAL] |
| Ongoing Activity as the only long-task indicator | **Live Updates** on Wear OS 7+; keep Ongoing Activity for Wear OS ≤6 | Wear OS 7 | [OFFICIAL] |
| Full-screen Tiles (ProtoLayout) | **Wear Widgets** (Glance Wear + Remote Compose) on Wear OS 7 devices with partial-height support; recommended: ship tile + widget | Wear OS 7 (libraries still alpha) | [OFFICIAL] |
| `BODY_SENSORS` / `BODY_SENSORS_BACKGROUND` | `android.permission.health.READ_HEART_RATE` etc. / `READ_HEALTH_DATA_IN_BACKGROUND` | Apps targeting API 36 (Wear OS 6) | [OFFICIAL] |
| `TileService.onTileEnterEvent` / `onTileLeaveEvent` | `onRecentInteractionEventsAsync()` (batched) | Targeting API 36 | [OFFICIAL] |
| `TileService.onResourcesRequest` | `onTileResourcesRequest` | Tiles 1.x (marked deprecated in the reference) | [OFFICIAL] |
| FCM v1 "high priority" messages | FCM v2 `RemoteNotification` (user-visible) / `BackgroundSync` (data) | v1 deprecated per Doze docs | [OFFICIAL] |
| Battery Historian | Perfetto, `dumpsys batterystats`, Power Profiler (ODPM: Pixel 6+ devices only) | Battery Historian repository archived 29 Dec 2022 (see file 22). The watch-face "Excessive battery usage" vitals page still says "Use Battery Historian"; treat that link as stale | [OFFICIAL] / [SECONDARY] |
| Self-broadcasts as a timer/keep-alive | WorkManager / AlarmManager / in-process flows | Android 17 QPR2 (Wear OS 7.1) | [OFFICIAL] |

---

## 2. Target hardware: Samsung Galaxy Watch 5 Pro

| Item | Value | Tag |
|---|---|---|
| Models | SM-R920 (Bluetooth/Wi-Fi), SM-R925 (LTE) | [SECONDARY] (file 22) |
| SoC | **Exynos W920, dual-core Arm Cortex-A55 up to 1.18 GHz**, Arm **Mali-G68** GPU, 5 nm EUV. "Always-On-Display operations are handled by a dedicated low-power processor" instead of the main CPU | [OFFICIAL] (Samsung Newsroom spec table; Samsung Semiconductor Exynos W920 page) |
| Memory | **1.5 GB RAM + 16 GB internal storage** | [OFFICIAL] (Samsung) |
| Battery | **590 mAh** (typical). Samsung: "the largest battery in a Galaxy Watch" at launch; "actual battery life may vary" | [OFFICIAL] (Samsung) |
| Display | **1.4″ (34.6 mm) 450×450 Super AMOLED**, sapphire crystal, "Full Color Always On Display" | [OFFICIAL] (Samsung) |
| Connectivity | Bluetooth 5.2, Wi-Fi 802.11 a/b/g/n 2.4+5 GHz, NFC, GPS/Glonass/Beidou/Galileo, LTE (R925) | [OFFICIAL] (Samsung) |
| Sensors | BioActive (optical HR + ECG + BIA), temperature, accelerometer, barometer, gyro, geomagnetic, light | [OFFICIAL] (Samsung) |
| Launch OS → now | Wear OS 3.5 / One UI Watch 4.5 (Aug 2022) → Wear OS 6 / One UI 8 Watch (Dec 2025) | [OFFICIAL] / [SECONDARY] |

**What this means for us** **[INFERENCE]**:

- **AMOLED**: black pixels are (nearly) free and lit pixels cost power. This is why Google asks for black backgrounds and a ≤15 % on-pixel ratio in ambient (§4.3). The W920's separate AOD processor is used for the system always-on display; whether an app's own ambient frames (Wear OS 6 "Global AOD", §3.2) are drawn without waking the main CPU is not documented, so assume each ambient tick costs a main-CPU wake-up.
- **Two small A55 cores**: CPU time is precious and there is little headroom for main-thread work. Startup and frame time benefit a lot from AOT-compiled code (Baseline Profiles, §8.8).
- **1.5 GB RAM** holds the OS, Samsung services, Health, Google Play services, the watch face and our app. Expect cached processes to be reclaimed quickly (§8.2). A full-screen ARGB_8888 bitmap is 450 × 450 × 4 B ≈ **0.77 MiB**, cheap on its own, but don't keep many.
- **590 mAh**: at the Play vitals target for watch faces (<3.2 %/h, §6.2), the whole watch may spend about 19 mAh per hour. Our app's share must be a tiny fraction of that while not in use.

---

## 3. How Wear OS manages power

### 3.1 Why the watch is stricter than a phone

Google's reasoning **[OFFICIAL]**:

- Watches have much smaller batteries, so any drain is more noticeable.
- Charging is more effort: the user has to take the watch off.
- The form factor is meant for **short interactions**. Don't copy the phone app. Let the phone do the heavy lifting (internet, sync) and send the watch only changes.
- **Defer work until the watch is charging** (`Constraints.Builder.setRequiresCharging(true)`), especially data-heavy work like syncing and database maintenance. When charging *and* on Wi-Fi, prefetch what the user will want to see.

### 3.2 Power states of the screen: interactive → ambient → watch face

When a Wear OS app is full-screen it is in one of two power states **[OFFICIAL]**:

- **Interactive**: full brightness, full interaction (high power).
- **Ambient**: dimmed, low-power state. The app still occupies the screen, but the system may blur it or overlay content such as the time.

The system moves between states on two inactivity timeouts **[OFFICIAL]**:

1. **Timeout #1, interactive → ambient.**
2. **Timeout #2, return to the watch face.** After more inactivity the system may hide the app and show the watch face. The user can configure this timeout. An **Ongoing Activity** (Wear OS 5+) or a **Live Update** (Wear OS 7+) for a real ongoing task keeps the app visible past this timeout.

What happens right after timeout #1 depends on version and configuration **[OFFICIAL]**:

| Device | Your app | Ambient behaviour |
|---|---|---|
| Wear OS ≤5 | Not ambient-aware | **"AOD Lite"**: a **blurred screenshot** of the paused app with the time overlaid |
| Wear OS 6+ | **targetSdk ≥36** | **"Global AOD"**: the app is considered **always-on**. The display dims but the app **keeps running and stays visible**. "Updates may be as infrequent as once per minute." |
| Any | Observes ambient (`LocalAmbientModeManager` or `AmbientLifecycleCallback`) | **"Ambiactive mode"**: you control the ambient UI yourself |

Wear OS 6 also states that "the previous top activity remains visible and in the **'resumed'** state when the device enters system ambient mode" **[OFFICIAL]**. Wear OS 5 apps that target API 34 are **moved to the background** after a user-configurable time in ambient **[OFFICIAL]**.

**Consequence for us** **[INFERENCE]**: on our Wear OS 6 watch, with targetSdk 36, the pet screen stays RESUMED while dimmed. A Compose animation driven by `withFrameNanos`/`LaunchedEffect`, or any flow collected with `collectAsStateWithLifecycle()` (default min state STARTED), **keeps running in ambient** unless we check the ambient state ourselves. That wastes CPU and shows a stale or flickering pet. §4 shows how to handle it.

### 3.3 Doze and App Standby (they apply on Wear OS too)

Doze **[OFFICIAL]**:

- Triggers when the device is **unplugged, screen off, and unused** for a while. Since Android 7.0, a first subset of restrictions applies even if the device isn't stationary: network cut, jobs and syncs deferred. When the device is also stationary, the rest applies to wake locks, alarms, GPS and Wi-Fi scans.
- During Doze the system **suspends network access**, **ignores wake locks**, **defers standard alarms** (including `setExact()` and `setWindow()`) to the next *maintenance window*, skips Wi-Fi scans, and doesn't run sync adapters or **JobScheduler, and therefore not WorkManager**.
- Maintenance windows get **less frequent** the longer the device idles.
- Exceptions: `setAndAllowWhileIdle()` / `setExactAndAllowWhileIdle()` fire in Doze but **at most once per 9 minutes per app**. `setAlarmClock()` alarms fire normally: the system leaves Doze shortly before them.
- Leaving Doze: the user moves the device, turns on the screen, or connects a charger.

On a watch the screen is "off" (non-interactive) most of the day. A watch on a moving wrist is rarely *stationary*, so the "light" Doze-on-the-go restrictions (network cut, jobs/syncs deferred) are the likely everyday state between glances, while the full ("deep") Doze restrictions on alarms and wake locks mostly apply when the watch lies still, e.g. at night or on a desk **[INFERENCE]** from the Android 7.0 Doze description. We could not find a Wear-specific Doze specification. Ambient mode is a non-interactive state, so treat it as "screen off" for scheduling purposes **[INFERENCE]**.

App Standby **[OFFICIAL]**: an app the user hasn't touched recently is considered idle unless it has a foreground activity/FGS or a visible notification. Idle apps lose background network access. On long idle, network access is allowed about once a day. Plugging in releases the restrictions.

Testing commands **[OFFICIAL]**:

```bash
adb shell dumpsys deviceidle force-idle      # enter Doze now
adb shell dumpsys deviceidle unforce         # leave forced idle
adb shell dumpsys battery reset              # undo the fake unplug
adb shell dumpsys battery unplug             # pretend we're on battery
adb shell am set-inactive <pkg> true         # force App Standby for one app
adb shell am get-inactive <pkg>
```

### 3.4 App Standby Buckets

Since Android 9 each app sits in a bucket based on recent use. **Manufacturers may set their own criteria**, so don't try to game it; behave well in any bucket **[OFFICIAL]**. Approximate limits (not guarantees; subject to change) **[OFFICIAL]**:

| Bucket | Regular jobs (WorkManager) | Expedited jobs | Alarms | Network |
|---|---|---|---|---|
| **Active** | up to 20 min / rolling 60 min (since Android 16) | up to 30 min / 24 h | no limit | no restriction |
| **Working set** | up to 10 min / rolling 4 h | up to 15 min / 24 h | **10 per hour** | no restriction |
| **Frequent** | up to 10 min / rolling 12 h | up to 10 min / 24 h | **2 per hour** | no restriction |
| **Rare** | up to 10 min / rolling 24 h | up to 10 min / 24 h | **1 per hour** | **disabled** |
| **Restricted** | once per day, ≤10 min | ≤5 min / 24 h | **1 alarm per day** | **disabled** |

Device state overrides these **[OFFICIAL]**: while **charging**, jobs run without limits (except in the restricted bucket) and alarms have no execution limit. In Doze with the screen off, **while-idle alarms are limited to 7 per hour**. Restricted-bucket limits apply **even while charging**. An app gets into the restricted bucket through heavy resource use, or on Android 13+ / Wear OS 4+ when the user **doesn't interact with it for 8 days** (45 days on Android 12/12L; time the device is off doesn't count) or when it invokes an excessive number of broadcasts/bindings in 24 h **[OFFICIAL]**. In the restricted bucket, jobs run once a day in a 10-minute batched session and the app may fire **one alarm per day** (exact or inexact) **[OFFICIAL]**. Apps with active widgets, apps granted `USE_EXACT_ALARM` or `ACCESS_BACKGROUND_LOCATION`, and apps the user set to "unrestricted" are exempt from the restricted bucket **[OFFICIAL]**. Whether a Wear *tile* or *complication* in use counts as an "active widget" for this exemption is not documented **[INFERENCE]** (§11). After a few months without interaction an app can be **hibernated** (Wear OS 4+) **[OFFICIAL]**.

```bash
adb shell am get-standby-bucket <pkg>              # 10=active, 20=working set, 30=frequent, 40=rare, 45=restricted
adb shell am set-standby-bucket <pkg> rare         # simulate a neglected app
```

The bucket numbers 20–45 are our addition **[INFERENCE]**, from `UsageStatsManager.STANDBY_BUCKET_*`; the doc confirms `STANDBY_BUCKET_ACTIVE = 10`.

**Pet relevance** **[INFERENCE]**: a pet that the user opens many times a day will sit in *active*/*working set*. A neglected pet's app may drift to *frequent*/*rare*, where alarms are capped at 1–2 per hour. After **8 days** without the user opening the app it can even land in *restricted* (1 alarm per day). So the "your pet is hungry" alarm of a neglected pet may be delayed or dropped. In-game, that is the same as a neglected toy, so it's acceptable, but **never rely on more than ~1 alarm per hour when designing notification cadence**, and make sure a pet left alone for a week is handled entirely by catch-up on the next open.

### 3.5 Background execution limits

- **Background services** (Android 8+): after the app leaves the foreground it has "a window of several minutes" to use services; then the system stops them as if `stopSelf()` was called **[OFFICIAL]**.
- **Foreground services can't be started from the background** (target API 31+), except for listed exemptions. Exemptions include: just left a visible activity, user tapped a notification/widget, an **exact alarm** fired for a user-requested action, boot/time-zone/time-changed broadcasts, and battery optimisation turned off for the app **[OFFICIAL]**. FGS types that need while-in-use permissions (camera, mic, location, body sensors) can't be *created* from the background at all, unless a background permission is held **[OFFICIAL]**.
- **Cached processes are frozen.** Since Android 14 (Wear OS 5), context-registered broadcasts are queued while an app is cached **[OFFICIAL]**. From Android 17 QPR2 (Wear OS 7.1), self-broadcasts don't raise importance or unfreeze the process, and are lost if the process dies **[OFFICIAL]**. Broadcasts sent through a `PendingIntent` on our behalf (for example an `AlarmManager` alarm firing our receiver) are explicitly **not** affected, so the alarm design in §5.3 keeps working **[OFFICIAL]**.
- **Battery Saver** (OEM-defined, AOSP baseline since Android 9): apps go into App Standby more aggressively. Background execution limits apply to all apps. Location may be off with the screen off. **Background apps get no network** **[OFFICIAL]**. Read it with `PowerManager.isPowerSaveMode()` and react to `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`.

### 3.6 "Aggressive killing" on watches: what is documented

- **Swipe-to-dismiss**: "When the user swipe-dismisses an app, the system sometimes waits a few minutes before it kills the app's process." **[OFFICIAL]**
- **Return to watch face** after timeout #2 sends the activity to the background. It becomes a **cached** process that "can be killed by the system at any time"; "apps should cease all work while in the cached state" **[OFFICIAL]**.
- **Samsung**: "When a Galaxy Watch screen turns off, the system enters a low-power state to preserve battery." Background threads may slow or be suspended, standard sensor listeners stop receiving data, and Samsung says a foreground service prevents the watch from pausing the app after **60 seconds** of screen-off time **[OFFICIAL]** (Samsung Developer blog, 23 Apr 2026). That blog shows a raw `SensorManager` + FGS + wake-lock approach. Google's own guidance prefers Health Services over raw sensors (§5.6). Treat the Samsung blog as evidence of *behaviour*, not as the pattern to copy **[INFERENCE]**.
- **RAM pressure**: the low memory killer daemon (`lmkd`) kills by `oom_score_adj`, cached processes first (§8.2) **[OFFICIAL]**.

**Bottom line** **[INFERENCE]**: assume our process is dead whenever the pet screen is not visible. Every entry point must start from disk: activity, tile, complication, alarm receiver, Data Layer listener.

### 3.7 User-facing power-saving modes

| Mode | What it does (as documented) | Tag |
|---|---|---|
| Android/Wear OS **Battery Saver** | AOSP baseline in §3.5. Exact restrictions are OEM-defined | [OFFICIAL] |
| Samsung **Power saving mode** (Galaxy Watch) | "Reduces battery consumption by disabling certain features and limiting system performance." **Disabled:** Wi-Fi, Always On Display, wake-up gesture. **Limited:** CPU performance, background network use, location services, sync frequency, brightness, screen timeout. Older Samsung pages also mention a grayscale home screen and only calls/messages/notifications staying on | [OFFICIAL] (Samsung support; page written for Watch7/Ultra, older pages for earlier models) |
| Samsung **Watch only** mode | Turns the watch into a time-only display; apps don't run | [SECONDARY] (How-To Geek, Verizon) |
| Samsung **Limit health features** (on by default on newer models) | Turns off background HR monitoring, workout auto-detection, HR alerts, some sleep tracking | [OFFICIAL] (Samsung support) |
| Bedtime / Theater mode (Wear OS) | AOD and wake gestures off; `KEYCODE_SLEEP` won't enter ambient in theater mode | [OFFICIAL] (always-on debugging note) |

**Pet relevance** **[INFERENCE]**: in Power saving mode, AOD is off (no ambient pet) and background network is limited (phone sync waits). Notifications from alarms should still arrive. Detect `isPowerSaveMode()` and switch off cosmetic costs: LCD ghosting fades, idle walk frequency.

### 3.8 What costs power on a watch (Google's table)

| Event | Impact | Mitigation | Tag |
|---|---|---|---|
| Network access (LTE and Wi-Fi) | **Very high** | Defer non-essential network access until charging | [OFFICIAL] |
| Screen on / interactive mode | High | Don't encourage keeping the screen on; support ambient | [OFFICIAL] |
| GPS | High | Wait until the user asks | [OFFICIAL] |
| High CPU usage | High | Consume flows safely in Compose (lifecycle-aware) | [OFFICIAL] |
| Heart-rate sensor | Medium | Use Health Services callbacks (batched) | [OFFICIAL] |
| Bluetooth to another device | Medium | Keep sessions short | [OFFICIAL] |
| Holding a wake lock | Medium | Avoid manual wake locks; use WorkManager | [OFFICIAL] |

---

## 4. Ambient mode / always-on in practice

### 4.1 Compose (recommended): `LocalAmbientModeManager`

Added in `androidx.wear.compose:compose-foundation` 1.6.0 (25 Mar 2026). The official snippet, condensed **[OFFICIAL]**:

```kotlin
// Provide once, at the top of setContent { } in the host Activity.
val ambientModeManager = rememberAmbientModeManager()
CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
    PetApp()
}

@Composable
fun PetScreen(state: PetUiState) {
    val manager = LocalAmbientModeManager.current
    val ambient = manager?.currentAmbientMode as? AmbientMode.Ambient   // null when interactive

    // Called roughly once per minute while in ambient. Update the clock/pet pose here.
    manager?.AmbientTickEffect { /* e.g. recompute pet state from elapsed time */ }

    if (ambient != null) {
        AmbientPet(
            state = state,
            lowBit = ambient.isLowBitAmbientSupported,        // no anti-aliasing, no gradients
            burnIn = ambient.isBurnInProtectionRequired,      // no solid white blocks, keep 10 px margin
        )
    } else {
        InteractivePet(state)   // full LCD rendering with animation
    }
}
```

- `AmbientMode` is **non-exhaustive** (changed during 1.6.0 development), so always keep an `else` branch **[RELEASE-NOTES]**.
- `AmbientModeManager.withAmbientTick { }` is the suspending variant for a `LaunchedEffect` loop **[OFFICIAL]**.
- `TimeText` (inside `ScreenScaffold`) is ambient-aware and updates once a minute by itself **[OFFICIAL]**.

### 4.2 Views / non-Compose: `AmbientLifecycleObserver`

Still current in `androidx.wear:wear` 1.4.0. The Health Services exercise guide still names it **[OFFICIAL]**:

```kotlin
class PetActivity : ComponentActivity() {
    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            // ambientDetails.burnInProtectionRequired / deviceHasLowBitAmbient
        }
        override fun onUpdateAmbient() { /* ~once per minute */ }
        override fun onExitAmbient() { /* restore interactive UI */ }
    }
    private val ambientObserver = AmbientLifecycleObserver(this, ambientCallback)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
    }
}
```

The factory-call style `AmbientLifecycleObserver(activity, callback)` comes from the 1.3.0 release notes ("an instance can be obtained by calling AmbientLifecycleObserver(...)"); `AmbientLifecycleObserver` itself is an interface extending `DefaultLifecycleObserver`, with `isAmbient()` **[RELEASE-NOTES]** / **[OFFICIAL]**. The `AmbientDetails` properties are confirmed by the API reference: `burnInProtectionRequired` (`getBurnInProtectionRequired()`) and `deviceHasLowBitAmbient` (`getDeviceHasLowBitAmbient()`) **[OFFICIAL]**.

Note one wording conflict: the View-API `AmbientDetails` reference still says that with burn-in protection "views must be shifted around periodically", while the current always-on guide (Compose) says the **system** shifts content and apps should **not** shift UI themselves **[OFFICIAL]** (both). For a Compose app, follow the always-on guide.

### 4.3 Official ambient design rules **[OFFICIAL]**

- Keep **at least 85 % of the screen black** (on-pixel ratio ≤15 %). Show only critical information. Use **outlines instead of solid fills**. No large colour blocks or decorative backgrounds.
- `AmbientTickEffect` fires only about **once per minute**. Replace fast-changing values with **static placeholders (`--`)** instead of showing stale numbers. **Pause or remove all animations**, including marquee text and animated progress.
- Keep the **layout consistent** between interactive and ambient, so elements don't jump. Buttons may remain visible because modern devices accept touch in ambient. **Always show the current time.**
- **Be context-aware.** If the user was on a settings screen, show a more relevant screen in ambient. For us, that's the pet.
- **Low-bit ambient**: disable anti-aliasing and avoid gradients. **Burn-in protection**: don't shift content yourself (the system shifts it), avoid solid white areas, and keep critical UI **≥10 px from the edge**.
- **Never** use `Modifier.keepScreenOn` (it acts as a wake lock) except in rare cases. It "severely impacts battery life".
- Watch-face-specific quality rule WO-P7 (≤15 % average lit pixels in AoD) is the same idea for watch faces.

Testing **[OFFICIAL]**:

```bash
adb shell input keyevent KEYCODE_SLEEP    # enter ambient (AOD must be enabled in settings)
adb shell input keyevent KEYCODE_WAKEUP   # back to interactive
```

Also test with **Always-on display turned off** in system settings. The screen must then go off within the timeout. If it doesn't, something holds a screen-on lock **[OFFICIAL]**.

### 4.4 Keeping the app visible: Ongoing Activity and Live Updates (not for the pet)

- Use an Ongoing Activity or Live Update only for experiences "likely to last longer than one minute" that are **actually ongoing**: workouts, timers, navigation, rideshare, long recordings. App quality **WO-V4** requires one in those cases **[OFFICIAL]**.
- **Inappropriate uses** listed by Google include "promotions, the status of an updating app, and upcoming calendar events" **[OFFICIAL]**. "The pet exists" is a permanent state, not a task. So **no Ongoing Activity / FGS for the pet** **[INFERENCE]**. A tile, widget or complication is the right surface for persistent glanceable presence.
- Live Updates (Wear OS 7) use the phone APIs (`ProgressStyle`, chronometer, `setShortCriticalText`). On Wear OS, `MetricStyle` isn't supported. Bridged Live Updates aren't guaranteed (OEM config), and "frequent updates may cause data to be hidden in order to conserve battery". To count time, use the chronometer/`when` fields instead of re-posting **[OFFICIAL]**.

Minimal Ongoing Activity (Wear OS ≤6) for reference **[OFFICIAL]**:

```kotlin
val ongoing = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, notificationBuilder)
    .setStaticIcon(R.drawable.ic_pet)            // required (or falls back to the notification small icon)
    .setTouchIntent(pendingIntent)               // required (or notification content intent)
    .setStatus(Status.Builder().addTemplate("#t#").addPart("t", Status.TextPart("Minigame")).build())
    .build()
ongoing.apply(applicationContext)
startForeground(NOTIFICATION_ID, notificationBuilder.build())
```

---

## 5. Background and periodic work on the watch

### 5.1 Decision table

| Need | Use | Avoid | Tag |
|---|---|---|---|
| Deferrable, guaranteed work (sync, backup, DB cleanup) | **WorkManager** with constraints (charging, unmetered network) | Persistent services, manual wake locks | [OFFICIAL] |
| Something must happen **at a specific time** (user-visible reminder) | **AlarmManager**: inexact by default; exact only if core functionality needs it | `Handler.postDelayed` (uptime-based, dies with the process) | [OFFICIAL] |
| Time-critical alarm in Doze | `setExactAndAllowWhileIdle()` (needs exact-alarm permission) or `setAndAllowWhileIdle()` (inexact); max once per 9 min per app | Repeating exact alarms | [OFFICIAL] |
| User-initiated, user-visible long task (workout, recording) | **Foreground service** with correct type + Ongoing Activity / Live Update | FGS "to stay alive" | [OFFICIAL] |
| Health / activity data all day | **Health Services `PassiveMonitoringClient`** (batched) | Raw `SensorManager` listeners in a service | [OFFICIAL] |
| Glanceable status | Tile / widget / complication with timelines, push updates, long freshness | Polling every few minutes | [OFFICIAL] |
| Server → watch event | FCM `RemoteNotification` / `BackgroundSync` | Own persistent socket | [OFFICIAL] |
| Phone ↔ watch | Data Layer, state changes only, `CapabilityClient` for presence | Periodic ping messages | [OFFICIAL] |

### 5.2 WorkManager

- Uses JobScheduler underneath, so it is subject to Doze deferral and bucket quotas (§3.3–3.4). The system holds a wake lock for you while a worker runs. That is one of the *acceptable* wake-lock cases on Wear **[OFFICIAL]**.
- `PeriodicWorkRequest` minimum interval is **15 minutes** (`MIN_PERIODIC_INTERVAL_MILLIS`), with an optional flex window. Constraints can delay or **skip** a periodic run **[OFFICIAL]**.
- Constraints: `NetworkType` (e.g. `UNMETERED` = Wi-Fi), `BatteryNotLow`, `RequiresCharging`, `DeviceIdle`, `StorageNotLow` **[OFFICIAL]**.
- Inspect with Android Studio's **Background Task Inspector** (View → Tool Windows → App Inspection) or `adb shell dumpsys jobscheduler` **[OFFICIAL]**.

```kotlin
// Nightly maintenance: compact history DB, push a backup snapshot to the phone. Only when charging.
val constraints = Constraints.Builder()
    .setRequiresCharging(true)
    .setRequiresBatteryNotLow(true)
    .build()

val request = PeriodicWorkRequestBuilder<PetMaintenanceWorker>(1, TimeUnit.DAYS)
    .setConstraints(constraints)
    .build()

WorkManager.getInstance(context)
    .enqueueUniquePeriodicWork("pet-maintenance", ExistingPeriodicWorkPolicy.KEEP, request)
```

```kotlin
// build.gradle.kts (wear module)
// Since WorkManager 2.9.0, CoroutineWorker and the Kotlin helpers live in work-runtime;
// work-runtime-ktx is an empty artifact kept only for compatibility.
dependencies { implementation("androidx.work:work-runtime:2.12.0") }
```

WorkManager 2.12.0 raised its `minSdk` to 24 (no issue on Wear OS 3+, API 30+) **[RELEASE-NOTES]**.

WorkManager is **not** a minute-level timer. It can't drive the pet's minute ticks, and doesn't need to (§7).

### 5.3 AlarmManager: inexact vs exact, and the permissions

**Inexact alarms** (default; no permission) **[OFFICIAL]**:

- `set()`, `setInexactRepeating()`, `setAndAllowWhileIdle()`: never fire *before* the trigger time. On Android 12+ they fire **within one hour after it**, unless battery saving (Battery Saver, Doze) is in effect.
- `setWindow()`: delivered inside the window, but on target 31+ windows **shorter than 10 minutes are typically clipped to 600 000 ms**.
- Repeating alarms have been inexact since API 19. Prefer `ELAPSED_REALTIME*` over clock-based (RTC) alarms where possible. Add jitter to any alarm that hits a server.

**Exact alarms** **[OFFICIAL]**:

| API | Behaviour |
|---|---|
| `setExact()` | Nearly precise, unless battery-saving measures are in effect (deferred in Doze) |
| `setExactAndAllowWhileIdle()` | Nearly precise **even in Doze** (while-idle rate limits apply) |
| `setAlarmClock()` | Never adjusted; the system leaves low-power modes for it. Shows as the user's next alarm. For real alarm clocks |

| Permission | Granted | Revocable | For |
|---|---|---|---|
| `SCHEDULE_EXACT_ALARM` | **By the user** ("Alarms & reminders" special access). **Not pre-granted** to fresh installs of apps targeting 33+. Denied after backup/restore onto Android 14 | Yes, by user and system. Revocation **kills the app and cancels all exact alarms** | Any user-facing feature that needs precise timing |
| `USE_EXACT_ALARM` | Automatically | No | **Limited use cases** (alarm clock, calendar) under a **Google Play policy**. Grants restricted-bucket exemption |

- Check with `canScheduleExactAlarms()` before setting. Listen for `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` and reschedule. Send the user to `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` after explaining why **[OFFICIAL]**.
- Exact alarms set with an `OnAlarmListener` don't need the permission, but they only work while our process is alive, which on a watch is rarely **[OFFICIAL]** + **[INFERENCE]**.
- Exact alarms count as critical. They are **exempt from FGS background-start restrictions** for a user-requested action **[OFFICIAL]**.
- **Alarms don't survive reboot.** Reschedule from a `BOOT_COMPLETED` receiver **[OFFICIAL]**. Also reschedule on `MY_PACKAGE_REPLACED` and on time/time-zone changes **[INFERENCE]**.

Pattern for our "next call" reminder **[INFERENCE]** (APIs are [OFFICIAL]):

```kotlin
fun schedulePetReminder(context: Context, triggerInMillis: Long) {
    val am = context.getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getBroadcast(
        context, REQ_PET_CALL,
        Intent(context, PetAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    // Elapsed-realtime based: immune to the user changing the wall clock.
    val at = SystemClock.elapsedRealtime() + triggerInMillis
    if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
    } else {
        // Fallback: fires in Doze, but may be up to ~1 h late. The game must tolerate it (§7.3).
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
    }
}
```

```xml
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<application>
    <receiver android:name=".alarm.PetAlarmReceiver" android:exported="false" />
    <receiver android:name=".alarm.BootReceiver" android:exported="false">
        <intent-filter>
            <action android:name="android.intent.action.BOOT_COMPLETED" />
            <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            <action android:name="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" />
        </intent-filter>
    </receiver>
</application>
```

In `PetAlarmReceiver.onReceive()`, do only quick work: load state, run catch-up, post the notification, schedule the next alarm. Use `goAsync()` for the disk I/O; a receiver has about 10 s. For anything longer, enqueue an expedited `OneTimeWorkRequest` **[OFFICIAL]** (alarm docs: "schedule it using WorkManager or JobScheduler from your alarm's BroadcastReceiver") / **[INFERENCE]** (`goAsync` detail).

Notifications are **off by default** for new installs on Wear OS 4+. Request `POST_NOTIFICATIONS` and check `NotificationManager.areNotificationsEnabled()`, or the alert "silently fails" **[OFFICIAL]**.

### 5.4 Foreground services and wake locks

- Target 34+: every FGS needs a **type** **[OFFICIAL]**. Wear OS 5 requires **`health`** (plus `location` if GPS) for `ExerciseClient` workouts **[OFFICIAL]**. The `health` type needs `FOREGROUND_SERVICE_HEALTH` and either `HIGH_SAMPLING_RATE_SENSORS` or a granted runtime permission (`READ_HEART_RATE`, `ACTIVITY_RECOGNITION`, ...). Body-sensor permissions are while-in-use, so a health FGS **can't be created from the background** without `READ_HEALTH_DATA_IN_BACKGROUND` (API 36) **[OFFICIAL]**.
- Some types have **time limits**: `dataSync` and `mediaProcessing` get about **6 h per 24 h**; `shortService` has a short timeout. `Service.onTimeout(int, int)` is called on Android 15+; you then have seconds to stop or you get an ANR **[OFFICIAL]**.
- Since Android 16, jobs started while an FGS runs no longer get unlimited quota **[OFFICIAL]**.
- Wear OS 7 (target 37): background audio requires an FGS that is not `SHORT_SERVICE`, typically with while-in-use capability **[OFFICIAL]**. Relevant only if we ever play pet sounds from the background. We shouldn't.
- **Wake locks:** "In most cases, avoid any operations that prevent your app from sleeping." Acceptable on Wear: background media playback, and WorkManager/JobScheduler (the system holds the lock). Even long workouts don't need one; use the sensor callbacks' awake time **[OFFICIAL]**. Android vitals flags partial wake locks as **excessive** when they total **≥2 h in 24 h** (background/FGS only) **[OFFICIAL]**.

### 5.5 Health Services and sensor batching

- Prefer Health Services over `SensorManager`: it "intelligently batches data to improve battery performance" **[OFFICIAL]**.
- **`PassiveMonitoringClient`** for all-day data: steps, HR, daily goals such as `DataType.STEPS_DAILY ≥ 10 000`, and user activity state (asleep/awake, with `ACTIVITY_RECOGNITION`). Background delivery goes through a `PassiveListenerService` (bound only by Health Services via `com.google.android.wearable.healthservices.permission.PASSIVE_DATA_BINDING`) and **arrives in batches**. Order events by their own timestamps, not arrival time **[OFFICIAL]**.
- **`ExerciseClient`**: in ambient, Health Services batches workout data, so don't update the display with stale numbers. Verify the app doesn't wake "more frequently than every minute or two" for `ExerciseUpdate`s **[OFFICIAL]**. `BatchingMode.HEART_RATE_5_SECONDS` exists for real-time HR on another screen, and "significantly increases power consumption" **[OFFICIAL]**.
- Check sensor (un)registration with `adb shell dumpsys sensorservice` after swipe-dismiss and after a palm-cover screen-off **[OFFICIAL]**.

```xml
<service
    android:name=".health.StepsPassiveService"
    android:exported="true"
    android:permission="com.google.android.wearable.healthservices.permission.PASSIVE_DATA_BINDING" />
```

**Pet relevance** **[INFERENCE]**: the original P1 toy has no sensors, so the faithful game needs none. If we ever add an optional "walk your pet" mechanic, use a **passive daily step goal**. The system then wakes us once when the goal is reached. Don't stream steps.

### 5.6 Tiles, Wear Widgets and complications: update limits

**Tiles** **[OFFICIAL]**:

- All tiles have a **timeline** of `TimelineEntry`s, each with an optional validity `TimeInterval`. The renderer switches entries at the right time **without calling the app**. Overlapping entries resolve to the one with the shortest remaining validity. A fallback entry has no validity.
- `Tile.Builder.setFreshnessIntervalMillis(ms)`: the system calls `onTileRequest()` shortly after the interval ends. With no interval it **never** calls it on its own. Battery guidance: **disable automatic refresh, or refresh every ≥2 hours**.
- `TileService.getUpdater(context).requestUpdate(MyTileService::class.java)` after an app-side change. `requestUpdate(cls, tileId)` ("Tile ID in Updates", listed in the Tiles 1.6.0 release notes; the API reference marks it "Added in 1.6.2") ignores the id on API ≤36, where it behaves like the plain call.
- `TileService` callbacks (`onTileRequest`, `onTileResourcesRequest`, ...) are `@MainThread` and return a `ListenableFuture`, so return quickly and do heavy work off the main thread. We found **no documented time limit** for a tile response; the "10 s" figure sometimes quoted is not in the current docs **[OFFICIAL]** (annotation) / **[INFERENCE]** (no limit found).
- **Tiles 1.6 adds `Material3TileService`**, a Kotlin-first base class with a single `suspend fun MaterialScope.tileResponse(requestParams): Tile` that returns layout and resources together. Google's Material 3 tiles guide recommends extending it instead of the lower-level `TileService`, which removes the need to bridge coroutines to `ListenableFuture` yourself **[OFFICIAL]** / **[RELEASE-NOTES]**.
- **Don't schedule work for a tile when the user isn't interacting with it.** Use offline-first data. **Share one database** between app, tiles and complications.
- For expensive syncs: schedule the sync, wait 1–2 s, then show either fresh data or the cached value.
- Platform data (steps, HR, time) can be bound with **dynamic expressions** (Tiles 1.2+/ProtoLayout), so the system updates them without your code.

**Wear Widgets** (Wear OS 7) **[OFFICIAL]**: `GlanceWearWidgetService`; update with `triggerUpdateAll(context)` / `triggerUpdate(context, id)`. Recommended setup for apps with an existing tile: keep **both** services, linked through the widget's `group` attribute. **Galaxy Watch on Wear OS 7 uses the widget**; Wear OS 3–6 and devices without partial-height support use the tile. Libraries are alpha (`glance-wear` 1.0.0-alpha24). We found no published update-rate limits for widgets yet. Assume tile rules apply **[INFERENCE]**.

**Complications (data sources)** **[OFFICIAL]**:

- `UPDATE_PERIOD_SECONDS` meta-data: `0` (push-only) or **≥300 s**. Updates arrive less often in ambient or off-wrist.
- Push with `ComplicationDataSourceUpdateRequester.requestUpdate()`, **no more than every 5 minutes on average**.
- For time-relative text, use **`TimeDifferenceComplicationText` / `TimeFormatComplicationText`** instead of per-minute updates.
- `SuspendingTimelineComplicationDataSourceService` returns a `ComplicationDataTimeline` of future values, so the watch face switches values without polling.
- Wear OS 4+: some fields accept **dynamic values**, such as `GoalProgressComplicationData` dynamic value and `DynamicComplicationText`. These are evaluated by the platform without our process.

```xml
<service android:name=".complication.PetComplicationService"
    android:exported="true"
    android:permission="com.google.android.wearable.permission.BIND_COMPLICATION_PROVIDER">
    <intent-filter>
        <action android:name="android.support.wearable.complications.ACTION_COMPLICATION_UPDATE_REQUEST" />
    </intent-filter>
    <meta-data android:name="android.support.wearable.complications.SUPPORTED_TYPES"
        android:value="SHORT_TEXT,RANGED_VALUE,SMALL_IMAGE" />
    <meta-data android:name="android.support.wearable.complications.UPDATE_PERIOD_SECONDS"
        android:value="0" />  <!-- push-only: we update on state change + timeline -->
</service>
```

### 5.7 Network on the watch: Bluetooth proxy vs Wi-Fi vs LTE

- With a Bluetooth connection to the phone, the watch's traffic is **"generally proxied through the phone"**. Without the phone, the watch uses Wi-Fi or cellular. The platform picks the default network "balancing long battery life and network bandwidth" **[OFFICIAL]**.
- High-bandwidth needs (big downloads, streaming) must **request** Wi-Fi via `ConnectivityManager.requestNetwork(... TRANSPORT_WIFI ...)`. Radios may be off to save power, so acquisition isn't instant, and `onAvailable` may never come. **Release the callback** (`bindProcessToNetwork(null)` + `unregisterNetworkCallback`) as soon as possible, because the device stays on Wi-Fi while it is held **[OFFICIAL]**.
- `android.webkit` (incl. `CookieManager`) isn't available. Use **WorkManager** for async requests and polling **[OFFICIAL]**.
- Don't use the Data Layer to reach the internet **[OFFICIAL]**.
- Relative cost **[INFERENCE]**: radio power is generally lowest when riding the existing BT link (the phone does the internet part), higher for Wi-Fi bring-up, and highest for LTE (R925). The official table only says "network access, including LTE and Wi-Fi: very high". **For us, the watch app needs no internet at all.**

### 5.8 Data Layer (phone companion) power rules **[OFFICIAL]**

- "Each transmission uses some power", and the receiving app must **wake up**. Be conservative.
- Register `WearableListenerService` only once the app is active. **Don't ping** the other side to check availability. Use **`CapabilityClient`**, or send only when state changes.
- Send **state changes**, not rapid updates, and only ones that change the UI. Let the receiver compute locally. For example, send "pet hatched at T", not a per-minute heartbeat.
- `DataItem`s are **non-urgent by default**. The system "might delay up to 30 minutes" (usually a few minutes). `PutDataRequest.setUrgent()` only when a delay would hurt the UX.
- Consider deferring non-essential sync to a **WorkManager job while charging**.
- Inspect: `adb shell dumpsys activity service WearableService` (RpcService = `MessageClient` paths, DataService = `DataClient` writes).
- Not power, but critical: phone and watch apps must share the **same package name and signing key** (WO-G7) or nothing is delivered (see file 22).

---

## 6. Official best practices, quality requirements and vitals

### 6.1 The Wear OS "Conserve power" checklist **[OFFICIAL]**

1. Design for **short interactions**; don't port the phone app.
2. Let the **phone do heavy lifting**; send the watch only changes.
3. **Defer** sync and DB maintenance until **charging** (+ Wi-Fi for prefetch).
4. **Minimise screen-on time**: no screen-on locks, support ambient.
5. **Animations**: brief transitions only. "Avoid long-running animations and loops. If a loop is required, add a pause between loops that's at least as long as the animation itself."
6. **CPU**: keep usage short and **batch** related operations so the process stays idle longer.
7. **No manual wake locks** except media/WorkManager cases.
8. Check behaviour at key transitions: **screen off/ambient** and **swipe-dismiss**. Nothing should keep running.
9. **Jobs**: not too frequent, not too long; check frequency and total duration.
10. **Sensors**: Health Services; verify unregistration.
11. **Data Layer**: conservative, state changes, `CapabilityClient`.
12. **Tiles/complications**: refresh ≥2 h or never automatically, push via FCM/jobs, offline-first, one shared DB.

The **kids** guidance is relevant to a game. Design for offline play. Minimise internet/GPS tasks. **Limit active gameplay time per day.** Don't use direct sensor tracking. No long-running animations. Don't encourage keeping the screen on **[OFFICIAL]**.

### 6.2 App-quality items and vitals that touch power or memory

| ID / metric | Requirement | Tag |
|---|---|---|
| **WO-V4** | Long-running operations must use `OngoingActivity` or a Live Update | [OFFICIAL] |
| **WO-V5** | Preserve app state when leaving the foreground; restore it if resumed within minutes | [OFFICIAL] |
| **WO-V13** | **Black background** for all apps and tiles | [OFFICIAL] |
| **WO-V15** | Show a 48×48 dp app icon on a black background during app startup; the splash icon must match the launcher icon | [OFFICIAL] |
| WO-P7 / WO-P8 (watch faces only) | AoD ≤15 % lit pixels; assets ≤10 MB ambient / ≤100 MB interactive | [OFFICIAL] |
| Play vitals, watch faces | "Excessive battery usage" = >4.44 %/h when not charging and no apps in use; aim for **<3.2 %/h for 80 % of sessions** and **<1 % excessive battery usage overall**. Contributing factors: excessive CPU = ≥90 s CPU per hour; excessive wake locks = ≥18.5 s per hour | [OFFICIAL] |
| Play vitals, all apps | Excessive partial wake locks: all partial wake locks together ≥2 h per 24 h while in background/FGS (audio, location and user-initiated job wake locks exempt). If this happens in more than 5 % of sessions over 28 days, it can affect the app's visibility on Play | [OFFICIAL] |
| Play vitals, memory | LMK rate above 1 % "indicates a critical need for immediate action". Bitmap memory "bad behaviour" thresholds: 200 MB for user-perceived services and background, 400 MB when cached | [OFFICIAL] |

We're not a watch face, but the watch-face numbers are the only published per-hour budget on Wear. Use them as a sanity bar for our own background footprint **[INFERENCE]**.

### 6.3 Power measurement commands **[OFFICIAL]**

```bash
adb shell dumpsys batterystats --reset          # start a clean measurement window
# ...use the app / leave the watch idle for an hour, unplugged...
adb shell dumpsys batterystats --charged <pkg>  # per-app wake locks, jobs, alarms, CPU
adb shell dumpsys jobscheduler | grep -A20 <pkg>
adb shell dumpsys alarm | grep -B2 -A8 <pkg>    # pending alarms and their history
adb shell dumpsys sensorservice                 # active sensor registrations and batching
adb shell dumpsys activity service WearableService
```

`--reset`, `--charged` and `dumpsys alarm` are standard `dumpsys` usage. The Wear power page names `batterystats`, `jobscheduler`, `sensorservice` and `WearableService` **[OFFICIAL]** / **[INFERENCE]**. Also use the **Background Task Inspector**, **Perfetto** system traces with custom trace sections around "catch-up", "render frame" and "sync", and the **Power Profiler**. Note that the Power Profiler's ODPM rail data exists **only on Pixel 6+ devices**, so it won't show rails for a Galaxy Watch **[OFFICIAL]**.

---

## 7. Applying this to a virtual pet that "lives" in real time

### 7.1 The core principle: never run to simulate, always recompute

The original toy runs its CPU continuously. A watch app **must not**. Doze, buckets, cached-process freezing and LMK all fight a long-running process (§3), and Google explicitly discourages services, wake locks and loops (§6.1) **[OFFICIAL]**. The good news: our spec already makes the pet a **pure function of (saved state, elapsed real time)**. `settle()`/catch-up replays elapsed minutes one by one, and "live loop = same code" (`10-implementation-spec.md` §3.6) **[INFERENCE]**.

So every entry point does the same three steps **[INFERENCE]**:

1. Load `PetState` (with `lastProcessedEpochMs`) from disk.
2. Run catch-up to *now*.
3. Present, persist if anything changed, and reschedule the next reminder.

| Entry point | Triggered by | What it does | Cost |
|---|---|---|---|
| `Activity.onStart` / pet screen visible | User | Catch-up, then live loop (§7.2) | Interactive; the user is looking |
| `AmbientTickEffect` (~1/min) | System, only while our app is the ambient app | Catch-up to now, redraw one static ambient frame | Tiny |
| `TileService.onTileRequest` (or `Material3TileService.tileResponse`) / widget update | System (user swipes to the tile) or our `requestUpdate` | Catch-up on a copy; build a **timeline** for the next hours (§7.4) | Short; callback on the main thread, no documented time limit |
| Complication request | System (≥300 s or push) | Same as tile, smaller payload | Short |
| `PetAlarmReceiver` | Our alarm (§7.3) | Catch-up, post the "call" notification, persist, schedule the next alarm | Short |
| `BootReceiver` | Reboot / app update / exact-alarm grant | Reschedule alarms only | Tiny |
| `WearableListenerService` | Phone sent a change (rare) | Apply, persist, reschedule | Short |

**Catch-up cost** **[INFERENCE]**: one simulated minute is a few dozen integer operations, so a whole week offline (10 080 minutes) is ~10⁵–10⁶ simple operations. That is on the order of milliseconds even on a 1.18 GHz A55. Run it on `Dispatchers.Default`, not on the main thread. Keep the splash/first frame until it is done so the user never sees a stale pet. Add a micro-benchmark for the 7-day case to the test suite.

**Clock source** **[OFFICIAL]** + **[INFERENCE]**: the spec already says to use `SystemClock.elapsedRealtime()` deltas while the process is alive and the epoch delta (clamped ≥0) across process death. Alarms should use `ELAPSED_REALTIME_WAKEUP`, which the alarm docs prefer over clock-based alarms.

### 7.2 Foreground (interactive) and ambient behaviour

- **Interactive**: run the minute tick and the 36.57 Hz "PT tick" animation model from the spec. Request frames (`withFrameNanos`) only while something actually moves or fades. The spec already says "stop requesting frames when static". The official loop rule (pause ≥ animation length between loops) suggests the idle walk should **rest between steps/bursts** instead of animating continuously **[OFFICIAL]** + **[INFERENCE]**.
- **Ambient** (`LocalAmbientModeManager` reports `AmbientMode.Ambient`): **stop the PT-tick animation entirely**. Render one static frame per `AmbientTickEffect` call, which is ~once a minute and not exactly on the minute, so catch up by elapsed time rather than counting ticks. Use the ambient look of §7.5 **[OFFICIAL]** + **[INFERENCE]**.
- **Collection of flows**: `collectAsStateWithLifecycle()` stops when the lifecycle drops below STARTED. Use it for everything, but remember it does **not** stop in Wear OS 6 ambient (activity stays RESUMED, §3.2). Gate expensive producers on the ambient state too **[SECONDARY]** (Android Developers Medium, linked from the official power page) + **[INFERENCE]**.
- **Leaving**: after timeout #2 or swipe-dismiss, we're backgrounded or killed. Persist in `onStop` **and** after every player action. Don't rely on `onDestroy` **[OFFICIAL]** (WO-V5) + **[INFERENCE]**.
- **Battery Saver**: when `PowerManager.isPowerSaveMode()` is true, turn off ghosting fades and lower the idle-walk rate **[INFERENCE]**.

### 7.3 Reminders ("the beep") without a running app

Spec §3.6 defines it. After each catch-up or action, simulate forward *without input* on a copy to find the next **CALL** event, then schedule one alarm for it. This is the only background wake-up the pet needs **[INFERENCE]**.

The timing problem **[OFFICIAL]** numbers + **[INFERENCE]** conclusion:

| Mechanism | Lateness on a dozing watch | Hits the 14-minute care window (spec G08)? |
|---|---|---|
| `setExactAndAllowWhileIdle` + `SCHEDULE_EXACT_ALARM` granted | ~on time (while-idle rate limits: ≥9 min apart per app, ≤7/h in Doze, bucket caps) | **Yes** |
| `setAndAllowWhileIdle` (no permission) | Up to ~1 h after the trigger on Android 12+ | **Often no** |
| `setWindow(…, 10 min)` | Window ≥10 min, and **deferred in Doze** | Unreliable |
| WorkManager | Doze-deferred, ≥15 min periodic | No |
| `setAlarmClock` | On time | Yes, but it is meant for alarm clocks: it shows as the user's next alarm. Inappropriate **[INFERENCE]** |

Options:

1. **Faithful mode (default)**: explain the reminders on first run, then deep-link to "Alarms & reminders" (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`) to get `SCHEDULE_EXACT_ALARM`. Handle revocation (`canScheduleExactAlarms()`, state-changed broadcast). Calls are rare, at most a few per waking hour, and none while the pet sleeps. That keeps us well under the while-idle limits **[INFERENCE]**.
2. **Fallback when not granted**: inexact `setAndAllowWhileIdle`, plus an in-game "forgiving reminders" setting. With it, a care window that started while the app could not notify on time doesn't book a care mistake. This is a game-design decision, not original behaviour; record it in the spec if adopted **[INFERENCE]**.
3. Don't use `USE_EXACT_ALARM`: a virtual pet isn't an alarm-clock or calendar app under the Play policy **[OFFICIAL]** (limited use cases) + **[INFERENCE]**.

Also: request `POST_NOTIFICATIONS` (off by default on Wear OS 4+). Use one channel for "calls" (sound per the `soundOn` setting) and post a single notification at a time (update it, don't stack). Never post a notification just to keep the app in the active bucket; Google warns against that **[OFFICIAL]**.

### 7.4 Tile, widget and complication: precompute instead of polling

Our simulation is deterministic until the player acts. So the visible state for the next hours is fully known: hunger/happy hearts dropping, poop appearing, sleep at bedtime, a call icon lighting. That fits the official **timeline** APIs exactly **[INFERENCE]** built on **[OFFICIAL]** APIs:

- **Tile**: in `onTileRequest`, catch up, then forward-simulate N hours on a copy. Emit a `TimelineEntry` with a validity `TimeInterval` each time the *tile-visible* state changes, plus a fallback entry. Set **no freshness interval** (or ≥2 h as a safety net). Call `TileService.getUpdater(ctx).requestUpdate(PetTileService::class.java)` after every player action, because actions invalidate the forecast.
- **Complication**: `UPDATE_PERIOD_SECONDS = 0`. Push `requestUpdate()` after player actions only (≤ every 5 min on average). Return a `ComplicationDataTimeline` from a `SuspendingTimelineComplicationDataSourceService` for the forecast. For "time until bedtime"-type text, use `TimeDifferenceComplicationText`.
- **Wear Widget** (Wear OS 7, Galaxy Watch): same data, rendered with Remote Compose. Ship tile + widget linked by `group` once the libraries are stable enough for us. Until then, a tile alone works on Wear OS 7 through compatibility. The single-service route needs renderer 1.6+ **[OFFICIAL]**.
- **Share the store**: app, tile and complication read the same DataStore/Room data **[OFFICIAL]**. Tile/complication requests may arrive while the activity is also running. Funnel all writes through one repository with a `Mutex` or `DataStore.updateData`, which is atomic **[INFERENCE]**.
- **Main thread, keep it short**: extend `Material3TileService` (Tiles 1.6+) and implement the `suspend` `tileResponse`, so the catch-up and forecast run in a coroutine (move the simulation itself to `Dispatchers.Default`) **[OFFICIAL]** API. With the plain `TileService`, the callbacks return `ListenableFuture`; bridge from coroutines, e.g. with `kotlinx-coroutines-guava`'s `future { }` on a service-scoped `CoroutineScope` **[INFERENCE]**. Keep the forecast to a bounded number of entries (e.g. the next 6–12 h). We didn't find a documented maximum timeline length or response-time limit **[INFERENCE]**.
- **Tile resources**: use the system font, black background (WO-V13), and small 1-bit-style images. Bump `RESOURCES_VERSION` only when images change **[OFFICIAL]** + **[INFERENCE]**.

### 7.5 Ambient and OLED-friendly rendering of the LCD look

- WO-V13 (black background) and the ambient ≤15 % lit-pixel rule clash with a full-screen light LCD "card" (spec §9.6 palettes `#C5CAB0` / `#B3B5B8`) **[OFFICIAL]** + **[INFERENCE]**. Recommendation: default **"night LCD"**, i.e. a black background with lit dots in a light ink colour. Offer the classic light card only as an interactive-mode theme, and never in ambient or tiles. Whether Play review accepts a light in-app theme is unknown (§11).
- **Ambient frame**: black background; pet and status icons as **1-bit outlines or sparse dots**; no off-dot grid, no ghosting, no paper noise, no vignette; time visible (`TimeText`). A 32×16 dot matrix scaled to ~400 px is naturally sparse, but count lit pixels in a screenshot test and keep ≤15 % **[OFFICIAL]** rule + **[INFERENCE]** method.
- **Low-bit ambient**: our 1-bit art already has no anti-aliasing or gradients. Draw dots as integer-aligned rects (spec: "Never bilinear-filter") **[INFERENCE]**.
- **Burn-in**: no large solid-white areas; keep ≥10 px margin. On a round 450 px screen the LCD area already sits well inside the edge **[OFFICIAL]** + **[INFERENCE]**.

### 7.6 Phone companion: cheap synchronisation

- The watch is the **source of truth** (the pet lives on the wrist) **[INFERENCE]**.
- Send a compact snapshot `DataItem` (state + `lastProcessedEpochMs`) **only when the player acts or a life event happens** (hatch, evolve, death). Leave it **non-urgent**; up to 30 min of delay is fine for a phone dashboard **[OFFICIAL]** + **[INFERENCE]**.
- The phone computes "now" itself by running the **same pure Kotlin core** on the snapshot plus elapsed time. That gives zero per-minute traffic and works offline. This is a strong reason to keep the simulation core in a plain JVM/Kotlin module shared by both apps **[INFERENCE]**.
- Use `CapabilityClient` to show "watch app installed/reachable". Never poll **[OFFICIAL]**.
- Backups or history export run as a WorkManager job **while charging** **[OFFICIAL]** + **[INFERENCE]**.
- Avoid duplicate alerts. If the phone app also posts notifications, they may **bridge** to the watch automatically, and bridged notifications don't need the watch's `POST_NOTIFICATIONS` **[OFFICIAL]**. Choose one source. Our choice: the watch posts the "call" locally and the phone doesn't post pet calls, or marks them local-only **[INFERENCE]**. See the companion/Data Layer research file for bridging controls.

### 7.7 Rough daily power budget for the pet (design target)

| Activity | Expected frequency | Notes | Tag |
|---|---|---|---|
| Interactive sessions | ~10–30 × a few seconds to minutes | Dominant cost; screen on. Keep frames idle when static | [INFERENCE] |
| Ambient frames | ≤1/min while our app is the ambient app | Only until timeout #2 returns to the watch face | [OFFICIAL] behaviour / [INFERENCE] |
| Alarm wake-ups | Only for CALL events: a handful per waking hour at most, none at night | Each wake-up: load, catch-up, notify, reschedule. Tens of ms of CPU | [INFERENCE] |
| Tile/complication requests | When the user views them + after actions | Timeline avoids periodic refresh | [INFERENCE] |
| Data Layer writes | On actions/life events only | Non-urgent batching | [INFERENCE] |
| WorkManager | ≤1/day while charging | Maintenance and backup | [INFERENCE] |
| Network | None on the watch | The phone handles any internet features | [INFERENCE] |
| Sensors, GPS, FGS, wake locks | None | — | [INFERENCE] |

---

## 8. Memory and performance management

### 8.1 How memory works for a Kotlin app on ART

- **Managed heap + GC.** ART tracks allocations and frees unreachable objects. The heap is **generational** (young objects collected often and cheaply). You don't control when GC runs, and a GC event during an animation can push a frame past its deadline. Heavy allocation in hot loops ("memory churn"), such as allocating inside every animation frame, triggers more and longer GC events **[OFFICIAL]**. Kotlin specifics **[INFERENCE]**: lambdas capturing state, boxing in generic collections, `String` building in draw code, and `List` copies per frame are typical churn sources. Pre-allocate the LCD frame buffers (spec: `FloatArray(512)`) once.
- **What counts.** Modified (dirty) memory stays resident. Clean mmapped files (code, resources) can be paged out. The system measures footprint as **PSS**, which shares pages proportionally. Zygote-shared framework pages are amortised **[OFFICIAL]**.
- **Hard per-app heap limit.** It depends on device RAM. Exceeding it throws `OutOfMemoryError`. Query it with `ActivityManager.getMemoryClass()` (MB). Check device state with `ActivityManager.getMemoryInfo()` (`availMem`, `threshold`, `lowMemory`) before memory-heavy work **[OFFICIAL]**.
- **`android:largeHeap="true"`**: "Most apps don't need this". It "doesn't guarantee a fixed increase in available memory". Use `getLargeMemoryClass()` to see the value **[OFFICIAL]**. **Don't use it on a 1.5 GB watch** **[INFERENCE]**.
- We haven't verified the Galaxy Watch 5 Pro's actual heap limit or `isLowRamDevice()` value. Read them on the device (§9.2).

### 8.2 Process lifecycle, LMK and what happens to us

Process importance, from most to least protected **[OFFICIAL]**:

1. **Foreground**: resumed activity, a receiver in `onReceive`, or a service executing a callback.
2. **Visible**: paused-but-visible activity, or a **foreground service**.
3. **Service**: started service. May be demoted after ~30 min.
4. **Cached**: nothing active. "The system is free to kill it." Apps "should cease all work while in the cached state".

`lmkd` kills by `oom_score_adj`. The ranges Android vitals uses: **0–199** foreground, **200–249** user-perceived services, **250–699 and 800–899** background (background services, backup, home), **700–799 and 900+** cached processes likely to be killed. If memory stays critically low it even kills score-0 (visible) processes. That looks like a crash to the user and skips state-saving callbacks **[OFFICIAL]**. Hence our rule: **persist after every action, not only in lifecycle callbacks** **[INFERENCE]**.

A cached process with a small footprint lives longer, which gives faster warm starts. "The less memory your app consumes while in the cache, the better its chances are not to be killed" **[OFFICIAL]**.

**Android 17+ (Wear OS 7+)** adds system **app memory limits** (Memory Limiter) aimed at leaks and outliers. You can detect them via `ApplicationExitInfo.getReason() == REASON_MEMORY_LIMITER` (17) on API 37.2. On 37.0/37.1 the reason is `REASON_OTHER` with `"MemoryLimiter:AnonSwap"` in the description **[OFFICIAL]**. Test commands: `am memory-limiter status|ignore|manual` **[OFFICIAL]**. A **cached** (frozen) process is not terminated by the Memory Limiter, although it stays a prime LMK candidate **[OFFICIAL]**. Not active on our Wear OS 6 watch today.

### 8.3 `onTrimMemory` / `ComponentCallbacks2`

Only two levels matter now **[OFFICIAL]**:

```kotlin
class PetActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            // UI no longer visible: drop UI-only caches (decoded sprite sheets at screen scale,
            // LCD intensity buffers, any image-loader memory cache).
            lcdRenderer.releaseCaches()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            // In the background and a kill candidate: close DB handles, drop anything
            // that can be rebuilt from disk on the next start.
        }
    }
}
```

- Since **Android 14** the other constants aren't delivered. They were **deprecated in Android 15** **[OFFICIAL]**.
- Keep UI-bound release logic in the Activity/composable layer, not in the `ViewModel`, to avoid leaking `Context` **[OFFICIAL]**.
- Application-wide: `registerComponentCallbacks()` on the `Application` **[INFERENCE]** (standard API).

### 8.4 Process death and state restoration

| | `ViewModel` | Saved state (`SavedStateHandle`, `rememberSaveable`) | Persistent storage (DataStore / Room) |
|---|---|---|---|
| Survives configuration change | Yes | Yes | Yes |
| Survives **system-initiated process death** | **No** | **Yes** | Yes |
| Survives **user dismissal / `finish()`** (swipe-to-dismiss, Recents removal, reboot) | No | **No** | **Yes** |
| Size | Memory-bound | Small primitives/strings only (Bundle) | Disk |

Table from the official saving-states guide **[OFFICIAL]**.

**For the pet** **[INFERENCE]**:

- **Game state** (`PetState`, ~100 bytes of counters per the spec's RAM map) → **DataStore** with a serializer (Proto or kotlinx.serialization) or **Room** if we also keep history. Write after every action and every catch-up that changed something. Writes are tiny, so flash wear and power are negligible at this rate.
- **UI state** (current menu, cursor) → `rememberSaveable`/`SavedStateHandle`. WO-V5 asks to restore state if the user returns "within minutes". After a full dismissal it's fine to reopen on the main pet screen.
- **DataStore**: one instance per file per process. Tiles and complications run in the app process by default, so a single repository object works. If we ever move a service to another process, use the multi-process DataStore variant **[INFERENCE]**.
- Test process death: background the app, then `adb shell am kill <pkg>`, then return through Recents **[INFERENCE]** (standard `am` command).

### 8.5 Bitmaps and images

- Bitmaps are usually the biggest objects. Decoded size = width × height × bytes per pixel and has nothing to do with the file size: ARGB_8888 = 4 bytes/pixel, so a 120 KB JPEG decoded at 2000 × 1500 takes 12,000,000 bytes (~11.4 MiB). Since Android 8.0, heap-bitmap pixels live in the native heap, so the Java GC may not reclaim them promptly **[OFFICIAL]**.
- Decode only the pixels you render. Prefer **`Bitmap.Config.HARDWARE`** for static UI. Don't blanket-force `RGB_565`. Use **one image loader per process**, sized to the window/RAM tier. Release UI bitmaps on `TRIM_MEMORY_UI_HIDDEN` **[OFFICIAL]**.
- **For us** **[INFERENCE]**: the spec's art pipeline converts 1-bit PNG sheets to **packed row bit-masks at build time**. At runtime that's a few kilobytes of `IntArray`/`ByteArray`, with no `Bitmap` objects for sprites at all. The LCD is drawn as rects on a `Canvas` (or an AGSL shader on a 32×16 intensity texture). No image-loading library needed. Launcher icon and tile images: vector drawables where possible.

### 8.6 App memory budgets (Wear OS 7.1+, optional)

Android 17 QPR2 (API 37.2) lets apps declare a **soft** resident-memory budget. When exceeded, the system **reclaims** (evicts clean pages, writes back dirty file pages, compresses heap pages to zRAM) instead of killing. A budget smaller than the working set slows the app **[OFFICIAL]**. There is a form-factor attribute, and Google's own example uses **48 MB** for watches:

```xml
<application>
    <memory-budget android:maxMb="180" />                          <!-- phone/tablet baseline -->
    <memory-budget android:maxMb="48" android:feature="watch" />   <!-- Wear OS override -->
    <memory-budget android:maxMb="24" android:state="background" android:feature="watch" />
</application>
```

- Ignored on API <37.2, so it's safe to add. Needs `compileSdk { version = release(37) { minorApiLevel = 2 } }`. Apply only to release builds, because debug builds use much more memory **[OFFICIAL]**.
- The 48 MB figure is Google's *example*, not a measured recommendation. The third (background) clause in the block above is our own illustration **[INFERENCE]**. Calibrate from `dumpsys meminfo` on a release build before adopting (§9.2).

### 8.7 App size and R8

- No Wear-specific APK-size limit was found in the current Wear packaging docs. Ordinary Play limits apply **[INFERENCE]** (absence of evidence; see §11). Size still matters on a 16 GB watch with a slow install path over Bluetooth/Wi-Fi.
- Enable **R8** with resource shrinking in release builds. It removes unused code/resources and rewrites code for runtime performance. It also reduces runtime memory (fewer classes and metadata to load) **[OFFICIAL]**:

```kotlin
// wear/build.gradle.kts
android {
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}
```

- Be careful with large external libraries on the watch. Each adds code to load and memory to hold **[OFFICIAL]** ("Be careful about using external libraries"). For DI the memory guide suggests **Hilt** (compile-time, no reflection) **[OFFICIAL]**. For an app this small, manual DI is also fine **[INFERENCE]**.

### 8.8 Startup: Baseline Profiles and Startup Profiles

- **Baseline Profiles** list the classes/methods of key journeys so ART precompiles them. This cuts startup time and jank. Jetpack Compose libraries ship their own profile rules, which are merged automatically **[OFFICIAL]**.
- **Startup Profiles** (a subset) also optimise DEX layout for startup. They increase APK size, so weigh the trade-off **[OFFICIAL]**.
- Generate them with the **`androidx.baselineprofile`** Gradle plugin and a `com.android.test` module, using `BaselineProfileRule.collect { startActivityAndWait() ... }`. Run `:app:generateBaselineProfile` **[OFFICIAL]**.
- Profiles are applied by a background dexopt job when the device is **charging and idle**. To check or force on the watch **[OFFICIAL]**:

```bash
adb shell dumpsys package dexopt | grep -A 1 com.example.retrotama   # want: status=speed-profile
adb shell cmd package bg-dexopt-job                                 # force (wait ~40 s after first launch)
```

- `androidx.profileinstaller` (1.4.1) installs the profile for sideloaded builds as well. Play delivers it via cloud profiles **[RELEASE-NOTES]** / **[INFERENCE]**.
- Quality rule WO-V15 asks for a 48×48 dp icon on black at startup, matching the launcher icon **[OFFICIAL]**. Use the `SplashScreen` API via `androidx.core:core-splashscreen` (1.2.0, 5 Nov 2025) instead of trampoline activities; the Wear Recents guide says to avoid trampolines and "create splash screens using the SplashScreen API" **[OFFICIAL]** / **[RELEASE-NOTES]**. The platform splash screen exists since Android 12, so every Wear OS 4+ watch (Android 13+) shows one **[INFERENCE]**.
- **Startup work for us** **[INFERENCE]**: no `Application.onCreate` initialisation beyond DI wiring. Run DataStore read + catch-up asynchronously and hold the splash until ready (`setKeepOnScreenCondition`). Avoid App Startup initializers for unused libraries.

### 8.9 Compose performance on Wear

From the Wear Compose performance guide **[OFFICIAL]**:

- Use **Compose ≥1.8**. Use Baseline/Startup Profiles and R8 first; they are the most effective tools.
- Measure only **release** builds (or the benchmark variant for Macrobenchmark) on **physical watches**. Debug builds "impose a significant performance cost" and don't use baseline profiles.
- Material 3 Expressive animations (shape morphing, flex fonts) are costly. Validate key journeys with **System Trace**, **Macrobenchmark**, **JankStats** and **UI Automator**.

General Compose best practices that matter for our LCD canvas **[OFFICIAL]** (Compose performance best practices):

- `remember` expensive computations, e.g. the dot-grid geometry for the current size.
- **Defer state reads** to the latest phase. Read the animated LCD intensity array inside `Modifier.drawBehind { }` / `Canvas { }` so a frame triggers **draw only**, not recomposition or layout.
- Use `derivedStateOf`, or `computedStateOf` on Compose Runtime 1.13+, to limit recompositions from fast-changing state.
- Use stable keys and content types in lazy lists (menus/settings in `TransformingLazyColumn`).
- Avoid backwards writes (writing state that was already read in the same composition).

Sketch **[INFERENCE]**:

```kotlin
@Composable
fun LcdScreen(frame: State<LcdFrame>, modifier: Modifier = Modifier) {
    // Geometry depends only on size: computed in the draw cache, not per frame.
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val cell = floor(min(size.width, size.height) / 34.5f)
            val dot = cell * 0.9f
            onDrawBehind {
                val f = frame.value                    // state read in the DRAW phase only
                for (y in 0 until 16) for (x in 0 until 32) {
                    val i = f.intensity[y * 32 + x]    // preallocated FloatArray, no per-frame allocation
                    if (i > 0.01f) drawRect(Color.White.copy(alpha = i), Offset(x * cell, y * cell), Size(dot, dot))
                }
            }
        }
    )
}
```

---

## 9. Tools to measure memory and performance

### 9.1 Android Studio

| Tool | Use on the watch | Tag |
|---|---|---|
| **Profiler → Track memory / Capture heap dump** | Find leaks (e.g. activity retained after dismiss) and large objects. Take dumps after a long session | [OFFICIAL] |
| **Profiler → Process Memory (RSS) chart** | Watch RSS across interactive → ambient → dismissed | [OFFICIAL] |
| **System Trace / CPU profiler** | Frame timing of LCD animation, catch-up duration, main-thread stalls | [OFFICIAL] |
| **Power Profiler** | ODPM rails only on **Pixel 6+**. For Galaxy Watch, read the system trace + battery counters | [OFFICIAL] |
| **Background Task Inspector** (App Inspection) | WorkManager/JobScheduler/alarm/wake-lock history | [OFFICIAL] |
| **Live Edit / previews** (`@WearPreviewDevices`) | Iterate on UI without device round-trips | [OFFICIAL] |

ADB over Wi-Fi setup for profiling a Galaxy Watch is in file 22.

### 9.2 Command line

```bash
# Memory snapshot (PSS/RSS, Java vs native heap, graphics, private dirty)
adb shell dumpsys meminfo -d com.example.retrotama
# Memory over time incl. background residency
adb shell dumpsys procstats --hours 3 com.example.retrotama
# Fast RSS/anon/swap read for one PID, and the LMK score
adb shell ps -A | grep retrotama
adb shell cat /proc/<pid>/status | grep -E "VmRSS|RssAnon|VmSwap"
adb shell cat /proc/<pid>/oom_score_adj
adb shell pm list packages -U | grep retrotama            # numeric UID of the app
adb shell cmd activity watch-uids --oom <uid>             # live UID state + oom_score_adj changes
adb shell dumpsys activity processes com.example.retrotama   # what keeps the process alive
# Device facts we still need for the Galaxy Watch 5 Pro (unverified, §11)
adb shell getprop dalvik.vm.heapgrowthlimit   # ~= getMemoryClass()
adb shell getprop dalvik.vm.heapsize          # ~= getLargeMemoryClass()
adb shell getprop ro.config.low_ram           # isLowRamDevice()
# Simulate trim/kill
adb shell am send-trim-memory com.example.retrotama HIDDEN
adb shell am send-trim-memory com.example.retrotama BACKGROUND
adb shell am kill com.example.retrotama       # only kills if in background: tests restoration
```

`dumpsys meminfo [-d]`, `procstats --hours 3`, `/proc/<pid>/status`, `oom_score_adj`, `cmd activity watch-uids --oom <uid>` and `dumpsys activity processes` are documented **[OFFICIAL]**. The `getprop` mappings and `send-trim-memory` level names are standard tooling, not checked against a page for this file **[INFERENCE]**.

### 9.3 Macrobenchmark (startup and jank)

```kotlin
// :benchmark module (com.android.test + androidx.baselineprofile), androidx.benchmark 1.5.0
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStartup() = rule.measureRepeated(
        packageName = "com.example.retrotama",
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial(),   // with baseline profile
    ) {
        pressHome()
        startActivityAndWait()
    }
}
```

Compare `CompilationMode.None()` against `Partial()` to prove the profile helps. Add a `FrameTimingMetric` benchmark for "open pet → feed → animation" **[OFFICIAL]** (Macrobenchmark guide, performance samples) + **[INFERENCE]** (exact test shape).

### 9.4 Perfetto

- Record on the device: `adb shell perfetto -o /data/misc/perfetto-traces/trace.perfetto-trace -t 20s sched freq idle am wm gfx view power`, then `adb pull` and open in ui.perfetto.dev. Or use Studio's System Trace **[INFERENCE]** (standard Perfetto CLI "light" syntax).
- Add **custom trace sections** (`androidx.tracing.trace("catchUp") { ... }`) around catch-up, persistence, tile building and alarm handling. Then check that **nothing runs after screen-off/ambient or swipe-dismiss** **[OFFICIAL]**.
- Perfetto's **Heap Dump Explorer** and the memory case study cover native and Java heap analysis **[OFFICIAL]**.

---

## 10. Recommendations for this project

**Architecture and lifecycle**

1. **Pure simulation core** (Kotlin/JVM module, no Android deps) shared by watch and phone. Every entry point is *load → catch-up → present → persist → reschedule* (§7.1). No foreground service, no wake lock, no Ongoing Activity, no `keepScreenOn`.
2. **Persist `PetState` in DataStore** (kotlinx.serialization or Proto) after every player action and every state-changing catch-up. Use `rememberSaveable`/`SavedStateHandle` only for transient UI (menu cursor). Route all writes through a single repository.
3. **targetSdk 36 on the watch** (Play minimum is 35). Explicitly handle ambient with `LocalAmbientModeManager` + `AmbientTickEffect` (wear-compose 1.7.2): freeze PT-tick animation, render one static outline frame per tick, keep `TimeText`. Test with `KEYCODE_SLEEP`.

**Background timing**

4. **One alarm at a time**, for the next forecast CALL event, using `ELAPSED_REALTIME_WAKEUP`. Use `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()`, else `setAndAllowWhileIdle`. Ask for `SCHEDULE_EXACT_ALARM` with an in-app explanation. Never use `USE_EXACT_ALARM` or `setAlarmClock`. Reschedule on boot, package replace and permission change. Request `POST_NOTIFICATIONS`.
5. **Decide the game rule for late reminders** (faithful vs "forgiving reminders" when exact alarms are denied) and write it into `10-implementation-spec.md`.
6. **WorkManager only for maintenance and backup**: ≤1/day, `setRequiresCharging(true)`.

**Glanceable surfaces**

7. **Tile first** (Tiles 1.6.2 / ProtoLayout 1.4.2, built on `Material3TileService` so the forecast runs in a `suspend` function) with a **precomputed timeline** of the next 6–12 h. No freshness interval; `requestUpdate` after actions. Add a **complication** (`UPDATE_PERIOD_SECONDS=0`, timeline service). Plan a **Wear Widget** for Wear OS 7 Galaxy Watches once `glance-wear` leaves alpha, keeping the tile (dual-service, `group` link).

**Rendering and power**

8. **Dark LCD by default** (black background, light ink dots; WO-V13). Classic light card as an opt-in interactive theme only. Ambient: outlines, ≤15 % lit pixels, no grid/ghosting/noise.
9. **Animation discipline**: draw-phase-only state reads, preallocated buffers, request frames only while something changes, rest between idle-walk bursts. Reduce effects under `isPowerSaveMode()`.
10. **No network on the watch.** Phone sync via Data Layer on state changes only, non-urgent, `CapabilityClient` for presence. One source of "call" notifications (the watch).

**Memory and performance**

11. **Release-build hygiene**: R8 + resource shrinking, Baseline Profile + Startup Profile (`androidx.baselineprofile`, benchmark 1.5.0), `profileinstaller`, `core-splashscreen`, no `largeHeap`, no image-loading library (1-bit masks, vector icons).
12. **Implement `onTrimMemory`** for `UI_HIDDEN` (drop render caches) and `BACKGROUND` (close DB). Test with `am send-trim-memory` and `am kill`.
13. **Measure on the real Galaxy Watch 5 Pro**: `dumpsys meminfo`, `procstats`, `batterystats --charged`, `dumpsys alarm`, Perfetto with custom sections, and a Macrobenchmark cold-start test. Set a budget for the watch app's release-build PSS. Our guess: **<60 MB** interactive, which also leaves room to adopt `<memory-budget android:feature="watch">` on Wear OS 7.1 later **[INFERENCE]**.
14. **Optional later**: a passive daily step goal via Health Services 1.1.0 for a "walk" mechanic. Never stream sensors.

---

## 11. Open questions / uncertainties

1. **Exact-alarm settings screen on Galaxy Watch.** We did not verify that `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` resolves to an activity on One UI 8 Watch. Check `intent.resolveActivity()`. If it doesn't, the fallback path (§7.3) becomes the main path. **Test on the device.**
2. **Wear-specific Doze/standby tuning.** Google documents Doze generically. We found no Wear-specific thresholds (how soon light Doze starts after ambient, maintenance-window spacing on watches). Samsung's blog cites a **60 s screen-off pause** without a foreground service; it isn't in Google's docs. Measure with `dumpsys deviceidle` and `dumpsys alarm` on the watch.
3. **Galaxy Watch 5 Pro heap limit, `isLowRamDevice`, LMK thresholds**: not published. Read them via `getprop` (§9.2).
4. **Wear OS 7 for Watch 5 Pro**: expected (One UI 9 Watch) but unconfirmed by Samsung as of mid-Dec 2026. That affects whether Wear Widgets, Live Updates and Android 17 memory limits matter for our device.
5. **Timeline length limits** for tiles and complications. No documented maximum found. Keep forecasts bounded and test.
6. **Wear Widget update-rate limits**: not documented yet (libraries are alpha).
7. **Play review and WO-V13**: is an optional light in-app theme acceptable if the default is black? The guideline text says "Use a black background for all apps and tiles", without exceptions for user-selected themes.
8. **App size**: no explicit Wear APK size guidance found in the current docs. Older guidance may exist elsewhere.
9. **`WAKE_LOCK` for ambient on Views.** The `AmbientDetails` property names are now verified (§4.2), but whether a `WAKE_LOCK` manifest permission is still needed for ambient support on the View API is not stated on the current always-on page. Irrelevant if we stay on Compose.
10. **Horologist's role.** Horologist 0.8.x is alpha. Its older ambient helpers overlap with the new `LocalAmbientModeManager`. We didn't check which Horologist APIs are deprecated. Prefer AndroidX APIs.
11. **Samsung Power saving mode and alarms/notifications.** Samsung documents what it disables (Wi-Fi, AOD, CPU, background network, sync frequency) but not whether third-party alarms and notifications are delayed. Test.
12. **Bucket for a frequently opened game.** The bucket depends on OEM heuristics. A rarely opened pet could drop to *rare* (1 alarm/h), or after 8 days unopened to *restricted* (1 alarm/day), which caps reminder reliability for neglected pets.
13. **Do tiles/complications count as "active widgets"?** Android exempts apps with active widgets from the restricted bucket. The docs don't say whether a Wear tile, Wear Widget or complication on the watch face counts. Check with `am get-standby-bucket` on the device after several days with only the tile in use.
14. **Tile response time limit.** No documented limit for `onTileRequest`/`tileResponse`; keep it short and measure with Perfetto.
15. **App ambient frames vs the W920 AOD processor.** Samsung says AOD operations run on a dedicated low-power processor. Whether an app's own ambient UI (Wear OS 6 "Global AOD") uses it, or wakes the main CPU every tick, is undocumented. Measure with `batterystats` while the pet sits in ambient.

---

## 12. Sources

Official (Google): Wear OS
- [official] Conserve power and battery (Wear OS): https://developer.android.com/training/wearables/apps/power
- [official] Always-on apps and system ambient mode: https://developer.android.com/training/wearables/always-on
- [official] Display ongoing activities: https://developer.android.com/training/wearables/notifications/ongoing-activity
- [official] Live Updates on Wear OS: https://developer.android.com/training/wearables/notifications/live-updates
- [official] Show periodic updates in tiles: https://developer.android.com/training/wearables/tiles/update
- [official] Wear Widgets: https://developer.android.com/training/wearables/widgets
- [official] Get started with widgets: https://developer.android.com/training/wearables/widgets/get_started
- [official] Migrate from tiles to widgets: https://developer.android.com/training/wearables/widgets/migration
- [official] Expose data to complications: https://developer.android.com/training/wearables/complications/exposing-data
- [official] Communicate directly over a network: https://developer.android.com/training/wearables/data/network-communication
- [official] Sync data items with the Data Layer API: https://developer.android.com/training/wearables/data/data-items
- [official] Jetpack Compose performance on Wear OS: https://developer.android.com/training/wearables/compose/performance
- [official] Develop experiences for kids on Wear OS: https://developer.android.com/training/wearables/kids/develop
- [official] Package and distribute Wear OS apps: https://developer.android.com/training/wearables/packaging
- [official] Appear in Recents and app resume: https://developer.android.com/training/wearables/apps/launcher
- [official] Wear OS 4 behavior changes: https://developer.android.com/training/wearables/versions/4/changes
- [official] Wear OS 5 behavior changes: https://developer.android.com/training/wearables/versions/5/changes
- [official] Wear OS 6 behavior changes: https://developer.android.com/training/wearables/versions/6/changes
- [official] Wear OS 7 behavior changes: https://developer.android.com/training/wearables/versions/7/changes
- [official] Wear OS 7 features: https://developer.android.com/training/wearables/versions/7/features
- [official] Wear OS 7.1: https://developer.android.com/training/wearables/versions/7-1
- [official] Wear OS 7.1 stable emulator (Dec 2026): https://developer.android.com/training/wearables/versions/emulator/2026/12
- [official] Wear OS app quality guidelines: https://developer.android.com/docs/quality-guidelines/wear-app-quality
- [official] Wear OS design, color ("Build from black"): https://developer.android.com/design/ui/wear/guides/styles/color
- [official] Health Services, monitor data in the background: https://developer.android.com/health-and-fitness/guides/health-services/monitor-background
- [official] Health Services, record an exercise: https://developer.android.com/health-and-fitness/guides/health-services/active-data
- [official] `BatchingMode` reference: https://developer.android.com/reference/kotlin/androidx/health/services/client/data/BatchingMode
- [official] `AmbientMode.Ambient` reference: https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/AmbientMode.Ambient
- [official] `AmbientModeManager` reference: https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/AmbientModeManager
- [official] `AmbientLifecycleObserver` reference: https://developer.android.com/reference/androidx/wear/ambient/AmbientLifecycleObserver
- [official] `TileService` / `TileUpdateRequester` references: https://developer.android.com/reference/androidx/wear/tiles/TileService , https://developer.android.com/reference/androidx/wear/tiles/TileUpdateRequester
- [official] `Material3TileService` reference: https://developer.android.com/reference/kotlin/androidx/wear/tiles/Material3TileService
- [official] `AmbientLifecycleObserver.AmbientDetails` reference: https://developer.android.com/reference/androidx/wear/ambient/AmbientLifecycleObserver.AmbientDetails

Official (Google): platform power and background work
- [official] Optimize for Doze and App Standby: https://developer.android.com/training/monitoring-device-state/doze-standby
- [official] App Standby Buckets: https://developer.android.com/topic/performance/appstandby
- [official] Power management restrictions (resource limit tables): https://developer.android.com/topic/performance/power/power-details
- [official] Schedule alarms: https://developer.android.com/develop/background-work/services/alarms
- [official] Foreground service types: https://developer.android.com/develop/background-work/services/fgs/service-types
- [official] Restrictions on starting FGS from the background: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- [official] Define work requests (WorkManager): https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
- [official] Excessive partial wake locks (vitals): https://developer.android.com/topic/performance/vitals/excessive-wakelock
- [official] Excessive battery usage (watch face vitals): https://developer.android.com/topic/performance/vitals/excessive-battery-usage
- [official] Android 7.0 behavior changes (Doze on the go): https://developer.android.com/about/versions/nougat/android-7.0-changes
- [official] Android 8.0 background execution limits: https://developer.android.com/about/versions/oreo/background
- [official] Android 9 power management (Battery Saver): https://developer.android.com/about/versions/pie/power
- [official] Android 17 behavior changes, all apps (app memory limits): https://developer.android.com/about/versions/17/behavior-changes-all
- [official] Android 17 QPR2 release notes (self-broadcasts): https://developer.android.com/about/versions/17/qpr2/release-notes
- [official] Target API level requirements (Google Play): https://developer.android.com/google/play/requirements/target-sdk
- [official] Power Profiler: https://developer.android.com/studio/profile/power-profiler
- [official] Background Task Inspector: https://developer.android.com/studio/inspect/task

Official (Google): memory and performance
- [official] Memory overview (ART, GC, LMK): https://developer.android.com/topic/performance/memory-overview
- [official] Memory topic index: https://developer.android.com/topic/performance/memory
- [official] Manage your app's memory (onTrimMemory, LMK, adb): https://developer.android.com/topic/performance/memory/manage-app-memory
- [official] Set app memory budgets: https://developer.android.com/topic/performance/memory/app-memory-budgets
- [official] Optimize bitmap memory: https://developer.android.com/topic/performance/memory/bitmaps
- [official] Processes and app lifecycle: https://developer.android.com/guide/components/activities/process-lifecycle
- [official] Save UI states: https://developer.android.com/topic/libraries/architecture/saving-states
- [official] `<application>` element (`largeHeap`): https://developer.android.com/guide/topics/manifest/application-element
- [official] Create Baseline Profiles: https://developer.android.com/topic/performance/baselineprofiles/create-baselineprofile
- [official] Baseline Profiles overview: https://developer.android.com/topic/performance/baselineprofiles/overview
- [official] Enable app optimization (R8): https://developer.android.com/topic/performance/app-optimization/enable-app-optimization
- [official] Macrobenchmark overview: https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview
- [official] Compose performance best practices: https://developer.android.com/develop/ui/compose/performance/bestpractices
- [official] dumpsys (meminfo, procstats, batterystats): https://developer.android.com/tools/dumpsys
- [official] Capture a heap dump: https://developer.android.com/studio/profile/capture-heap-dump
- [official] Capture a system trace on device: https://developer.android.com/topic/performance/tracing/on-device

Release notes / version sources
- [official] Wear Compose releases: https://developer.android.com/jetpack/androidx/releases/wear-compose
- [official] Wear (wear, wear-ongoing, wear-core) releases: https://developer.android.com/jetpack/androidx/releases/wear
- [official] Wear Tiles releases: https://developer.android.com/jetpack/androidx/releases/wear-tiles
- [official] Wear ProtoLayout releases: https://developer.android.com/jetpack/androidx/releases/wear-protolayout
- [official] Glance Wear releases: https://developer.android.com/jetpack/androidx/releases/glance-wear
- [official] Health (Health Services client) releases: https://developer.android.com/jetpack/androidx/releases/health
- [official] WorkManager releases: https://developer.android.com/jetpack/androidx/releases/work
- [official] DataStore releases: https://developer.android.com/jetpack/androidx/releases/datastore
- [official] Room releases: https://developer.android.com/jetpack/androidx/releases/room
- [official] Lifecycle releases: https://developer.android.com/jetpack/androidx/releases/lifecycle
- [official] Benchmark releases: https://developer.android.com/jetpack/androidx/releases/benchmark
- [official] ProfileInstaller releases: https://developer.android.com/jetpack/androidx/releases/profileinstaller
- [official] Core releases (core-splashscreen): https://developer.android.com/jetpack/androidx/releases/core
- [official] Android Studio release notes: https://developer.android.com/studio/releases
- [official] Google Maven metadata (Compose BOM, play-services-wearable): https://dl.google.com/android/maven2/androidx/compose/compose-bom/maven-metadata.xml , https://dl.google.com/android/maven2/com/google/android/gms/play-services-wearable/maven-metadata.xml
- [official] Maven Central metadata (Horologist): https://repo1.maven.org/maven2/com/google/android/horologist/horologist-compose-layout/maven-metadata.xml

Official (Samsung)
- [official] Samsung Newsroom, Galaxy Watch5 / Watch5 Pro launch and spec table (10 Aug 2022): https://news.samsung.com/global/samsung-leads-holistic-health-innovation-with-galaxy-watch5-and-galaxy-watch5-pro
- [official] Samsung Semiconductor, Exynos W920 (Cortex-A55, Mali-G68, 5 nm, AOD low-power processor): https://semiconductor.samsung.com/processor/wearable-processor/exynos-w920/
- [official] Samsung support, battery life and power saving modes (Watch7/Ultra page): https://www.samsung.com/ae/support/mobile-devices/how-to-extend-battery-life-and-use-power-saving-modes-on-watch7-and-watch-ultra/
- [official] Samsung support, power saving mode on Galaxy Watch: https://www.samsung.com/sg/support/mobile-devices/how-to-enable-the-power-saving-mode-on-samsung-galaxy-watch
- [official] Samsung Developer blog, "Continuous Heart Rate Tracking on Galaxy Watch, Even with the Screen Off" (23 Apr 2026): https://developer.samsung.com/galaxy-watch/blog/en-us/2026/04/23/continuous-heart-rate-tracking-on-galaxy-watch-even-with-the-screen-off
- [official] Samsung Developer blog, watch face on-pixel ratio (7 May 2024): https://developer.samsung.com/sdp/blog/en/2024/05/07/optimizing-watch-face-battery-usage-by-reducing-on-pixel-ratio

Secondary
- [secondary] Android Developers (Medium), "Consuming flows safely in Jetpack Compose" (linked from the official power page): https://medium.com/androiddevelopers/consuming-flows-safely-in-jetpack-compose-cde014d0d5a3
- [secondary] SamMobile, Galaxy Watch 5 / 5 Pro get One UI 8 Watch in the US (Dec 2025): https://www.sammobile.com/news/galaxy-watch-5-watch-5-pro-get-one-ui-8-watch-update-in-the-us/
- [secondary] Droid-Life, Galaxy Watch 5 Pro gets One UI 8 update in US (9 Dec 2025): https://www.droid-life.com/2025/12/09/galaxy-watch-5-pro-gets-one-ui-8-update-in-us/
- [secondary] SamMobile, One UI 9 Watch (Wear OS 7) eligibility (Aug 2026): https://www.sammobile.com/news/samsung-galaxy-watch-one-ui-9-watch-wear-os-7-eligibility/
- [secondary] SamMobile, One UI 9 Watch rolling out (Nov 2026): https://www.sammobile.com/news/one-ui-9-watch-update-finally-rolling-out-galaxy-watches/
- [secondary] GSMArena, Galaxy Watch5 Pro specs (cross-check only; CPU/GPU now confirmed by Samsung Semiconductor): https://m.gsmarena.com/samsung_galaxy_watch5_pro-11749.php
- [secondary] How-To Geek, Watch Only mode on Galaxy Watch: https://www.howtogeek.com/837869/what-is-watch-only-mode-on-a-galaxy-watch-and-how-to-use-it/

---

## Verification log

Adversarial review on 2026-12-15. Each claim below was re-checked against the official page that was fetched again for this review. The text above has been corrected in place; this log records what changed and what was confirmed.

### Corrections made

| # | What was wrong | What is right | Source |
|---|---|---|---|
| 1 | Wear Compose **1.7.2** dated 2 Dec 2026 | 1.7.2 was released **18 Nov 2026**; 2 Dec 2026 is the date of 1.8.0-alpha05 | https://developer.android.com/jetpack/androidx/releases/wear-compose |
| 2 | Benchmark **1.5.0** dated 2 Dec 2026 | 1.5.0 was released **9 Sep 2026**; 2 Dec 2026 is 1.6.0-alpha03 | https://developer.android.com/jetpack/androidx/releases/benchmark |
| 3 | `oom_score_adj` ranges "250–899 background service, 900+ cached" | 0–199 foreground, 200–249 user-perceived, **250–699 and 800–899 background**, **700–799 and 900+ cached** | https://developer.android.com/topic/performance/memory/manage-app-memory |
| 4 | `adb shell am watch-uids` given as the documented command | Documented form is `adb shell cmd activity watch-uids --oom <uid>` (UID from `pm list packages -U`) | https://developer.android.com/topic/performance/memory/manage-app-memory |
| 5 | Bitmap example "100 KB JPEG at 1000×1000 = 4 MB" attributed to the official page | The official example is a 120 KB JPEG at 2000 × 1500 = 12,000,000 bytes (~11.4 MiB); added the native-heap note | https://developer.android.com/topic/performance/memory/bitmaps |
| 6 | Watch-face vitals: "Over 1 % excessive sessions can reduce Play visibility" | Page says aim for <3.2 %/h for 80 % of sessions and <1 % excessive battery usage overall. The Play-visibility rule (>5 % of sessions over 28 days) belongs to excessive partial wake locks | https://developer.android.com/topic/performance/vitals/excessive-battery-usage , https://developer.android.com/topic/performance/vitals/excessive-wakelock |
| 7 | Gradle snippet used `work-runtime-ktx:2.12.0` | `work-runtime-ktx` has been empty since WorkManager 2.9.0; use `work-runtime` | https://developer.android.com/jetpack/androidx/releases/work |
| 8 | "Tile callbacks must complete within 10 s" tagged [OFFICIAL] | No time limit is documented; callbacks are `@MainThread`. Marked as not documented | https://developer.android.com/reference/androidx/wear/tiles/TileService |
| 9 | Recommended bridging coroutines to `ListenableFuture` for tiles as the main path | Tiles 1.6 adds `Material3TileService` with a `suspend` `tileResponse`; Google recommends it over plain `TileService`. Recommendation 7 and §7.4 updated | https://developer.android.com/jetpack/androidx/releases/wear-tiles , https://developer.android.com/reference/kotlin/androidx/wear/tiles/Material3TileService |
| 10 | `AmbientDetails` property names flagged "from memory" | Verified: `burnInProtectionRequired`, `deviceHasLowBitAmbient`. Also noted the View reference ("views must be shifted") contradicts the Compose guide (system shifts) | https://developer.android.com/reference/androidx/wear/ambient/AmbientLifecycleObserver.AmbientDetails , https://developer.android.com/training/wearables/always-on |
| 11 | Cortex-A55 / Mali-G68 / 5 nm tagged [SECONDARY] (GSMArena) | Confirmed by Samsung Semiconductor, which also says AOD runs on a dedicated low-power processor | https://semiconductor.samsung.com/processor/wearable-processor/exynos-w920/ |
| 12 | WO-V15 row said "Wear OS 4+ applies a system splash" as [OFFICIAL] | WO-V15 text: 48×48 dp icon on black, must match launcher icon. The system-splash link to Wear OS 4 is our inference from Android 12+ behaviour | https://developer.android.com/docs/quality-guidelines/wear-app-quality |
| 13 | `computedStateOf` presented without a version | Requires Compose Runtime 1.13+; use `derivedStateOf` on older versions | https://developer.android.com/develop/ui/compose/performance/bestpractices |
| 14 | `requestUpdate(cls, tileId)` described as "added by Tiles 1.6.2" | Listed in the Tiles 1.6.0 release notes ("Tile ID in Updates"); the API reference says "Added in 1.6.2". Both noted | https://developer.android.com/jetpack/androidx/releases/wear-tiles , https://developer.android.com/reference/androidx/wear/tiles/TileUpdateRequester |
| 15 | "Doze is effectively the default state between glances" | Refined: on a moving wrist the light Doze-on-the-go restrictions apply; full Doze needs the device to be stationary | https://developer.android.com/about/versions/nougat/android-7.0-changes |

### Missing points added

- Restricted App Standby Bucket: entered after **8 days** without interaction on Android 13+ (45 on 12/12L); then 1 alarm per day and one 10-minute batched job session per day. Also the `ACCESS_BACKGROUND_LOCATION` and "unrestricted" exemptions. Source: https://developer.android.com/topic/performance/appstandby
- Android 17 QPR2 self-broadcast deferral does **not** affect broadcasts sent through a `PendingIntent` (so `AlarmManager` alarms still reach our receiver). Source: https://developer.android.com/about/versions/17/qpr2/release-notes
- The Memory Limiter does not terminate cached (frozen) processes. Source: https://developer.android.com/topic/performance/memory/manage-app-memory
- Android vitals bitmap memory thresholds (200 MB background/user-perceived, 400 MB cached). Source: https://developer.android.com/topic/performance/memory/bitmaps
- Excessive partial wake lock exemptions (audio, location, user-initiated jobs) and the 5 %/28-day Play-visibility rule. Source: https://developer.android.com/topic/performance/vitals/excessive-wakelock
- Open questions 13–15 (tiles as "active widgets", tile response limit, app ambient frames vs the W920 AOD processor).

### Claims confirmed (no change needed)

- Wear OS 7.1 = Android 17 QPR2, API 37.2, release/emulator date 2 Dec 2026, emulator build `CP4A.261205.006.E1`, needs Android Studio Quail 4 (2026.1.4)+ and AGP 9.4.0+ (9.5.0+ for per-process `<memory-budget>`); no target-SDK breaking changes. https://developer.android.com/training/wearables/versions/7-1
- Android Studio stable is **Rabbit 3 (2026.2.3)**, supporting AGP 7.1–9.5. https://developer.android.com/studio/releases
- Stable versions: Tiles 1.6.2 (29 Jul 2026), ProtoLayout 1.4.2 (29 Jul 2026), `androidx.wear:wear` 1.4.0 (25 Feb 2026), wear-ongoing 1.1.1 (2 Dec 2026), glance-wear 1.0.0-alpha24 (2 Dec 2026, alpha only), Health Services 1.1.0 (23 Sep 2026), WorkManager 2.12.0 (23 Sep 2026), DataStore 1.3.0 (21 Oct 2026), Room 2.8.5 (9 Sep 2026), Lifecycle 2.11.1, ProfileInstaller 1.4.1 (2 Oct 2024), core-splashscreen 1.2.0. Maven metadata: Compose BOM 2026.12.00, play-services-wearable 20.0.1, Horologist 0.7.15 stable / 0.8.4-alpha. (AndroidX release pages and Maven metadata URLs in §12.)
- `AmbientModeSupport` deprecated in `androidx.wear` 1.3.0 (9 Aug 2023); `LocalAmbientModeManager`, `rememberAmbientModeManager`, `AmbientModeManager.currentAmbientMode`, `withAmbientTick`, `AmbientTickEffect`, `AmbientMode.Ambient.isLowBitAmbientSupported` / `isBurnInProtectionRequired` added in wear-compose foundation 1.6.0 (25 Mar 2026); `AmbientMode` made non-exhaustive. https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/AmbientModeManager
- Always-on behaviour: Wear OS ≤5 "AOD Lite" blurred screenshot; Wear OS 6+ with targetSdk 36 is always-on ("Global AOD"), updates possibly once per minute; Wear OS 6 keeps the top activity "resumed" in system ambient; Wear OS 5 (target 34) moves always-on apps to the background after a configurable time. https://developer.android.com/training/wearables/always-on , https://developer.android.com/training/wearables/versions/6/changes , https://developer.android.com/training/wearables/versions/5/changes
- Ambient design rules (≥85 % black, outlines, `--` placeholders, no animations, 10 px margin, `keepScreenOn` "severely impacts battery life"), `KEYCODE_SLEEP`/`KEYCODE_WAKEUP` test commands. https://developer.android.com/training/wearables/always-on
- Wear power page: impact table (network "very high"; screen, GPS, CPU "high"; HR, Bluetooth, wake lock "medium"), loop-pause rule, swipe-dismiss "waits a few minutes before it kills", Data Layer rules, `dumpsys` commands, tiles/complications "refresh 2 hours or longer". https://developer.android.com/training/wearables/apps/power
- Doze restrictions, `setAndAllowWhileIdle`/`setExactAndAllowWhileIdle` at most once per 9 minutes per app, `setAlarmClock` exits Doze, FCM v1 deprecated, Doze/App Standby adb commands. https://developer.android.com/training/monitoring-device-state/doze-standby
- App Standby Bucket limits table (jobs, expedited jobs, alarms 10/2/1 per hour, restricted 1/day), 7 while-idle alarms per hour in Doze, Android 16 job-quota change. https://developer.android.com/topic/performance/power/power-details
- Alarm rules: inexact within 1 h (Android 12+), windows clipped to 600 000 ms, `SCHEDULE_EXACT_ALARM` not pre-granted for target 33+, denied after restore onto Android 14, revocation stops the app; `USE_EXACT_ALARM` auto-granted, limited use cases, Play policy; `OnAlarmListener` exception; exact alarms exempt from FGS launch restrictions. https://developer.android.com/develop/background-work/services/alarms
- `health` FGS type prerequisites; 6 h/24 h limit for `dataSync`/`mediaProcessing`; `onTimeout` not on Android 14. https://developer.android.com/develop/background-work/services/fgs/service-types
- `onTrimMemory`: only `TRIM_MEMORY_UI_HIDDEN` and `TRIM_MEMORY_BACKGROUND` delivered since Android 14, others deprecated in Android 15; LMK rate >1 % critical. https://developer.android.com/topic/performance/memory/manage-app-memory
- Android 17 app memory limits, `REASON_MEMORY_LIMITER` (17) on 37.2, `"MemoryLimiter:AnonSwap"` on 37.0/37.1, `am memory-limiter` subcommands. https://developer.android.com/about/versions/17/behavior-changes-all
- App memory budgets: soft limit, reclaim instead of kill, `android:feature="watch"` example of 48 MB, `minorApiLevel = 2`, ignored before 37.2, last applicable clause wins. https://developer.android.com/topic/performance/memory/app-memory-budgets
- Saved-state survival table (ViewModel / saved state / persistent storage). https://developer.android.com/topic/libraries/architecture/saving-states
- WO-V4 (OngoingActivity or Live Update), WO-V5, WO-V13 ("Use a black background for all apps and tiles"), WO-P7, WO-P8, WO-G7. https://developer.android.com/docs/quality-guidelines/wear-app-quality
- Tiles timeline/freshness behaviour; complications `UPDATE_PERIOD_SECONDS` 0 or ≥300, push ≤ every 5 min on average, `SuspendingTimelineComplicationDataSourceService`, dynamic values since Wear OS 4. https://developer.android.com/training/wearables/tiles/update , https://developer.android.com/training/wearables/complications/exposing-data
- Wear Widgets dual-service table (Galaxy Watch on Wear OS 7 uses the widget; renderer 1.6+ for the single-service path). https://developer.android.com/training/wearables/widgets/migration
- Live Updates on Wear: bridging not guaranteed, frequent updates may be hidden, `MetricStyle` unsupported. https://developer.android.com/training/wearables/notifications/live-updates
- Data items may be delayed up to 30 minutes unless `setUrgent()`. https://developer.android.com/training/wearables/data/data-items
- Network on watch: proxied through the phone over Bluetooth, request/release Wi-Fi, no `android.webkit`. https://developer.android.com/training/wearables/data/network-communication
- Health Services: `PASSIVE_DATA_BINDING`, batched delivery, `HEART_RATE_5_SECONDS` "significantly increases power consumption". https://developer.android.com/health-and-fitness/guides/health-services/monitor-background , https://developer.android.com/reference/kotlin/androidx/health/services/client/data/BatchingMode
- Wear Compose performance guide (Compose ≥1.8, Baseline/Startup Profiles, R8, release builds on real watches, `dumpsys package dexopt` and `bg-dexopt-job`). https://developer.android.com/training/wearables/compose/performance
- Power Profiler ODPM only on Pixel 6 and later Pixel devices. https://developer.android.com/studio/profile/power-profiler
- Play target API from 31 Aug 2026: Wear OS ≥35, phone ≥36. https://developer.android.com/google/play/requirements/target-sdk
- Samsung: Watch5 Pro spec (Exynos W920 dual-core 1.18 GHz, 1.5 GB + 16 GB, 590 mAh, 1.4″ 450×450 Super AMOLED) via Samsung Newsroom (confirmed through search results; the page itself timed out during this review); Samsung developer blog's "pausing your application after 60 seconds of screen-off time" without an FGS; Power Saving mode feature list and "Limit health features" on by default (Watch7/Ultra page).
- Watch 5 Pro on One UI 9 Watch (Wear OS 7): still unconfirmed by Samsung as of mid-Dec 2026; Samsung's 24 Nov 2026 rollout announcement reportedly names only Watch8/Watch8 Classic [SECONDARY].
