# ArgutusArtifacts — an addon for the Argutus stack

Named, unique, **physical** things with real history: the sword
forged for a faction's founding, the saint's relic resting in a
Faith cathedral, the coronation regalia a dynasty would go to
war to get back. A sixth stack addon, separate jar, both
variants, house architecture law: softdepends on
ArgutusFactions / ArgutusCore / ArgutusNPCs / ArgutusFaith /
ArgutusCrown / ArgutusJustice / ArgutusCompanies / Vault,
graceful degradation with any subset (SPEC A15), install-order
independent with first-run catch-up (A1.4).

**Install:** put `ArgutusArtifacts.jar` in `plugins/` alongside
the stack. An artifact is a real item in the world carrying its
id in its persistent data — one live bound item per artifact
id, ever. Dupes are **deleted** on detection (R3). Capture of a
dropped artifact vests only after the enemy holds it a full
24h (R4). Destruction is real — unless the **rite of
preservation** (cathedral-tier, officiated, heavy consumed
cost) has made that one artifact indestructible; it can still
be stolen, captured, ransomed and lost (R2). Citizens and NPC
rulers may hold artifacts (R6). Effects are **events, not
auras**: Crown legitimacy moves only as ledger EVENTS of five
classes through Crown's seam (never a score — invariant I2),
Faith reads the single relic-resting fact, Justice takes
artifact theft as an aggravated theft case. **No BlueMap
markers for artifacts, ever (R5)** — no map integration exists
in this plugin at all.

## Status (2026-11-27): 1.0.0 BUILT + STAGED, awaiting deploy

- Full design in [SPEC.md](SPEC.md) (A0–A15, rulings R1–R7
  written into the text): provenance ledger (append-only),
  forging commissions, Faith canonization, charter discovery
  (API live, inert until Charters ships), tournament prizes,
  seeded world artifacts, and **THE GREAT WORK hook** —
  `mintGreatWorkArtifact(...)` on the main class is the mint
  entry point NPCs §30 project type 7 calls.
- Faith 1.2.0 pilgrimage seam exposed with the exact probed
  signatures, on both the main class and the manager:
  `public String relicFaithAtTemple(UUID templeId)` and
  `public String relicFaithAt(String locRef)` — each returns
  the faith id the resting relic belongs to, or null when no
  relic is present (Faith then uses its admin registry).
- Every player-facing function ships twice per the stack's
  INTERFACE LAW: the `/artifact` GUI hub (Registry, Mine,
  Provenance, Commission, Transfer, Display, Rite) and the
  `/artifact` text command with full parity + tab completion;
  `/artifact admin …` for RCON/console. No exceptions.
- Staged jars + sha256 in `staged-phase10/` (see BUILD_LOG.md).
  **Not deployed** — deploys are the coordinator's call.
- No GitHub repo exists yet for this plugin:
  `argutus-artifacts-paths.bin` is the push-ready NUL-delimited
  file manifest, awaiting Tyler repo creation.

## Builds

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `1.0.0`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (JDK 21 target), version `1.0.0-hybrid1`
- Tests: 31 per variant (FameMath 6, PrestigeMath 6, RansomMath 3,
  ArtifactLogic 8, ArtifactsData codec 3, relic seam 5), all green.
