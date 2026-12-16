# Research: how the original 1990s Tamagotchi worked under the hood

This folder documents, as exactly as the available evidence allows, how the original Bandai Tamagotchi works from a software and gameplay point of view. It covers the 1996 Japanese "P1", the 1997 English/international P1, and the 1997 "P2" (*Shinshu Hakken!! Tamagotchi*), with short notes on later 1990s models. The goal is a **retro-inspired game** in the Android/Kotlin app in this repository, with its own name, characters and art. This research describes the original as exactly as possible so it can serve as a **reference and starting point**: the app's first rules are seeded from it, and the project then takes creative freedom (see `../docs/architecture.md`).

**Start with `10-implementation-spec.md`** if you are building the app. Read files 01–06 for evidence, sources and disputes.

**Building for a Wear OS watch?** Files 20–25 cover how to build, install, debug and structure a Wear OS app and its phone companion (target device: Samsung Galaxy Watch5 Pro). Start with [`20-wearos-README.md`](20-wearos-README.md).

---

## 1. Index

| File | What it covers |
|---|---|
| [01-hardware-clock-and-time-engine.md](01-hardware-clock-and-time-engine.md) | The hardware and the time engine. Epson E0C6S46 4-bit MCU at 32.768 kHz; 32×16 LCD plus 8 icon segments; three buttons; piezo buzzer with 8 pitches. Only two interrupts are used: a 1 Hz clock that advances the real-time clock and runs the per-minute handler, and a 36.6 Hz timer for sound, buttons, animation timing and the RNG nibble. Also: the per-minute processing order and the single-slot event scheduler (§4.9), sleep and age rules, clock-set mode as the only pause, the full RAM map, the measured buzzer sequences for every event (§7.2a), and the HLMOD "power-save dim". |
| [02-lifecycle-hatching-and-evolution.md](02-lifecycle-hatching-and-evolution.md) | The life cycle. Egg (5 min after the clock is set); baby (65 min including a 5-min nap); child, teen, adult, secret. Covers the exact RAM written at new egg, hatch and each evolution (§3.2a), the growth-chart table walk on cumulative care and discipline mistakes (§4), the per-character P1 master table (§5), the P2 roster and slot mapping (§6), death causes, lifespans and death screens (§7), and sleep tables and mechanics for the Angel, Mori, Umi and Osu/Mesu models (§8). |
| [03-stats-needs-and-care-mechanics.md](03-stats-needs-and-care-mechanics.md) | The care simulation. Hunger and happy meters (nibbles, 4 units per heart); meal, snack and game effects; discipline and the 4-bit "gate" that limits misbehaviour calls; weight; attention calls and care mistakes (the 14-min window, the re-arm rule behind the "oldie strat", the 64-min lights window); poop (up to 8; the 8th causes sickness); the sickness counter; medicine; neglect and untreated-sickness death timers; a reconstruction of the per-minute pseudocode. |
| [04-ui-buttons-menus-and-minigames.md](04-ui-buttons-menus-and-minigames.md) | The player-facing interface. Buttons and chords, the icon cursor (wraps to "none" after Discipline), menu idle timeouts (10 s and 15 s), the per-screen button map, every care action and its refusal rules, the Meter pages, the death-screen controls, the factory test, and the minigames. P1 Left-or-Right is the most detailed: the pre-decided round outcome, (t+1)/16 odds, a measured RNG bias and a 0.33 s delay iteration. Also P2 Higher-or-Lower and the later models' games. |
| [05-graphics-screen-and-retro-lcd-rendering.md](05-graphics-screen-and-retro-lcd-rendering.md) | **Part A:** the LCD (32 Hz multiplexed 1/16 duty, contrast register, segment mapping), the ROM tile format (8-px LBPX column strips, 16×16 characters as two 16×8 halves), measured sprite sizes, and screen coordinates captured from the running ROM (poop cells, skull, Z, clock, menus, meters; §A7.3). **Part B:** how to recreate the look on Android: a logical 32×16 framebuffer, Compose Canvas or AGSL shader, dot gap and ghost dots, LCD response smear, shadow offset, palettes, procedural transitions, and a pipeline for authoring original 1-bit sprites. |
| [06-firmware-emulation-and-version-history.md](06-firmware-emulation-and-version-history.md) | The evidence base: every emulator and reverse-engineering source (tamalib/TamaTool, MAME, rhubarbtart's ROM notes, agg23's disassembly) and ROM provenance. Then the firmware-derived mechanics, a table of firmware-vs-fan conflicts, a methodology for using an emulator as a test oracle, and the release history of all 1996–1999 models plus the 2017+ replicas and how they differ. |
| [10-implementation-spec.md](10-implementation-spec.md) | **The developer spec.** Complete state model with ranges and initial values; the tick and scheduler model with Kotlin-style pseudocode; offline catch-up; a table of every constant with confidence and source; per-character tables; growth charts with Mermaid diagrams; the UI state machine and per-screen button map; minigame rules; death conditions; the display spec and Android LCD rendering approach; sound sequences; P2 deltas; open questions with resolution methods; conformance test vectors from the executed-ROM runs; and the IP note. §3.7 lists the interaction and edge-case rules (overlapping needs, calls and sickness during sleep, evolution while sick, midnight, clock changes), and the closing "Adversarial review log" records every correction made in the final review. |

