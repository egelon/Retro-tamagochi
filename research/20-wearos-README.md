# 20 — Research: building Wear OS apps (target: Samsung Galaxy Watch5 Pro) with a phone companion

This set of files (20–25) covers **how to build, install, debug and structure a Wear OS app and its Android phone companion app**. The target device is a Samsung Galaxy Watch5 Pro. Files 00–06 and 10 cover a different subject: the mechanics of the original 1990s toy.

**Snapshot date: 2026-12-15.** Everything was researched from official Google and Samsung developer documentation (developer.android.com, AndroidX release notes, Google Maven, the official Wear OS samples, developer.samsung.com and Samsung support pages). Tutorials and news sites were used only as secondary sources. Each claim is tagged by evidence: **[OFFICIAL]**, **[RELEASE-NOTES]**, **[SAMPLE]**, **[SECONDARY]** or **[INFERENCE]**. Version numbers change fast, so re-check them before pinning dependencies.

---

## 1. Index

| File | What it covers |
|---|---|
| [21-wearos-languages-tooling-and-architecture.md](21-wearos-languages-tooling-and-architecture.md) | **Languages:** Kotlin for both phone and watch, with Compose for UI; Java, Views, KMP and the NDK are covered as niche or legacy options. **Toolchain:** Android Studio, AGP 9, Kotlin 2.5, KSP, version catalogs, compileSdk/minSdk/targetSdk and Play target-API rules. **Project layout:** `:mobile` and `:wear` app modules plus `:core:*` modules, with a shared applicationId and signing key; manifest flags. **Architecture:** Google's layered UDF architecture (ViewModel + StateFlow, repositories, Room/DataStore, Hilt, coroutines), Compose for Wear OS Material 3 (AppScaffold / ScreenScaffold / TransformingLazyColumn) and Navigation 3 on Wear. **Other watch surfaces:** Tiles, Complications, Wear Widgets (Wear OS 7), Watch Face Format, Ongoing Activities. Also a deprecation table. |
| [22-wearos-install-flash-and-debug.md](22-wearos-install-flash-and-debug.md) | **Installing apps ("flashing"):** apps are installed as APKs/AABs via ADB or Play; no firmware is flashed. **Galaxy Watch developer setup:** enabling Developer options; Wi-Fi wireless debugging with `adb pair`/`adb connect` (the watch has no USB data port, and Bluetooth debugging is gone). **Android Studio:** run configurations for app, Tile, Complication and Watch Face, plus adb commands for tiles and complications. **Emulator** setup and pairing. **Debugging, profiling and testing:** logcat, Layout Inspector, Wear previews, Profiler, Perfetto, dumpsys, Roborazzi screenshot tests, Macrobenchmark. **Distribution:** Google Play Wear OS track, testing tracks, standalone flag; the Galaxy Store is not available on Wear OS. **Galaxy-specific gotchas.** |
| [23-wearos-battery-power-and-memory.md](23-wearos-battery-power-and-memory.md) | **Power:** Doze, App Standby Buckets, background limits, ambient/always-on (always-on by default when targeting API 36 on Wear OS 6+), and the AmbientLifecycleObserver / Compose ambient APIs. **Periodic work:** WorkManager and AlarmManager (exact-alarm rules), foreground-service restrictions, Ongoing Activity, Health Services, tile and complication refresh limits, network cost. **Quality rules:** black backgrounds, rules for ambient screens. **Applying it to a virtual pet:** how the pet can "live" in real time without the app running, by catching up on elapsed time. **Memory:** Watch5 Pro hardware, LMK and process death, onTrimMemory, persistence, bitmaps, R8, Baseline Profiles, Compose performance, measurement tools. |
| [24-wearos-input-handling.md](24-wearos-input-handling.md) | **Touch:** targets (48 dp), swipe-to-dismiss, edge-swipe conflicts. **Rotary input:** the Watch5 Pro has **no physical rotating bezel**, only Samsung's digital touch bezel; covers `Modifier.rotaryScrollable`, focus and haptics. **Hardware keys:** what apps can and cannot intercept (Home is never delivered; Back can be remapped by the user); the Android 16 / API 36 predictive-back rules; WearableButtons / stem keys. **Other inputs:** voice, text and RemoteInput, legacy wrist gestures, Wear OS 7 one-handed gestures, sensors, haptics, water lock, ambient taps. **Accessibility** and TalkBack. A proposed mapping of the original toy's A/B/C buttons to watch input. |
| [25-wearos-phone-companion-and-galaxy-watch5pro.md](25-wearos-phone-companion-and-galaxy-watch5pro.md) | **Part A, connectivity:** standalone vs companion apps; the Wearable **Data Layer API** (DataClient, MessageClient, ChannelClient, CapabilityClient, NodeClient, WearableListenerService), its limits and semantics; `wear-remote-interactions` / `wear-phone-interactions` (open the app on the phone, detect the phone type, OAuth); network access from the watch; notification bridging; no iOS support; phone-side apps (Galaxy Wearable + plugin). A **recommended sync design for the pet**: the watch owns the pet's state; phone commands are sent as producer-consumer DataItems. **Part B, the device:** Galaxy Watch5 Pro hardware, its update history from Wear OS 3.5 to Wear OS 6 / One UI 8 Watch, the API levels that follow from it, Samsung SDKs, and why Tizen is irrelevant. |

