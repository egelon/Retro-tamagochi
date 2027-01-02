# CLAUDE.md

Retro-tamagochi is the repository of **Digital Pet** (`com.egelon.digitalpet`), a retro-inspired virtual pet for **Wear OS** (any Wear OS 3+ watch; reference device: Samsung Galaxy Watch5 Pro) with an optional **Android phone** app. It is sideloaded for now and keeps no backup. It has its own name, characters and art. The original 1990s toy is a reference and starting point, not something to match exactly.

## Programming language

- **Kotlin** for all code: the watch app, the phone app and the shared core. Do not add Java.
- **Jetpack Compose** for UI (Compose for Wear OS on the watch), built from the project's own retro UI kit rather than Material visuals.
- **Gradle Kotlin DSL** (`*.gradle.kts`) with a version catalog for the build.
- **JSON** (the loader accepts comments and trailing commas, but we write no comments, see below) and text `.sprite` files for game content in `content/`. Files and folders are named after their id (`forest:mossling` → `forest-mossling`).

## Project decisions

- **The architecture is the whole specification.** Implement what `docs/architecture.md` describes, based on it and only on it. Do not deviate from it and do not add anything that is not in it.
- **Two apps, both in Kotlin:** an Android phone app (`:mobile`) and a Wear OS app (`:wear`).
- **Every debug APK must be built and sent to the chat.** After each change to the apps, run `./gradlew :wear:assembleDebug :mobile:assembleDebug` and send both APK files to the user in the conversation. APKs are never committed.
- **Do not add comments to the code.** This covers Kotlin, Gradle scripts, XML, JSON content and `.sprite` files. Names and structure carry the meaning; explanations go in `docs/architecture.md`.
- **The folder structure reflects the architecture.** Create the folders of architecture §3 and §3.1 (`content/`, `core/`, `shared/`, `wear/`, `mobile/` and their packages) and put every piece of code in the folder the architecture gives it.
- **Subagents may be used** for independent pieces of work.

### Test devices

| Device | App | What it requires |
|---|---|---|
| **Samsung Galaxy Z Fold 8** (foldable phone) | `:mobile` | The app must follow the foldable best practices of Google's official developer documentation (developer.android.com, "Large screens and foldables"): never lock the orientation or the aspect ratio, stay resizable and in multi-window, choose the layout from window size classes and not from the device type, react to folding features (hinge, tabletop and book posture) through Jetpack WindowManager, keep content off the hinge, and keep the state when the device folds, unfolds, rotates or resizes |
| **Samsung Galaxy Watch5, 44 mm** (round, 450×450 px), connected | `:wear` | Everything in architecture §8 at this size. The architecture's reference device, the Watch5 Pro, has the same resolution |

**The app must work in every screen orientation and layout:** cover screen and main screen, folded, half-folded and unfolded, portrait and landscape, split screen and free-form windows.

## The architecture is mandatory

**During development you must adhere to the software architecture in [`docs/architecture.md`](docs/architecture.md).** Read the relevant section before changing code or content. If a task seems to need something the architecture does not allow, stop and ask, or update `docs/architecture.md` in the same change with the reason. Never silently diverge.

### Where things are

