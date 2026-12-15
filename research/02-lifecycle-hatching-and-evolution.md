# Life cycle, hatching & evolution (characters per version)

> Research report 02 of the Retro-tamagochi research set.
> Scope: how the 1996–1999 Bandai Tamagotchi devices run a pet's life: egg, baby, child, teen, adult, secret and death.
> Covers what decides each evolution branch, the full character roster per version, and per-character traits
> (sleep/wake times, weights, timers, lifespans), so the mechanics can be re-implemented faithfully.
>
> **Confidence tags:** **[HIGH]** = from firmware/ROM reverse engineering or emulator source, with independent agreement.
> **[MEDIUM]** = from one ROM analysis only, from an official manual, or from consistent fan consensus.
> **[LOW]** = speculation, a single unverified fan claim, or sources that conflict.
> **Evidence class:** (a) firmware/ROM/emulator, (b) official manual, (c) fan consensus, (d) speculation/conflicting.
>
> Sprites are described in words only. No Bandai bitmaps or ROM bytes are reproduced here.

---

## 0. TL;DR for implementers

1. **The game runs on minutes, not on calendar days.** Every timer in the P1/P2 firmware is a per-minute countdown. That covers hatching, hunger and happiness heart loss, pooping, sickness, evolution and discipline. The evolution countdown is confirmed in the ROM notes to **pause while the pet is asleep** ~~and to stop while it is sick~~ (**corrected by gap-fill #3: it keeps counting while sick**). The poop timer is observed to pause during the baby's nap. *(Verifier: the ROM notes do not say that the sickness countdown `0x20d` pauses during sleep. The analyst's own `timeline.py` simulator assumes it does, so that part is MEDIUM.)* While the pet is sick, the sickness counter counts back **up**. [HIGH (a) for evolution; ~~MEDIUM for the other timers during sleep~~ **HIGH for all timers (gap-fill #3: the per-minute handler 0xC82 returns early while asleep, verified by a tamalib RAM watch over the baby nap and a Marutchi night; 01 §4.9)**]
2. **Egg:** a 5-minute countdown starts when the clock is set (or when a new egg is started with A+C on the death screen). [HIGH (a)+(b)+(c)]
3. **Baby (Babytchi / Shirobabytchi):** lives 60 awake minutes, plus a forced 5-minute nap that starts 40 minutes after hatching. It always evolves **65 minutes after hatching**. [HIGH (a)+(c)]
4. **Evolution is driven by a countdown of awake minutes, not by the time of day.** Child = 1380 awake minutes (23 h). Tamatchi = 2220. Kuchitamatchi = 1380. Maskutchi→Bill = 2880. The result is "teen at about age 3, adult at about age 6", but evolution happens at whatever clock time the countdown runs out. Usually that is mid-day, not at wake-up. [HIGH (a), matches (c)]
5. **Branch selection uses two cumulative counters, care mistakes and discipline mistakes.** In the original P1 neither is reset at evolution. The firmware scans an ordered table from worst outcome to best: if care mistakes ≥ threshold, then if discipline mistakes ≥ threshold, pick this one; otherwise go to the next row. [HIGH (a) for the mechanism; MEDIUM for the exact thresholds, which come from one disassembly]
6. **Age +1 on every wake-up**, including the baby's 5-minute nap. Age is therefore roughly "days alive". [HIGH (a)+(c): the nap wake goes through the same firmware wake handler 0xF1D that does age += 1 (gap-fill static trace); thaao P1/P2 guides say the same]
7. **Natural death:** a pet that gets sick for the **3rd time within one life stage dies**. Adults get sick on a fixed per-character awake-minute timer, so this acts as old age. An adult that cannot evolve further also dies at **5 adult care mistakes**. Mametchi's maximum works out to about age 21–22. That matches the Tamagotchi Wiki ("21–22 days on the original release"). The Wiki's Death page independently describes old age as "how long it takes for an adult's third natural sickness to occur", and puts the original's lifespans at about 7 (lowest) to about 25 (highest). [HIGH (a)+(c)]
8. **Each character's sleep and wake hours are stored in its own data block.** P1: Marutchi 20:00–09:00, teens 21:00–09:00, most adults 22:00–09:00, Maskutchi 23:00–11:00, Tarakotchi 22:00–10:00. The P2 uses the same hours in the equivalent slots. [HIGH (a)+(c)]
9. **P2 / "Shin Tamagotchi" uses the same engine with a different cast:** the same timers and the same growth-chart shape. The game and the egg differ. [MEDIUM (c), plus partial (a)] *(Verifier: DISPUTED in part. thaao.net says only Japanese Series 1 uses "V1 programming identical to the P1". It says Japanese Series 2 and the English P2 use "updated V2 programming in which care mistakes are more influential", with the V2 thresholds unknown ("???"). No ROM analysis of any P2 is public.)*
10. **The original P1/P2 have no generation counter.** The only record of a life is the final age (and weight) on the death screen. [MEDIUM (c)]

---

## 1. Hardware and firmware context (just enough to read the rest)

| Item | Value | Confidence / source |
|---|---|---|
| MCU | Epson E0C6S46 (4-bit), 32.768 kHz crystal | HIGH: MAME `tamag1.cpp` driver; TamaLIB README |
| ROM size | **6,144 instruction words × 12 bits**. The ROM file is 0x3000 = **12,288 bytes** because each 12-bit word is padded to 2 bytes. *(Verifier correction: an earlier draft said "12,288 instruction words".)* | HIGH: MAME `e0c6s46.cpp` ("E0C6S46: 6144x12 ROM, 640x4 RAM"); MAME `tamag1.cpp` `ROM_LOAD("tama.bin", 0x0000, 0x3000 ...)`; rhubarbtart ROM dump log ("12288 bytes … each instruction in the ROM is exactly 2 bytes") |
| MAME's ROM | Listed as **"Tamagotchi (USA)" (Bandai, 1997)**. This is the English P1 ROM, with **Bill** as the secret character. | HIGH: MAME source; rhubarbtart (character index `0xB = Bill`) |
| LCD | 32×16 dot matrix (16 COM × 40 SEG; 32 columns visible), plus 8 icon segments | HIGH: MAME driver comments `32x16 LCD screen` |
| Program structure | A main-loop state machine (egg state, post-hatch state, and so on). A 1-minute clock interrupt sets flags. Each minute the loop checks heart decrements, sickness, poop, evolution and death. | MEDIUM–HIGH: rhubarbtart P1 hacking log |
| Number format | Age, weight and clock seconds/minutes are stored in **decimal (BCD)** nibbles. *(Verifier: the hacking log says "very few things in the Tama program are done in decimal mode". The claim that "most minute counters" are BCD is not supported, so that part was removed.)* | HIGH for age/weight/clock: rhubarbtart notes and hacking log |
| Per-character data | Each character has a ~26-nibble data block (RAM `0x230–0x249`). It is loaded through a jump table when the character is created or evolves. It holds wake hour, sleep hour, hunger/happy loss intervals, sickness interval, shots to cure, min/max weight, evolution countdown, discipline countdown, initial discipline, minigame parameters and bites per meal. | HIGH (a): rhubarbtart `tama_notes.txt`, `stats.txt` |

Key reverse-engineered RAM variables used in this report (English P1 ROM, from rhubarbtart's `tama_notes.txt`, evidence class (a)):

| RAM | Meaning |
|---|---|
| `0x040` / `0x041` | Hunger / happiness (hearts) |
| `0x042` | **Care-mistake counter** (cumulative from hatch; used for growth). **Gap-fill #2:** never cleared at hatch → Marutchi or at any evolution; only a power-on/new egg clears it. Executed: 0x042 = 2 survived Marutchi → Tamatchi → Mametchi. Babytchi cannot add to it (0xFCA), so in practice it starts counting at Marutchi. Increments when hunger or happy sit empty, or when lights are left on at bedtime. |
| `0x043` | Discipline (internal 0–15, shown as 0/25/50/75/100 %) |
| `0x046/0x047` | Weight (decimal) |
| `0x048` | Sick flag |
| `0x049` | **Number of sicknesses in the current life stage.** Reset on evolution. **Reaching 3 kills the pet.** |
| `0x04a` | Asleep flag; `0x04b` lights on/off |
| `0x04d` | Poops on screen |
| `0x04e` | Flag set when an adult (other than a Bill-track Maskutchi) outlives its own "evolution countdown". Meaning unclear; the analyst guessed "will lay an egg after it dies". |
| `0x04f` | **Adult care-mistake counter** for adults that cannot evolve. **Reaching 5 kills the pet.** **Gap-fill #2 (firmware 0xFDF–0xFEB, ROM executed):** 0x04F is incremented **in addition to** 0x042, and only when 0x050 = F (final adult, so not the Bill-track Maskutchi) **and** the evolution countdown 0x210–212 has reached 0 (the same moment the egg flag 0x04E is set). Executed on Mametchi: 3 care mistakes during the countdown left 0x04F = 0. After expiry, each mistake raised both counters, and the pet died 2 min after the 5th. A newly evolved adult is therefore safe from this death until its "old age" (Mametchi 4,095 awake min, about 5 days). |
| `0x050` | Which growth-chart vector to use at the next evolution (7 vectors) |
| `0x051` | **Discipline-mistake counter** (cumulative) |
| `0x054/0x055` | Age (decimal) |
| `0x05d` | Character index: 1 Babytchi, 2 Marutchi, 3 Tamatchi, 4 Kuchitamatchi, 5 Mametchi, 6 Ginjirotchi, 7 Maskutchi, 8 Kuchipatchi, 9 Nyorotchi, A Tarakotchi, B Bill |
| `0x07c` | **Hatch countdown.** Initialised to **5**, decremented once per minute after the clock is set. Hatches at 0. |
| `0x206/0x207` | Minutes to next poop: starts at 15; reloads to 25 for the baby and 180 otherwise |
| `0x20d–0x20f` | Sickness countdown. Counts down while healthy and **back up while sick**. At 0 the pet becomes sick. |
| `0x210–0x212` | **Evolution countdown in awake minutes.** Does not decrement while asleep. ~~or while sick~~ **It does decrement while sick** (gap-fill #3: both branches of 0xCBC reach 0xCC7; a sick Marutchi evolved on schedule in tamalib). |
| `0x213/0x214` | Discipline-call countdown and gate (see §4.3) |
| `0x215` / `0x216–0x217` | Baby nap length (5) / baby nap start (40 min after hatch) |
| `0x230–0x233` | Wake hour / sleep hour (set to 0xFF for Babytchi, which has no schedule) |

Sources: https://rhubarbtart.neocities.org/p1hackinglog.html, https://rhubarbtart.neocities.org/file/tama_notes.txt, https://rhubarbtart.neocities.org/file/stats.txt, https://github.com/mamedev/mame/blob/b205a9f0f266d1dbb96bc9249a0405689ebc3491/src/mame/bandai/tamag1.cpp, https://github.com/jcrona/tamalib

---

## 2. Version map: which device has which roster and which ROM

| Release | Region / date | Program | Baby → Child → Teens | Adults (6) | Secret | Notes |
|---|---|---|---|---|---|---|
| **Tamagotchi** (1st, "P1", later "Gen 1") | JP 23 Nov 1996 [HIGH] | P1 | Babytchi → Marutchi → Tamatchi / Kuchitamatchi | Mametchi, Ginjirotchi, Maskutchi, Kuchipatchi, Nyorotchi, Tarakotchi | **Oyajitchi** (JP only) | Death screen: ghost over a gravestone [MEDIUM] |
| Tamagotchi (English P1) | US 1 May 1997 per Wikipedia, or 28 May 1997 per Tamagotchi Wiki [conflict, LOW on exact day]. Europe 1997. | P1 (English text; MAME "Tamagotchi (USA)") | same | same | **Bill**, in the same slot as Oyajitchi. Its official Japanese name is "Sam" (サム). Before that it was colloquially called "Gaijintchi" (mimitchi.com uses "Gaijintchi/Bill"; Tamagotchi Wiki "Bill"). | Death shown as an **angel flying among stars** instead of a ghost and gravestone [MEDIUM–HIGH: thaao, Tamagotchi Wiki] |
| **Shin Tamagotchi / "Shinshu Hakken!! Tamagotchi"** ("New Species Discovered", "P2", later "Gen 2"), Japanese Series 1 | JP ~Jan/Feb 1997 [MEDIUM; sources give 31 Jan or Feb 1997] | P2 | Shirobabytchi → Tonmarutchi → Tongaritchi / Hashitamatchi | Mimitchi, **Pochitchi**, Zuccitchi, Hashizoutchi, Kusatchi, Takotchi | **Sekitoritchi** | Solid black egg with a glint [MEDIUM] |
| Shin Tamagotchi, Japanese Series 2 | JP 1997 | P2 variant | same | Mimitchi, **Nyatchi** (replaces Pochitchi), Zuccitchi, Hashizoutchi, Kusatchi, Takotchi | **Charitchi** | Black egg with white circles/spots [MEDIUM] |
| English P2 (US "second wave", the later "Gen 2") | US fall 1997 [MEDIUM] | P2 (English) | same | as Japanese Series 1 (Pochitchi) | **Zatchi** (Japanese name ベーダーちゃん "Vader-chan" per thaao) | Black-and-white checkered egg [MEDIUM]. Death screen shows a **UFO in space**, not an angel (Tamagotchi Wiki) [MEDIUM]. thaao says this release uses "V2 programming" (see TL;DR 9). |
| Re-releases: 20th anniversary (JP 2017), global Gen 1/Gen 2 replicas (2018), 2023 "Original Tamagotchi" relaunch | 2017–2023 | **Re-programmed replicas**, not the original ROM on the original chip [MEDIUM] | same rosters (P1 replica: Oyajitchi in JP / Bill in EN; P2 replica secret: Zatchi) | same | — | More frequent misbehaviour, explicit discipline mistakes, death from too many snacks, slightly different timings (§9) |

**Names in the task brief that are not part of the 1990s P2:** I found no 1996–1999 source listing "Debatchi" or "Gozarutchi" in the P1/P2 rosters. *(Verifier: confirmed by the Tamagotchi Wiki. Debatchi debuted on Keitai Kaitsuu! Tamagotchi Plus (JP) / Tamagotchi Connection V2 (international), and Gozarutchi on the Tamagotchi Connection/Plus (2004). Both are 2004–2005 characters.)* **[HIGH that they are not P1/P2.]** All P2 names in the table above are verified against thaao.net and mimitchi.com.

Sources: Wikipedia "Tamagotchi" https://en.wikipedia.org/wiki/Tamagotchi; thaao.net P1/P2 pages http://thaao.net/tama/p1/?p=chara, http://thaao.net/tama/p2/?p=chara, http://thaao.net/tama/p2/?p=guide; mimitchi.com https://mimitchi.com/html/q2.htm, https://mimitchi.com/html/q13.htm, https://mimitchi.com/html/q14.htm; rorystamalog P2 guide https://rorystamalog.blogspot.com/p/tamagotchi-p2-guide.html; Kotaku / Gamescrobbler "Tamagotchi Gen 2" listing (date conflict).

---

## 3. Life-cycle phases on the original P1 (English ROM), step by step

### 3.1 Power-on and egg

* Batteries in (or reset button) → display test → the clock must be set (A = hours, B = minutes, C = confirm). The egg does nothing until the clock is valid. [HIGH (a)+(c): RAM `0x03c` "clock valid" flag; rory's guide]
* **Hatch countdown = 5 minutes.** RAM `0x07c` is set to 5 and decremented **once per minute after the clock is set**. At 0 the egg hatches, and the variable is then parked at `F`. [HIGH (a): rhubarbtart notes; (b)(c): manual and every fan guide say "5 minutes"]
  * Implementation detail: since the decrement happens on the minute tick, the real delay is "5 clock-minute rollovers". Setting the clock resets seconds, so this is effectively exactly 5:00. [MEDIUM]
  * Later 90s devices: **Angel 5 min** (Angel RAM `0x07c` also starts at 5) [HIGH (a)]. **Mori de Hakken 3 min** (`0x07c` = 3) [HIGH (a)]. Mimitchi.com says the Angel's opening object (Obaketchi in Japan, a spaceship in the US) turns into the baby "after 5 min" [MEDIUM (c)].
* **Egg graphic:** a single egg sprite, ~~roughly 16 px tall~~ **10 px wide × 11 px tall, rows 2–12, with a 2-frame sway (the whole egg shifts sideways by about 1 px)** (gap-fill #2: measured by rendering the P1 ROM in tamalib; agrees with 05 §A7.2), centred on the 32×16 matrix. **P1:** the Japanese egg is white with black spots and the Western egg is black with white spots (thaao P1 guide) [MEDIUM (c)]. **P2:** on the English P2 it has a white-and-black checkered pattern, on Japanese P2 Series 1 it is solid black with a glint, and on Series 2 it is black with white circles (thaao P2 guide) [MEDIUM (c)]. It **wobbles left/right** (two- to three-frame sway) until it hatches. At hatching the shell breaks with a short jingle and the baby appears. [MEDIUM (c); pixel-exact shapes are not documented here on purpose]
* **A+C on the death screen** starts a new egg **without resetting the clock**, so the 5-minute countdown starts immediately. [HIGH (b)(c): thaao, mimitchi tamainfo] The reset button on the back also starts a new egg, but the clock must then be set again. [MEDIUM (c)]

### 3.2 Baby stage: Babytchi (P1) / Shirobabytchi (P2)

ROM data block for Babytchi, from rhubarbtart's `stats.txt` [HIGH (a)]:

| Field | Value |
|---|---|
| Wake / sleep | none (0xFF). The baby has a scripted nap instead. |
| Hunger heart loss | every **3 min** (timer starts at 0 on hatch, so the first loss is immediate and then reloads to 3) |
| Happy heart loss | every **4 min** (first one 2 min after hatch) |
| Sickness interval | **45 awake min, loaded at hatch** (gap-fill #3, executed). With no snacks: sick at hatch + 50 min (nap included) |
| Shots to cure | 2 |
| Weight | min 5 = max 5 (weight never changes as a baby) |
| Evolution countdown | **60 awake minutes** |
| Discipline | none (no discipline calls as a baby) |
| Bites per meal | 4 |

Observed baby timeline on original hardware, all on exact minute boundaries [HIGH: tamapalace (c), thaao (c), consistent with the ROM model (a)]:

| Minutes after hatch | Event |
|---|---|
| 0 | Hatches. Hearts start empty or almost empty and drain fast (1 hunger heart per 3 min, 1 happy heart per 4 min). |
| 15 | **First poop.** Poop timer starts at 15 and reloads to 25 for the baby. |
| 50 (no snacks) / ~33 (observed) | **Gets sick** (needs 2 shots). The originals do not beep for sickness. **RESOLVED (gap-fill #3, ROM executed in tamalib):** the hatch routine loads 0x20D = **45** (pc 0x0099 from table 0x238). It falls 1 per awake minute and is frozen during the nap, so an untouched baby is sick at **hatch + 50 min** (after the nap). Poop on screen does not speed it up. Each snack eaten while healthy takes **1 more minute** off (03 §6.2), so the observed "33 min" = 45 − 12 means about 12 snacks before minute 33 (the usual way owners refill the baby's 4-min happy meter). [FW] HIGH for 45/50; the 33 is a care-dependent observation |
| 40 | **Falls asleep (nap)**. ROM nap start = 40, length = 5. |
| 45 | Wakes. **Age becomes 1** (age increments on every wake-up, naps included). Second poop: the 25-minute poop timer is paused during the nap, so it lands at 45 instead of 40. |
| **65** | **Evolves to Marutchi / Tonmarutchi**, always, whatever the care. That is 60 awake minutes plus the 5-minute nap. |

Notes:
* The baby stage cannot branch. ~~**DISPUTED:**~~ **RESOLVED (gap-fill #3, ROM executed): baby care cannot add care mistakes.** The scheduler skips CM booking for Babytchi (0xFCA). The baby's call window runs only 0xD → 0xF (≈ 2 min) and lights during the nap never advance. An untended baby reached Marutchi with 0x042 = 0. One carry-over: if a heart timer expires at the evolution minute while the meter is still empty, the new Marutchi call gets a full 14-min window, and that one does count (observed: CM at Marutchi + 15 min). 0x042 is not cleared at evolution, but it cannot be non-zero before Marutchi. The original question was whether care mistakes made as a baby count toward the Marutchi→teen decision. The draft claimed they do because `0x042` is cumulative. But the ROM notes only say it is never reset *at evolutions the analyst forced in MAME*. They do not say whether it is cleared when Marutchi is created. thaao (P1 and P2 Babytchi pages) says Babytchi is a "practice mode" where "nothing that happens to it during this stage affects its later life", and that "its status will be the same no matter how it was cared for". The baby hatches with 0 hearts, so counting baby mistakes would penalise every owner. [LOW either way; needs an emulator test]
* On the **original** (not the replicas), feeding the baby snacks continuously is the only way it can die (Tamagotchi Wiki, Babytchi page and 1996 Pet page "Rerelease differences"). [MEDIUM (c)]
* Sprite: Babytchi is a tiny solid-black round blob, ~~about 8×8 px~~ **6 × 6 px (squash frame about 8 × 3)** (gap-fill #2: measured by rendering the P1 ROM in tamalib; agrees with 05 §A7.2), with two white eye dots, bouncing on the floor line (bottom rows 13–15 in the squash frame). Shirobabytchi (P2) is the white/outlined version of the same blob. [MEDIUM (c)]

### 3.2a RAM written at new egg, hatch and each evolution (gap-fill #3)

**Method:** the P1 ROM image (rebuilt from agg23's annotated disassembly) was run in a patched tamalib that logs every RAM write together with the writing PC. These are measured values, not inferences. [FW] HIGH unless noted.

**New egg** (reset, or A+C on the death screen, both of which re-initialise RAM; routine 0x761–0x791):

| RAM | Value | Meaning |
|---|---|---|
| 0x05D / 0x05E | 0 / 1 | character = egg; animation id |
| 0x040 / 0x041 | **1 / 1** | hunger / happy: below one heart, so the meter shows 0 hearts (display ⌊(v+1)/4⌋) |
| 0x042, 0x043, 0x048–0x04A, 0x04C–0x051, 0x05C | 0 | CM, discipline, sickness, sleep, poop, flags, vector, DM, event |
| 0x04B | F | lights on |
| 0x046–047 | 5 | weight 5 |
| 0x054–055 | 0 | age |
| 0x200–201 / 0x202–203 | **0 / 2** | hunger timer already expired; happy timer 2 min |
| 0x204–205 | FF | lights counter idle |
| 0x206–207 | **15** | first poop after 15 awake min |
| 0x208, 0x209, 0x20A–C | 0 | no calls, neglect 0 |
| 0x20F, 0x212 | F | sickness and evolution counters parked at 0xF00 so nothing fires in the egg |
| 0x215 / 0x216–217 | 5 / **40** | Babytchi nap length / nap start |
| 0x214 | 0 (from the full RAM clear) | discipline gate; **not** part of the egg routine |

**Hatch** (when 0x07C reaches 0, 5 min after the clock is set): 0x05D ← 1; table copied to 0x230–0x249; **0x210 ← 60**, **0x20D ← 45** (both via the copy routine at 0x0099); 0x213 ← F (no discipline calls). In the same second the scheduler sees 0x200 = 0, reloads it to 3, takes hunger 1 → 0 and raises the first call (the 2048 Hz hatch tone is followed straight away by the call motif, 01 §7.2a). Happy stays 1 until 0x202 runs out 2 min later. **Not written at hatch:** 0x206 (15 from the egg routine), 0x214, weight (5 = Babytchi min = max).

**Evolution** (event 5; writes logged for Babytchi→Marutchi, Marutchi→Tamatchi, Tamatchi→Maskutchi, Maskutchi→Bill):

| RAM | At evolution | Evidence |
|---|---|---|
| 0x050 | new chart vector (1, 2/3, 6, F for Bill/final) | pc 0x036A |
| 0x05D | new character | pc 0x036C |
| 0x049 sicknesses this stage | **← 0** | pc 0x0DD5 |
| 0x230–0x249 | new parameter block | pc 0x1571… |
| 0x210–212 | ← new evolution time (Marutchi 1380, Tamatchi 2220, Maskutchi 2880, Bill 0xFFF = never) | pc 0x0099 |
| 0x20D–20F | ← new sickness time (Marutchi 990, Tamatchi 1656, Maskutchi 2592, Bill 3900) **only if the pet is healthy**. If it is sick it stays sick and the counter keeps counting up | pc 0x0099; sick case logged with no write |
| 0x213 discipline countdown | ← 0x243 (Marutchi 6, Tamatchi 6, Maskutchi 7, Bill F) | pc 0x0DF2 |
| 0x043 discipline | **← 0x244** (0 for Marutchi, type-2 Tamatchi, Maskutchi), then type-specific: type-1 Tamatchi got **8 (50 %)**, Bill **F (100 %)**. The meter **does not carry over** | pc 0x0DF6 / 0x0DFD |
| 0x046–047 weight | **max(current, new minimum)**: 5 → 10 (Marutchi), 25 kept (teen min 20), 1 → 30 (Maskutchi), 30 kept (Bill) | pc 0x009B/0x009D, only written when below the minimum |
| 0x040 / 0x041 hearts | unchanged | — |
| 0x200 / 0x202 heart timers | unchanged; reload with the new interval at their next expiry | — |
| 0x206 poop timer, 0x04D poop count | unchanged | — |
| 0x208 / 0x209 call windows, 0x20A neglect, 0x204 lights | unchanged | — |
| 0x042 CM, 0x051 DM | **unchanged (cumulative)**, confirmed by execution: CM = 2 and DM = 1 survived Marutchi → Tamatchi | — |
| 0x04F adult CM, 0x04E | unchanged | — |
| 0x214 discipline gate | **unchanged**. Only the full RAM clear zeroes it, so it starts at 0 for every new egg | — |

Edge cases seen: (1) if the new character's sleep window contains the current hour, it falls asleep on the next pass and the bedtime lights counter starts (Tamatchi → Maskutchi at 10:14); (2) when evolution and the natural-sickness zero fall in the same minute, the result depends on a sub-second race between the ISR and the scheduler (01 §4.9). [FW] HIGH

### 3.3 Child stage: Marutchi (P1) / Tonmarutchi (P2)

| Field (ROM) | Marutchi |
|---|---|
| Sleep / wake | **20:00 → 09:00** |
| Hunger / happy heart loss | 50 / 60 min |
| Sickness interval | 990 awake min |
| Evolution countdown | **1380 awake min (23 h)** |
| Discipline-call countdown | every 6 heart decrements |
| Initial discipline | 0 % |
| Min / max weight | 10 / 99 |
| Shots | 2; bites 4 |

* **When does it evolve?** When 1380 awake (and not-sick) minutes have elapsed, at any clock time. Marutchi is awake 11 h a day (09–20), so this is usually **on the 3rd calendar day, around mid-day**, giving the folk rule "teen by age 3". Example: hatch at 10:00 → Marutchi at 11:10 on day 0 → teen at about 12:10 on day 2, age 3. [HIGH for the mechanism (a); the example is our derivation]
* Some fan pages say "child lasts 48 h" or "49 h". These are averages of the same awake-minute rule. [Consistent]
* Sprite: Marutchi is a plain round ball, ~~about 12–14 px~~ **about 10 px wide × 8–9 px tall** (gap-fill #2: measured by rendering the P1 ROM in tamalib; agrees with 05 §A7.2), with eyes and a small mouth and no limbs. Tonmarutchi is a similar round body with a small pointed top. [MEDIUM (c)]
* Bedtime handling: when it falls asleep with the light on, it calls. Turn the light off within the window, or it counts as a care mistake. The light turns back on automatically at wake-up. [HIGH (c)] The ROM analyst believes the hunger/happy care-mistake window is **14–15 minutes** after the attention icon lights, and the **lights window ~64 minutes** (a care mistake only after about an hour of lights on; clamped to one mistake). [~~MEDIUM (a); this conflicts with the fan "15 minutes for lights" rule (c).~~ **RESOLVED by gap-fill #3 (ROM executed): 64 min** from falling asleep (counter 0x204–205 zeroed at bedtime, CM at 0x40). Light→OFF must be chosen *after* the pet is asleep, and turning the lights ON again does not re-arm the counter (03 §9.2). The Angel notes describe the same counter ("hits 4 (= 60 minutes)", i.e. 0x40 = 64 min). HIGH (a)]

### 3.4 Teen stage: Tamatchi / Kuchitamatchi (P1); Tongaritchi / Hashitamatchi (P2)

| Field (ROM) | Tamatchi | Kuchitamatchi |
|---|---|---|
| Sleep / wake | 21:00 → 09:00 | 21:00 → 09:00 |
| Hunger / happy loss | 75 / 85 min | 75 / 85 min |
| Sickness interval | 1656 awake min | **660** awake min (sickly) |
| Evolution countdown | **2220 awake min (37 h)**, about 3 days at 12 awake h/day | **1380 awake min (23 h)**, about 2 days |
| Discipline countdown | 6 heart decrements | 6 |
| Initial discipline shown | 0 %, but **50 % for a "type-1" teen** | 0 %, 50 % for type 1 |
| Min weight | 20 | 20 |
| Shots / bites | 2 / 2 | 2 / 4 |

* Each teen exists in **two hidden variants ("type 1" / "type 2")** with identical sprites. The variant only chooses which growth-chart vector is used for the adult decision. **Type 1** = fewer than 3 discipline mistakes during the child stage; it starts the teen stage showing 50 % discipline. **Type 2** = 3 or more (in practice, never disciplined as a child). [HIGH for the existence of two variants (a)(c); MEDIUM for the exact thresholds (a)]
* Timing cross-check: mimitchi.com (1990s guide) says the legged teen (Tamatchi) "lasts about 72 hours, evolution around age 6–7", and the beaked teen (Kuchitamatchi) "changes about 48–52 hours later". This matches 2220 and 1380 awake minutes. [HIGH, (a)+(c) agree]
* Sprites: Tamatchi is a round body with two short feet. Kuchitamatchi is a round body with a prominent beak/lips. Tongaritchi has a pointed head. Hashitamatchi is a round body with a beak. ~~All about 14–16 px.~~ **Tamatchi about 12 × 11 px (ROM render, rows 3–13), Kuchitamatchi about 13 × 11** (gap-fill #2: measured by rendering the P1 ROM in tamalib; agrees with 05 §A7.2). [MEDIUM (c)]

### 3.5 Adult stage

Adults have an "evolution countdown" too. For adults that cannot evolve, reaching it does **not** change the character. It switches the pet into **"old age" mode**: from then on, at every wake-up the hunger and happy loss intervals shrink by about ¼, and an end-of-life flag (`0x04e`) is set. [HIGH (a): rhubarbtart notes, `timeline.py`'s `do_f3d` = `x − floor(x/4)` per wake-up]

Example (Mametchi hunger interval, minutes): 81 → 61 → 46 → 35 → 27 → 21 → 16 → 12 → 9 → 7 → 6 → 5. Once the intervals drop to 14 minutes or less, the firmware can no longer register hunger/happy care mistakes (each empty-meter expiry restarts the 14-minute call window; see 03 §9.4). This is the "oldie strat" the analyst found. [HIGH (a); the Tamagotchi Wiki Death page independently describes the same effect]

*Verifier notes on §3.5:*
* **Trigger of the shrinking: RESOLVED (gap-fill static trace of the P1 disassembly, agg23 `tama.asm`, https://github.com/agg23/tamagotchi-disassembled) [FW] HIGH.** The shrink routine at **0xF3D** has exactly two call sites, 0xF31 (hunger interval 0x234–235) and 0xF33 (happy interval 0x236–237). Both sit in the **wake-up handler** (0xF1D–0xF34), which runs when a sleeping pet reaches its wake hour, or when Babytchi's nap counter 0x215 reaches 0. That handler: lights on (0x04B ← F), awake (0x04A ← 0), **age +1** (0x054–055, BCD, capped at 99), then **only if 0x050 = 0xF (final stage, no further growth chart) and the 3-nibble evolution countdown 0x210–212 = 0**, it applies `v ← v − ⌊v/4⌋` to both reload intervals. So the trigger is **(A): every wake-up after the adult's evolution countdown has expired**. It is not tied to sickness (B or C). The "first gets sick" and "sick from old age" phrasings are coincidences of timing: for Mametchi the first natural sickness (3900) falls just before the countdown (4095).
* **The countdown does not reload.** The evolution countdown is written only by the character loader at 0xDE0–0xDE9 (copying 0x240–242 → 0x210–212 at hatch/evolution). For a final-stage pet the scheduler at 0xF76–0xF7F merely sets the egg flag 0x04E = F when it is 0; the per-minute decrement (0xCC7) floors at 0. So once expired it stays 0, and the shrink repeats at **every** later wake-up, including wake-ups forced by setting the clock (the oldie strat). [FW] HIGH. *(03's pseudocode assumption that it reloads is therefore wrong for P1; the 0x04E flag and the shrink both stay armed for life.)* The same final-stage + expired-countdown test gates the adult death counter 0x04F (routine 0xFDF).
* **Floor of the interval: RESOLVED, no explicit floor or step limit [FW] HIGH.** The routine is just two `RRC` pairs, `AND B,3` and a two-nibble subtract, i.e. exactly `v − ⌊v/4⌋` on the 8-bit value, with no compare, clamp or counter. It therefore keeps iterating down to the fixed point **3** (⌊3/4⌋ = 0). Mametchi: hunger 81 → 61 → 46 → 35 → 27 → 21 → 16 → 12 → 9 → 7 → 6 → 5 → 4 → **3**; happy 91 → 69 → 52 → 39 → 30 → 23 → 18 → 14 → 11 → 9 → 7 → 6 → 5 → 4 → **3**. The 12-entry vectors in `stats.txt` are just how many steps `rip.py` printed. **The Wiki's "6 / 7 min cap" is Mametchi's value after 10 shrinks.** A naturally ageing Mametchi reaches the countdown after 4095 awake min (≈ day 5.3 of adulthood) and dies at its 3rd natural sickness after ≈ 3 × 3900 = 11 700 awake min (≈ day 15). That is ≈ 10 old-age wake-ups, so 6/7 is the last value players observe without the clock trick. (01 §4.3's "use the final vector entry as floor" and 06 §10's "DISPUTED" are superseded; implement no floor and let 3 be the fixed point.)

See §5 for each adult's table and §7 for the death rules.

### 3.6 Secret / special stage

* Only one P1 path exists: **Maskutchi → Oyajitchi (JP) / Bill (EN)**.
* Only a Maskutchi that came from a **type-2 Tamatchi** can transform. In the English ROM, this Maskutchi is excluded from the adult care-mistake death counter `0x04f`, and its own countdown of **2880 awake minutes (4 days at 12 awake h/day, 11:00–23:00)** triggers the change. Since Maskutchi becomes adult around age 6, Bill appears around **age 10** (ages 9–12 in practice). [MEDIUM (a): the analyst states this is "still my theory" — "once 4 days have passed since getting the Masktchi from type-two Tamatchi, it will always evolve"; (c) mimitchi: "usually around age 10, between 9 and 12; if not by 12, it won't"; thaao: secret occurs "between ages 8 and 12"; Tamagotchi Wiki Maskutchi page: "must be raised from a type two Tamatchi and received continued care until 4 days have passed. Around age 9 and 10, it will evolve into the secret character **regardless of quality of care**"; Wiki Oyajitchi page: "will always evolve into Oyajitchi around the age of 10 as long as it doesn't die"]
  * **DISPUTED age:** the Tamagotchi Wiki **Bill** page and Tamavault say "around age 14–15 on the original releases, 10–12 on the rereleases". The Bill page also claims a "0–1 care mistakes, no discipline mistakes" condition as Maskutchi. That contradicts the Wiki's own Maskutchi and Oyajitchi pages, mimitchi's 1990s first-hand logs (9–12) and the ROM model (about 10–11). We keep about 10 and rate the 14–15 figure LOW.
* **Sickness as an omen:** Maskutchi's sickness interval (2592 awake min) runs out about 288 awake minutes (≈5 h) before its 2880-minute evolution countdown. So the Bill-track Maskutchi reliably **gets sick shortly before transforming**. This matches the 1990s lore that "sickness signals the change, that day or the next morning". [HIGH: (a) numbers + (c) lore agree]
* P2 equivalent: **Zuccitchi → Sekitoritchi (JP S1) / Charitchi (JP S2) / Zatchi (EN)**, at ages ~9–12, most often ~10. [MEDIUM (c)]

---

## 4. Evolution logic (what decides each branch)

### 4.1 The two counters

| Counter | Increments when | Reset at evolution? (original P1) |
|---|---|---|
| **Care mistakes** (`0x042`) | Hunger or happiness is empty and the call is not answered within the window (analyst: ~14–15 min after the attention icon lights). Lights left on after bedtime (analyst: ~60–64 min; fans (thaao): 15 min; the Tamagotchi Wiki Care page notes that "on certain releases the attention icon will remain on for an hour before a care mistake occurs"; the Angel ROM uses the same 0x40 counter, "60 min") — ~~DISPUTED~~ **resolved for the P1: 64 min (gap-fill #3, ROM executed; 03 §9.2)**. Sickness itself is **not** a care mistake in the ROM notes. | **No.** Cumulative from hatch; never observed resetting under MAME. Tamagotchi Wiki: "in the original Tamagotchi … care mistakes carry over". |
| **Discipline mistakes** (`0x051`) | A misbehaviour ("discipline") call is ignored instead of scolded. | **No**, cumulative. |
| Adult care mistakes (`0x04f`) | Same triggers, but only for adults that cannot evolve, **and only after their evolution countdown has expired** (gap-fill #2, ROM executed). 0x042 keeps counting too. | Separate counter. **5 = death.** |

[HIGH (a) for counter existence and growth use; MEDIUM (a) for the exact windows; (c) Tamagotchi Wiki "Care" page via search]

Weight, hunger level at evolution time, number of sicknesses and the game score are **not** inputs to the P1/P2 growth decision. Only the two counters (plus the teen variant) matter. [HIGH (a)] Weight is only clamped to the new character's minimum. [MEDIUM]

> Important correction to older fan charts: many 1990s/2000s charts describe the original P1/P2 in terms of the **discipline percentage at evolution** (100 % → Mametchi, 75 % → Ginjirotchi, ≤50 % → Maskutchi …). Some also claim discipline mistakes only exist on the 2018 replica. The ROM analysis shows that the original English P1 **does** count discipline mistakes and branches on that count. In the original the pet misbehaves exactly enough times to fill the bar (4 answered calls = 100 %), so "% at evolution" and "number of ignored calls" are strongly correlated. That is why the old percentage charts mostly work. **Implement the counter-based rule.** [HIGH (a) for the mechanism; the conflict is documented between thaao "Classic" vs "Rerelease" columns]

### 4.2 Table scan algorithm (as reverse-engineered)

```
// Pseudocode, faithful to rhubarbtart's description of the P1 ROM routine.
// vector = list of (minCare, minDisc, resultCharacter, nextGrowthChart), ordered WORST → BEST.
fun pickNext(vector, careMistakes, disciplineMistakes): Entry {
    for (e in vector) {
        if (careMistakes >= e.minCare && disciplineMistakes >= e.minDisc) return e
    }
    return vector.last()      // best outcome = the row with (0,0)
}
```

Each vector has up to 7 entries. The first row is the worst outcome with the highest thresholds. The last row is the best outcome with zero thresholds. Writing the charts as "<" and "≥" bands is equivalent. [HIGH (a)]

### 4.3 How many discipline calls happen (needed to understand the discipline thresholds)

From the analyst's model of the discipline gate (`0x213` countdown + `0x214` accumulator), re-implemented by us to count calls [MEDIUM (a)]:

* A discipline **check** happens every N heart decrements (hunger or happy): **N = 6** for child/teen, **N = 7** for Ginjirotchi, Maskutchi, Nyorotchi and Tarakotchi. Mametchi and Kuchipatchi start at 100 % and never call. Babytchi never calls.
* At each check: `m214 = discipline + m214 + 1`. If `m214 > 15`, the check is skipped (`m214 &= 0xF`). Otherwise the pet misbehaves. Scolding adds +4 internal (25 %), capped at 15 = 100 %.
* Result with perfect scolding, starting at 0 %: calls on checks 1, 2, 3 and then 9 → **exactly 4 calls → 100 %**. After that the pet never misbehaves again. Starting at 50 % (type-1 teen): calls on checks 1 and 5 → **2 calls**. This matches the 1990s observation "discipline every time it calls, which is 2 times after it has legs" (mimitchi tamatip) and thaao's "the original misbehaves exactly enough times to fill the bar".
* If calls are ignored, discipline stays at 0 and the gate passes on almost every check (`m214` = 1, 2, … 15). *(Verifier: re-running `utils.shouldDiscipline` shows the 16th consecutive check overflows (m214 = 16 → 0) and is skipped, so it is "15 of every 16 checks".)* An ignored child therefore racks up a discipline mistake roughly every 6 heart drops (Marutchi: ~every 2.7 awake hours, ≈8 mistakes over the child stage).
* Marutchi sees about 50 heart drops in its 1380 awake minutes, so about 8 checks. Under this model a diligent owner sees **3 Marutchi calls** (the 4th usually lands in the teen stage). **DISPUTED:** the Tamagotchi Wiki (1996 Pet page) says "Marutchi and Tonmarutchi will make four discipline calls, while a teen who began with 50% discipline will make two". The model also assumes `m214` starts at 0. The analyst notes that `m214` is probably *not* reset at evolution, so actual call times can shift. [MEDIUM] **RESOLVED (gap-fill #2, P1 ROM executed):** `m214` (0x214) is never reset, and the gate also runs silently during the baby stage. A fed Babytchi hands Marutchi 0x214 = 2, which gives **4 calls** when every call is scolded (awake min 122, 300, 601, 1261; 100 %). Only a never-fed baby (0x214 = 0) gives 3. The Wiki's "four discipline calls" is therefore the normal case. HIGH
* *(Verifier: the "4 calls from 0 %" and "2 calls from 50 %" sequences were reproduced exactly with the analyst's `shouldDiscipline` function: checks 1, 2, 3, 9 and checks 1, 5. They also agree with the Tamagotchi Wiki and mimitchi's tips page "a total of 2 times after he has legs".)*

### 4.4 P1 growth chart (English ROM) — authoritative table

Counters are **cumulative since hatch** (see the §3.2 caveat on the baby stage). "CM" = care mistakes, "DM" = discipline mistakes. Source: rhubarbtart `tama_notes.txt` (a). The verifier re-read the file, and every row below matches it verbatim. **[HIGH for structure; MEDIUM for exact numbers — one ROM analysis]**

*Verifier correction:* the fan tables only **partly** agree. thaao's "Rerelease" columns match the ROM for the Tamatchi → adult rows. They differ in two places. (1) The Marutchi type split: thaao uses 0–1 DM → v1 and 2+ → v2, while the ROM uses < 3 / ≥ 3. (2) The Kuchitamatchi → adult rows: thaao makes them depend on care mistakes (for example "v2: 0–2 CM & 2+ DM → Tarakotchi"), while the ROM ignores CM there. Tamavault's adult table matches the type-1 Tamatchi rows only. The TamaTalk guide could not be fetched and was not checked.

**Baby → Child**

| From | Condition | Result |
|---|---|---|
| Babytchi | always, 65 min after hatch | Marutchi |

**Child → Teen** (at 1380 awake minutes)

| From | CM | DM | Result |
|---|---|---|---|
| Marutchi | **≤ 2** (< 3) | ≤ 2 (< 3) | **Tamatchi, type 1** |
| Marutchi | ≤ 2 | **≥ 3** | **Tamatchi, type 2** |
| Marutchi | **≥ 3** | ≤ 2 | Kuchitamatchi, type 1 |
| Marutchi | ≥ 3 | ≥ 3 | Kuchitamatchi, type 2 |

**Teen → Adult** (Tamatchi at 2220, Kuchitamatchi at 1380 awake minutes)

| From | CM (cumulative) | DM (cumulative) | Result |
|---|---|---|---|
| Tamatchi type 1 | ≤ 2 | **0** | **Mametchi** |
| Tamatchi type 1 | ≤ 2 | 1 | Ginjirotchi |
| Tamatchi type 1 | ≤ 2 | ≥ 2 | Maskutchi (**cannot** become Bill) |
| Tamatchi type 1 | ≥ 3 | ≤ 1 | Kuchipatchi |
| Tamatchi type 1 | ≥ 3 | 2–3 | Nyorotchi |
| Tamatchi type 1 | ≥ 3 | ≥ 4 | Tarakotchi |
| Tamatchi type 2 | ≤ 3 | ≤ 1 | Ginjirotchi (unreachable in practice, because type 2 already implies ≥ 3 DM) |
| Tamatchi type 2 | **≤ 3** | ≥ 2 | **Maskutchi (Bill-capable)** |
| Tamatchi type 2 | ≥ 4 | ≤ 7 | Nyorotchi |
| Tamatchi type 2 | ≥ 4 | ≥ 8 | Tarakotchi |
| Kuchitamatchi type 1 | (ignored) | ≤ 1 | Kuchipatchi |
| Kuchitamatchi type 1 | (ignored) | 2 | Nyorotchi |
| Kuchitamatchi type 1 | (ignored) | ≥ 3 | Tarakotchi |
| Kuchitamatchi type 2 | (ignored) | ≤ 5 | Nyorotchi |
| Kuchitamatchi type 2 | (ignored) | ≥ 6 | Tarakotchi |

**Adult → Secret**

| From | Condition | Result |
|---|---|---|
| Maskutchi (from Tamatchi type 2) | Survives its 2880-awake-minute countdown (~4 days; theory: no further condition) | **Bill** (EN) / **Oyajitchi** (JP) |
| Maskutchi (from Tamatchi type 1) | — | never transforms |
| Mametchi, Ginjirotchi, Kuchipatchi, Nyorotchi, Tarakotchi | — | never transform; their countdown only starts "old age" |

Plain-English recipes that follow from the table:
* **Mametchi:** at most 2 care mistakes in total by adulthood, and never ignore a single discipline call.
* **Bill/Oyajitchi:** ignore every discipline call as Marutchi (≥ 3 DM, so 0 % discipline). Keep care mistakes ≤ 2 through the child stage and ≤ 3 through the teen stage. You get a Bill-capable Maskutchi, which transforms about 4 days later. This is the folk rule "raise Babytchi to Maskutchi with 0 % discipline" [(c) thaao, mimitchi, Tamavault].
* The ROM theory says nothing more is needed after that. Some fan guides (mimitchi, Tamavault, thaao "Rerelease") add "near-perfect care as Maskutchi: 0 DM, ≤ 5 CM". Treat that extra condition as **unverified for the original** and probably specific to the replicas. [LOW/conflict]

### 4.5 Fan "classic" P1 chart (for comparison only)

thaao.net's "Classic (1996–97)" column gives a percentage-based chart. Marutchi: 0–1 CM → Tamatchi, 2+ → Kuchitamatchi; v1 if discipline 75–100 %, v2 if 0–50 %. Tamatchi v1: 0–2 CM & 100 % → Mametchi, 75 % → Ginjirotchi, 0–50 % → Maskutchi; 3+ CM & 100 % → Kuchipatchi, 75 % → Nyorotchi, 0–50 % → Tarakotchi … Tamavault (a re-release guide) also gives "0–1 → Tamatchi". **This conflicts with the ROM's "< 3 CM → Tamatchi".** *(Verifier correction: the Tamagotchi Wiki does **not** say 0–1. Its Tamatchi page says Tamatchi "evolves from Marutchi with two or less care mistakes", which supports the ROM.)* Thaao itself is internally inconsistent. For "Classic", the Tamatchi page says 0–2 and the Marutchi page says 0–1. For "Rerelease", it is the other way round. **Recommendation:** use the ROM numbers (≤ 2). [Conflict flagged; ROM + Wiki = MEDIUM–HIGH, fan "0–1" = LOW]

Sources: http://thaao.net/tama/p1/?p=chara, https://tamavault.com/devices/original-gen1/growth-chart/, https://www.tamatalk.com/threads/tamagotchi-p1-p2-evolution-guide.200023/, Tamagotchi Wiki Tamatchi/Marutchi pages (via search).

### 4.6 Evolution chart (ASCII)

```
P1 (JP 1996 / EN 1997)

 [Egg] --5 min--> Babytchi --65 min--> Marutchi --1380 awake min-->
                                        |
          +-----------------------------+------------------------------+
          | CM<=2                                                     | CM>=3
     Tamatchi (t1: DM<=2 | t2: DM>=3)                       Kuchitamatchi (t1 | t2)
          |  --2220 awake min-->                                       |  --1380 awake min-->
   t1: Mametchi (CM<=2,DM0) | Ginjirotchi (CM<=2,DM1) |        t1: Kuchipatchi (DM<=1) | Nyorotchi (DM2) |
       Maskutchi (CM<=2,DM>=2) | Kuchipatchi (CM>=3,DM<=1) |        Tarakotchi (DM>=3)
       Nyorotchi (CM>=3,DM2-3) | Tarakotchi (CM>=3,DM>=4)     t2: Nyorotchi (DM<=5) | Tarakotchi (DM>=6)
   t2: Maskutchi* (CM<=3) | Nyorotchi (CM>=4,DM<=7) | Tarakotchi (CM>=4,DM>=8)
          |
     Maskutchi* --2880 awake min (~age 10)--> Bill (EN) / Oyajitchi (JP)
```

---

## 5. Per-character data: P1 master table (English ROM)

All timer values are in **awake minutes**, from rhubarbtart's `stats.txt`. Evidence class (a). **[HIGH for sleep/wake and weights (independently matched by thaao); MEDIUM for the other per-character timers (single ROM analysis)]**

| # | Character | Stage | Sleep → Wake | Hunger loss (min) | Happy loss (min) | Sick interval | Evol./old-age countdown | Init. discipline | Disc. check every N drops | Shots | Min wt | Bites/meal | Game round win % (player, = (t+1)/16, see note) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Babytchi | Baby | nap 40→45 min after hatch | 3 | 4 | 45 (observed ≈33 first) | 60 | 0 % | — | 2 | 5 (max 5) | 4 | 56.25 |
| 2 | Marutchi | Child | 20:00 → 09:00 | 50 | 60 | 990 | 1380 | 0 % | 6 | 2 | 10 | 4 | 56.25 |
| 3 | Tamatchi | Teen | 21:00 → 09:00 | 75 | 85 | 1656 | 2220 | 0 % (t1: 50 %) | 6 | 2 | 20 | 2 | 56.25 |
| 4 | Kuchitamatchi | Teen | 21:00 → 09:00 | 75 | 85 | 660 | 1380 | 0 % (t1: 50 %) | 6 | 2 | 20 | 4 | 56.25 |
| 5 | Mametchi | Adult | 22:00 → 09:00 | 81 | 91 | 3900 | 4095 | 100 % | none | 1 | 30 | 2 | 56.25 |
| 6 | Ginjirotchi | Adult | 22:00 → 09:00 | 81 | 91 | 2808 | 3120 | 50 % | 7 | 1 | 30 | 2 | 56.25 |
| 7 | Maskutchi | Adult | **23:00 → 11:00** | 55 | 65 | 2592 | 2880 (→ Bill if type-2 path) | 0 % | 7 | 1 | 30 | 2 | **75** |
| 8 | Kuchipatchi | Adult | 22:00 → 09:00 | 60 | 70 | 1170 | 1560 | 100 % | none | 2 | 20 | 2 | **37.5** |
| 9 | Nyorotchi | Adult | 22:00 → 09:00 | 60 | 70 | **360** | 780 | 50 % | 7 | **3** | **10** | 4 | 56.25 |
| A | Tarakotchi | Adult | 22:00 → **10:00** | 45 | 50 | 660 | 1440 | 0 % | 7 | 2 | 20 | 2 | 56.25 |
| B | Bill (EN) / Oyajitchi (JP) | Secret | 22:00 → 09:00 | 81 | 91 | 3900 | 4095 | 100 % | none | 1 | 30 | 2 | 56.25 |

Notes:
* Max weight is 99 for every character except Babytchi (fixed at 5). [HIGH (a)+(c)]
* Bill uses the same data block as Mametchi ("Mametchi/Bill" in `stats.txt`). [MEDIUM (a)]
* **Old-age interval vectors** (hunger / happy loss intervals after each wake-up once the adult countdown has expired) [MEDIUM (a)]:
  * Mametchi, Ginjirotchi, Bill: hunger 81, 61, 46, 35, 27, 21, 16, 12, 9, 7, 6, 5; happy 91, 69, 52, 39, 30, 23, 18, 14, 11, 9, 7, 6
  * Maskutchi: hunger 55, 42, 32, 24, 18, 14, 11, 9, 7, 6, 5, 4; happy 65, 49, 37, 28, 21, 16, 12, 9, 7, 6, 5, 4
  * Kuchipatchi, Nyorotchi: hunger 60, 45, 34, 26, 20, 15, 12, 9, 7, 6, 5, 4; happy 70, 53, 40, 30, 23, 18, 14, 11, 9, 7, 6, 5
  * Tarakotchi: hunger 45, 34, 26, 20, 15, 12, 9, 7, 6, 5, 4, 3; happy 50, 38, 29, 22, 17, 13, 10, 8, 6, 5, 4, 3
* Minigame parameters (the left/right "character game") per character: internal triplets (threshold t, delay-if-player-wins, delay-if-player-loses) are (8,1,1) for most, (B,3,2) for Maskutchi, (5,3,4) for Kuchipatchi [HIGH (a), `stats.txt` + disassembly]. **Per-round player win chance = (t+1)/16: 56.25 % for most, 75 % for Maskutchi (easiest), 37.5 % for Kuchipatchi (hardest).** [HIGH (a), gap-fill re-read of the P1 disassembly, agg23/tamagotchi-disassembled `tama.asm` 0x654–0x695 and 0x900–0x905: the routine at 0x900 does `M[0x05A] ← M[0x05A] + t + 1` (ADC with carry set); a carry keeps the round flag 0x084 = 8, and 0x084 ≠ 0 increments the player-score nibble 0x083, which is shown as the player's score and compared with 3 at the end (0x6AE) for the +1 happy heart.] The older 50 / 31.25 / 68.75 % figures come from `rip.py`'s (16−t)/16 formula and the community claim "Kuchipatchi easier, Maskutchi harder" both invert the branch; treat them as superseded. Full detail in 04 §6.1.
* "Bites to eat food": 4 for Babytchi, Marutchi, Kuchitamatchi and Nyorotchi; 2 for the others. This is a purely cosmetic eating animation length; the analyst notes "unhealthy characters tend to take more". [MEDIUM (a)]
* Thaao's bedtime list exactly matches the ROM: Marutchi 8PM–9AM, Tamatchi/Kuchitamatchi 9PM–9AM, Maskutchi 11PM–11AM, Tarakotchi 10PM–10AM, others 10PM–9AM. Its minimum weights also match the ROM (5/10/20/20/30/30/30/20/10/20/30/30). [HIGH: (a)+(c) agree]

### 5.1 Sprite descriptions (words only, P1)

All fit within about 16×16 px on the 32×16 screen. They walk left/right in 1–2 pixel steps, with 2-frame idle animations. [MEDIUM (c); exact pixel art intentionally not reproduced]

| Character | Look |
|---|---|
| Egg | Oval egg, **10 × 11 px**, 2-frame sway (gap-fill #2, ROM render) |
| Babytchi | Tiny filled black blob with white eyes |
| Marutchi | White circle ("maru" = round) with eyes and mouth, no limbs |
| Tamatchi | Round body ("tama" = ball) with two little feet |
| Kuchitamatchi | Round body with big lips/beak ("kuchi" = mouth) |
| Mametchi | Bean-shaped body with two horn-like ear points; cheerful face (later the franchise mascot) |
| Ginjirotchi | Rounded character with a distinctive head shape/tuft; well-behaved look |
| Maskutchi | Character with a dark mask band across the eyes |
| Kuchipatchi | Duck-like character with large lips/bill |
| Nyorotchi | Small worm/snake-like wriggly character ("nyoro-nyoro" = wriggling) |
| Tarakotchi | Character with huge pouty lips ("tarako-kuchibiru" = cod-roe lips) |
| Oyajitchi (JP) | Middle-aged man ("oyaji") face |
| Bill (EN) | Human-like "foreigner" face (fan nickname "Gaijintchi"), replacing Oyajitchi's sprite slot |

Name etymologies: thaao.net character guide. [MEDIUM]

---

## 6. P2 (Shin Tamagotchi) roster and criteria

### 6.1 Engine equivalence

The P2 runs the same engine as the P1 with re-skinned characters and a different minigame (the "number game" instead of the "character game"). [MEDIUM–HIGH]

Evidence:
* (c) mimitchi.com: P2 differs from P1 in characters, game, food and icons (q2.htm), and the best-to-worst lists line up slot by slot. *(Verifier correction: an earlier draft cited mimitchi log 174 here ("Mimitchi and Mametchi … lose hearts at the same rate … both lived to age 21"). That log is from **September 2024** and covers a **2021 P1 re-release and a 2017 P2 re-release** (log 173/175), not 1990s hardware. Only Mametchi died at 21, and it died of **neglect**: it was left muted and unattended for a couple of hours while "very needy". Mimitchi kept living. So it is evidence about the replicas only and is not a max-lifespan data point.)*
* (c) thaao P2 pages: only Japanese Series 1 is said to use "V1 programming which is identical to the 1996 and 1997 releases of the P1". Japanese Series 2 and the English P2 use "V2 programming in which care mistakes are more influential", with thresholds marked "???". **So slot-for-slot equivalence is best supported for JP Series 1 only.**
* (c) thaao: P2 sleep schedules match the P1 slots exactly (Tonmarutchi 8PM–9AM = Marutchi; Zuccitchi 11PM–11AM = Maskutchi; Takotchi 10PM–10AM = Tarakotchi). So do minimum weights (Kusatchi 10 = Nyorotchi; Hashizoutchi 20 = Kuchipatchi).
* (a) The P1 ROM analyst says their P1 timeline simulator was "very accurate … except during one P2 run where it got a discipline call wrong" (confirmed in the hacking log). The analyst also found the "oldie strat" first on a P2 (a Sekitoritchi). *(Verifier: the further claim that the analyst lists "P1/P2/angel/morino" as sharing the same aging algorithm could not be found on the hacking log or the tamamisc page, so it is unverifiable. The Tamagotchi Wiki Death page does say "the Mothra Tamagotchi does not use the same aging mechanism as the original Tamagotchi and the Tamagotchi Angel".)*

### 6.2 Slot mapping (P1 ↔ P2)

| Slot | P1 | P2 (JP S1 / EN) | P2 (JP S2) | Sleep → Wake | Min wt |
|---|---|---|---|---|---|
| Baby | Babytchi | Shirobabytchi | Shirobabytchi | nap | 5 |
| Child | Marutchi | Tonmarutchi | Tonmarutchi | 20:00 → 09:00 | 10 |
| Good teen | Tamatchi | Tongaritchi | Tongaritchi | 21:00 → 09:00 | 20 |
| Bad teen | Kuchitamatchi | Hashitamatchi | Hashitamatchi | 21:00 → 09:00 | 20 |
| Best adult | Mametchi | Mimitchi | Mimitchi | 22:00 → 09:00 | 30 |
| 2nd adult | Ginjirotchi | Pochitchi | **Nyatchi** | 22:00 → 09:00 | 30 |
| Secret-capable adult | Maskutchi | Zuccitchi (Zukitchi) | Zuccitchi | **23:00 → 11:00** | 30 |
| Bad adult A | Kuchipatchi | Hashizoutchi | Hashizoutchi | 22:00 → 09:00 | 20 |
| Bad adult B | Nyorotchi | **Kusatchi** | Kusatchi | 22:00 → 09:00 | 10 |
| Worst adult | Tarakotchi | **Takotchi** | Takotchi | 22:00 → **10:00** | 20 |
| Secret | Oyajitchi (JP) / Bill (EN) | Sekitoritchi (JP S1) / Zatchi (EN) | **Charitchi** | 22:00 → 09:00 | 30 |

**Conflict:** mimitchi.com pairs **Nyorotchi ↔ Takotchi** and **Tarakotchi ↔ Kusatchi** (its best-to-worst ordering puts Takotchi before Kusatchi). Three pieces of evidence point the other way: thaao's bedtime/weight data (Takotchi sleeps 10PM–10AM like Tarakotchi; Kusatchi min weight 10 like Nyorotchi), thaao's growth table, and the Tamagotchi Wiki ("Kusatchi shares its animation patterns with Nyorotchi … raising Hashitamatchi the way you would for Nyorotchi results in Kusatchi"). All of these say **Kusatchi ↔ Nyorotchi and Takotchi ↔ Tarakotchi**. We adopt the latter. **[MEDIUM–HIGH; flagged conflict]**

*Verifier notes:* the Tamagotchi Wiki Kusatchi page explains where mimitchi's ordering comes from: "A misplacement on **Bandai's original growth chart** suggested that Kusatchi was the worst possible adult on the P2, and it was swapped with Takotchi. In actual fact, Kusatchi is the second unhealthiest adult and Takotchi is the unhealthiest." mimitchi's lists probably follow that printed chart. One caveat: thaao's **Hashitamatchi** page (V1 column) has the pair the other way round (Takotchi = 75 %, Kusatchi = 0–50 %), but thaao's own Kusatchi and Takotchi pages agree with our mapping.

### 6.3 P2 growth chart (by equivalence to the P1 ROM table)

| From | CM | DM | Result |
|---|---|---|---|
| Shirobabytchi | — | — | Tonmarutchi, after 65 min |
| Tonmarutchi | ≤ 2 | ≤ 2 / ≥ 3 | Tongaritchi type 1 / type 2 |
| Tonmarutchi | ≥ 3 | ≤ 2 / ≥ 3 | Hashitamatchi type 1 / type 2 |
| Tongaritchi t1 | ≤ 2 | 0 | **Mimitchi** |
| Tongaritchi t1 | ≤ 2 | 1 | Pochitchi (JP S1, EN) / Nyatchi (JP S2) |
| Tongaritchi t1 | ≤ 2 | ≥ 2 | Zuccitchi (cannot transform) |
| Tongaritchi t1 | ≥ 3 | ≤ 1 / 2–3 / ≥ 4 | Hashizoutchi / Kusatchi / Takotchi |
| Tongaritchi t2 | ≤ 3 | ≥ 2 | **Zuccitchi (secret-capable)** |
| Tongaritchi t2 | ≥ 4 | ≤ 7 / ≥ 8 | Kusatchi / Takotchi |
| Hashitamatchi t1 | any | ≤ 1 / 2 / ≥ 3 | Hashizoutchi / Kusatchi / Takotchi |
| Hashitamatchi t2 | any | ≤ 5 / ≥ 6 | Kusatchi / Takotchi |
| Zuccitchi (t2 path) | ~4 days (2880 awake min) | — | Sekitoritchi (JP S1) / Charitchi (JP S2) / Zatchi (EN) |

[MEDIUM for JP Series 1, LOW for JP Series 2 and the English P2 (thaao: different "V2" programming, thresholds unknown). Derived by slot equivalence. *(Verifier correction: thaao's P2 "Rerelease" column matches these numbers for the Tongaritchi → adult rows only. For Tonmarutchi it splits v1/v2 at 0–1 vs 2+ DM, not < 3 / ≥ 3. For Hashitamatchi its rows depend on care mistakes.)* Its "V1" column gives the percentage-style chart (≤ 1 CM → Tongaritchi; 75/100 % → v1).]

### 6.4 P2 sprites (words only)

| Character | Look |
|---|---|
| Shirobabytchi | White (outlined) version of the baby blob |
| Tonmarutchi | Round child with a small point on top |
| Tongaritchi | Pointed-head ("togari" = pointed) teen |
| Hashitamatchi | Round teen with a beak ("hashi" = beak) |
| Mimitchi | Character with large floppy ears ("mimi" = ears) |
| Pochitchi | Dog-like character ("Pochi" is a classic dog name) |
| Nyatchi | Cat-like character ("nya" = meow) |
| Zuccitchi / Zukitchi | Character with a hood/cap-like head piece |
| Hashizoutchi | Beaked elephant-like character ("zou" = elephant) |
| Kusatchi | Grass/weed-like character ("kusa" = grass) |
| Takotchi | Octopus-like character ("tako") |
| Sekitoritchi | Sumo-wrestler character ("sekitori" = ranked sumo wrestler) |
| Charitchi | Character on a bicycle ("chari" = bike, slang) |
| Zatchi | English-version secret; Japanese name ベーダーちゃん ("Vader-chan") per thaao |

[MEDIUM: names from (c); looks inferred from the etymologies plus fan descriptions; verify against device photos before drawing]

---

## 7. Death, lifespan and "generation"

### 7.1 Death conditions (P1/P2 original firmware)

| Cause | Rule | Confidence |
|---|---|---|
| **Sickness count** | The 3rd sickness within one life stage kills the pet. The counter `0x049` resets at evolution. Tamagotchi Wiki: on vintage releases, "letting it get sick a certain number of times in a single growth stage (excluding the baby stage) can result in death – three on most vintage releases". | HIGH: (a)+(c) |
| **Old age** | Not a separate timer. An adult's sickness timer keeps firing every *base sickness interval* awake minutes, and the 3rd sickness as an adult is fatal. So **natural lifespan ≈ adult-start + 3 × sickness interval (awake minutes)**. The analyst's own simulator ends an adult's life at `3 × Base Time to Sickness`. Tamagotchi Wiki Death page, independently: "each Tamagotchi character has a specific lifespan dictated by how long it takes for an adult's third natural sickness to occur". | HIGH (a)+(c) |
| **Adult care mistakes** | An adult that cannot evolve dies at exactly **5** adult-stage care mistakes (`0x04f`), counted **only after its evolution countdown has expired** (gap-fill #2, firmware 0xFE1–0xFE7 + ROM executed; HIGH). This does not apply to the Bill-track Maskutchi. | MEDIUM–HIGH (a)+(c): Tamagotchi Wiki Death page: "Adults on the original Tamagotchi … will die after five care mistakes" |
| **Neglect (empty hearts)** | A counter (`0x20a–0x20c`) increments every minute that hunger *or* happy is at 0, and clears when both are non-zero. The death threshold is not documented for P1. Fans report that the original can die "in less than half a day" without care (Wikipedia). Related devices: the Umi de Hakken ROM kills after **12 h** of empty hunger; the Angel ROM makes the pet sick after 12 h of empty hearts. **Gap-fill (static trace of the P1 scheduler, 0xF5B–0xF75):** for every non-baby, the scheduler raises the death event when the counter reaches **0x2D0 = 720 awake minutes (12 h awake)**; the counter only advances while awake (0xCAC–0xCBB). Babytchi skips this test. **Executed (gap-fill #2, P1 ROM in tamalib):** a Marutchi kept healthy (by RAM pokes) but never fed died at the minute its counter reached 720, at 11:12 on day 2. The counter is **not cleared at evolution**: Marutchi started at 61, carried over from the unfed baby. Sleep minutes did not count. | **HIGH (executed)** |
| **Untreated sickness** | Being left sick too long kills (thaao, Wikipedia). Umi ROM: 6 h. **Gap-fill (P1 static trace):** once sick, the sickness counter 0x20D–F counts **up** by 1 per awake minute from 0 (0xCBC–0xCC2). For non-babies the scheduler (0xF69–0xF70) raises the death event when it reaches **0x160 = 352 awake minutes (≈ 5 h 52 min)**. Babytchi skips this test. **Executed (gap-fill #2):** with no care at all (clock 10:00), Babytchi fell sick at 10:55. It evolved **still sick** at 11:11, because evolution reloads 0x20D only for a healthy pet, so the up-count carried over. Marutchi died at 16:48–16:49 with the count at 352 (neglect counter only 398). A totally unattended P1 therefore dies as a Marutchi about 6 h 45 min after hatching. | **HIGH (executed)** |
| Too many snacks | **Corrected (DISPUTED):** not replica-only. On the **original**, the Tamagotchi Wiki says overfeeding snacks makes the pet sick, and continuous snacking can kill it (through sickness, which feeds the 3-per-stage counter). It is "the only way it can die during the baby stage" on the originals. A Wiki editor's hidden comment says that in the original each snack "reduces the time it takes for it to get sick by 1 minute". thaao says snack *deaths* are a re-release feature. What the replicas add is that child/teen pets "can die before reaching the next life stage if fed too much", and the Wiki says on the originals snacks "couldn't cause premature death unless the Tamagotchi was already sick". | **HIGH (gap-fill #3, ROM executed): each snack eaten while healthy decrements the sickness countdown 0x20D by 1 (same routine as the minute tick, pc 0xCC8). It is skipped while sick, and a snack that reaches 0 makes the pet sick at once.** Snack spam therefore causes sickness. A baby (45-min counter) can be driven to 3 sicknesses (0x049 ≥ 3 → death, a test that applies to babies too); older pets need hundreds of snacks per sickness |

The fan rule that care mistakes "shorten lifespan" follows from the above. Neglect causes extra sicknesses (from poop, hunger and so on, per fan consensus), and each one uses up the 3-per-stage budget early. Adults also die at 5 care mistakes. [MEDIUM]

### 7.2 Derived maximum lifespans with perfect care (P1, ROM model)

**Wiki lifespan units (gap-fill resolution of a cross-file conflict):** the Tamagotchi Wiki uses "lifespan" in two different senses. (1) The **individual character pages** give the maximum **age at death**: Mametchi "maximum lifespan of 21-22 days on the original release and 24 days on the 2017 rerelease"; Maskutchi "maximum lifespan of 15-16 days on the original release and 19-20 days on the rerelease" (Maskutchi page wikitext fetched via the Fandom API, https://tamagotchi.fandom.com/wiki/Maskutchi). These match this table's age column (Mametchi ≈ 21–22, Maskutchi ≈ 16–18). (2) The **"Tamagotchi (1996 Pet)/Character list"** table has a "Lifespan" column: Mametchi 15-16, Ginjirotchi 11-12, Maskutchi 15-16, Oyajitchi/Bill 15-16 days, and 5-6 / 2-3 / 3-4 for Kuchipatchi / Nyorotchi / Tarakotchi (https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet)/Character_list). Most of these are **days spent as an adult** (≈ 3 × sickness interval ÷ awake minutes per day: 15.0, 10.8, 4.5, 1.4, 2.75; see 03 §14.2). The list's Maskutchi "15-16" equals the Maskutchi page's *age* figure rather than its adult-days (ROM ≈ 10.8), so that one cell mixes units. Use (1) as ages and (2) as adult-days, never interchangeably. [FAN] HIGH for the reading; Maskutchi list cell = probable copy of the age figure [SPEC]

This is our own simplified simulation of the ROM data. Assumptions: perfect care, sickness cured immediately, the only sicknesses are the timed ones, the clock is set at 10:00 or 18:00, and the counters run only while awake. Age = number of wake-ups. **These are estimates (MEDIUM), not measured values.** *(Verifier: an independent re-implementation of these assumptions reproduced every cell of the table exactly. The model also assumes the sickness countdown reloads at each evolution, which is not documented.)*

| Path | Becomes adult (age) | Death (age), clock set 10:00 | Death (age), clock set 18:00 | Fan reports |
|---|---|---|---|---|
| Tamatchi → **Mametchi** | 6–7 | **~21** | **~22** | Tamagotchi Wiki Mametchi page: "maximum lifespan of 21–22 days on the original release and 24 days on the 2017 rerelease". *(The mimitchi log-174 "died at 21" is a 2021 replica neglect death, not a max-lifespan data point; removed as evidence.)* |
| Tamatchi → Ginjirotchi | 6–7 | ~17 | ~17 | — |
| Tamatchi → Maskutchi (type 1, no Bill) | 6–7 | ~16 | ~18 | Tamagotchi Wiki Maskutchi page: max 15–16 on the original, 19–20 on the re-release (these are **ages**; the Character-list table's "15–16" for Mametchi is adult-days, see note below) |
| Tamatchi t2 → Maskutchi → **Bill** | Bill at ~10–11 | ~25 | ~26 | Bill uses Mametchi-grade stats; Tamagotchi Wiki Death page: original lifespans run from "around age 7" to "around age 25", average about 12 |
| Tamatchi → Kuchipatchi | 6–7 | ~10 | ~11 | — |
| Kuchitamatchi → Kuchipatchi | 5 | ~9 | ~10 | — |
| Kuchitamatchi → Tarakotchi | 5 | ~7 | ~8 | rhubarbtart: Tarakotchi "lives longer than Nyorotchi"; Tamagotchi Wiki: "often dying 2–3 days after evolving" |
| Kuchitamatchi → Nyorotchi | 5 | ~6 | ~7 | Nyorotchi's 360-minute sickness interval makes it the shortest-lived |

Bandai's own caretaker rating by age at death, as printed in the 1990s manuals and quoted by fans (mimitchi tamainfo: "Here is the scale Bandai prints in the Tamagotchi Instructions", verified verbatim; rorystamalog not re-checked) [MEDIUM (b) via (c)]:

| Age at death | Rating |
|---|---|
| 0–5 | "Try harder next time" |
| 6–10 | "Room for improvement" |
| 11–16 | "Good job" |
| 17–22 | "Excellent" |
| 23+ | "Amazing" |

These bands fit the derived lifespans well. Only a perfect Mametchi (~21–22) reaches "Excellent", and only Bill/Oyajitchi can reach "Amazing". [Our inference; consistent]

**"Old age" neediness:** once an adult passes its evolution countdown, it gets "needier every day until it dies". The heart-loss intervals shrink at every wake-up (vectors in §5). Mimitchi.com notes that from about age 16 the pet needs much more frequent care. [HIGH (a)+(c)]

### 7.3 Death screen and restart

* **Japanese P1/P2:** the character is replaced by a **ghost (Obaketchi) floating beside a gravestone**. [MEDIUM–HIGH (c): Wikipedia, thaao, Tamagotchi Wiki]
* **English P1:** no grave. The packaging says it "returns to its home planet", and the screen shows **an angel flying among stars** (thaao; Tamagotchi Wiki). [MEDIUM–HIGH]
* **English P2:** the screen shows a **UFO in space** (Tamagotchi Wiki 1996 Pet page: "the English P1 shows an angel flying among stars, and the English P2 shows a UFO in space"). That answers the earlier "UFO?" question. On the English P2 the dying pet is shown in a still sleeping pose with no flashing skull (Wiki Death page trivia). [MEDIUM]
* **Death sequence (all versions):** before the death screen, the pet shows its sick pose while the device gives "many long beeps" (thaao). If the pet died while calling, the attention icon stays lit on the death screen (Wiki). [MEDIUM (c)]
* **Good-end egg:** "If the user maintained good care during the adult stage, it will show an additional animation of the Tamagotchi **laying an egg** just before it passes. These eggs don't hatch … Child and teen characters will never lay eggs upon death." (Tamagotchi Wiki 1996 Pet and Death pages.) This matches the ROM analyst's guess for `0x04e` ("whether the Tama will lay an egg after it dies"), which is set when an adult outlives its countdown. **This answers open question 7** [MEDIUM: (a) guess + (c) description agree].
* The death screen can show the **final age** (P1: age only, no weight). **Button RESOLVED: C.** The P1 death loop (0x39E–0x3CF) polls buttons through 0x200–0x205: A+C (value 5) restarts with a new egg keeping the clock; otherwise only bit 0 (K00 = right button = C) is tested. C draws the age digits from 0x054/0x055 plus the "yr" glyph, and a second C returns to the death picture. The weight (0x046/0x047) is never read there and B is ignored. This matches Wikipedia and the Tamagotchi Wiki ("Pressing the C button … show the Tamagotchi's final age"); thaao's "B (final age and weight)" is wrong for P1 (P2 unverified). [FW] HIGH (two independent static readings: 04 §5.12 and this gap-fill), see 04 §5.12.
* **A + C together** on the death screen hatches a new egg. The clock is kept and the new egg hatches 5 minutes later. [HIGH (b)(c)]
* **Generation counter:** none on the P1/P2. Nothing carries over between lives except the clock. (Later reverse engineering does show inter-life memory on the 1997 *Angel* ROM: `0x262` counts deaths, and `0x260/0x261` remember the previous character to force special runs. This is not present on the P1/P2 as far as documented.) The visible "Generation" counter is a 2000s feature (Tamagotchi Plus/Connection era). [MEDIUM (c)+(a) by absence; LOW on exactly which model introduced it]
* The P1 flag `0x04e` ("adult outlived its evolution countdown") almost certainly selects the **egg-laying "good end" death animation** described above. The analyst's guess was "lay an egg after it dies", and the Tamagotchi Wiki describes an egg laid before death after good adult care. In the Angel ROM the same slot is a "good end" flag, and in the Mori ROM it is a "good ending" candidate. A re-implementation should play the egg-laying animation when this flag is set. [MEDIUM]

---

## 8. Sleep / wake table: every character, every 90s device with ROM data

All times are 24 h device clock. "Awake h/day" = hours awake per day, which sets how fast the awake-minute counters run.

### 8.1 P1 / P2

| P1 | P2 | Sleep | Wake | Awake h/day | Evidence |
|---|---|---|---|---|---|
| Babytchi | Shirobabytchi | nap 40–45 min after hatch | — | — | HIGH (a)(c) |
| Marutchi | Tonmarutchi | 20:00 | 09:00 | 11 | HIGH (a)(c) |
| Tamatchi | Tongaritchi | 21:00 | 09:00 | 12 | HIGH |
| Kuchitamatchi | Hashitamatchi | 21:00 | 09:00 | 12 | HIGH |
| Mametchi | Mimitchi | 22:00 | 09:00 | 13 | HIGH |
| Ginjirotchi | Pochitchi / Nyatchi | 22:00 | 09:00 | 13 | HIGH |
| Maskutchi | Zuccitchi | 23:00 | 11:00 | 12 | HIGH |
| Kuchipatchi | Hashizoutchi | 22:00 | 09:00 | 13 | HIGH |
| Nyorotchi | Kusatchi | 22:00 | 09:00 | 13 | HIGH |
| Tarakotchi | Takotchi | 22:00 | 10:00 | 12 | HIGH |
| Oyajitchi / Bill | Sekitoritchi / Charitchi / Zatchi | 22:00 | 09:00 | 13 | HIGH (P1 a+c), MEDIUM (P2 c) |

### 8.2 Tamagotchi Angel / Angelgotchi (Tenshitchi no Tamagotchi, 1997–98)

From the ROM stats (rhubarbtart `angelStats.txt`, evidence (a), MEDIUM). Evolution = awake-minute countdown.

| Character (JP romaji / EN) | Stage | Sleep → Wake | Evolution countdown (awake min) | Hunger/Happy loss (min) | Max AP("TP") |
|---|---|---|---|---|---|
| Obaketchi 2-gou / Ghost Jr. | Baby | none | 60 | 5 / 7 | 30 |
| Maruten / Marutchi Angel | Child | 20:00 → 08:00 | 720 | 51 / 54 | 50 |
| Kodoten / Tamatchi Angel | Teen | 20:00 → 08:00 | 720 | 57 / 64 | 50 |
| Takoten / Takotchi Angel | Teen | 20:00 → 09:00 | 720 | 55 / 60 | 60 |
| Kuriten / Chestnut Angel | Adult | 21:00 → 08:00 | 2160 | 71 / 76 | 80 |
| Ginjirotenshi / Ginjirotchi Angel | Adult | 22:00 → 09:00 | 2160 | 69 / 72 | 70 |
| Pukuten / Chubby Angel | Adult | 22:00 → 09:00 | 1440 | 45 / 68 | 60 |
| Taraten / Tarakotchi Angel | Adult | 21:00 → 09:00 | 1440 | 61 / 64 | 50 |
| Oyajitenshi / Oyajitchi Angel | Adult | 23:00 → 10:00 | 1440 | 83 / 60 | 40 |
| Futagotenshi / Twin Angels | Secret | 22:00 → 08:00 | 2880 | 83 / 80 | 90 |
| Sabotenshi (Cactus, JP) / Smiling Angel (EN) | Secret | 23:00 → 10:00 | 3968 | 91 / 96 | 90 |
| Otonoten / Shogun Angel | Secret | 23:00 → 10:00 | 1440 | 83 / 60 | 40 |
| Lucky Unchi-kun / Lucky Poop | Ending | 22:00 → 08:00 | 2880 | 83 / 80 | 90 |
| Debirutchi / Deviltchi | Ending (bad) | — | — | — | — |

Angel growth chart from the ROM (a), MEDIUM:
* Baby → Maruten, always.
* Maruten: ≥ 3 CM → Takoten, < 3 → Kodoten. **Care mistakes *do* reset at each evolution on the Angel**, unlike the P1.
* Kodoten: ≥ 3 CM → Ginjirotenshi, < 3 → Kuriten.
* Takoten branches on **AP (angel power, "TP" in RAM)**: ≥ 40 → Pukuten; 30–39 → Taraten; < 30 → Oyajitenshi.
* Kuriten / Pukuten → Futagotenshi. Taraten → Sabotenshi. Oyajitenshi → Otonoten. Each happens when its countdown expires, unless the adult's per-character "care mistakes to stop evolution" limit is hit. The two analyst files disagree by one on these limits:
  * `angelStats.txt`: Kuriten / Ginjirotenshi / Taraten / Twins = 4, Pukuten = 3, Oyajitenshi / Otonoten / Sabotenshi = 5.
  * The raw RAM-value list in the notes gives values one lower.
  * So the stored value is probably compared with ">=". [LOW on the exact numbers]

Other Angel ROM rules:
* Death: 3 sicknesses, or 3 care mistakes after a non-evolving adult reaches its countdown, or a "good end" if it is sick when the countdown is hit. The analyst suspects **no hard natural lifespan** otherwise.
* Cross-life memory: 2 Pukuten/Taraten/Oyajiten deaths in a row lead to a "faceless Unchi-kun" end and then a forced-Kodoten run. A Ginjiten good end can lock in a special baby that becomes Lucky Unchi-kun.
* Fan names and versions: thaao.net, mimitchi tangch. JP Aug 1997; US Feb 1998.

### 8.3 Mori de Hakken! Tamagotchi ("Morino", forest/insects, JP Feb 1998)

ROM stats (a), MEDIUM. Egg hatches after **3 minutes**.

| Character | Role | Sleep → Wake | Evolution countdown (awake min) |
|---|---|---|---|
| Babymotchi | Baby | 20:00 → 08:00 | 720 |
| Imotchi (caterpillar) | Larva | 20:00 → 08:00 | 720 (re-checked every 720) |
| Cocoon (Mayu) | Pupa | — | 1440 |
| Chobitamatchi | Adult insect | 20:00 → 09:00 | 1440 |
| Minotchi | Adult insect | 20:00 → 09:00 | 1440 |
| Kabutotchi | Adult (beetle) | 21:00 → 08:00 | 4064 |
| Koganetchi | Adult | 21:00 → 08:00 | 2160 |
| Tentotchi | Adult (ladybird) | 21:00 → 09:00 | 2160 |
| Funkorogatchi | Adult (dung beetle) | 22:00 → 09:00 | 2160 |
| Twinaritchi | Adult | 22:00 → 08:00 | 2880 |
| Mushibatchi | Adult | 23:00 → 12:00 | 1440 |
| Gejitchi | Adult | 22:00 → 10:00 | 1440 |
| Helmetchi | Adult | 23:00 → 12:00 | 2160 |

Mechanics differ completely from the P1:
* There are effectively **no care mistakes**. The attention timer has no effect.
* Imotchi becomes a cocoon only once its weight reaches ≥ 40 (tens digit ≥ 4). Otherwise it stays Imotchi for another 720-minute cycle, and poops instead.
* The adult is chosen from cocoon growth charts A–E using:
  * a "friendship" value (−1 per happy-heart drop, +2 per game played),
  * a food-derived "sweetness/temperature" value (ice cream +2, cherry/seeds +1, leaf 0),
  * and whether it has already been through a cocoon once.
* A spotted egg (special) always leads to Kabutotchi.
* Death comes from successive unhealed attacks/sicknesses.

Source: rhubarbtart `morino_stats.txt`, `morino notes.rtf`.

### 8.4 Umi de Hakken! Tamagotchi ("Umino", ocean; JP Mar 1998; US "Tamagotchi Ocean" Aug 1998)

ROM stats (a), MEDIUM.

| Character | Stage | Sleep → Wake | Waking hours to evolve |
|---|---|---|---|
| Planktontchi | Baby | — | (short) |
| Kuragetchi | Child | 19:00 → 09:00 | 22 |
| Otototchi | Teen (good) | 21:00 → 09:00 | 23 |
| Kingyotchi | Teen (bad) | 20:00 → 10:00 | 16 |
| Keropyontchi | Adult (best) | 21:00 → 08:00 | 50 |
| Taiyakitchi | Adult | 20:00 → 09:00 | 28 |
| Kaitchi | Adult (worst) | 18:00 → 10:00 | 17 |
| Kujiratchi | Special (weight 99) | 20:00 → 09:00 | 22 |
| Ashigyotchi | Special (water quality 4 skulls) | 22:00 → 11:00 | 22 |
| Ningyotchi | Secret (from Kaitchi, 0 CM, 0 DM, weight 10) | 20:00 → 09:00 | 37 |

Growth chart from the ROM:
* Kuragetchi: 0 DM, or 1 DM with ≤ 3 CM → Otototchi; otherwise Kingyotchi.
* Otototchi:
  * weight 99 → Kujiratchi;
  * 0 CM and 0 DM → Keropyontchi;
  * 0 CM and ≥ 1 DM, or 1–3 CM and ≤ 1 DM → Taiyakitchi;
  * otherwise Kaitchi.
* Kingyotchi:
  * weight 99 → Kujiratchi;
  * water quality 4 → Ashigyotchi;
  * ≤ 3 CM and ≤ 3 DM → Taiyakitchi;
  * otherwise Kaitchi.

Death:
* 5 sicknesses (attacks included);
* 5 CM for an adult past its countdown;
* hunger empty for **12 h**;
* sick for **6 h**;
* water at 4 skulls for **11 h**. **DISPUTED:** the Tamagotchi Wiki Death page says 14 hours of completely dirty water for the Tamagotchi Ocean. The ROM notes' value 0x12 may be ambiguous between hex and decimal. [LOW on the exact hours]

Old-age neediness: the heart-loss interval simply drops by 1 minute per reload, to a minimum of 2 (simpler than the P1).

### 8.5 Osutchi & Mesutchi (JP Dec 1997)

* Paired "male/female" units with a physical link. These were the first Tamagotchi with **marriage and offspring**: the next generation's baby is decided by the two parents' characters, and appears deterministic in the analyst's protocol captures. [MEDIUM (a)+(c)]
* Roster (from rhubarbtart's protocol RE, (a)): ChoMametchi, ChoHimetchi, PuchiTeletchi, PetitChocotchi, Teletchi, Marumimitchi, Mimikotchi, Pyonchitchi/Pyonkotchi, Kiwitchi/Kikotchi, Bunbuntchi/Bunkotchi, Gankotchi/Megatchi, Kabutchi, Pipotchi, Kakutchi, Billotchi, Bilkotchi, Tsubutchi, Piratchi, Hiratchi, …
* Care and discipline mistakes use 15-minute windows for hunger/happy and misbehaviour calls. The analyst is unsure about the lights window ("15 minutes? an hour?"). Stages and timings are not documented in detail. [LOW on details]

### 8.6 Other late-90s devices (one line each; out of scope for detailed mechanics)

* rhubarbtart's tamamisc page has ROM stat files and notes for **Angelgotchi, Genjintch, Tamaotch, Yasashii, Morino and Umino** (ROMs dumped by azya from decapped dies). *(Verifier correction: Santaclauchi (JP Nov 1998) and Mothra Tamagotchi are **not** listed there. The Mothra decap was still "a work in progress" in the P1 hacking log.)*
* The US "Tamagotchi Angel" (Feb 1998) and "Tamagotchi Ocean" (Aug 1998) are the English Angel and Umi devices. [MEDIUM]

---

## 9. Original vs replica (2017/2018/2023) differences relevant to the life cycle

| Aspect | Original 1996–97 | Replica 2017/2018 (and 2023 relaunch) | Source |
|---|---|---|---|
| Baby duration | Exactly 65 min (60 awake + 5 nap); all events on the minute | P2 replica evolved after 67 min, P1 replica after 68; hearts drop between minute boundaries; sickness only after the nap | tamapalace (c) |
| Misbehaviour frequency | Exactly enough calls to reach 100 % (4 calls from 0 %) | More frequent calls; explicit discipline mistakes | thaao (c) |
| Snacks | Snacks can cause sickness, and kill only a baby or an already-sick pet (Wiki). No direct child/teen snack death. | Child/teen can die before the next stage from too many snacks | thaao (c), Tamagotchi Wiki 1996 Pet page (c) — *corrected* |
| Secret character age | ~10 (9–12) | ~10–12 per Tamavault, which also claims "14–15 on 1997 hardware". The Tamagotchi Wiki **Bill** page also says 14–15 on the originals, but this conflicts with the Wiki's Maskutchi/Oyajitchi pages, the ROM model and mimitchi's 9–12. | Tamavault, Wiki Bill page [LOW for 14–15] |
| Mametchi max age | ~21–22 | ~24 | Tamagotchi Wiki Mametchi page (verified via the Wiki API) [MEDIUM] |
| Old-age heart-loss floor | ~5–6 min (ROM vector) or 6/7 min (Wiki) | ~16 min | Tamagotchi Wiki 1996 Pet page [MEDIUM] |
| Extra Bill condition | Theory: none after the type-2 Maskutchi (Wiki Maskutchi page: "regardless of quality of care") | 0–5 CM and 0 DM as Maskutchi (thaao); Wiki: replicas "don't require … 0 discipline" — any Maskutchi with perfect care can transform | thaao "Rerelease", Tamagotchi Wiki [MEDIUM for the replica] |
| Care/discipline mistakes at evolution | Carry over (cumulative) | Reset at each evolution ("Care and discipline mistakes do not carry over on the replicas") | Tamagotchi Wiki 1996 Pet page [MEDIUM] |

**For a faithful 90s re-implementation, follow the original-ROM column.** Optionally offer a "replica rules" toggle.

---

## 10. Reference implementation sketch (for the Kotlin app)

```
// One tick per real minute (catch-up loop when the app resumes).
onMinute(now):
    if (state == EGG)        { hatchCountdown--; if (hatchCountdown == 0) hatch() ; return }
    awake = isAwake(character, now)            // baby: scripted nap [40,45) min after hatch
    if (wokeUpThisMinute) { age++; if (finalStage && evolutionTimer == 0) shrinkIntervals() }   // x -= x/4, no floor (fixed point 3); also on the baby's nap wake (age++ only)
    if (!awake) { checkLightsCareMistake(); return }
    hungerTimer--, happyTimer--   -> heart loss; every Nth loss -> discipline gate check
    poopTimer--                   -> poop; reload 25 (baby) / 180 (others)
    if (sick) sicknessTimer++ else { sicknessTimer--; evolutionTimer-- }   // gap-fill note: the P1 per-minute code at 0xCBC-0xCC7 decrements evolutionTimer on BOTH branches (static reading, MEDIUM); the timer floors at 0 and never reloads for final-stage adults
    if (sicknessTimer == 0) { becomeSick(); sicknessesThisStage++; if (sicknessesThisStage >= 3) die() }
    if (evolutionTimer == 0) {
        if (canEvolve(character)) evolve(pickNext(chartFor(character, variant), careMistakes, disciplineMistakes))
        else markOld()  // start interval-shrinking; set "old age" flag
    }
    careMistakeWindows(): 14-min (hunger/happy) call windows, re-armed by every empty-meter expiry (03 §9.4); lights window; adult counter -> 5 = death
```

Data needed per character: the §5 table (plus §8 for later devices). Counters `careMistakes` and `disciplineMistakes` persist across stages (P1/P2). `sicknessesThisStage` resets on evolution.

---

## Sources

- **Gap-fill #2 measurements (Dec 2026):** the P1 ROM was rebuilt from the opcode column of agg23's `tama.asm` (https://github.com/agg23/tamagotchi-disassembled; all 6,144 words present) and run headless in jcrona's tamalib (https://github.com/jcrona/tamalib) through a Python/ctypes harness with RAM read/write, button injection and fork-based snapshots. These runs produced the game-RNG statistics, delay-iteration timing, discipline-call counts, old-age floor, death timers, poop threshold and screen coordinates cited as "gap-fill #2". No ROM bytes or bitmaps are reproduced here.

- **Gap-fill #3 measurements (Dec 2026):** the P1 ROM image reconstructed from the opcode column of agg23's annotated disassembly (https://github.com/agg23/tamagotchi-disassembled, `tama.asm`) was run in a locally patched copy of jcrona's TamaLIB (https://github.com/jcrona/tamalib). The patch added hooks that log I/O writes (0xF10–0xF7D) and RAM writes with the writing PC. Python scripts drove the buttons and read RAM and the LCD. No ROM bytes or sprite bitmaps are reproduced here. Cross-checked against MAME `hh_e0c6200.cpp` (https://github.com/mamedev/mame/blob/master/src/mame/handheld/hh_e0c6200.cpp) and the E0C6S46 Technical Manual (Epson).

Primary / near-primary (ROM reverse engineering, emulator source):
* rhubarbtart, "P1 ROM Datamining and Hacking" log — https://rhubarbtart.neocities.org/p1hackinglog.html
* rhubarbtart, P1 RAM/logic notes — https://rhubarbtart.neocities.org/file/tama_notes.txt
* rhubarbtart, P1 per-character stats ripped from ROM — https://rhubarbtart.neocities.org/file/stats.txt
* rhubarbtart, timeline simulator and helpers — https://rhubarbtart.neocities.org/file/timeline.py, https://rhubarbtart.neocities.org/file/utils.py
* rhubarbtart, ROM dump log (tama.b 12288 bytes; English P1 ROM runs in MAME) — https://rhubarbtart.neocities.org/p1romdumplog.html
* rhubarbtart, Angel / Mori / Umi stats and notes (via https://rhubarbtart.neocities.org/tamamisc.html): https://rhubarbtart.neocities.org/file/angelStats.txt, https://rhubarbtart.neocities.org/file/angel%20notes.rtf, https://rhubarbtart.neocities.org/file/morino_stats.txt, https://rhubarbtart.neocities.org/file/morino%20notes.rtf, https://rhubarbtart.neocities.org/file/umino_stats.txt, https://rhubarbtart.neocities.org/file/umino%20notes.rtf
* rhubarbtart, Osutchi/Mesutchi breeding protocol RE — https://rhubarbtart.neocities.org/osumesuhackinglog.html
* MAME `tamag1.cpp` ("Tamagotchi (USA)", 1997; E0C6S46 @ 32.768 kHz; 32×16 LCD) — https://github.com/mamedev/mame/blob/b205a9f0f266d1dbb96bc9249a0405689ebc3491/src/mame/bandai/tamag1.cpp
* jcrona TamaLIB (P1 emulation library) — https://github.com/jcrona/tamalib

Fan reference (long-standing):
* thaao.net P1 characters — http://thaao.net/tama/p1/?p=chara ; P1 guide — http://thaao.net/tama/p1/?p=guide ; P2 characters — http://thaao.net/tama/p2/?p=chara ; P2 guide — http://thaao.net/tama/p2/?p=guide ; Angel — http://thaao.net/tama/angel/?p=chara
* mimitchi.com (Katherine Drake, since 1997): P1 vs P2 — https://mimitchi.com/html/q2.htm ; JP vs US P1 — https://mimitchi.com/html/q13.htm ; JP vs US P2 — https://mimitchi.com/html/q14.htm ; character tips — https://www.mimitchi.com/html/tamatip.htm ; intro/rating — https://www.mimitchi.com/html/tamainfo.htm ; Mimitchi & Mametchi log — https://mimitchi.com/html/log174.htm (**2024 log of 2017/2021 re-release units, not 1990s hardware**; see log173/log175) ; Angel characters — https://mimitchi.com/html/tangch.htm
* tamapalace, "Original vs Replica – Baby Stage" — https://tamapalace.tumblr.com/post/180272055671/tamagotchi-original-vs-replica-baby-stage
* Tamavault growth chart (re-release) — https://tamavault.com/devices/original-gen1/growth-chart/
* Rory's Tama Log P2 guide — https://rorystamalog.blogspot.com/p/tamagotchi-p2-guide.html
* TamaTalk "Tamagotchi P1/P2 Evolution Guide" — https://www.tamatalk.com/threads/tamagotchi-p1-p2-evolution-guide.200023/ (seen via search excerpt only; fetching was blocked)
* Tamagotchi Wiki (fandom). The researcher saw these only via search excerpts. **The verifier read their full wikitext through the MediaWiki API** (`https://tamagotchi.fandom.com/api.php?action=parse&page=…&prop=wikitext`): Tamagotchi (1996 Pet), Babytchi, Marutchi, Tamatchi, Kuchitamatchi, Maskutchi, Mametchi, Tarakotchi, Bill, Oyajitchi, Care, Death, Kusatchi, Debatchi, Gozarutchi, Tamagotchi (1996 franchise), Tamagotchi Angel, Tamagotchi Ocean, Osutchi and Mesutchi, Mori de Hakken — https://tamagotchi.fandom.com/wiki/Tamagotchi_(1996_Pet), https://tamagotchi.fandom.com/wiki/Care, https://tamagotchi.fandom.com/wiki/Death, https://tamagotchi.fandom.com/wiki/Kusatchi, https://tamagotchi.fandom.com/wiki/Bill, https://tamagotchi.fandom.com/wiki/Maskutchi, https://tamagotchi.fandom.com/wiki/Mametchi
* MAME E0C6S46 CPU core (ROM size 6144×12) — https://github.com/mamedev/mame/blob/master/src/devices/cpu/e0c6200/e0c6s46.cpp
* rhubarbtart tamamisc page (list of other dumped devices) — https://rhubarbtart.neocities.org/tamamisc.html

General:
* Wikipedia "Tamagotchi" — https://en.wikipedia.org/wiki/Tamagotchi
* Smithsonian, "Keeping Tamagotchi Alive" — https://www.smithsonianmag.com/innovation/keeping-tamagotchi-alive-180979264/
* Mental Floss Tamagotchi history (English "wings / home planet" death) — https://mentalfloss.com/article/642373/tamagotchi-history
* Kotaku "Tamagotchi Gen 2" listing (JP date 31 Jan 1997) — https://kotaku.com/games/tamagotchi-gen-2

---

## Open questions / uncertainties

1. **ROM variant coverage.** All firmware numbers come from the **English P1 ROM** (MAME "Tamagotchi (USA)"). The Japanese P1 ROM (Oyajitchi) and the P2 ROMs were not independently analysed in public sources. The P2 values are inferred by slot equivalence (MEDIUM).
2. **Child→teen care threshold:** the ROM says < 3 CM → Tamatchi; several fan charts say 0–1. This needs an emulator test: run TamaLIB/MAME with exactly 2 care mistakes as Marutchi. *(Verifier: the Tamagotchi Wiki Tamatchi page says "two or less care mistakes", which supports the ROM value.)*
3. **Bill/Oyajitchi exact condition:** the analyst's theory is "type-2 Maskutchi always transforms after its 2880-minute countdown". Fans add "perfect care / discipline to 100 % as Maskutchi". Not verified. *(Verifier: the Tamagotchi Wiki Maskutchi page supports the ROM theory: "until 4 days have passed … regardless of quality of care". Its Bill page contradicts this ("0–1 CM, no DM"; age 14–15).)*
4. **Care-mistake windows:** hunger/happy ~14–15 min (ROM analyst) vs 15 min (fans). Lights: ~60–64 min (ROM analyst, Angel ROM) vs 15 min (fans). ~~Verify in emulation.~~ **RESOLVED (gap-fill #2/#3, P1 ROM executed): lights 64 min; empty-heart calls 14 minute ticks after the call.**
5. ~~**Baby first sickness at 33 min (observed) vs 45-min base interval (ROM table).**~~ **RESOLVED (gap-fill #3):** 45 is loaded at hatch, so hatch + 50 min with no snacks. Each snack takes off 1 min, so 33 min means about 12 snacks (§3.2, §3.2a).
6. **Starvation/neglect and untreated-sickness death thresholds on P1/P2** are not documented. Only related-device ROM values exist (Umi: 12 h hunger, 6 h sick).
7. ~~**Meaning of flag `0x04e`**~~ *Largely answered by the verifier:* it is the egg-laying "good end" death animation (Tamagotchi Wiki and the analyst's guess agree). Exact frames are still unverified.
8. **Death-screen frames and the button for showing age at death:** button **resolved for P1 = C, age only** (firmware; see §7 and 04 §5.12); P2 still unverified. Formerly: C (Wikipedia, Tamagotchi Wiki) vs B (thaao). *Partly answered:* English P1 = angel among stars, English P2 = UFO in space, Japanese = Obaketchi beside a gravestone.
9. **Exact release dates:** US P1 (1 May vs 28 May 1997), JP P2 (31 Jan vs Feb 1997), US P2 (fall 1997). *(Verifier: 1 May 1997 is given by Wikipedia (citing a 1998 Bandai press page) and mimitchi tamainfo. The Tamagotchi Wiki gives Canada 1 May, Britain 8 May and the United States 28 May 1997. So "1 May" may be the Canadian/North American date. Still DISPUTED.)*
10. **P2 slot mapping of Kusatchi/Takotchi:** we chose Kusatchi = Nyorotchi slot and Takotchi = Tarakotchi slot (thaao + wiki). mimitchi.com implies the reverse. *(Verifier: the Tamagotchi Wiki attributes the reverse ordering to a misplacement on Bandai's own printed P2 growth chart, so our mapping is likely correct.)*
11. **Lifespan table (§7.2)** is a model output. It ignores extra sicknesses from poop/overweight, time spent sick, and the exact minute alignment of sleep. Treat it as ±1 year.
12. Sprite descriptions are from names and fan descriptions, not from pixel inspection. Check against device photos or emulator screenshots before drawing original-style art.
13. Whether the European 1997 P1/P2 used the same English ROM as the US units (assumed, not verified).
14. ~~*(Added by the verifier)* **Baby-stage care mistakes**~~ **RESOLVED (gap-fill #3, tamalib):** Babytchi can never book a CM, so thaao is right. Only a call raised at the evolution minute can produce a Marutchi CM (§3.2).
15. *(Added by the verifier)* **P2 "V1" vs "V2" programming** (thaao): do JP Series 2 and the English P2 use different growth thresholds from the P1/JP S1? No ROM evidence either way.
16. ~~**Snacks on the original**~~ **RESOLVED (gap-fill #3):** yes, −1 per snack while healthy (executed). A baby dies by reaching 3 sicknesses in the stage (0x049 ≥ 3); the 45-min counter makes that achievable with snacks.

---

## Verification log

The adversarial verifier ran this pass on 2026-12-15. Primary files were re-downloaded and read directly:
* rhubarbtart: `tama_notes.txt`, `stats.txt`, `timeline.py`, `utils.py`, `p1hackinglog.html`, the ROM dump log, `angelStats.txt`, `angel notes.rtf`, `umino notes.rtf`, `umino_stats.txt`, `morino notes.rtf`, `morino_stats.txt`, `osumesuhackinglog.html`, `tamamisc.html`.
* MAME: `tamag1.cpp` at the cited commit, and `e0c6s46.cpp`.
* thaao.net: P1/P2 guide and character pages.
* mimitchi.com: q2, q13, q14, tamatip, tamainfo, log172–175.
* tamapalace post, Tamavault, Wikipedia wikitext, and Tamagotchi Wiki wikitext via the MediaWiki API.

The discipline-gate model and the §7.2 lifespan model were independently re-implemented.

| # | Claim | Verdict | Note |
|---|---|---|---|
| 1 | Egg hatches 5 min after clock set; `0x07c`=5; Angel 5; Mori 3 | **confirmed** | `tama_notes.txt`, Angel notes ("Starts at 5"), Morino notes ("set to 3 … other models it's 5"); thaao, mimitchi, Wiki all say 5 min. Umi uses a different address (`0x140`), also 5. |
| 2 | Baby evolves at 65 min (60 awake + 5-min nap at 40); poops 15/45; sick ~33 | **confirmed**; sickness refined by gap-fill #3 (50 min with no snacks, 33 with about 12 snacks; ROM executed) | tamapalace (original hardware), thaao, Wiki Babytchi page; ROM `0x215`=5, `0x216`=40, `stats.txt` 60 min. (thaao P2: Shirobabytchi sick "about 30 min".) |
| 3 | Evolution = awake/not-sick minute countdown: Marutchi 1380, Tamatchi 2220, Kuchitamatchi 1380, Maskutchi→Bill 2880 | **confirmed** | `stats.txt` values; `tama_notes.txt` `0x210` "not decremented while sleeping", decremented only if not sick (**the "not sick" part is refuted by gap-fill #3: it also decrements while sick**). mimitchi 72 h / 48–52 h observations agree. |
| 4 | Age +1 on every wake-up incl. baby nap | **confirmed** | thaao P1/P2 guides, Wiki, `timeline.py`. |
| 5 | Cumulative CM (`0x042`) and DM (`0x051`), never reset; worst→best vector scan | **confirmed** (mechanism); baby-stage inclusion **disputed** | Matches `tama_notes.txt` verbatim. The Wiki Care page says care mistakes "carry over" on the original. Whether baby mistakes count is unproven (thaao says they don't); see §3.2. |
| 6 | Marutchi ≤2 CM → Tamatchi (t1 ≤2 DM / t2 ≥3), ≥3 → Kuchitamatchi; fans 0–1 | **confirmed** (ROM), conflict kept | ROM notes verbatim. Wiki Tamatchi page "two or less" supports the ROM. The draft wrongly said the Wiki gives 0–1 (fixed). The fan 0–1 figure is from thaao "Classic" (Marutchi page) and Tamavault. |
| 7 | Type-1 Tamatchi adult table | **confirmed** | Exactly as in `tama_notes.txt`; thaao Rerelease and Tamavault agree for these rows. |
| 8 | Type-2 Tamatchi and Kuchitamatchi t1/t2 tables | **confirmed** (vs ROM notes) | Verbatim ROM-note match. The draft said thaao's Rerelease column matches "exactly"; it does not for the Kuchitamatchi rows or the Marutchi DM split (fixed). |
| 9 | Secret only from type-2-Tamatchi Maskutchi, ~2880 awake min, ~age 10 (9–12), sick shortly before | **confirmed**, with a disputed age source | The ROM analyst calls it "still my theory". Wiki Maskutchi/Oyajitchi pages: "4 days … around age 9 and 10 … regardless of quality of care". mimitchi 9–12 and sickness omen confirmed. Wiki Bill page and Tamavault say 14–15, added as DISPUTED/LOW. |
| 10 | P1 sleep/wake times; P2 same | **confirmed** | `stats.txt` and thaao P1 table identical. thaao P2 table: Tonmarutchi 8–9, teens 9–9, Zuccitchi 11–11, Takotchi 10–10, others 10–9. |
| 11 | Min weights (5/10/20/20/30/30/30/20/10/20/30), max 99 | **confirmed** | `stats.txt` and thaao agree. (The Wiki Tarakotchi page says base weight 30, an outlier.) |
| 12 | Heart-loss intervals and ¼-shrink vectors | **confirmed** (values); floor and trigger **disputed** | Values verbatim from `stats.txt`; `do_f3d` in `utils.py`. The Wiki says the original floor is 6/7 min, not 5/6. The hacking log ties the shrink onset to "first gets sick"; see §3.5. |
| 13 | Sickness intervals 990/1656/660/3900/2808/2592/1170/360/660 | **confirmed** (values) | Verbatim from `stats.txt`. "Awake minutes" is the simulator's assumption, not stated in the RAM notes. |
| 14 | 3rd sickness per stage kills (`0x049`); old age = 3 × sickness interval; 5 adult CM kills (`0x04f`) | **confirmed** | `tama_notes.txt`; `timeline.py` (`timeToEnd = 3 × sickness`); Wiki Death page states both rules for the original independently. |
| 15 | Mametchi max ~21–22; mimitchi log Mametchi died at 21; Nyorotchi ~6–7; Bill ~25 | **corrected** | Wiki Mametchi page 21–22 (original) / 24 (replica) confirmed. The model table was reproduced exactly. **mimitchi log174 is a 2024 replica log and that death was from neglect**, so it was removed as evidence. Wiki Death page "lowest ~7, highest ~25" supports the range. |
| 16 | Misbehaves exactly enough to fill discipline: 4 calls from 0 %, 2 from 50 %; checks every 6/7 heart drops | **confirmed** (minor corrections) | Re-ran `shouldDiscipline`: calls at checks 1, 2, 3, 9 and 1, 5. Wiki and mimitchi agree. Corrections: ignoring calls skips every 16th check, and the Wiki says Marutchi itself makes 4 calls (the model predicts about 3). |
| 17 | Discipline reset per character at evolution (adult 100/50/0 %; teen 0 or 50 %) | **confirmed** | `stats.txt`; Wiki Marutchi/Tamatchi pages (75–100 % → teen starts 50 %). |
| 18 | MAME tamag1: 12,288-word ROM, "Tamagotchi (USA)" 1997, E0C6S46 @ 32.768 kHz, 32×16 LCD | **corrected** | The ROM is 0x3000 **bytes** = 6,144 12-bit words (MAME `e0c6s46.cpp`: "6144x12 ROM"; rhubarbtart: 2 bytes per instruction). Name, year, CPU, clock and LCD confirmed. |
| 19 | P2 roster per series (Pochitchi/Nyatchi; Sekitoritchi/Charitchi/Zatchi) | **confirmed** | thaao P2, mimitchi q14. Bill's Japanese name is "Sam" (Wiki), added. |
| 20 | P2 = P1 engine slot for slot; Kusatchi↔Nyorotchi, Takotchi↔Tarakotchi; mimitchi reverse | **partly confirmed / disputed** | The mapping is supported (thaao Kusatchi/Takotchi pages; Wiki explains mimitchi's order as Bandai's chart misplacement). But thaao says JP S2 and the English P2 run "V2 programming", so slot-for-slot equivalence is only solid for JP S1. log174 was replica evidence, not P2-original evidence. |
| 21 | JP death = ghost + gravestone; EN = angel; A+C new egg keeps clock | **confirmed / refined** | EN P1 = angel among stars; **EN P2 = UFO in space** (Wiki). A+C keeps the clock (thaao, mimitchi, Wikipedia). Good-care adults lay an egg before death (`0x04e`). Age-at-death button DISPUTED (C: Wikipedia/Wiki; B: thaao). |
| 22 | No generation counter; Bandai age-rating bands | **confirmed** | Rating bands verbatim on mimitchi tamainfo ("the scale Bandai prints in the Tamagotchi Instructions"). No source shows a P1/P2 generation counter. rorystamalog not re-checked. |
| 23 | Angel growth chart (CM reset; AP thresholds 40/30; secrets) | **confirmed** | `angel notes.rtf` growth chart verbatim; `angelStats.txt` table values match. |
| 24 | Umi death conditions (5 sick, 5 CM, 12 h hunger, 6 h sick, 11 h water) | **confirmed** vs ROM notes; water **disputed** | `umino notes.rtf` "Death conditions" list matches. Wiki says 14 h for dirty water. |
| 25 | Release dates | **confirmed with conflicts** | JP P1 23 Nov 1996 (Wiki, Wikipedia, mimitchi). US 1 May (Wikipedia, mimitchi) vs 28 May (Wiki; Wiki gives Canada 1 May). P2 Feb 1997 (Wikipedia) / "early 1997" (Wiki). Angel Aug 1997 / Feb 1998, OsuMesu Dec 1997, Mori Feb 1998, Umi Mar 1998 / Ocean Aug 1998 all match the Wiki. |
| 26 | Replica differences (67/68 min baby, more calls, snack deaths, Mametchi ~24) | **confirmed / corrected** | tamapalace (67/68 min, sickness after nap), thaao, Wiki. The original-side snack row was corrected: snacks can sicken, and can kill a baby, on the original too. |
| 27 | Analyst lists "P1/P2/angel/morino" as sharing the same aging algorithm | **unverifiable** | Not found on the hacking log or tamamisc page. |
| 28 | tamamisc has Santaclauchi and Mothra stat files | **refuted** | tamamisc lists Angelgotchi, Genjintch, Tamaotch, Yasashii, Morino and Umino only. |
| 29 | Debatchi/Gozarutchi not in P1/P2 | **confirmed** | Wiki: both debuted 2004–05 (Tamagotchi Plus/Connection). |
| 30 | "Most minute counters are BCD" | **refuted / removed** | Only age, weight and clock are documented as decimal; the hacking log says "very few things … are done in decimal mode". |
