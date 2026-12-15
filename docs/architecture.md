# Architecture proposal: retro virtual pet for Wear OS + Android

> **Status:** proposal, 2026-12-15. It builds on `research/10-implementation-spec.md` (the pet simulation) and `research/20–25` (Wear OS platform facts). Section references like "23 §7" point to those files.

## 1. Goals and the design forces behind them

| Goal | What it forces |
|---|---|
| Easy to add **pets and evolutions** | Pets are **data** (content packs: JSON + sprites). Evolutions are a **graph with conditions**, not `when` branches in code. |
| Easy to add **games** | A game is a **plugin module** behind a small `MiniGame` interface. It never touches pet state; it returns a `GameResult`. |
| Easy to add **activities** (feed, clean, medicine, new ones) | An activity is a **plugin** behind a `CareActivity` interface, registered in a registry that also drives the menu. |
| Easy to add **rules/mechanics** | The per-minute simulation is an **ordered pipeline of `TickRule`s**, mirroring the original firmware's per-minute handler and scheduler (spec 10 §2–3). |
| **Networking later**, over Bluetooth or Wi-Fi | Every state change is a serialisable **`Command`** applied by a **deterministic engine**. A command from the UI, the phone or a friend's watch goes through the same path. Transports sit behind one `Transport` interface. |
| Runs on a **watch** that kills apps aggressively | The engine is a **pure function of (state, time, commands)**. Nothing runs in the background: every entry point (app, tile, complication, alarm) loads, **catches up**, saves and schedules one wake-up (23 §7). |
| Same game on **phone and watch** | All logic lives in **pure-Kotlin core modules** shared by both app shells. The shells hold only UI and platform adapters. |

The style is **hexagonal (ports and adapters) plus a plugin registry, with unidirectional data flow (UDF) in the UI**. This is Google's recommended layered architecture (21 §4), with the domain layer made pure Kotlin and extensible.

---

## 2. The big picture

```mermaid
flowchart TB
    subgraph APPS["App shells (thin, Android-specific)"]
        direction LR
        subgraph WEAR[":wear:app  (Wear OS)"]
            W_UI["Compose for Wear screens<br/>(LCD view, menus, games)"]
            W_SURF["Tile · Complication<br/>Ongoing notification"]
        end
        subgraph MOB[":mobile:app  (Android phone)"]
            M_UI["Compose phone screens<br/>(LCD view, pet book, settings)"]
            M_SURF["Home-screen widget<br/>Notifications"]
        end
    end

    subgraph PRES["Presentation (shared)"]
        VM["ViewModels — UDF<br/>UiState via StateFlow, user intents → Commands"]
        LCD[":ui:lcd — 32×16 framebuffer renderer<br/>(Compose Canvas + bitmap for tiles)"]
        GUI["Game renderers<br/>(one per MiniGame)"]
    end

    subgraph CORE["Domain core — pure Kotlin, no Android deps"]
        CMDBUS["Command gateway<br/>local UI · companion · network peers"]
        ENGINE["PetEngine<br/>apply(state, Command) / advanceTo(state, now)<br/>→ Transition(state, events, nextWakeAt)"]
        RULES["Tick-rule pipeline<br/>hunger · happy · poop · sickness ·<br/>sleep · evolution · death (ordered)"]
        REG["Plugin registry<br/>species · evolution graph · conditions ·<br/>activities · games · rules · message handlers"]
        PORTS["Ports (interfaces)<br/>Clock · RandomSource · PetRepository ·<br/>WakeScheduler · Notifier · FeedbackPlayer · Transport"]
    end

    subgraph PLUG["Plugins (one Gradle module each — add, don't modify)"]
        direction LR
        P_CONTENT[":content:classic<br/>:content:pack-…<br/>species JSON + sprites + evolutions"]
        P_ACT[":activity:feed · clean ·<br/>medicine · discipline · lights · …"]
        P_GAME[":game:left-right<br/>:game:higher-lower · …"]
    end

    subgraph DATA["Data"]
        REPO["PetRepository impl<br/>catch-up on every read"]
        STORE[("Room: snapshot + command log<br/>DataStore: settings")]
    end

    subgraph NET["Networking (optional, layered)"]
        SYNC["SyncService<br/>owner ↔ replica, ownership hand-off"]
        SOCIAL["SocialService (future)<br/>visits · gifts · 2-player games"]
        PROTO[":net:protocol<br/>Envelope · versioned messages · codec · handshake"]
        TAPI[":net:api — Transport / PeerSession / Discovery"]
        subgraph TR["Transport adapters"]
            direction LR
            T_DL["Wearable Data Layer<br/>(watch ↔ own phone)"]
            T_BLE["BLE GATT<br/>(device ↔ device nearby)"]
            T_LAN["Wi-Fi LAN<br/>(NSD + sockets)"]
            T_CLOUD["Cloud relay<br/>(HTTPS / WebSocket)"]
        end
    end

    subgraph ADAPT["Platform adapters (in app shells)"]
        direction LR
        A_WAKE["AlarmManager / WorkManager<br/>→ WakeScheduler"]
        A_NOTIF["Notifications · haptics · sound<br/>→ Notifier / FeedbackPlayer"]
        A_CLOCK["System clock → Clock"]
    end

    W_UI --> VM
    M_UI --> VM
    W_SURF --> REPO
    M_SURF --> REPO
    VM --> LCD
    VM --> GUI
    VM -- "Commands" --> CMDBUS
    VM -- "observe state" --> REPO
    CMDBUS --> ENGINE
    ENGINE --> RULES
    ENGINE --> REG
    RULES --> REG
    ENGINE -. "uses" .-> PORTS
    P_CONTENT -- "register()" --> REG
    P_ACT -- "register()" --> REG
    P_GAME -- "register()" --> REG
    P_GAME -. "renderer" .-> GUI
    REPO --> ENGINE
    REPO --> STORE
    REPO -. "implements" .-> PORTS
    ADAPT -. "implement" .-> PORTS
    SYNC -- "remote Commands" --> CMDBUS
    SOCIAL -- "remote Commands" --> CMDBUS
    REPO -- "state changes" --> SYNC
    SYNC --> PROTO
    SOCIAL --> PROTO
    PROTO --> TAPI
    TAPI --> T_DL
    TAPI --> T_BLE
    TAPI --> T_LAN
    TAPI --> T_CLOUD
```

