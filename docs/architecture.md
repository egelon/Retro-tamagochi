# Architecture proposal: retro virtual pet for Wear OS + Android

> **Status:** proposal, revision 3 (2026-12-15). Revision 2 cut the design to four modules. This revision keeps those four modules and sets **ease of adding and changing things** as the top priority. It builds on `research/10-implementation-spec.md` ("spec 10") and `research/20–25` (Wear OS platform facts); references like "23 §7" point to those files. §14 lists what changed from revision 2 and why.
>
> **Spec 10 is a starting point, not a contract.** This is a retro-*inspired* game, and we take creative freedom with the original. Spec 10's mechanics and numbers seed the first version of the rules, because they are a well-understood, playtested design. After that they are ours to change, and nothing in this architecture checks that we still match the 1990s toy.

## 1. What "10× easier to add and change" means here

We judge the architecture on three things for each kind of change: **how many places you touch**, **whether you need to write code**, and **how fast you see the result**.

| Change | Revision 2 | This revision |
|---|---|---|
| New pet or evolution path | Kotlin table entry + sprite PNG + build + deploy, then wait real hours to see it evolve | **One folder of data files** (`pet.json` + text sprites). Hot-reloaded on the watch; **time-warp** to the evolution in seconds |
| Rebalance numbers | Edit Kotlin, rebuild | Edit JSON, hot-reload; the **balance report** shows the effect on lifespans and evolutions at once |
| New food or simple activity | Kotlin class + list line | **One JSON file** (conditions + effects) |
| New counter (e.g. "games won") used in an evolution | New `PetState` field + engine code + lambda | **Declare a variable** in the ruleset; use it in an effect and a condition. No code |
| New game | Kotlin class + list line | Kotlin class + **one catalog line** + `game.json` (menu, sprites, rewards as data) |
| New mechanic | Edit the monolithic engine; risk breaking existing behaviour | **One rule class**, with its id added to the ruleset file(s) where it should run. Scenario tests show what it changed |
| Game modes (easy, hardcore, a seasonal event) | Not supported | **A ruleset file**: copy an existing one and edit its lists and numbers |
| Feedback (sound, haptic, notification text) | Spread over UI code | **One `reactions.json`** |
| Rename or remove a pet | Breaks old saves | `replaces` alias + save migration fixtures; the validator blocks unsafe removals |
| Confidence after a change | Hand-written tests | **Automatic** validation, previews, golden frames and fuzzing for every item, plus scenario tests that describe the behaviour we want |

Five principles produce those numbers:

1. **Content is data, behaviour is small named code blocks.** Data files describe *what* exists: pets, evolutions, numbers, menus, rewards, feedback. Kotlin describes only *how* something unusual works, as a small named block that data refers to by id.
2. **One recipe per kind of thing.** Every pet, activity, game and rule is added the same way: one folder or one class, plus at most one line in one catalog file.
3. **Every addition is checked, previewed and tested automatically.** Nobody has to remember to write those tests.
4. **Change without fear.** Stable ids, aliases, versioned saves, and scenario tests that state the behaviour we want. When we change our minds, we update the test in the same commit.
5. **A fast feedback loop.** Time-warp, a dev panel, content hot-reload, auto-generated previews and a JVM balance report. Seeing a change should take seconds, not a day of real time.

Revision 2's good parts are kept: four Gradle modules, a pure deterministic engine, a single `PetStore`, no background process, and the three networking seams.

---

## 2. The big picture

