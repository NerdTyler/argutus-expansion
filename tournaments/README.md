# ArgutusTournaments — an addon for the Argutus stack

Called tournament events: a host faction spends treasury to stage
a day of judged combat at a designated arena — brackets, purses,
citizen champions, a pari-mutuel book, renown and the Annals. An
**optional addon**: the stack runs without it, and a faction that
never hosts loses nothing.

**Install:** put `ArgutusTournaments.jar` in `plugins/` alongside
the stack. Softdepends on ArgutusFactions / ArgutusCore /
ArgutusNPCs / ArgutusFaith / ArgutusCompanies / ArgutusJustice /
ArgutusCrown / Vault and degrades gracefully per hook (no Justice
→ the book's law gate reads closed; no Crown → triumph entries
are skipped silently; no NPCs → no citizen champions). Install
order does not matter. The renown store (`tournaments.renown-file`,
default `renown.yml` in the data folder) is SHARED between both
servers at deploy time — the races/wallet pattern: a single-file
bind mount with the hybrid copy as master (R32).

## Status (2026-11-27): 1.0.0 BUILT + TESTED + STAGED — not deployed

- Full design in [SPEC.md](SPEC.md) (§T1–§T17, rulings R27–R33):
  tournaments as called events (never timers), the yield rule —
  citizen bouts are NEVER lethal; deathmatch cards are opt-in,
  player-only, default off (R27) — war enemies admitted only by
  explicit invitation under the truce (R28), champion winnings
  split faction + personal share 0.25 (R29), BOTH books — system
  book (cut burned) and licensed company books (cut kept) — behind
  the law × faith GamblingGate (R30), results IN-GAME ONLY, no
  bridge posting (R31), renown and titles SHARED across both
  servers (R32), Directors may host for NPC factions (R33).
- Every player-facing function ships twice per the stack's
  INTERFACE LAW: the `/tournament` GUI board (Upcoming, Enter,
  Champions, Bracket, the Book, Renown, Results, the Call wizard,
  Manage) and the `/tournament` text command with full parity +
  tab completion; `/tournament admin status|settle|void` for
  RCON/console in addition.
- All tuning numbers are in `config.yml` (§T15) and remain DESIGN
  DEFAULTS awaiting Tyler's ruling and the balance audit.

## Builds

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `1.0.0`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (JDK 21 target), version `1.0.0-hybrid1`
- Tests: 48 per variant (BracketMath 8, EntryMath 6, PurseMath 7,
  BookMath 7, RenownMath 5, SimMath 6, GamblingGate 7, codec 2),
  all green. Staged jars + sha256 in `staged-phase10/`.