**Dependency rule:** arrows point inward. App shells depend on presentation, data, net and plugins. All of those depend on the core. **The core depends on nothing** (Kotlin stdlib, coroutines and kotlinx.serialization only). Plugins depend only on `:core:api`, never on each other or on Android, except game *renderers* (see §4.3).

---

## 3. Gradle modules

```
:core:model          Pure data: PetState, Command, DomainEvent, ContentId, Stage, Stats…
:core:api            Extension interfaces: Plugin, Registrar, CareActivity, MiniGame, TickRule,
                     ConditionType, MessageHandler; and the ports (Clock, RandomSource, …)
:core:engine         PetEngine, rule pipeline, scheduler, catch-up, evolution resolver, registry impl
:core:testing        Fakes (FakeClock, SeededRandom, InMemoryRepo, LoopbackTransport) + conformance vectors

:content:classic     The P1-style rule set and species (our own names/art), as JSON + PNG
:content:<pack>      Each additional pet pack
:activity:<name>     feed, clean, medicine, discipline, lights, … (one module each, or one "care" bundle)
:game:<name>         left-right, higher-lower, … logic (pure Kotlin)
:game:<name>:ui      Compose renderer for that game (Android library module)

:data                Room + DataStore implementation of PetRepository and the command log
:ui:lcd              Shared LCD framebuffer → Compose Canvas / Bitmap (also used by tiles)
:ui:design           Theme, icons, shared Compose pieces (phone + watch variants)

:net:protocol        Envelope, message catalogue, versioning, codec (kotlinx.serialization + CBOR/ProtoBuf)
:net:api             Transport, PeerSession, Discovery, TransportCapabilities
:net:datalayer       Wearable Data Layer adapter (watch ↔ paired phone; 25 §2)
:net:ble             BLE GATT adapter (nearby devices, watch ↔ watch)       — later
:net:lan             Wi-Fi LAN adapter (NSD discovery + TCP/WebSocket)       — later
:net:cloud           Server relay adapter                                    — later
:feature:sync        SyncService (owner/replica replication of a pet)
:feature:social      Visits, gifts, 2-player games                           — later

:wear:app            Activity, Tile, Complication, ambient handling, Android adapters
:mobile:app          Phone UI, widget, Android adapters
```

