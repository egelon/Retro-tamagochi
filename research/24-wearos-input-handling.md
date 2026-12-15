# 24 — Input handling on Wear OS

> **Scope.** How a Wear OS app receives and should react to user input: touch on a small round screen, rotary input (crown / bezel / touch bezel), hardware buttons, voice and text, wrist and hand gestures, sensors, haptics, ambient-mode behaviour, water/touch lock and accessibility. The target device is the **Samsung Galaxy Watch5 Pro** (SM-R920/R925). The last section maps the original toy's **A / B / C** buttons (see `04-ui-buttons-menus-and-minigames.md` §4) onto the watch.
>
> **Snapshot date:** 2026-12-15. Library versions are the ones published on that date. See `21-wearos-languages-tooling-and-architecture.md` §0 for the full toolchain snapshot.
>
> **Evidence tags**
>
> | Tag | Meaning |
> |---|---|
> | **[OFFICIAL]** | Google (developer.android.com, design/ui/wear, source.android.com) or Samsung (developer.samsung.com, samsung.com support) documentation, read for this report |
> | **[RELEASE-NOTES]** | AndroidX / Jetpack release notes (developer.android.com/jetpack/androidx/releases/...) |
> | **[SAMPLE]** | Official sample or library source code (android/wear-os-samples, google/horologist) |
> | **[SECONDARY]** | Reviews, tutorials, blogs, forums, press. Useful, but not authoritative |
> | **[INFERENCE]** | Our own conclusion from the sources above. Verify on the device before relying on it |

---

## TL;DR

1. **The Galaxy Watch5 Pro has two physical buttons (Home on top, Back below), a touchscreen and a "touch bezel". It has no rotating bezel and no rotating crown.** The touch bezel is a capacitive ring zone you swipe around. It may be **off by default** (Settings > General > Touch bezel). [OFFICIAL — Samsung support][SECONDARY — reviews]
2. **Treat rotary input as a bonus, never as the only path.** Google says to "support rotary input for all essential interactions", but on the Watch5 Pro rotary exists only if the user turned the touch bezel on. Everything must also work by touch. [OFFICIAL][INFERENCE]
3. **Rotary events reach the focused composable or view only. They do not bubble up.** Most "rotary does nothing" bugs are focus bugs. In Compose use `Modifier.rotaryScrollable(...)` with `requestFocusOnHierarchyActive()`, or the built-in rotary support of `ScalingLazyColumn` / `TransformingLazyColumn` / `Picker` / `VerticalPager`. [OFFICIAL][RELEASE-NOTES]
4. **Bezels are "low-resolution" rotary devices** (big jumps per detent). Crowns are "high-resolution". The Wear Compose rotary APIs adapt to both. Hand-written rotary code must not assume a fixed pixel size per event. [OFFICIAL — `rotaryScrollable` reference]
5. **Horologist's rotary modifiers and rotary haptics were moved into AndroidX Wear Compose (1.4.0, 2024-09-04).** Horologist's haptics classes are now `@Deprecated("Replaced by wear compose")`. Use `androidx.wear.compose.foundation.rotary.*`. [RELEASE-NOTES][SAMPLE]
6. **"Back" on Wear = swipe from left to right**, plus a hardware Back key on Samsung watches. `SwipeDismissableNavHost` (Navigation 2) and `SwipeDismissableSceneStrategy` (Navigation 3) handle both. On API 36+ (Wear OS 6, which the Watch5 Pro now runs) the swipe is the system **predictive back** gesture, so `BackHandler` sees it. On API ≤ 35 the swipe is drawn by `BasicSwipeToDismissBox` in the app. [RELEASE-NOTES][INFERENCE] For apps that **target API 36** and run on Android 16 / Wear OS 6, "`onBackPressed` is not called and `KeyEvent.KEYCODE_BACK` is not dispatched anymore". Only the AndroidX/platform back-callback APIs see back. [OFFICIAL — Android 16 behaviour changes] Samsung also lets the user set the Back key's short press to "Show recent apps" instead of "Go to previous screen", so the swipe is the only back input you can count on. [OFFICIAL — Samsung support]
7. **Apps cannot intercept the power/home button.** `KEYCODE_HOME` "is never delivered to applications". Only **multifunction buttons** (`KEYCODE_STEM_1..3`) are app-assignable, and the Watch5 Pro has none to spare: its two buttons are Home and Back. [OFFICIAL][SECONDARY]
8. **Tap targets: 48 × 48 dp minimum, 40 × 40 dp allowed in tight cases.** Wear Material 3 helps with `Modifier.touchTargetAwareSize(...)`. TalkBack on Wear skips list items under 32 dp tall and items at the very top or bottom edge. [OFFICIAL]
9. **New in Wear OS 7 (API 37): one-handed gestures** (`Modifier.oneHandedGesture`, Wear Compose 1.7.0, 2026-09-23). They map to *Primary* (double pinch) and *Dismiss* (wrist turn). Today only Pixel Watch 3+ hardware supports them, and the API is a no-op elsewhere. The Watch5 Pro is on Wear OS 6, so it is not a target. [OFFICIAL][RELEASE-NOTES]
10. **Voice:** `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` and `RemoteInput` (with `androidx.wear:wear-input:1.2.0` `RemoteInputIntentHelper`) work. **Voice Actions / App Actions are not supported** except for apps in China. Gemini replaced Google Assistant on Wear OS from July 2025; on Galaxy watches Bixby is the default. [OFFICIAL][SECONDARY]
11. **Haptics:** prefer `View.performHapticFeedback(HapticFeedbackConstants.*)` or Compose `LocalHapticFeedback` with `HapticFeedbackType.SegmentTick / Confirm / Reject` (Compose UI 1.8+). These need no `VIBRATE` permission and honour the user's setting. `Vibrator.createOneShot/createWaveform` are "strongly discouraged". [OFFICIAL]
12. **For the pet:** A = rotary step or tap on an icon, B = tap (execute), C = system back (swipe or Back key), handled with `BackHandler` that clears the selection first. The A+C chords become explicit menu items. Hardware stem buttons are optional extras only. See "Recommendations".

---

## 0. Version snapshot relevant to input (2026-12-15)

| Item | Version / state | Notes |
|---|---|---|
| Latest Wear OS | **Wear OS 7.1** (Android 17 QPR2, API 37.2), released **2026-12-02** | No target-SDK breaking changes. It brings one-handed gestures to the emulator, a "Clear all" gesture in the notification tray, and new haptics APIs (`VibrationEffect.Builder`, `Envelope`, `Event`, `Preset`, `MultisensoryManager`) [OFFICIAL] |
| Wear OS on the Galaxy Watch5 Pro | **Wear OS 6 (API 36) / One UI 8 Watch**, stable rollout in the US from about **2025-12-09** | Launched in 2022 with Wear OS 3.5 (One UI Watch 4.5). Whether it gets Wear OS 7 is unknown [SECONDARY] |
| `androidx.wear.compose:*` (foundation, material3, navigation, navigation3) | **1.7.2** stable (2026-11-18); **1.8.0-alpha05** (2026-12-02) | From 1.8.0-alpha04 (2026-11-18), Compose UI and Wear Compose need compileSdk 37.2 [RELEASE-NOTES] |
| `androidx.wear:wear-input` | **1.2.0** (2025-09-10) | `WearableButtons`, `RemoteInputIntentHelper`, `WearableRemoteInputExtender` [RELEASE-NOTES] |
| Compose UI (`RotaryScrollEvent`, `HapticFeedbackType`) | `RotaryScrollEvent.inputDeviceId` since Compose UI 1.6.0; extended `HapticFeedbackType` values since 1.8.0 (`KeyboardTap` 1.9.0) | [OFFICIAL] |
| Horologist | 0.8.4-alpha (published 2026-08-10) / 0.7.15 (last stable, 2025-07-31), per Maven Central `horologist-compose-layout` metadata | Rotary input and haptics migrated to AndroidX. See §3.8 [SAMPLE][RELEASE-NOTES] |
| Play target-SDK floor for Wear OS | Since **2026-08-31**, new Wear OS apps and updates must target **API 35+** (phones: API 36+) | Targeting 36 is allowed, and it changes back handling (§4.5) [OFFICIAL — Play target API page] |

---

## 1. Input hardware on the target device

| Input | Galaxy Watch5 Pro | Generic Wear OS | Evidence |
|---|---|---|---|
| Touchscreen | 1.4" (some reviews say 1.36") round AMOLED, 450 × 450 px, capacitive | Always present | [SECONDARY — Notebookcheck review, Samsung spec pages] |
| Rotating bezel (physical) | **No.** The raised titanium bezel ring does not rotate | Present on "Classic" models (e.g. Galaxy Watch4/6 Classic) | [SECONDARY — Notebookcheck: "The bezel is not rotatable, but sensors on the inside detect movements"] |
| Touch bezel | **Yes.** Swipe a fingertip around the edge. Samsung: "Dragging right swipes right or scrolls down. Dragging left swipes left or scrolls up." "Depending on the watch's software version, the Touch bezel may be turned off by default." Enable it in Settings > General > Touch bezel, or in the Galaxy Wearable app > Watch settings > General. (The Samsung troubleshooting page does not name the Watch5 Pro. It says the touch bezel is available "on Wear OS models without physical bezels", which covers the Watch5 Pro.) | Samsung-specific | [OFFICIAL — Samsung support TSG10007253, ANS10006865] |
| Rotating side button / crown | **No** | Pixel Watch and others | [OFFICIAL — Google lists "rotating side button (RSB), and either a physical bezel or a touch bezel" as the three rotary sources] |
| Buttons | **2: Home (top, also power) and Back (bottom).** Home: press = home; press and hold = Bixby or the power-off menu (Assistant if installed); double press = last app by default (configurable). Back: short press can be set to **"Go to previous screen" or "Show recent apps"** (Galaxy Wearable > Watch settings > Buttons and gestures). Home + Back together = screenshot | Power button always; 0–3 multifunction stems | [OFFICIAL — Samsung support ANS10006865][SECONDARY — Notebookcheck; XDA; Watch5 Pro user manual copy] |
| Microphone / speaker | Yes / yes | Microphone on "every Wear OS device" | [OFFICIAL — voice page] |
| Vibration motor | Yes | Yes | [INFERENCE] |
| Motion sensors | Accelerometer, gyroscope (and more) | Varies | [INFERENCE — query at runtime] |
| Hand gestures | Samsung has its own system gestures (for example "double pinch" in One UI 8 Watch, configurable for alarms, music, watch face). **No third-party API for them was found.** Which models support double pinch is unclear | Wear OS 7 framework: Pixel Watch 3+ | [SECONDARY][OFFICIAL] |

Practical consequences [INFERENCE]:

- **Main input is touch.** The touch bezel is optional and user-controlled. The Back key is a system key, and the user can even turn it into "recent apps". Nothing is free for "A/B/C" except the screen.
- **Do not put important tap targets right at the outer rim.** A touch-bezel swipe happens there, and a review notes you "inevitably touch the display itself as well" when using it. Keep critical buttons a little way inside the edge.

---

## 2. Touch on small round screens

### 2.1 Tap target sizes

- "The recommended touch target size for interactive elements on Android devices is **48dp x 48dp**. Due to the small screen size on Wear OS, there are some situations where **40dp x 40dp** is allowed." [OFFICIAL — Accessibility on Wear OS]
- Touch targets "can extend beyond the visual bounds of an element". A 24 × 24 dp icon can have a 48 × 48 dp target thanks to padding. [OFFICIAL]
- Wear Material 3 bakes this in. `CompactButton` has "a visible button height of 32.dp and 8.dp of padding above and below the button in order to meet accessibility guidelines that request a minimum of 48.dp height and width of tappable area". `IconButtonDefaults.*ButtonSize` values "should be applied using `Modifier.touchTargetAwareSize`" so the minimum target is kept even when the visual is smaller. [OFFICIAL — Wear Compose M3 reference]
- Older (M2.5) design guidance: extra-small 32 dp buttons need padding "to create a tap target of at least 48 dp. This is our minimum tap target size for accessibility." [OFFICIAL — design/ui/wear m2-5 Buttons]
- **Why:** a fingertip covers roughly 7–10 mm. On a ~35 mm round screen, a few large targets beat many small ones, and users interact for "only a few seconds". [OFFICIAL — rotary page wording; INFERENCE for finger size]

```kotlin
// Wear Compose Material 3: a 32 dp visual icon button (ExtraSmallButtonSize).
// touchTargetAwareSize pads it so the touch target stays >= 48 dp.
// (SmallButtonSize is already 48 dp; DefaultButtonSize 52 dp; LargeButtonSize 60 dp.)
IconButton(
    onClick = onFeed,
    modifier = Modifier.touchTargetAwareSize(IconButtonDefaults.ExtraSmallButtonSize),
) {
    Icon(painterResource(R.drawable.ic_feed), contentDescription = "Feed")
}
```

### 2.2 Round-screen geometry and curved layouts