```mermaid
flowchart TB
    subgraph DATA["content/ — data files, no code (designers edit here)"]
        direction LR
        D_RULES["rulesets/<br/>standard.json · easy.json · …<br/>rule order, numbers, variables"]
        D_PETS["pets/ID/<br/>pet.json + *.sprite"]
        D_ACT["activities/<br/>snack.json · meal.json · …"]
        D_GAMES["games/ID/<br/>game.json + *.sprite"]
        D_UX["reactions.json · themes/"]
    end

    subgraph CORE[":core — pure Kotlin, no Android"]
        LOADER["ContentLoader<br/>JSON + text sprites → Content"]
        VALID["Validator<br/>ids · references · graph · sprites · variables"]
        CAT["Catalog.kt — the one code registry<br/>rules · checks · code activities · games ·<br/>custom conditions and effects"]
        LANG["Shared vocabulary<br/>Condition · Effect · Var"]
        ENGINE["PetEngine<br/>runs the pet's ruleset<br/>advanceTo · apply · nextEventAt"]
        LCDF["LCD renderer → 32×16 LcdFrame"]
    end

    subgraph SHARED[":shared — Android library used by both apps"]
        STORE["PetStore<br/>refresh() · submit(Action)"]
        DS[("DataStore<br/>PetState snapshot")]
        ALARM["CallAlarm + notifications"]
        REACT["Reaction player<br/>sound · haptic · animation · notification"]
        VM["PetViewModel · LcdScreen · GameScreen"]
        DEV["Dev panel (debug builds only)<br/>time-warp · edit state · hot-reload · save export"]
    end

    subgraph APPS["Thin app modules"]
        direction LR
        WEAR[":wear<br/>screens · tile · complication · receivers"]
        MOB[":mobile<br/>screens · receivers · widget"]
    end

    DATA --> LOADER
    LOADER --> VALID
    LOADER --> ENGINE
    CAT --> ENGINE
    VALID -. "checks every id against" .-> CAT
    LANG --- ENGINE
    ENGINE --> LCDF
    STORE --> ENGINE
    STORE --> DS
    STORE --> ALARM
    STORE --> REACT
    VM --> STORE
    VM --> LCDF
    DEV --> STORE
    DEV --> LOADER
    WEAR --> VM
    MOB --> VM
    WEAR --> STORE
    MOB --> STORE
```

**Modules (still four):** `:core` (pure Kotlin), `:shared` (Android library), `:wear`, `:mobile`. **`content/`** is a plain top-level folder, not a module. `:shared` packages it as assets for both apps (`assets.srcDir(rootDir.resolve("content"))`), and the `:core` tests read it straight from disk.

**Dependency rule:** apps → `:shared` → `:core`. `:core` depends only on the Kotlin stdlib and kotlinx.serialization. Data refers to code only **by id**, and the validator checks every id.

---

## 3. Repository layout: where things go

```
content/
  rulesets/
    standard.json            the main mode: rule order + global numbers + declared variables
                             (first version seeded from spec 10 §3, §4.1)
    easy.json                example mode: a copy of standard.json with gentler numbers
  pets/
    classic-child/
      pet.json               numbers, evolutions, animations (first pets seeded from spec 10 §4.3, §5.2)
      idle.sprite  eat.sprite  sleep.sprite  …
    forest-mossling/ …
  activities/
    meal.json  snack.json  medicine.json  flush.json  lights.json  discipline.json
  games/
    left-right/  game.json  *.sprite
  reactions.json             event → sound, haptic, animation, notification
  themes/classic.json        LCD palette, dot gap, background card

core/src/main/kotlin/…
  model/      PetState, Action, PetEvent, Var
  lang/       Condition, Effect (the shared vocabulary) + interpreter
  content/    ContentLoader, Content, Validator, sprite parser
  engine/     PetEngine, Ruleset runner
  catalog/    Catalog.kt + one file per code block (rules, checks, games, custom conditions)
  lcd/        LcdFrame composition
core/src/test/…
  contract/     auto-generated tests over every content item (§10)
  scenarios/    scenario DSL tests: the behaviour we want (the first ones seeded from spec 10 §12.1)
  balance/      balance report runner
  saves/        golden save fixtures, one folder per released schema version
```

The rule of thumb: **a designer works only in `content/`**, and a programmer adds a code block in `catalog/` only when the vocabulary (§5) cannot express something.

---

## 4. Content as data

All content files are JSON, read by kotlinx.serialization with `allowComments = true` and `allowTrailingComma = true`, so hand-written files can carry notes. Polymorphic entries use a `"type"` field, which is the library's default class discriminator.

### 4.1 A pet: one folder