The `:core:*`, `:content:*`, `:activity:*`, `:game:<name>` and `:net:protocol` modules are **plain Kotlin/JVM modules**. They can be unit-tested on the JVM in milliseconds, and they could later become Kotlin Multiplatform modules (for an iOS or desktop build) without being redesigned.

---

## 4. Extension points

There is a single plugin contract. Every module that adds something exposes one `Plugin` object:

```kotlin
// :core:api
interface Plugin {
    val id: String                                   // "game.left-right"
    val requires: Set<String> get() = emptySet()     // other plugin ids it builds on
    fun register(r: Registrar)
}

interface Registrar {
    fun species(def: SpeciesDef)
    fun evolutionEdges(edges: List<EvolutionEdge>)
    fun condition(type: ConditionType)               // new kinds of evolution/unlock conditions
    fun activity(a: CareActivity)
    fun game(g: MiniGame<*, *>)
    fun tickRule(rule: TickRule)
    fun messageHandler(h: MessageHandler)            // networking features
    fun migration(m: StateMigration)                 // for plugin-owned state
}
```

The app shells collect plugins with a Hilt multibinding (`@IntoSet Plugin`). Adding a feature therefore means **adding a module and one binding line**. No existing code changes.

```mermaid
classDiagram
    direction LR
    class Plugin {
        <<interface>>
        +id: String
        +register(r: Registrar)
    }
    class Registrar {
        <<interface>>
        +species(SpeciesDef)
        +evolutionEdges(List~EvolutionEdge~)
        +condition(ConditionType)
        +activity(CareActivity)
        +game(MiniGame)
        +tickRule(TickRule)
        +messageHandler(MessageHandler)
    }
    class SpeciesDef {
        +id: ContentId
        +stage: Stage
        +params: SpeciesParams
        +sprites: SpriteSheetRef
    }
    class EvolutionEdge {
        +from: ContentId
        +to: ContentId
        +priority: Int
        +whenAll: List~Condition~
    }
    class ConditionType {
        <<interface>>
        +id: String
        +evaluate(state, args): Boolean
    }
    class CareActivity {
        <<interface>>
        +id: ContentId
        +menu: MenuEntry
        +availability(state): Availability
        +perform(state, params, ctx): PetState
    }
    class MiniGame~S, I~ {
        <<interface>>
        +id: ContentId
        +players: IntRange
        +start(seed, pet): S
        +onInput(s, player, input): S
        +onTick(s): S
        +result(s): GameResult?
    }
    class TickRule {
        <<interface>>
        +id: String
        +order: Int
        +onMinute(state, ctx): PetState
    }
    class MessageHandler {
        <<interface>>
        +type: String
        +handle(envelope, ctx)
    }
    class PluginRegistry {
        +species(id): SpeciesDef
        +evolutionsFrom(id): List~EvolutionEdge~
        +activities(): List~CareActivity~
        +games(): List~MiniGame~
        +rulesInOrder(): List~TickRule~
    }
    Plugin ..> Registrar : calls
    Registrar <|.. PluginRegistry
    Registrar ..> SpeciesDef
    Registrar ..> EvolutionEdge
    Registrar ..> ConditionType
    Registrar ..> CareActivity
    Registrar ..> MiniGame
    Registrar ..> TickRule
    Registrar ..> MessageHandler
    EvolutionEdge ..> ConditionType : conditions reference by id
```

### 4.1 Adding a pet or evolution: data only

A content pack is a folder of JSON and sprite sheets plus a tiny `Plugin` that loads it. IDs are **namespaced strings** (`classic:kuchi`, `forest:mossling`). This keeps packs from colliding and lets network peers name things unambiguously.

```json
{
  "id": "forest:mossling",
  "stage": "CHILD",
  "sprites": "forest/mossling.png",
  "params": { "hungerEveryMin": 50, "happyEveryMin": 60, "poopEveryMin": 180,
              "sicknessMin": 990, "evolveAfterMin": 1380, "medicineDoses": 2, "baseWeight": 10 },
  "evolutions": [
    { "to": "forest:thornback", "priority": 10,
      "when": [ { "type": "core.careMistakes", "max": 2 },
                { "type": "core.disciplineMistakes", "max": 1 } ] },
    { "to": "forest:mudlump", "priority": 0, "when": [] }
  ]
}
```

