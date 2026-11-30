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

---

# ArgutusArtifacts — 1.0.2 interface-parity fix pass (2026-11-29)

Fixes the 11 Artifacts violations (V1–V11) from the full
interface-parity audit (`~/workspace/parity-audit-20261129.md`):
every player-facing function now has a GUI leg, a text leg, and
the SAME data/rules behind both. BUILD + TEST + STAGE ONLY —
not deployed.

## What changed

- **V1 — gift accept (priority):** `pendingGifts` now records
  `giver|recipient` (logic/ParityRules gift record). The Transfer
  page renders incoming gifts on the RECIPIENT's page with a
  click-to-accept row; the giver's held-row click no longer
  self-accepts (it reports that the recipient must confirm).
  `acceptGift` refuses anyone but the recorded recipient, and a
  failed acceptance (giver offline / no longer holding) no longer
  consumes the pending offer its own message says "waits".
- **V2 — ransom open:** new hub draft page (RANSOMDRAFT) — both
  directions, all three relations, anchor or chat-named price.
  Transfer gains a "yours, held by others" section: rightful
  owners open price-for-return offers in the GUI (click =
  provenance, shift-click = draft page).
- **V3 — ransom decline:** one manager party test
  (`isRansomParty` → ParityRules) gates accept AND decline; the
  text completer offers OPEN offer ids only to parties.
- **V4 — display points:** text resolution is owner-scoped
  (own points, then faction's; the `pointByLabel(null, …)`
  any-owner fallback is gone from the command), completion is
  scoped the same way, and `displayArtifact`/`undisplayArtifact`
  themselves refuse a point the player may not use. A8.1 theft
  semantics for the artifact are untouched.
- **V5 — pagination:** Registry/Mine/Commission/Transfer/
  Display/Rite build their FULL row list and page it (prev/next
  at 45/47, indicator at 46) instead of breaking at hard slot
  caps (45/36/36/45/45/45) with rows silently unreachable.
- **V6 — faction scope:** `ArtifactsData.factionScope` =
  bound-OR-custodied (ParityRules.inFactionScope), used by text
  list and GUI Mine alike; Registry gains the faith/RELIC scope
  toggle the text `list faith` always had.
- **V7 — registry filter in text:** `/artifact list [scope]
  [fragment...]`; the fragment test is ParityRules.matchesFilter,
  the same one the GUI search applies.
- **V8 — founding offer:** announced by `/artifact help`, `list`
  and `status` when the player's faction is in foundingOffers,
  mirroring the hub banner.
- **V9 — world summary:** new ungated `/artifact status` carries
  the hub info item's counts (admin status keeps its superset).
  CALL FLAGGED: player-leg parity chosen over a named gate —
  the counts were already public to every GUI user; gating the
  text twin would have preserved the divergence, not a secret.
- **V10 — info fields:** the shared GUI artifact header prints
  prestige weight and the LAWFUL_CAPTOR ransom anchor, as
  printInfo does.
- **V11 — completion:** commission-post material names (Bukkit
  Material), rite cathedral names from Faith's registry
  (underscore-joined; the rite command reads underscores as
  spaces), giftaccept restored to plugin.yml usage (status
  added there too).

## Tests — 51 per variant, all green, both variants (was 41)

