# ArgutusArtifacts — Architecture

One-of-one items with a memory: every artifact is a single bound
item whose provenance ledger is the product. This file is the map
for agents and humans arriving cold; the law itself is SPEC.md
(sections A1–A13), and this file names where each part of the law
lives in code. Behaviour is identical across the two build trees
(`plugin-vanilla-build/` Paper 26.3 / JDK 25, `plugin-hybrid-1.21.1/`
MC 1.21.1 / JDK 21) — sources are byte-identical except the
plugin.yml version string.

## Entry points

- **`ArgutusArtifacts`** (plugin class) — `onEnable` wires
  everything: store load, hooks, manager, hub, command, listener,
  the daily scheduler and the hook-retry driver. It also carries
  the plugin's PUBLIC API: the methods sibling plugins call
  (reflectively) — Crown mints (`mintGreatWorkArtifact`,
  `mintDiscoveryArtifact`), the prestige read
  (`artifactPrestigeOf`), the Faith relic read (`relicRestsAt`),
  `manager()`. The javadoc on the class is the contract; do not
  rename anything on it.
- **`/artifact`** — `command/ArtifactCommand`: the text leg of the
  INTERFACE LAW (full parity with the GUI; every page has a
  readout, every button a subcommand, same manager call behind
  both). Holds the text legs' repeat-to-confirm armings (rite,
  theft-undisplay) — in-memory, cleared on quit.
- **`gui/ArtifactHub`** — the GUI leg: hub + Registry / Mine /
  Provenance / Commission / Transfer / Display / Rite pages, the
  shared pagination furniture, and the chat-capture prompts
  (60 s expiry, cancel returns to the origin page, quit disarms).
- **`ArtifactListener`** — the custody event surface (A2.2):
  pickup, drop, join scan, despawn/damage destruction (A9.1),
  container-close custody at display points (A6.2). Deliberately
  no per-click inventory surveillance.
- **Scheduler** (in the manager) — the daily cycle at the Detroit
  service-day boundary (04:00 default): reconciliation, rite
  progress, commission progress, LOST transitions; plus the
  hook-retry driver (`hook/HookRetryDriver` + `logic/HookRetryMath`)
  that keeps probing for late-loading sibling plugins.

## The manager map (`ArtifactsManager`)

The manager is the only stateful service; command and hub are
thin legs over it. Its regions, top to bottom:

- **Config inputs (A12)** — every number lives in config.yml.
  The five parsed maps (fame weights/multipliers, prestige and
  ransom bases, relation factors) are parsed once and cached on
  the manager (no reload path exists; a restart rebuilds the
  manager). Scalar `cfg()` reads stay live.
- **Display figures** — `displayFigures(r)` computes the four
  numbers a hub row prints (fame band, fame score, prestige
  weight, LAWFUL_CAPTOR ransom anchor) in one pass over one fame
  evaluation; `fameBand` / `fameScore` / `prestigeWeight` /
  `ransomPrice` remain the single-figure reads for other callers.
- **The binding (A2.1)** — `createBoundItem` / `boundIdOf`: the
  item IS the artifact (PDC-carried id) wherever it goes.
- **Custody (A2.2/A6/A8)** — `setCustody` is the one door every
  custody change walks through (provenance entry + Crown event +
  Annals gate). Pickup/drop/scan events, display anchoring,
  theft recording.
- **Commissions (A3)** — the artifact-shaped window onto the
  Companies board; the board is the system of record where it
  exists, the local board otherwise.
- **Gifts & ransom (A7)** — two-sided gift confirmation; ransom
  offers with escrow (money + item move together or neither).
  THE GATE: `acceptRansom` refuses via
  `ParityRules.ransomAcceptRefused` over
  `ParityRules.ransomOpenerKey` — fail-CLOSED on a blank opener
  (pre-stamp legacy offers are unanswerable, decline-only), and
  the Transfer page's render keys its accept invitation on the
  SAME composed gate. Never separate the render from the gate.