---

## 2. Executive summary: how the original Tamagotchi works

**Hardware.** A Seiko Epson E0C6S46: a 4-bit microcontroller with 6,144 × 12-bit ROM and 640 nibbles of RAM, clocked from a 32.768 kHz watch crystal. It drives a 32×16 monochrome dot-matrix LCD plus 8 fixed icon segments (Food, Light, Game, Medicine / Flush, Meter, Discipline, Attention), three buttons and a piezo buzzer, from two LR44 cells. The P2 uses identical hardware with a different ROM.

**Time.** The toy keeps a real-time clock: 1 game day is 1 real day, and nothing is compressed. A 1 Hz interrupt advances the seconds; at each minute rollover it runs a fixed list of **per-minute countdowns**: hunger heart, happy heart, poop, sickness, evolution, call windows, neglect and the baby's nap. These run **only while the pet is awake**, so nothing happens overnight. A separate foreground **scheduler** turns those counters into at most one event at a time, in a fixed priority order: sleep, death, evolution, poop, sickness, hunger, happy, discipline call, care-mistake timeouts. The only pause is the clock-set screen. Changing the clock never fast-forwards the countdowns; it only moves the time of day, which can trigger sleep or wake. Each wake-up adds one year of age, and that is the basis of the "oldie strat" exploit.

**Life cycle.** The egg hatches 5 minutes after the clock is set. The baby lives 60 awake minutes plus a 5-minute nap: it always evolves 65 minutes after hatching, and it cannot get care mistakes. Every later stage has a per-character evolution countdown in awake minutes (child 1380, good teen 2220, bad teen 1380), so the folk rule "teen at age 3, adult at age 6" is only a consequence of these timers. At each evolution the firmware scans a growth chart from worst to best outcome, using two **cumulative** counters: care mistakes and discipline mistakes. Hidden "type 1/type 2" teen variants select the adult chart. Exactly one path leads to the secret character: a never-disciplined child that becomes a type-2 good teen, then a special Maskutchi, which transforms 4 days later.

**Needs.** Hunger and happy are nibbles from 0 to 15; one heart is 4 units. Each meter loses one heart every N awake minutes, with N set per character (for example 50/60 for the child and 81/91 for the best adult). When a meter is already empty and its timer fires again, the pet **calls**: one ≈4.9 s beep motif plus the attention icon. If the call is not answered within 14 minute ticks (fans say "15 minutes"), a **care mistake** is booked. Every later expiry re-arms the window, so heart intervals of 14 minutes or less can never produce mistakes. Falling asleep with the lights on is also a call; that window is **64 minutes**, not the 15 the fans quote. Discipline calls ("misbehaving") are scheduled every 6–7 heart drops and filtered by a 4-bit accumulator, so the original calls only about as often as needed to fill the meter (4 calls for the child). Ignoring one is a **discipline mistake**, not a care mistake.

