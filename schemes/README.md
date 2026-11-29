# ArgutusSchemes — an addon for the Argutus stack

Espionage's offensive half: slow, deniable, faction-level
operations run over days against a named target, powered by the
access the Phase 9 espionage runtime (§25.11) already built.
Espionage is the EYES; schemes are the HANDS. A scheme is STARTED
once and RIDDEN — it advances on the daily cycle (04:00
America/Detroit) with no daily input, no feeding, no check-in
chore.

**Install:** put `ArgutusSchemes.jar` in `plugins/` alongside the
stack. Softdepends on ArgutusFactions / ArgutusNpcs /
ArgutusCrown / ArgutusJustice / Vault and degrades per seam (see
the Phase 10 build report for the seam list). Without Factions
the scheme systems stay off — a scheme is a faction act.

## Status (2026-11-28): 1.0.1 / 1.0.1-hybrid1 BUILT + TESTED + STAGED, not deployed

- **1.0.1 audit-fix sweep (2026-11-28):** HIGH-1 hook discipline
  (HookLatch — transients never latch, CrownHook null-seam fixed,
  Vault provider race fixed), MED-7 daily watermark stamped only
  after a fully successful cycle, MED-8 atomic temp+rename saves.
  Full record: SPEC.md §S17. Jars in `staged-auditsweep/`.

## Status (2026-11-27): 1.0.0 BUILT + TESTED + STAGED, not deployed

- Full design in [SPEC.md](SPEC.md) (§S0–§S16, rulings R54–R60):
  four schemes — **Fabricate Claim** (the agent-run form of
  Crown §C2's fabrication project; project XOR scheme per claim,
  R58; late exposure destroys the claim, never voids the
  annexation, and grants the victim an annexation-grade casus
  belli, R55), **Sway/Turn** (citizens covertly; PLAYER officers
  only through the R56 overt bribe — offer shown, player decides,
  refusal spends the scheme and the player keeps the record),
  **Undermine** (capped legitimacy weather, floor-enforced), and
  **Assassination** (citizens only, never players; CONFIRM-AT-READY
  by default or PRE-AUTHORIZED at initiation, either form a signed
  act, R59) — plus **HUNT**, the counter-scheme, in both postures:
  suspicion-backed and blind standing (dearer, weaker), R60.
  Sabotage is NOT a scheme (§S8 — espionage missions and
  war/Justice own it).
- Handicap law (§S10): NPC factions run the full menu vs NPC
  factions at ×0.7 cadence and cap 1; against player factions
  they may run HUNT only — offensive attempts resolve as flavor
  no-ops. The Director NEVER initiates a scheme for a player
  faction at any mandate level (§S11), rejected at the API.
- Every player-facing function ships twice per the stack's
  INTERFACE LAW: the `/schemes` GUI hub (schemes page, start
  wizard, HUNT, suspicion, the R56 bribe panel) and the
  `/schemes` text command with full parity + tab completion;
  `/schemes admin …` for RCON/console. No BlueMap layer, ever
  (§S13).

## Builds

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `1.0.1`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (JDK 21 target), version `1.0.1-hybrid1`
- Tests: 50 per variant (SchemeMath 13, SchemeValidation 8,
  SchemeEngine 13, SchemesData codec 2, HookLatch 6,
  DailyStamp 5, SchemesStore 3), all green.
- Staged jars + sha256: `staged-phase10/` (deploy is the
  coordinator's job — players online).
- GitHub: NO repo exists yet — push-ready NUL-delimited paths
  manifest at `~/workspace/argutus-schemes-paths.bin`, awaiting
  Tyler repo creation.
