# ArgutusLetters — Architecture

Physical letters and the couriers who carry them (SPEC.md §L0–§L16).
Two build trees with byte-identical sources except the plugin.yml
version line: `plugin-vanilla-build/` (Paper 26.3, JDK 25) and
`plugin-hybrid-1.21.1/` (Paper 1.21.1 API, JDK 21). Any source change
lands in both trees or in neither.

## Entry points

- `ArgutusLetters` (plugin class) — wires the hooks, the
  HookRetryDriver, the manager, the hub (events) and the `/letter`
  command; owns the PUBLIC API consumed reflectively by sibling
  plugins (`letterState`, `declarationBonus`, `reportHostileAct`,
  `directorMayDispatch`, `npcDeclaresByLetter`,
  `offensiveInterceptAllowed` — signatures deliberately stay
  String/UUID/boolean/double).
- `LettersManager.enable()` — loads the store, registers the desk /
  mailbox interact listener, starts the per-minute travel tick and
  the 04:00 America/Detroit daily beat.
- `hook/HookRetryDriver` — guarantees every hook is retried until it
  settles (HIGH-1): a hook that lost the enable race connects late
  instead of staying dark.

## Manager map

- `LettersManager` — the one service layer both surfaces call. Owns
  composition/drafts, dispatch (all channels), the travel tick
  (legs, interception rolls, player-carrier rendezvous), delivery
  (the §L7 verdict, the Tier 2 effect firing, treaty pairing),
  countersign/decline, decoys, seals, the daily beat (expiry, Tier 0
  retention, ultimatum auto-war, the §L7.4 honor window) and every
  party gate wrapper.
  - `LettersManager.GateView` (1.0.9) — one viewer's gate answers
    for one render: the six record predicates (`isParty`,
    `isSenderParty`, `isRecipientParty`, `canAnswer`,
    `canReadContents`, `inArchive`) with rank reads memoized
    through `logic/RankMemo`. The manager's one-shot wrappers
    delegate to a fresh view, so there is exactly one wrapper
    implementation of each gate.
- `gui/LettersHub` — the inventory GUI + click routing + the chat
  captures (compose fields, seal naming). Holds NO gate of its own:
  every filter is a manager gate (one GateView per panel render).
- `command/LettersCommand` — the `/letter` text leg, same rule
  (one GateView per list).
- `logic/` — the pure law, unit-tested without a server:
  `LetterRules` (state machine, seal law, the Director NEVER list,
  the §L14 gates — `countersignGate`, `contentReadable`,
  `archiveRecord`, `presentedState` fog), `LetterMath` (§L12
  travel/bonus/fee math), `SendParse` / `TargetParse` (the two
  legs' shared token law), `HookRetryMath`, `RankMemo`.
- `model/` — `LetterRec` (the letter record; §L2), `SealRec`.
- `store/` — `LettersData` (the in-memory model + YAML codec) and
  `LettersStore` (letters.yml, atomic-rename saves).

## Seams (§L1 / §L16 — all reflective, all optional, all degradable)

- `hook/FactionsHook` — faction identity, ranks, homes; the
  relation / declaration / grievance effect reports a Tier 2
  delivery fires into Factions. Letters never re-implements war or
  diplomacy; Factions' instant channel is untouched (§L0).
- `hook/CrownHook` — the §L7.1/§L7.2 bonus ledger. The verdict
  itself is computed here (`verdictFor` → `declarationBonus`) so no
  consumer re-derives it.
- `hook/FaithHook` — §L7.5 doctrine sanction read.
- `hook/NpcsHook` — citizen couriers, desks, Director facts
  (`isPlayerFaction`, the §L11 form choice). NPCs reads Letters
  back through the plugin class's public API.
- `hook/CoreHook` — the Annals (declarations, ratified treaties,
  grievances).
- `hook/VaultHook` — courier fees and decoy fees.
- ArgutusJustice is a READ-ONLY seam by design: Letters exposes no
  Justice hook — a stolen letter is evidence because the physical
  book is a real item with real text, which Justice reads through
  its own §J3 path (§L8.3).

## Where state lives

- `plugins/ArgutusLetters/letters.yml` — the ONLY store Letters
  writes (§L1): letters, seals, the ledger, mailboxes, desk chests,
  the daily-beat date, the letter sequence, the MED-9 persisted sets
  (`interceptResolved`, `bookClaimed`) and `routes` (written when a
  leg's target resolves, read by interception). Persisted keys are
  frozen surface; pre-1.0.1 files migrate on absent keys.
- `plugins/ArgutusLetters/config.yml` — the §L13 `letters.*` keys,
  read only through the manager's `cfg`/`cfgI`/`multipliers`.
- In-flight GUI state (compositions, captures, confirms, pages)
  lives in the hub's session maps only — never persisted; quitting
  clears every armed state (the composition itself is kept across
  relog by design; it has a Discard button and is not armed).

## Invariants a refactor must not break

- The countersign gate is ONE pure predicate
  (`LetterRules.countersignGate` = recipient party AND NOT sender
  party); both legs reach it only through the manager.
- Contents are gated on delivery state
  (`LetterRules.contentReadable`) at the read act and the GUI read
  panel alike.
- The archive presents through the §L8.2 fog
  (`LetterRules.presentedState`) on both legs; the raw `describe`
  serves the admin trace alone.
- §L0: Letters adds no delay, gate, tax or hook to Factions'
  instant diplomacy.