- Content near the corners of the bounding square is clipped. Always pass the `contentPadding` that `ScreenScaffold` provides into your list or pager. "Always pass the `contentPadding` provided by `ScreenScaffold` to your page's content container ... to prevent content from clipping on circular displays." [OFFICIAL — Paging guide]
- `AppScaffold` (one per app) owns `TimeText` and the system chrome. `ScreenScaffold` (one per screen) owns scroll indicators, `EdgeButton` and padding. [OFFICIAL — Navigation and Paging guides]
- Curved content: `CurvedLayout { basicCurvedText(...) }` (foundation) or Material 3 `curvedText`. Use it to put labels along the rim instead of squeezing rectangles into corners. 1.6.0 added `warpOffset` text warping, on by default from API 34. [OFFICIAL][RELEASE-NOTES]
- 1.8.0-alpha04 renamed `Modifier.curveToEdge` to `Modifier.drawCurvedToEdge` (alpha API, still moving). [RELEASE-NOTES]
- **Screen size bug fix to know about:** 1.8.0-alpha04 changed M3 to use `screenWidthDp` rather than `screenHeightDp` for its responsive padding, because the new Wear OS Global Status Bar shrinks `screenHeightDp`. If you size things yourself, do the same. [RELEASE-NOTES]

### 2.3 Swipe-to-dismiss: the system "back" gesture

**The rule.** "Instead of back buttons, Wear OS devices use left-to-right swipe gestures to close the current view and go back to the previous view. The left-to-right swipe is the primary way to close an app. Keep all navigation not intended to close the app to a vertical axis and avoid horizontal carousels." [OFFICIAL — design m2-5 Navigation]

**Why.** There is no room for an on-screen back button, and a whole-screen gesture is faster to hit than a 48 dp target. A consistent gesture also means users never get stuck. [INFERENCE from the official rationale]

**Thresholds (design).** "If the user has dragged their finger across over 50% of the screen width, the app should trigger the rest of the swipe back animation... If the gesture is quick, ignore the 50% threshold rule and swipe back." When other horizontal swipes exist, "reserve 20% of the edge of the screen to trigger that motion." [OFFICIAL — design m2-5 Swipe to dismiss]

**Implementation options (Compose):**

| API | Artifact | Use when | Status |
|---|---|---|---|
| `SwipeDismissableNavHost` + `rememberSwipeDismissableNavController()` | `androidx.wear.compose:compose-navigation:1.7.2` | Navigation 2 apps | Stable. Use "**instead** of the `androidx.navigation:navigation-compose` artifact" [OFFICIAL] |
| `NavDisplay` + `rememberSwipeDismissableSceneStrategy()` | `androidx.wear.compose:compose-navigation3:1.7.2` + `androidx.navigation3:*` | Navigation 3 apps (recommended for new apps; see doc 21 §4.3) | Wear Nav3 integration introduced in 1.6.0 (2026-03-25) [RELEASE-NOTES] |
| `BasicSwipeToDismissBox(onDismissed = …)` | `compose-foundation` | Hand-rolled two-level UIs without a nav library | This `onDismissed` overload is "Added in 1.4.0" (reference). The swipe-to-dismiss implementation moved from `compose-material` to `compose-foundation` in 1.3.0 (2024-01-24) [OFFICIAL][RELEASE-NOTES] |
| `SwipeDismissFrameLayout` | `androidx.wear:wear` (Views) | View-based fragments. Activities get swipe-to-dismiss automatically | [OFFICIAL — "Exit full-screen activities on Wear"] |

**What changed across API levels** [RELEASE-NOTES; INFERENCE for the consequences]:

- On **API 35+** `SwipeDismissableNavHost` uses `PredictiveBackHandler` (1.5.0-alpha07, 2024-12-11). On **API 36+** it uses the system predictive-back gesture. The release notes for 1.5.0-alpha14 describe "API 36+, which uses predictive back".
- So on the Watch5 Pro (Wear OS 6 = API 36), the left-to-right swipe arrives through the **OnBackPressedDispatcher / back-event system**, like the hardware Back key. On older watches (API ≤ 35) the swipe is detected by `BasicSwipeToDismissBox` inside the app. The practical difference: on API 36+ a `BackHandler` inside a screen also intercepts the swipe. On API ≤ 35 it intercepts only the Back key. A community report ("BackHandler does not catch backs via swiping in swipedismiss") matches the API ≤ 35 behaviour. [SECONDARY — Kotlin Slack]
- Material 3 `Dialog`s support predictive back from API 36, "providing haptic feedback at the dismiss threshold" (1.8.0-alpha04). Declare dialogs inside the screen, not as separate nav destinations. [RELEASE-NOTES][OFFICIAL]
- Exiting the root: since Wear OS 4 (Android 12 behaviour), backing out of the root launcher activity **does not finish it**; the system "places the launcher activity in the background". [OFFICIAL — Wear OS 4 behaviour changes]

```kotlin
// Navigation 3 on Wear (versions from the official Wear Nav3 guide)
dependencies {
    implementation("androidx.navigation3:navigation3-runtime:1.3.0-alpha06") // doc 21 lists 1.2.2 as latest stable
    implementation("androidx.navigation3:navigation3-ui:1.3.0-alpha06")
    implementation("androidx.wear.compose:compose-navigation3:1.7.2")
}

val backStack = rememberNavBackStack(Screen.Home)
val strategy = rememberSwipeDismissableSceneStrategy<NavKey>()
NavDisplay(
    backStack = backStack,
    sceneStrategies = listOf(strategy),
    entryProvider = entryProvider {
        entry<Screen.Home> { HomeScreen(onOpen = { backStack.add(Screen.Details(it)) }) }
        entry<Screen.Details> { key -> DetailsScreen(key.itemId) }
    },
)
```

### 2.4 Edge-swipe conflicts (horizontal content)

Horizontal gestures inside a screen fight with swipe-to-dismiss. The tools are:

- **Avoid horizontal swiping** if you can. Official View guidance: "We also recommend that your app not contain horizontal swiping gestures." [OFFICIAL — Exit full-screen activities on Wear]
- **`Modifier.edgeSwipeToDismiss(state)`** on the horizontally scrollable element, inside a `BasicSwipeToDismissBox` with the same state. A swipe that starts in the edge zone (`SwipeToDismissBoxDefaults.EdgeWidth`) dismisses; anywhere else it scrolls the content. [OFFICIAL — reference sample]. A crash when combining it with `SwipeDismissableNavHost` on API 36+ was fixed in 1.5.2 (2025-09-24) and 1.6.0-alpha02. [RELEASE-NOTES]
- **`HorizontalPager(gestureInclusion = …)`** replaced `swipeToDismissEdgeZoneFraction` in 1.5.0-alpha10 (2025-02-26). The default (`PagerDefaults.gestureInclusion`) is to "only ignore swipe gestures that start on the left edge of the first page, and only then when Talkback is turned off", so a swipe there dismisses. With TalkBack on, the pager keeps the gesture. `HorizontalPager` also disables rotary by default (`rotaryScrollableBehavior = null`) so the crown/bezel scrolls the list inside the page. [RELEASE-NOTES][OFFICIAL]
- **Wear OS 5+ views:** "If your app's UI includes large draggable spaces that overlap system gesture areas ... call `setSystemGestureExclusionRects()`". [OFFICIAL — Wear OS 5 behaviour changes]
- **Samsung system swipes** on the watch face: "Swipe left for tiles, right for notifications, down for Quick settings, and up for apps." [OFFICIAL — Samsung support ANS10006865; SECONDARY — Notebookcheck]. Inside a full-screen app only the left-to-right "back" swipe is guaranteed to be taken by the system. Top-down may open the quick panel on some Galaxy builds. Avoid relying on swipes that start at the very top edge. [INFERENCE — test on device]

### 2.5 Long-press and double-tap

- Long-press is a normal Compose gesture (`Modifier.combinedClickable(onLongClick = …)`, or the `onLongClick` parameter on Wear M3 buttons). [INFERENCE — standard Compose]
- It is **invisible**. The one-handed-gestures design guide states the general principle: "Never hide a gesture-only action ... a visible, tappable button that performs the same task must be present." Apply the same rule to long-press: it is a shortcut, never the only way. [OFFICIAL — principle; INFERENCE — applied to long-press]
- Give long-press a TalkBack label (`onLongClickLabel`) so screen-reader users can find it. [INFERENCE]
- Physical-button "press and hold" is defined as **≥ 500 ms**. [OFFICIAL — design m2-5 Physical buttons]

### 2.6 Scrolling behaviour

- Vertical scrolling is the main navigation axis. Use `TransformingLazyColumn` (M3, recommended) or `ScalingLazyColumn` inside `ScreenScaffold(scrollState = listState)`. Then the **scroll indicator, rotary input and edge button "just work"**: "`ScalingLazyColumn`, `TransformingLazyColumn` and `Picker` support the scroll gesture by default, if you place these components inside `AppScaffold` and `ScreenScaffold` and pass the list state". [OFFICIAL]
- Snapping: `TransformingLazyColumnDefaults.snapFlingBehavior` (touch) plus `RotaryScrollableDefaults.snapBehavior` (rotary), since 1.6.0-alpha08 (2026-01-14). Since 1.8.0-alpha04, tall items are stepped through in several snaps (`Modifier.snapSegmentThreshold`). [RELEASE-NOTES]
- Vertical paging: `VerticalPager` has rotary page snapping on by default. For workout-like or "clumsy" contexts use `maxFlingPages = 0`, `PagerScaffoldDefaults.LowSnapPositionalThreshold` and `RotaryScrollableDefaults.LowSnapSensitivity`. [OFFICIAL — Paging guide]
- `SwipeToReveal` (M3) is the list-item "swipe left for actions" pattern. It got a second haptic at the partial-reveal state in 1.7.0. Reset revealed items when the list scrolls. [RELEASE-NOTES][OFFICIAL — Lists guide]

### 2.7 System touch gestures you cannot override

- **Palm cover:** "Tap the screen with your palm. This either turns the screen off or places the screen in ambient mode." Google uses it as a test step for sensor unregistration. [OFFICIAL — power guide]
- **Power/Home press**: "the power button returns the user to the watch face home screen", the activity's `isFinishing()` does not return true, "and you can't intercept the key event". Exceptions: inside an IME the press closes the IME, and on the watch face it opens the launcher. [OFFICIAL — Exit full-screen activities]

---

## 3. Rotary input

### 3.1 Kinds of rotary hardware

- Google: "The three main sources of rotary input on most watches include the rotating side button (RSB), and either a physical bezel or a touch bezel, which is a circular touch zone around the screen." [OFFICIAL — Rotary input with Compose]
- The `rotaryScrollable` reference splits them into two classes. **High-res** devices (the crown) "can detect smaller rotations". **Low-res** devices "register larger rotations at a time ... Examples include physical or virtual bezels". "Scrolling behavior is adapted to compensate for these larger jumps." [OFFICIAL]
- Samsung convention from the Tizen era (still a sensible default): "Turning the bezel clockwise increases values, and turning it counterclockwise decreases values." That page is Tizen-only and the Tizen store is closed, so treat it as historical design guidance. [OFFICIAL — Samsung, historical]

### 3.2 The Watch5 Pro touch bezel: how its events reach your app

What is established:

- Google's docs name the touch bezel as one of the three rotary sources and treat all of them through the same APIs (`onRotaryScrollEvent`, `rotaryScrollable`). [OFFICIAL]
- The `rotaryScrollable` docs call "virtual bezels" low-res rotary devices. [OFFICIAL]
- At the View level, rotary input arrives as a `MotionEvent` with `ACTION_SCROLL` from source `InputDeviceCompat.SOURCE_ROTARY_ENCODER`, with the amount in `AXIS_SCROLL`. [OFFICIAL — former View rotary guide; see the note in §3.3] `ViewConfigurationCompat`'s reference also describes "`AXIS_SCROLL` vertical velocities generated from a `SOURCE_ROTARY_ENCODER`". [OFFICIAL — reference]
- Samsung describes the touch bezel's direction: dragging clockwise ("right") "scrolls down", and counter-clockwise ("left") "scrolls up". So clockwise = next item is the platform convention. [OFFICIAL — Samsung ANS10006865]
- Horologist's (now deprecated) rotary haptics shipped a private `GalaxyWatchHapticFeedback` implementation. That suggests Galaxy watches' bezels went through the same rotary path and needed device-specific haptics. [SAMPLE — Horologist `Haptics.kt`]
- A community tutorial says apps "don't need to distinguish crown, physical bezel, or touch bezel input, since all three arrive the same way". [SECONDARY — dev.to]

**Conclusion [INFERENCE, high confidence, not verified on a Watch5 Pro]:** a touch-bezel swipe arrives exactly like a physical bezel detent: a `MotionEvent(ACTION_SCROLL)` from a `SOURCE_ROTARY_ENCODER` input device, delivered to the focused view, and in Compose as a low-res `RotaryScrollEvent`. Nothing Samsung-specific is needed. **Verify on the device** with:

```bash
# 1) List input devices and look for a rotary-encoder source on the bezel device
adb shell dumpsys input | grep -iE -A3 "rotary|bezel"
# 2) Watch raw events while swiping the touch bezel (Ctrl+C to stop)
adb shell getevent -lt
```

