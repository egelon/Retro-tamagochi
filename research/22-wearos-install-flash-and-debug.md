# 22 — Installing ("flashing") apps onto the watch and debugging

> **Scope.** How to get our Wear OS app (and its phone companion) onto a real Samsung Galaxy Watch 5 Pro and onto the emulator, how to debug, profile and test it, and how it reaches users through Google Play. The state described is as of **2026-12-15**.
>
> **Target hardware.** Samsung Galaxy Watch 5 Pro (model SM-R920 Wi-Fi / SM-R925 LTE) paired with an Android phone through the Galaxy Wearable app.
>
> **Evidence tags.** Each non-trivial claim carries one of these tags:
>
> | Tag | Meaning |
> |---|---|
> | **[OFFICIAL]** | Google (developer.android.com, support.google.com) or Samsung (developer.samsung.com, doc.samsungmobile.com) documentation, read for this file |
> | **[RELEASE-NOTES]** | AndroidX, Platform-Tools, Play services or Wear OS release notes |
> | **[SAMPLE]** | Official sample code (github.com/android/wear-os-samples) |
> | **[SECONDARY]** | Tutorial, blog, forum or press article. Plausible, not authoritative |
> | **[INFERENCE]** | Our own reasoning from the above. Verify before relying on it |

---

## TL;DR

- **You never "flash" an app.** A Wear OS app is a normal Android APK/AAB. You *install* it with ADB (Android Studio does this for you) or through Google Play. Galaxy Watch firmware is updated only by Samsung's over-the-air updates. Developers have no supported way to flash it. **[OFFICIAL]** / **[INFERENCE]**, §1.
- **The Galaxy Watch 5 Pro has no USB data connection.** Every developer connection goes over **Wi-Fi with ADB "Wireless debugging"**: one-time `adb pair ip:pairingPort` with a 6-digit code, then `adb connect ip:connectPort`. The watch and the computer must be on the same Wi-Fi network, and that network must allow device-to-device traffic. **[OFFICIAL]**, §2.
- **Debugging over Bluetooth through the phone is dead.** Google's docs say: "Debugging over Bluetooth is no longer supported as of Wear OS 3." Ignore older tutorials that show `adb forward tcp:4444 localabstract:/adb-hub`. **[OFFICIAL]**, §2.7.
- **The watch's own Wi-Fi power saving causes most connection drops.** On Galaxy Watch, turn on **Developer options → Turn off automatic Wi-Fi**. Otherwise the watch drops Wi-Fi (and ADB) whenever it can reach the phone over Bluetooth. Samsung's Watch Face Studio guide instead turns Bluetooth off. That also works, but it breaks phone–watch Data Layer testing. **[OFFICIAL]** (Samsung) + **[INFERENCE]**, §2.3 and §7.
- **The Galaxy Watch 5 Pro currently runs Wear OS 6** (One UI 8 Watch, Android 16, API 36). Its latest build is R920XXS2DZG3, dated 2026-08-24. The newest platform is **Wear OS 7.1** (API 37.2, released 2 Dec 2026). The emulator for it needs **Android Studio Quail 4 (2026.1.4) or newer**. The current stable Studio is **Rabbit 3 (2026.2.3)**. Since Wear OS 6, emulator images are **signed builds**, so `adb root` is not available. **[OFFICIAL]**, §1.3 and §4.
- **Android Studio has Wear-specific tooling.** It has run configurations for **Wear OS Tile**, **Wear OS Complication** and **Wear OS Watch Face**, a **Wear OS emulator pairing assistant**, tile previews, and `@WearPreviewDevices` / `@WearPreviewFontScales` Compose previews. Tiles can also be added from the shell with `adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile --ecn component <pkg>/<TileService>`. **[OFFICIAL]**, §3 and §5.
- **Battery and performance work is measured, not guessed.** Use `adb shell dumpsys batterystats`, `dumpsys jobscheduler`, `dumpsys sensorservice`, `dumpsys activity service WearableService`, the Power Profiler, Perfetto traces and Macrobenchmark. Measure **release/benchmark builds on the real watch**, because debug builds and emulators misrepresent performance. Battery Historian was archived on 29 Dec 2022, and the old Studio Energy Profiler page now redirects to the Power Profiler. The Power Profiler's per-rail power data (ODPM) exists only on Pixel 6 and later Pixel devices, so on the Galaxy Watch rely on traces and `batterystats`. **[OFFICIAL]**, §5.
- **The phone app and the watch app must share the same `applicationId` and the same signing key.** Without both, the Data Layer silently refuses to talk. This bites when one side is debug-signed and the other comes from Play. **[OFFICIAL]**, §3.7.
- **Distribution is Google Play only.** Use an AAB, `<uses-feature android:name="android.hardware.type.watch"/>`, an explicit `com.google.android.wearable.standalone` flag, the dedicated "Wear OS only" release track (introduced March 2023), a closed test, then opt-in to Wear OS review. From **31 Aug 2026, Wear OS apps must target API 35+** (phone apps API 36+). Samsung's support site states that *"The Galaxy Store cannot be accessed on Wear OS models"*, so Galaxy Watch4-and-later apps come only from the Play Store. Samsung's developer site marks Tizen watch-app distribution as discontinued (the 8 Feb 2023 registration cutoff is from a search summary only). **[OFFICIAL]** + **[SECONDARY]**, §6.

---

## 1. Terminology: "flashing" vs installing

### 1.1 What each word actually means

| What people say | What really happens | Tool | Possible on Galaxy Watch 5 Pro? |
|---|---|---|---|
| "Flash the app to the watch" | **Install an APK** into the user partition with the package manager | Android Studio Run, `adb install`, `bundletool install-apks`, `android install`, Google Play | **Yes**, over Wi-Fi ADB **[OFFICIAL]** |
| "Flash firmware / OS image" | Write a full system image (bootloader, system, vendor) | `fastboot`, factory or OTA image | **No supported developer path.** See below **[INFERENCE]** |
| "Push a watch face" | Install a Watch Face Format APK, or install one at runtime through the Watch Face Push API from a marketplace app | Android Studio, ADB, Watch Face Push | Yes, it is just an APK **[OFFICIAL]** |
| "Sideload" | `adb install` of an APK that did not come from Play | ADB | Yes, but only with Developer options enabled. A Wear OS watch has no "install unknown apps from file" flow for end users **[INFERENCE]** |

An Android app, on a phone or a watch, is a signed **APK**. For Play, it ships as an **AAB** (Android App Bundle) from which Play generates device-specific APKs. Installing replaces only your app's package and keeps the OS untouched. That is why it is safe and reversible: `adb uninstall <pkg>` removes it. **[OFFICIAL]** (Android App Bundle / packaging docs)

### 1.2 Why Galaxy Watch firmware is out of scope

- Google's debugging page says you can *"flash a software image directly onto watches that support a USB data connection"*, for example a factory or full OTA image on a **Google Pixel Watch**. USB debugging itself is only for *"supported watches that have a USB connection, such as a charging cradle that supports data transfer"*. **[OFFICIAL]** (Debug a Wear OS app)
- The Galaxy Watch 5 Pro has **no USB data connection available to consumers**. It charges on a wireless puck. Samsung's guides for this watch generation only describe Wi-Fi ADB. **[OFFICIAL]** (Samsung "Connect Galaxy Watch to Android Studio over Wi-Fi", 2024-04-30). One older Samsung Health Sensor SDK page mentions placing *"the watch on the cradle"* with a 5-pin USB cable. We found no such data cradle sold for the Watch 5 Pro. Treat it as a special developer accessory, not something we can count on. **[INFERENCE]**
- Samsung ships firmware as OTA updates through the Galaxy Wearable app. Its release notes page for SM-R920 lists build **R920XXS2DZG3**, Android version "B (Android Wear 6.0)", released **2026-08-24**, security patch 2026-08-05. **[OFFICIAL]** (doc.samsungmobile.com)
- **Consequence for us:** we cannot pick the OS version on the real watch. To test other Wear OS versions (for example Wear OS 7 / 7.1), use the **emulator**. To test Samsung-specific behaviour, use the **real watch**. **[INFERENCE]**

### 1.3 Current platform landscape (2026-12-15)

| Wear OS | Android base | API level | Notes |
|---|---|---|---|
| **7.1** | Android 17 QPR2 | **37.2** (`Build.VERSION_CODES_FULL.CINNAMON_BUN_2`) | Released **2 Dec 2026**. Stable emulator build `CP4A.261205.006.E1`. "No target-SDK breaking changes" **[OFFICIAL]** |
| 7 | Android 17 | 37 | New: one-handed gestures framework, `ACCESS_LOCAL_NETWORK` permission for apps targeting 37, background audio hardening **[OFFICIAL]** |
| 6.1 | Android 16 QPR | 36.1 | **[OFFICIAL]** |
| **6** | Android 16 | 36 | **What our Galaxy Watch 5 Pro runs now** (One UI 8 Watch). First Wear OS release whose emulator image is a signed build (no root) **[OFFICIAL]** |
| 5.1 | Android 15 | 35 | **[OFFICIAL]** |
| 5 | Android 14 | 34 | **[OFFICIAL]** |
| 4 | Android 13 | 33 | Minimum for ADB *Wireless debugging* with pairing codes on Wear OS **[OFFICIAL]** (adb docs: "Android 13 (API level 33) or higher for TV and WearOS") |
| 3 | Android 11 | 30 | Bluetooth debugging removed **[OFFICIAL]** |

- **Galaxy Watch 5 Pro and Wear OS 7.** Press reports say Samsung's stable One UI 9 Watch (Wear OS 7) started rolling out on the Galaxy Watch 8 / 8 Classic in South Korea around 9–10 Nov 2026, followed by the US. SamMobile (Nov 2026) and 9to5Google (24 Nov 2026) say the Watch 5 series is eligible and expected to follow, with no beta for it. The Galaxy Watch 4 series is excluded. Netzwelt expects older watches only in 2027. As of 15 Dec 2026, Samsung's SM-R920 release-notes page still lists only Wear OS 6 builds. **Not confirmed. Plan for Wear OS 6 on the real device.** **[SECONDARY]** + **[OFFICIAL]** (release-notes page)

### 1.4 Deprecated or superseded things to ignore in older tutorials

