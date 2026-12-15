# Architecture proposal: retro virtual pet for Wear OS + Android

> **Status:** proposal (simplified revision), 2026-12-15. It builds on `research/10-implementation-spec.md` (the pet simulation, "spec 10") and `research/20–25` (Wear OS platform facts). Section references like "23 §7" point to those files. §10 lists what changed from the previous revision and why.

## 1. Goals and what each one really needs

| Goal | What it needs — and nothing more |
|---|---|
| Easy to add **pets and evolutions** | A species is **one entry in a Kotlin table** (parameters, sprites, evolution rows). No engine code changes. |
| Easy to add **games** | A game is **one class** behind a small `MiniGame` interface, added to a list. It draws on the same 32×16 LCD and never touches pet state. |
| Easy to add **activities** (feed, clean, medicine, new ones) | An activity is **one class** behind an `Activity` interface, added to a list. The menu is built from that list. |
| **Networking later** (Bluetooth, Wi-Fi, Data Layer, server) | Three habits kept from day one: every change is a serialisable **`Action`**, the whole pet is one serialisable **`PetState`** snapshot, and the engine is **pure**. No networking code exists until it is needed (§7). |
| Runs on a **watch** that kills apps aggressively | Nothing runs in the background. Every entry point loads the state, **catches up** on elapsed time, saves, and schedules **one** wake-up (23 §7). |
| Same game on **phone and watch** | All rules live in one **pure-Kotlin module**. All Android code that both apps need lives in one **shared Android library**. The two app modules are thin. |
| **Faithful, testable** simulation | The engine is a direct port of spec 10's per-minute handler and event scheduler, tested on the JVM against spec 10's conformance vectors. |

The style is Google's layered architecture with unidirectional data flow (21 §4), with the domain layer made pure Kotlin. The rule for abstractions is: **an interface exists only where there are already several implementations** (species, activities, games). Everything else is a concrete class until a second implementation appears.

---

## 2. The big picture

```mermaid
flowchart TB
    subgraph WEAR[":wear — Wear OS app (thin)"]
        direction LR
        W_UI["Compose for Wear screens<br/>ambient mode, rotary, back = C"]
        W_SURF["Tile · Complication<br/>Alarm receiver · Boot receiver"]
    end

    subgraph MOB[":mobile — Android phone app (thin)"]
        direction LR
        M_UI["Compose phone screens"]
        M_SURF["Alarm receiver<br/>Home-screen widget (optional)"]
    end

    subgraph SHARED[":shared — Android library used by both apps"]
        VM["PetViewModel<br/>UiState via StateFlow"]
        LCDV["LcdScreen<br/>LcdFrame to Compose Canvas or Bitmap"]
        STORE["PetStore<br/>refresh() and submit(Action)<br/>the only way to read or change the pet"]
        DS[("DataStore<br/>one PetState snapshot + settings")]
        ALARM["CallAlarm + notification<br/>one AlarmManager wake-up"]
        SYNC["PetSync — added later<br/>Wearable Data Layer"]
    end

    subgraph CORE[":core — pure Kotlin, no Android"]
        ENGINE["PetEngine<br/>advanceTo · apply · nextCallAt"]
        MODEL["PetState · Action · PetEvent<br/>serialisable values"]
        CONTENT["Content — plain Kotlin lists<br/>species and evolutions · activities · games"]
        LCDF["LCD renderer<br/>state and sprites to a 32×16 LcdFrame"]
    end

    W_UI --> VM
    M_UI --> VM
    W_UI --> LCDV
    M_UI --> LCDV
    W_SURF --> STORE
    M_SURF --> STORE
    W_SURF --> LCDV
    VM --> STORE
    VM --> LCDF
    STORE --> DS
    STORE --> ALARM
    STORE --> ENGINE
    ENGINE --> MODEL
    ENGINE --> CONTENT
    LCDF --> CONTENT
    SYNC -. "remote Actions (later)" .-> STORE
    STORE -. "snapshots (later)" .-> SYNC
```

**Dependency rule:** `:wear` and `:mobile` depend on `:shared`; `:shared` depends on `:core`; **`:core` depends on nothing** except the Kotlin stdlib and kotlinx.serialization.