```kotlin
// 3) In-app probe: log the source and resolution of each rotary event
window.decorView.setOnGenericMotionListener { _, ev ->
    if (ev.action == MotionEvent.ACTION_SCROLL &&
        ev.isFromSource(InputDeviceCompat.SOURCE_ROTARY_ENCODER)) {
        val range = ev.device?.getMotionRange(MotionEvent.AXIS_SCROLL)
        Log.d("Rotary", "dev=${ev.device?.name} v=${ev.getAxisValue(MotionEvent.AXIS_SCROLL)} res=${range?.resolution}")
    }
    false
}
```

Remember the touch bezel can be **off**. The app must not show a "use the bezel" hint as the only instruction.

### 3.3 Delivery rules: focus is everything

> **Source status (checked 2026-12-15):** the View-based guide "Rotary input" (`/training/wearables/user-input/rotary-input`, also `/training/wearables/ui/rotary-input`) is **no longer published**. Every URL and every localized copy now returns HTTP 301 to the Compose page "Rotary input with Compose" (last updated 2026-12-09). The three quotes below and the code in §3.6 come from that withdrawn page (still shown in search-engine snippets). The platform behaviour they describe has not changed, but treat them as **[OFFICIAL — archived]**, not as current guidance. Google now documents rotary input for Compose only.

- "To respond to rotary input events, a scrollable container must have focus. Rotary input events don't bubble up the view hierarchy. If there is no focused view, or if the focused view returns `false` from `View.onGenericMotionEvent()`, then the event is sent to `Activity.onGenericMotionEvent()`." [OFFICIAL — archived View rotary guide]
- "On Android 9 (API level 28) and higher, views don't implicitly receive focus." Launching an activity or tapping a view "does not give it focus". [OFFICIAL — archived]
- "Nested scrolling is not supported with the rotating side button." [OFFICIAL — archived]
- Compose follows the same model: rotary events go to the focused node and then to its parents (`onPreRotaryScrollEvent` / `onRotaryScrollEvent`). So something on screen must hold focus. [OFFICIAL — Compose volume sample uses `.focusRequester(...).focusable()`]

### 3.4 Compose APIs

**Built-in support (do nothing extra).** Since 1.4.0 (2024-09-04): "`ScalingLazyColumn` and `Picker` now support rotary input by default — it is recommended to remove explicit rotary handling". `TransformingLazyColumn` (1.5.0-alpha04), `HorizontalPager`/`VerticalPager` (1.5.0-alpha04) followed. `VerticalPager` snaps by default. `HorizontalPager` defaults to `rotaryScrollableBehavior = null`. [RELEASE-NOTES][OFFICIAL]

**`Modifier.rotaryScrollable`** (in `compose-foundation`), for custom scrollables [OFFICIAL — reference]:

```kotlin
fun Modifier.rotaryScrollable(
    behavior: RotaryScrollableBehavior,
    focusRequester: FocusRequester,
    reverseDirection: Boolean = false,
    overscrollEffect: OverscrollEffect? = null,
): Modifier
```

- `behavior`: `RotaryScrollableDefaults.behavior(scrollableState, flingBehavior = ScrollableDefaults.flingBehavior(), hapticFeedbackEnabled = true)` for free scrolling (pass `flingBehavior = null` for no fling). Or `RotaryScrollableDefaults.snapBehavior(...)` with overloads for `PagerState`, `ScalingLazyListState`, `TransformingLazyColumnState` and a generic `(ScrollableState, RotarySnapLayoutInfoProvider)`.
- `snapSensitivity`: `RotaryScrollableDefaults.LowSnapSensitivity = 0.4f` ("the standard setting") or `HighSnapSensitivity = 0.8f` (long lists, ≥ 10 items; the pager default). Constants added in 1.6.0 (they were briefly called `SnapSensitivity` in alphas).
- "Each composable with this modifier should have a separate focusRequester, and only one of them at a time can be active. We recommend using `requestFocusOnHierarchyActive`." Official sample:

```kotlin
val scrollableState = rememberLazyListState()
val focusRequester = remember { FocusRequester() }
LazyColumn(
    modifier = Modifier
        .fillMaxSize()
        .requestFocusOnHierarchyActive()
        .rotaryScrollable(
            behavior = RotaryScrollableDefaults.behavior(scrollableState),
            focusRequester = focusRequester,
        ),
    state = scrollableState,
) { items(300) { BasicText("item $it") } }
```

- Direction: aligned with `Modifier.verticalScroll`. Note that "`Modifier.scrollable` has the opposite direction by default".

**Custom (non-scrolling) rotary actions**, such as volume, zoom or a selection cursor: `Modifier.onRotaryScrollEvent { event -> ...; true }` (Compose UI). `RotaryScrollEvent` gives `verticalScrollPixels`, `horizontalScrollPixels`, `uptimeMillis` and, since Compose UI 1.6.0, `inputDeviceId`. Google's own sample notes that raw pixel values "are likely to be overly sensitive". [OFFICIAL]

Discrete-step pattern that copes with both low-res bezels and high-res crowns [INFERENCE — our code, built from the official APIs]:

```kotlin
/** Turns rotary motion into discrete +1 / -1 steps (for example "move the icon cursor"). */
@Composable
fun Modifier.rotarySteps(
    onStep: (Int) -> Unit,
    stepPx: Float = 48f, // tune on device: one bezel detent is usually >= one step
): Modifier {
    var acc by remember { mutableFloatStateOf(0f) }
    var lastDevice by remember { mutableIntStateOf(-1) }
    return this
        .onRotaryScrollEvent { e ->
            if (e.inputDeviceId != lastDevice) { acc = 0f; lastDevice = e.inputDeviceId }
            acc += e.verticalScrollPixels
            while (acc >= stepPx) { onStep(+1); acc -= stepPx }
            while (acc <= -stepPx) { onStep(-1); acc += stepPx }
            true // consumed
        }
        .requestFocusOnHierarchyActive() // must come before the focusable element
        .focusable()
}
```

If one bezel detent produces a jump smaller than `stepPx`, the user must swipe further than one "click". Measure the per-detent value on the Watch5 Pro with the probe in §3.2 and set `stepPx` at or below it. [INFERENCE]

### 3.5 Focus management in Compose

- **Current API (Wear Compose 1.5.0+, 2025-08-27):** `Modifier.hierarchicalFocusGroup(active: Boolean)` marks the active part of the UI. `Modifier.requestFocusOnHierarchyActive()` "will request focus on the following focusable element when needed (i.e. this needs to be before that element in the Modifier chain)". Wear's scaffolds and navigation hosts mark the current screen. Note: it "shouldn't be used together with `FocusRequester.requestFocus` calls in `LaunchedEffect`". [OFFICIAL]
- **Superseded:** `HierarchicalFocusCoordinator`, `ActiveFocusListener` and `rememberActiveFocusRequester()` were replaced in 1.5.0-alpha14 / beta01 (April–May 2025). The release notes give a migration table, for example "`focusRequester(rememberActiveFocusRequester())` can be replaced by `hierarchicalFocusRequester()`", and then renamed again to `hierarchicalFocusGroup` / `requestFocusOnHierarchyActive`. Tutorials from 2022–2024 that call `LaunchedEffect(Unit) { focusRequester.requestFocus() }` still compile, but they break when screens stack up in a nav host. [RELEASE-NOTES]
- Known bug class: "the focus was not switching correctly after swiping back, causing rotary input to fail (this was for API 36+, which uses predictive back)". Fixed in 1.5.0-alpha14. **Stay on current Wear Compose.** [RELEASE-NOTES]
- **Text fields steal focus.** After the keyboard or an input field takes focus, give the user a way back. The (now withdrawn) View guide suggested "listening for taps on the scrollable view and calling `requestFocus()`". [OFFICIAL — archived]

### 3.6 View-based rotary (for reference)

```kotlin
myView.setOnGenericMotionListener { v, ev ->
    if (ev.action == MotionEvent.ACTION_SCROLL &&
        ev.isFromSource(InputDeviceCompat.SOURCE_ROTARY_ENCODER)
    ) {
        // Don't forget the negation here
        val delta = -ev.getAxisValue(MotionEventCompat.AXIS_SCROLL) *
            ViewConfigurationCompat.getScaledVerticalScrollFactor(
                ViewConfiguration.get(context), context
            )
        v.scrollBy(0, delta.roundToInt())
        true
    } else false
}
```

[OFFICIAL — archived: verbatim from the withdrawn View rotary guide (see §3.3). The APIs it uses, `ViewConfigurationCompat.getScaledVerticalScrollFactor` and `MotionEventCompat.AXIS_SCROLL`, are still current and not deprecated in androidx.core.] `ScrollView`, `ListView`, `HorizontalScrollView` and `WearableRecyclerView` handle rotary "if they have focus". Mark custom views `android:focusable="true"` and `android:focusableInTouchMode="true"`, and call `requestFocus()` after they become visible.

### 3.7 Rotary haptics

- All `RotaryScrollableDefaults` behaviours take `hapticFeedbackEnabled: Boolean = true`. "It's recommended to keep the default value of true for premium scrolling experience." [OFFICIAL]
- Under the hood Wear Compose uses the platform `ScrollFeedbackProvider` on Android 15 ("Vanilla Ice Cream") and later (1.5.0-alpha07). [RELEASE-NOTES]
- `android.view.ScrollFeedbackProvider` (API 35): `createProvider(view)`, `onScrollProgress(deviceId, source, axis, deltaInPixels)`, `onScrollLimit(...)`, `onSnapToItem(...)`. "The type of feedback ... may depend on the `InputDevice` that generated the scroll events." Use it in custom View scrollers so ticks feel like the system's. [OFFICIAL]
- In custom `onRotaryScrollEvent` handlers that move a discrete cursor, play `HapticFeedbackType.SegmentTick` per step and `HapticFeedbackType.Reject` at a hard limit. [INFERENCE — using the types in §5.5]

### 3.8 Horologist rotary: status

- Wear Compose 1.3/1.4 added "an internal draft of rotary support, as part of the larger effort of migrating Rotary behavior into AndroidX from Horologist", and also haptics. [RELEASE-NOTES]
- In Horologist `main`, `Haptics.kt` marks `RotaryHapticHandler`, `rememberRotaryHapticHandler()`, `RotaryHapticFeedback`, `RotaryHapticsType` and `rememberDisabledHaptic()` as **`@Deprecated("Replaced by wear compose")`**. The remaining `Modifier.rotaryWithPager(...)` is a thin wrapper that calls AndroidX `rotaryScrollable`. The old `rotaryWithScroll` / `rotaryWithSnap` file is no longer in the directory listing. [SAMPLE — github.com/google/horologist, read 2026-12-15]
- The Horologist website still shows `.rotaryWithScroll(...)` in an example. It is stale. [SAMPLE]
- **Recommendation:** do not use Horologist for rotary. Use `androidx.wear.compose.foundation.rotary.*`. [INFERENCE]

### 3.9 Testing rotary

- Emulator: Extended controls (…) > **Rotary input** tab. (The official steps cite an Emulator 26.0.3+ and API 25+ image; any current Wear OS 5/6/7 image has it.) [OFFICIAL]
- The emulator simulates a crown-like (high-res) device. **Always also test on the Watch5 Pro with the touch bezel on**, because low-res behaviour differs. [INFERENCE]
- Shell injection: the platform `input` shell command has a `rotaryencoder` source and a `scroll` command, and `rotaryencoder` is the default source for `scroll`. Its help text: "scroll [axis_value] (for non-pointer-based sources)", with axis values given as `--axis <axis_name>,<axis_value>`, for example `--axis SCROLL,-2`. [OFFICIAL — AOSP source `InputShellCommand.java`, main branch] We have not tried this on the Watch5 Pro's One UI 8 Watch build, and older builds may not have it:

```bash
adb shell input rotaryencoder scroll --axis SCROLL,1    # one step one way
adb shell input rotaryencoder scroll --axis SCROLL,-1   # and the other way
```

---

## 4. Hardware buttons

### 4.1 Button types and key codes

| Button | KeyEvent | Can the app handle it? | Evidence |
|---|---|---|---|
| Power / primary stem ("Home" on Galaxy) | `KEYCODE_STEM_PRIMARY` (264): "Primary stem key for Wear. Main power/reset button on watch." Home presses are system-handled; `KEYCODE_HOME` (3) "is handled by the framework and is never delivered to applications" | **No.** Pressing it returns to the watch face. "You can't intercept the key event" | [OFFICIAL — KeyEvent, Exit guide] |
| Multifunction 1 / 2 / 3 | `KEYCODE_STEM_1` (265), `KEYCODE_STEM_2` (266), `KEYCODE_STEM_3` (267) | **Yes**, while your activity is in the foreground | [OFFICIAL — Physical buttons] |
| Back (Samsung lower key) | `KEYCODE_BACK` (4) → `OnBackPressedDispatcher` | **Yes, but only via back callbacks** (`BackHandler`, nav host). If the app targets API 36 on Wear OS 6, `KEYCODE_BACK` is not dispatched to `onKeyDown` and `onBackPressed` is not called. Does nothing for the app if the user set the key to "Show recent apps". See §4.5 | [RELEASE-NOTES][OFFICIAL — Android 16 changes; Samsung support][INFERENCE] |
| Wrist flick out / in (legacy wrist gestures) | `KEYCODE_NAVIGATE_NEXT` (261) / `KEYCODE_NAVIGATE_PREVIOUS` (260) | Yes, to the focused view or activity, on watches that still produce them. The English guide is withdrawn (§5.3) | [OFFICIAL — archived wrist-gestures guide; KeyEvent] |
| (also defined) | `KEYCODE_NAVIGATE_IN` (262) "activates the item that currently has focus", `KEYCODE_NAVIGATE_OUT` (263) "backs out one level" | Rarely produced by watches | [OFFICIAL — KeyEvent] |