| Superseded item | Replacement | Since | Evidence |
|---|---|---|---|
| ADB over Bluetooth through the phone (`adb forward tcp:4444 localabstract:/adb-hub`, "Debugging over Bluetooth" toggle) | Wi-Fi wireless debugging | Wear OS 3 | **[OFFICIAL]** |
| Legacy "Debug over Wi-Fi" on fixed port 5555 (`adb connect <ip>:5555`), no pairing | "Wireless debugging" with pairing code (TLS) | Wear OS 4 / Android 13 | **[OFFICIAL]** (Samsung Health Sensor page still shows the old flow) + **[INFERENCE]** |
| Tizen `.wgt`/`.tpk` watch apps, Galaxy Watch Studio, Galaxy Store watch-app registration | Wear OS APK/AAB on Google Play | New Tizen registrations closed 8 Feb 2023 | **[OFFICIAL]** / **[SECONDARY]** |
| `adb install --fastdeploy` | `android install` (Android CLI, delta install) | Deprecated in Platform-Tools **37.0.3** (Nov 2026). Still usable for now as `--deprecated-fastdeploy`, to be removed later | **[RELEASE-NOTES]** |
| `ADB_MDNS_OPENSCREEN` mDNS backend | `libadbmdns` (the only backend) | Platform-Tools 37.0.1 (Jul 2026): the variable "no longer has any effect". The adb docs page still tells you to set it to 0; ignore that | **[RELEASE-NOTES]** |
| Battery Historian | Power Profiler, Perfetto, `dumpsys batterystats` | Repository archived 29 Dec 2022 | **[OFFICIAL]** (GitHub archive banner) |
| Android Studio **Energy Profiler** | **Power Profiler** (since Hedgehog) + System Trace | The old `studio/profile/energy-profiler` URL now redirects to the Power Profiler page | **[OFFICIAL]** |
| `systrace` (used to ship in Platform-Tools) | Studio Profiler / Perfetto | Platform-Tools notes: "obsoleted in favor of Studio Profiler, gpuinspector.dev, or Perfetto" | **[RELEASE-NOTES]** |
| Rooted emulator images (`adb root`) | Signed images. Use debuggable app + `run-as` | Wear OS 6 emulator | **[OFFICIAL]** |
| Phone-only release track carrying Wear bundles | Dedicated "Wear OS only" track | March 2023. Un-migrated Wear releases on the mobile track can no longer be updated since Sept 2023 | **[OFFICIAL]** |

---

## 2. Preparing the Galaxy Watch 5 Pro for development

### 2.1 Relevant hardware facts

| Fact | Value | Evidence |
|---|---|---|
| SoC / RAM / storage | Exynos W920 dual-core 1.18 GHz, **1.5 GB RAM**, 16 GB storage | **[OFFICIAL]** (Samsung Newsroom launch spec table) |
| Wi-Fi / Bluetooth | 802.11 a/b/g/n, 2.4 + 5 GHz; Bluetooth 5.2 | **[OFFICIAL]** (Samsung Newsroom spec table) |
| Display | 1.4" (34.6 mm) round, 450 × 450 px Super AMOLED, sapphire crystal; "protruded bezel" (not rotating) | **[OFFICIAL]** (Samsung Newsroom spec table). Density is not published: check on-device with `adb shell wm size` and `adb shell wm density` |
| Battery | 590 mAh (typical) | **[OFFICIAL]** (Samsung Newsroom) |
| USB data | **None.** Charging is WPC-based wireless charging (puck) | **[OFFICIAL]** (Newsroom lists only wireless charging; Samsung documents only Wi-Fi ADB flows) + **[INFERENCE]** (no data path) |
| Companion | Galaxy Wearable app on an **Android** phone | **[SECONDARY]** |

### 2.2 Enable Developer options

**Galaxy Watch (Samsung path)** **[OFFICIAL]** (Samsung developer blog, 2024-04-30; Samsung Health Sensor SDK guide):

1. **Settings → About watch → Software information** (the Health Sensor SDK guide writes just "Software").
2. Tap **Software version** **five times**. A toast confirms that Developer mode is on.
3. **Developer options** is now visible in the Settings list.

**Generic Wear OS path (Pixel Watch, emulator)**: Settings → System → About (→ Versions) → tap **Build number** seven times (enter the PIN/pattern if asked). **[OFFICIAL]** (Create and run your first Wear OS app). Menu labels differ per OEM. Samsung's Health Sensor SDK guide warns: *"There may be differences in the settings depending on your One UI version."* **[OFFICIAL]**

### 2.3 Turn on the right switches

In **Settings → Developer options** on the watch: **[OFFICIAL]** (Samsung + Google)

