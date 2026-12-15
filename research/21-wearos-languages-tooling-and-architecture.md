# 21 — Languages, tooling, project structure and app architecture

> **Scope.** Which languages, tools, project layout and architecture to use for a Wear OS app plus an Android phone companion. The target is a Samsung Galaxy Watch5 Pro running a virtual-pet game (the "Retro-tamagochi" remake).
>
> **Snapshot date: 2026-12-15.** Versions were read from the official release pages and from Google Maven / Maven Central on that date. Re-check them before you pin anything.
>
> **Evidence tags used in this file**
>
> | Tag | Meaning |
> |---|---|
> | **[OFFICIAL]** | Google or Samsung documentation page (developer.android.com, source.android.com, developer.samsung.com, Samsung Newsroom) |
> | **[RELEASE-NOTES]** | Jetpack / AGP / Android Studio release notes, or the Maven repository metadata itself |
> | **[SAMPLE]** | Official sample code (github.com/android/wear-os-samples, github.com/google/horologist) |
> | **[SECONDARY]** | Tutorial, blog, news site or forum (not Google/Samsung docs) |
> | **[INFERENCE]** | My own conclusion from the evidence above. Treat it as a proposal, not a fact |

---

## TL;DR

- **Language.** Use **Kotlin** for both the phone and the watch app. Android has been "Kotlin-first since 2019". Java still works for platform APIs, but **Jetpack Compose has no Java support**, and Compose is the recommended UI toolkit for both phones and Wear OS. [OFFICIAL]
- **UI toolkits differ per surface.**
  - App screens: **Compose for Wear OS** with `androidx.wear.compose:compose-material3` (Material 3 Expressive). [OFFICIAL]
  - **Tiles**: the **ProtoLayout** Kotlin DSL, not Compose. [OFFICIAL]
  - **Wear Widgets** (new in Wear OS 7): **Remote Compose + Glance Wear**, still alpha. [OFFICIAL] [RELEASE-NOTES]
  - **Watch faces**: **Watch Face Format (XML, no code)**. WFF is mandatory on all Wear OS devices since **January 2026**. The Jetpack Watch Face *rendering* libraries were deprecated in `1.3.0` (2026-02-25); the complication APIs were not. [OFFICIAL] [RELEASE-NOTES]
- **Current toolchain** (2026-12-15):
  - Android Studio **Rabbit 3 | 2026.2.3** (stable).
  - **AGP 9.5.3** (AGP 9.6 is in alpha), Gradle **9.6.0** minimum for AGP 9.5, **JDK 17**.
  - **Kotlin 2.5.0** (released 2026-12-02). JetBrains' compatibility table lists AGP 8.8.2–9.4.1 as "fully supported" for KGP 2.5.0, so AGP 9.5.x with KGP 2.5.0 is newer than that table (AGP 9.6 itself defaults to KGP 2.5.0).
  - **compileSdk 37.1** is required as soon as you use Compose UI 1.13.x (Compose BOM `2026.12.00`). Both Compose UI 1.13.1 and Wear Compose 1.7.2 also require AGP ≥ 9.1.0. [RELEASE-NOTES]
  - AGP 9 compiles Kotlin itself ("built-in Kotlin"), so the `org.jetbrains.kotlin.android` plugin must be removed, and **kapt must move to KSP**. The Hilt Gradle plugin needs **Dagger ≥ 2.59** on AGP 9.
  - Use a **version catalog** at `gradle/libs.versions.toml`. [RELEASE-NOTES] [OFFICIAL]
- **Platform levels.**
  - Wear OS 7 = API 37 (Android 17); Wear OS **7.1 = API 37.2**, released 2026-12-02.
  - Wear OS 6 = API 36; 5.1 = 35; 5 = 34; 4 = 33; 3 = 30.
  - **Play rule since 2026-08-31:** new Wear OS apps and updates must target **API 35 or higher**; phone apps must target **API 36 or higher**. [OFFICIAL]
  - The Galaxy Watch5 Pro launched on Wear OS 3.5. It received **One UI 8 Watch (Wear OS 6)** in December 2025. Wear OS 7 (One UI 9 Watch) is announced for it, but no beta or date was confirmed as of late November 2026. [OFFICIAL] [SECONDARY]
- **Project shape.**
  - One Gradle project with an **app module per device type** (`:mobile`, `:wear`) plus shared `:core:*` modules. [OFFICIAL]
  - The phone and watch apps **must use the same `applicationId` and the same signing key**. The Data Layer refuses to talk otherwise, and Play quality rule `WO-G7` requires it. [OFFICIAL]
  - The watch manifest needs `<uses-feature android:name="android.hardware.type.watch"/>` and the `com.google.android.wearable.standalone` meta-data. [OFFICIAL]
- **Architecture.**
  - Follow Google's *Guide to app architecture*: UI layer + data layer (+ optional domain layer), unidirectional data flow, `ViewModel` exposing a `StateFlow` `uiState`, repositories, Room/DataStore, coroutines/Flow, and **Hilt** (or manual DI in small apps). Build a **single-Activity** app using **Navigation 3**. [OFFICIAL]
  - On the watch, the screen structure is `AppScaffold` → `NavDisplay` with `rememberSwipeDismissableSceneStrategy()` (Wear Navigation 3, "recommended") → `ScreenScaffold` per screen → `TransformingLazyColumn`. [OFFICIAL] [SAMPLE]
- **Surfaces for a virtual pet.**
  - A **tile** (`Material3TileService`, Tiles 1.6.2 / ProtoLayout 1.4.2) as the "pet status + quick care" glance.
  - A **complication data source** (`SuspendingComplicationDataSourceService`), so any watch face can show hunger or happiness.
  - Optionally a **Wear Widget** on Wear OS 7. Google's recommended path for that is the "dual service" setup, which keeps the tile for Wear OS ≤ 6.
  - Do **not** build a code-based watch face. If you want a pet watch face, it must be a separate, code-free **WFF** bundle. [OFFICIAL] [INFERENCE]

---

## 0. Version snapshot (2026-12-15)

All rows are [RELEASE-NOTES] unless marked otherwise. "Latest stable" means the newest non-alpha/beta/rc version.

| Component | Latest stable | Pre-release | Notes |
|---|---|---|---|
| Android Studio | **Rabbit 3 \| 2026.2.3** (build 2026.2.3.6) | – | Supports AGP 7.1–9.5. API 37.2 needs at least Quail 4 \| 2026.1.4 + AGP 9.4.0 |
| Android Gradle Plugin | **9.5.3** | 9.6.0-alpha09 | AGP 9.5: Gradle ≥ 9.6.0, Build Tools 36.0.0, JDK 17, max API 37. AGP 9.6: Gradle 9.9.3, default KGP 2.5.0 |
| Kotlin | **2.5.0** (2026-12-02) | – | 2.4.21 (2026-10-08) was the previous bug-fix release. JetBrains lists KGP 2.5.0 as fully supported with Gradle 8.14–9.8.1 and AGP 8.8.2–9.4.1 [OFFICIAL — kotlinlang.org] |
| Wear Compose (`androidx.wear.compose:*`) | **1.7.2** (2026-11-18) | 1.8.0-alpha05 (2026-12-02) | 1.8 alphas require Kotlin 2.2+ and compileSdk 37.2 |
| Compose BOM (mobile Compose) | **2026.12.00** (maps to Compose UI/Foundation 1.13.1, Material3 1.5.0) | 1.14.0-alpha02 libraries | The Wear Compose setup page uses this BOM too. Compose UI raised compileSdk to **37.1** in 1.13.0-alpha03, so BOM 2026.12.00 needs `compileSdk` 37 minor 1 (AAR metadata: `minCompileSdk=37`, `minCompileMinorSdk=1`, `minAndroidGradlePluginVersion=9.1.0`) |
| Navigation 3 (`androidx.navigation3:*`) | **1.2.2** | 1.3.0-alpha06 | Wear integration: `androidx.wear.compose:compose-navigation3` |
| Wear Tiles (`androidx.wear.tiles:*`) | **1.6.2** (2026-07-29) | – | `Material3TileService` added in 1.6 |
| Wear ProtoLayout (`androidx.wear.protolayout:*`) | **1.4.2** (2026-07-29) | – | `protolayout-material3` is the M3 tile component library |
| Glance Wear (`androidx.glance.wear:*`) — Wear Widgets | – | **1.0.0-alpha24** (2026-12-02) | Needs compileSdk/targetSdk 37. Library manifest minSdk 29 |
| Remote Compose (`androidx.compose.remote:*`) | – | **1.0.0-alpha25** (2026-12-02) | Rendering engine behind Wear Widgets. Library manifest minSdk 29 |
| Wear Watchface (`androidx.wear.watchface:*`) | **1.3.0** (2026-02-25) | – | Rendering APIs deprecated; complication APIs kept |
| `androidx.wear:wear` / `wear-ongoing` / `wear-phone-interactions` / `wear-remote-interactions` / `wear-input` | 1.4.0 / 1.1.1 / 1.1.1 / 1.2.0 / 1.2.0 | wear-remote-interactions 1.3.0-rc01 | Group last updated 2026-12-02 |
| Data Layer (`com.google.android.gms:play-services-wearable`) | **20.0.1** | – | Version shown in the Data Layer docs and the DataLayer sample |
| Horologist (`com.google.android.horologist:*`) | **0.7.15** (0.7.x maintenance branch) | **0.8.4-alpha** (Maven Central, 2026-08-10) | See §4.6 for status |
| Lifecycle / ViewModel | **2.11.1** | 2.12.0-alpha07 | Includes `lifecycle-viewmodel-navigation3` 2.11.1 (per-`NavEntry` ViewModel scoping) |
| Room | **2.8.5** (2026-09-09) | – | KMP-capable |
| DataStore | **1.3.0** (2026-10-21) | – | KMP-capable |
| WorkManager | **2.12.0** (2026-09-23) | – | |
| AndroidX Hilt (`androidx.hilt:*`) | **1.4.0** (2026-07-01) | – | `hiltViewModel()` for Compose lives in `androidx.hilt:hilt-lifecycle-viewmodel-compose` (moved there in 1.3.0) |
| Dagger Hilt (`com.google.dagger:hilt-android`) | **2.61** on Maven Central (2026-12-02) | – | The Hilt setup page snippet still shows 2.57.1, which predates AGP 9 support. Dagger **2.59** (2026-01-21) added AGP 9 support to the Hilt Gradle plugin and made AGP 9 a requirement for it; 2.59.1 set the minimum AGP to 9.0.0 [RELEASE-NOTES — github.com/google/dagger/releases] |
| KSP | 2.3.15 (Maven Central `<release>`) | – | Since KSP 2.3.0, KSP versions are no longer tied to a Kotlin version [OFFICIAL] |
| kotlinx-coroutines | 1.11.0 | – | |
| kotlinx-serialization-json | 1.13.0 | – | Navigation 3 keys are usually `@Serializable` |

**Wear OS ↔ Android ↔ API level map** [OFFICIAL]

| Wear OS | Based on | API level | Notes |
|---|---|---|---|
| 2.x | Android 7.1–9 (approx.) | 25+ | Legacy. Compose for Wear still "works" on "Wear OS 2.0 (API level 25 and above)" |
| 3 / 3.5 | Android 11 | 30 | The Galaxy Watch5 Pro **launched** on "Wear OS Powered by Samsung (Wear OS 3.5)" / One UI Watch 4.5 [OFFICIAL — Samsung Newsroom] |
| 4 | Android 13 | 33 | Minimum for WFF v1 |
| 5 | Android 14 | 34 | WFF v2 |
| 5.1 | Android 15 | 35 | WFF v3. **Play minimum targetSdk for Wear OS since 2026-08-31** |
| 6 | Android 16 | 36 | WFF v4. Galaxy Watch5 Pro got this as **One UI 8 Watch** (US rollout ~2025-12-10) [SECONDARY] |
| 7 | Android 17 | 37 | WFF v5, Wear Widgets, Live Updates on the watch |
| 7.1 | Android 17 QPR2 | **37.2** (`Build.VERSION_CODES_FULL.CINNAMON_BUN_2`) | Released **2026-12-02**. Minor SDK with no target-SDK breaking changes |

---

## 1. Which languages are used today

### 1.1 Phone apps

- **Kotlin is the default.** "Android development has been Kotlin-first since 2019: Jetpack libraries, Jetpack Compose, samples, and documentation are designed for Kotlin, and Android Studio creates new projects in Kotlin by default." [OFFICIAL — developer.android.com/kotlin/first]
- **Java is supported, with gaps.** Google's Kotlin-first table shows what Java gets:
  - **Yes**: Platform SDK, Android Studio, Lint, guided and API docs, AndroidX.
  - **Best effort**: online training and samples.
  - **No**: **Jetpack Compose**, multiplatform projects, and compiler plugins such as KSP.
  - **N/A**: Kotlin-specific AndroidX APIs (KTX, coroutines).

  [OFFICIAL]

  Why this matters: Compose is built as a Kotlin compiler plugin with `@Composable` functions, so there is no Java path to the modern UI toolkit. A "Java Android app" in 2026 therefore means a View-based app. [INFERENCE]