```jsonc
// content/pets/forest-mossling/pet.json
{
  "id": "forest:mossling",
  "replaces": [],                       // old ids that should load as this pet (§8)
  "stage": "CHILD",
  "params": {                           // every key required; field list seeded from spec 10 §4.2
    "wakeHour": 9, "sleepHour": 20,
    "hungerInterval": 50, "happyInterval": 60,
    "sicknessTime": 990, "medicineDoses": 2,
    "minWeight": 10, "maxWeight": 99,
    "evolutionTime": 1380,
    "disciplineCountdown": 6, "initialDiscipline": 0,
    "gameThreshold": 8, "gameDelayWin": 1, "gameDelayLoss": 1,
    "bitesPerMeal": 4
  },
  "animations": {                       // frame lists with durations in milliseconds
    "idle":  { "frames": ["idle.sprite#0", "idle.sprite#1"], "frameMs": 500 },
    "eat":   { "frames": ["eat.sprite#0", "eat.sprite#1", "eat.sprite#2"], "frameMs": 330 }
  },
  "evolvesTo": [                        // scanned top to bottom, first match wins
    { "to": "forest:mudlump",   "when": { "type": "stat", "name": "careMistakes", "min": 3 } },
    { "to": "forest:nightling", "when": { "type": "all", "of": [
        { "type": "var",  "name": "gamesWon", "min": 10 },
        { "type": "hour", "from": 20, "to": 6 } ] } },
    { "to": "forest:thornback" }        // fallback row: no condition
  ]
}
```

- **Every pet file is complete and self-contained.** There is no inheritance between pets: all the numbers are in the pet's own file, so you can read and change one pet without looking anywhere else. To make a variant, copy a folder and edit it. The validator rejects files with missing or unknown keys. The pet keeps a **live copy** of its params in its state, so rules may change them over its life (for example, ageing) and a later content edit does not rewrite a living pet.
- **Cross-pack evolutions** need no mechanism: a `to` may name any pet id. Adding a new branch to an existing pet is a one-line edit of that pet's file.
- **Sprites are text.** A `.sprite` file is ASCII art: `#` is a dark dot, `.` a light one, and frames are separated by a blank line. 1-bit sprites up to 16×16 (spec 10 §9.1) are easy to read, diff in pull requests, and parse in pure Kotlin with no image decoding. A small optional tool converts PNG to `.sprite` for artists who prefer an editor.

```
# idle.sprite, frame 0 (16×16)
......####......
....##....##....
...#........#...
…
```

### 4.2 An activity: usually one JSON file

```jsonc
// content/activities/snack.json — spec 10 §6.5: never refused
{
  "id": "classic:snack",
  "menu": { "icon": "food", "group": "food", "order": 1 },
  "refuseIf": null,
  "animation": "eat",
  "effects": [
    { "type": "set", "name": "lastFedSnack", "value": 1 },
    { "type": "add", "name": "happy",  "by": 4, "max": 15 },
    { "type": "add", "name": "weight", "by": 2 },
    { "type": "if", "cond": { "type": "flag", "name": "sick", "is": false },
      "then": [ { "type": "add", "name": "sickCounter", "by": -1, "min": 0 } ] },
    { "type": "code", "id": "classic:clearCallIfMetersFilled" }
  ]
}
```

- A **new food or toy** is a copy of this file with other numbers.
- An activity with genuinely unusual behaviour sets `"code": "classic:discipline"` instead of `effects`. The behaviour is then a Kotlin class in `catalog/` (§6), but the menu entry, icon and animation still come from data.
- The care menu on watch and phone is **built from the loaded activities**, so a new file appears on both with no UI work.

### 4.3 A game: code for the play, data for everything around it

```jsonc
// content/games/left-right/game.json
{
  "id": "classic:left-right",
  "logic": "classic:left-right",          // MiniGame class id in Catalog
  "menu": { "icon": "game", "order": 1 },
  "refuseIf": { "type": "any", "of": [ { "type": "flag", "name": "sick" },
                                       { "type": "flag", "name": "misbehaving" } ] },
  "params": { "rounds": 5, "winsNeeded": 3 },
  "rewards": [                             // spec 10 §7.1
    { "type": "add", "name": "weight", "by": -1, "min": 0 },
    { "type": "if", "cond": { "type": "score", "min": 3 },
      "then": [ { "type": "add", "name": "happy", "by": 4, "max": 15 },
                { "type": "add", "name": "gamesWon", "by": 1 } ] }
  ]
}
```

Rewards are effects, so changing what a game gives costs no code, and a new game can feed any variable, for example to unlock an evolution.

### 4.4 A ruleset: the mechanics, as an ordered list

