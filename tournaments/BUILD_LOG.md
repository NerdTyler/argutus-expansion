# ArgutusTournaments — BUILD LOG (Phase 10 expansion wave)

**Ordered:** Tyler, 2026-11-27 21:34 EST ("build them").
**Scope of this pass:** BUILD + TEST + STAGE ONLY. Nothing deployed,
no SSH, no restarts. Built 2026-11-27 (VM clock 2026-11-28 UTC).

## Layout

Mirrored from ArgutusJustice (the most recent new plugin):
`plugin-hybrid-1.21.1/` (MC 1.21.1 / Youer, Java 21 bytecode,
version `1.0.0-hybrid1`) + `plugin-vanilla-build/` (Paper 26.3,
JDK 25, version `1.0.0`). Sources are identical between variants
except `plugin.yml` version — the Justice pattern exactly. One
cross-version accommodation: Paper 26.3 renamed
`Attribute.GENERIC_MAX_HEALTH` to `MAX_HEALTH`, so the max-health
attribute is resolved reflectively (`TournamentsManager.
maxHealthAttribute`) and compiles on both APIs.

Package `com.argutus.tournaments`: logic (BracketMath, EntryMath,
PurseMath, BookMath, RenownMath, SimMath, GamblingGate), model
(Tournament/Entrant/Bout/Stake/Renown records), store
(TournamentsData/Store + the SHARED RenownData/RenownStore),
hooks (Factions, NPCs, Faith, Companies, Justice, Crown, Core,
Vault — all reflective softdepends), TournamentsManager,
RefereeListener, TournamentHub (GUI), TournamentCommand (text).

## Build

Maven 3.9.11 (`~/workspace/tools/apache-maven-3.9.11`) with
`-s /home/hatch/.m2/settings.xml -Dmaven.repo.local=/home/hatch/.m2/repository`,
JAVA_HOME = JDK 25 (`~/workspace/jdks/jdk-25.0.5.1+2`), per variant
`clean package`: **BUILD SUCCESS on both variants.**

## Tests — 48 per variant, all green, both variants

| Class | Tests | Covers |
|---|---|---|
| BracketMathTest | 8 | seeding (renown first, first-timers by entry order), fold pairings, byes to top seeds, yield rule incl. deathmatch exception, clock decision/draw advancement, ring-out/disconnect graces, grand-melee placements |
| EntryMathTest | 6 | **citizen-in-deathmatch invariant (R27)**, war-enemy invitation (R28), barred list, champion/entrant caps, withdrawal refund-vs-forfeit |
| PurseMathTest | 7 | purse = seed+fees+premium, split sums EXACTLY with remainder to winner, missing placements fold to winner, semifinalist shares, **champion split R29**, grand-melee top-3, cancellation refunds every coin |
| BookMathTest | 7 | pari-mutuel pro-rata + cut, **paid out + cut = pool (no money created)**, no-winner full refund, citizen bet cap, cancellation refunds, zero cut |
| RenownMathTest | 5 | placement points, open-kit half renown, draw credits no win, epithet tiers/names, titles |
| SimMathTest | 6 | ladder steps, rating composition/clamps, **gap floor (3 steps) cannot be upset over 200 seeds**, coin flip at even ratings, target-archery rings + tiebreak |
| GamblingGateTest | 7 | **every matrix cell**: no-law closed, unreadable code closed, theocracy faith-ban closed under both modes, HARD closed, ADVISORY open-with-warning, default modes, reasons never silent |
| TournamentsDataCodecTest | 2 | full state round-trip; shared renown store round-trip |

§T16 invariants under test: no path creates money (BookMath +
PurseMath suites); a citizen can never be entered in a lethal
bout (EntryMath); a cancelled tournament refunds every escrowed
coin to its source (PurseMath + BookMath).

## Staged artifacts (staged-phase10/)

- `ArgutusTournaments-1.0.0-vanilla.jar` — sha256 in SHA256SUMS.txt
- `ArgutusTournaments-1.0.0-hybrid1.jar` — sha256 in SHA256SUMS.txt

## GitHub

NO repo exists for ArgutusTournaments. Push-ready NUL-delimited
paths manifest at `~/workspace/argutus-tournaments-paths.bin`
(relative paths, source tree only, `target/` excluded) —
**awaiting Tyler repo creation** (an empty public repo, the
standing pattern). No push attempted.

## Known gaps / parity debt (named, per the Interface Law)

1. **Citizen champion personal share (R29)** is split correctly
   and the faction remainder deposits to the faction treasury,
   but the champion's personal share cannot be deposited into a
   citizen purse: ArgutusNPCs exposes no purse-transfer API to
   sibling plugins (verified against the Justice NPCs hook
   surface). The credit is ledgered (`CHAMPION-PERSONAL` lines in
   the public book ledger + log) until NPCs grows such an API.