Each file ends with **Recommendations for this project**, **Open questions / uncertainties**, **Sources**, and a **Verification log** of the corrections made in the adversarial review.

---

## 2. Executive summary

### Language and toolkit
- **Kotlin** is the language for both the phone app and the Wear OS app. Android has been "Kotlin-first" since 2019, and Jetpack Compose (the recommended UI toolkit on both phone and watch) has no Java API. Java still compiles, but Views/XML layouts are now labelled legacy. On the watch, app screens use **Compose for Wear OS** (Material 3 Expressive). **Tiles** use the ProtoLayout Kotlin DSL. **Wear Widgets** (Wear OS 7) use Glance Wear + Remote Compose, still in alpha. **Watch faces** use the code-free **Watch Face Format** (XML), which has been mandatory since January 2026. (21)
- **Toolchain on 2026-12-15:**
  - Android Studio Rabbit 3 (2026.2.3) stable. Quail 4 is needed for the Wear OS 7.1 / API 37.2 emulator.
  - AGP 9.5.3, Gradle 9.6, JDK 17, Kotlin 2.5.0.
  - AGP 9's built-in Kotlin: drop the `kotlin-android` plugin and move from kapt to KSP. Hilt needs Dagger 2.59 or later.
  - Compose BOM 2026.12.00, which needs compileSdk 37.1.
  - Wear Compose 1.7.2, Tiles 1.6.2 / ProtoLayout 1.4.2, play-services-wearable 20.0.1. (21, 22)

### Architecture
- Use Google's **layered architecture with unidirectional data flow**: UI (Compose) reads a ViewModel that exposes a `StateFlow`; the domain layer is optional; repositories over **Room/DataStore** are the single source of truth; dependencies come through **Hilt**; async work uses coroutines/Flow. The watch app is a **single Activity** using **Navigation 3** with swipe-to-dismiss scenes, and each screen is AppScaffold → ScreenScaffold → TransformingLazyColumn. Tiles, complications and widgets run without the Activity, so they must read the **same repository**. (21)
- **Project layout:** one Gradle project containing `:wear` and `:mobile` app modules and pure-Kotlin `:core:*` modules (for example the pet simulation engine from spec 10). Both apps must have the **same applicationId and the same signing key**, or the Data Layer silently fails. The watch manifest declares `android.hardware.type.watch` and `com.google.android.wearable.standalone`. (21, 25)

### Installing and debugging
- Nothing is "flashed". Apps are **installed** with ADB or Google Play, and Samsung firmware arrives only by OTA. The Galaxy Watch has no USB data connection and Bluetooth debugging is no longer supported, so the only developer link is **Wi-Fi wireless debugging**:
  1. Settings → About watch → Software information → tap Software version repeatedly to unlock Developer options.
  2. Enable ADB debugging and Wireless debugging.
  3. Run `adb pair <ip>:<pairPort>` once, then `adb connect <ip>:<port>`, with both devices on the same Wi-Fi network.

  From then on you can deploy from Android Studio or with `adb install`, debug with logcat, Layout Inspector, Perfetto and dumpsys, and test with Roborazzi and Macrobenchmark. Apps are distributed only through **Google Play** (Wear OS form-factor track), because the Galaxy Store is not available on Wear OS watches. (22)

### Battery
- Watches kill background apps aggressively, and Doze and Standby Buckets throttle alarms and jobs. **Never keep the app alive** (no foreground service, wake lock or keep-screen-on). Instead, every time the app, tile, complication or a worker starts, it should **load the saved state, catch up on elapsed time, save, and reschedule**. This fits the original toy's minute-counter design (spec 10).
- Use exact alarms only for care-critical reminders; this needs the user-granted `SCHEDULE_EXACT_ALARM`. Use WorkManager for deferrable work.
- Refresh tiles rarely and complications at most every 5 minutes; a timeline lets the system switch content without waking the app.
- Apps targeting API 36 on Wear OS 6+ are **always-on by default**. In ambient mode, animations must stop and the screen must stay mostly black, updating about once a minute. (23)

### Memory
- The Galaxy Watch5 Pro has 1.5 GB RAM and a dual-core Exynos W920. Assume the process can die at any moment: persist the game state after every action (DataStore/Room), because saved instance state does not survive a swipe-dismiss.
- Ship release builds with R8 and Baseline Profiles. Measure on the real watch with `dumpsys meminfo` and Perfetto. (23)

### Input
- The Watch5 Pro has **two keys (Home and Back), a touchscreen and a digital touch bezel**, but **no rotating bezel**. The touch bezel can be switched off by the user.
- Apps never receive Home. The user can remap Back to "recent apps", and for apps targeting API 36 back must be handled through `BackHandler` / `OnBackPressedCallback` (not `onBackPressed` or `KEYCODE_BACK`).
- Touch is the primary input; design 48 dp targets. Rotary input is optional and works through `Modifier.rotaryScrollable` or the built-in support in lists and pickers.
- Use `performHapticFeedback` for haptics, with no extra permission. Water lock disables touch, so the pet must never require timely input to survive. (24)