---

## 3. Gradle modules: four

```
:core      Pure Kotlin/JVM. Packages:
             model    PetState, Action, PetEvent, SlotParams
             engine   PetEngine: minute tick, scheduler, catch-up (spec 10 §3)
             content  Species tables, evolution rows, activities, games, the Content lists
             lcd      Sprites + frame composition → LcdFrame (spec 10 §9.1)
           Tests (same module): conformance vectors, content validation, game tests

:shared    Android library. PetStore (DataStore), CallAlarm + notifications, PetViewModel,
           LcdScreen composable and LcdFrame → Bitmap (for tiles). Later: PetSync.
           Uses only Compose foundation/ui, so it works under both Wear and phone Material.

:wear      Activity, Wear screens and navigation, Tile, Complication, ambient handling, receivers
:mobile    Phone screens, receivers, optional widget
```

Packages give the internal structure; Gradle modules are added only when one of them pays for itself (build time, or a dependency that must be kept out of the watch APK). This is the layout of 21 §3 with `engine`+`model` merged into `:core` and `data`+`sync` merged into `:shared`.

`:core` runs on the JVM in milliseconds and could become a Kotlin Multiplatform module later without redesign.

---

## 4. Extension points: three interfaces and one list file

```kotlin
// :core — content/Content.kt   ← the one file you touch to add something
val gameContent = Content(
    species    = ClassicSpecies.all,                     // + ForestSpecies.all
    activities = listOf(Meal, Snack, Lights, Medicine, Flush, Discipline),
    games      = listOf(LeftRight),                      // + HigherLower
)
```

```mermaid
classDiagram
    direction LR
    class Content {
        +species: List~Species~
        +activities: List~Activity~
        +games: List~MiniGame~
    }
    class Species {
        +id: String
        +stage: Stage
        +params: SlotParams
        +sprites: SpriteSet
        +evolvesTo: List~Evolution~
    }
    class Evolution {
        +to: String
        +minCareMistakes: Int
        +minDisciplineMistakes: Int
        +extra(pet): Boolean
    }
    class Activity {
        <<interface>>
        +id: String
        +menu: MenuEntry
        +perform(pet): Step
    }
    class MiniGame {
        <<interface>>
        +id: String
        +start(pet): G
        +onButton(g, button): G
        +onTick(g): G
        +frame(g): LcdFrame
        +result(g): GameResult
        +reward(pet, result): PetState
    }
    class PetEngine {
        +advanceTo(state, now): Step
        +apply(state, action, now): Step
        +nextCallAt(state, now): Long
    }
    Content o-- Species
    Content o-- Activity
    Content o-- MiniGame
    Species o-- Evolution
    PetEngine ..> Content : looks up by id
```

IDs are stable strings with a pack prefix (`classic:child`, `forest:mossling`). They are what gets saved and, later, sent over the network, so they must never be renamed.

### 4.1 Adding a pet or an evolution: one table entry

```kotlin
val Mossling = Species(
    id = "forest:mossling", stage = Stage.CHILD,
    params = SlotParams(wakeHour = 9, sleepHour = 20, hungerInterval = 50, happyInterval = 60, /* … spec 10 §4.2 */),
    sprites = ForestSprites.mossling,
    evolvesTo = listOf(                                   // scanned top to bottom, first match wins
        Evolution(to = "forest:mudlump",   minCareMistakes = 3),
        Evolution(to = "forest:nightling", extra = { it.gamesWon >= 10 }),   // any new kind of condition
        Evolution(to = "forest:thornback"),               // fallback row
    ),
)
```

- This is spec 10 §5.2's growth chart (rows scanned worst → best on care and discipline mistakes), generalised with an optional `extra` predicate. A new kind of condition is a lambda, not a registered type.
- Timing constants are `SlotParams` per species (spec 10 §4.2). The pet keeps a **live copy** in its state, as the spec's persistence rule requires.
- Cross-pack evolutions need no mechanism: a row's `to` may name any species id.
- Sprites are 1-bit PNG sheets converted at build time to packed row bit-masks (spec 10 §9.6).

### 4.2 Adding an activity: one class

