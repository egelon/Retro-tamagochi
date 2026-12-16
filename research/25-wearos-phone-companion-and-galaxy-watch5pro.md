# 25 — Phone companion connectivity, and Galaxy Watch 5 Pro device specifics

> **Scope.** This file covers two things. Part A is how a Wear OS watch app talks to a phone companion app: the standalone model, the Wearable Data Layer API, the remote-interaction libraries, network access, notification bridging, iOS, and a sync design for the virtual pet. Part B covers the target device, a Samsung Galaxy Watch5 Pro (SM-R920 / SM-R925): its hardware, its software history, the API levels that follow from it, and Samsung's own SDKs.
>
> **As of:** 2026-12-15. Version numbers were read from the live release pages and Maven metadata on that date.
>
> **Evidence tags.**
>
> | Tag | Meaning |
> |---|---|
> | **[OFFICIAL]** | Google (developer.android.com, developers.google.com) or Samsung (samsung.com, news.samsung.com, developer.samsung.com) documentation, read for this file |
> | **[RELEASE-NOTES]** | androidx release notes, Maven metadata, Google Play policy pages |
> | **[SAMPLE]** | Official sample code (github.com/android/wear-os-samples, github.com/google/horologist) |
> | **[SECONDARY]** | Tech press, tutorials, community trackers, APK mirrors |
> | **[INFERENCE]** | My own reasoning from the above. Not stated by any source |
>
> Related files in this folder: 21 (languages, tooling, architecture), 22 (install, flash and debug), 23 (battery, power and memory), 24 (input handling).

---

## TL;DR

- **Build the watch app as standalone.** Google recommends that Wear OS apps work without a phone. Declare `com.google.android.wearable.standalone=true` and treat the phone app as an optional companion. Non-standalone apps are hidden from Play on untethered watches [OFFICIAL].
- **For watch↔phone traffic, the Wearable Data Layer API (`com.google.android.gms:play-services-wearable:20.0.1`) is the only allowed channel.** Google says not to open your own sockets [OFFICIAL]. It only works between a Wear OS watch and an **Android** phone. Both apps must have the **same package name (applicationId) and the same signing certificate** [OFFICIAL].
- **Pick the client by what the data needs.** **`DataClient`** (DataItems) holds persistent, synced state. Payloads are up to 100 KB, and items are buffered while devices are disconnected. Non-urgent items may wait up to 30 minutes unless you call `setUrgent()`. **`MessageClient`** carries fire-and-forget RPC with no persistence and no retry, and it needs a connected node. **`sendRequest()`** adds request/response with a 1-minute timeout. **`ChannelClient`** carries streams and files. **`CapabilityClient`** finds which node runs your app, through a `res/values/wear.xml` `android_wear_capabilities` array [OFFICIAL].
- **Prefer a live listener over `WearableListenerService`.** Register live listeners (lifecycle-aware or `callbackFlow`) while the UI is visible. Declare a `WearableListenerService` with narrow `pathPrefix` intent filters only for events that must wake the app [OFFICIAL].
- **Use the androidx remote-interaction libraries for cross-device actions.** `androidx.wear:wear-remote-interactions` 1.2.0 is stable (Feb 25 2026) and 1.3.0-rc01 came out Nov 4 2026. `androidx.wear:wear-phone-interactions` 1.1.1 is stable (Jul 15 2026). They provide `RemoteActivityHelper` (open a URL or the Play Store on the other device), `PhoneTypeHelper` (Android, iOS or none), `RemoteAuthClient` (OAuth PKCE through the phone) and `BridgingManager` (notification bridging) [RELEASE-NOTES].
- **Horologist DataLayer is not deprecated, but it is optional.** The last stable release is 0.7.15 (Jul 2025) and `main` is at 0.8.4-alpha (Aug 2026). It is a helper layer (proto DataStore over Data Layer, connection and install helpers) [RELEASE-NOTES][SAMPLE].
- **The watch reaches the network through the phone first.** While a Bluetooth link to the phone exists, watch traffic is normally proxied through it. Without one, the watch uses Wi-Fi or LTE. Bluetooth LE can be as slow as about 4 KB/s. For big transfers, request Wi-Fi with `ConnectivityManager.requestNetwork()` and release it afterwards [OFFICIAL].
- **No iPhone support.** Galaxy Watch4 and later, including the Watch5 Pro, do not work with iPhones because they rely on Google Play services [OFFICIAL Samsung]. The Data Layer also never works with iOS [OFFICIAL Google]. For this project, the phone companion is **Android-only**.
- **Watch5 Pro hardware** [OFFICIAL Samsung]: 1.4″ (34.6 mm) **450×450 Super AMOLED**, round, sapphire crystal. **Exynos W920 dual-core 1.18 GHz**. **1.5 GB RAM + 16 GB** storage. **590 mAh** battery. BioActive sensor plus a **temperature sensor**. LTE variant available. BT 5.2, Wi-Fi a/b/g/n 2.4+5 GHz, NFC. **5ATM + IP68 / MIL-STD-810H**.
- **Watch5 Pro software.** It launched on **Wear OS 3.5 / One UI Watch 4.5** (Aug 2022, Android 11 / API 30). Samsung's official SM-R920 firmware log shows these upgrades [OFFICIAL Samsung]:
  - One UI 5 Watch (Android 13 / API 33): 2023-09-04.
  - One UI 6 Watch (Android 14 / API 34): 2024-12-04.
  - **One UI 8 Watch (Wear OS 6, Android 16 / API 36)**: 2025-12-17.

  The newest listed build is R920XXS2DZG3 (2026-08-24, security patch 2026-08-05), still on Wear OS 6. One UI 9 Watch (Wear OS 7, API 37) shipped on the Galaxy Watch9 in Jul–Aug 2026 and reached the Galaxy Watch8 from Nov 9 2026. As of Nov 24 2026 the Watch5 series "should" get it, but no beta existed. **No Watch5 Pro build was confirmed as of 2026-12-15** [SECONDARY].
- **SDK levels.** Google Play has required Wear OS apps to **target API 35+** since Aug 31 2026, and phone apps **API 36+** [OFFICIAL]. Recommended for this project: watch `minSdk 30`, `targetSdk 36`, `compileSdk 37.1`; phone `minSdk 26`, `targetSdk 36`, `compileSdk 37.1` [INFERENCE]. compileSdk must be 37.1 (`release(37) { minorApiLevel = 1 }`) as soon as Compose BOM 2026.12.00 / Compose UI 1.13.x is used: see 21 §2.4.
- **Tizen is dead for new work.** Samsung's Tizen watch developer pages now carry the banner "DISTRIBUTION OF TIZEN-BASED WATCH APPS HAS BEEN DISCONTINUED" [OFFICIAL Samsung]. New Tizen watch apps could not be registered after Feb 8 2023, and Galaxy Store re-downloads for Tizen watches ended on Sep 30 2025 [SECONDARY]. Use Kotlin + Jetpack. Samsung extras: **Samsung Health Sensor SDK v1.4.1** (watch, raw sensors, needs partner approval to ship), **Samsung Health Data SDK v1.1.0** (phone, reads the Samsung Health app's data), and **Watch Face Studio** (WFF watch faces) [OFFICIAL Samsung].

---

# Part A — Connectivity

## 1. App topology: standalone, non-standalone, and the companion

### 1.1 Definitions

Google defines two kinds of watch app [OFFICIAL, standalone-apps]:

- **Standalone**: "a completely independent app that doesn't require a phone app for core features." "Open on phone" prompts are allowed. However, the app "must provide alternative means for users to complete an app function — such as a shortlink or QR code — without depending on a tethered phone."
- **Non-standalone**: "a dependent app that requires an app on a phone or another device for core features." Use this only when no alternative such as a QR code or shortlink is possible, for example for authentication.

Google says: "We recommend that Wear OS apps work independently of a phone so users can complete tasks on a watch without access to an Android or iOS phone." [OFFICIAL]

The manifest declares which kind the app is [OFFICIAL]:

```xml
<!-- wear/src/main/AndroidManifest.xml -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <!-- Required: marks this APK as a Wear OS app. Must NOT be required="false". -->
    <uses-feature android:name="android.hardware.type.watch" />

    <application ...>
        <!-- true = standalone (recommended); false = needs the phone app for core features -->
        <meta-data
            android:name="com.google.android.wearable.standalone"
            android:value="true" />
        ...
    </application>
</manifest>
```

**Why the flag matters** [OFFICIAL]:
- "Google validates the accuracy of an app's standalone status during app serving." The value controls whether the app is visible in the Play Store on **untethered** devices, meaning watches not paired to a phone. Non-standalone apps, and apps wrongly marked standalone, are not offered to those devices.
- Even with `standalone=false`, the user can install the watch app before the phone app. The watch app must therefore detect a missing phone app and prompt the user to install it (§3.3).
- The Play packaging guide warns against `android:required="false"` on `android.hardware.type.watch`. That setting "results in a single APK across devices that run Android and Wear OS, which isn't a supported configuration." [OFFICIAL, packaging]

**Why Google pushes standalone** [INFERENCE from the OFFICIAL pages above]:
1. Watches paired with iPhones exist on some OEMs, and the Data Layer doesn't work for them (§6).
2. LTE watches (such as the SM-R925) are often used with the phone at home.
3. Bluetooth links drop often, and reconnecting can take up to about 4 minutes (§2.10).
4. Kids' watches set up with a child account must be fully standalone (`standalone=true` is a Play requirement for kid-targeted watch apps) [OFFICIAL, packaging].

### 1.2 Packaging rules that tie the two apps together

| Rule | Why | Evidence |
|---|---|---|
| Same **package name / applicationId** for the phone app and the watch app | The Data Layer only delivers between apps with matching package names. Play links the watch APK to the phone listing | [OFFICIAL] overview: "The package name must match across devices." Packaging: "verify that you have used **the same package name** for your Wear OS app." |
| Same **signing certificate** | Google Play services enforces it, so no other app can read your Data Layer traffic | [OFFICIAL] overview: "The signature of the package must match across devices." |
| Same **Play listing** (recommended) | Discoverability, shared ratings | [OFFICIAL] packaging |
| **Unique `versionCode`** for the watch APK, independent of the phone APK | Both APKs live under one listing using the Multi-APK delivery method. Google's example scheme puts the `targetSdk` first, for example `361520203` | [OFFICIAL] packaging |
| Watch APK uploaded separately | "Wear OS APKs are separate from mobile APKs, and are uploaded and updated independently" | [OFFICIAL] packaging |

The official DataLayer sample shows the pattern [SAMPLE]. Both modules use `applicationId = "com.example.android.wearable.datalayer"`. The wear module uses `minSdk = 26`, the phone module `minSdk = 23`, both use `targetSdk = 37`, and both depend on `com.google.android.gms:play-services-wearable:20.0.1` plus `kotlinx-coroutines-play-services` (for `.await()`). Note that the sample's **watch manifest declares `com.google.android.wearable.standalone` = `false`**, because its demo depends on the phone. Do not copy that value. This project's watch app should be standalone (§1.1) [SAMPLE].

**Practical signing pitfalls** [INFERENCE]:
- Debug builds from the same machine use the same `~/.android/debug.keystore`, so debug phone + debug watch builds can talk to each other.
- A debug phone build cannot talk to a Play-installed release watch build, or the reverse, because the signatures differ. This is the most common reason a Data Layer "doesn't work" in development.
- With **Play App Signing**, the APKs users get are signed with Google's app-signing key. A release APK you sideload yourself is signed with your upload key, so it will not match a Play-installed counterpart. Test release-to-release pairs from the same source: both sideloaded, or both from an internal-testing track.

### 1.3 Suggested Gradle module layout

[INFERENCE, consistent with the official sample and the "Shared code and data storage" section of standalone-apps, which says "Code can be shared between a Wear OS app and a phone app… in a shared library"]

```
Retro-tamagochi/
├── core-sim/        # pure Kotlin/JVM: the P1 engine from research/10 (no Android deps)
├── core-sync/       # Android library: DataLayer paths, keys, (de)serialization, PetSnapshot
├── wear/            # com.android.application, applicationId = "<same>", uses-feature watch
└── mobile/          # com.android.application, applicationId = "<same>"
```

```kotlin
// wear/build.gradle.kts and mobile/build.gradle.kts (relevant lines)
android {
    namespace = "com.example.retrotamagochi"          // may differ per module
    defaultConfig {
        applicationId = "com.example.retrotamagochi"   // MUST be identical in both
    }
}
dependencies {
    implementation(project(":core-sync"))
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0") // Task.await()
}
```