```jsonc
// content/rulesets/standard.json — first version seeded from spec 10 §3.2, §3.3 and §4.1; ours to change
{
  "id": "core:standard",
  "minuteRules":     ["core:clockGate", "core:egg", "core:dead", "core:sleepFreeze", "core:napTimer",
                      "core:needTimers", "core:callWindows", "core:poopTimer", "core:neglect",
                      "core:sickCounter", "core:evolutionTimer"],
  "schedulerChecks": ["core:bedtime", "core:death", "core:evolution", "core:poop", "core:sickness",
                      "core:hunger", "core:happy", "core:discipline", "core:callTimeouts"],
  "globals": { "careCallWindow": 14, "lightsWindow": 64, "maxPoops": 8 },          // starting values from spec 10 §4.1
  "vars": { "gamesWon": { "default": 0, "max": 9999, "resetOn": "never" } },
  "start": "classic:egg",
  "activities": "all", "games": "all"
}
```

```jsonc
// content/rulesets/forest-modern.json — a mode with a new mechanic, leaving standard alone:
// a full copy of standard.json with three edits (marked ◀)
{
  "id": "forest:modern",
  "minuteRules":     ["core:clockGate", "core:egg", "core:dead", "core:sleepFreeze", "core:napTimer",
                      "core:needTimers", "core:callWindows", "core:poopTimer",
                      "forest:loneliness",                                                   // ◀ new rule
                      "core:neglect", "core:sickCounter", "core:evolutionTimer"],
  "schedulerChecks": ["core:bedtime", "core:death", "core:evolution", "core:poop", "core:sickness",
                      "core:hunger", "core:happy", "core:discipline", "core:callTimeouts"],
  "globals": { "careCallWindow": 20, "lightsWindow": 64, "maxPoops": 8 },                  // ◀ 14 → 20
  "vars": { "gamesWon":   { "default": 0, "max": 9999, "resetOn": "never" },
            "loneliness": { "default": 0, "max": 100,  "resetOn": "evolve" } },            // ◀ new variable
  "start": "classic:egg",
  "activities": "all", "games": "all"
}
```

- Each pet save records its `rulesetId`, so changing one mode never changes pets that live in another.
- **Every ruleset file is complete and self-contained**, like pet files: no inheritance between rulesets. The whole rule order, every number and every variable of a mode can be read in one file. An easy mode or a seasonal event is a full copy with its differences edited in: still data, not a code fork. The validator rejects missing keys, and a test prints the differences between any ruleset and `core:standard`, so reviewers can still see what a mode changes.
- `resetOn` (`never`, `evolve`, `death`) covers rules such as "care mistakes reset at each evolution".

### 4.5 Reactions and themes

```jsonc
// content/reactions.json — how each engine event looks, sounds and feels
{
  "Called":  { "sound": "call", "haptic": "attention", "notify": "pet_call", "animation": "call" },
  "Evolved": { "sound": "evolve", "haptic": "confirm", "animation": "evolve-fade" },
  "Refused": { "sound": "refuse", "haptic": "reject",  "animation": "shake-head" }
}
```

Notification texts are Android string keys, so they stay translatable. A theme file holds the LCD palette, dot gap, ghosting and background card (spec 10 §9.6).

---

## 5. The shared vocabulary: conditions, effects, variables

One small, **closed** language is used everywhere data needs logic: evolution rows, `refuseIf`, game rewards, activity effects and ruleset variables. Learning it once covers every kind of content.

```mermaid
classDiagram
    direction LR
    class Condition {
        <<sealed>>
    }
    class StatCond {
        +name
        +min
        +max
    }
    class VarCond {
        +name
        +min
        +max
    }
    class FlagCond {
        +name
        +is
    }
    class HourCond {
        +from
        +to
    }
    class StageCond {
        +stage
    }
    class ScoreCond {
        +min
        +max
    }
    class AllAnyNot {
        +all
        +any
        +not
    }
    class CustomCond {
        +id: Catalog block
    }
    Condition <|-- StatCond
    Condition <|-- VarCond
    Condition <|-- FlagCond
    Condition <|-- HourCond
    Condition <|-- StageCond
    Condition <|-- ScoreCond
    Condition <|-- AllAnyNot
    Condition <|-- CustomCond

    class Effect {
        <<sealed>>
    }
    class AddEff {
        +name
        +by
        +min
        +max
    }
    class SetEff {
        +name
        +value
    }
    class IfEff {
        +cond
        +then
        +else
    }
    class EmitEff {
        +event
    }
    class CodeEff {
        +id: Catalog block
    }
    Effect <|-- AddEff
    Effect <|-- SetEff
    Effect <|-- IfEff
    Effect <|-- EmitEff
    Effect <|-- CodeEff
    IfEff --> Condition

    class Names {
        +stats: hunger, happy, weight, careMistakes, …
        +vars: declared in the ruleset
        +flags: sick, asleep, misbehaving, lightsOn, …
    }
    StatCond ..> Names
    AddEff ..> Names
```