- **UI toolkit.** Google's architecture recommendations say "**Use Jetpack Compose to build new apps for phones, tablets, foldables, and Wear OS**", rated *Strongly recommended*. XML Views are still supported: there is a separate "Recommendations for Android architecture (Views)" page. But Views are the legacy path for new projects. [OFFICIAL]
- **Google uses Kotlin itself.** Maps, Home, Play, Drive and Messages are named as Kotlin users. Google Home reported 33% less code and 30% fewer NPE crashes after moving new feature work to Kotlin. [OFFICIAL]

### 1.2 Wear OS apps

Wear OS is Android, so the language answer is the same: **Kotlin**. The difference is which UI technology each *surface* uses:

| Surface | Technology (2026) | Code? | Evidence |
|---|---|---|---|
| App screens (Activity) | **Compose for Wear OS**: `androidx.wear.compose:compose-material3` + `compose-foundation` + `compose-navigation3` | Kotlin | "This is our recommended approach for building user interfaces for Wear OS apps." [OFFICIAL] |
| Tiles | **ProtoLayout** (`androidx.wear.protolayout`) + Tiles (`androidx.wear.tiles`), Kotlin DSL (`materialScope`, `primaryLayout`, `text(...)`). Not Compose and not Views | Kotlin | "Instead of using Compose (or Views), Tiles are defined declaratively using Jetpack's protolayout and tiles libraries. Because Tiles are rendered in a separate, remote environment…" [OFFICIAL] |
| Wear Widgets (Wear OS 7+) | **Remote Compose** (`@RemoteComposable`, `RemoteBox`, `RemoteText`) + **Glance Wear** (`GlanceWearWidgetService`, `GlanceWearWidget`) | Kotlin (alpha) | [OFFICIAL] [RELEASE-NOTES] |
| Complications (data you supply to watch faces) | `SuspendingComplicationDataSourceService` (`androidx.wear.watchface:watchface-complications-data-source-ktx`) | Kotlin | [OFFICIAL] |
| Watch faces | **Watch Face Format**: declarative XML in `res/raw/watchface.xml`, `android:hasCode="false"` | **No code allowed** | "Watch Face Format bundles are resource-only and cannot contain any code." [OFFICIAL] |
| Notifications / Ongoing Activities / Live Updates | Standard `NotificationCompat` + `androidx.wear:wear-ongoing`. On Wear OS 7, platform Live Updates | Kotlin | [OFFICIAL] |

Notes on Compose for Wear OS:

- It is **not** the phone Compose Material library. Wear has its own `material3`, `foundation` and `navigation` artifacts. The docs warn: "it's technically possible to use the mobile version of Compose Material, it is not optimized for the unique requirements of Wear OS… mixing Compose Material with Compose Material for Wear OS can result in unexpected behavior" (two `MaterialTheme` classes). [OFFICIAL]
- The Wear Compose release page says: **"DO NOT INCLUDE dependencies on `androidx.wear.compose:compose-material`, `androidx.compose.material:material`, or `androidx.compose.material3:material3`"** alongside Wear Material 3. [RELEASE-NOTES]
- `compose-ui`, `runtime`, the compiler and `animation` are shared with mobile Compose. Only the top layers (material/foundation/navigation) are Wear-specific. [OFFICIAL]
- **Views on Wear OS** (`androidx.wear:wear` widgets such as `WearableRecyclerView`, plus the "views" sections of the docs) still exist. They are a legacy path: the Wear docs file them under "Maintain legacy UI with Views", and every current guide, sample and template is Compose. [OFFICIAL] [INFERENCE]

### 1.3 Kotlin Multiplatform (KMP)

- "Kotlin Multiplatform (KMP) is **officially supported by Google for sharing business logic between Android and iOS**." KMP is "stable and production-ready". [OFFICIAL]
- Jetpack libraries with KMP support include Room 2.8.5, DataStore 1.3.0, Lifecycle/ViewModel 2.11.1, Navigation 3 1.2.2, SavedState, Paging and SQLite. Tier 1 platforms are Android, JVM and iOS. **watchOS is Tier 3**: untested in CI, with no compatibility guarantees. [OFFICIAL]
- **AGP 9 build caveat:** "using the `org.jetbrains.kotlin.multiplatform` plugin together with the `com.android.library` or `com.android.application` plugin is no longer allowed when built-in Kotlin is enabled". KMP library modules must use `com.android.kotlin.multiplatform.library`. [OFFICIAL]
- **Relevance here:** low today. The product is Android phone + Wear OS, and both run the JVM/ART Kotlin toolchain, so a plain Kotlin/JVM module already shares the game engine with no KMP needed. KMP only becomes worth it if an iOS or web version is planned. Writing the engine as a **pure Kotlin module with no Android imports** keeps that door open at zero cost. [INFERENCE]

### 1.4 C++ / NDK

- The NDK lets you "use C and C++ code with Android". Google says it "may not be appropriate for most novice Android programmers". Its main uses are low-latency or compute-heavy work (games, physics) and reusing existing C/C++ libraries. [OFFICIAL]
- **Wear OS 64-bit requirement:** "As of **September 15, 2026**, all Wear OS apps must support 64-bit devices." (Wear OS app quality page; the requirement was added to its version history on 2026-04-01.) Apps that use only Kotlin/Java, including all their libraries, support 64-bit automatically. If you ship `armeabi-v7a` native libraries, you must also ship `arm64-v8a`. [OFFICIAL]
- **Relevance here:** only if the project decides to embed a C emulator core such as *tamalib* to run a ROM. File `10-implementation-spec.md` instead specifies a faithful **re-implementation** of the firmware's state model in Kotlin. That needs no NDK, avoids the 64-bit packaging work, and avoids JNI on a 1.5 GB RAM watch. [INFERENCE]

### 1.5 Other stacks

The official Wear OS docs, samples and templates cover only Kotlin, Jetpack, Compose, ProtoLayout and WFF. Cross-platform frameworks (Flutter, React Native, Capacitor) appear only in third-party material ([SECONDARY], for example a Capacitor Wear OS guide). They cannot implement tiles, complications or WFF watch faces without native Kotlin anyway, because those surfaces are system-rendered. [INFERENCE]

---

## 2. Toolchain

### 2.1 Android Studio

- **Current stable: Android Studio Rabbit 3 | 2026.2.3.** It supports AGP 7.1–9.5. Each Studio version supports AGP versions released within the previous 3 years. [RELEASE-NOTES]
- Minimum Studio/AGP per API level [RELEASE-NOTES]:
  - API 37.2: **Quail 4 | 2026.1.4 + AGP 9.4.0**. Per-process `<memory-budget>` elements need AGP **9.5.0**. [OFFICIAL — Wear OS 7.1 page]
  - API 37.1: Quail 4 + AGP 9.3.1.
  - API 37.0: Panda 3 | 2025.3.3 Patch 1 + AGP 9.1.1.
  - API 36: Meerkat | 2024.3.1 Patch 1 + AGP 8.9.1.
- Wear-relevant IDE features [OFFICIAL]:
  - **New Project → Wear OS → "Empty Wear App"**. This creates a standalone Compose app.
  - **File → New → Import Sample → "Compose for Wear OS Starter"**.
  - **Wear OS emulator pairing assistant**: Device Manager → overflow → *Pair Wearable*. The phone AVD must be API 30+ with the Play Store, and needs the companion app installed.
  - Wear Compose previews: `@WearPreviewDevices`, `@WearPreviewFontScales`.
  - Tile and widget previews in the Design panel.
  - WFF XML validation, and a "Basic watch face" template (the WFF setup page says this is "in the canary channel").
  - **Play-compatible screenshots** in the emulator: *Take screenshot → Play Store Compatible*.
- Google also ships an "Android CLI" with "skills" for AI agents (`android skills add wear-compose-m3`, `android skills add wear-widgets`). This is optional tooling. [OFFICIAL]

### 2.2 Gradle, AGP 9 and "built-in Kotlin"

- **AGP 9.5** compatibility [RELEASE-NOTES]:
  - Gradle **9.6.0** (minimum and default).
  - SDK Build Tools 36.0.0.
  - NDK default 28.2.13676358.
  - **JDK 17**.
  - Maximum API 37.
- **AGP 9.6** (alpha) raises Gradle to 9.9.3, Build Tools to 37.0.0, and the default KGP to 2.5.0. [RELEASE-NOTES]
- **Built-in Kotlin (AGP 9.0+)** [OFFICIAL — "Migrate to built-in Kotlin"]:
  - AGP compiles Kotlin by itself, so **remove `org.jetbrains.kotlin.android`** from the plugins blocks and from the catalog.
  - **`kotlin-kapt` is incompatible.** Migrate to **KSP**, or use the stop-gap `com.android.legacy-kapt` plugin.
  - Replace `android.kotlinOptions {}` with top-level `kotlin { compilerOptions { … } }`. `jvmTarget` defaults to `android.compileOptions.targetCompatibility`.
  - The default KGP is **2.2.10** for AGP 9.0–9.5 and **2.5.0** from AGP 9.6. Declaring any Kotlin Gradle plugin ≥ 2.2.10, such as `org.jetbrains.kotlin.plugin.compose`, aligns KGP to that version.
  - An opt-out exists (`android.builtInKotlin=false`, plus `android.newDsl=false`), but "you won't be able to disable built-in Kotlin in **AGP 10.0**".
  - **Why:** it removes the version-compatibility matrix between AGP and the separate Kotlin Android plugin. [OFFICIAL]
- **KGP ↔ AGP support window.** JetBrains' "Configure a Gradle project" table lists KGP 2.5.0 as fully supported with Gradle 8.14–9.8.1 and AGP 8.8.2–9.4.1; KGP 2.4.20–2.4.21 with AGP 8.5.2–9.3.1. Neither row covers AGP 9.5.x yet. Google's own AGP 9.6 defaults to KGP 2.5.0, so pairing AGP 9.5.3 with KGP 2.5.0 is very likely fine, but it is outside JetBrains' officially tested range today. [OFFICIAL] [INFERENCE]
- **Samples have not all caught up.** The official `ComposeStarter` sample is on AGP 9.1.0 with no kotlin-android plugin applied in the app module (Kotlin 2.3.20, Wear Compose 1.6.0, Navigation 3 1.1.0). The `DataLayer` sample is still on AGP 8.13.1 with `org.jetbrains.kotlin.android` and `kotlinOptions`. Copy build files from samples with care. [SAMPLE]
- **Compose compiler:** the AndroidX `compose.compiler` artifact stopped at **1.5.15 (2024-08-07)** [RELEASE-NOTES]. Since Kotlin 2.0 the compiler ships as the Kotlin Gradle plugin `org.jetbrains.kotlin.plugin.compose`, versioned with Kotlin. Both official Wear samples apply `alias(libs.plugins.compose.compiler)` with `id = "org.jetbrains.kotlin.plugin.compose"`. [SAMPLE] [INFERENCE for the history]

### 2.3 Version catalogs

- Put all dependency and plugin versions in **`gradle/libs.versions.toml`**, with `[versions]`, `[libraries]` and `[plugins]` sections. Use dash-case names (`androidx-ktx`), reference them as `libs.androidx.ktx`, and apply plugins with `alias(libs.plugins.android.application)`. [OFFICIAL]
- For multi-module builds Google also recommends **convention plugins** to share build logic. [OFFICIAL — modularization patterns]
- Both official Wear samples use catalogs. [SAMPLE]

### 2.4 minSdk / targetSdk / compileSdk

**Play target-API rules (developer.android.com/google/play/requirements/target-sdk)** [OFFICIAL]:

> Starting August 31 2026: New apps and app updates must target Android 16 (API level 36) or higher to be submitted to Google Play; **except for Wear OS** and Android Automotive OS apps, which must target **Android 15 (API level 35) or higher**, and Android TV and Android XR apps, which must target Android 14 (API level 34) or higher. Existing apps must target Android 15 (API level 35) or higher to remain available to new users on devices running Android OS higher than your app's target API level. Apps that target Android 14 (API level 34) or lower, including **Android 13 (API level 33) or lower for Wear OS**, Android TV, and Android XR, … will only be available on devices running Android OS that are the same or lower than your app's target API level.

In other words, for Wear OS: **new uploads need targetSdk ≥ 35**; an existing Wear app that is not updated stays visible to new users on newer watches only if it targets ≥ 34. Extensions to **2026-11-01** were possible.

> **Doc inconsistency to know about.** The *Wear OS app quality* page still says "As of August 31, 2025, all new apps must target Android 14 (API level 34)". The *Standalone apps* page says "target API level must be 34 or higher". Both are stale. The Play target-SDK page above is the authoritative, newer rule. [OFFICIAL] [INFERENCE]

