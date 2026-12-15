# Firmware/emulation evidence & 90s version history

> Scope: what the *actual firmware* of the first-generation Bandai Tamagotchi (1996 "P1", 1997 "P2") tells us. The evidence comes from emulators that run the real ROM (TamaLIB/TamaTool, MAME) and from published ROM disassembly notes. Part B is a release history of all 1996-1999 Bandai vintage Tamagotchi and of the modern replicas.
>
> Audience: developers re-implementing the P1/P2 mechanics in a Kotlin/Android app (`/home/user/Retro-tamagochi`).
>
> **Copyright note:** this document has no ROM bytes, no sprite bitmaps and no disassembly listings. It does have RAM addresses, game constants (minutes, counts, thresholds), and ISA/hardware facts from public datasheets and open-source emulators.

## Evidence tiers used in this document

| Tag | Meaning |
|---|---|
| **[FW]** | From firmware: open-source emulator code that runs the real ROM, or ROM disassembly/datamining notes published by a reverse engineer |
| **[MAN]** | From an official Bandai manual or packaging |
| **[FAN]** | Consistent fan-community consensus (Tamagotchi Wiki/Fandom, TamaTalk, etc.) |
| **[SPEC]** | Speculation, inference by this author, or conflicting sources |

Confidence: **HIGH** = directly visible in code or primary notes, or several sources agree. **MEDIUM** = a single good source, or inferred from strong evidence. **LOW** = speculative or conflicting.

---

## 0. Executive summary (the 15 most useful facts)

1. **CPU and clock.** P1 and P2 run on a Seiko Epson **E0C6S46** 4-bit MCU clocked from a **32.768 kHz** crystal (OSC1). It has 6144×12-bit ROM, 640×4-bit RAM and 2×80×4-bit display RAM. The LCD is **32×16 pixels plus 8 icon segments**. [FW, HIGH] (tamalib `cpu.h`/`README`, MAME `e0c6s46.cpp`, MAME `hh_e0c6200.cpp`)
2. **P2 is the same game.** MAME says Generation 2 "is on the exact same hardware. It's nearly the same game, they only changed the graphics." The P2 does have a different mini-game (Higher or Lower), so "nearly" matters. [FW for hardware, HIGH; FAN for the game difference, HIGH]
3. **Time is counted in "awake minutes".** The game is a large state machine driven by timer interrupts. The interrupt handler sets flags and the main loop polls them. Almost every gameplay countdown is a per-minute counter in RAM. The RE notes state explicitly that the **evolution countdown does not decrement while the pet is asleep**. That hunger, happiness, poop and sickness also pause during sleep comes from the reverse engineer's own simulator (`timeline.py`, which she reports as "very accurate") and matches fan observation; the notes themselves do not state it for those counters. [Evolution: FW, HIGH. Others: ~~FW-model + FAN, MEDIUM-HIGH~~ **FW HIGH (gap-fill #3: per-minute handler 0xC82 returns early while asleep; tamalib RAM watch; 01 §4.9)**] (rhubarbtart `tama_notes.txt` + `timeline.py`; *verifier correction: the hacking-log page itself does not describe the awake-only rule*)
4. **Hatching.** The egg hatches **5 minutes after the clock is set** (RAM `0x07C` counts down from 5, once per minute). [FW, HIGH; FAN agrees]
5. **Babytchi.** It evolves after **60 awake minutes**. It naps 40 minutes after hatching for **5 minutes**, so evolution comes about **65 wall-clock minutes** after hatching. Its first poop is at **15 min**, then one every **25 min**. Heart loss is **3 min** (hunger) and **4 min** (happy). [FW, HIGH]
6. **Poop interval** for every non-baby character is **180 awake minutes** (3 h). [FW, HIGH]
7. **Per-character constants.** Every character has its own wake hour, sleep hour, hunger interval, happy interval, base time to sickness, number of shots to cure, weight floor and ceiling, time to evolution, discipline-call countdown, initial discipline, mini-game win probability and bites per meal. All of these were datamined from the P1 ROM (full table in §8). [FW, HIGH]
8. **Old-age neediness.** Once an adult has passed its time-to-evolution countdown, both heart intervals shrink at every wake-up by `t ← t − floor(t/4)`. That is roughly ×0.75 per in-game day. Example for Mametchi hunger: 81 → 61 → 46 → 35 → 27 → 21 → 16 → 12 → 9 → 7 → 6 → 5 → 4 → 3 minutes. The routine (0xF3D, called only from the wake-up handler at 0xF31/0xF33 when 0x050 = F and the countdown 0x210–212 = 0) has **no floor or step limit**, so it stops only at the fixed point 3; the countdown never reloads. [FW, HIGH; gap-fill static trace, see 02 §3.5]
9. **Evolution is a table walk.** Each growth chart is a list of (care-mistake threshold, discipline-mistake threshold, target) entries, ordered from the *worst* outcome to the *best*. Both counters are **cumulative** across the child and teen stages. [FW, HIGH]
10. **Discipline** is a 4-bit value from 0 to 15. Each correct scold adds **+4**, and 4 × 4 = 16 is clamped to 15 (shown as 100%). A per-character countdown of hunger/happy heart decrements (6 or 7) triggers a "should I call for discipline?" check. The check uses an accumulator: `m214 ← discipline + m214 + 1`, and if that exceeds 15 the call is skipped. At 100% discipline no call ever happens. [FW, HIGH]
11. **Mini-game outcome is pre-decided by an RNG.** On P1 the Left-or-Right result of each round is decided by a free-running 4-bit counter (RAM `0x05A`, incremented on every programmable-timer interrupt) plus a per-character constant. Which way the player guesses does not affect the odds. Win chance per round is **(t+1)/16: 56.25% for most characters, 75% for Maskutchi (easiest) and 37.5% for Kuchipatchi (hardest)**. The older datamined figures 50 / 31.25 / 68.75% (`rip.py`) invert the branch; see §9.9. [FW, HIGH, static code reading]
12. **Two counters can kill the pet.** Adults that cannot evolve further keep a separate care-mistake counter (RAM `0x04F`), and **5** mistakes kill them. A per-stage sickness counter (RAM `0x049`) kills the pet at **3**. [FW + FAN, HIGH for both thresholds] The Tamagotchi Wiki *Death* page independently says that adults on the original "will die after five care mistakes", that three sicknesses in one growth stage (baby excluded) kill the pet on most vintage releases, and that old-age lifespan is "dictated by how long it takes for an adult's third natural sickness to occur". *(verifier: upgraded from MEDIUM)*
13. **The "oldie strat".** If a heart interval falls below **15 minutes**, the code can no longer register hunger/happy care mistakes. A very old adult then stops dying from neglect of hearts. [FW + FAN, HIGH] rhubarbtart found it on a **P2** (Sekitoritchi) and confirmed it in the P1 code. The wiki *Death* page gives the mechanism: "additional calls for attention reset the care mistake timer". *(verifier: upgraded)*
14. **Buttons.** All three are active-low inputs on port K0: **A/left = K02, B/middle = K01, C/right = K00**. **K03** is the tap/vibration sensor, used on Angel and similar models but not on P1/P2. [FW, HIGH]
15. **Icon segments.** Top row: food (meal), light (lamp), game (play), medicine. Bottom row: bathroom (bath), status meter (scales), discipline (shout), attention. [FW, HIGH] (old MAME `tamag1.cpp` comment)

---

# PART A — Reverse-engineering and emulation evidence

## 1. Inventory of primary sources