- **Names resolve in one place.** A `Stats.kt` file maps each built-in name to a typed `PetState` field, so engine rules keep typed, fast field access. Content-declared variables live in `PetState.vars: Map<String, Int>`, with defaults and bounds from the ruleset.
- **Closed on purpose:** about eight condition types and five effect types, with no loops and no arithmetic expressions. Anything more complex is a `custom`/`code` block in Kotlin, referenced by id. This keeps the vocabulary from growing into a scripting language.
- **Effects are deterministic and pure.** The interpreter returns a new state plus events. It never calls Android, so effects are testable on the JVM and replay identically on another device (§11).

---

## 6. Code blocks and the single catalog

Kotlin is needed only for **rules, scheduler checks, games, unusual activities, custom conditions and custom effects**. All of them are small objects with an `id`, listed in one file:

```kotlin
// core/catalog/Catalog.kt — the only file you edit to make code visible to content
object Catalog {
    val minuteRules = listOf(ClockGate, Egg, Dead, SleepFreeze, NapTimer, NeedTimers, CallWindows,
                             PoopTimer, Neglect, SickCounter, EvolutionTimer, Loneliness)
    val schedulerChecks = listOf(Bedtime, Death, Evolution, Poop, Sickness, Hunger, Happy,
                                 Discipline, CallTimeouts)
    val activities = listOf(DisciplineActivity, LightsActivity)     // the ones data can't express
    val games = listOf(LeftRight, HigherLower)
    val conditions = listOf(FullMoon)
    val effects = listOf(ClearCallIfMetersFilled)
}
```

```kotlin
interface MinuteRule      { val id: String; fun onMinute(s: PetState, ctx: RuleCtx): RuleResult }  // Continue(s) | Stop(s)
interface SchedulerCheck  { val id: String; fun check(s: PetState, ctx: RuleCtx): Step? }          // non-null = event raised, pass ends
interface CodeActivity    { val id: String; fun perform(s: PetState, ctx: RuleCtx): Step }
interface CustomCondition { val id: String; fun test(s: PetState, ctx: RuleCtx): Boolean }
interface CustomEffect    { val id: String; fun apply(s: PetState, ctx: RuleCtx): Step }

interface MiniGame<G> {                      // pure state machine on the 32×16 LCD, buttons A/B/C
    val id: String
    fun start(pet: PetState, params: JsonObject, rng: Rng): G
    fun onButton(g: G, button: Button): G
    fun onTick(g: G): G                      // fixed 30 Hz game tick, so games stay deterministic
    fun frame(g: G): LcdFrame
    fun result(g: G): GameResult?            // null while running; rewards come from game.json
}
```

`RuleCtx` gives read access to the pet's params, the ruleset's `globals` and the loaded content. A rule therefore reads `ctx.globals.careCallWindow` instead of hard-coding `14`, which is what makes numbers tunable in data.

**Where the rule blocks come from.** The first `standard.json` cuts spec 10 §3.2's per-minute update and §3.3's priority list into blocks, because that design is known to play well. From then on the blocks are ours: reorder them, change them, drop them, add new ones. A `MinuteRule` returns `Stop` to end the minute early (for example, while asleep everything else is frozen). In the scheduler, the first check that raises an event ends the pass, so the list order is the priority order.

**Randomness.** `Rng` is a small seeded generator written in the project (for example SplitMix64, a few lines), with its seed stored in `PetState`. Writing it ourselves, rather than using a library generator, guarantees the same sequence on every device and Kotlin version, which tests, replays and future networking rely on. The original's 4-bit timer-coupled counter is not reproduced.

```mermaid
flowchart LR
    subgraph MIN["Every awake minute — ruleset.minuteRules, in file order"]
        direction LR
        R1["core:clockGate"] --> R2["core:egg"] --> R3["core:sleepFreeze"] --> R4["…"] --> R5["forest:loneliness<br/>(only in forest-modern.json)"] --> R6["core:evolutionTimer"]
    end
    subgraph SCH["Then scheduler passes until quiet — ruleset.schedulerChecks"]
        direction LR
        C1["core:bedtime"] --> C2["core:death"] --> C3["core:evolution"] --> C4["…"] --> C5["core:callTimeouts"]
    end
    MIN --> SCH
    SCH -- "PetEvent" --> RX["reactions.json<br/>sound · haptic · animation · notification"]
    R3 -. "Stop: asleep freezes the rest" .-> SCH
```