Design categories: "**OS buttons** are reserved for system actions: turning power on and off, and launching apps. All Wear OS watches have a power button and a launcher button." "**Multifunction buttons** ... can be mapped to actions." [OFFICIAL — design m2-5 Physical buttons]

### 4.2 Discovering buttons: `WearableButtons`

```kotlin
dependencies { implementation("androidx.wear:wear-input:1.2.0") }
```

- `WearableButtons.getButtonCount(context)`: "This count includes the primary stem key as well as any secondary stem keys available." `count > 1` means multifunction buttons exist. The Physical buttons guide: "To get an accurate count of assignable multifunction buttons, subtract one from the count, since the first button is always the power button." [OFFICIAL]
- `getButtonInfo(context, keycode)` returns `ButtonInfo` (screen-edge coordinate in px, plus a `LOCATION_*` zone; compass zones like `LOCATION_ENE` on round devices), or `null` if the button is absent. "Common keycodes to use are `KEYCODE_STEM_PRIMARY`, `KEYCODE_STEM_1`, `KEYCODE_STEM_2`, and `KEYCODE_STEM_3`." [OFFICIAL]
- `getButtonLabel(context, keycode)` ("Top right") and `getButtonIcon(context, keycode)` let you draw a hint next to the physical button. [OFFICIAL]
- 1.2.0-alpha04 (2025-07-16): locations now account for screen rotation. Constants renamed `LOC_*` → `LOCATION_*`. [RELEASE-NOTES]

```kotlin
val count = WearableButtons.getButtonCount(context)          // includes the primary stem
val stem1 = WearableButtons.getButtonInfo(context, KeyEvent.KEYCODE_STEM_1)
val hasAssignableButton = count > 1 && stem1 != null
```

**On the Watch5 Pro** we expect no assignable stem: the bottom key is Back, not `STEM_1`. This is **not verified**: log `getButtonCount` and `getButtonInfo` for `STEM_1..3` on the real watch. [INFERENCE]

### 4.3 Handling presses (Compose app)

Google's sample uses `Activity.onKeyDown` and filters `repeatCount == 0`. [OFFICIAL]. In a Compose app, forward the keys from the activity into a flow that the UI or ViewModel collects. That avoids depending on which composable holds focus. [INFERENCE]

```kotlin
class MainActivity : ComponentActivity() {
    val hardwareKeys = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.repeatCount == 0) when (keyCode) {
            KeyEvent.KEYCODE_STEM_1, KeyEvent.KEYCODE_STEM_2, KeyEvent.KEYCODE_STEM_3,
            KeyEvent.KEYCODE_NAVIGATE_NEXT, KeyEvent.KEYCODE_NAVIGATE_PREVIOUS -> {
                hardwareKeys.tryEmit(keyCode)
                return true
            }
        }
        return super.onKeyDown(keyCode, event) // never swallow BACK here; use BackHandler
    }
}
```

- Key events go "first to the view with focus ... If the focused view does not handle the event ... the event is not delivered to the parent view ... Rather, the event is delivered to the current activity". Overriding `dispatchKeyEvent` is the escape hatch. [OFFICIAL — archived wrist-gestures guide; standard Android key dispatch]
- Long press on a stem: use `event.startTracking()` in `onKeyDown` and handle `onKeyLongPress`. The design definition of "press and hold" is ≥ 500 ms. [INFERENCE — standard Android KeyEvent API][OFFICIAL — 500 ms]
- Testing without hardware: `adb shell input keyevent KEYCODE_STEM_1` (or `265`). [INFERENCE — standard `input` tool]

### 4.4 Design rules for multifunction buttons [OFFICIAL — design m2-5 Physical buttons]

- Assign them only if "your app has obvious, binary actions (such as play/pause)" or is used "without the user looking at the display".
- Make the action **also available on screen**, because "some watches don't have multifunction buttons".
- Single-press, **immediate** and **reversible**. Never destructive ("Don't use a multifunction button to trigger a destructive action, such as deleting data").

### 4.5 The Back key and back handling

- Wear Compose added "a back button handler to `SwipeDismissableNavHost`, so that pressing back navigates to the previous level in the navigation hierarchy" in **1.0.0-alpha14 (2022-01-12)**, fixing issue b/210205624 (filed against a Galaxy Watch4 Classic, where Back used to exit the whole activity). [RELEASE-NOTES][SECONDARY — search summary of the issue]
- So the Samsung **Back key is delivered to the foreground app as a normal back event**, as long as the user left its short press on the default "Go to previous screen". Samsung lets users change it to "Show recent apps" (Galaxy Wearable > Watch settings > Buttons and gestures). [OFFICIAL — Samsung ANS10006865] Nav hosts pop the stack, and an inner `androidx.activity.compose.BackHandler(enabled = …) { … }` can intercept it. [INFERENCE from the release note; confirm on device]
- **Android 16 / Wear OS 6 rule (official):** "For apps targeting Android 16 (API level 36) or higher and running on an Android 16 or higher device, the predictive back system animations ... are enabled by default. Additionally, `onBackPressed` is not called and `KeyEvent.KEYCODE_BACK` is not dispatched anymore." A temporary opt-out is `android:enableOnBackInvokedCallback="false"` on `<application>` or `<activity>`. The Wear OS 6 changes page says to handle "the changes for apps that target Android 16" as well. **Consequence:** an app that targets 36 and catches Back in `onKeyDown` gets nothing on the Watch5 Pro. Back-callback APIs are the only route. [OFFICIAL — Android 16 behaviour changes; Wear OS 6 changes]
- Some older community posts say back callbacks never fire on Wear. Those describe swipe-to-dismiss on API ≤ 35 (§2.3) or pre-2022 libraries. [SECONDARY][INFERENCE]
- **Use the AndroidX back APIs** (`OnBackPressedCallback`, `BackHandler`, `PredictiveBackHandler`, or Navigation 3 `NavigationBackHandler`), not `onKeyDown(KEYCODE_BACK)` or `onBackPressed()`. Google's predictive-back guidance says to replace `KEYCODE_BACK` interceptions with them, and on API 36 targets they are mandatory (see above). [OFFICIAL — predictive back guide; Android 16 changes][RELEASE-NOTES — Navigation 3 `NavigationBackHandler`]
- **Semantics rule.** Back or dismiss must stay "back / dismiss / cancel". The one-handed-gesture guide warns the dismiss action "should never be mapped to arbitrary actions in your app ... because it breaks the user model". Using back to **cancel a selection or close a sub-menu first** is consistent with that. Using it as a game button is not. [OFFICIAL][INFERENCE]

```kotlin
@Composable
fun PetHomeScreen(state: PetUiState, onClearSelection: () -> Unit) {
    // C-button semantics: first back = clear selection; next back = leave the screen/app.
    BackHandler(enabled = state.selectedIcon != null) { onClearSelection() }
    // ...
}
```

### 4.6 Galaxy Watch5 Pro buttons in practice

- **Home (top):** press = home; press and hold = Bixby or the power-off menu (or Assistant if installed); double press = last app by default. Long and double press can be remapped in settings or the Galaxy Wearable app ("Buttons and gestures"). **None of these reach your app.** [OFFICIAL — Samsung ANS10006865][SECONDARY — Notebookcheck]
- **Back (bottom):** "takes you back one step in every menu and app" [SECONDARY]. Its short press is user-configurable: "Go to previous screen" (default) or "Show recent apps" [OFFICIAL — Samsung ANS10006865]. With the default it reaches your app as back (§4.5). Pressing Home and Back together takes a screenshot, and holding both for over 7 s restarts the watch, so never ask for a chord. [SECONDARY — Watch5 Pro user manual copy]
- Both buttons double as ECG / body-composition electrodes. Irrelevant for input, but it explains why they are not "free". [SECONDARY]
- An unverified Samsung developer-forum report (2025) says that after an update the Galaxy Watch Ultra's orange **Action button** stopped producing `KeyEvent`s for third-party apps. The thread now returns 404. Do not build on Samsung extra keys. [SECONDARY — unverifiable]

---

## 5. Other inputs

### 5.1 Voice

- "Every Wear OS device comes with a microphone." Three use cases: record audio (`MediaRecorder`, see the `WearSpeakerSample`), free-form speech, voice actions. [OFFICIAL]
- **Free-form speech:** launch the system recognizer with `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` and `EXTRA_LANGUAGE_MODEL = LANGUAGE_MODEL_FREE_FORM`; read `EXTRA_RESULTS`. [OFFICIAL]

```kotlin
val voiceLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
) { result ->
    val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
    if (text != null) onPetNameSpoken(text)
}
val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a name")
}
Button(onClick = { voiceLauncher.launch(intent) }) { Text("Speak") }
```

  On Android 11+ package visibility can hide the recognizer activity from `resolveActivity()`. Catch `ActivityNotFoundException` rather than pre-checking, or declare a `<queries>` entry for the action. Galaxy watches may route recognition through Samsung or Google services depending on region; test it. [INFERENCE]
- **Voice Actions / Assistant App Actions:** "aren't supported at this time except for Wear OS apps in China." [OFFICIAL]
- **Assistants:** Gemini began replacing Google Assistant on Wear OS 4+ watches from **2025-07-09**, first on the Galaxy Watch8, then via a Play Store update ("Google Gemini on Wear OS"). Galaxy watches default to **Bixby** on the Home long-press. Third-party apps get no assistant hooks beyond normal intents. [SECONDARY][OFFICIAL — no voice actions]

### 5.2 Text input

- On Wear, text entry normally goes through **RemoteInput**. The system shows a chooser: "Dictation, Emoji, Canned responses, Smart Reply, Default IME". "`RemoteInput` and Wear OS apps expect only single-line text entry." [OFFICIAL — Wear IME page]
- `androidx.wear.input.RemoteInputIntentHelper` (wear-input 1.1.0+) builds the intent for an in-app prompt [OFFICIAL — reference]:

```kotlin
const val KEY_NAME = "pet_name"
val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
    val bundle = res.data?.let { RemoteInput.getResultsFromIntent(it) }
    val name = bundle?.getCharSequence(KEY_NAME)?.toString()
    if (!name.isNullOrBlank()) onNameEntered(name.take(8))
}
val remoteInputs = listOf(RemoteInput.Builder(KEY_NAME).setLabel("Pet name").build())
val intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
    RemoteInputIntentHelper.putRemoteInputsExtra(it, remoteInputs)
    RemoteInputIntentHelper.putTitleExtra(it, "Name your pet")
}
Button(onClick = { launcher.launch(intent) }) { Text("Name") }
```

  `RemoteInput` here is `android.app.RemoteInput`. `WearableRemoteInputExtender` (wear-input 1.2.0) sets Wear-only extras, for example `setEmojisAllowed(...)`. [RELEASE-NOTES]
- Custom IMEs are possible (standard `InputMethodService`, full-screen mode, handle `TYPE_TEXT_VARIATION_PASSWORD`, `supportsSwitchingToNextInputMethod = true`). Irrelevant for this project. [OFFICIAL]
- Galaxy watches ship Samsung Keyboard. Gboard on Galaxy watches had breakage on Wear OS 4 (press report). Another reason to **move longer text entry to the phone companion**. [SECONDARY][INFERENCE]

### 5.3 Wrist and hand gestures

**Legacy Wear OS wrist gestures** [OFFICIAL — archived "Use wrist gestures on Wear"]:

> **Source status (checked 2026-12-15):** the guide `/training/wearables/user-input/wrist-gestures` is **withdrawn**. The English URL and the localized copies (`?hl=ja`, `?hl=ko`, ...) all return HTTP 301 to "Rotary input with Compose". The bullets below describe the legacy feature from that page. Google's current docs point to the Wear OS 7 one-handed-gesture framework instead. Samsung community threads report that wrist-gesture navigation was removed from Galaxy watches with Wear OS 3 [SECONDARY]. Treat `KEYCODE_NAVIGATE_*` as legacy: handling them costs little, but never rely on them.


