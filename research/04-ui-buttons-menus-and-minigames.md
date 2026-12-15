# UI: buttons, icon menu, interactions & minigames

> Scope: the player-facing interface of the original Bandai Tamagotchi: Gen 1 "P1" (JP Nov 1996, English/international 1997) and Gen 2 "P2" / *Shinshu Hakken!! Tamagotchi* (1997). Later 1990s variants (Angel, Mothra, Osutchi/Mesutchi, Morino, Ocean, Yasashii, Devilgotchi) are covered briefly. The goal is a faithful re-implementation in the Android/Kotlin app.
> Companion reports: `01-hardware-clock-and-time-engine.md` (MCU, LCD wiring, sound, clock) and `02-lifecycle-hatching-and-evolution.md` (timers, evolution, death).
> **No Bandai sprite bitmaps or ROM bytes are reproduced here.** Sprites are described in words only.

## 0. Evidence legend

| Tag | Meaning |
|---|---|
| **[FW]** | Firmware / ROM evidence: MAME driver source, tamalib/TamaTool source, or the rhubarbtart Ghidra/MAME disassembly notes of the real P1 ROM |
| **[FW-obs]** | Behaviour observed by running the **real ROM** in an emulator. Main example: the button macros of the pygotchi/tamaR automatic-care bots, which run the genuine P1 ROM in tamalib and were tuned by trial until they worked. This shows *what works*, not *why*. The bot's wait times are conservative upper bounds, not measurements |
| **[MAN]** | Official Bandai material: instruction text, the official FAQ, or text the official site quotes from the manual |
| **[FAN]** | Long-standing fan references: Tamagotchi Wiki (fandom), thaao.net care guides, mimitchi.com, rory's guide, owner write-ups |
| **[SPEC]** | Speculation, inference, or sources that conflict |

Confidence levels: **HIGH** means several independent sources agree, or firmware confirms. **MEDIUM** means one good source, or fan consensus without firmware confirmation. **LOW** means a single weak source, an inference, or a conflict.

---

## 1. Executive summary