(`kotlinx-coroutines` 1.11.0 is the version pinned in the official DataLayer sample's `libs.versions.toml` [SAMPLE].)

---

## 2. The Wearable Data Layer API

### 2.1 What it is, and how data travels

The Wearable Data Layer API is part of **Google Play services**. It "provides a communication channel between wearable devices (like smart watches) and connected handheld devices (usually smartphones)" [OFFICIAL, overview]. The key facts, all [OFFICIAL]:

- **It is the only allowed channel.** "Because the data layer APIs are designed for communication between handhelds and wearables, these are the only APIs you can use to set up communication between these devices. For example, don't try to open low-level sockets."
- **Transport.**
  1. **Directly over Bluetooth**, through "a single encrypted channel between the devices, using standard Bluetooth encryption, managed by Google Play services."
  2. **Over Wi-Fi or LTE**, through "a network node on Google's servers as an intermediary". "All data transferred through Google Cloud is end-to-end encrypted." "Assume that data transmitted using Data Layer may at some point use Google-owned servers."
- **Isolation.** Only the same package with the same signature on the other device can read the data. "No other apps have access to the data regardless of connection type."
- **Android only.** "This API is only available on Wear OS watches and paired Android devices."
- **Dependency.** `implementation("com.google.android.gms:play-services-wearable:20.0.1")` is shown in the overview, the transfer-to-new-mobile guide and the official sample. Maven metadata confirms 20.0.1 as the newest published version, with the metadata last updated 2026-04-28 [RELEASE-NOTES].
- **Check availability first.** Otherwise "an exception occurs":

```kotlin
val available = try {
    GoogleApiAvailability.getInstance()
        .checkApiAvailability(Wearable.getDataClient(context))
        .await()
    true
} catch (e: AvailabilityException) {
    false // e.g. phone without Play services, or no Wear OS node ever paired
}
```

- **Clients are cheap.** "Wearable API clients, such as DataClient and MessageClient, are inexpensive to create. So instead of holding onto the clients, recreate them as you need them." Listener registrations are shared across clients and survive a Play services update. If you get the client with an `Activity` context, some prompts (such as "update Play services") appear as dialogs instead of notifications.
- **Threading.** Listener callbacks run on the **main thread** by default. Use `Wearable.WearableOptions` with a custom `Looper` to change that. `WearableListenerService` callbacks run on a background thread.

### 2.2 When to use the Data Layer and when not to

Google's current guidance (overview page, "Common use cases") is narrower than older tutorials suggest [OFFICIAL]:

| Use the Data Layer for… | Use your own cloud/network instead for… |
|---|---|
| Remote control (the watch drives the phone, or the reverse) | Saving data (workouts, notes) |
| "Open on phone" handoff | Fetching content (lists, media, weather) |
| Authentication bridging (sending a session token from phone to watch during setup) | Syncing state that also changes on the web |

It also says: "don't use the Data Layer API as the primary way to communicate with a network." The reason is iOS-paired watches, plus the fact that the watch has its own network path (§4).

**For this project** [INFERENCE]: no backend server is planned, and the state in question is a local game simulation. Watch↔phone state mirroring through the Data Layer is therefore exactly the "strictly between the local watch and the local phone" case Google describes. If a cloud account or cross-device backup is added later, the cloud should become the backup path, and the Data Layer should stay as the fast local path.

### 2.3 The client types

| Client | Purpose | Persistence | >100 KB? | Works offline? |
|---|---|---|---|---|
| **`DataClient`** | Synced key/value state (`DataItem`) and binary blobs (`Asset`) | "Data is persisted indefinitely" | Yes, via `Asset` | **Yes**, for read and write |
| **`MessageClient`** | One-way RPC (`sendMessage`) or request/response (`sendRequest`) | "No persistence and no retry" | No | **No** |
| **`ChannelClient`** | Bidirectional byte streams, file transfer | None (connection-oriented) | Yes | **No** |
| **`CapabilityClient`** | Which nodes run my app and advertise feature X | — | — | — |
| **`NodeClient`** | Raw list of connected nodes and the local node | — | — | — |

The first four rows come from the official "Choose a client type" comparison table [OFFICIAL]. The `NodeClient` row is summarised from its reference page [OFFICIAL].

### 2.4 `DataClient` and DataItems

**Model** [OFFICIAL, data-items + sync]:
- A `DataItem` has a **path** (it "must start with a forward slash", for example `/pet/state`) and a **payload**. "The size of the payload is limited to 100 KB."
- Prefer **`PutDataMapRequest`** / `DataMap`, a Bundle-like key/value map, over raw `setData(ByteArray)`.
- A DataItem "is synchronized across all devices in a Wear OS network". "It's possible to set data items and assets while not connected to any devices. They're synchronized when the devices establish a network connection." "If the handset and wearable devices are disconnected, the data is buffered and synced when the connection is re-established."
- "The class is meant to synchronize data and **not serve as a storage mechanism**. Create your own copy of the data… such as in a Room database." In addition: "When an app is uninstalled on the phone, data items and assets are reset."
- Use an **`Asset`** for large binaries. "The system keeps track of which assets have already been transferred and performs deduplication automatically."

**URIs and ownership** [OFFICIAL, DataClient reference + events]:
- The full DataItem URI is `wear://<nodeId>/<path>`. The host is the **ID of the node that created the item**. The events guide literally does `val nodeId: String = uri.host!!`.
- When reading or deleting, `wear://*/<path>` matches items from all nodes. "With a wildcard host… multiple data items may be deleted, since different nodes may create data items with the same path."
- Ownership: the reference warns that "concurrent modification of data items from different nodes" can be inconsistent. It recommends one of two documented patterns:
  - **Creator owns data items**: "Data items may be updated only by the original creator node."
  - **Producer-consumer**: "One node is responsible for creating a data item, and a second node is responsible for deleting it, once it has been processed. Data items should have unique IDs when using this pattern, and data items should not be modified once created."

  These are recommendations, not something the API enforces. The producer-consumer pattern shows that deleting an item created by another node is an officially supported pattern. It fits one-shot commands exactly (§8.1).

**Design consequence** [INFERENCE]: if both phone and watch write `/pet/state`, you get **two separate items** (`wear://<phone>/pet/state` and `wear://<watch>/pet/state`), not one shared, merged item. Give each path exactly **one writer**. One-shot messages that must not be lost use producer-consumer: the producer creates a uniquely named item, and the consumer deletes it after processing.

**Urgency** [OFFICIAL]:
- "If you don't call `setUrgent()`, the system might delay up to 30 minutes before syncing non-urgent data items, though you can usually expect the delay to be only a few minutes."
- The reference for `PutDataRequest.setUrgent()` adds: "Non-urgent DataItems will be delayed no longer than 30 minutes, subject to a connected peer." Urgent updates to the same path are applied in arrival order.
- Default is non-urgent. Use urgent only "if a delay in syncing would negatively impact user experience", for example in a remote control.

**Event coalescing** [OFFICIAL, WearableListenerService reference]: repeated updates to one item can be merged, so the receiver may see only the final state. The `DataEventBuffer` "will be closed after this method completes". Extract what you need, or call `freeze()`, inside the callback.

**Unchanged data** [SECONDARY / INFERENCE]: putting an item whose bytes are identical to the current item is widely reported not to produce a new `onDataChanged`. The reference pages don't say either way. Include a monotonically increasing `seq` or timestamp key, so every real change is a byte-level change.

**Writing (watch side)**, adapted from the official snippets with coroutines:

```kotlin
object PetPaths {
    const val STATE = "/pet/state"            // written ONLY by the watch
    const val SETTINGS = "/pet/settings"      // written ONLY by the phone
    const val COMMAND_PREFIX = "/pet/cmd/"    // written ONLY by the phone, one item per command
}

suspend fun Context.publishPetState(seq: Long, payload: ByteArray, urgent: Boolean) {
    val request = PutDataMapRequest.create(PetPaths.STATE).apply {
        dataMap.putInt("schema", 1)
        dataMap.putLong("seq", seq)                       // guarantees a byte-level change
        dataMap.putLong("updatedAt", System.currentTimeMillis())
        dataMap.putByteArray("snapshot", payload)         // keep well under 100 KB
    }.asPutDataRequest().apply {
        if (urgent) setUrgent()
    }
    Wearable.getDataClient(this).putDataItem(request).await()
}
```

**Reading current state on start-up (phone side).** Listeners only see changes, so read the current item once when the screen opens:

```kotlin
suspend fun Context.readLatestPetState(): DataMap? {
    val uri = Uri.Builder()
        .scheme(PutDataRequest.WEAR_URI_SCHEME) // "wear"
        .authority("*")                          // any node
        .path(PetPaths.STATE)
        .build()
    val buffer = Wearable.getDataClient(this).getDataItems(uri).await()
    return try {
        buffer.map { DataMapItem.fromDataItem(it).dataMap }
            .maxByOrNull { it.getLong("seq") }   // there should be only the watch's item
    } finally {
        buffer.release()
    }
}
```

**Deleting.** Use `DataClient.deleteDataItems(uri)` or `deleteDataItems(uri, filterType)`. Deletion is itself synced, and listeners receive `DataEvent.TYPE_DELETED` [OFFICIAL].

**Transfer to a new phone (Wear OS 4+)** [OFFICIAL, transfer-to-new-mobile]:
- When the user moves the watch to a new phone, DataItems **owned by the phone app** are archived. They are delivered to the phone app on the new device through `WearableListenerService.onNodeMigrated(nodeId, DataItemBuffer)`. This needs a `com.google.android.gms.wearable.NODE_MIGRATED` intent filter, and the phone app must be installed on both phones with matching signatures.
- Items owned by the watch app stay on the watch.
- This is another reason to keep the authoritative pet state **watch-owned**: it survives a phone swap with no extra work.

### 2.5 `MessageClient`

[OFFICIAL, messages + client-types + MessageClient reference]

- Messages are a "one-way communication mechanism useful for remote procedure calls (RPC)". They have a path and an optional byte payload. "Unlike in the case of data items, no syncing occurs."
- **Not reliable.**
  - `sendMessage()` "is a best effort to deliver to the remote node, and it doesn't contain any built-in retry mechanism." If the target disconnects first, the call returns `TARGET_NODE_NOT_CONNECTED`.
  - The reference adds that a message "succeeds" once it is "queued for delivery", and "A successful result doesn't guarantee delivery."
  - For anything that must arrive, use DataItems or `ChannelClient`.
- **Payload.** "Generally not larger than 100k." This is a guideline, not a hard constant.
- **Request/response.** `sendRequest(nodeId, path, data): Task<ByteArray>`. "If a response is not received within 1 minute, the returned Task completes with a failure." The receiver implements `WearableListenerService.onRequest(...)` or registers an `RpcService` through `MessageClient.addRpcService(service, pathPrefix)`. Its intent action is `com.google.android.gms.wearable.REQUEST_RECEIVED`.
- **Constants.** `ACTION_MESSAGE_RECEIVED = "com.google.android.gms.wearable.MESSAGE_RECEIVED"`, `FILTER_LITERAL = 0`, `FILTER_PREFIX = 1`.
- **Power.** "To help preserve power, consider sending messages only to nearby devices."

```kotlin
// Phone → watch: "poke" the pet while the user is looking at both screens.
suspend fun Context.sendPoke(nodeId: String) {
    try {
        Wearable.getMessageClient(this)
            .sendMessage(nodeId, "/pet/live/poke", byteArrayOf())
            .await()               // resolves when queued, NOT when delivered
    } catch (e: ApiException) {
        // e.g. TARGET_NODE_NOT_CONNECTED → show "watch not connected", don't retry in a loop
    }
}

// Request/response variant (1-minute timeout):
suspend fun Context.askWatchForStats(nodeId: String): ByteArray =
    Wearable.getMessageClient(this).sendRequest(nodeId, "/pet/rpc/stats", byteArrayOf()).await()
```

### 2.6 `ChannelClient`

[OFFICIAL, client-types + ChannelClient reference]

A channel is "a bidirectional communication pipe between two nodes". Use cases:
- Transferring files when there is no internet. It "saves disk space over DataClient, which creates a copy of the assets on the local device before synchronizing".
- Sending something too large for a message.
- Streaming, for example microphone audio.

The API surface:
- `openChannel(nodeId, path)`, `getInputStream(channel)`, `getOutputStream(channel)`
- `sendFile(channel, uri[, startOffset, length])`, `receiveFile(channel, uri, append)`
- `close(channel[, errorCode])`, `registerChannelCallback(...)`

"You're responsible for managing the data flow and keeping data consistent."

**For this project** [INFERENCE]: not needed. Pet state is tiny (a few hundred bytes; see research/10's nibble-counter model). A channel might only make sense later, for exporting a long event log or replay.

### 2.7 `CapabilityClient`: finding the right node

[OFFICIAL, standalone-apps + discover-devices + messages]

A *capability* is a string your app advertises, either statically in resources or at runtime with `CapabilityClient.addLocalCapability(name)`. Peers ask which reachable nodes have that capability. "To use this method, your Wear OS app and phone app must have the same application ID."

Use **different** capability names on the two sides, so that each side can find the other:

```xml
<!-- mobile/src/main/res/values/wear.xml -->
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@array/android_wear_capabilities">
    <string-array name="android_wear_capabilities">
        <item>retrotama_phone_app</item>
    </string-array>
</resources>

<!-- wear/src/main/res/values/wear.xml -->
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@array/android_wear_capabilities">
    <string-array name="android_wear_capabilities">
        <item>retrotama_watch_app</item>
    </string-array>
</resources>
```

**R8 / resource-shrinking gotcha** [OFFICIAL]: "Resource shrinking ignores the `tools:keep` attribute in `res/values/` files such as `res/values/wear.xml`." Google Play services reads the array directly, so the shrinker thinks it is unused. Add a keep file under **`res/raw/`** in **each** module:

```xml
<!-- res/raw/keep.xml (both modules) -->
<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@array/android_wear_capabilities" />
```

(Horologist's guide calls the file `res/raw/wear_keep.xml` and links the underlying issue, issuetracker 348688201 [SAMPLE]. Any file name under `res/raw/` works; Google's standalone-apps page uses `res/raw/keep.xml` [OFFICIAL].)

**Querying and choosing a node** [OFFICIAL, messages]:

```kotlin
suspend fun Context.findPhoneNodeId(): String? {
    val info = Wearable.getCapabilityClient(this)
        .getCapability("retrotama_phone_app", CapabilityClient.FILTER_REACHABLE)
        .await()
    // Google's guidance: prefer a nearby (directly Bluetooth-connected) node, else any.
    return info.nodes.firstOrNull { it.isNearby }?.id ?: info.nodes.firstOrNull()?.id
}
```

- "Reachable" means online, either directly over Bluetooth or through the cloud. "Nearby" means "connected directly through Bluetooth, without using the cloud" [OFFICIAL, discover-devices].
- To react to the phone app appearing or disappearing, use `CapabilityClient.addListener(listener, capabilityName)`, or `onCapabilityChanged` in a `WearableListenerService`.
- Capabilities are also the right way to gate **features**. If a new phone-side feature has its own capability name, an older phone app simply won't advertise it [OFFICIAL, discover-devices].
- To check "am I alone?", query with `FILTER_ALL`. If no other nodes come back, run in pure standalone mode [OFFICIAL].

### 2.8 `NodeClient`

[OFFICIAL, NodeClient reference]

Methods:
- `getConnectedNodes(): Task<List<Node>>`. This covers nodes connected directly or through a directly connected node, and excludes the local node.
- `getLocalNode()`
- `getNodeId(bluetoothAddress)`
- `getCompanionPackageForNode(watchNodeId)`, which returns the package of the OEM companion app that manages the watch.

The class description says "**New code should use `CapabilityClient`**". `NodeClient` sees all connected devices, *whether or not your app is installed on them*, which makes it mainly useful for "your app isn't installed on that watch yet" flows.

### 2.9 Receiving events: live listeners vs `WearableListenerService`

[OFFICIAL, events + WearableListenerService reference + power]

**Two options:**
1. A **live listener**: `DataClient.OnDataChangedListener`, `MessageClient.OnMessageReceivedListener` or `CapabilityClient.OnCapabilityChangedListener`, registered while your UI is alive.
2. A **`WearableListenerService`** declared in the manifest, which "can launch the app if it is not already running."

**Google's rule:** "If you only need to listen for events when your app is already running, which is often the case with interactive applications, then don't use a `WearableListenerService`. Instead, register a live listener… This can reduce the load on the system and reduce battery usage." The power guide adds: "Wait until your app is active before you set up a listener using `WearableListenerService`."

**Live listener with a lifecycle observer** (Google's current recommended pattern, condensed):

```kotlin
class WearDataLayerObserver(
    private val dataClient: DataClient,
    private val onDataReceived: (DataEventBuffer) -> Unit,
) : DefaultLifecycleObserver, DataClient.OnDataChangedListener {
    override fun onDataChanged(dataEvents: DataEventBuffer) = onDataReceived(dataEvents)
    override fun onResume(owner: LifecycleOwner) { dataClient.addListener(this) }
    override fun onPause(owner: LifecycleOwner) { dataClient.removeListener(this) }
}
// In Activity.onCreate: lifecycle.addObserver(WearDataLayerObserver(Wearable.getDataClient(this)) { … })
```

Google's tip: "If you are using a ViewModel, collect these events as a Flow using `callbackFlow` and then observe that Flow… using `repeatOnLifecycle`." A path-filtered `callbackFlow` version (this is my code [INFERENCE], built on the documented `addListener(listener, uri, filterType)` overload):

```kotlin
fun DataClient.dataMapsAt(path: String): Flow<DataMap> = callbackFlow {
    val listener = DataClient.OnDataChangedListener { events ->
        events.filter { it.type == DataEvent.TYPE_CHANGED }
            .forEach { trySend(DataMapItem.fromDataItem(it.dataItem).dataMap) } // copy out before buffer closes
    }
    val uri = Uri.parse("wear://*$path")
    addListener(listener, uri, DataClient.FILTER_LITERAL).await()
    awaitClose { removeListener(listener) }
}
```

**Manifest-declared service**, which should be narrow. The official sample's watch manifest [SAMPLE]:

```xml
<service
    android:name=".DataLayerListenerService"
    android:exported="true">
    <intent-filter>
        <action android:name="com.google.android.gms.wearable.DATA_CHANGED" />
        <data android:scheme="wear" android:host="*" android:pathPrefix="/count" />
    </intent-filter>
    <intent-filter>
        <action android:name="com.google.android.gms.wearable.MESSAGE_RECEIVED" />
        <data android:scheme="wear" android:host="*" android:pathPrefix="/start-activity" />
    </intent-filter>
</service>
```

**Supported actions** [OFFICIAL, reference]:
- `com.google.android.gms.wearable.DATA_CHANGED`
- `…MESSAGE_RECEIVED`
- `…REQUEST_RECEIVED`
- `…CAPABILITY_CHANGED`
- `…CHANNEL_EVENT`
- `…NODE_MIGRATED` (from the transfer guide)

**Matching rules** [OFFICIAL]:
- "If no scheme is specified for the intent filter, the system ignores all the other URI attributes."
- "If no host is specified for the filter, the system ignores all the path attributes."
- Use `host="*"` or a specific node ID. `pathPrefix` is optional, but you should use it.
- With several listeners, "use mutually exclusive filters".

**Callbacks:**
- `onDataChanged`, `onMessageReceived`, `onRequest`, `onCapabilityChanged`
- `onChannelOpened` / `onChannelClosed` / `onInputClosed` / `onOutputClosed`
- `onNodeMigrated`
- `onConnectedNodes` / `onPeerConnected` / `onPeerDisconnected`

They run on a background thread the service creates. Blocking calls (`Tasks.await`, `runBlocking { … await() }`) are acceptable there but **never** on the main thread [OFFICIAL, events].

### 2.10 Connection behaviour you must design for

[OFFICIAL, discover-devices]

- "Under certain circumstances, devices may require **up to 4 minutes** to re-establish a connection."
- Causes: the watch is off-wrist or idle for a long time, or the phone is in Doze.
- Using both devices at once "often expedites the reconnection process".
- **Do not** "periodically ping the watch to check whether a companion device or app is available… Instead, use `CapabilityClient`… or only send messages when state changes." Send only state changes that actually change the UI [OFFICIAL, power].

### 2.11 Debugging the Data Layer

- **Emulators.** Android Studio's **Wear OS emulator pairing assistant**: Device Manager → device overflow menu → **Pair Wearable**. The phone (virtual or physical) must run Android 11+ and have the Play Store and a companion app installed, such as the Google Pixel Watch app [OFFICIAL, connect-phone]. Wear OS 6+ emulator images are signed builds, so `adb root` is not available [OFFICIAL, emulator release notes].
- **Inspect traffic.** `adb shell dumpsys activity service WearableService` shows **RpcService** (which `MessageClient` paths are called and how often) and **DataService** (how often data items are set) [OFFICIAL, power].
- **Real Watch5 Pro + phone.** Install the phone build over USB and the watch build over Wi-Fi ADB (see research/22). Both must be signed with the same key (§1.2).

```bash
adb devices                                     # phone (USB) + watch (Wi-Fi), two serials
adb -s <watch-serial> shell dumpsys activity service WearableService | less
adb -s <watch-serial> logcat -s DataLayerListenerService WearableService
```

### 2.12 Horologist DataLayer libraries: status in Dec 2026

[RELEASE-NOTES, SAMPLE]

- **Not deprecated and not archived.** The README of `google/horologist` still lists a "DataLayer" section. It describes "common abstractions on top of the Wearable DataLayer", a phone-side prompts library and a sample.
- **Maintained branches:**
  - `release-0.7.x`: Wear Compose 1.5.x, Compose 1.8.x, "generally latest stable Androidx", Kotlin 2.2.0, JDK 17.
  - `main` (0.8.x): Wear Compose 1.6.x, Compose 1.9.x, "latest relevant alphas".
  - "Maintenance branches will not delete existing APIs… the main branch will actively update… removing or changing APIs."
- **Versions on Maven Central** (`com.google.android.horologist:horologist-datalayer`): **0.7.15** is the last non-suffixed release (POM dated 2025-07-31). **0.8.4-alpha** is the newest (2026-08-10).
- **What it offers:**
  - A proto-based **DataStore over DataClient**: "a single owner and multiple readers", using Protobuf and optional gRPC-style RPC over `MessageClient`. The setup goes through `WearDataLayerRegistry`.
  - The **DataLayer helpers** `WearDataLayerAppHelper` / `PhoneDataLayerAppHelper`, which provide `connectedNodes()`, the `connectedAndInstalledNodes` Flow, `installOnNode(nodeId)`, `startRemoteOwnApp(nodeId)` and `startRemoteActivity(nodeId, config)`.
  - Helper capabilities `data_layer_app_helper_device_watch` / `_phone`.
  - Remote activity launch requires the target activity to be exported, or to carry `<meta-data android:name="com.google.android.horologist.datalayer.REMOTE_LAUNCH_ALLOWED" android:value="true"/>`.
  - The guide itself says the helpers "are not intended to cover complex use cases".
- **Google's docs still point to it.**
  - The discover-devices page recommends Horologist's `DataLayerAppHelper` for connection monitoring and links to the current helpers guide.
  - The overview page says "Horologist provides several helper libraries on top of platform APIs" [OFFICIAL].
  - The standalone-apps page still links its Horologist DataLayer sample to the old tag `v0.6.10` (`github.com/google/horologist/tree/v0.6.10/datalayer/sample`) [OFFICIAL].

**Assessment** [INFERENCE]: usable, but it is a thin convenience layer. It pulls in protobuf, and the actively developed line is alpha. For a small game state, plain `play-services-wearable` with kotlinx-coroutines is simpler and has fewer moving parts. Consider only the **helpers** artifact (`horologist-datalayer-watch` / `-phone`), if the install and launch UX is wanted quickly.

---

## 3. Remote and phone interactions (androidx.wear)

### 3.1 Library versions (Dec 2026)

[RELEASE-NOTES, androidx wear page, "last updated on: December 02, 2026"]

| Artifact | Stable | Pre-release | Notes |
|---|---|---|---|
| `androidx.wear:wear-remote-interactions` | **1.2.0** (Feb 25 2026) | **1.3.0-rc01** (Nov 4 2026) | 1.2.0: `startRemoteActivity` uses the public Wear SDK API "from Wear 6 onwards", and fixes a dependency on a vulnerable Play Basement (CVE-2022-2390). 1.3.0 adds `startRemoteActivityAttemptUnlock` (callable on any API level, but only attempts the phone unlock on API 37+) and `startPhoneActivityWithUnlock` (`@RequiresApi(37)`). Both first appeared in 1.3.0-alpha01 (May 19 2026). 1.3.0-beta01 followed on Sep 23 2026, and rc01 has no changes from beta01 |
| `androidx.wear:wear-phone-interactions` | **1.1.1** (Jul 15 2026) | — | 1.1.1 adds a security fix: validation of the `redirect_uri` package in `RemoteAuthService`. 1.1.0 (Feb 26 2025) added `DEVICE_TYPE_NONE` and is **required before raising `targetSdk` to 35+**: "Otherwise, runtime exception will be thrown." |

```kotlin
// wear/build.gradle.kts
implementation("androidx.wear:wear-remote-interactions:1.2.0")
implementation("androidx.wear:wear-phone-interactions:1.1.1")
```

### 3.2 `RemoteActivityHelper`: open something on the other device

[OFFICIAL, reference]

- `startRemoteActivity(targetIntent: Intent, targetNodeId: String? = null): ListenableFuture<Void>`.
- The intent **must** be `ACTION_VIEW`, with a data URI and `CATEGORY_BROWSABLE`. Anything else (extras, package, component) "will be stripped". A wrong action or a missing category or URI throws `IllegalArgumentException`.
- With `targetNodeId == null`, a call from a watch opens on the companion phone, and a call from a phone opens on all connected watches.
- `availabilityStatus: Flow<Int>` returns `STATUS_UNKNOWN` (0), `STATUS_UNAVAILABLE` (1), `STATUS_TEMPORARILY_UNAVAILABLE` (2) or `STATUS_AVAILABLE` (3). Watches report a real value starting from Wear SDK `WEAR_TIRAMISU_4`. Older watches and all phones always return `STATUS_UNKNOWN`, so treat UNKNOWN as "try it".
- New in 1.3.0 (added in 1.3.0-alpha01, May 2026; the reference marks them "Added in 1.3.0-rc01"). The remote-unlock part works only on API 37+:
  - `startRemoteActivityAttemptUnlock(targetUri: Uri, targetCategories: List<String> = listOf(Intent.CATEGORY_BROWSABLE))` is **not** restricted to API 37. The reference says: "On API 37 and above, this method attempts unlocking the phone, automatically falling back to a standard remote launch if unavailable. On API below 37, it functions as a standard remote launch."
    - The unlock attempt needs all of these: `com.google.wear.permission.SEND_CONTINUE_ACTIVITY_ON_PHONE` (constant `PERMISSION_SEND_CONTINUE_ACTIVITY_ON_PHONE`), the app in the foreground, an explicit user action, the user enrolled in the feature, and an active watch↔phone authentication session.
    - Otherwise it falls back to `startRemoteActivity` behaviour.
  - `startPhoneActivityWithUnlock(callerPackage, targetPackage, targetAction, targetUri, targetCategories)` is `@RequiresApi(37)` and stricter. It has no fallback and throws `UnsupportedOperationException` where unsupported. The target must be the same package (or a trusted peer) with a matching SHA1 certificate fingerprint.
  - On the Watch5 Pro (API 36) only the fallback path can run [INFERENCE].

```kotlin
// Watch: "Open the companion app's Play listing on the phone"
val helper = RemoteActivityHelper(context)
val intent = Intent(Intent.ACTION_VIEW)
    .addCategory(Intent.CATEGORY_BROWSABLE)
    .setData(Uri.parse("market://details?id=com.example.retrotamagochi"))
helper.startRemoteActivity(intent).await()   // androidx.concurrent:concurrent-futures-ktx or guava await
```

(The `ListenableFuture.await()` extension comes from `androidx.concurrent:concurrent-futures-ktx`, or you can add a listener. [INFERENCE]) The constructor is `RemoteActivityHelper(context: Context, executor: Executor = Executors.newSingleThreadExecutor())`. A failed launch surfaces as `RemoteActivityHelper.RemoteIntentException` [OFFICIAL, reference].

### 3.3 Detecting a missing companion and prompting the install

The official four-step flow on the watch [OFFICIAL, standalone-apps]:
1. Use `CapabilityClient` to check whether the phone app is installed.
2. If it isn't, call `PhoneTypeHelper.getPhoneDeviceType(context)`, which returns one of:
   - `DEVICE_TYPE_ANDROID`
   - `DEVICE_TYPE_IOS`
   - `DEVICE_TYPE_UNKNOWN`
   - `DEVICE_TYPE_ERROR` ("another check should be made later")
   - `DEVICE_TYPE_NONE`, meaning not paired, added in 1.1.0 [RELEASE-NOTES]
3. For Android, open `market://details?id=<phone package>` on the phone with `RemoteActivityHelper`.
4. For iOS, open the App Store URL. "From Wear OS, you cannot programmatically determine whether your phone app is installed on an iOS device."

From the phone side: use `NodeClient` to list watches and `CapabilityClient` to see which have the app. Then open the watch app's Play listing on the remaining watches with `RemoteActivityHelper.startRemoteActivity()` [OFFICIAL].

```kotlin
suspend fun Context.ensureCompanionOrOffer(): CompanionState {
    val nodes = Wearable.getCapabilityClient(this)
        .getCapability("retrotama_phone_app", CapabilityClient.FILTER_REACHABLE).await().nodes
    if (nodes.isNotEmpty()) return CompanionState.Installed
    return when (PhoneTypeHelper.getPhoneDeviceType(this)) {
        PhoneTypeHelper.DEVICE_TYPE_ANDROID -> CompanionState.OfferInstall   // show button → RemoteActivityHelper
        PhoneTypeHelper.DEVICE_TYPE_IOS     -> CompanionState.Unsupported    // no iOS companion planned
        PhoneTypeHelper.DEVICE_TYPE_NONE    -> CompanionState.NoPhone        // pure standalone
        else                                -> CompanionState.Unknown        // retry later
    }
}
```

Don't make the user's first launch depend on this. Offer it from a settings or "Companion" screen [INFERENCE, following Google's standalone recommendation].

### 3.4 Authentication across devices

[OFFICIAL, auth-wear]

The project has no accounts today. This section matters only if cloud backup is added later.

- **Credential Manager** is "the recommended API" on Wear OS. It is available on Wear OS 3+ and works without a phone. The standalone Google Sign-In button is "now-deprecated".
- Fallbacks:
  - **Data Layer token sharing**: the phone puts `/auth` → token in a DataItem. This "works only on Android-paired watches when the corresponding mobile app is installed", so it must not be the only method.
  - **OAuth 2.0** with PKCE through `RemoteAuthClient.create(context).sendAuthorizationRequest(OAuthRequest, executor, callback)`. The browser opens on the phone, and the redirect goes to `https://wear.googleapis.com/3p_auth/<package>`.
  - Device Authorization Grant (RFC 8628).
- Kids: Google Sign-In is not compatible with child accounts [OFFICIAL, packaging].

---

## 4. Network access from the watch

[OFFICIAL, network-communication + standalone-apps]

### 4.1 How the watch reaches the internet

- "When a watch has a Bluetooth connection to a phone, the watch's network traffic is generally **proxied through the phone**."
- "When a phone is unavailable, Wi-Fi and cellular networks are used, depending on the watch hardware. The Wear OS platform handles transitions between networks."
- HTTP, TCP and UDP all work. However, "the `android.webkit` APIs, including the `CookieManager` class, are not available." Handle cookies through headers yourself.
- On Bluetooth LE, "your app might have access to a bandwidth of only **4 kilobytes per second**." Strip phone-only fields from responses, and shrink images before sending them to a watch.
- Use **WorkManager** for asynchronous requests and polling, because Doze and App Standby defer ad-hoc background work. Use `NetworkType.CONNECTED` for small transfers and `UNMETERED` for large ones, and charging/idle constraints for low-priority sync.
- Push: use **Firebase Cloud Messaging** directly on the watch. "FCM… is the recommended way to send notifications to a watch."
- Defer non-essential traffic (analytics, logs) until the watch is on Bluetooth or Wi-Fi rather than metered LTE.
- **Android 17 / Wear OS 7.** Apps targeting API 37 must hold the `ACCESS_LOCAL_NETWORK` runtime permission to talk to LAN devices [OFFICIAL, Wear OS 7 changes]. This does not affect Data Layer traffic [INFERENCE].

### 4.2 High-bandwidth requests

The platform's default network balances battery against bandwidth, and "might not have enough bandwidth" for large files or streaming. Request Wi-Fi explicitly, and **release it when done**, because the device "attempts to remain connected to the Wi-Fi network until the `NetworkCallback` is released":

```kotlin
val cm = context.getSystemService(ConnectivityManager::class.java)
val callback = object : ConnectivityManager.NetworkCallback() {
    override fun onAvailable(network: Network) { cm.bindProcessToNetwork(network) }
    override fun onLost(network: Network) { /* fall back or abort */ }
}
cm.requestNetwork(
    NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
    callback,
)
// … do the transfer, with your own timeout (onAvailable may never fire) …
cm.bindProcessToNetwork(null)
cm.unregisterNetworkCallback(callback)
```

If no saved Wi-Fi network is in range, `onAvailable` never fires. After a timeout you may send the user to `com.google.android.clockwork.settings.connectivity.wifi.ADD_NETWORK_SETTINGS`, which requires `CHANGE_WIFI_STATE`. "Don't block the user from accessing app features that don't require a high-bandwidth network." [OFFICIAL]

### 4.3 Decision table: Data Layer or direct network?

| Situation | Use | Why |
|---|---|---|
| Mirror the pet's state to the user's own Android phone | **Data Layer `DataClient`** | Local, offline-buffered, no server needed, end-to-end encrypted [OFFICIAL] |
| Phone sends a command (feed or settings change) that must not get lost | **`DataClient`** (one item per command) | Persisted and buffered; messages are not [OFFICIAL] |
| Live "both screens open" interaction | **`MessageClient`** / `sendRequest` | Low latency; loss is acceptable [OFFICIAL] |
| Backup or restore to a new watch, multi-device accounts, leaderboards | **Your own backend over HTTPS** (+ WorkManager) | Works when paired to an iPhone (other OEMs), over LTE, and with no phone at all [OFFICIAL guidance] |
| Large downloads (e.g. sprite packs) | Direct network with a Wi-Fi request, or ship in the APK | 4 KB/s BLE proxy [OFFICIAL]. Shipping assets in the APK is simplest [INFERENCE] |

---

## 5. Notifications: bridging between phone and watch

[OFFICIAL, notifications/bridger + network-communication]

- By default, **notifications posted by the phone app are bridged** (mirrored) to the watch. If the watch app also posts its own notifications, the user sees duplicates.
- Fixes:
  - **Bridge tags**: `NotificationCompat.WearableExtender().setBridgeTag("tag")` on the phone. On the watch, `BridgingManager.fromContext(ctx).setConfig(BridgingConfig.Builder(ctx, isBridgingEnabled = false).addExcludedTags(listOf("tag")).build())` turns bridging **off** for the app and lets **only the tagged ones through**. The "excluded" tags are exceptions to the disabled state, so they are the notifications that *do* still bridge. Google's own comment: "bridging is only enabled for tagOne, tagTwo and tagThree" [OFFICIAL].
  - **Don't use `setLocalOnly()`** on the phone to avoid watch duplicates. Google says that when both a phone app and a watch app create notifications, "don't use this approach… Instead, use the bridging options" [OFFICIAL].
  - **Disable all bridging** with `<meta-data android:name="com.google.android.wearable.notificationBridgeMode" android:value="NO_BRIDGING"/>` in the *watch* manifest. Google does **not** recommend this, because it takes effect at install time and notifications can be lost before the user sets up the watch app. A runtime config overrides the manifest.
  - **Dismissal sync**: `WearableExtender().setDismissalId("globally-unique-id")` makes dismissing on one device dismiss the matching notification on the other.
- **Wear OS 7.1** (API 37.2, Dec 2 2026):
  - Bridges notification `Ranking` metadata, including AI conversation summaries.
  - When bridging is disabled, it uses content-based cross-device matching. Keep titles and text consistent across devices, and use the same package name [OFFICIAL, Wear OS 7.1].
  - Wear OS 7 also adds **Live Updates**, which can auto-bridge from the phone "on supporting OEM devices". It is the recommended successor to Ongoing Activities on Wear OS 7+ [OFFICIAL, Wear OS 7 features].

**For the pet** [INFERENCE]: the *watch* owns the simulation, so the *watch* should post "pet is hungry" / "pet called" notifications locally. The phone app should not post the same alerts. If it ever does, the watch app should call `BridgingManager.setConfig(BridgingConfig.Builder(ctx, isBridgingEnabled = false)…build())` so phone notifications are not bridged. Do **not** put the care-alert tags into `addExcludedTags()`, because excluded tags are the ones that keep bridging. Only tags you *want* mirrored (if any) go into `addExcludedTags()`. Alternatively, the phone shows only an in-app status and never posts care alerts at all. Note that dismissal IDs sync only while the watch is connected to an Android phone [OFFICIAL, bridger].

---

## 6. iOS: why there is no iPhone story for this project

- **Samsung**: "Newer Samsung watches with Wear OS are not compatible with iOS… Galaxy Watch4, Watch5, Watch6, Watch7, Watch Ultra, and Watch FE: These watches rely on Google Play services which is not supported on iOS." [OFFICIAL, Samsung US support ANS00082502] Samsung's launch spec sheet also says device activation needs "a smartphone that supports Google Mobile Services" [OFFICIAL, Samsung newsroom].
- **Google Pixel Watch**: Google's compatibility page states "Important: iPhones aren't supported." [OFFICIAL, support.google.com/googlepixelwatch/answer/12652073, opened 2026-12-15].
- **The platform itself** still models iOS pairing. `PhoneTypeHelper.DEVICE_TYPE_IOS` exists, and the docs describe opening the App Store on an iPhone and using Fused Location Provider "for watches paired with iPhones" [OFFICIAL]. Some other OEMs' Wear OS watches can pair with iPhones [INFERENCE from the API's existence; no OEM list checked].
- **The Data Layer never works with iOS.** "If your Wear OS device is paired with an iOS device, the Data Layer API won't work." [OFFICIAL]

**Implications** [INFERENCE]:
1. On the Galaxy Watch5 Pro, the paired phone is always Android with Google Play services, so the Data Layer is always available whenever the phone is reachable.
2. Still build standalone-first. If the app is ever published for all Wear OS watches, some of them may be paired to iPhones and will never see a companion.
3. An iOS companion would need a cloud backend, because there is no Data Layer, and an iOS app. That is out of scope.

---

## 7. Phone-side requirements and companion apps

| Watch family | Phone app the user needs | Phone requirements | Evidence |
|---|---|---|---|
| **Galaxy Watch5 / 5 Pro** | **Galaxy Wearable** (`com.samsung.android.app.watchmanager`) plus the model-specific **"Galaxy Watch5 Plugin"** (`com.samsung.android.heartplugin`), installed automatically during setup | Android **8.0+** with **1.5 GB+ RAM**, Samsung or non-Samsung. Google Play services required. No iOS | Requirements: [OFFICIAL Samsung US support]. Package names: [OFFICIAL, Google Play listings "Galaxy Wearable" and "Galaxy Watch5 Plugin", checked 2026-12-15] |
| Pixel Watch | **Google Pixel Watch app** (`com.google.android.apps.wear.companion`) | Android 8.0+ (Pixel Watch), 9.0+ (Watch 2), 10.0+ (Watch 3), 11.0+ (Watch 4), 12.0+ (Watch 5); "iPhones aren't supported" | Play listing + connect-phone page [OFFICIAL]; requirements [OFFICIAL, Pixel Watch Help 12652073] |
| Other OEM Wear OS watches | The OEM's app or Google's Wear OS app | Varies | [INFERENCE] |

Points relevant to development:
- **The Data Layer lives in Google Play services, not in the OEM companion app.** A Watch5 Pro paired through Galaxy Wearable still talks to your phone app through `play-services-wearable` [INFERENCE from the OFFICIAL statements that the API "is part of Google Play services", plus Samsung's statement that the watch relies on GMS. Confirmed in practice by the official sample targeting any Wear OS watch].
- **Software updates** for the watch arrive through Galaxy Wearable: Watch settings → Watch software update [SECONDARY].
- **Notifications** from all phone apps are mirrored to the watch by the companion app, subject to the per-app toggles in Galaxy Wearable and the bridging APIs above [OFFICIAL Google for bridging; Samsung UI details are SECONDARY].
- **Phone switch**: see §2.4 for `onNodeMigrated`.
- **Backup on new-watch restore.** Wear OS 4+ supports Google cloud backup of watch app data. It needs the watch to be charging, on Wi-Fi, signed into a Google Account, and 24 h since the last backup, and it is limited to 25 MB per app. "Partial backups aren't supported": if the app's data exceeds 25 MB, nothing is backed up. The watch app and phone app have separate quotas, and DataStore files are backed up by default [OFFICIAL, cloud-backup-restore]. *Whether Samsung watches use Google's backup transport or Samsung Cloud for third-party app data was not verified* (see Open questions).

---

## 8. Recommended sync design for the virtual pet

### 8.1 Principles

1. **The watch is the single source of truth.** [INFERENCE, justified by §1.1, §2.4 and §2.10]
   - The P1 engine from research/10 ticks in awake minutes. It must keep running when the phone is off, in another room, or reconnecting (up to about 4 min). The watch is always on the wrist, so it is the only device guaranteed to be present when a care event happens.
   - Watch-owned DataItems also survive a phone swap untouched (§2.4).
   - The phone app is a **viewer and remote control**, plus a settings editor. It never runs its own authoritative simulation.
2. **Local persistence first; the Data Layer only replicates.** The watch stores state in Room or Proto DataStore (see research/21 and 23). The Data Layer carries a copy, because Google says DataItems are "not a storage mechanism" and are reset when the phone app is uninstalled [OFFICIAL].
3. **One writer per DataItem path** (§2.4). There is no merge logic and no conflicting writes:

| Path | Writer | Readers | Content | Urgent? |
|---|---|---|---|---|
| `/pet/state` | watch | phone | Snapshot: schema version, `seq`, `updatedAt`, encoded counters (bytes) | Urgent only for user-visible milestones (evolution, death, a new call); otherwise non-urgent |
| `/pet/settings` | phone | watch | Sound on/off, notification preferences, display options; `settingsVersion` | Urgent (the user just tapped "save") |
| `/pet/cmd/<uuid>` | phone | watch | One remote command (e.g. FEED_MEAL, LIGHTS_OFF) with `uuid`, `issuedAt`, `expiresAt` | Urgent |
| `/pet/cmdack` | watch | phone | Last N applied command UUIDs + resulting `seq` | Non-urgent |
| (message) `/pet/live/*` | either | other | Ephemeral live interactions while both UIs are open | n/a |

4. **Commands are persistent and idempotent.**
   - The phone writes one DataItem per command, so a command issued while disconnected is delivered later.
   - The watch applies a command only if its UUID is not already in its applied set and `expiresAt` has not passed. Without the expiry, a "feed" queued last night would arrive hours late and break game rules.
   - The watch then publishes the new `/pet/state` and updates `/pet/cmdack`.
   - **The watch deletes each `/pet/cmd/<uuid>` item after processing it**, whether it applied or rejected the command. This is the documented **producer-consumer** pattern from the `DataClient` reference: unique IDs, never modified after creation, the creator produces and the other node deletes [OFFICIAL]. The phone does not need to be online for the cleanup.
   - `/pet/cmdack` stays, so the phone UI can show "applied" or "rejected" feedback. As a fallback, the phone may also delete its own command items it sees acked, which is the creator-owns pattern [OFFICIAL].
5. **Conflicts are resolved by the watch's game rules, not by timestamps.**
   - A remote "feed" is just another input to the simulation, exactly like a button press on the watch.
   - If the pet is asleep, dead or full, the engine rejects the command, as the original toy would. The result appears in the next snapshot and in the ack.
   - There is never a second copy of the pet state to reconcile [INFERENCE].
6. **The phone's display is a projection.**
   - The phone shows the last snapshot plus "as of HH:MM" taken from `updatedAt`.
   - It may optionally run the pure-Kotlin `core-sim` engine **read-only** to *predict* the hunger and happy meters forward. It must label them as estimates and overwrite them with the next real snapshot.
   - It must never write predicted state back [INFERENCE].
7. **Battery discipline** [OFFICIAL power guidance, applied]:
   - Publish `/pet/state` on meaningful changes only (stage change, call or uncall, a meter crossing a heart), not every minute.
   - Never poll or ping.
   - Register live listeners only while a UI is visible.
   - The watch's `WearableListenerService` filters only `DATA_CHANGED` on `pathPrefix="/pet/cmd/"` and `/pet/settings`, so a phone command can be applied even when the watch app is not open.
   - The phone app needs no manifest service unless it wants background updates. A home-screen widget could be refreshed from a `WearableListenerService` on `/pet/state` [INFERENCE].
8. **Clock and time zones.** Simulation time is the watch's clock (research/01 and 10). Snapshots carry the watch's `updatedAt` in epoch milliseconds, so the phone never infers game time from its own clock [INFERENCE].
9. **Schema evolution.**
   - Include `schema` in every item.
   - The payload is a compact binary encoding (kotlinx-serialization ProtoBuf or a hand-packed byte array of the original nibble counters), well under 100 KB. It will be a few hundred bytes.
   - Readers ignore unknown higher schemas and show an "update the app" hint [INFERENCE].
10. **Standalone fallback.**
    - If `CapabilityClient` finds no phone node, the watch app behaves exactly the same. It simply publishes into the void, and the items sync later if a phone ever appears.
    - A "Companion" screen offers the install through `RemoteActivityHelper` when `PhoneTypeHelper` says Android (§3.3) [OFFICIAL flow].

### 8.2 Flow diagram

```
            WATCH (source of truth)                                  PHONE (companion, optional)
┌───────────────────────────────────────┐                ┌────────────────────────────────────┐
│ core-sim engine (minute ticks)        │                │ UI: last snapshot + "as of" time   │
│   ▲ button input      ▲ remote cmd    │                │   optional read-only projection    │
│   │                   │               │                │                                    │
│ Room/DataStore  ◄─────┴── apply if    │                │ Settings editor ──► /pet/settings  │
│   (authoritative)       uuid new &    │  DataClient    │ Remote buttons  ──► /pet/cmd/<id>  │
│   │                     not expired   │◄═══════════════│   (urgent DataItems, buffered)     │
│   └─► publish on change ──────────────│═══════════════►│ observe /pet/state, /pet/cmdack    │
│        /pet/state (seq++), /pet/cmdack│   BT or cloud  │ (watch deletes /pet/cmd/<id> after │
│   └─► delete /pet/cmd/<id> processed  │                │  processing: producer-consumer)    │
│ Local notifications ("pet is calling")│                │ (no duplicate care notifications)  │
└───────────────────────────────────────┘                └────────────────────────────────────┘
        ▲  MessageClient /pet/live/* only while both UIs are open (lossy, low latency)  ▲
```

### 8.3 Watch-side command handling (sketch)

```kotlin
class PetCommandListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // Copy out before the buffer is closed when this method returns.
        val commands = dataEvents
            .filter { it.type == DataEvent.TYPE_CHANGED }
            .mapNotNull { e ->
                val path = e.dataItem.uri.path ?: return@mapNotNull null
                if (!path.startsWith(PetPaths.COMMAND_PREFIX)) return@mapNotNull null
                val map = DataMapItem.fromDataItem(e.dataItem).dataMap
                RemoteCommand(
                    uri = e.dataItem.uri,                     // wear://<phoneNodeId>/pet/cmd/<uuid>
                    uuid = map.getString("uuid") ?: return@mapNotNull null,
                    type = map.getString("type") ?: return@mapNotNull null,
                    expiresAt = map.getLong("expiresAt"),
                )
            }
        if (commands.isEmpty()) return
        // Background thread: blocking is acceptable here (never on the main thread).
        runBlocking {
            val repo = PetRepository.get(applicationContext)  // Room/DataStore-backed
            val changed = repo.applyRemoteCommands(commands, now = System.currentTimeMillis())
            if (changed) repo.publishSnapshot(urgent = true) // putDataItem(/pet/state) + /pet/cmdack
            // Producer-consumer cleanup: the consumer (watch) deletes processed command items.
            // Persist the applied UUIDs (above) BEFORE deleting, so a crash cannot re-apply them.
            val dataClient = Wearable.getDataClient(applicationContext)
            commands.forEach { dataClient.deleteDataItems(it.uri).await() }
        }
    }
}
```

```xml
<!-- wear/src/main/AndroidManifest.xml -->
<service android:name=".sync.PetCommandListenerService" android:exported="true">
    <intent-filter>
        <action android:name="com.google.android.gms.wearable.DATA_CHANGED" />
        <data android:scheme="wear" android:host="*" android:pathPrefix="/pet/cmd/" />
        <data android:scheme="wear" android:host="*" android:pathPrefix="/pet/settings" />
    </intent-filter>
</service>
```

---

# Part B — Samsung Galaxy Watch5 Pro

## 9. Hardware

The primary source is Samsung's global newsroom launch article (Aug 10 2022) with its specification table [OFFICIAL]. Samsung's footnote says specs are "subject to change without notice" and availability "may vary depending on market".

| Item | Galaxy Watch5 Pro | Evidence |
|---|---|---|
| Models | **SM-R920** (Bluetooth/Wi-Fi), **SM-R925** (LTE; regional suffixes such as SM-R925F international, SM-R925U US) | [OFFICIAL Samsung]: the firmware page doc.samsungmobile.com/SM-R920 is titled "Galaxy Watch5 Pro (SM-R920)", and samsung.com/sg lists SM-R925FZTAXSP as "Galaxy Watch5 Pro LTE (45mm)". SM-R925U comes from the US build name R925USQU1DYK4 [SECONDARY, Droid-Life] |
| Announced / on sale | Announced Aug 10 2022; retail from Aug 26 2022; from $449 (BT) / $499 (LTE) in the US | [OFFICIAL] |
| Case, size, weight | Titanium case; **45.4 × 45.4 × 10.5 mm**, **46.5 g** (without strap); protruding bezel design; D-Buckle Sport Band | [OFFICIAL] |
| Display | **1.4″ (34.6 mm), 450 × 450, Super AMOLED**, round, Full Color Always On Display, **Sapphire Crystal** | [OFFICIAL] |
| SoC | **Exynos W920 dual-core 1.18 GHz** | [OFFICIAL] |
| Memory | **1.5 GB RAM + 16 GB** internal storage | [OFFICIAL] |
| Battery | **590 mAh** (typical); "60% larger than Galaxy Watch4"; WPC-based wireless "Faster Charging" | [OFFICIAL] |
| Sensors | **Samsung BioActive Sensor** (Optical Heart Rate + Electrical Heart Signal + Bioelectrical Impedance Analysis), **Temperature Sensor** (infrared), Accelerometer, Barometer, Gyro, Geomagnetic, Light | [OFFICIAL] |
| Connectivity | LTE (LTE model), **Bluetooth 5.2**, **Wi-Fi 802.11 a/b/g/n 2.4 + 5 GHz**, NFC, GPS/Glonass/Beidou/Galileo | [OFFICIAL] |
| Durability | **5ATM + IP68 / MIL-STD-810H** | [OFFICIAL] |
| Phone compatibility | Android 8.0+ with more than 1.5 GB RAM; activation needs a GMS phone | [OFFICIAL] |
| Buttons / bezel | Two side keys: **Home** (also the Power key) and **Back**. Both are user-customisable: the Back key's short press can be set to "Show recent apps" instead of "Go to previous screen". **No physical rotating bezel** (a raised "protruded bezel" protects the glass). There is a **digital touch bezel** instead: swipe around the rim. It can be switched off in Settings > General > Touch bezel | [OFFICIAL Samsung]: US support ANS10006865 ("Galaxy Watch4 and newer… watches that don't have a physical, rotating bezel have a digital touch bezel"; key customisation). The newsroom confirms "protruded bezel design". Google lists "a touch bezel" as one of the three rotary input sources and says to "support rotary input for all essential interactions" [OFFICIAL, rotary-input]. That the touch bezel reaches third-party apps as standard rotary scroll events is [INFERENCE] from Google's wording; confirm on the device |
| Ports | No USB data port; charging is wireless only. ADB is over Wi-Fi | [INFERENCE from "WPC-based wireless charging" and no port listed; see research/22] |

**Developer implications** [INFERENCE unless tagged]:
- **Screen.**
  - 450 px across 34.6 mm works out to roughly 330 px/inch.
  - Wear OS devices of this size usually report the xhdpi density bucket (2.0×), which gives a **logical width of about 225 dp**. Verify on the device with `adb shell wm size` and `adb shell wm density`.
  - Design for a **round** screen: keep critical pixels inside the inscribed square, about 70.7% of the diameter, or lay out radially.
  - For a retro LCD (research/05): the inscribed square of a 450 px circle is about 318 × 318 px (450/√2). A 32×16 dot matrix at 10 px per dot is 320 px wide, so it does *not* fit. At 9 px per dot it is 288 × 144 px and fits, with room for the icon rows above and below. Pick the integer scale per device at runtime, not as a hard-coded value.
- **Keys and bezel.**
  - Because users can remap the Back key, use the system swipe-to-dismiss and back-navigation behaviour. Never make a hardware Back press the only way to leave a screen.
  - Because users can disable the touch bezel, rotary input must be an accelerator for scrolling and value changes, not the only way to do something.
- **RAM 1.5 GB** is shared with Samsung's system services. Keep the app's heap small: no large bitmaps, and pre-scaled sprite sheets. Wear OS 7.1 introduces declarative watch memory budgets (`<memory-budget android:feature="watch">`, API 37.2) [OFFICIAL, Wear OS 7.1], but the Watch5 Pro is not on API 37. See research/23.
- **Battery 590 mAh** is the largest of its generation, but a minute-ticking game must still avoid wake-ups. Use exact alarms sparingly, and schedule via the engine's next-event time rather than a per-minute wake-up. See research/23.
- **Temperature and BioActive sensors** are reachable only through Samsung's SDK, or partly through Google Health Services (§11). They are not needed for a faithful P1 remake.
- **The LTE model** means users can be away from the phone for hours. This reinforces the watch-as-truth design (§8).

## 10. Software history and the API levels it implies

| Date | Watch5 Pro build | Wear OS | Android / API | Evidence |
|---|---|---|---|---|
| Aug 2022 (launch; first update build R920XXU1AVH6 on 2022-09-07) | **One UI Watch 4.5** | **Wear OS 3.5** ("Wear OS Powered by Samsung") | Android 11 ("R") / **API 30** | Version names [OFFICIAL, Samsung spec table]. Android "R" for the 2022 builds [OFFICIAL, doc.samsungmobile.com SM-R920] |
| **2023-09-04** (build R920XXU1BWH3) | One UI 5 Watch | Wear OS 4 | Android 13 ("T") / API 33 | [OFFICIAL, doc.samsungmobile.com SM-R920 "One UI 5 Watch Upgrade"] |
| **2024-12-04** (build R920XXU1CXK1) | **One UI 6 Watch** | **Wear OS 5** | Android 14 ("U") / **API 34** | [OFFICIAL, doc.samsungmobile.com SM-R920 "One UI 6 Watch Upgrade"]. US press reported the rollout from late Nov 2024 [SECONDARY] |
| **2025-12-17** (international build R920XXU1DYK4; the US LTE build R925USQU1DYK4 was reported around Dec 9 2025) | **One UI 8 Watch** | **Wear OS 6** | Android 16 ("B") / **API 36** | [OFFICIAL, doc.samsungmobile.com SM-R920 "One UI 8 Watch Upgrade"]. Beta ended about Dec 1 2025; US dates [SECONDARY: SamMobile, Droid-Life] |
| 2026-01-20 → **2026-08-24** | Security and maintenance builds (latest listed R920XXS2DZG3, security patch 2026-08-05) | Wear OS 6 | API 36 | [OFFICIAL, doc.samsungmobile.com SM-R920] |
| Jul 2026 → Nov 2026 | One UI 9 Watch: shipped on **Galaxy Watch9 / Watch Ultra 2** (announced Jul 22, on sale Aug 7 2026); stable for **Galaxy Watch8 / 8 Classic** from Nov 9 2026; Watch7/Ultra/Watch6 in beta in late Nov | Wear OS 7 | Android 17 / API 37 | Wear OS 7 = API 37 [OFFICIAL, Google]. Rollout [SECONDARY: SamMobile, TechRepublic, gHacks, 9to5Google Nov 24 2026]. 9to5Google: "The Galaxy Watch 5 series and Watch FE *should* also be getting the update, but no beta is available for those devices", and the Galaxy Watch4 series "will not get the update". **No Watch5 Pro build as of 2026-12-15** |

Notes:
- There was no "One UI 7 Watch" release for this watch. Samsung's official SM-R920 firmware log goes straight from "One UI 6 Watch Upgrade" to "One UI 8 Watch Upgrade" [OFFICIAL].
- **Google's current platform** is **Wear OS 7.1**: Android 17 QPR2, API **37.2** (`Build.VERSION_CODES_FULL.CINNAMON_BUN_2`), released **Dec 2 2026** "on select devices and in the official emulator". It is "an incremental minor SDK release with no target-SDK breaking changes". "You don't need to raise minSdk or targetSdk to run on Wear OS 7.1." Only *compiling* against API 37.2 needs **Android Studio Quail 4 | 2026.1.4+** and **AGP 9.4.0+** (AGP 9.5.0+ if you declare per-process `<memory-budget>`), using `compileSdk { version = release(37) { minorApiLevel = 2 } }` [OFFICIAL, Wear OS 7.1 page + Dec 2026 emulator notes].
  - **Runtime guard** (it matters here because `minSdk` is 30): check `Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA` before reading `Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2`. Otherwise devices on API 35 or lower throw `NoSuchFieldError` [OFFICIAL, Wear OS 7.1].
- Interim releases: Wear OS 5.1 = API 35 [OFFICIAL]; Wear OS 6 = API 36 (it brought Material 3 Expressive) [OFFICIAL].
- **Deprecated or superseded, with dates:**
  - Tiles are "evolving into" **Wear Widgets** (Glance + RemoteCompose) from Wear OS 7 (May 2026 launch per [SECONDARY]; feature page [OFFICIAL]).
  - **Live Updates** are "the recommended upgrade path over the legacy Ongoing Activities API" on Wear OS 7+ [OFFICIAL].
  - Neither affects the Watch5 Pro until it gets Wear OS 7.

**SDK level choices** [OFFICIAL facts → INFERENCE choices]:
- **Google Play target API rule (from Aug 31 2026):**
  - New apps and updates must target **API 36** for phones, but **API 35+ for Wear OS**.
  - Existing Wear OS apps targeting API 33 or lower are only shown to devices on the same or lower OS version [OFFICIAL, Play target-sdk page].
  - Note: the standalone-apps page still says "For new apps, the target API level must be 34 or higher", which is stale. The Play policy page wins.
- **Watch module:** `minSdk = 30` covers every Wear OS 3+ watch, which includes all Galaxy Watch4+ devices. The Watch5 Pro itself is now on API 36 if the user has updated, but un-updated units may still be on API 30–34.
  - Google's own samples use `minSdk 26`, and Horologist uses 26. There is no reason to go that low for a 2027 game, because Wear OS 2 watches cannot install modern Compose for Wear OS apps meaningfully anyway [INFERENCE].
  - `targetSdk = 36` (Wear OS 6) satisfies Play. When targeting 35+, **use `wear-phone-interactions` ≥ 1.1.0**, or the app crashes at runtime [RELEASE-NOTES].
  - `compileSdk = 37` (or 37.2 if new APIs are needed).
- **Phone module:** `minSdk = 26`, matching Samsung's "Android 8.0 or higher" phone requirement for the Watch5 Pro [OFFICIAL Samsung]. `targetSdk = 36` (Play requirement for phone apps) [OFFICIAL].
- **Test matrix:** the physical Watch5 Pro (API 36 after the update), a Wear OS 5/API 34 emulator (users who never updated), a Wear OS 7.1/API 37.2 emulator (future-proofing; newer Galaxy watches such as the Watch8 and Watch9 already run Wear OS 7), and a phone emulator or real phone paired through the pairing assistant. Since Wear OS 6, official emulator images are signed builds, so `adb root` and userdebug logging are unavailable [OFFICIAL, Dec 2026 emulator notes].

## 11. Samsung SDKs and tools, and what is irrelevant now

| Tool / SDK | Runs on | Version (Dec 2026) | Relevance to this project | Evidence |
|---|---|---|---|---|
| **Samsung Health Sensor SDK** | Watch (Galaxy Watch4+ running Wear OS Powered by Samsung) | **v1.4.1** download | Low. Gives raw/processed BioActive data: accelerometer, BIA, MF-BIA, ECG, EDA, heart rate with IBI, PPG (green/IR/red), skin temperature, SpO2, sweat loss. "Does not support an emulator." **Distribution requires a partner request**: the app's package name and SHA-256 signature are registered after approval. Otherwise it works only with Health Sensor Service developer mode on | [OFFICIAL Samsung] |
| **Samsung Health Data SDK** | **Phone** (reads the Samsung Health app's data store, which includes watch-synced data) | **v1.1.0** download | Low/optional (e.g. "steps today" as a bonus). Requires Samsung Health ≥ 6.30.2, Android 10+ (API 29), Java 17; no emulator. The site has a "Migration to Samsung Health Data SDK" guide, so it supersedes the older Samsung Health SDK for Android (dates not checked) | [OFFICIAL Samsung] |
| **Google Health Services** (`androidx.health:health-services-client`) | Watch (any Wear OS) | not checked here | The standard, non-Samsung way to read steps or heart rate on the watch, if a "walk your pet" mechanic is ever added | [INFERENCE]. See research/21/23 |
| **Watch Face Studio** | Desktop authoring tool → Wear OS watch face | "**1.4.13 or higher** supports Watch Face Format"; builds faces for "Wear OS targeting API level 30 and higher" | Optional: a pet-themed watch face. Note that WFF faces are declarative and cannot run the game engine; a face would show data through complications from the app | [OFFICIAL Samsung] + [INFERENCE] |
| **Galaxy Watch Studio Converter** | Desktop | — | Only for converting old Tizen watch faces. Irrelevant | [OFFICIAL Samsung, developer portal] |
| **Galaxy Emulator Skin**, **Remote Test Lab** | Studio / web | — | Optional: Samsung-specific emulator skins and remote real devices | [OFFICIAL Samsung, site navigation; contents not reviewed] |
| **Tizen (Tizen .NET, Galaxy Watch for Tizen docs)** | Galaxy Watch3 and older | — | **Irrelevant.** Since Galaxy Watch4 (2021) Samsung watches run Wear OS Powered by Samsung, and apps ship via Google Play. New Tizen watch apps could not be registered after **Feb 8 2023**. Paid Tizen content sales ended Sep 30 2024, and Galaxy Store re-downloads for Tizen watches ended **Sep 30 2025** | Galaxy Watch dev landing page: "Develop Apps for Galaxy Watch, running on Wear OS Powered by Samsung". Samsung's "Galaxy Watch for Tizen" pages show the banner "DISTRIBUTION OF TIZEN-BASED WATCH APPS HAS BEEN DISCONTINUED" [OFFICIAL]. Dates [SECONDARY: Samsung developer forum notice, Android Authority, heise] |

Samsung's developer landing page now sends app developers to Wear OS: "Develop Apps for Galaxy Watch, running on Wear OS Powered by Samsung". The Tizen docs are kept only as "Galaxy Watch for Tizen Documentation" [OFFICIAL]. **Write the app in Kotlin with Jetpack Compose for Wear OS, exactly as for any Wear OS watch.** There is no Samsung-specific UI SDK to adopt.

---

## Recommendations for this project

1. **Ship a standalone watch app** (`com.google.android.wearable.standalone=true`) that contains the complete game. The phone app is an optional companion for viewing status, changing settings and remote care.
2. **Use one applicationId for both apps**, for example `com.<you>.retrotamagochi`, and one signing setup, with Play App Signing for both under one listing. Give the watch APK its own versionCode scheme (`36xxxxxxx`).
3. **Gradle modules:** `:core-sim` (pure Kotlin engine), `:core-sync` (paths, keys, codec), `:wear`, `:mobile`.
4. **Dependencies:**
   - Both modules: `com.google.android.gms:play-services-wearable:20.0.1` and `org.jetbrains.kotlinx:kotlinx-coroutines-play-services`.
   - Watch module: `androidx.wear:wear-remote-interactions:1.2.0` and `androidx.wear:wear-phone-interactions:1.1.1`.
   - Skip Horologist DataLayer at first. Add `horologist-datalayer-watch/phone` only if its install and launch helpers save real work.
5. **Sync design as in §8:**
   - The watch is the source of truth.
   - `/pet/state` and `/pet/cmdack` are watch-owned, `/pet/settings` and `/pet/cmd/<uuid>` are phone-created, and there is one writer per path.
   - Commands are idempotent (UUID) and carry an expiry. The watch deletes each command item after processing it (the documented producer-consumer pattern).
   - Messages are used only for live, lossy interactions.
   - Mark items urgent only when the user is waiting for the result.
6. **Capabilities.** Use `retrotama_phone_app` and `retrotama_watch_app` in `res/values/wear.xml`, plus `res/raw/keep.xml` in both modules so R8 resource shrinking can't remove them.
7. **Listeners.**
   - Live `callbackFlow` listeners in ViewModels while the UI is visible.
   - One `WearableListenerService` on the watch, filtered to `/pet/cmd/` and `/pet/settings`.
   - No phone-side service unless a widget needs background refresh.
8. **Notifications.**
   - Post care alerts on the watch only.
   - The phone app does not post duplicate care alerts.
   - If it ever posts any, disable bridging from the watch app with `BridgingConfig.Builder(ctx, isBridgingEnabled = false)`. List in `addExcludedTags()` only the tags that *should* still reach the watch, never the care alerts.
9. **No network or backend in v1.** If backup is added later, use the app's own HTTPS backend plus WorkManager, and Credential Manager for sign-in, not the Data Layer.
10. **SDK levels:**
    - Watch: `minSdk 30`, `targetSdk 36`, `compileSdk 37.1` (needed by Compose BOM 2026.12.00; see 21 §2.4).
    - Phone: `minSdk 26`, `targetSdk 36`.
    - Re-check the Play target rule each August.
11. **Design for the Watch5 Pro's 450×450 round display.**
    - Expect about 225 dp; verify it.
    - Choose the integer LCD scale at runtime.
    - There is no physical rotating bezel, but there is a digital touch bezel. Support rotary input (Compose for Wear OS scrolling handles it) for scrolling and value changes, as Google asks. Never make it the *only* way to do something, because users can switch the touch bezel off. Verify on the device that the touch bezel delivers rotary events to the app.
    - Support the two side keys only through standard system behaviour. Home and Back are system-owned, and users can remap Back to "recent apps", so rely on swipe-to-dismiss (see research/24).
12. **Ignore Tizen and Samsung Health SDKs for v1.** Don't depend on One UI 9 Watch / Wear OS 7 features (Widgets, Live Updates) for the core experience, because the Watch5 Pro may never get them.

## Open questions / uncertainties

- **One UI 9 Watch (Wear OS 7) for the Watch5 Pro.** As of 2026-12-15 it is unconfirmed. Samsung's official SM-R920 firmware log ends at an Aug 2026 Wear OS 6 security build. As of Nov 24 2026, press reports said the Watch5 series "should" get it, but no beta existed. Samsung's August guidance (per SamMobile) said "before the end of 2026", while a German outlet expected 2027. If it arrives, the device moves to API 37.
- **Regional rollout dates.** The One UI 5/6/8 Watch dates above are Samsung's international (XX) builds for SM-R920. US and carrier builds (SM-R925U) may differ by days or weeks.
- **Whether the touch bezel reaches third-party apps as standard rotary events.** Samsung confirms the touch bezel exists on watches without a physical bezel, and Google lists it as a rotary source. Test it on the device.
- **Logical dp size and density** of the Watch5 Pro (about 225 dp at xhdpi) is an inference; confirm with `adb shell wm size/density`.
- **Identical-payload `putDataItem`** not firing `onDataChanged` is widely reported but not stated in the reference. The design avoids depending on it by always bumping `seq`.
- **Cloud backup on Samsung watches.** Google documents Wear OS 4+ backup through Google Drive (25 MB/app). Whether Galaxy watches route third-party app backups through Google or Samsung Cloud was not checked.
- **`play-services-wearable` changelog.** 20.0.1 is the newest on Google Maven (metadata updated 2026-04-28), but its release notes were not read, so API changes between 19.x and 20.x are not listed here.
- **Horologist** 0.8.x is alpha-only. If Google moves the helpers into androidx or deprecates them in 2027, revisit §2.12.
- **Inconsistency in the official sample**: the DataLayer sample sets `compileSdk = 36` with `targetSdk = 37`. Copy the pattern, not those numbers.

## Sources

Google (official)
- [official] Standalone vs non-standalone Wear OS apps — https://developer.android.com/training/wearables/apps/standalone-apps
- [official] Overview of Data Layer API — https://developer.android.com/training/wearables/data/overview
- [official] Choose a client type — https://developer.android.com/training/wearables/data/client-types
- [official] Sync data items with the Data Layer API — https://developer.android.com/training/wearables/data/data-items
- [official] Sync data (DataItems, Assets) — https://developer.android.com/training/wearables/data/sync
- [official] Send and receive messages on Wear — https://developer.android.com/training/wearables/data/messages
- [official] Handle Data Layer events — https://developer.android.com/training/wearables/data/events
- [official] Discover devices (NodeClient, CapabilityClient, reconnection times) — https://developer.android.com/training/wearables/data/discover-devices
- [official] Communicate directly over a network — https://developer.android.com/training/wearables/data/network-communication
- [official] Transfer Wear OS data to a new mobile device — https://developer.android.com/training/wearables/data/transfer-to-new-mobile
- [official] Cloud backup and restore — https://developer.android.com/training/wearables/data/cloud-backup-restore
- [official] Bridging options for notifications — https://developer.android.com/training/wearables/notifications/bridger
- [official] Authentication on wearables (Credential Manager, token sharing, OAuth) — https://developer.android.com/training/wearables/apps/auth-wear
- [official] Conserve power and battery (Data Layer section) — https://developer.android.com/training/wearables/apps/power
- [official] Connect a watch to a phone (pairing assistant) — https://developer.android.com/training/wearables/get-started/connect-phone
- [official] Package and distribute Wear OS apps — https://developer.android.com/training/wearables/packaging
- [official] Wear OS 6 behavior changes — https://developer.android.com/training/wearables/versions/6/changes
- [official] Wear OS 7 behavior changes — https://developer.android.com/training/wearables/versions/7/changes
- [official] Wear OS 7 features — https://developer.android.com/training/wearables/versions/7/features
- [official] Wear OS 7.1 — https://developer.android.com/training/wearables/versions/7-1
- [official] Wear OS 7.1 stable emulator (Dec 2026) — https://developer.android.com/training/wearables/versions/emulator/2026/12
- [official] Wear OS docs index (llms.txt) — https://developer.android.com/training/wearables/llms.txt
- [official] Rotary input with Compose — https://developer.android.com/training/wearables/compose/rotary-input
- [official] Google Play target API level requirement — https://developer.android.com/google/play/requirements/target-sdk
- [official] RemoteActivityHelper reference — https://developer.android.com/reference/kotlin/androidx/wear/remote/interactions/RemoteActivityHelper
- [official] PhoneTypeHelper reference — https://developer.android.com/reference/kotlin/androidx/wear/phone/interactions/PhoneTypeHelper
- [official] DataClient reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/DataClient
- [official] PutDataRequest reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/PutDataRequest
- [official] MessageClient reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/MessageClient
- [official] ChannelClient reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/ChannelClient
- [official] NodeClient reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/NodeClient
- [official] WearableListenerService reference — https://developers.google.com/android/reference/com/google/android/gms/wearable/WearableListenerService
- [official] androidx.wear release notes (remote-/phone-interactions) — https://developer.android.com/jetpack/androidx/releases/wear
- [official] Google Maven metadata, play-services-wearable — https://dl.google.com/android/maven2/com/google/android/gms/play-services-wearable/maven-metadata.xml
- [official] Google Maven metadata, wear-remote-interactions — https://dl.google.com/android/maven2/androidx/wear/wear-remote-interactions/maven-metadata.xml

Official samples / libraries
- [official] DataLayer sample (README, manifests, Gradle) — https://github.com/android/wear-os-samples/tree/main/DataLayer
- [official] Horologist repository README — https://github.com/google/horologist
- [official] Horologist DataLayer docs — https://google.github.io/horologist/datalayer/ (source: https://github.com/google/horologist/blob/main/docs/datalayer.md)
- [official] Horologist DataLayer helpers guide — https://google.github.io/horologist/datalayer-helpers-guide/ (source: https://github.com/google/horologist/blob/main/docs/datalayer-helpers-guide.md)
- [official] Maven Central metadata, horologist-datalayer — https://repo1.maven.org/maven2/com/google/android/horologist/horologist-datalayer/maven-metadata.xml

Samsung (official)
- [official] Samsung Newsroom, "Samsung Leads Holistic Health Innovation With Galaxy Watch5 and Galaxy Watch5 Pro" (Aug 10 2022, spec table) — https://news.samsung.com/global/samsung-leads-holistic-health-innovation-with-galaxy-watch5-and-galaxy-watch5-pro
- [official] Samsung US support, Galaxy smart watch and phone compatibility — https://www.samsung.com/us/support/answer/ANS00082502/
- [official] Samsung Health Sensor SDK overview — https://developer.samsung.com/health/sensor/overview.html
- [official] Samsung Health Sensor SDK app development process (partner request) — https://developer.samsung.com/health/sensor/process.html
- [official] Samsung Health Data SDK overview — https://developer.samsung.com/health/data/overview.html
- [official] Watch Face Studio overview — https://developer.samsung.com/watch-face-studio/overview.html
- [official] Samsung Developers, Galaxy Watch landing page — https://developer.samsung.com/galaxy-watch
- [official] Samsung Developers, Tizen landing page — https://developer.samsung.com/tizen
- [official] Samsung Developers, Galaxy Watch for Tizen FAQ ("Distribution of Tizen-based watch apps has been discontinued" banner) — https://developer.samsung.com/galaxy-watch-tizen/faq.html
- [official] Samsung software update history, Galaxy Watch5 Pro (SM-R920) — https://doc.samsungmobile.com/SM-R920/024774220907/eng.html
- [official] Samsung Support Singapore, "Galaxy Watch5 Pro LTE (45mm)" SM-R925FZTAXSP — https://www.samsung.com/sg/support/model/SM-R925FZTAXSP/
- [official] Samsung US support, Learn how to navigate your Galaxy watch (touch bezel, Home/Back keys) — https://www.samsung.com/us/support/answer/ANS10006865/
- [official] Samsung UK support, How to use the bezel of the Galaxy Watch — https://www.samsung.com/uk/support/mobile-devices/how-to-use-the-bezel-of-the-galaxy-watch/
- [official] Google Play listing, Galaxy Watch5 Plugin — https://play.google.com/store/apps/details?id=com.samsung.android.heartplugin
- [official] Google Play listing, Galaxy Wearable — https://play.google.com/store/apps/details?id=com.samsung.android.app.watchmanager
- [official] Google Play listing, Google Pixel Watch — https://play.google.com/store/apps/details?id=com.google.android.apps.wear.companion
- [official] Google Pixel Watch Help, compatibility requirements — https://support.google.com/googlepixelwatch/answer/12652073

Secondary
- [secondary] 9to5Google, Samsung starts rolling out Wear OS 7 to older Galaxy Watch models (Nov 24 2026) — https://9to5google.com/2026/11/24/samsung-galaxy-watch-wear-os-7-rollout
- [secondary] gHacks, One UI 9 Watch for Galaxy Watch8 (Nov 10 2026) — https://www.ghacks.net/2026/11/10/samsung-rolls-out-one-ui-9-watch-with-wear-os-7-to-the-galaxy-watch-8-and-galaxy-watch-8-classic/
- [secondary] Netzwelt, One UI 9 Watch roadmap (German) — https://www.netzwelt.de/news/260086-one-ui-9-watch-samsung-enthuellt-wear-os-7-fahrplan-galaxy-watches-bekommen-update-noch-2026.html
- [secondary] Wikipedia, Samsung Galaxy Watch 5 (model numbers) — https://en.wikipedia.org/wiki/Samsung_Galaxy_Watch_5
- [secondary] GSMArena, Galaxy Watch5 Pro specs — https://www.gsmarena.com/samsung_galaxy_watch5_pro-11749.php
- [secondary] Android Central, One UI 6 Watch (Wear OS 5) rollout — https://www.androidcentral.com/wearables/samsung-one-ui-6-watch-wear-os-5-official-rollout
- [secondary] Droid-Life, One UI 6 Watch for Watch6/5/4 (Nov 19 2024) — https://www.droid-life.com/2024/11/19/samsung-one-ui-6-watch-galaxy-watch-6-5-4-update/
- [secondary] SamMobile, Galaxy Watch5 / Watch5 Pro get One UI 8 Watch in the US (Dec 2025) — https://www.sammobile.com/news/galaxy-watch-5-watch-5-pro-get-one-ui-8-watch-update-in-the-us/
- [secondary] Droid-Life, Galaxy Watch5 Pro gets One UI 8 in US (Dec 9 2025) — https://www.droid-life.com/2025/12/09/galaxy-watch-5-pro-gets-one-ui-8-update-in-us/
- [secondary] Android Central, Watch5 users await One UI 8 Watch after beta — https://www.androidcentral.com/apps-software/wear-os/galaxy-watch-5-and-pro-users-await-one-ui-8-watch-update-after-beta-concludes
- [secondary] SamMobile, Galaxy Watch8 One UI 9 Watch goes global (Nov 24 2026) — https://www.sammobile.com/news/galaxy-watch-8-series-one-ui-9-watch-update-goes-global/
- [secondary] SamMobile, One UI 9 Watch eligibility — https://www.sammobile.com/news/samsung-galaxy-watch-one-ui-9-watch-wear-os-7-eligibility/
- [secondary] SammyFans, One UI 9 Watch announcement omits Watch7/6/5 (Nov 24 2026) — https://www.sammyfans.com/2026/11/24/samsung-one-ui-9-watch-8-7-6-5-press-release/
- [secondary] TechRepublic, One UI 9 Watch for Galaxy Watch8 — https://www.techrepublic.com/article/news-galaxy-watch8-one-ui-9-update/
- [secondary] Samsung Developer Forum, "Discontinuing Tizen-Based Watch Apps in Galaxy Store Notice" — https://forum.developer.samsung.com/t/discontinuing-tizen-based-watch-apps-in-galaxy-store-notice/27894
- [secondary] Android Authority, Tizen smartwatch Galaxy Store termination schedule — https://www.androidauthority.com/samsung-tizen-smartwatches-galaxy-store-termination-schedule-3447771/
- [secondary] heise, Tizen smartwatch support ends — https://heise.de/-10626720
- [secondary] APKMirror, Galaxy Watch5 Plugin listing (package name; superseded by the Google Play listing above) — https://www.apkmirror.com/apk/samsung-electronics-co-ltd/galaxy-watch5-plugin/

## Verification log

An adversarial verification pass on 2026-12-15 re-fetched the official sources listed below and tried to refute the claims above. It made the following corrections, all edited in place.

### Corrections

1. **`startRemoteActivityAttemptUnlock` is not API-37-only.**
   - Before: the file said both new 1.3.0 methods were "usable on API 37+ only" and labelled 1.3.0 "(API 37)".
   - Correct: only `startPhoneActivityWithUnlock` is `@RequiresApi(37)`. `startRemoteActivityAttemptUnlock` works on any API level and behaves as a standard remote launch below 37.
   - Also corrected: both methods were introduced in 1.3.0-alpha01 (May 19 2026), not in rc01. The extra unlock conditions (user enrolment, active auth session) and the full signatures were added.
   - Sources: https://developer.android.com/reference/kotlin/androidx/wear/remote/interactions/RemoteActivityHelper , https://developer.android.com/jetpack/androidx/releases/wear
2. **`BridgingConfig.addExcludedTags` semantics were reversed** in §5 "For the pet" and in Recommendation 8.
   - Before: "tag them and exclude them through BridgingConfig" to stop phone care alerts.
   - Correct: with `isBridgingEnabled = false`, the *excluded* tags are the only ones that **still bridge** ("bridging is only enabled for tagOne, tagTwo and tagThree"). Fixed, and added Google's advice not to use `setLocalOnly()` for this case.
   - Source: https://developer.android.com/training/wearables/notifications/bridger
3. **The Horologist `v0.6.10` pin was attributed to the wrong pages.**
   - Before: the overview and discover-devices pages.
   - Correct: the standalone-apps page holds the `tree/v0.6.10/datalayer/sample` link. Discover-devices links to the current helpers guide.
   - Sources: https://developer.android.com/training/wearables/apps/standalone-apps , https://developer.android.com/training/wearables/data/discover-devices
4. **The Watch5 Pro software history was sourced to the press, with approximate dates.**
   - Replaced with Samsung's official SM-R920 firmware log:
     - launch builds on Android R (11);
     - One UI 5 Watch on 2023-09-04 (Android T);
     - One UI 6 Watch on 2024-12-04 (Android U);
     - One UI 8 Watch on 2025-12-17 (Android B, build R920XXU1DYK4);
     - latest build R920XXS2DZG3 on 2026-08-24 (patch 2026-08-05), still Wear OS 6.
   - The "no One UI 7 Watch" point is now officially backed.
   - Source: https://doc.samsungmobile.com/SM-R920/024774220907/eng.html
5. **The One UI 9 Watch scope was incomplete.**
   - Before: "rolled out to Galaxy Watch8 / 8 Classic only".
   - Correct: it debuted on the Galaxy Watch9 / Watch Ultra 2 (Jul 22 / Aug 7 2026) and became stable for the Watch8 from Nov 9 2026. As of Nov 24 2026, Watch7/Ultra/Watch6 were in beta, the Watch5 series "should" get it with no beta, and the Watch4 will not get it.
   - Sources [secondary]: https://9to5google.com/2026/11/24/samsung-galaxy-watch-wear-os-7-rollout , https://www.ghacks.net/2026/11/10/samsung-rolls-out-one-ui-9-watch-with-wear-os-7-to-the-galaxy-watch-8-and-galaxy-watch-8-classic/
6. **Model numbers were tagged [SECONDARY] only.**
   - SM-R920 = "Galaxy Watch5 Pro" is confirmed by Samsung's firmware page.
   - SM-R925F = "Galaxy Watch5 Pro LTE (45mm)" is confirmed by Samsung Support SG.
   - Sources: https://doc.samsungmobile.com/SM-R920/024774220907/eng.html , https://www.samsung.com/sg/support/model/SM-R925FZTAXSP/
7. **The touch bezel was tagged [SECONDARY] and "may or may not exist".**
   - Samsung officially states that Wear OS Galaxy watches without a physical rotating bezel have a digital touch bezel, which can be disabled in Settings > General > Touch bezel. It also documents the Home (Power) and Back keys, including remapping Back to "Show recent apps".
   - Recommendation 11 changed from "treat rotary as optional" to "support rotary (Google: for all essential interactions), but never as the only path".
   - Sources: https://www.samsung.com/us/support/answer/ANS10006865/ , https://www.samsung.com/uk/support/mobile-devices/how-to-use-the-bezel-of-the-galaxy-watch/ , https://developer.android.com/training/wearables/compose/rotary-input
8. **The plugin name and package were unverified ("Galaxy Watch5 Manager").**
   - The Google Play listing for `com.samsung.android.heartplugin` is titled "Galaxy Watch5 Plugin".
   - `com.samsung.android.app.watchmanager` (Galaxy Wearable) and `com.google.android.apps.wear.companion` (Google Pixel Watch) were also confirmed on Play.
   - Source: https://play.google.com/store/apps/details?id=com.samsung.android.heartplugin
9. **Pixel Watch iPhone support came from a search snippet.**
   - The page was opened. It says "Important: iPhones aren't supported." and lists per-model Android minimums from Android 8.0 (Pixel Watch) to Android 12.0 (Pixel Watch 5). Upgraded to [OFFICIAL].
   - Source: https://support.google.com/googlepixelwatch/answer/12652073
10. **"Deleting another node's DataItem" was an open question.**
    - The `DataClient` reference explicitly documents a **Producer-consumer** pattern: one node creates the item, another deletes it after processing, with unique IDs and immutable items.
    - The sync design (§8.1 point 4, §8.2, §8.3 code, Recommendation 5) now has the watch delete processed `/pet/cmd/<uuid>` items. The open question was removed.
    - Source: https://developers.google.com/android/reference/com/google/android/gms/wearable/DataClient
11. **Missing caveat: the official DataLayer sample's watch manifest sets `standalone=false`.**
    - Added a warning not to copy it.
    - Source: https://github.com/android/wear-os-samples/blob/main/DataLayer/Wearable/src/main/AndroidManifest.xml
12. **Missing Wear OS 7.1 details.**
    - Added: no minSdk/targetSdk change is needed to *run* on 7.1; AGP 9.5.0+ is needed for per-process `<memory-budget>`; and the `SDK_INT` before `SDK_INT_FULL` guard, which matters because `minSdk 30` devices throw `NoSuchFieldError` otherwise.
    - Source: https://developer.android.com/training/wearables/versions/7-1
13. **Tizen status was entirely [SECONDARY].**
    - Added Samsung's official banner "DISTRIBUTION OF TIZEN-BASED WATCH APPS HAS BEEN DISCONTINUED" and the Sep 30 2024 paid-sales stop (secondary).
    - Source: https://developer.samsung.com/galaxy-watch-tizen/faq.html
14. **Minor additions.**
    - Cloud backup does not support partial backups: over 25 MB means nothing is backed up.
    - `RemoteActivityHelper` constructor default executor and `RemoteIntentException`.
    - Signed emulator images since Wear OS 6 (no `adb root`).
    - Sources: https://developer.android.com/training/wearables/data/cloud-backup-restore , https://developer.android.com/training/wearables/versions/emulator/2026/12

### Claims re-checked and confirmed (no change needed)

**Library and tooling versions**
- `play-services-wearable` 20.0.1 is the newest on Google Maven (lastUpdated 2026-04-28). It is used in the overview page and in the official sample.
- `wear-remote-interactions` 1.2.0 (Feb 25 2026) is stable and 1.3.0-rc01 (Nov 4 2026) is the newest pre-release. The 1.2.0 notes (Wear 6 SDK path, CVE-2022-2390 Play Basement fix) are confirmed.
- `wear-phone-interactions` 1.1.1 (Jul 15 2026, `redirect_uri` validation) is stable. 1.1.0 (Feb 26 2025) is "required before updating targetSdkVersion to 35 or higher. Otherwise, runtime exception will be thrown". `DEVICE_TYPE_NONE` = 4 was added in 1.1.0.
- androidx wear release page: "last updated on: December 02, 2026".
- Horologist: `horologist-datalayer` and `-watch` are at 0.8.4-alpha (2026-08-10), and the last non-suffixed release is 0.7.15. The README's maintained-branches table (0.7.x / 0.8.x main, Kotlin 2.2, JDK 17, minSdk 26) and DataLayer section match. The helpers-guide details (`wear_keep.xml`, issue 348688201, `REMOTE_LAUNCH_ALLOWED`, capability names) match.
- DataLayer sample: wear `minSdk 26` / phone `minSdk 23`, `compileSdk 36`, `targetSdk 37`, kotlinx-coroutines 1.11.0, and intent filters `/count` and `/start-activity` all match.
- Wear OS 7.1: Android 17 QPR2, API 37.2, `CINNAMON_BUN_2`, released Dec 2 2026, "incremental minor SDK release with no target-SDK breaking changes", Android Studio Quail 4 | 2026.1.4, AGP 9.4.0, `release(37) { minorApiLevel = 2 }`, Ranking/AI-summary bridging, content-based matching, `<memory-budget android:feature="watch">`.

**Play policy**
- From Aug 31 2026, phones must target API 36 and Wear OS apps API 35. Existing Wear OS apps at API 33 or lower are restricted. Extension available to Nov 1 2026.
- The standalone-apps page still says "target API level must be 34 or higher" (stale; page last updated 2026-12-09).

**Data Layer guides and references**
- Overview: only allowed channel ("don't try to open low-level sockets"), Bluetooth / Google-cloud transport, end-to-end encryption, package-name and signature match, Android-only, `checkApiAvailability`, cheap clients, main-thread callbacks / custom Looper.
- Data items: 100 KB payload, `setUrgent()` and up to 30 minutes for non-urgent items, buffering while disconnected, "not serve as a storage mechanism", reset on phone uninstall, Asset deduplication.
- `PutDataRequest.setUrgent()` wording.
- `MessageClient`:
  - successful only means "queued", and "doesn't guarantee delivery";
  - payloads "generally not larger than 100k";
  - `sendRequest` fails after 1 minute;
  - constants `ACTION_MESSAGE_RECEIVED` / `ACTION_REQUEST_RECEIVED`, `FILTER_LITERAL` = 0, `FILTER_PREFIX` = 1;
  - `addRpcService`.
- `DataClient`: `wear://<node_id>/<path>`, wildcard host deletes, `addListener(listener, uri, filterType)`.
- `WearableListenerService`: actions, coalescing, buffer closed after the callback, background thread, `onNodeMigrated`.
- `NodeClient`: "New code should use CapabilityClient".
- `CapabilityClient.addListener(listener, String capability)`.
- Discover-devices: up to 4 minutes to reconnect, reachable vs nearby, `FILTER_ALL` standalone check.
- Power page: `adb shell dumpsys activity service WearableService` with RpcService/DataService; "Wait until your app is active…"; don't ping.

**Network and other guides**
- Network page: proxied through the phone, `android.webkit`/`CookieManager` unavailable, WorkManager, FCM, `requestNetwork` / `bindProcessToNetwork`, `ADD_NETWORK_SETTINGS` + `CHANGE_WIFI_STATE`.
- The 4 KB/s BLE figure is on the standalone-apps page.
- Packaging: separate APKs, versionCode example `361520203`, don't set `required="false"` on `android.hardware.type.watch`, same package name, kids' apps must be standalone.
- Auth page: Credential Manager recommended (Wear OS 3+), now-deprecated standalone Google Sign-In button, token sharing "works only on Android-paired watches", `RemoteAuthClient.create(context).sendAuthorizationRequest(...)`, `https://wear.googleapis.com/3p_auth/<package>`, RFC 8628.
- Transfer to new mobile: Wear OS 4+, `NODE_MIGRATED`, `onNodeMigrated`.
- Cloud backup: Wear OS 4+, charging, Wi-Fi, Google Account, 24 h, 25 MB.
- Wear OS 7: `ACCESS_LOCAL_NETWORK` for API 37 targets; Widgets "evolving" from Tiles; Live Updates "recommended upgrade path over the legacy Ongoing Activities API", with auto-bridging "on supporting OEM devices".
- Emulator pairing assistant: phone on Android 11+ with Play Store, Pixel Watch app, "Pair Wearable".

**Samsung**
- Newsroom spec table: 45.4 × 45.4 × 10.5 mm, 46.5 g, 1.4″ (34.6 mm) 450×450 Super AMOLED, Sapphire Crystal, Exynos W920 dual-core 1.18 GHz, 1.5 GB + 16 GB, 590 mAh (typical), WPC-based Faster Charging, Wear OS 3.5 / One UI Watch 4.5, BioActive + Temperature sensors (infrared per body text), BT 5.2, Wi-Fi a/b/g/n 2.4 + 5 GHz, NFC, GNSS, 5ATM + IP68 / MIL-STD-810H, Android 8.0+ with more than 1.5 GB RAM, GMS activation footnote, $449 / $499, retail from Aug 26 2022, "60% larger" battery than Watch4.
- Samsung US support ANS00082502: Watch5/5 Pro need Android 8.0 + 1.5 GB RAM; "Galaxy Watch4, Watch5, Watch6, Watch7, Watch Ultra, and Watch FE: These watches rely on Google Play services which is not supported on iOS."
- Samsung Health Sensor SDK v1.4.1: Watch4+, no emulator, partner request with package and SHA-256, developer mode.
- Samsung Health Data SDK v1.1.0: Samsung Health 6.30.2+, Android 10 (API 29)+, Java 17, no emulator, migration guide.
- Watch Face Studio: "1.4.13 or higher supports Watch Face Format", "API level 30 and higher".
- Galaxy Watch landing page: "Develop Apps for Galaxy Watch, running on Wear OS Powered by Samsung".

### Not re-verified
- The ~225 dp logical width.
- Whether identical payloads suppress `onDataChanged`.
- Samsung's choice of backup transport.
- The `play-services-wearable` 20.x changelog.
- The exact Feb 8 2023 Tizen registration cutoff (secondary only).