**Custom UI for a game (optional).** By default one generic `GameScreen` shows any game's LCD frames and maps two tap zones to A/B and system back to C (24 R2). A game that needs richer touch UI adds one entry to `GameUiOverrides` in `:shared`: `mapOf("forest:rhythm" to { g -> RhythmScreen(g) })`.

---

## 7. The engine and runtime (unchanged in spirit)

```kotlin
@Serializable
data class PetState(
    val schemaVersion: Int,
    val rulesetId: String,              // "core:standard"
    val species: String,                // "classic:child"
    val params: PetParams,              // live copy of the pet's numbers
    /* typed fields (first set seeded from spec 10 §2): stats, countdowns, calls, pending event, rng seed, clock … */
    val vars: Map<String, Int> = emptyMap(),
    val lastProcessedEpochMs: Long,
)

class PetEngine(private val content: Content, private val catalog: Catalog) {
    fun advanceTo(s: PetState, now: Long): Step             // spec 10 §3.6 catch-up via the pet's ruleset
    fun apply(s: PetState, a: Action, now: Long): Step      // advanceTo(now), then the action
    fun nextEventAt(s: PetState, now: Long): Long?          // forward-simulate a copy with no input
}
```

The runtime is as in revision 2:
- `PetStore.refresh()` / `submit(Action)` is the only way to read or change the pet, with DataStore `updateData` serialising writers.
- Every entry point (Activity, Tile, Complication, alarm, boot) catches up, saves and schedules **one** wake-up from `nextEventAt`: an exact alarm when `SCHEDULE_EXACT_ALARM` is granted, else `setAndAllowWhileIdle` (23 §5.3, §7.3).
- Nothing runs in the background (23 §7).
- The engine's `PetEvent`s go to the **reaction player**, which looks them up in `reactions.json`. The alarm receiver turns `Called` into a notification the same way.

---

## 8. Changing things without fear

| Risk when changing | Built-in protection |
|---|---|
| Behaviour changes by accident | Scenario tests and golden frames state the behaviour we want. An intended change updates them in the same commit, so reviewers see it; an accidental one fails CI. |
| Old saves stop loading after a field change | `PetState` is decoded with `ignoreUnknownKeys = true`, `coerceInputValues = true` and default values. A schema change is a `Migration(fromVersion) { json -> json }` on the raw JSON tree. **Golden save fixtures** from every released schema version must load in CI. |
| A pet is renamed or removed | Ids are permanent. Renaming means adding the old id to the new pet's `"replaces"`. If a save names an id nobody replaces, the pet falls back to its ruleset's default for that stage and emits `Refused("missing-content")`. The validator fails the build if an id used by a save fixture disappears without a `replaces`. |
| A variable is renamed or dropped | Variables are declared in the ruleset. Unknown saved variables are kept (they may belong to a newer version), and missing ones get their declared default. |
| A typo in data | The validator reports file + JSON path + reason, for example `pets/forest-mossling/pet.json $.evolvesTo[1].when.of[0].name: unknown variable "gamesWom"`. It runs in `:core` tests and at debug app start-up. |

---

## 9. The fast feedback loop

**Dev panel** (debug builds only, in `:shared`, on watch and phone):
- **Time-warp** ×1 / ×60 / ×600 and **"skip to next event"** (uses `nextEventAt`). Real elapsed time is what feeds catch-up, so warping is just a different `now()` for `PetStore`. The in-game time of day is unaffected.
- **Edit state:** pick species, stage and ruleset; set any stat, variable or flag; set the random seed; raise any event.
- **Hot-reload content:**
  ```bash
  adb push content /data/local/tmp/content && adb shell run-as <applicationId> cp -r /data/local/tmp/content files/content-override
  ```
  Then press *Reload*. Debug builds prefer `files/content-override/` over the packaged assets. This works over Wi-Fi ADB on the watch (22 §2).
- **Save export/import:** share the current `PetState` JSON, so a bug report carries its exact repro, and load a saved scenario.

