# 10 — Implementation spec: P1 game design and simulation (reference and starting point)

> **What this is.** A developer-ready specification for re-implementing the gameplay engine of the original 1996/97 Bandai Tamagotchi ("P1", English/World ROM) in the Android/Kotlin app in `/home/user/Retro-tamagochi`. P2 differences are in §11.
>
> **Project direction (2026-12-15).** The app is retro-*inspired*, not a 1:1 port. This spec describes the original as exactly as the evidence allows, and the app's first rules and numbers are seeded from it. After that the project takes creative freedom, so the ground rules in §0 apply to reproducing the original, not to the app. The app's architecture is in `docs/architecture.md`.
>
> **What it is built from.** Research files 01–06 in this folder, including the three gap-fill rounds. Gap-fill #1 read agg23's P1 disassembly statically. Gap-fills #2 and #3 ran a P1 ROM image, rebuilt from that disassembly, headless in tamalib and measured RAM, LCD and buzzer behaviour. The synthesis added no new research; the final adversarial review then re-read a few routines of agg23's disassembly and re-fetched rhubarbtart's `stats.txt` and `tama_notes.txt` to settle open items. Those additions are marked "final review" and listed in the log at the end. Every number points back to the file and section, or the ROM address, that justifies it.
>
> **How to read the confidence tags.**
>
> | Tag | Meaning |
> |---|---|
> | **HIGH (exec)** | Confirmed by running the P1 ROM in an emulator (gap-fill #2 or #3) |
> | **HIGH** | Firmware evidence from two or more independent readings, or firmware plus fan agreement |
> | **MED-HIGH** | Single static firmware reading, or single ROM datamine matching fan data |
> | **MED** | Single good source, or a strong inference |
> | **LOW** | Fan claim only, conflicting sources, or derived |
> | **ASSUMPTION** | Unknown. The value shown is our proposed default. Keep it configurable and mark it in code as non-canonical |
>
> File references look like `03 §9.4`, meaning file `03-stats-needs-and-care-mechanics.md`, section 9.4.

---

## 0. Ground rules for the implementation

These rules apply when reproducing the original's behaviour exactly, for example when seeding the app's first rules or comparing against an emulator. The app itself is free to depart from them (see the project-direction note above).

1. **Port the firmware's state model, not the fan descriptions.** The original is a small set of nibble counters plus a per-minute handler and an event scheduler. If those three pieces are reproduced exactly (§2, §3), almost every quirk falls out by itself: the oldie strat, the 4-vs-3 discipline calls, the silent last heart, the baby call window, sickness carried through evolution. Do not "simplify" these counters into booleans or timestamps.
2. **All gameplay countdowns are relative minute counters, decremented only on awake minute ticks.** Never derive them from absolute timestamps (01 §4.6, §6).
3. **Data-drive everything per character** (§4.3) and per region/version (§11), so P2 tables can be dropped in later.
4. **Separate three clocks:** the game clock (1 Hz seconds → minute ticks), the 36.6 Hz "PT tick" for animation, sound and the game RNG, and the display vsync, used only for analogue LCD effects (§9).
5. **Assets original** (§13 IP note). Mechanics may be adapted freely.

---

## 1. Glossary and identifiers

| Term | Meaning |
|---|---|
| **Awake minute** | A minute-tick that occurs while the pet is awake and the clock is running. The unit of every gameplay countdown |
| **Minute tick (Layer A)** | The per-minute counter update that runs inside the 1 Hz clock interrupt on the original (01 §4.9) |
| **Scheduler pass (Layer B)** | The foreground routine that turns counter states into events, one event per pass, in a fixed priority order (01 §4.9) |
| **Event** | One of: SLEEP(1), CALL_EMPTY(2), CALL_DISCIPLINE(3), POOP(4), EVOLVE(5), DEATH(6). Only one can be pending (single slot) |
| **CM / DM** | Care mistake (RAM 0x042) / discipline mistake (RAM 0x051) |
| **Meter unit** | Hunger and happy are stored as a nibble 0–15. One heart = 4 units, full = 15 |
| **PT tick** | Programmable-timer interrupt period, 7/256 s ≈ 27.34 ms (36.57 Hz) (01 §3.2, HIGH exec) |
| **Slot** | A stage position in the growth tree. The app should use slot IDs internally and attach its own original characters to them (§13) |

**Slot IDs used in this spec** (P1 character in brackets, for traceability only):

| Slot ID | P1 (EN/World ROM) | P1 index (0x05D) |
|---|---|---|
| `BABY` | Babytchi | 1 |
| `CHILD` | Marutchi | 2 |
| `TEEN_GOOD` | Tamatchi | 3 |
| `TEEN_BAD` | Kuchitamatchi | 4 |
| `ADULT_BEST` | Mametchi | 5 |
| `ADULT_GOOD` | Ginjirotchi | 6 |
| `ADULT_MASK` | Maskutchi (both paths) | 7 |
| `ADULT_BAD_A` | Kuchipatchi | 8 |
| `ADULT_BAD_B` | Nyorotchi | 9 |
| `ADULT_WORST` | Tarakotchi | A |
| `SECRET` | Bill (EN) / Oyajitchi (JP) | B |

---

## 2. Complete state model

All values are integers and are clamped exactly as listed. The "RAM" column is the P1 address; it is evidence, not something the app must mimic. "New egg" is the value written by reset or by A+C on the death screen (full RAM re-init, then the egg routine; 02 §3.2a, HIGH exec). "Hatch" and "Evolve" show the values those routines write; a dash means unchanged.

### 2.1 Clock and system

| Field | RAM | Range / type | New egg | Notes | Conf. / ref |
|---|---|---|---|---|---|
| `hour` | 0x014–015 (the scheduler reads the hour here at 0xF09; also the edit field in set mode) | 0–23 | kept on A+C; 0 after reset | Displayed as 12 h + AM/PM. Starts at 12:00 AM after reset/first power | Range HIGH; reset value MED (01 §4.1) |
| `minute` | 0x012–013 (BCD) | 0–59 | kept / 0 | | HIGH |
| `second` | 0x010–011 (BCD) | 0–59 | kept / 0 | Zeroed on entering clock-set mode; not user-settable | HIGH (04 §5.2) |
| `clockValid` | 0x03C | bool | kept / false | False until the first clock-set confirm. Gates the seconds counter, so everything | HIGH |
| `clockSetMode` | (UI) | bool | false | While true: seconds frozen, no minute ticks, no scheduler. This is the only "pause" | HIGH (01 §4.5) |
| `soundOn` | 0x07B | bool | true | F = on, 0 = muted. Muted = completely silent; icons still light. Value after A+C new egg: ASSUMPTION reset to ON (RAM re-init; unverified) | HIGH exec (01 §7.3) |
| `rng` | 0x05A | 0–15 | 0 (ASSUMPTION) | +1 per PT tick, wraps. Also written back by the game decision (§7.1) | HIGH exec |
| `pendingEvent` | 0x05C | event or none | none | Single slot | HIGH |
| `selectedIcon` | 0x0A0 | 0–7 (0 = none) | 0 | UI state, §6 | MED-HIGH |
| `idleTimer` | 0x057 | 0–15 s | — | UI timeouts, §6.3 | MED-HIGH |
| `lastFedSnack` | 0x073 | bool | false | Food-menu default cursor | MED-HIGH |

### 2.2 Pet state

| Field | RAM | Range | New egg | Hatch | Evolve | Notes / conf. |
|---|---|---|---|---|---|---|
| `stage` | (0x05D / 0x07C) | EGG, ALIVE, DEAD | EGG | ALIVE | — | |
| `slot` | 0x05D | §1 | none (0) | BABY | new slot | HIGH exec |
| `growthChart` | 0x050 | chart id or FINAL | 0 | BABY chart | next chart (FINAL for terminal adults and SECRET) | HIGH exec (02 §3.2a) |
| `hatchCountdown` | 0x07C | 0–5 | 5 (counts once the clock is valid) | parked | — | HIGH |
| `hunger` | 0x040 | 0–15 units | **1** (shows 0 hearts) | — | — | HIGH exec |
| `happy` | 0x041 | 0–15 units | **1** | — | — | HIGH exec |
| `careMistakes` | 0x042 | 0–15, saturating | 0 | — | — (cumulative for life) | HIGH exec |
| `discipline` | 0x043 | 0,4,8,12,15 | 0 | — | ← slot's initial discipline, with type override (§4.3) | HIGH exec |
| `weight` | 0x046–047 (BCD) | slot min–max, ≤ 99 | 5 | — (5 = baby min = max) | `max(weight, newMin)` | HIGH exec |
| `sick` + `doseState` | 0x048 | bool + doses left | false | — | — (a sick pet stays sick) | HIGH exec |
| `sicknessesThisStage` | 0x049 | 0–3 | 0 | — | ← 0 | HIGH exec |
| `asleep` | 0x04A | bool | false | — | — | HIGH |
| `lightsOn` | 0x04B | bool | true | — | — | HIGH |
| `poops` | 0x04D | 0–8 | 0 | — | — | HIGH exec |
| `willLayEgg` (old-age flag) | 0x04E | bool | false | — | — | HIGH exec |
| `adultCareMistakes` | 0x04F | 0–15 | 0 | — | — | HIGH exec |
| `disciplineMistakes` | 0x051 | 0–15, saturating | 0 | — | — (cumulative) | HIGH exec. Saturation at 15: MED-HIGH (static: the P10 timeout calls the same saturating +1 routine 0xFE8–0xFEA that 0x042 uses; final review) |
| `age` | 0x054–055 (BCD) | 0–99 | 0 | — | — | HIGH |
| `params` | 0x230–249 | §4.3 record | none | BABY record | new record | HIGH |

### 2.3 Countdowns and windows (minute-granular)

| Field | RAM | Width | New egg | Hatch | Evolve | Semantics | Conf. |
|---|---|---|---|---|---|---|---|
| `hungerTimer` | 0x200–201 | 8 bit | **0** | — | — | −1 per awake minute, floor 0. At 0 the scheduler reloads it from `params.hungerInterval` and removes a heart | HIGH exec |
| `happyTimer` | 0x202–203 | 8 bit | **2** | — | — | same with `happyInterval` | HIGH exec |
| `lightsCounter` | 0x204–205 | 8 bit (0x205 = high nibble) | 0xFF | — | — | Zeroed by the SLEEP event (non-baby). +1 per asleep minute, saturating at 0xFF. Care mistake when it reaches 0x40 (64 min). Light→OFF forces the high nibble to F | HIGH exec |
| `poopTimer` | 0x206–207 | 8 bit | **15** | — | — | −1 per awake minute, floor 0. Reload 25 (BABY) / 180 (all others) after each poop. Not reset at evolution | HIGH exec |
| `careCall` | 0x208 | 0–15 | 0 | — | — | 0 = no call. Event CALL_EMPTY sets 1 (BABY: 0xD). +1 per awake minute while non-zero, saturating at F. At F: cleared, CM booked (not for BABY) | HIGH (static + exec) |
| `disciplineCall` | 0x209 | 0–15 | 0 | — | — | 0 = no call. Event CALL_DISCIPLINE sets it to **1** (handler 0x324–0x328 writes `0x209 ← 1` through the same instruction as the non-baby 0x208 path); +1 per awake minute; at F: cleared, DM +1. So the window is 14 awake-minute ticks, like 0x208 (fans say ~15 min). No baby variant (babies never raise the event) | Mechanism HIGH; initial value MED-HIGH (static, final review) |
| `neglect` | 0x20A–20C | 12 bit | 0 | — | — (not reset) | Per awake minute: +1 if `hunger == 0 || happy == 0`, else ← 0 | HIGH exec |
| `sickCounter` | 0x20D–20F | 12 bit | parked (0xF00) | ← 45 (BABY sickness time) | ← new sickness time **only if healthy** | Healthy: −1 per awake minute and −1 per snack, floor 0; 0 → becomes sick. Sick: +1 per awake minute (death at 352) | HIGH exec |
| `evolutionCountdown` | 0x210–212 | 12 bit | parked (0xF00) | ← 60 | ← new evolution time | −1 per awake minute, **sick or not**, floor 0. Never reloaded except by hatch/evolve | HIGH exec |
| `disciplineCountdown` | 0x213 | 0–15 | (not set) | ← 0xF | ← `params.disciplineCountdown` | −1 per **normal** heart decrement only (§3.4). At 0: reload and run the gate | HIGH exec |
| `disciplineGate` | 0x214 | 0–15 | 0 (full RAM clear) | — | — (never reset during a life) | Accumulator of the discipline gate (§3.4) | HIGH exec |
| `napLength` | 0x215 | 0–5 | **5** | — | — | BABY only: −1 per asleep minute, wakes at 0 | HIGH |
| `napCountdown` | 0x216–217 | 8 bit | **40** | — | — | BABY only: −1 per awake minute, floor 0; nap starts at 0 | HIGH |

### 2.4 Derived quantities (never stored)

| Quantity | Formula | Conf. |
|---|---|---|
| Hearts shown | `if (v == 15) 4 else (v + 1) / 4`. So 0–2 → 0, 3–6 → 1, 7–10 → 2, 11–14 → 3, 15 → 4 | HIGH (03 §9.4, 04 §5.8) |
| Discipline % shown | 0→0 %, 4→25 %, 8→50 %, 12→75 %, 15→100 % (4-segment bar) | HIGH |
| `isBaby` | `slot == BABY` | |
| `isFinalAdult` | `growthChart == FINAL` (all adults except the secret-path ADULT_MASK, plus SECRET) | HIGH exec |
| `oldAge` | `isFinalAdult && evolutionCountdown == 0` | HIGH exec |
| Attention icon lit | `careCall != 0 || disciplineCall != 0 || (asleep && (lightsCounter shr 4) < 4)` | HIGH (03 §9.2, 04 §5.10) |
| Misbehaving | `disciplineCall != 0` | HIGH |

---

## 3. Time model, tick structure and scheduler

### 3.1 Real time → game time

- **1 game second = 1 real second; 1 game day = 1 real day.** There is no time compression. HIGH (01 §4.1)
- The game clock is the device's own clock, set by the player. It runs from real elapsed time and knows nothing about time zones or DST, exactly like the toy.
- **App recommendation:** store `clockOffsetMs` so that `gameTimeOfDay = (epochMs + clockOffsetMs) mod 24h`. Setting the clock changes only `clockOffsetMs`. Phone time-zone or DST changes then do not move the game clock; a real unit would not notice them either. Offer "set clock to phone time" as a convenience: it is exactly the original clock-set action.
- **Minute tick** = the moment the game clock's seconds roll from 59 to 00. Layer A (§3.2) runs, then the scheduler (§3.3).
- **Clock-set mode** freezes the game clock (seconds held at 00) and all game logic. On confirm, time-of-day jumps to the new value. **Countdowns are not fast-forwarded and not refunded** (01 §4.6). The jump can cause a sleep or a wake on the next scheduler pass; a wake ages the pet and, in old age, shrinks the intervals. This is the "oldie strat". HIGH

### 3.2 Layer A: per-minute update (runs once per minute tick)

Order is fixed (01 §4.9, HIGH exec). Layer A only moves counters; it never raises events.

```kotlin
fun minuteTick(s: State) {
    if (!s.clockValid || s.clockSetMode) return            // nothing advances
    when (s.stage) {
        EGG  -> { if (s.hatchCountdown > 0 && --s.hatchCountdown == 0) hatch(s); return }  // §5.1
        DEAD -> return                                      // clock keeps running; nothing else
        ALIVE -> {}
    }
    if (s.asleep) {
        if (s.isBaby) s.napLength = maxOf(0, s.napLength - 1)
        else          s.lightsCounter = minOf(0xFF, s.lightsCounter + 1)
        return                                              // EVERYTHING ELSE IS FROZEN
    }
    if (s.isBaby) s.napCountdown = maxOf(0, s.napCountdown - 1)
    s.hungerTimer = maxOf(0, s.hungerTimer - 1)
    s.happyTimer  = maxOf(0, s.happyTimer - 1)
    if (s.careCall != 0)       s.careCall       = minOf(0xF, s.careCall + 1)
    if (s.disciplineCall != 0) s.disciplineCall = minOf(0xF, s.disciplineCall + 1)
    s.poopTimer = maxOf(0, s.poopTimer - 1)
    if (s.hunger == 0 || s.happy == 0) s.neglect = minOf(0xFFF, s.neglect + 1) else s.neglect = 0
    if (s.sick) s.sickCounter = minOf(0xFFF, s.sickCounter + 1)
    else        s.sickCounter = maxOf(0, s.sickCounter - 1)
    s.evolutionCountdown = maxOf(0, s.evolutionCountdown - 1)   // sick or not (gap-fill #3)
}
```

### 3.3 Layer B: the event scheduler

On the toy this routine runs continuously from the idle loop and from several screens (§6.4). It returns at once if the egg has not hatched, the pet is dead, or an event is already pending. Each pass checks conditions in this order; **the first check that raises an event ends the pass**. HIGH exec (01 §4.9, 03 §14.1)

```kotlin
fun schedulerPass(s: State): Event? {
    if (s.stage != ALIVE || s.pendingEvent != null) return null
    if (s.asleep) { asleepPass(s); return null }   // a wake-up also ends the pass: the caller must run another (settle(), §3.6)

    // P1 — bedtime
    val bedtime = if (s.isBaby) s.napLength != 0 && s.napCountdown == 0
                  else s.hour >= s.params.sleepHour || s.hour < s.params.wakeHour
    if (bedtime) return Event.SLEEP

    // P2 — death
    if (s.sicknessesThisStage >= 3) return Event.DEATH                       // applies to BABY too
    if (!s.isBaby && s.neglect >= 720) return Event.DEATH                    // 0x2D0
    if (!s.isBaby && s.sick && s.sickCounter >= 352) return Event.DEATH      // 0x160
    if (s.adultCareMistakes >= 5) return Event.DEATH

    // P3 — evolution / old age
    if (s.evolutionCountdown == 0) {
        if (!s.isFinalAdult) return Event.EVOLVE
        s.willLayEgg = true                                                  // no event
    }
    // P4 — poop
    if (s.poopTimer == 0) return Event.POOP
    // P5 — sickness onset (no event, no sound; the pass continues)
    if (!s.sick && s.sickCounter == 0) {
        s.sick = true; s.dosesLeft = s.params.medicineDoses; s.sicknessesThisStage++
    }
    // P6/P7 — heart timers
    if (s.hungerTimer == 0) { s.hungerTimer = s.params.hungerInterval; if (heartLoss(s, HUNGER)) return Event.CALL_EMPTY }
    if (s.happyTimer  == 0) { s.happyTimer  = s.params.happyInterval;  if (heartLoss(s, HAPPY))  return Event.CALL_EMPTY }
    // P8 — discipline gate
    if (s.disciplineCountdown == 0) {
        s.disciplineCountdown = s.params.disciplineCountdown
        val g = s.discipline + s.disciplineGate + 1
        s.disciplineGate = g and 0xF
        if (g <= 15 && !s.isBaby) return Event.CALL_DISCIPLINE              // carry => silent skip
    }
    // P9 — empty-heart call timeout
    if (s.careCall == 0xF) { s.careCall = 0; if (!s.isBaby) careMistake(s) }
    // P10 — discipline call timeout
    if (s.disciplineCall == 0xF) { s.disciplineCall = 0; s.disciplineMistakes = minOf(15, s.disciplineMistakes + 1) }
    return null
}

/** Returns true if this decrement must raise the empty-heart call. */
fun heartLoss(s: State, m: Meter): Boolean {
    val v = s.meter(m)
    if (v < 4) { s.setMeter(m, 0); return true }        // was already "empty": clamp to 0, call, no discipline countdown
    s.setMeter(m, v - 4)                                // normal decrement (silent, even if it reaches 0)
    if (s.disciplineCountdown > 0) s.disciplineCountdown--
    return false
}

fun asleepPass(s: State) {
    val wake = if (s.isBaby) s.napLength == 0
               else s.hour >= s.params.wakeHour && s.hour < s.params.sleepHour
    if (wake) { wakeUp(s); return }
    val hi = s.lightsCounter shr 4
    if (!s.isBaby && hi in 4..0xE) {                     // reached 0x40 = 64 asleep minutes with lights not turned OFF
        s.lightsCounter = 0xF0 or (s.lightsCounter and 0xF)
        careMistake(s)                                   // at most one per night
    }
}

fun wakeUp(s: State) {                                   // silent; common handler for the baby nap too
    s.asleep = false; s.lightsOn = true
    s.age = minOf(99, s.age + 1)
    if (s.oldAge) {                                      // FINAL adult whose countdown is 0
        s.params.hungerInterval -= s.params.hungerInterval / 4   // fixed point 3, no other floor
        s.params.happyInterval  -= s.params.happyInterval / 4
    }
}

fun careMistake(s: State) {
    s.careMistakes = minOf(15, s.careMistakes + 1)       // always (not for BABY: callers guard)
    if (s.oldAge) s.adultCareMistakes++                  // only final adults past their countdown
}
```

Notes on the scheduler:

- **Simultaneous events are serialized, never dropped.** Timers clamp at 0, so a condition stays true until it is served. HIGH exec
- **Evolution beats sickness in the deterministic order.** On real hardware an interrupt can split a pass, so when sickness and evolution fall in the same minute, the outcome was "sick then evolve" in 4 of 8 runs and "evolve (reloading the sickness counter, so no sickness)" in the other 4. The order above gives the second result. Accept it as faithful modulo a sub-second race (01 §4.9). HIGH exec
- **A re-arm beats a timeout.** If a heart expiry on the same pass re-arms `careCall` to 1, P9 no longer sees F, so no mistake is booked. This is why heart intervals ≤ 14 min never produce care mistakes (the "oldie strat", 03 §9.4). HIGH
- **The "silent last heart" quirk.** A meter fed up from empty sits on 4/8/12. Its last heart goes 4 → 0 silently (a normal decrement), and the call comes one full interval later. A pet fed to full (15) drains 15 → 11 → 7 → 3 → 0 and calls on the 4th interval. HIGH
- **A wake-up ends its pass.** The firmware's wake handler (0xF1D–0xF34) jumps straight to the scheduler exit, so the awake checks (death due, poop, heart timers …) run on the *next* pass, milliseconds later on the toy. A loop that stops at the first `null` would therefore postpone them to the next minute. Any driver loop must run another pass after a wake (see §3.6). HIGH (static, final review)
- **When to run the scheduler in the app:** after every minute tick; after every player action finishes; after every event animation finishes; and while idle on the main screen, at least once per PT tick (or per frame). Loop until it returns `null` without having woken the pet, or raises an event. **Never** run it during a care animation (§6.4).

### 3.4 Discipline gate (consequence of P8)

- The countdown runs on normal heart decrements of either meter. Reloads: CHILD and TEENs 6; ADULT_GOOD, ADULT_MASK, ADULT_BAD_B and ADULT_WORST 7; BABY, ADULT_BEST, ADULT_BAD_A and SECRET 0xF (HIGH; 02 §5, 02 §3.2a).
- The gate runs silently during the baby stage, so a fed BABY hands CHILD `disciplineGate = 2`. Measured results with every call scolded: **4 CHILD calls** at awake minutes 122, 300, 601 and 1261 after evolving (0 → 100 %). An unfed baby (gate 0) gives 3 calls; ignoring every call gives 8 calls and 8 DM (03 §7.3). HIGH exec
- At discipline 15 the gate always carries, so a pet at 100 % never calls again. A pet starting at 50 % needs 2 scolded calls to reach 100 %; **with `disciplineGate = 0` at stage start** they come at checks 1 and 5. Because the gate is never reset, a non-zero carry-in shifts which checks call (e.g. gate 7 skips check 1), so do not hard-code check numbers; run the gate. HIGH (mechanism); check positions depend on the carried gate

### 3.5 Event handlers

| Event | Effect | Presentation | Conf. |
|---|---|---|---|
| SLEEP | `asleep = true`. Non-baby: `lightsCounter = 0`, **whatever the light state**. BABY: `lightsCounter = 0x3D` (icon lit during the nap; never advances, so no mistake). `careCall`/`disciplineCall` are **not** touched: a pending call freezes overnight (§3.7) | Sleeping pose plus Z; attention icon lit; call motif once (§10.4). The baby nap plays the **same** call motif (handler 0x317 falls through to the same buzzer call 0x318–0x31A; static, final review) | HIGH exec (baby motif MED-HIGH static) |
| CALL_EMPTY | `careCall = 1` (BABY: 0xD, a 2-min window that never books a CM). **Unconditional**: every later empty-meter expiry re-arms it | Call motif once (≈4.9 s); attention icon | HIGH exec |
| CALL_DISCIPLINE | `disciplineCall = 1` (handler 0x324–0x328; see §2.3) | Call motif once; attention icon. While pending, meals and games are refused | MED-HIGH (static) |
| POOP | ~8 s poop animation. **At the end:** `poops = min(8, poops + 1)`; `poopTimer = if (BABY) 25 else 180`; if `poops == 8 && !sick` → `sickCounter = 0` (also on every later poop while the count is clamped at 8) | Silent. The handler saves the light flag, forces lights ON for the animation, then restores it (0x329–0x333), so a poop is shown even with the lights off; afterwards the dark screen hides it again (MED-HIGH static; not executed) | HIGH exec |
| EVOLVE | §5.3 | ≈9 s animation; 3276.8 Hz tone 2.54 s; vintage fade-to-black (§9.5) | HIGH exec (sound/time); fade MED |
| DEATH | `stage = DEAD`. If `willLayEgg`, play the egg-laying animation first | ≈65 s slowing knell (§10.4). Then the death screen (§6.2). A lit attention icon stays lit. BABY death: skip the sequence, fade like evolution, then the death screen [FAN MED] | HIGH (sound exec) |

Sickness onset, wake-up and care-mistake booking are **not** events. They are silent state changes. HIGH exec

### 3.6 Offline catch-up (app was closed or backgrounded)

The original never stops. To be faithful, the app must replay every missed minute:

```kotlin
// Invariant: lastProcessedEpochMs is the real time of the last game-minute rollover (game seconds == 0).
// Set it to the confirm instant when the clock is set (seconds are zeroed there), and keep it on minute
// boundaries afterwards, so that minute ticks fall exactly where the toy's would.
fun catchUp(s: State, nowEpochMs: Long) {
    if (!s.clockValid || s.clockSetMode) {              // clock not running: elapsed time is simply lost
        s.lastProcessedEpochMs = nowEpochMs; return     // (re-anchored when the clock is confirmed)
    }
    val elapsedMin = ((nowEpochMs - s.lastProcessedEpochMs) / 60_000).coerceAtLeast(0)  // negative => 0 (clock rollback)
    repeat(elapsedMin.toInt()) { i ->
        advanceGameClockOneMinute(s)          // time of day moves even while asleep or dead
        minuteTick(s)                         // Layer A (returns at once if DEAD)
        settle(s, onDeath = { recordDeathTime(s, s.lastProcessedEpochMs + (i + 1) * 60_000L) })
    }
    s.lastProcessedEpochMs += elapsedMin * 60_000   // ALWAYS advance, also after a death, or minutes are replayed
}

/** Run Layer B until quiescent. Used by catch-up and by the live loop after each minute tick or action. */
fun settle(s: State, onDeath: () -> Unit = {}) {
    while (s.stage == ALIVE) {
        val wasAsleep = s.asleep
        val e = schedulerPass(s)
        if (e != null) {
            applyEventInstantly(s, e)         // same state effects as §3.5, no animation, no sound
            if (s.stage == DEAD) onDeath()
            continue
        }
        if (wasAsleep && !s.asleep) continue  // a wake-up ends its pass (§3.3): run the awake checks now
        break
    }
}
```

Rules and recommendations:

- **Process minute by minute; never apply one big subtraction.** Order matters: heart decrements feed the discipline gate, call windows re-arm, sleep and wake happen at specific hours, and so on (01 §6).
- No input happens during catch-up, so calls time out into care and discipline mistakes, exactly as on a neglected toy. The real unit's event animations take seconds (poop ≈8 s, evolution ≈9 s). Treating them as instantaneous inside the minute is a negligible deviation (ASSUMPTION).
- **Cost:** 30 days is 43,200 iterations of a few dozen integer operations, which is trivial on the device.
- **Clock-set mode across app death:** if the app is killed in clock-set mode, stay frozen (faithful). Elapsed time is discarded, like time spent in set mode on the toy. On confirm, set `lastProcessedEpochMs` to the confirm instant (the new minute starts at second 00).
- **Death during catch-up:** keep the clock running and keep advancing `lastProcessedEpochMs` (the dead pet's clock still runs on the toy); only the pet logic stops. Remember the death time for the UI. An earlier draft returned early here, which would replay the remaining minutes on the next launch.
- **Live loop = same code.** In the foreground, run `minuteTick` at each game-minute rollover and `settle` after it, after each player action and after each event animation. The only difference from catch-up is that events are presented (animation, sound) instead of being applied instantly.
- **Wall-clock tampering:** while the app runs, use `SystemClock.elapsedRealtime()` deltas. Across process death, use the epoch delta and clamp negatives to 0. Optional: detect large forward jumps. That is an app policy, not original behaviour.
- **Notifications (app feature, not original):** after each catch-up and each action, simulate forward without input (a copy of the state) to find the next CALL event time, and schedule a local notification. This is the equivalent of the beep. Respect `soundOn` for sound, but always show the visual alert, as the toy lights the icon even when muted.
- **Optional non-canonical modes** (label them clearly): "vacation pause" (freeze like clock-set mode) and "replica rules" (§11.5). Default to faithful.

### 3.7 Interaction and edge-case rules (consequences of §2–§3, stated explicitly)

None of these needs extra code if §3.2–§3.5 and §6.5 are implemented literally. They are listed so that nobody "fixes" them. Confidence is that of the underlying rule unless noted.

| Situation | What happens on the P1 | Conf. |
|---|---|---|
| **Both meters empty at once** | One shared `careCall`. A meal alone (hunger > 0, happy still 0) does **not** clear it; the window keeps running and a CM is booked unless happy is also raised (snack or won game) in time. Expiries of either meter re-arm the same window | HIGH (03 §9.4) |
| **Hungry while sick** | Meals are refused while sick, so the hunger call cannot be answered until the pet is cured. Give the medicine dose(s) first (≈5 s each), then feed inside the 14-tick window, or a CM is booked. Snacks still work, so a happy call can be answered while sick | HIGH (rules) |
| **Hungry while misbehaving** | Meals and games are refused while `disciplineCall != 0`. Scold first (clears the discipline call, +25 %), then feed. A snack is accepted at any time and can clear a happy-only call | HIGH |
| **Discipline call and empty-heart call together** | Two independent windows (0x208, 0x209), one attention icon. Scolding clears only the discipline call; feeding/playing clears only the empty-heart call | HIGH |
| **Call pending at bedtime** | SLEEP does not clear `careCall`/`disciplineCall`; Layer A does not advance them while asleep, and Feed/Game/Scold do nothing while asleep. The window resumes at wake-up with the minutes it had left (e.g. hunger empties 19:55 → bedtime 20:00 → CM at ≈09:09 next morning if not fed). The attention icon stays lit overnight while a call is pending | HIGH (01 §4.8, 03 §9.4) |
| **Sickness and sleep** | Sickness cannot start while asleep. A sick pet's up-count (352-min death) is frozen overnight. Medicine does nothing while asleep | HIGH exec |
| **Poop and sleep** | No poop while asleep (timer frozen). Existing poops stay; Flush does nothing while asleep. On P1, sleeping with poop on screen is harmless (no per-minute poop effect) | HIGH |
| **Heart loss, evolution, death while asleep** | None can start. A due death fires on the first awake pass after waking (milliseconds after the silent wake) | HIGH exec |
| **Evolution while sick** | Allowed; the pet stays sick, keeps its up-count, gets `sicknessesThisStage = 0`. A same-minute sickness/evolution is a hardware race (§3.3 notes) | HIGH exec |
| **Evolution while a call is pending** | `careCall`, `disciplineCall`, hearts and heart timers carry over. A pending discipline call can still be scolded or missed after evolving (the miss adds to the cumulative DM used by the *next* chart) | HIGH exec (carry-over) |
| **Evolution mid-treatment** (sick pet given some but not all doses, then evolves) | The dose state is not rewritten at evolution. On the toy the dose state is a nibble to which each dose adds the *current* character's constant (cure when bit 3 clears; 03 §11.3), so the doses still needed after evolving depend on the new character's constant, which is known only for 2-dose characters (0xC). **ASSUMPTION:** keep `dosesLeft` unchanged, but clamp it to the new `medicineDoses` | LOW (rare) |
| **Evolving into the night** | If the new slot's sleep window contains the current hour, it falls asleep on the next pass (bedtime lights window starts). Also BABY → CHILD after 20:00 | HIGH exec |
| **BABY and the clock** | The baby ignores the clock: no bedtime, only its nap. A baby hatched late at night is awake all night and evolves 65 min after hatching | HIGH |
| **Midnight** | Nothing happens. There is no date, no day counter and no midnight rollover logic; age changes only at wake-up. Sleep tests use `hour ≥ sleep \|\| hour < wake`, which handles the wrap | HIGH |
| **Clock moved forward or back** | Countdowns are untouched. Moving into the sleep window → SLEEP on the next pass (lights window restarts, call motif). Moving out of it while asleep → silent wake, age +1, old-age shrink if applicable (oldie strat). Moving within the awake window does nothing | HIGH |
| **Death while a call is pending** | The attention icon stays lit on the death screen until A+C | MED (fan) |
| **New egg via A+C** | The clock keeps its seconds (the A+C routine saves and restores 0x010–0x015), so the hatch comes at the 5th minute rollover: 4 min 1 s to 5 min after the press. After a clock-set confirm the seconds are zeroed, so it is exactly 5:00 | MED-HIGH (04 §5.12) |
| **Power-on / reset** | Everything is lost, including the clock (no non-volatile memory). An app may persist state; that is an app feature | HIGH |

---

## 4. Parameter tables

### 4.1 Global constants

| ID | Constant | Value | Conf. | Source |
|---|---|---|---|---|
| G01 | Hatch delay after clock set (or after A+C new egg) | 5 minute ticks (exactly 5:00 after a clock-set confirm; 4:01–5:00 after A+C, because the seconds keep running) | HIGH exec | 01 §4.2, 02 §3.1, §3.7 |
| G02 | Meter range / units per heart / full | 0–15 / 4 / 15 | HIGH exec | 03 §9.4 |
| G03 | Meal effect | hunger +4 (cap 15), weight +1 | HIGH | 03 §6.1 |
| G04 | Snack effect | happy +4 (cap 15), weight +2, healthy: `sickCounter −1` (floor 0) | HIGH exec | 03 §6.2 |
| G05 | Won game effect | happy +4 (cap 15); every completed game weight −1 (floor slot min) | HIGH | 04 §6.1 |
| G06 | Weight limits | BCD, saturate 99, then clamp to slot min/max | HIGH | 04 §5.3 |
| G07 | Call clears only if both meters are non-zero after a meal/snack/won game | rule | HIGH | 03 §9.4 |
| G08 | Empty-heart call window | 14 awake minute ticks (careCall 1 → F); fans say "15 min" | HIGH | 03 §9.4 |
| G09 | BABY call window | 2 ticks (0xD → F), never a CM | HIGH exec | 03 §9.2 |
| G10 | Discipline call window | 14 ticks (event handler sets 0x209 = 1; +1 per awake minute; DM at F); fans say 15 min | MED-HIGH (static; not executed) | 01 §4.9; disassembly 0x324–0x328 (final review) |
| G11 | Bedtime lights window | 64 asleep minutes (0x40); at most 1 CM per night; OFF must be chosen after falling asleep; ON does not re-arm | HIGH exec | 03 §9.2 |
| G12 | First poop | 15 awake min after hatch | HIGH exec | 01 §4.9 |
| G13 | Poop interval | BABY 25, others 180 awake min; timer carries across evolution | HIGH exec | 03 §10 |
| G14 | Poop capacity / sickness trigger | 8 / the 8th uncleaned poop zeroes `sickCounter`. The pseudocode makes the pet sick on the next scheduler pass (seconds after the poop animation), which is what the static code (0x342–0x349, then P5 at 0xF85) implies; the executed run logged the skull "1 min later" (minute-granular log). Either is acceptable (Q9) | HIGH exec (cap, zeroing); timing ±1 min | 03 §10 |
| G15 | Baby nap | starts after 40 awake min, lasts 5 min; the nap wake gives age +1 | HIGH exec | 01 §4.4 |
| G16 | Neglect death | `neglect ≥ 720` awake min (non-baby) | HIGH exec | 03 §14.1 |
| G17 | Untreated-sickness death | sick up-count ≥ 352 awake min (non-baby) | HIGH exec | 03 §11.4 |
| G18 | Sickness-count death | 3rd sickness in one stage (all stages) | HIGH exec | 03 §14.1 |
| G19 | Old-age care-mistake death | `adultCareMistakes ≥ 5` (counted only in old age) | HIGH exec | 03 §14.1 |
| G20 | Old-age interval shrink | at every wake-up in old age: `v −= v / 4` for both intervals; fixed point 3; no other floor | HIGH exec | 01 §4.3 |
| G21 | Care mistakes possible only if the interval ≥ 15 min | consequence of G08 plus re-arm | HIGH | 03 §9.4 |
| G22 | Discipline step / max | +4 per successful scold, saturating at 15 | HIGH | 03 §7.1 |
| G23 | Age | +1 per wake-up (including the baby nap), BCD, cap 99 | HIGH | 01 §4.4 |
| G24 | Game | 5 rounds; ≥3 wins → +1 happy heart; no perfect bonus on P1 | HIGH (bonus MED-HIGH) | 04 §6.1 |
| G25 | Game round decision | `r = rng + t + 1; win = r ≥ 16; rng = r and 0xF` | HIGH exec | 04 §6.1.4 |
| G26 | Game reveal delay | (d − 1) × ≈0.33 s after the press, d = win/loss delay | HIGH exec | 04 §6.1.4 |
| G27 | Game guess timeout | 15 s with no guess → quit, no effect | MED-HIGH | 04 §4.2 |
| G28 | Game intro hold / post-turn hold / VS screen | 13 / 41 / 82 PT ticks (≈0.36 / 1.12 / 2.24 s) | MED-HIGH (static) | 05 open Q1 |
| G29 | Medicine | dose count per slot (§4.3); a dose when not sick plays the refusal animation; the curing dose reloads `sickCounter` | HIGH exec | 03 §11.3 |
| G30 | Idle timeouts | main icon selection 10 s; Food and Light menus 10 s; Meter 15 s; game guess 15 s; clock screen and clock-set none | MED-HIGH (static) | 04 §4.2 |
| G31 | Care animation length | ≈4–5 s (1 Hz counter loaded with 5): eat, refuse, medicine, scold, happy pose | MED | 04 §5.3, §9 |
| G32 | Poop animation / evolution animation | ≈8 s / ≈9 s | MED-HIGH exec | 01 §4.9 |
| G33 | Death sequence | ≈65 s knell (§10.4) | HIGH exec | 01 §7.2a |
| G34 | PT tick | 7/256 s ≈ 27.34 ms | HIGH exec | 01 §3.2 |
| G35 | Button sampling / auto-repeat | sampled per PT tick. Auto-repeat only in clock-set mode, for A and B: first repeat after 16 ticks (≈0.44 s), then every 8 ticks (≈0.22 s) | MED-HIGH | 04 §2 |
| G36 | A+C chord detection window | 100 ms (ASSUMPTION; the firmware reads the held state) | ASSUMPTION | 04 §11 |
| G37 | Clock at reset | 12:00 AM (hour 0) | MED | 01 §4.1 |
| G38 | Power-save "dim" | HLMOD on during a tone, off 89 PT ticks (≈2.4 s) after the last tone; Wiki says ≈5 s; visible effect ≈2 % (darker during and just after sounds) | code HIGH, effect LOW; timing DISPUTED | 01 §7.4, 05 §A3 |
| G39 | Old-age flag also selects the egg-laying death animation | `willLayEgg` | MED-HIGH | 02 §7.3 |
| G40 | RNG advance | +1 per PT tick, plus the game write-back | HIGH exec | 04 §6.1.4 |
| G41 | Initial meters at new egg | 1 / 1; hunger timer 0, happy timer 2 → the first hunger call fires at hatch, the happy call 2 min later | HIGH exec | 02 §3.2a |

### 4.2 Per-character data record (the 0x230–0x249 vector)

```kotlin
data class SlotParams(
    val wakeHour: Int, val sleepHour: Int,          // BABY: none (nap logic)
    var hungerInterval: Int, var happyInterval: Int, // minutes per heart; mutable in old age
    val sicknessTime: Int,                          // reload of sickCounter
    val medicineDoses: Int,                         // 1..3
    val minWeight: Int, val maxWeight: Int,
    val evolutionTime: Int,                         // awake minutes (adults: old-age onset)
    val disciplineCountdown: Int,                   // heart decrements per gate check (0xF = effectively never)
    val initialDiscipline: Int,                     // 0/4/8/12/15
    val gameThreshold: Int, val gameDelayWin: Int, val gameDelayLoss: Int,
    val bitesPerMeal: Int                           // cosmetic
)
```

**Persistence rule:** `params` is the pet's *live copy* (RAM 0x230–0x249), not a lookup. The old-age shrink mutates `hungerInterval`/`happyInterval`, so save the copy with the pet and never re-derive it from the slot table on load; otherwise every app restart would undo the old-age acceleration (and the oldie strat). Re-copy from the table only at hatch and evolution.

### 4.3 P1 character table (English/World ROM)

Sources: rhubarbtart `stats.txt` (ROM datamine) via 02 §5, 03 §3.1 and 06 §8; executed cross-checks from gap-fills #2 and #3. **Values HIGH; meanings HIGH where executed, otherwise MED-HIGH.**

| Slot (P1) | Wake–Sleep | Hunger / Happy interval | Sickness time | Doses | Min / Max wt | Evolution time | Disc. countdown | Initial disc. | Game t / delay win / loss | Bites |
|---|---|---|---|---|---|---|---|---|---|---|
| BABY (Babytchi) | nap only | 3 / 4 | 45 | 2 | 5 / 5 | 60 | 0xF (never calls) | 0 | 8 / 1 / 1 | 4 |
| CHILD (Marutchi) | 09:00–20:00 | 50 / 60 | 990 | 2 | 10 / 99 | 1380 | 6 | 0 | 8 / 1 / 1 | 4 |
| TEEN_GOOD (Tamatchi) | 09:00–21:00 | 75 / 85 | 1656 | 2 | 20 / 99 | 2220 | 6 | 0; **type 1 → 8 (50 %)** | 8 / 1 / 1 | 2 |
| TEEN_BAD (Kuchitamatchi) | 09:00–21:00 | 75 / 85 | 660 | 2 | 20 / 99 | 1380 | 6 | 0; **type 1 → 8 (50 %)** | 8 / 1 / 1 | 4 |
| ADULT_BEST (Mametchi) | 09:00–22:00 | 81 / 91 | 3900 | 1 | 30 / 99 | 4095 | 0xF | 15 (100 %) | 8 / 1 / 1 | 2 |
| ADULT_GOOD (Ginjirotchi) | 09:00–22:00 | 81 / 91 | 2808 | 1 | 30 / 99 | 3120 | 7 | 8 (50 %) | 8 / 1 / 1 | 2 |
| ADULT_MASK (Maskutchi) | **11:00–23:00** | 55 / 65 | 2592 | 1 | 30 / 99 | 2880 (secret path: evolves; normal path: old age) | 7 | 0 | **0xB / 3 / 2** | 2 |
| ADULT_BAD_A (Kuchipatchi) | 09:00–22:00 | 60 / 70 | 1170 | 2 | 20 / 99 | 1560 | 0xF | 15 (100 %) | **5 / 3 / 4** | 2 |
| ADULT_BAD_B (Nyorotchi) | 09:00–22:00 | 60 / 70 | **360** | **3** | 10 / 99 | 780 | 7 | 8 (50 %) | 8 / 1 / 1 | 4 |
| ADULT_WORST (Tarakotchi) | **10:00**–22:00 | 45 / 50 | 660 | 2 | 20 / 99 | 1440 | 7 | 0 | 8 / 1 / 1 | 2 |
| SECRET (Bill/Oyajitchi) | 09:00–22:00 | 81 / 91 | 3900 | 1 | 30 / 99 | 4095 | 0xF | 15 (100 %) | 8 / 1 / 1 | 2 |

Notes:

- "Sleep" means the pet is asleep while `hour ≥ sleep || hour < wake` (01 §4.9).
- 0xF disciplineCountdown for ADULT_BEST, ADULT_BAD_A and SECRET: SECRET = F is measured (02 §3.2a); the others are inferred from "never call" plus 100 % discipline. Behaviour is identical either way, because 100 % discipline never calls. MED-HIGH
- **4095 for ADULT_BEST/SECRET** is 0xFFF, the field maximum. 02 §3.2a labels SECRET's value "never", but no sentinel test exists in the per-minute decrement (02 §3.5), and the Wiki's observed old-age 6/7-min Mametchi intervals require the countdown to expire. **Treat it as an ordinary countdown** (MED-HIGH; see §12, Q10).
- Per-round player win chance with a uniform roll = (t+1)/16: 56.25 % (t=8), **75 % ADULT_MASK (easiest)**, **37.5 % ADULT_BAD_A (hardest)**. The real coupled RNG measures lower: ≈49–60 / 53–66 / 21–29 % (04 §6.1.4). HIGH exec
- Old-age sequences, for reference (each wake-up in old age; fixed point 3; HIGH exec): ADULT_BEST hunger 81, 61, 46, 35, 27, 21, 16, 12, 9, 7, 6, 5, 4, 3; happy 91, 69, 52, 39, 30, 23, 18, 14, 11, 9, 7, 6, 5, 4, 3.

### 4.4 Derived reference numbers (perfect care; for test expectations and UX)

| Quantity | Value | Conf. / ref |
|---|---|---|
| Baby → child | hatch + 65 min (60 awake + 5 nap) | HIGH exec |
| Baby sick with no snacks | hatch + 50 min (minus 1 per snack) | HIGH exec |
| Baby poops | hatch + 15, + 45 (right after the nap), then + 70 (5 min after evolving) | HIGH exec |
| Child → teen | ≈ 3rd calendar day, around midday (1380 awake min, 11 awake h/day); "age 3" | HIGH (02 §3.3) |
| Teen → adult | TEEN_GOOD 2220 (~3 days), TEEN_BAD 1380 (~2 days); adult around age 5–7 | HIGH |
| Secret | ADULT_MASK (secret path) + 2880 awake min = exactly 4 days at 12 h/day; around age 10 | MED-HIGH |
| Natural lifespan | 3 × adult sicknessTime awake minutes as an adult: ADULT_BEST ≈ age 21–22, SECRET ≈ 25, ADULT_GOOD ≈ 17, ADULT_MASK ≈ 16–18, ADULT_BAD_A ≈ 9–11, ADULT_WORST ≈ 7–8, ADULT_BAD_B ≈ 6–7 | MED (model, ±1; 02 §7.2) |
| Full meter drain | 4 × interval: CHILD 200/240 min, TEEN 300/340, ADULT_BEST 324/364 | HIGH |
| Unattended P1, clock set at 10:00 (hatch 10:05) | dies as CHILD at ≈16:48 (sick 10:55, evolves sick at ≈11:10–11:11, sick count 352) | HIGH exec |
| Bandai age rating at death | 0–5 "Try harder next time", 6–10 "Room for improvement", 11–16 "Good job", 17–22 "Excellent", 23+ "Amazing" | MED (manual via fan) |

---

## 5. Life cycle and evolution

### 5.1 Egg and hatching

1. Power-on or reset: display test (all dots and icons on, 2340.6 Hz for 1.34 s), then the egg with the clock unset. Only **B** does anything: it opens clock-set mode directly (04 §4). HIGH
2. On clock confirm (C): `clockValid = true`, `hatchCountdown = 5`. The clock screen is shown; B returns to the egg. HIGH
3. Each minute tick: `hatchCountdown−1`. At 0, `hatch()`:

```kotlin
fun hatch(s: State) {
    s.stage = ALIVE; s.slot = BABY; s.growthChart = Chart.BABY; s.params = paramsOf(BABY).copy()
    s.evolutionCountdown = 60; s.sickCounter = 45; s.disciplineCountdown = 0xF
    // hunger=1, happy=1, hungerTimer=0, happyTimer=2, poopTimer=15, napCountdown=40, napLength=5 from the egg routine
    playHatch()   // cracked-egg frame + sparkles; 2048 Hz 1.26 s, then immediately the call motif
}
```

In the same second the scheduler sees `hungerTimer == 0`: it reloads 3, hunger 1 → 0, and raises CALL_EMPTY. The newborn "beeps" at every 3–4 min heart expiry while empty (01 §7.2a). HIGH exec

4. A+C on the death screen: keep the clock, full re-init, new egg, 5-minute countdown starts at once. HIGH

### 5.2 Growth charts (evolution tables)

Each chart is scanned **worst → best**. The first row where `careMistakes ≥ minCM && disciplineMistakes ≥ minDM` wins. Counters are **cumulative for the whole life** and never reset at evolution (P1). Source: 02 §4.4 / 06 §9.8 (ROM notes, matching the Wiki "original" chart). Structure HIGH; exact thresholds MED-HIGH, with paths through Marutchi → Tamatchi → Maskutchi → Bill executed.

| Chart (applies when leaving) | Rows, worst → best: (minCM, minDM) → result [next chart] |
|---|---|
| BABY | (0,0) → CHILD [CHILD] |
| CHILD | (3,3) → TEEN_BAD type 2 [KUCHI_T2]; (3,0) → TEEN_BAD type 1 [KUCHI_T1]; (0,3) → TEEN_GOOD type 2 [TAMA_T2]; (0,0) → TEEN_GOOD type 1 [TAMA_T1] |
| TAMA_T1 | (3,4) → ADULT_WORST; (3,2) → ADULT_BAD_B; (3,0) → ADULT_BAD_A; (0,2) → ADULT_MASK (normal); (0,1) → ADULT_GOOD; (0,0) → ADULT_BEST — all [FINAL] |
| TAMA_T2 | (4,8) → ADULT_WORST [FINAL]; (4,0) → ADULT_BAD_B [FINAL]; (0,2) → **ADULT_MASK secret path [MASK_SECRET]**; (0,0) → ADULT_GOOD [FINAL] (unreachable: type 2 already implies DM ≥ 3) |
| KUCHI_T1 | (0,3) → ADULT_WORST; (0,2) → ADULT_BAD_B; (0,0) → ADULT_BAD_A — all [FINAL] |
| KUCHI_T2 | (0,6) → ADULT_WORST; (0,0) → ADULT_BAD_B — all [FINAL] |
| MASK_SECRET | (0,0) → SECRET [FINAL] — any care, once its 2880-min countdown expires |

- **Type 1/2** variants use identical sprites and stats. Type 1 starts at 50 % discipline (8); type 2 at 0 %. The type only selects the next chart. HIGH exec
- The secret-path ADULT_MASK has `growthChart = MASK_SECRET` (not FINAL). So it does not enter old age, does not set `willLayEgg`, and does not count `adultCareMistakes`. It can still die from sickness, neglect or untreated illness. Its sicknessTime 2592 < 2880, so it reliably falls sick shortly before transforming (the "omen"). HIGH
- **Weight, hunger, sickness count, game score and age are not inputs.** Only CM, DM and the chart matter. HIGH
- Fan "0–1 CM → Tamatchi" and replica thresholds are **not** P1 (02 §4.5, §9). One hands-on tester of an original unit (hive.blog, 2021) reported Kuchitamatchi at 2 CM; the ROM table and the Wiki's Tamatchi page say 3. Keep the ROM value (≥ 3), but keep thresholds as data (03 open Q8). Child-stage CM threshold: MED-HIGH, not HIGH.

### 5.3 What evolution writes (event EVOLVE)

```kotlin
fun evolve(s: State) {
    val row = growthChart(s.growthChart).first { s.careMistakes >= it.minCM && s.disciplineMistakes >= it.minDM }
    s.slot = row.slot; s.growthChart = row.nextChart
    s.params = paramsOf(row.slot).copy()
    s.sicknessesThisStage = 0
    s.evolutionCountdown = s.params.evolutionTime
    if (!s.sick) s.sickCounter = s.params.sicknessTime        // a sick pet stays sick and keeps counting up
    s.disciplineCountdown = s.params.disciplineCountdown
    s.discipline = row.disciplineOverride ?: s.params.initialDiscipline   // type 1 teen → 8; meter does NOT carry over
    s.weight = maxOf(s.weight, s.params.minWeight)
    // unchanged: hearts, heart timers (they reload with the new interval at their next expiry), poopTimer, poops,
    // careCall, disciplineCall, neglect, lightsCounter, careMistakes, disciplineMistakes, adultCareMistakes,
    // willLayEgg, disciplineGate, dose state, age
}
```

HIGH exec (02 §3.2a, 03 §15.3). If the new slot's sleep window contains the current hour, the very next pass puts it to sleep, starting the bedtime lights window (observed: TEEN_GOOD → ADULT_MASK at 10:14 slept at once). HIGH exec

### 5.4 Evolution state diagram

```mermaid
flowchart TD
    EGG["EGG<br/>hatch 5 min after clock set"] --> BABY["BABY (Babytchi)<br/>60 awake min + 5 min nap = 65 min"]
    BABY -->|always| CHILD["CHILD (Marutchi)<br/>1380 awake min"]
    CHILD -->|"CM<=2, DM<=2"| T1["TEEN_GOOD type 1 (Tamatchi)<br/>2220 awake min, starts 50% discipline"]
    CHILD -->|"CM<=2, DM>=3"| T2["TEEN_GOOD type 2 (Tamatchi)<br/>2220 awake min, starts 0%"]
    CHILD -->|"CM>=3, DM<=2"| K1["TEEN_BAD type 1 (Kuchitamatchi)<br/>1380 awake min, starts 50%"]
    CHILD -->|"CM>=3, DM>=3"| K2["TEEN_BAD type 2 (Kuchitamatchi)<br/>1380 awake min, starts 0%"]
    T1 -->|"CM<=2, DM=0"| A1["ADULT_1 (Mametchi)"]
    T1 -->|"CM<=2, DM=1"| A2["ADULT_2 (Ginjirotchi)"]
    T1 -->|"CM<=2, DM>=2"| A3["ADULT_3 (Maskutchi, no secret)"]
    T1 -->|"CM>=3, DM<=1"| A4["ADULT_4 (Kuchipatchi)"]
    T1 -->|"CM>=3, DM 2-3"| A5["ADULT_5 (Nyorotchi)"]
    T1 -->|"CM>=3, DM>=4"| A6["ADULT_6 (Tarakotchi)"]
    T2 -->|"CM<=3, DM<=1 (unreachable)"| A2
    T2 -->|"CM<=3, DM>=2"| A3S["ADULT_3S (Maskutchi, secret path)<br/>2880 awake min"]
    T2 -->|"CM>=4, DM<=7"| A5
    T2 -->|"CM>=4, DM>=8"| A6
    K1 -->|"DM<=1"| A4
    K1 -->|"DM=2"| A5
    K1 -->|"DM>=3"| A6
    K2 -->|"DM<=5"| A5
    K2 -->|"DM>=6"| A6
    A3S -->|"countdown expires (~4 days), any care"| SEC["SECRET (Bill EN / Oyajitchi JP)"]
    A1 & A2 & A3 & A4 & A5 & A6 & SEC -.->|"countdown expires: OLD AGE (egg flag, interval shrink)"| OLD(("old age"))
    OLD -.->|"3rd sickness in stage / 5 old-age CM / neglect 720 / sick 352"| DEAD(("DEAD"))
```

(Death conditions apply at every stage, not only in old age; §8. In the diagram, ADULT_1…6 = ADULT_BEST, ADULT_GOOD, ADULT_MASK, ADULT_BAD_A, ADULT_BAD_B, ADULT_WORST. Validated with the Mermaid renderer.)

### 5.5 Sleep, lights and age (summary)

| Situation | Behaviour | Conf. |
|---|---|---|
| Bedtime reached | SLEEP event; lights counter zeroed even if the lights are already off; attention icon on; call motif once | HIGH exec |
| Light → OFF while asleep | `lightsCounter` high nibble = F; icon off; no CM tonight. ON again: no re-arm | HIGH exec |
| Light → OFF before bedtime | No help: bedtime re-zeroes the counter, CM at +64 min | HIGH exec |
| Lights left on | CM at 64 asleep minutes; icon off | HIGH exec |
| Wake hour | Silent wake; lights forced ON; age +1; old-age shrink if applicable | HIGH |
| Waking early | Impossible except by setting the clock | MED |
| Lights off while awake | Screen all dark (pet, poop and skull hidden); no health effect on P1 | HIGH |
| Asleep | No poop, sickness, heart loss, call, evolution or death can start. A death already due fires seconds after waking | HIGH exec |

---

## 6. UI state machine and button handling

### 6.1 Inputs

- Three logical buttons: **A** (left), **B** (middle), **C** (right), plus the **A+C chord**. A recessed **reset** does a full reset (pet and clock erased) (04 §2). HIGH
- Firmware latches new presses each PT tick. Make presses **edge-triggered**; a press during an animation is latched and consumed when the animation ends (MED). No auto-repeat except A/B in clock-set mode (G35).
- **Key click:** 2048 Hz, 53 ms for every accepted A or B. C on the idle screen is silent (01 §7.2a). HIGH exec
- Hidden: holding **only A** at reset enters the factory test (all on → B → checkerboard → C → inverse → A → frame → B → normal start) (04 §7). HIGH. Optional to implement.

### 6.2 Button map per screen (P1)

| Screen | A | B | C | A+C | Other |
|---|---|---|---|---|---|
| Egg, clock unset | — | Clock-set mode | — | — | — |
| Egg, clock set | (cursor max 1: nothing) | Clock screen | — | sound toggle (ASSUMPTION: same as main) | hatches at countdown 0 |
| **Main, no icon** | Light icon 1 (Food) | **Clock screen** | — (silent) | **Toggle sound** (special beeps) | — |
| **Main, icon n lit** | n+1; after Discipline (7) → none; Attention (8) unreachable | Execute icon (§6.5) | Clear selection | Toggle sound **and** clear selection | 10 s idle → selection cleared silently |
| Clock screen | — | Back to main | — | Enter clock-set (seconds ← 00) | No timeout; an event aborts it |
| Clock-set | Hour +1 (wraps, AM↔PM), auto-repeat | Minute +1 (wraps), auto-repeat | Confirm → clock screen | — | Time frozen; no timeout |
| Food menu | Toggle Meal ↔ Snack | Feed selected item; the menu returns afterwards with the cursor kept | Back to main, icon stays lit | — | Opens on the last item fed; 10 s idle → main with the selection cleared |
| Light menu | Toggle ON ↔ OFF | Apply, back to main (icon stays lit) | Back | — | Opens on the current state; works while asleep; 10 s idle → main cleared |
| Meter | Next page (wraps 4 → 1) | Next page | Exit to main | — | 15 s idle → main; works while asleep |
| Game, waiting for a guess | Guess **left** | Guess **right** | Quit (no effect) | — | 15 s → quit, no effect |
| Game, reaction | Skip | Skip | Quit | — | — |
| Game, results | — | — | Exit | — | Effects applied, then auto-restart unless C was latched or an event is pending |
| Care animation | (latched) | Skip eating (LOW, replica-era source) | — | — | Scheduler not run |
| **Death screen** | — | ignored | Toggle final-age display (age only, no weight) | **New egg, clock kept** | Icons not selectable; lit attention icon stays lit |

Sources: 04 §4 (static firmware plus bots plus official FAQ), resolved items from gap-fills. HIGH for the main paths; MED-HIGH for timeouts and edge cases.

Numbering note: this table and §6.5 number the icons **1–8** as the cursor value 0x0A0 (0 = none, 1 = Food … 7 = Discipline, 8 = Attention). §9.1 numbers the LCD **segments 0–7**, i.e. cursor value − 1.

### 6.3 Idle timeouts (G30)

A shared 1 Hz countdown reloaded by every button press: 10 s for the main selection and the Food/Light menus; 15 s for the Meter and per game guess. The clock screen and clock-set mode have none. The effective timeout is N−1 to N seconds. MED-HIGH (static)

### 6.4 Events and screens

- The scheduler runs from the idle main loop, the clock screen, the game loops and the Food/Light sub-menu loop. **An event raised while one of those screens is open aborts the screen** and its handler plays. MED-HIGH (static; the main screen and the game were executed)
- **Meter:** one scheduler call site (0x831) lies inside the Meter routine's address range (04 §5.8), although 01 §4.9 labels it "game guess loop". **ASSUMPTION: events also abort the Meter.**
- **During care animations** (eating, flushing, medicine, scolding, refusal) the scheduler is not called; due events wait until the animation ends. MED
- Game interruption: an **event** (poop, empty-heart or discipline call, sleep, evolution, death) raised during the game ends it (no resume); the result is applied only if 5 rounds were completed. Sickness onset is not an event, so it does not abort a game in progress; the auto-restart then re-tests sick/misbehaving and plays the refusal instead of a new game (game loop 0x6BF–0x6C4 → entry 0x626). Whether an event aborts at once in the guess loop or only after the current round depends on which call site (0x831) belongs to the guess loop (see the Meter note above): MED. MED-HIGH overall

### 6.5 Icon actions (B on a lit icon)

| Icon | Asleep | Awake: condition → effect | Animation / sound |
|---|---|---|---|
| 1 Food → Meal | menu does not open | `lastFedSnack = false` is written **first, even if the meal is then refused** (0x723–0x724). Refused if `sick \|\| misbehaving \|\| hunger == 15` (tested in that order, 0x728–0x732; refusal anim, ~5 s); else hunger +4 (cap 15), weight +1, clear call if both meters > 0 | eat: food item beside the pet, bites per slot (2 or 4), ~4–5 s; key click only |
| 1 Food → Snack | menu does not open | **never refused** (full, sick, misbehaving all OK); `lastFedSnack = true`; happy +4 (cap 15), weight +2, if healthy `sickCounter = max(0, sickCounter − 1)` (0 ⇒ sick on the next pass); clear call if both > 0 | same |
| 2 Light | works | ON/OFF menu; OFF sets the lights counter high nibble to F | key click |
| 3 Game | nothing | refused if `sick \|\| misbehaving` (refusal anim); else §7 | jingles §10.4 |
| 4 Medicine | nothing | not sick → refusal anim, no effect; sick → one dose (anim ~5 s); `--dosesLeft == 0` → healthy, `sickCounter = params.sicknessTime` (partial doses leave the up-count running). Not refused while misbehaving. Mid-treatment evolution: §3.7 | key click only |
| 5 Flush | nothing | **wipe always plays** (§9.5); if `poops > 0` → `poops = 0`, happy pose ~5 s | key click only |
| 6 Meter | works | 4 pages (§9.4) | key click |
| 7 Discipline | nothing | `misbehaving` → `disciplineCall = 0`, discipline +4 (sat. 15), success sound 2048 Hz ≈1.75 s, scold anim. Otherwise: scold anim, no sound, **no effect** (P1) | — |

Sources: 03 §6, §11.3, 04 §5, gap-fills #2/#3 (snack and medicine executed). HIGH unless the row says otherwise. Unlike later models, scolding without cause costs nothing on P1 (03 §7.5).

### 6.6 UI state diagram

```mermaid
stateDiagram-v2
    [*] --> PowerOnTest
    PowerOnTest --> EggClockUnset
    EggClockUnset --> ClockSet: B
    ClockSet --> ClockScreen: C confirm (clock valid)
    ClockScreen --> Main: B
    ClockScreen --> ClockSet: A+C
    Main --> ClockScreen: B (no icon lit)
    Main --> Main: A next icon / C clear / A+C sound toggle / 10 s idle clear
    Main --> FoodMenu: B on Food (awake)
    Main --> LightMenu: B on Light
    Main --> Game: B on Game (awake, not sick, not misbehaving)
    Main --> Anim: B on Medicine / Flush / Scold (awake), refusals
    Main --> Meter: B on Meter
    FoodMenu --> Anim: B feed
    Anim --> FoodMenu: after eating
    FoodMenu --> Main: C (icon kept) / 10 s idle (icon cleared)
    LightMenu --> Main: B apply / C / 10 s idle
    Meter --> Meter: A or B next page (wraps)
    Meter --> Main: C / 15 s idle
    Game --> Game: completed game auto-restarts
    Game --> Main: C / 15 s no guess / pending event
    Anim --> Main: animation ends
    Main --> EventAnim: scheduler raises event
    ClockScreen --> EventAnim: event aborts screen
    FoodMenu --> EventAnim: event aborts screen
    LightMenu --> EventAnim: event aborts screen
    Game --> EventAnim: event aborts screen
    EventAnim --> Main: done
    EventAnim --> Dead: death event
    Dead --> Dead: C toggles age
    Dead --> Main: A+C new egg (clock kept)
```

Suggested Kotlin model (04 §11): `sealed interface Screen { EggUnset; Main(selected: Int); Clock; ClockSet; FoodMenu(cursor); LightMenu(cursor); Meter(page); Game(phase, round, score); Anim(kind, returnTo); EventAnim(event); Dead(showAge) }`.

---

## 7. Minigame

### 7.1 P1 "Left or Right" (the Character Game)

```kotlin
// The outcome is decided at the START of each round (0x64C–0x65F calls the add at 0x900 before the
// round animation and the guess loop 0x667), i.e. BEFORE the player presses. The player's timing only
// influences later rounds, through the free-running rng.
fun startRound(s: State): Boolean {
    advanceRngToNow(s)                                        // rng += PT ticks elapsed since the last update, mod 16
    val r = s.rng + s.params.gameThreshold + 1
    s.rng = r and 0xF
    return r >= 16                                            // carry = player wins this round, whatever is pressed
}

fun onGuess(s: State, win: Boolean, guessLeft: Boolean) {    // A (left) or B (right) latched in the guess loop
    val delayIter = if (win) s.params.gameDelayWin else s.params.gameDelayLoss
    waitSeconds((delayIter - 1) * 0.33)                       // ADULT_MASK 0.66/0.33 s; ADULT_BAD_A 0.66/1.0 s (a real "tell")
    val guessSide = if (guessLeft) LEFT else RIGHT
    showPetTurn(toward = if (win) guessSide else guessSide.opposite())  // the side itself carries no information
    if (win) s.gameScore++
}
```

| Rule | Value | Conf. |
|---|---|---|
| Flow | B on Game → intro (key click, 2730.7 Hz 1.78 s, gap, 3276.8 Hz 0.30 s; hold 13 ticks) → 5 × [decision (hidden) → pet faces front and looks left/right with alternating 2340.6/1638.4 Hz blips until a guess → delay → turn → hold 41 ticks → win jingle (1170.3 Hz 218 ms) or lose jingle (1170.3 Hz 163 ms + 327 ms)] → game-over sound (2048 Hz 1.56 s, then the win or lose motif) → VS/score screen (82 ticks) → apply → auto-restart | HIGH exec (sounds), MED-HIGH (holds) |
| Inputs | A = left, B = right; C quits | HIGH |
| Scoring | `score` counts player round wins; displayed as player vs 5 − score | HIGH |
| End of game | `weight = max(min, weight − 1)`; if `score ≥ 3` happy +4 (cap 15; clears the call if both meters > 0) | HIGH |
| Quit / timeout | C or 15 s without a guess: exit with no weight or heart change, even at ≥ 3 wins | HIGH |
| Odds | Uniform model (t+1)/16 → game win (≥3 of 5): 61.6 % (t=8), 89.6 % (ADULT_MASK), 27.5 % (ADULT_BAD_A). Real coupled RNG: per-round ≈49–60 / 53–66 / 21–29 % | HIGH exec |
| Recommended RNG | Keep a 4-bit counter advancing at 36.57 Hz of real time between rounds (from a monotonic clock) and add t+1 at each decision (round start) with write-back. A uniform `nextInt(16)` is an acceptable approximation that is a few points too generous | HIGH (mechanism) |
| Decision timing | At round start, before the guess is read (static reading of 0x64C–0x667, final review; the earlier draft decided at the press) | MED-HIGH (static) |
| Refusals | Sick or misbehaving: refusal anim; asleep: nothing | HIGH |

### 7.2 P2 "Higher or Lower": see §11.3.

---

## 8. Death conditions (complete list)

| # | Condition (checked at scheduler P2, awake only) | Applies to | Typical cause | Conf. |
|---|---|---|---|---|
| D1 | `sicknessesThisStage ≥ 3` | all stages incl. BABY | old age (3rd natural adult sickness); snack spam (baby: 45-min counter); 8-poop sickness; TEEN_BAD naturally sick twice per stage | HIGH exec |
| D2 | `neglect ≥ 720` awake min with either meter at 0 | non-baby; the counter carries over from BABY | starvation / no fun for 12 awake hours | HIGH exec |
| D3 | `sick && sickCounter ≥ 352` awake min | non-baby; the counter carries through evolution if sick | untreated sickness ≈5 h 52 min awake | HIGH exec |
| D4 | `adultCareMistakes ≥ 5` | final adults in old age only | neglected old adult | HIGH exec |

- Implementation note: the ROM tests D2 and D3 nibble by nibble (`0x20C ≥ 2 && 0x20B ≥ 0xD`; `0x20F ≥ 1 && 0x20E ≥ 6`), which is not a true `≥` for every value, but because the counters move by 1 per awake minute and are tested on every awake pass, the first trigger is always exactly 720 / 352. Implement plain `≥`. (Static check, final review.)
- Not causes on P1: weight, poop alone (only via the 8th-poop sickness), care mistakes for children and teens (they only steer evolution), lights. HIGH
- Death during sleep cannot start; a condition that came due fires seconds after waking. HIGH exec
- **Presentation:** death knell ≈65 s (§10.4); `willLayEgg` → egg-laying animation first (the egg never hatches); then the regional death screen: JP ghost beside a gravestone, EN P1 angel among stars, EN P2 UFO in space (§11). A lit attention icon stays lit. C toggles the final age. A+C starts a new egg. No generation counter exists on P1/P2. HIGH / MED (art)

---

## 9. Display specification

### 9.1 Framebuffer and icons

| Item | Spec | Conf. |
|---|---|---|
| Matrix | **32 × 16**, 1 bit per dot (1 = dark), square dots; no grey | HIGH |
| Representation | `LcdFrame(rows: IntArray(16) /* bit 31 = x 0 */, icons: Int /* 8 bits */)`, the exact information content of the original (512 + 8 bits) | design |
| Icons | 8 fixed segments: top row 0 Food, 1 Light, 2 Game, 3 Medicine; bottom row 4 Flush, 5 Meter, 6 Discipline, 7 Attention. Lit = selected (only one of 0–6) or Attention per §2.4. Unlit icons invisible (faithful) or ghosted at ~8–20 % (friendly option) | HIGH |
| Window geometry (TamaTool reference, units = dots) | square window ≈34.5 dots; matrix top at 9.3; icons 6.4 dots square at x = 3.5 + 7.1·i; icon rows at y 2.5 and 26.7 | MED (05 §A4, B2) |
| Sprite grid | Characters ≤ 16×16, composed of upper and lower 16×8 halves; small objects 8×8; digits 4×8 (large), 3×5 (small), 8×8 centred | HIGH |
| Measured sizes (P1 ROM) | egg 10×11; BABY 6×6 (squash 8×3); CHILD ≈10×8–9; TEEN_GOOD 12×11; adults ≈13–16 (fan rips); poop pile 6×4 in an 8×8 cell + 2-frame stink; skull 7×7 | HIGH exec / MED (adults) |

### 9.2 Screen layouts (coordinates x 0–31, y 0–15; from the running ROM, 05 §A7.3, HIGH exec unless marked)

| Screen | Layout |
|---|---|
| Egg | Egg at x ≈11–20, y 2–12; 2-frame sideways sway of ~1 px |
| Idle BABY | Hops on the floor: union x 6–24, y 9–15; squash frame on rows 13–15 |
| Idle CHILD | Floats mid-height: union x 5–22, y 3–11; never enters x 24–31 |
| Idle TEEN_GOOD | Front pose x 10–21, y 3–13 (walk range not measured; LOW) |
| Poop cells | 8×8 cells, fill order: 1 (x24–31, bottom y8–15), 2 (x24–31, top y0–7), 3/4 (x16–23 bottom/top), 5/6 (x8–15), 7/8 (x0–7). Pile 6×4 on the cell's lower 4 rows at x offset +1; 2-frame stink on the upper 4 rows |
| Pet displacement by poop | 0–2 poops: normal range; 3–4: whole range shifted 8 px left; 5–6: 16 px left (clipped); 7–8: pet not drawn |
| Sick | Skull 7×7 at x 25–31, y 1–7; pet keeps its normal position. Collision with poop #2 in the same cell: not measured (ASSUMPTION: poop drawn over the skull, as the bots report a poop can hide it) |
| Asleep, lights on | Sleeping sprite static and centred (CHILD x 11–20, y 3–11); animated Z group at x ≈24–30, y 0–7 |
| Asleep, lights off | **All 512 dots on**; pet and poops not drawn; only an **inverted** animated Z at x ≈16–22, y 0–7 |
| Awake, lights off | All 512 dots on; nothing else visible |
| Clock | Large 4×7 digits on rows 0–6: hour tens x 4–5 (blank for 1–9), hour units x 7–10, colon dots at x 12 rows 1 and 5, minute tens x 14–17, minute units x 19–22; small 3×5 seconds at x 25–27 and 29–31, rows 2–6; "A"/"P" (rows 8–11) above "M" (rows 13–15) at x 3–8; bottom-right ticker of five 3-px chevrons at x 17–31, rows 10–14, changing about every 0.75 s (meaning MED-LOW) |
| Clock-set | Same layout; seconds held at 00; ticker replaced by "SET" (x ≈18–28, rows 9–15) |
| Food menu | Line 1 "MEAL" rows 1–6, line 2 "SNACK" rows 8–14, both from x ≈8; 6×7 solid right arrow at x 1–6 on the selected line |
| Light menu | "ON" rows 1–6, "OFF" rows 9–14, same arrow |
| Meter p1 | Top: 6×6 pet-face glyph x 1–6, age digits right-aligned to x ≈21, "yr" x 25–31. Bottom: 7-px scale glyph x 1–7, weight digits right-aligned to x ≈21, unit ("oz" EN P1, "g" JP, "lb" EN P2) x 25–31 |
| Meter p2 | Label "Discipline" on rows 0–7; rounded bar outline x 1–31, rows 8–14 (edges rows 9 and 14), fill from the left inside rows 10–13 in 4 steps |
| Meter p3/p4 | Label "Hungry" / "Happy" rows 0–7; four 7×7 hearts at x 0–6, 8–14, 16–22, 24–30 on rows 9–15; full = solid with a 1-dot highlight, empty = outline |
| Game | Pet centred while waiting (BABY x 13–18, rows 8–13); after the decision the pet turns and a result glyph appears at x ≈20–27, rows 8–15. End tally ("VS" screen): **not captured** (ASSUMPTION: two large digits with "VS") |
| Death (EN P1) | Angel (16×16) among twinkling stars, 2 frames (fan GIF 400 ms/frame) [FAN MED]; draw your own equivalent |

### 9.3 Animation timing

All on-screen durations on the toy are integer multiples of the PT tick (27.34 ms). Model animation in PT ticks.

| Animation | Value | Conf. |
|---|---|---|
| Idle walk step period | **ASSUMPTION 18 ticks (≈0.49 s)**; step 1–2 px (CHILD ≈2 px/frame, BABY 3–4 px with occasional squash in the fan GIF); direction: ASSUMPTION random turn at range edges, or with a small probability per step | LOW |
| Egg wobble | ASSUMPTION 27 ticks (≈0.74 s per frame; fan GIF 750 ms) | LOW |
| Z toggle, stink toggle | ASSUMPTION 18 ticks | LOW |
| Care animations (eat, refuse, medicine, scold, happy) | ≈4–5 s total (1 Hz counter = 5). Per-frame unit unknown (2-bit duration field per script frame); ASSUMPTION 18 ticks per frame | total MED; frames LOW |
| Poop | ≈8 s | MED-HIGH exec |
| Flush wipe | 16 frames, each scrolling 2 px; per-frame speed CPU-bound and unmeasured: ASSUMPTION 2 ticks (≈55 ms) per frame ≈0.9 s total, then the happy pose ~5 s only if there was poop | mechanism MED-HIGH; speed LOW |
| Evolution | ≈9 s total; fade-to-black dither (§9.5) | MED-HIGH exec / MED |
| Death | ≈65 s knell, with steps of 27 ticks in the sequence | HIGH exec / MED-HIGH |
| Screen transitions (clock slide-in) | buffer-offset scroll; ASSUMPTION 2 px per 2 ticks | LOW |

### 9.4 Text and status content

English P1 labels: "MEAL", "SNACK", "ON", "OFF", "Hungry", "Happy", "Discipline", "yr", "oz", "SET", "AM"/"PM", "VS". JP P1 uses ごはん/おかし/おん/おふ and kana labels. The app should use its own font and wording (§13).

### 9.5 Procedural effects

1. **Evolution / baby-death fade** (fan GIF decode, MED): 8 steps OR-ed over the current frame. Steps 1–4 add a 1-dot checkerboard to rows y ≡ 3, 1, 2, 0 (mod 4); steps 5–8 make rows y ≡ 2, 0, 3, 1 (mod 4) solid. 500 ms per step; hold black 750 ms; cut to the new character.
2. **Flush** (firmware, MED-HIGH): append a 6-column × 8-row diagonal wave hatch plus a blank column off-screen to the right of the frame (both halves). Scroll the view 2 px per frame for 16 frames, so the scene slides out and the band ends at the far edge on an empty field. Redraw; happy pose only if there was poop.
3. **Lights off:** fill all dots; XOR-draw the Z (inverted).
4. **Hatch:** egg wobble; then a cracked-egg frame with sparkles on both sides (2 frames); then BABY.
5. **Attention:** icon 7 only; no on-screen text.
6. **Whole-screen flash** (hardware ALOFF): contrast to 0 for N ticks, if a design needs it.

### 9.6 Recommended LCD rendering on Android

Architecture (05 Part B): a pure-Kotlin core produces `LcdFrame`; an `LcdPresenter` keeps per-dot optical intensity `FloatArray(512)` + `FloatArray(8)` for ghosting and dim state, and draws.

- **Default:** Jetpack Compose `Canvas`, one `drawRect` per dot (1,024 rects per frame including the shadow pass; cheap). Integer cell size `cell = floor(min(w, h) / 34.5)`, dot fill 0.88–0.92 (TamaTool 0.90), gap ≥ 1 px. Never bilinear-filter: use rects or `FilterQuality.None`.
- **API 33+ option:** an AGSL `RuntimeShader` sampling a 32×16 intensity bitmap at texel centres; grid, gap, shadow, ghost and vignette in one pass. Keep a Canvas fallback.
- **Response/ghosting:** per dot `I += (t − I)(1 − e^(−dt/τ))`, with τ_on ≈ 40 ms and τ_off ≈ 110 ms (ASSUMPTION, physically motivated; settings off / subtle / strong).
- **Look:** off dots drawn at ghost alpha ≈0.07 (TamaTool 20/255), so the grid is visible; on dots ≈0.92 × contrast; a faint offset shadow on the "card" (+0.10, +0.14 cell, alpha ≈0.15); static paper noise ±2–3 %; corner vignette 6–10 %. Blend in linear light.
- **Palettes (suggested, own design):** plain LCD background #C5CAB0 / ink #1E221C; MAME-like cool grey #B3B5B8 / #1A1C22; emulator navy ink #000080 over an **original** pastel card. Do not copy Bandai's printed card patterns.
- **Clocks:** animation on the 36.57 Hz PT tick; render on vsync (`withFrameNanos`) only while something is fading; stop requesting frames when static.
- **Optional authenticity:** slightly darker contrast (≈+2 %) for ≈2.4 s after each sound (HLMOD, G38); no scanline flicker (the 32 Hz multiplex is invisible).
- **Original art pipeline:** 1-bit indexed PNG sheets (16×16 characters, 8×8 objects, font), converted at build time to packed row bit-masks; blit ops OR / AND-NOT / XOR plus horizontal mirroring. Preview through the same `LcdScreen` composable.

---

## 10. Sound specification (P1, measured)

### 10.1 Hardware model

A 1-bit square wave at one of 8 pitches, 32768 / {8, 10, 12, 14, 16, 20, 24, 28} = 4096, 3276.8, 2730.7, 2340.6, 2048, 1638.4, 1365.3 and 1170.3 Hz. No envelope is used. All durations are multiples of the PT tick (01 §7.2a). HIGH exec

### 10.2 Muting

A+C on the main screen toggles `soundOn`. Off-beeps: 2048 Hz 80 ms + 2340.6 Hz 53 ms. On-beeps: 1638.4 Hz 51 ms + 2340.6 Hz 53 ms (MED, each seen once). Muted = fully silent; the attention icon still lights. HIGH exec

### 10.3 Silent events

Poop, sickness onset, wake-up, egg countdown, C on the idle screen. Meal, snack, refusal, flush, medicine, Meter, Light and a scold with no call play **only the key click**. HIGH exec

### 10.4 Sequences (pitch × on-time; gaps in parentheses)

| Event | Sequence |
|---|---|
| Key click | 2048 × 53 ms |
| Power-on test | 2340.6 × 1.34 s |
| Hatch | 2048 × 1.26 s, then the call motif |
| **Call motif** (empty heart, bedtime, discipline) | [2730.7 × 53 ms (55) 2340.6 × 219 ms (218)] × 9 ≈ 4.9 s; **once per call event, never repeated within the window** |
| Scold success | 2048 × ≈1.75 s |
| Evolution | 3276.8 × 2.54 s |
| Game start | key click, 2730.7 × 1.78 s, (≈160 ms), 3276.8 × 0.30 s |
| Game waiting | alternating 2340.6 / 1638.4 × 53 ms blips, 4–9 ticks apart |
| Round won / lost | 1170.3 × 218 ms / 1170.3 × 163 ms (110) 1170.3 × 327 ms |
| Next round early (press during result) | 2048 × 107 ms |
| Game over | 2048 × 1.56 s, then the round-won or round-lost motif |
| Death | 33 × [2340.6 × 519 ms, period 1.23 s], 6 × [683 ms, period ≈1.8 s], 4 × [792 ms, period 2.68 s], then 2340.6 × 2.21 s (≈65 s) |

**IP note for sound:** these are measurements of short beeps, useful as timing references. For the shipped app, compose **original** jingles of similar length and character (§13).

---

## 11. P2 deltas (Shinshu Hakken!! Tamagotchi / Gen 2)

**Evidence warning.** No P2 ROM has been analysed publicly. MAME has `tamag2` (Gen 2, Japan) and says it is "on the exact same hardware … nearly the same game". Everything below is slot equivalence plus fan sources. Confidence: **MED** for Japanese Series 1 ("V1 programming identical to the P1", thaao); **LOW-MED** for Japanese Series 2 and the English P2 ("V2 programming in which care mistakes are more influential", thresholds unknown). Keep all P2 numbers in a separate data set (02 §6, 03 §3.3, §16, 06 Q7).

### 11.1 Roster by slot

| Slot | P2 JP S1 | P2 JP S2 | P2 EN |
|---|---|---|---|
| BABY | Shirobabytchi | same | same |
| CHILD | Tonmarutchi | same | same |
| TEEN_GOOD | Tongaritchi | same | same |
| TEEN_BAD | Hashitamatchi | same | same |
| ADULT_BEST | Mimitchi | same | same |
| ADULT_GOOD | Pochitchi | **Nyatchi** | Pochitchi |
| ADULT_MASK | Zuccitchi / Zukitchi | same | same |
| ADULT_BAD_A | Hashizoutchi | same | same |
| ADULT_BAD_B | Kusatchi | same | same |
| ADULT_WORST | Takotchi | same | same |
| SECRET | Sekitoritchi | **Charitchi** | **Zatchi** |

Kusatchi ↔ Nyorotchi slot and Takotchi ↔ Tarakotchi slot are supported by thaao's schedules and weights and by the Wiki. mimitchi's reverse pairing comes from a misprint on Bandai's own chart (02 §6.2). MED-HIGH

### 11.2 Mechanics deltas

| Aspect | P2 value | Conf. |
|---|---|---|
| Engine, timers, per-slot stats, sleep hours, min weights | Same as P1 slots (thaao schedules and weights match; the oldie strat was first found on a P2) | MED (JP S1) / LOW-MED (others) |
| Growth thresholds | JP S1 = P1 table (§5.2). JP S2 and EN: **unknown "V2"**. Default: ASSUMPTION P1 table, configurable | LOW-MED |
| Game | Higher or Lower (§11.3) | HIGH (existence) |
| Meal / snack | JP onigiri / cake; EN hamburger / cake. The EN menu shows pictures, not words | HIGH |
| Medicine icon | EN: medicine bottle + spoon; JP: syringe | HIGH |
| Weight unit | JP g; EN **lb** | MED-HIGH |
| Death screen | JP ghost + grave; **EN UFO in space**. The EN dying pet is shown in a still sleeping pose without the flashing skull (Wiki trivia) | MED |
| Egg | EN black-and-white checkered; JP S1 solid black with glint; JP S2 black with white circles | MED |
| Background card | yellow/blue ripple, pink icon bands with stars | HIGH |
| Death-screen age button | P1 = C; P2 unverified (ASSUMPTION C) | LOW |
| Discipline-call timing | one observed mismatch versus the P1 model in a P2 run (rhubarbtart) | LOW |

### 11.3 Higher or Lower (Number Game)

| Rule | Value | Conf. |
|---|---|---|
| Display | The pet shows a number 1–9; the player predicts whether the next number is higher or lower | HIGH |
| Inputs | **A = lower, B = higher**, C = quit | HIGH |
| First number | **5** at the start of each life (Wiki only) | MED |
| Carry-over | The revealed number becomes the shown number of the next round **and of later games** | MED-HIGH (thaao) |
| Ties | "Matching numbers win the round automatically" | MED (thaao only) |
| Rounds / win | 5 rounds, ≥ 3 correct → +1 happy heart; weight −1 per completed game; C quits with no effect | HIGH |
| Perfect 5/5 | rory claims +2 hearts. **ASSUMPTION: +1** (as on P1) behind a config flag | LOW |
| RNG | Not reverse-engineered. **ASSUMPTION:** next number uniform over 1–9 (independent of the shown one), generated from the same 4-bit PT counter mechanism where possible; per-slot threshold bias unknown | LOW |
| Optimal play | shown 1–4 → higher; 6–9 → lower; 5 → coin flip | HIGH |

### 11.4 Japanese P1 vs English P1 (for completeness)

Only the English/World P1 ROM has been analysed. The JP P1 is assumed to have the same logic, with Oyajitchi instead of Bill, a rice-bowl meal, kana text, grams, and a ghost-plus-gravestone death screen (the World ROM also contains tombstone tiles). LOW-MED (06 Q8)

### 11.5 Replica (2017+) rules: optional mode only

The replicas are **not the target**. If a "replica rules" toggle is wanted: care and discipline mistakes reset at each evolution; teen type 1 = 0–1 DM; extra discipline calls and missed calls always count; old-age floor ≈16 min (the oldie strat mostly fails); snacks can kill a child or teen; the secret character does not need a type-2 teen; a low-battery screen; faster animations; P2 rerolls the number each round (02 §9, 06 §15). MED

---

## 12. Open questions and how to resolve them

| # | Open question | Impact | Current default | Recommended method |
|---|---|---|---|---|
| Q1 | **P2 firmware**: per-slot table, V1/V2 growth thresholds, Higher-or-Lower RNG, tie rule, start-at-5, perfect bonus, P2 death-screen button | P2 mode fidelity | P1 values via slots; ASSUMPTIONS in §11 | With a legally obtained `tamag2` dump: run rhubarbtart's `rip.py` approach on the LBPX/RETD stat table; tamalib RAM watch on 0x230–0x249, 0x05A, 0x080–0x084; play thousands of scripted games |
| Q2 | **Japanese P1 ROM** differences (only the EN/World ROM is analysed) | JP regional mode | same logic | Same harness on a JP P1 dump; diff the event logs of scripted scenarios |
| Q3 | **Animation cadence**: idle walk period, step size and direction choice; care-animation frame durations (2-bit field unit); egg wobble; Z and stink toggles; flush speed; clock slide-in | look and feel | ASSUMPTIONS in §9.3 | Log display-RAM writes with PT-tick timestamps in tamalib (05 open Q1); or film a real unit at 240 fps |
| Q4 | **Exact game feel**: 0x05A is frame-coupled; the measured odds depend on human press timing | game difficulty | 4-bit counter at 36.57 Hz plus write-back | Model the main-loop timing more closely, or record real-unit games |
| Q5 | ~~Discipline-call window initial value and DM saturation~~ **Resolved statically in the final review:** the event-3 handler writes 0x209 ← 1 (14-tick window) and the timeout uses the saturating +1 routine (cap 15). Only an executed confirmation is missing | DM booking time | 14 min; saturate at 15 | Optional: RAM watch on 0x209/0x051 across an ignored call |
| Q6 | **Events during the Meter** and other static-only UI behaviours (timeouts, abort set, egg-stage A+C) | UI edge cases | abort Meter too (ASSUMPTION) | Scripted button sequences in the emulator with an event forced due |
| Q7 | **Unmeasured layouts**: game end tally; skull and Z placement when poop #2 occupies the top-right cell; the clock ticker's meaning; adult walk ranges | visuals | ASSUMPTIONS §9.2 | 125 ms LCD sampling, as in gap-fill #2 |
| Q8 | **Power-save dim**: 2.4 s (firmware HLMOD) vs 5 s (Wiki), and its visibility | cosmetic | optional, off | Photograph or film a real P1 under constant light; measure contrast |
| Q9 | **Timing edge cases**: the sickness/evolution same-minute race (real units are effectively random); the 8th poop → sick "1 min later" vs a snack → sick "next pass" | rare | deterministic order §3.3 | Sub-second-offset sweeps in the emulator (as gap-fill #3 did) |
| Q10 | **ADULT_BEST/SECRET evolution time 4095 (0xFFF)**: 02 §3.2a labels it "never", but no sentinel code is known and the Wiki 6/7-min old-age observation implies expiry | old age and egg-laying for the best adults | ordinary countdown | Run a Mametchi naturally for > 4095 awake minutes (≈5.3 adult days at 10× speed) and watch 0x04E |
| Q11 | Sound-toggle availability during animations and in the egg stage; sound setting after A+C | minor | ignored during animations; reset to ON | Emulator button scripts |
| Q12 | LCD physics: TN vs STN, response time, dot pitch (≈0.68 mm estimate) | rendering polish | τ 40/110 ms | Measure a real unit (high-speed video, calipers) |
| Q13 | **Dose constants** at 0x23B for 1- and 3-dose characters (only 0xC = 2 doses is documented), needed only to reproduce mid-treatment evolution exactly | very rare edge case | keep `dosesLeft`, clamp to the new slot's doses (§3.7) | Read 0x23B per character from the ROM table, or RAM-watch 0x048 across doses on Mametchi and Nyorotchi |
| Q14 | **Child CM threshold**: ROM ≥ 3 → Kuchitamatchi vs one hands-on tester's ≥ 2 on an original unit | evolution outcome | ROM value (≥ 3) | Scripted emulator run with exactly 2 CM as Marutchi |

**General methodology (legal and practical):**

1. **Emulator as oracle.** Build tamalib headless with a virtual clock and a stub HAL; load a **legally obtained** ROM dump; read RAM 0x000–0x27F each emulated second and decode it with the §2 map; drive buttons by script. Never commit the ROM or anything derived from its bytes (06 §11).
2. **Differential testing.** Feed identical `(minute, button)` scripts to the oracle and to the Kotlin engine and compare the semantic state vector after every minute. The conformance vectors below are a starting suite.
3. **Real or re-release devices** are useful only for presentation (timings, look, sound). The 2017+ replicas run different rules, so never use them as a mechanics reference.
4. **GPL hygiene:** tamalib is GPLv2. Use it only as an offline test oracle; do not link or copy it into the app.

### 12.1 Conformance test vectors (from executed ROM runs)

| # | Scenario | Expected result (tolerance ±1 min unless noted) | Ref |
|---|---|---|---|
| V1 | Fresh egg; clock set to 10:00; no input ever | hatch 10:05 (call immediately); poops 10:20, 10:50, 11:15; nap 10:45–10:50 (age 1); sick 10:55; evolves to CHILD ≈11:10 **still sick**, `sicknessesThisStage = 0`; dies ≈16:48 (sick count 352; neglect ≈398) | 03 §11.4, 01 §4.9 |
| V2 | Healthy BABY; 5 snacks over ~70 s crossing one minute tick | `sickCounter` 45 → 39 | 03 §6.2 |
| V3 | CHILD asleep at 20:00:01, lights left on | CM at 21:04:01; icon lit until then. With Light→OFF while asleep: no CM; ON afterwards: still no CM by 23:15. OFF at 19:55: CM at 21:04 anyway | 03 §9.2 |
| V4 | Fed BABY (hearts kept up) → CHILD; scold every call | `disciplineGate` = 2 at evolution; CHILD calls at awake min 122, 300, 601, 1261 → 100 %. Never-fed BABY: calls at 149, 301, 481 (75 %). Ignore all: 8 calls (149 … 1299), 8 DM | 03 §7.3 |
| V5 | ADULT_BEST whose evolution countdown is 0, kept alive | hunger/happy intervals at successive wake-ups: 81/91, 61/69, 46/52, 35/39, 27/30, 21/23, 16/18, 12/14, 9/11, 7/9, 6/7, 5/6, 4/5, 3/4, 3/3, then 3/3 forever | 01 §4.3 |
| V6 | ADULT_BEST: 3 CM before the countdown expires, then 5 more after | `adultCareMistakes` 0 after the first 3; death ≈2 min after the 5th old-age CM; `careMistakes` increments every time | 03 §14.1 |
| V7 | 8 poops never flushed (healthy) | sick ≈1 min after the 8th poop; `sicknessesThisStage` +1 | 03 §10 |
| V8 | CHILD sick; two medicine doses | dose 1: still sick; dose 2: cured, `sickCounter` = 990 | 03 §11.3 |
| V9 | TEEN_GOOD evolving into ADULT_MASK at 10:14 | falls asleep at once (wake hour 11) | 01 §4.9 |
| V10 | CHILD healthy, never fed (sickness suppressed) | death when `neglect` reaches 720 counted awake minutes (BABY minutes carried over) | 03 §14.1 |
| V11 | Game decisions with `rng` and `t` injected | win ⇔ `rng + t + 1 ≥ 16`, for every value pair; score = wins; ≥3 → happy +4, weight −1 | 04 §6.1.4 |
| V12 | Heart drain pattern | fed to 15: 15 → 11 → 7 → 3 → 0 + call on the 4th expiry; fed from 0 to 4: 4 → 0 silent, call one interval later | 03 §9.4 |
| V13 | Interval ≤ 14 with a meter empty | no CM ever; interval 15: CMs accrue slowly; ≥ 16: one CM per interval per empty meter | 03 §9.4 |
| V14 | Neglect table (pet starts full, no care, awake minutes) | first call / CMs in the first 12 awake h / 5th CM: CHILD 200 / 13 / 414; TEEN_GOOD 300 / 9 / 464; ADULT_BEST 324 / 8 / 500 (derived from the executed rule) | 03 §9.4 |
| V15 | Engine-only: catch-up split invariance | `catchUp(N)` then `catchUp(M)` gives the same state as `catchUp(N + M)`, including when the pet dies inside N (death time recorded once, clock still advanced). Same result whether the app was foreground (live loop) or background | §3.6 (final review) |
| V16 | Engine-only: wake-then-due-event | A pet that went to sleep with a death condition already due (or a heart timer at 0) is processed in the **same** minute as its wake-up, not one minute later | §3.3, §3.6 |
| V17 | Engine-only: sick + empty hunger | Sick CHILD with hunger 0: meal refused; two doses then a meal within the window → no CM; if the window (14 ticks) expires first → CM +1 | §3.7 |

---

## 13. IP note

- **Mechanics, numbers and rules** (timers, thresholds, state machines) are facts and functional behaviour; this spec documents them for a clean re-implementation. **Code:** write the engine from this spec. Do not embed or translate ROM code, and do not copy GPL emulator code into the app.
- **Assets must be original.** Do not use Bandai's sprites, icon artwork, printed background cards, character designs, character names (Mametchi, Kuchipatchi, Bill, …), the Tamagotchi logo or name, or the original jingles verbatim. The research files describe sprites only in words. Draw new 1-bit characters within the same constraints (16×16, 8×8 objects; 05 §B6), invent new names per slot (§1 slot IDs), and compose original beeps of similar length.
- **App name:** use the app's own name, not "Tamagotchi". "Tamagotchi" is a Bandai trademark, and the repository name "Retro-tamagochi" is fine internally but should not be the store name.
- **ROM dumps** are Bandai's copyrighted code. They may be used, if legally obtained, only offline as a measuring instrument (§12). Never ship or commit them, or binaries derived from them.
- This is engineering guidance, **not legal advice**.

---

## Sources

This spec is a synthesis. The primary sources are cited in full in files 01–06:

- `01-hardware-clock-and-time-engine.md` (§3.2 interrupts, §4.2–§4.9 time engine and scheduler, §7.2a sounds)
- `02-lifecycle-hatching-and-evolution.md` (§3.2a RAM writes, §4 growth charts, §5 character table, §6 P2, §7 death)
- `03-stats-needs-and-care-mechanics.md` (§3 stats, §6 feeding, §7 discipline, §9 calls and care mistakes, §10 poop, §11 sickness, §14 death, §15 pseudocode)
- `04-ui-buttons-menus-and-minigames.md` (§2–§5 UI, §6 minigames, §9 timing)
- `05-graphics-screen-and-retro-lcd-rendering.md` (§A7.3 layouts, §A8 animations, Part B rendering)
- `06-firmware-emulation-and-version-history.md` (§6 RAM map, §8 constants, §9 mechanics, §11 methodology, §13–§15 versions)

Key external sources: agg23/tamagotchi-disassembled (https://github.com/agg23/tamagotchi-disassembled), jcrona/tamalib (https://github.com/jcrona/tamalib), rhubarbtart P1 hacking notes (https://rhubarbtart.neocities.org/p1hackinglog.html; `tama_notes.txt`, `stats.txt`, `timeline.py`), MAME `hh_e0c6200.cpp` (https://github.com/mamedev/mame), Epson E0C6S46 Technical Manual, Tamagotchi Wiki (https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)), thaao.net (https://thaao.net/tama/p1/), mimitchi.com (https://www.mimitchi.com/html/q2.htm).

## Open questions / uncertainties

See §12 (Q1–Q14) for the full list with defaults and resolution methods. The top items are: the P2 firmware is unanalysed (Q1); the JP P1 ROM is unanalysed (Q2); animation cadence (Q3); exact game RNG feel (Q4); events in the Meter and other static-only UI behaviour (Q6); unmeasured layouts (Q7); power-save dim (Q8); same-minute races (Q9); the meaning of the 4095 countdown (Q10); mid-treatment dose constants (Q13); and the child care-mistake threshold dispute (Q14). Q5 (discipline-call window) was resolved statically in the final review. Every value marked ASSUMPTION in this file must be configurable and labelled non-canonical in code.

---

## Adversarial review log

Final adversarial review (2026-12-15). Method: every constant in §2–§8 was checked against files 01–06. The most important ones were re-checked against primary sources fetched again in this pass: rhubarbtart's `stats.txt` and `tama_notes.txt` (https://rhubarbtart.neocities.org/file/stats.txt, https://rhubarbtart.neocities.org/file/tama_notes.txt) and agg23's `tama.asm` (https://github.com/agg23/tamagotchi-disassembled, shallow clone, read only). The pseudocode was also traced by hand for logic errors. No ROM was executed in this pass, so new findings are static readings (MED-HIGH at most).

**Re-verified with no change needed:** the whole §4.3 table (sleep/wake hours, hunger/happy intervals, sickness and evolution times, doses, weights, discipline countdowns, initial discipline, game triplets as t = 8/0xB/5, bites) matches `stats.txt` exactly; every §5.2 growth-chart row matches `tama_notes.txt`; the scheduler order, the death tests (0x049 ≥ 3 before the baby check; 720; 352; 0x04F ≥ 5), the egg-flag path, the heart-loss arithmetic (`ADD MX,0xC`, carry = normal decrement, 0x213 decremented only then and floored at 0), the discipline gate (`0x214 ← 0x214 + D + 1`, carry = skip, baby skip), the P9/P10 timeouts, the care-mistake routine (0x042 always, 0x04F only when 0x050 = F and the countdown is 0), the wake handler (lights on, age +1 capped at 99, shrink only for an expired final adult), the asleep lights test (`hi ≥ 4 && hi ≠ F`), the SLEEP handler (0x204–205 ← 0 or 0x3D for the baby), the CALL_EMPTY handler (1, or 0xD for the baby), the POOP handler (reload 180/25 after the animation, clamp 8, zero 0x20D if healthy), the per-minute handler order, the meal refusal tests and the medicine routine all match the disassembly.

| # | Issue found | Severity | Resolution |
|---|---|---|---|
| R1 | §3.6 `catchUp` returned on death **before** advancing `lastProcessedEpochMs`, so the next launch would replay the same minutes (advancing the game clock twice) | bug | Fixed: always advance; death time recorded through a callback; new test V15 |
| R2 | The firmware's wake handler ends the scheduler pass (jump to 0xFD6). The catch-up loop stopped at the first `null`, so awake checks after a wake-up (a due death, heart timers, poop) were postponed by a minute in catch-up | bug | Fixed: new `settle()` runs another pass after a wake; note added to §3.3; test V16 |
| R3 | Catch-up did not handle `clockValid == false` or clock-set mode (the game clock would have advanced while it should be stopped) and did not state that `lastProcessedEpochMs` must sit on minute boundaries | gap | Fixed in §3.6 (guard, anchoring rule, live loop uses the same `settle`) |
| R4 | §6.5 snack: `sickCounter = max(0, −1)` typo | bug | Fixed to `max(0, sickCounter − 1)` |
| R5 | §7.1 decided the game round at the button press and used an undefined `guessSide`. The disassembly decides at round start (0x659, before the guess loop 0x667) | logic error | Fixed: `startRound()` / `onGuess()`; flow text and RNG row updated (MED-HIGH static) |
| R6 | Discipline-call window initial value presented as ASSUMPTION | over-cautious, now resolved | Event-3 handler 0x324–0x328 writes 0x209 ← 1: 14-tick window. §2.3, §3.5, G10, Q5 updated (MED-HIGH static) |
| R7 | Discipline-mistake saturation presented as ASSUMPTION | resolved | P10 uses the saturating routine 0xFE8–0xFEA (cap 15). §2.2, Q5 updated |
| R8 | Baby nap call motif presented as ASSUMPTION | resolved | SLEEP handler path 0x317 falls through to the same buzzer call: same motif. §3.5 updated |
| R9 | Meal: `lastFedSnack` was written only on success; the ROM writes 0x073 before the refusal tests | minor inaccuracy | §6.5 fixed (also states the test order sick → misbehaving → full) |
| R10 | Poop handler forces lights ON during the poop animation and restores them (0x329–0x333) — missing presentation rule | missing detail | Added to §3.5 (static, not executed) |
| R11 | No explicit rules for overlapping needs and sleep/sickness/evolution interactions (sick + hungry, misbehaving + hungry, both meters empty, calls pending at bedtime, poop/sickness during sleep, evolution while sick or mid-call, evolving into the night, baby vs clock, midnight, clock changes, death with a pending call) | gap | New §3.7 table; test V17 |
| R12 | Evolution while partially medicated: the ROM's dose nibble uses the *current* character's constant, which the `dosesLeft` model cannot reproduce; only 0xC (2 doses) is documented | gap | ASSUMPTION in §3.7 (keep, clamp to new dose count); new open question Q13 |
| R13 | Old-age intervals live in the mutable `params` copy; nothing said it must be persisted, so a reload from the slot table would silently undo old age | implementation trap | Persistence rule added under §4.2 |
| R14 | G01 "5 minute ticks" implied exactly 5 min after A+C; the A+C routine keeps the running seconds, so it is 4:01–5:00 | precision | G01 and §3.7 updated |
| R15 | §4.4 said "hatch at 10:00" but quoted the clock-set-at-10:00 run (hatch 10:05) | inconsistency | Fixed to match V1 |
| R16 | §3.4 stated "checks 1 and 5" for a 50 % teen as HIGH without saying it assumes gate 0; the gate is never reset | over-claim | Qualified |
| R17 | §6.4 listed sickness among the events that abort a game; sickness onset raises no event | inaccuracy | Fixed: it does not abort; the auto-restart refuses instead |
| R18 | Icon numbering differs between §6.2/§6.5 (cursor 1–8) and §9.1 (segments 0–7) without a note | confusion risk | Note added after the §6.2 table |
| R19 | §5.2 did not mention the one hands-on report of a 2-CM Kuchitamatchi on an original unit | hidden dispute | Mentioned; child CM threshold kept at ROM ≥ 3 but labelled MED-HIGH; Q14 added |
| R20 | G14 said "sick about 1 min later" while the pseudocode makes the pet sick on the next pass (seconds) | internal tension | G14 now states both, explains the minute-granular log, keeps Q9 |
| R21 | `hour` RAM listed as "set mode only"; the scheduler reads the live hour from 0x014–015 | minor | Fixed |
| R22 | The ROM's 720/352 death tests are nibble-wise, not a true `≥` | checked, harmless | Note in §8: plain `≥` is equivalent because the counters step by 1 and are tested every awake pass |

**Left open (unchanged defaults, still flagged):** Q1 P2 firmware; Q2 JP P1 ROM; Q3 animation cadence; Q4 exact game RNG feel; Q6 events during the Meter and the exact abort point inside the game; Q7 unmeasured layouts; Q8 power-save dim; Q9 same-minute races and the 8th-poop sickness delay; Q10 whether 4095 (0xFFF) is an ordinary countdown or a "never" sentinel for ADULT_BEST/SECRET (it changes whether those adults ever enter old age, lay an egg or count `adultCareMistakes`); Q11 sound toggle edge cases; Q12 LCD physics; Q13 dose constants; Q14 child CM threshold. The static findings R5–R10 should be confirmed by executing the ROM with the harness described in §12 before the engine is frozen.
