# ArgutusArtifacts — BUILD LOG (Phase 10 expansion wave, 2026-11-27)

Built to SPEC.md (A0–A15, rulings R1–R7 in the text) in the
ArgutusJustice dual-variant layout. BUILD + TEST + STAGE ONLY —
not deployed, no server touched (players online; deploys are
the coordinator's job).

## Builds

- Hybrid: `plugin-hybrid-1.21.1/` — Paper API 1.21.1, Java 21
  bytecode, version `1.0.0-hybrid1` → BUILD SUCCESS
- Vanilla: `plugin-vanilla-build/` — Paper API 26.3, JDK 25,
  version `1.0.0` → BUILD SUCCESS
- Sources are identical between variants except plugin.yml
  version; poms differ only in version + paper-api (the Justice
  pattern, verified by diff).

## Tests — 31 per variant, all green, both variants

- FameMathTest 6 · PrestigeMathTest 6 · RansomMathTest 3
- ArtifactLogicTest 8 (I1 dupe deletion, R4 vesting clock,
  A7.2 inheritance routing, I2 closed Crown-event set, A4.2
  Annals gate, A8.1 theft classification)
- ArtifactsDataCodecTest 3 (round-trip, I3 append-only, corrupt-map degradation)
- ArtifactsDataRelicTest 5 (the Faith F13.2 relic-fact seam)

## Staged (staged-phase10/)

- `ArgutusArtifacts-1.0.0-vanilla.jar`
  sha256 a6b7d60648d2bf2cb3755e72836cd48c8f57b3478997212a82f99ec6b8421b58
- `ArgutusArtifacts-1.0.0-hybrid1.jar`
  sha256 fbb447cc7f1a980e256d6721521d0aa0db1051af17535c0e6e164926f25b7202
- `SHA256SUMS.txt`

## GitHub

No repo exists for this plugin. `argutus-artifacts-paths.bin`
(NUL-delimited, sibling habit) is the push-ready manifest —
**awaiting Tyler repo creation**. No push attempted.

## Flags / remainders (nothing silently retuned)

1. **Crown event seam (A5.1b):** the shipped ArgutusCrown build
   exposes NO public legitimacy-event append method (its ledger
   write is internal to CrownManager). CrownHook resolves
   tolerantly (recordLegitimacyEvent / appendLegitimacyEvent /
   recordCrownEvent on plugin or manager) and drops events
   silently per A15 until Crown exposes a seam. I2 still holds:
   the only classes that can ever be sent are the five in
   ArtifactLogic.CROWN_EVENT_CLASSES, enforced in the hook.
2. **REGALIA_ENTHRONED** is defined and mapped but no caller
   fires it yet: the succession/coronation moment belongs to
   Crown/NPCs — they can fire it through the transition when
   their succession code calls in; Artifacts does not invent a
   coronation trigger of its own.
3. **Seeded world artifacts (A3.5):** the two default config
   entries ship `place: false` (record-only LOST artifacts).
   Set `place: true` + a container's world/x/y/z per entry to
   have catch-up put the physical item in that container.
4. **Extra tuning keys beyond the A12 table** (all in
   config.yml, all DESIGN DEFAULTs): `commission.base-cost`
   300, `commission.founding-window-days` 14,
   `prestige.prize` 5, `prestige.trophy` 3 (A10's TROPHY-as-held
   tier), `prestige.transit-multiplier` 0.3, the full
   `fame.weights` / `fame.band-*` / `holder-bonus` /
   `age-bonus-*` set A10 requires, `ransom.prize-base` /
   `trophy-base` 150, `rite.material` NETHERITE_INGOT ×
   `rite.material-count` 4 (the "rare materials burned" of
   A9.3, which the table prices in days/money only).
5. **Display points require a container block** (chest/barrel)
   at the point in this build — the item physically rests in
   the container, which is what makes A0.1 physicality and
   container-close custody (A2.2) true. Item-frame/armor-stand
   points from A6.2's wording are not separately modelled;
   theft interception is identical because removal still runs
   through the plugin.
6. **Citizen smith assignment** runs through
   ArtifactsManager.takeCommission(smithKey, ...) — the API
   NPCs/the Director calls; players taking a commission
   personally are level 1 smiths for fame-band purposes (A3.1's
   anvil-side role is the contract's, and no contract surface
   for smith levels exists yet).
7. **A11.2 hub hooks into siblings** (/f Regalia page, /faith
   Relics page, /npc Heirlooms line, peace-terms artifact
   clauses) are surfaces OWNED by those plugins; this build
   exposes everything they need through the public API
   (artifactPrestigeOf, relicRestsAt, relicFaithAtTemple,
   relicFaithAt, custodyOf, settleInheritance) and does not
   edit sibling code.

---

# ArgutusArtifacts 1.0.1 / 1.0.1-hybrid1 — audit-fix sweep (2026-11-28)

Fixes from the 2026-11-28 codebase audit (`~/workspace/argutus-audit-2026-11-28.md`).
No locked design number or mechanic changed; money paths untouched
(verified transfer-clean in the audit); the public API's null-guards
(the audit's verified-safe exemplar) are unchanged.

- **HIGH-1 (hooks):** all hooks (Companies, Core, Crown, Factions,
  Faith, Justice, Npcs, Vault) converted to the ArgutusNPCs 1.4.2
  proven pattern: `RetryableHook` + `HookRetryMath` + `HookRetryDriver`
  (300 ticks / 40 attempts, late-connect callback). Transients —
  target absent, present-but-not-enabled, `manager()` null, Vault
  present with no economy provider yet — NEVER latch; only genuine
  post-enable reflective signature failures hard-cache, with a
  distinguishing "HARD-CACHED (genuine post-enable signature failure;
  will not retry)" log line. Factions/Npcs/Companies null-seams closed
  the same way. Enable-path `available()` calls (the enable log line)
  can no longer poison hook state.
- **HIGH-3:** `ArtifactsManager.catchUp()` sets `catchUpDone` ONLY
  after the Factions-dependent founding-regalia offers actually ran.
  If Factions is unavailable it stays false (seeded-artifact work is
  idempotent) and retries on a later boot/enable or via the retry
  driver's Factions late-connect callback (`retryCatchUp()`).
- **MED-7:** the daily cycle stamps `lastDailyDate` only after
  `reconcile()` succeeds; a failure is logged and the watermark is
  NOT stamped, so the cycle retries on the next tick.
- **MED-8:** `ArtifactsStore.save()` writes to `artifacts.yml.tmp`
  and atomically renames over the live file (fallback to a plain
  replacing move where ATOMIC_MOVE is unsupported).
- **MED-14:** `today()` is now the America/Detroit service day at
  the 04:00 reset (config `timezone` / `daily-reset-time`), via the
  new pure `logic/DayBoundary` — the same boundary the scheduler
  uses; fabrication/expiry no longer roll at 19:00–20:00 Detroit.
  The daily watermark uses the same service date.

## Tests — 41 per variant, all green, both variants (was 31)

New: DayBoundaryTest 4 (MED-14), HookRetryMathTest 5 (HIGH-1),
ArtifactsStoreAtomicTest 1 (MED-8). All pre-existing suites unchanged
and green. Vanilla: Paper 26.3 / JDK 25, `1.0.1`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.1-hybrid1`. Sources identical between variants
except plugin.yml version (verified by diff).

## Staged (staged-auditsweep/) — NOT deployed

- `ArgutusArtifacts-1.0.1-vanilla.jar`
  sha256 4dac93e90fa6878432ff67af47a656d28f6acae1bc24336b358e7d555d5b9546
- `ArgutusArtifacts-1.0.1-hybrid1.jar`
  sha256 d6522b47725c1cfed199e7dbc35df68612d63ee97cbd74b435d553f4b6004385