**In the IDE and on the JVM** (no device needed):
- **Auto-previews:** a Compose `@PreviewParameter` provider enumerates all loaded pets × animations and all games, so every new pet appears in Android Studio previews by itself.
- **Scenario tests**, in a tiny DSL:
  ```kotlin
  scenario("neglected child dies after 720 awake minutes", ruleset = "core:standard") {
      start(species = "classic:child", at = "09:00")
      wait(13.hours)
      expect { it.stage == Stage.DEAD }
  }
  ```
- **Balance report** (`./gradlew :core:balanceReport`): simulates scripted owners (perfect, casual, neglectful, game-spammer) for every ruleset and starting pet. It prints the distribution of lifespans, evolution outcomes, calls per day and care mistakes. Change a number, rerun, and compare in seconds.

```mermaid
flowchart LR
    E["Edit content/<br/>(JSON or .sprite)"] --> V["Validator<br/>(IDE test or app start)"]
    V -- "error with file + JSON path" --> E
    V --> P["Auto-previews and golden frames<br/>in Android Studio"]
    V --> B["Balance report<br/>(JVM, seconds)"]
    V --> H["adb push + Reload<br/>on watch or phone"]
    H --> W["Time-warp / skip to next event<br/>in the dev panel"]
    W --> E
    B --> E
```

---

## 10. Automatic checks for every addition

These **contract tests** in `:core` iterate over everything loaded, so a new pet, activity, game or rule is covered the moment it exists:

