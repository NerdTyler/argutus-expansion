# ArgutusSchemes — Architecture

Espionage's offensive half for the Argutus suite: the persisted
SCHEME lifecycle (HUNT / FABRICATE / SWAY / UNDERMINE /
ASSASSINATION / the §S13 overt bribe), its daily resolution, and
the Crown legitimacy-ledger EVENTS it files. Design law lives in
`SPEC.md` (§S0–§S22); this file is the map for whoever — human or
agent — opens the code next. The two build trees
(`plugin-vanilla-build/`, `plugin-hybrid-1.21.1/`) are
byte-identical except `plugin.yml`'s version line; every change
lands in both.

## Entry points

- **`ArgutusSchemes`** (plugin main) — owns the ONE
  `SchemesManager`, constructed in `onEnable`; registers the
  command and the hub listener. It also carries the **documented
  reflective cross-plugin API** consumed by sibling plugins:
  `manager()`, `schemeState(id)`, `activeSchemeCount(faction)`,
  `startNpcScheme(...)`, `directorStartSchemeForPlayerFaction(...)`.
  Signatures deliberately use only String/UUID/boolean so
  reflection never needs this jar's classes.
- **`/scheme`** (`SchemesCommand`) — the text leg: every verb is
  a thin wrapper over a manager method or a hub open; tab
  completion mirrors the hub's pickers.
- **`SchemesHub`** (GUI) — the click leg: hub screens, the start
  wizard (`StartFlow`), per-player flow state with the §S19
  120-second TTL, and the suite's reference **`ChatPrompt`**
  discipline (one pending prompt per player, TTL, cancel routing
  back to the arming screen, bribe completion judged on the
  price-AND-ask entered flags — never on values). Other plugins
  converged TO this shape; do not rename its public surface
  casually.
- **Scheduler** (in `ArgutusSchemes.onEnable`) — a 60-second
  timer gated by `DailyStamp`: the daily cycle fires at most
  once per America/Detroit date, and `lastDailyDate` is stamped
  only AFTER the cycle returns normally (a throwing cycle
  retries next tick instead of skipping a day).

## The manager map (`SchemesManager`)

One class, sectioned by banner comments; each banner names its
SPEC section:

| Job | Where | SPEC |
|---|---|---|
| Settings load (frozen `schemes.*` keys → `SchemeSettings`) | `loadSettings` | §S14 |
| Notable registry (politics cast + access grants + CI posture) | `refreshNotables`, `grantAccess`, `setCounterIntel` | §S2.4, §25.9 cast |
| Starts (player / NPC / Director seam) — the ONE validation + money gate | `startScheme`, `startHunt`, `startNpcScheme`, `startOvertBribe`, `directorStartSchemeForPlayerFaction` | §S1–§S2, §S10, §S13 |
| Daily cycle: step every riding scheme, resolve outcomes | `dailyCycle` (+ `SchemeEngine.step`) | §S3, §S9.2 |
| Outcome application (deaths, defections, legitimacy filings, evidence, bribes) | `applyOutcome` and its per-kind helpers | §S3.2, §S4–§S8 |
| Legitimacy filings into Crown's ledger (EVENTS only, never values) | `fileLegitimacy` | §S0, §S6 |
| Bribe responses (accept / defect / stand-down / refuse) | `respondBribe` | §S13, R56 |
| Player intel reads (schemes / evidence / annals / grievances / legitimacy mirror) | the `*For` query methods | §S3.3, §S8 |
| Join re-sync of granted intel | `onPlayerJoin` | §S8.3 |

Pure logic sits in `logic/` with no Bukkit: `SchemeMath` (the
§S15 tested spec — thresholds, exposure, tails, hunt pressure,
the player-faction invariants), `SchemeEngine` (one scheme's
daily step), `SchemeSettings` (the §S14 knobs), `UndermineWindow`
(the §S6 ledger window count, parsed once per cycle),
`DailyStamp`, `NameMatch`, `ChatPrompt`'s parse helpers.

## Hooks and seams (`hook/`)

Every external dependency is a softdepend hook implementing
`RetryableHook` over the shared `HookLatch` state machine
(1.0.1 HIGH-1: transient vs latched vs hard-failed resolution —
never freeze "not ready yet" as "absent"):

- **FactionsHook** — faction snapshots, treasury withdraw /
  deposit / transfer (all scheme money is treasury money through
  here), claims, ranks.
- **EspionageHook** (ArgutusNPCs) — the citizen cast, scheme
  targets' politics, citizen kills for assassination.
- **NpcsHook** — the NPCs manager seam for citizen records.
- **CrownHook** — legitimacy-ledger append/read + the §62
  project-completion notice.
- **JusticeHook** — casus-belli lookup for FABRICATE gates.
- **VaultHook** — player-purse settlement for the R56 overt
  bribe (falls back to treasury-to-treasury without Vault).

Two more seams are plain in-code bridges, not hooks: the
**Director seam** (`directorStartSchemeForPlayerFaction` —
ArgutusNPCs' §59 hourly Director starts schemes for player
factions through the same validation and money gate as a
player start; §S10 forbids the Director initiating for player
factions beyond that rail, and `SchemeMath` pins it) and the
**admin bridge sets** in `ArgutusSchemes` (`seamBribedOfficers`,
`seamCiPostures`, `seamAccessGrants` — in-memory overlays the
hub/command write and the manager reads).

## Where state lives

- **`SchemesData`** is the whole persisted world: scheme records
  (`SchemeRec`), the notable registry, suspicion records, and
  the string ledgers (legitimacy events, annals, grievances,
  evidence, casus belli, flavor, deaths) plus the small maps
  (access grants, CI postures, legitimacy mirror, inoculation
  windows, Crown projects). Records serialize through
  `model/Codec` maps.
- **`SchemesStore`** persists it to `schemes.yml` in the plugin
  data folder (atomic write; house pattern). `save()` runs at
  every mutation site in the manager — there is no dirty-flag
  batching to reason about.
- **Per-player GUI state** (`StartFlow`, open screens, pending
  chat prompts) is memory-only in `SchemesHub` and dies with the
  session — by design; nothing in the wizard is real until
  `startScheme` signs it.
- **The legitimacy ledger is append-only during a cycle** (its
  one mutation site is `fileLegitimacy`); `UndermineWindow`
  relies on that, and any future removal path must revisit it.

## Invariants a refactor must not break

- Schemes file legitimacy EVENTS only; no code path writes a
  legitimacy VALUE (§S0).
- All money moves treasury-to-treasury (or treasury-to-purse for
  the R56 bribe) through the hooks; a failed withdrawal starts
  nothing and charges nothing.
- NPC factions never run offensive schemes against player
  factions (§S10); the Director never initiates for a player
  faction outside the seam (§S11).
- Exposure is rolled at most once per scheme per beat; the tail
  (§S9.2) is the only post-completion exposure path.