1. **There are three front buttons** plus a recessed reset button. **A** (left) moves the icon cursor or the option cursor. **B** (middle) executes or confirms. **C** (right) cancels or backs out. The ROM reads them on port K0 as A = K02, B = K01, C = K00. [FW][MAN][FAN] HIGH
2. **The LCD has 8 fixed icon segments**, 4 above and 4 below the 32×16 matrix. On P1 and P2 the top row is **Food, Light, Game, Medicine** and the bottom row is **Bathroom (duck), Meter (scale), Discipline, Attention**. Only the first **7** icons can be selected. **Attention** is lit only by the game. [FW] (MAME driver comment: "0:meal, 1:lamp, 2:play, 3:medicine / 4:bath, 5:scales, 6:shout, 7:attention") HIGH
3. **The cursor is a single lit icon.** Unselected icons are not drawn at all; they are segments switched off. Starting from "no selection", A lights icon 1, then 2, and so on, left to right and top to bottom. B runs the lit icon. C clears the selection. [FAN][FW-obs][FW] HIGH. **Verifier (firmware disassembly):** the main-screen cursor is an index 0..7 with maximum 8 (0 = no icon), so **A after Discipline wraps to "no selection"**, not to Feed. The selection is also **cleared automatically after ~10 s without a button press** (idle counter 0x057, reloaded to 10 and decremented by the 1 Hz clock interrupt). While still an egg the cursor maximum is 1, so A selects nothing. [FW] MEDIUM-HIGH (static reading of agg23's P1 disassembly, not run on hardware; see §4.2 and the Verification log)
4. **B with no icon selected opens the clock screen.** On the clock screen, **A+C enters time-set mode**: A = hour, B = minute, C = confirm. Time-set mode **pauses the whole simulation**. **A+C on the main screen (no icon) toggles sound**, confirmed by a distinctive beep. **A+C on the death screen starts a new egg.** [MAN][FAN] HIGH
5. **The Meter (status) has 4 pages:** (1) age and weight, (2) discipline bar, (3) Hungry hearts, (4) Happy hearts. Each meter has 4 hearts, and the discipline bar moves in 25 % steps. The order is the same on P1 and P2. [MAN-ish][FAN][FW-obs] HIGH
6. **Food submenu: Meal or Snack.** A Meal gives +1 Hungry heart and +1 weight. A Snack gives +1 Happy heart and +2 weight. A full, sick or misbehaving pet refuses a meal. Snacks are **never** refused (firmware; thaao P2). The menu cursor remembers the last item fed (RAM 0x073/0x078). [FW][FAN] HIGH
7. **The P1 game is "Left or Right"**, which Bandai calls the "Character Game". It has 5 rounds: **A = left, B = right**. Winning **≥3 of 5** gives +1 Happy heart. **Completing a game always costs 1 weight**, win or lose, but never below the character's minimum weight. Quitting with C mid-game costs and gives nothing. [MAN][FAN] HIGH
8. **The firmware decides each round's outcome before the pet turns.** It adds a per-character threshold to a 4-bit free-running counter (0x05A). Kuchipatchi and Maskutchi also have a longer input-to-turn delay (2–4 loop iterations instead of 1). [FW] HIGH for the mechanism. **The per-round odds (resolved, HIGH): (t+1)/16.** The superseded figures were: rhubarbtart's `stats.txt` gives **50 %** for most characters, **31.25 %** for Maskutchi and **68.75 %** for Kuchipatchi. The verifier's reading of the actual routine (ROM 0x900, `SET F,1; ADC MX,A`, then `JP C` = player wins the round) gives **(t+1)/16**: **56.25 %** typical, **75 %** Maskutchi, **37.5 %** Kuchipatchi. That is the opposite ranking, and it is the correct one: a second static reading of the end-of-game scoring (0x083 = player rounds won, tested ≥ 3 for the happy heart) confirms carry = player win. See §6.1.4. [FW] HIGH (static code reading; not yet run on the ROM).
9. **The P2 game is "Higher or Lower"**, the "Number Game". The pet shows a number from 1 to 9. **A = lower, B = higher**. Each life starts on 5, and each round's revealed number becomes the next round's shown number. The scoring and weight rules are the same as P1. [FAN] MEDIUM-HIGH
10. **The Attention icon** lights, with a beep unless muted, when: Hungry = 0, Happy = 0, the pet fell asleep with the lights on, or it is "misbehaving" (a discipline call). It stays lit about **15 min**. If the need is unmet by then, a **care mistake** is recorded, except for discipline calls. There is **no call** for poop or sickness. [FAN][FW] HIGH. Firmware trace: the care mistake is booked **14 min** after the icon lights, and the call re-arms on every later empty-meter expiry (03 §9.4). **Exception (gap-fill #3, ROM executed):** the bedtime lights call stays lit for **64 min** and books its care mistake then, unless Light → OFF is chosen after the pet has fallen asleep.
11. **CORRECTED: the P1 firmware *does* have idle timeouts.** No fan source documents them, but the P1 disassembly shows a shared 1 Hz countdown (0x057). Main-screen icon selection clears after **10 s** idle. The Food and Light sub-menus close after **10 s**, back to idle with the selection cleared. The Meter closes after **15 s**, back to the main screen. The game quits after **15 s** with no guess, with no weight or heart change. The clock screen and clock-set mode have **no** timeout. The ~5 s "power-saving dim" after the last sound is a separate fan-reported effect. The Morino's 10 s screensaver uses the same variable, 0x057. [FW] MEDIUM-HIGH (static disassembly reading); P2 is assumed to be the same engine [SPEC]

---

## 2. Physical controls

| Control | Position | MCU line | Function summary | Evidence |
|---|---|---|---|---|
| **A** | left front button | K02 (active-low) | Move cursor: icon select, sub-menu option, hours in set mode, "left" in the P1 game, "lower" in the P2 game | MAME `INPUT_PORTS_START(tama)` (now in `src/mame/handheld/hh_e0c6200.cpp`: K00 = BUTTON3, K01 = BUTTON2, K02 = BUTTON1, K03 unused); tamalib `hw.c`; official FAQ [FW][MAN] HIGH |
| **B** | middle front button | K01 | Execute or confirm; clock screen toggle; minutes in set mode; "right" in the P1 game, "higher" in the P2 game | same HIGH |
| **C** | right front button | K00 | Cancel, back, clear the icon selection; confirm the time in set mode; quit the game | same HIGH |
| **A+C chord** | both at once | — | Context-dependent: sound toggle, enter clock-set, new egg after death (§7) | official FAQ, thaao, Wiki [MAN][FAN] HIGH |
| **Reset** | recessed, back, inside battery area | MCU RESET | Full reset: the pet is erased, the clock must be set again, a new egg appears | Wiki; MAME [FAN][FW] HIGH |
| *(K03)* | — | K03 | Unused on P1/P2 (MAME `IPT_UNUSED`). On the **Angel** MAME maps it as `BUTTON4`, named "Vibration Sensor" | report 01; MAME `tamaang` in `hh_e0c6200.cpp` [FW] HIGH |

- Every accepted button press makes a short beep unless sound is off. Owner report: "short confirmation beeps when scrolling, accepting, or cancelling". [FAN] MEDIUM (jennystroom.nl)
- The firmware keeps "buttons currently pressed" (0x026) and "buttons pending service" (0x027), plus copies (0x028/0x029). The game loop therefore **latches** presses rather than only polling levels. A press made during an animation can be consumed when the animation ends, or used to skip it (§5.5, §6.1). [FW] MEDIUM
- **Verifier addition: the firmware samples buttons in the programmable-timer interrupt**, at 256 Hz / 7 ≈ **36.6 Hz**. A newly pressed button sets its bit in the latch 0x027. It also has an **auto-repeat**: if the same buttons stay held for 16 ticks (≈0.44 s), and then every 8 ticks (≈0.22 s), the held buttons that are enabled in mask 0x03F are re-latched. The mask is set to A|B (6) only in **clock-set mode**, so holding A or B there scrolls the hour or minute. Elsewhere the mask is 0, so there is no auto-repeat. [FW] MEDIUM-HIGH (agg23 disassembly, prog-timer handler at 0x176–0x19F; set-mode code at 0x553–0x590)
- Bot tooling that drives the real ROM holds each press for **0.1 s** and waits **0.4 s** between presses. These values reliably register on the original firmware. Use them as a lower bound when designing touch debounce or auto-repeat. [FW-obs] MEDIUM (pygotchi `care_p1p2.py`; tamaR `care_step.R`)

---

## 3. The LCD icon bar

### 3.1 Layout and order (P1 / P2)

The icons are hard-wired LCD segments with fixed artwork, printed on the glass and not drawn with pixels. Each is either **on** (dark, visible) or **off** (invisible except for the printed background card behind the glass). [FW] HIGH

| Index | Row / column | P1 (JP + EN) icon art | P2 EN (1997) icon art | Function | Selectable |
|---|---|---|---|---|---|
| 0 | top, 1st | Fork and knife | Fork and knife | **Feed** (Meal / Snack) | yes (1st press of A) |
| 1 | top, 2nd | Light bulb with rays | Light bulb | **Light** (On / Off) | yes |
| 2 | top, 3rd | Bat and ball | Bat and ball | **Game / Play** | yes |
| 3 | top, 4th | **Syringe** | **Medicine bottle + spoon** (P2 English only; JP P2 keeps the syringe) | **Medicine** | yes |
| 4 | bottom, 1st | Rubber duck | Rubber duck | **Bathroom / Flush** | yes |
| 5 | bottom, 2nd | Bathroom scale (dial) | scale | **Meter / Status** | yes |
| 6 | bottom, 3rd | A "shouting" open-mouth face with a zig-zag shout | same | **Discipline / Scold** | yes (7th = last press of A) |
| 7 | bottom, 4th | Two faces, one smiling and one crying/drooling | same | **Attention** (call indicator) | **no** |

Sources:
- MAME `tamag1.cpp` comment: "above screen: 0:meal, 1:lamp, 2:play, 3:medicine / under screen: 4:bath, 5:scales, 6:shout, 7:attention" [FW] HIGH. *Verifier note:* this comment exists only in the **old** standalone `tamag1.cpp`. The cited URL `src/mame/bandai/tamag1.cpp` returns 404 on MAME master; the driver now lives in `src/mame/handheld/hh_e0c6200.cpp`, which no longer carries the icon comment. The order is independently confirmed by the P1 ROM's icon dispatch table at 0x700: entry 0 = clock, then feed, light, game, medicine, flush, meter, discipline. The bitmask table at 0x7D8 maps cursor 1–4 to 0x2C bits 0–3 and cursor 5–8 to 0x2D bits 0–3, and Attention is OR-ed into 0x2D bit 3 (agg23 disassembly).
- TamaTool `res/p1-icons.png` and `res/p2-icons.png`, a 4×2 icon sheet indexed `i%4, i/4`. These were inspected visually for this report; the art description above comes from them [FW] HIGH.
- thaao P1/P2 guides: "FEED, LIGHT, PLAY, MEDICINE, DUCK, METER, DISCIPLINE … ATTENTION cannot be selected" [FAN] HIGH.
- Wiki P1 page and mimitchi q2 (P2 medicine is a "spoon and bottle") [FAN] HIGH.

**CORRECTED.** 0x02C (upper row) and 0x02D (lower row) are the **icon segment bitmasks** that are displayed. The selection itself is a single **index**: generic menu cursor 0x075, maximum 0x076, remembered main-screen selection 0x0A0. Index 0 means none and 1–7 are Feed to Discipline. The index is converted to the bitmask by a lookup table, so a single `selectedIcon: Int?` is a faithful model. [FW] MEDIUM-HIGH (agg23 disassembly 0x7C0–0x7E0, 0x1EC, 0x2C3–0x2F2, 0x517–0x549; rhubarbtart `tama_notes.txt` for 0x02C/0x02D/0x075/0x076)

### 3.2 Angel (1997/98) icon order, for comparison

The Angel uses **different art and a different order**. thaao lists: **Meter, Feed, Play, Toilet, Praise (bell), Ward/"medicine" (bow-and-arrow), Light (candle)**, then Attention, which is an angel face with halo and wings. The TamaTool `angel-icons.png` sheet matches: top row heart-shaped scale, spoon with heart, star burst, toilet-paper roll; bottom row bell, cupid's bow, candle, angel. First-run Japanese Angels used the classic P1 icon art. The international Angel uses a toilet roll for the toilet icon, and the late-run JP Angel uses "a butt with wings". [FAN][FW] HIGH

### 3.3 Selection behaviour

- **From idle, nothing is lit.** One press of A lights Feed, the next lights Light, and so on. Every care macro in the real-ROM bots starts from "no selection" and presses A *n* times to reach icon *n*: Feed = 1, Light = 2, Game = 3, Medicine = 4, Duck = 5, Meter = 6, Discipline = 7. [FW-obs] HIGH
- **C clears the selection** back to "no icon lit". The report quoted "The 'C' button lets you deselect all function icons in the main screen" from the official site and FAQ. *Verifier:* the current official FAQ (tamagotchi-official.com/gb/series/original/faq/) does **not** contain this sentence, so the quote's source is unconfirmed. The behaviour itself is confirmed by firmware: C makes the menu routine return with carry set, and the main loop then zeroes the remembered selection 0x0A0. [FW] HIGH; [MAN] attribution unverified
- **The selection survives an action.** After you return from a function, the same icon is still lit, so pressing B again repeats it. The bots give a second dose of medicine just by pressing **B** again after the first dose, without re-selecting the icon. Every bot macro ends with **C, C**: the first C closes any sub-menu and the second clears the icon. [FW-obs] HIGH
- **Wrap-around after Discipline: RESOLVED by firmware.** The main menu is created with maximum cursor 0x076 = 8 once hatched (1 while still an egg). The A handler does `cursor += 1; if cursor >= max then cursor = 0`. So the 8th press of A goes from Discipline (7) to **0 = no icon lit**, and the 9th press lights Feed again. Attention (index 8) is unreachable, which is consistent with the TamaTalk thread title "Why won't my P1 let me go to the 8th option". [FW] MEDIUM-HIGH (agg23 disassembly 0x2D1–0x2D8 and 0x51A–0x522). The earlier recommendation to wrap to Feed is **withdrawn**.
- **Idle auto-clear:** any button press reloads the idle counter 0x057 to 10. The 1 Hz clock interrupt decrements it. At 0 the selection is cleared exactly as if C had been pressed, but silently. [FW] MEDIUM-HIGH
- **Rendering:** draw the selected icon dark at full opacity. Draw unselected icons either not at all (faithful) or as a ghost at ~10–20 % (TamaTool's `icon_alpha_off` approach, kinder to new players). Attention is drawn independently of the cursor. [FW] HIGH for the "segment on/off" model

---

## 4. Global button map (state machine)

The table describes the **P1/P2** behaviour. "—" means no documented effect, which in practice usually means the press is ignored, perhaps with a beep.

| Screen / state | A | B | C | A+C | Evidence |
|---|---|---|---|---|---|
| **Egg, clock never set** (fresh batteries or reset) | — | **Opens clock set mode directly** (no A+C needed) | — | — | thaao ("Only B does anything here"); Wiki ("doing the latter is not necessary from a fresh start"); bot macro `["B", 1.5, A×h, B×m, C, B]` [FAN][FW-obs] HIGH |
| **Main screen, no icon lit** | Light icon 1 (Feed) | **Go to clock screen** | — | **Toggle sound** (special beep) | official FAQ; thaao; Wiki; firmware [MAN][FAN][FW] HIGH |
| **Main screen, icon lit** | Next icon; after Discipline → none | **Execute icon** | Clear selection | **Toggles sound too** and clears the selection (the A+C check runs for every main-screen state) | thaao; Wiki; bots; firmware 0x533–0x552 [FW] MEDIUM-HIGH |
| **Main screen, idle 10 s** | — | — | — | — | selection auto-clears (0x057) [FW] MEDIUM-HIGH |
| **Clock screen (running)** | — | Back to main screen | — | **Enter set mode** ("SET" shown) | official FAQ; thaao; mimitchi q16; firmware 0x2B1–0x2B7 HIGH. No timeout. Leaves by itself when the egg hatches |
| **Clock set mode** | Hour +1 (wraps through AM/PM); **auto-repeats when held** | Minute +1; **auto-repeats when held** | **Confirm**: clock restarts and the display **returns to the clock screen** (press B to leave) | — | official FAQ ("Press A to set the hour, B to set the minute, and C to confirm"); firmware 0x553–0x590 HIGH. Entering set mode also **zeroes the seconds** |
| **Food sub-menu** | Move cursor Meal ↔ Snack | Feed the selected item | Back to main (icon stays lit) | — | thaao; firmware HIGH. Idle 10 s → back to idle with the selection cleared [FW] |
| **Light sub-menu** | Move cursor On ↔ Off | Apply, then back to main (icon stays lit) | Back | — | thaao; firmware HIGH. Idle 10 s → back to idle [FW] |
| **Game: title / "ready" screen** | (start / guess) | (start / guess) | Quit, no effect | — | thaao; Wiki MEDIUM |
| **Game: waiting for a guess (P1)** | Guess **left** | Guess **right** | **Quit**: no weight change, no heart | — | official site; thaao; mimitchi HIGH |
| **Game: waiting for a guess (P2)** | Guess **lower** | Guess **higher** | Quit | — | thaao; mimitchi; Wiki HIGH |
| **Game: cheer/groan animation** | Skip | Skip | Quit | — | thaao ("A or B also skips the cheer or groan animation") MEDIUM |
| **Game: results screen** | — | — | Exit (if pressed during results) | — | **RESOLVED (firmware):** after the results, weight and Happy are applied. Then, unless C was latched or an event is pending, the code jumps straight back to the game entry and a **new game starts automatically**, matching thaao and the bots. A new game whose first guess is not made within ~15 s exits with no effect [FW] MEDIUM-HIGH |
| **Game: waiting for a guess, idle 15 s** | — | — | — | — | the game quits with no weight or heart change (0x057 = 0xF) [FW] MEDIUM-HIGH |
| **Meter pages** | Next page | Next page | Exit to main | — | thaao ("A or B to page through … C cancels"); bots page with B; firmware 0x814–0x835 HIGH. **After page 4 it wraps to page 1**. Idle **15 s** → exit to main [FW] |
| **Eating / medicine / flush / scold animation** | — | Skip (reported for eating) | — | — | tamavault ("Press B during an eating or game animation to skip it"), replica-era source MEDIUM-LOW |
| **Pet asleep** | Icons can be selected | Execute: **Light and Meter work**. **Feed, Game, Medicine, Flush and Scold do nothing** (no animation, back to the main screen) | Clear | Sound toggle | firmware: each of those five handlers starts by testing the sleep flag 0x04A and returns at once. Light and Meter have no such test [FW] MEDIUM-HIGH |
| **Death screen** | — | ignored | **Toggle the final-age display** (press again to return) | **New egg; clock kept** | official FAQ (A+C) HIGH; **RESOLVED (firmware 0x39E–0x3CF, 0x200–0x216):** only C (bit 0) is tested, and only the age (0x054/0x055) is drawn, not the weight. The Wiki is right, thaao's "B (age and weight)" is wrong for P1 [FW] MEDIUM-HIGH |

### 4.1 Interrupting events

If the pet **poops, gets sick, calls for attention, or falls asleep** during the game, the game does not resume after the results screen. The game ends and the event is shown. [FAN] MEDIUM (Wiki P1 page; the same rule is described for Morino).

The firmware's main loop is driven by timer flags set by interrupts (per rhubarbtart: "Timer interrupts set flags the main loop checks"). Events can therefore fire while a menu is open. The safest re-implementation queues the event, finishes the current short animation, and then returns to the main screen to show the event. [FW][SPEC] MEDIUM

### 4.2 Menu timeouts (CORRECTED: they exist in the P1 firmware)

No fan source documents these. They come from the verifier's reading of the P1 disassembly (agg23 `tama.asm`), and nobody has yet run them on hardware. [FW] MEDIUM-HIGH:

| Screen | Idle timeout | What happens | Firmware |
|---|---|---|---|
| Main screen with an icon lit | **10 s** | Selection cleared (no sound) | menu created with 0x077 = 0xA (0x51A); the generic menu routine reports a timeout when 0x057 reaches 0 (0x2E5–0x2ED) |
| Food sub-menu, Light sub-menu | **10 s** | Back to the main screen with the selection cleared (C instead keeps the icon lit) | b = 0xA passed to the sub-menu routine (0x71A, 0xAC8) |
| Meter | **15 s** | Back to the main screen | 0x057 = 0xF (0x820) |
| Game, waiting for a guess | **15 s per round** | Game abandoned, no weight or heart change | 0x057 = 0xF (0x665) |
| Clock screen, clock-set mode | none | — | no 0x057 test in those loops |

- **0x057** is decremented once per second by the **1 Hz clock-timer interrupt** (0x12F–0x132), and every button press reloads it. The actual timeout is therefore N−1 to N seconds.
- The same 1 Hz counter times the **care animations**: refusal, medicine, scold, the cheer or groan after a game round, and eating all load 5 → about **4–5 s** each (0x8A8–0x8B0).
- **0x02E** is set to 1 by the clock interrupt each second while the clock is valid. It is set to 0xF after a minute press in set mode. The clock screen redraws when it is non-zero. In effect it is a **"redraw the clock" flag**, which answers the earlier open question. [FW] MEDIUM
- The real-ROM bots still clean up explicitly with **C, C**. They act well inside the 10 s window, so they never observe the timeout. [FW-obs]
- The **Morino** uses the same variable, 0x057 (starts at 0xA = 10 s), for its zoom-out screensaver (rhubarbtart Morino notes; Wiki "idle for ten seconds"). [FW][FAN] HIGH
- The **"power-saving" LCD dim ~5 s after the last sound** (fan report, Wiki) is a separate effect. It ends on the next sound and stays dimmed permanently if muted. [FAN] MEDIUM (see report 01 §7.4)
- **Recommendation:** in faithful mode implement the 10 s / 15 s timeouts above.

---

## 5. Screens and care actions in detail

### 5.1 Idle / main screen

- **Matrix:** 32×16 monochrome dots. Most characters are drawn in a **16×16** cell. Babytchi is a small blob of ~~about 8×8~~ **6 × 6 dots (8 × 3 squash frame)**, Marutchi about 10 × 8–9, the egg 10 × 11 (gap-fill #2, ROM render; 05 §A7.2). The pet wanders horizontally across the matrix, flipping left/right, with simple 2-frame walk and idle poses. [FW] HIGH for the matrix size; MEDIUM for the walking behaviour (TamaTool screenshot shows Babytchi mid-screen; universal fan description)
- **The right-hand 8-pixel column is a "status strip"** that the bots read at fixed 8×8 cells: [FW-obs] HIGH
  - **Top-right 8×8:** the sickness **skull** while sick, the **"Z"/"zzz"** while asleep, or the **second poop** when there are two.
  - **Bottom-right 8×8:** the **first poop**.
  - The bots note that a second poop can **hide the skull** ("heal after double poop that may hide it"), so the skull and poop share the top-right cell. Poop "traditionally always appears on the right side of the screen". Up to **4** poops can accumulate (thaao). Where poops 3–4 are drawn is not documented; presumably the strip extends leftwards. [FAN][SPEC]
- **Lights off while awake:** the whole matrix is dark (all pixels on). The pet, poop and skull cannot be seen. Wiki: "Turning off the lights while the Tamagotchi is awake … will make it impossible for the user to see if the Tamagotchi has made a poo or gotten sick." The bots detect this as "all pixels set" and turn the light back on. [FW-obs][FAN] HIGH
- **Asleep, lights off:** the screen is dark with an **inverted (light-on-dark) "Z"** visible, around columns 16–23 of the top half. [FW-obs] MEDIUM
- **Asleep, lights on:** the sleeping pet is shown with an animated "Z" in the top-right cell, and the Attention icon lights (§5.10). [FW-obs][FAN] HIGH
- **Sound:** the idle screen is silent. Fans describe a very faint periodic "heartbeat" tick on early models, which mute does not affect. It is probably a buzzer/LCD artefact; optional. [FAN] LOW

### 5.2 Clock screen and setting the time

- **Enter:** press B with no icon lit. **Leave:** press B again. [MAN][FAN] HIGH
- **Display:** hours:minutes in 12-hour form with an **AM/PM indicator**. The bot detects the clock screen by a 4-pixel-tall "M" glyph at the bottom-left of the matrix (rows 12–15, columns 2–9), i.e. the "AM/PM" letters. [FW-obs] MEDIUM. Whether seconds are shown is not documented. LOW
- **Set mode:** on the clock screen press **A+C** and the word **"SET"** appears below the clock (mimitchi q16; tamavault says the digits blink). **A** advances the hour (past 11 it flips AM↔PM), **B** advances the minute, and **C** confirms and restarts the clock. [MAN][FAN] HIGH
- **Fresh start:** the clock starts at **12:00 AM** (hour index 0). The bots set the time by pressing A *H* times (24-hour H) and B *M* times from the initial value. Then they press C, then B to return to the egg, then wait **310 s** for the egg to hatch: 5 min plus margin. [FW-obs] MEDIUM-HIGH. The firmware stores the hour being set as hex at 0x014/0x015 and the minutes as decimal at 0x012/0x013, and 0x03C flags "clock valid". [FW] HIGH. *CORRECTED:* rhubarbtart's guess that 0x03F means "C pressed to finish setting" does not match the code. 0x03F is the **auto-repeat enable mask**: it is set to 6 (A|B) on entering set mode and cleared to 0 when C confirms (agg23 disassembly 0x566, 0x587, 0x19B). [FW] MEDIUM-HIGH
- **After C**, the firmware validates the hour. If it is valid it sets 0x03C and **returns to the clock screen**, which is why the bots press B afterwards. On a fresh unit, reset waits in a loop for **B only** and then jumps straight into set mode (0x97F–0x98A). [FW] HIGH
- **Pause:** while in set mode the pet "will not age, lose hearts, poop etc." This is the well-known pause trick. [FAN] HIGH. Firmware: entering set mode clears 0x03C. The 1 Hz interrupt then skips the seconds/minute processing that drives every pet timer, and the seconds are reset to 00 (0x562–0x565). [FW] HIGH. Time spent in set mode is lost game time (report 01).
- **CORRECTED: holding A or B in set mode auto-repeats.** The first repeat comes after ≈0.44 s and then about every 0.22 s (programmable-timer ticks at ≈36.6 Hz, mask 0x03F = A|B). The bots simply press once per increment. [FW] MEDIUM (rates derived from timer settings, not measured)

### 5.3 Feed (Meal / Snack)

**Sub-menu layout.**
- **P1 English:** the words **"MEAL"** (top) and **"SNACK"** (bottom), with an arrow cursor at the left. The bots look for the arrow in the **top-left 8×8 cell** to tell that the cursor is on Meal.
- **P1 Japanese:** ごはん / おかし.
- **P2 English:** **pictures** of the foods instead of words: a hamburger and a slice of cake.
- **P2 Japanese:** onigiri (rice ball) for Meal, cake for Snack.

[FW-obs][FAN] HIGH (mimitchi q2: "P1 … 'Meal' and 'Snack' words; P2 … shows the food itself"; Wiki)

**Foods (sprites).** P1 JP meal = bowl of rice; P1 EN meal = **slice of bread**; P1 snack = **wrapped candy** (all regions). P2 meal = onigiri (JP) or hamburger (EN); P2 snack = slice of cake. [FAN] HIGH

**Cursor memory.** When the menu opens, the cursor sits on the **last item fed**. The firmware sets 0x073 after a snack, and 0x078 holds the cursor's initial value. The cursor wraps: it increments and resets to 0 when it reaches the maximum in 0x076, which is 2 for a two-item menu. [FW] HIGH. The bots confirm it: they first open the menu just to read where the arrow is, then press A once if it is on Snack before feeding a meal. [FW-obs] HIGH

**Effects.**

| Item | Hungry | Happy | Weight | Refusal | Evidence |
|---|---|---|---|---|---|
| **Meal** | +1 heart (max 4) | 0 | **+1** (oz P1 EN / g JP / lb P2 EN) | **Refused when Hungry is full** (0x040 = 0xF). Also refused while misbehaving (0x209 ≠ 0) and while sick (0x048 bit 3). The refusal plays animation 6 for ~5 s | thaao; Wiki; mimitchi; firmware 0x722–0x738 [FAN][FW] HIGH |
| **Snack** | 0 | +1 heart (max 4) | **+2** | **CORRECTED: never refused, not even while sick or misbehaving.** The snack path has no sick, scold or full test. While sick it only skips the sickness-timer adjustment. **Gap-fill #3 (ROM executed): that adjustment is −1 on the natural-sickness countdown 0x20D per snack (pc 0xCC8). A snack that reaches 0 makes the pet sick at once.** This is the firmware basis of the wiki's "−1 minute per snack" (03 §6.2) [FW] HIGH. This matches thaao P2: "Tamagotchi will not refuse to eat snacks for any reason". The Wiki's "refuse to eat food" when sick applies to meals only | firmware 0x739–0x748 [FW] MEDIUM-HIGH; thaao [FAN] |

- **Weight is capped at 99.** *Reworded:* the firmware adds 1 or 2 in BCD (0x046/0x047). On decimal overflow it saturates at **99**, and then clamps to the character's own min/max weight (0x23C–0x23F; e.g. Babytchi min = max = 5, everyone else max 99). The same clamp applies to the game's −1. [FW] HIGH (agg23 disassembly 0x756–0x760, 0x6B6–0x6BE; rhubarbtart `stats.txt`)
- **Feed while asleep** does nothing: the menu does not open (0x710–0x711). [FW] MEDIUM-HIGH
- **The eating animation** shows the food item beside the pet, shrinking as it is eaten. The **number of bites is per character**: **4 bites** for Babytchi, Marutchi, Kuchitamatchi and Nyorotchi; **2 bites** for Tamatchi and the other adults (RAM 0x248: 1 → 2 bites, 0 → 4 bites). [FW] MEDIUM-HIGH (rhubarbtart `stats.txt`, `tama_notes.txt`). One owner describes "food is eaten over 3 frames", which matches a 2-bite animation (full, bitten, more bitten, gone). [FAN] LOW
- **Timing:** the bots wait **6 s** after each B before feeding again, during which the eating animation plays and the sub-menu comes back. After eating, **the sub-menu is shown again with the cursor still on the item**, so repeated B presses keep feeding. [FW-obs] MEDIUM-HIGH
- **Refusal animation:** the firmware plays **one shared refusal animation (animation id 6)** for a refused meal, a refused game and medicine when not sick. It lasts about **5 s** (1 Hz counter loaded with 5). Fans describe it as the pet shaking its head "no"; the frames themselves were not inspected here. [FW] MEDIUM for the shared ~5 s animation; [FAN/SPEC] LOW for the head-shake look.
- **Eating animation length:** like other care animations, eating loads the 1 Hz counter with 5, so it takes **about 4–5 s**. That fits the bots' 6 s wait. Afterwards the food menu reopens on the same item. [FW] MEDIUM
- **Overfeeding snacks.** On the 1996/97 originals, too many snacks shorten the time to sickness. The Wiki's hidden comment says it "reduces the time it takes for it to get sick by 1 minute". Snacks **cannot kill a child or teen unless it is already sick**, and overfeeding is the only way to kill the baby. The 2017+ replicas are harsher. [FAN] MEDIUM (see report 02/03)

### 5.4 Light (On / Off)

- The sub-menu shows **"ON"** (top) and **"OFF"** (bottom), with an arrow cursor; in Japanese, おん / おふ. **A** moves, **B** applies, **C** cancels. [FAN] HIGH (thaao)
- **The cursor starts on the current state.** The firmware notes say 0x078 holds "the light setting you want for lights" and the cursor maximum (0x076) is 2. The bots use **one identical macro** to turn lights both off (pet asleep) and back on (dark while awake): **A, A, B, A, B**, i.e. select Light, open it, move once, apply. That only works if the cursor opens on the current state and wraps. [FW][FW-obs] HIGH. Verifier: the code computes the initial cursor as `(0x04B & 1) XOR 1`, so it opens on ON when the lights are on and on OFF when they are off. Choosing OFF also sets 0x205 = 0xF, which clears the sleep call (0xABE–0xAD9). Light has **no sleep test**, so it works while asleep.
- **Lights off while asleep** clears the sleep call; the Attention icon goes out. Turning them off **before** the pet sleeps does not prevent the call ("You cannot turn it off early"). [FAN] HIGH
- **The lights come back on automatically** when the pet wakes, without a call. [FAN] HIGH
- **Lights off while awake** has no health effect but hides the screen (§5.1). [FAN] HIGH. (On the Angel, darkening an awake pet causes sickness.)

### 5.5 Game (Play)

Rules and firmware details are in §6. The UI flow is: select the bat-and-ball icon, press B, and an intro screen with the game-start jingle plays (the bots wait **5 s**). Then come **5 rounds**: each is a guess input, then the pet's reaction and a cheer or groan with a short jingle (the bots wait **8 s** per round). Then a **results screen** (bots wait **8 s**). Then either a new game or an exit. [FW-obs] MEDIUM for the timings, which are upper bounds.

- **The game is refused** when the pet is **sick** or **misbehaving** (discipline call): "Refusing to play while misbehaving counts as misbehaving". Firmware (0x624–0x62C) plays the same refusal animation, id 6, as a refused meal, for ~5 s. [FAN][FW] HIGH (refusal) / MEDIUM (animation identity)
- **There is no game while asleep.** Firmware: the Game handler tests the sleep flag first and silently returns to the main screen. [FW] MEDIUM-HIGH

### 5.6 Medicine

- **Effect:** each use is **one dose**. The pet is cured when the dose count reaches the character's **"shots to get well"** value, stored per character at 0x23B. Babytchi's value is 0xC, which gives 2 shots. [FW] MEDIUM-HIGH (rhubarbtart `stats.txt`)

| Character (P1) | Shots to cure | Bites per meal |
|---|---|---|
| Babytchi | 2 | 4 |
| Marutchi | 2 | 4 |
| Tamatchi | 2 | 2 |
| Kuchitamatchi | 2 | 4 |
| Mametchi / Bill | **1** | 2 |
| Ginjirotchi | **1** | 2 |
| Maskutchi | **1** | 2 |
| Kuchipatchi | 2 | 2 |
| Nyorotchi | **3** | 4 |
| Tarakotchi | 2 | 2 |

  P2 characters presumably share the slot values of their P1 counterparts (same engine, see report 02). [SPEC] MEDIUM.
  Fan sources only say "one or two doses" (Wiki) or "sometimes twice" (tamavault). Nyorotchi's 3 comes from firmware only. [FAN] consistent.
- **Flow:** select the syringe (the 4th A press) and press B. A syringe/needle animation approaches the pet, and the screen returns to the main screen with the Medicine icon **still selected**. The bots press B again for the second dose, waiting **6 s** per dose. [FW-obs] HIGH for the flow, MEDIUM for the timing.
- **The skull disappears** once the cure is complete. [FAN] HIGH
- **Using medicine when not sick** plays the shared **refusal animation** (id 6, ~5 s) and changes nothing. **While asleep** the Medicine icon does nothing. When sick, each dose plays animation 8 (~5 s) and adds the per-character value at 0x23B to the dose nibble at 0x048. When bit 3 clears, the pet is cured and the sickness timer is reloaded from 0x238–0x23A (0x600–0x61D). [FW] MEDIUM-HIGH. The dose counts in the table agree with rhubarbtart's `getNumberShots()`, which assumes sickness starts at 0x048 = 0xF.
- **Icon art differences:** syringe on all JP units and the English P1; **bottle + spoon on the English P2 (1997)**; syringe on all 2017+ replicas. [FAN] HIGH (Wiki; mimitchi q2)
- **Sickness itself makes no call.** No Attention icon or beep: "The Tamagotchi will not call for attention when it poops, nor if it gets ill." A slow cure is **not** a care mistake, but prolonged illness can kill. [FAN] HIGH

### 5.7 Bathroom (Duck / Flush)

- **One press of B washes away all poop at once**, ~~up to 4~~ up to 8 on the P1 ROM (gap-fill #2, executed; 05 §A7.3; the 8th poop makes the pet sick). [FAN] HIGH (thaao P1/P2). Firmware: it sets the poop count 0x04D to 0. [FW]
- **CORRECTED, with no poop present:** the firmware **still plays the wipe animation**, then sees 0x04D = 0 and returns. Nothing changes and there is no happy pose. With poop present, the wipe is followed by animation 7 (the happy/cheer pose used for a won round) for ~5 s. **While asleep the Flush icon does nothing.** (0xD7E–0xD93) [FW] MEDIUM-HIGH
- **Animation:** a **"large flush animation"** sweeps the screen and clears the droppings (jennystroom.nl). Firmware: a wave pattern is wiped across the matrix in steps (routine 0xAF0), followed by the ~5 s happy pose. *Gap-fill precision:* the pattern is 6 **columns** × 8 rows (subroutine 0xD94), written into the off-screen half of the frame buffer. 0xAF0 then scrolls the buffer read offset 2 px per frame for 16 frames, so the scene slides out as the wave band slides in. The happy pose plays only when the poop count was non-zero (see 05 §A8). That explains why the bots allow **8 s**, the longest wait of any care action. [FAN][FW][FW-obs] MEDIUM. Replicas animate it faster ("noticeable when … clearing poo from the screen"). [FAN] MEDIUM
- **Poop makes no call;** the player must notice it. [FAN] HIGH
- The flush and the Meter remain usable while the pet is sick (Wiki "Sickness"). [FAN] MEDIUM; firmware agrees: neither handler tests the sick flag. [FW]

### 5.8 Meter (Status / "Check meter")

| Page | Content (P1/P2) | Notes | Evidence |
|---|---|---|---|
| 1 | **Age and weight.** Age in "years" (1 year = 1 day; +1 at each wake-up), with an **"yr"** suffix on English units (the bot detects "yr") and **才** on Japanese units. Weight in **oz** (P1 English), **g** (Japanese), **lb** (P2 English: RESOLVED by gap-fill. mimitchi.com's 1997-era Q&A contrasts the two in one answer (P1 game: "the Tama will lose 1 oz"; P2 game: "the Tama will loose 1 lb", https://mimitchi.com/html/q2.htm), and the Wiki and rory agree. thaao's P2 guide only says "two oz/g" in a sentence copied word for word from its P1 guide (http://thaao.net/tama/p2/?p=guide), so it is not independent evidence for P2) [FAN] MEDIUM-HIGH | Max 99 | Wiki; thaao; mimitchi; bot [FAN][FW-obs] HIGH |
| 2 | **Discipline** (しつけ): a horizontal bar of **4 segments** = 0/25/50/75/100 % | +25 % per correct scold | thaao; Wiki [FAN] HIGH |
| 3 | **Hungry** (おなか): **4 hearts**, filled = black, empty = white outline. The label "Hungry" is drawn in the top half and the hearts in the bottom 8 rows, each heart in an 8×8 cell (4 × 8 = 32 px) | | bot (`nb_hearts` reads 4 × 8×8 cells in rows 8–15) [FW-obs] HIGH |
| 4 | **Happy** (ごきげん): 4 hearts, same layout | | same HIGH |

- **Navigation:** **B** (or A) moves to the next page and **C** exits. The bots open the Meter with A×6 then B (page 1) and press B for pages 2, 3 and 4, waiting **2 s** per page. [FAN][FW-obs] HIGH. **RESOLVED:** after page 4, A or B **wraps to page 1**. The page counter at 0x080 runs 0..3 and is reset at 4. The meter exits on C or after **15 s idle**. The firmware page order is confirmed: page 1 = age 0x054/0x055 + weight 0x046/0x047; page 2 = discipline bar from 0x043; page 3 = 0x040 hunger; page 4 = 0x041 happy. Hearts are drawn as `full = 4 if value == 0xF else (value+1) >> 2`. The Meter works while asleep (no sleep test). (0x814–0x894) [FW] MEDIUM-HIGH
- **Hidden values** (care mistakes, discipline mistakes, sickness counter) are never shown. [FAN] HIGH
- The **Yasashii** shows the pages in a different order (age/weight, hunger, happiness, discipline). The **Angel** shows Age + Angel Power (AP; "TP" in Japanese), Deeds, Hungry, Effort. [FAN] HIGH

### 5.9 Discipline (Scold)

- **When it applies:** the pet calls (Attention lit) **although Hungry > 0 and Happy > 0** and it is awake. While misbehaving it **refuses meals and games**, for up to about 15 min (thaao). [FAN] HIGH
- **Correct use:** select the shouting-face icon (7th A press) and press B. A scold animation plays, the bots wait **6 s**, and a "special sound effect" plays. Discipline rises by **+25 %** and the Attention icon turns off. [FAN][FW-obs] HIGH. Owner description of the animation: "A shouting Pac-Man/Tamagotchi" figure, mirroring the icon art. [FAN] LOW-MEDIUM
- **Scolding with no misbehaviour has no effect** on P1/P2. No Happy heart is lost, unlike many later models and the Angel's Praise. [FAN] HIGH (thaao; Wiki). Firmware (0xADA–0xAEF): when 0x209 = 0 it skips straight to the scold **animation** (id 8, ~5 s) **without** the scold sound and with no stat change. When 0x209 ≠ 0 it clears 0x209 and adds 4 to discipline 0x043 (0→4→8→C→saturates at F = 100 %), plays sound 0xF0, then the same animation. While asleep the Scold icon does nothing. [FW] MEDIUM-HIGH
- **A missed discipline call is not a care mistake** on the originals, but it is a **discipline mistake** (counter 0x051), which steers evolution. [FW][FAN] HIGH
- **Number of calls:** an original unit makes only as many calls as needed to fill the bar from its current level, e.g. 4 for Marutchi starting at 0 % (**gap-fill #2, ROM executed:** 4 when the Babytchi was fed, because the discipline gate 0x214 carries 2 over from the baby stage; only 3 if the baby was never fed, 0x214 = 0; see 03 §7.3 and 02 §4.3). Adults that start at 100 % (Mametchi, Kuchipatchi) never call. Calls are spaced by the "countdown to discipline": every **6** (child/teen) or **7** (some adults) Hungry/Happy heart decrements. [FW][FAN] MEDIUM-HIGH (rhubarbtart `stats.txt` "Base Countdown to Discipline: 6/7 hungry/happy heart decrements"; Wiki)

### 5.10 Attention icon and calls

| Call reason | How to answer | Care mistake if missed? | Evidence |
|---|---|---|---|
| Hungry = 0 | Feed a Meal | **Yes** | thaao; Wiki [FAN] HIGH |
| Happy = 0 | Snack or a won game | **Yes** | same HIGH |
| Fell asleep (bedtime call) | Light → Off **while asleep** (an OFF before bedtime does not count) | **Yes**, at most 1 per bedtime, **64 min** after falling asleep | gap-fill #3, ROM executed: counter 0x204–205 zeroed at bedtime, +1/min, CM at 0x40; OFF sets 0x205 = F; ON does not re-arm [FW] HIGH |
| Misbehaving | Scold | **No** (discipline mistake instead; on the 2018 replica it does count against you) | thaao [FAN] HIGH |
| Poop | — (no call) | n/a | HIGH |
| Sick | — (no call) | n/a | HIGH |

- **Window:** the icon stays lit for **14 minutes** (firmware: 0x208 counts 1 → 0xF once per awake minute, then the mistake is booked and the icon goes out; fans say "15 minutes", counting inclusively) or until the need is met. The window is frozen while the pet sleeps. A meal/snack/won game clears the call only once **both** meters are non-zero. [FW] HIGH (gap-fill, 03 §9.4). **Lights (CORRECTED by gap-fill #3):** the bedtime lights call has a separate **64-minute** window, measured by running the P1 ROM (Marutchi asleep 20:00:01, CM at 21:04:01; 03 §9.2). The fans' "15 minutes" is wrong for that call. ~~The Angel is documented with 15 min~~: no Angel source gives 15 min. The Angel firmware notes describe the same counter, care mistake "when it hits 4 (= 60 minutes)", i.e. 0x40 = 64 min [FW] MEDIUM. Empty-heart calls: [FW] HIGH (14 min).
- **Firmware:** 0x205 < 4 → Attention icon on. 0x208 = "called because a heart is empty". 0x209 = "needs to be scolded". [FW] MEDIUM
- **Beep:** when a call starts, the unit plays an **alarm beep pattern** unless muted. With sound off the icon still lights. [FAN] HIGH. ~~Whether the beep **repeats** during the 15-min window is **not documented** for P1.~~ **RESOLVED (gap-fill #3, ROM executed):** the call motif (2731 Hz 53 ms / 2341 Hz 219 ms, ×9, ≈ 4.9 s) plays **once** per call event, and the rest of the window is silent. A new motif plays only when a new call event is raised. For the newborn that happens every 3–4 min (each heart-timer expiry while the meter is empty), which explains rory's "beeps non-stop". Muted (0x07B = 0): fully silent, icon still lights. See 01 §7.2a. [FW] HIGH
- **On death while calling**, the icon stays lit on the death screen until a new egg appears. [FAN] MEDIUM
- **Re-lighting during sustained neglect (CORRECTED by gap-fill firmware trace):** an unanswered need **does re-light the icon**. Every later expiry of the heart timer while that meter is still 0 raises the empty-heart call again (event handler 0x31C writes 0x208 ← 1 unconditionally), so a neglected pet collects one care mistake per interval per empty meter (merged when the two meters' events fall < 15 min apart). On old adults whose heart-loss interval drops to ≤ 14 min, each new drop restarts the window before it can complete, so no further care mistakes accrue. This is the "oldie strat". Full trace and numbers in 03 §9.4. [FW] HIGH (the earlier "does not re-light" wording was wrong)

### 5.11 Sleep

- When bedtime arrives (per character, e.g. Marutchi 20:00, Maskutchi 23:00), the pet lies down, "Z"s appear, and the Attention icon lights if the lights are on. [FAN][FW] HIGH
- **The pet cannot be woken** except by setting the clock to an awake hour. [FAN] HIGH (thaao)
- **Icon use while asleep (RESOLVED by firmware):** **Light** and **Meter** work. **Feed, Game, Medicine, Flush and Scold** each test the sleep flag (0x04A bit 3) first and silently return to the main screen. There is no refusal animation and the icon stays lit. [FW] MEDIUM-HIGH
- The baby, Babytchi, has no fixed bedtime but takes a **nap** (5 minutes per firmware 0x215) after about 40 minutes of life (0x216/0x217 initialised to 40). [FW] MEDIUM (see report 02)

### 5.12 Death screen

- **JP:** ghost (Obaketchi) beside a gravestone. **EN P1:** an angel flying among stars. **EN P2:** a UFO in space. Before dying, the pet cries with long beeps. A well-raised adult first plays an egg-laying animation; the egg disappears. [FAN] HIGH (Wiki; thaao)
- **Buttons:** B is ignored for the clock ("The B button cannot be pushed to view the clock", Wiki). **Show final age: C (RESOLVED).** The death loop only tests C (bit 0). C draws the final **age** (0x054/0x055) and a second C returns to the death picture; **no weight** is drawn. thaao's "B (age and weight)" is therefore wrong for P1. The bots also detect the death screen partly via a "yr" glyph in the bottom-right cell. **A+C** (held value = 5) saves the clock (0x010–0x015), re-initialises RAM and restores the clock, giving a new egg that hatches after 5 min (0x200–0x216). [MAN][FAN][FW] HIGH for A+C; MEDIUM-HIGH for C

### 5.13 Egg

- The egg wobbles with a 2-frame animation. The bots detect it from 2 frames sampled 0.25 s apart. On a fresh start only **B** works (it opens clock-set). The egg hatches **5 minutes** after the clock is set (counter 0x07C = 5, decremented per minute). [FW][FW-obs][FAN] HIGH
- **Egg designs:** the regional P1 and P2 eggs (JP/EN) have distinct patterns; the bot keeps separate templates for "western P1", "western P2", "japanese P1" and "japanese P2". Rory: P2 English egg = checkered; JP P2 series 1 = solid black; series 2 = swirly/spotted. [FW-obs][FAN] MEDIUM

---

## 6. Minigames

### 6.1 P1: "Left or Right" (official name: "Character Game")

#### 6.1.1 Rules

| Item | Value | Evidence |
|---|---|---|
| Rounds per game | **5** | official site text ("guess 5 times which way the character will turn"); thaao; Wiki; mimitchi HIGH |
| Inputs | **A = left, B = right**. C = quit | official site ("Press (A) to guess left and press (B) to guess right"); thaao; mimitchi q2 ("far left button … left, middle … right") HIGH. *buy-tamagotchis.com says A/C, which is wrong (LOW).* |
| What the player predicts | which way the pet will **turn/look** after the guess | all sources HIGH |
| Win condition | **≥ 3 correct of 5** ("3 v 2 and up") | thaao; Wiki; mimitchi; jennystroom HIGH |
| Reward on win | **+1 Happy heart** | thaao; Wiki; mimitchi HIGH |
| Reward for a 5/5 perfect game | **No extra heart on P1.** Firmware: the end-of-game code only tests `score >= 3` and calls the +1 Happy routine once (0x6AD–0x6B4). Later models (Angel, Mothra, Morino) give +2, and rory claims +2 for a P2 perfect game (unverified; P2 ROM not examined) | P1: [FW] MEDIUM-HIGH; P2: LOW |
| Weight | **−1 per completed game, win or lose**, not below the character's minimum weight ("costs 1 oz *if the Tama is above minimum weight*") | thaao; mimitchi; Wiki HIGH |
| Quit mid-game (C) | **No weight change, no heart**, even when already ≥3 wins | thaao; firmware: C and the 15 s idle timeout both jump to the exit path 0x6C5, which bypasses the weight and Happy code [FAN][FW] HIGH |
| Effect on discipline / care | None. Playing does not affect discipline. Refusing because of misbehaviour = misbehaviour | thaao; tamavault HIGH |
| Interruptions | If the pet poops, falls sick, calls or falls asleep during play, the game does not continue after the results screen | Wiki MEDIUM |

#### 6.1.2 Screen flow and animations (described, not copied)

1. **Intro.** The game-start jingle plays, about **≤5 s** (bot wait). Replicas play a faster start jingle. [FAN][FW-obs] MEDIUM
2. **Ready.** The pet faces the player (front pose) and waits for A or B. [FAN] MEDIUM
3. **Input → delay → turn.** After the press, the pet **turns its head/body to the left or right**. For most characters this happens almost immediately. For some adults (Kuchipatchi, Maskutchi) there is a noticeable delay, "several seconds" per the Wiki. [FAN][FW] MEDIUM-HIGH
4. **Reaction.** On a match, a cheer pose with a happy jingle; on a mismatch, a "groan"/sad pose with a sad jingle. A or B skips the reaction (thaao). The bots allow **≤8 s** for input + turn + reaction. [FAN][FW-obs] MEDIUM
5. **Results.** After round 5 a results screen shows the tally, which mimitchi writes as "3 v 2": player points vs pet points. The win or lose fanfare plays, and Happy and weight are applied. The bots allow **≤8 s**. [FAN][FW-obs] MEDIUM; the exact layout of the tally is not documented (LOW)
6. **Next game:** see §6.1.6.

#### 6.1.3 Firmware mechanics (P1 ROM disassembly)

From rhubarbtart's annotated disassembly notes [FW] (single reverse-engineer, cross-checked in MAME by that author). The RAM map is confirmed by agg23's independent disassembly (game code at 0x624–0x6C7). **The outcome direction in the notes is DISPUTED, see below.**

| RAM | Meaning |
|---|---|
| 0x080 | Input delay for this round, loaded from 0x246 (if this round will be **won**) or 0x247 (if it will be **lost**) |
| 0x081 | Player input for the round |
| 0x082 | Rounds remaining |
| 0x083 | Current score (player wins) |
| 0x084 | **Pre-decided outcome of this round:** 8 = win, 0 = lose |
| 0x05A | 4-bit counter incremented on **every programmable-timer interrupt**, wrapping F→0. This is the game's **random source** |
| 0x245 | Per-character win threshold |
| 0x246 / 0x247 | Per-character input delay (loop iterations) on a winning / losing round |

**Algorithm.** The outcome is decided **before the turn is shown**. The firmware adds `M[0x05A] + M[0x245] + 1`. **DISPUTED: which way the carry goes.**
- *rhubarbtart (`tama_notes.txt`):* "if the value causes the carry flag to be set, you will lose (and also M[0x247] is loaded)".
- *Verifier reading of the code (agg23 `tama.asm`; opcode semantics checked against tamalib `cpu.c`):* at 0x64F–0x65F the round preloads 0x080 ← M[0x246] (win delay) and 0x084 ← 8 (win). It calls the subroutine at 0x900, which does `CP A,0; JP Z,ret; LD X,0x5A; SET F,1 (C←1); ADC MX,A; RET`. The caller then does **`JP C, 0x660`, which skips the code that sets 0x084 ← 0 and loads M[0x247]**. Later, 0x084 ≠ 0 increments the player's score 0x083, and `score >= 3` gives +1 Happy. So **carry = the player wins the round**. The ADC also writes the sum back into 0x05A, and the decimal flag is clear at this point.

Either way, the pet then turns **toward the player's guess on a win and away from it on a loss**: the code XORs the outcome with the "A pressed" bit to choose the facing. Left versus right carries no information. [FW] HIGH for the mechanism, MEDIUM for the direction

**Per-character parameters (0x245 threshold, 0x246 win delay, 0x247 loss delay):**

| Character(s) | Threshold t | Delay (win) | Delay (loss) | Per-round player win chance per `stats.txt` (16−t)/16 | **Per verifier's code reading (t+1)/16** |
|---|---|---|---|---|---|
| All except below (Babytchi, Marutchi, Tamatchi, Kuchitamatchi, Mametchi/Bill, Ginjirotchi, Nyorotchi, Tarakotchi) | 8 | 1 | 1 | 50.0 % (8/16) | **56.25 %** (9/16) |
| **Maskutchi** | 0xB (11) | 3 | 2 | 31.25 % (5/16) | **75.0 %** (12/16) |
| **Kuchipatchi** | 5 | 3 | 4 | 68.75 % (11/16) | **37.5 %** (6/16) |

The thresholds and delays (8,1,1 / B,3,2 / 5,3,4) are confirmed verbatim in `tama_notes.txt` and `stats.txt`. `stats.txt` is generated by rhubarbtart's `rip.py`, which hard-codes `(16-x)/16`, so its percentages are a formula rather than an independent measurement.

#### 6.1.4 Arithmetic and game-win odds (RESOLVED: (t+1)/16)

Three candidate formulas exist. (a) `stats.txt` prints (16−t)/16. (b) rhubarbtart's prose rule, taken literally (carry = loss), gives (15−t)/16. (c) The verifier's reading of the actual branch (carry = win) gives **(t+1)/16**. Formulas (a)/(b) and (c) disagree on whether Kuchipatchi or Maskutchi is the easier character. Probabilities for a whole game (≥3 of 5, binomial):

| Character | (a) p | P(win game) | P(5/5) | (b) p | P(win game) | (c) p | **P(win game)** | P(5/5) |
|---|---|---|---|---|---|---|---|---|
| Typical (t=8) | 0.5000 | 0.500 | 0.031 | 0.4375 | 0.384 | 0.5625 | **0.616** | 0.056 |
| Maskutchi (t=11) | 0.3125 | 0.180 | 0.003 | 0.2500 | 0.104 | 0.7500 | **0.896** | 0.237 |
| Kuchipatchi (t=5) | 0.6875 | 0.820 | 0.154 | 0.6250 | 0.725 | 0.3750 | **0.275** | 0.007 |

[FW + computation] **HIGH for (c)** after an independent gap-fill re-read (see below); originally MEDIUM. The community claim that "Kuchipatchi has a slightly higher chance … Maskutchi slightly lower" (rhubarbtart log, repeated on the Wiki character pages) comes from the same single source, so it is not independent confirmation. **Recommendation:** keep the threshold and the formula as data. Default to (c) (t+1)/16 with carry = player win, because it follows the instruction-level branch, **but** flag it as the top item to verify by running the real ROM in tamalib/MAME and logging 0x05A, 0x084 and 0x083 over many rounds.

**Gap-fill confirmation (static, second independent reading).** The end-of-game code at 0x69E–0x6B5 copies 0x083 into the score-digit slot 0x098 and writes 5 − 0x083 into 0x09C, so 0x083 is unambiguously one side's round count; it then tests `0x083 ≥ 3` (CP MX,3; JP C → loss path 0x6B5) and on success calls the heart routine at 0xCE5 with X = 0x041 (`M[0x041] += 4`, capped at 0xF: +1 Happy heart) and plays animation 7 (happy). Because 0x083 only increments when the 0x900 add carried, **carry = player round win, p = (t+1)/16: 56.25 % typical, 75 % Maskutchi (easiest), 37.5 % Kuchipatchi (hardest)**. Formulas (a) and (b) are superseded; files 02, 03 and 06 were updated to match. [FW] HIGH. (A dynamic tamalib run was attempted by the gap-fill agent but not performed: running the ROM image was blocked in that session, so this remains a static code reading.) Source: https://github.com/agg23/tamagotchi-disassembled (`tama.asm`).

**Dynamic confirmation (gap-fill #2, P1 ROM executed headless in tamalib).** The ROM was rebuilt from the opcode column of agg23's `tama.asm` (all 6,144 words present) and run in an unmodified tamalib core. A bot played complete Left-or-Right games, guessing A or B at random; note that **C quits the game**, and only A or B are accepted as guesses (mask 6 at 0x677). For each round it logged 0x05A and A (= 0x245) on entry to 0x904, then 0x084 at 0x660 and the score 0x083. The 0x245–0x247 triplet was written per test, and every game was forked from the same hatched-Babytchi snapshot.
- **Carry direction (settled):** over ≈ 30,000 logged rounds (≈ 10,000 per character, thresholds 8, B and 5), `M[0x05A] + t + 1 ≥ 16` ⇔ 0x084 = 8 ⇔ score + 1, with **0 violations**. **Carry = player wins the round.** [FW] HIGH (executed)
- **0x05A is NOT a uniform roll.** Everything in the main loop is quantised to frame boundaries derived from the same 32.768 kHz oscillator as the 36.6 Hz programmable timer, and the ADC writes `r + t + 1` back into 0x05A. The decision value is therefore strongly correlated with the previous round and with how many loop iterations the player waited. Round 1 showed whole gaps: values 5–9 never occurred at a fixed menu pace. Measured per-round player win rates under four human-timing models (press delay uniform 0.05–2 s, uniform 0.3–6 s, exponential mean 1.2 s, and a steady ≈ 0.8 ± 0.1 s presser):

  | t (character) | (t+1)/16 if uniform | Measured per round (4 timing models) | Measured whole-game win (≥ 3 of 5) |
  |---|---|---|---|
  | 8 (most characters) | 56.25 % | 54.1 / 49.4 / 50.7 / 59.8 % | 57 / 48 / 53 / 71 % |
  | B (Maskutchi) | 75 % | 63.2 / 65.6 / 64.0 / 52.5 % | 73 / 78 / 76 / 46 % |
  | 5 (Kuchipatchi) | 37.5 % | 29.1 / 29.0 / 25.0 / 20.7 % | 16 / 14 / 8.5 / 2 % |

  The **ordering Maskutchi easiest, Kuchipatchi hardest holds** in every model except the metronomic presser, who loses Maskutchi's edge. The real odds run a few points (t=8) to about 10 points (t=B, t=5) **below** the uniform-roll (t+1)/16. **Recommendation:** to be exact, emulate the coupling: keep a 4-bit counter that advances at 36.6 Hz of real time between rounds, add t+1 into it at each decision, and use the carry. A uniform `nextInt(16)` is an acceptable approximation, with odds slightly too generous. [FW] HIGH for the mechanism, MEDIUM for the numbers (they depend on the human timing model)
- **Delay iteration measured:** one pass of the guess loop (label_200, 0x667–0x67C) takes **10,200–11,300 ticks of 32,768 Hz ≈ 0.31–0.35 s (≈ 0.33 s, about 12 programmable-timer ticks)**. 0x080 is decremented once per pass starting with the pass that latches the press, so the turn/result appears about **(d − 1) × 0.33 s** after the press is seen. That is ≈ 0 s for t=8 characters, ≈ 0.66 s (win) / 0.33 s (loss) for Maskutchi, and ≈ 0.66 s (win) / 1.0 s (loss) for Kuchipatchi. Kuchipatchi's slower reveal on a loss is a real tell. [FW] HIGH (executed)

**Randomness.** 0x05A advances with the programmable timer at ≈36.6 Hz (256 Hz clock, reload 7). Each decision also adds t+1 into it. The outcome therefore depends on the exact timing of the player's previous press to within ~27 ms, and a uniform 0–15 roll per round is a faithful-enough model. [FW][SPEC] MEDIUM. **Corrected by gap-fill #2 (executed, above):** it is not uniform. A uniform roll over-states the odds by about 2–12 points.

**Delay units.** The delays are "iterations" of the game loop, not seconds. ~~The Wiki's "several second delay" for certain adults suggests each iteration is on the order of 1 s. **Model:** delay_ms ≈ iterations × ~500–1000 ms, to be measured.~~ **Measured (gap-fill #2): one iteration ≈ 0.33 s; the reveal comes (d − 1) × 0.33 s after the press.** [FW] HIGH. The delay also differs between a win (3) and a loss (4) for Kuchipatchi, so an attentive player could in principle "read" the outcome from the delay. That is a faithful quirk worth keeping.

#### 6.1.5 Effect on stats (summary)

```
on game completed (5 rounds played):
    weight = max(weight - 1, character.minWeight)
    if score >= 3: happy = min(happy + 1, 4)
on C pressed mid-game: no effect
```
[FAN] HIGH. Weight and Happy are applied once per game, not per round.

#### 6.1.6 Replay behaviour (conflict)

- Wiki: "Once five rounds are played, it will show a results screen … If the user presses A or B after the results screen, a new game will start."
- thaao: "The game restarts after each completed round set, so C is the only way to stop."
- The bots: after the results wait they do **not** press anything before the next game's intro (pygotchi: `8 # final score`, then `5 # intro of the next match`). That supports **automatic restart**, or a restart triggered by the next guess press. [FW-obs] MEDIUM
- **Firmware (RESOLVED):** after the results animation, the code applies Happy and weight. If C was latched it exits. Otherwise it calls the pending-event check, and if no event is pending it jumps back to the game entry (0x6BF–0x6C4 → 0x626). The entry re-tests sick and misbehaving, so a new game **starts automatically**. thaao and the bots are right; the Wiki's "press A or B" is just the first guess of the new game. A pending event (poop, sickness, call, sleep) ends the loop instead, which confirms the Wiki's interruption rule. [FW] MEDIUM-HIGH

**Recommendation:** after the results screen, start a new game automatically. Exit on C, on a pending event, or after 15 s with no guess. Each completed game applies its weight and heart independently.

### 6.2 P2: "Higher or Lower" (the "Number Game")

| Item | Value | Evidence |
|---|---|---|
| Display | A number **1–9** shown by the pet. The bot reads it from the top-left 8×8 cell. Rory describes "your number" on the left and the pet's on the right | Wiki; rory; bot `read_number` [FAN][FW-obs] HIGH |
| Inputs | **A = lower, B = higher** (the next number vs the shown one). C = quit | thaao; mimitchi q2 ("a '9' means press far-left … a '1' means press middle"); Wiki HIGH |
| Range | never above 9 or below 1 | Wiki MEDIUM-HIGH |
| Start number | **5** at the start of each life. **The second (revealed) number becomes the shown number of the next round and of later games**. Replicas instead draw a fresh number each round | "Starts with 5 in its lifespan": **Wiki only**. thaao confirms the carry-over ("the next number to appear will be the last number compared in the previous round") but does not mention 5. MEDIUM |
| Ties | "Matching numbers win the round automatically" | thaao MEDIUM (single source) |
| Rounds / win | **5 rounds, ≥3 correct = win** | thaao; mimitchi; rory HIGH |
| Reward | **+1 Happy heart** on a win (thaao, mimitchi). Rory claims **5/5 = +2 hearts** | conflict: +1 HIGH; perfect +2 LOW |
| Weight | **−1 per completed game** (lb on English P2), win or lose, not below minimum | thaao; mimitchi; rory HIGH |
| Quit (C) | no weight change, no heart | thaao HIGH |
| Strategy | If shown 1–4, pick higher; if 6–9, pick lower; 5 is a coin flip. The bots use this rule | thaao; bot `choose_move` HIGH |

- **Underlying RNG:** not reverse-engineered. The P2 runs on the same engine with the same per-slot data. Whether the P1 threshold byte biases the P2 draw (e.g. for Zuccitchi or Hashizoutchi) is **unknown**. [SPEC] LOW. tamaR notes its P2 emulation lacks "the number game", so the open-source bots have not exercised it in depth.
- **Animation:** the pet "thinks", the second number is revealed, and the cheer or groan follows as on P1. [FAN] MEDIUM

### 6.3 Other 1990s Bandai variants (brief)

| Model (year) | Game | Rules | Reward | Evidence |
|---|---|---|---|---|
| **Tamagotchi Angel** (JP Aug 1997, NA 1998) | **Shooting Star** | Stars fly in from the right and the Angel must **jump over** them. thaao: B jumps; Wiki: A or B. 5 rounds; ≤2 misses = win | Win: +1 **Effort** heart; **perfect: +2**. Lose (≥3 misses): none | Wiki; thaao [FAN] HIGH |
| **Mothra Tamagotchi** (1997) | **Gokigen Up** | 4 holes; move the arrow with A, pick with B; 5 rounds; find Mothra ≥3 times | 3–4 finds: Happy +1, weight −1; **5 finds: Happy +2, weight −2** | Wiki [FAN] MEDIUM |
| **Osutchi / Mesutchi** (1997) | **Flag** | The pet alternates a white flag (left) and a black flag (right) **every 0.5 s**. Press A while white or B while black is raised. 5 turns, ≥3 = win | +1; **no perfect bonus** | Wiki [FAN] MEDIUM. Also has **10 icons** (TMP, Breed) |
| **Mori de Hakken! (Morino)** (1997) | **Hat / leaf** | A leaf is hidden under one of **4 hats**; A moves, B picks; **4 rounds, ≥2 = win** | +1 Happy; perfect (4/4) +2; weight −1 per game | Wiki; firmware 0x084 "starts at 4", 0x085 wins [FAN][FW] HIGH |
| **Tamagotchi Ocean / Umino** (1997) | **Treasure chest** | Pick 1 of 2 chests with A/B; 5 guesses, ≥3 = win. An **octopus** may appear and squirt ink, ending the game, dirtying the water and **emptying all Happy hearts** | +1 | Wiki [FAN] MEDIUM |
| **Yasashii Tamagotchi** | **Matching boxes** | The pet opens a box showing a snack; the player opens 1 of 3 others; 5 rounds, ≥3 matches; each round has a **50 % chance**. If the last box shows cake, heart and poop timers advance 1 min | +1 | Wiki [FAN] MEDIUM |
| **Debirutchi (Devilgotchi)** | **Star drop** | The devil moves along the bottom; A/B drop stars; catch 4 | +2 Friendship; all missed: DP +5 | Wiki [FAN] MEDIUM |
| *Game Boy Tamagotchi (1997)*, not a keychain | "Smile Game" (look left/right; 3 of 5) plus Study and Sports games | — | Fun meter | Game Boy manual summary [MAN] MEDIUM |

Pattern: almost every 1990s keychain game is a **5-round binary or n-ary guess with a ≥3 win threshold**, each completed game **costs 1 weight**, and **C quits** without effect. Later models add a +2 perfect bonus.

---

## 7. Button chords, secret combos and system functions

| Combo / action | Where | Effect | Evidence |
|---|---|---|---|
| **A+C** | Main screen, no icon lit | **Toggle sound on/off**, confirmed by a unique beep. Does not work while dead or mid-animation (pooping, dying). Calls still light the Attention icon when muted | official FAQ ("To turn sound on or off, hold C and press A"); Wiki; thaao [MAN][FAN] HIGH |
| *A+C → "sound menu" (On/Off list)* | — | Rory's P2 guide describes a menu with "On" (top) and "Off" (bottom). Probably a **2017+ replica** behaviour or a misremembering | rory [FAN] LOW |
| **A+C** | Clock screen | Enter time-set mode ("SET") = **pause** | official FAQ; mimitchi q16 HIGH |
| **A+C** | Death screen | New egg, clock kept, hatches in 5 min | official FAQ HIGH |
| **B** | Fresh egg (clock unset) | Straight into clock-set | thaao; bot HIGH |
| **Reset** (pin) | anytime | Full reset: new egg, clock unset. "You can reset your Tamagotchi as many times as you wish" | Wiki; mimitchi q16 HIGH |
| **Hold A + press Reset, then B, C, A (then B)** | power-up | **Factory test screen.** CONFIRMED by the P1 firmware (0x231–0x292). At reset the ROM reads port K0, and if **only A** is held (raw value 3, active-low) it enters the test. (1) All pixels and all 8 icons on, wait for **B**. (2) Checkerboard pattern, wait for **C**. (3) Inverse checkerboard, wait for **A**. (4) A one-pixel frame/border pattern, wait for **B**. Then the normal fresh-start flow: wait for B → clock set. Since reset clears RAM, the pet is gone anyway | mimitchi q16 [FAN]; agg23 disassembly [FW] HIGH |
| *Hold A+B+C + press Reset* | power-up | Variant test sequence: A = top half, B = bottom half, C = "ROM testing…", which **wipes the device**. **Does not apply to the 1996/97 P1 ROM:** with A+B+C held the raw K0 value is 0, not 3, so the ROM boots normally. Presumably a 2017+ replica feature | tamavault [FAN] REFUTED for P1 original |
| Power-up display test | every reset | The firmware lights the whole display briefly on reset before the egg | report 01; Angel notes "goes through the display test" [FW] MEDIUM |
| **Angel only:** hold A at power-on, and be muted at hatch | power-up | Forces the "good teen" growth chart (firmware flag 0x263) | rhubarbtart `angel_notes.rtf` [FW] MEDIUM |
| Twins via button combo | — | **Rumour; false.** Bandai said they "didn't program Tamagotchi to make twins" | mimitchi q16 HIGH |

---

## 8. How often the pet wants interaction

The pet asks for interaction only through the call reasons in §5.10. Everything else (poop, sickness) must be noticed by the player. The rhythm comes from **per-minute countdowns that run only while the pet is awake**. Report 01 covers the engine and report 02 the full tables. Base values per `stats.txt` [FW] MEDIUM:

| Character | Awake (h) | Lose 1 Hungry heart every | Lose 1 Happy heart every | Hours from 4 → 0 hearts (Hungry / Happy) | Discipline call cadence |
|---|---|---|---|---|---|
| Babytchi | (naps) | 3 min | 4 min | 0.2 / 0.27 | none |
| Marutchi | 09–20 | 50 min | 60 min | 3.3 / 4.0 | every 6 heart drops, until the bar is full |
| Tamatchi / Kuchitamatchi | 09–21 | 75 | 85 | 5.0 / 5.7 | every 6 drops |
| Mametchi / Bill | 09–22 | 81 | 91 | 5.4 / 6.1 | none (starts at 100 %) |
| Ginjirotchi | 09–22 | 81 | 91 | 5.4 / 6.1 | every 7 drops |
| Maskutchi | 11–23 | 55 | 65 | 3.7 / 4.3 | every 7 drops |
| Kuchipatchi | 09–22 | 60 | 70 | 4.0 / 4.7 | none (starts at 100 %) |
| Nyorotchi | 09–22 | 60 | 70 | 4.0 / 4.7 | every 7 drops |
| Tarakotchi | 10–22 | 45 | 50 | 3.0 / 3.3 | every 7 drops |

What this means in practice:

- **A diligent player** who tops the hearts up every few hours **never sees a hunger or happy call**. The calls appear only when a meter hits 0.
- **A neglected adult** calls about every 3–6 awake hours per meter.
- **The baby stage** (~1 h) is intense: a heart is lost every 3–4 min. [FW] HIGH
- **Old adults** speed up after each age-related sickness. The Wiki says the P1 cap is 6 (hungry) / 7 (happy) minutes, and jennystroom says 7 / 9. Replicas cap at 16. *Corrected per `stats.txt` vectors (12 steps each):* the final values are Mametchi/Ginjirotchi **5 / 6**, Maskutchi **4 / 4**, Kuchipatchi and Nyorotchi **4 / 5**, Tarakotchi **3 / 3** minutes per heart. ~~So the floor is **3–6 min**, not "5–7".~~ **CORRECTED (gap-fill #2, ROM executed):** the 12-entry vectors are only `rip.py`'s print length. The reduction x − ⌊x/4⌋ is applied at every wake-up with no stop, so every character reaches **3 / 3 min** (Mametchi needs 15 old-age wake-ups to get there). The Wiki's 6/7 is Mametchi's 11th step. [FW] HIGH
- **Poop:** about every **3 h** (180 min) for child and older, 25 min after a baby poop per the firmware notes. The baby poops at about 15 and 40–45 min. [FW][FAN] MEDIUM-HIGH
- **Sleep call:** once per night at bedtime, with a **64-min** window for the lights (gap-fill #3, ROM executed; not 15). HIGH
- **Discipline calls:** few per stage, just enough to fill the bar (e.g. 4 for Marutchi from 0 % after a fed baby, 3 after an unfed one, as measured on the ROM by gap-fill #2; 2 for a teen starting at 50 %). They come at intervals of 6–7 heart decrements, so roughly every 5–9 awake hours. [FW][FAN] MEDIUM
- **Answering a call** means using the correct icon within the window: about **15 minutes** (fan consensus) or about **14 minutes** (firmware reading).

So the original is **timer-based**: minute countdowns gated by awake time. It is **not** count- or random-event based, except for the game RNG and some sickness and discipline modulation. [FW] HIGH

---

## 9. Timing reference (for animation/UX pacing)

Upper bounds used by bots driving the **real P1 ROM** at 1× speed, from pygotchi `care_p1p2.py` and tamaR `actions.R`; the two repos are by the same author. These are safe waits, not measured animation lengths. [FW-obs] MEDIUM. *Verifier:* the press timing (click held 0.1 s, then a 0.4 s wait) is confirmed in `care_p1p2.py`. The firmware times most care animations with the 1 Hz counter loaded with 5, so ≈4–5 s each. The flush adds a wipe before its 5 s pose. Meter page waits in the bot are 2 s, not 1–2 s.

| Action | Button sequence (from no selection) | Wait after the action |
|---|---|---|
| Set clock from egg | B, (1.5 s), A×hour, B×minute, C, B | 310 s until hatch |
| Leave clock screen | B | 5 s |
| Open the food menu to read the cursor | A, B | 1 s |
| Feed (each item) | B (in the sub-menu) | **6 s** |
| Lights toggle | A, A, B, A, B | — then C, C, 2 s |
| Game start | A, A, A, B | **5 s** intro |
| Each game round | A or B | **8 s** (turn + reaction) |
| Game results | — | **8 s** |
| Medicine (per dose) | A×4, B (then B again for dose 2) | **6 s** per dose |
| Flush | A×5, B | **8 s** |
| Meter pages | A×6, B, B, B, B | **1–2 s** per page |
| Scold | A×7, B | **6 s** |
| Exit anything | C, C | 2 s |
| Inter-press gap | — | 0.4 s (press held 0.1 s) |

For the Kotlin app, firmware-informed defaults are: eating, medicine dose, scold, refusal and the game-round cheer or groan ≈ **4.5 s** each (5 ticks of a 1 Hz countdown, so 4–5 s depending on phase); flush = wipe + 4.5 s happy pose; game round = input + per-character delay + 4.5 s reaction. The bite count changes the frames shown, not necessarily the total time (unverified). Measure them in tamalib/MAME with the real ROM before finalising. [FW] MEDIUM / [SPEC]

---

## 10. Version differences relevant to the UI

| Aspect | P1 JP (1996) | P1 EN (1997) | P2 JP (1997) | P2 EN (1997) | 2017+ replicas |
|---|---|---|---|---|---|
| Medicine icon | syringe | syringe | syringe | **bottle + spoon** | syringe everywhere |
| Food menu | ごはん / おかし (text) | MEAL / SNACK (text) | text, JP | **pictures** (burger / cake) | as original region |
| Meal / snack sprite | rice bowl / candy | bread / candy | onigiri / cake | hamburger / cake | — |
| Weight unit | g | **oz** | g | **lb** (Wiki, mimitchi, rory; thaao's "oz/g" is template text; resolved) | — |
| Game | Left or Right | Left or Right | Higher or Lower | Higher or Lower | Same games. P2 replica: new number each round. Faster start jingle |
| Death screen | ghost + grave | angel among stars | ghost + grave | **UFO** in space | — |
| Discipline calls | only enough to fill the bar | same | same | same | more calls; missed ones count |
| Animation speed | baseline | baseline | baseline | baseline | "quicker and smoother" (game transition, flush) |
| Low battery screen | none | none | none | none | battery-with-X screen |
| Background card | blue/pink checkerboard, yellow icon bands | same | yellow/blue ripple, pink icon bands with stars | same | same |

Sources: Wiki P1/P2 page; mimitchi q2; thaao; report 01. [FAN] HIGH unless marked.

---

## 11. Implementation notes for the Kotlin re-implementation

1. **Input model.** Use three logical buttons with *edge-triggered* presses, plus chord detection: A and C both down within about 100 ms = chord. Latch presses that arrive during non-interruptible animations and either drop them or use them to skip, per §4.
2. **UI state machine** (sealed class): `Egg(clockUnset)`, `Main(selectedIcon: Int?)`, `Clock`, `ClockSet(field)`, `FoodMenu(cursor)`, `LightMenu(cursor)`, `Game(phase, round, score, shownNumber?)`, `Meter(page)`, `Anim(kind, returnTo)`, `Dead(showAge)`. Events from the simulation (poop, sick, call, sleep, evolve, death) are queued and shown when the UI returns to `Main`, or they abort the game per §4.1.
3. **Icon bar.** Keep `IntArray(8)` / `BooleanArray(8)` for segment state. The cursor (0..6 or null) drives which of icons 0–6 is lit. A from Discipline goes to null, and 10 s idle sets it to null. Icon 7 = `attentionActive`. Render unlit icons invisible in faithful mode.
4. **Cursor memory.** `FoodMenu` opens on `lastFed` (meal/snack). `LightMenu` opens on the current light state. Both wrap with A.
5. **Game.** For each round: `roll = rng.nextInt(16)`. Then `win = roll + threshold + 1 >= 16`, i.e. p = (t+1)/16 (confirmed by the code reading in §6.1.4; the old `roll < 16 - threshold` from `stats.txt` is superseded). Then wait `delayIterations[win]` ticks and turn the pet toward the guess if `win`, away otherwise. Abort with no effect after 15 s without a guess. Apply weight −1 (clamped at the minimum) and Happy +1 if `score >= 3` only when 5 rounds complete. On P2, draw the next number uniformly from 1–9; a tie is a win; carry the number over. Keep the thresholds per character as data.
6. **Meter.** 4 pages, B/A to advance, C to exit. Page 1 is age + weight with the region unit (oz for the EN P1 default).
7. **Do not copy sprites.** Draw original pixel art in a 32×16 grid that matches the descriptions here: 16×16 pets, 8×8 status-strip glyphs on the right, 8×8 hearts in 4 cells on the bottom half for the meters, and so on.

---

## Sources

- **Gap-fill #2 measurements (Dec 2026):** the P1 ROM was rebuilt from the opcode column of agg23's `tama.asm` (https://github.com/agg23/tamagotchi-disassembled; all 6,144 words present) and run headless in jcrona's tamalib (https://github.com/jcrona/tamalib) through a Python/ctypes harness with RAM read/write, button injection and fork-based snapshots. These runs produced the game-RNG statistics, delay-iteration timing, discipline-call counts, old-age floor, death timers, poop threshold and screen coordinates cited as "gap-fill #2". No ROM bytes or bitmaps are reproduced here.

Firmware / emulator / code:
- MAME `tamag1.cpp` (icon order comment, input ports). The cited master URL https://github.com/mamedev/mame/blob/master/src/mame/bandai/tamag1.cpp now **404s**; the comment is only in older revisions (local copy reviewed; see also commit b205a9f in report 01). The current driver is https://github.com/mamedev/mame/blob/master/src/mame/handheld/hh_e0c6200.cpp (`tama`, `tamag2`, `tamaang` with "Vibration Sensor" on K03, `tamamot`)
- agg23 P1 ROM disassembly (`tama.asm`, "Useful Addresses.md"), used by the verifier for the menu, timeout, game, death-screen and factory-test findings: https://github.com/agg23/tamagotchi-disassembled
- rhubarbtart P1 ROM notes: https://rhubarbtart.neocities.org/file/tama_notes.txt , character stats: https://rhubarbtart.neocities.org/file/stats.txt , hacking log: https://rhubarbtart.neocities.org/p1hackinglog.html , Angel notes: https://rhubarbtart.neocities.org/file/angel%20notes.rtf , Morino notes: https://rhubarbtart.neocities.org/file/morino%20notes.rtf , Umino notes: https://rhubarbtart.neocities.org/file/umino%20notes.rtf , index: https://rhubarbtart.neocities.org/tamamisc.html
- jcrona/tamalib (button lines, icon API): https://github.com/jcrona/tamalib
- jcrona/tamatool (icon sheets `res/p1-icons.png`, `p2-icons.png`, `angel-icons.png`; icon grid rendering in `src/tamatool.c`; screenshot): https://github.com/jcrona/tamatool
- Almarch/pygotchi `pygotchi/care_p1p2.py` (real-ROM automatic care: button macros, waits, screen-region checks): https://github.com/Almarch/pygotchi
- Almarch/tamaR `R/actions.R`, `R/care_step.R`, README: https://github.com/Almarch/tamaR

Official:
- Tamagotchi official FAQ (Original series): https://tamagotchi-official.com/gb/series/original/faq/
- Official site "Character Game" text (as quoted in search results for the former tamagotchi.com instructions page): https://tamagotchi.com/?p=5111 (now redirects; quote not retrievable directly; **unverified**)
- Note: the official FAQ above is for the 2017+ "Tamagotchi Original" re-release ("make a new Egg or UFO appear"). It confirms the A+C sound toggle, clock set (A hour / B minute / C confirm) and A+C new egg. It does **not** contain the "C button lets you deselect all function icons" sentence quoted in §3.3.
- Game Boy Tamagotchi manual summary (Smile Game): https://manuals.plus/m/82f68f1be22398afd5d394987dd192e435441e2c5ce45df77425316e825e3e37

Fan references:
- Tamagotchi Wiki, "Tamagotchi (1996 Pet)" (Design, Functions, Game, Attention, Sound, Rerelease differences), via the MediaWiki API: https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)
- Tamagotchi Wiki pages: Health meter https://tamagotchi.fandom.com/wiki/Health_meter ; Training https://tamagotchi.fandom.com/wiki/Training ; Sickness https://tamagotchi.fandom.com/wiki/Sickness ; Meal https://tamagotchi.fandom.com/wiki/Meal ; Snack https://tamagotchi.fandom.com/wiki/Snack ; Poo https://tamagotchi.fandom.com/wiki/Poo ; Care https://tamagotchi.fandom.com/wiki/Care ; Death https://tamagotchi.fandom.com/wiki/Death ; Tamagotchi Angel https://tamagotchi.fandom.com/wiki/Tamagotchi_Angel ; Mori de Hakken! https://tamagotchi.fandom.com/wiki/Mori_de_Hakken!_Tamagotchi ; Osutchi and Mesutchi https://tamagotchi.fandom.com/wiki/Tamagotchi_Osutchi_and_Mesutchi ; Mothra Tamagotchi https://tamagotchi.fandom.com/wiki/Mothra_Tamagotchi ; Tamagotchi Ocean https://tamagotchi.fandom.com/wiki/Tamagotchi_Ocean ; Yasashii Tamagotchi https://tamagotchi.fandom.com/wiki/Yasashii_Tamagotchi ; Debirutchi no Tamagotchi https://tamagotchi.fandom.com/wiki/Debirutchi_no_Tamagotchi
- thaao.net P1 guide: http://thaao.net/tama/p1/?p=guide and https://thaao.net/tama/p1/ ; P2 guide: http://thaao.net/tama/p2/?p=guide ; Angel guide: http://thaao.net/tama/angel/?p=guide
- mimitchi.com: P1/P2 overview https://www.mimitchi.com/html/q2.htm ; rumours/test screen/pause https://mimitchi.com/html/q16.htm ; intro https://www.mimitchi.com/html/tamainfo.htm
- rory's P2 guide: https://rorystamalog.blogspot.com/p/tamagotchi-p2-guide.html
- Owner write-up (original 1997 unit): https://jennystroom.nl/powerup/2020/06/20/tamagotchi-gen1-virtual-pet/
- tamavault (replica-oriented): https://tamavault.com/devices/original-gen1/care-and-discipline/
- buy-tamagotchis.com P1/P2 guide (low reliability; A/C game mapping contradicted): https://buy-tamagotchis.com/tamagotchi-p1-p2-guide/
- TamaTalk thread title (body not retrievable, Cloudflare): https://www.tamatalk.com/threads/why-wont-my-p1-let-me-go-to-the-8th-option.198162/

---

## Open questions / uncertainties

1. ~~**Cursor wrap after Discipline.**~~ **Resolved (firmware, static reading):** wraps to "no selection".
2. ~~**Menu or screen timeouts.**~~ **Resolved (firmware, static reading):** 10 s for the main icon selection and the Food/Light menus; 15 s for the Meter and for each game guess; none for the clock. 0x02E is a once-per-second "redraw clock" flag. Still to measure on a real unit or emulator.
3. ~~**Death screen age display: B or C?**~~ **Resolved (firmware):** C toggles the age (no weight); B is ignored.
4. ~~**Game replay.**~~ **Resolved (firmware):** a new game starts automatically unless C was pressed or an event is pending.
5. **Perfect-game bonus.** P1: none (firmware). P2: rory claims +2 for a 5/5. Still unverified because the P2 ROM was not examined.
6. ~~**P1 game RNG.**~~ **Resolved (firmware, static reading, two independent passes):** carry = **player win**, p = (t+1)/16 (56.25 / 75 / 37.5 %); 0x083 is the player's round count and is the value tested ≥ 3 for the happy heart. The `stats.txt` (16−t)/16 values (50 / 31.25 / 68.75 %) are superseded. A dynamic tamalib log of 0x05A/0x084/0x083 would still be a nice confirmation.
7. ~~**Real duration of a "delay iteration"** (0x246/0x247). Still open.~~ **RESOLVED (gap-fill #2, ROM executed):** ≈ 0.33 s per iteration (10.2–11.3 k ticks at 32,768 Hz). Care animations themselves are ≈4–5 s (1 Hz counter = 5).
8. **P2 number-game RNG** and whether the per-character threshold applies. Not reverse-engineered; tamaR could not emulate the P2 game.
9. ~~**Behaviour while asleep / medicine when not sick.**~~ **Resolved (firmware):** Feed, Game, Medicine, Flush and Scold do nothing while asleep. Medicine when not sick plays the shared refusal animation (id 6). Whether that animation looks like a head-shake is still unconfirmed.
10. ~~**Attention beep repetition**~~ **RESOLVED (gap-fill #3):** once per call event (9-fold motif); no periodic repeat (01 §7.2a).
11. ~~**Lights care-mistake window.**~~ **RESOLVED (gap-fill #3):** 64 min, measured with the ROM running (03 §9.2).
12. ~~**Weight unit on the English P2.**~~ **Resolved: lb** (gap-fill). mimitchi.com's 1997-era Q&A contrasts the two in one answer (P1 game: "the Tama will lose 1 oz"; P2 game: "the Tama will loose 1 lb", https://mimitchi.com/html/q2.htm), and the Wiki and rory agree. thaao's P2 guide only says "two oz/g" in a sentence copied word for word from its P1 guide (http://thaao.net/tama/p2/?p=guide), so it is not independent evidence for P2. Still unchecked against a photo of the P2 meter or the P2 ROM glyph tiles.
13. ~~**Exact layouts** of the results tally ("3 v 2"), the clock screen (seconds shown?), the discipline bar, and the status labels on English units.~~ **Mostly RESOLVED (gap-fill #2, ROM executed; 05 §A7.3):** the clock shows seconds (small digits, top right). The discipline bar is a rounded frame x 1–31, rows 8–14. The labels read Discipline / Hungry / Happy with yr/oz units. Still open: the game's end tally.
14. ~~**Factory test sequence**~~ **Resolved (firmware):** hold only A + reset, then B, C, A, B (mimitchi). A+B+C does not trigger it on the P1 ROM.
15. **Sound-toggle UI.** P1 firmware: a direct toggle of flag 0x07B with a sound (0x97), and no menu. It also works with an icon lit, which clears the selection. Rory's On/Off menu is most likely a replica behaviour (P2 ROM not checked).
16. **New (verifier):** all firmware-derived statements added in this verification come from **static reading** of a community disassembly (agg23) of the P1 ROM. None was executed. P2/Angel behaviour is assumed similar only where stated.

---

## Verification log

Adversarial verification on 2026-12-15. Method: I re-read the cited sources (MAME driver local copy plus current master, rhubarbtart `tama_notes.txt` / `stats.txt` / `rip.py` / Morino and Angel notes, pygotchi `care_p1p2.py`, the thaao P1/P2/Angel guides, Wiki wikitext, the official FAQ, mimitchi q16, tamavault and rory). I also independently read **agg23's P1 ROM disassembly** (`tama.asm`), checking instruction semantics against tamalib `cpu.c`. All firmware conclusions below are static readings; nothing was executed.

| # | Claim | Verdict | Note |
|---|---|---|---|
| 1 | Buttons A=K02, B=K01, C=K00, active-low; K03 unused on P1/P2, Angel sensor | confirmed | MAME `tama` input ports (BUTTON1=K02, BUTTON2=K01, BUTTON3=K00, 0x08 unused). `tamaang` maps K03 to "Vibration Sensor". The cited `src/mame/bandai/tamag1.cpp` URL is 404 on master; the driver moved to `handheld/hh_e0c6200.cpp` |
| 2 | Icon order Food, Light, Game, Medicine / Duck, Meter, Discipline, Attention; Attention not selectable | confirmed | Old MAME comment, plus the ROM dispatch table at 0x700 and the bitmask table at 0x7D8. Attention is OR-ed into 0x2D bit 3 and is unreachable by the cursor |
| 3 | A×N from no selection selects icon N; the selection persists so B repeats; C clears | confirmed | Firmware: the selection is remembered in 0x0A0 and C clears it. The bots press B twice for 2 doses |
| 4 | Wrap after Discipline undocumented | corrected | Firmware: cursor max 8, so the 8th A press returns to **no selection**. The earlier "wrap to Feed" recommendation is withdrawn |
| 5 | B with no icon → clock; A+C → SET; A hour / B minute / C confirm; set mode pauses | confirmed | Official FAQ wording and firmware 0x2B1–0x2B7, 0x553–0x590. Additions: C returns to the clock screen; seconds are zeroed; A/B auto-repeat while held |
| 6 | Fresh egg: B goes straight to set mode; hatch 5 min after setting | confirmed | Firmware reset loop 0x97F–0x98A waits for B only, then jumps to set mode. 0x07C = 5 counts minutes (rhubarbtart). The bot waits 310 s |
| 7 | A+C on main (no icon) toggles sound with a unique beep; icon still lights when muted | confirmed (partly unverifiable) | Toggle confirmed: official FAQ, and firmware xor 0x07B plus sound 0x97. Also works with an icon lit, which clears the selection. "Attention lights when muted" not checked in code |
| 8 | A+C on the death screen → new egg, clock kept | confirmed | Official FAQ, and firmware 0x200–0x216 saves and restores 0x010–0x015 around the RAM re-init |
| 9 | Death screen age: B (thaao) vs C (Wiki) disputed | corrected | Firmware tests only C; C toggles an **age-only** display. The Wiki is right |
| 10 | Meter: 4 pages (age+weight, discipline, hungry, happy); A/B next, C exit | confirmed | Firmware 0x814–0x894. Additions: wraps after page 4; 15 s idle exit; works while asleep |
| 11 | Meal +1 hunger/+1 weight, refused when full; Snack +1 happy/+2 weight, never refused when healthy; weight cap 99 | confirmed, with correction | Firmware also refuses a meal while sick or misbehaving. **Snack is never refused, even when sick**; the report's "refused while sick" was wrong. Weight saturates at 99 in BCD and is then clamped to the per-character min/max |
| 12 | Food cursor opens on the last item (0x073 → 0x078), wraps at 0x076 | confirmed | Firmware 0x712–0x716. 0x075 is the live cursor |
| 13 | Light cursor opens on the current state; one macro toggles both ways | confirmed | Firmware: initial = (0x04B & 1) XOR 1. Bot macro A,A,B,A,B. Upgraded to HIGH |
| 14 | Bites per meal 4 (Babytchi, Marutchi, Kuchitamatchi, Nyorotchi), 2 (others) | confirmed | `stats.txt` (generated from ROM tables by `rip.py`); 0x248 is used in the eat routine at 0x749 |
| 15 | Medicine doses per character (2/2/2/2/1/1/1/2/3/2) | confirmed | `stats.txt` via `getNumberShots()`. The dose arithmetic at 0x600–0x61D is consistent if sickness starts at 0x048 = 0xF |
| 16 | Medicine icon: syringe JP and EN P1; bottle+spoon on EN P2 | confirmed | Wiki wikitext quoted verbatim |
| 17 | Duck clears all poop at once; no call for poop or sickness | confirmed, with correction | Firmware sets 0x04D = 0. Corrected: with no poop the wipe animation still plays; while asleep Flush does nothing. "No call" matches the attention logic (only 0x205/0x208/0x209) |
| 18 | Attention reasons and ~15 min window; ~14 min per firmware notes | unverifiable (window length) | The reasons match firmware icon logic (sleep + 0x205<4; 0x208; 0x209). The 15 vs 14 vs 64 min figures were not re-derived here |
| 19 | Scold +25 %; no effect without misbehaviour; calls every 6/7 heart decrements | confirmed | Firmware: discipline +4/16, saturating; with 0x209 = 0 the animation plays with no sound and no effect. `stats.txt` countdown is 6 (child/teen) and 7 (all adults that have one) |
| 20 | P1 game: 5 rounds, A left / B right, C quits, ≥3 → +1 Happy | confirmed | Firmware: 0x082 = 5, the input mask accepts A/B, C exits, `score >= 3` → Happy +1. Wiki and thaao agree |
| 21 | Weight −1 per completed game (min-clamped); quitting changes nothing | confirmed | Firmware BCD −1 then the per-character clamp; the C or timeout exit bypasses it |
| 22 | Round outcome: M[0x05A] + M[0x245] + 1, carry = loss | **refuted (ROM executed by gap-fill #2: carry = win in ≈30,000 rounds, 0 exceptions)** | The code (0x65A `JP C` skips the loss setup) makes carry = **player win**. Kept as DISPUTED because it contradicts rhubarbtart and has not been run on the ROM |
| 23 | Parameters (8,1,1), (B,3,2), (5,3,4); win chances 50 / 31.25 / 68.75 % | confirmed (parameters) / disputed (chances) | Parameters are verbatim in the notes. The chances come from `rip.py`'s formula (16−x)/16. The verifier's reading gives 56.25 / 75 / 37.5 % |
| 24 | Game-win probabilities 0.50 / 0.18 / 0.82 | disputed | The arithmetic is correct for those inputs (re-computed). Under (t+1)/16 they become 0.616 / 0.896 / 0.275 |
| 25 | P2 Higher/Lower: 1–9, A lower / B higher, starts at 5, carry-over, 5 rounds | confirmed (partly) | thaao confirms the buttons, 1–9, carry-over, tie = win, 5 rounds and ≥3. "Starts at 5" comes from the **Wiki only** (attribution corrected). P2 ROM not examined |
| 26 | No confirmed perfect bonus on P1/P2; rory +2 on P2; Angel/Mothra/Morino +2 | confirmed (P1), unverifiable (P2) | P1 firmware has no perfect bonus. rory's text ("all 5 … fill 2 happy hearts") is quoted correctly but unverified. Angel +2 confirmed by thaao |
| 27 | Angel icon order and Shooting Star game | confirmed | thaao Angel guide: Meter, Feed, Play, Toilet paper, Bell, Bow and arrow, Candle, Attention; B jumps, C quits, ≤2 misses, +1 Effort, +2 perfect |
| 28 | Morino: 4 hats, 4 rounds, ≥2; 0x084 = 4; 10 s screensaver (0x057 = 0xA) | confirmed (firmware notes) | rhubarbtart Morino notes verbatim. Wiki rules not re-fetched |
| 29 | No P1/P2 menu timeout documented; only the ~5 s dim | refuted | The P1 firmware has 10 s (main/sub-menu) and 15 s (meter/game) idle timeouts via 0x057. The dim is a separate fan report |
| 30 | Screen regions read by bots (skull/Z/poop2 top-right 8×8, poop1 bottom-right, hearts 4×8×8 in rows 8–15, dark = all on) | confirmed | pygotchi `top_right` = rows 0–7 × cols 24–31, `bottom_right` = rows 8–15 × cols 24–31, `nb_hearts`, `is_dark` |
| 31 | Factory test: hold A + reset, then B, C, A; tamavault A+B+C variant | confirmed / refuted | Firmware 0x231–0x292: only A held → test; B, C, A, then B to finish. A+B+C does not trigger it on the P1 ROM |
| 32 | Heart-loss base intervals (3/4, 50/60, 75/85, 81/91, 55/65, 60/70, 45/50) | confirmed | `stats.txt` verbatim. "Old adults floor 5–7 min" corrected to 3–6 min from the vectors |
| 33 | Bot press timing 0.1 s hold, 0.4 s gap | confirmed | `care_p1p2.py` (`click(act, .1)`, then `wait = .4`) |
| 34 | 0x03F = "C pressed to finish setting clock" | corrected | 0x03F is the auto-repeat enable mask (6 in set mode, 0 otherwise) |
| 35 | 0x02C/0x02D store the selected icon | corrected | They are display bitmasks. The selection is the index in 0x075/0x0A0 |
| 36 | Official FAQ quote "C button lets you deselect all function icons" | unverifiable | Not present on the current official FAQ page. The behaviour is confirmed by firmware |
| 37 | Feed/Game/Medicine/Scold while asleep undocumented | corrected | Firmware: those plus Flush do nothing while asleep; Light and Meter work |
| 38 | Game restart after results (conflict) | corrected | Firmware: automatic restart unless C was pressed or an event is pending; 15 s guess timeout |