- **Content:** unique ids; every referenced id exists (pets, sprites, animations, catalog code); every condition and effect names a known stat, variable or flag; every variable is declared; value ranges are sane.
- **Evolution graph:** every pet is reachable from its ruleset's `start`, and every non-final pet has a fallback row (no dead ends). Unreachable rows, hidden behind an unconditional row, are flagged.
- **Sprites:** sizes fit the LCD and frame dimensions are consistent per animation.
- **Golden LCD frames:** every pet × animation and every game's first frames are rendered to text snapshots. A diff appears in review when art or rendering changes.
- **Games:** random-button fuzzing with fixed seeds must always finish and return a `GameResult`. Rewards are applied to a sample pet and validated.
- **Rulesets:** every ruleset is complete (all keys present, every rule and check id in the catalog), and a readable diff against `core:standard` is printed for review; for every ruleset, catch-up stays deterministic and split-invariant (catching up in two parts gives the same state as in one, as in spec 10's V15).
- **Catalog hygiene:** a warning for code blocks no content uses, and an error for ids used by content but missing from the catalog.
- **Scenario tests:** the behaviour we want, written in the scenario DSL. The first ones are adapted from spec 10 §12.1; they change whenever we deliberately change the design.

---

## 11. Networking: same three seams, now with content identity

Nothing is built for networking yet. Revision 2's seams remain:
- a serialisable `Action` with a UUID, and `PetStore.submit` as the single entry point;
- one serialisable, versioned `PetState`;
- a pure, shared engine.

Watch ↔ phone sync is still one `PetSync` class over the Data Layer (25 §8), with the watch simulating and the phone projecting the snapshot. A `PeerLink` interface (send, receive, discover) is extracted only when a second transport (BLE, Wi-Fi LAN or a server) is actually built.

This revision adds two things that make networked features easier:
- **Content identity.** Every pack and ruleset gets a content hash at load time. A future handshake exchanges `rulesetId + hash` and the list of pet ids, and both devices know at once whether they can run each other's pets.
- **Content is data.** A visiting friend's pet can bring its `pet.json` and `.sprite` files with it, because they are data and not code. Effects are deterministic, so two devices running the same ruleset and actions reach the same state, which is what 2-player games and shared pets need.

---

## 12. Cookbook

| I want to… | Touch | Code? | Get automatically |
|---|---|---|---|
| Add a pet | `content/pets/<id>/` (pet.json + sprites) | No | Validation, graph checks, previews, golden frames, dev-panel entry |
| Add an evolution path | One row in the source pet's `evolvesTo` | No | Graph and reachability checks |
| Rebalance | Numbers in pet / ruleset JSON | No | Balance report, hot-reload |
| Add a food, toy or simple activity | `content/activities/<id>.json` | No | Menu entry on watch and phone, validation |
| Add a counter or flag for content to use | `vars` in the ruleset | No | Save default, bounds, reset rule |
| Add an activity with unusual logic | `CodeActivity` class + `Catalog` line + activity JSON with `"code"` | Yes, one class | Menu, reactions, validation |
| Add a new kind of evolution condition | `CustomCondition` + `Catalog` line, used as `{ "type": "custom", "id": … }` | Yes, one class | Usable in every content file |
| Add a game | `MiniGame` class + `Catalog` line + `content/games/<id>/` | Yes, one class | Generic game screen, fuzzing, golden frames, rewards from data |
| Add a mechanic | `MinuteRule` / `SchedulerCheck` + `Catalog` line + its id in a (copied) ruleset file | Yes, one class | Determinism checks; other modes untouched |
| Add a game mode (easy, hardcore, an event) | Copy a ruleset file and edit it | No | All ruleset checks |
| Change sounds, haptics or notifications | `reactions.json` | No | — |
| Change the look | `themes/<id>.json` | No | Previews |
| Rename or retire a pet | `replaces` on the successor | No | Save-fixture protection |
| Change the save format | Field with default; `Migration` if needed | Small | Golden save fixtures |

---

## 13. Build order

1. **`:core` vocabulary and loader first:** Condition, Effect, vars, ContentLoader, Validator and text sprites. Then the rule blocks plus `standard.json` (seeded from spec 10), the first pets and activities as data, and Left/Right. Gate: the first scenario tests green.
2. **Test harness:** contract tests, scenario DSL, golden frames, balance report. From here on, every addition is covered for free.
3. **`:shared` + `:wear`:** PetStore, LCD, data-driven menu, generic game screen, reactions, **dev panel with time-warp and hot-reload**. Ship standalone.
4. Tile, complication, alarm and notifications.
5. `:mobile` running the same content.
6. New content, games and rulesets, each as data or one class.
7. `PetSync` over the Data Layer, then peer features (§11).

---

## 14. What changed from revision 2, and why

| Revision 2 | Now | Why it makes adding and changing easier |
|---|---|---|
| Species as Kotlin tables; evolution extras as lambdas | Pets as self-contained data folders (no inheritance between pets); conditions in the shared vocabulary; `CustomCondition` as escape hatch | Non-programmers can add pets; no rebuild for content; downloadable packs and visiting pets become possible |
| Activities as Kotlin classes | Activities as data (`effects`), with `CodeActivity` for unusual ones | A new food or toy is a file copy |
| Game rewards in Kotlin (`reward()`) | Rewards as effects in `game.json` | Game balance and new unlocks change without code |
| A monolithic engine; "a new mechanic = edit engine lines" | Named rule blocks listed in complete, self-contained ruleset files (no inheritance), seeded from spec 10 but free to change | New mechanics and modes are data edits plus at most one class, and the order is visible in one file |
| New counter = new `PetState` field | Declared `vars` with defaults, bounds and reset rules | New progression and unlock ideas need no code or schema change |
| Feedback in UI code | `reactions.json` | Sound, haptic and notification tweaks are data |
| PNG sprites converted at build time | Text `.sprite` files (PNG import tool optional) | Readable diffs; hot-reloadable; parsed in pure Kotlin |
| Tests written by hand; spec 10's conformance vectors as the gate | Contract tests over all content, golden frames, game fuzzing, scenario DSL, balance report | Every addition is covered by default |
| No dev tooling | Dev panel: time-warp, skip-to-event, state editor, hot-reload, save export | Seconds instead of hours to see a change on the watch |
| Saves versioned only | Tolerant decoding, JSON migrations, golden save fixtures, `replaces` aliases | Renames and schema changes stay safe |

**Kept from revision 2:** four Gradle modules; the pure deterministic engine and catch-up; the single `PetStore`; one wake-up; DataStore; no DI framework (`AppGraph`); the generic LCD game screen; the networking seams; no networking code yet.

**Costs and risks this revision accepts:**
- **A small data language to maintain.** It is kept closed (about eight conditions, five effects), with Kotlin as the escape hatch. Watch for pressure to add loops or arithmetic: that pressure means "write a code block".
- **Compile-time checking of content is replaced by the validator.** It must give precise errors and run in the build and at debug start-up; it is part of step 1, not an afterthought.
- **Runtime content loading.** The JSON is a few tens of KB, parsed once per process and cached. Its cost on the watch's cold start should be measured with the Macrobenchmark setup in 22 §5.
- **Creative freedom needs its own definition of "correct".** With no original to match, the scenario tests and the balance report are what say the game behaves as intended. Keep them current, and treat a change to them as a design decision.
- **The hot-reload path** uses `run-as`, which works only on debuggable builds. It never ships in release builds.