- Flick wrist out = `KEYCODE_NAVIGATE_NEXT`; flick wrist in = `KEYCODE_NAVIGATE_PREVIOUS`. They are delivered as key events to the focused view or activity, only "when a device is in active mode". `WearableRecyclerView` handles them automatically.
- "Shaking the wrist is the system-wide back or undo gesture and is not available for apps to customize." "Don't reinterpret repeated flick gestures into your own novel gesture."
- Always provide a touch equivalent. Gestures switch the UI out of touch mode, so focus handling (`setFocusableInTouchMode`) matters.
- Galaxy watches on Wear OS 3+ most likely do **not** emit these key codes (the community reports above; not verified on the Watch5 Pro). Samsung's own gestures are separate system features. [SECONDARY][INFERENCE]

**Wear OS 7 one-handed gestures** (new, 2026) [OFFICIAL — one-handed gestures guides][RELEASE-NOTES]:

- Two actions: **Primary** (Pixel: *double pinch*) and **Dismiss** (Pixel: *wrist turn*). The mapping from physical gesture to action varies by OEM. A third type invokes an external assistant.
- API (`androidx.wear.compose:compose-material3` 1.7.0+): `rememberOneHandedGestureConfiguration(action = OneHandedGestureAction.Primary, priority = OneHandedGesturePriority.Clickable|Scrollable|Unspecified)`, `Modifier.oneHandedGesture(gestureConfiguration, interactionSource, onGestureLabel, onGestureAvailable, onGesture)`, plus the hint UIs `OneHandedGestureClickIndicator` / `OneHandedGestureScrollIndicator`. "If the API detects that your app is running on one of these unsupported devices, the library automatically no-ops."
- Rules: "Never hide a gesture-only action"; use gestures for "one-and-done" interactions; Dismiss defaults to back, and you can disable it on risky screens with an empty subscription.
- Testing: first `adb shell cmd IWearGestureService get-supported-actions -readable` (shows which physical gesture maps to `PrimaryAction` / `DismissAction`, because the mapping varies by OEM). Then `adb shell cmd IWearGestureService gesture DoublePinch` / `WristTurn`; `override-constraints offbody-state` (off-wrist testing) and `override-constraints reset`; `get-active-gestures -readable` (troubleshooting). Reset hints with `hint clear <pkg>` on userdebug builds or emulators, or with `adb shell pm clear <pkg>` on retail builds and the signed emulator images. The framework is in the official emulator from Wear OS 7.1.
- API churn: names changed several times during the 1.7.0 alphas (`GestureAction` → `OneHandedGestureAction`, `gestureLabel` → `onGestureLabel`, and others). Copy from the current docs, not from older blog posts.
- **Relevance for the Watch5 Pro: none today** (Wear OS 6, no OEM support known). Adding it costs little and helps future watches.

**Samsung gestures:** One UI 8 Watch adds a "double pinch" system gesture (alarms, music, watch face, Now Bar). Reports say it is **not open to third-party apps**, and it is unclear which models support it. [SECONDARY]

### 5.4 Sensors as input (shake, tilt)

- "A game might track readings from a device's gravity sensor to infer complex user gestures and motions, such as tilt, shake, rotation, or swing." Use `TYPE_ACCELEROMETER` or `TYPE_LINEAR_ACCELERATION` via `SensorManager`. [OFFICIAL — sensors overview]
- Rules [OFFICIAL]:
  - Register in `onResume`, unregister in `onPause`. "The system will not disable sensors automatically when the screen turns off."
  - Choose the largest delay that works: `SENSOR_DELAY_UI` = 60 ms, `GAME` = 20 ms.
  - From Android 12 targets, `registerListener` is capped at 200 Hz unless you declare `HIGH_SAMPLING_RATE_SENSORS`. You do not need that permission for shake detection.
  - Background apps get no continuous-sensor events (Android 9+).
- On Wear, "in most cases, use Health Services ... instead of interacting directly with `SensorManager`". That advice is about health and fitness data. Health Services has no "shake" gesture API, so a short foreground shake mini-game would use `SensorManager` directly, briefly. Check registrations with `adb shell dumpsys sensorservice`. [OFFICIAL][INFERENCE]
- **Conflict:** wrist shaking is a system back/undo gesture on watches with wrist gestures enabled. A "shake the watch" interaction may fight it and is awkward on the wrist. [OFFICIAL][INFERENCE]

```kotlin
class ShakeDetector(private val onShake: () -> Unit) : SensorEventListener {
    private var last = 0L
    override fun onSensorChanged(e: SensorEvent) {
        val (x, y, z) = e.values
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g > 2.2f && e.timestamp - last > 600_000_000L) { last = e.timestamp; onShake() }
    }
    override fun onAccuracyChanged(s: Sensor, a: Int) = Unit
}
// register with SENSOR_DELAY_UI only while the mini-game screen is RESUMED
```

### 5.5 Haptics (output, but part of every input loop)

- **Preferred:** `View.performHapticFeedback(HapticFeedbackConstants.X)`. It is "action-oriented, has the widest support, and doesn't require the `VIBRATE` permission", and it honours the system `HAPTIC_FEEDBACK_ENABLED` setting. Examples: `VIRTUAL_KEY` / `VIRTUAL_KEY_RELEASE`, `CONFIRM` / `REJECT`. [OFFICIAL — haptics guide]
- **Compose:** `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.X)`. Types since Compose UI 1.8.0: `Confirm`, `Reject`, `ContextClick`, `GestureEnd`, `GestureThresholdActivate`, `SegmentTick`, `SegmentFrequentTick`, `ToggleOn`, `ToggleOff`, `VirtualKey`. Plus `KeyboardTap` (1.9.0) and the original `LongPress`, `TextHandleMove`. [OFFICIAL — reference]
- **Custom patterns:** predefined `VibrationEffect.createPredefined(EFFECT_CLICK)` through `Vibrator` needs `<uses-permission android:name="android.permission.VIBRATE"/>`. **"We strongly discourage using older `Vibrator` methods employing `createOneshot` or `createWaveform` ... often too loud for regular haptic feedback."** [OFFICIAL]
- **New in API level 37.2 (Wear OS 7.1, based on Android 17 QPR2):** `VibrationEffect.Builder` with `Envelope`, `Event`, `Preset`, with automatic fallback, plus `MultisensoryManager` for audio-haptic sync. **Not available on the Watch5 Pro (API 36).** [OFFICIAL]
- Wear Compose components already play haptics: rotary ticks, the `SwipeToReveal` thresholds, and the dialog predictive-back threshold. Don't double them. [RELEASE-NOTES]

### 5.6 Ambient mode and input

- States: **Interactive** vs **Ambient** (dimmed, low power). Timeout #1 moves interactive → ambient. Timeout #2 returns to the watch face. On **Wear OS 6+, apps targeting SDK 36 are always-on by default** ("Global AOD"): your UI stays visible, dimmed and "resumed", updating as rarely as once a minute. [OFFICIAL — always-on guide; Wear OS 6 changes]
- Observe the state with `LocalAmbientModeManager` / `rememberAmbientModeManager()` (Wear Compose 1.6.0+) and `AmbientTickEffect`. [OFFICIAL][RELEASE-NOTES]
- Input in ambient: Google says "interactive UI elements such as buttons can remain visible because modern Wear OS devices support touch input during ambient sessions". The one-handed-gesture framework "doesn't dispatch gestures ... while the screen is off or in ambient mode". [OFFICIAL]
- Whether the **first tap** in ambient only wakes the screen or also activates the button under the finger is device-dependent and not documented. Design so an accidental activation is harmless: no destructive or stat-changing action on a single tap while ambient. [INFERENCE]
- Rotary in ambient: not documented. Expect the system to wake the screen first. [INFERENCE]
- Layout in ambient: "Keep elements in the same position across Interactive and Ambient modes". If `isBurnInProtectionRequired` is true, the system shifts the content, so "place critical UI elements at least 10 pixels away from the edge of the screen". If `isLowBitAmbientSupported` is true, turn off anti-aliasing. That matters for the pet's icon ring (R3). [OFFICIAL — always-on guide]
- Debug: `adb shell input keyevent KEYCODE_SLEEP` (to ambient, if AOD is enabled) / `KEYCODE_WAKEUP`. [OFFICIAL]
- `Modifier.keepScreenOn` exists, but "use this with extreme caution as it severely impacts battery life". [OFFICIAL]

### 5.7 Water lock, touch lock and similar modes

- **Galaxy "Water lock mode":** "the touchscreen, the wake-up gesture feature, and watch always on feature will be deactivated" (Samsung SG). The US page lists touch input and the wake-up gesture. Exit by **pressing and holding the Home key**. None of the Samsung pages gives a hold time. "Water lock mode will be automatically enabled if you start a swim workout." "Eject water" is a separate feature: it plays a sound to push water out of the speaker. It is not part of leaving water lock. On Knox-managed watches where the Home long-press is mapped to another action, "the device user can't turn off Water Lock" and the admin has to send a reboot. [OFFICIAL — Samsung support US/SG; Knox docs]
- **Consequence:** while water lock is on, your app gets **no touch**. On the Watch5 Pro, Back is the only key that may still reach the app (unverified). Nothing in the app may need input to avoid harm, for example a pet that dies because you were swimming. That is a game-design point: deliver "attention calls" as notifications that can wait, not as reaction-time challenges. [INFERENCE]
- **Theatre / Bedtime modes** suppress wake-on-touch and wake-on-raise. Same consequence. [INFERENCE]

---

## 6. Accessibility

### 6.1 TalkBack on Wear

- TalkBack is the screen reader on Wear OS and on the **Galaxy Watch4/5 series** ("The screen reader option on the Galaxy Watch4 and Galaxy Watch5 series is known as TalkBack"). Enable it in Settings > Accessibility > TalkBack, or from the Galaxy Wearable app. [OFFICIAL — Samsung support]
- Wear-specific TalkBack behaviour [OFFICIAL — Accessibility on Wear OS]:
  - No "in list / out of list" announcements, because Wear assumes one list per screen.
  - Vertical lists: TalkBack skips "elements near the top or the bottom of the screen" and "elements less than **32dp** in height". Keep items ≥ 32 dp and pad the first and last item.
  - Rotary input is the accessible alternative to two-finger scrolling: "Screen reader users may also find it difficult to use two-finger interactions for scrolling."
- Use built-in components: for example `PickerGroup` "uses a focus coordinator object to assign focus to the correct `Picker`". [OFFICIAL]
- Custom semantics actions on Split*Buttons are propagated so TalkBack announces them (1.8.0-alpha04). Another reason to stay on current Wear Compose. [RELEASE-NOTES]

### 6.2 Content descriptions

- Every icon-only control needs a `contentDescription` (Compose `Icon(..., contentDescription = "Feed")` or `Modifier.semantics { contentDescription = ... }`). [OFFICIAL — principle]
- Tiles: `LayoutModifier.contentDescription(...)`. Complications: set `contentDescription` on the `*ComplicationData.Builder`. "Avoid adding extra words ... such as complication and tile." Say "December 13th", not "Date: December 13th". [OFFICIAL]
- For a pixel-art pet: give the LCD canvas one description of the **state** ("Baby pet, hungry, 2 of 4 hearts, poop on screen"). Use `stateDescription` and `liveRegion = LiveRegionMode.Polite` for changes. Don't describe pixels. [INFERENCE]
- One-handed-gesture labels (`onGestureLabel`) feed TalkBack announcements. From 1.8.0-alpha05 the system gesture name is used. [RELEASE-NOTES]

### 6.3 Font scale and text

- Users can change the font size in system settings. Test several values. For autosizing text set `minFontSize` / `maxFontSize`. Use ellipsis and `Hyphens.Auto` ("Activi-ties" instead of "Activiti/es"). [OFFICIAL]
- Use `sp` for text so system scaling applies. Fixed-size pixel-font LCD art may stay fixed, but **menus and labels must scale**. [INFERENCE]
- Quick test: `adb shell settings put system font_scale 1.3` (reset with `1.0`). [INFERENCE — standard Android setting]

### 6.4 Reduce motion

- `LocalReduceMotion` (Boolean since 1.5.0-alpha09) is the "global reduce-motion setting, which turns off animations and screen movements". Respect it for pet bounce, idle animations and so on. [OFFICIAL][RELEASE-NOTES]

### 6.5 Accessibility touch-target summary

| Rule | Value | Source |
|---|---|---|
| Minimum touch target | 48 × 48 dp (40 × 40 dp allowed when space is tight) | [OFFICIAL] |
| Min list item height for TalkBack | 32 dp | [OFFICIAL] |
| Compact button visual / target | 32 dp visual + 2 × 8 dp padding = 48 dp | [OFFICIAL] |
| Swipe-to-dismiss edge reservation | ~20 % of the screen edge when other horizontal swipes exist | [OFFICIAL — M2.5 design] |
| Press-and-hold | ≥ 500 ms | [OFFICIAL — M2.5 design] |

---

## 7. Deprecated or superseded (with dates)