**Library floors** (the `minSdkVersion` in each published AAR's manifest, read 2026-12-15) [RELEASE-NOTES] [SAMPLE]:

- The release notes say the AndroidX *default* minSdk moved from 21 to 23, but many Wear libraries declare a higher floor:
  - Lifecycle 2.11.1: 23.
  - Navigation 3 UI 1.2.2: 24.
  - Wear Compose `compose-material3` / `compose-navigation3` 1.7.2: 25.
  - Tiles 1.6.2, ProtoLayout / `protolayout-material3` 1.4.2, `watchface-complications-data-source-ktx` 1.3.0: **26**.
  - Remote Compose 1.0.0-alpha25 and Glance Wear 1.0.0-alpha24: **29**.
- Horologist needs minSdk **26**.
- A watch module with `minSdk = 30` (Wear OS 3) clears all of these.
- The official ComposeStarter sample uses `minSdk = 26`, `targetSdk = 37`, `compileSdk = 36`.
- The DataLayer sample uses phone `minSdk = 23` and watch `minSdk = 26`, both with `targetSdk = 37`.
- **compileSdk is rising.**
  - Compose UI raised compileSdk to 37 (with AGP ≥ 9.2.0) during 1.12 development, then to **37.1** in 1.13.0-alpha03. The current stable Compose UI 1.13.1 (BOM `2026.12.00`) therefore needs **compileSdk 37.1**. Its AAR metadata says `minCompileSdk=37`, `minCompileMinorSdk=1`, `minAndroidGradlePluginVersion=9.1.0`. API 37.1 itself needs AGP ≥ 9.3.1 (see §2.1).
  - Wear Compose 1.7.2 needs compileSdk ≥ 37 and AGP ≥ 9.1.0 (AAR metadata). On its own it depends on Compose UI 1.10.0, but the official Wear setup snippet also applies BOM 2026.12.00, which pulls Compose UI up to 1.13.1, and with it the 37.1 requirement.
  - Wear Compose 1.8.0-alpha04 raised `compileSdk` to **37.2**. Tiles 1.6 / ProtoLayout 1.4 need compileSdk ≥ 35. Wear Widgets need `compileSdk = 37` and `targetSdk = 37`.

To compile against API 37.1 (needed for Compose BOM 2026.12.00):

```kotlin
// module build.gradle.kts  [OFFICIAL syntax from the Wear OS 7.1 page, minor level 1]
android {
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
}
```

To compile against API 37.2 (needed for, for example, app memory budgets, or Wear Compose 1.8):

```kotlin
// module build.gradle.kts  [OFFICIAL — Wear OS 7.1 page]
android {
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
}
```

Guard 37.2 calls at runtime. Check `SDK_INT` **before** `SDK_INT_FULL`, because on API ≤ 35 reading `SDK_INT_FULL` throws `NoSuchFieldError`:

```kotlin
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
    Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2
) { /* API 37.2 code */ }
```

### 2.5 Emulator images

- Create one with Device Manager → Create device → **Wear OS** → **Wear OS Large Round** or **Wear OS Small Round** → pick the system image. [OFFICIAL]
- **Wear OS 7.1** image [OFFICIAL]:
  - API 37.2, build `CP4A.261205.006.E1`, available for **x86_64** and **arm64-v8a** hosts.
  - Supports the one-handed-gesture ADB simulation.
- **Wear OS 7.0** image is API 37. It is the minimum emulator for Wear Widgets, which need protolayout renderer ≥ 1.6.1. [OFFICIAL]
- The quality guidelines recommend testing on **small round 1.2" (192 dp)** and **large round 1.39" (227 dp)** profiles. [OFFICIAL]
- **Galaxy Watch5 Pro screen:** 1.4" round, 450×450 Super AMOLED. [OFFICIAL — Samsung Newsroom] At the usual ~320 dpi watch density that is about **225 dp** wide, which lands right on Google's 225 dp "large display" breakpoint (§4.5). [INFERENCE] Verify with `adb shell wm size` and `adb shell wm density` on the real watch.
- Since Android 12 (API 31), emulator images are **64-bit only**. That is useful for checking 64-bit compliance. [OFFICIAL]

---

## 3. Project and module structure for a phone + watch product

### 3.1 What Google says

- "If your app targets multiple device types, such as Android Auto, **Wear** or TV, **define an app module for each one**. This helps separate platform-specific dependencies." [OFFICIAL — modularization patterns]
- "Code can be shared between a Wear OS app and a phone app. For example, common code for networking can be in a shared library. Optionally, code that is specific to a form factor can be in a separate module." [OFFICIAL — standalone apps]
- Module types are app modules, feature modules, data modules and common/core modules. Data modules expose **repositories** and hide data sources with `internal`. Prefer `implementation` over `api`. **Prefer pure Kotlin/Java modules** when no Android resources are needed, because Android modules "come with overhead". [OFFICIAL]
- The official **DataLayer sample** is exactly a two-app project: `include ":Application", ":Wearable"`. Both modules set `applicationId = "com.example.android.wearable.datalayer"`, with the comment "This must be the same in the phone app and the wear app for the capabilities API". [SAMPLE]

### 3.2 Proposed module graph for Retro-tamagochi [INFERENCE]

```
RetroTamagochi/
├─ settings.gradle.kts
├─ gradle/libs.versions.toml
├─ build-logic/                  (optional convention plugins)
├─ core/
│  ├─ engine/      ← pure Kotlin/JVM: P1 state model, minute handler, scheduler, RNG (file 10)
│  ├─ model/       ← pure Kotlin: PetSnapshot, CareAction, sync DTOs (@Serializable)
│  ├─ data/        ← Android library: PetRepository, Room/DataStore, clock source, WorkManager glue
│  ├─ sync/        ← Android library: Data Layer paths, capability names, (de)serialisation, play-services-wearable
│  └─ designsystem-assets/ (optional) ← shared pixel-art drawables / LCD palette only (no Material!)
├─ wear/           ← com.android.application: Activity (Compose for Wear), TileService,
│                    ComplicationDataSourceService, (later) GlanceWearWidgetService
├─ mobile/         ← com.android.application: phone companion (Compose + mobile Material 3)
└─ watchface/      ← OPTIONAL, separate WFF resource-only app (hasCode=false), separate AAB
```

Why this split:

- `:core:engine` has no Android dependency. It can be unit-tested on the JVM in milliseconds, and the exact same code runs on the phone and the watch, so they cannot disagree about rules.
- `:core:data` and `:core:sync` are Android libraries because they need `Context`, Room and Play services.
- The phone and watch UIs are **not** shared. Wear Material 3 and mobile Material 3 must never be mixed (§1.2).
- A watch face **must** live in its own bundle: "the Android App Bundle that includes the custom watch face file must be completely separate from the Android App Bundle that contains your Wear OS app's logic. Some app stores, including Google Play, prevent you from uploading an Android App Bundle that includes both". [OFFICIAL]

`settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "RetroTamagochi"
include(":core:engine", ":core:model", ":core:data", ":core:sync", ":wear", ":mobile")
```

### 3.3 Same applicationId and same signing key

- The Data Layer's security model [OFFICIAL]: "Google Play services enforces the following restrictions … **The package name must match across devices. The signature of the package must match across devices.** No other apps have access to the data regardless of connection type."
- Play quality rule **WO-G7**: "If your Wear OS app has an accompanying phone app, you must use the same package name and app signing key for your Wear app and phone app." [OFFICIAL]
- The packaging guide says: "If you have an existing mobile app, verify that you have used **the same package name** for your Wear OS app", and recommends the **same Play Store listing**. [OFFICIAL]
- The Wear OS 7.1 bridged-media and notification-matching features also rely on "the same package name and signing certificate". [OFFICIAL]
- **`namespace` may differ; `applicationId` may not.** `namespace` only controls the generated `R`/`BuildConfig` package. It is the `applicationId` that becomes the installed package name. A Samsung forum thread describes a Data Layer failure caused by a mismatched package (`.presentation` suffix) introduced by the IDE wizard. [SECONDARY] [INFERENCE]

```kotlin
// wear/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)        // org.jetbrains.kotlin.plugin.compose
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}
android {
    namespace = "io.github.retrotamagochi.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }   // 37.1: required by Compose UI 1.13.x (BOM 2026.12.00)
    }
    defaultConfig {
        applicationId = "io.github.retrotamagochi"   // MUST equal :mobile
        minSdk = 30                                   // Wear OS 3+ (see Recommendations)
        targetSdk = 37
        versionCode = 370_100_01                      // unique across form factors (§3.5)
        versionName = "0.1.0"
    }
    buildFeatures { compose = true }
}
```

```kotlin
// mobile/build.gradle.kts (excerpt)
android {
    namespace = "io.github.retrotamagochi.mobile"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }   // same reason as :wear
    }
    defaultConfig {
        applicationId = "io.github.retrotamagochi"   // same as :wear
        minSdk = 26
        targetSdk = 37
        versionCode = 370_000_01
    }
}
```

**Signing.**

- Debug builds from the same machine are both signed with the same `~/.android/debug.keystore`, so Data Layer works out of the box in debug. Mixing a **debug** phone build with a **release** watch build, or builds from two machines, silently breaks it. [INFERENCE]
- For release, use one upload key and **Play App Signing** for the single listing, so both APKs carry the same app-signing certificate. [INFERENCE — consistent with WO-G7]

### 3.4 Wear manifest essentials

```xml
<!-- wear/src/main/AndroidManifest.xml -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- REQUIRED: marks the APK as a watch app. Direct child of <manifest>.
         Never set android:required="false" (that would make a single phone+watch APK,
         which is "not a supported configuration"). [OFFICIAL] -->
    <uses-feature android:name="android.hardware.type.watch" />

    <application
        android:label="@string/app_name"
        android:icon="@mipmap/ic_launcher"
        android:theme="@android:style/Theme.DeviceDefault">

        <!-- Shown in the ComposeStarter sample. [SAMPLE] -->
        <uses-library android:name="com.google.android.wearable" android:required="true" />

        <!-- true  = fully usable without a phone (Play shows it on watches paired to iPhones/unpaired)
             false = requires the phone app for core features. [OFFICIAL] -->
        <meta-data
            android:name="com.google.android.wearable.standalone"
            android:value="true" />

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:taskAffinity=".main">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

**Standalone vs non-standalone vs hybrid** [OFFICIAL]:

- Google recommends watch apps "work independently of a phone". The "Create your first app" page calls **hybrid** ("core features work without a phone … enhanced functionality when a phone is connected") "recommended for most apps".
- Google validates the standalone flag. "Non-standalone apps — as well as apps that developers incorrectly designate as 'standalone' — aren't available to users on these untethered devices."
- Even with `false`, the watch app can be installed before the phone app, so detect the missing companion and prompt for it.

**Capability advertising** lets each side detect the other:

- Each module declares a distinct capability string in `res/values/wear.xml` (`android_wear_capabilities`).
- Because the resource shrinker ignores `tools:keep` in `res/values`, add `res/raw/keep.xml` with `tools:keep="@array/android_wear_capabilities"` to each module. [OFFICIAL]

```xml
<!-- wear/src/main/res/values/wear.xml -->
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@array/android_wear_capabilities">
    <string-array name="android_wear_capabilities">
        <item>retrotamagochi_wear_app</item>
    </string-array>
</resources>
```

```xml
<!-- wear/src/main/res/raw/keep.xml (and the same in :mobile) -->
<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@array/android_wear_capabilities" />
```

Then:

- Use `CapabilityClient` / `NodeClient` to check for the other app.
- Use `PhoneTypeHelper.getPhoneDeviceType()` to tell Android from iOS. **The Data Layer is unavailable with iPhones.**
- Use `RemoteActivityHelper.startRemoteActivity()` to open the Play Store listing on the other device. [OFFICIAL]

### 3.5 Play Console packaging

- "Wear OS APKs are separate from mobile APKs, and are uploaded and updated independently." If you have both a phone and a watch APK, "you must use the **Multi-APK delivery method**". [OFFICIAL — packaging]
- The standalone page also points to Android App Bundles, which generate per-device APKs under one listing. [OFFICIAL]
- **Upload format:** the packaging page talks about "APKs", but "from August 2021, new apps are required to publish with the Android App Bundle on Google Play". In practice you upload one AAB from `:mobile` and one from `:wear` (plus a separate one for a WFF watch face) to the same listing. Play generates the APKs. [OFFICIAL — developer.android.com/guide/app-bundle] [INFERENCE for the per-module workflow]
- **Version codes must be unique across all form factors.** Google's example scheme starts with the targetSdk: `36[xxx][yy][zz]` → `361520203`. [OFFICIAL]
- Console steps [OFFICIAL]:
  1. **Test and release → Advanced settings → Form factors → Add form factor → Wear OS**, and add Wear screenshots.
  2. Release to a **closed testing** track first. This produces a pre-launch report.
  3. Opt in to Wear OS and accept the review policy, then **Start rollout**.
  4. Review states: *Pending / Approved / Not approved*.
- Common rejection reasons [OFFICIAL]:
  - No Wear screenshot.
  - Broken basic functionality.
  - Layouts not formatted for round displays.
  - Missing functionality requirements.
  - Not mentioning Wear OS in the listing. But see the doc conflict in §6: the quality checklist **removed** that requirement on 2026-03-12.
- If the app has tiles or complications, **mention them in the listing**. [OFFICIAL]

---

## 4. App architecture and design patterns

### 4.1 Google's "Guide to app architecture" (applies to both apps)

Principles [OFFICIAL — developer.android.com/topic/architecture]:

- **Separation of concerns.** "It's a common mistake to write all your code in an `Activity`." The OS destroys and recreates Activities, so they must not hold app state.
- **Drive UI from (persistent) data models.** Users don't lose data when the OS kills the process, and the app keeps working offline.
- **Single source of truth (SSOT).** One owner per data type exposes it as an immutable type and offers functions or events to change it. In offline-first apps the SSOT is typically a database.
- **Unidirectional data flow (UDF).** State flows down from the SSOT to the UI; events flow up.
- **Layers.** A **UI layer** (Compose UI elements + state holders such as `ViewModel`) and a **data layer** (repositories, each with 0..n data sources) are required. An optional **domain layer** holds use cases, "Recommended in big apps".
- **Dependency injection.** "Use the dependency injection pattern and the **Hilt** library in Android apps."

The recommendations page ranks each practice: *Strongly recommended*, *Recommended* or *Optional*. The most relevant ones [OFFICIAL]:

| Practice | Priority |
|---|---|
| Clearly defined data layer and UI layer; expose data through repositories, **even with a single data source** | Strongly recommended |
| Coroutines and Flows between layers | Strongly recommended |
| UDF: ViewModels expose UI state with the observer pattern and receive actions as method calls | Strongly recommended |
| `collectAsStateWithLifecycle()` for UI state | Strongly recommended |
| **Don't send events from the ViewModel to the UI.** Process the event and update state instead | Strongly recommended |
| **Single-activity app** using **Navigation 3** | Strongly recommended |
| Use Jetpack Compose (phones, tablets, foldables **and Wear OS**) | Strongly recommended |
| ViewModels: no `Context`/`Activity`/`Resources`; screen-level only; use plain state holders in reusable components | Strongly recommended |
| Don't use `AndroidViewModel` | Recommended |
| Expose one `uiState: StateFlow`, built with `stateIn(viewModelScope, WhileSubscribed(5_000), initial)` | Recommended |
| Lifecycle-aware effects (`LifecycleStartEffect`, `LifecycleResumeEffect`, `repeatOnLifecycle`) instead of overriding `onResume` | Strongly recommended |
| Constructor injection; scope to a component only when needed | Strongly recommended |
| Hilt for non-trivial apps (multiple ViewModels, WorkManager, back-stack-scoped VMs); manual DI is fine for simple apps | Recommended |
| Tests: ViewModel + repository unit tests, navigation UI tests, **Macrobenchmark**; prefer **fakes to mocks** | Strongly recommended |
| R8 full mode, Baseline Profiles + Startup Profiles | Strongly recommended |
| Naming: `get{Model}Stream()` for flows; `Default…`/`OfflineFirst…`/`Fake…` implementation prefixes | Optional |

Canonical ViewModel shape, adapted to the pet [OFFICIAL pattern, INFERENCE content]:

```kotlin
@HiltViewModel
class PetViewModel @Inject constructor(
    private val petRepository: PetRepository,
) : ViewModel() {

    val uiState: StateFlow<PetUiState> =
        petRepository.getPetStream()                 // Flow<PetSnapshot> from Room/DataStore (SSOT)
            .map { PetUiState.Ready(it.toUi()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PetUiState.Loading,
            )

    fun onCare(action: CareAction) {
        viewModelScope.launch { petRepository.apply(action) }   // event goes up; state comes back down
    }
}

@Composable
fun PetRoute(viewModel: PetViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PetScreen(state = state, onCare = viewModel::onCare)       // stateless, previewable
}
```

`hiltViewModel()` for Compose is in `androidx.hilt:hilt-lifecycle-viewmodel-compose`, package `androidx.hilt.lifecycle.viewmodel.compose`. It moved there in AndroidX Hilt 1.3.0. [RELEASE-NOTES]

### 4.2 How it maps onto Wear OS

Google's Wear guidance keeps the same architecture and adds wrist-specific rules [OFFICIAL — "Create and run your first Wear OS app", "Principles"]:

- **Storage:** "your options are the same as on mobile, with **DataStore** for key-value data or typed objects, and **Room** for more complex, structured data". Design **offline-first**, "storing necessary data directly on the watch so it remains functional without a phone connection".
- **Sync with the phone:** use the **Data Layer API** (`DataClient`, `MessageClient`, `ChannelClient`, `CapabilityClient`, `NodeClient`). It runs over Bluetooth, or through Google's cloud with end-to-end encryption when Bluetooth is unavailable.
  - Google now narrows its use: "Use the Data Layer API when the interaction is strictly between the watch and phone". For saving or fetching content, use your own cloud.
  - Clients "are inexpensive to create … recreate them as you need them".
  - Always check `GoogleApiAvailability` first.
- **Long-running work:**
  - User-initiated: a **foreground service** paired with the **Ongoing Activity API**, or **Live Updates** on Wear OS 7+.
  - Deferrable: **WorkManager**.
  - Never hold wake locks.
- **Design for critical tasks:** "If you already have a mobile app, don't migrate the entire codebase … identify the core tasks that are best suited for the wrist".
- **Splash:** use `androidx.core:core-splashscreen`, not a splash Activity. Quality rule WO-V15 requires a 48×48 dp icon on black.
- **Ambient (Wear OS 6+):** "the previous top activity remains visible and in the 'resumed' state when the device enters system ambient mode". So `onPause` no longer means "screen off". Compose for Wear 1.6 added `LocalAmbientModeManager` / `rememberAmbientModeManager()` to react to ambient state. [OFFICIAL] [OFFICIAL — Android Developers Blog]

**Wear-specific consequence for the architecture** [INFERENCE]:

- On a watch the UI process is short-lived. Tiles, complications and widgets are **separate entry points** that the system binds to while your Activity and ViewModel don't exist.
- So the **repository plus local DB is the only real SSOT**. Every surface (Activity ViewModel, `TileService`, complication service, Data Layer listener service, WorkManager worker) reads and writes through the same repository, injected by Hilt into all of them.
- Never cache pet state in a ViewModel or a `TileService` field.
- The P1 engine in file 10 is driven by minute ticks, but the watch process will not be alive every minute. The engine therefore needs a deterministic `advance(minutes)` catch-up that replays the awake-minute handler for the elapsed time when any surface wakes up. This keeps file 10's rule ("relative minute counters, never derived from absolute timestamps") while tolerating process death.

### 4.3 Single Activity + navigation on Wear

**Navigation 3 is now the recommended integration** [RELEASE-NOTES]:

- The Wear Compose release page lists `androidx.wear.compose:compose-navigation3:1.7.2` as "For integration between Wear Compose and AndroidX Navigation 3 **(recommended)**". Navigation 2 (`compose-navigation`, `SwipeDismissableNavHost`) is "Alternatively".
- `compose-navigation3` first appeared in 1.6.0-alpha07 (2025-12-17) and shipped in 1.6.0 (2026-03-25).
- It provides **`SwipeDismissableSceneStrategy`**, which adds Wear swipe-to-dismiss to `NavDisplay`. On API 36+ it implements predictive back.

> **Where the docs are:** the Wear docs now have a dedicated **"Navigation 3"** guide (`/training/wearables/compose/navigation3`) and a **"Migrate to Navigation 3"** guide (`/training/wearables/compose/migrate-to-navigation3`). The older "Navigation with Compose for Wear OS" page (`/training/wearables/compose/navigation`, Nav2: `rememberSwipeDismissableNavController()` + `SwipeDismissableNavHost` inside `AppScaffold`) sits under **"Legacy navigation"** in the sidebar. The one page that still lags is "Create your first app" (last updated 2026-08-25), which still says "use the SwipeDismissableNavHost". [OFFICIAL]
>
> The Wear Navigation 3 guide's dependency snippet pins `navigation3-runtime`/`navigation3-ui` **1.3.0-alpha06** and `kotlinx-serialization-json` 1.10.0. `compose-navigation3` 1.7.2 itself only declares a dependency on Navigation 3 **1.0.0** (its published POM), and the ComposeStarter sample uses 1.1.0. So the stable **1.2.2** is enough; there is no need for the alpha. [RELEASE-NOTES] [SAMPLE] [INFERENCE]

The official **ComposeStarter** sample (abridged, Nav3) [SAMPLE]:

```kotlin
@Serializable sealed interface AppKey : NavKey
@Serializable data object MenuScreen : AppKey
@Serializable data object ListNavScreen : AppKey

@Composable
fun WearApp() {
    val backStack = rememberNavBackStack(MenuScreen)
    WearAppTheme {
        AppScaffold {                                   // app-level: TimeText/status, scroll indicator coordination
            val entryProvider = remember {
                entryProvider<NavKey> {
                    entry<MenuScreen> { GreetingScreen("Android", onShowList = { backStack.add(ListNavScreen) }) }
                    entry<ListNavScreen> { ListScreen() }
                }
            }
            val swipeDismissableSceneStrategy = rememberSwipeDismissableSceneStrategy<NavKey>()
            NavDisplay(
                backStack = backStack,
                entryProvider = entryProvider,
                sceneStrategies = listOf(swipeDismissableSceneStrategy),
            )
        }
    }
}
```

Its dependencies are `androidx.wear.compose:compose-navigation3`, `androidx.navigation3:navigation3-runtime`, `androidx.navigation3:navigation3-ui` and `kotlinx-serialization-json`. [SAMPLE]

**Per-destination ViewModels.** By default, ViewModels are scoped to the Activity. To scope one to a back-stack entry (cleared when the entry is popped), add `androidx.lifecycle:lifecycle-viewmodel-navigation3` (2.11.1 stable) and pass entry decorators. If you pass custom decorators, you must also include the saveable-state decorator yourself [OFFICIAL — Wear Navigation 3 guide]:

```kotlin
NavDisplay(
    backStack = backStack,
    sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy<NavKey>()),
    entryDecorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
        rememberViewModelStoreNavEntryDecorator(),
    ),
    entryProvider = entryProvider {
        entry<PetHome> { PetRoute(viewModel = hiltViewModel()) }   // scoped to this NavEntry
    },
)
```

Rules:

- **Swipe-to-dismiss is the back gesture.** WO-V3 says "Allow users to swipe to close from almost all screens". The scene strategy (Nav3) or `SwipeDismissableNavHost` (Nav2) gives you this. **Never** use the mobile `androidx.navigation:navigation-compose` on Wear. [OFFICIAL]
- **Dialogs are not destinations.** Declare `AlertDialog` / `ConfirmationDialog` / `OpenOnPhoneDialog` inside the screen that opens it, controlled by a `visible` boolean (`rememberSaveable` or ViewModel state). The M3 dialogs bring their own animations and swipe-to-dismiss handling. [OFFICIAL]
- **Scaffold hierarchy** [OFFICIAL] [RELEASE-NOTES]:
  - `AppScaffold` sits at the root, above the navigation host.
  - `ScreenScaffold` wraps each screen. It receives the screen's `scrollState`, which drives the scroll indicator and the `TimeText` animation. It supplies percentage-based `contentPadding` and has an `edgeButton` slot.
  - In 1.8.0-alpha01 (alpha), new `AppScaffold`/`ScreenScaffold` overloads without a `timeText` parameter are "the recommended direction" for the new **System Status Bar**, falling back to the default `TimeText` on older builds. The existing overloads also migrate to the System Status Bar by default unless you pass a custom `timeText`.
- **State restoration.** WO-V5 requires restoring app state when the user resumes "within minutes". Navigation 3 keys are `@Serializable`, which makes the back stack saveable. [OFFICIAL] [INFERENCE]

### 4.4 Lists and components (Material 3 for Wear / M3 Expressive)

- **`TransformingLazyColumn` (TLC)** is the list to use. Its items scale and morph near the round edges. [OFFICIAL]
  - Use `Modifier.transformedHeight(this, transformationSpec)` together with `transformation = SurfaceTransformation(transformationSpec)`.
  - Use `Modifier.minimumVerticalContentPadding(…)` on the first and last items.
  - Share the `TransformingLazyColumnState` with `ScreenScaffold`.
  - Snapping: `TransformingLazyColumnDefaults.snapFlingBehavior(state)` and `RotaryScrollableDefaults.snapBehavior(state)` for the crown or bezel.
- `ScalingLazyColumn` (the older Wear list) still exists in `compose-foundation`. Current guides, samples and the "first app" page all use TLC. The "first app" page says to use TLC instead of `LazyColumn`. [OFFICIAL] [INFERENCE: treat `ScalingLazyColumn` as legacy for new code]
- **Rotary input** (crown or bezel) is handled by TLC's `rotaryScrollableBehavior`. The quality rule requiring rotary scrolling (WO-V7) was **removed on 2024-02-14**, but supporting it is still good UX. The Galaxy Watch5 Pro has a *touch* bezel, not a rotating one. [OFFICIAL] [INFERENCE about the device]
- **`EdgeButton`** goes in `ScreenScaffold(edgeButton = …)`, never as a list item. [OFFICIAL]
- **Material 3 Expressive** is "the latest design system for … the watch": a shape framework for round screens, spring motion, shape morphing, a third accent colour, and **Roboto Flex** variable fonts. It is delivered by `compose-material3`, which superseded `compose-material` ("Material 2.5") from 1.5.0-beta01. [OFFICIAL] [RELEASE-NOTES]
- **Previews and tests:**
  - Annotate every screen with `@WearPreviewDevices @WearPreviewFontScales`.
  - The samples use **Roborazzi** screenshot tests over `WearDevice.entries` (`./gradlew recordRoborazziDebug` / `verifyRoborazziDebug`). [OFFICIAL] [SAMPLE]
- **Measure performance on `release` builds.** "The default 'debug' build variant is unlikely to provide an accurate representation of your app's true performance, especially if your app uses Compose." [OFFICIAL]

### 4.5 Round-screen layout rules

These come from the quality checklist and the Compose screen-size guide [OFFICIAL]:

- **WO-V16 (watch shapes):** content fits the physical display, nothing overlaps, nothing is cut off by the edge, and the app works down to a 192 dp circle.
- **WO-V13:** **black background** for all apps and tiles. On OLED this is also the cheapest colour for the battery.
- **WO-V2:** touch targets of at least **48×48 dp**.
- **WO-V14:** at least **12 sp** for essential text and 10 sp for non-essential text.
- **WO-V1:** respect the user's font scale.
- **Percentage-based margins.** `ScreenScaffold` computes them and passes `contentPadding`. Prefer **scrolling layouts by default**, so content survives small screens and large fonts. Non-scrolling screens (a pet "stage", a media player) must follow the canonical responsive layouts in the Figma kits.
- **Breakpoint:** show extra content when `screenWidthDp >= 225`.

```kotlin
const val LARGE_DISPLAY_BREAKPOINT = 225
@Composable fun isLargeDisplay() =
    LocalConfiguration.current.screenWidthDp >= LARGE_DISPLAY_BREAKPOINT
