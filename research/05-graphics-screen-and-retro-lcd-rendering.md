# Screen graphics & how to recreate the retro monochrome LCD

> Research report 05 of the Retro-tamagochi project. Scope: Part A, what the original 1996–1998 Bandai Tamagotchi screen was and how the firmware drew to it (P1/Gen 1, P2/Gen 2, the US/international releases, and Angel where relevant). Part B, how to reproduce the look faithfully in an Android/Kotlin app.
>
> Companion reports: `01-hardware-clock-and-time-engine.md` (MCU, timers, RAM map), `02-lifecycle-hatching-and-evolution.md`, `03-stats-needs-and-care-mechanics.md`. Where this report overlaps with 01, it adds new firmware evidence; it does not repeat 01.

## Evidence tags

| Tag | Meaning |
|---|---|
| **[FW]** | From firmware or emulator source: the E0C6S46 die-read ROM disassembly (agg23/tamagotchi-disassembled), tamalib/TamaTool, MAME `hh_e0c6200.cpp` / `e0c6s46.cpp` |
| **[MCU]** | From the Epson E0C6S46 Technical Manual (official chip datasheet) |
| **[MAN]** | Bandai manual / official product info |
| **[FAN]** | Consistent fan-community consensus (Tamagotchi Wiki, Thaao's Tamas, TamaTalk, fan sprite rips and GIFs) |
| **[MEAS]** | Measured by us for this report from published images (TamaTool resource scans/photos, wiki sprite files). Shows our arithmetic, so the reader can check it |
| **[SPEC]** | Our inference, a physics argument, or a design suggestion. Not a fact about the original |

Confidence: **HIGH** = primary source or several agreeing sources. **MEDIUM** = one good source or a strong inference. **LOW** = anecdotal, conflicting, or derived.

Copyright note: this report describes sprites in words (size, style, frame count, behaviour). It does **not** reproduce Bandai bitmaps or ROM bytes. The ASCII grids used during research to decode fan GIFs are deliberately left out.

---

# PART A — The original screen

## A1. Summary table (the numbers a re-implementer needs)

| Property | Value | Evidence / confidence |
|---|---|---|
| Dot-matrix resolution | **32 × 16** dots, 1 bit per dot (on = dark, off = clear) | tamalib `LCD_WIDTH 32`, `LCD_HEIGHT 16`; MAME "32*16 LCD screen + 8 custom segments" [FW] HIGH |
| Extra segments | **8 fixed-shape icon segments**: 4 in a row above the matrix, 4 below | tamalib `ICON_NUM 8`; TamaTool draws them as a 4×2 grid [FW] HIGH |
| Grey levels | None. Each dot is on or off. A global contrast register has 16 steps (see A3) | [MCU] HIGH |
| Pixel aspect | Square dots (TamaTool uses the same stride in x and y; MAME layout is titled "LCD Pixel Aspect" and uses native aspect) | [FW] HIGH |
| LCD controller | Internal to the E0C6S46 MCU: 40 SEG × 16 COM, **1/16 duty**, frame frequency **fOSC1/1024 = 32 Hz**. Bias: **1/4** (verifier correction; the earlier draft said 1/5). The internal LCD supply uses 1/4 bias; 1/5 bias needs an external supply, and with an external supply the contrast register does not work. The ROM writes the contrast register and the toy runs on LR44 cells, so it almost certainly uses the internal 1/4-bias supply. | Epson TM ch. 7 + §7.2 + pin notes [MCU] HIGH (duty/frame); bias MEDIUM-HIGH (inference) |
| Contrast at boot | Register 0xF72 set to **8** ("medium") by the ROM init routine | disassembly `set_init_mem_and_int` [FW] HIGH |
| LCD on/off at reset | Hardware resets with ALOFF=1 (all dots blanked). The ROM writes 0xF71=0 later ("allow LCD pixels to display normally") | [MCU][FW] HIGH |
| Firmware "frame" | The game draws into a RAM video buffer (page 0x100), then copies it to display RAM (0xE00/0xE80) with interrupts disabled | disassembly `copy_video_buf_to_vram` [FW] HIGH |
| Base periodic tick | Programmable timer: 256 Hz clock, reload = 7 → interrupt every **7/256 s ≈ 27.3 ms (≈ 36.6 Hz)**. Drives buzzer sequencing, button sampling, and delay counters. The 1 Hz clock-timer interrupt drives the clock | disassembly (`set_init_mem_and_int`: 0xF26/0xF27 = 0x07, 0xF79 = 2 → 256 Hz) + Epson TM §8.3 (8-bit down-counter that interrupts when it reaches 00H and reloads; reload 00H means 256 counts, so reload N gives N counts) [FW][MCU] HIGH. **Executed check (gap-fill #3):** an I/O-write trace at reset shows 0xF10 = 8, 0xF12 = 1, 0xF14 = 0 (keys polled, no key IRQ), 0xF26 = 7, 0xF79 = 2. The measured ISR rates are 36.60/s and 1/s. 01 §3.2 was corrected to match |
| Idle animation cadence | **Not documented** in any source we found. Fan GIFs use 400–750 ms per frame | [FAN] LOW. Must be measured |
| Sprite tile format in ROM | Graphics stored as runs of `LBPX` instructions. Each 8-bit immediate is **one 8-pixel-tall column**. Tiles are 4, 8 or 16 columns wide × 8 rows | TamaTool `program.c`; disassembly graphics table [FW] HIGH |
| Character sprite box | Up to **16 × 16**, built from an upper 16×8 half and a lower 16×8 half | disassembly graphics table [FW] HIGH |
| Small objects | **8 × 8** tiles: food, poop, skull, Z, hearts, sparkle, arrows, text fragments | [FW] HIGH |
| Physical screen | ~2 cm square visible window (Nippon.com). Our photo-scaling estimate: window ≈ 23 × 22 mm, matrix ≈ 22 × 11 mm, dot pitch ≈ 0.68 mm | [FAN] MEDIUM / [MEAS] LOW |
| Device size | ≈ 54 mm high × 43–44 mm wide × 18–19 mm deep (2017+ **replica** retail listings, e.g. Uniqlo UT H54 × W43 × D18 mm; no 1996 spec sheet found) | [MAN-ish, replica] MEDIUM for the replica, LOW–MEDIUM for the 1996 unit |
| Backlight | None. Transparent LCD over a **printed card** (Gen 1: blue/pink checkerboard, yellow icon bands; Gen 2: yellow/blue ripple, pink icon bands) | Tamagotchi Wiki [FAN] HIGH; TamaTool scans [FW] HIGH |

## A2. The dot matrix and how the hardware addresses it

### A2.1 Controller geometry [MCU][FW] HIGH

- The E0C6S46 has 16 common (COM) and 40 segment (SEG) terminals, so it can drive at most 640 dots. Epson TM ch. 7: "16 common terminals and 40 segment terminals and can drive a maximum of 640 (40 × 16) dots."
- The Tamagotchi glass uses **32 SEG lines × 16 COM** for the matrix (512 dots). A handful of the other SEG×COM intersections are the 8 icons.
- Display memory sits at **0xE00–0xE4F** (COM 0–7) and **0xE80–0xECF** (COM 8–15): 80 nibbles each on the E0C6S46. The E0C6S48 used by Angel has 102 nibbles per bank (51 SEG).
- Each nibble holds **4 vertically adjacent dots** of one SEG column. tamalib `set_lcd()`:
  - `seg = (addr & 0x7F) >> 1`
  - `com0 = ((addr & 0x80) >> 7) * 8 + (addr & 1) * 4`
  - bit *i* → COM `com0 + i`
- SEG lines are **not in left-to-right order** on the glass. tamalib remaps them with a lookup table (`seg_pos`): SEG 0–7 → x 0–7; SEG 8 → icon; SEG 9–16 → x 8–15; SEG 17–19 → icons; SEG 20–27 → x 31…24 (reversed); SEG 28 → icon; SEG 29–36 → x 23…16 (reversed); SEG 37–39 → icons. Any value ≥ 32 in the table means "not a matrix column".
- **Icon wiring** (tamalib comment, IC = icon index):

| Icon index | (SEG, COM) pairs that drive it, per ROM variant |
|---|---|
| 0 | 8-0, 18-3, 19-2 |
| 1 | 8-1, 17-0, 19-3 |
| 2 | 8-2, 17-1, 18-0, 37-12, 38-13, 39-14 |
| 3 | 8-3, 17-2, 18-1, 19-0 |
| 4 | 28-12, 37-13, 38-14, 39-15 |
| 5 | 28-13, 37-14, 38-15 |
| 6 | 28-14, 37-15, 39-12 |
| 7 | 28-15, 38-12, 39-13 |

  Table [FW] HIGH. This table is tamalib's **source comment**.
  - Verifier note: the code below that comment implements only part of it. It handles SEG 8 COM 0–3 → icons 0–3 and SEG 28 COM 12–15 → icons 4–7 in full, plus 17-0 → 1, 18-0 → 2, 19-0 → 3, 39-15 → 4, 38-15 → 5, 37-15 → 6. The other comment pairs (e.g. 37-13 → 4) are not coded.
  - Our inference [SPEC] MEDIUM: the P1 uses SEG 8 COM 0–3 for icons 0–3 and SEG 28 COM 12–15 for icons 4–7 (the first branches in tamalib). The alternative wirings serve other E0C6S4x ROMs.

### A2.2 Drive scheme and refresh [MCU] HIGH

- Drive: **1/16 duty**, dynamic drive. 1/8 duty is software-selectable via LDUTY (0xF71 bit 1); the Tamagotchi uses 1/16 because it needs all 16 COM lines.
- Bias (**corrected by the verifier**): Epson §7.1 says driving is done "through 4 electric potentials (1/4 bias): VL1, VL2, VL4, and VL5". The pin notes say VL3 "is used only when the driving voltage of the LCD system will be supplied externally (1/5 bias); when using the internal LCD system voltage circuit (1/4 bias), it should be shorted with VL2". §7.2 adds that in external-power mode "the contrast adjustment function cannot be used". The Tamagotchi is battery-powered and its ROM programs the contrast register, so it is almost certainly **1/4 bias**. Epson's 1/16-duty waveform figure is drawn at 1/5 bias, which probably explains the earlier draft's error. [MCU] MEDIUM-HIGH
- **Frame frequency = fOSC1 / 1024 = 32 Hz** at 32.768 kHz, for both duties (Epson Table 7.1.1). MAME's `lcd_driver_cb` mirrors this exactly: "this gets called 32 times per second (osc1/1024)".
- Implication: the panel physically rescans 32 times a second. The *content* only changes when the CPU writes display RAM, at most once per game frame.
- Control register 0xF71: bit 0 HLMOD (heavy-load protection), bit 1 LDUTY, bit 2 ALON (all dots on), bit 3 ALOFF (all dots off). Epson: ALOFF is meant for "flashing of the entire LCD panel". 0xF72 = LC3–LC0 contrast, **16 levels, 0 = light … 15 = dark**.

### A2.3 Multiplexing consequences for the look [SPEC] MEDIUM

- A 1/16-duty passive TN/STN panel at 1/4 bias (see A2.2) has a low on/off RMS-voltage ratio, lower than the optimum for 16 lines. Expect:
  - modest contrast;
  - narrow viewing angle (a review notes "the contrast causes the screen to appear entirely black from some angles" — Pixel Petting Zoo);
  - a faint grey "half-select" tint on off dots (cross-talk).
- This is the physical basis for emulators drawing "off" dots as a very faint ghost (TamaTool alpha 20/255) rather than fully transparent.

## A3. Contrast, "heavy load" mode and the 5-second "power-saving dim"

The Tamagotchi Wiki: "Five seconds after the last sound effect is played, the Tamagotchi will enter a power-saving mode, indicated by the screen dimming slightly." [FAN] MEDIUM. Report 01 left the cause unresolved. The disassembly suggests a firmware mechanism:

1. When the buzzer routine starts a (non-one-shot) sound, it:
   - loads a countdown at RAM 0x038/0x039 with **0x58 (= 88)**;
   - sets **HLMOD = 1** (0xF71 |= 1, "Turn on heavy load protection mode").

   [FW] HIGH (`buzzer_control`)
2. While the buzzer is idle, each service call decrements the 8-bit countdown. When it underflows, the ROM clears HLMOD ("Disable Heavy load protection"). [FW] HIGH (`dec_0x038_off_load_prot_buzzer`)
3. Epson TM §3.3: in normal mode the LCD regulated voltage is VL2 (VL1 = ½VL2; VL4, VL5 = 1.5×, 2×). In heavy-load mode the regulated voltage is **VL1**, with VL2, VL4, VL5 = 2×, 3×, 4×. The LCD drive voltages therefore change between modes. [MCU] HIGH
4. Inference: the screen is driven slightly darker while HLMOD is on (during and shortly after a sound). It visibly "dims" when HLMOD is cleared. [SPEC] MEDIUM

**Timing conflict (DISPUTED: ≈2.4 s from firmware vs ≈5 s from the wiki).**
- `configure_buzzer` is the first call in every programmable-timer interrupt.
- While the buzzer is idle (0x034 bit 3 set), its no-borrow path calls `dec_0x038_off_load_prot_buzzer` on that tick. HLMOD is cleared when the 8-bit counter borrows, i.e. after 0x58 + 1 = **89 ticks × 7/256 s ≈ 2.43 s**.
- The wiki's "five seconds" (Tamagotchi Wiki, *Tamagotchi (1996 Pet)*, re-checked live) remains unexplained.
- [FW] MEDIUM, timing LOW–MEDIUM.

**Verifier additions (Epson TM §3.3, §14.4):**
- **Why ~2.4 s.** §3.3.2 says: "When the heavy load protection mode is to canceled after completion of heavy load driving, set up at least 2 seconds wait time through the software". The firmware's ~2.4 s countdown matches this rule. So the countdown is most likely there to satisfy Epson's ≥2 s requirement, not to provide a designed "power-saving" feature.
- **Size of the voltage change.** §14.4 lists typical LCD voltages:
  - normal mode at LC = 8: VL2 = −2.22 V, so VL1 = −1.11 V and VL5 = −4.44 V;
  - heavy-load mode at LC = 8: VL1 = −1.13 V, so VL2 = −2.26 V and VL5 = −4.52 V.

  That is only about +2 % more drive in HLMOD, so the screen should be very slightly darker during and just after sounds. This fits the wiki's "dimming slightly", but the effect is small and depends on the panel's threshold steepness.
- **Confidence.** Mechanism [MCU+FW] MEDIUM; that HLMOD is the cause of the fan-observed dim, LOW–MEDIUM.

The ROM never writes the contrast register after init (we found no other write to 0xF72 in the partial disassembly). MAME also notes that no supported game uses contrast for fades. tamalib/TamaTool and MAME do **not** emulate the HLMOD voltage effect, so no emulator shows this dim. [FW] MEDIUM

**App recommendation:** optional "authentic dim". Render at contrast 1.0 while a sound plays and for ~2.5–5 s afterwards, then ease to ~0.85–0.9 over ~150 ms. Mute → permanently dim.

## A4. The eight icons

| Index | Row/position | P1 icon art (English unit, TamaTool scan) | Function |
|---|---|---|---|
| 0 | top, 1st | fork and knife | Feed (Meal / Snack) |
| 1 | top, 2nd | light bulb | Light on/off |
| 2 | top, 3rd | ball and bat | Game |
| 3 | top, 4th | syringe (English P2: medicine bottle + spoon) | Medicine |
| 4 | bottom, 1st | duck (some sources say the Japanese unit had a toilet; conflicting) | Bathroom / flush |
| 5 | bottom, 2nd | weighing scale / meter dial | Status meter |
| 6 | bottom, 3rd | scolding face (open mouth with motion lines) | Discipline |
| 7 | bottom, 4th | two faces (one smiling, one with closed/crying eyes) | **Attention** (not selectable; lights by itself) |

- Order and functions: [FW] HIGH (TamaTool grid index i: x = i mod 4, y = i div 4) and [FAN] HIGH (Thaao P1 guide: "A cycles left to right, top to bottom"; attention icon "lights up in the bottom-right corner").
- Duck vs toilet: **DISPUTED, leaning duck.**
  - For a toilet: Pixel Petting Zoo (a single 2010 blog review) says the duck icon "was changed from a toilet in the Japanese P1 when released to the western market".
  - Against it: Thaao's P1 Care Guide describes the Japanese-text screens (Meal (ごはん), Snack (おかし), On (おん)/Off (おふ)) and still calls the icon the "DUCK icon". The Tamagotchi Wiki's P1 Bathroom section, which notes other regional icon differences such as the P2 medicine bottle, mentions no Japanese toilet.
  - We found no photo evidence of a Japanese toilet icon. [FAN] LOW for "toilet".
- Angel (E0C6S48) has a different icon set. TamaTool `angel-icons.png` shows, in grid order 0–7 (verifier re-examined the mask):
  0. a heart-shaped **gauge/dial** (needle inside a heart), not a face;
  1. a **spoon with a heart-shaped handle**, not a key/rattle;
  2. a star with sparkle lines;
  3. a toilet-paper roll;
  4. a bell;
  5. an archer/cupid with bow;
  6. a candle/torch flame;
  7. an angel face with halo and wings.

  The Angel instructions (Mimitchi transcription, https://mimitchi.com/html/tainst.htm) list these icons: Health Meter, Feeding (Pie or Candy), Play Time (Shooting Stars game), Bathroom, Praise, Medicine, Light, Attention. Mimitchi's Angel page says the bathroom icon is "either a winged butt or a roll of toilet paper". A plausible mapping [SPEC] MEDIUM: 0 = meter, 1 = feed, 2 = game, 3 = bathroom, 4 = praise (bell), 5 = medicine (cupid's arrow as the "shot"), 6 = light (candle), 7 = attention. Shapes [FW] HIGH.

**Selection UI** [FAN] HIGH: the *selected* menu icon is shown by turning that icon's segment **on** (dark). Unselected icons are off, but their outline is faintly visible because the segment glass is there. The attention icon (7) is driven by the game. In TamaTool, unlit icons are drawn at alpha 20/255.

**Icon geometry** [MEAS] MEDIUM, from TamaTool's reference layout constants (`tamatool.c`). These are expressed in a 345 × 345 "background" square:

| Element | x | y | size |
|---|---|---|---|
| Top icons i = 0..3 | 35 + 71·i | 25 | 64 × 64 |
| Dot matrix | 12 (+gap) | 93 | 32 × 16 dots at stride 10, dot 9 → ≈ 321 × 160 |
| Bottom icons i = 4..7 | 35 + 71·(i−4) | 25 + 242 = 267 | 64 × 64 |

In matrix units (1 dot = 10 ref px):
- each icon ≈ 6.4 dots square, centres every 7.1 dots;
- top icon band ≈ 0.25–8.9 dots above the matrix; bottom band starts 1.4 dots below it;
- the whole visible window is ≈ 34.5 × 34.5 dots (**square**).

This matches the photographed units: a square window whose middle third is the 2:1 matrix, with icon bands above and below.

## A5. Physical screen, bezel and printed background

- Window/bezel [FAN] HIGH (Tamagotchi Wiki): "Behind the screen is a printed cardboard sheet for the background, and around the screen is a 'cracked eggshell' pattern." The shell is an egg ≈ 54 × 44 × 19 mm with three buttons (A, B, C) below the screen and a recessed reset button on the back.
- Printed card designs [FAN][FW] HIGH:
  - **Gen 1:** blue and pink wavy checkerboard in the matrix band. Yellow icon bands with pink flower "splats" and blue hearts. The decorations sit roughly behind each icon.
  - **Gen 2:** yellow/blue ripple pattern, pink icon bands with yellow and blue stars.
  - **Angel:** sky-blue tones with white (TamaTool `angel-background-original.jpg`; dominant colours ≈ #8EBBC9, #67A0B1, #337D91, white). [MEAS] MEDIUM
- Colours measured from TamaTool's scans [MEAS] MEDIUM. Raw scan values are darker and less saturated than the TamaTool cleaned PNG. Real units look darker still, because you view the card through the LCD's two polarizers.

| Region (Gen 1) | Raw scan (`misc/p1-background-original.jpg`, blurred) | TamaTool cleaned (`res/p1-background.png`) |
|---|---|---|
| Yellow icon band | #B5B87D – #BABC7C | #DCDF9C |
| Pink checker / flower | #AE9CA9 – #B09FAC | #CABDC9 |
| Blue checker / heart | #87A1A7 – #97A4B2 | #AEBFCD – #B0C1CC |

- Measured size [MEAS] LOW:
  - In TamaTool's photo `res/shell.png` (634 px wide egg ≈ 44 mm), the transparent window is x 152–489 and y 297–616 px, i.e. ≈ 338 × 320 px ≈ **23.4 × 22.2 mm**.
  - The matrix spans ~321/345 of the window width → ≈ **21.7 mm × 10.9 mm**, so dot pitch ≈ **0.68 mm**.
  - Nippon.com describes the screen as "two-centimeter-square" (verified). Consistent within error.
  - Verifier cross-check: TamaTool's own constants place the 345-unit background square at (148, 284) inside the 634 × 816 shell image, i.e. x 148–493, y 284–629. Scaled to a 44 mm-wide shell, that gives a ≈ 23.9 mm window and a dot pitch of 10 × 44/634 ≈ **0.69 mm**. This agrees with the estimate above within its error. Note that the 54 × 43–44 × 18–19 mm figures come from **replica** (2017+) listings (Uniqlo UT listing H54 × W43 × D18 mm), not from a 1996 spec sheet. [MEAS] LOW
  - The window as photographed includes lens and bezel, so treat the matrix size as ±15 %.
- Replica difference [FAN] MEDIUM: "Replica screens are more dimmer and have less contrast than originals." "Animation is quicker and smoother on the replicas." Target the **original** look and timing, not the 2017 replica.
- Low battery (P1/P2) [FAN] MEDIUM: there is no low-battery screen. The image fades out slowly as the voltage drops (LCD contrast collapses). A "battery dying" easter egg could reproduce this by lowering contrast over minutes.

## A6. LCD optics: response time, ghosting, shadow

- **Type.** Passive-matrix twisted-nematic (TN or STN) monochrome LCD, segment glass with a custom matrix + icon pattern. MAME says its SVGs were "created by tracing segments by hand from macro photos". Exact TN vs STN is unconfirmed. [FW] (glass is custom) HIGH; TN vs STN LOW.
- **Response.** No measured value for this panel exists in any source we found. Typical 1990s passive TN/STN response is tens to a few hundred ms, slower when cold. Turn-off (relaxation) is usually slower than turn-on. [SPEC] LOW. RetroArch's Game Boy **preset** (`handheld/gameboy.slangp`) sets `response_time = 0.33` to imitate DMG STN smear. Each of 7 `OriginalHistory` frames *n* is mixed in with weight `response_time^n`. Verifier correction: the shader's own parameter default in `gb-params.inc` is 0.0 (range 0–0.777), so 0.33 comes only from the preset. [FW of shader] HIGH as a reference value.
- **MAME deflicker.** MAME lists "add LCD deflicker like hh_sm510" as a TODO for this driver. hh_sm510 implements a per-segment decay counter at 1024 Hz with a "pivot" and "length": a segment is shown on while its counter ≥ pivot, so flicker shorter than the decay window is hidden. [FW] HIGH
- **Offset shadow.** The liquid-crystal layer is separated from the printed card by the rear glass and polarizer (order of 0.5–1 mm). Each dark dot therefore casts a faint **offset shadow** on the card. The offset shifts with viewing angle: the classic "double image". Not emulated by TamaTool or MAME. Used by RetroArch's Game Boy shader (shadow offset up to 2 px, blur 1.65). [SPEC] physics MEDIUM

## A7. How the firmware composes the screen

### A7.1 Tile library (from the partial ROM disassembly) [FW] HIGH

agg23's `Useful Addresses.md` lists ROM graphics by address. Address steps tell the tile width: 0x10 = 16 columns, 0x08 = 8 columns, 0x04 = 4 columns, each 8 rows tall.

Verifier notes on the ROM:
- **How tiles are stored.** TamaTool's `program.c` defines a tile as a run of `LBPX` instructions **terminated by a `RETD`**. `RETD` also carries an 8-bit immediate, so tile width = number of LBPX + 1.
- **Which ROM this is.** The disassembly README only says "Tamagotchi P1 ROM". Its text tiles are in English ("Meal", "Snack", "Hungry", "Happy", "Dicipline" [sic], "yr", "OZ"), and MAME's `tama` set (the commonly dumped ROM) is titled "Tamagotchi (Gen. 1, World)". So "English/World P1 ROM" is a well-supported inference [FW] MEDIUM-HIGH, not something the disassembly states.
- **Unexplained tiles.** This ROM contains both "Angel" tiles (the English death screen) and "Tombstone top" tiles, which match the Japanese grave. Where the tombstone is used in the World ROM is not documented.
- **MAME on Gen 2.** MAME's header notes Generation 2 "is on the exact same hardware. It's nearly the same game, they only changed the graphics."

Summary (descriptions only):

| Group | Tiles found (P1, English ROM) | Size per tile |
|---|---|---|
| Egg | "Egg upper/lower half, position 1", "…position 2", "Egg hatching upper/lower half" | 16×8 halves → 16×16 box |
| Babytchi (baby) | normal, hiding, eating, flattened (squash), happy, looking left, angry | 16×8 (single tile; baby is short) |
| Marutchi (child) | upper half variants: normal, happy, eating, looking left, sleeping, sleeping turned left; two lower halves | 16×8 halves |
| Teens | Tamatchi (upper + 3 lower halves: left foot forward, transitioning, right foot forward = **walk cycle**), Kuchitamatchi (neutral, squished mouth, open mouth, looking right eyes closed) | 16×8 halves |
| Adults | Mametchi (turned left, front, right leg forward, eating with body extended back, sleeping); Ginjirotchi (left, front, back?, eating, sleeping?); Maskutchi (lean left/right lower halves, big/small eyes); Kuchipatchi (left, happy open mouth, sleeping, front); Nyorotchi (lower half lean left/right, filled); Bill (normal, sad, laughing, sleeping) | 16×8 halves |
| Effects | "Black screen. Turn on all pixels", "Cloud?", "Sparkles, large one on the left / right", "Angel upper/lower half", "Tombstone top" variants | 16×8 |
| Digits/text | large digits 0–9 (4 wide), small digits 0–9 (4 wide), large centred digits (8 wide), "AM"/"PM" vertical text, "SET", "VS" result text, "Meal", "Snack", "Hungry", "Happy", "Discipline", "yr", "oz", "ON"/"OFF" wide letters | 4×8 / 8×8 |
| Care items | "bread" meal (complete, first bite, second bite; the disassembler's label), snack (complete, 1st bite, 2nd bite), scale icon, "OZ" weight text, filled heart, empty heart. Also an 8×8 small Babytchi tile (0x16C0) | 8×8 |
| Status FX | "Stinky poop, right arrows" + "Stinky poop, left arrows" (**2-frame stink animation**), big Z and small Z **with black background** and **with clear background** (2-frame sleep animation, plus an inverted version for lights-off), sickness skull, success sparkle, angry ticks (big and small), left/right filled arrows, filled/unfilled right arrow | 8×8 |

**CORRECTED (gap-fill #3; resolves the conflict with 03 §6.2/§16, 04 §5.3 and 06 §13).** The P1 snack is a **wrapped candy** and the English/World P1 meal is **bread**, not cake and hamburger. I rendered both sprites by running this ROM in tamalib and capturing the matrix during feeding. The **meal** is an 8×8 slice/loaf of bread: a rectangular outline with a crust line along one side. The **snack** is a sweet drawn on the diagonal, with a twisted wrapper end at upper-left and lower-right, i.e. a wrapped candy. The "hamburger" (English) / onigiri (Japanese) meal and the "slice of cake" snack are the **P2 (Shin/Gen 2)** foods. The earlier Wiki attribution mixed the generations. The Japanese P1 meal is a rice bowl per fan sources (no JP P1 ROM was examined). [FW] HIGH for this ROM's two sprites; [FAN] MEDIUM for the JP-P1 and P2 items.

Design implications for the app:
- Characters are designed on a **16×16 canvas** but drawn as two 16×8 strips. Many animations only swap the upper half (face) and keep the lower half, or vice versa (walking feet).
- Every small effect is an **8×8** tile, often with a 2-frame alternate (poop stink, Z).
- Text is built from **8×8 tile fragments** (e.g. "Hungry" = three tiles), not a font renderer.
- The ROM has an explicit "all pixels on" tile, and Z sprites exist in a black-background variant. This supports the fan statement that turning the light off blacks out the screen, hiding poop and sickness (Tamagotchi Wiki: lights off "will make it impossible for the user to see if the Tamagotchi has made a poo or gotten sick"). [FW+FAN] MEDIUM–HIGH

### A7.2 Measured sprite footprints [MEAS] MEDIUM-LOW

Measured as the dark-pixel bounding box of 1:1 sprite files on the Tamagotchi Wiki, plus decoding of the wiki's 4×-scaled P1 evolution GIF. Caveat: some wiki "sprite" files are shared with later releases that reused vintage sprites.

| Character / object | Stage | Approx. visible size (w × h dots) |
|---|---|---|
| Egg (JP: white with dark spots; EN: dark with white spots) | egg | 10–12 × 10–11 (2 frames, slight shift = wobble) |
| Egg (EN P2, checkerboard) | egg | 12 × 11–13 |
| Babytchi | baby | 6 × 6 (squash frame ≈ 8 × 3) |
| Marutchi | child | 10 × 9 |
| Tamatchi | teen | 12 × 11 |
| Kuchitamatchi | teen | 13 × 11 |
| Mametchi | adult | 13 × 15 |
| Ginjirotchi | adult | 12 × 14 |
| Maskutchi / Mimitchi (P2) | adult | 13 × 14 |
| Kuchipatchi | adult | 14 × 14 |
| Nyorotchi | adult | 14 × 14 |
| Tarakotchi | adult | 15 × 15 |
| Oyajitchi | secret | 14 × 15 |
| Poop | object | 7 × 7 in an 8 × 8 cell |
| Skull (sick) | object | 7 × 7 in 8 × 8 (baby variant 5 × 4) |

Rule of thumb: baby ≈ 6 px, child ≈ 10 px, teen ≈ 12–13 px, adult ≈ 13–16 px. Everything fits in 16×16.

**ROM cross-check (gap-fill #2, frames rendered by the P1 ROM in tamalib):** egg 10 × 11 (rows 2–12, 2 frames shifted by about 1 px). Babytchi 6 × 6, squash frame 8 × 3 on rows 13–15. Marutchi 10 × 8 in its walking frame (rows 3–10/11). Tamatchi front-facing 12 × 11 (rows 3–13). Poop pile 6 × 4 at the bottom of its 8 × 8 cell, with a 2-frame stink pattern above it. Skull 7 × 7. These upgrade the table above to **HIGH** for those entries.

## A7.3 Screen coordinates measured from the running P1 ROM (gap-fill #2) [FW] HIGH unless marked

**Method.** The P1 (English) ROM was rebuilt from the opcode column of agg23's `tama.asm` and run headless in tamalib. The 32×16 matrix and the 8 icon segments were sampled every 125 ms. For moving sprites, the union of lit pixels over 60–90 s was taken. Coordinates are x = 0–31 (left → right) and y = 0–15 (top → bottom). Bitmaps are described, not copied.

| Screen / element | Layout |
|---|---|
| **Egg** (before hatch) | 10 × 11 egg, x ≈ 11–20, y 2–12. 2 frames that shift the egg sideways by about 1 px |
| **Idle Babytchi** | 6 × 6 blob that hops on the floor. 90-s union: x 6–24, y 9–15 (its feet touch row 15). Squash frame 8 × 3 on rows 13–15 |
| **Idle Marutchi** | About 10 × 8. 90-s union: x 5–22, y 3–11, i.e. it floats in the vertical middle rather than standing on row 15. It never enters the right-hand 8-px column (x 24–31) |
| **Idle Tamatchi** (front pose) | x 10–21, y 3–13 (12 × 11). In one 90-s sample it stayed centred; walk range not determined (LOW) |
| **Poops (up to 8)** | Each poop owns an **8 × 8 cell**: columns x 24–31, 16–23, 8–15, 0–7; rows y 8–15 (bottom) and y 0–7 (top). Fill order: 1 = (x 24–31, bottom), 2 = (x 24–31, top), 3 = (x 16–23, bottom), 4 = (x 16–23, top), 5/6 = x 8–15, 7/8 = x 0–7. Inside a cell the pile is a 6 × 4 shape on the cell's lower 4 rows, with x offset +1. The upper 4 rows hold a 2-frame "stink" pattern. 0x04D clamps at 8 (code 0x33D–0x341), and the 8th poop also triggers sickness (03 §10) |
| **Pet displacement by poop** | With 0–2 poops the pet keeps its normal range (Marutchi x 5–22). With **3–4 poops** the pet's whole range moves **8 px left** (Marutchi x 0–14). With **5–6** it moves 16 px left and is clipped at the left edge (x 0–6 visible). With **7–8** the pet is **not visible at all**: the screen is all poop |
| **Sick skull** | 7 × 7 skull at **x 25–31, y 1–7** (top-right 8 × 8 cell); the pet keeps its normal position |
| **Asleep, lights ON** | Sleeping-pose sprite drawn **static and centred** (Marutchi x 11–20, y 3–11). An animated "Z" group in the top-right area, x ≈ 24–30, y 0–7 |
| **Asleep, lights OFF** | **All 512 dots on** (black screen). The pet and poops are **not drawn**, not even inverted. The only content is the Z, drawn **inverted** (unlit dots on black) at x ≈ 16–22, y 0–7, still animating. Answers open question 10 |
| **Clock screen** (B from the main screen) | Slides in. Top half: hour and minute in large digits (4 px wide, 7 tall, rows 0–6). Hour tens at x 4–5 (a "1"; blank for 1–9 h), hour units x 7–10, colon = two dots at x 12 on rows 1 and 5, minute tens x 14–17, minute units x 19–22. **Seconds are shown**, as two small 3 × 5 digits at x 25–27 and x 29–31, rows 2–6. 12-hour clock: **A or P** (rows 8–11) above **M** (rows 13–15) at x 3–8. Bottom right, x 17–31, rows 10–14: a strip of five 3-px chevron/arrow glyphs that change state about every 0.75 s (a seconds-style ticker; meaning MEDIUM-LOW) |
| **Clock-set mode** | Same digit layout. The seconds read 00 and are held. The bottom-right ticker is replaced by the word **"SET"** (x ≈ 18–28, rows 9–15). AM/PM stays bottom-left |
| **Food menu (EN)** | Two text lines: **MEAL** on rows 1–6 (x ≈ 8–24) and **SNACK** on rows 8–14 (x ≈ 8–31). A solid right-pointing arrow, 6 × 7, at x 1–6, on rows 1–7 (Meal) or rows 9–15 (Snack). The Food icon stays lit |
| **Light menu (EN)** | **ON** on rows 1–6 (x ≈ 9–22) and **OFF** on rows 9–14 (x ≈ 9–23), with the same arrow at x 1–6 |
| **Meter page 1** (age/weight) | Top half: a small 6 × 6 pet-face glyph at x 1–6, the age as large digits right-aligned to x ≈ 21, and a small "yr" at x 25–31. Bottom half: a 7-px weight (scale) glyph at x 1–7, the weight digits right-aligned to x ≈ 21, and a small unit text ("oz" on this English ROM) at x 25–31 |
| **Meter page 2** (Discipline) | The label "Discipline" in small text on rows 0–7. Below it the bar: a rounded rectangle outline from x 1 to x 31, rows 8–14 (horizontal edges on rows 9 and 14, sides at x 1 and x 31). The fill grows from the left inside rows 10–13 (empty at 0 %) |
| **Meter pages 3–4** (Hungry / Happy) | The label in small text on rows 0–7. Four 7 × 7 hearts at x 0–6, 8–14, 16–22, 24–30 on rows 9–15. A full heart is solid black with a 1-dot highlight; an empty heart is an outline (04 §5) |
| **Left-or-Right game** | While waiting for a guess, the pet stands centred (Babytchi x 13–18, rows 8–13). After the guess, the pet faces the chosen side and a result glyph appears to its right (x ≈ 20–27, rows 8–15). The final "VS"/tally page was not captured (open) |

Not determined here: the exact walk-speed cadence per character, where the skull and Z go when poop occupies the top-right cell, and the end-of-game tally layout.

## A8. Screen layout and animations, as documented

| Situation | What is on screen | Source / confidence |
|---|---|---|
| Idle (awake) | Pet walks/hops left and right across the matrix, swapping facing and step frames. In the wiki's P1 evolution GIF, Babytchi moves ~3–4 dots per frame with an occasional squash frame; Marutchi moves 2 dots per frame. Babytchi rests near the bottom (rows ~9–14); a 16-tall character spans most of the height | [FAN] GIF decode MEDIUM; cadence LOW |
| Poop present | Poop drawn on the **right side** of the screen; 2-frame stink lines alternate left/right. ~~Up to 4 poops~~ **up to 8 on the P1 ROM (gap-fill #2, executed; §A7.3)**; Thaao says up to 4 (Thaao: "Up to four poops can accumulate", verified). Poops do not trigger a call (Thaao, verified) | [FW] tiles HIGH; [FAN] placement HIGH (Tamagotchi Wiki *Poo*: "Traditionally, poo always appears on the right side of the screen"); max 4 MEDIUM (one fan source) |
| Sick | Skull (8×8) appears **next to the pet** (wiki: "top right corner of the Tamagotchi"); pet sits in the centre looking upset | [FAN] MEDIUM-HIGH |
| Sleeping (light on) | Pet shown mid-screen in sleeping pose, with 2-frame Z animation (big Z / small Z) near the head; attention icon lit until light turned off | [FW] tiles HIGH; [FAN] HIGH |
| Sleeping (light off) | Screen dark; Z drawn in inverse (black-background Z tiles). Poop and skull are not visible | [FW]+[FAN] MEDIUM for "screen dark, poop/sickness hidden" (wiki: lights off "will make it impossible for the user to see if the Tamagotchi has made a poo or gotten sick"). LOW for the inverse-Z detail: the verifier found no caller evidence in the partial disassembly (the black-background Z tiles at 0x1700/0x1708 are only labelled, not traced to the lights-off code) and no source describing the P1 lights-off screen pixel by pixel |
| Feeding | Food item (8×8) shown beside the pet. The food has 3 drawn states (complete → first bite → second bite) and then disappears, while the pet alternates mouth-open/eating frames. Verifier correction: the **number of bites is character-specific**, not a fixed 3. Rhubarbtart's P1 RE: "Babytchi takes 4 bites ... the unhealthy characters tend to take more bites". Their P1 stats: 4 bites for Babytchi, Marutchi, Kuchitamatchi and Nyorotchi; 2 for Tamatchi, Mametchi/Bill, Ginjirotchi, Maskutchi, Kuchipatchi and Tarakotchi. How 2 or 4 bites map onto 3 food states is unverified | [FW] tiles HIGH; bite counts MEDIUM-HIGH (ROM RE); frame sequence MEDIUM |
| Refusing food | Pet shakes its head / turns away (no tile name confirmed) | [FAN] LOW |
| Discipline | "Angry ticks" tiles (big/small) flash beside the pet with a scolding sound. "Success sparkle" exists for praise/win | [FW] HIGH tiles; usage MEDIUM |
| Game (P1 Left or Right) | Pet in centre; player guesses; pet turns left or right; arrows (filled/unfilled) and a "VS" score screen with digits | [FW] tiles HIGH; [FAN] rules HIGH |
| Game (P2 Higher or Lower) | Large digit displayed; player guesses next number higher/lower | [FAN] HIGH |
| Status meter | Pages: age ("yr") + weight ("oz"/"g"/"lb") with scale icon; Discipline bar; "Hungry" with 4 hearts; "Happy" with 4 hearts (filled vs empty 8×8 heart tiles) | [FW] HIGH; [FAN] HIGH |
| Flush (duck) | Washes away **all** poops at once. Common recollection: a water/wave line sweeps across the screen. **Now confirmed from code, not from the tile table:** the wave is drawn by straight-line code (6-column pattern subroutine at 0xD94), so it is not in the `Useful Addresses` tile list. **Firmware (gap-fill static trace of the flush handler 0xD7E–0xD93, agg23 `tama.asm`, https://github.com/agg23/tamagotchi-disassembled):** (1) if asleep, nothing happens. (2) The handler writes a short repeating wave pattern into the **off-screen right half** of the 64-column frame buffer, in both the upper (0x140) and lower (0x1C0) halves. The pattern is 6 columns × 8 rows (subroutine 0xD94), a diagonal 'crest' hatch, followed by a blank column. (3) It calls 0xAF0 with A = 4, B = 4. That loop pushes the buffer to the LCD, then advances the buffer read offset 0x02A–02B by 4 nibbles (= 2 pixel columns) per frame until it reaches 0x40. That is **16 scroll steps of 2 px**: the whole scene (pet and droppings) slides off one side while the wave band slides in from the other and finishes at the far edge, leaving an empty field. (4) Only if the poop count 0x04D was non-zero is it cleared and the happy animation (id 7) played; **with no poop the wipe still plays, but no happy pose follows**. Per-frame duration is not timed by a counter (CPU-bound copy loop), so the wipe is quick and its exact length unmeasured. Scroll direction assumes buffer column order = screen x (the copy routine reorders into SEG order). [FW] MEDIUM-HIGH for the mechanism (static), LOW for exact speed. The Tamagotchi Wiki says "Animation is quicker and smoother on the replicas, which is noticeable when ... clearing poo from the screen". This confirms that a timed, multi-frame clearing animation exists, but not what it looks like | [FAN] "all at once" HIGH; animated clear [FW] HIGH; wave band + 16-step 2-px scroll [FW] MEDIUM-HIGH (static); speed LOW |
| Hatching | Egg alternates between "position 1" and "position 2" (wobble). At hatch time a cracked "egg hatching" frame and sparkles appear, then the baby | [FW] tiles HIGH; [FAN] 5 min after clock set HIGH; per-frame timing LOW |
| Evolution | Vintage releases use a **fade-to-black**. Wiki GIF `Evolution_p1.gif`, decoded frame by frame by the verifier:<br>• the fill is OR-ed over the still-visible pet;<br>• 4 steps add a 1-dot checkerboard to one interleaved row group at a time (rows ≡ 3, then 1, then 2, then 0 mod 4);<br>• 4 more steps turn row groups solid (rows ≡ 2, 0, 3, then 1 mod 4);<br>• every step lasts 500 ms in the GIF; the fully black frame is held 750 ms, then the GIF cuts to the new character (Marutchi). | [FAN] HIGH ("fade-to-black effect (vintage releases)"); exact sequence MEDIUM (fan GIF, frame timings hand-set) |
| Baby death | Skips the death sequence; screen fades like the evolution screen, then the death screen | [FAN] MEDIUM |
| Death sequence | Pet shown sick with long "heart-monitor" beeps; good-care adults lay an egg first | [FAN] MEDIUM |
| Death screen (JP P1) | Ghost (Obaketchi) floating beside a gravestone; 2-frame bob | [FAN] HIGH; [FW] tombstone tiles HIGH |
| Death screen (EN P1) | Angel (16×16) among twinkling stars; 2 frames | [FW] angel tiles HIGH; [FAN] HIGH |
| Death screen (EN P2) | UFO in space | [FAN] HIGH |
| Clock | Large digits HH:MM, vertical AM/PM; "SET" text in set mode | [FW] HIGH |
| Sound toggle | A+C on main screen: chime, no visual change | [FAN] HIGH |

**Frame cadence.** No public source documents the original frame timings. What we know [FW]:
- The ROM waits on delay counters (0x022/0x023 and others) decremented every programmable-timer tick of ≈ 27.3 ms.
- So every on-screen duration is a multiple of ~27.3 ms.

Fan GIFs (hand-made, not authoritative):
- egg: 2 frames × 750 ms;
- evolution and Japanese death: 500 ms per frame;
- English death: 400 ms per frame.

**Recommendation:** model durations in "ticks" (1 tick = 7/256 s). Start with idle step ≈ 18 ticks (~0.5 s) and egg wobble ≈ 27 ticks (~0.75 s), then calibrate against a real unit or a properly licensed emulator log. [SPEC] LOW

## A9. How the major emulators render the LCD

| Emulator | Matrix rendering | "Off" pixels | Icons | Refresh | Notes |
|---|---|---|---|---|---|
| **tamalib** (C core) | Calls HAL `set_lcd_matrix(x, y, val)` per pixel and `set_lcd_icon(i, val)` per icon on every display-RAM write. No framebuffer of its own | n/a | 8 booleans | `update_screen()` every `ts_freq/framerate`, default **30 fps** | Ignores contrast register and HLMOD |
| **TamaTool** (SDL2) | Square per dot: `pixel_size = stride − stride/10` (≈ 90 % fill, 10 % gap); default stride 10 px (1–30 adjustable) | Same colour at alpha **20/255** (≈ 7.8 %) when there is a gap; 0 when stride ≤ 9 | 64×64 white masks tinted RGB(0,0,128), alpha 255 on / 20 off, 4×2 layout above/below | 30 fps | On colour **RGB(0,0,128)** (navy) blended over a photo of the printed card. Optional shell photo overlay. Fallback background RGB(192,192,192) |
| **MAME** `hh_e0c6200` (`tama`, `tamag2`, `tamaang`, `tamamot`) | SVG screen: every dot and icon is a hand-traced vector segment, each driven by output `seg<<4 \| com`; screen 1119 × 1080 at 60 Hz | Segment off = not drawn | Part of SVG | LCD driver samples VRAM at 32 Hz; screen 60 Hz | Layout multiplies the screen by colour (0.70, 0.71, 0.72) ≈ #B3B5B8. Requires external artwork for the printed card (`MACHINE_REQUIRES_ARTWORK`). TODO: deflicker, contrast. Set names: `tama` = "Tamagotchi (Gen. 1, World)"; `tamag2` = "Tamagotchi (Gen. 2, Japan)", which reuses the Gen 1 `tama.svg`. So MAME's glass shapes are one tracing, not per-region icons |
| **ArduinoGotchi** (SSD1306 128×64 OLED) | Each dot = 2 px wide box on a 3 px stride (`drawBox(3·x+16, …, 2, thick)`), rows 3 px apart with thickness 2. Row 5 is drawn as two 1-px pieces across a page-buffer boundary, not thinner on purpose | not drawn | 16×9 icon bitmaps in a row with a small triangle marker over lit icons. Icons 0–6 are always drawn; icon 7 (attention) is drawn only when lit | `TAMA_DISPLAY_FRAMERATE 3` ("3 is optimal for Arduino UNO") | Shows the matrix still reads at 3× scale with 1 px gaps |
| **fpga-tamagotchi** (Analogue Pocket / MiSTer) | Options: "Solid Pixels", "Separate Pixels, No Background", "Separate Pixels, With Background" (unlit pixels slightly dim the background) | as option | CC0 icon sprites | video out | Custom CC0 recreated backgrounds (P2 example by bmarvo) |

---

# PART B — Recreating the look on Android / Kotlin

## B1. Architecture

```
GameCore (pure Kotlin, no Android)
  └── renders into  LcdFrame { rows: IntArray(16) /*32 bits per row*/, icons: Int /*8 bits*/ }
                    (exactly the original's information content: 512 + 8 bits)
LcdPresenter (UI layer)
  ├── per-pixel intensity FloatArray(512) + iconIntensity FloatArray(8)   ← ghosting state
  ├── contrast/dim state (HLMOD imitation)
  └── draws via Compose Canvas (default) or AGSL RuntimeShader (API 33+) or GL
```

Principles:
1. **Logical framebuffer first.** The game core only knows 32×16 bits + 8 icon bits. No sub-pixel positions, no anti-aliasing, no colours. This keeps you inside the original constraints automatically. [SPEC] HIGH value
2. **Decouple ticks from vsync.**
   - Game/animation logic runs on a fixed tick. Use the original's 7/256 s programmable-timer tick (≈ 36.57 Hz) as the base unit, or a 2 Hz/4 Hz animation clock if you design your own timings.
   - Rendering runs at display refresh (60/90/120 Hz) and only evolves the analogue LCD effects (ghost fade, dim).
3. **Integer scaling, nearest neighbour.** Never bilinear-filter the 32×16 buffer. In Compose, `drawImage(..., filterQuality = FilterQuality.None)` gives nearest-neighbour; the default `FilterQuality.Low` is bilinear (Compose docs). Drawing rectangles per dot avoids sampling entirely.

## B2. Layout math (portrait phone)

Mimic the original square window: 32 dots wide plus margins, with icon bands above and below.

```
// Units: "dot" = one LCD cell incl. gap.
windowDots      = 34.5            // TamaTool reference: 345 px window / 10 px stride
matrixTopDots   = 9.3             // 93/10
iconSizeDots    = 6.4             // 64/10
iconPitchDots   = 7.1             // 71/10
iconLeftDots    = 3.5             // 35/10
iconTopRowY     = 2.5             // 25/10
iconBottomRowY  = 26.7            // 267/10

cell = floor( min(availW, availH) / windowDots )   // integer px per dot → crisp edges
fill = 0.88 .. 0.92                                 // TamaTool: 0.90 (stride - stride/10)
dotPx = round(cell * fill); gapPx = cell - dotPx    // keep gap >= 1 px
```

- At 1080 px width: cell = floor(1080/34.5) = 31 px, dot 28 px, gap 3 px. Large and crisp.
- Prefer integer `cell`. If you must fill exactly, pick the largest integer cell and centre the window (letterbox with the bezel colour).
- Icons are vector shapes. Draw them as your own original 1-bit icons rasterised at `cell * 6.4`, or as vector paths. Do **not** ship Bandai's icon artwork.

## B3. Palettes

All hex values below are **suggestions** [SPEC], derived from:
- the TamaTool scans and photos [MEAS];
- the TamaTool on colour RGB(0,0,128);
- MAME's multiply colour #B3B5B8.

Tune on real devices (OLED vs LCD phones differ).

| Palette | Background (card/glass) | "On" dot | "Off" ghost dot | Dot shadow | Notes |
|---|---|---|---|---|---|
| **Classic plain LCD** (no printed card) | #C5CAB0 | #1E221C | #1E221C @ 6–8 % | #1E221C @ 14–18 %, offset (+0.10, +0.14)·cell | Neutral grey-green polarizer look |
| **Cool grey (MAME-like)** | #B3B5B8 | #1A1C22 | same @ 7 % | same @ 15 % | Matches MAME's multiply tint |
| **TamaTool-like navy** | your original pastel card | #000080 @ 100 % | #000080 @ 7.8 % (20/255) | none | Straight emulator look |
| **Pastel card (original art)** | own pastel pattern at ~ #DCDF9C / #CABDC9 / #B0C1CC brightness, then multiplied by polarizer tint #D8DACB | #20202A | 6 % | 15 % | Imitates "printed card seen through polarizer". Design your **own** pattern; do not copy Bandai's |
| **Dim (power-save)** | unchanged | on colour lerped 10–15 % toward background | unchanged | shadow × 0.85 | For the A3 behaviour |
| **Night / lights-off** | screen filled with "on" colour | background colour for inverse Zs | — | — | Original blacks out the matrix |

Gamma: blend in linear light if you can (convert sRGB → linear, mix, convert back). LCD darkening is a transmittance multiply, so `result = bg * (1 − opacity * (1 − onColor/bg))` in linear space looks more physical than an sRGB alpha blend. [SPEC]

## B4. The rendering pipeline (per display frame)

```
inputs: LcdFrame target (bits), dt (seconds since last vsync), contrast (0..1)
state : I[512] (current optical intensity 0..1), J[8] for icons

1. Ghosting / response (per dot):
     t = target ? 1 : 0
     tau = t > I ? TAU_ON : TAU_OFF          // TAU_ON ≈ 0.03–0.06 s, TAU_OFF ≈ 0.08–0.15 s
     I += (t - I) * (1 - exp(-dt / tau))     // frame-rate independent exponential
     if (abs(t - I) < 0.004) I = t           // snap to stop redraws
2. Opacity: a = OFF_GHOST + (ON_OPACITY - OFF_GHOST) * I
     OFF_GHOST ≈ 0.07, ON_OPACITY ≈ 0.92 * contrast
3. Draw background (flat colour or bitmap card + vignette + noise, cached).
4. Shadow pass: for each dot with a > OFF_GHOST:
     drawRect(at dotRect.offset(sx, sy), color = ON, alpha = SHADOW_ALPHA * (a - OFF_GHOST)/(ON_OPACITY - OFF_GHOST))
     sx ≈ 0.10·cell, sy ≈ 0.14·cell (light from upper-left); optional blur ≈ 0.15·cell
5. Dot pass: for each of the 512 dots: drawRect(dotRect, ON, alpha = a)
     (including off dots at ghost alpha: this is what produces the visible "grid")
6. Icons: same as 4–5, using J[i] and the icon shapes
7. Glass overlay (optional, cached): very subtle top-left highlight gradient (white @ 3–6 %)
   and inner bezel shadow; then the egg shell/bezel artwork drawn around the window
```

Notes:
- TAU values are [SPEC]. Start with TAU_ON 40 ms and TAU_OFF 110 ms. At 60 Hz this gives a 1–2 frame "smear", comparable to RetroArch's Game Boy preset (`response_time = 0.33`).
- Offer a setting "LCD response: off / subtle / strong" (TAU ×0, ×1, ×2.5).
- Skip work when nothing changes. If all `I` equal their targets and no dim transition is running, stop requesting frames. The original screen changes rarely (≤ a few times per second), so battery cost is minimal.
- Optional flicker: none. The real panel's 32 Hz multiplex is invisible to the eye; do **not** add scanline flicker.
- Optional noise: a static (not animated) 1-bit or low-amplitude luminance noise texture over the background (±2–3 %). Paper/print grain for a card. Vignette: radial darkening 6–10 % at the corners of the window.
- Viewing-angle gimmick (optional, from the gyroscope): shift the shadow offset (sx, sy) by ±0.1·cell according to device tilt. Physically motivated by A6. [SPEC]

### B4.1 Jetpack Compose Canvas (works on all API levels)

```kotlin
@Composable
fun LcdScreen(frame: LcdFrame, modifier: Modifier = Modifier, style: LcdStyle = LcdStyle.Classic) {
    val intensity = remember { FloatArray(32 * 16) }
    val iconIntensity = remember { FloatArray(8) }
    var lastNanos by remember { mutableLongStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }       // invalidation trigger

    // Animate only while something is still fading.
    LaunchedEffect(frame) {
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0f else (now - lastNanos) / 1e9f
            lastNanos = now
            val busy = stepIntensities(frame, intensity, iconIntensity, dt, style)
            tick++
            if (!busy) break
        }
        lastNanos = 0L
    }

    Canvas(modifier.aspectRatio(1f)) {
        tick // read state so the Canvas redraws
        val cell = floor(size.minDimension / 34.5f)
        val dot = (cell * style.fill).roundToInt().toFloat()
        val ox = (size.width - cell * 34.5f) / 2f
        val oy = (size.height - cell * 34.5f) / 2f
        val mx = ox + cell * 1.2f            // matrix origin (tune to your layout)
        val my = oy + cell * 9.3f
        drawRect(style.background)            // or drawImage(card, filterQuality = FilterQuality.None)
        // shadow pass
        for (y in 0 until 16) for (x in 0 until 32) {
            val a = opacity(intensity[y * 32 + x], style)
            val s = style.shadowAlpha * ((a - style.ghost) / (style.on - style.ghost)).coerceIn(0f, 1f)
            if (s > 0.005f) drawRect(style.ink.copy(alpha = s),
                topLeft = Offset(mx + x * cell + cell * 0.10f, my + y * cell + cell * 0.14f),
                size = Size(dot, dot))
        }
        // dot pass (off dots drawn at ghost alpha → visible grid)
        for (y in 0 until 16) for (x in 0 until 32) {
            drawRect(style.ink.copy(alpha = opacity(intensity[y * 32 + x], style)),
                topLeft = Offset(mx + x * cell, my + y * cell), size = Size(dot, dot))
        }
        drawIcons(iconIntensity, cell, ox, oy, style)   // your own vector/1-bit icon art
    }
}

fun opacity(i: Float, s: LcdStyle) = s.ghost + (s.on * s.contrast - s.ghost) * i
```

- 1024 `drawRect` calls per frame is cheap for the Compose/Skia renderer.
- For maximum efficiency, cache the background, and cache off-dot ghosts plus the grid in a `drawWithCache` layer. Then draw only on/fading dots per frame.
- `withFrameNanos` provides vsync-aligned timestamps.

### B4.2 AGSL RuntimeShader (API 33+, Android 13)

Compose can use an AGSL `RuntimeShader` wrapped in a `ShaderBrush`. `RuntimeShader` only works on Android 13+; wrap it in an API check with a fallback (Compose docs). Upload the 32×16 intensities as a tiny bitmap and let the shader do grid, gap, shadow, ghost and vignette in one pass:

```kotlin
// Kotlin side
val lcdBitmap = Bitmap.createBitmap(32, 16, Bitmap.Config.ARGB_8888) // R = intensity (0..255)
val lcdShader = BitmapShader(lcdBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
runtime.setInputShader("lcd", lcdShader)
runtime.setFloatUniform("cell", cellPx); runtime.setFloatUniform("origin", mx, my)
runtime.setFloatUniform("fill", 0.90f); runtime.setFloatUniform("shadowOff", 0.10f, 0.14f)
// each frame: write intensities into lcdBitmap (setPixels), then invalidate the draw
```

```glsl
// AGSL
uniform shader lcd;          // 32x16 intensity texture (R channel)
uniform float  cell;         // px per dot
uniform float2 origin;       // matrix top-left in px
uniform float  fill;         // dot fill ratio (0.88..0.92)
uniform float2 shadowOff;    // in cells
uniform half4  bg;           // background colour
uniform half4  ink;          // "on" colour
uniform float  ghost;        // 0.07
uniform float  onOpacity;    // 0.92 * contrast
uniform float  shadowAlpha;  // 0.16

float dotMask(float2 p) {                 // p in cell units, 1 inside the dot square
    float2 f = fract(p);
    float2 inside = step(f, float2(fill)); // dot occupies [0, fill) of each cell
    return inside.x * inside.y;
}
float sampleI(float2 p) {                  // intensity of the dot that owns p, 0 outside
    float2 c = floor(p);
    if (c.x < 0. || c.y < 0. || c.x > 31. || c.y > 15.) return 0.;
    return lcd.eval(c + 0.5).r;            // sample texel centre → no filtering issues
}
half4 main(float2 xy) {
    float2 p  = (xy - origin) / cell;
    float  i  = sampleI(p);
    float  a  = mix(ghost, onOpacity, i) * dotMask(p) * step(0., p.x) * step(0., p.y)
                * step(p.x, 32.) * step(p.y, 16.);
    float2 ps = p - shadowOff;
    float  s  = shadowAlpha * sampleI(ps) * dotMask(ps);
    half3 col = bg.rgb;
    col = mix(col, ink.rgb, half(s));     // shadow first (on the backplane)
    col = mix(col, ink.rgb, half(a));     // then the liquid-crystal dot
    return half4(col, 1.);
}
```

- Sampling at `c + 0.5` (texel centre) makes the result independent of the BitmapShader's filter mode. [SPEC] HIGH
- Add `vignette` and `noise` terms in the same shader if desired.
- Keep the ghost/response integration on the CPU (512 floats). It is trivial, and it keeps the shader stateless.

### B4.3 OpenGL ES alternative

A `GLSurfaceView`/`TextureView` with:
- a 32×16 `GL_R8` (or `GL_LUMINANCE`) texture, `GL_NEAREST`, updated with `glTexSubImage2D`;
- a fragment shader equivalent to the AGSL above.

Use it if you also want a CRT-style post chain or shared shader code with a desktop/web build. For ghosting entirely on the GPU, use a ping-pong framebuffer: `I_new = mix(I_old, target, 1 − exp(−dt/τ))`.

### B4.4 How other projects did it (reference values)

| Project | Technique | Parameters worth copying |
|---|---|---|
| TamaTool | SDL filled rects, 90 % fill, off-dot alpha 20/255, navy RGB(0,0,128) multiplied by a photographed card, shell PNG overlay | fill 0.9; ghost 0.078 |
| MAME | Vector SVG per segment; layout multiply colour (0.70,0.71,0.72) | background tint #B3B5B8 |
| ArduinoGotchi | 2 px dot on 3 px stride (fill 0.67) on OLED; icons as an 8-icon strip with a ▼ marker | proof that fill 0.67 still reads well |
| fpga-tamagotchi | Solid / separated / separated-with-dim-background modes | expose the same 3 modes as a user setting |
| RetroArch `handheld/gameboy` (Harlequin, slang) | 7-pass: prep with 7-frame response history (`response_time`, preset 0.33), dot pass (`pixel_size` 0.8, `baseline_alpha` 0.10), alpha blend (`adjacent_texel_alpha_blending` 0.1755), horizontal and vertical shadow blur (`shadow_blur_amount` 1.65, `shadow_max_offset` 2.0), composite over a background texture | response 0.33; base alpha 0.10; dot size 0.8; shadow offset ~2 px at native scale |
| RetroArch `lcd-grid-v2` (cgwg) | Sub-pixel LCD grid with `gamma` 3.0, `blacklevel` 0.05, `ambient`, `gain` | LCD gamma ~3 for a punchy on/off curve |
| Web/CSS | `<canvas>` with `ctx.imageSmoothingEnabled = false`, or CSS `image-rendering: pixelated` on a 32×16 image scaled by an integer factor; grid via a repeating-linear-gradient overlay | easiest prototype path |

## B5. Transitions and effects to implement procedurally

Write these as small functions over the 32×16 bitmap, not as stored frames.

1. **Evolution / baby-death fade to black** (vintage behaviour [FAN] HIGH; exact pattern from the fan GIF, MEDIUM). Verifier-corrected to match the decoded GIF: **8 steps**, OR-ed over the current frame so the pet stays visible until covered.
   - Steps 1–4: add a 1-dot checkerboard to the rows y ≡ 3, then y ≡ 1, then y ≡ 2, then y ≡ 0 (mod 4). After step 4 the whole screen is a 50 % checker.
   - Steps 5–8: make rows y ≡ 2, then 0, then 3, then 1 (mod 4) solid.
   - GIF timing: 500 ms per step; the full black frame is held 750 ms.

   Then cut to the new character, which resumes idle. This is an *ordered, interleaved-row* 1-bit fade.
2. **Flush sweep (firmware-based, see A8).** Reproduce it as a horizontal **scroll** of the whole 32×16 field: append a 6-column wavy-hatch band plus blank columns to the right of the current frame, then shift the view 2 px per frame for 16 frames, so the scene slides out and the band ends at the far edge on an empty field. Then redraw the pet; play the happy pose only if there was poop. Use ~30–60 ms per frame until measured.
3. **Hatching.** Alternate egg frame A/B (± 1 px shift or tilt) at a slow cadence for the incubation period. At hatch time: cracked-egg frame, sparkle tiles on both sides (2 frames), then the baby.
4. **Lights off.** Fill all 512 dots. Draw the sleeping Z tiles **inverted** (clear Z on black). Hide poop and skull.
5. **Attention.** Icon 7 lit. Optionally blink the pet's "call" pose. The original shows no on-screen text.
6. **Whole-screen flash.** The hardware ALOFF bit exists "for flashing of the entire LCD panel" [MCU]. Implement as `contrast = 0` for N ticks without touching the framebuffer.
7. **Power-save dim** (A3): contrast 1.0 → ~0.88 a few seconds after the last sound.

## B6. Authoring ORIGINAL monochrome sprites in the same constraints

### B6.1 Constraints checklist (mirror the firmware)

- Canvas **16×16** per character frame. Design upper (rows 0–7) and lower (rows 8–15) halves so they can be swapped independently: face/expression vs feet/body pose.
- Small items/effects on **8×8**: food, poop, skull, Z, heart, sparkle, angry marks, arrows.
- Digits **4×8** (small/large) and **8×8** (centred large); text from 8×8 fragments, or a custom 3×5/4×7 font.
- **1-bit only.** No grey. Dither only in full-screen transitions.
- Readability at 32×16:
  - leave 1 px clear outline space between pet and poop/skull;
  - eyes are usually 1×1 or 1×2 dots;
  - make facing direction obvious with a 1–2 px nose/mouth or eye shift. A period review complained that "in the first baby stage it is near impossible to tell which direction it is facing", which matters for a Left/Right game.
- Size by stage (to feel authentic): baby ≈ 5–8 px, child ≈ 9–11 px, teen ≈ 11–13 px, adult ≈ 13–16 px.

### B6.2 Frame list per character (suggested)

| Animation | Frames | Notes |
|---|---|---|
| idle/walk | 2–3 (e.g. stand, left step, right step) | horizontal step 1–4 dots per move; mirror for facing |
| look left / look right | 1 each | used for the game and idle variety |
| happy | 1–2 | after a meal/snack/win; pair with a sparkle tile |
| angry / refuse | 1–2 | "no" head shake = alternate look-left/look-right quickly |
| eat | 2 (mouth open / closed) | combine with 3–4 food bite states |
| sleep | 1–2 | plus Z tile animation (2 frames, normal + inverted) |
| sick | 1 | sad face; plus skull tile |
| squash/hop (baby) | 1 | the baby bounce |
| egg | 2 wobble + 1 cracked | 16×16 |
| death screens | 2 | your own original equivalents of ghost/grave, angel/stars, UFO/space |

### B6.3 Tools and formats

- **Editors:** Aseprite (indexed mode with a 2-colour palette; tags per animation; exports PNG sheets plus JSON frame/tag metadata), Piskel (free, web), LibreSprite, Pixelorama, GIMP (Image → Mode → Indexed, 1-bit palette), Lospec Pixel Editor. Set grid 8×8 or 16×16 and turn on pixel-perfect pencil.
- **Master format:** 1-bit (2-colour indexed) PNG sprite sheet.
  - Cell size 16×16 for characters (one row per character, columns = frames).
  - Separate 8×8 sheet for objects/effects and a 4×8 / 8×8 font sheet.
  - Name frames in an accompanying JSON (Aseprite `--data` export with `--list-tags`).
- **Build-time conversion** (Gradle task or small Kotlin/JVM script). Convert PNG → packed constants so the game core never decodes PNG at runtime. Two packings work well:
  - *Row-major:* each 16-px row = one `Short`/`Int` bit mask (MSB = leftmost). Easy to OR into the 32-bit-per-row `LcdFrame`: `rows[y] = rows[y] or ((spriteRow.toInt() and 0xFFFF) shl (16 - x))` with bounds clipping. Use `ushr`/`shl` carefully for x < 0 or x > 16.
  - *Column-major 8-px strips* (like the ROM's LBPX tiles): each column = one byte of 8 vertical pixels. Useful if you want to mirror the original's "upper half/lower half" composition.
- **Blit operations:** `OR` (draw), `AND NOT` (erase), `XOR` (invert, used for the lights-off Z), plus horizontal mirror for facing. Clip at 0..31 / 0..15.
- **Sheet layout example:**

```
characters.png   (16x16 cells)
row 0: baby     [idleA, idleB, squash, lookL, happy, angry, eat, sleep, sick]
row 1: child    [...same order...]
row 2: teenA    ...
objects.png      (8x8 cells)
row 0: [foodMeal0..3, foodSnack0..3]
row 1: [poopA, poopB, skull, zBig, zSmall, heartFull, heartEmpty, sparkle]
row 2: [angryBig, angrySmall, arrowL, arrowR, arrowOutlineR, ...]
font.png         (4x8 and 8x8 cells)
```

- **Previewing:** render the sheet through the same `LcdScreen` composable in an Android Studio `@Preview`, so artists judge sprites with the gap grid, ghosting and palette, not as raw pixels.

## B7. Frame timing recommendations

| Clock | Value | Use |
|---|---|---|
| Base tick | 7/256 s ≈ 27.34 ms (≈ 36.57 Hz) | All animation durations as integer tick counts (authentic granularity) [FW] |
| Animation step (suggested start) | 18 ticks ≈ 0.49 s | Idle walk step, poop stink toggle, Z toggle [SPEC] LOW, calibrate |
| Egg wobble (suggested) | 27 ticks ≈ 0.74 s | [FAN GIF] LOW |
| Transition step (suggested) | 9–18 ticks | Dither fade steps, flush sweep [SPEC] |
| Render | display vsync (60–120 Hz) via `withFrameNanos` / Choreographer | Only for analogue effects; skip frames when static |
| Game logic | 1 Hz seconds / 1-minute care counters | See report 01 |

Because the core is tick-based, a "speed ×10" debug mode just divides the tick period.

---

## Sources

- **Gap-fill #2 measurements (Dec 2026):** the P1 ROM was rebuilt from the opcode column of agg23's `tama.asm` (https://github.com/agg23/tamagotchi-disassembled; all 6,144 words present) and run headless in jcrona's tamalib (https://github.com/jcrona/tamalib) through a Python/ctypes harness with RAM read/write, button injection and fork-based snapshots. These runs produced the game-RNG statistics, delay-iteration timing, discipline-call counts, old-age floor, death timers, poop threshold and screen coordinates cited as "gap-fill #2". No ROM bytes or bitmaps are reproduced here.

Firmware, emulators and code (primary):
- jcrona/tamalib: `hw.c` (SEG→x mapping, icon wiring table), `hw.h` (32×16, 8 icons), `cpu.c` (display RAM, LCD registers 0xF71/0xF72, timers), `tamalib.c` (30 fps default), README (P1/P2 on E0C6S46, Angel etc. on E0C6S48; "32x16 B/W pixels, with 8 icons"). https://github.com/jcrona/tamalib
- jcrona/tamatool: `src/tamatool.c` (layout constants, pixel fill = stride − stride/10, alpha 255/20, colour RGB(0,0,128), 30 fps), `src/program.c` (LBPX sprite extraction: 8-px columns), `res/` (P1/P2/Angel icon masks and background scans), `misc/` (original card scans, screenshot). https://github.com/jcrona/tamatool
- agg23/tamagotchi-disassembled: `tama.asm` (init: 1 Hz + prog-timer interrupts, prog timer 256 Hz with reload 7, LCD contrast 8, ALOFF; buzzer sets/clears HLMOD with 0x58 countdown; video buffer copied to VRAM) and `Useful Addresses.md` (graphics tile table). https://github.com/agg23/tamagotchi-disassembled
- MAME: `src/mame/handheld/hh_e0c6200.cpp` (Tamagotchi Gen 1/2/Angel/Mothra drivers, SVG screen 1119×1080 @ 60 Hz, "32*16 LCD screen + 8 custom segments", TODOs on deflicker/contrast, SVGs traced from macro photos), `src/mame/layout/hh_e0c6200_lcd.lay` (multiply colour 0.70/0.71/0.72), `src/devices/cpu/e0c6200/e0c6s46.cpp` (LCD driver callback at osc1/1024 = 32 Hz, control/contrast register semantics), `src/mame/handheld/hh_sm510.cpp` (display decay/deflicker algorithm). https://github.com/mamedev/mame
- GaryZ88/ArduinoGotchi: `ArduinoGotchi.ino` (OLED rendering, 3 fps). https://github.com/GaryZ88/ArduinoGotchi
- agg23/fpga-tamagotchi README (LCD modes, CC0 backgrounds). https://github.com/agg23/fpga-tamagotchi
- libretro/slang-shaders: `handheld/gameboy.slangp` and `handheld/shaders/gameboy/shader-files/*` (response history, dot, shadow parameters); `handheld/console-border/shader-files/lcd-cgwg/lcd-grid-v2.slang`. https://github.com/libretro/slang-shaders

Datasheet:
- Epson E0C6S46 Technical Manual, ch. 3.3 (heavy load protection, LCD voltages), ch. 7 (LCD driver: 40×16, 1/16 or 1/8 duty, 1/4 bias with internal LCD supply (1/5 only with external supply), frame fOSC1/1024 = 32 Hz, ALON/ALOFF, 16-level contrast), programmable timer chapter (reload/down-counter). https://download.epson-europe.com/pub/electronics-de/asmic/4bit/62family/technicalmanual/tm_6s46.pdf

Fan references:
- Tamagotchi Wiki, "Tamagotchi (1996 Pet)": screen 32×16 with icon rows, printed card backgrounds, power-save dim, replica differences, death screens, icon functions. https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)
- Tamagotchi Wiki: Poo (right side of screen), Sickness (skull), Evolution ("fade-to-black effect (vintage releases)"), Death (screens, English P2 details), Egg (egg sprite descriptions), sprite files (Babytchi, Marutchi, Tamatchi, Kuchitamatchi, Mametchi, Ginjirotchi, Masktchi, Kuchipatchi, Nyorotchi, Tarakotchi, Oyajitchi, Mimitchi, poop, skull) and GIFs `Evolution_p1.gif`, `Jdeth.gif`, `Death-P1ENG.gif`, `Egg_sprite_p1j.gif`, `Egg_sprite_p1a.gif`, `Egg_sprite_p2a.gif`. https://tamagotchi.fandom.com/wiki/Poo , https://tamagotchi.fandom.com/wiki/Sickness , https://tamagotchi.fandom.com/wiki/Evolution , https://tamagotchi.fandom.com/wiki/Death , https://tamagotchi.fandom.com/wiki/Egg_(growth_stage)
- Thaao's Tamas, Tamagotchi P1 Care Guide (icon order, poop on right, up to 4, sickness and sleep presentation, egg colours). https://thaao.net/tama/p1/
- Pixel Petting Zoo, "Review: Tamagotchi P1" (viewing angle/contrast, duck vs toilet, facing readability). http://pixelpettingzoo.blogspot.com/2010/07/review-tamagotchi-p1.html
- Mimitchi.com P1 vs P2 differences (medicine icon, food selection screens). https://www.mimitchi.com/html/q2.htm
- rhubarbtart, "Tamagotchi P1 Hacking" log ("everything in these vintage Tamas is timer-based"). https://rhubarbtart.neocities.org/p1hackinglog.html
- Nippon.com ("two-centimeter-square LCD screen"). https://www.nippon.com/en/articles/-/57632
- Retail/replica dimensions (Uniqlo JP listing ~54×43×18 mm; Desertcart 44×54×19 mm). https://www.uniqlo.com/jp/ja/products/E485163-000/00
- Added by verifier: Mimitchi, Tamagotchi Angel instructions (icon list) https://mimitchi.com/html/tainst.htm and Angel guide (bathroom icon) https://mimitchi.com/html/tangel.htm ; rhubarbtart P1 stats (bites per character), linked from https://rhubarbtart.neocities.org/p1hackinglog.html ; Epson TM §3.3.2 (≥2 s wait before cancelling HLMOD), §7.2 and pin notes (1/5 bias only with external LCD supply), §8.3 (programmable timer), §14.4 (LCD voltages per mode and contrast level).
- Android docs: Compose `DrawScope.drawImage` / `FilterQuality.None` (nearest neighbour; default Low = bilinear); AGSL `RuntimeShader` + `ShaderBrush` (Android 13+). https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/drawscope/DrawScope , https://developer.android.com/develop/ui/compose/graphics/draw/brush

## Open questions / uncertainties

1. **Animation cadence.** The exact per-frame durations (idle walk step, poop stink toggle, Z toggle, egg wobble, eating, flush, evolution dither steps, death sequence) are undocumented. **Gap-fill status (partial; static reading only, because running the ROM in tamalib was not possible in that session):** (a) The firmware's timing primitive is the 8-bit down-counter 0x022–023, decremented on every programmable-timer interrupt (0x184; one tick = 7/256 s ≈ 27.34 ms). Fixed holds call `copy_xhl_to_0x022_or_loop_0x023` (0x03C) with a tick count. Readable constants: the Left-or-Right intro hold is 13 ticks ≈ 0.36 s (0x644); the hold after the pet turns is 41 ticks ≈ 1.12 s (0x68C); the VS score screen is 82 ticks ≈ 2.24 s (0x6AA); the death sequence uses 27-tick ≈ 0.74 s steps (0x393, 0x39C). (b) Care animations (eat, refuse, happy, scold, medicine) go through the script player 0x8A9–0x8FF. The animation id goes in 0x05E and a repeat/second count in 0x057 (5 for the standard ~5 s care animations). Each script entry carries a frame reference plus a **2-bit duration field** (extracted into 0x0AA at 0x8D0–0x8D4, values 0–3), and the script ends with an 0xF/3 terminator. The unit of that field (render passes vs. ticks) was not resolved. (c) The flush is a 16-step, 2-px-per-step buffer scroll (A8). (d) The idle-walk step size, period and direction choice (RNG 0x05A or a scripted path) were **not traced**. These remain open. Best method: log display-RAM writes with timestamps in tamalib/MAME using a legally obtained ROM, or film a real unit at 240 fps. Fan GIF timings (400–750 ms) are hand-made.
2. ~~**Flush animation visual.**~~ **Resolved by gap-fill static trace (A8):** it is procedural: a 6-column wave pattern written off-screen and scrolled in by 16 × 2 px buffer-offset steps. Only its per-frame speed remains unmeasured.
3. **Power-save dim.** Firmware shows HLMOD set by sounds and cleared after an 89-tick countdown (≈ 2.4 s at 27.3 ms per tick).
   - This matches Epson's "at least 2 seconds" rule for cancelling HLMOD.
   - The wiki says ~5 s.
   - Direction (verifier): by Epson's typical values the drive is about 2 % *higher* in HLMOD, so the screen is slightly darker during and after sounds and slightly lighter afterwards. The visible size of the change is unmeasured.
4. **Physical dimensions.** The matrix size (≈ 22 × 11 mm, pitch ≈ 0.68 mm) is derived from one photograph scaled by retail shell dimensions. Needs a caliper measurement.
5. **TN vs STN, response time, viewing angle.** No measurements. Our τ values are design choices.
6. **Duck vs toilet icon** on the Japanese P1 (the evidence leans towards a duck; see A4). The Angel icon-to-function mapping is now a plausible inference from the Angel instructions, but the scrolling order is still unconfirmed.
7. ~~**Poop capacity and positions.**~~ **RESOLVED (gap-fill #2, ROM executed; §A7.3):** up to **8** poops in 8×8 cells, filling from the bottom-right corner column by column. The pet is shifted 8 px left per 2 poops beyond 2 and is hidden at 7–8.
8. **Sprite sizes.** These are from wiki sprite files and one decoded fan GIF. Some files may come from later releases that reuse vintage art. Firmware confirms only the 16×8/8×8/4×8 tile grid, not each character's drawn extent.
9. **P2 / Angel differences** in layout and animation were not examined at firmware level (only icon/background scans). The partial disassembly is P1 (English ROM) only.
10. ~~**Lights-off rendering.**~~ **RESOLVED (gap-fill #2, ROM executed; §A7.3):** all dots on, the pet and poops hidden, and only an inverted animated Z at x ≈ 16–22, y 0–7.

## Verification log

An adversarial verifier ran this pass on 2026-12-15. Method:
- Re-read the shallow clones of jcrona/tamalib, jcrona/tamatool, agg23/tamagotchi-disassembled, GaryZ88/ArduinoGotchi, agg23/fpga-tamagotchi, mamedev/mame (`hh_e0c6200.cpp`, `e0c6s46.cpp`, `hh_sm510.cpp`, `hh_e0c6200_lcd.lay`) and libretro/slang-shaders. The git remotes were checked against the cited URLs.
- Read the Epson E0C6S46 Technical Manual (text extract).
- Re-fetched the Tamagotchi Wiki live through the MediaWiki API.
- Fetched Nippon.com, Pixel Petting Zoo and the Mimitchi Angel instructions.
- Decoded the wiki's animated sprite files frame by frame (they are animated WebP despite the `.gif` names).

| # | Claim | Verdict | Note |
|---|---|---|---|
| 1 | 32×16 1-bit matrix + 8 icons (4 above, 4 below) | confirmed | tamalib `hw.h` (32/16/8), MAME "32*16 LCD screen + 8 custom segments", TamaTool 4×2 icon grid, wiki "32 pixels wide by 16 pixels tall, with two rows of icons" |
| 2 | 16 COM × 40 SEG, 1/16 duty, **1/5 bias**, frame fOSC1/1024 = 32 Hz, MAME callback 32 Hz | corrected | Everything is confirmed except the bias. Epson: internal LCD supply = 1/4 bias; 1/5 bias only with an external supply, which disables contrast adjustment. The Tamagotchi is battery-powered and sets contrast, so it is 1/4 bias |
| 3 | 0xF72 contrast 16 levels (0 light, 15 dark); ROM init 0xF72 = 8; 0xF71 = 8 (ALOFF) at init; later 0xF71 = 0 | confirmed | `set_init_mem_and_int` and `..._cont_set_mem` in tama.asm; Epson Table 7.4.2; ALOFF = 1 at reset. No other 0xF72 write found |
| 4 | 1 Hz + prog-timer interrupts; 256 Hz, reload 7 → 27.3 ms / 36.6 Hz; drives buzzer, buttons, delay counters | confirmed (upgraded to HIGH) | 0xF10 = 8 = EIT1 (1 Hz); 0xF12 = 1; 0xF26 = 7; 0xF79 = 2 (256 Hz). Epson §8.3: interrupt when the down-counter hits 00H, then reload (00H = 256 counts). `prog_timer_int` calls `configure_buzzer`, samples K0 buttons, decrements 0x022/3 |
| 5 | tamalib non-linear SEG→x map; SEG 20–27 and 29–36 reversed; icons at SEG 8 COM 0–3 and SEG 28 COM 12–15; alternative pairs | confirmed, with a nuance | `seg_pos` table verified. The alternative-pair table is a source comment; the code implements only some of those pairs |
| 6 | Nibble = 4 vertical pixels of one SEG; VRAM 0xE00 (COM 0–7) / 0xE80 (COM 8–15) | confirmed | tamalib `set_lcd()` and `cpu.h` (80 nibbles per bank on E0C6S46, 102 on E0C6S48) |
| 7 | LBPX-column tiles; 16×16 characters as two 16×8 halves; 8×8 objects; 4×8 digits | confirmed, with a nuance | Each tile is a run of LBPX terminated by RETD, whose immediate is the last column (TamaTool `program.c`). Address steps 0x10/0x08/0x04 confirmed in `Useful Addresses.md` |
| 8 | ROM has 2-frame stink, black- and clear-background Z tiles, bread/snack 3 states, Tamatchi 3 lower halves, egg pos 1/2 + hatching, all-pixels-on tile | confirmed | All present in `Useful Addresses.md`. ~~"Snack candy" wording changed to the wiki's "slice of cake".~~ **Reverted by gap-fill #3:** the rendered ROM sprite is a wrapped candy; cake is the P2 snack. The ROM is the inferred English/World P1, not stated as English |
| 9 | Icon order Food, Light, Game, Medicine / Duck, Meter, Discipline, Attention; attention not selectable | confirmed | Thaao P1 guide ("cycle ... left to right, top to bottom"; "eighth icon, the ATTENTION icon, which cannot be selected"); TamaTool `p1-icons.png` re-rendered. Icon 7's second face has closed/crying eyes, not a wink |
| 10 | English P2 medicine icon = bottle + spoon | confirmed | Wiki (live): "bottle of medicine with a spoon"; Mimitchi q2: "spoon and bottle for medication icon"; TamaTool `p2-icons.png` |
| 11 | Sources conflict on a Japanese toilet icon | confirmed as a conflict (DISPUTED) | Pixel Petting Zoo states the toilet claim (verified quote). Thaao's Japanese-text P1 guide calls it the DUCK icon, and the wiki mentions no toilet. Leans duck |
| 12 | No backlight; printed card; Gen 1 / Gen 2 card designs | confirmed | Wiki (live) text verified verbatim. "No backlight" is not stated explicitly by the sources, but no source mentions a backlight and the printed-card design implies a reflective display |
| 13 | TamaTool: pixel = stride − stride/10, default stride 10, RGB(0,0,128), alpha 255/20, 30 fps | confirmed | `tamatool.c` constants. Off alpha is 0 when stride < 10. 30 fps is tamalib's `DEFAULT_FRAMERATE` |
| 14 | MAME SVG 1119×1080 @ 60 Hz; multiply (0.70, 0.71, 0.72); deflicker/contrast TODO | confirmed | Also: `tamag2` (Gen 2, Japan) reuses `tama.svg`; `tama` = Gen 1 World |
| 15 | TamaTool reference layout 345 square, icons 64 px at 35 + 71i, y 25/267, matrix y 93, stride 10 | confirmed | REF_* constants are in units where `lcd_size` = 321 = stride 10 × 33 − 9, so the reference units equal px at stride 10 |
| 16 | HLMOD set on sound start with 0x58 countdown and cleared on underflow; Epson voltage change; ~2.4 s vs wiki 5 s | confirmed, with additions (timing DISPUTED) | Code path verified. Countdown = 89 ticks ≈ 2.43 s. Epson requires ≥2 s before cancelling HLMOD, which explains the countdown. Typical voltages differ by only ~2 % (HLMOD slightly darker). The wiki's 5 s, verified as the wiki's text, still conflicts |
| 17 | Evolution fade-to-black with progressive checker dither | corrected | Fade confirmed (wiki). The step sequence was rewritten from a frame decode: 4 interleaved checker steps + 4 solid steps, 500 ms each in the GIF, 750 ms black hold |
| 18 | Poop on right; up to 4; duck clears all at once | confirmed | Wiki *Poo* ("always appears on the right side"); Thaao ("Up to four poops"; "wash away all poops on the screen at once"). Max 4 has a single source |
| 19 | Death screens JP ghost + gravestone / EN P1 angel + stars / EN P2 UFO | confirmed | Wiki (live) verbatim. GIF decode shows a JP ghost bobbing 1 px beside a cross-topped grave and an EN angel with alternating star positions (400 ms frames) |
| 20 | Sprite footprints (Babytchi 6×6 … Tarakotchi 15×15; poop/skull 7×7; eggs 10–12 px) | confirmed (as measurements of wiki files) | Bounding boxes reproduced exactly from the same files. Egg JP = light with dark spots, EN = dark with light spots; the 2nd frame is squashed, not just shifted. Still MEDIUM: the files are fan rips |
| 21 | Lights off makes screen dark, hiding poop and sickness; black-background Z tiles support this | partly confirmed | The wiki quote is verified. The inverse-Z rendering is not traced in code, so it is unverifiable (kept LOW) |
| 22 | Physical window ≈ 23×22 mm, matrix ≈ 22×11 mm, pitch ≈ 0.68 mm; Nippon.com "2 cm square"; device 54×43–44×18–19 mm | confirmed / unverifiable | Nippon.com quote verified. The TamaTool-constant cross-check gives ≈ 23.9 mm and 0.69 mm. Dimensions are from replica listings only |
| 23 | Replicas dimmer, lower contrast, quicker and smoother animation | confirmed (as a wiki claim) | Live wiki text verbatim; single fan source, so MEDIUM |
| 24 | ArduinoGotchi 2 px box on 3 px stride, 3 fps; fpga-tamagotchi 3 LCD modes | confirmed, with minor corrections | Code and README verified. The row-5 split is a page-buffer artefact; the attention icon bitmap is drawn only when lit |
| 25 | RetroArch gameboy: preset response_time 0.33, 7-frame history; pixel_size 0.8, baseline_alpha 0.10, shadow_blur 1.65, shadow_max_offset 2.0 | confirmed, with a nuance | Values verified in `gameboy.slangp` and `gb-params.inc`. The shader's own response_time default is 0.0; A6 wording fixed |
| 26 | Compose FilterQuality.None = nearest, default Low = bilinear; AGSL RuntimeShader needs API 33 | confirmed | FilterQuality reference: None "typically ... nearest-neighbour", Low "typically ... bilinear". DrawScope's DefaultFilterQuality = Low. `android.graphics.RuntimeShader` was added in API 33 |
| 27 | Feeding "3 bites" | corrected | Bite count is per character, 2 or 4 (rhubarbtart P1 RE) |
| 28 | Angel icon shapes ("heart-shaped face", "key/rattle") | corrected | Re-rendered mask: heart-shaped gauge and heart-handled spoon. Functions proposed from the Mimitchi Angel instructions (MEDIUM) |
| 29 | MAME deflicker reference (hh_sm510 1024 Hz decay, pivot/length) | confirmed | `hh_sm510.cpp` display_decay_tick at 1024 Hz, `m_decay_pivot` / `m_decay_len` |
| 30 | Fan GIF timings (egg 750 ms, evolution / JP death 500 ms, EN death 400 ms) | confirmed | Parsed from the WebP ANMF chunks. Evolution also has one 1000 ms and one 750 ms frame |

Not independently verified (left as stated, unverifiable): the flush "wave" visual (since resolved by gap-fill code trace, A8); exact idle-walk cadence; the poop coordinates; whether the pet is visible with lights off; the TN vs STN panel type; the card colour hex values (our own measurements of TamaTool scans).
