# ArgutusBlockades — an addon for the Argutus stack

Naval blockades: ONE war action inside a declared war — a faction
stations armed ships off an enemy port and strangles its sea trade
until the fleet is beaten, bought off, recalled, unfunded, or the
war ends. Full design in [SPEC.md](SPEC.md) (§B1–§B14, rulings
R67–R72).

**Status (2026-11-27): 1.0.0 BUILT + TESTED + STAGED ONLY — NOT
DEPLOYED.** Jars in `staged-phase10/` with SHA256SUMS.txt. Deploy
is a separate coordinator step. **No GitHub repo exists yet —
awaiting Tyler repo creation** (push-ready NUL-delimited paths
manifest at `~/workspace/argutus-blockades-release-paths.bin`,
same convention as the Lyra release).

**1.0.1 (2026-11-27): the lift-by-war API.** Exposes
`liftBlockadesForWar(String warId, String blockaderUuid, double
indemnity) -> int` (plus the `liftForWar` alias) on the plugin
class AND the manager — the exact surface ArgutusFactions
1.6.0's `BlockadesHook` probes for the §B8.4 LIFT BLOCKADE
settlement term. warId is the Factions pair key (the key this
plugin's own FactionsHook derives and `commit()` stamps on
records); every open record of the blockader under that war
closes with cause `settlement`, fleets sail home, upkeep stops
that day. The indemnity is informational only — Factions moves
it treasury→treasury itself; NO buy-off immunity is granted
(that window belongs to the mid-war buy-off door alone).
Idempotent: no matching records returns 0. 40/40 tests per
variant. BUILT + TESTED + STAGED ONLY — NOT DEPLOYED; jars in
`staged-phase10/` alongside 1.0.0.

**1.0.2 (2026-11-28): audit-fix sweep** (audit
`~/workspace/argutus-audit-2026-11-28.md`). Fixes: **HIGH-5** —
`acceptOffer` persists the ACCEPTED state (blockade closed +
immunity) BEFORE the Factions transfer commits, re-entry on a
reloaded ACCEPTED offer never pays twice, and a failed transfer
reverts to PENDING/open per the existing fail-safe. **MED-7** —
daily cycle persists immediately after the upkeep withdrawal
step, the `lastDailyDate` watermark is stamped only after the
cycle body succeeds, and the body is exception-safe (logged,
not silently marked done). **MED-8** — `BlockadeStore.save()`
writes a temp file + atomic rename (`store/AtomicFiles`).
**MED-10** — the runner premium checks the Vault deposit
result; on failure the premium is zeroed, the treasury draw is
refunded, and the run is logged unpaid. **HIGH-1** — all five
hooks (Factions/Npcs/Justice/Crown/Vault) follow the NPCs 1.4.2
RetryableHook pattern: transients (absent / not yet enabled /
manager null / Vault present but no provider yet) never latch;
only genuine post-enable reflective signature failures
hard-cache, with a distinguishing "HARD FAILURE (cached)" log
line; enable-path `available()` calls are log-only and cannot
poison state. No locked design numbers changed. 45/45 tests
per variant. BUILT + TESTED + STAGED ONLY — NOT DEPLOYED;
jars in `staged-auditsweep/`.

## How it is wired (the seams — read before deploying)

- **Effectiveness is NOT computed here.** Every E comes from
  ArgutusNPCs `ShipMath.blockadeEffectiveness` via the reflective
  NpcsHook passthrough (§B4). There is no second coverage formula
  in this tree.
- **The Crown bite is a PULL, not a push.** This plugin serves
  `ArgutusBlockades#blockadePressureOf(String factionUuid)`
  (0..1, −1 = no data). Crown must add the proposed config key
  `exhaustion.blockade-per-day: 0.8` and the trailing
  `blockadePressure` parameter in ITS tree — **the Crown tree is
  deliberately untouched by this build**; until Crown pulls, the
  exhaustion bite reads 0 ("as before", §B6 back-compat).
- **NPCs §B14 exposure surface**: ports/ships/guards/sea-graph/
  trade-share reads resolve tolerantly by candidate method name
  on the NPCs manager. Any surface NPCs does not yet expose reads
  as empty/−1 and commits fail with the honest §B2 denial naming
  the missing condition — never a silent success. Fleet-service
  mercenary hulls (R70, NPCs §29.11) and the §24.5/§28.5 runner
  traffic likewise ride NPCs surfaces; this plugin resolves
  player runs (R72) itself and files caught runners into Justice
  through its existing `recordOffense(..., "smuggling")` intake.
- **DEVIATION OF RECORD**: SPEC §B14's design home puts blockade
  state inside ArgutusFactions. Tyler's Phase 10 build order
  (2026-11-27 21:34) builds Blockades as its own plugin mirroring
  the Justice layout, so records live in this plugin's
  `blockades.yml` keyed by warId; war-death cleanup closes every
  record under a dead war the same cycle (§B8.2). The spec text
  was not edited. Likewise §B11 homes the GUI in the /f war panel;
  here the same BLOCKADES section ships as the `/blockade` hub +
  `/blockade` text command (the spec's `/f blockade` subcommand
  set, verbatim) until/unless Factions absorbs the panel.
- **R67**: no lapse ending exists anywhere in this plugin — a
  blockade ends only by battle, recall, accepted buy-off,
  unfunding, or war end. (Removing Factions' shipped 7-day
  auto-peace default is the Factions pass's job, not this tree's.)

## Builds

- `plugin-vanilla-build/` — Paper 26.3, version `1.0.0`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (Java 21 bytecode), version `1.0.0-hybrid1`
- Tests: 29 per variant (BlockadeGate 9, BlockadeMath 13,
  Buyoff 5, BlockadeData codec 1, Parity 1), all green.

## Interface Law parity

Player-facing functions ship TWICE: the `/blockade` GUI hub
(commit flow with §B2 greys + reasons and the §B3 full-bill
confirm screen, ours/theirs panels, offers inbox, runner panel)
AND the `/blockade` text command with full parity + tab
completion; `/blockade admin …` for RCON in addition.
**Parity exception (named, per the law):** GUI REINFORCE directs
the player to the text ship-picker (the button performs no state
change itself; the manager call is identical), and GUI BREAK
dispatches with all berthed hulls + leader-presence only, where
the text path takes the same defaults — no function exists on
only one surface, but hull-by-hull BREAK/REINFORCE composition
is text-only in this build.