```

For a pixel-art LCD (file 05), the 32×16-dot P1 matrix needs an **integer scale factor**, chosen at runtime from the actual pixel width so that dots stay crisp. Centre it inside the inscribed square of the circle: a 450 px circle has a ≈318 px inscribed square. Do not let it touch the round edge. [INFERENCE]

### 4.6 Horologist: what's still relevant

- **Status:** "a group of libraries that aim to supplement Wear OS developers with features that are commonly required … but not yet available". Two branches are maintained [SAMPLE — README]:
  - **0.7.x** (`release-0.7.x`): Wear Compose 1.5.x, stable. Latest **0.7.15**.
  - **0.8.x** (`main`): Wear Compose 1.6.x and AndroidX alphas, "will actively update … removing or changing APIs". Latest **0.8.4-alpha** on Maven Central (2026-08-10).
  - Both need minSdk 26, Kotlin 2.2 and JDK 17.
- **What moved into AndroidX** (no formal deprecation notice found) [INFERENCE from official docs]:
  - App/screen scaffolds → `androidx.wear.compose.material3.AppScaffold` / `ScreenScaffold`.
  - Responsive list padding → `ScreenScaffold` `contentPadding` + `minimumVerticalContentPadding`.
  - Coroutine tiles: the Tiles guide says "**always extend `Material3TileService` instead of the base `TileService` class or Horologist's `SuspendingTileService`**". [OFFICIAL]
- **Still useful:**
  - **Data Layer helpers**, which the official docs recommend for install, launch and companion detection flows. [OFFICIAL]
  - The media toolkit (not relevant here).
  - `horologist-composables` pickers.
  - `horologist-roboscreenshots`, used by the DataLayer sample. [SAMPLE]
- Horologist tracks Wear Compose one minor version behind the latest stable (0.8.x is on Wear Compose 1.6.x while 1.7.2 is stable). Pin compatible pairs, and avoid adding it unless a specific helper is needed. [INFERENCE]

---

## 5. Wear OS surfaces beyond the app

Wear OS has "more surfaces than mobile". "Each surface has its own use case. If more action is required, direct users into a fuller app experience." [OFFICIAL — Principles]

### 5.1 Tiles (ProtoLayout + Tiles Material 3)

- **What they are:** full-screen, **non-scrolling** glanceable pages in the carousel next to the watch face. They are rendered remotely by the system from a declarative layout description. [OFFICIAL]
- **Core rules** [OFFICIAL]:
  - Don't overcrowd. Tapping should open the app.
  - Define the layout declaratively.
  - **Don't fetch content frequently or start long-running work in the tile service.** Use WorkManager and cache results locally.
- **Dependencies (Tiles 1.6.2 / ProtoLayout 1.4.2)** [OFFICIAL]:

```kotlin
dependencies {
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-material3:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-expression:1.4.2")
    implementation("androidx.wear.tiles:tiles-tooling-preview:1.6.2")
    debugImplementation("androidx.wear.tiles:tiles-tooling:1.6.2")
    debugImplementation("androidx.wear.tiles:tiles-renderer:1.6.2")
    testImplementation("androidx.wear.tiles:tiles-testing:1.6.2")
}
```

  (The Tiles *release* page's sample block still lists the older `protolayout-material`. The Tiles *guide* uses `protolayout-material3`. Use the latter.) [RELEASE-NOTES] [OFFICIAL]
- **Use `Material3TileService`** (new in Tiles 1.6, 2026-03-25). It offers a single `suspend` function, a pre-configured `MaterialScope`, and automatic inlined-resource registration. Don't override `onTileResourcesRequest()`. [OFFICIAL] [RELEASE-NOTES]

```kotlin
class PetTileService : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile =
        tile(
            timeline = Timeline.fromLayoutElement(
                primaryLayout(
                    mainSlot = { text("Hello, World!".layoutString, typography = BODY_LARGE) }
                )
            )
        )
}
```

```xml
<service
    android:name=".tile.PetTileService"
    android:label="@string/tile_label"
    android:description="@string/tile_description"
    android:icon="@mipmap/ic_launcher"
    android:exported="true"
    android:permission="com.google.android.wearable.permission.BIND_TILE_PROVIDER">
    <intent-filter>
        <action android:name="androidx.wear.tiles.action.BIND_TILE_PROVIDER" />
    </intent-filter>
    <meta-data android:name="androidx.wear.tiles.PREVIEW"
        android:resource="@drawable/tile_preview" />