```kotlin
object Snack : Activity {
    override val id = "classic:snack"
    override val menu = MenuEntry(icon = Icon.FOOD, group = "food", order = 1)
    override fun perform(pet: PetState): Step =           // spec 10 §6.5: never refused (sketch: omits the sickness-counter −1 and call clearing)
        Step(pet.copy(happy = minOf(15, pet.happy + 4), weight = pet.weight + 2, lastFedSnack = true),
             events = listOf(PetEvent.Animation("eat-snack")))
}
```

- `perform` is a pure function. A refusal is just a `Step` with a `PetEvent.Refused` (and, where the firmware does so, a small state change).
- The care menu on watch and phone is **generated from `gameContent.activities`** (`MenuEntry` gives icon, grouping and order), so a new activity appears on both without UI work.

### 4.3 Adding a game: one class, no UI module

A game is a pure state machine that **draws its own `LcdFrame`s** and takes the toy's logical buttons (A, B, C) as input — exactly like the original, where games ran on the same 32×16 display (spec 10 §7).

- One generic `GameScreen` in each app shows the LCD and maps touch to buttons (two large tap zones = A/B, system back = C; 24 R2). A new game needs **no Compose code**.
- When the game ends, the ViewModel submits `Action.GameFinished(gameId, result)`. The engine calls that game's `reward(pet, result)` (P1: weight −1, and happy +4 at ≥ 3 wins; spec 10 §7.1).
- The game reads the pet's `rng` counter and game threshold at `start`, so vector V11 (spec 10 §12.1) is a plain unit test.
- If a future game truly needs custom touch UI, the app can keep an optional `Map<gameId, Composable>` override next to the generic screen. Not built until needed.

### 4.4 Adding a mechanic: edit the engine

The per-minute handler and scheduler have a **fixed order** that spec 10 §0 says must not be rearranged. So a new mechanic (a "loneliness" stat, weather) is a normal code change: add a field with a default value to `PetState`, add lines to the engine, and let the conformance vectors prove that classic behaviour is unchanged. There is deliberately no rule-plugin pipeline.

---

## 5. The core engine

```kotlin
@Serializable
data class PetState(
    val schemaVersion: Int,
    val species: String,                 // "classic:child"
    val params: SlotParams,              // live copy (spec 10 §4.2)
    /* stats, countdowns, call counters, pending event slot, rng, clock offset: spec 10 §2 */
    val lastProcessedEpochMs: Long,
)

@Serializable
sealed interface Action {
    val id: String                       // UUID; makes re-delivery harmless
    data class Do(override val id: String, val activity: String) : Action
    data class GameFinished(override val id: String, val game: String, val result: GameResult) : Action
    data class SetClock(override val id: String, val minuteOfDay: Int) : Action
    data class NewEgg(override val id: String) : Action
    // Deliberately few: a new feature is usually a new Activity, not a new Action.
}

data class Step(val state: PetState, val events: List<PetEvent>)

class PetEngine(private val content: Content) {
    fun advanceTo(state: PetState, now: Long): Step              // catch-up, minute by minute (spec 10 §3.6)
    fun apply(state: PetState, action: Action, now: Long): Step  // advanceTo(now), then the action
    fun nextCallAt(state: PetState, now: Long): Long?            // forward-simulate a copy, no input
}
```

- **Faithful.** `advanceTo` is spec 10's `catchUp`: per elapsed minute, the per-minute update (§3.2) and then the single-slot event scheduler until quiescent (§3.3, §3.6). The live foreground loop calls the same function.
- **Deterministic.** Time enters only through the `now` argument. Randomness is the spec's 4-bit `rng` counter, stored in the state. There is no `Clock` or `Random` interface to fake: tests pass numbers.
- **Catch-up.** Split invariance (`advanceTo(a)` then `advanceTo(b)` equals `advanceTo(b)`, vector V15) is what makes "catch up at every entry point" safe.
- **One wake-up.** `nextCallAt` finds the next attention call by simulating a copy forward without input (spec 10 §3.6, 23 §7.3). The same trick produces the tile's timeline (23 §7.4).
- **Events out.** `PetEvent`s (Called, Evolved, Died, Refused, Animation, Sound) are returned, never performed. The caller decides: the UI animates them, the alarm receiver turns `Called` into a notification.