**Poop, sickness, death.** The pet poops every 180 awake minutes (the baby every 25). Up to 8 poops can pile up, and the 8th makes the pet sick. Sickness is mainly a **per-character countdown** (for example 990 awake min for the child, 3900 for the best adult). Each snack also takes 1 minute off it, which is why snack-spamming makes a baby sick. A sick pet refuses meals and games but still eats snacks, and needs 1–3 medicine doses depending on the character. The pet dies at the **3rd sickness in one stage**; for adults this is "old age". It also dies after **352 awake minutes left sick**, **720 awake minutes with an empty meter**, or **5 care mistakes in old age**. Old age begins when an adult's own evolution countdown runs out: from then on, each wake-up shortens both heart intervals by a quarter, down to 3 minutes, and the death animation includes laying an egg. With perfect care the best adult reaches about age 21–22, and the secret character about 25.

**Interaction frequency.** An attentive owner is pinged roughly every 1–2 awake hours. A full meter lasts 3–6 hours, poop comes every 3 hours, there is one bedtime call per night, and a few discipline calls per stage. The first hour (the baby) and old age are intense, with hearts falling every few minutes. Everything is deterministic except the minigame.

**Minigame.** P1 "Left or Right": 5 rounds; win 3 and the pet gains a happy heart; every completed game costs 1 weight. Each round's outcome is decided at the start of the round, before the player guesses, by adding a per-character constant to a 4-bit counter that ticks at 36.6 Hz. Maskutchi is the easiest partner (75 % per round in theory) and Kuchipatchi the hardest (37.5 %). Real odds run a few points lower, because the counter is coupled to frame timing. P2 replaces it with "Higher or Lower" on the numbers 1–9.

**Screen.** 512 one-bit dots, sprites built from 8-pixel-tall columns: characters up to 16×16, small objects 8×8. Poops fill 8×8 cells from the bottom-right; the skull and Z sit in the top-right cell. Lights-off turns every dot on and leaves only an inverted Z. Evolution uses a dithered fade to black. The app should render a logical 32×16 framebuffer through an LCD-look shader or Canvas, with visible dot gaps, faint "off" dots, a slight response smear and a shadow on a printed-card background of its own design.

**Commonly repeated fan lore the firmware contradicts:**

| Fan claim | Firmware |
|---|---|
| The lights window is 15 min | 64 min |
| At most 4 poops; poop gradually causes sickness | Up to 8; only the 8th causes sickness |
| Evolution pauses while sick | It keeps counting |
| Kuchipatchi is the easiest game partner | It is the hardest; Maskutchi is the easiest |
| Old age caps at 6/7 min per heart | 3/3 is the floor |
| B shows the age on the death screen | C does |
| A sick pet refuses snacks | It eats them |
| Babies make care mistakes | They cannot |

---

## 3. Confidence summary