| Old | Replacement | When | Evidence |
|---|---|---|---|
| Horologist `rotaryWithScroll` / `rotaryWithSnap` / `rememberRotaryHapticHandler` | `androidx.wear.compose.foundation.rotary.rotaryScrollable` + `RotaryScrollableDefaults` (haptics built in) | Wear Compose **1.4.0, 2024-09-04**. Horologist haptics `@Deprecated("Replaced by wear compose")` | [RELEASE-NOTES][SAMPLE] |
| Explicit rotary handling on `ScalingLazyColumn` / `Picker` | Built-in default rotary | 1.4.0 (2024-09-04) | [RELEASE-NOTES] |
| `Modifier.rotary`, `RotaryBehavior.handleScrollEvent` (alpha names, added in 1.4.0-alpha07) | `Modifier.rotaryScrollable`, `RotaryScrollableBehavior.performScroll` | Renamed in 1.4.0-alpha08 (2024-05-01) | [RELEASE-NOTES] |
| `HierarchicalFocusCoordinator`, `ActiveFocusListener`, `rememberActiveFocusRequester()` | `Modifier.hierarchicalFocusGroup(active)` + `Modifier.requestFocusOnHierarchyActive()` | 1.5.0-alpha14 / beta01 (Apr–May 2025); 1.5.0 stable 2025-08-27 | [RELEASE-NOTES] |
| Material (M2) `SwipeToDismissBox` state, `SwipeToDismissValue`, `edgeSwipeToDismiss` in `wear.compose.material` | `wear.compose.foundation` equivalents (`BasicSwipeToDismissBox`) | 1.3.0 (2024-01-24) | [RELEASE-NOTES] |
| `HorizontalPager(swipeToDismissEdgeZoneFraction = …)` | `gestureInclusion = …` | 1.5.0-alpha10 (2025-02-26) | [RELEASE-NOTES] |
| `androidx.wear.compose:compose-material` (M2.5) | `compose-material3` (do not mix) | M3 in the library group since 1.5.0-beta01 (2025-05-07) | [RELEASE-NOTES] |
| Foundation `SwipeToReveal` | M3 / Material `SwipeToReveal` | 1.5.0-beta01 | [RELEASE-NOTES] |
| `LocalReduceMotion.current.enabled()` / `ReduceMotion` interface | `LocalReduceMotion.current` (Boolean) | 1.5.0-alpha09 (2025-01-29) | [RELEASE-NOTES] |
| `WearableButtons.LOC_*` | `LOCATION_*` | wear-input 1.2.0-alpha04 (2025-07-16); 1.2.0 stable 2025-09-10 | [RELEASE-NOTES] |
| Wearable Support Library `WearableListView`, `DismissOverlayView` etc. | AndroidX `androidx.wear:wear` (`WearableRecyclerView`, `SwipeDismissFrameLayout`), or Compose | Long ago (2018-era); still called out in the docs | [OFFICIAL] |
| `Activity.onBackPressed()` / `KEYCODE_BACK` interception | `OnBackPressedCallback` / `BackHandler` / `PredictiveBackHandler` (Nav3: `NavigationBackHandler`) | Android 13+ predictive back; Wear Compose uses `PredictiveBackHandler` on API 35+ since 1.5.0-alpha07 (2024-12-11). **Stops working** for apps targeting API 36 on Android 16 / Wear OS 6: `onBackPressed` is not called and `KEYCODE_BACK` is not dispatched | [OFFICIAL][RELEASE-NOTES] |
| View-based guides "Rotary input" (`user-input/rotary-input`, `ui/rotary-input`) and "Use wrist gestures on Wear" (`user-input/wrist-gestures`) | "Rotary input with Compose"; Wear OS 7 one-handed gestures | Pages withdrawn: all language versions 301-redirect to the Compose rotary page (seen 2026-12-15; that page was last updated 2026-12-09) | [OFFICIAL — observed redirect] |
| `Vibrator.createOneShot` / `createWaveform` for UI feedback | `performHapticFeedback` / `HapticFeedbackType` / predefined or composed `VibrationEffect` | Ongoing guidance | [OFFICIAL] |
| Google Assistant on Wear OS | Gemini (Wear OS 4+) | Rollout from 2025-07-09 | [SECONDARY] |
| Tizen bezel APIs (Samsung) | Wear OS rotary APIs | Tizen watch app distribution discontinued | [OFFICIAL — Samsung banner] |
| One-handed gesture alpha names (`GestureAction`, `GesturePriority`, `gestureLabel`, `isOneHandedGesturesInAlertDialogEnabled`, `scrollToNextItem`) | `OneHandedGestureAction`, `OneHandedGesturePriority`, `onGestureLabel`, `LocalOneHandedGestureEnabled`, `scrollDownToNextItem` | 1.7.0 alphas (2026) | [RELEASE-NOTES] |

---

## Recommendations for this project

### R1. Input priorities

1. **Touch first.** Every action is reachable by tap. Back is reachable by swipe and, with Samsung's default key setting, the Back key. The swipe is the only back input that is always there.
2. **Rotary as accelerator.** It cycles the icon cursor (the original "A" button) and scrolls lists. It is fully optional, because the Watch5 Pro touch bezel may be off.
3. **System back = the original "C" button**, with "clear selection first" semantics.
4. **No reliance on stems, wrist gestures, shake, Samsung gestures or one-handed gestures.** Add them as optional extras behind capability checks.

### R2. Mapping the toy's A / B / C to the watch

| Toy action (doc 04 §4) | Primary watch input | Secondary / accelerator | Feedback | Why |
|---|---|---|---|---|
| **A**: move the icon cursor (8 icons, wraps to "none") | **Tap an icon** = select it (shows the highlight and label) | **Rotary step** (bezel swipe or crown): ±1 icon around the ring, wrapping through "none" like the firmware | `SegmentTick` per step | Rotary maps naturally onto "next icon". Tapping lets a touch-only user reach any icon in one move [INFERENCE] |
| **B**: execute | **Tap the highlighted icon again**, or tap a central "OK" area (the pet) | Wear OS 7: `Modifier.oneHandedGesture(Primary)` on the OK control (no-op on the Watch5 Pro); optional `STEM_1` if `WearableButtons` reports one | `Confirm`, or `Reject` when not allowed (for example feeding a sleeping pet, doc 04 §4) | Two-tap "select, then confirm" keeps the original's deliberate feel and prevents accidental feeding from a stray touch, especially in ambient [INFERENCE] |
| **C**: cancel / back / clear | **System back**: swipe left-to-right or the Galaxy Back key (unless the user remapped it to "recent apps"), caught by `BackHandler(enabled = selection != null)`. Never by `onKeyDown(KEYCODE_BACK)`, which gets nothing when targeting API 36 | Wear OS 7 Dismiss gesture (defaults to back) | none (system) | Matches Wear's "dismiss" mental model exactly [OFFICIAL semantics] |
| Sub-menus (Food: Meal/Snack; Light: On/Off) | Full-screen M3 screen with 2 large buttons (≥ 52 dp) | Rotary moves focus; `TransformingLazyColumn` gives this for free | M3 built-ins | Two big targets beat a tiny cursor [OFFICIAL — sizes] |
| Mini-game "left / right" guess (P1 A/B) | **Two half-screen tap zones** (left half / right half) | Rotary: counter-clockwise = left, clockwise = right (one event = one guess, with a debounce) | `VirtualKey` on tap, `Confirm` on win | Half-screen targets are huge. Keep them away from the left edge, where swipe-to-dismiss starts: use the Nav3 or Basic swipe box with an edge zone, or put the zones top and bottom [INFERENCE] |
| Meter pages (A/B = next page, C = exit) | `VerticalPager` (swipe up/down) | Rotary page snap (default on `VerticalPager`) | built-in | Vertical axis avoids the back-swipe conflict [OFFICIAL] |
| **A+C** sound toggle | A **Settings** screen entry (toggle) | Quick toggle via long-press on the pet (with `onLongClickLabel`) | `ToggleOn/Off` | Chords are impossible on a touchscreen. Hidden long-press is OK only as a duplicate [OFFICIAL principle] |
| **A+C** on death screen = new egg | Explicit "New egg" button + `AlertDialog` confirm | — | `Confirm` | Destructive, so it needs confirmation. Never on a hardware button [OFFICIAL — reversible rule] |
| **A+C** clock set / pause | Not needed if the game uses system time. Otherwise an M3 `TimePicker` (rotary built in) | — | built-in | Doc 01 decides the clock model |
| Idle 10 s auto-clear of the selection (doc 04 §4.2) | Keep it (a timer in the ViewModel) | — | none | Faithful, and it prevents stale selections when the watch is lowered |
| Toy beep on each press | Haptic per accepted input (respect the system haptic setting) + optional sound | — | as above | The watch speaker is meant for alerts, and users dislike app sounds [OFFICIAL — speaker guidance][INFERENCE] |

### R3. Main-screen layout on a round 450 px screen

- Pet "LCD" in the centre (a square inscribed in the circle). The **8 care icons on a ring** around it, 4 on the top arc and 4 on the bottom arc, echoing the original's two icon rows. [INFERENCE]
- Ring geometry check: 8 targets × 48 dp = 384 dp of arc. A ring of radius r gives 2πr dp, so r ≥ ~61 dp, plus spacing. Read the real `screenWidthDp` on the watch (`adb shell wm size` and `adb shell wm density`) and pick r ≈ 0.33 × screen width, so a 48 dp target's outer edge stays clear of the rim. Keep icons at least ~8–10 dp inside the rim because of the touch bezel and the round clip, and ≥ 10 px from the edge for ambient burn-in shifting (§5.6). [INFERENCE; OFFICIAL for the 10 px rule]
- Use `Modifier.touchTargetAwareSize(IconButtonDefaults.SmallButtonSize)` (or 48 dp clickable boxes) and a visible highlight ring on the selected icon.
- `AppScaffold` + `ScreenScaffold` for `TimeText`. In ambient, hide the icons except the attention icon, show a static pet in outline style, and ignore taps on care icons until interactive (§5.6).

### R4. Code skeleton (Compose, Wear Compose 1.7.x)

```kotlin
@Composable
fun PetHomeScreen(vm: PetViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    // C: first back clears the selection; when nothing is selected, the nav host handles back.
    BackHandler(enabled = ui.selected != null) { vm.clearSelection() }

    ScreenScaffold {
        Box(
            Modifier
                .fillMaxSize()
                // A (accelerator): rotary steps through 8 icons + "none", like the firmware cursor
                .rotarySteps(onStep = { dir ->
                    vm.moveCursor(dir)
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                })
        ) {
            PetLcd(ui.lcd, Modifier.align(Alignment.Center).semantics {
                contentDescription = ui.a11ySummary // "Child, hungry, 2 of 4 hearts"
            })
            CareIconRing(
                icons = ui.icons,
                selected = ui.selected,
                onTap = { index ->
                    if (ui.selected == index) {                // B: second tap executes
                        val ok = vm.execute(index)
                        haptics.performHapticFeedback(
                            if (ok) HapticFeedbackType.Confirm else HapticFeedbackType.Reject
                        )
                    } else {                                     // A: first tap selects
                        vm.select(index)
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
            )
        }
    }
}
```

The `CareIconRing` positions 8 clickable 48 dp boxes on a circle with `Modifier.offset`, each with `contentDescription` = the action name and `stateDescription` = "selected". Stem keys from `MainActivity.hardwareKeys` (§4.3) can be collected in a `LaunchedEffect` and mapped to `vm.moveCursor(+1)` (STEM_1) / `vm.execute(selected)` (STEM_2) **only if `WearableButtons` reports them**. [INFERENCE]

### R5. Text, voice and the phone

- Pet naming (if any): do it on the **phone companion**, or on the watch with `RemoteInputIntentHelper` (voice, keyboard, emoji in one system UI). Max ~8 characters to fit the LCD. [INFERENCE]
- No voice commands ("feed my pet"): Wear has no third-party voice actions. [OFFICIAL]

### R6. Testing checklist

1. Touch-only pass with the **touch bezel off** (default on some builds).
2. Touch bezel **on**: run the §3.2 probe and tune `stepPx`; check the wrap-around direction (clockwise = next).
3. Back key and swipe on Wear OS 6 (Watch5 Pro, with the app targeting API 36) **and** on an API 34/35 emulator (in-app swipe box path): the selection clears first, then the screen pops. Also set the Back key to "Show recent apps" in Galaxy Wearable and confirm that the swipe alone is enough.
4. Water lock on: the app must still behave (no input needed to keep the pet alive).
5. TalkBack on: every icon is announced; rotary moves through items; pet state is announced on change.
6. Font scale 1.3 and reduce-motion on.
7. Ambient (`adb shell input keyevent KEYCODE_SLEEP`): a single tap must not execute a care action.
8. `adb shell dumpsys sensorservice` after leaving any shake mini-game: no lingering registrations.

---

## Open questions / uncertainties