New: ParityRulesTest 7 (gift party rules incl. fail-closed
legacy records, ransom party, point scope, faction scope,
registry filter, pagination math), ArtifactsDataScopeTest 3
(pointsOwnedBy, scoped pointByLabel, factionScope). All
pre-existing suites unchanged and green. Vanilla: Paper 26.3 /
JDK 25, `1.0.2`. Hybrid: Paper 1.21.1 / JDK 21, `1.0.2-hybrid1`.
Sources identical between variants except plugin.yml version
(verified by diff).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.2-vanilla.jar`
  sha256 361ff3a5f482e20cf20f6a313fcd7ac6802bcf0fee7e53be5a211b54f670bf4c
- `ArgutusArtifacts-1.0.2-hybrid1.jar`
  sha256 1ad74ca404388c67599833ba2d1c30bbca248f05ba1e20b0f9412d3d06689861

# ArgutusArtifacts — 1.0.3 parity re-audit mop-up (2026-11-29)

Mop-up of the three NEW findings (N1–N3, all SMALL) the parity
re-audit raised against the 1.0.2 fix build. The re-audit
verified all 11 original violations CLOSED; this build touches
nothing else.

## What changed

- **N1 — ransom open gate (manager):** `ArtifactsManager.openRansom`
  now refuses anyone who is neither the artifact's custodian
  nor its rightful side, via the pure predicate
  `ParityRules.canOpenRansom` — the same two parties the GUI
  Transfer page exposes opens from (held rows; yours-held-by-
  others rows). Both legs call the one manager method, so the
  gate cannot diverge again. The recorded direction is derived
  from the caller's actual role via `ParityRules.opensAsHolder`
  (custodian-only HOLDER; a non-rightful custodian can only
  open as HOLDER; a non-custodian always OWNER), so the
  persisted `openedBy` is truthful by construction — the audit
  found text opens by strangers stamped "OWNER".
- **N2 — provenance pagination (GUI):** `openProvenance` pages
  the ledger newest-first, 36 entries per page under the
  header, using `ParityRules.pageCount/clampPage` with the
  house Previous/Next (slots 45/47) + indicator (46) furniture;
  a new `provenanceOf` map lets page turns re-open the same
  artifact's page, and navigating into a provenance view resets
  the page index. (Side benefit: entries no longer overwrite
  the Back button at slot 49.)
- **N3 — commission browse fields (text):** the bare
  `/artifact commission` / `commission list` readout now prints
  `material` and, while IN_PROGRESS, `daysLeft` — the exact
  fields the GUI commission rows show, from the same
  `CommissionRec` fields.

## Tests — 53 per variant, all green, both variants (was 51)

New: ParityRulesTest +2 — `ransomOpenBelongsToHolderOrRightfulSide`
(custodian yes, rightful side yes, stranger NO, blank/null fail
closed) and `ransomOpenDirectionIsTheCallersActualRole` (the
seven-cell custodian × rightful × requested-direction matrix).
All pre-existing suites unchanged and green. Vanilla: Paper
26.3 / JDK 25, `1.0.3`. Hybrid: Paper 1.21.1 / JDK 21,
`1.0.3-hybrid1`. Sources identical between variants except
plugin.yml version (verified by diff).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.3-vanilla.jar`
  sha256 450a45ee9f5a367b022a3f0916dceea1672a942b89c7b127bf170a56651068b7
- `ArgutusArtifacts-1.0.3-hybrid1.jar`
  sha256 4e70579c43a0254910d0150a2073c697df8f8ac501859da20fff1dc4a7b08aec

(The 1.0.2 jars were replaced in staged-parity/; SHA256SUMS.txt
regenerated in-dir and verified with `sha256sum -c`.)

# ArgutusArtifacts — 1.0.4 parity closure-check fix (2026-11-29)

The targeted closure check on the 42 re-audit items found one
still open: the 1.0.3 N1 ransom gate leaked for UNBOUND
artifacts. `ArtifactsManager.openRansom` composed its rightful
term from `isRightfulSide`, which returns true for any caller
when `rightfulOwnerKey` is blank (the A1.2 custody rule,
ArtifactsManager.java:389-391). A stranger therefore passed
`canOpenRansom` on any unbound artifact, was stamped
`openedBy "OWNER"`, and became payer + receiver with the
custodian as payee — the original N1 act for the unbound
class. The hub's row predicate (ArtifactHub.java:369-370)
already required a non-blank owner; the manager omitted it,
and the 1.0.3 tests pinned the predicate with a
caller-supplied boolean, never this composition.

## What changed

- **Manager gate, one condition wide:** `openRansom`'s
  rightful term is now `ParityRules.ransomRightful(
  isRightfulSide(...), rightfulOwnerKey(r))` — the raw
  rightful read AND a non-blank owner — and the gate runs
  through the new 4-arg `ParityRules.canOpenRansom(player,
  custodian, rightful, ownerKey)`, which applies the same
  guard internally. The guarded term also feeds
  `opensAsHolder`, so the recorded direction matches the
  gate (an unbound artifact has no owner side; its custodian
  opens as HOLDER). Both legs call the one manager method.
- **Scope discipline:** the A1.2 blank-owner rule is
  untouched in `isRightfulSide` itself and everywhere it
  governs custody (display :803, undisplay :834, pickup
  :1345). Observed, reported, deliberately NOT changed:
  `isRansomParty` (:1025, accept/decline party check) also
  reads `isRightfulSide` unguarded — it is not a ransom-open,
  and this build fixes only the open.

## Tests — 55 per variant, all green, both variants (was 53)

