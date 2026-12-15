# Hardware, clock & time engine

Scope: the first-generation Bandai Tamagotchi (Japan, Nov 1996, "P1"), the second generation / *Shinshu Hakken!! Tamagotchi* ("P2", 1997), the English/international releases (Bandai America, May 1997), and short notes on later 1997–98 vintage models (Angel, Mothra, Osutchi/Mesutchi). The goal is to describe the hardware and the **time engine** precisely enough to re-implement it in an Android/Kotlin app.

## Confidence legend

| Tag | Meaning |
|---|---|
| **[FW]** | Confirmed from firmware/emulator evidence: tamalib/TamaTool or MAME source that runs the real ROM, or ROM disassembly notes |
| **[MCU]** | Documented in the Epson E0C6S46 datasheet or technical manual. This is about the chip, not the game |
| **[MAN]** | Official Bandai manual or official FAQ. *Verifier note:* the only official text actually checked is the current tamagotchi-official.com "Original" FAQ, which is written for the 2017+ replicas; no 1996/97 leaflet scan was checked. Treat [MAN] as "official, replica-era wording" |
| **[FAN]** | Consistent fan-community consensus (Tamagotchi Wiki, fan guides) |
| **[SPEC]** | Speculation, inference, or conflicting evidence |

HIGH, MEDIUM and LOW rate how sure we are of the specific value.

> **About the ROM-disassembly source.** Most per-variable and per-minute facts below come from one hobbyist's 2023 Ghidra analysis of the dumped P1 ROM: "rhubarbtart", with *tama_notes.txt*, *stats.txt* and *timeline.py*. The author calls the work "quick-and-dirty". A few lines are marked "SPECULATIVE", and some describe behaviour the author inferred while forcing states in MAME. We treat it as firmware evidence with **MEDIUM–HIGH** confidence. Where it disagrees with the fan wiki, both values are listed.

---

## 1. Executive summary for implementers

1. **CPU.** The P1 and P2 run on a **Seiko Epson E0C6S46**, a 4-bit microcontroller clocked by a **32.768 kHz** watch crystal. The P2 uses the same board and chip; only the ROM differs. [FW][MCU] HIGH
2. **Display.** A **32×16 monochrome dot-matrix LCD** plus **8 fixed icon segments**, 4 above and 4 below the matrix. [FW] HIGH
3. **Inputs and power.** Three front buttons (A/B/C), a recessed reset button, and two LR44 cells. There is no backlight and no low-battery warning on P1/P2. [FW][FAN] HIGH
4. **Game time is wall-clock time.** The game keeps a real-time clock: hours, minutes and BCD seconds in RAM. Seconds come from the hardware clock-timer interrupts derived from the crystal. **1 in-game day = 1 real day.** [FW][FAN] HIGH
5. **The core mechanics are per-minute countdown timers** stored in RAM:
   - hunger-heart loss
   - happy-heart loss
   - poop
   - sickness
   - evolution
   - discipline-call cadence
   - "neglect" counters

   These counters are decremented once per elapsed in-game minute, and **only while the pet is awake**. Firmware notes: "everything in these vintage Tamas is timer-based". [FW] HIGH for the structure, MEDIUM for individual details. **Gap-fill #3 (ROM executed in tamalib + static trace):** the per-minute handler (agg23 `label_314`, 0xC82–0xCCF, called from the 1 Hz clock ISR at 0x148) tests the sleep flag 0x04A bit 3 first. Asleep, it only advances the bedtime lights counter 0x204/0x205 (non-baby) or the nap-length counter 0x215 (Babytchi) and returns. Every other countdown (heart timers 0x200/0x202, call windows 0x208/0x209, poop 0x206, neglect 0x20A, sickness 0x20D, evolution 0x210, baby nap countdown 0x216) is touched only on the awake branch. A RAM watch during the Babytchi nap and a Marutchi night showed all of them frozen. The discipline countdown 0x213 moves only on heart decrements, so it is awake-only too. One exception: the evolution countdown 0x210 decrements **whether or not the pet is sick**. The awake-only rule is now **[FW] HIGH** (executed, not just timeline.py); see §4.9.
6. **Some mechanics are count-based rather than time-based.** These are:
   - care mistakes and discipline mistakes
   - number of sicknesses in the current stage (3 kills)
   - number of adult care mistakes (5 kills)
   - number of poops on screen
   - bites per meal
   - the "countdown to discipline", counted in heart decrements, not minutes

   [FW] MEDIUM-HIGH
7. **Sleep is scheduled by time of day.** Each character has a fixed wake hour and sleep hour, for example Mametchi 09:00–22:00 and Maskutchi 11:00–23:00. **Age +1 happens at each wake-up**, not at midnight. [FW][FAN] HIGH
8. **Clock setting.**
   - Fresh start: press B, set the time, confirm with C. The egg hatches **5 minutes** later; the hatch counter starts at 5 and counts down once per minute.
   - Setting the clock later: B shows the clock, then press **A+C together** to enter set mode.
   - While the clock is in set mode **time is frozen**, which is the only "pause" on P1/P2.
   - Changing the clock **does not fast-forward the countdowns**. It only moves the time of day, which can trigger sleep/wake and therefore aging. That is the basis of the "oldie strat".

   [FW][FAN][MAN] HIGH
9. **Sound and power saving.**
   - Sound is a 1-bit piezo buzzer driven by the MCU's sound generator: 8 selectable square-wave pitches from 1170.3 Hz to 4096 Hz, plus envelope and one-shot functions. [MCU][FW] HIGH
   - **A+C on the main screen toggles sound** on and off. [MAN][FAN] HIGH
   - Fans report the screen dims slightly about 5 s after the last sound, as a "power-saving mode". [FAN] MEDIUM. The FPGA re-implementer states the ROM never uses HALT. This is not necessarily a conflict: the likely mechanism is the MCU's **heavy-load protection mode** (HLMOD), which changes the LCD drive voltages and which Epson tells programmers to enable while driving the buzzer and to keep for at least 2 s afterwards (§7.4). [SPEC, verifier hypothesis] MEDIUM-LOW.
10. **Volatile state.** RAM is volatile. Pulling the batteries or pressing reset loses the pet and the clock. [FW][FAN] HIGH

---

## 2. Hardware

### 2.1 Microcontroller: Epson (Seiko Epson) E0C6S46

| Property | Value | Source / confidence |
|---|---|---|
| Core | E0C6200 4-bit core, 108 instructions | Epson datasheet PF992-02 [MCU] HIGH |
| Main oscillator (OSC1) | **32.768 kHz** crystal | Datasheet; MAME `E0C6S46(config, m_maincpu, 32.768_kHz_XTAL)`; tamalib `TICK_FREQUENCY 32768` [MCU][FW] HIGH |
| Optional OSC3 | up to 2 MHz (CR/ceramic) | Datasheet [MCU]. **Not used by P1/P2**: tamalib and MAME run them on OSC1 only [FW] HIGH |
| Instruction time at 32.768 kHz | **152.6 µs / 213.6 µs / 366.2 µs** (5, 7 or 12 clock cycles) | Datasheet [MCU] HIGH. That is roughly **2,700–6,500 instructions per second**, which is why screen wipes and transitions look slow on real hardware |
| ROM | **6,144 words × 12 bits**: 0x0000–0x17FF, stored by MAME as a 0x3000-byte region of 16-bit words | Datasheet; MAME `program_map 0x0000-0x17ff`; `ROM_REGION(0x3000)` [MCU][FW] HIGH |
| Data RAM | **640 words × 4 bits** (0x000–0x27F), i.e. 320 bytes of nibbles | Datasheet; MAME `0x0000-0x027f`; tamalib `MEM_RAM_SIZE 0x280` in its E0C6S46-only build. Current tamalib enables E0C6S48 support by default, so its default `MEM_RAM_SIZE` is 0x300 [MCU][FW] HIGH |
| Display RAM | **160 × 4 bits**: two banks of 80 nibbles at 0xE00–0xE4F and 0xE80–0xECF | Datasheet; tamalib; MAME [MCU][FW] HIGH |
| I/O registers | 0xF00–0xF7F | tamalib `MEM_IO_ADDR 0xF00`; MAME [FW] HIGH |
| LCD driver | **40 segments × 16 commons** (1/16 duty; 1/8 selectable) | Datasheet [MCU] HIGH |
| Timers | clock timer (256 Hz → 1 Hz), stopwatch timer (1/100 s BCD), 8-bit programmable timer, watchdog | Datasheet / technical manual [MCU] HIGH |
| Watchdog | Resets the CPU if not cleared within **3–4 s**; keeps running during HALT | Technical manual §4.2.1; MAME `clock_watchdog()` ("initial reset after 3 to 4 seconds") [MCU][FW] HIGH |
| Sound generator | 8 frequencies, digital envelope (8 duty steps), 1-shot output (31.25 ms or 62.5 ms) | Technical manual §10 [MCU] HIGH |
| SVD (supply voltage detection) | thresholds −2.2 / −2.5 / −3.1 / −4.2 V | Datasheet [MCU] HIGH. Whether the P1 ROM uses it is unknown; tamalib fakes "voltage always OK" [SPEC] |
| Supply / current | 2.2–5.5 V (1.8 V min without OSC3). Typical current at 3.0 V: **2.5 µA in HALT, 6.5 µA operating** (CPU only, at 32 kHz) | Datasheet [MCU] HIGH |
| Initial reset state | PC = bank 0, page 1, step 0x00, i.e. program start 0x100; interrupts disabled; RAM undefined | Technical manual §4.1.5; tamalib `cpu_reset()` [MCU][FW] HIGH |

**Later vintage models.** The **Angel** (Tenshitchi) and **Mothra** use the **E0C6S48**:

- 8,192 × 12 ROM, 768 × 4 RAM, 2 × 102 × 4 VRAM, 51 LCD segments.
- MAME configures them with a **1 MHz OSC3**. The Mothra wiki page says the Mothra uses the faster clock for quicker animations.

Sources: MAME `e0c6s46.cpp` header and `tamaang`/`tamamot` drivers (`E0C6S48`, `set_osc3(1'000'000)`); Tamagotchi Wiki Mothra page ("leverages the ability of the processing unit to run at a faster clock speed"; "the Tamagotchi Angel uses the same processing unit as the Mothra"). [FW][FAN] HIGH for Angel and Mothra.