1. **Touch-bezel event path on the Watch5 Pro, not verified on hardware.** We infer `ACTION_SCROLL` / `SOURCE_ROTARY_ENCODER` low-res events (§3.2). Unknown: the pixels per detent, whether "detents" exist at all for the touch bezel or it reports continuous small values, and whether it also produces touch events at the rim.
2. **Does the Watch5 Pro report any `KEYCODE_STEM_*`?** We expect `getButtonCount` = 1 or 2 with no assignable stem, but did not run it.
3. **Back key delivery:** inferred from the 2022 `SwipeDismissableNavHost` fix (b/210205624, Galaxy Watch4 Classic) and general Android behaviour. The issue page itself needs a sign-in and could not be read. Older community reports conflict. On top of that, the user can remap the key's short press to "Show recent apps" (Samsung, official). Test on the watch with both settings.
4. **Predictive back on Wear OS 6:** partly resolved. The Android 16 behaviour change (which the Wear OS 6 changes page tells developers to handle) makes predictive back the default **for apps targeting API 36**, and stops `onBackPressed`/`KEYCODE_BACK` dispatch for them. Still unknown: whether the Wear left-to-right swipe on Wear OS 6 is delivered as a back event to apps that target ≤ 35. The Wear Compose release notes only say "API 36+, which uses predictive back". No Wear-specific page states it.
5. **First tap in ambient mode:** does it only wake the screen, or also click? Not documented; device-dependent.
6. **Samsung gestures (double pinch, legacy wrist flicks):** support on the Watch5 Pro and availability to third-party apps are unclear. Likely neither is available.
7. **Wear OS 7 for the Watch5 Pro:** unknown. If it comes, check whether Samsung maps the one-handed-gesture framework to its own double pinch.
8. **Screen dp of the Watch5 Pro:** not verified (`adb shell wm density`). The ring-geometry numbers in R3 are formulas, not measured values.
9. **`adb shell input` rotary injection:** syntax taken from AOSP `InputShellCommand` (`input rotaryencoder scroll --axis SCROLL,<v>`, §3.9). Not run on the Watch5 Pro's Samsung build.
10. **Horologist's rotary deprecation** is shown in source annotations (`Haptics.kt`), not in a published release note we could read (the GitHub releases page has short notes only).
11. **`RotaryScrollableDefaults` docs vs. the API:** the `rotaryScrollable` parameter doc says to pass the focusRequester to `requestFocusOnHierarchyActive`, but that modifier takes no parameters. The official sample just chains both modifiers, which is what we do.
12. The Wear OS 5 "app-context-aware hardware buttons" feature page linked from the Wear OS 5 features list returns 404, so its content could not be checked.

---

## Sources

Official (Google):

- [official] Rotary input with Compose — https://developer.android.com/training/wearables/compose/rotary-input
- [official] Rotary input (Views) — https://developer.android.com/training/wearables/user-input/rotary-input (**withdrawn**: 301 to the Compose page as of 2026-12-15; quoted from the earlier version)
- [official] Physical buttons — https://developer.android.com/training/wearables/user-input/physical-buttons
- [official] Use wrist gestures on Wear — https://developer.android.com/training/wearables/user-input/wrist-gestures (**withdrawn**: 301 to the Compose rotary page as of 2026-12-15; quoted from the earlier version)
- [official] Android 16 behaviour changes (predictive back, `KEYCODE_BACK`) — https://developer.android.com/about/versions/16/behavior-changes-16
- [official] Google Play target API level requirements — https://developer.android.com/google/play/requirements/target-sdk
- [official] Reference: `ViewConfigurationCompat` — https://developer.android.com/reference/androidx/core/view/ViewConfigurationCompat
- [official] AOSP `InputShellCommand.java` (`input rotaryencoder scroll`) — https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/input/InputShellCommand.java
- [official] AOSP Wear Compose M3 `IconButtonTokens.kt` (button sizes 32/48/52/60 dp) — https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/wear/compose/compose-material3/src/main/java/androidx/wear/compose/material3/tokens/IconButtonTokens.kt
- [official] Voice input — https://developer.android.com/training/wearables/user-input/voice
- [official] Create input method editors on Wear — https://developer.android.com/training/wearables/user-input/wear-ime
- [official] One-handed gestures with Compose — https://developer.android.com/training/wearables/compose/one-handed-gestures
- [official] One-handed gestures (design) — https://developer.android.com/design/ui/wear/guides/patterns/gestures
- [official] Navigation with Compose for Wear OS — https://developer.android.com/training/wearables/compose/navigation
- [official] Navigation 3 on Wear OS — https://developer.android.com/training/wearables/compose/navigation3
- [official] Paging with Compose for Wear OS — https://developer.android.com/training/wearables/compose/pagination
- [official] Lists with Compose for Wear OS — https://developer.android.com/training/wearables/compose/lists
- [official] Exit full-screen activities on Wear (Views) — https://developer.android.com/training/wearables/views/exit
- [official] Accessibility on Wear OS — https://developer.android.com/training/wearables/accessibility
- [official] Always-on apps and system ambient mode — https://developer.android.com/training/wearables/always-on
- [official] Conserve power and battery — https://developer.android.com/training/wearables/apps/power
- [official] Principles of Wear OS development — https://developer.android.com/training/wearables/principles
- [official] Wear OS 7.1 — https://developer.android.com/training/wearables/versions/7-1
- [official] Wear OS 6 behaviour changes — https://developer.android.com/training/wearables/versions/6/changes
- [official] Wear OS 5 behaviour changes — https://developer.android.com/training/wearables/versions/5/changes
- [official] Wear OS 4 behaviour changes — https://developer.android.com/training/wearables/versions/4/changes
- [official] Design: Swipe to dismiss (M2.5) — https://developer.android.com/design/ui/wear/guides/m2-5/components/swipe-to-dismiss
- [official] Design: Navigation (M2.5) — https://developer.android.com/design/ui/wear/guides/m2-5/behaviors-and-patterns/navigation
- [official] Design: Physical buttons (M2.5) — https://developer.android.com/design/ui/wear/guides/m2-5/behaviors-and-patterns/physical-buttons
- [official] Design: Buttons (M2.5) — https://developer.android.com/design/ui/wear/guides/m2-5/components/buttons
- [official] Reference: `rotaryScrollable` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/rotary/rotaryScrollable.modifier
- [official] Reference: `RotaryScrollableDefaults` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/rotary/RotaryScrollableDefaults
- [official] Reference: `androidx.wear.compose.foundation.rotary` package — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/rotary/package-summary
- [official] Reference: `RotaryScrollEvent` — https://developer.android.com/reference/kotlin/androidx/compose/ui/input/rotary/RotaryScrollEvent
- [official] Reference: `BasicSwipeToDismissBox` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/BasicSwipeToDismissBox.composable
- [official] Reference: `SwipeToDismissBoxDefaults` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/SwipeToDismissBoxDefaults
- [official] Reference: `hierarchicalFocusGroup` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/hierarchicalFocusGroup.modifier
- [official] Reference: `requestFocusOnHierarchyActive` — https://developer.android.com/reference/kotlin/androidx/wear/compose/foundation/requestFocusOnHierarchyActive.modifier
- [official] Reference: Wear Compose M3 `IconButtonDefaults` / `ButtonDefaults` / `IconButton` — https://developer.android.com/reference/kotlin/androidx/wear/compose/material3/IconButtonDefaults
- [official] Reference: `WearableButtons` — https://developer.android.com/reference/androidx/wear/input/WearableButtons
- [official] Reference: `RemoteInputIntentHelper` — https://developer.android.com/reference/androidx/wear/input/RemoteInputIntentHelper
- [official] Reference: `KeyEvent` — https://developer.android.com/reference/android/view/KeyEvent
- [official] Reference: `ScrollFeedbackProvider` — https://developer.android.com/reference/android/view/ScrollFeedbackProvider
- [official] Reference: `HapticFeedbackType` — https://developer.android.com/reference/kotlin/androidx/compose/ui/hapticfeedback/HapticFeedbackType
- [official] Haptic feedback guide — https://developer.android.com/develop/ui/views/haptics/haptic-feedback
- [official] Sensors overview — https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview
- [official] Wear Compose release notes — https://developer.android.com/jetpack/androidx/releases/wear-compose
- [official] Wear (wear-input) release notes — https://developer.android.com/jetpack/androidx/releases/wear
- [official] Navigation 3 release notes — https://developer.android.com/jetpack/androidx/releases/navigation3

Official (Samsung):

- [official] Touch bezel is not working on Galaxy watch (models, enabling, default-off note) — https://www.samsung.com/us/support/troubleshoot/TSG10007253/
- [official] Use Water lock mode (Samsung US) — https://www.samsung.com/us/support/answer/ANS00078058
- [official] What is the Water Lock mode on Samsung Galaxy Watch? (Samsung SG) — https://www.samsung.com/sg/support/mobile-devices/what-is-the-water-lock-mode-on-samsung-galaxy-watch
- [official] Knox Manage: Turn off Water Lock mode — https://docs.samsungknox.com/admin/knox-manage/kbas/kba-1353-turn-off-water-lock-mode/
- [official] Accessibility features on your Samsung smart watch — https://www.samsung.com/us/support/answer/ANS10002952/
- [official] Learn how to navigate your Galaxy watch (Home/Back key customisation, touch bezel direction, system swipes) — https://www.samsung.com/us/support/answer/ANS10006865/
- [official] How to use TalkBack on a Galaxy Watch5 — https://www.samsung.com/ae/support/mobile-devices/how-to-use-the-talkback-feature-on-samsung-watch-5
- [official] Samsung Galaxy Watch design: bezel (Tizen era, historical) — https://developer.samsung.com/galaxy-watch/design/design-wearables/provide

Samples / library source:

- [official] Horologist `rotaryinput` directory (main) — https://github.com/google/horologist/tree/main/compose-layout/src/main/java/com/google/android/horologist/compose/rotaryinput
- [official] Horologist `Haptics.kt` (deprecations) — https://raw.githubusercontent.com/google/horologist/main/compose-layout/src/main/java/com/google/android/horologist/compose/rotaryinput/Haptics.kt
- [official] Horologist `RotaryWithPager.kt` — https://raw.githubusercontent.com/google/horologist/main/compose-layout/src/main/java/com/google/android/horologist/compose/rotaryinput/RotaryWithPager.kt
- [official] Horologist docs site — https://google.github.io/horologist/
- [official] Horologist releases — https://github.com/google/horologist/releases
- [official] Maven Central metadata, `horologist-compose-layout` (0.7.15 / 0.8.4-alpha) — https://repo1.maven.org/maven2/com/google/android/horologist/horologist-compose-layout/maven-metadata.xml

Secondary:

- [secondary] Notebookcheck, Samsung Galaxy Watch5 Pro review (buttons, touch bezel, display, gestures) — https://www.notebookcheck.net/Samsung-Galaxy-Watch5-Pro-Smartwatch-review-Simply-lasts-longer.659979.0.html
- [secondary] XDA, "Does the Samsung Galaxy Watch 5 series have a rotating bezel?" — https://www.xda-developers.com/samsung-galaxy-watch-5-rotating-bezel/
- [secondary] SamMobile, Galaxy Watch 5 / 5 Pro get One UI 8 Watch in the US (2025-12) — https://www.sammobile.com/news/galaxy-watch-5-watch-5-pro-get-one-ui-8-watch-update-in-the-us/
- [secondary] Droid Life, Galaxy Watch 5 Pro gets One UI 8 update in US (2025-12-09) — https://www.droid-life.com/2025/12/09/galaxy-watch-5-pro-gets-one-ui-8-update-in-us/
- [secondary] 9to5Google, Gemini on Wear OS (2025-07-09) — https://9to5google.com/2025/07/09/gemini-wear-os/
- [secondary] Android Authority, One UI 8 Watch / double pinch commentary — https://www.androidauthority.com/samsung-one-ui-8-watch-update-ditch-pixel-watch-3572376/
- [secondary] Samsung Community, One UI 8 Watch beta notes (double pinch customisation) — https://us.community.samsung.com/t5/Tips/1st-Beta-Software-Update-Watch6-LTE-Sep-24th/td-p/3367043
- [secondary] dev.to, "Rotary input in Wear OS with Compose" — https://dev.to/vnicius/rotary-input-in-wear-os-with-compose-1pb5
- [secondary] Android Developers (Medium), "Pew pew! Making a game with Compose Canvas on Wear OS" (rotary in a game; not readable from this environment, cited from search snippet only) — https://medium.com/androiddevelopers/pew-pew-making-a-game-with-compose-canvas-on-wear-os-9a37fa498d3
- [secondary] Kotlin Slack archive, "BackHandler does not catch backs via swiping in SwipeDismiss" — https://slack-chats.kotlinlang.org/t/15732225/backhandler-does-not-catch-backs-via-swiping-in-swipedismiss
- [secondary] Google Issue Tracker b/210205624 (SwipeDismissableNavHost back button; sign-in required, read via release notes and search summary) — https://issuetracker.google.com/issues/210205624
- [secondary] Android Central, Gboard broken on Galaxy watches with Wear OS 4 — https://www.androidcentral.com/wearables/galaxy-watch-gboard-broken
- [secondary] Samsung Community (EU), "Wrist based gesture navigation has been removed from WearOS 3" (user reports) — https://eu.community.samsung.com/t5/wearables/wrist-based-gesture-navigation-has-been-removed-from-wearos-3/td-p/3885068
- [secondary] Galaxy Watch5 Pro user manual copy (key layout, key combos; not the samsung.com original) — https://www.adorama.com/col/productManuals/SSG45LTEW5PG.pdf

---