New: ParityRulesTest +2 — `unboundArtifactRansomOpensForCustodianOnly`
(stranger refused with rightfulSide=true and owner "" or
null, exactly the manager's 1.0.3 inputs; custodian allowed;
ransomRightful truth table) and
`boundArtifactRansomGateUnchangedByTheOwnerGuard`. Vanilla:
Paper 26.3 / JDK 25, `1.0.4`. Hybrid: Paper 1.21.1 / JDK 21,
`1.0.4-hybrid1`. Sources identical between variants except
plugin.yml version (verified by diff).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.4-vanilla.jar`
  sha256 7bcb057e219b6cc89309f86c600c313299aaba60521a2debdc4244fcc7203bf1
- `ArgutusArtifacts-1.0.4-hybrid1.jar`
  sha256 787f2348beb76c2b0cbc20a08bcd250a3c2bed7740e2b5a2a157ed9835782f80

# ArgutusArtifacts — 1.0.5 N1-family follow-on (2026-11-29)

The 1.0.4 build fixed the ransom-open gate and reported one
adjacent hole it was briefed not to touch: `isRansomParty`
(the accept/decline party check, ArtifactsManager.java:1039
in 1.0.4) read `isRightfulSide` unguarded — the same A1.2
blank-owner term 1.0.4 guarded for ransom-open. On an
UNBOUND artifact any player therefore counted as a ransom
party for an EXISTING offer: a stranger could kill someone
else's negotiation by declining it, or intercept it by
accepting. Same defect class, same gate family as N1;
Tyler's standing order is "fix them all" and 1.0.5 ships in
the same train, so it closes now.

## What changed

- **Manager party test, the same guard:** `isRansomParty`
  now composes its rightful term through the new 5-arg
  `ParityRules.isRansomParty(player, payer, payee, rightful,
  ownerKey)`, which runs the term through
  `ParityRules.ransomRightful(...)` — the guard 1.0.4 built,
  reused, not reinvented. For an unbound artifact the
  parties are only the parties the offer itself names: its
  payer and its payee (the recorded opener and the
  custodian, in whichever direction the offer runs).
- **Every caller inherits the one check:** `acceptRansom`
  and `declineRansom` both gate on the manager test, the
  GUI hub reaches them through those methods, and the text
  offer-list filter (`ArtifactCommand.java:440`) reads the
  same test — no caller keeps an unguarded copy. A grep for
  `isRansomParty` across both trees confirms these are all
  the call sites.
- **Bound behavior unchanged:** with a non-blank owner key
  the composition reduces to exactly the 1.0.4 party set
  (payer, payee, or the rightful side). The A1.2 blank-owner
  rule in `isRightfulSide` itself is untouched, as is every
  custody read.

## Tests — 57 per variant, all green, both variants (was 55)

New: ParityRulesTest +2 —
`unboundArtifactRansomPartyIsOpenerAndCustodianOnly`
(stranger refused with rightfulSide=true and owner "" or
null, in both the owner-direction record shape and the
holder-direction shape 1.0.4+ records; recorded opener
allowed; custodian allowed) and
`boundArtifactRansomPartyUnchangedByTheOwnerGuard`.
Vanilla: Paper 26.3 / JDK 25, `1.0.5`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.5-hybrid1`. Sources identical between
variants except plugin.yml version (verified by diff).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.5-vanilla.jar`
  sha256 5bff73f27b9e3fdce65ecca5d5a52b3e1a8165f20774a99a484ab9457bb30543
- `ArgutusArtifacts-1.0.5-hybrid1.jar`
  sha256 fb2238287093ca87c757948d6ef3fb23d9b54e6b5948f0605a19879bbff10cda

# ArgutusArtifacts — 1.0.6 pre-deploy audit fix wave (2026-11-29)

Tyler's pre-deploy audit of the train's final code found 56
violations across the program (0 LARGE) and he ruled B: fix
all 56. Four were this plugin's, all NEW SMALL: PD-1 (ransom
browse reachability) and PD-2/PD-3/PD-4 (text-parser
validation the GUI enforced by construction while the shared
manager path enforced none). All four close here. The
1.0.4/1.0.5 ransom guards are untouched in behavior — the
open gate, the guarded party composition, and every custody
read of `isRightfulSide` are exactly as 1.0.5 shipped.

## What changed

- **PD-1 — browse reads the party set:** new
  `ArtifactsManager.ransomOffersFor(Player)` returns the
  OPEN offers `isRansomParty` admits (payer, payee, or the
  artifact's rightful side, through the 1.0.5 guarded
  composition). The GUI Transfer rows (`ArtifactHub`) and
  the text `ransom list` (`ArtifactCommand`) both read it.
  `ArtifactsData.openRansomsFor` — the payer/payee-only
  filter that hid offers from rightful-side parties (a
  faction officer on a faction-keyed offer) — is DELETED,
  with a note at its former site, so no future caller can
  re-widen the gap by re-using it. Display only: the
  accept/decline manager gate does not change, and the
  hub's click path still funnels into it.
- **PD-2 — commission class gate in the manager:**
  `postCommission` normalises the class and refuses
  anything outside `ParityRules.isCommissionClass`
  ({MASTERWORK, REGALIA, PRIZE}) BEFORE any escrow moves,
  with the reason. Text could previously post — and on
  delivery mint — any class token, RELIC included (its
  only legitimate mint is Faith canonization, A3.2). The
  board-post string uses the normalised class too.
- **PD-3 — ransom price rule in the manager:**
  `openRansom`, on the far side of the (unchanged) open
  gate, refuses a named price failing
  `ParityRules.validNamedPrice` (null = the anchor, valid;
  otherwise must be > 0; NaN fails as it does in the GUI
  capture). Zero/negative prices previously moved the
  item for no money (`payKey` treats ≤ 0 as success).
  The text leg's parse failure is no longer swallowed:
  `ArtifactCommand` refuses a non-numeric price with the
  reason and returns.
- **PD-4 — ransom relation rule in the manager:** the
  relation is normalised in `openRansom` (null still
  defaults to LAWFUL_CAPTOR) and refused unless
  `ParityRules.isPricedRelation` admits it
  ({LAWFUL_CAPTOR, WAR_CAPTIVE, THIEF_FENCE} — the GUI
  draft's rows and the config's priced factors). Unknown
  tokens previously stored verbatim and priced at the
  default factor 1.0.
- **Validation placement, one pattern:** all three new
  rules are pure predicates in `logic/ParityRules`
  (the house home for shared leg rules), enforced once in
  the manager methods both legs already call — the GUI
  legs' behavior is unchanged because their construction
  already satisfied every rule.

## Tests — 60 per variant, all green, both variants (was 57)

New: ParityRulesTest +3 —
`commissionClassIsTheForgesThreeOnly` (the three admitted,
case-normalised; RELIC and TROPHY refused by name),
`ransomRelationIsThePricedThreeOnly`,
`namedRansomPriceMustBePositiveOrAbsent` (0 and negative
refused, NaN refused, null = anchor admitted). Vanilla:
Paper 26.3 / JDK 25, `1.0.6`. Hybrid: Paper 1.21.1 /
JDK 21, `1.0.6-hybrid1`. Sources identical between
variants except plugin.yml version (verified by diff —
the only differing file, and only its version line).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.6-vanilla.jar`
  sha256 aeeece0cb5b756651e8ad4db41aa9fc191021873ef61f70af6f1f4243cb977d7
