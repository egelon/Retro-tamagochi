# Digital Pet architecture: a retro virtual pet for Wear OS + Android

> **Status:** adopted and binding (see `CLAUDE.md`): revision 3 (2026-12-15) plus the changes listed below. Revision 2 cut the design to four modules. This revision keeps those four modules and sets **ease of adding and changing things** as the top priority. It builds on `research/10-implementation-spec.md` ("spec 10") and `research/20–25` (Wear OS platform facts); references like "23 §7" point to those files. §15 lists what changed from revision 2 and why.
>
> **Changes since revision 3:**
> - 2026-12-17: `PetEngine` is renamed `PetSimulation` and `PetStore` is renamed `PetRepository`. Only the names changed; their jobs are the same.
> - 2026-12-21: the game uses the system clock. There is no in-game clock to set (§7.1).
> - 2026-12-22: every event wakes the watch, an open screen refreshes once a minute (§7.2), and the list of actions is fixed (§7.3).
> - 2026-12-22: what goes in `:shared` and what goes in each app is fixed (§3.1). The phone app ships together with watch–phone sync (§14).
> - 2026-12-22: animations are built from poses, props, scenes and effects (§4.6). Pets' `animations` become `poses`; activities and reactions name a scene.
> - 2026-12-22: ids name their pack and their file (§4). Sprites have four shades. The pet's screen (resolution and colours) is a configurable file, ready for colour screens later, and screen looks (a tint such as green, LCD effects) are separate files you can swap (§4.7). All text lives in `content/strings/` (§4.8).
> - 2026-12-23: product decisions: the app is **Digital Pet** (`com.egelon.digitalpet`), runs on any Wear OS watch, is sideloaded for now and has no backup (§3.1); one pet at a time with a player record and family tree (§7.4); a pause buried in Settings (§7.5); retro beeps as data (§4.9). Both the watch and the phone run the pet, alone or together, and their copies merge (§12). Stroking the pet and swiping poop away are optional gestures (§8.1).
> - 2026-12-23: review fixes: the event list (§7), ruleset fallbacks for missing pets (§4.4, §9), the content and version check before a merge (§12), time-warp and sync (§10), and stale wording throughout.
> - 2026-12-23: answers to the review: one mode for now, the classic one (§4.4); each screen pixel is a solid square, starting with the classic 32×16 screen and the `classic:grey` look (§4.7); the player picks a three-letter name for each pet from a list (§4.8, §7.4); a `chance` condition (§5); New egg on a living pet releases it (§7.4); sound starts on on the phone (§4.9); drags on the pet stay clear of the system's edge gestures (§8.1); iPhones are out of scope (§3.1); and the defaults the review assumed are confirmed (§7.6). The home screen layout for small watches is still open, with mockups to choose from (§8.3).
> - 2026-12-23: two home layouts, chosen in Settings: the **slide strip** (the default) and **pet first** (§8.3). Home is a single screen; Status and Settings are reached from the strip or the care list (§8.2).
> - 2026-12-23: first implementation (steps 1–6 of §14). What building it settled is written into the sections it concerns: the foldable phone layouts and the packages of the apps (§3.1), the first content (§4.4), the `GameSetup` and `colorCounts` parts of the code blocks (§6), the small-watch sizes and the edge swipe (§8.3), the dev panel as its own launcher entry (§10), and how two devices pair (§12).
> - 2026-12-23: after the first play test, sickness and misbehaving come before hunger in `needs.json`, and a sleeping pet asks only for the lights, so the bubble never offers care the pet refuses (§8.3).
> - 2026-12-23: a third game, **Poop Jump** (§4.3), and falling sick is a call like hunger (§7).
> - 2026-12-23: calls did not reach the player on the test devices, so nothing may fail silently any more (§7.2, §8.4, §12): the app shows whether calls can arrive and asks again if they can't, exact alarms no longer need a permission from the player, the notification itself vibrates, and the phone notifies when the watch isn't allowed to.
> - 2026-12-24: **the active period** (§7.7, build step 8): the player chooses the hours in which the pet may be awake, separately for weekdays and the weekend. Outside them it sleeps and never asks for attention. Pets keep their own habits as distances from its edges (`wakesLater`, `sleepsEarlier`), `lightsWindow` is 30 minutes, `Slept` is silent, `Woke` is new, and saves move to schema version 2.
> - 2026-12-25: **Poop Jump** was far too easy: it now has fifteen poops at uneven distances, points for jumps and against hits, and much tighter timing (§4.3). Games can raise cues with a sound and a haptic (§4.3, §6), first used for the splat, and the synthesizer has a `noise` wave (§4.9).
> - 2026-12-25: calls that never reached the watch: merging the phone's copy could swallow a call that was due at that moment, so a merge now reports it (§12), and a meter calls the minute it runs empty instead of one interval later (§7).
> - 2026-12-25: a poop is a call too: it sounds, buzzes and notifies, with Clean as its quick action (§7.2, §8.3).
> - 2026-12-28: **Poop Jump** was still too easy: all poops now share one moving track, so they can follow each other closely, their distances vary much more, and the speed more than doubles over a game (§4.3).
> - 2026-12-30: an app that is open never notifies; its needs count as seen (§8.4). Sounds are silent whenever the ringer is off or on vibrate, or the volume is 0 (§4.9).
> - 2026-12-30: a fourth game, **Rocket** (§4.3), with up and down buttons as the first custom game screen (§6, §8.6).
> - 2026-12-31: a second mode, **Colour** (`pocket:standard`, §4.4): a 64×32 screen with 16 colours and its own line of original creatures. A screen can be **based on** another one and show its art enlarged (`basedOn`, §4.7), so the colour mode does not copy every scene, prop and game. The player picks the kind of pet with each new egg (§7.4).
> - 2026-12-31: a **snack** also takes the edge off an empty stomach, and its scene ends with a happy pet and hearts (§4.2).
> - 2026-12-31: **too many snacks make the pet sick** (§4.2). The colour mode's creatures are redrawn as one line of fire lizards (§4.4).
> - 2027-01-02: **a sleeping pet can be woken**, at night too, for all of its hunger and happiness (§7.7). Until now it couldn't.
> - 2027-01-02: a third mode, `core:vivid` (§4.4): the classic pets on the colour screen. The fire lizards' mode is now shown as **Lizard**; its id stays. Pets and need icons can be redrawn for a screen like props and games (§4.7).
> - 2027-01-02: a new egg asks for the category (Classic or Colour) and then, if the category has more than one pet, shows each one in a **pet preview** (§7.4, §8.3).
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
| Feedback (sound, haptic, scene) | Spread over UI code | **One `reactions.json`**; notification texts in `strings/` |
| Rename or remove a pet | Breaks old saves | `replaces` alias + save migration fixtures; the validator blocks unsafe removals |
| Confidence after a change | Hand-written tests | **Automatic** validation, previews, golden frames and fuzzing for every item, plus scenario tests that describe the behaviour we want |

Five principles produce those numbers:

1. **Content is data, behaviour is small named code blocks.** Data files describe *what* exists: pets, evolutions, numbers, menus, rewards, feedback. Kotlin describes only *how* something unusual works, as a small named block that data refers to by id.
2. **One recipe per kind of thing.** Every pet, activity, game and rule is added the same way: one folder or one class, plus at most one line in one catalog file.
3. **Every addition is checked, previewed and tested automatically.** Nobody has to remember to write those tests.
4. **Change without fear.** Stable ids, aliases, versioned saves, and scenario tests that state the behaviour we want. When we change our minds, we update the test in the same commit.
5. **A fast feedback loop.** Time-warp, a dev panel, content hot-reload, auto-generated previews and a JVM balance report. Seeing a change should take seconds, not a day of real time.

Revision 2's good parts are kept: four Gradle modules, a pure deterministic engine, a single `PetRepository`, no background process, and the three networking seams.

---

## 2. The big picture

```mermaid
flowchart TB
    subgraph DATA["content/ — data files, no code (designers edit here)"]
        direction LR
        D_RULES["rulesets/<br/>core-standard.json · …<br/>rule order, numbers, variables, screen"]
        D_PETS["pets/ID/<br/>pet.json + *.sprite"]
        D_ACT["activities/<br/>classic-snack.json · …"]
        D_GAMES["games/ID/<br/>game.json + *.sprite"]
        D_UX["needs.json · reactions.json · strings/<br/>scenes/ · props/ · screens/ · looks/ · sounds/<br/>themes/ · icons/ · fonts/"]
    end

    subgraph CORE[":core — pure Kotlin, no Android"]
        LOADER["ContentLoader<br/>JSON + text sprites → Content"]
        VALID["Validator<br/>ids · references · graph · sprites · variables"]
        CAT["Catalog.kt — the one code registry<br/>rules · checks · code activities · games ·<br/>custom conditions and effects · screen effects"]
        LANG["Shared vocabulary<br/>Condition · Effect · Var"]
        ENGINE["PetSimulation<br/>runs the pet's ruleset<br/>advanceTo · apply · nextEventAt · merge"]
        LCDF["Pixel renderer → PixelFrame<br/>home view · scenes · games"]
    end

    subgraph SHARED[":shared — Android library used by both apps"]
        STORE["PetRepository<br/>refresh() · submit(Action)"]
        DS[("DataStore<br/>SaveFile: pet · record · sync log")]
        ALARM["CallAlarm · CallNotifier<br/>QuickActionReceiver · BootReceiver"]
        REACT["Reaction player<br/>sound · haptic · scene"]
        VM["ViewModels · GameScreen<br/>retro UI kit (pixel text, icons, LCD)"]
        DEV["Dev panel (debug builds only)<br/>time-warp · edit state · hot-reload · save export"]
        SYNC["PetSync<br/>swaps action logs with the other device"]
    end

    subgraph APPS["Thin app modules"]
        direction LR
        WEAR[":wear<br/>screens · tile · complication · ambient"]
        MOB[":mobile<br/>screens · widget (ships with PetSync)"]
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
    SYNC --> STORE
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
    pocket-standard.json     the lizard mode: the same mechanics with its own pets and the colour screen (§4.4)
    core-vivid.json          the classic pets on the colour screen (§4.4)
    core-standard.json       the classic mode: rule order + global numbers +
                             declared variables + screen (first version seeded from spec 10 §3, §4.1)
  pets/
    classic-child/
      pet.json               numbers, evolutions, poses (first pets seeded from spec 10 §4.3, §5.2)
      idle.sprite  eat.sprite  sleep.sprite  …
      pocket-color/          the same poses redrawn for the screen of that name (§4.7)
    pocket-child/ …          the lizard mode's creatures
    forest-mossling/ …
  activities/
    classic-meal.json  classic-snack.json  classic-medicine.json  classic-flush.json
    classic-lights-on.json  classic-lights-off.json  classic-wake.json  classic-discipline.json
  games/
    classic-left-right/  game.json  *.sprite
      pocket-color/          the same sprites redrawn for the screen of that name (§4.7)
  needs.json                 what the pet can ask for: bubble icon, quick actions, notification (§8.3)
  names.json                 the three-letter names the player picks from for a new pet (§4.8)
  reactions.json             event → sound, haptic, scene
  scenes/                    classic-feed-meal.json  classic-flush.json  classic-evolve.json  …   short timelines (§4.6)
  props/                     meal.sprite  syringe.sprite  poop.sprite  skull.sprite  z.sprite  …
    pocket-color/            the same props redrawn for the screen of that name (§4.7)
  screens/                   classic-lcd.json  pocket-color.json   the pet's screen: resolution, number of colours, palette (§4.7)
  looks/                     classic-grey.json  classic-pea-green.json  …   tint and LCD effects over a screen (§4.7)
  sounds/                    classic-call.json  classic-evolve.json  …   retro beeps as notes (§4.9)
  strings/                   en.json  …   all text shown to the player, keyed by id (§4.8)
  icons/                     UI icons as .sprite files
    pocket-color/            need icons redrawn for the screen of that name (§4.7)
  fonts/                     pixel font glyph sheet
  themes/classic-retro.json  UI palette, pixel grid size, background

core/src/main/kotlin/…
  model/      PetState, Action, PetEvent, Var, SaveFile, PlayerRecord, SyncLog
  lang/       Condition, Effect (the shared vocabulary) + interpreter
  content/    ContentLoader, Content, Validator, sprite parser
  engine/     PetSimulation, Ruleset runner, player record updates, Merge (§12)
  catalog/    Catalog.kt + one file per code block (rules, checks, games, custom conditions and effects, screen effects)
  pixel/      PixelFrame composition: home view, scene renderer, game canvases (§4.6)
core/src/test/…
  contract/     auto-generated tests over every content item (§11)
  scenarios/    scenario DSL tests: the behaviour we want (the first ones seeded from spec 10 §12.1)
  balance/      balance report runner
  saves/        golden save fixtures, one folder per released schema version
```

The rule of thumb: **a designer works only in `content/`**, and a programmer adds a code block in `catalog/` only when the vocabulary (§5) cannot express something.

### 3.1 `:shared` and the two apps

**Decision (2026-12-22).** To place a piece of code, ask in order:
1. Does it need Android? If not, it goes in `:core`.
2. Would both the watch and the phone use it? If so, it goes in `:shared`.
3. Otherwise it goes in the one app that uses it.

The apps are thin: they hold screen layouts and the parts of Android that exist on only one device. A decision about the pet written in `:wear` or `:mobile` belongs in `:shared` or `:core` instead.

```
shared/src/main/…      AppGraph · OpenApp · PetRepository + DataStore · CallAlarm · CallNotifier · QuickActionReceiver ·
                       BootReceiver · ViewModels · GameScreen + GameUiOverrides (RocketScreen) · reaction player · ui/retro/ (the kit)
shared/src/main/AndroidManifest.xml   declares the alarm, boot and quick-action receivers once for both apps
shared/src/debug/…     the dev panel (debug builds only)
                       packages: reaction/ (synthesizer, speaker, buzzer, player) · sync/ (PetSync) ·
                       ui/ (view model, menus, menu screens) · ui/pet/ · ui/game/ · ui/retro/
wear/                  the watch Activity, navigation and screens · tile · complication · ambient mode
mobile/                the phone Activity and screens · optional home-screen widget
```