| Switch | Why |
|---|---|
| **ADB debugging** | Master switch for the ADB daemon |
| **Wireless debugging** | Starts the TLS ADB service on Wi-Fi. Accept **"Always allow on this network"** |
| **Turn off automatic Wi-Fi** (Samsung) | Stops the watch from switching Wi-Fi off to save power while it can reach the phone over Bluetooth. Without it, ADB drops whenever Wi-Fi turns off **[OFFICIAL]** (listed in Samsung's guide) + **[INFERENCE]** (the reason) |

Also connect the watch to the same Wi-Fi as the computer: **Settings → Connections → Wi-Fi**. **[OFFICIAL]**

**"Bluetooth-only mode".** Galaxy Watch has no developer switch with that name. The thing that keeps the watch "Bluetooth-only" is the automatic Wi-Fi power saving, and **Turn off automatic Wi-Fi** is the Samsung-documented way to defeat it. Samsung's Watch Face Studio guide takes the opposite route and disables Bluetooth entirely (§7, gotcha 2). Power saving mode and similar battery modes also restrict radios, so leave them off while debugging. **[OFFICIAL]** (Samsung switch list) + **[INFERENCE]** (interpretation)

**Why the Wi-Fi switch matters.** Google's network guide says: *"When a watch has a Bluetooth connection to a phone, the watch's network traffic is generally proxied through the phone"*. It also says acquiring Wi-Fi *"might not be instantaneous, because a watch's Wi-Fi or cellular radio might be off to preserve battery."* **[OFFICIAL]** The platform therefore keeps Wi-Fi off when Bluetooth to the phone is enough. That is good for battery and fatal for a Wi-Fi ADB session. **[INFERENCE]**

### 2.4 Pair once, then connect

You pair only once per computer. Google says you must reconnect *"each time you restart wireless debugging or change Wi-Fi networks"* **[OFFICIAL]**. A watch reboot restarts wireless debugging, so expect to reconnect after reboots too. **[INFERENCE]**

```bash
# 0) Prerequisites: adb >= 30.0.0 (use current Platform-Tools; 37.0.3 is current stable, Nov 2026)
adb version

# 1) On the watch: Developer options > Wireless debugging > Pair new device
#    The watch shows: Wi-Fi pairing code, IP address, and a *pairing* port.
adb pair 192.168.1.50:37099          # use the PAIRING port
# Enter pairing code: 123456
# -> Successfully paired to 192.168.1.50:37099

# 2) Back on the Wireless debugging screen (NOT the "Pair new device" dialog)
#    read the IP and the *connection* port (usually different from the pairing port).
adb connect 192.168.1.50:41235       # use the CONNECTION port
adb devices
# List of devices attached
# 192.168.1.50:41235   device

# 3) With more than one device attached, always pick the watch explicitly
adb -s 192.168.1.50:41235 shell getprop ro.build.version.sdk   # -> 36 on Wear OS 6
```
**[OFFICIAL]** (Debug Wear OS over Wi-Fi; Samsung blog). The pairing and connection ports differ, and Samsung notes that the pairing code and port can change on every attempt. **[OFFICIAL]**

Samsung's Health Sensor guide also shows the non-interactive form `adb pair <ip>:<port> <pairing-code>`. **[OFFICIAL]**

### 2.5 Pairing from inside Android Studio

- Android Studio offers **Pair Devices Using Wi-Fi** in the device drop-down and in **Device Manager**. It has two methods: **QR code** and **pairing code**. **[OFFICIAL]** (Run apps on a hardware device)
- **Use the pairing-code method for the watch.** The QR method expects the *device* to scan a code shown on the computer. The Galaxy Watch has no camera. **[INFERENCE]** The same applies to `adb pair --qr`, a terminal QR code added in Platform-Tools 37.0.3. **[RELEASE-NOTES]** + **[INFERENCE]**
- Once paired and connected, the watch appears in the Studio device drop-down like any phone.

### 2.6 Legacy "Debug over Wi-Fi" (port 5555)

Samsung's Health Sensor SDK "Device Setting" page still tells you to enable **"Debug over Wi-Fi"** and run `adb connect <watch-IP>:5555`, then accept **"Always allow from this computer"** on the watch. **[OFFICIAL]** This is the pre-Wear-OS-4 flow. On a Watch 5 Pro running Wear OS 6, expect the **Wireless debugging + pairing** flow from §2.4 instead. **[INFERENCE]**

### 2.7 Bluetooth debugging: no

- Google: *"Debugging over Bluetooth is no longer supported as of Wear OS 3."* **[OFFICIAL]**
- Samsung developer-relations staff on the Samsung forum: *"Debug over Bluetooth is not yet supported in Galaxy Watches with Galaxy Wearable."* **[SECONDARY]** (forum, via search snippet)
- So the old phone-relay recipe (`adb forward tcp:4444 localabstract:/adb-hub; adb connect 127.0.0.1:4444`) does not apply to our watch. **[INFERENCE]**

### 2.8 ADB Wi-Fi 2.0 (Android 17+)

Android 17 with **adb 37.0.0+** introduced **ADB Wi-Fi 2.0**: *"the device will automatically connect to the workstation when the device connects to a wireless debugging trusted network."* You can check support with `adb mdns track-services --proto-text`, looking for `mdns_service_version: "2.0"`. **[OFFICIAL]** (adb docs)

Our Watch 5 Pro is on Wear OS 6 (Android 16), so it does **not** have this today. If Samsung ships One UI 9 Watch (Wear OS 7, Android 17) to it, auto-reconnect *may* arrive. Whether Samsung's build enables it is unverified. **[INFERENCE]** Platform-Tools 37.0.4 (canary, Dec 2026) also fixes *"wireless debugging auto-reconnect after transient TCP drops."* **[RELEASE-NOTES]**

### 2.9 Troubleshooting checklist

| Symptom | Fix | Evidence |
|---|---|---|
| `adb pair` times out | Same SSID on both? Enterprise/guest Wi-Fi often has **AP/client isolation**. Use a phone hotspot or home router | **[OFFICIAL]** |
| `failed to connect` after it worked earlier | The connection port changed (Wireless debugging toggled, watch rebooted, Wi-Fi changed). Re-read the port on the watch | **[OFFICIAL]** |
| Device shows `offline` / `unauthorized` | Accept the prompt on the watch. Toggle Wireless debugging off and on. Run `adb kill-server && adb start-server` | **[OFFICIAL]** |
| Auto-discovery does not work | Run `adb server-status` and check for `version: "37.0.0"` or higher and `mdns_enabled: true`. If false, set `ADB_MDNS=1` and restart the server. Run `adb mdns track-services --proto-text` to see whether the network passes mDNS | **[OFFICIAL]** |
| Drops every few minutes | Enable **Turn off automatic Wi-Fi** (§2.3). Keep the watch awake and on the charger during long sessions | **[OFFICIAL]** + **[SECONDARY]** (forum) |
| macOS: `EHOSTUNREACH` after Studio closes | Fixed in Platform-Tools **37.0.4, which is still Canary only** (Dec 2026): adb gets its own Local Network permission on macOS 27.2+. On stable 37.0.3, keep Studio (or whatever started the adb server) running | **[RELEASE-NOTES]** + **[INFERENCE]** (workaround) |

**Reconnect helper.** Put a small script in the repo (for example `tools/watch-connect.sh`) so nobody has to remember the commands:

```bash
#!/usr/bin/env bash
# Usage: tools/watch-connect.sh <watch-ip> <connection-port>
set -euo pipefail
IP="$1"; PORT="$2"; SERIAL="$IP:$PORT"
adb connect "$SERIAL"
adb -s "$SERIAL" wait-for-device
echo "Wear OS SDK: $(adb -s "$SERIAL" shell getprop ro.build.version.sdk)"
echo "Model:       $(adb -s "$SERIAL" shell getprop ro.product.model)"
echo "export ANDROID_SERIAL=$SERIAL   # paste this to make plain 'adb' target the watch"
```
**[INFERENCE]** (`ANDROID_SERIAL` is the standard adb device-selection variable.)

---

## 3. Installing, launching and activating things

### 3.1 Android Studio flow

1. In a multi-module project (`:wear`, `:mobile`, `:shared`), Studio creates one **Android App** run configuration per application module. Pick **`wear`** in the run-configuration drop-down and the watch (`192.168.1.50:41235`) in the device drop-down, then click **Run**. Studio builds, installs over Wi-Fi and launches the default activity. **[OFFICIAL]** (Create and run your first Wear OS app)
2. For the phone, select **`mobile`** plus the phone (USB or Wi-Fi), then Run. Do both whenever the Data Layer contract changes. **[INFERENCE]**
3. For **performance checks**, switch the build variant to **release**, or to a `benchmark` variant signed with the debug key. Google: *"The default 'debug' build variant is unlikely to provide an accurate representation of your app's true performance, especially if your app uses Compose."* **[OFFICIAL]** (Create and run your first Wear OS app)

**Wear OS run/debug configuration types** **[OFFICIAL]** (Android Studio "Run/debug configurations"):

| Configuration | What it does | Required fields |
|---|---|---|
| **Android App** | Install and launch an activity | Module, launch option |
| **Wear OS Tile** | Install, then add the tile to the carousel and show it | Module, `TileService` class |
| **Wear OS Complication** | Install, then put the complication data source into a slot of a watch face | Data source class, **Slot** (top / right / bottom / left / background), **Type** (limited to types both the source and the slot support) |
| **Wear OS Watch Face** | Install and set the watch face as active | Watch face service / WFF package |

You can also start each surface from the **gutter "▷" icon** next to a `TileService`, `ComplicationDataSourceService` or `WatchFaceService` class. Doing so creates the configuration automatically. *"If you encounter the error 'Error while setting the tile,' check that you've correctly configured the surface, including declaring the surface in your manifest."* **[OFFICIAL]**

### 3.2 Command-line install

```bash
# Build
./gradlew :wear:assembleDebug            # -> wear/build/outputs/apk/debug/wear-debug.apk
./gradlew :wear:bundleRelease            # -> wear/build/outputs/bundle/release/wear-release.aab

# Install a single APK
adb -s $WATCH install -r wear/build/outputs/apk/debug/wear-debug.apk
#   -r reinstall keeping data, -d allow version downgrade, -g grant all manifest permissions,
#   -t allow test-only APKs (needed for APKs Studio built via Run, or built against preview SDKs)

# Install split APKs (e.g. extracted from an AAB) atomically
adb -s $WATCH install-multiple base-master.apk base-xhdpi.apk base-arm64_v8a.apk

# Install from an AAB exactly as Play would split it for THIS device
bundletool build-apks --bundle=wear-release.aab --output=wear.apks \
  --connected-device --device-id=$WATCH  # add --ks=... signing flags for a release-like install
bundletool install-apks --apks=wear.apks --device-id=$WATCH

# Uninstall
adb -s $WATCH uninstall com.example.retrotamagochi
```
**[OFFICIAL]** (adb and bundletool docs. `install` options per the adb reference). The `--device-id` flag selects among several devices. **[INFERENCE]** (bundletool CLI flag)

**New in 2026: Android CLI.** Google's `android` CLI has `android install :wear` (and `:wear@release`; `--device=<serial>` picks the target, `--apks=a.apk,b.apk` installs prebuilt APKs). It builds and installs using *"incremental delta installation to push only the bytes that changed since the previous deployment, making iterative updates faster than adb install"*. Delta install is on by default; pass `--use-delta-install=false` to turn it off. It is the replacement for the deprecated `adb install --fastdeploy`. **[OFFICIAL]** + **[RELEASE-NOTES]** This is useful over slow watch Wi-Fi. **[INFERENCE]**

```bash
android install :wear --device=192.168.1.50:41235          # build + delta-install the debug variant
android install :wear@release --device=192.168.1.50:41235  # release variant
```

### 3.3 Launching, stopping, resetting from the shell

```bash
PKG=com.example.retrotamagochi
adb -s $WATCH shell am start -n $PKG/.presentation.MainActivity          # launch an explicit activity
adb -s $WATCH shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 # launch "whatever is the launcher activity"
adb -s $WATCH shell am force-stop $PKG                                     # kill the process
adb -s $WATCH shell pm clear $PKG                                          # wipe app data (fresh install state)
adb -s $WATCH shell am set-debug-app -w $PKG                               # next start waits for the debugger
adb -s $WATCH shell am clear-debug-app
```
**[OFFICIAL]** (`am`/`pm` reference in adb docs) + **[INFERENCE]** for `monkey` usage

### 3.4 Tiles

Tiles *"are not apps, and so are deployed and launched using different mechanisms."* With Developer options on (emulators have them on by default), you get: **[OFFICIAL]** (Run and debug a tile)

```bash
TILE=com.example.retrotamagochi/com.example.retrotamagochi.tile.PetTileService

# Add (or re-add in place) the tile; returns the carousel index
adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE \
  --es operation add-tile --ecn component $TILE
# Broadcast completed: result=1, data="Index=[0]"

# Show the tile at an index
adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI \
  --es operation show-tile --ei index 0

# Remove all instances of the tile
adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE \
  --es operation remove-tile --ecn component $TILE
```

Return codes: `result=0` means no receiver responded, *"most likely because the Wear OS version is too old, or the debug process is not running"*. `result=1` means success. `>1` means error. **[OFFICIAL]** If the carousel is full, `add-tile` evicts the last tile. **[OFFICIAL]**

> **Galaxy caveat.** The intent actions live in Google's `com.google.android.wearable.app` namespace, and Google's docs only say that `result=0` means no receiver answered. We could not confirm from Samsung docs that One UI Watch's tile carousel registers the same debug receiver. If you get `result=0` on the Galaxy Watch, fall back to the **Wear OS Tile** run configuration (it may use the same mechanism) or add the tile by hand (long-press watch face → tiles → +). **[INFERENCE]**, listed in Open questions.

**Tile previews in Studio** (Koala Feature Drop and later): **[OFFICIAL]**

```kotlin
dependencies {
    implementation("androidx.wear.tiles:tiles-tooling-preview:1.6.2")
    debugImplementation("androidx.wear.tiles:tiles-tooling:1.6.2")
    implementation("androidx.wear:wear-tooling-preview:1.0.0")
}

@Preview(device = WearDevices.SMALL_ROUND)   // androidx.wear.tiles.tooling.preview.Preview — NOT the Compose one
@Preview(device = WearDevices.LARGE_ROUND)
fun petTilePreview(context: Context) = TilePreviewData { request ->
    TilePreviewHelper.singleTimelineEntryTileBuilder(
        buildPetTileLayout(context, request.deviceConfiguration)
    ).build()
}
```
`androidx.wear.tiles:tiles` **1.6.2** is the current stable (29 Jul 2026), with `androidx.wear.protolayout:*` **1.4.2**. **[RELEASE-NOTES]** Known emulator issue: `DashedArcLine` and `circularProgressIndicator()` *"might not render correctly on the API 36 emulator."* **[OFFICIAL]**

### 3.5 Complications

- Use the **Wear OS Complication** run configuration and choose **Slot** and **Type**. **[OFFICIAL]**
- Google documents **no adb command** for complications that matches the tile commands. **[OFFICIAL]** (absence on the pages we read)
- To force a refresh while debugging, call `ComplicationDataSourceUpdateRequester.requestUpdate()`. In production, do not call it more than about **every 5 minutes on average**. **[OFFICIAL]**
- Samsung's own watch faces decide which slots and types exist on the real watch. Test on the emulator with a Google watch face *and* on the Galaxy Watch with a Samsung face. **[INFERENCE]**

### 3.6 Watch faces (only if we ever ship one)

- Watch Face Format (WFF) faces are *"submitted to the Play Store as AABs or APKs just like any other app"*. Android Studio has WFF XML completion, live validation and *"a run configuration that lets you see your watch face on a device."* **[OFFICIAL]**
- Validate the XML: `java -jar wff-validator.jar 2 ~/MyWatchface/res/raw/watchface.xml`. **[OFFICIAL]**
- Runtime errors appear in logcat under process `com.google.wear.watchface.runtime`. Filter on "runtime". **[OFFICIAL]**

### 3.7 Phone + watch together (Data Layer)

Google Play services only lets the two halves talk if: **[OFFICIAL]** (Data Layer overview)

- *"The package name must match across devices."*
- *"The signature of the package must match across devices."*

Practical consequences: **[INFERENCE]**

- Give `:wear` and `:mobile` the **same `applicationId`**. Google's packaging guide also recommends the same package name and the same Play listing. **[OFFICIAL]**
- Debug builds made on the **same computer** share `~/.android/debug.keystore`, so they match. A phone build from a colleague's laptop or CI plus a watch build from yours **will not match**. Commit a **project debug keystore** and point both modules at it:

```kotlin
// build-logic or each app module's build.gradle.kts
android {
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore") // debug-only, safe to commit
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
}
```
- Do not mix a **Play-installed** phone app (signed with the Play app-signing key) with an **adb-installed debug** watch app. The Data Layer will appear to "not work" with no error.
- Inspect Data Layer traffic on either device: `adb shell dumpsys activity service WearableService`. The **RpcService** section shows `MessageClient` paths and frequency. The **DataService** section shows `DataClient` writes. **[OFFICIAL]** (Conserve power)
- Current Data Layer artifact: `com.google.android.gms:play-services-wearable:20.0.1` (released **28 Apr 2026**). It is a vulnerability fix, and Google recommends it as the minimum for apps targeting API 37+. **[RELEASE-NOTES]**

---

## 4. The Wear OS emulator

### 4.1 Creating a virtual watch

1. **SDK Manager → SDK Tools**: install the latest **Android SDK Platform-Tools** and **Android Emulator**. **[OFFICIAL]**
2. **Tools → Device Manager → Create (+)**. Category **Wear OS**, a profile such as **Wear OS Large Round** or **Wear OS Small Round**, then Next. The default is the latest image. **[OFFICIAL]**
3. For Wear OS 7.1: **SDK Platforms → Show Package Details → API 37.2 "CinnamonBun"; Android 17.0 →** "Wear OS 7.1 Intel x86_64 Atom System Image (signed)" or "Wear OS 7.1 ARM 64 v8a System Image (signed)". This needs **Android Studio Quail 4 | 2026.1.4 or higher**. **[OFFICIAL]**
4. For parity with our real watch, **also create a Wear OS 6 (API 36) AVD**. **[INFERENCE]**

Facts and limits: **[OFFICIAL]**

- Images for Wear OS 4 (API 33) and up are **64-bit only** (`x86-64`, `arm64-v8a`).
- *"Starting with Wear OS 6, emulator system images are signed builds. You can't obtain root access (`adb root`) or `userdebug` logging on these images."*
- Wear OS emulator images *"might not be available in all regions, such as in China."*
- *"Emulator performance, especially regarding battery consumption and rendering speed, may differ significantly from physical devices."*
- Harmless log spam: `the host has not provided value yet for sensorHandle=16`.

**Approximating the Galaxy Watch 5 Pro.** No Samsung watch AVD profile or system image exists. Samsung's "Galaxy Emulator Skin" downloads target phones. We found no Watch 5 Pro skin. **[OFFICIAL]** / **[SECONDARY]** Clone "Wear OS Large Round" and set the resolution to what the real watch reports:

```bash
adb -s $WATCH shell wm size      # e.g. "Physical size: 450x450"
adb -s $WATCH shell wm density   # e.g. "Physical density: 320" (verify — value not confirmed)
```
Compose layouts depend on **dp width**. Google uses 225 dp as the "large display" breakpoint, and `LARGE_ROUND` is 227 dp. Our watch's dp width decides which branch it hits, so measure it rather than assume it. **[OFFICIAL]** (breakpoint) + **[INFERENCE]**

### 4.2 Pairing an emulated watch with a phone

- Use the **Wear OS emulator pairing assistant**: Device Manager → overflow (⋮) on a phone or watch → **Pair Wearable**, select the partner, then Next. The phone (virtual or physical) must run **Android 11 (API 30)+** and have the **Play Store**. Install the **Google Pixel Watch** companion app on it. Studio remembers and re-pairs devices. One phone can pair with several watches. **[OFFICIAL]**
- Known issue: the Pixel Watch app can crash on a phone emulator after pairing. Fix: **Settings → Apps → Google Pixel Watch → Permissions → allow Nearby devices**. **[OFFICIAL]**
- The **real Galaxy Watch** pairs only through Samsung's **Galaxy Wearable** app on a **real** phone. You cannot pair the physical watch with an emulated phone. **[INFERENCE]**
- Data Layer test matrix:

| Watch | Phone | Use for |
|---|---|---|
| Emulator (Wear OS 6/7.1) | Emulator (API 30+ with Play) | Fast iteration on the message/data contract, in CI-like conditions |
| Emulator | Real phone | Checking real Play services on the phone |
| **Real Galaxy Watch 5 Pro** | **Real phone with Galaxy Wearable** | Final acceptance. Samsung's Bluetooth/Wi-Fi switching, latency, battery |

### 4.3 Simulating inputs and sensors

**[OFFICIAL]** (Test on the Wear OS emulator)

- **Touch**: mouse. **Hardware buttons**: Button 1 / Button 2 on the emulator panel. Also **palm** (screen off or ambient), **tilt** and **swipe back**.
- **Rotary input**: emulator toolbar overflow (…) → **Rotary input**. This is how we test bezel or crown scrolling. The Watch 5 Pro has a *touch* bezel rather than a rotating one. We expect it to deliver rotary scroll events, but that is unverified **[INFERENCE]**.
- **Sensors**: Extended Controls → Virtual Sensors → Device Pose / Additional Sensors (heart rate, light, pressure…). There is also a **Health Services** panel (heart icon) for exercise data.
- **One-handed gestures (Wear OS 7 / API 37+ only; the emulator gained the gesture framework with the Wear OS 7.1 stable emulator, Dec 2026)**: `adb shell cmd IWearGestureService gesture DoublePinch` or `… gesture WristTurn`. Query the mapping first with `adb shell cmd IWearGestureService get-supported-actions -readable`. On a device that is off-wrist or charging, first run `adb shell cmd IWearGestureService override-constraints offbody-state`, and finish with `… override-constraints reset`. On signed or retail builds, reset gesture hints with `adb shell pm clear <pkg>` instead of `hint clear`. **[OFFICIAL]** This is not available on our Wear OS 6 watch. **[INFERENCE]**

---

## 5. Debugging, profiling and testing

### 5.1 Logcat

- Android Studio's **Logcat** window works the same over Wi-Fi as over USB. Filter with `package:mine level:debug tag:Pet`. **[OFFICIAL]** (general logcat docs) + **[INFERENCE]** (query syntax)
- Command line:

```bash
adb -s $WATCH logcat -v color PetEngine:D DataLayer:D *:S        # allow-list tags, silence the rest
adb -s $WATCH logcat --pid=$(adb -s $WATCH shell pidof -s com.example.retrotamagochi)
adb -s $WATCH logcat -b crash -d                                  # dump recent crashes
adb -s $WATCH logcat -b all -v color -d > watch-log.txt
```
**[OFFICIAL]** (`*:S`, `-b all -v color -d`) + **[INFERENCE]** (`--pid`/`pidof`, `-b crash` are standard logcat/toybox options)

- Wi-Fi logcat streams are slower than USB. Keep log volume low in hot paths, such as a per-second game tick. **[INFERENCE]**

### 5.2 Java/Kotlin debugger

- **Debug** (bug icon) instead of Run, or **Attach Debugger to Android Process** for an app that is already running. This works over wireless ADB like any device. **[OFFICIAL]** (Debug a Wear OS app: "uses the same standard tools") 
- To debug code that runs at startup or in a `TileService`/`WearableListenerService` without an activity, run `adb shell am set-debug-app -w <pkg>`, trigger the component, then attach. **[OFFICIAL]** (`am` reference) + **[INFERENCE]**

### 5.3 Layout Inspector

- **Running Devices** window → **Toggle Layout Inspector**. It shows the Compose tree, attributes and **recomposition/skip counts**. For a physical device, enable **device mirroring**. Use **Deep Inspect** to click-select components. Snapshots can be exported. **[OFFICIAL]**
- The app must be debuggable. Layout Inspector *"might require an activity restart to access the attributes."* **[OFFICIAL]**
- Recomposition counts matter on a 1.18 GHz dual-core watch. An LCD-style pet screen that recomposes every frame wastes battery. **[INFERENCE]**
- Google's Play rejection list names "Not formatted for round displays" and suggests the Layout Inspector to verify layouts. **[OFFICIAL]**

### 5.4 Compose previews for Wear OS

```kotlin
dependencies {
    // @WearPreviewDevices, @WearPreviewFontScales, @WearPreviewSmallRound, @WearPreviewLargeRound
    implementation("androidx.wear.compose:compose-ui-tooling:1.7.2")   // latest stable (18 Nov 2026)
    implementation("androidx.wear:wear-tooling-preview:1.0.0")         // WearDevices.SMALL_ROUND / LARGE_ROUND
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
```
Google's preview page uses `compose-ui-tooling:1.8.0-alpha05` in its example. The release page lists **1.7.2** as the latest stable (18 Nov 2026) and **1.8.0-alpha05** as the latest alpha (2 Dec 2026). **[OFFICIAL]** + **[RELEASE-NOTES]**

| Annotation | Renders | Use |
|---|---|---|
| `@WearPreviewSmallRound` | 1 × `SMALL_ROUND` (192×192 dp) | Tightest layout |
| `@WearPreviewLargeRound` | 1 × `LARGE_ROUND` (227×227 dp) | Big watches |
| `@WearPreviewDevices` | Both of the above | Every screen |
| `@WearPreviewFontScales` | 6 × `SMALL_ROUND` at 0.94, 1.0, 1.06, 1.12, 1.18, 1.24 | Text overflow |

**[OFFICIAL]**

```kotlin
@WearPreviewDevices
@WearPreviewFontScales
@Composable
fun PetScreenPreview() {
    MaterialTheme {
        AppScaffold {                       // so TimeText renders as on-device
            PetScreen(state = PetUiState.preview())   // PetScreen contains its own ScreenScaffold
        }
    }
}

// Custom spec for ~240 dp watches (44–45 mm class)
@Preview(device = "spec:width=240dp,height=240dp,dpi=320,isRound=true",
         showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun PetScreenXlPreview() { /* ... */ }
```
**[OFFICIAL]** Use `rememberTransformingLazyColumnState(initialAnchorItemIndex = n)` to preview scrolled list positions. When you take long screenshots, guard `ScrollIndicator` with `!LocalScrollCaptureInProgress.current`. **[OFFICIAL]**

### 5.5 Screenshots and screen recordings

```bash
adb -s $WATCH exec-out screencap -p > pet.png                   # raw SQUARE framebuffer, no round mask
adb -s $WATCH shell screenrecord --time-limit 30 /sdcard/pet.mp4 && adb -s $WATCH pull /sdcard/pet.mp4
scrcpy --no-audio --no-window --record pet.mp4 --time-limit=30  # streams straight to the PC, no 180 s cap
```
**[OFFICIAL]** (Capture Wear UI screens: `screenrecord` records up to 180 s without audio.) Note a doc conflict: the general adb reference still lists *"Video recording is not available for devices running Wear OS"* under `screenrecord` limitations. The Wear-specific page is newer (Dec 2026) and documents `screenrecord` for watches. If it fails on the Galaxy Watch, use scrcpy. **[OFFICIAL]** + **[INFERENCE]**

Studio's **Running Devices** and **Logcat** windows also have screenshot and record buttons; the Running Devices controls need device mirroring. Circular-mask the square PNG with ImageMagick if you want store-ready art. You need at least one Wear screenshot for the Play listing. **[OFFICIAL]**

### 5.6 App Inspection, files and data

- **App Inspection** (View → Tool Windows → App Inspection): the **Database Inspector** (Room) and the **Background Task Inspector** (WorkManager/JobScheduler). Google's Wear power guide recommends the latter for jobs and wake locks. **[OFFICIAL]**
- **Device Explorer** lets you browse `/data/data/<pkg>` for debuggable apps. On the command line, use `adb shell run-as <pkg> ls files/datastore`. This is the root-free way to inspect DataStore/Room files on signed images and retail watches. **[INFERENCE]**

### 5.7 Performance profiling

| Tool | What to look at on Wear | Evidence |
|---|---|---|
| **Power Profiler** (View → Tool Windows → Profiler) | System trace while the screen goes off / ambient. *"Look for any work that continues"*. **Limitation:** the per-rail power graph (ODPM) *"is only available on Pixel 6 and subsequent Pixel devices running Android 10 (API level 29) and higher"*. Other devices may only offer battery-gauge data, so on the Galaxy Watch expect CPU/trace data rather than power rails | **[OFFICIAL]** + **[INFERENCE]** (Galaxy Watch impact) |
| **CPU profiler / System Trace** | Jank in animations. Validate baseline-profile coverage | **[OFFICIAL]** |
| **Memory profiler** | Heap on a **1.5 GB RAM** device shared with the OS. Watch for bitmap leaks in sprite rendering | **[OFFICIAL]** (tool) + **[INFERENCE]** (relevance) |
| **Perfetto** (ui.perfetto.dev) | Threads still busy after screen-off, ambient or swipe-dismiss. Add **custom trace events** (`trace("PetTick") { … }`) | **[OFFICIAL]** |
| **JankStats** | Field jank | **[OFFICIAL]** |
| **Android CLI `android-profiler` skill** | `android skills add android-profiler` lets scripts or agents record Perfetto traces and analyse power rails, wake locks, suspend | **[OFFICIAL]** (new, 2026) |

Rules: *"Draw final conclusions on performance only from tests performed with apps running with release build options and on real devices."* Macrobenchmark *"returns errors when attempting to measure an emulator or on a low-battery device."* **[OFFICIAL]**

### 5.8 Battery investigation commands

```bash
# Battery stats since last reset (reset, then use the app for a while, then dump)
adb -s $WATCH shell dumpsys batterystats --reset
adb -s $WATCH shell dumpsys batterystats > batterystats.txt
adb -s $WATCH shell dumpsys batterystats com.example.retrotamagochi   # per-package view

# Background work, sensors, Data Layer
adb -s $WATCH shell dumpsys jobscheduler | grep -A20 com.example.retrotamagochi
adb -s $WATCH shell dumpsys sensorservice          # current/previous registrations, batching
adb -s $WATCH shell dumpsys activity service WearableService

# Force Doze / App Standby to test deferred work
adb -s $WATCH shell dumpsys battery unplug
adb -s $WATCH shell dumpsys deviceidle force-idle
adb -s $WATCH shell dumpsys deviceidle unforce
adb -s $WATCH shell dumpsys battery reset
adb -s $WATCH shell am set-inactive com.example.retrotamagochi true
adb -s $WATCH shell am get-inactive com.example.retrotamagochi
```
**[OFFICIAL]** (Conserve power on Wear OS; Doze & App Standby testing). `--reset` and the per-package argument are standard `batterystats` options. **[INFERENCE]**

- **Battery Historian** (google/battery-historian) was **archived on 29 Dec 2022**. Google's Wear power page instead links a small `batterystats` parser gist and points to the Power Profiler and Perfetto. **[OFFICIAL]**
- Wear-specific checks from Google's power guide: **[OFFICIAL]**
  - Swipe-dismiss the app, and palm the screen. `dumpsys sensorservice` should then show your sensors **unregistered**.
  - When a user swipe-dismisses an app, *"the system sometimes waits a few minutes before it kills the app's process."* Don't mistake that for a leak.
  - Tiles and complications: disable automatic refresh or use **≥ 2 hours**. Push updates when data changes. Share one database between app, tile and complication.
  - Data Layer: *"Don't use the Data Layer API to periodically ping the watch."* Use `CapabilityClient` and send only **state changes**.

### 5.9 Other useful `dumpsys` / shell commands

| Command | Use |
|---|---|
| `adb shell dumpsys package dexopt \| grep -A 1 <pkg>` | Is the baseline profile applied? Expect `status=speed-profile` **[OFFICIAL]** |
| `adb shell cmd package bg-dexopt-job` | Force the background dexopt that normally runs while charging and idle **[OFFICIAL]** |
| `adb shell dumpsys activity <pkg>` / `dumpsys meminfo <pkg>` | Activity state / memory breakdown **[INFERENCE]** |
| `adb shell dumpsys alarm \| grep <pkg>` | Pending alarms. Useful if the pet uses exact alarms for "calls" **[INFERENCE]** |
| `adb shell input keyevent KEYCODE_WAKEUP` | Wake the screen from a script **[OFFICIAL]** |
| `adb shell getprop ro.build.version.sdk` | API level of the watch **[OFFICIAL]** |

### 5.10 Automated tests

**Local (JVM) tests: the fast majority.**

- Pure Kotlin **game engine** tests (the pet's minute-tick state machine from `10-implementation-spec.md`) need nothing Wear-specific. This is where most coverage should live. **[INFERENCE]**
- **Compose UI tests under Robolectric** use `androidx.compose.ui:ui-test-junit4` with `createComposeRule()`. Google's ComposeStarter sample uses Robolectric **4.16.1** + `ui-test-junit4`. **[SAMPLE]**

**Screenshot tests with Roborazzi (Google's documented choice for Wear).** **[OFFICIAL]** + **[SAMPLE]**

```kotlin
@RunWith(ParameterizedRobolectricTestRunner::class)
class PetScreenScreenshotTest(
    override val device: WearDevice
) : WearScreenshotTest() {
    override val tolerance = 0.02f

    @Test
    fun petScreen() = runTest {
        AppScaffold { PetScreen(state = PetUiState.preview()) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters
        fun devices() = WearDevice.entries   // "definitions for most popular Wear OS devices"
    }
}
```
```bash
./gradlew recordRoborazziDebug   # write golden images
./gradlew verifyRoborazziDebug   # fail on diffs
```
The ComposeStarter sample pins Roborazzi 1.59.0. The latest Roborazzi release is 1.82.0, published 13 December (the release page omits the year, but it is presumably 2026). `WearScreenshotTest` / `WearDevice` are helper classes defined in the sample (originating in Horologist's screenshot tooling). Copy them, don't expect them on Maven. **[SAMPLE]** + **[SECONDARY]** + **[INFERENCE]**

*Paparazzi* (Cash App) is the other JVM screenshot library. Google's Wear docs and samples use Roborazzi, so we follow that. **[OFFICIAL]** (choice) + **[INFERENCE]**

**Instrumented tests** (`connectedAndroidTest`) run on the watch over Wi-Fi like on any device. They are slower and flakier over Wi-Fi, so keep them few (for example one smoke test per surface). **[INFERENCE]**

**Tiles unit tests**: `testImplementation("androidx.wear.tiles:tiles-testing:1.6.2")` lets tests fetch tiles from your `TileService`. **[RELEASE-NOTES]**

**Macrobenchmark and baseline profiles**

- Create a separate `com.android.test` module from the **Benchmark** module template. The target app must be `<profileable>`, depend on **ProfileInstaller ≥ 1.3**, and use a `benchmark` build type `initWith(release)` signed with the debug key. **[OFFICIAL]**
- Run it with `./gradlew :macrobenchmark:connectedCheck` against the **real watch**. Emulators are refused. Run on **Android 14+ (Wear OS 5+)** so compilation state persists between iterations. **[OFFICIAL]**
- `androidx.benchmark` stable is **1.5.0** (9 Sep 2026). The latest alpha is 1.6.0-alpha03 (2 Dec 2026). **[RELEASE-NOTES]**

```kotlin
@get:Rule val benchmarkRule = MacrobenchmarkRule()

@Test fun coldStartup() = benchmarkRule.measureRepeated(
    packageName = "com.example.retrotamagochi",
    metrics = listOf(StartupTimingMetric()),
    iterations = 10,
    startupMode = StartupMode.COLD,
) { uiAutomator { startApp("com.example.retrotamagochi") } }
```
**[OFFICIAL]**

**Backup and restore testing** (Wear OS 4+): enable Auto Backup, connect over Wi-Fi, and use the `bmgr` local-transport flow (`adb shell bmgr enable true`, `bmgr transport com.android.localtransport/.LocalTransport`, `bmgr backupnow <pkg>`). Automatic backups on watches need **charging + Wi-Fi + Google account + 24 h since the last backup**. The cap is **25 MB, with no partial backups**. **[OFFICIAL]** This matters because users will expect a pet to survive a watch swap. **[INFERENCE]**

---

## 6. Distribution

### 6.1 Signing

- **Packaging note.** Google's packaging guide says *"Wear OS APKs are separate from mobile APKs, and are uploaded and updated independently"*, and their version codes must be unique across form factors. With the dedicated Wear OS track, phone and watch bundles live on separate tracks of the same Play app. **[OFFICIAL]**
- Release builds are signed with your **upload key**. Google Play re-signs them with the **app signing key** (Play App Signing). Phone and watch builds in the **same Play app** get the same app-signing key, which satisfies the Data Layer's signature rule for Play-installed builds. **[OFFICIAL]** (Data Layer signature rule) + **[INFERENCE]** (Play App Signing applies one key per app)
- Keep the upload keystore **out of git**. Pass it through CI secrets or `~/.gradle/gradle.properties`. **[INFERENCE]**

### 6.2 What the watch manifest must say

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <!-- Marks this APK as a watch app. Do NOT set android:required="false". -->
    <uses-feature android:name="android.hardware.type.watch" />

    <application ...>
        <!-- true = fully usable without a phone. Play validates this. -->
        <meta-data
            android:name="com.google.android.wearable.standalone"
            android:value="true" />
    </application>
</manifest>
```
**[OFFICIAL]** Google warns: setting `required="false"` *"results in a single APK across devices that run Android and Wear OS, which isn't a supported configuration."* If `standalone=false`, the app is hidden on watches that are not paired to a phone. *"Apps that developers incorrectly designate as 'standalone'"* are hidden too. **[OFFICIAL]**

**Capability declarations** (`res/values/wear.xml`, `android_wear_capabilities`) must survive resource shrinking. Add `res/raw/keep.xml` with `tools:keep="@array/android_wear_capabilities"`, because *"Resource shrinking ignores the tools:keep attribute in res/values/ files."* **[OFFICIAL]** This is an easy release-only bug that never shows up in debug builds. **[INFERENCE]**

### 6.3 Versioning and target SDK

- A Wear APK's `versionCode` *"must be unique across all form factors"*. Google suggests a scheme that starts with the target SDK, e.g. `361520203` = target 36, product version 1.5.2, release 02, wear build 03. **[OFFICIAL]**
- **Target API rules (Play):** starting **31 Aug 2026**, new apps and updates must target **API 36** in general, **except Wear OS apps, which must target API 35 or higher**. Existing Wear apps targeting **API 33 or lower** are only served to devices on that OS version or lower. An extension to **1 Nov 2026** was available on request. **[OFFICIAL]**
- The Wear OS 7.1 page: *"You don't need to raise minSdk or targetSdk to run on Wear OS 7.1."* Building against API 37.2 needs **AGP 9.4.0+** (9.5.0+ for `<memory-budget>`) and `compileSdk { version = release(37) { minorApiLevel = 2 } }`. **[OFFICIAL]**

### 6.4 Play Console workflow for Wear OS

1. **Test and release → Advanced settings → Form factors → + Add form factor → Wear OS.** Upload Wear screenshots. **[OFFICIAL]**
2. **Manage → "Use a dedicated release track for Wear OS"**. This "Wear OS only" track has existed since **March 2023** and *"is managed separately from the mobile release track"*. **[OFFICIAL]**
3. **Testing:** go to Test and release → Testing → Internal testing and **create a Wear OS-only internal testing track**, then a release. **[OFFICIAL]** (Publish from Watch Face Designer page; the same Console flow applies to apps. **[INFERENCE]**) Closed testing is required before you can opt in. After a test-track release, Play produces a **pre-launch report** (stability, accessibility, security, performance). **[OFFICIAL]**
4. **New personal developer accounts** (created after 13 Nov 2023) must run a closed test with **≥ 12 testers opted in for 14 continuous days** before applying for production. **[OFFICIAL]** (Play Console Help)
5. **Advanced settings → "Opt in to Wear OS and agree to the review policy"**, then **Start rollout**. Review status appears in **Pricing and Distribution** under the Wear OS section: Pending, Approved or Not approved. **[OFFICIAL]**
6. **Common rejection reasons:** listing doesn't mention "Wear OS". Broken basic functionality. No Wear screenshot. Not formatted for round displays. Missing functionality requirements (e.g. notifications). If the app has tiles or complications, mention them in the listing. **[OFFICIAL]**

### 6.5 How users get it onto the watch

- *"Users can download Wear OS apps either directly from their watch, or remotely from the Play Store on their phone or desktop."* Updates auto-install when auto-update is on. **[OFFICIAL]**
- Even a non-standalone watch app *"can be installed before the phone app"*. Detect the missing half with `CapabilityClient`, then open the Play listing on the other device with `RemoteActivityHelper.startRemoteActivity()` and a `market://details?id=…` URI. Check `PhoneTypeHelper.getPhoneDeviceType()` first, because iPhones have no Play Store. **[OFFICIAL]** Samsung's US support page says Wear OS Galaxy watches (Watch4 and later) are not compatible with iOS because they rely on Google Play services, so on our target the phone is always Android. **[OFFICIAL]** (Samsung support; one regional Samsung table appears to contradict this, probably a layout error)
- Over Bluetooth LE the watch may get only about **4 KB/s**, so keep the APK and any downloads lean. **[OFFICIAL]**

### 6.6 Galaxy Store?

- Samsung's watch developer FAQ carries the banner **"DISTRIBUTION OF TIZEN-BASED WATCH APPS HAS BEEN DISCONTINUED."** **[OFFICIAL]**
- Samsung's consumer support page for Wear OS Galaxy watches says: *"The Galaxy Store cannot be accessed on Wear OS models"* and *"All sorts of apps can be downloaded to your watch using the Play Store."* **[OFFICIAL]** (samsung.com/us support ANS10003456)
- The specific date (new Tizen watch-app registration in Seller Portal ended **8 Feb 2023**, existing Tizen apps still updatable) comes from a search summary of Samsung pages and was not re-verified. **[SECONDARY]**
- **Conclusion:** plan on **Google Play only** for the watch app. The phone app *could* additionally go to Galaxy Store, but that does nothing for the watch. **[INFERENCE]**

### 6.7 Sharing with friends without Play

- `adb install` over Wi-Fi works on any watch with Developer options enabled. This is fine for a handful of testers, but every tester must enable developer mode. **[INFERENCE]**
- For more than a few people, use the **internal testing track**: *"up to 100 testers per app"*, builds normally available *"within seconds"*. **[OFFICIAL]** (Play Console Help) Because it goes through Play, Play App Signing keeps the phone and watch signatures matched. **[INFERENCE]**
- **Internal app sharing** is a different feature. Uploads *"can be signed with any key"* and are *"automatically re-signed with an Internal App Sharing key"*. A maximum of 100 users can download through each link. **[OFFICIAL]** Mixing an internal-app-sharing install on one device with a track-installed or debug build on the other would break the Data Layer signature match. Whether internal app sharing works for watch apps at all is not documented. **[INFERENCE]**

---

## 7. Practical gotchas on the Galaxy Watch

| # | Gotcha | What to do | Evidence |
|---|---|---|---|
| 1 | **Wi-Fi turns itself off** while the phone is reachable over Bluetooth, so ADB drops | Developer options → **Turn off automatic Wi-Fi** | **[OFFICIAL]** (Samsung lists the switch) + **[SECONDARY]** (forum reports) |
| 2 | Samsung's Watch Face Studio guide says **turn Bluetooth off** before connecting | Works for UI-only work, because Wi-Fi then has no reason to switch off. **Breaks Data Layer testing** (the phone link is Bluetooth). Prefer gotcha 1 | **[OFFICIAL]** + **[INFERENCE]** |
| 3 | **Ports change** on reboot or after toggling Wireless debugging | Re-read the port on the watch. Keep the helper script (§2.9) | **[OFFICIAL]** |
| 4 | Watch screen-off or sleep slows or drops the link; the watch is hard to use while charging | Raise the screen timeout during sessions. Keep long sessions on the charger. One developer reports Wi-Fi can be kept "maintained while on charge" | **[SECONDARY]** + **[INFERENCE]** |
| 5 | Enterprise or guest Wi-Fi blocks peer traffic | Use a phone hotspot or home router | **[OFFICIAL]** |
| 6 | **Water lock, Power saving, Bedtime/Sleep modes** change touch, Wi-Fi and background behaviour | Turn them off while debugging. Also test the app *with* Power saving on | **[INFERENCE]** |
| 7 | `adb` sees phone and watch, so plain `adb` commands fail with "more than one device" | Always `adb -s <serial>` or `export ANDROID_SERIAL=<watch>` | **[OFFICIAL]** |
| 8 | Debug-signed watch + Play-signed phone: Data Layer messages vanish | Same keystore for both sides (§3.7) | **[OFFICIAL]** + **[INFERENCE]** |
| 9 | Tile `DEBUG_SURFACE` broadcast returns `result=0` | Samsung's carousel may not run Google's debug receiver. Use the Studio run configuration or add the tile by hand | **[INFERENCE]** |
| 10 | Debug build feels janky | Measure with a **release/benchmark** build | **[OFFICIAL]** |
| 11 | No root on the watch or on Wear OS 6+ emulators | Use `run-as`, App Inspection, `dumpsys` | **[OFFICIAL]** |
| 12 | Samsung firmware updates change behaviour (forum thread "Why must Samsung break things via updates") | After each watch OTA, re-run the smoke test and the battery checklist | **[SECONDARY]** + **[INFERENCE]** |
| 13 | Don't own other Galaxy watches? | Samsung **Remote Test Lab** offers browser-based real devices with a "Remote Debug Bridge" for Android Studio. Samsung's July 2026 developer newsletter says RTL covers phones, tablets, **watches** and TVs. The exact watch models are visible only after sign-in | **[OFFICIAL]** |
| 14 | Wireless debugging needs Wear OS 4 (API 33)+ | Our watch (Wear OS 6) is fine | **[OFFICIAL]** |

---

## Recommendations for this project

1. **Toolchain.** Use **Android Studio Rabbit 3 (2026.2.3)** stable, or at least Quail 4 (2026.1.4) for the Wear OS 7.1 emulator. Keep **Platform-Tools ≥ 37.0.3** (latest non-Canary, Nov 2026) for the newer mDNS and wireless fixes. Consider 37.0.4 Canary only if you hit the auto-reconnect or macOS mDNS bugs it fixes. **[OFFICIAL]** / **[RELEASE-NOTES]**
2. **Two AVDs plus the real watch.**
   - Wear OS 6 / API 36 "Large Round" AVD with resolution and density copied from `adb shell wm size/density` on our Watch 5 Pro. This is the parity device.
   - Wear OS 7.1 / API 37.2 AVD for forward compatibility.
   - The real **Galaxy Watch 5 Pro** for anything about battery, Samsung UI, tiles or the Data Layer. **[INFERENCE]**
3. **Watch setup once.** Developer options (tap **Software version ×5**), then **ADB debugging**, **Wireless debugging**, and **Turn off automatic Wi-Fi**. Pair once with `adb pair`. Commit `tools/watch-connect.sh`. Document the home-network or hotspot requirement in the repo README. **[OFFICIAL]** + **[INFERENCE]**
4. **Module and signing layout.**
   - `:wear` (watch app, standalone = `true`: a virtual pet must live on the wrist without the phone), `:mobile` (companion: stats history, settings, backup UI), `:shared` (pure-Kotlin game engine + Data Layer DTOs).
   - The **same `applicationId`** in `:wear` and `:mobile`, and a **committed project debug keystore** used by both.
   **[OFFICIAL]** (standalone semantics, package/signature rule) + **[INFERENCE]**
5. **Inner loop.** Compose previews (`@WearPreviewDevices` + `@WearPreviewFontScales`) and JVM tests for the engine first. Then the emulator. Then the watch over Wi-Fi with `android install :wear` or Studio Run. **[INFERENCE]**
6. **Surfaces.** Develop the pet **tile** and **complication** with the Studio **Wear OS Tile / Complication run configurations**. Try the `DEBUG_SURFACE` adb commands on the Galaxy Watch early, and record whether they work in our README. **[OFFICIAL]** + **[INFERENCE]**
7. **Tests in CI (no device needed).** Engine unit tests, Robolectric Compose tests, and **Roborazzi** screenshot tests over `WearDevice.entries` plus a custom 450×450 Galaxy-like spec. `verifyRoborazziDebug` gates PRs. **[OFFICIAL]** + **[SAMPLE]**
8. **Performance and battery gates before each release, on the real watch, with the benchmark variant:**
   - A Macrobenchmark cold-start test.
   - `dumpsys package dexopt` shows `speed-profile`.
   - A 1-hour `batterystats` run with the pet ticking in the background.
   - `dumpsys sensorservice` clean after swipe-dismiss.
   - `dumpsys activity service WearableService` shows no chatty Data Layer paths.
   - A Perfetto trace of screen-off/ambient shows no stray work.
   **[OFFICIAL]** + **[INFERENCE]**
9. **Pet persistence across watch swaps.** Keep state in DataStore/Room under 25 MB, enable Auto Backup, and test with `bmgr`. **[OFFICIAL]**
10. **Distribution.**
    - One Play app with a phone AAB and a watch AAB.
    - Watch `targetSdk ≥ 35` (36 recommended to match the device). Phone `targetSdk ≥ 36`.
    - `uses-feature android.hardware.type.watch`. `standalone=true`. `res/raw/keep.xml` for capabilities.
    - Dedicated **Wear OS only** track: internal test, then closed test (12 testers × 14 days if we use a personal account), then opt-in to Wear OS review.
    - The listing must say "Wear OS" and mention the tile and complication.
    - **Do not plan on Galaxy Store** for the watch.
    **[OFFICIAL]**
11. **Never ask users to flash anything.** Firmware stays Samsung's business. **[INFERENCE]**

---

## Open questions / uncertainties

1. **`DEBUG_SURFACE` / `DEBUG_SYSUI` broadcasts on One UI Watch.** We do not know whether Samsung's tile carousel answers them, and we do not know which mechanism Studio's "Wear OS Tile" run configuration uses on Galaxy watches. *Test on the device.*
2. **Complication run configuration on Galaxy Watch.** It needs a watch face with a compatible slot. We have not verified whether it works with Samsung's stock faces or needs a Google/WFF face installed.
3. **Exact reason Wi-Fi drops.** The link between Samsung's "automatic Wi-Fi" behaviour and the Bluetooth connection is inferred from Google's networking doc and Samsung's dev-option name. Samsung does not explain the switch.
4. **Wear OS 7 / One UI 9 Watch for the Galaxy Watch 5 Pro.** Eligibility and timing are unconfirmed (press reports conflict: "soon" vs 2027). ADB Wi-Fi 2.0 auto-reconnect on Samsung's Android 17 build is also unverified.
5. **Display density of the Watch 5 Pro.** 450 × 450 px is from secondary spec sheets. The `wm density` value, and hence the dp width relative to the 225 dp breakpoint, must be measured.
6. **Galaxy Store and Wear OS apps.** The "discontinued" banner and Samsung support's "The Galaxy Store cannot be accessed on Wear OS models" are official. The 8 Feb 2023 Tizen registration cutoff comes only from a search summary of Samsung pages. China-market rules may differ.
7. **Internal app sharing for Wear OS.** Play Console Help confirms that internal app sharing re-signs uploads with a separate "Internal App Sharing key". We found no official statement on whether those links work for watch apps. Use the internal testing track instead.
8. **Galaxy Watch cradle with USB data.** Samsung's Health Sensor page mentions one. Whether it exists for the Watch 5 Pro, and whether developers can obtain it, is unknown.
9. **Samsung forum threads** on wireless-debugging drops could not be fetched; the site requires JavaScript. Their content is known only from search snippets.
10. **Version facts with missing years.** The Roborazzi 1.82.0 date (13 December) and the Horologist 0.8.4-alpha date (10 Aug) appear on GitHub without a year. We assume 2026 from release order. Neither is critical here.
11. **Docs vs samples drift.** Google's preview page uses `compose-ui-tooling:1.8.0-alpha05`, the ComposeStarter sample uses Wear Compose **1.6.0**, and the release page says stable is **1.7.2**. We recommend the stable release. Recheck at implementation time.

---

## Sources

**Google: Wear OS developer docs**

- [official] Debug a Wear OS app — https://developer.android.com/training/wearables/get-started/debugging
- [official] Debug Wear OS over Wi-Fi — https://developer.android.com/training/wearables/get-started/debug-wifi
- [official] Create and run your first Wear OS app — https://developer.android.com/training/wearables/get-started/creating
- [official] Connect a watch to a phone (pairing assistant) — https://developer.android.com/training/wearables/get-started/connect-phone
- [official] Test on the Wear OS emulator — https://developer.android.com/training/wearables/get-started/emulator
- [official] Capture Wear UI screens — https://developer.android.com/training/wearables/get-started/screenshots
- [official] Run and debug a tile — https://developer.android.com/training/wearables/tiles/debug
- [official] Expose data to complications — https://developer.android.com/training/wearables/complications/exposing-data
- [official] Build and deploy a WFF watch face — https://developer.android.com/training/wearables/wff/build
- [official] Debug a watch face — https://developer.android.com/training/wearables/wff/debug
- [official] Package and distribute Wear OS apps — https://developer.android.com/training/wearables/packaging
- [official] Standalone versus non-standalone Wear OS apps — https://developer.android.com/training/wearables/apps/standalone-apps
- [official] Network access and sync on Wear OS — https://developer.android.com/training/wearables/data/network-communication
- [official] Data Layer API overview — https://developer.android.com/training/wearables/data/overview
- [official] Conserve power and battery — https://developer.android.com/training/wearables/apps/power
- [official] Compose for Wear OS previews — https://developer.android.com/training/wearables/compose/previews
- [official] Develop for different screen sizes (Roborazzi screenshot testing) — https://developer.android.com/training/wearables/compose/screen-size
- [official] Jetpack Compose performance on Wear OS — https://developer.android.com/training/wearables/compose/performance
- [official] One-handed gestures (ADB testing) — https://developer.android.com/training/wearables/compose/one-handed-gestures
- [official] Cloud backup and restore on Wear OS — https://developer.android.com/training/wearables/data/cloud-backup-restore
- [official] Wear OS 7.1 — https://developer.android.com/training/wearables/versions/7-1
- [official] Wear OS 7.1 stable emulator (Dec 2026) — https://developer.android.com/training/wearables/versions/emulator/2026/12
- [official] Wear OS 7 behavior changes — https://developer.android.com/training/wearables/versions/7/changes
- [official] Wear OS 7 setup — https://developer.android.com/training/wearables/versions/7/setup
- [official] Prepare for Wear OS 6 — https://developer.android.com/training/wearables/versions/6/setup
- [official] Wear OS 6.1 — https://developer.android.com/training/wearables/versions/6-1
- [official] Wear OS 5.1 — https://developer.android.com/training/wearables/versions/5-1
- [official] Publish from Watch Face Designer to Google Play (internal testing track steps) — https://developer.android.com/training/wearables/watch-face-designer/publish
- [official] Wear docs index — https://developer.android.com/training/wearables/llms.txt

**Google: general Android tooling**

- [official] Android Debug Bridge (adb), incl. wireless debugging and ADB Wi-Fi 2.0 — https://developer.android.com/tools/adb
- [official] Run apps on a hardware device (Pair Devices Using Wi-Fi) — https://developer.android.com/studio/run/device
- [official] Run/debug configurations (Wear OS Tile/Complication/Watch Face) — https://developer.android.com/studio/run/rundebugconfig
- [official] Layout Inspector — https://developer.android.com/studio/debug/layout-inspector
- [official] Logcat command-line tool — https://developer.android.com/tools/logcat
- [official] bundletool — https://developer.android.com/tools/bundletool
- [official] Android CLI — https://developer.android.com/tools/agents/android-cli
- [official] Android CLI `install` command — https://developer.android.com/tools/agents/android-cli/commands/install
- [official] Macrobenchmark overview — https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview
- [official] Optimize for Doze and App Standby (adb test commands) — https://developer.android.com/training/monitoring-device-state/doze-standby
- [official] Test backup and restore (bmgr) — https://developer.android.com/identity/data/testingbackup
- [official] Target API level requirements — https://developer.android.com/google/play/requirements/target-sdk
- [official] Android Studio download / current release — https://developer.android.com/studio/releases
- [official] Power Profiler (ODPM limited to Pixel 6+; the old Energy Profiler URL redirects here) — https://developer.android.com/studio/profile/power-profiler
- [official] Jetpack Compose performance on Wear OS (dexopt / bg-dexopt-job) — https://developer.android.com/training/wearables/compose/performance

**Release notes**

- [official] SDK Platform-Tools release notes — https://developer.android.com/tools/releases/platform-tools
- [official] Wear Compose releases — https://developer.android.com/jetpack/androidx/releases/wear-compose
- [official] Wear Tiles releases — https://developer.android.com/jetpack/androidx/releases/wear-tiles
- [official] Benchmark releases — https://developer.android.com/jetpack/androidx/releases/benchmark
- [official] Google Play services release notes (play-services-wearable 20.0.1) — https://developers.google.com/android/guides/releases

**Google Play Console help**

- [official] Manage different form factor releases on dedicated tracks — https://support.google.com/googleplay/android-developer/answer/13295490
- [official] App testing requirements for new personal developer accounts — https://support.google.com/googleplay/android-developer/answer/14151465
- [official] Set up an open, closed, or internal test (internal test: up to 100 testers) — https://support.google.com/googleplay/android-developer/answer/9845334
- [official] Internal app sharing (re-signing with an Internal App Sharing key; 100 users per link) — https://support.google.com/googleplay/android-developer/answer/9844679

**Samples**

- [official] Wear OS samples (ComposeStarter, DataLayer, WearTilesKotlin, Complications, WatchFaceFormat…) — https://github.com/android/wear-os-samples
- [official] ComposeStarter app Gradle config — https://github.com/android/wear-os-samples/blob/main/ComposeStarter/app/build.gradle.kts
- [official] Horologist releases — https://github.com/google/horologist/releases
- [official] Battery Historian (archived) — https://github.com/google/battery-historian

**Samsung**

- [official] Connect Galaxy Watch to Android Studio over Wi-Fi (2024-04-30) — https://developer.samsung.com/sdp/blog/en/2024/04/30/connect-galaxy-watch-to-android-studio-over-wi-fi
- [official] Samsung Health Sensor SDK: Connect Galaxy Watch with Android Studio — https://developer.samsung.com/health/sensor/guide/connect-watch.html
- [official] Samsung Health Sensor SDK: Device Setting (legacy Debug over Wi-Fi, port 5555) — https://developer.samsung.com/health/sensor/guide/device-settings.html
- [official] Connecting Galaxy Watch to Watch Face Studio over Wi-Fi (2023-11-14) — https://developer.samsung.com/sdp/blog/en/2023/11/14/connecting-galaxy-watch-to-watch-face-studio-over-wi-fi
- [official] Galaxy Watch developer FAQ ("Distribution of Tizen-based watch apps has been discontinued") — https://developer.samsung.com/galaxy-watch/develop/faq
- [official] Galaxy Watch distribute page — https://developer.samsung.com/galaxy-watch/distribute
- [official] SM-R920 software update notes (R920XXS2DZG3, 2026-08-24) — https://doc.samsungmobile.com/SM-R920/024774220907/eng.html
- [official] Using Remote Test Lab with Android Studio — https://developer.samsung.com/sdp/blog/en/2021/06/04/using-remote-test-lab-with-android-studio
- [official] Using a Galaxy Emulator Skin — https://developer.samsung.com/galaxy-emulator-skin/guide.html
- [official] Samsung support: Google services on Wear OS Galaxy watches ("The Galaxy Store cannot be accessed on Wear OS models") — https://www.samsung.com/us/support/answer/ANS10003456/
- [official] Samsung support: Galaxy smart watch and phone compatibility (Wear OS watches not iOS-compatible) — https://www.samsung.com/us/support/answer/ANS00082502/
- [official] Samsung Dev Insight, July 2026 (Remote Test Lab devices incl. watches) — https://developer.samsung.com/sdp/news/en/2026/07/29/july-2026-samsung-dev-insight
- [official] Samsung Newsroom: Galaxy Watch5 / Watch5 Pro launch (specs) — https://news.samsung.com/global/samsung-leads-holistic-health-innovation-with-galaxy-watch5-and-galaxy-watch5-pro

**Secondary**

- [secondary] Samsung Developer Forums, wireless-debugging threads (seen via search snippets only) — https://forum.developer.samsung.com/t/wireless-debugging-or-why-must-samsung-break-things-via-updates/28200 , https://forum.developer.samsung.com/t/trying-to-connect-watch-via-wireless-debugging/34076
- [secondary] SamMobile, One UI 9 Watch (Wear OS 7) eligibility — https://www.sammobile.com/news/samsung-galaxy-watch-one-ui-9-watch-wear-os-7-eligibility/
- [secondary] 9to5Google, Samsung Galaxy Watch Wear OS 7 rollout (24 Nov 2026) — https://9to5google.com/2026/11/24/samsung-galaxy-watch-wear-os-7-rollout
- [secondary] Netzwelt, One UI 9 Watch timeline — https://www.netzwelt.de/news/260086-one-ui-9-watch-samsung-enthuellt-wear-os-7-fahrplan-galaxy-watches-bekommen-update-noch-2026.html
- [secondary] Droid Life, Galaxy Watch 5 Pro gets One UI 8 (Dec 2025) — https://www.droid-life.com/2025/12/09/galaxy-watch-5-pro-gets-one-ui-8-update-in-us/
- [secondary] GSMArena, Galaxy Watch5 Pro specifications — https://m.gsmarena.com/samsung_galaxy_watch5_pro-11749.php
- [secondary] Roborazzi releases — https://github.com/takahirom/roborazzi/releases
- [secondary] scrcpy — https://github.com/Genymobile/scrcpy

---

## Verification log

An adversarial check on 2026-12-15. Each official page was re-fetched and compared with the claims above.

### Corrections made

| # | What was wrong | What is right | Source |
|---|---|---|---|
| 1 | `play-services-wearable:20.0.1` dated 22 Apr 2026 | Released **28 Apr 2026**. It is a vulnerability fix, recommended as the minimum for apps targeting API 37+ | https://developers.google.com/android/guides/releases |
| 2 | Samsung quote given as *"menu items can differ depending on your One UI version"* | The actual wording is *"There may be differences in the settings depending on your One UI version."* | https://developer.samsung.com/health/sensor/guide/connect-watch.html |
| 3 | "Developer options appears right below About watch" | Samsung only says it becomes visible in Settings. The position claim was removed | same |
| 4 | Wi-Fi and display specs tagged [SECONDARY] | They are in Samsung's own launch spec table: Wi-Fi 802.11 a/b/g/n 2.4+5 GHz, BT 5.2, 1.4" 450×450, 590 mAh, WPC wireless charging. Retagged [OFFICIAL] and the missing specs added | https://news.samsung.com/global/samsung-leads-holistic-health-innovation-with-galaxy-watch5-and-galaxy-watch5-pro |
| 5 | Galaxy Store claim relied on a search summary | Samsung support states *"The Galaxy Store cannot be accessed on Wear OS models."* Added as [OFFICIAL]. The 8 Feb 2023 date stays [SECONDARY] | https://www.samsung.com/us/support/answer/ANS10003456/ |
| 6 | iPhone incompatibility tagged [SECONDARY], "not re-verified" | Samsung support says Wear OS Galaxy watches are not iOS-compatible because they rely on Google Play services | https://www.samsung.com/us/support/answer/ANS00082502/ |
| 7 | Internal testing "up to 100 testers" tagged [INFERENCE] | Official: "An internal test can have up to 100 testers per app." | https://support.google.com/googleplay/android-developer/answer/9845334 |
| 8 | Internal app sharing re-signing called "unknown" | Official: uploads are re-signed with an "Internal App Sharing key"; 100 users per link. Watch support is still undocumented | https://support.google.com/googleplay/android-developer/answer/9844679 |
| 9 | Power Profiler presented as a general battery tool with no limits | ODPM power rails are available only on Pixel 6 and later Pixel devices, so expect no power-rail data on the Galaxy Watch. The Energy Profiler docs URL now redirects to the Power Profiler (superseded) | https://developer.android.com/studio/profile/power-profiler |
| 10 | `adb shell screenrecord` presented as unconditionally working on Wear | The Wear page documents it (180 s cap), but the general adb reference still says "Video recording is not available for devices running Wear OS". The conflict is now noted, with scrcpy as the fallback | https://developer.android.com/training/wearables/get-started/screenshots , https://developer.android.com/tools/adb |
| 11 | macOS `EHOSTUNREACH` described as "fixed in 37.0.4" with no qualifier | 37.0.4 is **Canary only** (Dec 2026); 37.0.3 (Nov 2026) is the latest non-Canary release | https://developer.android.com/tools/releases/platform-tools |
| 12 | `--fastdeploy` described only as deprecated | Still usable for now as `--deprecated-fastdeploy`, with removal planned | same |
| 13 | `ADB_MDNS_OPENSCREEN` row did not mention stale docs | Since 37.0.1 the variable has no effect, but the adb docs troubleshooting section still tells you to set it to 0 | same + https://developer.android.com/tools/adb |
| 14 | Reconnect after "every reboot" tagged [OFFICIAL] | Google says "each time you restart wireless debugging or change Wi-Fi networks". The reboot case is now tagged [INFERENCE] | https://developer.android.com/training/wearables/get-started/debug-wifi |
| 15 | One-handed gesture ADB testing listed for Wear OS 7 with no emulator caveat | It requires API 37+, and the official emulator gained the gesture framework with the Wear OS 7.1 stable emulator (2 Dec 2026) | https://developer.android.com/training/wearables/versions/7-1 , https://developer.android.com/training/wearables/compose/one-handed-gestures |
| 16 | Remote Test Lab watch coverage tagged [SECONDARY] | Samsung's July 2026 Dev Insight says RTL covers watches | https://developer.samsung.com/sdp/news/en/2026/07/29/july-2026-samsung-dev-insight |
| 17 | Wear OS 7 timeline for the Watch 5 Pro | Added: 9to5Google (24 Nov 2026) says the Watch 5 series should follow, with no beta. The Watch 4 is excluded. Samsung's SM-R920 notes still list only Wear OS 6 builds | https://9to5google.com/2026/11/24/samsung-galaxy-watch-wear-os-7-rollout , https://doc.samsungmobile.com/SM-R920/024774220907/eng.html |
| 18 | Missing points from the brief | Added: Google's USB-cradle wording, the "Bluetooth-only mode" explanation (§2.3), `android install` usage with `--device`, the systrace and Energy Profiler supersession rows, and the packaging note that Wear APKs are uploaded separately with unique version codes | https://developer.android.com/training/wearables/get-started/debugging , https://developer.android.com/training/wearables/packaging , https://developer.android.com/tools/agents/android-cli/commands/install |
| 19 | Preview snippet comment implied that `AppScaffold` renders the ScrollIndicator | Google's preview guide wraps screens in `AppScaffold` (TimeText) **and** `ScreenScaffold` (ScrollIndicator). The comment now says PetScreen holds its own ScreenScaffold | https://developer.android.com/training/wearables/compose/previews |

### Claims re-checked and confirmed (no change needed)

- **Wireless debugging**
  - "Debugging over Bluetooth is no longer supported as of Wear OS 3".
  - Flashing images applies only to watches with USB data (Pixel Watch example).
  - adb must be ≥ 30.0.0.
  - The watch and computer must be on the same Wi-Fi, and AP isolation blocks it.
  - Pairing and connection ports differ; you pair once.
  - Troubleshooting: `kill-server`/`start-server`, toggle Wireless debugging. (debugging, debug-wifi pages)
- **Wireless debugging needs Android 13 / API 33+ on Wear OS.** ADB Wi-Fi 2.0 needs Android 17 + adb 37.0.0, and is detected via `mdns_service_version: "2.0"`; `adb server-status` shows `mdns_enabled`. (adb page)
- **Samsung steps** (Wi-Fi blog 2024-04-30, Health Sensor guide):
  - About watch > Software information > tap Software version 5×.
  - Turn on ADB debugging, Turn off automatic Wi-Fi, and Wireless debugging; "two ports".
  - `adb pair <ip>:<port> <code>`.
  - The legacy Device Setting page uses Debug over Wi-Fi on port 5555 and mentions a cradle with a 5-pin USB cable.
  - The Watch Face Studio blog says "Disable Bluetooth on the watch", and that the pairing code and port can change.
- **SM-R920 latest build** is R920XXS2DZG3, "B(AndroidWear 6.0)", released 2026-08-24, security patch 2026-08-05.
- **Wear OS 7.1**
  - Android 17 QPR2, API 37.2, `Build.VERSION_CODES_FULL.CINNAMON_BUN_2`, released 2 Dec 2026, emulator build CP4A.261205.006.E1.
  - Needs Quail 4 | 2026.1.4+ and AGP 9.4.0+ (9.5.0+ for `<memory-budget>`); the `compileSdk { version = release(37) { minorApiLevel = 2 } }` snippet is correct.
  - Emulator images are signed (no `adb root`) since Wear OS 6, and may be unavailable in China.
- **Other platform versions.** Wear OS 6.1 = Android 16 QPR (API 36.1). Wear OS 7 changes include background audio hardening and `ACCESS_LOCAL_NETWORK` for apps targeting 37.
- **Android Studio** current stable is Rabbit 3 | 2026.2.3 (Quail 4 = 2026.1.4).
- **Platform-Tools** 37.0.3 (Nov 2026) deprecates `--fastdeploy` and adds `adb pair --qr`. 37.0.1 (Jul 2026) removed the openscreen backend.
- **Library versions:**
  - Wear Compose stable 1.7.2 (18 Nov 2026); latest alpha 1.8.0-alpha05 (2 Dec 2026).
  - Wear Tiles 1.6.2 (29 Jul 2026), protolayout 1.4.2.
  - Benchmark stable 1.5.0 (9 Sep 2026), 1.6.0-alpha03 (2 Dec 2026).
  - `initialAnchorItemIndex` exists since wear compose 1.5.0-alpha10, so it is usable on 1.7.2.
- **Tile debugging**
  - `DEBUG_SURFACE` add-tile/remove-tile and `DEBUG_SYSUI` show-tile commands, with return codes as documented.
  - Gutter ▷ run configuration and the Koala Feature Drop tile previews (`tiles-tooling-preview` / `tiles-tooling` 1.6.2, `wear-tooling-preview` 1.0.0).
  - The emulator issue with DashedArcLine / `circularProgressIndicator()` on API 36.
- **Run configurations.** Wear OS Complication / Tile / Watch Face configurations exist. The Complication configuration takes a Slot (top/right/bottom/left/background) and a Type, and the docs quote "Error while setting the tile".
- **Pairing assistant.** Device Manager > Pair Wearable. The phone needs API 30+ with the Play Store. There is a Nearby-devices crash workaround.
- **Emulator facts.** Images are 64-bit only from Wear OS 4. Rotary input is under the toolbar overflow. Sensor panels and the sensorHandle=16 log spam are as described.
- **Compose previews.**
  - `@WearPreviewDevices` = SMALL_ROUND (192 dp) + LARGE_ROUND (227 dp).
  - `@WearPreviewFontScales` = 6 scales from 0.94 to 1.24.
  - Custom `spec:width=240dp,…` previews and the 225 dp breakpoint.
- **Testing.**
  - Roborazzi `recordRoborazziDebug`/`verifyRoborazziDebug` and the `WearScreenshotTest`/`WearDevice.entries` example; the helper classes live in the ComposeStarter test sources.
  - ComposeStarter pins wear compose 1.6.0, Robolectric 4.16.1, Roborazzi 1.59.0.
- **Macrobenchmark.**
  - Errors on emulators and on low-battery devices; requires ProfileInstaller ≥ 1.3.
  - Android 14+ persists state; run with `:macrobenchmark:connectedCheck`; the `uiAutomator { startApp() }` snippet matches the docs.
  - `dumpsys package dexopt` → `speed-profile`; `cmd package bg-dexopt-job`.
- **Power guide (Wear).**
  - `dumpsys batterystats`, `jobscheduler`, `sensorservice`, and `activity service WearableService` (RpcService/DataService).
  - "Waits a few minutes before it kills" a swipe-dismissed app; tile refresh ≥ 2 h; "don't … periodically ping".
  - The `android skills add android-profiler` skill.
- **Battery Historian** "archived by the owner on Dec 29, 2022" (GitHub banner).
- **Data Layer.** The package name and signature must match across devices. `requestUpdate()` should not be called more than about every 5 minutes.
- **Packaging.**
  - `uses-feature android.hardware.type.watch`, never `required="false"`.
  - The standalone meta-data flag; untethered devices hide non-standalone or incorrectly "standalone" apps.
  - Version-code scheme 361520203.
  - Console steps: Form factors, closed test, opt in, Pricing and Distribution status.
  - The list of rejection reasons.
  - `res/raw/keep.xml` for `android_wear_capabilities`, because shrinking ignores `tools:keep` in `res/values`.
  - The 4 KB/s BLE note.
- **Play target-API rule.** From 31 Aug 2026, apps must target API 36, except Wear OS apps (API 35). Wear apps targeting ≤ 33 are restricted. An extension to 1 Nov 2026 was available.
- **Play Console tracks.**
  - The "Wear OS only" track was enabled in March 2023.
  - Since September 2023, un-migrated Wear releases on mobile tracks cannot be updated.
  - Personal accounts created after 13 Nov 2023 need a closed test with 12 testers for 14 continuous days.
- **Cloud backup.** Requires charging, Wi-Fi, a Google Account and 24 h since the last backup. The limit is 25 MB, with no partial backups.

### Not independently verifiable in this pass (left as written, tagged accordingly)

- Whether One UI Watch answers the `DEBUG_SURFACE`/`DEBUG_SYSUI` broadcasts.
- What Samsung forum threads say (the site needs JavaScript).
- The Watch 5 Pro's `wm density`.
- The 8 Feb 2023 Tizen cutoff date.
- Roborazzi 1.82.0 and Horologist release years.
- Whether the WFF "run configuration … on a device" wording comes from the WFF build page (that page was not re-fetched).