</service>
```

- **How tiles update** [OFFICIAL — "Show periodic updates"]:
  - Use **timelines** for predictable changes: `TimelineEntry` items with validity windows.
  - Use `setFreshnessIntervalMillis()` for periodic re-requests.
  - Push from your app with `TileService.getUpdater(context).requestUpdate(PetTileService::class.java)`, for example after WorkManager or the Data Layer changed the data.
  - Since Wear OS 6, enter/leave events are **batched** for apps targeting API 36. Use `onRecentInteractionEventsAsync()` and don't rely on real-time delivery.
  - Since Wear OS 6, all tiles on a device use the same system font. [OFFICIAL]
- **Quality:** WO-V9 requires a signed-out state (n/a here). **WO-V10 requires a tile preview image.** [OFFICIAL]

### 5.2 Wear Widgets (Wear OS 7+; alpha libraries)

- "The next step in the evolution of tiles". Widgets come in **SMALL (2×1)** and **LARGE (2×2)** containers, are built with **Remote Compose** (`RemoteBox`, `RemoteText`, `RemoteModifier`, `.rc` / `.rs` / `.rdp` conversions), and are served by `GlanceWearWidgetService` + `GlanceWearWidget.provideWidgetData()`. [OFFICIAL]
- **Requirements** [OFFICIAL] [RELEASE-NOTES]:
  - Protolayout renderer ≥ 1.6.1 on the device.
  - `compileSdk`/`targetSdk` **37**.
  - `androidx.glance.wear:wear:1.0.0-alpha24`, `androidx.compose.remote:remote-creation-compose:1.0.0-alpha25`, `androidx.wear.compose.remote:remote-material3:1.0.0-alpha17`.
- **Which surface the user sees** with Google's recommended **dual service (tile + widget, linked by the widget's `group` attribute)** [OFFICIAL]:

| Device | Result |
|---|---|
| Wear OS 3–6 (the Galaxy Watch5 Pro today) | **Tile** |
| Wear OS 7 without partial-height support (for example Pixel Watch) | **Tile** |
| Wear OS 7 with partial-height support (for example **Galaxy Watch**) | **Widget** |

  A single widget-only service also works through a compatibility mode: it is shown as a full-screen tile on Wear OS 4–6 and is **not supported on Wear OS 3**.
- **Status of tiles:** Google "will continue to support" Tiles/ProtoLayout "for some time". There is no end date and no formal deprecation. [OFFICIAL — Android Developers Blog, 2026-05-19]

### 5.3 Complications (data sources)

A complication data source exposes small data (text, ranged value, icon) that **any** watch face can show. This is the natural "pet status on the watch face" feature, and it needs no watch face of your own. [OFFICIAL] [INFERENCE]

```kotlin
// dependency: androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0
class PetComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val text = getLatestData()
        return ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(text).build(),
            contentDescription = PlainComplicationText.Builder(text).build(),
        ).build()
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? = /* preview */ null
}
```

```xml
<service
    android:name=".complication.PetComplicationService"
    android:exported="true"
    android:label="@string/complication_label"
    android:icon="@drawable/ic_pet_complication"
    android:permission="com.google.android.wearable.permission.BIND_COMPLICATION_PROVIDER">
    <intent-filter>
        <action android:name="android.support.wearable.complications.ACTION_COMPLICATION_UPDATE_REQUEST" />
    </intent-filter>
    <meta-data android:name="android.support.wearable.complications.SUPPORTED_TYPES"
        android:value="SHORT_TEXT,RANGED_VALUE,SMALL_IMAGE" />
    <!-- 0 = push-only; otherwise >= 300 s is enforced -->
    <meta-data android:name="android.support.wearable.complications.UPDATE_PERIOD_SECONDS"
        android:value="0" />