- **The retro UI kit and `GameScreen` use only plain Compose** (`androidx.compose.foundation` and `ui`), which runs on both devices. Watch-only containers (Wear Compose's pager, rotary scrolling, swipe-to-dismiss) are used only in `:wear`. Wear Material and phone Material are never mixed (21 §1.2), and the kit uses neither.
- **Receivers are declared once, in `:shared`'s manifest.** Android merges a library's manifest into every app that uses it, so neither app declares receivers of its own. This includes `BootReceiver`, the boot entry point of §7, which reschedules the alarm after a restart.
- **The dev panel lives in `:shared`'s `src/debug/` source set.** Release builds don't contain its code at all, rather than hiding it behind a runtime switch.
- **`AppGraph` lives in `:shared`.** It loads the content and creates `PetSimulation` and `PetRepository`. Each app creates one `AppGraph` when its process starts; there is no dependency-injection framework.
- **The app is called Digital Pet, and both apps use `applicationId = "com.egelon.digitalpet"` and the same signing key.** The Data Layer only connects apps with a matching package name and signature, and Google Play requires it for a watch app with a phone app (21 §3.3, 25 §1.2). `namespace` may differ per module. The package name never changes once released.
- **Any Wear OS watch, round or square**, on Wear OS 3 or later (`minSdk = 30`, 21 §2.4). The Galaxy Watch5 Pro is the reference device and must always work. Screen sizes and shapes are handled by the UI kit (§8.3, §8.5), and Compose previews cover a small round, a large round and a square watch.
- **The phone app follows Google's guidance for large screens and foldables.** It never locks the orientation or aspect ratio, stays resizable, and picks its layout from the window, never from the device type. One function, `PhoneLayout.of` in `:mobile`, decides from the window size class and the fold (Jetpack WindowManager):

  | Window | Layout |
  |---|---|
  | Compact or medium width, taller than wide | Pet on top, controls or the open screen below; other screens take the whole window |
  | Expanded width, or wider than tall with room for two panes | Pet on the left, the open screen on the right; a game takes the whole window |
  | Half-folded like a book | Pet left of the hinge, the open screen right of it |
  | Half-folded on a table | Pet above the hinge, the open screen below it |

  Nothing is drawn across a separating hinge. While a game is open beside a hinge, the pet's pane shows only the clock, because the pet is in the game. The open screen, its scroll position and a running game survive folding, rotating and resizing.
- **Test devices:** a Samsung Galaxy Z Fold 8 for the phone app, and a connected 44 mm Samsung Galaxy Watch5 (450×450 px, the same resolution as the reference device) for the watch app.
- **`BootReceiver` also handles** an app update, a change of time or time zone, and a change of the exact-alarm permission. Each of them can drop or misplace the one scheduled alarm.
- **Android only.** iPhones and other Apple devices are out of scope for now: there is no iPhone app, and the phone app is for Android phones.
- **Sideloaded for now** (adb or Wi-Fi ADB, 22 §2), signed with our own release key. Google Play's rules (target SDK deadlines, permission declarations, the store listing) apply once we publish there.
- **No backup.** Both apps set `android:allowBackup="false"` and exclude the save from device-to-device transfer, so the pet lives only on the player's own devices. With a watch and a phone paired, losing one device keeps the pet on the other; with one device, the pet is lost with it.
- **The phone app ships together with `PetSync`** (§12, §14). The phone can run the pet on its own, with no watch at all, and when a watch is paired the two copies merge, so the player still has one pet.

---

## 4. Content as data

All content files are JSON, read by kotlinx.serialization with `allowComments = true` and `allowTrailingComma = true`, so hand-written files can carry notes. Polymorphic entries use a `"type"` field, which is the library's default class discriminator.

**Ids, packs and file names (decision 2026-12-22).** Every item has a permanent id of the form `pack:name`, for example `forest:mossling`. The **pack** is the part before the colon. A pack is simply every item with that prefix, so it needs no file of its own. A file or folder is named after its id with `:` replaced by `-` (`pets/forest-mossling/`, `activities/classic-snack.json`), and the validator rejects a mismatch. Pack names are our own words, never names from the original toy. Sprite files (`.sprite`) are referenced by file name rather than by id. Entries inside one shared file are named within that file instead: needs in `needs.json` (`hungry`) and events in `reactions.json` (`Called`).

### 4.1 A pet: one folder

```jsonc
// content/pets/forest-mossling/pet.json
{
  "id": "forest:mossling",
  "replaces": [],                       // old ids that should load as this pet (§9)
  "stage": "CHILD",
  "screen": "classic:lcd",              // the screen its sprites are drawn for (§4.7); its name is in strings/ (§4.8)
  "params": {                           // every key required; field list seeded from spec 10 §4.2
    "wakesLater": 0, "sleepsEarlier": 150,   // minutes from the edges of the active period (§7.7)
    "hungerInterval": 50, "happyInterval": 60,
    "sicknessTime": 990, "medicineDoses": 2,
    "minWeight": 10, "maxWeight": 99,
    "evolutionTime": 1380,
    "disciplineCountdown": 6, "initialDiscipline": 0,
    "gameThreshold": 8, "gameDelayWin": 1, "gameDelayLoss": 1,
    "bitesPerMeal": 4
  },
  "poses": {                            // short frame loops of this pet, used by scenes by name (§4.6)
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
- **A pet's bedtime is relative.** `wakesLater` and `sleepsEarlier` are distances from the edges of the player's active period (§7.7), so a pet has habits but never keeps its owner up.
- **Cross-pack evolutions** need no mechanism: a `to` may name any pet id. Adding a new branch to an existing pet is a one-line edit of that pet's file.
- **Sprites are text, with four shades (decision 2026-12-22).** A `.sprite` file is a picture made of characters, one per pixel: `.` is transparent, and `0` to `3` are the screen's four shades from lightest to darkest (§4.7). Frames are separated by a blank line, and lines starting with `#` are comments. Text sprites are easy to read, diff in pull requests, and parse in pure Kotlin with no image decoding. The same format carries 16 colours (`0`–`9`, `a`–`f`) and 256 colours (two characters per pixel) when colour screens come. A small optional tool converts PNG to `.sprite` for artists who prefer an editor.

```
# idle.sprite, frame 0 (16×16, four shades)
......3333......
....33111133....
...3101111013...
…
```

### 4.2 An activity: usually one JSON file

```jsonc
// content/activities/classic-snack.json — spec 10 §6.5: never refused
{
  "id": "classic:snack",
  "menu": { "icon": "food", "group": "food", "order": 1 },
  "refuseIf": null,
  "scene": [ { "when": { … "snackLoad" ≥ 181, not sick … }, "scene": "classic:feed-snack-too-many" },
             { "scene": "classic:feed-snack" } ],     // or a single id (§4.6)
  "effects": [
    { "type": "set", "name": "lastFedSnack", "value": 1 },
    { "type": "add", "name": "happy",  "by": 4, "max": 15 },
    { "type": "if", "cond": { "type": "stat", "name": "hunger", "max": 3 },
      "then": [ { "type": "set", "name": "hunger", "value": 4 } ] },     // an empty stomach gets one heart
    { "type": "add", "name": "weight", "by": 2 },
    { "type": "add", "name": "snackLoad", "by": 60 },                    // an hour to digest
    { "type": "if", "cond": { "type": "all", "of": [ { "type": "var", "name": "snackLoad", "min": 241 },
                                                     { "type": "flag", "name": "sick", "is": false } ] },
      "then": [ { "type": "set", "name": "sickCounter", "value": 0 },    // sick at once
                { "type": "set", "name": "snackLoad", "value": 0 } ] },
    { "type": "code", "id": "classic:clearCallIfMetersFilled" }
  ]
}
```

- **What a snack is for (2026-12-31).** It cheers the pet up by one heart. When the pet has no full hunger heart left, it also brings hunger up to one heart, enough to answer the call. It never fills the pet further: that takes meals. Every snack adds weight.
- **Too many snacks make the pet sick (2026-12-31).** The variable `snackLoad` counts the minutes of snack still to digest: 60 for each snack, one less every minute, also at night (rule block `classic:snackDigestion`). A snack that takes it above 240, such as the fifth within an hour, ends in a scene with a queasy pet, and the pet falls sick at once through the ordinary `core:sickness` check. So it calls, needs medicine and counts as one of the stage's sicknesses like any other. One snack an hour is always safe. This replaces the old hidden effect of one minute off `sickCounter` per snack.
- An activity can also be started by a gesture on the pet, with `"gesture": "stroke"` or `"swipe-poop"` (§8.1).
- A **new food or toy** is a copy of this file with other numbers, plus a prop sprite and a copied scene if it should look different (§4.6).
- An activity with genuinely unusual behaviour sets `"code": "classic:discipline"` instead of `effects`. The behaviour is then a Kotlin class in `catalog/` (§6), but the menu entry, icon and scene still come from data.
- The care menu on watch and phone is **built from the loaded activities**, so a new file appears on both with no UI work.

### 4.3 A game: code for the play, data for everything around it

```jsonc
// content/games/classic-left-right/game.json
{
  "id": "classic:left-right",
  "logic": "classic:left-right",          // MiniGame class id in Catalog
  "menu": { "icon": "game", "order": 1 },
  "screen": "classic:lcd",                 // the game draws on this screen's size and colours (§4.7, §8.6)
  "inputs": ["tap"],                       // "tap" is mandatory; "rotate" is optional
  "refuseIf": { "type": "any", "of": [ { "type": "flag", "name": "sick" },
                                       { "type": "flag", "name": "misbehaving" } ] },
  "params": { "rounds": 5, "winsNeeded": 3 },
  "rewards": [                             // seeded from spec 10 §7.1
    { "type": "add", "name": "weight", "by": -1, "min": 0 },
    { "type": "if", "cond": { "type": "score", "min": 3 },
      "then": [ { "type": "add", "name": "happy", "by": 4, "max": 15 },
                { "type": "add", "name": "gamesWon", "by": 1 } ] }
  ]
}
```

**The first four games** are `classic:left-right`, `classic:higher-lower`, `classic:poop-jump` and `classic:rocket`. In Poop Jump the pet runs in place while poops slide towards it, each faster than the last, and a tap makes it jump. The jump lasts as long as that pet needs to clear that poop plus some leeway, so a large adult has the same chance as a baby. A short rest after landing keeps constant tapping from winning.

- **Fifteen poops, three jumps a point** (decision 2026-12-25). Every three poops jumped over, in a row or not, are one success point; every poop touched is one failure point. The score is the successes minus the failures, never below 0, and any score above 0 wins. So twelve clean jumps out of fifteen are needed. The screen shows the successes as dark dots at the top right and the failures as lighter dots under them, at most five.
- **Uneven distances** (decision 2026-12-28): all poops lie on one track that moves under the pet, so several can be on the screen at once. The distance to the next poop is what one jump and its rest need, plus a wait drawn from the pet's `Rng` between `shortestWait` and `longestWait` ticks. Short waits are drawn more often than long ones (the draw is squared), which gives quick bursts with a long lull now and then. A clean run is always possible.
- **Harder towards the end:** speed and leeway move evenly from `firstSpeed` and `firstLeeway` at the first poop to `lastSpeed` and `lastLeeway` at the last; the whole track moves at the speed of the next poop to jump. They are tuned so that a player with good timing wins more than half of the games, one with fair timing about a quarter, and one with sloppy timing hardly any; a contract test checks this for every pet.
- **Touching a poop makes a splat**, a cue of the game (below).

**Rocket** (`classic:rocket`, decision 2026-12-30). Twenty asteroids fly from left to right in three rows and a rocket at the right edge dodges them. Up and Down each move it one row; it stops at the top and bottom row and never wraps around. The bezel or crown does the same, one row per turn, clockwise for down. The play runs sideways because the pet's screen is twice as wide as it is high, which leaves time to see an asteroid coming.

- **Three tries.** A collision costs one try and destroys that asteroid; the third ends the game as a failure. Getting past all twenty with a try left wins. The score is the number of tries left, so any score above 0 wins.
- **No set pattern:** each asteroid's row, its speed (`slowest` to `fastest`, in pixels a second) and the pause before it (`shortestWait` to `longestWait` ticks) are drawn from the pet's `Rng`.
- **At most two at once,** in the same row or in two, and most of the time only one. `pairPercent` is how often a second one is sent along; the next asteroid waits until both are gone.
- **There is always a way out.** One row is always free, and a second asteroid is only sent if there is time to get there: either both are in view for twice `escapeTicks` before the first arrives, or `escapeTicks` lie between them. A contract test plays hundreds of games to check that an attentive player can dodge all twenty.
- **On the screen:** the top line has one pixel per asteroid (still to come, dodged or hit) and, to the right, the tries that are left. A collision raises the cue `crash`.

**Cues** are the moments in a game that can be heard or felt. The game's code raises a cue by name (`MiniGame.cue`), and `game.json` says what it does, so changing the sound needs no code:

```jsonc
"cues": { "splat": { "sound": "classic:splat", "haptic": "reject" } }
```

They follow the Settings switches for sound and haptics, like every reaction. The validator checks that the file names exactly the cues its game can raise, and that the sounds exist.

Rewards are effects, so changing what a game gives costs no code, and a new game can feed any variable, for example to unlock an evolution.

### 4.4 A ruleset: the mechanics, as an ordered list

```jsonc
// content/rulesets/core-standard.json — first version seeded from spec 10 §3.2, §3.3 and §4.1; ours to change
{
  "id": "core:standard",
  "minuteRules":     ["core:egg", "core:dead", "core:sleepFreeze", "core:wokenTimer", "core:napTimer",
                      "core:needTimers", "core:callWindows", "core:poopTimer", "core:neglect",
                      "core:sickCounter", "core:evolutionTimer"],
  "schedulerChecks": ["core:bedtime", "core:death", "core:evolution", "core:poop", "core:sickness",
                      "core:hunger", "core:happy", "core:discipline", "core:callTimeouts"],
  "globals": { "careCallWindow": 14, "lightsWindow": 30, "maxPoops": 8 },          // starting values from spec 10 §4.1
  "vars": { "gamesWon": { "default": 0, "max": 9999, "resetOn": "never" } },
  "start": "classic:egg",
  "screen": "classic:lcd",                    // every pet, scene and game this mode reaches is drawn for it (§4.7)
  "fallbacks": { "EGG": "classic:egg", "BABY": "classic:baby", "CHILD": "classic:child",
                 "TEEN": "classic:teen", "ADULT": "classic:adult" },   // when a save names a pet that no longer exists (§9)
  "activities": "all", "games": "all"
}
```

```jsonc
// content/rulesets/forest-modern.json — an example only, not shipped: how a mode with a new
// mechanic would be added, leaving standard alone. A full copy of core-standard.json with three edits (marked ◀)
{
  "id": "forest:modern",
  "minuteRules":     ["core:egg", "core:dead", "core:sleepFreeze", "core:wokenTimer", "core:napTimer",
                      "core:needTimers", "core:callWindows", "core:poopTimer",
                      "forest:loneliness",                                                   // ◀ new rule
                      "core:neglect", "core:sickCounter", "core:evolutionTimer"],
  "schedulerChecks": ["core:bedtime", "core:death", "core:evolution", "core:poop", "core:sickness",
                      "core:hunger", "core:happy", "core:discipline", "core:callTimeouts"],
  "globals": { "careCallWindow": 20, "lightsWindow": 30, "maxPoops": 8 },                  // ◀ 14 → 20
  "vars": { "gamesWon":   { "default": 0, "max": 9999, "resetOn": "never" },
            "loneliness": { "default": 0, "max": 100,  "resetOn": "evolve" } },            // ◀ new variable
  "start": "classic:egg",
  "screen": "classic:lcd",                    // every pet, scene and game this mode reaches is drawn for it (§4.7)
  "fallbacks": { "EGG": "classic:egg", "BABY": "classic:baby", "CHILD": "classic:child",
                 "TEEN": "classic:teen", "ADULT": "classic:adult" },   // when a save names a pet that no longer exists (§9)
  "activities": "all", "games": "all"
}
```

- **Three modes (one until 2026-12-31, two until 2027-01-02):**
  - `core:standard`, **Classic**. Its numbers start from spec 10 and are tuned freely from there (balance report, §11).
  - `core:vivid`, **Classic** in the Colour category: a full copy of `core:standard` whose screen is `pocket:color`. The same pets, evolutions and numbers, with every classic pose redrawn in colour at twice the resolution (§4.7).
  - `pocket:standard`, **Lizard** in the Colour category: a full copy with the same mechanics and numbers, its own pets (the `pocket` pack) and the screen `pocket:color` (§4.7). Its pets are one line of original fire lizards in the style of pocket-monster games: a small round orange lizard, then a leaner red one with a swept-back horn, then a large orange dragon with a snout and two horns, and no wings. All have a burning tail with dark bands, and its flame shrinks when they are sad or sick: Ember egg → Cindling → Smoldrel → Scaldrake → Pyrador, or the ash-grey Ashmaw, the same dragon in other colours, after three care or discipline mistakes as a teen.
- Every ruleset has a name in `strings/`, and so has every screen a ruleset uses. The screen is the category of pets, the ruleset the pet in it (§7.4). Other modes, like the example above, are more ruleset files.
- Each pet save records its `rulesetId`, so changing one mode never changes pets that live in another.
- **Every ruleset file is complete and self-contained**, like pet files: no inheritance between rulesets. The whole rule order, every number and every variable of a mode can be read in one file. An easy mode or a seasonal event is a full copy with its differences edited in: still data, not a code fork. The validator rejects missing keys, and a test prints the differences between any ruleset and `core:standard`, so reviewers can still see what a mode changes.
- `resetOn` (`never`, `evolve`, `death`) covers rules such as "care mistakes reset at each evolution".

**What ships.** The first version (2026-12-23) had the `classic` pack only; `pocket` was added on 2026-12-31. The `forest` pack, `Loneliness` and `FullMoon` in this document are examples of additions and are not built.
- The remaining numbers of the rule blocks (first timers, nap length, neglect and sickness limits, old age, discipline step) are `globals` too, so none is hard-coded.
- `classic:strokeCooldown` is a rule block with a variable of the same name. It limits how often stroking cheers the pet up.
- `core:wokenTimer` counts down `wokenFor`, the minutes a woken pet still stays up (§7.7). It is a field of `PetState` and a stat that content can set.
- `classic:snackDigestion` works the same way with `snackLoad` (§4.2).
- `misbehaving` is a need of its own in `needs.json`, answered by scolding.
- A sleeping pet refuses snacks as well as meals, and leaving the lights on counts as a mistake only if they are on.
- A tap on the pet plays the `classic:greet` scene.
- The font is a glyph sheet plus a small JSON file that names the glyphs and the spacing.

### 4.5 Reactions and themes

```jsonc
// content/reactions.json — how each engine event looks, sounds and feels
{
  "Called":  { "sound": "classic:call",   "haptic": "attention", "scene": "classic:call" },   // what to offer: needs.json
  "Evolved": { "sound": "classic:evolve", "haptic": "confirm",   "scene": "classic:evolve" },
  "Refused": { "sound": "classic:refuse", "haptic": "reject",    "scene": "classic:refuse" }
}
```

Notification texts in `needs.json` are keys into `content/strings/` (§4.8). A theme file holds the UI palette, the pixel grid size and the background; icons and the pixel font are sprites in `icons/` and `fonts/` (§8.5). How the pet's screen looks is set by its screen file instead (§4.7).

### 4.6 Animation: poses, props, scenes and effects

**Decision (2026-12-22).** Animations are built from parts while they play, not drawn in advance for every pet and action. Drawing every pet doing every action would multiply the art (20 pets × 10 actions is 200 animations), and a new food would mean redrawing every pet. Instead there are four layers:

| Layer | What it is | Where | Made |
|---|---|---|---|
| **Pose** | A short frame loop of one pet: `idle`, `walk`, `eat`, `happy`, `refuse`, `sleep`, `sick`, … | `poses` in `pet.json` | Once per pet |
| **Prop** | A sprite of something that isn't the pet: food, syringe, poop, skull, Z, stink lines | `content/props/*.sprite` | Once, shared by every pet |
| **Scene** | A short timeline: which poses, props and effects appear, where, and for how long | `content/scenes/<id>.json` | Once, works for every pet |
| **Effect** | A whole-screen change over time: fade to black, the flush wipe, invert (lights off), flash, shake | A `ScreenEffect` code block in `Catalog` (§6) | Rarely, in Kotlin |

```jsonc
// content/scenes/classic-feed-meal.json
{
  "id": "classic:feed-meal",
  "screen": "classic:lcd",
  "lengthMs": 4000,
  "tracks": [                                         // drawn in order: later tracks on top
    { "pet": "eat",   "at": [6, 4] },                 // the current pet, in its "eat" pose
    { "prop": "meal.sprite", "at": [22, 8], "frames": [0, 1, 2], "frameMs": 1300 }   // the meal being bitten
  ]
}
```

```jsonc
// content/scenes/classic-evolve.json
{
  "id": "classic:evolve",
  "screen": "classic:lcd",
  "lengthMs": 6000,
  "tracks": [
    { "pet": "idle", "as": "before", "at": [8, 3], "toMs": 4750 },   // the pet as it was before the event
    { "effect": "core:fade", "fromMs": 750, "toMs": 4750 },
    { "pet": "happy", "at": [8, 3], "fromMs": 4750 }                  // the new pet
  ]
}
```

- **The scene format is closed**, like the vocabulary (§5). A track has exactly one of `pet` (a pose name), `prop` (a sprite file in `props/`) or `effect` (an effect id). Optional fields: `at` (top-left corner in the screen's pixels), `moveTo` (slides there in a straight line over the track's time), `fromMs` / `toMs` (default: the whole scene), `frames` and `frameMs` for props, and `"as": "before"` to draw the pet as it was before the action or event. There are no conditions, loops or variables in a scene.
- **Choices are made outside the scene.** An activity's `scene` is either one id, or rows `{ "when": condition, "scene": id }` checked top to bottom like `evolvesTo`, with a last row that has no condition. The conditions are tested on the state before the action. Example: the flush plays the happy ending only if there was poop to clean.
- **A scene drawn for a base screen plays on the screens based on it** (§4.7): its positions are multiplied by the scale, and the pet and the props appear in that screen's own art. Its effects must support every such screen.
- **Who uses scenes:** each activity names its scene (§4.2), and each event in `reactions.json` names one (§4.5). The reaction player in `:shared` plays them.
- **`dead` is an optional pose (2026-12-31).** The farewell scene shows it, and a pet that has one also lies beside the gravestone on the home view. Without it the farewell shows `sad` and the home view only the gravestone. The colour mode's fire lizards have one: the flame on their tail is out, and only smoke is left.
- **Any other missing pose falls back to `idle`**, and the validator warns about it so the gap gets drawn. A pet without `idle` is an error.
- **Rendering is pure.** `:core`'s `pixel/` package turns a scene, the pet and a time in milliseconds into a `PixelFrame`. Scenes therefore get previews and golden frames on the JVM, like everything else (§10, §11).
- **Reduce motion** (the system's remove-animations setting) shows a scene's last frame instead of playing it.

**The home view** is the living picture on the home screen: the pet wandering, poops on the floor, the skull when sick, Zs when asleep, the dark screen when the lights are off, the egg wobbling. It is code in `pixel/` (`HomeView`), because its layout depends on the pet's state. Every picture it draws is a pose or a prop, so restyling it is still data. Its wandering uses a pattern computed from the time, not the pet's `Rng`, so watching the pet never changes it.

**Games** keep drawing their own frames (§6). `MiniGame.start` already receives the pet, so a game draws the pet's poses by name, and every game shows whichever pet you have.

### 4.7 The pet's screen: resolution, colours and looks

**Decision (2026-12-22).** The pet's screen is data in two parts, so an old-school black-and-white screen, a colour screen and a green-tinted screen are all just files:
- A **screen** says what the art is drawn for: resolution, number of colours and the colours themselves. Pets, scenes and games are drawn for one screen.
- A **look** says how the finished picture is shown: a tint and LCD effects. Looks are filters over the final image. They work on any screen and can be swapped without touching the art.

```jsonc
// content/screens/classic-lcd.json: the old-school black-and-white screen
{
  "id": "classic:lcd",
  "width": 32, "height": 16,                                  // in screen pixels
  "colors": 4,                                                // 4, 16 or 256
  "palette": ["#e8e8e0", "#a8a8a0", "#585850", "#101010"],    // one entry per colour; index 0 = lightest
  "defaultLook": "classic:grey"
}
```

```jsonc
// content/looks/classic-grey.json: the default look: the palette's own greys, untinted
{
  "id": "classic:grey",
  "tint": { "dark": "#101010", "light": "#e8e8e0", "strength": 0 },   // strength 0: no tint
  "dotGap": 0.08,                                             // a faint gap between dots
  "ghosting": 0.15,
  "scanlines": 0
}
```

```jsonc
// content/looks/classic-pea-green.json: a green LCD
{
  "id": "classic:pea-green",
  "tint": { "dark": "#1c3418", "light": "#b4c47c", "strength": 1.0 },  // see below; strength 0 = no tint
  "dotGap": 0.12,                                             // gap between LCD dots, as a share of a pixel
  "ghosting": 0.3,                                            // how much of the previous frame lingers
  "scanlines": 0                                              // darkened rows, as on old monitors
}
```

- **The tint** maps each pixel's brightness onto a gradient from `dark` to `light`, then mixes it with the original colour by `strength`. At strength 1 a grey screen becomes green, and a colour screen becomes green as well (like playing a colour game on a green handheld). At 0.2 a colour screen gets a faint warm or cool cast. One idea covers both kinds of screen.
- **Choosing a look.** Each screen names its `defaultLook`. In Settings the player can pick any look ("Screen look"), and the choice is an app preference, not pet state. A new tint or effect mix is one look file. A new kind of effect (beyond tint, dot gap, ghosting and scanlines) is a small change to `LcdView` in `:shared` plus a field here, which needs an architecture update.
- **Looks are display only.** They never reach `PixelFrame`, golden frames or the simulation. Screen effects in scenes (§4.6, fade or flash) are different: they are part of the picture and do appear in golden frames.
- **Each ruleset names its screen** (§4.4), and so does every pet, scene and game (§4.1, §4.3, §4.6). The validator checks that everything a ruleset can reach is drawn for that ruleset's screen, or for the screen it is based on. A colour pet therefore lives in a ruleset of its own, and each save keeps its screen through its `rulesetId`.
- **Sprites store palette numbers, not colours:** `0`–`3` on a 4-colour screen, `0`–`f` on 16, `00`–`ff` on 256.
- **`PixelFrame` is a screen-sized grid of palette numbers.** The home view, scenes, games and screen effects all work on numbers. Only `LcdView` turns them into colours: palette first, then the look. Golden frames are written with the same characters as sprites. Each screen effect (§6) declares the colour counts it supports, and the validator checks it against every screen that uses it.
- **Each screen pixel is drawn as a solid square** of device pixels (decision 2026-12-23). `LcdView` picks the largest whole number of device pixels that fits its area, so a low-resolution screen gets big squares and a high-resolution one small squares, and every square is the same size and sharp. A look can then add its dot gap between the squares.
- **The first screen is the classic one:** `classic:lcd`, 32×16 pixels in four greys, shown with the `classic:grey` look.
- **The colour screen (2026-12-31)** is `pocket:color`: 64×32 pixels, the same 2:1 shape, with 16 colours. Its palette uses only colours a 15-bit handheld could show (every channel is a multiple of 8).
- **A screen can be based on another** with `basedOn`. Without it, a second mode would need a copy of every scene, activity, game, need and reaction only to change the size of the art.

```jsonc
// content/screens/pocket-color.json (excerpt)
{
  "id": "pocket:color",
  "width": 64, "height": 32,                                  // a whole number of times the base screen
  "colors": 16,
  "basedOn": { "screen": "classic:lcd", "shades": [0, 1, 2, 15] }   // this screen's colour for each shade of the base
}
```

  - Whatever is drawn for the base screen also works on this one, enlarged by the scale (here 2) and recoloured through `shades`.
  - **Redraws replace the enlarged art, one sprite at a time.** A file of the same name in a folder named after the screen (`props/pocket-color/meal.sprite`, `games/classic-rocket/pocket-color/rocket.sprite`, `pets/classic-child/pocket-color/idle.sprite`, `icons/pocket-color/food.sprite`) is used instead. It must have the same number of frames as the original, at exactly the scaled size. Whatever is not redrawn is shown enlarged.
  - A base has 4 colours and is not based on another screen itself.
  - `ScreenArt` in `:core`'s `pixel/` answers every question about this: scale, shades, which pose, prop, icon or game sprite to draw.
  - The need bubble, the gestures and the pet's walk count in pixels of the base screen, so they feel the same on both. The bubble itself and the icon in it are drawn with the screen's own pixels and palette, so on the colour screen they are finer and in colour. Icons elsewhere (strip, lists) belong to the UI kit and keep the theme's colours.
- **Later colour screens** are a screen file plus content drawn for it. 16 colours keep one character per pixel, and 256 colours use two. Beyond 256 colours (direct colour, as on later handhelds) a text format stops being practical; that sprite format, most likely PNG, is decided when we get there. Sprites with their own small palettes (several palettes on one screen) are also left until then.
- **Names are our own.** Looks are named for what they look like (`pea-green`), not after consoles or other products.
- The UI kit's icons and font use the same sprite format, coloured by the theme's palette.

### 4.8 Text

**Decision (2026-12-22).** All text shown to the player lives in `content/strings/<language>.json`, not in Android resources. A new pet then brings its own name with no rebuild, and text hot-reloads like other content.

```jsonc
// content/strings/en.json
{
  "forest:mossling":    "Mossling",            // every pet, activity and game: keyed by its id
  "classic:snack":      "Snack",
  "need:hungry":        "Hungry!",             // every need: need:<name>, also its notification text
  "group:food":         "Food",                // every menu group: group:<name>, shown on the home screen (§8.3)
  "ui:new-egg-confirm": "Start a new egg?"     // the app's own labels: ui:<name>
}
```

- **English (`en.json`) is complete.** The validator requires English text for every pet, activity, game, need and menu group. Other languages may be partial; a missing key falls back to English. The app uses the device language.
- **The app's labels use `ui:` keys.** A test in `:shared` checks that every `ui:` key the code uses exists in `en.json`.
- **Every character must exist in the pixel font** (§8.5, §11). Notifications are the exception: Wear OS draws them in the system font (§8.4).
- **English only at launch.** The pixel font leaves room for more characters, so a language with accents or another alphabet is a strings file plus new glyphs.
- **The one Android string resource** is the app's name in the launcher, "Digital Pet", because Android reads it from the manifest before any content loads.

**Pet names (decision 2026-12-23).** Each new pet gets a three-letter name, picked by the player from a fixed list. There is no free typing for now.

```jsonc
// content/names.json: the names offered when a new egg starts; our own, never names from the original toy
{ "names": ["BEA", "KIP", "MOX", "NUB", "PIP", "ROO", "ZED"] }
```

- **The pick is part of New egg** (§7.4): the first egg, a new family and the egg a pet laid all ask for a name. The name screen is a list of large buttons, one per name.
- **The name is pet data, not text to translate:** it lives in the save (`PetState.name`, `Life.name`), so a later change to the list never renames a living pet.
- The validator checks that every name is exactly three letters A–Z, that each letter is in the pixel font, and that there are no duplicates.

### 4.9 Sounds

**Decision (2026-12-23).** Sounds are simple retro beeps described as data, played by a tiny synthesizer in `:shared`. They are original by construction, take a few hundred bytes, and hot-reload like other content.

```jsonc
// content/sounds/classic-call.json
{
  "id": "classic:call",
  "wave": "square",                            // square, triangle or noise
  "notes": [ ["E6", 120], ["-", 60], ["E6", 120], ["C6", 240] ]   // [pitch or "-" for a rest, length in ms]
}
```

- **The synthesizer** in `:shared` turns the notes into a short square, triangle or noise wave and plays it with Android's audio output. It needs no audio files and no library.
- **Noise** is for splats and thuds: random levels that change twice per period of the note, so a high note hisses and a low one rumbles. The randomness is seeded, so a sound is the same every time.
- **Off by default on the watch, on by default on the phone** (decision 2026-12-23). The watch speaker is for alerts (24 R2), so on the watch sound is a Settings switch that starts off, and haptics carry the feedback until it is switched on. On the phone sound starts on, and the phone's Settings has a switch to turn it off. Each device keeps its own choice as an app preference, not pet state.
- **Silent means silent** (decision 2026-12-30). `Speaker` plays nothing while the device is set to silent or vibrate, or while its media or notification volume is 0. This goes for every sound, in games and outside them, on both devices. While the app is open its sounds use the media volume, which the volume keys then change; with the app closed they use the notification volume. Haptics are not affected.
- **Melodies are our own.** No tune is copied from the original toy (research/00-README §5).
- The validator checks every pitch name and length, and that each sound named in `reactions.json` or in a game's `cues` exists.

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
    class ChanceCond {
        +percent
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
    Condition <|-- ChanceCond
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
- **`chance` is the one random condition** (decision 2026-12-23): `{ "type": "chance", "percent": 25 }` is true one time in four. Each time it is evaluated it draws one number from the pet's seeded `Rng` (§7), so a replay or a merge (§12) gets the same answer. It may be used where the simulation evaluates conditions and saves the result: evolution rows, activity and game effects, game rewards and `refuseIf`. It may not be used in `needs.json` or scenes, which the UI evaluates without changing the pet; the validator rejects it there.
- **Closed on purpose:** nine condition types and five effect types, with no loops and no arithmetic expressions. Anything more complex is a `custom`/`code` block in Kotlin, referenced by id. This keeps the vocabulary from growing into a scripting language.
- **Effects are deterministic and pure.** The interpreter returns a new state plus events. It never calls Android, so effects are testable on the JVM and replay identically on another device (§12).

---

## 6. Code blocks and the single catalog

Kotlin is needed only for **rules, scheduler checks, games, unusual activities, custom conditions, custom effects and screen effects**. All of them are small objects with an `id`, listed in one file:

```kotlin
// core/catalog/Catalog.kt — the only file you edit to make code visible to content
object Catalog {
    val minuteRules = listOf(Egg, Dead, SleepFreeze, WokenTimer, NapTimer, NeedTimers, CallWindows,
                             PoopTimer, Neglect, SickCounter, EvolutionTimer, Loneliness)
    val schedulerChecks = listOf(Bedtime, Death, Evolution, Poop, Sickness, Hunger, Happy,
                                 Discipline, CallTimeouts)
    val activities = listOf(DisciplineActivity, LightsActivity)     // the ones data can't express
    val games = listOf(LeftRight, HigherLower, PoopJump, Rocket)
    val conditions = listOf(FullMoon)
    val effects = listOf(ClearCallIfMetersFilled)
    val screenEffects = listOf(Fade, Wipe, Invert, Flash, Shake)  // used by scenes (§4.6)
}
```

```kotlin
interface MinuteRule      { val id: String; fun onMinute(s: PetState, ctx: RuleCtx): RuleResult }  // Continue(s) | Stop(s)
interface SchedulerCheck  { val id: String; fun check(s: PetState, ctx: RuleCtx): Step? }          // non-null = event raised, pass ends
interface CodeActivity    { val id: String; fun perform(s: PetState, ctx: RuleCtx): Step }
interface CustomCondition { val id: String; fun test(s: PetState, ctx: RuleCtx): Boolean }
interface CustomEffect    { val id: String; fun apply(s: PetState, ctx: RuleCtx): Step }
interface ScreenEffect    { val id: String; val colorCounts: Set<Int>; fun apply(f: PixelFrame, progress: Float, colors: Int): PixelFrame }  // progress 0..1 over its track

interface MiniGame<G> {                      // pure state machine on its own pixel canvas
    val id: String
    val cues: Set<String>                    // the names cue() can return; empty by default
    fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): G   // setup: game id + loaded content
    fun onInput(g: G, input: GameInput): G   // tap at canvas x,y · rotary steps · back (§8.6)
    fun onTick(g: G): G                      // fixed 30 Hz game tick, so games stay deterministic
    fun frame(g: G): PixelFrame              // sized for the pet's screen
    fun result(g: G): GameResult?            // null while running; rewards come from game.json
    fun cue(g: G): String?                   // the cue the last tick raised, if any (§4.3); null by default
}
```

`GameSetup` gives a game its own sprites, the pet's poses and the pet's screen. A game always plays on the grid of the screen named in `game.json`; on a screen based on that one, `GameCanvas` draws the same play with the finer art, so difficulty does not depend on the screen (§4.7). `colorCounts` lists the screen colour counts a screen effect supports, so the validator can refuse a scene that uses it on another screen.

`RuleCtx` gives read access to the pet's params, the ruleset's `globals` and the loaded content. A rule therefore reads `ctx.globals.careCallWindow` instead of hard-coding `14`, which is what makes numbers tunable in data.

**Where the rule blocks come from.** The first `core-standard.json` cuts spec 10 §3.2's per-minute update and §3.3's priority list into blocks, because that design is known to play well. From then on the blocks are ours: reorder them, change them, drop them, add new ones. A `MinuteRule` returns `Stop` to end the minute early (for example, while asleep everything else is frozen). In the scheduler, the first check that raises an event ends the pass, so the list order is the priority order.

**Randomness.** `Rng` is a small seeded generator written in the project (for example SplitMix64, a few lines), with its seed stored in `PetState`. Writing it ourselves, rather than using a library generator, guarantees the same sequence on every device and Kotlin version, which tests, replays and future networking rely on. The original's 4-bit timer-coupled counter is not reproduced.

```mermaid
flowchart LR
    subgraph MIN["Every minute — ruleset.minuteRules, in file order"]
        direction LR
        R2["core:egg"] --> R3["core:sleepFreeze"] --> R4["…"] --> R5["forest:loneliness<br/>(only in forest-modern.json)"] --> R6["core:evolutionTimer"]
    end
    subgraph SCH["Then scheduler passes until quiet — ruleset.schedulerChecks"]
        direction LR
        C1["core:bedtime"] --> C2["core:death"] --> C3["core:evolution"] --> C4["…"] --> C5["core:callTimeouts"]
    end
    MIN --> SCH
    SCH -- "PetEvent" --> RX["reactions.json<br/>sound · haptic · scene · notification"]
    R3 -. "Stop: asleep freezes the rest" .-> SCH
```

**Custom UI for a game (optional).** By default one generic `GameScreen` shows any game's frames and turns touches, rotary steps and back into `GameInput` (§8.6). A game that needs something the generic screen can't do adds one entry to `GameUiOverrides` in `:shared`: `mapOf("forest:rhythm" to { play, ui, modifier, onInput -> RhythmScreen(play, ui, modifier, onInput) })`. The first one is `RocketScreen`, which adds the up and down buttons.

---

## 7. The engine and runtime

```kotlin
@Serializable
data class PetState(
    val schemaVersion: Int,
    val rulesetId: String,              // "core:standard"
    val species: String,                // "classic:child"
    val params: PetParams,              // live copy of the pet's numbers
    /* typed fields (first set seeded from spec 10 §2): stats, countdowns, calls, pending event, rng seed … */
    val vars: Map<String, Int> = emptyMap(),
    val lastProcessedEpochMs: Long,
    val lifeId: String,                 // this life, for the player record (§7.4)
    val parentLifeId: String? = null,   // the pet whose egg this one hatched from
    val name: String = "",              // three letters, picked from content/names.json (§4.8)
    val pausedAtEpochMs: Long? = null,  // non-null while paused (§7.5)
)

class PetSimulation(private val content: Content, private val catalog: Catalog) {
    fun advanceTo(s: PetState, now: Now): Step              // spec 10 §3.6 catch-up via the pet's ruleset
    fun apply(s: PetState, a: Action, now: Now): Step       // advanceTo(now), then the action
    fun nextEventAt(s: PetState, now: Now): Long            // forward-simulate a copy with no input (§7.2)
}

data class Now(val epochMs: Long, val utcOffsetMinutes: Int)   // the system clock, read by PetRepository (§7.1)

@Serializable
data class SaveFile(                // one pet at a time, saved together with the player record
    val pet: PetState,
    val record: PlayerRecord,
    val sync: SyncLog? = null,       // only when a second device is paired (§12)
)
```

The runtime is as in revision 2:
- `PetRepository.refresh()` / `submit(Action)` is the only way to read or change the pet, with DataStore `updateData` serialising writers. **There is one pet at a time.** It is stored with the player record in one `SaveFile`, so both change in the same write.
- Every entry point (Activity, Tile, Complication, alarm, boot, notification quick action, dev panel, and the merge of the other device's actions) catches up, saves and schedules **one** wake-up from `nextEventAt`: an exact alarm when exact alarms are allowed (§8.4), else `setAndAllowWhileIdle` (23 §5.3, §7.3). The wake-up is scheduled before anything is shown, so a failed reaction never breaks the chain.
- Nothing runs in the background (23 §7).
- The engine's `PetEvent`s go to the **reaction player**, which looks them up in `reactions.json`. The first set of events is `Hatched`, `Called`, `Slept`, `Woke`, `Pooped`, `Evolved`, `LaidEgg`, `Died` and `Refused`. An activity's own scene comes from the activity file, not from an event. `reactions.json` and the player record key on these names, so a new event needs an architecture update.
- **Falling sick is a `Called` event** (reason `sick`), like hunger, boredom and misbehaving. The original toy stays silent when its pet falls sick; here an untreated pet dies after about six waking hours, so it calls, wakes the device and notifies at once.
- **A meter calls the minute it runs empty.** In the original the last heart goes silently and the call comes one interval later; here the bubble and the call start together. The care mistake is still counted from the next expiry, which calls again, so the difficulty is the same. A contract test (`CallContract`) checks that every need with `notify` is called out the minute it starts.
- After every change, `CallNotifier.sync(state)` posts, updates or cancels the call notification, with quick-care buttons taken from `needs.json` (§8.4).

### 7.1 Time comes from the system clock

**Decision (2026-12-21):** the player never sets a game clock. The pet's time of day is the device's local time, so it goes to bed and wakes up by the watch's own clock.

- **`PetRepository` reads the clock; the simulation doesn't.** On every call it passes `Now(epochMs, utcOffsetMinutes)`: the system time and the device's current offset from UTC, which includes daylight saving time. The simulation works out the hour from these two numbers, so `:core` stays pure and needs no time-zone database.
- **Elapsed time comes from `epochMs` alone**, which time zones and daylight saving time don't affect. Catch-up still replays every missed minute (spec 10 §3.6).
- **Missed minutes use the offset in effect now.** After a trip to another time zone or a daylight-saving switch, bedtime and wake-up follow the new local time at once. On such a day the pet may sleep an hour more or less. We accept this; tracking past offsets would need the time-zone database in `:core`.
- **Changing the system clock.** Setting it back does nothing until real time catches up, because negative elapsed time counts as zero. Setting it forward makes the pet live through that time, with its needs going unmet. We accept this and add no cheat detection for now.
- **Removed from spec 10:** clock-set mode, `clockOffsetMs`, the "clock not set" state, and the `core:clockGate` minute rule that handled them. Every pet starts with a running clock.

### 7.2 What moves the pet forward

Nothing runs in the background, so the pet only moves when something calls `PetRepository`. There are two such clocks.

**While a pet screen is visible, it calls `refresh()` once a minute.** The ViewModel starts a loop when the screen is at least `STARTED` and stops it when the screen is hidden. Each call is timed to just after the next minute boundary, so the pet changes when the pixel clock does. In ambient mode the system's once-a-minute ambient update calls `refresh()` instead (23 §4). Each refresh is a normal entry point: it catches up, saves, plays reactions, syncs the notification and reschedules the alarm.

**While nothing is visible, one alarm wakes the watch at the next event.** `nextEventAt` returns the time of the next `PetEvent` of **any** kind: a call, bedtime, waking up, a poop, an evolution or death. The alarm calls `refresh()`, which brings the state up to date, so the tile and complication are right when you glance at them.
- **Whether an event buzzes is data.** On a wake-up, the reaction player plays the event's `haptic` and `sound` from `reactions.json`, as it would in the app, and the Settings switches for sound and haptics still apply. Outside the active period nothing is played, even for a call that was missed in the evening and is only caught up now (§7.7). A poop calls like any other need (decision 2026-12-25); to make poops silent, give `Pooped` no haptic or sound in `reactions.json`; no code changes.
- **Notifications are separate.** Only needs with `notify` in `needs.json` post a notification (§8.4). An evolution can buzz without leaving a notification behind.
- **The search is capped at 48 hours.** If nothing happens within 48 simulated hours (for example, the pet has died), `nextEventAt` returns `now` + 48 hours. This bounds the cost on the watch and keeps at least one wake-up every two days. In normal play an event comes much sooner, because the pet goes to bed every day.

### 7.3 Actions

An `Action` is anything the player does that changes the pet. Each carries a UUID, so a repeated or replayed action can be recognised (§12).

```kotlin
@Serializable
sealed interface Action {
    val uuid: String
    data class Do(val activityId: String, ...) : Action          // care: menu, need bubble, notification button
    data class StartGame(val gameId: String, ...) : Action       // checks refuseIf; draws the game's seed from the pet's Rng
    data class FinishGame(val gameId: String, val result: GameResult, ...) : Action  // applies game.json rewards
    data class NewEgg(val name: String, val rulesetId: String?, ...) : Action  // after the confirm, the kind and the name pick; null = the same kind again; starts a new life (§7.4)
    data class Pause(...) : Action                               // from Settings → More, after a confirm (§7.5)
    data class Resume(...) : Action                              // tap "Resume" on the paused home screen
    data class SetActivePeriod(val days: DayKind, val period: ActivePeriod, ...) : Action  // Settings → Active period (§7.7)
    data class Debug(val change: DebugChange, ...) : Action      // dev panel only; refused in release builds
}
```

- **`StartGame` is an action** because it can be refused (a sick pet won't play) and because the game's random seed comes from the pet's `Rng`. That changes the saved seed and keeps games replayable. Quitting with Back sends nothing: no rewards and no costs (§8.6).
- **`Debug` goes through `submit` like everything else**, so dev-panel edits catch up, save and reschedule the same way. `PetRepository` refuses it in release builds.
- **Not actions:** tapping the pet for the status overlay, moving between screens, the Settings switches (they are app preferences, not pet state; Pause and the active period are the exceptions, because they change the pet), and time-warp, which changes `Now` rather than the pet.
- A new kind of action needs a change to this list and to the simulation, so it needs an architecture update. New care options are not new kinds: they are new activity files used through `Do`.

### 7.4 The player record and the family tree

**Decision (2026-12-23).** Alongside the pet, the save keeps a small `PlayerRecord` that outlives every pet. The first version shows little of it, but it is recorded from the first release, so no later migration has to invent the past.

```kotlin
@Serializable
data class PlayerRecord(
    val schemaVersion: Int,
    val petsRaised: Int = 0,
    val bestAgeDays: Int = 0,
    val lives: List<Life> = emptyList(),      // one entry per pet, oldest first: the family tree
)

@Serializable
data class Life(
    val lifeId: String,
    val parentLifeId: String?,                // null: the first of a new family
    val name: String = "",                    // the name the player picked (§4.8)
    val generation: Int,                      // 1 for a new family, parent + 1 for a child
    val rulesetId: String,
    val stages: List<StageEntry>,             // each pet id it became, with the time it became it
    val bornEpochMs: Long,
    val endedEpochMs: Long? = null,           // null while alive
    val ending: Ending? = null,               // DIED or RELEASED; null while alive
    val ageDays: Int = 0,
)

enum class Ending { DIED, RELEASED }
```

- **The record is updated from events.** A pure function in `:core`, `PlayerRecord.after(step)`, reads the `Hatched`, `Evolved` and `Died` events of each `Step`, and `PetRepository` saves the result in the same write as the pet. The record is tested on the JVM like the simulation.
- **The family tree comes from eggs.** An old pet can lay an egg before it dies (spec 10 §3.5). Then **New egg** hatches that egg as its child: same family, `parentLifeId` set, generation + 1. Otherwise **New egg** starts a new family. The `NewEgg` action's UUID becomes the new `lifeId`, so no extra randomness is needed.
- **The player picks the kind of pet with each new egg** (2026-12-31): first the category (Classic or Colour, one button per screen), then the pet if the category has more than one (one preview per ruleset, §8.3), then the name. A family can therefore change kind between generations. A pet keeps its kind for life. Only the dev panel can move a living pet: a species from another mode brings its ruleset along, and a new ruleset turns the pet into that mode's fallback for its stage.
- **New egg while the pet is alive is allowed** (decision 2026-12-23), behind a confirm dialog that says the current pet will be released. Its life ends with `ending = RELEASED`, the same as the pet left behind on first pairing (§12). A released pet is not a death, but its age still counts toward `bestAgeDays`.
- **Showing it** (a family tree screen, a list of past pets) is UI work for later. Everything it needs is already in the record.
- The record is part of the save, so §9 applies: it has a schema version, new fields get defaults, and golden save fixtures include it.

### 7.5 Pause

**Decision (2026-12-23).** The pet can be paused, for a holiday or a busy week, but the option is buried in **Settings → More → Pause pet**, behind a confirm dialog. It isn't meant to be part of everyday play.

- **`Pause` records the time** in `pausedAtEpochMs`. While paused, catch-up moves `lastProcessedEpochMs` forward without replaying any minutes, so needs, timers, age and evolution all stand still. There are no events, so no notifications and no buzzing; the 48-hour wake-up of §7.2 still runs and finds nothing to do.
- **The home screen shows the pet asleep under a "Paused" banner** with one button, **Resume**. Tapping it sends `Resume`, and time runs again from that moment.
- **The time of day is real.** A pet paused in the morning and resumed in the evening resumes in the evening: if it's past bedtime, it falls asleep straight away.
- The player record notes nothing about pauses, and age counts only unpaused time.

### 7.6 Defaults confirmed in the review

The 2026-12-23 review listed what the design had assumed without a decision. These are now decisions:
- **At most one watch and one phone** share a pet (§12).
- **The stages are EGG, BABY, CHILD, TEEN, ADULT and DEAD.** Death is permanent: there is no revive, only New egg.
- **Stroking the pet** is a small happiness boost with a cooldown, both numbers in `classic:stroke`'s file (§8.1).
- **Haptics are on by default** on both devices, and the system's Do Not Disturb is respected.
- **On first pairing the phone asks** which pet to keep (§12).
- **The limits:** the longest wait between wake-ups is 48 hours (§7.2), and devices that haven't synced for 30 days stop merging (§12).
- **The tint formula** of §4.7 (brightness mapped onto a two-colour gradient, mixed by `strength`).

### 7.7 The active period

**Decision (2026-12-23, weekend hours 2026-12-24).** The player sets an **active period**, for example 08:00–22:00, once for weekdays and once for the weekend. **Outside it the pet sleeps, and nothing the pet does makes a sound, buzzes or lights the screen.** Before this, each pet had fixed hours of its own, so a pet could wake before its owner, a baby could call all night, and "Lights out, please!" could arrive after the owner had gone to bed.

**The setting**

- **Settings → Active period** shows today's hours. It opens a list with two rows, **Weekdays** and **Weekend**, each with its hours. Tapping one opens two steps, **Awake from** and **Asleep by**. Each shows one time with a − and a + button that move it by 30 minutes; ✓ goes on, and Back goes one step back. Nothing changes until the second ✓. With a 12-hour clock the times are short and carry *am* or *pm* (9am, 10:30pm).
- **The period lasts 8 to 18 hours.** "Asleep by" only offers times in that range. Shorter would leave no room for play, longer no room for sleep. It may cross midnight (14:00–06:00), so people who work at night can use it too. Moving "Awake from" keeps the length, so "Asleep by" starts from a sensible time.
- **The default is 09:00–22:30**, on weekdays and at the weekend. With it, almost every pet keeps the hours it had before; the two that stayed up until 23:00 go to bed at 22:00.
- **The weekend is Saturday and Sunday.** A period belongs to the day on which it starts: with weekend hours 10:00–01:00, Sunday's lasts until 01:00 on Monday, and Friday evening still ends at the weekday time. The weekend doesn't follow the country, because both devices must agree on it.
- **Two days may join.** If one day's period runs into the next one's, the pet has a short night, or none. Nothing forbids it: the hours are the player's.
- It is always in local time, like everything else (§7.1).

**It is pet state, changed by an action.** `PetState` has `activePeriods` (a `from` and a `to` in minutes of the day, for weekdays and for the weekend), and `SetActivePeriod` changes one of the two, so a change of the weekdays on one device and of the weekend on the other both survive a merge. It can't be an app preference, because it decides when the pet sleeps: both devices must replay the same hours (§12). A new egg takes the hours over from the pet before it, so the player sets them once. The simulation catches up first with the old hours, then applies the new ones. It refuses a period outside 8 to 18 hours.

**A change works at once.** If the pet is now outside its period, it falls asleep straight away; if it is now inside, it wakes. So that moving the period can't be used to age a pet, the things that happen once a day (age + 1, the shorter intervals of old age, and calls that start again) happen at most once per calendar day; `lastMorningDay` in `PetState` keeps the day. A baby's nap still adds a day of its own.

**Pets keep their character inside the period.** Each `pet.json` has two distances from its edges, in minutes:

| Param | Meaning | Child | Teen | Adult | Late riser |
|---|---|---|---|---|---|
| `wakesLater` | sleeps in this long after the period starts | 0 | 0 | 0 | 60 or 120 |
| `sleepsEarlier` | goes to bed this long before the period ends | 150 | 90 | 30 | 30 |

A pet can therefore be awake for less than the period, never for more. The two together are at most 240, so even in the shortest period every pet is awake for 4 hours.

**The evening**

- **Bedtime comes before the end of the period**, so that "Lights out, please!" does too. `lightsWindow` is 30 minutes, and every pet from CHILD on has `sleepsEarlier` ≥ `lightsWindow`. An adult with 08:00–22:00 falls asleep at 21:30 and asks for the lights once; if they are still on at 22:00, that is a care mistake, booked silently.
- **At the end of the period the light goes out by itself**, and until morning it goes out again if the player turns it on. The same happens, without a call or a mistake, when a pet falls asleep outside the period because the setting was changed.
- **`Slept` is silent.** A pet that wants the lights off raises `Called` (reason `lights`) just before it, like every other need. A baby's nap and a bedtime in the dark are silent, and a sleeping baby never needs the lights (`needs.json`).
- **A call notification ends with the period.** It is posted with a timeout at the end of the period, so the system removes it without waking the device.

**The night**

- **Everything stands still:** needs, timers, poop, sickness, growth and death only move while the pet is awake.
- **Eggs and babies sleep too.** Outside the period an egg's timer stops, so an egg started late hatches the next day, and a baby sleeps from the end of the period to its start; its nap timers wait. Neither asks for the lights.
- **A late catch-up is silent too.** If the device was off or the alarm came late, an evening call may only be processed at night. `ReactionPlayer` then plays no sound or haptic, and the notification doesn't alert.
- **The pet sleeps on when the app is opened,** and refuses care as any sleeping pet does, unless the player wakes it.

**Waking the pet (2027-01-02)**

Until now the pet couldn't be woken. The player may want to see it at an hour when it sleeps, so **Lights → Wake up** (`classic:wake`) wakes it, in the night, in the evening before the end of the period, in the morning of a late riser, and from a baby's nap. It is refused when the pet is awake.

- **It costs all of its hunger and happiness:** both meters drop to 0.
- **The pet then stays up for 60 minutes** (`wokenFor`, set by the activity and respected by `core:bedtime`) with the lights on, and can be fed, played with and cared for as by day. Then it goes back to sleep; outside the period the light goes out with it. Turning the light off sends it to bed sooner. Waking it again costs the same again.
- **If the morning or the end of the nap comes first, it simply stays up,** and the things that happen once a day happen then.
- **The night stays silent.** A woken pet shows what it needs in the bubble, but outside the period nothing but the answer to the player's own taps sounds or buzzes, and no notification is posted.
- **Nobody is punished for a call they couldn't hear.** Outside the period the answering times stand still, so a pet woken at night books no care mistake. Its timers, poop, sickness and growth do move while it is up. What it still needs in the morning it asks for then.

**The morning**

- **The pet wakes silently.** Waking raises the event `Woke`, which has no sound, haptic or scene in `reactions.json`. It exists so that the wake-up of §7.2 happens and the tile, complication and widget show the pet awake.
- **If it still needs something, it calls once,** right after waking (`Called`, reason `morning`), if any need with `notify` in `needs.json` holds. This also goes for a baby after its nap.
- **A call left over from the evening starts again in full.** Its answering time stops overnight and begins anew in the morning, instead of continuing with the few minutes that were left.
- The morning call can't come before the start of the period. A player who doesn't want to be woken sets the start at or after their alarm.

**What it changes in the balance.** Growth, needs and calls are all counted in waking minutes. A shorter period means fewer calls a day and a pet that grows up over more days; a longer one the opposite. The balance report runs with the shortest, the default and the longest period, to show whether one of them makes the game clearly easier. In days on the calendar, a perfectly raised pet lives about 36, 20 and 15 days with them; no care mistakes come from the hours themselves.

**Where it lives**

| Where | What |
|---|---|
| `content/pets/*/pet.json` | `wakesLater` and `sleepsEarlier` (§4.1) |
| `content/rulesets/*.json` | `lightsWindow` (§4.4) |
| `:core` | `ActivePeriods`, `SetActivePeriod` and `Woke` in `model/`; the blocks `core:egg`, `core:sleepFreeze`, `core:wokenTimer`, `core:callWindows` and `core:bedtime`. No blocks or conditions of its own |
| `:shared` | The Settings row, its list and its two steps (`PixelStepper` in the retro UI kit); the silence at night and the notification's timeout (§8.4) |
| Saves (§9) | Schema version 2. The migration gives old saves the default hours and works out the living pet's two distances from its saved hours. A packet from a device with the older app is migrated the same way before it is read (§12), so the player is asked to update instead of the sync failing |

**Checks (§11)**

- **The promise itself:** for every ruleset, for periods of each length including one across midnight, and for owners from perfect to neglectful, whole lives are simulated, and no event with a sound or a haptic may fall outside the period. The one exception is the answer to the player's own tap, such as a sleeping pet refusing food.
- The validator rejects a pet whose distances add up to more than 240 minutes, and a CHILD, TEEN or ADULT with `sleepsEarlier` < `lightsWindow`.
- Scenarios: a change of the period while awake and while asleep, the once-a-day rule, the weekend, a late riser, an egg started at night, a baby at the end of the period, the morning call, a call carried over the night.
- Merge: a period changed on one device while the other is away gives the same pet on both (§12).

**Left out on purpose**

- **Following the alarm clock.** Android tells apps the time of the next alarm, but each device only knows its own alarms, so the watch and the phone would disagree about when the pet wakes.
- **Different hours for every day of the week**, and a separate quiet time for notifications. Weekdays and weekend cover the usual week.
- An evolution row with an `hour` condition can lie outside a player's period and never match. Every pet already has a fallback row, so it still evolves.

---

## 8. Interaction: direct touch, retro look everywhere

**Mockup:** [`docs/mockups/galaxy-watch5pro.png`](mockups/galaxy-watch5pro.png) shows the home screen, a choice screen, the status page, a game, notification quick care and ambient mode on a Galaxy Watch5 Pro. Its source is [`galaxy-watch5pro.html`](mockups/galaxy-watch5pro.html): open it in a browser. The art is placeholder; the layout follows this section and the 64×64 pixel grid of §8.5. It predates some later decisions (square watches, gestures, pause, screen looks, the two home layouts) and will be refreshed; [`small-screens.html`](mockups/small-screens.html) shows the chosen home layouts.

**Decisions (2026-12-16):**
- **Direct touch only.** There are no emulated A/B/C buttons and no selection cursor: you tap what you want.
- **Quick care from notifications.** The pet's call notification has action buttons that care for the pet without opening the app.
- **Retro look on every screen.** Menus, text, icons and dialogs are all pixel art, not only the pet's LCD.

**Decision (2026-12-23): touching the pet.** Stroking the pet and swiping poop away are optional gestures on the home screen (§8.1). Like everything else, each one has a tap path.

### 8.1 Inputs and their jobs

| Input | Job | Required? |
|---|---|---|
| **Tap** | Everything: care, choices, games, dialogs | **Yes — the only required input** |
| **Vertical swipe** | Turn the home strip (a drag on the strip, §8.3); scroll lists, status pages and the pet preview | Yes (with rotary as an alternative). On the home strip, tapping is enough too |
| **Rotary** (Watch5 Pro touch bezel; crowns and physical bezels on other watches) | Same as vertical swipe, including turning the home strip from anywhere on the home screen; games may also use it | No: the touch bezel can be switched off (24 §1) |
| **Back** (left-edge swipe, Back key) | Close the current screen; at home, leave the app. Handled with `BackHandler` / Navigation 3, never with key events (24 §4) | Yes (system) |
| **Notification action buttons** | Quick care (§8.4) | No |
| **Gestures on the pet** (home screen only) | **Stroke:** rub back and forth over the pet. **Swipe poop away:** drag across a poop, in any direction. Each runs an activity that also has a tap path. | No: optional extras |
| Not used | Horizontal swipes for navigation (they fight the system back swipe), long-press (hidden), multi-touch, wrist gestures, stem buttons, the Home key (never delivered to apps) | — |

How the gestures stay out of the way of the system:
- **They only count inside the pet's screen** (`LcdView`), and only when the drag starts on the pet or on a poop. That area consumes its own drags, so a stroke never reaches swipe-to-dismiss.
- **They stay clear of the system's edge gestures** (decision 2026-12-23). A drag that starts in the left 20% of the screen, where Back starts (24 §2.3), or in the top 8%, where Samsung's quick panel opens, always goes to the system, never to the pet. The pet's screen may reach into those zones so that it can be as large as possible, but the pet and the poop must be drawn outside them; the UI kit checks this for each layout and watch size (§8.3). Where swipe-to-dismiss is not already limited to the edge, the home screen uses the edge-only version (24 §2.4).
- **Each gesture names an activity.** An activity file can add `"gesture": "stroke"` or `"gesture": "swipe-poop"`. The stroke runs a new activity such as `classic:stroke` (a small happiness boost, its numbers in its file), which also has a menu entry. Swiping poop away runs `classic:flush`, the same activity as the Clean icon. The validator rejects an activity with a gesture but no menu entry, so tapping always stays enough.
- **The list of gestures is closed**, like the vocabulary: `stroke` and `swipe-poop`. A new gesture is UI code in the kit plus an architecture update.
- Gestures are off in ambient mode, and TalkBack users use the tap paths.

### 8.2 Screen map

```mermaid
flowchart TB
    HOME["Home<br/>pet LCD · need bubble · pixel clock<br/>slide strip (default) or Care button"]
    HOME -- "pet first: tap Care" --> CARE["Care list<br/>one row per group · Status · Settings"]
    STATUS["Status pages<br/>hearts · weight · age · discipline"]
    SETTINGS["Settings<br/>home layout · sound · haptics · screen look · large pixels · new egg<br/>Pet calls · Active period (§7.7)<br/>More → Pause pet"]
    HOME -- "strip: tap Status" --> STATUS
    HOME -- "strip: tap Settings" --> SETTINGS
    CARE -- "tap Status / Settings" --> STATUS & SETTINGS
    HOME -- "strip: tap the middle item, group has one activity" --> DONE["Action applied in place<br/>scene + haptic"]
    HOME -- "strip: tap the middle item, group has several" --> CHOICE["Choice screen<br/>one big pixel button per activity"]
    CARE -- "tap a row" --> DONE & CHOICE
    CHOICE -- "tap" --> DONE
    HOME -- "tap need bubble" --> DONE
    HOME -- "tap pet" --> PEEK["Status overlay, 2 s"]
    HOME -- "Play" --> GAME["Game<br/>(game list first if several)"]
    GAME --> RESULT["Result screen"] --> HOME
    SETTINGS -- "new egg" --> CONFIRM["Pixel confirm dialog<br/>then kind of pet, then name (§7.4)"]
    HOME -- "the pet has died" --> DEATH["Death screen<br/>New egg: the laid egg, if any (§7.4)"]
    HOME -- "paused" --> PAUSED["Paused banner<br/>Resume (§7.5)"]
    NOTIF["Call notification"] -- "tap body" --> HOME
    NOTIF -- "action button" --> STORE["PetRepository.submit<br/>(no screen opens)"]
    TILE["Tile · complication"] -- "tap" --> HOME
```

Back from any screen returns towards home; back on home leaves the app. **Home is a single screen, not a pager** (decision 2026-12-23): on the slide strip, vertical drags and rotary belong to the strip, so Status and Settings are items of the strip, and in the pet-first layout they are the last rows of the care list.

### 8.3 The home screen

**Decision (2026-12-23): two layouts, chosen in Settings → Home layout.** The slide strip is the default and pet first is the alternative. Both work on every watch size, round and square, with 48 dp tap targets. The choice is an app preference on the watch, not pet state. [`docs/mockups/small-screens.html`](mockups/small-screens.html) shows both (layouts E and D) on a small round watch, the Galaxy Watch5 Pro and a square watch, next to the three ring layouts that were turned down because they don't fit small watches.

- **The slide strip (default).** Care items sit on a strip along the right edge: an arc on a round watch, a column on a square one. The item in the middle is selected and drawn highlighted, and its name shows under the pet. Rotary (anywhere on the home screen) or a vertical drag on the strip turns it; tapping the middle item uses it; tapping any other item turns it to the middle, so tapping alone reaches every item. The strip wraps around, and how many items are in view depends on the watch's size. When the pet has a need, the strip turns to that need's group by itself. The pet's screen sits to the left of the strip, as large as fits (§8.1 says where it may reach).
- **Pet first.** The pet's screen sits higher and takes the room the strip would use. Below it, one **Care** button opens the care list: one large row per group, then Status and Settings, scrolled with a swipe or rotary. The need bubble still gives one-tap care for whatever the pet is asking for.
- **Both are generated from content:** one item per `menu.group` (§4.2), in `order`, followed by the kit's own Status and Settings items. A group's name comes from `content/strings/` under `group:<name>` (§4.8). Adding a group needs no layout change, since both layouts scroll.
- **One tap acts.** If a group has one activity (Clean, Medicine), using its item applies it at once. If it has several (Food → Meal or Snack), the tap opens a choice screen with one large pixel button per activity. Adding a third food therefore needs no UI change.
- **Feedback comes from `reactions.json`.** Success plays the activity's scene with a `Confirm` haptic. A refusal plays the `Refused` scene with a `Reject` haptic. Sound is optional: off by default on the watch (its speaker is for alerts; 24 R2) and on by default on the phone (§4.9).
- **Need bubble.** When the pet has an unmet need (`needs.json`, below), a pixel speech bubble with that need's icon appears next to it. Tapping the bubble runs the need's first quick action, or opens the choice screen if it lists several. Most care becomes a single tap on the thing the pet is asking for.
- **Tap the pet** to show a status overlay (hearts, age) for two seconds, with a short reaction scene (§4.6).
- **Pet preview** (2027-01-02, `PetPicker` in `:shared`). Picking a pet for a new egg shows one pet at a time: its name, its screen, and the buttons previous, ✓ and next. The pet's screen changes every 3 seconds between three still pictures: the child, the happy adult, and the sad child with a poop (`HomeView.preview`; child and adult are the ruleset's `fallbacks`). The bezel or crown, a vertical swipe and the two buttons turn the list, which goes round; ✓ goes on to the name. A category with a single pet skips the preview.
- **No accidental care.** Turning the strip never acts, only tapping the middle item does. In ambient mode the first tap only wakes the screen, and nothing is tappable while dimmed. Destructive actions (new egg) always ask for confirmation. There are no hidden long-press actions.

- **Sizes in use.** `HomeLayout` in `:shared` searches for the largest LCD pixel, up to 8 dp, that clears the strip or button, the clock and the edge. A classic pixel is 7 device pixels on a 450 px round watch and 5 on a 384 px round or 360 px square one with the strip, as in the mockup. With large pixels on the smallest round watch the clock can cover the strip's upper neighbour; tapping still reaches every item.
- **Leaving with a swipe.** Before Wear OS 6 (API 36) the system's swipe-to-dismiss would take strokes that start anywhere on the screen. The watch app turns it off there and accepts the back swipe only from the left edge. From Wear OS 6 the system's own back gesture is used.
- **While paused,** the "Paused" banner takes the clock's place above the pet.

Needs are data, written in the shared vocabulary (§5). Rules decide *when* the pet calls; `needs.json` decides *what the player sees and can do about it*:

```jsonc
// content/needs.json — listed in priority order; the first active need gets the bubble
{
  "lights": { "when": { "type": "all", "of": [ { "type": "flag", "name": "asleep" },
                                               { "type": "flag", "name": "lightsOn" } ] },
              "icon": "light", "quickActions": ["classic:lights-off"], "notify": "need:lights" },
  // every need below also requires { "type": "flag", "name": "asleep", "is": false }
  "sick":        { …, "icon": "medicine",   "quickActions": ["classic:medicine"],   "notify": "need:sick" },
  "misbehaving": { …, "icon": "discipline", "quickActions": ["classic:discipline"], "notify": "need:misbehaving" },
  "hungry": { "when": { "type": "all", "of": [ { "type": "stat", "name": "hunger", "max": 0 },
                                               { "type": "flag", "name": "asleep", "is": false } ] },
              "icon": "food",  "quickActions": ["classic:meal", "classic:snack"], "notify": "need:hungry" },
  "dirty":  { …, "icon": "flush", "quickActions": ["classic:flush"], "notify": "need:dirty" },
  "bored":  { …, "icon": "game",  "open": "games", "notify": "need:bored" }
}
```

**The bubble always offers something the pet will accept (decision 2026-12-23).** A sick or misbehaving pet refuses meals and games, so those two needs come before hunger; otherwise a starving, sick pet shows only "hungry" and refuses its food without a reason the player can see. A sleeping pet refuses everything but the lights, so it asks for nothing else; its other needs appear when it wakes. A contract test (`NeedContract`) checks this for every pet in every combination of needs.

`quickActions` name activities; `open` names a screen for needs that can't be met in one tap (a game). A need without `notify` shows the bubble but never notifies; `notify` names the notification text in `content/strings/` (§4.8).

### 8.4 Quick care from notifications

```mermaid
sequenceDiagram
    autonumber
    participant AL as CallAlarm receiver
    participant S as PetRepository
    participant N as CallNotifier
    participant W as Watch notification UI
    actor U as User
    participant Q as QuickActionReceiver

    AL->>S: refresh()
    S-->>AL: Step(state, [Called])
    S->>N: sync(state)
    N->>W: post "Hungry!" + pet image + [Meal] [Snack]
    U->>W: tap [Meal]
    W->>Q: PendingIntent (activity id)
    Q->>S: submit(Action.Do("classic:meal"))  (inside goAsync)
    S-->>Q: Step(state', [events])
    S->>N: sync(state')
    N->>W: "Ate a meal" (auto-dismiss) or cancel
```

- **The notification is a projection of state, like the tile.** `CallNotifier.sync(state)` runs after **every** `PetRepository` change, from the app, the alarm or a quick action. It is the single place that posts, updates or cancels the call notification. Feeding the pet in the app clears the notification, and a stale "Hungry!" never stays up.
- **The buttons come from data.** They list the `quickActions` of the active needs that have `notify`, at most three. Each is an immutable `PendingIntent` to `QuickActionReceiver`, which uses `goAsync()` to call `PetRepository.submit(Action.Do(id))`. That is the same path a tap in the app takes.
- **Acting on an old notification is safe.** `submit` catches up first, so if the pet was already fed, the action is refused exactly as it would be in the app. The notification then updates to show the current state.
- **Games are not quick actions.** A need whose answer is a game uses `open`: tapping the notification opens the app on that screen.
- **Retro look, within limits.** Wear OS draws notifications with system UI. We supply a pixel-art large icon (the pet's current LCD frame rendered to a bitmap) and a pixel-style small icon; the text uses the system font.
- **The notification buzzes, not the app.** The `pet-calls` channel vibrates with the `attention` pattern, so the system treats a call like any other alert and can light the screen for it. It alerts only when an event with the `attention` haptic happens (§4.5); every other update is posted silently. The reaction player then leaves out its own buzz, so a call is felt once. With haptics off in Settings, calls are posted silently. A call the player swiped away stays away until the pet calls again.
- **An open app never notifies** (decision 2026-12-30). While the app's screen is visible, `CallNotifier` posts nothing and removes what it had posted: the player sees the needs in the bubble, and a new call sounds and buzzes in the app. This holds per device, on the watch and the phone alike. The needs that were showing count as seen, so closing the app doesn't post them either; they come back when the pet calls again. `OpenApp` knows whether the home activity is started. The dev panel doesn't count, so calls can be tested from it.
- **Permissions.** `POST_NOTIFICATIONS` (Wear OS 4 / API 33 and later) is requested on a retro onboarding screen at first launch, explaining why. Exact alarms use `USE_EXACT_ALARM`, which is granted at install on API 33 and later; Android 12 uses `SCHEDULE_EXACT_ALARM`. Google Play allows `USE_EXACT_ALARM` only for alarm and calendar apps, so publishing there would mean going back to asking for it; the app is sideloaded (§3.1).
- **Blocked calls are visible.** The Settings row **Pet calls** shows whether calls can arrive. If they can't, the onboarding screen appears again, once, unless the player chooses to skip it; tapping the row brings it back. If Android no longer shows its permission dialog, the app opens the system's notification settings instead.
- **One device notifies.** While a watch that may notify is connected, only the watch posts call notifications. The phone posts them when it can't reach such a watch (§12).
- **Tile and complication** show the pet as glances and open the app on tap. If tile quick actions are wanted later, they can reuse `QuickActionReceiver`.

### 8.5 A retro UI kit instead of Material

Every screen is built from a small set of retro components in `:shared` (`ui/retro/`):
- `RetroScreen`: screen-shape clip (round or square on the watch, rectangular on the phone), background and pixel grid.
- `PixelText`: text drawn with a bitmap font.
- `PixelIcon`, `PixelButton`, `PixelBubble`, `PixelHearts`, `PixelClock` (replaces `TimeText`), `PixelDialog`.
- `LcdView`: the pet's screen, drawn from its screen file (§4.7).
- `PixelStrip` and `PixelList`: the home slide strip and the care list (§8.3).

Material components are not used for visuals. On the watch, Wear Compose still provides navigation, the status pages' vertical pager, rotary input and swipe-to-dismiss underneath; those containers live in `:wear`, and the kit itself uses only plain Compose (§3.1).

- **One pixel grid for everything.** The theme sets `gridSize`, the target number of logical pixels across the screen. The kit adjusts it for each watch so that a logical pixel is a whole number of device pixels and an icon's touch target is at least 48 dp; watches of every size therefore get sharp pixels and targets big enough to tap. Every component draws whole logical pixels with nearest-neighbour scaling, so icons, text and the LCD line up. With about 64 logical pixels across the Watch5 Pro's 450 px, a logical pixel is 7 px. A 12×12 icon with 1 px of padding is then 98 px, about 49 dp, which meets the 48 dp touch-target minimum (24 §2). The real dp width still has to be measured on the watch (20 §4). The phone uses the same grid with bigger pixels.
- **Restyling is data.** Icons are `.sprite` files in `content/icons/`, the font is a glyph sheet in `content/fonts/`, the UI palette and grid size are in `themes/*.json`, and the pet's screen and its looks are in `screens/` and `looks/` (§4.7). All of them hot-reload (§10).
- **Text stays translatable.** Strings live in `content/strings/` (§4.8) and are drawn with the pixel font. The validator checks that every character used by every string exists in the font, so a missing glyph is a build error, not a blank square.
- **Accessibility.** Every retro component sets Compose semantics (`contentDescription`, role, state), so TalkBack reads the pixel UI. A **"large pixels"** setting enlarges the grid, which stands in for the system font scale. The system's **remove animations** setting stops idle animations and scenes (§4.6).
- **Ambient.** A black screen with the pet as an outline frame, no icons, redrawn about once a minute (23 §4).
- **Tile and complication.** ProtoLayout cannot draw custom fonts, so the tile shows pre-rendered retro bitmaps (pet frame, hearts) as image resources. The complication uses the image complication types.

### 8.6 Game input

Games take a small `GameInput` instead of buttons:

```kotlin
sealed interface GameInput {
    data class Tap(val x: Int, val y: Int) : GameInput   // in the game's own canvas pixels
    data class Rotate(val steps: Int) : GameInput        // only if the game declares "rotate"
    data object Back : GameInput                         // quit: no rewards, no costs
}
```

- `game.json` declares its screen and inputs (§4.3), and the game plays on that screen's grid, also when the pet's screen is based on it and shows finer art (§4.7). The generic `GameScreen` scales it into the display and converts each touch into coordinates on that grid. Most games therefore need no UI code.
- **Every game must be playable with taps alone**; the validator enforces it. Rotary is an optional extra.
- **Rotary in games:** the watch sends at most one `Rotate` step per bezel detent, and adds up the finer movements of a crown until they make one.
- **Rocket's buttons:** `RocketScreen` puts them above and below the game, or both at its right side when that gives bigger pixels, as on a phone held sideways. They act on the press, not on the release, and everything on the upper or lower half of the display counts as that button, so they can't be missed.
- Left/Right becomes "tap the left or right half of the canvas".
- The contract-test fuzzer (§11) drives each game with random inputs of the kinds it declares.

---

## 9. Changing things without fear

| Risk when changing | Built-in protection |
|---|---|
| Behaviour changes by accident | Scenario tests and golden frames state the behaviour we want. An intended change updates them in the same commit, so reviewers see it; an accidental one fails CI. |
| Old saves stop loading after a field change | The `SaveFile` (pet and player record, §7.4) is decoded with `ignoreUnknownKeys = true`, `coerceInputValues = true` and default values. A schema change is a `Migration(fromVersion) { json -> json }` on the raw JSON tree. **Golden save fixtures** from every released schema version must load in CI. |
| A pet is renamed or removed | Ids are permanent. Renaming means adding the old id to the new pet's `"replaces"`. If a save names an id nobody replaces, the pet becomes the ruleset's `fallbacks` pet for its stage (§4.4) and emits `Refused("missing-content")`. The validator fails the build if an id used by a save fixture disappears without a `replaces`. |
| A variable is renamed or dropped | Variables are declared in the ruleset. Unknown saved variables are kept (they may belong to a newer version), and missing ones get their declared default. |
| A typo in data | The validator reports file + JSON path + reason, for example `pets/forest-mossling/pet.json $.evolvesTo[1].when.of[0].name: unknown variable "gamesWom"`. It runs in `:core` tests and at debug app start-up. |

---

## 10. The fast feedback loop

**Dev panel** (debug builds only, in `:shared`'s `src/debug/` source set, §3.1). It is its own launcher entry, "Digital Pet Dev", so the apps' screens hold no trace of it. The warped clock is saved, so it survives a restart of the app:
- **Time-warp** ×1 / ×60 / ×600 and **"skip to next event"** (uses `nextEventAt`, §7.2). Real elapsed time is what feeds catch-up, so warping is just a different `Now` for `PetRepository`. The time of day follows the warped clock (§7.1), so warping also reaches bedtime and wake-up.
- **Time-warp and sync don't mix.** Once time-warp or a `Debug` edit has been used, the device stops syncing, and on its next connection it takes the other device's copy instead of merging. Warped times never reach another device's pet.
- **Edit state:** pick species, stage and ruleset; set any stat, variable or flag; set the random seed; raise any event. Each edit is an `Action.Debug` sent through `PetRepository.submit` (§7.3).
- **Hot-reload content:**
  ```bash
  adb push content /data/local/tmp/content && adb shell run-as com.egelon.digitalpet cp -r /data/local/tmp/content files/content-override
  ```
  Then press *Reload*. Debug builds prefer `files/content-override/` over the packaged assets. This works over Wi-Fi ADB on the watch (22 §2).
- **Save export/import:** share the current `SaveFile` JSON, so a bug report carries its exact repro, and load a saved scenario.

**In the IDE and on the JVM** (no device needed):
- **Auto-previews:** a Compose `@PreviewParameter` provider enumerates all loaded pets × poses, pets × scenes and all games, so every new pet appears in Android Studio previews by itself.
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

## 11. Automatic checks for every addition

These **contract tests** in `:core` iterate over everything loaded, so a new pet, activity, game or rule is covered the moment it exists:

- **Content:** unique ids; every referenced id exists (pets, sprites, poses, props, scenes, catalog code); every condition and effect names a known stat, variable or flag; every variable is declared; value ranges are sane; every file and folder is named after its id (§4).
- **Needs and UI content:** every need's quick actions and `open` screen exist; every icon fits its slot on the pixel grid; every pet, activity, game, need and ruleset has English text (§4.8); every sound parses and every sound a reaction names exists (§4.9); every character of every string exists in the pixel font; every name in `names.json` is three letters A–Z with no duplicates (§4.8); `chance` appears only where the simulation evaluates it (§5).
- **Evolution graph:** every pet is reachable from its ruleset's `start`, and every non-final pet has a fallback row (no dead ends). Unreachable rows, hidden behind an unconditional row, are flagged.
- **Screens, sprites and scenes:** everything a ruleset reaches is drawn for the ruleset's screen, and every sprite uses only palette numbers that screen has (§4.7); a screen based on another is a whole number of times its size, and every redraw has the frames of its original at that scale (§4.7); sizes fit the screen and frame dimensions are consistent per pose; every scene track names one existing pose, prop or effect and stays inside the scene's length; a pose a scene needs but a pet lacks is a warning (it falls back to `idle`).
- **Golden LCD frames:** every pet × pose, every pet × scene (a few sampled times each), every redrawn pose, the home view in each state, every pet preview, and every game's first frames, on every ruleset's screen, are rendered to text snapshots. A diff appears in review when art or rendering changes.
- **Games:** every game declares `tap` among its inputs; random-input fuzzing (taps anywhere on the canvas, plus rotary if declared) with fixed seeds must always finish and return a `GameResult`. Rewards are applied to a sample pet and validated.
- **Gestures and the player record:** every activity with a `gesture` also has a menu entry (§8.1); for each home layout and watch size, the pet and the poop are drawn outside the system edge zones (§8.1; a Compose test in `:shared`); replaying a series of lives gives the expected player record (§7.4).
- **Rulesets:** every ruleset is complete (all keys present, every rule and check id in the catalog), and a readable diff against `core:standard` is printed for review; for every ruleset, catch-up stays deterministic and split-invariant (catching up in two parts gives the same state as in one, as in spec 10's V15); merging two devices' logs gives the same pet and record whichever device merges, in whatever order and however many steps (§12).
- **Catalog hygiene:** a warning for code blocks no content uses, and an error for ids used by content but missing from the catalog.
- **Scenario tests:** the behaviour we want, written in the scenario DSL. The first ones are adapted from spec 10 §12.1; they change whenever we deliberately change the design.

---

## 12. Sync between devices, and networking seams

Revision 2's networking seams remain, and watch ↔ phone sync (step 6 of §14) is the first thing built on them:
- a serialisable `Action` with a UUID, and `PetRepository.submit` as the single entry point;
- one serialisable, versioned `SaveFile`;
- a pure, shared engine.

Watch ↔ phone sync is still one `PetSync` class over the Data Layer (25 §8).

**Decision (2026-12-23): both the watch and the phone run the pet, and their copies merge.** You can care for the pet on either device, with or without the other one nearby. A phone-only player needs no watch at all.

```kotlin
@Serializable
data class SyncLog(
    val basePet: PetState,               // the last pet both devices agreed on
    val baseRecord: PlayerRecord,        // and the player record at that point
    val actions: List<LoggedAction>,     // every action since then, from either device
)

@Serializable
data class LoggedAction(val action: Action, val now: Now, val deviceId: String)
```

- **Each device keeps a shared starting point and a log.** With a second device paired, the save holds the base both devices agreed on and every action since then, each stamped with its `Now` and the device it came from. The device's current pet is the base with the log replayed up to now; it is kept up to date as actions happen, so nothing is replayed on every tap.
- **On reconnect, they swap logs.** `PetSync` sends each device the actions it hasn't seen. `PetRepository` merges them, which makes it an entry point like any other: it catches up, saves, syncs the notification and reschedules. The merge is a pure function in `:core` (`engine/Merge.kt`). It puts all actions in one order (by time, then by UUID) and replays them from the base with `PetSimulation`. The simulation is deterministic, so both devices reach exactly the same pet and the same player record, with no winner.
- **Pairing.** `PetSync` publishes one `SyncPacket` per device: device id, app version, content hash, save and the shared `Pairing`. The rules are a pure function in `:core` (`engine/Pairing.kt`). If only one device has a pet, that device starts the pairing and the other takes a copy. If both have one, the phone asks which to keep, because it has the bigger screen. The watch app announces the `digital_pet_watch` capability while it is allowed to post notifications and withdraws it otherwise, which is how the phone knows whether a watch that notifies is in reach.
- **The base moves forward** once both devices have seen an action, and the log drops it. The log stays short while the devices meet regularly.
- **A merge never swallows a call.** Merging brings the pet up to now, so events can come due inside it, and the alarm merges before it refreshes. The merge reports the events since this device last looked and since the last action of either device, and they are played and notified like those of any other catch-up. A call the player has already answered on the other device is not repeated.
- **Conflicts are settled by replay.** If both devices did the same thing while apart (both fed the pet), the later action is refused in the merged replay, exactly as if it had been tapped twice on one device. The pet simply updates to the merged state; there is no conflict dialog.
- **Games** played on either device keep their result. `FinishGame` carries the score, so the merge applies the rewards as played.
- **One device alone** has no partner and keeps no log (`sync` is null). It runs exactly as before.
- **Two different pets on first pairing.** If the watch and the phone each have a pet when they first connect, the player is asked which one to keep. The other one's life ends in the player record, marked as released.
- **Apart for a long time.** If the devices haven't met for 30 days, a log can no longer be merged. On the next connection the copy with the most recent action is kept, and the other device takes a copy of it. This bounds both the log and the cost of a merge.
- **Notifications.** Each device schedules its own wake-up from its own copy. While a watch that may notify is connected, only the watch notifies and buzzes. The phone notifies when it can't reach such a watch, so a phone-only player still gets reminders and a watch wearer gets one buzz, not two.
- **Clocks.** Actions are ordered by the clock of the device that made them. A phone and a watch normally agree within seconds, which doesn't change the order of minute-based play.
- **Same content and code, or no merge.** A replay only matches if both devices run the same content and the same rule code. When they connect, each sends a hash of its content and its app version. If they differ, sync waits and both apps say which one needs updating. This matters while sideloading, because the two apps are installed separately.
- **Checks.** Merge tests in `:core` require the same result whichever device merges, whatever order the logs arrive in, and whether the logs are merged in one step or several (§11).

A `PeerLink` interface (send, receive, discover) is extracted only when a second transport (BLE, Wi-Fi LAN or a server) is actually built.

This revision adds two things that make networked features easier:
- **Content identity.** Every pack and ruleset gets a content hash at load time. The sync handshake (above) uses it today; future peer features exchange `rulesetId + hash` and the list of pet ids, and both devices know at once whether they can run each other's pets.
- **Content is data.** A visiting friend's pet can bring its `pet.json` and `.sprite` files with it, because they are data and not code. Effects are deterministic, so two devices running the same ruleset and actions reach the same state, which is what 2-player games and shared pets need.

---

## 13. Cookbook

| I want to… | Touch | Code? | Get automatically |
|---|---|---|---|
| Add a pet | `content/pets/<id>/` (pet.json + sprites) + its name in `strings/en.json` | No | Validation, graph checks, previews, golden frames, dev-panel entry |
| Add an evolution path | One row in the source pet's `evolvesTo` | No | Graph and reachability checks |
| Rebalance | Numbers in pet / ruleset JSON | No | Balance report, hot-reload |
| Add a food, toy or simple activity | `content/activities/<id>.json` | No | Menu entry on watch and phone, validation |
| Add a counter or flag for content to use | `vars` in the ruleset | No | Save default, bounds, reset rule |
| Add an activity with unusual logic | `CodeActivity` class + `Catalog` line + activity JSON with `"code"` | Yes, one class | Menu, reactions, validation |
| Add a new kind of evolution condition | `CustomCondition` + `Catalog` line, used as `{ "type": "custom", "id": … }` | Yes, one class | Usable in every content file |
| Add a game | `MiniGame` class + `Catalog` line + `content/games/<id>/` | Yes, one class | Generic game screen with touch-to-canvas mapping, fuzzing, golden frames, rewards from data |
| Add a need, or change what the pet asks for | `needs.json` | No | Bubble, quick-care buttons in the notification, validation |
| Change a UI icon or the font | `content/icons/`, `content/fonts/` | No | Glyph-coverage and size checks, hot-reload |
| Add a mechanic | `MinuteRule` / `SchedulerCheck` + `Catalog` line + its id in a (copied) ruleset file | Yes, one class | Determinism checks; other modes untouched |
| Add a game mode (easy, hardcore, an event) | Copy a ruleset file and edit it | No | All ruleset checks |
| Change sounds, haptics or the scene for an event | `reactions.json` | No | — |
| Add or change a sound | `content/sounds/<id>.json` | No | Validation, hot-reload |
| Add or change a scene, or a prop | `content/scenes/<id>.json`, `content/props/*.sprite` | No | Pose checks, previews, golden frames for every pet |
| Add a screen effect | `ScreenEffect` + `Catalog` line | Yes, one class | Usable in every scene |
| Change the look | `themes/<id>.json` | No | Previews |
| Change the pet's screen (resolution, colours) | `content/screens/<id>.json`, named by a ruleset | No | Screen checks over all content, previews, golden frames |
| Add a finer or more colourful screen without redrawing everything | `basedOn` in `content/screens/<id>.json`; redraws in `props/<screen>/`, `icons/<screen>/`, `pets/<id>/<screen>/` and `games/<id>/<screen>/` | No | Enlarged art for the rest, redraw checks, golden frames |
| Add a screen look (a tint such as green, dot gap, ghosting, scanlines) | `content/looks/<id>.json` | No | Previews; selectable in Settings |
| Add or translate text | `content/strings/<language>.json` | No | English coverage and font glyph checks |
| Rename or retire a pet | `replaces` on the successor | No | Save-fixture protection |
| Change the save format | Field with default; `Migration` if needed | Small | Golden save fixtures |

---

## 14. Build order

1. **`:core` vocabulary and loader first:** Condition, Effect, vars, ContentLoader, Validator and text sprites. Then the rule blocks plus `core-standard.json` (seeded from spec 10), the first pets and activities as data, Left/Right, and the player record (it must be in the first release, §7.4). Gate: the first scenario tests green.
2. **Test harness:** contract tests, scenario DSL, golden frames, balance report. From here on, every addition is covered for free.
3. **`:shared` + `:wear`:** PetRepository, the **retro UI kit** (pixel grid, font, icons, LCD view), the home screen in both layouts (slide strip and pet first, §8.3) with the need bubble, choice screens, generic game screen, reactions, scenes, screens and looks, strings, the sound synthesizer, the pet gestures, pause, **dev panel with time-warp and hot-reload**. Ship standalone.
4. Alarm, `CallNotifier` with **quick-care buttons** and `QuickActionReceiver`, onboarding for the notification and alarm permissions; then tile and complication as retro bitmaps.
5. New content, games and rulesets, each as data or one class.
6. `PetSync` over the Data Layer together with `:mobile` and the merge (§12). The phone runs the pet alone or merged with a watch. There is no phone app before this step.
7. Peer features (§12).
8. The active period (§7.7). It doesn't depend on step 7 and was built before it. Gate: the check that no sound or haptic falls outside the period.

---

## 15. What changed from revision 2, and why

| Revision 2 | Now | Why it makes adding and changing easier |
|---|---|---|
| Species as Kotlin tables; evolution extras as lambdas | Pets as self-contained data folders (no inheritance between pets); conditions in the shared vocabulary; `CustomCondition` as escape hatch | Non-programmers can add pets; no rebuild for content; downloadable packs and visiting pets become possible |
| Activities as Kotlin classes | Activities as data (`effects`), with `CodeActivity` for unusual ones | A new food or toy is a file copy |
| Game rewards in Kotlin (`reward()`) | Rewards as effects in `game.json` | Game balance and new unlocks change without code |
| A monolithic engine; "a new mechanic = edit engine lines" | Named rule blocks listed in complete, self-contained ruleset files (no inheritance), seeded from spec 10 but free to change | New mechanics and modes are data edits plus at most one class, and the order is visible in one file |
| New counter = new `PetState` field | Declared `vars` with defaults, bounds and reset rules | New progression and unlock ideas need no code or schema change |
| Feedback in UI code | `reactions.json` | Sound, haptic and animation tweaks are data |
| Games driven by the toy's A/B/C buttons on the 32×16 LCD | Direct touch: `GameInput` (tap at canvas coordinates, optional rotary, back) on a canvas each game declares | Games are designed for a touchscreen, and a new game needs no screen code |
| No interaction design | §8: direct touch only, a data-driven home screen and need bubble (`needs.json`), quick care from notifications through the same `PetRepository.submit`, and a retro UI kit driven by content | New activities, needs, icons and fonts show up in the UI with no UI code |
| PNG sprites converted at build time | Text `.sprite` files (PNG import tool optional) | Readable diffs; hot-reloadable; parsed in pure Kotlin |
| Tests written by hand; spec 10's conformance vectors as the gate | Contract tests over all content, golden frames, game fuzzing, scenario DSL, balance report | Every addition is covered by default |
| No dev tooling | Dev panel: time-warp, skip-to-event, state editor, hot-reload, save export | Seconds instead of hours to see a change on the watch |
| Saves versioned only | Tolerant decoding, JSON migrations, golden save fixtures, `replaces` aliases | Renames and schema changes stay safe |

**Kept from revision 2:** four Gradle modules; the pure deterministic engine and catch-up; the single `PetRepository`; one wake-up; DataStore; no DI framework (`AppGraph`); the generic LCD game screen; the networking seams; no networking code yet.

**Costs and risks this revision accepts:**
- **A small data language to maintain.** It is kept closed (nine conditions, five effects), with Kotlin as the escape hatch. Watch for pressure to add loops or arithmetic: that pressure means "write a code block".
- **Compile-time checking of content is replaced by the validator.** It must give precise errors and run in the build and at debug start-up; it is part of step 1, not an afterthought.
- **Runtime content loading.** The JSON is a few tens of KB, parsed once per process and cached. Its cost on the watch's cold start should be measured with the Macrobenchmark setup in 22 §5.
- **Creative freedom needs its own definition of "correct".** With no original to match, the scenario tests and the balance report are what say the game behaves as intended. Keep them current, and treat a change to them as a design decision.
- **The merge is the hardest part to get right.** It depends on exact determinism across devices and app versions. The merge tests (§11) and the content and version check (§12) are what keep it safe.
- **The hot-reload path** uses `run-as`, which works only on debuggable builds. It never ships in release builds.