| Project / source | What it is | What it gives us | Tier |
|---|---|---|---|
| **jcrona/tamalib** (GPLv2) — https://github.com/jcrona/tamalib | Hardware-agnostic E0C6S46/E0C6S48 emulator core in C (about 2,600 lines of `.c`: `cpu.c` 2,326, `hw.c` 162, `tamalib.c` 137, plus headers) | CPU/ISA, timers, interrupts, LCD segment→pixel map, icon map, button wiring, buzzer frequencies | FW / HIGH |
| **jcrona/tamatool** (GPLv2) — https://github.com/jcrona/tamatool | Desktop explorer built on TamaLIB with a realtime RAM editor, ASM debugger, I/O monitor, sprite extractor/importer and save states | ROM file format, ROM type detection (P1/P2/Angel), sprite storage format | FW / HIGH |
| **jcrona/mcugotchi** — https://github.com/jcrona/mcugotchi | TamaLIB on STM32F072 / OpenTama (STM32L072) boards with an SSD1306 or UC1701x screen | Embedded HAL example | FW |
| **GaryZ88/ArduinoGotchi** — https://github.com/GaryZ88/ArduinoGotchi | TamaLIB squeezed into an Arduino UNO (32 KB flash, 2 KB RAM) with a 128×64 SSD1306 OLED | Notes: the pet "will not be alive" until the clock is set; the emulator runs slightly slower than real time; state is saved every 60 min | FW |
| **Almarch/tamaR**, **Almarch/pygotchi** — https://github.com/Almarch/tamaR | R and Python/JS wrappers around TamaLIB with an "automatic care" bot | The bot reads state from the **screen**, not RAM (heart, skull, poop and Zzz sprite matching in 8×8 tiles). It also reports that the circulating ROM behaves like the **1996 original**, not the 2017 replica, because the secret character needs a type-two teen. | FW / MEDIUM |
| Other TamaLIB ports: TamagotchiPalmOS, Tamaputer (M5Stack Cardputer), TamaLIBretro (libretro core) | Ports | Show that TamaLIB is the de-facto reference emulator | — |
| **MAME** `src/mame/handheld/hh_e0c6200.cpp` (current) and the older `src/mame/bandai/tamag1.cpp` (commit b205a9f) — by "hap", thanks to digshadow, Segher, azya | Multi-system driver for E0C6200-based handhelds | Drivers `tama` (Gen 1, World — formerly titled "USA"), `tamag2` (Gen 2, Japan), `tamaang` (Tenshitchi/Angel), `tamamot` (Mothra) plus Digimon etc.; ROM sizes; PCB label; icon list; LCD palette | FW / HIGH |
| MAME `src/devices/cpu/e0c6200/e0c6s46.cpp` | CPU/peripheral device | Memory map, watchdog, clock-timer IRQ rates, LCD driver timing | FW / HIGH |
| **rhubarbtart.neocities.org — "Tamagotchi P1 Hacking"** (2023 analysis of the P1 ROM in Ghidra + MAME debugger) plus attached `tama_notes.txt`, `stats.txt`, `timeline.py`, `utils.py`, `rip.py` | The only public P1 **game-logic** reverse-engineering write-up found | RAM map, per-character constant table, evolution table logic, discipline algorithm, game RNG, aging formula | FW / HIGH-MEDIUM (one person's notes, cross-checked against fan data below) |
| rhubarbtart "P1 ROM dumping log" and "tama misc" pages | Optical ROM-recovery process and datamined stats for Angel, Genjintch, TamaOtch, Yasashii, Morino and Umino (ROMs dumped by azya52 from decap images) | Provenance; comparative stats | FW / MEDIUM |
| **Veryyes/E0C6S46-Ghidra-Processor** — https://github.com/Veryyes/E0C6S46-Ghidra-Processor | Ghidra SLEIGH processor module for the E0C6S46 (rhubarbtart contributed fixes) | Tooling for our own disassembly | Tool |
| agg23/fpga-tamagotchi — https://github.com/agg23/fpga-tamagotchi | E0C6S46 in FPGA (Analogue Pocket / MiSTer) | Independent hardware re-implementation | FW / MEDIUM |
| Epson manuals: E0C6200 Core CPU Manual, E0C6S46 Technical Manual (`tm_6s46.pdf`), E0C6S48 Technical Manual | Official MCU documentation (mirrored on rhubarbtart and Epson Europe) | ISA, timers, LCD driver, I/O registers | Primary hardware docs |
| Natalie Silvanovich: 29C3 (2012) "Many Tamagotchis Were Harmed…", REcon 2013 "Many More Tamagotchis…", PoC‖GTFO glitching article | Hacking of **2010s** Tamagotchi (Tama-Go / Tamagotchi Friends): GeneralPlus GPLB5x, a **6502**-core LCD controller with 1,536 B RAM; SPI figure ROMs; power glitching to dump code | **Not** applicable to P1/P2 hardware. Useful only for method (and it confirms later generations changed CPU completely). | Context |
| Sprite_tm (Jeroen Domburg) "Tamatrix", Hackaday SuperConference, Nov 2015 | Wall of emulated Tamagotchis plus a care AI, built on the 6502-generation ROM | Not P1. Example of an emulator-plus-bot methodology. | Context |

## 2. Provenance of the ROMs

- **How the P1 ROM was obtained.** The P1 ROM in circulation was **optically read from a high-resolution die photograph**. The mask ROM was clear enough to read bit by bit, and the photos are on siliconpr0n (`siliconpr0n.org/map/bandai/tamagotchi-v1/`). [MEDIUM] (tamalib README) *Verifier note:* the TamaLIB author hedges this as "To my knowledge". rhubarbtart's dump log says the original extraction "has not really been documented"; her log is her own later attempt to redo it, not a record of the original dump. The README also says the P2 and other first-gen ROMs were later dumped the same way.
- **Which edition it is.** rhubarbtart calls it "the **English** P1 ROM". MAME titles it *"Tamagotchi (Gen. 1, World)"*; the older driver called it *"Tamagotchi (USA)"*. The character table has index `0xB` = **Bill**, the international secret character (Japan has Oyajitchi instead). [FW, HIGH]
- **File format.** The ROM file is **12,288 bytes**: 6,144 instructions × 16 bits, big-endian. Each 12-bit instruction is padded with 4 zero bits. That is 73,728 real bits, laid out on the die as 3 large blocks × 48 sub-blocks × 512 bits (32 rows × 16 bits). [FW, HIGH] (tamatool README, rhubarbtart dump log)
- **ROMs in MAME.** MAME also has `test.bin`, a second 0x3000-byte ROM on the same die, probably enabled by a test pin. It has a **Gen 2 Japan** ROM (`tamag2`), plus `tamaang` (Tenshitchi no Tamagotchi, E0C6S48, 0x4000 bytes) and `tamamot` (Mothra no Tamagotchi). [FW, HIGH]
- **Other vintage ROMs.** "azya" (github azya52) has since dumped ROMs of several more vintage models from decap images, including Angel, Mothra, Genjintch, TamaOtch, Morino, Umino and Yasashii. rhubarbtart published datamined character stats for these. [FW, MEDIUM]
- **ROM type detection in TamaTool.** TamaTool tells P1, P2 and Angel ROMs apart with a CRC32 over a fixed 0x110-byte window. So distinct P1, P2 and Angel dumps are in public circulation. [FW, HIGH]
- **Original vs replica.** tamaR's author checked a replica-vs-original behaviour difference: the secret character needs a type-two Tamatchi on the original but not on the replica. The circulating ROM behaved like the **1996 original**. [FW, MEDIUM]

## 3. The hardware as the emulators model it

### 3.1 MCU family

| Item | E0C6S46 (P1, P2) | E0C6S48 (Angel, Mothra: HIGH, MAME drivers; Umino, Morino, TamaOtch, Genjintch: MEDIUM, TamaTool README only) |
|---|---|---|
| ROM | 6,144 × 12 bit (0x0000-0x17FF) | 8,192 × 12 bit (0x0000-0x1FFF) |
| RAM | 640 × 4 bit (0x000-0x27F) | 768 × 4 bit (0x000-0x2FF) |
| Display RAM | 2 × 80 × 4 bit (0xE00-0xE4F, 0xE80-0xECF) | 2 × 102 × 4 bit |
| LCD drive | 16 COM × 40 SEG | 16 COM × 51 SEG |
| I/O registers | 0xF00-0xF7F | same |
| Clock | OSC1 32.768 kHz only | OSC1 32.768 kHz + OSC3 1 MHz (fast mode) |
| Board | PCB "TMG-M1", MCU under epoxy blob | Angel PCB "TAL-1, 00-83520-001" |

Sources: tamalib `cpu.h`, MAME `e0c6s46.cpp` header comment, MAME `hh_e0c6200.cpp`. [FW, HIGH]

- **Instruction timing.** Every instruction takes **5, 7 or 12** OSC1 cycles. TamaLIB's opcode table has 59 five-cycle, 47 seven-cycle and 2 twelve-cycle entries. At 32,768 Hz that is roughly **2,700 to 6,500 instructions per second**. [FW, HIGH]
- **Data representation.** All data is 4-bit nibbles. Multi-nibble values span consecutive addresses (e.g. `0x046/0x047` = weight). Some values use **decimal (BCD) mode**: age, weight and clock seconds/minutes. rhubarbtart used this as a reverse-engineering hint. [FW, HIGH]
- **Program start.** Code starts at **bank 0, page 1, step 0x00** (ROM 0x0100). Interrupt vectors sit in page 1:

| Vector | Interrupt |
|---|---|
| 0x0C | programmable timer |
| 0x0A | serial |
| 0x08 | K10-K13 input |
| 0x06 | K00-K03 input |
| 0x04 | stopwatch |
| 0x02 | clock timer |

The same order is the priority order, highest first. [FW, HIGH] (tamalib `cpu.c` interrupts table; rhubarbtart)

### 3.2 Timers and interrupts (what drives game time)

| Source | Rate | Notes |
|---|---|---|
| Clock timer | Internal divider of OSC1. Data registers expose 128, 64, 32, 16, 8, 4, 2 and 1 Hz bits (`0xF20`/`0xF21`). | Interrupts fire on the **falling edge of 32 Hz, 8 Hz, 2 Hz and 1 Hz**. The 1 Hz interrupt is the heartbeat for the game's seconds and minutes counters. [FW, HIGH] (tamalib `handle_timers`, MAME `clock_clktimer`) |
| Programmable timer | Down-counter with reload. TamaLIB clocks it at 256 Hz; MAME supports the selectable sources. | The game uses its interrupt for animation/sound timing. **RAM `0x05A` is incremented on every programmable-timer interrupt and used as the RNG.** [FW, HIGH] |
| Stopwatch | 100 Hz BCD counter with interrupts at 10 Hz and 1 Hz | Present in hardware. Whether P1 uses it is unknown. [FW] |
| Watchdog | Clocked by the 1 Hz falling edge. **Resets the CPU when its count reaches 4** (about 3-4 s) unless software clears it. | The firmware must clear it periodically. A re-implementation can ignore it. [FW, HIGH] (MAME `clock_watchdog`) |
| LCD driver | Frame refresh at OSC1/1024 = **32 Hz** | MAME's old driver set the screen refresh to 32 Hz. TamaLIB renders at a host-chosen **30 fps** by default. [FW, HIGH] |

Implication: the firmware counts real seconds with the 1 Hz interrupt. **All gameplay timers are minute-granular** and the minute is derived from the seconds counter. A faithful app needs a 1-minute game tick (plus a sub-second animation clock). Elapsed time while the app was closed can be replayed as N minute ticks.

### 3.3 LCD geometry and segment mapping

- **Resolution.** 32 × 16 dot matrix. Each display-RAM nibble holds 4 COM lines of one SEG. Bank `0xE00` drives COM0-7 and bank `0xE80` drives COM8-15. The address-to-pixel rule is `seg = offset/2`, `com = bank*8 + (offset&1)*4 + bit`. [FW, HIGH] (MAME `lcd_driver_cb`)
- **SEG-to-x mapping.** The matrix columns are *not* wired in order. MAME's `seg2x` table and TamaLIB's `seg_pos` table are **both indexed by SEG** and give x. They agree on all 32 pixel columns, e.g. SEG20-27 → x31-24 and SEG29-36 → x23-16. They differ only in the dummy numbers (≥ 32) they give non-pixel SEGs. SEG 8, 17-19, 28 and 37-39 partly carry the 8 icons. [FW, HIGH] *(verifier correction: the earlier text said TamaLIB's table was indexed by x)*

**Icon segments (P1/P2):**

| Icon index | Position | Meaning (MAME comment) | Wired segment (SEG-COM) |
|---|---|---|---|
| 0 | top-left | meal (food) | SEG8-COM0 |
| 1 | top | lamp (light) | SEG8-COM1 |
| 2 | top | play (game) | SEG8-COM2 |
| 3 | top-right | medicine | SEG8-COM3 |
| 4 | bottom-left | bath (toilet) | SEG28-COM12 |
| 5 | bottom | scales (status meter) | SEG28-COM13 |
| 6 | bottom | shout (discipline) | SEG28-COM14 |
| 7 | bottom-right | attention | SEG28-COM15 |

TamaLIB's `hw.c` also maps a few alternative SEG/COM combinations to the same icons, for E0C6S48 boards. [FW, HIGH]

- **LCD colours.** The old MAME palette used background `#F1F0F9` and pixel `#3C3838`. That is a reasonable starting point for a monochrome look. The P1 has a printed coloured background card behind the LCD, which TamaTool reproduces with scans. [FW, HIGH]
- **Power-save dimming.** Fans report that about 5 s after the last sound the unit enters a power-saving mode and the screen dims slightly. **Gap-fill correction:** it is *not* done with the contrast register. The P1 ROM writes `0xF72` only once, at init (value 8), consistent with MAME's TODO ("it doesn't look like any game uses it for eg. fade-out"). The only run-time LCD-control writes are to **HLMOD (`0xF71` bit 0)**. The buzzer routine sets HLMOD while a tone plays and clears it 0x58 + 1 = 89 programmable-timer ticks (≈ 2.4 s) after the last tone (0x1C1–0x1DF; see 01 §7.4 and 05 §A3). HLMOD changes how the LCD bias voltages are generated (Epson TM §3.3), so it is the only firmware candidate for the fan-observed dim. [FW HIGH for the code; visible effect LOW-MEDIUM; timing ≈2.4 s (FW) vs 5 s (Wiki) DISPUTED]. Original note: [FAN, LOW; mechanism SPEC, contrary evidence from MAME]

### 3.4 Buttons and inputs

| Pin | Button | Notes |
|---|---|---|
| K00 | **C** (right) | Active low, pull-up. Wired to the K00-K03 interrupt. |
| K01 | **B** (middle) | Same |
| K02 | **A** (left) | Same |
| K03 | tap/vibration sensor | Unused on P1/P2. Used on Angel and other E0C6S48 models. |

The fourth physical button, **RESET**, is recessed in the battery compartment. Per the wiki it clears the pet back to the egg and resets the clock. It is not on a K-port, and it is probably wired to the MCU's RESET pin. MAME's `tama` driver models **no** reset input, though; only `digimon` uses `reset_button`. So the wiring is an inference. [FAN for behaviour, HIGH; wiring SPEC, LOW] *(verifier: downgraded from FW/HIGH)*

Button chords such as A+C (sound toggle, restart after death, clock-set entry) are pure firmware logic on top of these three bits. RAM `0x026` holds the current button state and `0x027` the buttons to be serviced; `0x028` and `0x029` hold copies. [FW, MEDIUM]

### 3.5 Sound

- **Buzzer.** The E0C6S46 buzzer generator offers 8 frequencies derived from OSC1: **4096.0, 3276.8, 2730.7, 2340.6, 2048.0, 1638.4, 1365.3 and 1170.3 Hz**. That is 32768 / (8, 10, 12, 14, 16, 20, 24, 28). It also has envelope/one-shot control registers (`0xF74`/`0xF75`). [FW, HIGH] (tamalib `hw.c`)
- **How each emulator drives it.** MAME models the P1 speaker as a 1-bit output on port R43. TamaLIB uses the buzzer frequency register. Either way the device makes square-wave beeps at those pitches.
- **Mute.** RAM `0x07B` is probably the mute flag. [FW, LOW]

## 4. How data is stored in the ROM (useful for understanding the sprite system)

- **No data segment.** The E0C6S46 has no separate data space. Tables are stored as runs of **`LBPX` instructions** (opcode high nibble 0x9: "load immediate 8 bits to [X] and post-increment"), each followed by a **`RETD`** (high nibble 0x1: "return and store 8-bit immediate"). The code calls into a table and the immediates are written straight into RAM or display memory. [FW, HIGH] (tamatool `program.c` `generate_data_map`; rhubarbtart `rip.py`)
- **Sprites.** Each LBPX/RETD chain is a strip of **8-pixel-tall columns**, one 8-bit immediate per column, LSB = top pixel (COM0). TamaTool's `-E data.png` export lays these out as up to 256 sprites, 8 px tall and up to N px wide. A 16×16 character frame is two 8-row strips stacked. rhubarbtart notes that the chain extractor does not catch every sprite, because some are stored elsewhere. [FW, HIGH]
- **Character stat block.** Per-character stats are a contiguous LBPX/RETD table, one record per character, which rhubarbtart decoded field by field (§8). At run time the record is copied into **RAM `0x230`-`0x249`**, "the character vector". [FW, HIGH]

## 5. Firmware architecture (as described by the reverse engineer)

- The program is "basically a giant **state machine**": an egg state, a post-hatch living state, game state, menus, death, and so on. Each state runs its own loop. The **post-hatch main loop** holds most of the business logic: when to decrement hearts, get sick, die, poop, evolve or call for discipline. [FW, HIGH] (rhubarbtart)
- "Everything in these vintage Tamas is **timer-based**." The timer interrupt handler sets flags and updates per-minute counters, and the main loop inspects them. RAM `0x02F` is a counter incremented on every clock-timer interrupt. [FW, HIGH]
- An **event selector** at RAM `0x05C` "determines an event to be taken (such as pooping, evolving, etc.)". This suggests one pending event at a time, dispatched through a jump table. [FW, MEDIUM]
- Drawing code is shared. Calls into it mark the places where "something important happens", and the animation id is stored in RAM `0x05E`. [FW, MEDIUM]

## 6. P1 RAM map (from rhubarbtart's `tama_notes.txt`)

All addresses are nibble addresses in the 0x000-0x27F RAM. Pairs and triples are multi-nibble values. Confidence is the reverse engineer's, adjusted where notes say "likely" or "speculative".

### 6.1 System, clock, UI

| Addr | Meaning | Conf. |
|---|---|---|
| 0x010-0x011 | Clock seconds (BCD) | MEDIUM ("likely") |
| 0x012-0x013 | Minute being set in clock-set mode (BCD) | HIGH |
| 0x014-0x015 | Hour being set (binary) | HIGH |
| 0x026 / 0x027 | Buttons currently pressed / buttons the program wants to service | MEDIUM |
| 0x028 / 0x029 | Copies of 0x026 / 0x027 | MEDIUM |
| 0x02A-0x02B | Offset into the `0x100` display-buffer region during screen transitions | MEDIUM |
| 0x02C / 0x02D | ~~Selected icon in the upper / lower icon row~~ **Icon-segment display bitmasks** for the upper / lower row: what is lit, including Attention. The selection itself is the index in 0x075 (menu cursor) / 0x0A0 (remembered main-screen selection) (gap-fill #2: corrected per the 04 §2 disassembly reading. Observed in the running ROM: with Food selected and the Attention icon lit, 0x02C = 1 and 0x02D = 8, i.e. bit 0 of the upper row and bit 3 of the lower row) | HIGH |
| 0x02E | ~~Looping control on the clock screen~~ **Once-per-second "redraw the clock" flag**, set by the 1 Hz tick and consumed by the clock-screen loop (04 §2, disassembly) | MEDIUM |
| 0x02F | Counter incremented on every clock-timer interrupt | HIGH |
| 0x032-0x037 | Buzzer state and settings (a value below 7 at 0x034/0x035 turns the buzzer off) | MEDIUM |
| 0x03C | "Clock valid and running" flag (gates the seconds increment) | MEDIUM |
| 0x03F | ~~User pressed C to finish setting the clock~~ **Button auto-repeat enable mask**: set to A\|B (6) only in clock-set mode, 0 elsewhere (prog-timer handler 0x176–0x19F; 04 §1) | MEDIUM-HIGH |
| 0x073 | Non-zero if a snack was the last food given (sets the default cursor in the food menu) | MEDIUM |
| 0x075 / 0x076 / 0x078 | Menu cursor / cursor maximum (wraps to 0; e.g. 2 for the light menu) / initial cursor (last food choice or light setting) | HIGH |
| 0x07B | Mute flag | LOW (speculative) |
| 0x07C | **Hatch countdown**: set to 5 when the clock is set, decremented once per minute; hatching starts at 0, then set to 0xF | HIGH |
| 0x07D | "Don't re-enable interrupts yet" flag | MEDIUM |

### 6.2 Pet state

| Addr | Meaning | Conf. |
|---|---|---|
| **0x040** | **Hunger** (hungry hearts) | HIGH |
| **0x041** | **Happiness** (happy hearts) | HIGH |
| **0x042** | **Care mistakes** (child + teen, cumulative; compared against growth-chart thresholds) | HIGH |
| **0x043** | **Discipline** (0-15; 15 = 100%) | HIGH |
| 0x046-0x047 | **Weight** (BCD; +1 per meal, +2 per snack; clamped to the character's min/max) | HIGH |
| 0x048 | Sick flag (setting it to 8 makes the pet sick) | HIGH |
| 0x049 | Number of sicknesses in the current life stage (reset on evolution); **reaching 3 kills the pet** | MEDIUM |
| 0x04A | Sleep flag (setting it to 8 makes the pet sleep) | HIGH |
| 0x04B | Lights: 0 = off, F = on | HIGH |
| 0x04D | Number of poops on screen | HIGH |
| 0x04E | "Lay an egg at death" flag. Set if an adult other than the Bill-bound Maskutchi lives past its time-to-evolution countdown. This matches the fan-reported "good care adult lays an egg in the death animation". | HIGH |
| 0x04F | Adult care mistakes (adults that cannot evolve); **5 = death** | HIGH |
| 0x050 | Which growth chart (evolution vector, one of 7) is loaded at the next evolution | HIGH |
| 0x051 | **Discipline mistakes** (missed discipline calls, cumulative) | HIGH |
| 0x054-0x055 | **Age** in years (BCD; +1 at each wake-up) | HIGH |
| 0x05A | **RNG**: 4-bit counter incremented on every programmable-timer interrupt, wrapping F→0 | HIGH |
| 0x05C | Pending event selector (poop, evolve, …) | MEDIUM |
| 0x05D | **Character index** (see §7) | HIGH |
| 0x05E | Current animation id (set to 1 at hatch) | MEDIUM |

### 6.3 Mini-game

| Addr | Meaning |
|---|---|
| 0x080 | Input delay before the game registers the press (loaded from 0x246 for a win or 0x247 for a loss) |
| 0x081 | Player input |
| 0x082 | Rounds remaining |
| 0x083 | Current score |
| 0x084 | Pre-decided result of the current guess: 0 = player loses, 8 = player wins. Computed as `M[0x05A] ← M[0x05A] + M[0x245] + 1` (written back) → a carry means **player wins** (0x084 stays 8 and the player-score nibble 0x083 is incremented). Corrected by gap-fill re-read of ROM 0x654–0x695 / 0x900. |

### 6.4 Per-minute countdowns (the "time engine")

| Addr | Meaning | Conf. |
|---|---|---|
| **0x200-0x201** | Minutes until the next **hungry-heart** decrement. Initialised to 0 at hatch, so it immediately reloads to 3 (Babytchi). | HIGH |
| **0x202-0x203** | Minutes until the next **happy-heart** decrement. Initialised to 2 at hatch. | HIGH |
| 0x204-0x205 | Light-off tracking after the pet falls asleep. A care mistake is applied if the lights stay on too long. The attention icon lights while 0x205 < 4. | MEDIUM |
| **0x206-0x207** | Minutes until the next **poop**. Initial 15; reloaded to **25** (baby) or **180** (everyone else) after each poop. | HIGH |
| 0x208 | Set when the pet calls because a heart meter is empty | HIGH |
| 0x209 | "Needs scolding" flag (a pending discipline call) | HIGH |
| 0x20A-0x20C | Neglect counter: incremented each clock tick while either heart meter is 0, cleared when both are non-zero | HIGH |
| **0x20D-0x20F** | **Sickness counter**: decremented while healthy, incremented while sick; **0 → becomes sick**. Reloaded from 0x238-0x23A (e.g. after a cure). | HIGH (exact semantics MEDIUM) |
| **0x210-0x212** | **Evolution countdown**. Decremented only while awake (**also while sick**: gap-fill #3, executed); 0 → evolve. Reloaded from 0x240-0x242. | HIGH |
| 0x213 | **Discipline countdown**, decremented on each hungry or happy heart decrement | HIGH |
| 0x214 | Discipline-skip accumulator (§9.7) | HIGH |
| 0x215 | Babytchi nap length (init 5) | MEDIUM |
| 0x216-0x217 | Minutes until Babytchi's nap (init 40) | MEDIUM |

### 6.5 Character vector (copied from ROM at each evolution)

| Addr | Field |
|---|---|
| 0x230-0x231 | Wake hour (0xFF for Babytchi) |
| 0x232-0x233 | Sleep hour (0xFF for Babytchi) |
| 0x234-0x235 | Hungry-heart interval (minutes) |
| 0x236-0x237 | Happy-heart interval (minutes) |
| 0x238-0x23A | Base time to sickness (minutes) |
| 0x23B | Medicine strength: shots needed to cure (e.g. 0xC → 2 shots) |
| 0x23C-0x23D | Minimum weight (BCD) |
| 0x23E-0x23F | Maximum weight (BCD) |
| 0x240-0x242 | Base time to evolution (minutes) |
| 0x243 | Initial discipline countdown (heart decrements between discipline checks) |
| 0x244 | Initial discipline (may be adjusted at evolution depending on the growth chart) |
| 0x245 | Game win parameter (8 for most characters; 0xB Maskutchi; 0x5 Kuchipatchi) |
| 0x246 | Game input delay when the round will be won (1; 3 for Maskutchi and Kuchipatchi) |
| 0x247 | Game input delay when the round will be lost (1; 2 Maskutchi; 4 Kuchipatchi) |
| 0x248 | Bites per meal: 1 → 2 bites, 0 → 4 bites |
| 0x249 | Always 0 (unused) |

## 7. Character index (RAM `0x05D`, P1)

| Index | Character (English P1 ROM) | Stage |
|---|---|---|
| 1 | Babytchi | Baby |
| 2 | Marutchi | Child |
| 3 | Tamatchi (two growth charts: type 1 / type 2) | Teen |
| 4 | Kuchitamatchi (type 1 / type 2) | Teen |
| 5 | Mametchi | Adult |
| 6 | Ginjirotchi | Adult |
| 7 | Maskutchi | Adult |
| 8 | Kuchipatchi | Adult |
| 9 | Nyorotchi | Adult |
| A | Tarakotchi | Adult |
| B | Bill (Japanese ROM: Oyajitchi) | Special |

[FW, HIGH for the list; MEDIUM for the exact index of each, since rhubarbtart cross-referenced the order against the wiki]

## 8. Datamined per-character constants (P1, English ROM)

Source: rhubarbtart `stats.txt`, generated by `rip.py` straight from the ROM table [FW, HIGH]. "Evolution time" and "time to sickness" are **awake minutes**. Mametchi and Bill share one record.

| Character | Wake | Sleep | Hungry interval (min) | Happy interval (min) | Base time to sickness (min) | Shots to cure | Min/Max weight | Base time to evolution (min) | Discipline countdown (heart drops) | Initial discipline | Game win/round | Input delay win/lose | Bites per meal |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Babytchi | — | — (nap) | 3 | 4 | 45 | 2 | 5/5 | 60 | n/a | 0% | 56.25% | 1/1 | 4 |
| Marutchi | 9:00 | 20:00 | 50 | 60 | 990 | 2 | 10/99 | 1380 | 6 | 0% | 56.25% | 1/1 | 4 |
| Tamatchi | 9:00 | 21:00 | 75 | 85 | 1656 | 2 | 20/99 | 2220 | 6 | 0% (type 1: 50%) | 56.25% | 1/1 | 2 |
| Kuchitamatchi | 9:00 | 21:00 | 75 | 85 | 660 | 2 | 20/99 | 1380 | 6 | 0% (type 1: 50%) | 56.25% | 1/1 | 4 |
| Mametchi / Bill | 9:00 | 22:00 | 81 | 91 | 3900 | 1 | 30/99 | 4095 | n/a | 100% | 56.25% | 1/1 | 2 |
| Ginjirotchi | 9:00 | 22:00 | 81 | 91 | 2808 | 1 | 30/99 | 3120 | 7 | 50% | 56.25% | 1/1 | 2 |
| Maskutchi | 11:00 | 23:00 | 55 | 65 | 2592 | 1 | 30/99 | 2880 | 7 | 0% | **75%** | 3/2 | 2 |
| Kuchipatchi | 9:00 | 22:00 | 60 | 70 | 1170 | 2 | 20/99 | 1560 | n/a | 100% | **37.5%** | 3/4 | 2 |
| Nyorotchi | 9:00 | 22:00 | 60 | 70 | 360 | 3 | 10/99 | 780 | 7 | 50% | 56.25% | 1/1 | 4 |
| Tarakotchi | 10:00 | 22:00 | 45 | 50 | 660 | 2 | 20/99 | 1440 | 7 | 0% | 56.25% | 1/1 | 2 |

**Old-age heart-interval sequences** (applied at each wake-up once the adult's evolution countdown has expired):

| Adult | Hungry interval sequence (min) | Happy interval sequence (min) |
|---|---|---|
| Mametchi/Bill, Ginjirotchi | 81, 61, 46, 35, 27, 21, 16, 12, 9, 7, 6, 5 | 91, 69, 52, 39, 30, 23, 18, 14, 11, 9, 7, 6 |
| Maskutchi | 55, 42, 32, 24, 18, 14, 11, 9, 7, 6, 5, 4 | 65, 49, 37, 28, 21, 16, 12, 9, 7, 6, 5, 4 |
| Kuchipatchi, Nyorotchi | 60, 45, 34, 26, 20, 15, 12, 9, 7, 6, 5, 4 | 70, 53, 40, 30, 23, 18, 14, 11, 9, 7, 6, 5 |
| Tarakotchi | 45, 34, 26, 20, 15, 12, 9, 7, 6, 5, 4, 3 | 50, 38, 29, 22, 17, 13, 10, 8, 6, 5, 4, 3 |

Every step is exactly `t − floor(t/4)` in binary: `utils.py` `do_f3d` rotates the byte right by 2 and subtracts. [FW, HIGH] (The verifier recomputed all eight sequences from this formula and every value matches `stats.txt`.)

*Verifier notes on the floor* (**superseded:** the 12-value stop is refuted. **Executed confirmation (gap-fill #2, P1 ROM in tamalib):** a Mametchi whose evolution countdown was forced to expire was kept alive for 20 in-game days. Its hunger/happy periods at successive 09:00 wake-ups were 81/91 → 61/69 → 46/52 → 35/39 → 27/30 → 21/23 → 16/18 → 12/14 → 9/11 → 7/9 → 6/7 → 5/6 → 4/5 → 3/4 → **3/3**, then stayed 3/3 through age 20. **Floor = 3 min for both meters.** HIGH):*

- The formula keeps going: 5 → 4 → 3 → 3. It reaches a fixed point at **3 min** whatever the start value.
- `stats.txt` lists exactly 12 values per adult. rhubarbtart's prose says Mametchi goes "all the way down to a minimum of 5 minutes", which suggests the ROM stops after 11 reductions. The code that enforces that cap has not been published. [FW, MEDIUM]
- The wiki's "6 min hungry / 7 min happy" cap equals **Mametchi's 11th entry** (6/7), one step before the ROM-derived minimum (5/6). The discrepancy may be an off-by-one in how many reductions the observers reached, not a different formula. [SPEC]

*Verifier notes on the stat table:*

- Mametchi's base time to evolution, **4095**, is `0xFFF`, the largest value a 3-nibble field can hold. In adults this countdown only sets the lay-egg flag and starts aging, so 4095 may be a "never/maximum" sentinel rather than a designed duration. [SPEC]
- For every adult, base time to sickness is below base time to evolution. Ratios: 0.95 for Mametchi, 0.90 for Ginjirotchi and Maskutchi, 0.75 Kuchipatchi, 0.46 Nyorotchi, 0.46 Tarakotchi. So each adult's first natural sickness comes before its evolution countdown expires.

**Cross-checks against fan data** (these give confidence the table is right):

- **Sleep schedules** match the Tamagotchi Wiki character list for every character: Marutchi 8pm-9am, teens 9pm-9am, most adults 10pm-9am, Maskutchi 11pm-11am, Tarakotchi 10pm-10am.
- **Stage lengths match.** Tamatchi: 2220 awake min ÷ 720 awake min/day ≈ 3.1 days, against the wiki's "72 h". Kuchitamatchi: 1380 ÷ 720 ≈ 1.9 days, against "48 h". Marutchi: 1380 ÷ 660 ≈ 2.1 days, against "48 h".
- **Maskutchi → Bill.** 2880 ÷ 720 (awake 11:00-23:00) = **exactly 4 days**, matching the wiki's "it will evolve after 4 days".
- **Mini-game delays.** The wiki says some adults have "a several second delay" in Left-or-Right. That matches the larger input-delay values for Maskutchi and Kuchipatchi.

## 9. Mechanics derived from the firmware evidence

### 9.1 Time model

- The game advances on **1-minute ticks** derived from the 1 Hz clock interrupt.
- On each awake minute (sleeping = **[FW, HIGH]**, from `timeline.py`):
  - the evolution countdown decrements (skipped while asleep; **not** skipped while sick, per gap-fill #3);
  - the sickness counter moves;
  - the hungry, happy and poop countdowns decrement.
- **While asleep none of these move.** Age increments by 1 when the pet wakes up. [Evolution counter: FW notes, HIGH. Other counters: `timeline.py` model + FAN, MEDIUM-HIGH. Age at wake-up: `timeline.py` + wiki "a year will be added to its age … every time it wakes up", HIGH]
- **Clock-set mode freezes everything.** Fans report that the pet does not age, lose hearts or poop while the clock is in adjustment mode, and use it as a "pause". [FAN, HIGH] This fits the firmware: the "clock valid" flag at `0x03C` gates the seconds counter. [FW, MEDIUM]
- **Changing the clock is a cheat.** rhubarbtart describes repeatedly updating the clock to force sleep/wake cycles, which ages the pet artificially. So wake-up detection is driven by the clock hour crossing the wake hour, not by elapsed minutes. [FW, MEDIUM]

### 9.2 Egg and hatching

- Before the clock is set the pet is an egg and nothing runs. ArduinoGotchi: "your pet will not be alive" until the clock is set. [FW, HIGH]
- After the clock is set, `0x07C` counts **5 → 0** in minutes and the egg hatches. [FW, HIGH] This matches the manual and fan statement "hatches 5 minutes after setting the clock". [FAN, HIGH]
- At hatch the hunger countdown starts at 0. So the first hungry-heart decrement happens immediately and the timer reloads to 3 min. The happy countdown starts at 2 min. [FW, HIGH]

### 9.3 Baby stage

- Hearts drop every **3 min** (hungry) and **4 min** (happy). [FW, HIGH]
- The baby naps at **minute 40** for **5 minutes**. The evolution countdown of **60 awake minutes** gives evolution at about **65 min**. [FW, HIGH; matches FAN "65 minutes"]
- Poops come at minute **15** and then every **25** awake minutes:

  | Poop | Awake minute | Wall-clock minute |
  |---|---|---|
  | 1st | 15 | 15 |
  | 2nd | 40 | ~~40 (just before the nap) or~~ **45 (just after the nap); measured by gap-fill #3.** The poop timer and the nap countdown both hit 0 at the T+40 tick. The scheduler checks bedtime before poop, the pet sleeps, and all checks and timers freeze until it wakes at T+45. Then the poop event fires (01 §4.9) |
  | 3rd | 65 | 70, i.e. **5 minutes after evolving into Marutchi** (measured: T+70; the Marutchi reload is then 180) |

  This matches the wiki's "15 and 40-45 minutes after hatching… Once at the child stage, it will leave poo after five minutes, and then one every three hours". The poop timer is evidently **not reset on evolution**. [FW, HIGH]
- The baby has no discipline calls (countdown n/a). [FW, HIGH]
- **Baby sickness — DISPUTED.**
  - The ROM table gives Babytchi a base time to sickness of **45 min**. With the countdown counted in awake minutes, sickness lands at about wall-clock minute **50**, roughly 15 min before evolution. That fits the wiki *Sickness* page: the baby gets sick "typically within 20 minutes" of evolution.
  - The wiki *Babytchi* page instead says it will "get sick after **33** minutes".
  - Either the initial value of `0x20D` at hatch differs from 45, or the 33-minute figure is wrong. [FW 45 vs FAN 33; resolve with an emulator run]
  - **RESOLVED (gap-fill #3, ROM executed in tamalib).** The hatch routine writes 0x20D = 45. It falls 1 per awake minute and freezes during the nap, so an untouched baby is sick at **hatch + 50 min**. Poop on screen has no effect. Each snack eaten while healthy subtracts 1 more, so "33 min" is the result of about 12 snacks, not a different initial value. Both figures are "right" for their care pattern. Use 45 awake minutes. [FW] HIGH

### 9.4 Hunger and happiness

- Each meter is 0-4 hearts. One hungry heart is lost every `hungryInterval` awake minutes and one happy heart every `happyInterval` awake minutes (per-character values in §8). [FW, HIGH]
- When a meter hits 0 the pet calls: the attention icon lights and `0x208` is set. A care mistake (`0x042++`, or `0x04F++` for adults) follows if the call is not answered. The exact timeout is debated:
  - rhubarbtart's notes say "I think it's actually **14 minutes** for a care mistake on hungry/happy after setting the attention light".
  - The fan wiki says **15 minutes**.
  - [Resolved by gap-fill static trace, FW HIGH: the event-2 handler at 0x31C sets `0x208 ← 1` (Babytchi `0xD`), the per-awake-minute routine 0xCD9 increments it up to 0xF, and the scheduler at 0xFC6 books the mistake at 0xF: **14 minutes**. The call is re-armed (window restarted) on every later heart-timer expiry while a meter stays 0, which gives the oldie-strat rule "interval ≤ 14 min → no mistakes". `0x04F++` happens only for a final-stage pet whose evolution countdown has expired. See 03 §9.4.]
- The neglect counter `0x20A-0x20C` grows while any heart meter is 0.

### 9.5 Poop and sickness

- **Poop.** After the baby stage, the pet poops every **180 awake minutes**. The poop count is stored at `0x04D`. [FW, HIGH]
- **Sickness counter.** Sickness comes from a per-character countdown, "base time to sickness": e.g. **360 min** for Nyorotchi and **3900 min** for Mametchi. The counter at `0x20D` decrements while healthy, increments while sick, and makes the pet sick at 0. With perfect care this produces periodic natural sickness, a few times per stage, which matches fan observations that pets "get ill prior to evolution". [FW, HIGH for the existence of the timer; MEDIUM for its exact semantics]
- **Poop and sickness.** How poop on the screen and snacks speed up sickness is **not documented in the published notes**. A hidden comment on the fan wiki says that on the original each snack "reduces the time it takes for it to get sick by 1 minute". ~~[FAN/SPEC, LOW]~~ **CONFIRMED (gap-fill #3, ROM executed with a PC-logging RAM hook):** each snack eaten by a healthy pet runs the clamped decrement at 0xCC8 on 0x20D (−1). It is skipped while sick. A snack that reaches 0 makes the pet sick immediately. Meals do nothing to 0x20D. **Poop on screen does not change 0x20D at all** (Babytchi with 1–2 poops still lost exactly 1 per minute). So the only P1 sickness inputs are awake time and snacks. [FW] HIGH
- **Poop threshold and death timers (gap-fill #2, firmware traced and ROM executed in tamalib).** (1) The **8th** uncleaned poop (0x04D clamps at 8 and up to 8 are drawn) zeroes 0x20D–F if the pet is healthy, so it is sick one minute later (code 0x33D–0x349). (2) The neglect counter 0x20A–C kills a non-baby at **720 awake minutes** with a meter at 0. It is not cleared at evolution. (3) The sick up-count kills a non-baby at **352 awake minutes** (0x160). (4) 0x04F counts only after the adult's evolution countdown has expired, and 0x042 is incremented alongside it. Details: 03 §10, §11.4, §14.1. [FW, HIGH]
- **Medicine.** The number of shots is derived from a per-character nibble: Babytchi, Marutchi, teens, Kuchipatchi and Tarakotchi need 2; Mametchi, Ginjirotchi and Maskutchi need 1; Nyorotchi needs 3. [FW, HIGH] The verifier re-derived these from `rip.py` `getNumberShots`. The wiki says "one or two doses", so Nyorotchi's 3 is not reflected there.
- **Death by sickness.** `0x049` counts sicknesses in the current stage, and at 3 the pet dies. [FW + FAN, HIGH for the threshold] The wiki *Death* page says the count is per growth stage, excludes the baby stage, and that on the original the adult's **third natural sickness** sets its old-age lifespan. Whether un-cured or snack-induced illnesses count the same way is still unconfirmed. [MEDIUM] **Gap-fill #2 (firmware 0xF5B–0xF5D, 0xF8B–0xF8C):** every sickness onset increments 0x049, whatever the cause. The test `0x049 ≥ 3 → death` runs **before** the baby check, so it applies to Babytchi too. The wiki's "excludes the baby stage" holds only for the neglect and sick-duration deaths.
- **Derived perfect-care adult lifespans** (verifier calculation, SPEC). If an adult dies at its 3rd sickness and each sickness takes one base-time-to-sickness of awake minutes, the time as an adult is 3 × base sickness ÷ awake minutes per day:

  | Adult | Calculation | Days as adult | Wiki lifespan |
  |---|---|---|---|
  | Mametchi | 11,700 / 780 | **15.0** | 15-16 |
  | Ginjirotchi | 8,424 / 780 | **10.8** | 11-12 |
  | Maskutchi (non-Bill) | 7,776 / 720 | **10.8** | — |
  | Kuchipatchi | 3,510 / 780 | **4.5** | 5-6 |
  | Nyorotchi | 1,080 / 780 | **1.4** | 2-3 |
  | Tarakotchi | 1,980 / 720 | **2.75** | 3-4 |

  This ignores time spent sick (the counter climbs back up while sick) and assumes the counter reloads after each cure. It reproduces the ordering of the wiki lifespans, including Tarakotchi outliving Nyorotchi. `timeline.py` itself ends adult timelines at 3 × base time to sickness, so its author evidently used the same model.

### 9.6 Sleep and lights

- **Sleep and wake** happen at the character's fixed hours (§8). Babytchi uses its own nap timer instead.
- **Lights.** If the lights are left on after the pet falls asleep, a care mistake is recorded. The counter is clamped, so you get **at most one** mistake per night. The notes suggest the window is about **64 minutes**: "(64 minutes for care mistake on lights)". Fan sources say the attention icon goes off after 15 minutes, while Angel and TamaOtch documentation say 60 minutes. ~~[FW MEDIUM-LOW / FAN conflicting: **open question**]~~ **RESOLVED (gap-fill #3, ROM executed): 64 min** after falling asleep; Light→OFF while asleep cancels it, and ON does not re-arm it (03 §9.2). [FW] HIGH

### 9.7 Discipline (exact algorithm, `utils.py` `shouldDiscipline` + `timeline.py`)

```
on every hungry-heart decrement or happy-heart decrement (not for Babytchi):
    disciplineCountdown -= 1                 // M[0x213], base = 6 (child/teen) or 7 (most adults)
    if disciplineCountdown == 0:
        disciplineCountdown = base
        m214 = discipline + m214 + 1         // 4-bit add
        if m214 > 15: m214 &= 0xF; skip      // no call this time
        else: CALL FOR DISCIPLINE            // pet refuses food/play, attention icon on
scold correctly: discipline += 4; if discipline == 16 -> 15
miss the call:   disciplineMistakes += 1     // M[0x051]
```

[FW, HIGH]

Consequences:

| Situation | Effect |
|---|---|
| Discipline 0% | m214 grows by 1 each time. Calls happen until m214 overflows. |
| Discipline 75% (12) | Calls are mostly skipped ("we actually skip disciplining a bunch of times until it finally calls"). |
| Discipline 100% (15) | `15 + m214 + 1 ≥ 16` always, so **no further calls**. This matches the fan rule "on the original the Tamagotchi will only make enough calls to fill the meter". |
| Adults starting at 100% (Mametchi, Kuchipatchi) | Never call. Their countdown is n/a. |

- The meter displays in 25% steps (0, 4, 8, 12, 15 → 0/25/50/75/100%). [FW, HIGH]
- **Initial discipline at each evolution.** Teens start at 0%, or 50% when type 1. Ginjirotchi and Nyorotchi start at 50%, Maskutchi and Tarakotchi at 0%, Mametchi and Kuchipatchi at 100%. [FW, HIGH] This is the firmware form of the fan note that "the discipline level may be reduced on evolution".

### 9.8 Evolution (growth-chart vector walk)

**Algorithm** [FW, HIGH] (rhubarbtart `tama_notes.txt` "Evolution checks"):

```
vector = growthChart[M[0x050]]            // 7 vectors in ROM, copied to M[0x090...]
for entry in vector (worst outcome first):
    if careMistakes  < entry.careThreshold:       continue   // try a better entry
    if discMistakes  < entry.disciplineThreshold: continue
    select entry.character; break
```

Both counters (`0x042` care mistakes, `0x051` discipline mistakes) are **cumulative through child and teen**. rhubarbtart forced evolutions in MAME and "never saw them get reset". [FW, HIGH] The fan wiki independently says they are cumulative.

**Thresholds as decoded:**

| From | Condition | → Result |
|---|---|---|
| Marutchi | < 3 care, < 3 disc | Tamatchi **type 1** |
|  | < 3 care, ≥ 3 disc | Tamatchi **type 2** |
|  | ≥ 3 care, < 3 disc | Kuchitamatchi type 1 |
|  | ≥ 3 care, ≥ 3 disc | Kuchitamatchi type 2 |
| Tamatchi type 1 | < 3 care, 0 disc | **Mametchi** |
|  | < 3 care, 1 disc | Ginjirotchi |
|  | < 3 care, ≥ 2 disc | Maskutchi (cannot become Bill) |
|  | ≥ 3 care, < 2 disc | Kuchipatchi |
|  | ≥ 3 care, 2-3 disc | Nyorotchi |
|  | ≥ 3 care, ≥ 4 disc | Tarakotchi |
| Tamatchi type 2 | < 4 care, < 2 disc | Ginjirotchi — **unreachable in practice**: type 2 already has ≥ 3 cumulative discipline mistakes [SPEC, HIGH inference] |
|  | < 4 care, ≥ 2 disc | **Maskutchi → Bill/Oyajitchi** |
|  | ≥ 4 care, < 8 disc | Nyorotchi |
|  | ≥ 4 care, ≥ 8 disc | Tarakotchi |
| Kuchitamatchi type 1 | < 2 disc | Kuchipatchi (care no longer matters) |
|  | 2 disc | Nyorotchi |
|  | ≥ 3 disc | Tarakotchi |
| Kuchitamatchi type 2 | < 6 disc | Nyorotchi |
|  | ≥ 6 disc | Tarakotchi |
| Maskutchi (from type 2) | after its evolution countdown (2880 awake min = 4 days) | Bill (EN) / Oyajitchi (JP), regardless of care |

- This agrees line for line with the Tamagotchi Wiki "Original Version" chart: Tamatchi type 1 = 0-2 discipline mistakes, type 2 = 3+, and so on.
- The **2017+ replicas use different thresholds**: type 1 = 0-1 discipline mistakes, the Kuchipatchi rule changed, and mistakes do not carry over between stages. [FAN, HIGH]
- **Stage boundaries.** Teen at about age 3 and adult at about age 6 are *consequences* of the per-character evolution countdowns plus sleep. They are not age checks. [FW, HIGH inference]

### 9.9 Mini-game (P1 "Left or Right")

- **5 rounds; at least 3 wins** to win the game. A game always costs 1 weight; a won game gives +1 happy heart. [FAN, HIGH]
- **Each round's result is pre-decided.** `0x084` = 8 (win) or 0 (lose) is computed from the RNG nibble `0x05A` and the character constant `0x245` before the player's input is used. The pet then turns whichever way produces that result. [FW, MEDIUM-HIGH]
- **Win probability (RESOLVED):** the routine at 0x900 executes `SET F,1; ADC MX,A` on 0x05A with A = c, and the caller's `JP C` skips the code that clears 0x084. A non-zero 0x084 increments 0x083, which is the player's round count (copied to the score digit at 0x098; the other side gets 5 − 0x083) and is compared with 3 for the +1 happy heart (0x6AE → heart routine 0xCE5 with X = 0x041). So **carry = player wins; p = (c+1)/16 = 56.25% (c = 8), 75% Maskutchi (c = 0xB), 37.5% Kuchipatchi (c = 5)**. [FW, HIGH; gap-fill static re-read of `tama.asm`, https://github.com/agg23/tamagotchi-disassembled]
  - Superseded: `rip.py`'s `(16 − c)/16` (50 / 31.25 / 68.75%) and the prose "carry = loss" (43.75 / 25 / 62.5%). The ordering previously called "certain" (Kuchipatchi > others > Maskutchi) is **reversed**: Maskutchi is the easiest game partner, Kuchipatchi the hardest.
- **Input delay.** The press is registered after 1 iteration for most characters. Maskutchi uses 3 (win) / 2 (lose) and Kuchipatchi 3 / 4 iterations, so the result is "telegraphed" by reaction speed. [FW, HIGH]
- **P2's "Higher or Lower"** is different code. On the original P2 the first number of a lifetime is 5, and the second number becomes the next round's starting number. The replica re-rolls every round. [FAN, MEDIUM]

### 9.10 Feeding and weight

- Weight: **+1 per meal, +2 per snack**, clamped to the character's min/max. Babytchi is fixed at 5. Marutchi's minimum is 10, the teens' 20, and adults' 10-30. The maximum is 99. [FW, HIGH]
- **Bites per meal are a character trait**: 4 for Babytchi, Marutchi, Kuchitamatchi and Nyorotchi; 2 for the others. "Unhealthy characters tend to take more bites." [FW, HIGH] This only changes the eating animation.

### 9.11 Aging, old-age decline and death

- **Age** (BCD) increments at each wake-up. [FW, HIGH]
- **Adults** still have an evolution countdown, but in adults it does not evolve them. [FW, HIGH] When it expires:
  1. the "lay egg on death" flag `0x04E` is set (good-ending animation);
  2. from then on, at every wake-up, both heart intervals shrink by a quarter (§8).
- rhubarbtart's prose also says "once an adult Tama first gets sick, it will start getting more needy every day after that until it dies". [FW, MEDIUM: which trigger is exact needs checking]
  - The wiki *Sickness* page says that on the original an adult "will become sick at the age of 12, and get sick again every three days (15, 18, etc.). Each time it gets sick, its hearts will drop faster."
  - The wiki *Death* page instead says "the heart depletion rate is recalculated every time the age increases".
  - Because base sickness is always shorter than base evolution, the first old-age sickness and the evolution-countdown expiry fall within the same in-game day for the long-lived adults (195 awake minutes apart for Mametchi). In practice the two candidate triggers are hard to tell apart.
  - The "every three days" spacing does not match the ROM base sickness for Mametchi (3,900 / 780 = 5 days). [DISPUTED / open]
- **Death from neglect.** As intervals shrink, unanswered calls pile up. **5 adult care mistakes (`0x04F`) = death**. [FW, HIGH]
- **Oldie strat.** Once an interval is below **15 min**, the code can no longer register hunger/happy care mistakes for that meter. If you also handle poop, sickness and lights, the adult "will stay around for the maximum time that it is programmed for". [FW + FAN, HIGH] Our app should replicate this quirk deliberately, or document that it fixes it.
  - The wiki explains why: each new call resets the 15-minute care-mistake timer. The "maximum programmed time" is then the third-sickness limit above.
  - The wiki adds that on replicas the strat fails for most healthy adults, because their rate caps at 16 min.
- **Observed lifespans.** The Tamagotchi Wiki Character-list table gives "lifespans" of Mametchi 15-16 days, Ginjirotchi 11-12, Maskutchi 15-16, Kuchipatchi 5-6, Nyorotchi 2-3 and Tarakotchi 3-4. These are **days as an adult**, not ages: the individual Wiki pages give *ages* at death (Mametchi 21-22, Maskutchi 15-16), see 02 §7.2. The list's Maskutchi cell (15-16) does not fit the adult-days reading (ROM ≈ 10.8) and probably repeats the page's age figure. These come from play under typical care. [FAN, MEDIUM] rhubarbtart notes that Tarakotchi actually outlives Nyorotchi, which matches these numbers.
- **Death screens.** Japanese: a ghost by a grave. English P1: an angel among stars. English P2: a UFO. [FAN, HIGH]
- **Baby death.** A baby can only die from too many snacks; the original skips the death animation in that case. [FAN, MEDIUM]

### 9.12 What the firmware evidence does *not* yet tell us (explicitly)

- ~~The exact sickness trigger formula~~ **RESOLVED (gap-fill #3):** −1 per awake minute and −1 per healthy snack; poop has no effect.
- ~~The exact attention/care-mistake windows (14 vs 15 min; lights 15 vs ~64 min).~~ **RESOLVED (gap-fill #2/#3, ROM executed):** empty-heart call → care mistake after 14 awake-minute ticks (0x208 1 → F); a new expiry re-arms it to 1. Lights → 64 min.
- The "maximum programmed" lifespan cap for the oldie strat.
- Starting heart values after evolution, and whether hearts change at evolution.
- The P2 ROM's per-character table. P2 is "nearly the same game" with new graphics, so it presumably has a parallel table with different constants. **Not published.**
- How the RNG interacts with anything other than the game, e.g. whether any random element exists in sickness or poop. The timers look deterministic.

## 10. Conflicts: firmware notes vs. fan consensus

| Topic | Firmware/RE value | Fan value | Comment |
|---|---|---|---|
| Hearts-empty → care-mistake window | **14 min** after the icon lights (gap-fill trace: 0x208 ← 1 at the call, +1 per awake minute, mistake at 0xF) | 15 min (Wiki) | Resolved: same window counted inclusively. Implement 14 ticks; re-arm on every later empty-meter expiry (03 §9.4). |
| Lights-on → care mistake | ~64 min (rhubarbtart) | "before the attention icon vanishes" (Wiki; implies 15 min). Angel/TamaOtch docs say 60 min. | **Resolved (gap-fill #3): 64 min, measured with the ROM running in tamalib.** The fan 15 min is wrong for the P1. |
| Old-age interval floor — **RESOLVED (gap-fill)**: no floor in code; fixed point 3 for every character. Wiki 6/7 = Mametchi after ~10 natural old-age wake-ups | Sequences go down to 5/6 min (Mametchi), 4 (Maskutchi), 3 (Tarakotchi) in `stats.txt` (12 printed steps only); the formula's fixed point is 3 | "caps at 1 Hungry heart every 6 minutes, and 1 Happy heart every 7 minutes" (Wiki); replicas cap at 16 min | Wiki 6/7 is exactly Mametchi's 11th step, so it is probably one reduction short of the ROM list. The 12-entry cap itself is unconfirmed code. |
| Babytchi time to sickness — ~~DISPUTED~~ resolved | Base 45 awake min, so about wall minute 50 | "get sick after 33 minutes" (Wiki *Babytchi*); "typically within 20 minutes" of evolution (Wiki *Sickness*) | ROM and *Sickness* page agree. **RESOLVED (gap-fill #3, executed):** 45 is loaded at hatch, giving hatch + 50 with no snacks. 33 = 45 − 12 snacks (each healthy snack is −1). |
| Old-age sickness spacing | Base sickness: Mametchi 3,900 awake min ≈ 5 days | "sick at age 12, then every three days" (Wiki *Sickness*) | The age-12 first sickness fits. The 3-day spacing does not fit Mametchi. Open. |
| Game win probability | Resolved: (c+1)/16 = 56.25% / 75% (Maskutchi) / 37.5% (Kuchipatchi); `rip.py` 50/31.25/68.75% and the prose 43.75/25/62.5% are superseded | Not quantified | Resolved (§9.9) |
| Tamatchi type 2 → Ginjirotchi | Entry exists in the ROM vector | Not listed | Unreachable because counters are cumulative |
| Stage-specific death by sickness (3 per stage) | `0x049` = 3 → death | Wiki *Death*: three sicknesses per growth stage (baby excluded) on most vintage releases; the adult's third natural sickness sets its lifespan | Agree. Only whether snack-induced or un-cured sickness counts the same is still open. |

## 11. Methodology: learning the rest by running TamaLIB with a ROM

The undocumented constants above can be settled empirically. TamaLIB is tiny, deterministic and exposes CPU state through `cpu_get_state()` (registers, timers, interrupt state, the memory buffer). TamaTool adds breakpoints, step/next/to-call/to-return modes, speed toggles (×1, ×10, unlimited) and save states. An offline harness can therefore drive the real game logic and log the variables listed in §6.

**Setup** (research only; nothing ships):

1. Build TamaLIB headless on a desktop with a stub HAL.
   - `get_timestamp`/`sleep_until` drive a **virtual clock** so it runs faster than real time.
   - `set_lcd_matrix`/`set_lcd_icon` write to a framebuffer we can hash.
   - Button injection goes through `tamalib_set_button()`, i.e. `hw_set_button` → K0x pins.
2. Load a legally obtained ROM image as a 6,144-entry `u12_t` array (TamaTool `-H` prints a C header). **Never commit the ROM or derived binaries to the repo.**
3. **Instrumentation.** After each emulated second, read the nibble buffer at `0x000-0x27F`. With `LOW_FOOTPRINT=0`, memory is a flat 4096 × u4 array; otherwise use the `GET_RAM_MEMORY` macro. Decode the §6 variables and log every change with the virtual timestamp.
4. **Scripted scenarios.**
   - (a) Perfect-care runs per character, to confirm intervals, poop and sickness times against §8.
   - (b) Deliberately ignore a hunger call and measure the exact minute `0x042` increments (resolves 14 vs 15).
   - (c) Leave the lights on and measure when the mistake lands (resolves 15 vs 64). **Done (gap-fill #2/#3): 64 min.**
   - (d) Feed N snacks and watch `0x20D-0x20F` (snack/poop sickness formula).
   - (e) Force age with clock changes and watch `0x234-0x237` shrink, to find the floor and the death trigger.
   - (f) Play thousands of emulated game rounds and tally wins per character (resolves the probability off-by-one).
   - (g) Diff the P1 ROM against a P2 ROM by running the same scripts, and extract P2's character table the same way.
5. **Differential testing of our Kotlin engine.** Treat the emulator as an oracle. Feed identical input scripts (`(minute, button)` lists) to both, then compare the RAM-derived state vector (hearts, discipline, counters, character id, poop count, sick flag) after each minute. Any divergence is a bug in our engine. The P1 RAM map turns the oracle's 640 nibbles into the same semantic state our engine keeps.
6. **Breakpoints for logic discovery.** Set write breakpoints on interesting addresses with `cpu_add_bp` (TamaLIB) or `wpset` (MAME `-debug`), then read the surrounding code in Ghidra with the E0C6S46 SLEIGH module. This is how rhubarbtart did it.

**Legal caveats.**

- The ROM is Bandai's copyrighted code. Dumping your own unit's die is technically possible but impractical, and downloading a dump has legal risk.
- The emulator source is GPL (TamaLIB) or BSD-3 (MAME). Using them only as off-line research and test oracles keeps our Kotlin code free of GPL obligations and of Bandai data. Do not copy TamaLIB code into the app.
- Re-implement the mechanics (facts and numbers are not copyrightable in most jurisdictions) and draw **original** sprites. Bandai's characters and names are trademarks and copyrighted designs, so the app should probably use original characters or clearly be a fan project. **This is not legal advice.**

## 12. Implications for the Kotlin re-implementation

- Model state as **nibble-width integers** with the same clamps: hearts 0-4, discipline 0-15 in steps of 4, weight in BCD-like 0-99 decimal, age 0-99.
- Use a **minute tick** with "awake-only" countdowns, plus a separate fast animation tick. LCD frames are 32 Hz on hardware; 2-4 Hz pose changes are enough for idle animation.
- Store per-character records with the same fields as the ROM vector (§6.5, §8). Evolution should be a data-driven table walk (§9.8). P2 can be a second data set later.
- Keep a single 4-bit RNG counter driven by a fast timer if exact game "feel" matters. Otherwise use a uniform RNG with the per-character win parameter.
- Implement **clock-set mode as a pause**, as on the hardware. Offer an explicit pause as an app feature, clearly labelled as non-original.

---

# PART B — Version history (1996-1999, plus modern re-releases)

## 13. Mainline vintage handhelds

| Model | Japan release | International | MCU / screen | Distinguishing mechanics | Characters | Conf. |
|---|---|---|---|---|---|---|
| **Tamagotchi** (original, "P1", Gen 1) | **23 Nov 1996** (wiki lists ¥2,079) | Canada 1 May 1997; UK 8 May 1997; **USA: DISPUTED, 1 May 1997 or 28 May 1997** (US$15.99, Bandai America). The Tamagotchi Wiki gives 28 May. Wikipedia (citing a 1998 Bandai press page), mimitchi tamainfo and press retrospectives give 1 May; Bustle marked the US 25th anniversary in May 2022 (https://www.bustle.com/life/tamagotchi-us-25-year-anniversary). The Wiki also gives Canada 1 May, so its US date may be a regional mix-up. 1 May is better supported (MEDIUM); 28 May is LOW (gap-fill #2, aligned with 01 §10 and 02 §1); Hong Kong, Korea, China, Australia, etc. | E0C6S46, 32×16 + 8 icons, 2 × LR44 | Core care loop: feed (meal/snack), light, game (Left-or-Right), medicine, toilet, meter, discipline, attention. No low-battery screen. | 11 per region: Babytchi; Marutchi; Tamatchi, Kuchitamatchi; Mametchi, Ginjirotchi, Maskutchi, Kuchipatchi, Nyorotchi, Tarakotchi; special Oyajitchi (JP) / Bill (EN). JP meal rice; EN meal bread; snack candy. | HIGH |
| **Shinshu Hakken!! Tamagotchi** ("New Species Discovered", "P2", Gen 2) | **Feb 1997** (mynavi: three months after the P1; the wiki says "early 1997") | Late 1997 as "Generation 2" (exact US date not confirmed here) | Same hardware; MAME: "nearly the same game, they only changed the graphics" | New game **Higher or Lower**. Meal onigiri (JP) / hamburger (EN); snack cake. EN medicine icon is a bottle and spoon. EN death screen is a UFO. Japanese **V1 vs V2** production differs (Pochitchi→Nyatchi, Sekitoritchi→Charitchi). | Shirobabytchi; Tonmarutchi; Tongaritchi, Hashitamatchi; Mimitchi, Pochitchi/Nyatchi, Zukitchi, Hashizotchi, Kusatchi, Takotchi; special Sekitoritchi/Charitchi (JP), Zatchi (EN) | HIGH (date MEDIUM) |
| **Tenshitchi no Tamagotchi / Tamagotchi Angel** | **Aug 1997** | **Feb 1998** (US$15.99) | **E0C6S48** (MAME `tamaang`), adds a **vibration/sound sensor** on K03 | You care for the spirit of a deceased pet. Happy meter becomes **Effort**. **Angel Power (AP/TP)** is raised by candy. Deeds meter. Praise during prayers (replaces discipline). Strolls. **Battchi** steals candy (tap to scare). No natural sickness; **Gaikotchi** attacks after 12 h neglect or lights off while awake. Shooting Star game. Care mistakes **reset each stage** (unlike P1; *not re-verified*). Low-battery "BATT" screen per the Angel wiki page. Note that the P1 wiki page names Mothra (Dec 1997) as the first *Japanese* model with one, so the Aug 1997 Japanese Angel may lack it. Three sicknesses in one stage end the game. Teen at age 2, adult at age 3. | About 13-15 including specials: Ghost Jr./Obaketchi Angel, Marutchi Angel, Tamatchi Angel, Takotchi Angel, Chestnut Angel, Ginjirotchi Angel, Chubby Angel, Tarakotchi Angel, Oyajitchi Angel, Twin Angels, Cactus Angel, Shogun Angel, Lucky Unchi-kun, Deviltchi (bad outcome) | HIGH (list MEDIUM) |
| **Genjintchi no Tamagotchi** (licensed, *Peking Man* film) | Nov 1997 (sold in theatres) | — | E0C6S48 (per TamaTool README) | An "evolution meter" raised by praising pottery-making. Can loop Ukitchi→Dotetchi→Genjintchi→Ukitchi (regression per the Tamagotchi Wiki; the "confirmed by ROM dump" attribution was not verified). Departs by rocket. | Caveman-themed set | MEDIUM |
| **Mothra no Tamagotchi** (licensed) | Dec 1997 | — | E0C6S48 (MAME `tamamot`) | Justice meter (discipline analogue). Gokigen Up game: 4 holes, 5 rounds; 3-4 wins = +1 happy/−1 weight, 5 wins = +2/−2. Sickness about once a day at random, by character. Feeding enough snacks makes some characters immune to sickness. Adults don't get needier, so they can live forever. First Japanese model with a low-battery screen. | Mothra larva → … Mothra Leo, Mayura, etc. | MEDIUM |
| **Tamagotchi Osutchi & Mesutchi** | Dec 1997 (market test Aug 1997, about 1,440 pairs) | — | Larger shell, **29×18** screen, **10 icons**, contact connector on top | First **breeding**: two units connect for marriage and the baby continues the line, so play spans generations. Food changes by generation group (TMP1-4). Reaching 99 g turns the pet into Debutchi; it must drop to 89 g within 24 h or it dies. | Many: about 50 across TMP1-TMP4 plus specials (Kuritchi … Sutebotchi) | MEDIUM |
| **Mori de Hakken! Tamagotchi** ("Morino"; planned US "Tamagotchi Garden", cancelled) | Feb 1998 | Cancelled | E0C6S48 per TamaTool; tap sensor | Bug-themed (Mushitchi). Choice of egg, which **hatches in 3 min**. The teen stage is replaced by a **Cocoon** stage managed by temperature. Zoomed-out view where the pet is a dot between trees. Predators. Weight in mg. Imotchi must reach 40 mg to cocoon. | Babymotchi, Imotchi, Mayutchi, Kabutotchi, Twinaritchi, Koganetchi, Tentotchi, Chobitamatchi, Minotchi, Mushibatchi, Gejitchi, Funkorogatchi, Helmetchi | MEDIUM |
| **Umi de Hakken! Tamagotchi / Tamagotchi Ocean** | Mar 1998 | **USA Aug 1998** (last EN vintage release) | E0C6S48 (per TamaTool README; MEDIUM); tap sensor | Fish-themed (Sakanatchi). Polar-bear predator appears at 50-min intervals during naps and is scared off by tapping. **Much higher difficulty**: frequent random sickness, influenced by snacks. JP meal oden / EN fish food. | Planktontchi, Kuragetchi, Otototchi, Kingyotchi, Keropyontchi, Taiyakitchi, Kaitchi, Kujiratchi, Ashigyotchi, Ningyotchi, Koinoboritchi | MEDIUM |
| **TamaOtch** (licensed, actress Tamao Nakamura) | Apr 1998 | — | E0C6S48 (per TamaTool README; MEDIUM); tap sensor | Training mini-games (ad-lib, dancing, acting), a slot game, a hidden "popularity" value, separate discipline and training meters. Candy shortens the time to sickness by 1 h. | Actress-themed | MEDIUM |
| **Doraemontchi / Doramitchi** (licensed) | Aug 1998 (re-released Feb 2006) | — | Different shell | Doraemon care | — | LOW |
| **Debirutchi no Tamagotchi** ("Devilgotchi") | Sep 1998 | — (2006 mobile "Tamagotchi Monster") | Angel-like shell with devil wings | **DP (Devil Power)** must be kept below 100; ≥ 90 risks a Bad End. Only three growth stages. 12 timed events. | Devil-themed | MEDIUM |
| **Yasashii Tamagotchi** ("Easy") | Sep 1998 (¥2,814) | — | Large 10 cm unit, **6 dedicated back-lit buttons** (Meal, Happy, Care, Toilet, Lights, Check) plus Select and Cancel, volume switch, front Reset | **2.2 min (132 s)** care-mistake timer; **poop counts as a care mistake**; 3+ poops is an extra mistake; matching-box game (5 rounds, ≥ 3 to win, 50% per round); hunger drains on waking; one discipline call per day; discipline doesn't affect growth | Baby/Jr. versions of P1/P2 characters (e.g. ChikachikaBabytchi, Jr. Mametchi) | MEDIUM |
| **Santaclautchi no Tamagotchi** | Nov 1998 | — | Standard shell | Calendar-driven Christmas goal with a "Distance" meter. Food **stock** (4 meals, 4 snacks) is auto-consumed. Advent calendar items. One-round chimney game. Two-week goal. | Santaclautchi forms + reindeer | MEDIUM |
| Tie-ins | Mezamatchi (clock, 1997), Mechagotchi (calculator, 1997), Tamapitchi (PHS phone, Jun 1997), Deai Hakken!! Arukotchi (pedometer, 1999) | — | — | — | — | MEDIUM |

Sources: Tamagotchi Wiki pages (fetched via the MediaWiki API) for each model; MAME driver list; TamaTool README for MCU families; mynavi.jp for the P2 month.

**Keychain and shell variants.**

- Vintage units are about 5 cm tall, run on 2 × LR44 cells, and have a ball chain (some EN releases have a chain and ring).
- The battery-door year marks the production year.
- The background card shows the generation: **Gen 1 has a blue/pink checkerboard; Gen 2 has a yellow/blue ripple**.
- Shareholder-exclusive and collaboration shells exist (JAL, Lotte, Fuji TV, McDonald's Asia, Morinaga, NTT).

[FAN, HIGH]

## 14. Video games and PC software (brief)

| Title | Platform | Date | Notes |
|---|---|---|---|
| Polygon de Hakken!! Tamagotchi | PC CD-ROM (JP, Win95/NT4) | 17 Feb 1997 | 3D PC product focused on Gen 2 characters (Tamagotchi Wiki; *verifier correction: the mynavi article does not mention it*) |
| **Game de Hakken!! Tamagotchi / Tamagotchi (GB)** | Game Boy (Tom Create) | JP 27 Jun 1997; US Oct 1997; EU 1997 | 8 eggs, names, P1+P2 characters can cross-evolve; adds stress and selfishness parameters (stress 50 → sick, 100 → death), contests and a Hall of Fame. Not a faithful P1 rules reference. |
| Game de Hakken!! Tamagotchi 2 | Game Boy | JP 17 Oct 1997 | Introduces Mori (bug) and Umi (fish) Tamagotchi; Mikachu exploration |
| Game de Hakken!! Tamagotchi Osutchi to Mesutchi | Game Boy | JP 1998 | Port of OsuMesu |
| Pasokon de Hakken!! Super Tamagotchi | PC | JP 1998 | Desktop buddy (3D Bunbuntchi/Bunkotchi/Oyajitchi), wallpapers, mail |
| Also listed on the Wiki | Super Famicom, Sega Saturn, N64 | 1997-98 | "Tamagotchi Town", "Sega Saturn de Hakken!! Tamagotchi Park", "64 de Hakken!! Tamagotchi Minna de Tamagotchi World" |

## 15. Modern re-releases that re-implement P1/P2 (and documented differences)

| Release | Date | Notes |
|---|---|---|
| **Replica Gen 1 + Gen 2 ("Oritama")**, Japan | **23 Nov 2017** (20th anniversary) | Exact-looking replicas. 1 × CR2032 and one-screw door. Coil speaker (louder). Dimmer, lower-contrast LCD. Has a low-battery screen. Released alongside the 20th-anniversary Tamagotchi Mini and m!x gift version. |
| Replica, global (Bandai America) | SDCC July 2018 (metallic exclusives); retail **30 Sep 2018** (US$19.99) | Seasonal new shells every year since. 2022 rebrand of packaging and logo; 16 EN shells sold in Japan on 23 Nov 2022. 2023 "Tamagotchi Remix" collaboration shells (Supreme, Hiroshi Fujiwara, FANTASTICS). |
| Angel replica ("Gen 3") | Global 1 Dec 2024; Japan 25 Jan 2025 | Age display stops at 8 (intentional, per Bandai). Toilet-paper toilet icon in all regions. |
| Tamagotchi Mini (2005 homage; 20th-anniversary re-release) | JP 8 Apr 2017; US Nov 2017 | **16×16** screen, no icons, hidden heart meters, secret character Bill. **The 2005 English Mini had a pause (A+B), shown as "!" over the character. The 2017 edition does not.** |
| Apps: Tamagotchi L.i.f.e. (2013), Tamagotchi Classic (Sep 2013; US Mar 2015; discontinued 17 Jul 2019); J2ME ports (2005, Living Mobile) | — | J2ME added a speed option and a "sleep skip". L.i.f.e. added colour mode, BGM and push notifications. |

**Documented programming differences, replica vs original** (Tamagotchi Wiki "Rerelease Differences") [FAN, HIGH]:

1. **Animation** is faster and smoother: game transitions and poop clearing.
2. **Old-age heart-loss cap**: original **6 min** (hungry) / **7 min** (happy) per heart per the Wiki; replica about **16 min** each. **DISPUTED/corrected (gap-fill #2, P1 ROM executed):** the original has no 6/7 cap. The interval keeps shrinking at every old-age wake-up down to **3 / 3 min** (Mametchi: …, 6/7 at its 11th step, then 5/6, 4/5, 3/4, 3/3). The Wiki's 6/7 is a snapshot of Mametchi's curve. The replica's ~16-min floor is a real difference.
3. **Snacks** are more dangerous on replicas. Child and teen can die from overfeeding. On the original, overfeeding could kill only the baby, or a pet that was already sick.
4. **Discipline calls**: the original makes only enough calls to fill the bar. The replica makes extra calls, and missing them counts even when the bar is full.
5. **Secret character**: the replica doesn't require a type-two teen. Maskutchi and Zukitchi evolve with perfect care however they were obtained.
6. **Mistakes don't carry over** between stages, and some evolution conditions changed. For example, teen type 1 = 0-1 discipline mistakes, and Ginjirotchi is also obtainable from type 2.
7. **Low-battery screen** on the replica only.
8. **Sounds** are slightly changed (faster game-start jingle).
9. **P2 game**: each round starts from a new number on the replica.

**Pause.** Neither the original nor the replica has a dedicated pause button. On both, **clock-adjust mode** acts as a pause: nothing ages or drains while setting the time. [FAN, HIGH] The firmware's clock-valid flag gating time is consistent with this. [FW, MEDIUM] The often-cited "pause feature" belongs to the **2005 English Tamagotchi Mini (A+B)**, not to the P1/P2 replicas. [FAN, MEDIUM]

**Hardware of the replicas.** It is not publicly documented whether the 2017 replica runs the original ROM on a new die or a rewritten program on a different MCU. The behavioural differences listed above, especially the changed growth thresholds and caps, imply **at least modified firmware**. [SPEC, MEDIUM]

---

## Sources

- **Gap-fill #2 measurements (Dec 2026):** the P1 ROM was rebuilt from the opcode column of agg23's `tama.asm` (https://github.com/agg23/tamagotchi-disassembled; all 6,144 words present) and run headless in jcrona's tamalib (https://github.com/jcrona/tamalib) through a Python/ctypes harness with RAM read/write, button injection and fork-based snapshots. These runs produced the game-RNG statistics, delay-iteration timing, discipline-call counts, old-age floor, death timers, poop threshold and screen coordinates cited as "gap-fill #2". No ROM bytes or bitmaps are reproduced here.

Firmware / emulation:

- TamaLIB — https://github.com/jcrona/tamalib (`cpu.c`, `cpu.h`, `hw.c`, `hw.h`, `tamalib.c`, `README.md`), cloned Dec 2026
- TamaTool — https://github.com/jcrona/tamatool (`README.md`, `src/program.c`, `src/program.h`)
- MCUGotchi — https://github.com/jcrona/mcugotchi
- ArduinoGotchi — https://github.com/GaryZ88/ArduinoGotchi
- tamaR — https://github.com/Almarch/tamaR (README §6.1, `R/checks.R`, `R/care_step.R`); pygotchi — https://github.com/Almarch/pygotchi
- MAME `src/mame/handheld/hh_e0c6200.cpp` and `src/devices/cpu/e0c6200/e0c6s46.cpp` — https://github.com/mamedev/mame (sparse clone, master, Dec 2026)
- MAME old driver `src/mame/bandai/tamag1.cpp` @ b205a9f0f266d1dbb96bc9249a0405689ebc3491 — https://github.com/mamedev/mame/blob/b205a9f0f266d1dbb96bc9249a0405689ebc3491/src/mame/bandai/tamag1.cpp
- rhubarbtart, "Tamagotchi P1 Hacking" — https://rhubarbtart.neocities.org/p1hackinglog.html and its files `file/tama_notes.txt`, `file/stats.txt`, `file/timeline.py`, `file/utils.py`, `file/rip.py`
- rhubarbtart, "P1 ROM dumping log" — https://rhubarbtart.neocities.org/p1romdumplog.html ; "tama misc" — https://rhubarbtart.neocities.org/tamamisc.html ; Angel stats — https://rhubarbtart.neocities.org/file/angelStats.txt
- E0C6S46 Ghidra processor — https://github.com/Veryyes/E0C6S46-Ghidra-Processor
- Epson E0C6S46 technical manual — https://download.epson-europe.com/pub/electronics-de/asmic/4bit/62family/technicalmanual/tm_6s46.pdf
- siliconpr0n die images — https://siliconpr0n.org/map/bandai/tamagotchi-v1/
- fpga-tamagotchi — https://github.com/agg23/fpga-tamagotchi
- TamaLIBretro docs — https://docs.libretro.com/library/tamalibretro/
- Natalie Silvanovich, REcon 2013 slides — https://recon.cx/2013/slides/Recon2013-Natalie%20Silvanovich-Many%20More%20Tamagotchis%20Were%20Harmed%20in%20the%20Making%20of%20this%20Presentation.pdf ; Hackaday "Tamagotchi ROM dump and reverse engineering" (2013) — https://hackaday.com/2013/05/24/tamagotchi-rom-dump-and-reverse-engineering
- Hackaday "Building the infinite matrix of Tamagotchis" (Sprite_tm, 2015) — https://hackaday.com/tag/tamagotchi/page/3

Version history / fan reference (Tamagotchi Wiki, fetched via `api.php?action=parse`):

- https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)
- https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)/Character_list
- https://tamagotchi.fandom.com/wiki/Tamagotchi_(vintage_franchise)
- https://tamagotchi.fandom.com/wiki/Tamagotchi_Angel and /Character_list
- https://tamagotchi.fandom.com/wiki/Tamagotchi_Osutchi_and_Mesutchi
- https://tamagotchi.fandom.com/wiki/Tamagotchi_Ocean
- https://tamagotchi.fandom.com/wiki/Mori_de_Hakken!_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Yasashii_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Debirutchi_no_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Santaclautchi_no_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Mothra_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Genjintchi_Tamagotchi
- https://tamagotchi.fandom.com/wiki/TamaOtch
- https://tamagotchi.fandom.com/wiki/Tamagotchi_Mini
- https://tamagotchi.fandom.com/wiki/Tamagotchi_Classic
- https://tamagotchi.fandom.com/wiki/Tamagotchi_(GB)
- https://tamagotchi.fandom.com/wiki/Game_de_Hakken!!_Tamagotchi_2
- https://tamagotchi.fandom.com/wiki/Pasokon_de_Hakken!!_Super_Tamagotchi
- https://tamagotchi.fandom.com/wiki/Care_Mistake
- https://tamagotchi.fandom.com/wiki/Sickness (added by verifier)
- https://tamagotchi.fandom.com/wiki/Death (added by verifier)
- https://tamagotchi.fandom.com/wiki/Babytchi (added by verifier)
- https://tamagotchi.fandom.com/wiki/Polygon_de_Hakken!!_Tamagotchi (added by verifier)
- mynavi news (P2 release month: "1997年2月発売", three months after the P1) — https://news.mynavi.jp/article/20220615-2364411/
- tamaR README §6.1 (original-vs-replica secret-character test) — https://github.com/Almarch/tamaR/blob/main/README.md
- Hackaday, "Building the infinite matrix of Tamagotchis" (24 Nov 2015) — https://hackaday.com/2015/11/24/building-the-infinite-matrix-of-tamagotchis

## Open questions / uncertainties

1. **Care-mistake windows.** Hearts-empty: **resolved, 14 minutes** after the icon (static trace, 03 §9.4). Lights-on: the scheduler path 0xF35–0xF3B books the mistake when the asleep-minute counter's high nibble 0x205 reaches 4 (64 min; Babytchi's nap starts the counter at 0x3D and its nap path never increments it), which supports ~64 min; still to confirm dynamically. (§9.4, §9.6) Resolve with TamaLIB scenario (b)/(c).
2. ~~**Mini-game probability.**~~ Resolved by static code reading: (c+1)/16 = 56.25% / 75% Maskutchi / 37.5% Kuchipatchi (§9.9). A dynamic ROM log would still be a useful confirmation.
3. ~~**Sickness formula.**~~ **RESOLVED (gap-fill #3):** snack = −1 (healthy only), confirmed by execution. Poop has no effect on `0x20D`.
4. **Death counter `0x049`.** What exactly counts toward the "3 sicknesses per stage = death" rule? *(Verifier: partly answered. The wiki Death page agrees on 3 per growth stage, excluding the baby. Whether snack-induced or un-cured sicknesses count the same is still open.)*
5. ~~**Old-age trigger.**~~ **RESOLVED (gap-fill #2, ROM executed):** the trigger is the first wake-up after the adult's evolution countdown reaches 0. The sequence stops only at 3/3 (§8 notes). Original question: what starts the neediness decline: the adult evolution countdown expiring, the first old-age sickness, or both? And where does the interval sequence stop (5/4/3 min, versus the wiki's 6/7)? *(Verifier: the two triggers land within hours of each other for the long-lived adults, because base sickness is 0.90-0.95 × base evolution, so they are hard to tell apart by observation. The wiki's 6/7 equals Mametchi's 11th step, one step before the ROM-listed 5/6.)*
6. **Oldie-strat limit.** What is the "maximum programmed" lifespan when heart care mistakes can no longer register? *(Verifier: very probably the third natural sickness. 3 × base sickness ÷ awake minutes per day gives Mametchi 15.0, Ginjirotchi 10.8, Kuchipatchi 4.5, Nyorotchi 1.4 and Tarakotchi 2.75 days as an adult. These agree with the order and rough size of the wiki lifespans; see §9.5.)*
14. ~~**Baby sickness timing.**~~ **RESOLVED (gap-fill #3):** 45 awake minutes (hatch + 50 with no snacks); 33 means about 12 snacks.
7. **P2 constants.** P2 per-character constants and the P2 RAM map are unpublished. *Gap-fill status (Dec 2026): still unresolved.* No public P2 disassembly, stats dump or P2 hacking log was found: searches of rhubarbtart, GitHub and Hackaday turned up only P1 material, and the TamaTool author states P2 work is still wanted. The P2 ROM (`tamag2`) is not distributed with MAME or TamaLIB, and running a ROM image was not possible in the gap-fill session. So the P2 character table, growth thresholds, Higher-or-Lower RNG/tie rule/perfect-game bonus, sound-toggle UI and the JP V1/V2 (thaao) threshold difference all remain **slot-equivalence inferences (LOW-MEDIUM)**. Next step: anyone with a legally obtained `tamag2` dump can run `rip.py` (it reads LBPX/RETD tables, which the P2 should share) and a tamalib RAM-watch on 0x230–0x249, 0x05A, 0x080–0x084. MAME says the hardware is the same and the game nearly so; we assume a parallel table. The Japanese P2 V1/V2 difference (Pochitchi/Nyatchi, Sekitoritchi/Charitchi) implies at least two P2 ROM revisions.
8. **Japanese vs English P1.** The JP ROM probably differs only in the Oyajitchi vs Bill graphics and the death screen. Unverified: only the EN P1 ROM is analysed.
9. **P2 dates.** The exact Japanese release day and the exact US Gen 2 date are unconfirmed. *(Verifier: mynavi explicitly says Feb 1997, "three months after" the P1. The Tamagotchi Wiki says only "early 1997". No source was found for the "April 1997" alternative, so it is unsupported.)*
10. **Replica hardware.** Is the 2017+ replica the original MCU with a patched ROM, or a new implementation?
11. **Starting hearts.** Hearts at hatch and after each evolution are not documented in the RE notes. Hunger starts effectively at 0 at hatch.
12. **RAM map reliability.** Several RAM-map entries are marked "likely" or "speculative" by their author (seconds counter, mute flag, `0x05C` event selector). Treat them as MEDIUM until confirmed by our own emulator runs.
13. **Discipline accumulator `0x214`.** Its initial value at hatch is believed to be 0, and it is believed not to reset at evolution. The author flagged both as uncertain.

## Verification log

Adversarial fact-check, Dec 2026. Method: re-downloaded every rhubarbtart file (`tama_notes.txt`, `stats.txt`, `timeline.py`, `utils.py`, `rip.py`, hacking-log and dump-log pages); shallow-cloned TamaLIB and TamaTool; fetched MAME `hh_e0c6200.cpp`, `e0c6s46.cpp` and the old `tamag1.cpp` @ b205a9f; pulled Tamagotchi Wiki wikitext through the MediaWiki API; read the mynavi article; ran web searches. No ROM was downloaded or executed.

| # | Claim | Verdict | Note |
|---|---|---|---|
| 1 | E0C6S46: 32.768 kHz, 6144×12 ROM, 640×4 RAM, 2×80×4 VRAM, 32×16 + 8 icons; E0C6S48: 8192×12, 768×4, OSC3 1 MHz | confirmed | MAME `e0c6s46.cpp` header, TamaLIB `cpu.h` (`MEM_RAM_SIZE` 0x280/0x300; display 0x50/0x66) and the TamaLIB README all agree. |
| 2 | MAME quote "exact same hardware… only changed the graphics", PCB TMG-M1; drivers `tama` (Gen. 1, World; formerly "USA"), `tamag2`, `tamaang`, `tamamot` | confirmed | Verbatim in `hh_e0c6200.cpp`. The old `tamag1.cpp` uses `CONS(… "Tamagotchi (USA)")`. `test.bin` is also present. |
| 3 | P1 ROM optically read from siliconpr0n die photos; English ROM; 12,288 bytes of big-endian 16-bit words | corrected | Format and "English P1" are confirmed (TamaTool README, rhubarbtart). The optical-read provenance rests on the TamaLIB author's "To my knowledge", and rhubarbtart says the process is undocumented. Downgraded to MEDIUM. |
| 4 | Buttons active-low on K0: K00 = C, K01 = B, K02 = A, K03 = tap | confirmed | TamaLIB `hw.c` `hw_set_button`; MAME `PORT_BIT 0x01 BUTTON3 … 0x04 BUTTON1`; K03 is `IPT_UNUSED` on `tama` and "Vibration Sensor" on `tamaang`. |
| 5 | Icon order and SEG8 COM0-3 / SEG28 COM12-15 | confirmed | Old MAME comment verbatim. TamaLIB `hw_set_lcd_pin` maps the same pins. |
| 5b | TamaLIB `seg_pos` "indexed by x" | corrected | It is indexed by SEG, like MAME's `seg2x`. Pixel columns agree. |
| 6 | Clock IRQ on falling edge of 32/8/2/1 Hz; watchdog resets at count 4; LCD at OSC1/1024 = 32 Hz; 8 buzzer pitches 4096-1170.3 Hz | confirmed | MAME `clock_clktimer`/`clock_watchdog` comments; `lcd_driver` adjust(1024 ticks); TamaLIB `hw_set_buzzer_freq`. Also confirmed: 59/47/2 opcodes at 5/7/12 cycles, TamaLIB 30 fps default, MAME 1-bit speaker on R43, palette #F1F0F9/#3C3838. |
| 7 | Egg hatches 5 min after clock set (`0x07C` from 5) | confirmed | `tama_notes.txt` and wiki both say 5 minutes. |
| 8 | Babytchi 3/4 min hearts, 60 awake min to evolve, nap at 40 for 5, evolves about 65 min; base sickness 45 min | confirmed (sickness DISPUTED) | `stats.txt` plus wiki ("65 minutes… 60 awake, 5 asleep"). Nap values are "likely" in the notes (MEDIUM). The wiki Babytchi page says sick at 33 min, against 45 in the ROM table; flagged DISPUTED. |
| 9 | Poop timer 15 → 25 (baby) / 180; not reset on evolution, so the first child poop comes 5 min after evolving | confirmed | Notes give 15/25/180. Wiki: baby poops at 15 and 40-45, child "after five minutes, and then one poo every three hours". The no-reset rule is an inference, but it fits. |
| 10 | All countdowns count only awake minutes; age +1 at each wake-up | corrected | Only the evolution counter is stated awake-only in the RE notes. The others come from the author's `timeline.py` model. Age-at-wake-up is in `timeline.py` and the wiki, **not** in the hacking log as cited. Confidence lowered to MEDIUM-HIGH for the non-evolution counters. |
| 11 | Heart intervals per character | confirmed | Matches `stats.txt` exactly. |
| 12 | Base time to evolution per character; Maskutchi 2880 = 4 days | confirmed | Matches `stats.txt`. 11:00-23:00 = 720 min, and 2880/720 = 4.0, matching the wiki's "evolve after 4 days". |
| 13 | Base time to sickness; shots 1/3/2 | confirmed | Matches `stats.txt`. `getNumberShots` re-derived. The wiki says "one or two doses", which does not reflect Nyorotchi's 3. |
| 14 | Sleep/wake hours match the wiki | confirmed | All rows match the wiki Gen 1 table (8pm-9am, 9pm-9am, 10pm-9am, 11pm-11am, 10pm-10am). |
| 15 | Old-age shrink `t − floor(t/4)` and sequences | confirmed | `do_f3d` re-analysed; all sequences recomputed. Added: fixed point 3, and the 12-entry stop is unconfirmed. |
| 16 | Wiki 6/7 cap vs ROM 5/6 | **resolved by gap-fill #2: floor 3/3 (ROM executed)** | The wiki text is verbatim. Wiki 6/7 equals Mametchi's 11th step. |
| 17 | Discipline nibble, +4 clamp, countdown 6/7, `m214` accumulator, no calls at 100% | confirmed | `utils.py` `shouldDiscipline` and `timeline.py` `handleDiscipline` match. The wiki's "only enough calls to fill the meter" matches. |
| 18 | Evolution vector walk and thresholds | confirmed | `tama_notes.txt` "Evolution checks" verbatim. The wiki Gen 1 chart agrees on every condition, including Tamatchi type 2 → Maskutchi with 0-3 care. |
| 19 | Mistakes cumulative on P1, not on replicas | confirmed | Notes ("never see them get reset"), wiki Character list, wiki Rerelease differences. |
| 20 | Adult death at 5 mistakes (`0x04F`); 3 sicknesses (`0x049`) | confirmed (upgraded) | Notes, plus wiki *Death* page ("Adults on the original Tamagotchi … will die after five care mistakes"; three sicknesses per stage). Raised from MEDIUM to HIGH. |
| 21 | Left-or-Right pre-decided; 50/68.75/31.25% vs 43.75/62.5/25% | **resolved by gap-fill #2 (ROM executed): carry = win, so (t+1)/16 if 0x05A were uniform. It is not uniform; measured per-round odds ≈ 49–60 % (t=8), 53–66 % (Maskutchi), 21–29 % (Kuchipatchi); see 04 §6.1.4** | The verifier recomputed both readings. `rip.py` uses `(16−c)/16`. The notes' "+1 → carry = lose" gives the lower set. Cannot be resolved without the ROM. RNG uniformity is also unproven. **Gap-fill:** resolved from the scoring code, carry = player win → (c+1)/16 = 56.25/75/37.5%. |
| 22 | Oldie strat < 15 min | confirmed (upgraded) | Hacking log (found on a P2 Sekitoritchi, confirmed in P1 code). Wiki *Death* explains it: each new call resets the care-mistake timer. |
| 23 | Weight +1/+2, clamps; bites 4 vs 2 | confirmed | `stats.txt` and notes; wiki meal +1, snack +2. |
| 24 | 14 vs 15 min window; lights about 64 min | unverifiable | The notes' "I think… 14 … (64 … on lights)" is verbatim. The wiki says 15 min. The wiki *Care Mistake* page says that on "certain releases" the lights call lasts an hour. Still open. |
| 25 | Release dates (P1, Canada, UK, USA, P2, Angel, Osu/Mesu, Mothra, Genjintchi, Morino, Ocean, TamaOtch, Debirutchi, Yasashii, Santaclautchi) | confirmed | Wiki infoboxes and the vintage-franchise page match every date; mynavi confirms P2 = Feb 1997. The "April 1997" alternative has no source. Other details checked: Yasashii ¥2,814 and 132 s; Osu/Mesu 29×18, 10 icons, 1,440 test pairs; Morino 3-min hatch and 40 mg; Ocean 50-min polar bear. |
| 26 | P1/P2 character lists incl. V2 Nyatchi/Charitchi, Zatchi | confirmed | Wiki Character list. |
| 27 | Replicas JP 23 Nov 2017, global 30 Sep 2018 $19.99, CR2032; documented differences | confirmed | Wiki P1 infobox and "Rerelease differences" list. The Angel replica dates (1 Dec 2024 / 25 Jan 2025) and the age-8 cap are also confirmed. |
| 28 | No pause button; clock-set acts as pause; A+B pause is the 2005 EN Mini only; Mini 16×16 | confirmed | Wiki P1 "Clock" section; Mini page ("On the 2005 English edition, pressing A and B together will pause… not present on the 2017 edition"). |
| 29 | Silvanovich and Sprite_tm concern 6502-core GeneralPlus Tamagotchis (1,536 B RAM), not E0C6S46 | confirmed | REcon 2013 / 30C3 slides, Hackaday 2013 and 2015 posts. The 1,536 B figure appears in the 30C3 deck. |
| 30 | RESET wired to the MCU RESET pin (MAME `reset_button`) | corrected | MAME's `tama` has no reset input; only `digimon` does. The wiring is inference. Downgraded to SPEC/LOW. |
| 31 | Power-save dimming via contrast register | corrected | MAME's TODO says no game appears to use contrast for fade-out. Downgraded to LOW. **Gap-fill:** the ROM writes 0xF72 only at init; the run-time candidate is HLMOD (0xF71 bit 0), set by sounds and cleared ≈2.4 s later (§3.3, 01 §7.4, 05 §A3). |
| 32 | "Polygon de Hakken" date sourced to mynavi | corrected | The mynavi article does not mention it. The 17 Feb 1997 date is from the Tamagotchi Wiki. |
| 33 | tamaR finds the circulating ROM behaves like the 1996 original | confirmed | tamaR README §6.1. |
| 34 | ArduinoGotchi notes (clock must be set; slower than real time; saves every 60 min) | confirmed | ArduinoGotchi README. |
| 35 | TamaTool ROM-type CRC over 0x110 bytes (P1/P2/Angel) | confirmed | `program.c`: offset 0x2F0, length 0x110. |
| 36 | Mametchi and Bill share one stat record | unverifiable | Only the `rip.py` label "Mametchi/Bill" over 10 records supports it. Plausible, MEDIUM. |
| 37 | Genjintchi loop "confirmed by ROM dump"; Angel "care mistakes reset each stage" | unverifiable | The wiki confirms the regression loop and rocket departure, but not the ROM-dump attribution. The Angel reset rule was not found in the fetched page. |