- `ArgutusArtifacts-1.0.6-hybrid1.jar`
  sha256 85c4fa0cc8d97bf7d5988578fde8089c9e106835ef030673984061b452f28e3f
- Jar-internal plugin.yml read back as 1.0.6 /
  1.0.6-hybrid1; `sha256sum -c` OK in-dir. 1.0.6
  supersedes 1.0.5 in the train.

# ArgutusArtifacts — 1.0.7 full-audit fix wave (2026-11-29)

Tyler's full interface-parity audit of the final shipping
code (his order: audit before ship; ruling B: fix all 79)
found one NEW SMALL violation in this plugin: FA-1, a GUI
reachability gap on the ransom-open surface. It closes
here. All 18 prior violations re-verified closed by the
audit (0 residual, 0 regression); the 1.0.4/1.0.5 N1
guards and the 1.0.6 PD fixes are untouched in behavior —
this build changes GUI render/dispatch code only.

## What changed

- **FA-1 — the escrow custodian gets a Transfer opener
  row:** a ransom accepted while its receiver is offline
  settles into ESCROW custody under the receiver's key
  (`ArtifactsManager.acceptRansom` →
  `setCustody(r, "ESCROW", "NONE", o.receiverKey, …)`).
  The manager's open gate admits the custodian on key
  equality in any custody state (`openRansom` refuses
  only DESTROYED at its head;
  `ParityRules.canOpenRansom(callerKey, r.custodianId, …)`),
  and the text leg honours that — but `ArtifactHub.openTransfer`
  rendered its opener rows as the exact complement of the
  case: the `held:` loop filters `custodyOf(myKey)` to
  state HELD, and the `ransomfor:` loop requires
  `!myKey.equals(r.custodianId)`. Fix, in
  `gui/ArtifactHub.java` only:
  - `openTransfer`: a new row loop over
    `custodyOf(myKey)` rendering state-ESCROW artifacts
    with an `escrow:` action and lore naming the state
    ("Yours — in escrow: ransomed, and awaiting you as
    its receiver").
  - Click dispatch: `case "escrow"` seeds the ransom
    draft exactly as the `held:` shift-click does
    (`{id, "LAWFUL_CAPTOR", "", "true"}`) and opens
    `openRansomDraft` — the existing draft page carries
    the act (relation, price, confirm via `ransomopen`
    → `manager.openRansom`). The recorded direction is
    still derived by the manager from the caller's
    actual role (`ParityRules.opensAsHolder`); the
    draft's holder flag is a starting hint, never a
    credential.
  Render reachability only — no manager rule, design
  number, or mechanic changed. No new test: the fix is
  Bukkit-bound GUI render code with no pure-logic
  surface to pin; the manager gate it exposes was
  already pinned by the N1-family tests.

## Tests — 60 per variant, all green, both variants (unchanged count)

Vanilla: Paper 26.3 / JDK 25, `1.0.7`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.7-hybrid1`. Sources identical
between variants except plugin.yml version (verified by
diff — the only differing file, and only its version
line).

## Staged (staged-parity/) — NOT deployed

- `ArgutusArtifacts-1.0.7-vanilla.jar`
  sha256 32d457e5d72a631fedb6f931cfcfd8e69efd6cca2d57b3092fc04a1c78a18c89
- `ArgutusArtifacts-1.0.7-hybrid1.jar`
  sha256 b20208dddc80631b79cc9598b774dd467f2bc06a26df3eb437b65c1524cf5b45
- Jar-internal plugin.yml read back as 1.0.7 /
  1.0.7-hybrid1; `sha256sum -c` OK in-dir. 1.0.7
  supersedes 1.0.6 in the train.

## 1.0.8 (2026-11-29, GUI-flow fix wave) — finish + verify pass

The original 1.0.8 builder ended without a report; this
entry was written by the finisher who audited the tree
against the GUI-flow finding list
(~/workspace/gui-flow-parts/artifacts.md: 3 LARGE + 7
SMALL), re-ran both suites, packaged, and staged. The
code, tests and SPEC changelog were all found in place
and verified item by item; the only gaps were this log
entry and the staging, both completed here. Full design
detail in SPEC.md's 1.0.8 changelog.

- L1: rite price printed via `ritePriceLine()` (hub lore
  + Rite rows), CONFIRM page (`openRiteConfirm`) whose
  Begin button is the GUI's only `startRite` call;
  `startRite` charges through the same named accessors
  (`riteCost`/`riteMaterial`/`riteMaterialCount`/
  `riteDays`) the page quotes.
- L2: `openRansom` stamps `openerKey` (persisted;
  pre-1.0.8 offers derive via `ParityRules.
  ransomOpenerKey` from `openedBy`); `acceptRansom`
  refuses a positively identified self-accept
  (`ParityRules.ransomSelfAccept`) before any item or
  money moves — both legs share the manager. Transfer
  renders the opener's own row as "your offer —
  acceptance is the other side's act".
- L3: banner starts a draft PRESET to REGALIA quoting
  both prices; class set by three GUI buttons; Post
  shows the exact escrow via `commissionQuote` (the
  source `postCommission` charges); chat prefix
  disclosed at the material step.
- S1: Search → slot 48 (Registry), Register-a-point off
  slot 49 (Display); Hub's self-pointing Back removed.
- S2: guidance papers on Transfer, Commission,
  Registry (empty + filtered-empty) and Display.
- S3: un-display opens `openUndisplayConfirm` naming
  the act (free removal vs THEFT A8.1 spelled out).
- S4: one capture pattern — arming message names the
  prompt, 'cancel' (abandons + reopens the page) and
  the 60-second expiry; expired captures no longer
  consume the chat line; `onQuit` disarms.
- S5: DELIVERED/CANCELLED commissions shelved after
  the live rows, greyed and inert; own commission
  signposted as such.
- S6: Transfer ransom rows for the viewer's own
  DISPLAYED and VAULTED custody.
- S7: Display selection remembered across pages with a
  standing selection indicator on every page; empty
  points worded accordingly.

## Tests — 63 per variant, all green, both variants

Baseline 60 + 3 new (ParityRulesTest 15 → 18:
`ransomOpenerKey` stamp/derivation table +
`ransomSelfAcceptIsTheOpenersOwnKeyOnly`; codec
round-trip covers the persisted `openerKey`).
Vanilla: Paper 26.3 / JDK 25, `1.0.8`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.8-hybrid1`. Sources identical
between variants except plugin.yml version (verified
by diff — the only differing file).

## Staged (staged-flow/) — NOT deployed

- `ArgutusArtifacts-1.0.8-vanilla.jar`
  sha256 07293dbcc1d2570e8082b9e1e437134d48a8763d70b3208b03cdda0e3789ae3c
- `ArgutusArtifacts-1.0.8-hybrid1.jar`
  sha256 3357c1f1689cff24908ce39f8efbdec18413ddde0fc71ad7a84cfedaf165189c
- Jar-internal plugin.yml read back as 1.0.8 /
  1.0.8-hybrid1; `sha256sum -c` OK in-dir.

## 1.0.9 (2026-11-29, GUI-flow re-audit tail fix)

The re-audit of 1.0.8 closed all 10 original findings
and found 2 NEW SMALLs; Tyler ruled (A) — fix the tail,
then ship. This build fixes exactly those two. Full
design detail in SPEC.md's 1.0.9 changelog.

- N2 (money/safety): the self-accept gate FAILS
  CLOSED. 1.0.8 fired only on a positively identified
  self-accept, so an offer with NEITHER `openerKey` nor
  `openedBy` (pre-stamp legacy) derived a blank opener
  and stayed self-acceptable by either party.
  `acceptRansom` now enforces the pure composed gate
  `ParityRules.ransomAcceptRefused` — refused when the
  accepter IS the opener and when the opener is blank.
  Named reading: an offer whose opener cannot be
  positively identified is UNANSWERABLE (declinable,
  never acceptable); presuming the opener is "the party
  who profits" was rejected — both sides profit in
  their own coin and the two exploit shapes run through
  opposite parties. Decline untouched; identified
  offers answer as in 1.0.8.
- N1: the text rite commits sighted, on a confirming
  repeat. `/artifact rite` quoted no price and called
  `startRite` directly; now the first call prints the
  full price via `ritePriceLine()` (the accessors
  `startRite` charges through) and arms the rite; only
  the identical repeat inside 60 seconds begins it
  (pure `ParityRules.riteRepeatConfirms`). Named step:
  REPEAT-TO-CONFIRM, the text leg's idiom (Crown's text
  renounce shape), twin to the GUI's 1.0.8 confirm page.
  Usage + help lines quote the price and name the step.