</service>
```

Rules [OFFICIAL]:

- **Update cadence:** the minimum period is **300 s**. Use `0` with push updates through `ComplicationDataSourceUpdateRequester.requestUpdate()`, no more often than every 5 minutes on average. Updates come even less often in ambient mode or when the watch is off-wrist.
- **Time-relative text:** for countdowns such as "next call in 12 min", use `TimeDifferenceComplicationText` / `TimeFormatComplicationText` instead of minute updates.
- **Future values:** if the pet's state can be predicted ahead, use `SuspendingTimelineComplicationDataSourceService` with a `ComplicationDataTimeline`.
- **Backup:** on Wear OS 5+, configured complications are backed up and restored when the app uses Auto Backup.

### 5.4 Watch faces

- **WFF is required:** "As of **January 2026**, the Watch Face Format is required for installing watch faces on all Wear OS devices." Watches that *launch* with Wear OS 6 already supported only WFF. [OFFICIAL]
- **The legacy library is deprecated:** in **androidx.wear.watchface 1.3.0 (2026-02-25)**, "The wear watchface APIs (watchface, watchface-client, … watchface-style) have been **deprecated in favor of the Wear Watchface Format**, and will eventually be removed from AndroidX. **The complication APIs are not deprecated and will remain.**" [RELEASE-NOTES]
- **WFF versions:** v1 needs Wear OS 4 / API 33, v2 Wear OS 5 / API 34, v3 Wear OS 5.1 / API 35, v4 Wear OS 6 / API 36, **v5 Wear OS 7 / API 37**. Declare the format version with `<property android:name="com.google.wear.watchface.format.version" android:value="4" />`, set `android:hasCode="false"`, and ship it in a **separate AAB**. [OFFICIAL]
- **Tools:** Watch Face Studio (Samsung, WYSIWYG), Watch Face Designer (Figma plugin), or hand-written XML in Android Studio. Validate with the open-source validator and memory tool (github.com/google/watchface). **Watch Face Push** lets an app install watch faces as a marketplace. [OFFICIAL]
- **Quality limits:**
  - Always-on mode lights at most **15 % of pixels** (WO-P7).
  - Memory: **10 MB ambient / 100 MB interactive** (WO-P8).
  - At most **8 complication slots** (WO-P10).
  - XML source of **≤ 10 MB** (WO-G11).
  - From 2026-07-15, a centred circular Play icon (WO-G4).

  [OFFICIAL]
- **For this project:** a WFF watch face cannot run game logic. It can show complications (including ours) and simple animations, but the pet simulation must live in the app. [INFERENCE]

### 5.5 Ongoing Activities, Live Updates and notifications

- **Ongoing Activity** (`androidx.wear:wear-ongoing:1.1.1`) attaches an ongoing notification to more surfaces: the watch-face icon and the recents launcher. **WO-V4:** long-running operations must use an `OngoingActivity` or a **Live Update**. [OFFICIAL]
- **Live Updates (Wear OS 7+)** use the same API as on phones (`Notification.ProgressStyle`, `setShortCriticalText`, chronometers). The Wear OS 7 features page calls them "the recommended upgrade path over the legacy Ongoing Activities API" for local update publishing on Wear OS 7 and higher. They can bridge from the phone, but "this is not guaranteed: OEMs can set their own configuration for bridging". `MetricStyle` is not supported on Wear. [OFFICIAL — versions/7/features, notifications/live-updates]
- **Notification bridging:** phone notifications are bridged to the watch by default. Wear OS 7.1 adds ranking and AI-summary sync and content-based matching with watch-local notifications, which works best when both apps use the **same package name**. [OFFICIAL]
- **For this project:** a pet "call" (hunger or attention alert) is a **watch-local notification**, posted by the watch app, which is the SSOT. Disable or deduplicate bridging from the phone so the user doesn't get two buzzes. An Ongoing Activity or Live Update only fits a timed mini-game session; a pet that "lives" permanently does not justify one. [INFERENCE]

### 5.6 Fit for a virtual pet

| Surface | Fit | Why |
|---|---|---|
| App (Compose for Wear) | **Core** | Care actions, mini-games, status screens. Short sessions |
| Tile (`Material3TileService`) | **High** | One swipe from the watch face: pet sprite or status icons, hunger/happy hearts, one primary action (feed / play → opens app). The timeline can pre-render predictable changes |
| Complication data source | **High** | `SHORT_TEXT` ("♥3 🍙2"), `RANGED_VALUE` (hunger meter), `SMALL_IMAGE` (attention icon). Works on any watch face, including Samsung's |
| Wear Widget | **Later** | Only relevant once the Watch5 Pro gets Wear OS 7. Libraries are alpha. Plan for the dual-service setup |
| WFF watch face | **Optional, separate product** | No code. It can embed our complication but cannot simulate the pet |
| Ongoing Activity / Live Update | **Low** | Only for timed sessions |
| Notifications | **Core** | Pet "calls", but rate-limited and watch-local |

---

## 6. Quality guidelines and Play requirements that shape the architecture

From developer.android.com/docs/quality-guidelines/wear-app-quality [OFFICIAL]:

| ID | Requirement | Architectural consequence |
|---|---|---|
| WO-P1 | Meet Play target-API rules | Wear `targetSdk` ≥ 35 since 2026-08-31 (≥ 36 for phone) |
| WO-P2 | Installs, launches, completes tasks without crashing | Test on the emulator and the real Watch5 Pro, release build |
| WO-P5 | Non-standalone apps: the companion must connect and work | If you choose `standalone=false`, the phone app becomes part of the review |
| WO-P6 | **No username/password entry on the watch** | Any login must go through the phone, OAuth/PKCE or a QR code. Avoid accounts entirely for v1 |
| WO-V3 | Swipe-to-dismiss on almost all screens | Wear navigation (Nav3 scene strategy) |
| WO-V4 | Ongoing operations use OngoingActivity / Live Update | Only if a long session exists |
| WO-V5 | Preserve state when leaving the foreground | SSOT in Room/DataStore; serialisable back stack |
| WO-V6 | Correct launcher icon and name | |
| WO-V8 | Show the scroll bar while scrolling | `ScreenScaffold(scrollState = …)` |
| WO-V10 | Tile preview image | `androidx.wear.tiles.PREVIEW` meta-data |
| WO-V13/V14/V15/V16, V1/V2 | Black background, ≥ 12 sp text, branded splash, round-safe layouts, font scaling, 48 dp targets | Wear M3 defaults + `ScreenScaffold` padding |
| WO-G2 | Listing lists main features and mentions tiles/complications if included. "Do not mention Android Wear" | Store copy |
| WO-G5 | At least one 1:1 Wear screenshot, no device frames | Use Studio's "Play Store Compatible" screenshot |
| WO-G7 | **Same package name and signing key** for phone + watch | §3.3 |
| 64-bit | All Wear OS apps must support 64-bit since **2026-09-15** | Pure Kotlin is automatically compliant |
| WFF | Required for all watch faces since **January 2026** | §5.4 |

> **Doc conflict:** the packaging page still lists "Doesn't mention 'Wear OS' in the Play Store listing" as a common rejection reason. The quality checklist's version history says that requirement was **removed on 2026-03-12**. Mentioning "Wear OS" is harmless, so do it anyway. [OFFICIAL] [INFERENCE]

The quality checklist also says: "Test your app … on a watch running Wear OS 3.0 or higher", and use **Firebase Test Lab** (physical Pixel Watch devices) for standalone-app tests. [OFFICIAL]

---

## 7. Deprecated or superseded (with dates)

| Old | Replacement | When / evidence |
|---|---|---|
| Java-first Android development | Kotlin-first | Since 2019 [OFFICIAL] |
| XML Views for new UI (phone and watch) | Jetpack Compose / Compose for Wear OS | "Strongly recommended" in the current architecture recommendations [OFFICIAL] |
| `androidx.wear.compose:compose-material` ("Material 2.5") | `compose-material3` (M3 Expressive) | From Wear Compose 1.5.0-beta01 (2025) [RELEASE-NOTES] |
| `compose-navigation` (Nav2, `SwipeDismissableNavHost`) | `compose-navigation3` + `SwipeDismissableSceneStrategy` (labelled "recommended") | Added 1.6.0-alpha07 (2025-12-17), stable 1.6.0 (2026-03-25). Nav2 still supported, but its guide is now filed under "Legacy navigation" [RELEASE-NOTES] [OFFICIAL] |
| `ScalingLazyColumn` for new lists | `TransformingLazyColumn` | Current guides and samples [OFFICIAL] [INFERENCE: not formally deprecated] |
| `AppScaffold`/`ScreenScaffold` `timeText` slot | System Status Bar overloads | 1.8.0-alpha01 (2026-10-07, alpha) [RELEASE-NOTES] |
| Horologist `SuspendingTileService`; base `TileService` for M3 tiles | `Material3TileService` | Tiles 1.6.0 (2026-03-25) [OFFICIAL] [RELEASE-NOTES] |
| `protolayout-material` (M2.5 tile components) | `protolayout-material3` | ProtoLayout 1.3.0 (2025-06-04) introduced M3 [RELEASE-NOTES] |
| Full-screen Tiles (on Wear OS 7 partial-height devices) | Wear Widgets (Glance Wear + Remote Compose) | Wear OS 7 (2026). Tiles "continue to be supported for some time" [OFFICIAL] |
| Ongoing Activity API (local, Wear OS 7+) | Live Updates | Wear OS 7 (2026). Ongoing Activity still valid for Wear OS ≤ 6 [OFFICIAL] |
| Jetpack Watch Face rendering libs (`watchface`, `-client`, `-editor`, `-style`, `-complications-rendering`, `-data`) | Watch Face Format | Deprecated in 1.3.0 (**2026-02-25**). WFF required on all devices from **January 2026**. Complication APIs kept [RELEASE-NOTES] [OFFICIAL] |
| `org.jetbrains.kotlin.android` plugin; `kotlinOptions {}` | AGP built-in Kotlin; `kotlin { compilerOptions {} }` | AGP 9.0. The opt-out disappears in AGP 10 [OFFICIAL] |
| `kotlin-kapt` | KSP (or temporary `com.android.legacy-kapt`) | AGP 9.0 [OFFICIAL] |
| AndroidX `compose.compiler` artifact | Kotlin `org.jetbrains.kotlin.plugin.compose` | Last AndroidX release 1.5.15 (2024-08-07) [RELEASE-NOTES] |
| `BODY_SENSORS` / `BODY_SENSORS_BACKGROUND` | `android.permission.health.READ_HEART_RATE` etc. | Apps targeting API 36 / Wear OS 6 [OFFICIAL] (n/a to us) |
| `hiltViewModel()` from `hilt-navigation-compose` | `androidx.hilt:hilt-lifecycle-viewmodel-compose` | AndroidX Hilt 1.3.0 [RELEASE-NOTES] |
| Dagger/Hilt Gradle plugin ≤ 2.58 (no AGP 9 support) | Dagger ≥ 2.59 (AGP 9 required) | Dagger 2.59, 2026-01-21 [RELEASE-NOTES] |

---

## Recommendations for this project

Concrete choices for a P1-faithful virtual pet on a Galaxy Watch5 Pro with an Android phone companion. All of these are [INFERENCE] built on the evidence above.

1. **Language and UI.**
   - 100 % Kotlin.
   - Watch UI: Compose for Wear OS with **`compose-material3` 1.7.2** (stable), `compose-foundation`, `compose-navigation3`, `compose-ui-tooling`.
   - Phone UI: mobile Compose through **BOM 2026.12.00** with Material 3 1.5.0.
   - No XML Views, no NDK, no KMP for now. Keep the engine pure Kotlin so KMP stays possible later.
   - Draw the retro LCD with Compose `Canvas` at an integer pixel scale (see file 05).
2. **Toolchain pins** (re-verify on the day you start):
   - Android Studio Rabbit 3 | 2026.2.3.
   - AGP **9.5.3**, Gradle **9.6.0**, JDK 17.
   - Kotlin **2.5.0**: declare `org.jetbrains.kotlin.plugin.compose` and `…plugin.serialization` at 2.5.0, which aligns built-in KGP. JetBrains' table only lists AGP up to 9.4.1 as fully supported for KGP 2.5.0. If the build misbehaves, either pin AGP 9.4.x or wait for the table to catch up; do not drop below KGP 2.2.10, which AGP 9 rejects.
   - **KSP** (no kapt).
   - Version catalog plus a small `build-logic` convention plugin for the shared `android {}` block.
   - Do **not** apply `org.jetbrains.kotlin.android`.
3. **SDK levels.**
   - `:wear`: `compileSdk` **37.1** (`release(37) { minorApiLevel = 1 }`, required by Compose UI 1.13.x / BOM 2026.12.00), `targetSdk = 37`, `minSdk = 30` (Wear OS 3+). The Watch5 Pro is on Wear OS 6 (API 36), and minSdk 30 still covers un-updated Wear OS 3/4 watches. Raise minSdk to 33 only if you need WFF or API-33 complication features in the app module.
   - `:mobile`: `compileSdk` 37.1, `targetSdk = 37`, `minSdk = 26`.
   - Plan the move to `compileSdk 37.2` when adopting Wear Compose 1.8.
4. **Modules.** `:core:engine` (pure Kotlin), `:core:model` (pure Kotlin, `@Serializable` DTOs), `:core:data` (Room or Proto/Preferences DataStore + `PetRepository`), `:core:sync` (Data Layer paths and capability names), `:wear`, `:mobile`. Add `:watchface` (WFF, `hasCode="false"`, separate AAB) only if a pet watch face is wanted.
5. **Identity.**
   - Same `applicationId` in `:wear` and `:mobile`; different `namespace`.
   - One upload key and Play App Signing.
   - Never mix debug and release builds across the two devices while testing the Data Layer.
6. **App model.**
   - Ship the watch app as **standalone = true (hybrid behaviour)**: the pet lives and is fully playable on the watch.
   - The phone companion is optional: a larger status view, history, settings, backup/"pet transfer". Google recommends this model, and it keeps WO-P5 out of review scope.
   - Use `CapabilityClient` to light up phone features only when the phone app is present.
7. **SSOT and time.**
   - The **watch** owns pet state in Room or DataStore.
   - The engine exposes `advance(elapsedAwakeMinutes)`, which replays file 10's minute handler deterministically.
   - Every entry point calls it before reading: the Activity, tile, complication, notification worker and Data Layer service.
   - The phone **mirrors** state through `DataClient` (a `DataItem` at for example `/pet/state`) and sends care commands through `MessageClient`. It never simulates independently.
8. **Architecture.**
   - Google's layered and UDF guidance: `PetViewModel` exposes `uiState: StateFlow` with `stateIn(WhileSubscribed(5_000))`, and the UI uses `collectAsStateWithLifecycle()`. Event handling updates state rather than emitting one-shot events.
   - **Hilt** (AndroidX Hilt 1.4.0 + Dagger 2.61; Dagger ≥ 2.59 is mandatory with AGP 9, so do not copy the 2.57.1 from the Hilt setup page) on the Activity, `Material3TileService`, the complication service, `WearableListenerService` and `HiltWorker`s. This app qualifies for Hilt under Google's rule: multiple entry points plus WorkManager.
   - Use fakes for the repository in tests, and JVM unit tests for the engine against file 10's tables.
9. **Watch screen structure.**
   - `MainActivity` (single Activity, `installSplashScreen()`) → `AppScaffold` → `NavDisplay` + `rememberSwipeDismissableSceneStrategy()`.
   - Destinations: `PetHome` (non-scrolling LCD stage with an `EdgeButton` "Care"), `CareMenu` (TLC with feed/play/clean/medicine/discipline/lights), `Status` (TLC), `MiniGame`, `Settings`.
   - Confirmation dialogs live inside screens, not as destinations.
   - If a screen needs its own ViewModel lifetime, add `rememberSaveableStateHolderNavEntryDecorator()` + `rememberViewModelStoreNavEntryDecorator()` (from `lifecycle-viewmodel-navigation3`) to `NavDisplay`. Otherwise Activity-scoped ViewModels are fine for a five-screen app.
   - Use `@WearPreviewDevices @WearPreviewFontScales` previews and Roborazzi screenshots.
10. **Surfaces, in order of value.**
    1. App.
    2. **Complication data source** (`SHORT_TEXT` + `RANGED_VALUE` + `SMALL_IMAGE`, `UPDATE_PERIOD_SECONDS = 0`, push on state change, at most one push per ~5 min).
    3. **`Material3TileService`** (pet sprite, hunger/happy indicators, one tap into the app; preview image for WO-V10).
    4. Later, a **Wear Widget** in the dual-service setup (`group` → the tile) once the Watch5 Pro gets Wear OS 7 and Glance Wear reaches beta or stable.
    5. Skip Ongoing Activities except for timed mini-games.
11. **Pin Horologist only if needed.** Probably only the Data Layer helpers for "install on the other device" flows, on the stable 0.7.x branch, checking Wear Compose compatibility. Everything else is in AndroidX now.
12. **Release hygiene.**
    - R8 full mode and Baseline Profiles in both apps.
    - Measure on release builds on the real watch.
    - Version codes unique per form factor (for example `37` + product + build + form-factor digit).
    - Closed testing track first, then opt in to Wear OS review.
    - Listing: mention Wear OS, the tile and the complication; 1:1 Wear screenshots.

Minimal catalog excerpt reflecting these pins:

```toml
[versions]
agp = "9.5.3"
kotlin = "2.5.0"
ksp = "2.3.15"
composeBom = "2026.12.00"
wearCompose = "1.7.2"
navigation3 = "1.2.2"
lifecycle = "2.11.1"
activityCompose = "1.13.0"
wearTiles = "1.6.2"
protolayout = "1.4.2"
watchfaceComplications = "1.3.0"
playServicesWearable = "20.0.1"
room = "2.8.5"
datastore = "1.3.0"
work = "2.12.0"
hilt = "2.61"
androidxHilt = "1.4.0"
coroutines = "1.11.0"
serialization = "1.13.0"
coreSplashscreen = "1.2.0"

