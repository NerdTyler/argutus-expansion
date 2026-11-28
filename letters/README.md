# ArgutusLetters — an addon for the Argutus stack

Physical letters and the couriers who carry them: real written
books, real distance, real time, real theft — laid over a diplomacy
system that keeps its instant channel **untouched**. Letters owns
letters, couriers, seals and the formal instruments that ride them;
it owns no war, no court, no faith and no chronicle, and writes to
no other plugin's store.

**Install:** put `ArgutusLetters.jar` in `plugins/` alongside the
stack. Softdepends on ArgutusFactions / ArgutusCrown / ArgutusFaith
/ ArgutusNPCs / ArgutusCore / Vault and degrades gracefully per
[SPEC.md](SPEC.md) §L1, with every degradation stated in the enable
log. Install order does not matter.

## The two-channel law (§L0 — Tyler's ruling, verbatim)

> "for 3 keep both, with bonuses for using the non-instant declaration."

Instant communication is NOT removed, taxed or gated: Factions'
instant diplomacy (including `/f war`) stays exactly as it is, and
a player who never writes a letter loses nothing they have today —
invariant-tested (`InstantDiplomacyInvariantTest`). Formal acts
exist in both forms; the LETTER form earns the §L7 bonus package,
paid for risk: hand-carried, risk-bearing delivery only.

## Rulings built in (Tyler, 2026-11-27)

- **R61** — pouch / guaranteed-delivery declarations earn **ZERO**
  bonuses. `LetterMath.bonusEligibility` reads the channel first
  and returns the empty package for any guaranteed channel.
- **R62** — a carrier's private brawl does **not** void the package;
  only declarer-faction hostile acts *as a faction* void it (§L7.4).
- **R63** — undelivered Tier 0 mail expires at **30 days** (record
  archived, the book left a mundane book).
- **R64** — alliance **ratification** is a Tier 2 instrument now
  (proposals stay Tier 1 talk).
- **R65** — decoy cap stands at **3 per dispatch**.
- **R66** — a broken seal voids the **bonus**, never the act: theft
  informs and shames; it does not veto a war. (A *forged* seal voids
  the act in full, §L9.3.)

Letters are real written books; "theft steals paper, not peace" —
a ratified treaty holds even if the ratified copy is intercepted.

## Status (2026-11-27): 1.0.0 BUILT + STAGED, not yet deployed

- Full design in [SPEC.md](SPEC.md) (§L0–§L16).
- Every player-facing function ships twice per the stack's
  INTERFACE LAW: the `/letter` GUI hub (Inbox, Outbox, In-Transit
  board, Archive, Composer, Seal registry, Mailbox) and the
  `/letter` text command with full parity + tab completion;
  `/letter admin status|trace|void|deliver|daily` for RCON.
- Named integration remainders (honest, not silent): Factions'
  `declareWar` form-field surface, relation and grievance writes
  are resolved tolerantly by `FactionsHook` — if a future Factions
  build renames them, deliveries still land in Letters' record and
  the miss is logged + Annals-noted rather than faked. Crown's
  §L7.2 exhaustion factor is read by Crown from Letters' public
  `declarationBonus` verdict (§C3 cited-modifier pattern); Faith's
  sanction amount is Faith's own number, passed through when its
  pipe is present. Book-destruction (lava/fire) detection for the
  LOST transition is a live-tuning item; SEIZED/LOST remain
  reachable via interception and `/letter admin void`.

## Builds

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `1.0.0`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (Java 21 bytecode), version `1.0.0-hybrid1`
- Tests: 38 per variant (LetterMath 20, LetterRules 12,
  InstantDiplomacyInvariant 3, LettersData codec 3), all green.
- Staged jars + sha256: `staged-phase10/` (deploy is the
  coordinator's step; nothing here has touched a server).
- GitHub: **no repo exists yet — awaiting Tyler repo creation**
  (suggested name: `argutus-letters`). Push-ready NUL-delimited
  paths manifest: `argutus-letters-paths.bin`. Do not push until
  the repo exists.