- **Display points (A6)** — registered containers; anchored
  pieces leave only by a deliberate act.
- **The rite (A9.3)** — preservation as a multi-day project on
  the daily cycle, priced by `ritePriceLine()` (the accessors
  `startRite` charges through — quote and charge share one home).
- **Inheritance (A7.2)** — the artifact waterfall (children →
  line head → faction vault → LOST), settled beside the money
  waterfall, never inside it.
- **Reconciliation & audit (A6.3/A11.4)** — `reconcile()`: dupe
  detection across online inventories (invariant I1: dupes are
  DELETED, R3), LOST transitions, capture vesting (A8.3/R4),
  commission/rite progress. `audit()` is the admin readout.

## Pure logic (`logic/`) — the testable law

- `FameMath` — fame score + bands (A5/A10). `PrestigeMath` —
  the A5.1a publication weights. `RansomMath` — A7.3 anchors.
- `ArtifactLogic` — the flow rules: the CLOSED set of Crown
  legitimacy event classes (invariant I2 — `crownEventFor` can
  return nothing else), dupe resolution (I1), capture vesting,
  the inheritance waterfall, the Annals gate, and the A8.1 theft
  classification (`isTheft` / `aggravatedTheft`) the pickup path
  judges by.
- `ParityRules` — every decision the GUI and text legs must
  agree on (party tests, scope/filter, repeat-to-confirm windows,
  the ransom gate above). If a rule decides on both legs, it
  lives here, pure, and is pinned by tests.
- `DayBoundary` — the Detroit service day. `HookRetryMath` —
  the late-connect backoff.

## Seams (`hook/`) — all optional, all reflective

Sibling plugins are probed, never hard-linked; every hook
degrades to a stated fallback when its plugin is absent.

- **Factions** — faction of player, war state, treasury rails.
- **Crown** — prestige is PUBLISHED by Artifacts and read by
  Crown (`publishedPrestige`); legitimacy events are appended
  as class + parties + fame context only (deltas are Crown's).
- **Justice — the theft cases.** When custody is taken
  unrightfully (`recordTheft`), Artifacts files the case through
  `JusticeHook.recordArtifactTheft`: DISPLAYED/VAULTED theft is
  the act, displayed + regalia + relic theft carries the
  aggravated floor (A8.1, `ArtifactLogic.aggravatedTheft`), and
  Justice prices and judges the case — Artifacts supplies the
  facts, never the sentence. The same seam carries
  undisplay-theft (A8.1) from both legs.
- **Faith** — cathedral labels for the rite; and the reverse
  seam: Faith probes the MANAGER's `relicFaithAtTemple` /
  `relicFaithAt` (names/signatures are contractual) for its
  pilgrimage relic fact (A5.2 / F13.2).
- **Companies** — the commission board of record. **NPCs** —
  citizen names/inheritance context. **Vault** — all money;
  ransom and commission escrow move through it or not at all.

## Where state lives

- **Persisted**: `store/ArtifactsStore` writes the whole
  `store/ArtifactsData` model to `artifacts.yml` in the plugin
  data folder — artifacts (with provenance ledgers), commissions,
  ransom offers, display points, founding offers, possession
  (vesting) clocks, pending inheritances, rite progress, the
  plugin ledger, the daily watermark and the id sequences.
  `ArtifactsData` is a pure in-memory model (no Bukkit types) so
  the codec round-trip is unit-tested.
- **Session-only**: hub view state (page/view/filter per player)
  in `ArtifactHub`; text-leg armings in `ArtifactCommand`; the
  despawn shield (`dropShield`) in the manager. None of it
  survives a restart, by design.
- **Config**: `config.yml` (A12) — fame/prestige/ransom tables,
  rite price, despawn window, LOST threshold, day boundary.
  Config keys are frozen surface: renaming one orphans live
  config on both servers.