[libraries]
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
wear-compose-material3 = { module = "androidx.wear.compose:compose-material3", version.ref = "wearCompose" }
wear-compose-foundation = { module = "androidx.wear.compose:compose-foundation", version.ref = "wearCompose" }
wear-compose-navigation3 = { module = "androidx.wear.compose:compose-navigation3", version.ref = "wearCompose" }
wear-compose-ui-tooling = { module = "androidx.wear.compose:compose-ui-tooling", version.ref = "wearCompose" }
navigation3-runtime = { module = "androidx.navigation3:navigation3-runtime", version.ref = "navigation3" }
navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version.ref = "navigation3" }
lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
lifecycle-viewmodel-navigation3 = { module = "androidx.lifecycle:lifecycle-viewmodel-navigation3", version.ref = "lifecycle" }
wear-tiles = { module = "androidx.wear.tiles:tiles", version.ref = "wearTiles" }
wear-tiles-tooling-preview = { module = "androidx.wear.tiles:tiles-tooling-preview", version.ref = "wearTiles" }
protolayout = { module = "androidx.wear.protolayout:protolayout", version.ref = "protolayout" }
protolayout-material3 = { module = "androidx.wear.protolayout:protolayout-material3", version.ref = "protolayout" }
protolayout-expression = { module = "androidx.wear.protolayout:protolayout-expression", version.ref = "protolayout" }
complications-data-source-ktx = { module = "androidx.wear.watchface:watchface-complications-data-source-ktx", version.ref = "watchfaceComplications" }
play-services-wearable = { module = "com.google.android.gms:play-services-wearable", version.ref = "playServicesWearable" }
kotlinx-coroutines-play-services = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-play-services", version.ref = "coroutines" }
room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
datastore = { module = "androidx.datastore:datastore", version.ref = "datastore" }
work-runtime = { module = "androidx.work:work-runtime", version.ref = "work" }
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-compiler", version.ref = "hilt" }
androidx-hilt-viewmodel-compose = { module = "androidx.hilt:hilt-lifecycle-viewmodel-compose", version.ref = "androidxHilt" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
core-splashscreen = { module = "androidx.core:core-splashscreen", version.ref = "coreSplashscreen" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
```

(`core-splashscreen` 1.2.0 and `ksp` 2.3.15 were read from Maven metadata, not from a docs page. The other values come from the release pages listed in §0.)

---

## Open questions / uncertainties

1. **Wear OS 7 on the Galaxy Watch5 Pro.** Secondary sources (SamMobile, Aug 2026; 9to5Google, Nov 2026) say One UI 9 Watch / Wear OS 7 is planned for the Watch5 series, but there was no beta for it as of 2026-11-24. Until it ships, the device is Wear OS 6 / API 36: Tiles, not Widgets; Ongoing Activities, not Live Updates. I did not find a developer.samsung.com page confirming per-model OS support.
2. **Exact dp width and density of the Watch5 Pro** (≈225 dp at 320 dpi) is inferred. Measure with `adb shell wm size` / `wm density`. It decides which side of the 225 dp breakpoint the device falls on.
3. **Hilt + AGP 9 built-in Kotlin (partly resolved).** Dagger's release notes settle the version question: 2.59 (2026-01-21) added AGP 9 support to the Hilt Gradle plugin and made AGP 9 a requirement, and 2.59.1 set the minimum AGP to 9.0.0. Use Dagger ≥ 2.59 (2.61 current), not the 2.57.1 still shown on the Hilt setup page. Still open: an explicit statement that Hilt + KSP is tested against AGP 9.5 with KGP 2.5.0. The 2.59 notes also warn about `enableJetifier=true` with AGP 9. Manual DI remains the fallback, and Google accepts it for simple apps.
4. **Navigation 3 ViewModel scoping on Wear (resolved).** The Wear Navigation 3 guide uses `rememberSaveableStateHolderNavEntryDecorator()` + `rememberViewModelStoreNavEntryDecorator()` from `androidx.lifecycle:lifecycle-viewmodel-navigation3` (stable 2.11.1); see §4.3. Not verified: whether `hiltViewModel()` from `hilt-lifecycle-viewmodel-compose` 1.4.0 picks up the entry-scoped store in every case (it reads `LocalViewModelStoreOwner`, so it should). [INFERENCE]
5. **Doc inconsistencies** (§2.4, §6, §4.3):
   - The quality page and the standalone page still state an API 34 target requirement.
   - The packaging page still lists "must mention Wear OS" as a rejection reason.
   - The "Create your first app" page still recommends `SwipeDismissableNavHost` (Nav2), while the dedicated Wear Navigation 3 guide and the release notes recommend Navigation 3. The Wear Navigation 3 guide pins Navigation 3 alphas (1.3.0-alpha06).
   - The Hilt setup page shows Dagger 2.57.1, which does not support AGP 9.

   I treated the newest dated source as authoritative in each case.
6. **`<uses-library android:name="com.google.android.wearable" android:required="true"/>`** appears in the official ComposeStarter manifest, but I did not find it in the current standalone or packaging guides. Its necessity for a Compose-only app is unverified. Keeping it matches the sample.
7. **The Wear Widgets libraries are alpha** (Glance Wear 1.0.0-alpha24, Remote Compose 1.0.0-alpha25). Their APIs, the minimum renderer version and the Play quality rules for widgets may change before stable.
8. **Horologist's future.** No formal deprecation notice exists, but its main features moved into AndroidX. Whether 0.8.x will ever go stable is unknown.
9. **Play Console UI wording** (for example a "dedicated Wear OS track" vs "Form factors → Add form factor") changes often. The steps here are from the current packaging page only. I did not log in to the Console.
10. **KGP 2.5.0 with AGP 9.5.3** is outside JetBrains' published "fully supported" range (AGP ≤ 9.4.1). It is likely fine in practice, but this is unverified until the project builds.
11. **Watch5 Pro 32/64-bit userspace.** Not needed for a pure-Kotlin app, so I did not verify it. It would matter only if native code (for example tamalib) is added. Pure-Kotlin apps already meet the 2026-09-15 64-bit requirement.

---

## Sources

Official Google documentation [official]:

- https://developer.android.com/kotlin/first [official]
- https://developer.android.com/kotlin/multiplatform [official]
- https://developer.android.com/ndk/guides [official]
- https://developer.android.com/google/play/requirements/target-sdk [official]
- https://developer.android.com/google/play/requirements/64-bit [official]
- https://developer.android.com/topic/architecture [official]
- https://developer.android.com/topic/architecture/recommendations [official]
- https://developer.android.com/topic/modularization/patterns [official]
- https://developer.android.com/build/migrate-to-built-in-kotlin [official]
- https://developer.android.com/build/migrate-to-catalogs [official]
- https://developer.android.com/build/releases/gradle-plugin [official]
- https://developer.android.com/build/releases/agp-9-6-0-release-notes [official]
- https://developer.android.com/build/releases/about-agp [official]
- https://developer.android.com/studio/releases [official]
- https://developer.android.com/training/dependency-injection/hilt-android [official]
- https://developer.android.com/training/wearables/apps/creating [official]
- https://developer.android.com/training/wearables/apps/standalone-apps [official]
- https://developer.android.com/training/wearables/packaging [official]
- https://developer.android.com/training/wearables/principles [official]
- https://developer.android.com/training/wearables/get-started/connect-phone [official]
- https://developer.android.com/training/wearables/versions (Wear OS 7.1 page) [official]
- https://developer.android.com/training/wearables/versions/6 and https://developer.android.com/training/wearables/versions/6/changes [official]
- https://developer.android.com/training/wearables/versions/7, https://developer.android.com/training/wearables/versions/7/changes, https://developer.android.com/training/wearables/versions/7/features, https://developer.android.com/training/wearables/versions/7/setup [official]
- https://developer.android.com/training/wearables/compose [official]
- https://developer.android.com/training/wearables/compose/navigation (legacy Nav2 guide) [official]
- https://developer.android.com/training/wearables/compose/navigation3 [official]
- https://developer.android.com/training/wearables/compose/migrate-to-navigation3 [official]
- https://developer.android.com/training/wearables/versions/7/features [official]
- https://developer.android.com/training/wearables/ongoing-activity [official]
- https://developer.android.com/guide/app-bundle [official]
- https://developer.android.com/jetpack/androidx/releases/compose-ui [official]
- https://kotlinlang.org/docs/gradle-configure-project.html (KGP ↔ Gradle/AGP compatibility table) [official — JetBrains]
- https://github.com/google/dagger/releases (Dagger 2.58–2.61 notes on AGP 9) [official — Google repo]
- https://developer.android.com/training/wearables/compose/lists [official]
- https://developer.android.com/training/wearables/compose/screen-size [official]
- https://developer.android.com/design/ui/wear/guides/get-started [official]
- https://developer.android.com/training/wearables/tiles [official]
- https://developer.android.com/training/wearables/tiles/get_started [official]
- https://developer.android.com/training/wearables/tiles/update [official]
- https://developer.android.com/training/wearables/widgets [official]
- https://developer.android.com/training/wearables/widgets/get_started [official]
- https://developer.android.com/training/wearables/widgets/migration [official]
- https://developer.android.com/training/wearables/complications/exposing-data [official]
- https://developer.android.com/training/wearables/wff [official]
- https://developer.android.com/training/wearables/wff/setup [official]
- https://developer.android.com/training/wearables/notifications/live-updates [official]
- https://developer.android.com/training/wearables/data/overview [official]
- https://developer.android.com/docs/quality-guidelines/wear-app-quality [official]
- https://android-developers.googleblog.com/2026/05/whats-new-wear-os-7.html [official]

Release notes and repository metadata [official]:

- https://developer.android.com/jetpack/androidx/releases/wear-compose [official]
- https://developer.android.com/jetpack/androidx/releases/wear-tiles [official]
- https://developer.android.com/jetpack/androidx/releases/wear-protolayout [official]
- https://developer.android.com/jetpack/androidx/releases/wear-watchface [official]
- https://developer.android.com/jetpack/androidx/releases/wear [official]
- https://developer.android.com/jetpack/androidx/releases/glance-wear [official]
- https://developer.android.com/jetpack/androidx/releases/compose-remote [official]
- https://developer.android.com/jetpack/androidx/releases/navigation3 [official]
- https://developer.android.com/jetpack/androidx/releases/compose [official]
- https://developer.android.com/jetpack/androidx/releases/lifecycle [official]
- https://developer.android.com/jetpack/androidx/releases/room [official]
- https://developer.android.com/jetpack/androidx/releases/datastore [official]
- https://developer.android.com/jetpack/androidx/releases/work [official]
- https://developer.android.com/jetpack/androidx/releases/hilt [official]
- https://kotlinlang.org/docs/releases.html [official — JetBrains]
- https://dl.google.com/android/maven2/ (maven-metadata.xml for compose-bom, play-services-wearable, com.android.tools.build:gradle, activity-compose, navigation3, core-splashscreen, lifecycle-viewmodel-navigation3; compose-bom 2026.12.00 POM; AAR `aar-metadata.properties` and manifest minSdk of compose ui-android 1.13.1, wear compose-material3 / compose-navigation3 1.7.2, tiles 1.6.2, protolayout 1.4.2, glance-wear 1.0.0-alpha24, remote-creation-compose 1.0.0-alpha25, navigation3-ui 1.2.2) [official]
- https://repo1.maven.org/maven2/ (maven-metadata.xml for horologist, hilt-android, kotlin-stdlib, ksp, kotlinx libraries) [official — Maven Central]

Official samples [official]:

- https://github.com/android/wear-os-samples (README; ComposeStarter `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `MainActivity.kt`; DataLayer `settings.gradle`, `Application/build.gradle.kts`, `Wearable/build.gradle.kts`, `gradle/libs.versions.toml`) [official]
- https://github.com/google/horologist (README) [official]

Samsung [official]:

- https://news.samsung.com/global/samsung-leads-holistic-health-innovation-with-galaxy-watch5-and-galaxy-watch5-pro (Watch5 Pro spec sheet: 1.4" 450×450, Exynos W920, 1.5 GB RAM, 590 mAh, Wear OS 3.5 at launch) [official]
- https://developer.samsung.com/sdp/blog/en/2023/10/31/from-wrist-to-hand-develop-a-companion-app-for-your-wearable-application (multi-module phone + Wear project, identical applicationId) [official — Samsung developer blog; seen in search results only, not fetched in full]

Secondary [secondary]:

- https://www.droid-life.com/2025/12/09/galaxy-watch-5-pro-gets-one-ui-8-update-in-us/ [secondary]
- https://www.sammobile.com/news/galaxy-watch-5-watch-5-pro-get-one-ui-8-watch-update-in-the-us/ [secondary]
- https://www.sammobile.com/news/samsung-galaxy-watch-one-ui-9-watch-wear-os-7-eligibility/ [secondary]
- https://9to5google.com/2026/11/24/samsung-galaxy-watch-wear-os-7-rollout [secondary]
- https://forum.developer.samsung.com/t/impossible-to-send-data-from-wearos-app-to-phone-app-kotin-with-data/37830 (package-name mismatch pitfall) [secondary]
- https://capgo.app/docs/plugins/watch/wear-os-app-setup/ (namespace vs applicationId note, cross-platform wrapper context) [secondary]

---

## Verification log

An adversarial re-check on 2026-12-15. The official pages, release notes, Maven metadata, published AAR metadata and official sample build files were fetched again, and every version number, API name and snippet in this file was compared against them.

### Corrections made

1. **The Compose BOM note was stale.**
   - Was: "The Wear Compose docs snippet still shows BOM `2026.11.01`".
   - Now: that page uses `2026.12.00`.
   - Source: https://developer.android.com/training/wearables/compose
2. **The `compileSdk = 37` snippets would not build.**
   - Was: `:wear` and `:mobile` set `compileSdk = 37`.
   - Problem: Compose UI 1.13.x (BOM `2026.12.00`, also used by the official Wear setup snippet) requires compileSdk **37.1**. Compose UI raised it in 1.13.0-alpha03, and the `ui-android` 1.13.1 AAR metadata says `minCompileSdk=37`, `minCompileMinorSdk=1`, `minAndroidGradlePluginVersion=9.1.0`. With plain 37, the AAR metadata check fails.
   - Fix: both module snippets, the Recommendations and §2.4 now use `compileSdk { version = release(37) { minorApiLevel = 1 } }`.
   - Sources: https://developer.android.com/jetpack/androidx/releases/compose-ui and https://dl.google.com/android/maven2/androidx/compose/ui/ui-android/1.13.1/
3. **The library minSdk floors were wrong.**
   - Was: "Tiles, ProtoLayout, Navigation 3 … default minSdk 23" and "Remote Compose's default minSdk is 24".
   - Now, from the published AAR manifests: Tiles 1.6.2, ProtoLayout and `protolayout-material3` 1.4.2, and `watchface-complications-data-source-ktx` 1.3.0 have minSdk **26**. Wear Compose 1.7.2 has 25, Navigation 3 UI 1.2.2 has 24, Lifecycle 2.11.1 has 23, and Remote Compose alpha25 and Glance Wear alpha24 have **29**. The "21 → 23" change in the release notes is the AndroidX default, which these libraries override.
   - Source: https://dl.google.com/android/maven2/ (AAR manifests)
4. **The navigation "doc lag" claim was wrong.**
   - Was: "the Wear navigation guide page still documents only Nav2".
   - Now: a dedicated Wear Navigation 3 guide and a migration guide exist, and the Nav2 page is filed under "Legacy navigation". Only "Create your first app" still says to use `SwipeDismissableNavHost`.
   - Sources: https://developer.android.com/training/wearables/compose/navigation3, https://developer.android.com/training/wearables/compose/migrate-to-navigation3, https://developer.android.com/training/wearables/apps/creating
5. **Open question 4 (Nav3 ViewModel scoping) is resolved.**
   - The API is `rememberSaveableStateHolderNavEntryDecorator()` + `rememberViewModelStoreNavEntryDecorator()` from `androidx.lifecycle:lifecycle-viewmodel-navigation3`, which is stable at 2.11.1. A snippet and a catalog entry were added.
   - Also noted: the Wear Nav3 guide pins Navigation 3 1.3.0-alpha06, but `compose-navigation3` 1.7.2's POM only requires Navigation 3 1.0.0, so the stable 1.2.2 is enough.
   - Source: https://developer.android.com/training/wearables/compose/navigation3
6. **Open question 3 (Hilt + AGP 9) is mostly resolved.**
   - Dagger 2.58 held back AGP 9 support. Dagger 2.59 (2026-01-21) added it to the Hilt Gradle plugin and made AGP 9 a requirement, and 2.59.1 set the minimum AGP to 9.0.0.
   - So the Hilt setup page's 2.57.1 must **not** be copied for an AGP 9 project. Use Dagger 2.61. Added to §0, §7, the Recommendations and the Open questions.
   - Source: https://github.com/google/dagger/releases
7. **The KGP/AGP compatibility caveat was missing.**
   - JetBrains' table lists KGP 2.5.0 as fully supported only up to AGP 9.4.1 (Gradle 8.14–9.8.1). The recommended AGP 9.5.3 + KGP 2.5.0 pairing is outside it.
   - Added to the TL;DR, §0, §2.2, the Recommendations and the Open questions.
   - Source: https://kotlinlang.org/docs/gradle-configure-project.html
8. **The Play target-SDK quote was trimmed in a misleading way.**
   - It is now quoted in full, with the Wear meaning spelled out: new uploads need targetSdk ≥ 35, and an existing Wear app stays visible to new users on newer watches only if it targets ≥ 34.
   - Source: https://developer.android.com/google/play/requirements/target-sdk
9. **Source attribution fixes.**
   - The 64-bit Wear requirement comes from the Wear app quality page (added there 2026-04-01), not from the generic 64-bit page.
   - The Live Updates "recommended upgrade path" quote comes from the Wear OS 7 features page. The OEM-bridging caveat ("not guaranteed") was added.
   - Sources: https://developer.android.com/docs/quality-guidelines/wear-app-quality, https://developer.android.com/training/wearables/versions/7/features, https://developer.android.com/training/wearables/notifications/live-updates
10. **The System Status Bar wording was tightened (1.8.0-alpha01).** Both the new overloads without `timeText` and the existing overloads move to the System Status Bar unless you pass a custom `timeText`.
    - Source: https://developer.android.com/jetpack/androidx/releases/wear-compose
11. **Missing point added: AAB upload format.** New Play apps must be published as Android App Bundles (since August 2021), even though the Wear packaging page says "APKs".
    - Source: https://developer.android.com/guide/app-bundle

### Claims re-checked and confirmed (unchanged)

- **Kotlin-first and Java support:** the "Kotlin-first since 2019" quote and the Java support table (Compose / multiplatform / compiler plugins = "No"). The Google Home figures (33 % less code, 30 % fewer NPE crashes).
- **KMP:** "officially supported … stable and production-ready". watchOS is Tier 3.
- **NDK:** "may not be appropriate for most novice Android programmers".
- **Toolchain:**
  - Android Studio Rabbit 3 | 2026.2.3 (build 2026.2.3.6) supports AGP 7.1–9.5.
  - The minimum Studio/AGP per API level: 37.2 → Quail 4 + 9.4.0; 37.1 → Quail 4 + 9.3.1; 37.0 → Panda 3 Patch 1 + 9.1.1; 36 → Meerkat Patch 1 + 8.9.1.
  - AGP 9.5.3 is the latest stable. AGP 9.5 needs Gradle 9.6.0, Build Tools 36.0.0, JDK 17, NDK 28.2.13676358 and max API 37.
  - AGP 9.6.0-alpha09 needs Gradle 9.9.3 and Build Tools 37.0.0, with default KGP 2.5.0.
- **Built-in Kotlin:**
  - Remove kotlin-android; kapt is incompatible (use KSP or `com.android.legacy-kapt`).
  - `kotlin { compilerOptions }`, with `jvmTarget` defaulting to `targetCompatibility`.
  - Default KGP is 2.2.10 for AGP 9.0–9.5 and 2.5.0 from AGP 9.6.
  - The opt-out is removed in AGP 10, and the KMP plugin restriction applies.
- **Library versions and dates:**
  - Kotlin 2.5.0 (2026-12-02) and 2.4.21 (2026-10-08).
  - Wear Compose 1.7.2 (2026-11-18) and 1.8.0-alpha05 (2026-12-02); the "recommended" Nav3 label and the "DO NOT INCLUDE" note.
  - `compose-navigation3` added in 1.6.0-alpha07 (2025-12-17); 1.6.0 released 2026-03-25; `LocalAmbientModeManager` in 1.6.
  - Tiles 1.6.2 / ProtoLayout 1.4.2 (2026-07-29); `Material3TileService` in Tiles 1.6.0 (2026-03-25); ProtoLayout 1.3.0 (2025-06-04).
  - Watchface 1.3.0 deprecation (2026-02-25, complication APIs kept).
  - Glance Wear 1.0.0-alpha24, Remote Compose 1.0.0-alpha25, `remote-material3` 1.0.0-alpha17; the `androidx.wear:*` group versions.
  - `play-services-wearable` 20.0.1; Navigation 3 1.2.2 / 1.3.0-alpha06; Lifecycle 2.11.1; Room 2.8.5; DataStore 1.3.0; WorkManager 2.12.0; AndroidX Hilt 1.4.0 (`hiltViewModel()` moved in 1.3.0).
  - Dagger 2.61; KSP 2.3.15; coroutines 1.11.0; serialization 1.13.0; `activity-compose` 1.13.0; `core-splashscreen` 1.2.0.
  - Horologist 0.7.15 / 0.8.4-alpha and its README branch table (minSdk 26, Kotlin 2.2, JDK 17).
- **Wear OS versions:**
  - Wear OS 7.1 = Android 17 QPR2, API 37.2 (`CINNAMON_BUN_2`), released 2026-12-02; emulator build `CP4A.261205.006.E1` (x86_64 and arm64-v8a).
  - The 37.2 compileSdk DSL and the `SDK_INT` → `SDK_INT_FULL` guard.
  - The WFF version ↔ Wear OS ↔ API table (v1–v5 = 33–37).
  - "As of January 2026 WFF required"; Wear OS 6 launch devices support only WFF.
- **Quality and Play:**
  - Quality page items WO-V1…V16, WO-P1…P10 and WO-G2/G4/G5/G7/G11. The WO-V7 removal (2024-02-14), the WO-G2 "mention Wear OS" removal (2026-03-12), and the stale "API 34" text.
  - Packaging page: Multi-APK, the version-code example `361520203`, the `uses-feature` caution, the Console steps, and the stale "mention Wear OS" rejection reason.
- **Standalone and Data Layer:**
  - Standalone page: the stale "34 or higher", the `keep.xml` / capabilities pattern, `PhoneTypeHelper`, `RemoteActivityHelper`.
  - Data Layer overview: "strictly between the watch and phone", matching package name and signature, end-to-end encrypted cloud routing, "inexpensive to create".
  - Emulator pairing assistant: needs a phone on API 30+ with the Play Store.
- **Architecture:**
  - The architecture recommendations page, including the priorities table: Navigation 3 single-activity, Compose for Wear OS, `WhileSubscribed(5_000)`, Hilt criteria, fakes, R8 / Baseline Profiles.
  - Modularization: an app module per device type, "Android modules come with overhead", `implementation` over `api`, convention plugins.
- **Surfaces and components:**
  - Tiles guide: the `Material3TileService` snippet, the dependency block and the "always extend Material3TileService" quote.
  - Complications page: the manifest, 300 s minimum, push no more than every 5 min, the timeline service, backup on Wear OS 5.
  - Widgets: dual-service table, renderer ≥ 1.6.1, compileSdk/targetSdk 37. The blog quote "continue to support … for some time".
  - Wear OS 6 changes: ambient "resumed" state, tile font, batched tile events, health permissions.
  - Lists API names (`transformedHeight`, `SurfaceTransformation`, `minimumVerticalContentPadding`, `snapFlingBehavior`, `RotaryScrollableDefaults.snapBehavior`), the 225 dp breakpoint and dialog guidance.
- **Samples:**
  - ComposeStarter: AGP 9.1.0, `compileSdk` 36, `targetSdk` 37, `minSdk` 26, Nav3, `uses-library` in its manifest.
  - DataLayer: AGP 8.13.1, `org.jetbrains.kotlin.android`, `kotlinOptions`, `:Application` / `:Wearable`, shared `applicationId`, phone minSdk 23 / watch 26.
- **Galaxy Watch5 Pro:**
  - The Samsung Newsroom spec sheet: 1.4" 450×450 Super AMOLED, Exynos W920, 1.5 GB RAM, 590 mAh, Wear OS 3.5 / One UI Watch 4.5 at launch.
  - One UI 8 Watch (Wear OS 6) US rollout around 2025-12-09 [SECONDARY].
  - No One UI 9 Watch beta for the Watch5 series found as of mid-December 2026 [SECONDARY].

### Not independently verifiable here

- The Watch5 Pro dp width and density, and its 32/64-bit userspace.
- The `<uses-library com.google.android.wearable>` necessity.
- Current Play Console menu wording.
- KSP 2.3.x behaviour with AGP 9.5 built-in Kotlin.