Tags used across the folder: **[FW]** firmware or emulator evidence, **[MCU]** chip datasheet, **[MAN]** official Bandai material, **[FAN]** fan consensus, **[SPEC]**/**ASSUMPTION** inference. Each is rated HIGH, MEDIUM or LOW.

### 3.1 Firmware-proven and executed on the P1 ROM (HIGH)

These were confirmed by running the P1 (English/World) ROM in tamalib with RAM, I/O and buzzer logging (gap-fills #2 and #3):

- awake-only countdowns;
- per-minute order and the single-event scheduler priority;
- interrupt configuration (1 Hz + 36.6 Hz);
- hatch at 5 min; baby nap, poop and sickness timeline;
- RAM written at new egg, hatch and evolution;
- cumulative care and discipline mistakes;
- the 14-min empty-heart window with re-arm, and the 64-min lights window;
- discipline gate carry-over (4 vs 3 child calls);
- old-age shrink to a 3-min floor;
- evolution continues while sick;
- snack −1 on the sickness counter; a sick pet still eats snacks;
- the 8th poop causes sickness; up to 8 poops drawn;
- the death timers (720 neglect, 352 sick, 3 sicknesses, 5 old-age care mistakes, counted only in old age);
- medicine dose arithmetic;
- game carry = player win, the measured RNG bias and the 0.33 s delay iteration;
- all buzzer sequences;
- the mute flag;
- screen coordinates and sprite sizes for the egg, baby, child and teen, poops, skull, Z, clock, menus and meters.

### 3.2 Firmware, static reading only (MEDIUM-HIGH)

From agg23's disassembly and rhubarbtart's notes, not executed:

- menu idle timeouts (10 s / 15 s);
- cursor wrap to "none";
- which icons work while asleep;
- the death-screen C button;
- the automatic game restart;
- the factory test;
- the flush wipe mechanism (16 × 2-px scroll of a wave band);
- events aborting open screens;
- the HLMOD power-save mechanism (≈2.4 s; its visible effect is LOW-MEDIUM);
- added by the final spec review: the discipline-call window starts at 1 (14 minute ticks, like the empty-heart call); discipline mistakes saturate at 15; a wake-up ends the scheduler pass; each game round is decided at the start of the round, before the guess; the baby's nap plays the normal call motif; a meal updates the food-menu default even when refused; the poop animation is shown with the lights forced on.

### 3.3 Datamined ROM tables (values HIGH, meanings MEDIUM-HIGH)

- per-character stats: sleep hours, heart intervals, sickness and evolution times, medicine doses, weights, discipline cadence, game parameters, bites per meal;
- growth-chart thresholds. These come from one reverse engineer, but they match the Tamagotchi Wiki's "original" chart, and several paths (child → good teen → Maskutchi → secret) were executed.

### 3.4 Fan consensus only (MEDIUM, sometimes LOW)

- **P2:** everything except the hardware, namely the character stats by slot equivalence, the Higher-or-Lower rules (start at 5, ties win, carry-over), the V1/V2 Japanese series difference and the English P2 death screen (UFO);
- **Japanese P1:** its differences from the analysed English ROM (Oyajitchi, rice meal, ghost-and-grave screen);
- character appearances, egg designs and printed background cards;
- release dates (the US P1 date is disputed: 1 May vs 28 May 1997);
- Bandai's age-at-death rating scale;
- the fan-GIF timing of the evolution fade.

### 3.5 Unknown (ASSUMPTION defaults in the spec)

- the idle-walk cadence and step pattern;
- per-frame durations of the care animations, egg wobble, Z and stink toggles, and flush speed;
- the end-of-game tally layout; where the skull and Z go when poop #2 occupies their cell;
- the medicine-dose constants of the 1- and 3-dose characters (only needed when a pet evolves part-way through a treatment);
- the child-stage care-mistake threshold, where one hands-on tester disagrees with the ROM table (2 vs 3);
- whether events abort the Meter screen;
- the P2 game RNG and perfect bonus;
- all P2 V2 growth thresholds;
- the JP P1 ROM;
- the visibility and timing of the power-save dim (2.4 s firmware vs 5 s Wiki);
- the sub-second race between sickness and evolution, which is effectively random on real hardware.

Section 12 of the spec lists each with a default value and a way to resolve it.

---

## 4. How this research was produced

The research was produced by a multi-agent workflow:

1. **Six topic researchers**, one per file 01–06, searched the web and shallow-cloned public repositories (tamalib, TamaTool, MAME, fpga-tamagotchi, pygotchi/tamaR, ArduinoGotchi, agg23/tamagotchi-disassembled, libretro shaders). Downloaded content was treated as untrusted data. The researchers read source code, rhubarbtart's P1 ROM notes, the Epson datasheet and manual, the Tamagotchi Wiki (through the MediaWiki API), thaao.net, mimitchi.com and other fan references. Each tagged its claims by evidence class and confidence.
2. **An adversarial verifier per topic** independently re-fetched the cited sources, checked every major claim, and wrote corrections and a verification log at the end of each file. Several fan claims were downgraded and several firmware readings re-derived.
3. **A completeness and consistency critic** compared the six files and listed contradictions and gaps between them. Examples: the 14- vs 15-minute call window, the lights window, the game odds, whether evolution pauses while sick, sprite sizes, poop capacity and death-screen buttons.
4. **Gap-fill researchers** resolved the critic's list:
   - **Gap-fill #1** read the P1 disassembly statically. It settled the game-odds branch direction, the call re-arm rule, the death thresholds, the death-screen button, the old-age trigger and the flush mechanism.
   - **Gap-fills #2 and #3** rebuilt a P1 ROM image from the opcode column of the public annotated disassembly and ran it headless in tamalib, with RAM, I/O and buzzer logging. That turned most remaining disputes into measured results (all edits are tagged "gap-fill #2/#3"). The ROM image was used only as a measuring instrument; no ROM bytes or sprite bitmaps appear in these files.
5. **A synthesizer** read all six files in full, together with the gap-fill reports, and wrote this README and `10-implementation-spec.md`. The spec preserves the resolved values, points every number to its source section, and turns each remaining unknown into a flagged ASSUMPTION.
6. **A final adversarial spec reviewer** checked `10-implementation-spec.md` against files 01–06, re-fetched rhubarbtart's `stats.txt` and `tama_notes.txt`, and re-read the relevant routines of agg23's disassembly. Every per-character constant and growth-chart row matched. It fixed bugs in the offline catch-up pseudocode (minutes replayed after a death; awake checks delayed after a wake-up; no guard for a stopped clock), a snack-formula typo and the game-round decision point. It resolved three former assumptions by static reading (discipline-call window, discipline-mistake saturation, baby nap sound), and added an edge-case table and new test vectors. The log at the end of the spec lists all 22 items and what remains open.

**Caveats.** All firmware work concerns the **English/World P1 ROM**. No P2 or Japanese P1 ROM has been analysed publicly. Wiki and fan values sometimes describe the 2017+ replicas, which run different rules; the files flag those cases. Scratch harnesses used during the gap-fills lived in a temporary scratchpad and are not part of this repository.

---

## 5. IP and legal note (short)

The app may borrow and adapt the original's **mechanics** (game rules are generally not protected the way code and art are) but must be original in **assets**. That means its own name (not "Tamagotchi", a Bandai trademark), its own characters, sprites, icons, background card and jingles. No ROM, ROM-derived binaries or GPL emulator code should be shipped or committed. Emulators and a legally obtained ROM may be used offline only as a test oracle. See spec §13. This is not legal advice.

## Sources

The full source lists are in each file's "Sources" section. The principal ones:

- agg23/tamagotchi-disassembled: https://github.com/agg23/tamagotchi-disassembled
- jcrona/tamalib: https://github.com/jcrona/tamalib
- jcrona/tamatool: https://github.com/jcrona/tamatool
- MAME: https://github.com/mamedev/mame
- rhubarbtart's P1 hacking log and notes: https://rhubarbtart.neocities.org/p1hackinglog.html
- Epson E0C6S46 Technical Manual: https://download.epson-europe.com/pub/electronics-de/asmic/4bit/62family/technicalmanual/tm_6s46.pdf
- Tamagotchi Wiki: https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)
- thaao.net: https://thaao.net/tama/p1/
- mimitchi.com: https://www.mimitchi.com/html/q2.htm

## Open questions / uncertainties

See §3.5 above and `10-implementation-spec.md` §12. The most important open items are the unanalysed P2 and Japanese P1 ROMs, the animation cadence, the exact feel of the game RNG, a few static-only UI behaviours, and the power-save dim.
