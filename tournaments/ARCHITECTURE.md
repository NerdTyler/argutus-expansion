# ArgutusTournaments — Architecture

How the code is laid out, for agents and humans picking it up cold.
Design law lives in `SPEC.md` (§T1–§T17); this file is the map from
that law to the code. Behaviour is identical across the two build
trees (`plugin-vanilla-build/`, Paper 26.3 / JDK 25;
`plugin-hybrid-1.21.1/`, MC 1.21.1 / JDK 21) — the trees are
byte-identical except the `plugin.yml` version string.

## Entry points

- **`ArgutusTournaments`** (plugin main) — `onEnable` builds the
  hooks, then the manager, then the surfaces, in that order. It also
  carries the small public API other plugins read reflectively:
  `renownPoints(personKey)` / `renownTitle(personKey)` (§T8 fame is
  readable stack-wide; both delegate to `TournamentsManager`).
- **`/tournament`** — one command, two legs (GUI + text) under the
  INTERFACE LAW (§T14): every panel has a text readout and every
  button a subcommand, over the same manager calls.
- **The daily tick** — the manager's scheduler drives event-day
  work: bracket draws, pending-payout retries, truce/suspension
  checks. There is no other timer.

## The manager (one engine, deliberately unsplit)

**`TournamentsManager`** is the single act home: every state change
a surface can cause goes through it, and every gate is re-checked
there at execution time (surfaces render; the manager decides). Its
sections follow the SPEC:

| Manager section | SPEC |
|---|---|
| Config access (`cfgD/cfgI/cfgB`), day math | §T15 |
| Renown access (`renown`, `renownOf`, `updateRenown`) | §T8 |
| Pending external payouts (`queuePendingPayout`, retries) | §T7 + audit HIGH-5/MED-10 |
| Call (`callTournament`) | §T3 |
| Entries (`enterPlayer`, `enterChampion`, `withdraw`) | §T4 |
| Brackets (`drawBrackets`) | §T6 |
| Bouts (`startBout`, resolution, sim fallback) | §T5 |
| Completion & settlement (`completeFormat`, `cancel`, `hostForfeit`, `adminSettle`) | §T7 |
| The book (`placeBet`, pool settlement) | §T9 |
| Truce & grounds protection queries | §T10 |
| Prizes (`pendingPrizes` delivery) | §T12 |

It is ~1,500 lines and stays one class on purpose: the sections
share one data model, one save discipline, and one money-ordering
law (below), and prior audit waves established single-act-home as
the suite pattern. Splitting it would scatter exactly the ordering
invariants the audits pinned.

## Surfaces

- **`gui/TournamentHub`** — the inventory GUI: panels (Hub, Upcoming,
  Detail, Call wizard, Bracket, Book, Renown, Results, Champions,
  Manage, Ledger, Stakes), two-click arms with a 30 s window, and
  chat-capture prompts (`PromptMath` rules). Holds only per-player
  session state (selection, arms, drafts, pages) — never game state.
- **`command/TournamentCommand`** — the text leg: subcommands,
  the Director console call (R33), the admin surface
  (`status|settle|void`, §T14), and tab completion that follows the
  parsers' real grammars (`NameTokens` continuation). Its cancel /
  forfeit arms mirror the hub's arm discipline (`ArmMath`).
- **`RefereeListener`** — Bukkit events for live bouts: the yield
  rule, deaths on deathmatch cards, and §T11 referee flags. It
  reports facts to the manager; it decides nothing itself.

## Pure logic (`logic/` — no Bukkit types, fully unit-tested)

| Class | Rule it owns | SPEC |
|---|---|---|
| `BracketMath` | Seeding, byes, the one yield rule | §T5/§T6 |
| `PurseMath` | Purse composition & splits (transfers, never faucets) | §T7 |
| `SettlementMath` | Settlement idempotency gate (CRIT-2) | §T7 |
| `BookMath` | Pari-mutuel pools, house cut, pool bettability | §T9 |
| `GamblingGate` | Betting permission matrix (law code × hooks) | §T9 |
| `RenownMath` | Renown awards, HOST/OPEN kit weighting, titles | §T8 |
| `EntryMath` | Admission (bar/war/invite/citizen), outright bet targets | §T4/§T5 |
| `CallMath` | Call validation shared by both legs, escrow totals | §T3 |
| `SimMath` | NPC bout simulation by combat rating | §T5 |
| `ArmMath` | The two-invocation arm freshness rule (both legs) | §T14 |
| `PromptMath` | Chat-prompt cancel word, expiry, selection-free prompts | §T14 |
| `NameTokens` | Citizen-name token convention (completion ↔ parser) | §T14 |

## Seams (`hook/` — all optional, all degrade silently)

`FactionsHook`, `NpcsHook`, `CompaniesHook`, `JusticeHook`,
`FaithHook`, `CrownHook`, `CoreHook`, `VaultHook` — reflective
bridges to the sibling plugins and Vault. An absent neighbour means
the feature that needs it refuses politely; the plugin never fails
to load over a missing seam.

## Where state lives

- **`TournamentsData`** (in-memory model) ↔ **`TournamentsStore`**
  → `tournaments.yml` in the plugin folder, PER SERVER: cards,
  entrants, bouts, stakes, pending payouts, the book ledger,
  referee flags, pending prizes (§T13). Records are the `model/`
  recs (`TournamentRec`, `EntrantRec`, `BoutRec`, `StakeRec`,
  `PayoutRec`, `RenownRec`) with `Codec` map conversion; the model
  carries no Bukkit types so the codec is unit-testable.
- **`RenownStore`** → the SHARED renown directory (ruling R32):
  one file per person (`renown/<personKey>.yml`, derived from the
  configured `tournaments.renown-file` path), read and written by
  BOTH servers. Writes load-fresh and save ONE person's file
  (`savePerson`, atomic temp + rename); a pre-1.0.2 single
  `renown.yml` is imported once, never overwriting per-person data.
- **`RenownData`** — a whole-board snapshot, built fresh by
  `RenownStore.load()` for the reads that need the board (ranked
  tables, name search). It is a read model, never a write vehicle.
- **Config** — `config.yml`, all design defaults (§T15); no number
  is Tyler-locked in this plugin.
- **Session state** — hub/command arm maps, call drafts, stored kit
  inventories: in-memory only, swept on quit.

## Invariants a change must not break

1. **Money ordering (HIGH-5):** mark the record terminal and
   PERSIST before any external deposit. A failed deposit goes to
   the persisted pending-payout queue (deduped) — money is never
   silently dropped and never paid twice.
2. **Settlement idempotency (CRIT-2):** `completeFormat` settles a
   format once; `SettlementMath` + the persisted purse snapshot
   make a second settle a no-op.
3. **Renown is load-fresh, never cached (R32/HIGH-6):** the other
   server's fame must never be stale. Single-person reads go
   through `RenownStore.loadPerson` (one file); only genuine board
   reads pay for the directory scan (`RenownStore.load`).
4. **One name for one concept:** the whole-coin formatter is
   `TournamentsManager.money`; the escrowed-fees sum is
   `TournamentsData.escrowedFees`; arm freshness is `ArmMath.fresh`
   on both legs. If a concept needs a sum, a format, or a rule, it
   gets one home in the layer that owns it (data → `store/`, pure
   rule → `logic/`, act → manager).