### Phone companion
- Make the watch app **standalone** and the phone app an **optional companion**. They communicate only through the **Wearable Data Layer API**:
  - DataItems: persistent, synced, up to 100 KB each, possibly delayed by up to 30 minutes unless marked urgent.
  - Messages: fire-and-forget, connected nodes only.
  - Channels: streams and files.
  - Capabilities: discover which nodes have the other app.
- Recommended design: the **watch owns the pet's state**, the phone shows it and sends commands as producer-consumer DataItems, and both sides work offline.
- Galaxy Watch4 and later do not work with iPhones, so the companion is Android-only. (25)

### The device
- Galaxy Watch5 Pro (SM-R920 Bluetooth, SM-R925F LTE): 1.4-inch 450×450 round Super AMOLED (about 225 dp, still to be confirmed with `adb shell wm density`), Exynos W920, 1.5 GB RAM / 16 GB, 590 mAh.
- It launched on Wear OS 3.5 (API 30) and was updated to **One UI 8 Watch / Wear OS 6 (API 36)** in December 2025.
- **Wear OS 7 / One UI 9 Watch had not been released for it as of 2026-12-15.** Reports conflict: one says the Watch5 series "should" get it (9to5Google, 24 Nov 2026), another says Samsung's announcement names only newer watches.
- Wear OS 7 features (Wear Widgets, one-handed gestures, API 37.2 haptics) therefore cannot be relied on for this device. (23, 25)

---

## 3. Recommended baseline for this project

| Decision | Choice | Where justified |
|---|---|---|
| Language / UI | Kotlin; Compose for Wear OS M3 (watch); Compose M3 (phone) | 21 §1, §4 |
| Modules | `:wear`, `:mobile`, `:core:model`, `:core:engine` (pet simulation), `:core:data` | 21 §3 |
| SDK levels | Watch: minSdk 30 (Wear OS 3, so the Watch5 Pro is covered on any OS version), targetSdk ≥ 35 (Play rule; 36–37 recommended). Phone: minSdk 26, targetSdk ≥ 36 (Play rule). Both: compileSdk 37.1 (needed by Compose BOM 2026.12.00) | 21 §2, 25 §10 |
| Architecture | Layered UDF: ViewModel + StateFlow, repository over DataStore/Room, Hilt (KSP), Navigation 3 | 21 §4 |
| Pet time model | No always-running process: catch up on elapsed time at every entry point; alarms for care calls; tile + complication as glanceable surfaces | 23 §7 |
| Input | Tap-first round UI with 48 dp targets; optional rotary; `BackHandler` for "C/back" | 24 Recommendations |
| Sync | Standalone watch app; watch owns the state; Data Layer DataItems; same applicationId + key on both apps | 25 §8 |
| Dev loop | Wi-Fi ADB to the watch + Wear OS emulator; Roborazzi screenshots; Macrobenchmark on device | 22 |

---

## 4. Things to verify on the real watch

These open questions recur across the files. They can only be settled by running probes on a real Galaxy Watch5 Pro:

1. `adb shell wm size` / `wm density`: the real dp width compared with Google's 225 dp layout breakpoint (21, 22, 24, 25).
2. How the **touch bezel** delivers events to a Compose app (source, `AXIS_SCROLL` per detent). A probe is described in 24 §3.2.
3. Whether `WearableButtons` reports any assignable stem keys (expected: none) (24).
4. Whether the `DEBUG_SURFACE` adb broadcasts for tiles and complications work on One UI Watch (22).
5. Whether the `SCHEDULE_EXACT_ALARM` settings screen exists on One UI 8 Watch, and how Samsung power-saving modes treat third-party alarms (23).
6. Heap limit, `isLowRamDevice` and LMK thresholds (`getprop`, `dumpsys meminfo`) (23).
7. When the Watch5 Pro receives Wear OS 7 / One UI 9 Watch, if ever (21, 23, 25).

---

## 5. How this research was produced

A multi-agent workflow ran five topic pipelines in parallel. In each one, a **researcher** fetched the official Google and Samsung documentation, release notes, Maven metadata and official samples, and wrote one of files 21–25. Then an **adversarial verifier** independently re-fetched the sources, tried to refute each claim (especially version numbers and "latest" statements, API signatures, deprecated APIs presented as current, and snippets that would not compile), fixed the file in place, and appended a **Verification log**. About 480 claims were checked in total, and roughly 70 corrections were made. Examples:

- compileSdk 37.1 is required by the current Compose BOM.
- Hilt needs Dagger 2.59 or later on AGP 9.
- The semantics of the notification-bridging exclusion tags were reversed in the draft.
- The Back key on Samsung watches can be remapped by the user.
- Apps targeting API 36 no longer receive `onBackPressed` / `KEYCODE_BACK`.
- Corrected oom_score_adj ranges and release dates.

All downloaded content was treated as untrusted data, and no third-party code was executed.