2. **Citizen-initiated bets (§T9)**: BookMath's citizen cap is
   implemented and tested, and citizen bettors are representable
   in the book records, but no actor surface exists for a citizen
   to place a bet (citizens act only through NPCs/Director
   automation in this stack); player betting has full GUI+text
   parity.
3. **§T12 artifact prizes** use the spec's own interim fallback
   (named mundane blade) — ArgutusArtifacts has not shipped; no
   retroactive enchantment when it does (spec discipline).
4. **ARENA building type (§T2)**: grounds are designated by
   name/position through the call (the grounds is where the
   caller stands; groundsId may carry the claim key for the §T10
   evacuation check). Registration of ARENA as an NPCs building
   type via the §28.10d registration hook awaits an NPCs-side
   registration API — no sibling plugin registers building types
   today, so none was invented here.
5. **Double elimination (§T6, `melee-double-elim`)**: config key
   ships per §T15; the bracket engine implements single
   elimination (the spec default). The config comment marks it.
6. **Crown triumph appends** resolve reflectively against
   several plausible ledger method names and skip silently when
   Crown exposes none (§T8's own rule) — worth a live check at
   deploy time against the real Crown API.

---

## 1.0.2 — audit-fix sweep (2026-11-28, per ~/workspace/argutus-audit-2026-11-28.md)

Versions: vanilla `1.0.2`, hybrid `1.0.2-hybrid1`. Tests: 54 -> **61 per variant, all green, both variants** (new: RenownStoreTest 5, PendingPayoutCodecTest 2). No locked design numbers moved (purse math, splits, fees untouched). CRIT-2 (completeFormat idempotency, fixed in 1.0.1) verified present and left intact.

- **HIGH-5 (Tournaments half) — crash-window double-pay:** the 1.0.1 persist-before-payout ordering in settlePool / refundFee / refundAllStakes / cancel / completeFormat was verified and kept; 1.0.2 closes the remaining hole — every external payout failure now leaves a persisted, retryable record (see MED-10), and cancel's seed return / payFaction / the licensed-book cut go through the same checked path.
- **HIGH-6 — RenownStore cross-server race:** renown is now **per-person files** in a shared directory (the ArgutusCore PlayerFiles treatment): the configured `tournaments.renown-file` path ("renown.yml") derives a sibling directory ("renown/") holding one atomically-saved file per person; a write loads and saves ONLY that person's file. Legacy renown.yml imports **once** (records written only where no per-person file exists; legacy file renamed to `renown.yml.imported`). **Deploy note:** the shared bind mount must become the `renown/` DIRECTORY, not the single renown.yml file.
- **MED-7 — daily watermark:** `lastDailyDate` is stamped only AFTER `runDailyCycle()` completes; an exception is logged and the day stays un-stamped so the cycle retries next tick.
- **MED-8 — atomic saves:** all store saves (TournamentsStore, RenownStore per-person files) write a temp file + atomic rename via `store/AtomicYaml`.
- **MED-10 — Vault deposit results checked:** payPerson, settlePool, refundFee, refundAllStakes (plus payFaction, cancel seed return, licensed-book cut) check the deposit/treasury result. On failure the money is NOT written off: a PENDING `PayoutRec` is persisted in tournaments.yml and retried by `retryPendingPayouts()` on enable, on the daily cycle, and on admin settle, until it lands (marked PAID). The state-guarded caller paths never re-enter, so the queue cannot double-pay.
- **HIGH-1 — hooks:** all 8 hooks (Factions, NPCs, Faith, Companies, Justice, Crown, Core, Vault) converted to the ArgutusNPCs 1.4.2 pattern: transients (plugin absent / not yet enabled / manager() null / Vault present but no economy provider yet) NEVER latch and retry on next use; only a genuine post-enable reflective signature failure hard-caches, with a distinguishing log line. FactionsHook's constitution-hook sub-latch now latches only after a successful invoke. The enable-path `factions.available()` verdict in ArgutusTournaments is log-only and can no longer poison the cache.
- **LOW-11 — day math:** `todayEpochDay()` uses the configured `timezone` key (same key the scheduler reads) via the pure, tested `epochDayAt(millis, zone)`; the hardcoded America/Detroit is now only the config default/fallback.
- **LOW-10 — citizen champion personal share:** re-checked ArgutusNPCs' published API (plugin class: manager(), citizen counts; no purse credit anywhere on the hook surface — the citizen purse is NPCs-internal). No real rail exists, so the books now tell the truth: the share is ledgered as `CHAMPION-PERSONAL-UNPAID ... PENDING — NOT credited` with a warning log, instead of "credited". No payout rail invented; NPCs tree untouched.