---

## 6. Runtime: one store, one flow for every entry point

```kotlin
// :shared
class PetStore(private val data: DataStore<PetState>, private val engine: PetEngine, private val alarm: CallAlarm) {
    val pet: Flow<PetState> = data.data
    suspend fun refresh(): Step = change { engine.advanceTo(it, now()) }
    suspend fun submit(action: Action): Step = change { engine.apply(it, action, now()) }
    // change { } = data.updateData (atomic: one writer at a time) + alarm.schedule(engine.nextCallAt(...))
}
```

`PetStore` is a concrete class created once per process in the `Application` (a hand-written `AppGraph` object; no DI framework yet). The Activity, Tile, Complication and receivers all use that one instance, and `DataStore.updateData` serialises their writes (23 §7.4).

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant UI as Screen (watch or phone)
    participant VM as PetViewModel
    participant S as PetStore
    participant E as PetEngine (pure)
    participant D as DataStore
    participant A as CallAlarm

    Note over UI,A: Any entry point — app, tile, complication, alarm — no background process exists
    UI->>VM: screen opened
    VM->>S: refresh()
    S->>D: load snapshot
    S->>E: advanceTo(state, now)
    E-->>S: Step(state, events)
    S->>D: save snapshot
    S->>E: nextCallAt(state, now)
    S->>A: schedule the one wake-up
    S-->>VM: state + events
    VM-->>UI: UiState (LcdFrame, menu from Content)

    U->>UI: tap Food, then Snack
    UI->>VM: onActivity("classic:snack")
    VM->>S: submit(Action.Do)
    S->>E: apply(state, action, now)
    E-->>S: Step(state, events)
    S->>D: save snapshot
    S->>A: reschedule
    S-->>VM: state + events
    VM-->>UI: play animation, haptic
```

| Entry point | What it does |
|---|---|
| Activity visible | `refresh()`, then again at each minute rollover while visible. Animation only while interactive; one static frame per ambient tick (23 §4, §7.2). |
| Tile / Complication | `refresh()`, then a forward-simulated timeline; request an update after each player action (23 §7.4). |
| Alarm receiver | `refresh()`, post the "call" notification for a `Called` event. The store has already scheduled the next alarm. |
| Boot receiver | `refresh()` (which reschedules the alarm). |

The wake-up is an exact alarm when the user has granted `SCHEDULE_EXACT_ALARM`, otherwise an inexact `setAndAllowWhileIdle` alarm (23 §5.3, §7.3).

---

## 7. Networking: nothing built now, three seams kept open

No networking module, interface or service exists in the first version. What exists instead are three properties that every later networking feature needs, and that are free today:

| Seam (already there) | What it becomes later |
|---|---|
| **`Action` is a serialisable value with a UUID, and `PetStore.submit` is the only way to change the pet.** | A command from the phone, a friend's watch or a server is decoded into an `Action` and submitted exactly like a button press. The store keeps the last N applied ids, so a re-delivered action is ignored. |
| **`PetState` is one serialisable, versioned snapshot.** | It is the sync payload: a Data Layer DataItem, a BLE characteristic value, or an HTTP body. A few hundred bytes. |
| **`PetEngine` is pure and shared.** | The phone runs the same engine on the last snapshot to show the pet "now" without per-minute traffic (23 §7.6, 25 §8.1). Games being pure button-driven state machines makes 2-player lockstep possible by exchanging button inputs only. |

### 7.1 First step when wanted: watch ↔ own phone (Data Layer)

One class, `PetSync`, is added to `:shared`, plus a `WearableListenerService` in `:wear`. It implements the design of 25 §8 as written:

```mermaid
flowchart LR
    subgraph WATCH["Watch — simulates the pet"]
        WS["PetStore"]
    end
    subgraph PHONE["Phone — viewer and remote control"]
        PV["Last snapshot<br/>+ PetEngine projection"]
    end
    WS -- "/pet/state — PetState snapshot, on meaningful change" --> PV
    PV -- "/pet/cmd/uuid — one Action, with expiry" --> WS
    WS -- "/pet/cmdack — applied ids" --> PV
    PV -- "/pet/settings" --> WS