- The **evolution resolver** in the engine walks a species' edges by priority and takes the first edge whose conditions all pass. This is a generalised version of the firmware's growth-chart scan (spec 10).
- A pack can add **edges into another pack's species**: `"from": "classic:kuchi", "to": "forest:elder"`. Cross-pack evolutions therefore need no code.
- A new *kind* of condition, such as "won 10 games", "visited a friend" or "it is night", is a `ConditionType` registered by any plugin. JSON then refers to it by `type`.
- The P1 timing constants become `params` per species, which keeps spec 10's "data-drive everything per character" rule.

### 4.2 Adding an activity

```kotlin
class FeedSnack : CareActivity {
    override val id = ContentId("core:snack")
    override val menu = MenuEntry(icon = "food", group = "food", order = 1)
    override fun availability(s: PetState) =
        if (s.isAsleep) Availability.Refused("asleep") else Availability.Enabled
    override fun perform(s: PetState, p: Params, ctx: ActivityContext): PetState =
        s.copy(stats = s.stats.addHappy(4).addWeight(2))
            .also { ctx.emit(DomainEvent.Animation("eat-snack")) }
}
```

- The menu is **built from the registry**: icons, grouping and order come from `MenuEntry`. A new activity shows up on the watch and the phone automatically.
- Activities emit `DomainEvent`s (animation, sound, haptic cue). They never call Android directly, so they stay testable and **replayable on another device**.

### 4.3 Adding a game

The **logic and the UI are separate modules**:

- `:game:left-right` implements `MiniGame<S, I>` as a pure, **deterministic state machine**. Given the same seed and the same inputs, it always produces the same result.
- `:game:left-right:ui` provides a Compose renderer and maps taps, rotary input or the Back key to `I`. Use round-screen rules from 24.

When the game ends, the ViewModel sends `Command.GameFinished(gameId, result, seed, inputs)`. The **engine** applies the rewards, which are defined per game in data (for example "≥3 wins → +1 happy heart, always −1 weight"). Because the game is deterministic, this design also gives us:

- **anti-cheat / verification**: the owner device can replay `seed + inputs` and get the same result;
- **2-player games later**: lockstep over any transport, exchanging only inputs; `players: IntRange` declares support;
- **golden tests** of game feel.

### 4.4 Adding a mechanic

New mechanics are a new `TickRule` with an `order`. Examples: a "loneliness" stat, weather, or a "friendship" decay. Plugin-owned state lives in `PetState.ext["plugin.id"]`, a namespaced map of serialisable values. **The core `PetState` schema therefore never changes for a plugin's sake.** `StateMigration` upgrades a plugin's slice when its format changes.

---

## 5. The core engine

```kotlin
data class PetState(
    val schemaVersion: Int,
    val petId: PetId,
    val owner: DeviceId,            // the authoritative device (see §7)
    val species: ContentId,
    val stage: Stage,
    val stats: Stats,               // hunger, happy, discipline, weight… (spec 10 §2)
    val counters: Counters,         // per-minute countdowns, CM/DM, pending event slot
    val sim: SimClock,              // last processed minute, awake/asleep, lights
    val ext: Map<String, JsonElement>,
    val lastSeq: Long,              // last applied command sequence number
)

sealed interface Command {
    val id: CommandId; val origin: DeviceId; val issuedAt: Instant
    data class PerformActivity(…, val activity: ContentId, val params: Params) : Command
    data class GameFinished(…, val game: ContentId, val seed: Long, val inputs: List<Any>, val result: GameResult) : Command
    data class Rename(…, val name: String) : Command
    data class TransferOwnership(…, val to: DeviceId) : Command
    // Deliberately few types: new features are new *activities*, not new Command subclasses.
}

data class Transition(val state: PetState, val events: List<DomainEvent>, val nextWakeAt: Instant?)

class PetEngine(private val registry: PluginRegistry, private val rng: RandomSource) {
    fun advanceTo(state: PetState, now: Instant): Transition   // replays awake minutes in order
    fun apply(state: PetState, cmd: Command, now: Instant): Transition  // advanceTo(now) first, then the command
}
```