| Path | What it contains |
|---|---|
| `docs/architecture.md` | **The architecture** (binding). §1 goals; §2 overview diagram; §3 repository layout; §4 content formats (pets, activities, games, rulesets, reactions, themes, animation as poses, props, scenes and effects, the pet's screen and its looks, text, sounds); §5 the condition/effect/variable vocabulary; §6 code blocks and `Catalog.kt`; §7 engine and runtime (time, wake-ups, actions, the player record and family tree, pause, active period); §8 interaction design (direct touch, need bubble, quick care from notifications, retro UI kit, game input); §9 save compatibility; §10 dev tools; §11 automatic checks; §12 watch–phone sync (both devices run the pet and their action logs merge) and networking seams; §13 cookbook ("how to add X"); §14 build order; §15 change history |
| `docs/mockups/` | Screen mockups on a Galaxy Watch5 Pro: `galaxy-watch5pro.png` and its source `galaxy-watch5pro.html` (open in a browser), and `small-screens.html`, which compares home screen layouts on small round, large round and square watches. Placeholder art; the layout follows architecture §8 |
| `research/` | Background research, read-only reference. `00-README.md` and `01`–`06`, `10`: how the original toy works (`10-implementation-spec.md` seeds the first rules). `20-wearos-README.md` and `21`–`25`: Wear OS development (languages and architecture, install and debugging, battery and memory, input, phone companion and device specifics) |
| `content/` | All game content as data: `rulesets/`, `pets/<id>/` (`pet.json` + `.sprite`), `activities/`, `games/<id>/`, `scenes/`, `props/`, `screens/`, `looks/`, `sounds/`, `strings/`, `needs.json`, `names.json`, `reactions.json`, `themes/`, `icons/`, `fonts/` |
| `core/` (`:core`) | Pure Kotlin, **no Android dependencies**. Packages: `model/` (PetState, Action, PetEvent), `lang/` (Condition, Effect, interpreter), `content/` (loader, validator, sprite parser), `engine/` (PetSimulation, ruleset runner), `catalog/` (`Catalog.kt` + one file per code block), `pixel/` (PixelFrame rendering: home view, scenes, games). Tests: contract tests, scenarios, balance report, golden save fixtures |
| `shared/` (`:shared`) | Android library used by both apps: `AppGraph`, `PetRepository` (DataStore), `CallAlarm`, `CallNotifier`, `QuickActionReceiver`, `BootReceiver` (receivers declared once in its manifest), ViewModels, `GameScreen`, the retro UI kit (`ui/retro/`, plain Compose only), the reaction player, and the dev panel (in `src/debug/`). Packages `content/` as assets |
| `wear/` (`:wear`) | Thin Wear OS app: screens and navigation (with the Wear Compose containers), tile, complication, ambient handling |
| `mobile/` (`:mobile`) | Thin phone app: screens, optional widget. Runs the pet too, on its own or merged with a watch (architecture §12). Built together with `PetSync` (architecture §14); same `applicationId` and signing key as `:wear` |

Steps 1–6 and 8 of the build order (§14) are implemented; step 7 (peer features) is not. Two content packs exist: `classic` and `pocket` (fire lizards on a colour screen based on the classic one, architecture §4.7). Three modes use them: `core:standard` (Classic), and in the Colour category `core:vivid` (the classic pets redrawn for the colour screen) and `pocket:standard` (Lizard).

### Commands

| Command | What it does |
|---|---|
| `./gradlew :core:test :shared:testDebugUnitTest :wear:testDebugUnitTest :mobile:testDebugUnitTest --parallel` | All tests. The app tests also save a picture of every screen in `wear/build/screens/` and `mobile/build/screens/`; look at them after a UI change |
| `./gradlew :core:balanceReport` | Balance report |
| `./gradlew :wear:assembleDebug :mobile:assembleDebug` | Both debug APKs, in `<module>/build/outputs/apk/debug/` |

### Rules to follow

- **Dependency direction:** `:wear` / `:mobile` → `:shared` → `:core`. `:core` depends only on the Kotlin stdlib and kotlinx.serialization. There are exactly four Gradle modules; don't add one without updating the architecture.
- **Content is data, behaviour is named code blocks.** Pets and their poses, evolutions, numbers, simple activities, game rewards, needs, reactions, scenes, props, screens, looks, sounds, text, icons, fonts and themes go in `content/`. Kotlin is only for rules, scheduler checks, games, unusual activities, custom conditions/effects and screen effects. Each is an object with an `id`, listed in `core/.../catalog/Catalog.kt` and referenced from data by id.
- **No inheritance** between pet files or between ruleset files. Every file is complete; variants are copies.
- **Keep the vocabulary closed** (§5). Logic that does not fit belongs in a catalog code block, not in a new condition or effect type, unless the architecture is updated.
- **The engine is pure and deterministic.** Time enters only as a `now` argument; randomness only from the project's seeded `Rng` stored in `PetState`. No Android or I/O in `:core`.
- **One way to change the pet:** `PetRepository.submit(Action)`, from the UI, notifications, the dev panel and, later, the network alike. The other device's actions arrive through `PetRepository`'s merge, which replays them with the simulation (§12). Nothing runs in the background. Every entry point catches up, saves and schedules one wake-up.
- **Interaction (§8):** direct touch only; tap must be enough for everything, including every game. Rotary is optional. No horizontal swipes for navigation; the only gestures are stroking the pet and swiping poop away, inside the pet's screen, each with a tap path. No long-press-only actions, no emulated A/B/C buttons. All screens use the retro UI kit on one pixel grid.
- **One pet at a time**, saved with the player record in one `SaveFile` (§7.4).
- **Saves stay compatible (§9):** ids are permanent (use `replaces`), new fields get defaults, schema changes need a migration, and the golden save fixtures must keep loading.
- **Tests:** every change keeps the contract tests, scenario tests and golden frames green. An intended behaviour change updates its scenario test or golden frame in the same commit.
- **Assets are original.** No ROMs, ROM-derived binaries, or art, names or sounds from the original toy (research/00-README §5). The original's mechanics and numbers may be used as a starting point.