*Verifier correction (revised by gap-fill):* an earlier draft also listed Morino/Umino, Tamaotch and Genjintch as E0C6S48, and the verifier removed them for lack of a source. **There is a source:** the TamaTool README by jcrona, the TamaLIB author (https://github.com/jcrona/tamatool, section on hardware, checked on a Dec 2026 clone): "the Tamagotchi Angel, Umino (Ocean), Morino (Forest), Mothra, Tamaotch and Genjintch are based on an E0C6S48 Epson MCU running at 32,768 kHz and 1 MHz". So: **Angel, Mothra = E0C6S48 [FW] HIGH** (MAME drivers + README + Wiki); **Umino, Morino, TamaOtch, Genjintch = E0C6S48 [FW-author statement] MEDIUM** (single source, no MAME driver; rhubarbtart's 2023 log still called the Tamaotch decap "a work in progress"). 06 §3.1 and §13 now carry the same split.

**ROM provenance.**
- The P1 ROM used by MAME and tamalib was read optically from a high-resolution die photograph (TamaTool README: "the ROM mask was clear enough to be optically read"; MAME credits digshadow, Segher and azya). The siliconpr0n map page cited below could not be opened (HTTP 403), so the "siliconpr0n" attribution is unverified. MAME lists the ROM as `tama.bin`, "Tamagotchi (Gen. 1, World)", 1997.
- MAME also includes a second 0x3000 `test.bin` found on the die ("test pin enables it?").
- The P2 ROM (`tamag2`, "Gen. 2, Japan") was dumped the same way.
- MAME's driver comment says: "Generation 2 is on the exact same hardware. It's nearly the same game, they only changed the graphics." In fact the game also differs (Higher/Lower instead of Left/Right, different characters), so treat "only graphics" as an oversimplification.
- TamaTool tells P1, P2 and Angel ROMs apart with a CRC32 over a code region: offset 0x2F0, length 0x110 bytes.

[FW] HIGH

### 2.2 Board and peripherals

| Item | Detail | Confidence |
|---|---|---|
| PCB | "TMG-M1"; MCU as chip-on-board under epoxy | MAME driver comment [FW] HIGH |
| Speaker | piezo buzzer on output port **R43** (BZ), 1-bit output (`write_r<4>().bit(3)`) | MAME [FW] HIGH. Originals have soldered piezo speakers; the 2017+ replicas use louder coil speakers [FAN] MEDIUM |
| Buttons | Active-low inputs on port K0: **K02 = left "A"**, **K01 = middle "B"**, **K00 = right "C"**. **K03** is unused on P1/P2; on the Angel it is the **vibration (tap/shake) sensor** | tamalib `hw.c`; MAME `INPUT_PORTS_START(tama/tamaang)` [FW] HIGH |
| Input interrupts | A K00–K03 change raises the input interrupt; the input-relation register sets the edge/polarity | tamalib `cpu.c`; MAME ("inputs are hooked up backwards ... because MCU input ports are all tied to its interrupt controller") [FW] HIGH |
| Reset button | Recessed button in the battery compartment, pressed with a pen tip. **Behaviour:** full reset, the pet is erased and the clock must be set again. **Wiring (CORRECTED by gap-fill #3):** probably the MCU RESET pin, but this is unconfirmed. MAME's `tama`/`tamaang` input ports (`hh_e0c6200.cpp`) define only K00–K02 (+K03 sensor on the Angel). The `reset_button` helper ("when an input is directly wired to MCU RESET pin") is wired up only for `digimon`, so it is not evidence for the Tamagotchi. Behaviourally the result equals the ROM's reset vector (full RAM clear, then clock-set) | Behaviour: Tamagotchi Wiki; tamagotchi.com reset FAQ [FAN] HIGH. Wiring: [SPEC] LOW-MEDIUM (agrees with 06 §3.4) |
| Battery | **2 × LR44** (AG13) alkaline button cells, about 3 V. 2017+ replicas use 1 × CR2032 | Tamagotchi Wiki infobox and "Batteries in a Tamagotchi" [FAN] HIGH |
| Insulation tab | Plastic pull tab in a slot on the right side of the shell; it blocks one battery contact until pulled. Pulling it is the first power-on | Tamagotchi Wiki [FAN] HIGH |
| Size | about 5 cm tall egg shell with keychain | Tamagotchi Wiki [FAN] HIGH |
| Background | Printed card behind the transparent LCD. Gen 1: blue/pink checkerboard, yellow icon bands with pink splats and blue hearts. Gen 2: yellow/blue ripple pattern, pink icon bands with stars | Tamagotchi Wiki; TamaTool `res/p1-background.png` scans [FAN][FW] HIGH |

### 2.3 LCD: matrix and icons

- **Resolution.** 32 columns × 16 rows of square dots, 1 bit per pixel: on (dark) or off (clear, showing the printed background). No greyscale. [FW] HIGH (tamalib `LCD_WIDTH 32`, `LCD_HEIGHT 16`; MAME "32*16 LCD screen + 8 custom segments").
- **How the chip drives it.**
  - The E0C6S46 drives 40 SEG × 16 COM = 640 positions.
  - **32 SEG lines × 16 COM = 512 matrix pixels**.
  - The remaining SEG lines (seg 8, 17, 18, 19, 28, 37, 38, 39) carry the **8 icon segments**.
  - The SEG→X mapping is non-linear (PCB routing):
    - SEG0–7 → x 0–7
    - SEG9–16 → x 8–15
    - SEG29–36 → x 23..16 (reversed)
    - SEG20–27 → x 31..24 (reversed)

  [FW] HIGH (tamalib `seg_pos[]`; MAME/`utils.py` `seg2x`)
- **Display RAM layout.**
  - Each display-RAM nibble holds 4 vertically adjacent pixels (4 COM lines) of one segment column.
  - Bank 0xE00 drives COM0–7, the upper 8 rows. Bank 0xE80 drives COM8–15, the lower 8 rows.
  - Address bit 0 selects COM 0–3 or 4–7 within a bank, and `seg = (addr & 0x7F) >> 1`.

  [FW] HIGH (tamalib `set_lcd()`)
- **Refresh.**
  - MAME's LCD driver callback fires **32 times per second** (OSC1/1024).
  - tamalib redraws the host screen at 30 fps by default.
  - The game itself only changes pixels when the CPU writes display RAM.

  [FW] HIGH
- **Icon order.** The 8 icons, as indexed by tamalib/TamaTool (`set_lcd_icon(i)`, drawn as a 4×2 grid):

  | Index | Row | Icon (P1, English) | Function |
  |---|---|---|---|
  | 0 | top | Food (knife and fork) | feed menu |
  | 1 | top | Light (bulb) | lights on/off |
  | 2 | top | Game (ball/bat) | play |
  | 3 | top | Medicine (syringe; JP and EN P1) | cure sickness |
  | 4 | bottom | Bathroom (duck) | flush poop |
  | 5 | bottom | Meter (scale) | status screens |
  | 6 | bottom | Discipline (scolding face) | scold |
  | 7 | bottom | **Attention** (call) | not selectable; lit by the game when the pet needs something |

  Sources: TamaTool icon grid code and screenshot, where the attention icon is bottom-right; Tamagotchi Wiki "Functions" section and Health-meter page ("the check meter was the sixth icon"). [FW][FAN] HIGH.

  Icon art varies by region. The English P2 (1997) medicine icon is a medicine bottle and spoon instead of a syringe. [FAN] MEDIUM
- **Icon wiring.** The icons are hard-wired LCD segments with fixed artwork, not pixels. The game turns each one on or off. tamalib maps them as `seg 8, com 0..3` → icons 0–3 and `seg 28, com 12..15` → icons 4–7, with alternative seg/com combinations for other ROMs. [FW] HIGH
- **Contrast.** There is an LCD contrast register (0xF72). MAME notes that no supported game seems to use it for fades, and tamalib ignores it. [FW] MEDIUM. Compare the fan report of slight "dimming" in power-saving mode (§7.4).
- **How sprites are stored in ROM.**
  - Graphics are embedded in code as runs of `LBPX` instructions (opcode 0x9xx). Each carries an 8-bit immediate, which is one **8-pixel-tall column** of a sprite.
  - Each run is terminated by `RETD` (0x1xx).
  - So every ROM graphic is a strip **8 pixels high × N columns wide**. Larger images, such as 16×16 characters, are assembled from several strips.

  [FW] HIGH (TamaTool `program.c` `generate_data_map`). (We only describe the format; no bitmaps are reproduced here.)

### 2.4 Pixel-art and screen rendering notes for the app

- Render a 32×16 boolean framebuffer plus 8 icon booleans. Scale with integer factors and nearest-neighbour sampling (MAME advises disabling bilinear filtering).
- Faithful look, as used by TamaTool and the FPGA core:
  - "on" pixels are dark (TamaTool tints them dark blue/black, partly transparent so the background shows through);
  - "off" pixels are fully transparent over the printed background;
  - optionally a faint visible pixel grid.

  The FPGA core offers three modes: solid pixels; separated pixels; separated pixels with a dimmed background. [FW] HIGH
- Real LCDs show slight ghosting, because pixels fade over tens of milliseconds. MAME has a TODO about "LCD deflicker". This is optional polish. [SPEC]

---

## 3. CPU timers, interrupts and the firmware main loop

### 3.1 Hardware time base

All timing derives from the 32.768 kHz crystal through a divider chain. [MCU][FW] HIGH

```
OSC1 32768 Hz
 └─ /128 → 256 Hz ──► clock timer (8-bit counter, TM0..TM7 = 128,64,32,16,8,4,2,1 Hz)
                     │   interrupts on FALLING edge of 32 Hz, 8 Hz, 2 Hz, 1 Hz
                     │   1 Hz also clocks the watchdog (reset after 3–4 s if not cleared)
                     ├──► stopwatch timer (1/100 s BCD, IRQs at 10 Hz and 1 Hz)
                     └──► buzzer envelope / 1-shot timing
 └─ prescaler (256…8192 Hz, or K03 pin) ──► 8-bit programmable timer (reload, IRQ at 0)
```

- The clock-timer interrupt flags are IT32, IT8, IT2 and IT1 (register 0xF00) with masks at 0xF10. [MCU] HIGH
- The programmable timer's input clock can be K03 (with or without noise rejector), 256, 512, 1024, 2048, 4096 or 8192 Hz (register 0xF79, PTC0–2). tamalib assumes 256 Hz ("Assume 256Hz, output disabled"). [MCU][FW] HIGH for the options; MEDIUM that P1 uses 256 Hz.

**Interrupt vectors and priority.** These are the same in tamalib and MAME. Vectors sit in page 1 of the current bank, highest priority first: [FW][MCU] HIGH

| Priority | Source | Vector |
|---|---|---|
| 1 | Programmable timer | 0x0C |
| 2 | Serial interface | 0x0A |
| 3 | Input K10–K13 | 0x08 |
| 4 | Input K00–K03 (buttons) | 0x06 |
| 5 | Stopwatch timer | 0x04 |
| 6 | Clock timer | 0x02 |

**Interrupts actually used by the P1 ROM.**
- The FPGA re-implementer says "only one or two [timers] are actually needed". [FW] MEDIUM
- The ROM disassembly notes reference:
  - a **clock-timer interrupt handler** that maintains the clock and per-minute bookkeeping;
  - a **programmable-timer interrupt** that increments RAM 0x05A, a 4-bit free-running counter used as the game's random source.

  [FW] MEDIUM-HIGH
- The FPGA author also states that **the Tamagotchi ROM does not use HALT or SLP**, the low-power instructions. [FW] MEDIUM. Interrupt cost is modelled as 12 cycles in both tamalib and the FPGA core.
- The serial interface, stopwatch and K10–K13 port appear unused on P1. tamalib does not implement the stopwatch and the P1 runs fine. [FW] MEDIUM

### 3.2 Firmware architecture

Observed in the ROM disassembly. [FW] MEDIUM-HIGH

- **One big state machine.** The ROM is "basically a giant state machine". Each state, such as egg, post-hatch life, death or clock-set, has its own loop that runs "over and over until it meets the conditions to leave that state". These loops contain the decrement, sickness and death checks.
- **Timer interrupts set flags; the main loop polls them.** "The timer interrupt handling code will set flags that the main loop of the program will inspect when deciding to do something." RAM 0x05C holds the pending event to perform, for example pooping or evolving.
- **Clock maintenance happens in the interrupt path.**
  - Seconds live at RAM 0x010–0x011 and are stored in BCD/decimal.
  - 0x02F is a counter incremented on every clock-timer interrupt.
  - 0x03C flags that the clock has been set and is running, telling the code it may increment seconds.
  - When it is not set, as during clock-set mode, time does not advance.
- **Per-minute bookkeeping runs on clock-timer interrupts.** Every minute the code:
  - increments the neglect counter (0x20A–0x20C) when a heart meter is at 0, and clears it otherwise;
  - moves the sickness counter (0x20D–0x20F) up when the pet is sick and down when it is healthy, making the pet sick when it reaches 0;
  - decrements the evolution counter (0x210–0x212) when the pet is **not sleeping**. **Gap-fill #3 correction:** it is decremented whether or not the pet is sick. Both branches of the sickness test at 0xCBC fall through to 0xCC7, and a sick Marutchi's 0x210 was seen counting down in tamalib. [FW] HIGH
- **Decimal mode is rare.** Only weight, age, clock seconds and clock minutes are BCD. The **hour is stored as a binary value** (0–23), as are the minute countdown timers.
- **Watchdog.** Real firmware must reset the watchdog at least every 3–4 s or the chip reboots. This is a hardware requirement [MCU] HIGH; it has no gameplay effect.

**What this means for the app:** the original is a **cooperative, tick-driven design**. A 1 Hz seconds counter drives a minute rollover. On each minute rollover, a fixed list of countdowns is processed. ~~Faster interrupts (2/8/32 Hz and the programmable timer) drive animation frames, key scanning, the buzzer, and the "random" counter.~~ **CORRECTED (gap-fill #3, resolves the contradiction with 05 A1):** only two interrupt sources are enabled.

| I/O write at reset (captured by hooking tamalib `set_io` while running the agg23 ROM image) | Meaning (E0C6S46 manual) |
|---|---|
| 0xF10 ← 8 | Clock-timer interrupt mask: **EIT1 only (1 Hz)**. EIT2/EIT8/EIT32 stay masked |
| 0xF11 ← 0, 0xF13 ← 0 | Stopwatch and serial interrupts masked |
| 0xF12 ← 1 | **Programmable-timer interrupt enabled** |
| 0xF14 ← 0, 0xF15 ← 0 | K00–K03 and K10 input interrupts **masked**: buttons are polled, not interrupt-driven |
| 0xF26 ← 7, 0xF27 ← 0 | Programmable-timer reload = 7 |
| 0xF79 ← 2 | Programmable-timer input clock select 2 (256 Hz per 05 A1) |

Measured in the emulator: **36.60 programmable-timer interrupts/s** (256/7 Hz, one tick ≈ 27.3 ms) and **1 clock-timer interrupt/s**. The 36.6 Hz ISR (0x16F) does buzzer sequencing, button sampling/hold detection and the 0x05A "random" nibble. The 1 Hz ISR (0x11D) advances the seconds and, on minute rollover, calls the per-minute handler (0xC7A). Animation frame timing is derived from the 36.6 Hz tick. [FW] HIGH (executed I/O trace + interrupt-rate measurement; agrees with 05 A1 and 04).

---

## 4. How in-game time advances

### 4.1 Real-time clock

| Fact | Detail | Confidence |
|---|---|---|
| Time base | Crystal-accurate real time; 1 in-game second = 1 real second | [FW][MCU] HIGH |
| 1 in-game day | = 1 real day (24 h); 1 "year" of age = 1 day | [FAN] HIGH (Tamagotchi Wiki P1 page, Meter section: "one year being the equivalent of one day". The quote is on the P1 page, not the Health-meter page) |
| Clock format on P1/P2 | **12-hour AM/PM display**. The Mothra (Dec 1997) was the first vintage model that could switch between AM/PM and 24-hour | [FAN] MEDIUM (Mothra page). Internally the hour is a 0–23 value [FW] MEDIUM |
| Clock at power-on/reset | Starts at **12:00 AM (00:00)**. Fan automation scripts set the clock by pressing A *h* times and B *m* times from a fresh egg, which implies a 0:00 start | [FW-derived] MEDIUM (pygotchi `set_clock()`, tamaR `set_clock()`) |
| Clock-set controls | **A** = hour +1 (wraps), **B** = minute +1 (wraps), **C** = confirm. On later sets, press B (clock screen) then **A+C** to enter set mode | [MAN] HIGH (official FAQ: "Press B to switch to the clock screen, then press A and C together to switch to the clock set screen"; Tamagotchi Wiki) |
| First set after power-on | Egg on screen; pressing **B** goes straight into clock-set mode, no A+C needed | [FAN][FW] HIGH (Wiki: "doing the latter is not necessary from a fresh start"; automation scripts press B, then A×h, B×m, C) |
| Seconds after setting | Seconds are not user-settable. RAM 0x012–0x015 hold the minute/hour being edited; confirming with C restarts the clock (0x03F is the auto-repeat mask, not a C flag; gap-fill #2) | [FW] MEDIUM |

### 4.2 What is timer-based and what is count-based

All values here are P1 values taken from the ROM disassembly ("rhubarbtart" `tama_notes.txt`, `stats.txt`, `timeline.py`). Unless noted: [FW] MEDIUM-HIGH. The *mechanics* belong to other reports; this table only shows **how the time engine schedules them**.

| Mechanic | Type | Unit / rule | RAM (P1) |
|---|---|---|---|
| Egg hatching | minute countdown | Initialized to **5** when the clock is set; −1 per minute; hatches at 0 (then set to 0xF) | 0x07C |
| Hunger-heart loss | minute countdown | Reload = character's hungry rate (Marutchi 50, Tamatchi 75, Mametchi 81 …). At hatch it is 0, so Babytchi reloads to 3 at once | 0x200–0x201 (timer), 0x234–0x235 (rate) |
| Happy-heart loss | minute countdown | Reload = character's happy rate. Initialized to **2** at hatch | 0x202–0x203 (timer), 0x236–0x237 (rate) |
| Poop | minute countdown | Initialized to **15** at hatch. Reloaded to **25** (baby) or **180** (all other stages) after each poop. The counter is **not** reset at evolution: the baby's second poop at ~40 min reloads 25, and only 20 awake minutes pass before evolution at 65 min (the 5-min nap pauses it). So the child poops **~5 min after evolving**, then every 180 awake min. This matches the Wiki ("the baby will poo twice (15 and 40–45 minutes after hatching) … at the child stage, it will leave poo after five minutes, and then one poo every three hours") [FW][FAN] MEDIUM-HIGH | 0x206–0x207 |
| Sickness | minute countdown (12-bit) | Decrements while healthy, increments while sick; 0 → sick. Reload = per-character "time to sickness" (e.g. Babytchi 45, Marutchi 990, Mametchi 3900 min) | 0x20D–0x20F, reload 0x238–0x23A |
| Evolution | minute countdown (12-bit, max 4095) | Decrements only while **healthy and awake**. Babytchi 60, Marutchi 1380, Tamatchi 2220, Kuchitamatchi 1380 awake minutes. For adults, reaching 0 sets the "will lay egg at death" flag | 0x210–0x212, reload 0x240–0x242 |
| Neglect | minute count-up | Counts up while hungry or happy hearts are 0; cleared when both are non-zero | 0x20A–0x20C |
| Attention → care mistake | minute window | If the need is unmet when the window ends, a care mistake is recorded. Hunger/happy: Wiki 15 min; disassembly notes "I think it's actually 14 minutes". **Lights: RESOLVED, 64 min (gap-fill #3, ROM executed; §4.9 and 03 §9.2).** The counter is zeroed at bedtime and runs +1/min while asleep; the CM comes at 0x40. Light→OFF after bedtime cancels it; ON does not re-arm. Previously disputed: the Wiki P1 page implies the same 15 min, but the disassembly notes say "64 minutes for care mistake on lights". The notes describe 0x204–0x205 as the *lights* counter, with the icon lit while 0x205 < 4, i.e. while the 8-bit count is below 0x40 = 64. The Wiki's Care page also says some releases keep the icon on "for an hour", and the Angel page gives 60 min. The counter clamps at 0xF, so at most one lights mistake per bedtime | 0x204–0x205 (lights), 0x208 (hunger/happy call) |
| Discipline calls | **count-based**: number of heart decrements | Every hungry or happy heart decrement lowers the countdown; at 0 a discipline ("false") call may happen, depending on 0x214. Reload is 6 or 7 decrements per character | 0x213, 0x214, reload 0x243 |
| Babytchi nap | minute schedule | Sleeps 40 min after hatching (0x216–0x217 = 40) for **5 min** (0x215 = 5). Baby wake/sleep hours are 0xFF, meaning no clock-based schedule | 0x215–0x217 |
| Sleep/wake | time-of-day compare | Each character has a wake hour and a sleep hour | 0x230–0x233 |
| Age | **event count**: +1 per wake-up | BCD, 2 digits | 0x054–0x055 |
| Sick count | event count | 3 sicknesses in one stage → death | 0x049 |
| Adult care mistakes | event count | 5 → death (most adults) | 0x04F |
| Heart-rate aging | event at wake-up | Each wake-up applies `rate = rate − floor(rate/4)` to both heart rates once the adult is "old". **Trigger RESOLVED by gap-fill static trace (02 §3.5): the wake-up handler 0xF1D–0xF34 calls 0xF3D for both intervals when 0x050 = F and the countdown 0x210–212 = 0, i.e. `timeline.py` is right; no floor.** Former dispute: `timeline.py` starts it when the adult's evolution countdown expires; the same author's hacking log says "once an adult Tama first gets sick, it will start getting more needy every day"; the Wiki says stats speed up "every time the Tamagotchi gets sick from old age". The per-wake-up step is from `timeline.py` [FW] MEDIUM | via 0x234–0x237 |

**Key engine rule.** Per the disassembly simulator (`timeline.py`) and the note on 0x210, the **hunger, happy, poop, sickness and evolution countdowns all tick only while the pet is awake**. Nothing decays during the night. A real day therefore has only the character's **awake minutes** of "game time": Mametchi is awake 09:00–22:00, or 780 min/day. [FW] MEDIUM. *Verifier note:* `tama_notes.txt` states "does not get decremented while it's sleeping" only for the evolution counter (0x210). For hunger, happy, poop and sickness, the awake-only rule comes from the author's `timeline.py` simulator, which he reports as "very accurate", plus fan consensus that pets don't lose hearts or poop overnight. It is not a quoted ROM observation. **Gap-fill #3: now confirmed from the ROM itself** (per-minute handler 0xC82 skips all of them while 0x04A bit 3 is set; RAM watch in tamalib; §4.9). [FW] HIGH

> Example: Babytchi evolves after 60 awake minutes. Its 5-minute nap pauses that countdown, so evolution happens **65 minutes** after hatching. This matches the fan-documented "evolves to child after 65 minutes" (Tamagotchi Wiki). The two independent sources agree. [FW][FAN] HIGH

### 4.3 Heart-loss rates and aging

The firmware's aging step is `x − (x >> 2)`, i.e. `x − floor(x/4)`, from `do_f3d` in `utils.py`. Mametchi's hunger rate then runs:

81 → 61 → 46 → 35 → 27 → 21 → 16 → 12 → 9 → 7 → 6 → 5 → (4 → 3 → 3 …)

[FW] MEDIUM-HIGH

- `stats.txt` prints 12-entry vectors. The smallest printed values are Mametchi 5/6, Maskutchi 4/4 and Tarakotchi 3/3 minutes. The author's hacking log says the same in prose: Mametchi "starts out losing 1 hungry heart every 81 minutes … all the way down to a minimum of 5 minutes". [FW] MEDIUM-HIGH
- **DISPUTED.** The Tamagotchi Wiki instead states that "heart loss rate caps at 1 Hungry heart every 6 minutes, and 1 Happy heart every 7 minutes" on originals (16 minutes on 2017 replicas).
  - The Wiki's 6/7 is exactly one more than Mametchi's datamined 5/6. A plausible explanation is an off-by-one between the reload value and the observed period, for example if the timer is reloaded with N but the event fires one tick after it reaches 0. This is unverified [SPEC].
  - The pure formula reaches a fixed point of 3 minutes, but the 12-entry vectors are consistent with adults dying, at the 3rd sickness, after about 12 old-age wake-ups. So 3 minutes is probably never reached except by characters whose vectors already end there, such as Tarakotchi.
  - ~~For implementation, use the datamined vectors and treat the final entry as the floor.~~ **Superseded (gap-fill static trace, 02 §3.5):** the ROM routine 0xF3D has no compare, clamp or step counter, so the interval keeps shrinking to the fixed point 3 at every wake-up. The 12-entry vectors are only `rip.py`'s print length, and the Wiki's 6/7 is Mametchi's value after ~10 natural old-age wake-ups. The trigger is the wake-up handler (0xF1D–0xF34) once 0x050 = F and the evolution countdown 0x210–212 = 0. [FW] HIGH. **Executed confirmation (gap-fill #2, P1 ROM in tamalib):** a Mametchi whose evolution countdown was forced to expire was kept alive for 20 in-game days. Its hunger/happy periods at successive 09:00 wake-ups were 81/91 → 61/69 → 46/52 → 35/39 → 27/30 → 21/23 → 16/18 → 12/14 → 9/11 → 7/9 → 6/7 → 5/6 → 4/5 → 3/4 → **3/3**, then stayed 3/3 through age 20. **Floor = 3 min for both meters.** HIGH
- The "oldie strat" follows from this:
  - the ROM stops registering hunger/happy care mistakes once a rate drops **below 15 minutes**;
  - because each **wake-up** shortens the rate, repeatedly setting the clock across the wake hour (the author says "10 times is safe") ages the pet artificially;
  - this drives the rates under 15 minutes, so an old adult can no longer die from care mistakes.

  [FW] MEDIUM (rhubarbtart, confirmed on P1 code and observed on P2)

### 4.4 Sleep, the age counter, and day boundaries

**Per-character schedule.** These are P1 values from the ROM; the hour is compared against the clock. [FW] MEDIUM-HIGH

| Character (P1) | Wakes | Sleeps |
|---|---|---|
| Babytchi | n/a (5-min nap 40 min after hatch) | n/a |
| Marutchi | 09:00 | 20:00 |
| Tamatchi | 09:00 | 21:00 |
| Kuchitamatchi | 09:00 | 21:00 |
| Mametchi / Bill | 09:00 | 22:00 |
| Ginjirotchi | 09:00 | 22:00 |
| Maskutchi | 11:00 | 23:00 |
| Kuchipatchi | 09:00 | 22:00 |
| Nyorotchi | 09:00 | 22:00 |
| Tarakotchi | 10:00 | 22:00 |

P2 schedules have not been datamined in a public source. [SPEC]

**Age.**
- **Age +1 at every wake-up** (the sleeping → awake transition). It does **not** increment at midnight on P1/P2. [FW] MEDIUM-HIGH (`timeline.py`); [FAN] HIGH (Wiki: "a year will be added to its age on the check meter every time it wakes up").
- Hatch day = age 0.
- Age is stored as 2 BCD digits, so 99 is the maximum displayable value. [FW] MEDIUM
- **Babytchi nap and age (verifier update; now HIGH).** **Firmware confirmation (gap-fill static trace of agg23 `tama.asm`, https://github.com/agg23/tamagotchi-disassembled):** the scheduler at 0xF0E–0xF15 sends a sleeping Babytchi (character index 0x05D = 1) whose nap counter 0x215 has reached 0 straight to the common wake-up handler 0xF1D, which executes the BCD age increment on 0x054–055 (0xF21–0xF29) for every character. So the nap wake-up adds 1 year, and Marutchi starts at age 1. [FW] HIGH. Earlier evidence: The `timeline.py` model counts the nap's wake-up as +1 age. A 1997 fan log supports this. It describes the Osutchi/Mesutchi baby as following "exactly the same [schedule] as Babitchi (P1) and ShiroBabitchi (P2)", then notes "There was one difference. When they took a nap, neither of them aged 1 year when they awoke". That implies the P1/P2 baby **does** turn age 1 after its nap (mimitchi.com/html/molog1.htm). It also fits the Wiki's "teen at age 3, adult by age 6" given the awake-minute evolution counters. [FAN-indirect][FW-sim] MEDIUM. The earlier claim that "fan reports show babies at age 0" had no source and is withdrawn.

**Going to sleep.**
- When bedtime is reached, the pet falls asleep and the attention icon lights.
- If the lights are not turned off within the window, a care mistake is recorded. The ROM counter clamps, so this is at most one per night. ~~**Window length DISPUTED:** 15 min (Wiki P1/Care pages) vs **64 min**~~ **RESOLVED: 64 min** (P1 ROM executed independently by gap-fill #3 and #2. Marutchi asleep at 20:00, lights left on: 0x204–205 counts 0 → 0x3F, is set to 0xF0 at 21:04, and 0x042 + 1 at that minute.) The Wiki's 15 min is wrong for this call. Implement 64 min. [FW] HIGH
- The pet does not age or "grow" while asleep. [FW][FAN] HIGH

**Lights.**
- The lights state is a flag (0x04B).
- Turning the lights off while the pet is awake has no health effect on P1. It only hides the screen, so poop and sickness can't be seen. [FAN] MEDIUM-HIGH

### 4.5 Pause: is there one?

- **P1/P2 have no dedicated pause function.**
- **Entering clock-set mode stops the clock.** The pet "will not age, lose hearts, poop etc. as long as the clock is in adjustment mode". [FAN] HIGH (Tamagotchi Wiki, P1 and Angel pages). This agrees with the firmware: the 0x03C "clock valid and active" flag gates the seconds increment [FW] MEDIUM.
- 1990s fan guides refer to "pausing" a pet this way (mimitchi.com tips: secret-character timing "depends on … if you have paused him at all"). [FAN] MEDIUM
- When you exit clock-set mode at a later time of day, the countdowns resume **from where they stopped**. Nothing is fast-forwarded.
- A dedicated pause menu does not appear on any vintage model. It arrived only on later models outside this scope. [SPEC] LOW

### 4.6 Changing the clock mid-life

Derived from the firmware structure: [FW] MEDIUM

- The countdowns are relative minute counters, not absolute timestamps. **Moving the clock forward or back does not consume or refund any countdown minutes.**
- Changing the time of day *does* change whether the pet should be asleep. Crossing the wake hour produces a **wake-up event, which ages the pet by 1** and, for old adults, shortens the heart rates. This is the mechanism behind the "oldie strat".
- Setting the clock into the pet's night puts it to sleep, which stops all countdowns until wake time.
- Time spent in clock-set mode is "lost" game time.

### 4.7 Power loss, battery death, and reset

| Event | Behaviour | Confidence |
|---|---|---|
| First power (tab pulled) | Hardware reset → ROM starts at 0x100 → egg screen; clock not yet valid | [FW][FAN] HIGH |
| Reset button | Hardware reset; RAM re-initialized by the program; **pet and clock lost**; new egg, clock must be set | [FAN] HIGH (Wiki; tamagotchi.com FAQ). tamalib's `cpu_reset()` zeroes all RAM [FW] |
| Battery removal | Same as reset: no non-volatile memory, so the state is lost. "Lost data cannot be restored" (official FAQ, about replicas) | [FW][MAN] HIGH |
| Low battery (P1/P2) | **No low-battery screen.** The unit keeps running until the voltage is too low, then shuts off without warning. Fans say the image "vanishes really slowly" as the LCD fades | [FAN] HIGH (Wiki P1 page; Batteries page) |
| Low battery (later vintage) | The P1 Wiki page says the Mothra (Japan) and the Angel (international) introduced a low-battery screen ("BATT" on Angel). The Wiki's Batteries page says instead "starting from the Tamagotchi Angel onward". The Japanese Angel (Aug 1997) predates the Mothra (Dec 1997), so the two pages are slightly inconsistent about the Japanese Angel | [FAN] MEDIUM-HIGH |
| Watchdog reboot | Only if the firmware hangs; not part of gameplay | [MCU] HIGH |
| After death | New egg: press **A+C** together on the death screen. The clock keeps its time, so no re-set is needed | [MAN] HIGH (official FAQ); [FAN] |

**Battery life:** we found no reliable figure for P1 life on 2 × LR44. Anecdotal reports from the period suggest weeks to a few months, depending on how much sound is used. [SPEC] LOW. Physics notes: the MCU core draws about 6.5 µA; the piezo and the LCD bias dominate.

### 4.8 Behaviour while you are not looking

- The device **never stops** (no HALT, per the FPGA author). It keeps animating the pet on screen, the clock keeps running, and all countdowns run while the pet is awake. [FW] HIGH
- **Calls.** When a need arises, the pet **beeps and lights the attention icon**. Triggers are:
  - hungry or happy meter empty;
  - fell asleep with the lights on;
  - a "false" discipline call.

  It does **not** call for poop or sickness. [FAN] HIGH (Wiki "Attention" section).
- If unanswered for **14 awake minutes** (call counter 0x208/0x209 set to 1, +1 per awake-minute tick, mistake at 0xF; fans say "15 minutes"), the icon goes out and a care mistake is recorded. Unanswered discipline calls instead count as discipline mistakes. The window is frozen while asleep and is restarted by every later empty-meter expiry (see 03 §9.4). [FW] HIGH (gap-fill static trace of 0x31C, 0xCD9, 0xFC6)
- ~~**Unknown:** how many times a P1 repeats its call beep during the 15-minute window.~~ **RESOLVED (gap-fill #3, ROM executed):** each call event plays the call motif **once**: 9 repetitions of a short high/long low double-beep, about 4.9 s in total. The window is then silent. Repeats come only from new call events, e.g. each later heart-timer expiry while the meter is still empty. See §7.2a. [FW] HIGH

**How often does it want the player?** This is a consequence of the timers above.

- An awake young character loses one hunger heart every 50–75 min and one happy heart every 60–85 min. With 4 hearts each, a full meter empties in roughly **3.3–5.7 h**.
- Poop arrives every **3 h** for every stage after the baby.
- Discipline calls come after every 6–7 heart decrements.
- Bedtime adds one lights-off call per night.
- In practice an attentive owner is pinged about every 1–2 hours during waking hours. The babytchi hour and old adults are much more demanding: rates fall toward 5–10 min.

[FW-derived] MEDIUM

### 4.9 Per-minute processing order and the single-event queue (gap-fill #3)

The P1 handles time in **two layers**. Both were traced statically in agg23's `tama.asm` and then confirmed by executing the ROM in a patched tamalib, with a RAM-write hook that logs the writing PC. [FW] HIGH unless noted.

**Layer A: the per-minute handler, inside the 1 Hz clock ISR** (`label_312`/`label_314`, 0xC7A–0xCCF). While the egg exists (0x07C ≠ F) it only counts the hatch timer 0x07C down. Once hatched, the order is fixed:

| Step | Asleep (0x04A bit 3 set) | Awake |
|---|---|---|
| 1 | Babytchi: nap-length 0x215 −1, then **return** | Babytchi only: nap countdown 0x216–217 −1 (clamped at 0) |
| 2 | Others: bedtime lights counter 0x204–205 +1 (saturates at 0xFF), then **return** | hunger-heart timer 0x200–201 −1 (clamp 0) |
| 3 | — | happy-heart timer 0x202–203 −1 (clamp 0) |
| 4 | — | care-call window 0x208 +1 if non-zero (saturates at F) |
| 5 | — | discipline-call window 0x209 +1 if non-zero (saturates at F) |
| 6 | — | poop timer 0x206–207 −1 (clamp 0) |
| 7 | — | neglect counter 0x20A–C: +1 if hunger = 0 **or** happy = 0, otherwise cleared |
| 8 | — | sickness counter 0x20D–F: +1 if sick, otherwise −1 (clamp 0) |
| 9 | — | evolution countdown 0x210–212 −1 (clamp 0), **sick or not** |

The ISR only moves counters. It never makes the pet poop, sick, hungry or evolve.

**Layer B: the event scheduler** (`label_357`, 0xF00–0xFD8). It runs in the foreground, called over and over from the idle main-screen loop (0x52D) and also from the clock screen (0x2AF), the game's guess loop (0x831), the game's result loop (0x6C3) and one sub-menu loop (0xE75). It returns at once if the egg has not hatched **or if an event is already pending in 0x05C**. So there is **one event slot and no queue**. Each pass checks conditions in a fixed priority order, and the **first one that raises an event ends the pass**:

| Prio | Condition (awake pass) | Action |
|---|---|---|
| 1 | Bedtime: Babytchi 0x215 ≠ 0 and 0x216 = 0; others: hour ≥ sleep hour (0x232) or hour < wake hour (0x230) | event 1, fall asleep. The bedtime routine zeroes 0x204–205 |
| 2 | 0x049 ≥ 3; or (non-baby) neglect ≥ 0x2D0 (720 awake min); or (non-baby, sick) 0x20D ≥ 0x160 (352); or 0x04F ≥ 5 | event 6, **death** |
| 3 | 0x210 = 0 | not final stage (0x050 < F): event 5, **evolve**. Final adult: set 0x04E = F, no event |
| 4 | 0x206 = 0 | event 4, **poop** (the counter on screen increments and 0x206 reloads at the *end* of the ~8 s animation) |
| 5 | healthy and 0x20D = 0 | **become sick** (0x048 = F, 0x049 +1). **No event, no sound**: the pass continues |
| 6 | 0x200 = 0 | reload from 0x234; hunger −4; if hunger was < 4: set 0 and raise event 2 (call). Otherwise 0x213 −1 |
| 7 | 0x202 = 0 | same for happy (reload from 0x236) |
| 8 | 0x213 = 0 | reload from 0x243; gate 0x214 += discipline + 1; no carry and not Babytchi: event 3 (discipline call) |
| 9 | 0x208 = F | clear; book a care mistake unless Babytchi |
| 10 | 0x209 = F | clear; discipline mistake 0x051 +1 |

An **asleep pass** does only two things. If the wake hour has come (Babytchi: 0x215 = 0), it wakes the pet: lights on (0x04B = F), age +1, and for a final adult whose countdown has expired it shortens the heart intervals by ¼. Otherwise it books the lights care mistake once 0x205 ≥ 4 (§ lights, 03 §9.2).

**Consequences for re-implementation and catch-up:**

- **Simultaneous events are never dropped, only serialised.** Timers clamp at 0, so a condition stays true until it is served. Event handlers play their animation without calling the scheduler, so the next event fires the moment the previous animation ends. Example (Marutchi with poop, evolution, sickness, hunger and happy all due in one minute): evolution animation (~9 s), then poop (~8 s), then the two calls.
- **Real-hardware race (new finding).** The ISR can interrupt a scheduler pass part-way through. If it lands after the evolution check and before the sickness check, that pass makes the pet sick first. I re-ran the setup above at 8 sub-second offsets. Four runs gave *sick → hunger call → evolve → poop* and four gave *evolve → poop → calls*. In the second order the evolution **reloads 0x20D, so the due sickness never happens**. On a real unit the outcome when sickness and evolution fall in the same minute is therefore effectively random. For a deterministic app, run each minute's Layer A step and then Layer B passes in table order until no event is raised (evolution beats sickness), and treat that as "faithful modulo a sub-second race".
- **Babytchi poop vs nap (settles 02/06).** After hatch at T, the poop timer (15, reload 25) hits 0 at T+15 and T+40. The nap countdown (40) also hits 0 at T+40. Sleep has priority, and while asleep all timers and checks are frozen, so the 2nd poop appears **right after the nap, at T+45 (+8 s of animation)**. Measured: poops at T+15 and T+45, nap T+40…T+45, sick at T+50 (no snacks), evolution animation starts at T+65.
- **Nothing happens while asleep.** No poop, sickness, heart loss, call, death or evolution can start during sleep, because the counters are frozen and the awake checks are skipped. A death condition that is already true fires on the first awake pass after waking, i.e. seconds after the wake-up. The wake-up itself is silent.
- **Evolving into night.** If the new character's sleep window contains the current hour, it falls asleep on the very next pass, and the bedtime lights counter starts. Observed: Tamatchi → Maskutchi at 10:14 slept immediately (Maskutchi wakes at 11:00).
- **Menus, games and animations.** The ISR (Layer A) keeps running in every state except clock-set mode. Events raised while the clock screen, the game or the food/light sub-menu is open abort that screen and go to the event handler. During care animations (eating, flushing, medicine, scolding) the scheduler is not called, so a due event waits for the animation to finish. [FW] MEDIUM (static reading of the five call sites; only the main screen and the game were exercised in the emulator)
- **Sickness can also start outside the minute tick:** a snack that takes 0x20D to 0 makes the pet sick on the next scheduler pass, within the snack animation's aftermath (03 §6.2).

---

## 5. RAM variable map (P1)

From "rhubarbtart" *TAMA NOTES: IMPORTANT MEMORY LOCATIONS* (P1 ROM in MAME/Ghidra). Addresses are **nibble addresses** in the 0x000–0x27F data RAM. Multi-nibble values are little-nibble-first unless noted. tamalib/TamaTool's realtime memory editor (`tamatool -e`) displays this same RAM, but TamaTool itself ships **no** symbolic map. **[FW] MEDIUM-HIGH overall; entries marked (?) are the author's own guesses.**

### 5.1 Clock, input, UI

| Addr | Meaning |
|---|---|
| 0x010–0x011 | Clock seconds (BCD) (?) "likely" |
| 0x012–0x013 | Minute being set in clock-set mode (BCD) |
| 0x014–0x015 | Hour being set (binary/hex) |
| 0x026 / 0x028 | Buttons currently pressed / copy |
| 0x027 / 0x029 | Buttons pending service / copy |
| 0x02A–0x02B | Display-RAM write offset during screen transitions |
| 0x02C / 0x02D | ~~Selected icon~~ **Icon-segment display bitmasks**, upper / lower row. The selection index is in 0x075 / 0x0A0 (gap-fill #2: corrected per the 04 §2 disassembly reading. Observed in the running ROM: with Food selected and the Attention icon lit, 0x02C = 1 and 0x02D = 8, i.e. bit 0 of the upper row and bit 3 of the lower row) |
| 0x02E | ~~Clock-screen loop control~~ **Once-per-second redraw-clock flag** (04 §2) |
| 0x02F | Counter incremented on each clock-timer interrupt |
| 0x032–0x037 | Buzzer state/settings (a value < 7 at 0x034/35 silences the buzzer) |
| 0x03C | Clock valid/running flag (gates the seconds increment) |
| 0x03F | ~~"C pressed to finish clock set"~~ **Auto-repeat enable mask** (A\|B in clock-set mode, else 0; 04 §1) |
| 0x05A | Incremented on every programmable-timer IRQ, wraps 0xF→0; **random source** |
| 0x05C | Next event to perform (poop, evolve, …) |
| 0x05E | Current animation id |
| 0x073 | Last fed was a snack (sets the menu default) |
| 0x075 / 0x076 / 0x078 | Menu cursor / cursor max / cursor initial value |
| 0x07B | **Mute flag** (?) speculative |
| 0x07C | Hatch countdown (init 5, −1 per minute after the clock is set) |
| 0x07D | Interrupt re-enable guard |
| 0x080–0x084 | Mini-game: input delay, input, rounds left, score, win/lose decision |

### 5.2 Pet state

| Addr | Meaning |
|---|---|
| 0x040 | Hunger (hearts) |
| 0x041 | Happiness (hearts) |
| 0x042 | Care mistakes before adulthood (cumulative across stages) |
| 0x043 | Discipline (0–15 scale; +4 per successful scold, so 4 = 25 %) |
| 0x046–0x047 | Weight (BCD); +1 per meal, +2 per snack |
| 0x048 | Sick flag (writing 0x8 makes the pet sick) |
| 0x049 | Sickness count this stage (3 → death) |
| 0x04A | Sleep flag (writing 0x8 → sleep) |
| 0x04B | Lights (0 = off, F = on) |
| 0x04D | Number of poops on screen |
| 0x04E | Will lay an egg at death (adult lived past its "evolution countdown") |
| 0x04F | Adult care mistakes (5 → death; not used for Maskutchi→Bill) |
| 0x050 | Growth-chart vector to use at the next evolution (7 vectors) |
| 0x051 | Discipline mistakes |
| 0x054–0x055 | Age (BCD) |
| 0x05D | Character index: 1 Babytchi, 2 Marutchi, 3 Tamatchi, 4 Kuchitamatchi, 5 Mametchi, 6 Ginjirotchi, 7 Maskutchi, 8 Kuchipatchi, 9 Nyorotchi, A Tarakotchi, B Bill |

### 5.3 Timers (minutes, binary)

| Addr | Meaning |
|---|---|
| 0x200–0x201 | Minutes to next hunger-heart loss (0 at hatch) |
| 0x202–0x203 | Minutes to next happy-heart loss (2 at hatch) |
| 0x204–0x205 | Attention / lights window (0x205 < 4 → attention icon on) |
| 0x206–0x207 | Minutes to next poop (15 at hatch; reload 25 baby / 180 otherwise) |
| 0x208 | Called because a heart meter was empty |
| 0x209 | Needs scolding |
| 0x20A–0x20C | Neglect minutes (hearts at 0) |
| 0x20D–0x20F | Sickness countdown (+1 per minute while sick, −1 per minute while healthy) |
| 0x210–0x212 | Evolution countdown (awake and healthy minutes only) |
| 0x213 | Heart decrements left until the next discipline check |
| 0x214 | Discipline-call skip accumulator |
| 0x215 | Babytchi nap length (5) (?) |
| 0x216–0x217 | Babytchi minutes until nap (40) |

### 5.4 Per-character parameter block (loaded on hatch or evolution)

| Addr | Meaning |
|---|---|
| 0x230–0x231 | Wake hour (0xFF for baby) (?) |
| 0x232–0x233 | Sleep hour (0xFF for baby) (?) |
| 0x234–0x235 | Hunger-heart loss period (min) |
| 0x236–0x237 | Happy-heart loss period (min) |
| 0x238–0x23A | Sickness countdown reload |
| 0x23B | Medicine doses to cure (encoded; 0xC → 2 doses) |
| 0x23C–0x23D / 0x23E–0x23F | Min / max weight |
| 0x240–0x242 | Evolution countdown reload |
| 0x243 | Discipline countdown reload (heart decrements) |
| 0x244 | Initial discipline |
| 0x245–0x247 | Game: win threshold, input delay if winning, input delay if losing |
| 0x248 | Bites per meal (1 → 2 bites, 0 → 4 bites) |

**Other emulator projects.** We searched the obvious emulator front-ends (TamaTool, tamaR/pygotchi, ArduinoGotchi, MCUGotchi, TamaLIBretro) for a published RAM map. None publish symbolic RAM addresses. The pygotchi/tamaR auto-care bots read the **screen** by pattern-matching pixels rather than RAM. [FW] HIGH (source inspection)

---

## 6. Emulator main-loop structure (tamalib) and what it implies

tamalib (C, GPLv2, by Jean-Christophe Rona) is the reference portable emulator. Its key structure: [FW] HIGH

- `tamalib_mainloop()`: loop `{ handler(); tamalib_step(); every 1/30 s → update_screen(); }`.
- `cpu_step()`:
  1. fetch and decode a 12-bit opcode;
  2. **wait in real time** for the previous instruction's 5/7/12 cycles (`wait_for_cycles`, using a tick counter at 32768 Hz plus a drift-free remainder accumulator);
  3. execute;
  4. `handle_timers()`;
  5. if the I flag is set, `process_interrupts()`, which takes the highest-priority pending interrupt: push PC, clear I, jump to the vector, charge 12 cycles.
- `handle_timers()` maintains eight divider timestamps (2/4/8/16/32/64/128/256 Hz half-periods). It toggles the bits of clock-timer data registers 0xF20 and 0xF21, and raises the clock-timer IRQ on the **falling edges of 32, 8, 2 and 1 Hz**. The programmable timer decrements at 256 Hz and raises its IRQ and reloads at 0.
- Speed control: `speed_ratio` gives 1× real time, 10×, or 0 = unlimited (TamaTool key **f**). Because the game counts its own seconds from these interrupts, running the emulator at 10× makes **game time run 10× faster**. This is how the FPGA core's turbo (1×, 2×, 4×, 50×, "Max" ≈ 1800×) fast-forwards a pet.
- Save states serialize CPU registers, the tick counter, all timer timestamps, programmable-timer state, interrupt state and the full RAM (TamaTool `state.c`). **The emulated clock does not sync with the host clock on load.** The game resumes at its saved in-game time, so real time that passed while the emulator was off is lost. ArduinoGotchi, for example, simply auto-saves every 60 minutes and the pet is frozen while powered off.

Implications for the Kotlin re-implementation (design guidance, not original behaviour):

1. Keep a **wall-clock anchored** game clock (hour, minute, second) plus a "clock valid" flag. While in clock-set mode, freeze everything.
2. Run gameplay logic on a **minute tick**: decrement each awake-only countdown, process events, update neglect and sickness counters. Run animation on a faster tick of about 2–8 Hz. The original's frame timing is not documented in sources, so measure it in an emulator.
3. To reproduce "it keeps living while you are away", **catch up after the app was backgrounded** by simulating elapsed minutes one at a time. Advance the time of day per minute, apply sleep/wake transitions (aging on wake), and run each awake minute's countdowns. Never apply one large decrement: the per-minute order of events matters, for example a heart decrement triggering a discipline call, or the 15-minute attention windows.
4. Never derive countdowns from absolute timestamps. The originals are relative counters, which is what makes clock changes harmless to them (§4.6).
5. Keep a small free-running 4-bit counter (or a seeded PRNG) for randomness. The ROM's randomness comes from timing (0x05A).

---

## 7. Sound system

### 7.1 Hardware capability

[MCU][FW] HIGH

**Pitches.** The buzzer frequency is selected by register 0xF74, BZFQ2..0:

| BZFQ | Hz |
|---|---|
| 0 | 4096.0 |
| 1 | 3276.8 |
| 2 | 2730.7 |
| 3 | 2340.6 |
| 4 | 2048.0 |
| 5 | 1638.4 |
| 6 | 1365.3 |
| 7 | 1170.3 |

These are integer divisions of 32768 Hz: /8, /10, /12, /14, /16, /20, /24, /28. In musical terms they lie roughly between D6 and C8. Melodies are therefore restricted to these 8 pitches plus silence.

**Other controls.**
- **On/off:** written to R43 (register 0xF54 bit 3; writing 0 enables the buzzer).
- **Envelope:** optional digital envelope with an 8-step duty-ratio decay, stepping every 62.5 ms (ENVRT = 0) or 125 ms (ENVRT = 1).
- **1-shot:** a 1-shot buzzer burst of 31.25 ms or 62.5 ms, triggered through 0xF75. These are likely key clicks [SPEC].
- **Rhythm:** comes from the game code toggling the buzzer and changing BZFQ on timer ticks. There is no dedicated tone sequencer.

### 7.2 Sound events

Fan-documented events. [FAN] MEDIUM

- Attention call (the pet beeps and the attention icon lights).
- Button-press beeps.
- Sound-toggle confirmation beep ("indicated by a unique beep").
- Successful discipline: "a special sound effect will play".
- Hatching, evolution, game start, game win/lose and death sequences each have their own jingle.

On the 2017 replicas some sounds are altered; for example the game-start sound is faster.

The exact note sequences and durations are **not documented in any source found**. To reproduce them faithfully, capture the `set_frequency` and `play_frequency` HAL calls from tamalib while running the original ROM. This is clean-room *measurement*, not copying ROM bytes. [SPEC]

### 7.2a Measured buzzer sequences (gap-fill #3)

**Method.** I ran the P1 ROM image rebuilt from agg23's annotated disassembly (`tama.asm`) in a patched tamalib, hooked every write to 0xF74 (BZFQ pitch index), 0xF75 (envelope / one-shot) and 0xF54 (R43 = buzzer gate, on when bit 3 = 0), and drove the game with scripted button presses. These are timing *measurements*, not ROM bytes. Pitch index → Hz: 0 = 4096, 1 = 3276.8, 2 = 2730.7, 3 = 2340.6, 4 = 2048, 5 = 1638.4, 6 = 1365.3, 7 = 1170.3. **0xF75 is always written 0**: no envelope and no one-shot mode, so every sound is a plain 50 %-duty square wave gated on and off by the 36.6 Hz programmable-timer ISR. Durations are therefore multiples of one PT tick (≈ 27.3 ms). [FW] HIGH for pitches, order and repeat counts. MEDIUM-HIGH for the exact ms, because the emulator's cycle timing can shift ±1 tick.

| Event | Sequence (pitch Hz × on-time; gaps in parentheses) | Ticks |
|---|---|---|
| Key click (A, B, or the confirming B of any menu) | 2048 × 53 ms | 2 |
| C (cancel/back) on the idle screen | silent | — |
| Power-on / reset display test | 2340.6 × 1.34 s | ≈ 49 |
| Egg countdown (5 min) | silent | — |
| **Hatch** | 2048 × 1.26 s, then **immediately the call motif** (the hatch itself raises the first empty-hunger call, 02 §3.2) | ≈ 46 |
| **Attention call motif** (empty hunger/happy, bedtime lights call, discipline call; all identical) | [2730.7 × 53 ms (55 ms) 2340.6 × 219 ms (218 ms)] **× 9**, period 547 ms, total ≈ 4.9 s | [2 on, 2 off, 8 on, 8 off] × 9 |
| Call repetition | **None.** The motif plays once when the call is raised. The rest of the 14-min window (hunger, discipline) and the 64-min bedtime window are silent. A new motif plays only when a new call event is raised, e.g. at the next heart-timer expiry while the meter is still empty (Babytchi: every 3–4 min, which explains rory's "beeps non-stop" newborn). | — |
| Meal, snack, refused meal, flush (Duck), medicine (healthy or sick), Meter pages, Lights on/off, scold with no call pending | **Only the key click.** No eating, flushing or injection jingle | 2 |
| **Scold during a discipline call** (success) | 2048 × ≈ 1.75 s | ≈ 64 |
| Poop appears | silent | — |
| Sickness onset | silent (no event, no call) | — |
| Wake-up | silent | — |
| **Evolution** | 3276.8 × 2.54 s, starting at the minute tick that triggers the evolution animation | ≈ 93 |
| **Game start** (after B on Game) | key click, 2730.7 × 1.78 s, (≈ 160 ms), 3276.8 × 0.30 s | 65, 11 |
| Game, waiting for a guess | alternating 2340.6 × 53 ms and 1638.4 × 53 ms blips, 4–9 ticks apart, in step with the pet's look-left/look-right frames; loops until a button is pressed | 2 each |
| Guess press | key click, then the result about 1.45 s later | — |
| Round won | 1170.3 × 218 ms | 8 |
| Round lost | 1170.3 × 163 ms (110 ms) 1170.3 × 327 ms | 6, 12 |
| Next round started early by a button press during the result | 2048 × 107 ms | 4 |
| **Game over** (after round 5) | 2048 × 1.56 s, then the round-won motif (if the game is won) or the round-lost motif | 57 |
| **Death** (event 6, ≈ 65 s total) | 33 × [2340.6 × 519 ms, period 1.23 s], then 6 × [2340.6 × 683 ms, period ≈ 1.8 s], then 4 × [2340.6 × 792 ms, period 2.68 s], then 2340.6 × 2.21 s. A slowing knell; the death screen afterwards is silent | 19/45, 25/66, 29/98, 81 |
| Sound **off** (A+C toggles 0x07B F→0) | 2048 × 80 ms, 2340.6 × 53 ms | 3, 2 |
| Sound **on** (A+C toggles 0x07B 0→F) | 1638.4 × 51 ms, 2340.6 × 53 ms | 2, 2 |

Sources: agg23 `tama.asm` (https://github.com/agg23/tamagotchi-disassembled), tamalib `hw.c` frequency table (https://github.com/jcrona/tamalib), E0C6S46 Technical Manual §10.4 (envelope registers). The toggle sounds were each observed once, because chord detection is timing-sensitive in the harness [FW] MEDIUM. Everything else was reproduced at least twice.

### 7.3 Muting

- **A+C pressed together on the main screen toggles sound on or off** on P1/P2. A unique beep confirms. [MAN] HIGH (official FAQ: "Press A while pressing C button to switch ON and OFF").
- It does not work while the pet is dead or during certain animations, such as pooping or dying. [FAN] MEDIUM
- With sound off, the attention icon still lights; only the beep is suppressed. [FAN] HIGH
- ~~The mute flag is probably RAM 0x07B.~~ **CONFIRMED (gap-fill #3, executed):** 0x07B = 0xF means sound on and 0x0 means muted; it starts at F after reset. Each A+C on the idle main screen XORs it. While muted the unit is **completely silent**: no key clicks, no call motif, no jingles (the buzzer gate 0xF54 is never opened). The attention icon still lights. The Angel notes give the same meaning ("F if not muted, 0 if muted"). [FW] HIGH

### 7.4 "Power-saving" dimming

- The Tamagotchi Wiki states that "five seconds after the last sound effect is played, the Tamagotchi will enter a power-saving mode, indicated by the screen dimming slightly". It leaves this mode the next time a sound plays, so with sound off it stays dimmed permanently. [FAN] MEDIUM
- Hardware evidence is ambiguous:
  - the FPGA author found that the P1 ROM never executes HALT;
  - MAME says games don't appear to use the LCD-contrast register.

  The dimming may come from a change in buzzer or output-port state affecting the LCD drive voltage, or from LCD-contrast writes that the emulators ignore. **Unresolved.** [SPEC]
- **Verifier hypothesis: the heavy-load protection mode (HLMOD).** The best candidate found is HLMOD, register 0xF71 bit D0. Per the E0C6S46 Technical Manual §3.3:
  - the chip has a "heavy load protection mode" for when "the load of the battery … becomes heavy due to the buzzer";
  - in that mode the LCD system voltages are generated differently: VL1 regulated and VL2/VL4/VL5 = 2/3/4 × VL1, instead of VL2 regulated with VL1 = ½ VL2;
  - programmers must "set up at least 2 seconds wait time" before cancelling it after heavy-load (buzzer) driving.

  A ROM that sets HLMOD whenever it beeps and clears it a few seconds after the last sound would produce exactly the reported effect: slightly different contrast while sounds play, then a slight dim ~5 s later, and permanently "dim" with sound off. Both MAME and tamalib accept 0xF71 writes without modelling any contrast change, which explains why emulators show no dim. **ROM code confirmed (gap-fill, static; agrees with 05 §A3):** 0xF71 is written in only four places in the P1 ROM: init (0x11ED: ALOFF + contrast 0xF72 = 8; 0x1218: 0xF71 = 0) and the buzzer service. `buzzer_control` (0x1C1–0x1C9) reloads the 8-bit countdown 0x038–039 with 0x58 and sets HLMOD (`OR MX,1`) whenever a tone is active. `dec_0x038_off_load_prot_buzzer` (0x1D7–0x1DF) counts it down on idle programmable-timer ticks and clears HLMOD (`AND MX,0xE`) on underflow, after 89 ticks × 27.3 ms ≈ **2.4 s** after the last tone. The contrast register 0xF72 is never written after init. So the only firmware mechanism that can change the panel's look around sounds is HLMOD. **Mechanism [FW] HIGH; visible effect and size [MCU][SPEC] LOW-MEDIUM** (Epson's typical voltages give only ~2 % more drive in HLMOD, i.e. slightly *darker* during and ~2.4 s after a sound, then back to normal). **Timing DISPUTED:** firmware ≈ 2.4 s vs the Wiki's "five seconds". The contrast-register theory (06 §3.3) is ruled out for P1.
- For the app, a subtle 5-second idle dim is an optional authenticity detail.

---

## 8. Version differences relevant to hardware and time

| Model | Year | MCU | Screen | Time-engine differences |
|---|---|---|---|---|
| Tamagotchi (Gen 1, "P1"), JP | 23 Nov 1996 | E0C6S46 @ 32.768 kHz | 32×16 + 8 icons | Baseline described in this document |
| Gen 1 English / international (Bandai America) | US 28 May 1997 (Canada 1 May, UK 8 May), per Tamagotchi Wiki. **DISPUTED US date:** Wikipedia-derived text gives US 1 May 1997 | same | same | Same game engine. Regional sprites (bread meal vs rice; angel-in-stars death screen vs Japanese ghost and grave); weight in ounces. MAME's die-read ROM is labelled "World" |
| Gen 2 / *Shinshu Hakken!!* ("P2") | 1997 | same (identical hardware) | same | Different characters and game (Higher or Lower); English weight in pounds; same clock, sound and battery behaviour. Disassembly author found the "oldie strat" applies to P2 too |
| Tamagotchi Angel | JP Aug 1997, NA Feb 1998 | E0C6S48 (32.768 kHz + 1 MHz OSC3) | 32×16 + 8 icons | Adds a vibration/sound sensor on K03, a low-battery "BATT" screen, prayer and stroll events (a stroll lasts 5 min). Same clock-set pause and A+C mute. Teen at age 2, adult at age 3 |
| Mothra no Tamagotchi | Dec 1997 | E0C6S48 (MAME `tamamot` uses the Angel config with 1 MHz OSC3) | 32×16 | First with a 12h/24h clock option; faster animations via OSC3; cocoon stage lasts 1 h |
| Osutchi/Mesutchi | Dec 1997 | (not covered by MAME) | **18×29** | Connectable "marriage" units; babies last 24 h |
| 2017+ replicas | 2017 JP / 2018 global | new hardware, CR2032 | 32×16 | Low-battery screen; minimum heart rate ~16 min; quicker animations; different discipline logic. **Not the target** |

Sources: Tamagotchi Wiki release pages; MAME `hh_e0c6200.cpp`; tamalib README. [FW][FAN] HIGH for MCU and screen; MEDIUM for details.

---

## 9. Recommended approach to remaining unknowns

These are unknowns that could be measured. Doing so is lawful clean-room work if the user owns a ROM dump; we do not distribute it.

1. **Exact animation frame timing** (pet walk cadence, the period of the 2-frame idle animation, transition wipe speed): log display-RAM writes from tamalib with timestamps.
2. **Melodies:** log tamalib `set_frequency` and `play_frequency` calls with timestamps for each event, then transcribe them as frequency-index plus duration tables.
3. **Call-beep repeat pattern** during the 15-min attention window.
4. ~~**Which clock-timer interrupt rates the ROM enables**~~ **RESOLVED (gap-fill #3):** 0xF10 = 8, so only 1 Hz (§3.2).
5. ~~**Programmable-timer clock and reload**~~ **RESOLVED (gap-fill #3):** 0xF79 = 2 (256 Hz), reload 7, measured 36.6 Hz (§3.2).

---

## 10. Quick reference: numbers

| Quantity | Value | Conf. |
|---|---|---|
| Crystal | 32.768 kHz | HIGH |
| Instructions/s | ~2.7k–6.5k | HIGH |
| ROM / RAM / VRAM | 6144×12 bit / 640×4 bit / 160×4 bit | HIGH |
| LCD | 32×16 px + 8 icons (40 SEG × 16 COM driver) | HIGH |
| Clock-timer IRQs | 32, 8, 2, 1 Hz (falling edges) | HIGH |
| Watchdog | 3–4 s | HIGH |
| Buzzer pitches | 8: 4096 … 1170.3 Hz | HIGH |
| Buttons | A (K02), B (K01), C (K00); reset; P1 K03 unused | HIGH |
| Batteries | 2 × LR44 | HIGH |
| Hatch delay after clock set | 5 min | HIGH |
| Baby → child | 60 awake min + 5-min nap = 65 min | HIGH |
| Baby nap | starts 40 min after hatch, lasts 5 min | MEDIUM-HIGH |
| Poop interval | baby: 15 then 25 min; child's first poop ~5 min after evolving (carry-over); later: 180 min | MEDIUM-HIGH |
| Age increment | +1 per wake-up, including the baby's nap (firmware: nap wake uses the common wake handler 0xF1D, age += 1 at 0xF21) | HIGH |
| Attention window (hunger/happy/discipline) | ~15 min (firmware note: ~14) | MEDIUM-HIGH |
| Lights-off window | **64 min, RESOLVED (ROM executed, gap-fill #2/#3)**; the Wiki's 15 min is superseded | HIGH |
| Minimum heart-loss period | ~~last entry of datamined vector (Mametchi 5/6 min); Wiki says 6/7~~ **3 min (fixed point of x − ⌊x/4⌋; ROM executed by gap-fill #2: Mametchi reaches 3/3 at its 15th old-age wake-up and stays there)** | RESOLVED, HIGH |
| Countdowns during sleep | frozen | MEDIUM-HIGH |
| Pause | only by staying in clock-set mode | HIGH |
| Sound toggle | A+C on main screen | HIGH |
| Power-save dim | ~5 s after last sound (fan report); mechanism probably HLMOD (unconfirmed) | MEDIUM (mechanism LOW) |
| Low-battery warning | none on P1/P2 | HIGH |

---

## Sources

- **Gap-fill #3 measurements (Dec 2026):** the P1 ROM image reconstructed from the opcode column of agg23's annotated disassembly (https://github.com/agg23/tamagotchi-disassembled, `tama.asm`) was run in a locally patched copy of jcrona's TamaLIB (https://github.com/jcrona/tamalib). The patch added hooks that log I/O writes (0xF10–0xF7D) and RAM writes with the writing PC. Python scripts drove the buttons and read RAM and the LCD. No ROM bytes or sprite bitmaps are reproduced here. Cross-checked against MAME `hh_e0c6200.cpp` (https://github.com/mamedev/mame/blob/master/src/mame/handheld/hh_e0c6200.cpp) and the E0C6S46 Technical Manual (Epson).

**Firmware and emulator evidence**
- jcrona/tamalib: `cpu.c`, `cpu.h`, `hw.c`, `hw.h`, `tamalib.c`, `hal.h`, README. https://github.com/jcrona/tamalib
- jcrona/tamatool: README, `src/program.c` (sprite format, ROM CRC detection), `src/state.c` (save-state layout), `src/tamatool.c` (icon layout), `res/` and `misc/` (background scans, screenshot). https://github.com/jcrona/tamatool
- jcrona/mcugotchi. https://github.com/jcrona/mcugotchi
- MAME `src/mame/handheld/hh_e0c6200.cpp` (tama / tamag2 / tamaang / tamamot drivers). https://github.com/mamedev/mame/blob/master/src/mame/handheld/hh_e0c6200.cpp
- MAME `src/devices/cpu/e0c6200/e0c6s46.cpp` (clock timer, watchdog, buzzer, LCD driver). https://github.com/mamedev/mame/blob/master/src/devices/cpu/e0c6200/e0c6s46.cpp
- rhubarbtart, "Tamagotchi P1 Hacking" (2023 ROM analysis). https://rhubarbtart.neocities.org/p1hackinglog.html (now 301-redirects to https://rhubarbtart.neocities.org/p1hackinglog)
  - Notes: https://rhubarbtart.neocities.org/file/tama_notes.txt
  - Character stats: https://rhubarbtart.neocities.org/file/stats.txt
  - Timeline simulator: https://rhubarbtart.neocities.org/file/timeline.py
  - Helpers: https://rhubarbtart.neocities.org/file/utils.py
- agg23/fpga-tamagotchi: README and docs/overview.md (no HALT use; timers; turbo). https://github.com/agg23/fpga-tamagotchi
- Almarch/pygotchi and Almarch/tamaR (automation scripts; `set_clock()` sequence; screen-based care bots). https://github.com/Almarch/pygotchi , https://github.com/Almarch/tamaR
- GaryZ88/ArduinoGotchi README (auto-save every 60 min). https://github.com/GaryZ88/ArduinoGotchi
- Veryyes/E0C6S46-Ghidra-Processor (disassembly tooling). https://github.com/Veryyes/E0C6S46-Ghidra-Processor
- siliconpr0n die images (ROM optical read). https://siliconpr0n.org/map/bandai/tamagotchi-v1/ (**unverified**: returned HTTP 403 to the verifier; the optical-read claim itself is confirmed by the TamaTool README)
- TamaLIBretro docs. https://docs.libretro.com/library/tamalibretro/

**Chip documentation**
- Epson E0C6S46 datasheet PF992-02. https://download.epson-europe.com/pub/electronics-de/asmic/4bit/62family/datasheet/ds_6s46.pdf
- Epson E0C6S46 Technical Manual (§4.2 watchdog, §8.1 clock timer, §8.3 programmable timer, §10 sound generator). https://download.epson-europe.com/pub/electronics-de/asmic/4bit/62family/technicalmanual/tm_6s46.pdf

**Official and fan references**
- Tamagotchi Official FAQ (Original series: clock set, sound toggle, 5-minute hatch, A+C new egg). https://tamagotchi-official.com/gb/series/original/faq/
- Tamagotchi Wiki, "Tamagotchi (1996 Pet)". https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)
- Tamagotchi Wiki, "Batteries in a Tamagotchi" (redirects to "Batteries"). https://tamagotchi.fandom.com/wiki/Batteries
- Tamagotchi Wiki, "Tamagotchi Angel". https://tamagotchi.fandom.com/wiki/Tamagotchi_Angel
- Tamagotchi Wiki, "Mothra Tamagotchi". https://tamagotchi.fandom.com/wiki/Mothra_Tamagotchi
- Tamagotchi Wiki, "Care Mistake" (redirects to "Care"). https://tamagotchi.fandom.com/wiki/Care
- Tamagotchi Wiki, "Health meter". https://tamagotchi.fandom.com/wiki/Health_meter
- Tamagotchi Wiki, "Sickness". https://tamagotchi.fandom.com/wiki/Sickness
- Tamagotchi Wiki, "Egg (growth stage)". https://tamagotchi.fandom.com/wiki/Egg_(growth_stage)
- Tamagotchi Wiki, "Tamagotchi Life Cycle". https://tamagotchi.fandom.com/wiki/Tamagotchi_Life_Cycle
- Tamagotchi Wiki, "Tamagotchi Osutchi and Mesutchi". https://tamagotchi.fandom.com/wiki/Tamagotchi_Osutchi_and_Mesutchi
- Mystic Fortress / mimitchi.com, 1990s Tamagotchi tips. http://mimitchi.com/html/tamatip.htm
- mimitchi.com, 1997 Osutchi/Mesutchi log (comparison with the P1/P2 baby nap and age). https://mimitchi.com/html/molog1.htm
- Epson E0C6S46 Technical Manual §3.3 "Heavy Load Protection Mode" (HLMOD, register 0xF71), the basis of the dimming hypothesis. Same URL as the technical manual above.

## Open questions / uncertainties

1. **Heart-rate floor (RESOLVED by gap-fill: no floor, fixed point 3, trigger = wake-up after countdown expiry; see 02 §3.5).** Previous text:** The disassembly formula `x − floor(x/4)` reaches 3 min. The datamined vectors end at 5/6 min for Mametchi, and the author's log independently says "down to a minimum of 5 minutes". The Wiki claims a "cap" of 6/7 min, which may be an off-by-one in how the period is measured. Use the vectors. Also open: what triggers aging (evolution-countdown expiry vs first old-age sickness).
2. **Attention window.** Hearts-empty and discipline windows are now **resolved: 14 awake minutes** (03 §9.4). The Wiki says 15 min for all calls. The firmware notes say ~14 min for hunger/happy and explicitly "64 minutes for care mistake on lights", consistent with the 0x205 < 4 icon condition. The Angel Wiki says 60 min for lights. Still DISPUTED; it needs an emulator test.
3. **Babytchi nap (RESOLVED, HIGH: firmware wake handler 0xF1D increments age on the nap wake-up too).** The simulator counts the nap's wake-up as +1 age, and a 1997 fan log implies P1/P2 babies age to 1 after their nap ("There was one difference [on Osu/Mesu]. When they took a nap, neither of them aged 1 year"). MEDIUM. Not confirmed in ROM code.
4. ~~**Seconds and clock-timer rate.**~~ **RESOLVED (gap-fill #3):** only the 1 Hz IRQ is unmasked (0xF10 = 8). It alone advances the seconds at 0x010–0x011 and calls the per-minute handler. [FW] HIGH
5. ~~**Programmable-timer configuration**~~ **RESOLVED (gap-fill #3):** the ROM writes reload 7 and clock select 2 at reset. The measured interrupt rate is 36.6 Hz. [FW] HIGH
6. **Mute flag** RAM 0x07B is speculative.
7. **The "power-saving dim" mechanism.** The leading hypothesis is that the ROM toggles HLMOD (0xF71 D0, the heavy-load protection mode, which changes the LCD drive voltages) around buzzer use; see §7.4. It needs a 0xF71 write trace to confirm.
8. **Call beep repetition and all melody note data** are undocumented. They need emulator capture.
9. **Clock display at power-on.** Inferred to be 12:00 AM from automation scripts; not confirmed from a manual scan. No scan of the 1996/1997 original instruction leaflet was found; official instructions cited here come from the current Original-series FAQ, which covers the replicas but describes the same controls.
10. **P2 parameters** (sleep hours, heart rates, timers) have not been datamined publicly. The P2 is assumed to share the engine.
11. **Game-win probability arithmetic.** `tama_notes.txt` describes a carry test `M[0x05A] + M[0x245] + 1`, which would give 7/16 = 43.75 % for the default threshold 8. `stats.txt` prints 50 % (8/16). They are off by one; see the mini-game report.
12. **Battery life** on 2 × LR44 has no reliable figure.
13. **The English/US ROM.** Is it byte-identical in logic to the Japanese P1, differing only in sprites? MAME has one "World" P1 ROM and no separate Japanese P1 ROM.

## Verification log

An adversarial verifier checked this report on 2026-12-15 against sources it downloaded and read itself:

- jcrona/tamalib and jcrona/tamatool, cloned;
- MAME `hh_e0c6200.cpp`, `e0c6s46.cpp` and `e0c6s46.h`, fetched raw from master;
- the Epson E0C6S46 datasheet PF992-02 and Technical Manual, both PDFs text-extracted;
- rhubarbtart `tama_notes.txt`, `stats.txt`, `timeline.py`, `utils.py` and the hacking log;
- agg23/fpga-tamagotchi, Almarch/pygotchi and Almarch/tamaR;
- Tamagotchi Wiki wikitext via the MediaWiki API: P1, Angel, Mothra, Osutchi/Mesutchi, Batteries, Care, Health meter, Sickness and Egg pages;
- the tamagotchi-official.com FAQ;
- mimitchi.com pages.

| # | Claim | Verdict | Note |
|---|---|---|---|
| 1 | P1/P2 use an E0C6S46 at 32.768 kHz; P2 is on identical hardware | confirmed | MAME `tama` driver: `E0C6S46(config, m_maincpu, 32.768_kHz_XTAL)`; comment "Generation 2 is on the exact same hardware"; `tamag2` uses the same config. tamalib `TICK_FREQUENCY 32768` |
| 2 | E0C6S46 ROM 6144×12, RAM 640×4, VRAM 160×4, 40 SEG × 16 COM, 108 instructions, 152.6/213.6/366.2 µs | confirmed | Datasheet PF992-02 features list, verbatim. Minor: tamalib's *default* build has RAM size 0x300 (E0C6S48 enabled), not 0x280 |
| 3 | LCD 32×16 plus 8 icons in the stated order | confirmed | tamalib `LCD_WIDTH 32`/`LCD_HEIGHT 16`/`ICON_NUM 8`; MAME "32*16 LCD screen + 8 custom segments"; icon order matches the Wiki section order and "the check meter was the sixth icon" |
| 4 | Clock-timer IRQs on falling edges of 32/8/2/1 Hz from 256 Hz; watchdog 3–4 s | confirmed | Technical Manual §8.1.2 and §4.2.1 verbatim; MAME `clock_watchdog` "initial reset after 3 to 4 seconds"; tamalib "Generate interrupt on falling edge only" |
| 5 | Interrupt vectors and priority (0x0C … 0x02) | confirmed | tamalib `interrupts[]` table; Technical Manual Table 11.2.1 (102H clock timer, low … 10CH programmable timer, high) |
| 6 | Buzzer: 8 frequencies, R43, 1-shot 31.25/62.5 ms, envelope 62.5/125 ms | confirmed | Technical Manual Table 10.3.1, §10.4 ("62.5 ms (16 Hz) when 0 … 125 ms (8 Hz) when 1"), SHOTPW, R43 ("When 0 is written: Buzzer signal output"); MAME `.bit(3)` on R4 |
| 7 | Buttons active-low, K02 = A, K01 = B, K00 = C; K03 unused on P1, vibration sensor on Angel | confirmed | tamalib `hw_set_button`; MAME `INPUT_PORTS_START(tama)`/`(tamaang)` "Vibration Sensor" |
| 8 | P1 uses 2 × LR44 with insulation tab; replicas 1 × CR2032 | confirmed | Wiki P1 infobox and Design section; Batteries page. The cited "Batteries_in_a_Tamagotchi" URL is a redirect to "Batteries" (fixed) |
| 9 | No low-battery screen on P1/P2; Mothra (JP) and Angel (intl) introduced one | confirmed (minor inconsistency) | Wiki P1 page says exactly this; the Wiki Batteries page says "starting from the Tamagotchi Angel onward". Noted in §4.7 |
| 10 | Egg hatches 5 min after clock set; 0x07C initialized to 5, −1 per minute | confirmed | Official FAQ "Set the clock and wait 5 minutes for it to hatch"; `tama_notes.txt` 0x07C verbatim |
| 11 | Clock set: B shows clock, A+C enters set; A = hour, B = minute, C = confirm; fresh start skips A+C | confirmed | Official FAQ verbatim; Wiki P1 Clock section. The FAQ is the replica-era official FAQ (legend annotated) |
| 12 | Clock-set mode pauses aging, hearts and poop | confirmed | Wiki P1 and Angel pages verbatim; `tama_notes.txt` 0x03C "OK to increment the seconds counter". "Only pause" is consistent with all sources but is a negative claim |
| 13 | A+C on main screen toggles sound | confirmed | Official FAQ "Press A while pressing C button to switch ON and OFF"; Wiki Sound section |
| 14 | Age +1 at each wake-up, not midnight | confirmed | Wiki P1 Light section verbatim; `timeline.py` |
| 15 | All countdowns tick only while awake | corrected (downgraded) | Only the evolution counter is stated as not decrementing during sleep in `tama_notes.txt`. The others rely on the `timeline.py` simulator and fan consensus. Kept at MEDIUM with an explicit note |
| 16 | Babytchi evolves after 60 awake min; nap at 40 for 5 min gives 65 min | confirmed | `stats.txt` (60), `tama_notes.txt` 0x215/0x216 (5/40), Wiki "evolves to the Child stage after 65 minutes" |
| 17 | Poop timer 15 at hatch, reload 25 (baby) / 180 | confirmed, extended | `tama_notes.txt` verbatim. Added the derived "child poops ~5 min after evolving", which matches the Wiki |
| 18 | P1 sleep schedules | confirmed | `stats.txt` verbatim, all 10 characters |
| 19 | Base heart-loss rates and `x − floor(x/4)` aging at wake-up after the evolution countdown | confirmed (values); trigger DISPUTED | Rates match `stats.txt`; `do_f3d` in `utils.py` re-derived by hand as `x − (x>>2)`, which reproduces the vectors. The trigger differs between `timeline.py` (evolution countdown), the author's log ("once an adult first gets sick") and the Wiki ("every time it gets sick from old age") |
| 20 | Wiki says 6/7-min cap, conflicting with the 5/6 datamined values | confirmed (as a dispute) | Wiki P1 page says 6/7 (and 16 on replicas). The author's log independently says "minimum of 5 minutes" for Mametchi. Off-by-one hypothesis added |
| 21 | Below 15 min the ROM stops registering hunger/happy care mistakes; "10 times is safe" | confirmed | Hacking log verbatim; the author found it on a P2 and confirmed it in code |
| 22 | Attention window ~15 min (notes ~14) | confirmed for hunger/happy; corrected for lights | The notes also say "64 minutes for care mistake on lights". The table previously attached the 0x205 < 4 condition to all calls, but the notes tie it to lights. Marked DISPUTED |
| 23 | RAM map (0x040–0x05D) | confirmed | Matches `tama_notes.txt` line by line; the entries are the author's interpretations (MEDIUM) |
| 24 | Timer RAM 0x200–0x212 | confirmed | Matches `tama_notes.txt` |
| 25 | Sprites stored as LBPX runs terminated by RETD | confirmed | TamaTool `program.c` lines 145–153 (`>>8 == 0x9` LBPX; `>>8 == 0x1` RETD) |
| 26 | P1 ROM does not use HALT/SLP | confirmed (as the FPGA author's statement) | fpga-tamagotchi `docs/overview.md`: "To my surprise, Tamagotchi doesn't use the halt or sleep functionality". Not independently verified in the ROM |
| 27 | Screen dims ~5 s after last sound | confirmed (as a fan claim); mechanism hypothesis added | Wiki P1 Sound and Battery section verbatim. Verifier found HLMOD (Technical Manual §3.3), which changes LCD voltages and must be held ≥ 2 s after buzzer use; proposed as the likely mechanism (unconfirmed) |
| 28 | Reset or battery removal erases pet and clock; A+C makes a new egg after death | confirmed | Wiki P1 Design and Death sections; official FAQ ("lost data cannot be restored"; "Press the A Button and C Button at the same time to make a new Egg") |
| 29 | Release dates JP 23 Nov 1996; NA 28 May 1997; Canada 1 May; UK 8 May | confirmed with dispute | All four dates appear on the Wiki P1 page. A Wikipedia-derived source gives the US as 1 May 1997; marked DISPUTED |
| 30 | Angel and Mothra use E0C6S48 with 1 MHz OSC3; Mothra first with 12/24 h | confirmed (Angel/Mothra); extra models MEDIUM | MAME `tamaang`/`tamamot` use the E0C6S48 config with `set_osc3(1'000'000)`; Wiki Mothra trivia confirms 12/24 h. The listing of Morino/Umino, Tamaotch and Genjintch as E0C6S48 was removed for lack of a source; **gap-fill found one** (TamaTool README) and restored them at MEDIUM |
| 31 | P1 clock 12 h AM/PM, starting 12:00 AM after reset | unverifiable (inference stands) | pygotchi `care_p1p2.py set_clock()` and tamaR `actions.R` do press B, then A×hour (0–23), then B×minute, which is consistent with a 0:00 start. The 12 h display is only implied by the Mothra trivia. No manual scan found |
| 32 | MAME LCD at 32 Hz (OSC1/1024); tamalib 30 fps; emulator speed-up speeds game time | confirmed | MAME `m_lcd_driver->adjust(attotime::from_ticks(1024, m_osc1))`; tamalib `DEFAULT_FRAMERATE 30`; TamaTool `f` key cycles 1×/10×/unlimited |
| 33 | "1 year = 1 day" quote source | corrected | The quote is from the Wiki P1 page (Meter section), not the Health-meter page |
| 34 | ROM read optically from a siliconpr0n die photo | partially verified | The optical read is confirmed by the TamaTool README; the siliconpr0n page returned 403, so that attribution is unverified |
| 35 | The baby-nap/age open question | answered (MEDIUM) | The 1997 mimitchi.com Osu/Mesu log implies the P1/P2 baby ages to 1 after its nap. The earlier unsourced "fan reports show age 0" was withdrawn |
| 36 | Official manual/FAQ as [MAN] for 1996/97 units | corrected (scope) | The FAQ is the replica-era Original FAQ; no 1996/97 leaflet was verified. Legend annotated |
| 37 | Battery life on 2 × LR44 | unverifiable | No reliable figure found; stays LOW |