```

- **Exactly one device simulates a given pet.** The watch does; the phone shows the snapshot projected forward and sends `Action`s. There is nothing to merge, so no command log, sequence numbers or prediction-and-correction are needed.
- Until this exists, the phone app simply runs the same game on its own local pet. That is also its behaviour when no watch is paired.
- Moving a pet between devices later is "send the snapshot, then the sender stops simulating". It is not designed in detail here.

### 7.2 Later: other devices (BLE, Wi-Fi LAN, server)

When the first peer feature is built (a visit, a gift, a 2-player game), write it directly against that one transport. **Extract a `PeerLink` interface (send bytes, receive bytes, discover) when the second transport arrives**, with two real implementations to shape it. A handshake that exchanges app version and known content ids belongs to that step; stable string ids already make it possible.

| Transport | Use | Notes |
|---|---|---|
| **Wearable Data Layer** | Watch ↔ the user's own phone | The only official watch–phone channel. Needs the same applicationId and signing key (25 §2). |
| **BLE (GATT)** | Nearby devices | Works on Wear OS and phones; needs Bluetooth runtime permissions. Low bandwidth suits `Action`s and button inputs. |
| **Wi-Fi LAN** | Devices on the same network | Higher bandwidth, costlier on watch battery (23 §5.7). |
| **Server** | Friends far away | Needs a backend and accounts; keep it last. |
| *Nearby Connections* | *Possible alternative to BLE + Wi-Fi* | **Not covered by our research; its Wear OS support must be verified first.** |

---

## 8. Platform specifics (watch vs phone)

| Concern | Watch (`:wear`) | Phone (`:mobile`) |
|---|---|---|
| UI | Compose for Wear M3, single Activity, Navigation 3, ambient-aware LCD (no animation in ambient; 23 §4) | Compose M3, larger LCD, pet book, settings |
| Glanceable | Tile (ProtoLayout + LCD bitmap) and Complication, both through `PetStore` | Optional home-screen widget |
| Input | Tap-first, rotary optional, `BackHandler` = C (24 R1–R2) | Touch |
| Wake-ups | `CallAlarm` from `:shared` | Same class |
| Role | Standalone; simulates the pet (25 §1, §8) | Standalone game today; viewer and remote for the watch pet once `PetSync` exists |

---

## 9. Testing and build order

**Tests** (all but the last run on the JVM inside `:core`):

- **Conformance:** spec 10 §12.1 vectors V1–V17 against `PetEngine`, passing `now` values directly.
- **Content validation:** one test walks `gameContent`: ids unique, every evolution target exists, every non-final species has a fallback row, every sprite is present.
- **Games:** inject `rng`, feed button presses, assert frames and `GameResult`.
- **LCD golden frames:** compare `LcdFrame`s as text, no emulator needed.
- **UI:** Roborazzi screenshots of the Wear screens (22 §5).

**Build order:**

1. `:core` with the classic species, activities and the Left/Right game; all vectors green.
2. `:shared` + `:wear`: store, LCD, care menu, game screen. Ship standalone.
3. Tile, complication, alarm and notification.
4. `:mobile` running the same game (proves the sharing).
5. More species, activities and games: each is a table entry or a class plus one list line.
6. `PetSync` over the Data Layer (§7.1); then peer features (§7.2).

---

## 10. What was simplified and why

Module count: **about 27** in the previous revision (22 entries in its module list, more once every activity and game had its own module, and growing with each addition) → **4**, and it stays 4 as content grows.

| Before | Now | How the functionality is still covered |
|---|---|---|
| `:core:model`, `:core:api`, `:core:engine`, `:core:testing` | One `:core` module with packages; tests in its test source set | Same code, same JVM tests. Packages can be split into modules later without changing any class. |
| One Gradle module per content pack, activity and game, plus `:game:<name>:ui` | Table entries and classes inside `:core`; one generic `GameScreen` | Adding content is still additive: one entry or class plus one line in `Content.kt`. Games draw on the LCD like the original, so they need no UI module. Optional per-game UI override if ever needed (§4.3). |
| `Plugin` / `Registrar` / `PluginRegistry`, Hilt multibinding, `requires` ordering | Three plain Kotlin lists in `Content` | A list *is* a registry. The compiler checks references; a unit test checks ids and evolution targets. |
| JSON content packs, a loader, a `ConditionType` registry referenced by string | Kotlin `Species` tables; conditions are a lambda on the evolution row | Same data-driven evolution graph (spec 10 §5.2), with no parser and compile-time checking. If packs must become downloadable data, make the tables `@Serializable` and replace the lambda with a small sealed `Condition` set; the engine does not change. |
| `TickRule` pipeline with `order`, plugin state in `PetState.ext`, `StateMigration` | The engine is a direct port of spec 10 §3; new mechanics are new fields with defaults plus engine lines | Fidelity is safer (the spec's order is fixed). `schemaVersion` plus default values handle additive changes. |
| `Transition` with `nextWakeAt`; ports `Clock`, `RandomSource`, `PetRepository`, `WakeScheduler`, `Notifier`, `FeedbackPlayer` | `Step(state, events)`; `now` is a parameter; `rng` lives in the state; `PetStore` and `CallAlarm` are concrete classes | Determinism and testability are unchanged (arguably better: nothing to fake). An interface can be extracted from a concrete class the day a second implementation exists. |
| Room snapshot + append-only command log + DataStore settings | DataStore only: one snapshot, settings | Exactly one device simulates a pet, so there is nothing to replay or merge. Idempotent remote actions need only a short list of applied ids (25 §8.1). |
| Owner / replica replication, replica prediction and correction, `seq`, `origin`, `TransferOwnership` | Watch simulates; phone projects the last snapshot with the shared engine | This is the design 25 §8 recommends. Pet hand-off later = send the snapshot. |
| `:net:protocol`, `:net:api`, `:net:datalayer`, `:net:ble`, `:net:lan`, `:net:cloud`, `:feature:sync`, `:feature:social`, `TransportRouter`, `Envelope`, `MessageHandler` | Nothing now; three seams (§7). Later: one `PetSync` class, then a `PeerLink` interface when a second transport exists | **Migration path:** (1) add `PetSync` in `:shared` — the store, actions and snapshot are untouched; (2) build the first peer feature on one transport; (3) extract `PeerLink` and move networking to its own module if `:shared` grows. No step rewrites the engine, content or UI. |
| Game `seed + inputs` replay for anti-cheat | Dropped | Speculative. Games remain pure state machines, so replay or lockstep can be added without changing them. |
| `:data`, `:ui:lcd`, `:ui:design` | One `:shared` Android library | Both apps need all three; there is no consumer that wants only one. |
| Hilt | A hand-written `AppGraph` | A handful of singletons. Hilt (21 §4) can be introduced later without touching `:core`. |

**Kept on purpose:**

- **Pure, deterministic engine with catch-up and a single wake-up** — required by 23 §7 and by the conformance tests.
- **`Action` as a serialisable value with an id, and a single `submit` entry point** — the cheapest possible networking seam; removing it would force a rewrite later.
- **One serialisable, versioned `PetState`** — needed for persistence anyway, and it is the sync payload.
- **`Activity` and `MiniGame` interfaces** — each already has several implementations, and they are what makes additions one-class changes.
- **Data-driven species and evolution rows, stable string ids** — required by spec 10 §0 ("data-drive everything per character") and by any future peer that must name a species.
- **Pure-Kotlin core + shared Android library + two thin apps** — the minimum that shares logic between watch and phone.

## 11. Decisions to revisit

- **Content is compiled in.** Adding a pet needs an app update. See §10 for the path to downloadable data packs.
- **Single `:core` module.** Layering inside it (engine must not depend on a specific species or game) is by convention and review, not enforced by Gradle. Split it if that discipline slips or build times grow.
- **DataStore instead of Room.** There is no queryable history. A pet book needs only a small "species seen" set in the saved data; add Room if real history is wanted.
- **Generic game screen.** Games are limited to the LCD and three buttons until the override in §4.3 is built.
- **No DI framework.** Fine at this size; reconsider when the object graph grows.
- **Wire format.** Pick one kotlinx.serialization format (ProtoBuf or CBOR) for both disk and wire when `PetSync` is built, and keep `schemaVersion` from day one.