## Verification log

Adversarial check on 2026-12-15. Official pages were re-fetched from developer.android.com, AndroidX release notes, the AOSP source, Maven Central and samsung.com. Every correction below has been made in the text above.

### Corrections

| # | What was wrong | What is right | Source |
|---|---|---|---|
| 1 | §2.1 snippet said `IconButtonDefaults.SmallButtonSize` is a "visual 40 dp" button | `SmallButtonSize` = **48 dp** (ExtraSmall 32, Default 52, Large 60). The snippet now uses `ExtraSmallButtonSize` (32 dp visual, padded to a 48 dp target by `touchTargetAwareSize`, whose `minimumTouchTarget = 48.dp`) | https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/wear/compose/compose-material3/src/main/java/androidx/wear/compose/material3/tokens/IconButtonTokens.kt ; https://developer.android.com/reference/kotlin/androidx/wear/compose/material3/IconButtonDefaults |
| 2 | §3.2, §3.3, §3.5, §3.6 cited the View "Rotary input" guide, and §4.1, §4.3, §5.3 cited "Use wrist gestures on Wear", as current [OFFICIAL] pages | Both guides are **withdrawn**. Every URL, including `/ui/rotary-input` and all `?hl=` copies, 301-redirects to "Rotary input with Compose" (last updated 2026-12-09). Quotes are now tagged [OFFICIAL — archived] with a status note, and §7 and the Sources list record the withdrawal | https://developer.android.com/training/wearables/user-input/rotary-input ; https://developer.android.com/training/wearables/user-input/wrist-gestures |
| 3 | Back-key handling did not mention the Android 16 rule | For apps **targeting API 36** on Android 16 / Wear OS 6: "`onBackPressed` is not called and `KeyEvent.KEYCODE_BACK` is not dispatched anymore". The opt-out is `android:enableOnBackInvokedCallback="false"`. Added to TL;DR 6, §4.1, §4.5, §7 and R2, and open question 4 is partly resolved | https://developer.android.com/about/versions/16/behavior-changes-16 ; https://developer.android.com/training/wearables/versions/6/changes |
| 4 | The Samsung Back key was presented as always delivering "back" | Samsung lets the user set the Back key's short press to **"Go to previous screen" or "Show recent apps"**. Home long press = Bixby or the power-off menu (Assistant if installed). Added to §1, §4.5, §4.6, R1, R2 and R6 | https://www.samsung.com/us/support/answer/ANS10006865/ |
| 5 | §5.5 said the new haptics APIs also ship in "Android 16 '26Q4' on phones" | API level 37.2 is **Android 17 QPR2**. That is the base of Wear OS 7.1, per the 7.1 page | https://developer.android.com/training/wearables/versions/7-1 |
| 6 | §5.7 water lock: "about 2 s" hold, and "the watch then runs Eject water" | No Samsung page gives a hold time. Eject water is a separate speaker-clearing feature ("Play sound"). Knox: if the Home long press is remapped, the user cannot exit and an admin reboot is needed | https://www.samsung.com/sg/support/mobile-devices/what-is-the-water-lock-mode-on-samsung-galaxy-watch ; https://www.samsung.com/us/support/answer/ANS00078058 ; https://docs.samsungknox.com/admin/knox-manage/kbas/kba-1353-turn-off-water-lock-mode/ |
| 7 | §7: `Modifier.rotary` → `rotaryScrollable` rename dated "1.4.0 betas" | Added in 1.4.0-alpha07, renamed in **1.4.0-alpha08 (2024-05-01)** | https://developer.android.com/jetpack/androidx/releases/wear-compose |
| 8 | §3.9 said the rotary-injection syntax was unknown | AOSP `InputShellCommand`: `input rotaryencoder scroll --axis SCROLL,<value>` (`rotaryencoder` is the default source for `scroll`). Still untested on the Samsung build | https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/input/InputShellCommand.java |
| 9 | §0: "1.8 alphas need compileSdk 37.2" | The compileSdk 37.2 requirement was introduced in **1.8.0-alpha04** (2026-11-18) | Wear Compose release notes |
| 10 | §2.4: the default `HorizontalPager` gesture inclusion was described without the TalkBack condition | `PagerDefaults.gestureInclusion` ignores left-edge swipes on the first page "only then when Talkback is turned off" | Wear Compose release notes (1.5.0-alpha11) |
| 11 | §5.3: one-handed-gesture adb steps did not include `get-supported-actions -readable` (the first step in the guide), the constraint reset, or the retail-build hint reset | Added | https://developer.android.com/training/wearables/compose/one-handed-gestures |
| 12 | §1 and §2.4: Samsung system swipes and the touch-bezel direction were sourced only to a review | Samsung official: "Swipe left for tiles, right for notifications, down for Quick settings, and up for apps". Touch bezel: dragging right "scrolls down", left "scrolls up". Note added that TSG10007253 does not name the Watch5 Pro | https://www.samsung.com/us/support/answer/ANS10006865/ ; https://www.samsung.com/us/support/troubleshoot/TSG10007253/ |
| 13 | Missing: burn-in edge rule for ambient, Play target-SDK floor, Horologist release dates, the "subtract one" stem-count rule | Added: ≥ 10 px from the edge when `isBurnInProtectionRequired` (§5.6, R3). Wear apps must target API 35+ from 2026-08-31 (§0). Horologist 0.7.15 = 2025-07-31 and 0.8.4-alpha = 2026-08-10 (Maven Central). Quote from the Physical buttons guide (§4.2) | https://developer.android.com/training/wearables/always-on ; https://developer.android.com/google/play/requirements/target-sdk ; Maven Central metadata ; https://developer.android.com/training/wearables/user-input/physical-buttons |
| 14 | R3: ring radius r ≈ 0.36 × width left a 48 dp target about 7 dp from the rim on a ~225 dp screen, which contradicts the doc's own "8–10 dp inside the rim" | Changed to r ≈ 0.33 × width (still [INFERENCE]; measure `wm density` on the device) | arithmetic |

### Claims confirmed (re-fetched)

- Wear Compose **1.7.2** stable (2026-11-18), **1.8.0-alpha05** (2026-12-02); 1.7.0 = 2026-09-23; 1.6.0 = 2026-03-25 (Nav3 integration, `LocalAmbientModeManager`, `warpOffset`); 1.5.0 = 2025-08-27; 1.4.0 = 2024-09-04 ("`ScalingLazyColumn` and `Picker` now support rotary input by default"); 1.3.0 = 2024-01-24 (swipe-to-dismiss moved to foundation). [release notes]
- 1.0.0-alpha14 (2022-01-12) added "a back button handler to `SwipeDismissableNavHost`" (b/210205624). 1.5.0-alpha07 (2024-12-11): `PredictiveBackHandler` on API 35+, `ScrollFeedbackProvider` rotary haptics. 1.5.0-alpha14 (2025-04-23): focus fix "for API 36+, which uses predictive back", plus the `rememberActiveFocusRequester` migration table. 1.5.0-beta01: `hierarchicalFocusGroup` rename, foundation `SwipeToReveal` deprecated. 1.5.0-alpha10: `gestureInclusion`. 1.5.0-alpha09: `LocalReduceMotion` returns Boolean. 1.5.2: `edgeSwipeToDismiss` crash fix. 1.6.0-alpha08: TLC snapping. 1.8.0-alpha04: `drawCurvedToEdge`, `screenWidthDp`, Dialog predictive back, `snapSegmentThreshold`, Split*Button semantics. 1.8.0-alpha05: system gesture names. [release notes]
- `Modifier.rotaryScrollable(behavior, focusRequester, reverseDirection = false, overscrollEffect = null)` (Added in 1.5.0). The high/low-res device wording, the official `LazyColumn` sample and the direction note all match. `RotaryScrollableDefaults.behavior(scrollableState, flingBehavior = ScrollableDefaults.flingBehavior(), hapticFeedbackEnabled = true)`. `snapBehavior` overloads for `PagerState` (default `HighSnapSensitivity`), `ScalingLazyListState` and `TransformingLazyColumnState` (default `LowSnapSensitivity`), and `(ScrollableState, RotarySnapLayoutInfoProvider)`. `LowSnapSensitivity = 0.4f`, `HighSnapSensitivity = 0.8f` (Added in 1.6.0). [reference]
- `requestFocusOnHierarchyActive()` takes no parameters, must come before the focusable element, and "shouldn't be used together with `FocusRequester.requestFocus` calls in `LaunchedEffect`". `RotaryScrollEvent.inputDeviceId` was added in Compose UI 1.6.0. [reference]
- Compose rotary page: the "three main sources" quote, built-in support inside `AppScaffold`/`ScreenScaffold`, the volume sample with `.focusRequester().focusable()`, and "overly sensitive". Paging guide: `contentPadding` warning, `HorizontalPager` rotary off by default, `VerticalPager` snap on, `maxFlingPages = 0` / `LowSnapPositionalThreshold` / `LowSnapSensitivity`. [official]
- Physical buttons guide: `wear-input:1.2.0`, `getButtonCount` includes the power button, the `onKeyDown` + `repeatCount == 0` sample. `WearableButtons` reference quotes. wear-input 1.2.0 = 2025-09-10 (`WearableRemoteInputExtender`, location constants); 1.2.0-alpha04 = 2025-07-16 (`LOC*` → `LOCATION*`, rotation); `RemoteInputIntentHelper` since 1.1.0. [official / release notes]
- `KeyEvent`: `KEYCODE_HOME` "is handled by the framework and is never delivered to applications"; `KEYCODE_STEM_PRIMARY` (264) "Main power/reset button on watch"; STEM_1..3 = 265–267; NAVIGATE_* = 260–263 with the quoted descriptions. Exit guide: the power button cannot be intercepted. [reference / official]
- Accessibility on Wear: 48 × 48 dp / 40 × 40 dp, the TalkBack 32 dp and top/bottom rules, two-finger scrolling, `PickerGroup`, `Hyphens.Auto`, complication description wording. [official]
- Haptics guide: `performHapticFeedback` needs no `VIBRATE`, `createOneshot`/`createWaveform` "strongly discourage[d]", `createPredefined` needs `VIBRATE`. `HapticFeedbackType` values and their "Added in" versions (1.8.0, `KeyboardTap` 1.9.0). [official]
- Always-on guide: Wear OS 6 + targetSdk 36 = always-on ("Global AOD"), "modern Wear OS devices support touch input during ambient sessions", `keepScreenOn` caution, `KEYCODE_SLEEP`/`KEYCODE_WAKEUP`. Wear OS 6 changes: the previous top activity stays "resumed" in ambient. Wear OS 5: `setSystemGestureExclusionRects()`. Wear OS 4: root launcher activity is moved to the background. [official]
- Wear OS 7.1 = Android 17 QPR2, API 37.2, released 2026-12-02, no target-SDK breaking changes, one-handed gestures in the emulator, tray "Clear all", `VibrationEffect.Builder`/`Envelope`/`Event`/`Preset`, `MultisensoryManager`. One-handed gestures: Wear OS 7 / API 37, Pixel Watch 3+, the library no-ops elsewhere, no dispatch in ambient or with the screen off, the API names as listed, and the adb commands. Design guide: "Never hide a gesture-only action", "one-and-done", Dismiss "never be mapped to arbitrary actions", a third assistant gesture type. [official]
- Design M2.5: 50 % / quick-swipe thresholds, 20 % edge reservation, left-to-right primary close, OS buttons and multifunction rules, 500 ms press-and-hold. [official]
- Voice page: microphone on every device, `ACTION_RECOGNIZE_SPEECH`, Voice Actions/App Actions China-only. IME page: chooser options and single-line RemoteInput. [official]
- Wear Nav3 guide snippet (`rememberSwipeDismissableSceneStrategy<NavKey>()`, `sceneStrategies = listOf(strategy)`, navigation3 `1.3.0-alpha06`); Navigation 3 stable is 1.2.2. [official / release notes]
- Horologist `Haptics.kt` on `main`: `RotaryHapticHandler`, `rememberRotaryHapticHandler`, `RotaryHapticFeedback`, `rememberDisabledHaptic` etc. are `@Deprecated("Replaced by wear compose")`, and it contains a private `GalaxyWatchHapticFeedback`. Versions 0.8.4-alpha / 0.7.15 confirmed on Maven Central. [sample]
- Samsung: touch bezel may be off by default; Settings > General > Touch bezel. Water lock is auto-enabled for swim workouts and exited by holding Home. Watch5/5 Pro got One UI 8 Watch (Wear OS 6) in the US from early December 2025 (build R925USQU1DYK4, per Droid-Life/SamMobile [secondary]). [official / secondary]

### Still unverified (unchanged, see "Open questions")

Touch-bezel event path and per-detent magnitude on real hardware; `KEYCODE_STEM_*` reporting on the Watch5 Pro; whether the first tap in ambient activates a control; Samsung double-pinch availability to third-party apps; whether the Watch5 Pro will get Wear OS 7; the screen's dp density; secondary-only sources (Notebookcheck, XDA, Kotlin Slack, dev.to, Medium "Pew pew", the Samsung forum Action-button report).