- **Determinism.** Time comes only from the `now` argument (via the `Clock` port) and randomness only from `RandomSource` seeded from the state. The same inputs always give the same state, which makes catch-up, tests and network replication trivial.
- **Catch-up.** `advanceTo` runs the tick-rule pipeline once per elapsed awake minute, stops at death, and caps very long absences sensibly (spec 10's offline catch-up). The repository calls it on **every read**, so the app, tile and complication always show current state without a background process (23 §7).
- **One wake-up.** `nextWakeAt` is the time of the next user-visible event, such as an attention call, evolution or bedtime. The shell schedules exactly one alarm for it (an exact alarm for care calls if the user granted `SCHEDULE_EXACT_ALARM`, otherwise WorkManager; 23 §5).
- **Events out.** `DomainEvent`s (Called, Evolved, Pooped, Died, Animation, Sound) go to the notifier, haptics, sync and the UI. The engine never performs side effects itself.

---

## 6. Runtime flows

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant UI as Wear UI (Compose)
    participant VM as PetViewModel
    participant R as PetRepository
    participant E as PetEngine (pure)
    participant DB as Room (snapshot + log)
    participant P as Platform adapters
    participant S as SyncService

    Note over UI,DB: App, tile, complication or alarm wakes — no background process exists
    UI->>VM: screen opened
    VM->>R: observe(petId)
    R->>DB: load snapshot
    R->>E: advanceTo(state, now)
    E-->>R: Transition(state', events, nextWakeAt)
    R->>DB: save snapshot
    R-->>VM: StateFlow<PetState>
    VM-->>UI: UiState (framebuffer, menu from registry)

    U->>UI: tap "Feed → Snack"
    UI->>VM: intent Feed(snack)
    VM->>R: submit(Command.PerformActivity)
    R->>E: apply(state, cmd, now)
    E-->>R: Transition(state'', [Animation, Sound], nextWakeAt)
    R->>DB: append command + save snapshot (one transaction)
    R->>P: schedule(nextWakeAt) · play feedback
    R-->>S: committed(cmd, state'')
    S-)S: replicate to peers if any (async, best-effort)
```

---

## 7. Networking-ready design

The networking design is built so that the transport choice can wait. The game logic never knows whether a peer is reached over Bluetooth, Wi-Fi or the internet.

### 7.1 Layers

1. **Feature services** (`SyncService`, `SocialService`, game sessions) speak in **domain messages**: "here is a command", "here is my snapshot", "start game X with seed Y", "send gift".
2. **`:net:protocol`** wraps each message in a versioned **`Envelope`**, encodes it compactly (CBOR or ProtoBuf via kotlinx.serialization), and runs a **handshake** that exchanges protocol version, app version, device id and **installed content packs and plugins**. Peers then degrade gracefully: if a friend's pet is `forest:mossling` and we do not have that pack, we show a placeholder sprite.
3. **`:net:api`** is one small interface, implemented once per transport:

```kotlin
interface Transport {
    val kind: TransportKind                       // DATA_LAYER, BLE, LAN, CLOUD
    val capabilities: TransportCapabilities       // reliable? ordered? maxPayload, typicalLatency, needsPairing
    fun discover(): Flow<Set<Peer>>
    suspend fun open(peer: Peer): PeerSession
}
interface PeerSession {
    val peer: Peer
    val incoming: Flow<Envelope>
    suspend fun send(e: Envelope)
    suspend fun close()
}
data class Envelope(val v: Int, val type: String, val from: DeviceId, val seq: Long, val payload: ByteArray)
```

4. A **`TransportRouter`** picks a transport per peer and message by capability: the Data Layer for our own paired phone, BLE for someone nearby, LAN or cloud otherwise. It fails over when one drops.

### 7.2 Transport candidates

| Transport | Use | Notes |
|---|---|---|
| **Wearable Data Layer** | Watch ↔ the user's own phone | The only official watch–phone channel. It needs the same applicationId and signing key. DataItems sync state (≤100 KB, may be delayed unless urgent); messages carry commands (25 §2). Google picks Bluetooth or Wi-Fi underneath. |
| **BLE (GATT)** | Watch ↔ watch / phone ↔ phone nearby ("visits", 2-player games) | Works on Wear OS and phones, needs Bluetooth runtime permissions. The low bandwidth suits the tiny messages (inputs, commands). |
| **Wi-Fi LAN** | Devices on the same network | NSD/mDNS discovery plus TCP or WebSocket. Higher bandwidth, costlier on watch battery (23 §5). |
| **Cloud relay** | Friends far away, cross-account | Needs a server and accounts; keep it last. |
| *Nearby Connections* | *Possible alternative to BLE + Wi-Fi Direct* | **Not covered by our research; its Wear OS support must be verified before relying on it.** |

### 7.3 Replication model

- **One owner per pet.** The owning device runs the authoritative engine. Other devices are **replicas**, for example the phone mirroring the watch pet.
- A replica that wants to act (for example "feed from the phone") **sends the `Command` to the owner**. The owner applies it, assigns `seq` and broadcasts the result. Replicas also run the same engine, so they can **predict** the result instantly and correct themselves when the owner's result arrives.
- Each pet keeps an **append-only command log** with monotonic `seq`. Sync means "send me everything after seq N, or a snapshot if that is too far back". Commands carry a unique `CommandId`, so applying one twice is a no-op.
- **Ownership transfer** ("move my pet to the phone") is itself a command. It allows hand-off when the watch battery is low, or Android-only play.
- This maps cleanly onto the Data Layer pattern recommended in 25 §8: the watch owns state in a DataItem, and phone commands are producer–consumer items.

```mermaid
flowchart LR
    subgraph OWNER["Owner device (e.g. watch)"]
        OE["PetEngine<br/>authoritative"]
        OL[("Command log<br/>seq 1..N")]
    end
    subgraph REPLICA["Replica (e.g. phone)"]
        RE["PetEngine<br/>predictive"]
        RL[("Mirror log")]
    end
    subgraph FRIEND["Friend's device (future)"]
        FE["Their own pet<br/>(owner of it)"]
    end
    REPLICA -- "Command (feed)" --> OWNER
    OWNER -- "Applied(seq, cmd) / Snapshot" --> REPLICA
    OE --- OL
    RE --- RL
    FRIEND <-- "Visit / Gift / GameInputs<br/>(BLE · LAN · cloud)" --> OWNER
    OWNER <-- "Data Layer<br/>(paired phone only)" --> REPLICA
```

---

## 8. Platform specifics (watch vs phone)

| Concern | Watch (`:wear:app`) | Phone (`:mobile:app`) |
|---|---|---|
| UI | Compose for Wear M3, single Activity, Navigation 3, ambient-aware LCD view (no animation in ambient; 23 §4) | Compose M3, larger LCD view, pet encyclopedia, settings |
| Glanceable | Tile (ProtoLayout + LCD bitmap) and Complication, both reading `PetRepository` | Home-screen widget (Glance) |
| Input | Tap-first, rotary optional, `BackHandler` (24) | Touch |
| Wake-ups | Exact alarm for care calls when the user grants it, else WorkManager | Same adapter |
| Default role | **Owner** of the pet (standalone app, 25 §1) | Replica / optional companion; can become owner |

---

## 9. Testing strategy (falls out of the design)

- **Engine conformance tests** (JVM, `:core:testing`): run the test vectors from spec 10 against `PetEngine` with `FakeClock` and seeded randomness.
- **Content validation**: a unit test loads every pack and checks that IDs are unique, evolution targets exist, every condition `type` is registered, and the graph has no dead ends.
- **Game tests**: replay fixed `seed + inputs` and assert the `GameResult`.
- **Network tests**: `LoopbackTransport` with injected latency, drop and reorder. Check that the replica converges to the owner's state.
- **UI**: Roborazzi screenshot tests of LCD frames and Wear screens (22 §5).

---

## 10. Build order

1. `:core:model`, `:core:api`, `:core:engine` with the classic rules and `:content:classic`, all tested on the JVM.
2. `:data`, then `:wear:app` with the LCD renderer, the care activities and one game. Ship this standalone.
3. Tile and complication; alarms and notifications.
4. `:net:protocol`, `:net:api` and `:net:datalayer`, then `:feature:sync`, then `:mobile:app` as a companion.
5. More packs, games and activities, each as a new module.
6. `:net:ble` / `:net:lan`, then `:feature:social`, then 2-player games.

## 11. Decisions to revisit

- **Plugins are compile-time modules**, not downloadable code. That is simpler, safe and Play-compliant. Content packs (JSON + PNG) *could* later be downloaded as data, because they contain no code. New `ConditionType`s or games still need an app update.
- **Command log size:** compact it (keep a snapshot plus the last N commands) to respect watch storage and memory (23 §8).
- **Serialisation format:** CBOR or ProtoBuf on the wire, JSON for content packs. Pin the protocol version from day one.
