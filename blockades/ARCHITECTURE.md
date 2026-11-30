# ArgutusBlockades — Architecture

Naval blockades for the Argutus stack: one war action (SPEC
B1–B14, in `SPEC.md`) — a fleet commitment against an enemy port
inside a declared war. This file is the map for agents and
humans: where things live, what calls what, and which seams are
frozen. Behaviour is specified in `SPEC.md`; this file only
describes the code.

## Trees

Two build trees, sources byte-identical except `plugin.yml`
version and the pom's version/API-dependency lines:

- `plugin-vanilla-build/` — Paper 26.3, JDK 25, version `X.Y.Z`
- `plugin-hybrid-1.21.1/` — Paper 1.21.1, JDK 21, version `X.Y.Z-hybrid1`

Edit the vanilla tree, mirror to hybrid, bump both. Staged
release sets live in `staged-*/` directories at the repo root.

## Entry points

- `ArgutusBlockades` (plugin class) — `onEnable` builds the five
  hooks, constructs `BlockadesManager`, registers the hub as the
  event listener and `/blockade` as command + tab completer. It
  also carries the **reflective public API** sibling plugins
  consume: `blockadePressureOf`, `portEffectiveness`,
  `isPortBlockaded`, `liftBlockadesForWar` / `liftForWar`.
  Signatures deliberately stay String/primitive — **do not
  rename or retype them**; Crown and Factions probe them by name.
- `command/BlockadeCommand` — the `/blockade` text leg. Every
  player-facing function has this leg and the GUI leg, judged by
  the same manager methods (the interface-parity law).
- `gui/BlockadesHub` — the GUI leg and the Bukkit listener
  (inventory clicks, chat captures for buy-off/run amounts,
  quit cleanup). Panels: hub, ours, theirs (fogged), detail,
  commit flow (war → port → ship picker → B3 bill confirm),
  pools, offers inbox, run panel, break stakes screen.

## The manager

`BlockadesManager` is the single state-changing authority; both
legs funnel into it, and every gate lives here or in
`logic/BlockadeMath`, never only in a renderer.

- **Commit family** — `commit` / `commitBill` (the one bill both
  legs quote), `reinforce`, `recall`, `contribute` /
  `withdrawContribution` (R69 coalition pooling), `breakBlockade`.
  Requested hulls resolve through `berthedById` +
  `committedShipIds` (first match / first occurrence wins).
- **Buy-off (R68)** — `offerBuyoff`, `acceptOffer`,
  `declineOffer`, `retractOffer`. Free acceptance only: the
  acceptor's own act moves the money.
- **Runs (R72)** — `resolveRun`: interception roll against the
  strongest on-station record, premium payout to the runner
  personally via Vault, caught runners filed into Justice.
- **Daily cycle** — 04:00 America/Detroit (`startScheduler`,
  `runDailyCycle`): upkeep & decay → run resolution → transit
  arrivals → neutral grievance (`dailyGrievance`) →
  war-death lift scan, then save.
- **War lifts** — `liftBlockadesForWar` (B8.4 settlement,
  idempotent, moves no money) and the daily scan that closes
  records under dead wars.
- **Reads** — `effectivenessOf` / `portEffectiveness` /
  `blockadePressureOf` / `effectiveCapacity`. Effectiveness is
  **never computed here**: it is ArgutusNPCs `ShipMath`
  passthrough via the NPCs hook (B4/B13 — there is no coverage
  formula in this tree).

## Logic layer (pure, unit-tested)

- `logic/BlockadeMath` — the arithmetic and the gates:
  `GateInputs`/`commitGate`, upkeep/crew/transit, run odds,
  `premiumPayout`, grievance/immunity steps, fogged bands, and
  **`amountSane` — the ONE amount-sanity rule (finite AND
  positive) judged at the manager's money gates. Do not fork
  it.**
- `logic/HookLatch` — the two cross-seam latch rules
  (buy-off double-accept, premium claimability) as pure
  functions, shared by every caller.

## Models and state

- `model/BlockadeRecord` — one blockade: state machine
  TRANSIT → ACTIVE → DECAYING → CLOSED (`open()`,
  `onStation()`), committed ships, funded/unfunded split
  (upkeep default drops unfunded hulls first).
- `model/BuyoffOffer`, `model/RunRec` — offers and run history.
  **The runs list is never pruned**; readers must not scan it
  per-pair (see the 1.0.11 grievance fix in the SPEC changelog).
- `store/BlockadeData` — the in-memory store and its lookup
  family (`openBy`, `openAgainst`, `openAgainstPort`,
  `openUnderWar`, `byId`); owns the grievance/immunity maps and
  the sequence counters.
- `store/BlockadeStore` + `store/AtomicFiles` — YAML
  persistence to `blockades.yml` in the plugin data folder
  (temp file + atomic rename, MED-8). Keys: `blockades`,
  `offers`, `runs`, `ledger`, `grievance`, `immunity`,
  `lastDailyDate`, `blockadeSeq`, `offerSeq`, `runSeq` —
  **persisted keys are frozen**.

## Seams (all reflective, all softdepend, all tolerant)

Hooks live in `hook/` and implement `RetryableHook`: absence or
not-yet-enabled is transient and never latches a failure
(HIGH-1); a hook that cannot resolve reads as "no data" and the
manager turns that into the honest denial.

- **FactionsHook → ArgutusFactions** — war state (the B1 gate:
  no declared war, no blockade), faction identity/rank,
  treasury moves, gazette/annals relays. Factions also calls
  back into this plugin's public API to lift blockades at war
  settlement.
- **NpcsHook → ArgutusNpcs** — the B14 exposure contract:
  ports, berthed armed ships (incl. R70 fleet-service mercenary
  hulls), port guards (incl. R71 mercenary garrisons), sea
  hops, neutral operators, and the effectiveness passthrough.
  Manager-surface reads are tolerant across candidate method
  names; resolved methods are cached (1.0.11).
- **CrownHook → ArgutusCrown** — presence only. Crown PULLS
  `blockadePressureOf` from the plugin class (B6); Blockades
  never pushes exhaustion.
- **JusticeHook → ArgutusJustice** — files the smuggling case
  for a caught runner through Justice's existing offense
  intake (B7). This plugin builds no jail.
- **VaultHook → Vault** — the one personal payment: the R72
  runner premium, deposited to the runner (offline-safe).

## Invariants a refactor must not break

1. `BlockadeMath.amountSane` is the single sanity rule at the
   manager gates (1.0.10, NEW-1).
2. No coverage/effectiveness formula in this tree — NPCs
   ShipMath is the only source (B13 test 2 guards it).
3. The reflective public API signatures on `ArgutusBlockades`
   are frozen.
4. Both legs (GUI + text) judge through the same manager
   methods; a gate that exists on one leg exists on both.
5. Commands, permissions, config keys, persisted data keys
   are frozen across quality passes.