## Tests — 66 per variant, all green, both variants

Baseline 63 + 3 new (ParityRulesTest 18 → 21: the
fail-closed gate on a both-fields-absent legacy offer;
identified offers still answer under the composed
gate; the repeat-to-confirm matrix).
Vanilla: Paper 26.3 / JDK 25, `1.0.9`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.9-hybrid1`. Sources identical
between variants except plugin.yml version (verified
by diff — the only differing file).

## Staged (staged-tail/) — NOT deployed

- `ArgutusArtifacts-1.0.9-vanilla.jar`
  sha256 834f33c7a5373db1c78c94fe2128937d3c0d2fbf0b15b4a9db5cf39fee28962b
- `ArgutusArtifacts-1.0.9-hybrid1.jar`
  sha256 4fbb9eeaa3101f84a2069a61ed4e2013ad0c88b7089ed767bf5af5ebf9bdc855
- Jar-internal plugin.yml read back as 1.0.9 /
  1.0.9-hybrid1; `sha256sum -c` OK in-dir.

## 1.0.10 (2026-11-29, targeted-verification micro-fix)

Targeted verification of 1.0.9 closed both tail items
and flagged one cosmetic honesty defect at the render
edge; this build fixes exactly that. Full design
detail in SPEC.md's 1.0.10 changelog.

- The GUI Transfer page rendered "Click: accept
  (money + item move together)" on pre-stamp legacy
  ransom offers whose opener derives BLANK — the
  viewer's key never equals the blank, so the row fell
  through to the invitation for both parties, while
  the 1.0.9 manager gate refuses every such accept.
  The row's accept line is now keyed on the manager's
  own gate — `ParityRules.ransomAcceptRefused` over
  the same derived opener (`ArtifactsManager.
  ransomOpenerKey`) — so render and gate can never
  disagree: a blank-opener offer renders "This offer
  cannot be answered — who opened it is not recorded
  (a pre-stamp offer). Decline it and open a fresh
  one."; the viewer's own offer still renders as
  theirs to await; the accept invitation appears only
  when the gate would let the click through. The
  gate, decline and every money path are untouched.

## Tests — 66 per variant, all green, both variants

Baseline 66, no new tests: the change is render-only,
in the Bukkit-coupled hub layer the logic suite does
not reach; the gate it keys on is the 1.0.9-pinned
`ParityRules.ransomAcceptRefused`.
Vanilla: Paper 26.3 / JDK 25, `1.0.10`. Hybrid: Paper
1.21.1 / JDK 21, `1.0.10-hybrid1`. Sources identical
between variants except plugin.yml version (verified
by diff — the only differing file).

## Staged (staged-tail/) — NOT deployed

Replaces the 1.0.9 set in staged-tail/ (old jars
deleted; only 1.0.10 ships).

- `ArgutusArtifacts-1.0.10-vanilla.jar`
  sha256 725953ad43911cd2213df193b5038a4bfc73a3c50cd54e6c2887645369d5293e
- `ArgutusArtifacts-1.0.10-hybrid1.jar`
  sha256 0007103a8d3474541c01b38a5531ee49356ae63cf619e53cbac08b20e4cb7007
- Jar-internal plugin.yml read back as 1.0.10 /
  1.0.10-hybrid1; `sha256sum -c` OK in-dir.

## 1.0.11 (2026-11-29, shipped-code full-audit fix)

The full audit of shipped 1.0.10 (both lenses, fresh
readers) re-verified all 12 prior findings CLOSED and
found 3 NEW SMALLs + 1 uncounted nit. This build fixes
exactly those four. No design number moved.

- **N1 — text undisplay theft confirm.**
  `ArtifactCommand`'s undisplay case judged the theft
  exactly as the manager will (caller's own point via
  `canUsePoint`, piece present, caller not
  `isRightfulSide`): the first call warns in the GUI
  Undisplay Confirm page's own words (THEFT A8.1:
  STOLEN entry + aggravated Justice case) and arms;
  the identical repeat inside 60 s commits, judged by
  pure `ParityRules.undisplayRepeatConfirms` (+
  `UNDISPLAY_CONFIRM_WINDOW_MILLIS`). Rightful
  take-down and every refusal path stay one-step.
  Usage + help lines name the theft note.
- **N2 — self-priced ransom refused at open.**
  `ArtifactsManager.openRansom` computes payer/payee/
  receiver into locals before minting the record and
  refuses when pure `ParityRules.ransomSelfPriced`
  holds (custodian who is also the rightful side —
  unbound held pieces, PERSON-bound held pieces),
  with the reason stated. Nothing is persisted on the
  refusal; no sequence number is consumed.
- **N3 — Transfer direction lore.** ArtifactHub's row
  line now reads pure `ParityRules.transferDirection`
  (viewer pays / viewer is paid / two other keys
  settle); the dead `iPay` local is gone. Text leg
  already printed payer → payee neutrally — untouched.
- **Nit — quit clears the text armings.**
  `ArtifactCommand implements Listener`; `onQuit`
  removes the player's `riteArmed` and
  `undisplayArmed` entries; registered in
  `ArgutusArtifacts.onEnable`. The 1.0.9 doc claim
  ("relogging disarms") is now true.

Files touched (identical in both trees): logic/
ParityRules.java, ArtifactsManager.java, command/
ArtifactCommand.java, gui/ArtifactHub.java,
ArgutusArtifacts.java, test ParityRulesTest.java.
Versions: vanilla 1.0.11 (Paper 26.3 / JDK 25),
hybrid 1.0.11-hybrid1 (MC 1.21.1 / JDK 21). Sources
identical between variants except plugin.yml version
(verified by diff before the copy).

## Tests — 69 per variant, all green, both variants

ParityRulesTest 21 → 24 (+3: ransomSelfPriced,
transferDirection, undisplayRepeatConfirms). All
other suites unchanged. 69/69 vanilla, 69/69 hybrid.

## Staged (staged-auditfix/) — NOT deployed

New staging dir for this wave; staged-flow/ and
staged-tail/ untouched.

- `ArgutusArtifacts-1.0.11-vanilla.jar`
  sha256 9e26e3e4b6e24c2aa73155212f6e27eec391b70d72b4a6756d2232e682cbb3e7
- `ArgutusArtifacts-1.0.11-hybrid1.jar`
  sha256 25aa67bccd10158662b052d48c8db6034237091a81970a095108c6217b1fa400
- Jar-internal plugin.yml read back as 1.0.11 /
  1.0.11-hybrid1; `sha256sum -c` OK in-dir.

---

# ArgutusArtifacts 1.0.12 — code-quality pass (2026-11-29)

Behaviour-preserving ONLY: no design number, mechanic,
command, permission, config key or persisted key changed.
BUILD + TEST + STAGE ONLY — not deployed.

## Optimized (measured first; floor timings on this VM)

- Hub row figures: one pass. artifactItem used to evaluate
  FameMath.score 4× per row (band/score/prestige/anchor each
  recomputed it) and rebuild the config maps 9× per row (7 of
  them config-section scans). Now: manager.displayFigures
  shares one fameScoreOf; the five config maps are parsed
  once and cached on the manager (no reload path exists —
  grep-verified; a restart rebuilds the manager). Harness
  floor (JDK 25, representative 25-entry artifact):
  FameMath.score ≈ 1,053 ns/op over 2,000,000 ops; one
  7-entry map build ≈ 4,246 ns/op WITHOUT the section scan
  the real builders also paid. A full 45-row page: score
  evaluations 180 → 45, map builds 405 → 0.
- Transfer page: the HELD / ESCROW / DISPLAYED+VAULTED
  groups each walked custodyOf(myKey) (full registry scan +
  list apiece). One scan, three state buckets, same rows in
  the same order — custodyOf calls in openTransfer: 3 → 1.
- reconcile(): scanPlayer + a second sightings loop walked
  every online inventory twice (2× PDC read + 2× byId per
  bound slot). The lastSeen refresh is folded into the
  sightings walk; scanPlayer stays as the join entry.
- relicFaithAt (Faith seam): the display-point location map
  was built on EVERY call. relicAtLocation consults it only
  for DISPLAY custody (and null-checks it), so the map is
  now built only when a DISPLAY-custodied artifact exists;
  results identical in both cases.

## Legibility / renamed / restructured

- fameBand/fameScore no longer duplicate the FameMath.score
  argument list: private fameScoreOf + bandOf; prestigeWeight
  and ransomPrice gained band-taking private twins so the
  shared pass reuses them.
- Pagination furniture (slots 45/46/47), hand-copied in
  renderPage and openProvenance, is one hub pageControls
  helper; each page keeps its own indicator wording.
- onPickup's inline theft condition (with a redundant
  IN_TRANSIT clause) now calls ArtifactLogic.isTheft — the
  A8.1 predicate is production-live, one home for the law.
- ParityRules.ransomAcceptRefused now composes
  ransomSelfAccept after its fail-closed blank checks
  (truth table unchanged; pinned by the existing tests).
- Fully-qualified java.util.Set/HashSet (ArtifactsData.
  pointsOwnedBy, hub Mine page) and the fully-qualified
  ParityRules reference (ArtifactsData.factionScope) became
  imports. scanPlayer's javadoc named a method that does
  not exist (reconcileSightings) — corrected to reconcile().
- ARCHITECTURE.md added at the repo root: entry points,
  manager map, seams (incl. the Justice theft-case rail),
  where state lives.

## Removed (grep proof)

- ArtifactsManager.todayString — zero references in main,
  test, or any sibling repo; not on the plugin class's
  documented reflective API (the scheduler stamps the
  watermark through DayBoundary directly).
- ArtifactsData.boundTo — zero callers anywhere (main,
  test, sibling repos); custodyOf/factionScope cover the
  scope-query need.

## Deliberately left alone

- Hook seam methods with no in-plugin caller
  (FactionsHook.treasuryBalance, FactionInfo.isLeader,
  NpcsHook.citizenName) and the manager's unused hook
  accessors: hook classes are reflective mirrors of the
  sibling APIs; their method sets are the seam vocabulary.
- ArtifactsData.byId linear scans: artifact counts are
  small by design (one-of-one items); an index would need
  invalidation discipline against the model's public
  mutable lists.
- ParityRules.ransomSelfAccept as a named predicate: it is
  the SPEC-pinned positive-identification half of the gate
  and is now composed by the gate itself.
- openRansomDraft's repeated ransomPrice calls: once per
  page-open, not per row, and trivial once the config maps
  are cached. Scalar cfg() reads stay live (suite
  convention) — they were not the measured cost.

Files touched (identical in both trees): ArtifactsManager
.java, gui/ArtifactHub.java, logic/ParityRules.java,
store/ArtifactsData.java, pom.xml, plugin.yml; repo root:
SPEC.md (changelog), ARCHITECTURE.md (new), BUILD_LOG.md.
No test file touched. Versions: vanilla 1.0.12 (Paper 26.3
/ JDK 25), hybrid 1.0.12-hybrid1 (MC 1.21.1 / JDK 21).
Sources identical between variants except plugin.yml
version (verified by diff after the copy).

## Tests — 69 per variant, all green, both variants

Baseline 69/69 → final 69/69, vanilla and hybrid. The
refactors sit behind the existing pure surfaces; the
suites pin them as before (ParityRulesTest still pins the
gate's fail-closed truth table; ArtifactsDataRelicTest
still pins the null-map display behaviour).

## Invariants confirmed on the final sources

- acceptRansom derives the opener via ransomOpenerKey(o)
  and refuses via ParityRules.ransomAcceptRefused — blank
  accepter refuses, blank opener refuses (fail CLOSED).
- The Transfer render derives the opener through the
  manager's same ransomOpenerKey(o) and keys its accept
  invitation on the same ransomAcceptRefused. Render and
  gate remain one composition.

## Staged (staged-quality/) — NOT deployed

staged-flow/, staged-tail/, staged-auditfix/ untouched.

- `ArgutusArtifacts-1.0.12-vanilla.jar`
  sha256 15a698186ff135a63774c11a8d7c2555b3e65d52379727af0c2e7cc64f30aa88
- `ArgutusArtifacts-1.0.12-hybrid1.jar`
  sha256 a8e0c015e4ec10512b6ef522369f1a7b7b339df5322587047b6fe98bd81c9aed
- Jar-internal plugin.yml read back as 1.0.12 /
  1.0.12-hybrid1; `sha256sum -c` OK in-dir.
