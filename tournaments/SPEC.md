# ArgutusTournaments — SPEC (Tyler, 2026-11-27: "add the numbered items" — Tournaments approved)

STATUS: DESIGN ONLY. Nothing in this file is built, deployed, or
pushed. Implementation home (proposed): a separate lightweight
plugin, **ArgutusTournaments**, dual-variant (Paper 26.3 vanilla +
MC 1.21.1 hybrid) like ArgutusCrown and ArgutusJustice — a
cross-plugin system that reads Factions, NPCs, Crown, Justice,
Companies and Faith through their hooks and owns nothing they own.

Every number in this spec is a **DESIGN DEFAULT** in config,
marked awaiting Tyler's ruling and the closing balance audit.
Nothing here is a Tyler-locked number.

## T1. What a tournament is — and what it is not

A TOURNAMENT is a **called event**: a host faction spends treasury
to stage a day of judged combat at a designated grounds, players
and citizen champions fight real bouts in a real pit, a purse is
paid, renown is recorded, and the world remembers it in the
Annals. It is the player-facing competitive counterpart to the
government FESTIVALS of ArgutusNPCs §24.4 — and the two never
blur:

- **Festivals are rhythm.** Automatic, weekly, per-government,
  nobody decides anything; small capped bonuses; citizens gather.
  (NPCs §24.4: Market Day, Parade Day, Glory Day, …)
- **Tournaments are occasions.** A leader DECIDES to host, pays
  for it, sets the formats, and owns the outcome politically.
  Nothing about a tournament ever fires on a timer nobody set.

The Warband's Glory Day already has guards sparring at the arena
as festival flavor (NPCs §24.4). A tournament is what happens
when that sparring grows a bracket, a purse, and witnesses.

**The no-maintenance law applied:** this is an EVENT system.
Between tournaments it holds no state that needs tending, runs
no daily chore, and asks nothing of anyone. Hosting is ONE
decision (call → the system runs entries, brackets, bouts,
payouts, and records by itself), never a chore chain. A faction
that never hosts loses nothing; a player who never enters loses
nothing. Zero-build guarantee holds as everywhere in the stack:
no player is ever required to build the grounds (citizen
builders + the build catalog cover it, §T2).

## T2. The grounds

A tournament needs a GROUNDS: a designated **ARENA** building.

- ARENA is a new building TYPE registered through the NPCs
  building-type registration hook — building types are data
  (template name + footprint + required points in
  BuildingValidator), so modules add types without forking the
  catalog (NPCs §28.10d/§28.10e). Required points (design):
  the PIT (a bounded combat floor), a GATE point (entrants
  enter / are teleported to bout start), a PODIUM point
  (winner presentation + Annals plaque), seating is flavor.
- A player MAY designate their own structure as the grounds via
  the standing designation path — `/npc point <gate|podium|…>`
  + `/npc designate ARENA` — validated by BuildingValidator's
  functional checklist only (points, footprint band, own claim),
  leader-gated, plaque credits the builder (NPCs §28.10d,
  unchanged). Blueprint capture of a designated arena lives in
  ArgutusCore's blueprint service, same as every designated
  building.
- FORWARD NOTE: an ARENA raised as a faction GREAT PROJECT
  (the expansion-wave projects system) is the prestige route to
  a grounds — bigger pit, more formats unlocked (design hook:
  `grounds.tier` read from the building record; catalog/designated
  arenas are tier 1, a great-project arena is tier 2 and may
  host the Grand Melee at full size). The projects spec owns
  project rules; this spec only reads the tier.
- One grounds per faction hosts at a time (config
  `tournaments.concurrent-per-faction: 1`). The grounds must be
  in the host faction's own claims (BuildingValidator's own-claim
  rule already enforces the ground truth).

## T3. Calling a tournament

The host is a FACTION. The caller is its leader (or an officer
the leader has delegated the purse to — delegation flag on the
faction record, default leader-only). For an NPC faction, the
Director may call and host (Tyler's ruling R33, 2026-11-27):
hosting is ordinary treasury business under its Phase 9
mandate — the NEVER list binds unchanged, and games are not a
back door to any act on it.

**The call** (`/tournament call`, §T14) commits, in one action:

- the GROUNDS (one of the faction's designated arenas),
- the DATE: `tournaments.lead-time-days` (default 3) after the
  call — long enough for word to travel and champions to be
  entered, short enough to stay news,
- the FORMATS on the card (any subset of §T5; at least one),
- the PURSE SEED: treasury money moved to escrow at call time
  (Companies §6 escrow discipline — funds held by the plugin
  until the event settles; a cancelled tournament refunds in
  full, §T7). Minimum seed per format in config, so a purse is
  never an insult,
- the ENTRY MODE per format: FREE or FEE (`tournaments.
  entry-fee` default 25; fees escrow on entry, §T4).

At the call: an in-game announcement to the host faction, a
public posting on the tournament board (§T14), and the
tournament enters the UPCOMING list every player can read.
Annals take the entry at CONCLUSION, not at call (the Annals
record what happened, not what was promised — the discipline
NPCs §29 uses for band foundings). Gazette may note a call
on demand; the gazette is never auto-bridged, and neither is a
tournament call. RESULTS stay in-game too (Tyler's ruling R31,
2026-11-27): no bridge posting of results — the board, the hub
and the Annals are the theater.

**Host eligibility:** the host must not be under occupation of
its grounds claim (a grounds you don't control can't host —
Crown occupation state read via hook). A host at WAR may still
call and hold a tournament — the truce (§T10) is what makes
that sane — unless the war reaches the grounds, which suspends
the event under §T10's evacuation rule.

## T4. Entrants

Two kinds of entrant, one bracket:

- **PLAYERS enter themselves** (`/tournament enter <format>`),
  fee escrowed if the format charges one. A player enters as an
  individual (melee/archery/grand melee) or as part of their
  faction's team (team melee). Entry is open to any player whose
  faction is not barred by the host (the host's barred list —
  entry is the host's gift; default: everyone welcome, and the
  barred list bars anyone named. Factions AT WAR with the host
  are a special class (Tyler's ruling R28, 2026-11-27): not
  barred, not open — admitted ONLY by the host's explicit
  per-faction invitation, and an invited enemy enters and
  fights under the §T10 truce like any other entrant).
- **CITIZEN CHAMPIONS:** a faction may enter up to
  `tournaments.champions-per-faction` (default 2) of its citizens
  as CHAMPIONS (`/tournament champion enter <citizen> <format>`,
  leader or Director for NPC factions). A champion is a NAMED,
  PERSISTENT citizen — a full citizen record (NPCs), not a spawn:
  purse, family, death pipeline, all of it. Champions are
  entered by name and remembered by name.
  - **Combat stats** derive from the citizen's place on the
    MILITARY RANK LADDER (Factions SPEC, Military Addendum
    2026-11-27 — one ladder, eight steps: Recruit → Private →
    Corporal → Sergeant → Lieutenant → Captain → Commander →
    General; flavor names per government via `MilitaryMath.
    rankName`). A champion should be ENLISTED — an unenlisted
    citizen fights at Recruit-equivalent rating. The champion's
    combat rating = ladder step + `MilitaryMath.promotionScore`
    inputs the citizen already carries (service, battles
    present, commendations). No new stat block is invented;
    the ladder IS the stat block.
  - A citizen champion who is also a mercenary-band member
    fights for their FACTION of citizenship, not their band —
    a band is an employer, not a country (NPCs §29.1: the
    band is employer of record; citizenship is separate).
- **Withdrawal** before the entry window closes refunds the fee
  in full. After brackets are drawn, withdrawal is a FORFEIT
  (fee lost to the purse) — the bracket is a promise.

Entry window closes at the event day (`tournaments.entry-
closes-hours-before`, default 1 hour before the first bout).
Caps: per-format entrant cap (default 32 melee / 16 archery /
  8 teams / 32 grand melee) — a bracket the day can actually
finish; overflow entries waitlist in entry order and are
promoted on withdrawals.

## T5. Formats — and what a plugin can honestly judge

The referee is MECHANICAL. This section is written around a
hard honesty rule: **the plugin judges only what it can
observe** — health, death, position, inventory, effects,
disconnects, clocks. It cannot judge style, intent, or fouls
it cannot see, so the rules are built so that everything
illegal is either impossible (kit lock) or observable
(inventory/effect scan). Anything else is a Justice dispute
(§T11), never a referee opinion.

### The yield rule (all formats, all entrants)

Bouts are fought **to the yield**, not to the death: the
referee ends the bout the moment a fighter's health crosses
`tournaments.yield-health-fraction` (default 0.20) — the loser
is frozen, cleared of effects, and walked out; the winner is
declared. Reasons, in house logic:

- CITIZEN DEATH IS PERMANENT in this stack. A sport that
  killed citizens would burn champions, heirs, and workers as
  entertainment; no faction would ever enter anyone real.
  Citizen champions therefore NEVER fight past the yield —
  this is an invariant, not a config.
- Players keep their gear and XP under the servers' standing
  keep-inventory rule, so a player death would be cheap — but
  a yield is a cleaner spectacle and the same code path judges
  everyone. ONE rule, every bout.
- EXCEPTION, narrow: a **DEATHMATCH** card flag (player-only
  brackets, host's call, entrants opt in at entry with the
  flag shown in red) fights to actual death. Citizens can
  never be entered in a deathmatch card. Default off; Warband
  hosts are the expected users (Glory Day made literal).

### Kit law (all formats)

At bout start the referee: stores the fighter's inventory
(escrow pattern — returned whole at bout end, win or lose),
clears ALL potion effects, sets food/saturation to full, and
issues the format kit per `tournaments.kit-mode`:

- **HOST KIT (default):** identical standardized gear for both
  fighters, issued from config templates per format. Skill is
  the only variable. This is the ranked/renown-bearing mode.
- **OPEN KIT:** fighters keep their own weapons/armor (still
  effect-cleared; inventory scanned against the format's ban
  list — banned items are refused entry to the pit, not
  confiscated). Open-kit results pay the purse but earn HALF
  renown (design default) — money respects wealth, fame
  respects fairness.

### The formats

1. **MELEE (1v1 bracket).** Sword/axe kits per template. Win:
   opponent yields, dies (deathmatch), leaves the pit
   (RING-OUT: position outside the pit region for more than
   `tournaments.ring-out-grace-seconds`, default 3), forfeits,
   or the clock expires (decision below). The classic card.
2. **ARCHERY.** Two honest sub-formats, because "archery
   contest" is two different sports:
   - **TARGET:** judgeable, spec'd as the ranked form. The
     plugin reads the arrow's impact position from the
     projectile-hit event and scores by distance from the
     target face's center point (the designated target point,
     §T2) in RINGS (config ring radii). Honest limit: impact
     position is as precise as the game's projectile physics
     and the server's tick — ring scoring is coarse by
     nature, ties inside a ring are broken by total distance
     across all arrows, and nobody should pretend it's
     Olympic judging. Fixed arrows per round (default 5),
     fixed distance per round, later rounds step back
     (config distances).
   - **ARCHERY DUEL:** two fighters, bow kits, the yield rule
     — ranged melee, judged exactly like MELEE. This is the
     form for people who want to shoot AT someone.
3. **TEAM MELEE.** Faction teams (size config, default 4;
   mixed player+citizen teams allowed — a faction's team is
   its people). Last team standing: a team loses when ALL its
   fighters have yielded/forfeited. Win/loss is factional —
   the purse share and Crown event (§T8) land on the faction.
4. **GRAND MELEE.** Free-for-all, everyone in the pit at once,
   last fighter un-yielded wins; PLACEMENT by elimination
   order (the Annals and renown read the full order, §T8).
   Tier-2 grounds (§T2) required above the small size cap —
   a 32-body brawl needs a real arena.

### Clocks, draws, forfeits

- Bout clock `tournaments.bout-seconds` (default 180). On
  expiry with both fighters standing: the fighter at the
  higher health FRACTION wins the decision; exact tie = DRAW.
  A draw in an elimination bracket advances the higher seed
  and records the bout as a draw (renown split — neither
  fighter is credited a win); in the Grand Melee both are
  eliminated at that placement.
- FORFEIT: disconnect beyond `tournaments.disconnect-grace-
  seconds` (default 60) mid-bout, refusing the gate teleport
  three times, or failing the kit scan twice = forfeit. The
  opponent advances; the forfeiter's fee share stays in the
  purse; a forfeit is recorded on the entrant's record (a
  pattern of forfeits is reputation, §T8).
- NPC-vs-NPC bouts: champions are real citizens standing in a
  real pit — when the grounds chunk is loaded and the bout is
  called, they fight as entities and the referee reads the
  same health/yield signals as any bout. When a bout must
  resolve with the grounds unloaded (off-hours bracket
  completion, config `tournaments.npc-bouts: REAL_THEN_SIM`),
  it resolves by combat rating (ladder step + promotion score
  + kit tier) with bounded variance (`SimMath` — no result a
  rating gap of 3+ steps can lose except by the deathmatch
  card, which citizens never fight). The Annals mark simmed
  bouts as such. Honesty again: a simmed bout is a result,
  not a spectacle, and the record says so.

## T6. Brackets & the event day

- SEEDING: by renown (§T8) where a record exists — champions
  and returning players seed high; first-timers seed by entry
  order in the lower half. Seeding is published with the
  bracket; no hidden dice (the war-GUI rule from NPCs §29.1
  applies to every number in this system).
- Single elimination default; `tournaments.melee-double-elim`
  (default false) offers double elimination for the melee card
  on tier-2 grounds (it doubles the day length — the host
  chooses with eyes open).
- Non-power-of-two fields: byes go to the top seeds in order.
- The EVENT DAY runs the card in published order: formats in
  the order the host listed them, bouts back to back with a
  short reset beat (`tournaments.bout-gap-seconds`, default
  30). The board and hub show LIVE state: current bout, next
  bout, results as they land. Spectators watch from the
  grounds like anyone watches anything in Minecraft — by
  standing there. (No spectator mechanics are invented; the
  book, §T9, is the spectator's system.)
- If the server empties mid-card (crash, restart, 3 a.m.),
  the tournament SUSPENDS: state persists, remaining bouts
  resume on the next event window the host sets
  (`/tournament resume`), purses stay escrowed. Suspension is
  a pause, never a cancellation — cancellation is a decision
  (§T7 refunds), suspension is a fact.

## T7. The purse — transfers, never faucets

Every coin in this system already existed. The purse is:

  purse = host seed (treasury, escrowed at call)
        + entry fees (escrowed at entry)
        + artifact premium if the champion's prize is enabled (§T12)

Payout split (`tournaments.purse-split`, design defaults):
**winner 60% · runner-up 25% · semifinalists 15%** (split
evenly). Team melee pays the winning FACTION's treasury;
individual formats pay the winner personally (a citizen
champion's winnings SPLIT BOTH WAYS — Tyler's ruling R29,
2026-11-27: a personal share,
`tournaments.champion-personal-share` (DESIGN DEFAULT 0.25),
goes to the champion's own purse — a citizen who wins real
money is a story, and the money loop absorbs a quarter-share
without breaking its scale — and the remainder pays their
FACTION, in whose name they fought; renown and the config'd
champion's wage bonus stand on top). Grand Melee pays
the top 3 placements 60/25/15 of its purse.

- All movement is on the Vault/DivinityEconomy rails as
  transfers between treasuries and purses. The ONLY sink in
  the system is the book's house cut (§T9) and any config'd
  grounds fee the host faction's own config burns — the
  tournament itself prints nothing.
- CANCELLATION (host's decision before the first bout, or
  §T10 evacuation): seed returns to the host treasury, fees
  return to entrants, book stakes return to bettors (§T9).
  After the first bout, a tournament cannot be cancelled —
  only suspended (§T6) or forfeited by the host (seed stays
  in the purse and pays out on the completed results; an
  unfinished card pays completed placements and escrows the
  rest pending resume — the money is never stranded and
  never the plugin's).

## T8. Renown & prestige — what a tournament leaves behind

Money is spent and gone. What a tournament is FOR is renown.

- **PERSONAL RENOWN record** (per person — player or citizen,
  persistent, public): bouts fought / won, formats, titles,
  placements, forfeits. Read on the board and in the hub; a
  champion's renown is part of why a faction enters them —
  a citizen can become FAMOUS: renown thresholds earn arena
  epithets in the record ("the Bull of <Grounds>", generated
  from format + grounds + record, renamable by no one — fame
  is what other people call you; compare band epithets,
  NPCs §29.1). High-renown citizens carry their fame into
  the memorial/veteran systems (NPCs §24.9 veteran titles
  read the same record discipline). **Cross-server (Tyler's
  ruling R32, 2026-11-27):** the renown record — and titles
  with it — live in the SHARED store both servers read (the
  races/wallet pattern): renown earned on either server is
  one record, and a title holds on both. The tournament
  itself stays physical and per-server (grounds are places);
  only the fame travels.
- **TITLES:** the winner of a format holds its title —
  *Champion of <Grounds>* (per format) — until the next
  tournament at that grounds settles that format. Titles are
  display + record; any mechanical weight they ever gain is
  a future system's decision, not this one's.
- **CROWN events:** at conclusion, the system appends EVENT
  LEDGER entries to ArgutusCrown — a triumph for the HOST
  (staging a completed tournament is a victory of order) and
  a triumph for the WINNER'S FACTION (their champion won).
  This spec CITES Crown §C4 and never touches the score:
  legitimacy has NO API path outside the event ledger
  (tested invariant, Crown §C4) — tournaments feed the ledger
  as one more kind of victory/triumph input, at the weight
  Crown's own config assigns triumph events. If Crown is
  absent, the entries are skipped silently (install-order
  independence, the Justice J1 pattern).
- **THE ANNALS** (ArgutusCore's append-only chronicle) take
  the conclusion entry: host, grounds, date, formats, full
  placement order, purse totals, the book's total handle,
  and any deathmatch deaths by name. The Annals are the
  memory; the board is the news.

## T9. The book — spectator betting

Spectators wager on bouts through THE BOOK. Design kept
deliberately simple, on banking rails the stack already has:

- **Form:** PARI-MUTUEL pools. One pool per bout (win-only)
  and one outright pool per format (pick the champion).
  Stakes escrow at placement (Companies §6 discipline —
  held by the plugin, paid on settlement, refunded whole if
  the bout/event is cancelled). Winners split the pool pro
  rata to stake. No odds-making, no house bookie risk, no
  credit — a pool cannot pay out money it did not take in.
- **The house cut:** `tournaments.book-house-cut` (default
  10%) is taken from each settled pool and BURNED — the one
  true sink in the system, and the reason the book is safe
  for the economy: betting moves money from the impatient
  to the lucky, minus a burn. The cut never goes to the
  host (a host profiting from its own book is a fix waiting
  to happen, §T11).
- **The operator:** BOTH books exist (Tyler's ruling R30,
  2026-11-27). The default book is run by the plugin at the
  host's grounds — a Companies banking-adjacent function in
  spirit (escrow + settlement on company rails), operated as
  a grounds service so no company charter is required to host
  a tournament; its cut is BURNED as above. A LICENSED
  COMPANY may instead operate the book at a grounds under
  license (the host chooses the operator at call time): the
  company keeps its cut as a transfer — its business, its
  ledger, its Justice exposure under §T11 — while the pool
  math, the public ledger and the permission matrix below
  bind a company book exactly as they bind the grounds book.
- **THE PERMISSION MATRIX** — betting exists only where law
  and faith both allow it. `GamblingGate` reads two hooks
  and nothing else:
  1. **The host faction's LAW CODE** (ArgutusJustice J2):
     GAMBLING is a law-code article in the J2 pattern —
     enabled/disabled + severity band, set in the host's
     `/f` Justice page like every article, greyed with the
     reason shown where a constitution forbids the choice.
     No article enabled = no book at that grounds, full
     stop. (The tournament itself is unaffected — a dry
     grounds hosts fights, not wagers.)
  2. **The state FAITH's stance** (ArgutusFaith): a faith's
     position on wagering derives from its TENETS (Faith
     F1 — Wealth and War tenets read permissive by default;
     a faith may carry an explicit anti-gambling doctrine
     flag set at founding/amendment). Where the host's state
     faith forbids gambling, the book is closed EVEN IF the
     law code allows it — in a Theocracy that ends the
     question (Faith F10 hierarchy); elsewhere the law code
     is the civil gate and the faith gate binds the host's
     own grounds as a matter of the host's observance
     (config `tournaments.faith-gate: HARD | ADVISORY`,
     default HARD for Theocracy hosts, ADVISORY — posted
     warning, book open — otherwise; the default itself is
     a design default for the audit).
  A bettor whose OWN faction's law code criminalizes wagering
  bets at their own legal risk: the bet is taken (the book is
  under host law), and the offense, if their home code has
  the article enabled against members abroad, is a Justice
  record at home (J3 evidence = the book's public ledger).
  The book's ledger is PUBLIC — every stake and settlement
  readable in the hub — because a secret book is a rigged
  book, and because Justice evidence needs a source.
- Bettors: any spectator, player or citizen (citizens bet
  purse-scale stakes on their own champions per the citizen
  money loop — config cap `tournaments.citizen-bet-cap`,
  default small; a citizen's bet is their own money and
  their own business).

## T10. The tournament truce — protected ground

A tournament only works if fighters can REACH it alive.
Modeled directly on the EMBASSY protected-ground rule
(NPCs §28.12 — accredited ground, immunity, evacuation at
war, harming = highest-class grievance):

- During the TRUCE WINDOW (the event day, plus
  `tournaments.safe-conduct-days` default 1 day either side
  for travel), the GROUNDS REGION is protected ground: no
  PvP outside a refereed bout, no damage to entrants or
  their mounts/gear at the grounds, no theft from the
  grounds. The referee enforces the region mechanically
  (damage events cancelled, as embassy ground enforces
  immunity in the capture/jail paths).
- ENTERED fighters and champions traveling to and from the
  grounds inside the window are under SAFE-CONDUCT: attacking
  one is recorded as a grievance of the highest diplomatic
  class and generates a Justice offense record (assault /
  murder-of-civilian articles read it, Justice J2/J3) in the
  victim's home jurisdiction. Safe-conduct is a RECORD and a
  CONSEQUENCE, not a force field — the road is still the
  road; the law is what follows you home.
- The truce binds CONDUCT AT THE GROUNDS and toward entrants.
  It does not pause any war, anywhere, for anyone. Two
  factions at war may both have champions in the same bracket
  — that is not a bug, that is the entire point of the
  institution, and history agrees.
- **War reaching the grounds:** if the host loses control of
  the grounds claim (occupation, Crown hook) or the grounds
  are destroyed mid-window, the tournament SUSPENDS (§T6)
  and entered fighters get the embassy treatment: protected
  transit home, embassies' auto-evacuation rule applied to
  persons (NPCs §28.12). If the grounds are lost outright,
  the host may move the card to another designated grounds
  or cancel under §T7's full-refund rules.
- Harming an entrant AT the grounds during the window is
  the atrocity-ledger class offense the embassy rule already
  defines for ambassadors — the ledger reads it where it
  reads those (NPCs §28.12 cross-ref; Justice J2 mirrors it
  as an offense record automatically, per J2's atrocity
  mirror rule).

## T11. Cheating & disputes — mechanical first, courts second

The referee's enforcement is total where it can see and
absent where it cannot — and the spec says which is which:

- **MECHANICAL (referee, instant, no appeal to the referee):**
  banned-item entry (kit scan refuses the pit), potion/effect
  use (effects cleared at start; a mid-bout effect appearing
  from a scanned-clean inventory is impossible without an
  outside hand — a mid-bout effect detection ends the bout
  and flags the OUTSIDE source if observable), ring-outs,
  clocks, disconnects. Sanction: bout forfeit; repeat flags
  bar the entrant from the rest of the card.
- **NOT MECHANICAL (Justice, on evidence):** THROWING a bout
  (a plugin cannot prove a fighter meant to lose), collusion
  between a host and a champion, a rigger moving money
  through the book to launder a fix. These are designed as
  Justice matters end-to-end: MATCH-FIXING is a law-code
  article candidate in the J2 pattern (fraud-adjacent;
  severity host-set); evidence is J3's business (the book's
  public ledger, bout records, witnesses); trials are J4
  courts in the jurisdiction whose law was broken; sentences
  are J5's. This spec creates the RECORDS (bout logs, book
  ledger, referee flags — all retained and Justice-readable)
  and files nothing itself. ArgutusTournaments accuses no
  one; it hands courts a clean file.
- A referee flag is an EVIDENCE record, not a verdict —
  the same discipline as Justice J3 throughout.

## T12. The champion's prize — the artifact hook

A purse is money. A CHAMPION'S PRIZE is a thing with a name.

- If the host enables `prize.artifact: true` for a format
  and pays the artifact premium into the purse escrow (§T7),
  the format's winner is awarded a NAMED BLADE minted for
  the occasion ("<Name>, won by <Winner> at <Grounds>,
  <date>") — created through the **ArgutusArtifacts creation
  API**. FORWARD REFERENCE, stated plainly: the Artifacts
  spec owns item rules — provenance, uniqueness, theft,
  display, inheritance. This spec owns only the CREATION
  PATH: when a prize is owed, who it is owed to, and the
  inscription facts (winner, grounds, date, format) passed
  to the mint.
- INTERIM FALLBACK (until Artifacts ships): the prize is a
  named mundane blade — a renamed, enchanted sword drawn
  from the host's stores or bought from the premium at
  market — carrying the same inscription as lore. It has
  no artifact mechanics because artifacts do not exist yet;
  when Artifacts lands, prizes minted after that date are
  artifacts, and interim blades stay mundane (no retroactive
  enchantment of history — the Annals discipline).
- The prize is PRESENTED at the podium point (§T2) at the
  card's close, in front of whoever stayed to watch. Theater
  is a system output too.

## T13. Data model & cadence

Map-based stores, same discipline as citizens and bands
(NPCs §29.1): TOURNAMENT record (host, grounds, date, formats,
card state, purse escrow, barred list), ENTRANT record
(person ref — player UUID or citizen id — format, fee state,
seed, record), BOUT record (pairing, kit mode, result, how
decided — yield/decision/draw/forfeit/simmed — referee flags),
BOOK record (pools, stakes, settlements — public), RENOWN
record (per person, §T8). Nothing ticks daily: the only
scheduled processing is the event day itself and the entry
window's open/close. A server with no tournament called has
exactly zero tournament work running — the no-maintenance
law, satisfied by construction.

## T14. Interfaces — INTERFACE LAW

## INTERFACE LAW (Tyler 2026-11-27 — standing rule, all plugins in the stack)

Every player-facing function ships TWICE: (1) a GUI path in
the relevant hub/panel — the primary surface: buttons, lists,
confirms, progress displays — and (2) a TEXT COMMAND with FULL
functional parity: anything doable in the GUI is doable by
command and vice versa, never a stub, never read-only.
Commands follow the house pattern (hub command + subcommands,
tab completion, help output). Admin/RCON surfaces keep the
house pattern (console status/override commands) IN ADDITION,
not instead. Controller parity rides on the GUI side. Every
release report carries an interface-parity line per plugin;
an exception is named explicitly as parity debt with the
release that closes it — silence is not a waiver.

**The hub: `/tournament`** opens the TOURNAMENT BOARD GUI:
Upcoming (every called tournament, its grounds/date/formats/
purse so far), Enter (formats open to you, fees shown before
confirm), Champions (your faction's entered citizens, their
records), Bracket (live card state, bout by bout), The Book
(pools, your stakes, settlements), Renown (your record; any
person's record by search), Results (past cards, Annals
references). Host/leader panels add: Call (the §T3 wizard —
grounds, date, formats, seed, entry mode, prize toggles,
each step showing its treasury cost before confirm), Manage
(barred list, suspend/resume, cancel with its refund math
shown before confirm).

**Text parity (all with tab completion + help):**

- `/tournament` — hub GUI (no-arg) / status summary (console)
- `/tournament upcoming` · `/tournament board`
- `/tournament call <grounds> <formats…>` (+ flags for seed,
  fee mode, prize) — leader
- `/tournament enter <tournament> <format>` ·
  `/tournament withdraw <tournament> <format>`
- `/tournament champion enter <citizen> <tournament> <format>` ·
  `/tournament champion withdraw …` — leader/Director
- `/tournament bracket <tournament>` ·
  `/tournament results <tournament>`
- `/tournament bet <tournament> <bout|format> <entrant> <amount>` ·
  `/tournament bets` (your open stakes + settlements)
- `/tournament renown [person]`
- `/tournament resume <tournament>` · `/tournament cancel <tournament>`
- `/tournament admin status|settle|void <…>` — admin/RCON
  (settle = force-settle a suspended card's completed
  placements; void = full-refund cancellation by an admin
  when a host cannot act — both Annals-recorded with the
  admin's name; admin power here is a fire extinguisher,
  not a steering wheel)

## T15. Config inventory (ALL design defaults — awaiting Tyler / the balance audit)

```
tournaments:
  lead-time-days: 3
  entry-closes-hours-before: 1
  concurrent-per-faction: 1
  champions-per-faction: 2
  entry-fee: 25                 # per format, when FEE mode
  min-purse-seed: 250           # per format
  purse-split: [0.60, 0.25, 0.15]   # winner / runner-up / semifinalists
  champion-personal-share: 0.25 # citizen champion's personal cut of winnings (R29)
  yield-health-fraction: 0.20
  bout-seconds: 180
  bout-gap-seconds: 30
  ring-out-grace-seconds: 3
  disconnect-grace-seconds: 60
  kit-mode: HOST                # HOST | OPEN (per format at call)
  open-kit-renown-multiplier: 0.5
  melee-double-elim: false
  deathmatch-default: false
  npc-bouts: REAL_THEN_SIM
  sim-rating-gap-floor: 3       # ladder steps a sim cannot upset past
  book-house-cut: 0.10          # burned on settlement
  citizen-bet-cap: 50
  safe-conduct-days: 1
  faith-gate: HARD              # Theocracy hosts; ADVISORY otherwise (see T9)
  caps: { melee: 32, archery: 32, team-melee: 8, grand-melee: 32 }
  team-size: 4
  target-archery: { arrows-per-round: 5, rounds: 3 }
  prize:
    artifact: false             # per format at call; premium priced by Artifacts when it ships
```

## T16. Math inventory & tests (build-time obligations)

Pure-logic classes in the house pattern (the JusticeMath /
FestivalCalendar discipline — logic unit-tested without a
server): `BracketMath` (seeding, byes, advancement, draw
handling), `PurseMath` (escrow totals, split rounding —
splits must sum to the purse exactly, remainder to the
winner), `BookMath` (pari-mutuel settlement, house-cut burn,
refund paths), `RenownMath` (record updates, epithet
thresholds), `SimMath` (NPC bout resolution under the rating
gap floor), `GamblingGate` (the §T9 matrix — law code × faith
stance, every cell tested). Invariants under test: no path
creates money (purse in = purse out + burn, asserted across
every settlement test); a citizen can never be entered in a
lethal bout; a cancelled tournament refunds every escrowed
coin to its source.

## T17. OPEN QUESTIONS — RULING PASS 1 (Tyler, 2026-11-27)

All seven questions were ruled in Ruling Pass 1 (2026-11-27
20:46 EST) and the spec amended to match. Nothing here
remains open.

- **Q1. Deathmatch cards — RESOLVED (R27):** CONFIRMED as
  specced — an opt-in, player-only card flag, default off
  (§T5 stands unchanged).
- **Q2. Host barred list — RESOLVED (R28):** war enemies are
  admitted ONLY BY EXPLICIT INVITATION under the tournament
  truce — neither barred by default nor open by default;
  everyone else is welcome unless the host bars them (§T4
  amended).
- **Q3. Citizen champion winnings — RESOLVED (R29):** BOTH —
  winnings split between the faction and a personal share for
  the champion (`tournaments.champion-personal-share`,
  DESIGN DEFAULT 0.25; §T7 amended).
- **Q4. Company-run books — RESOLVED (R30):** BOTH — the
  system book (cut burned) and licensed company-run books
  (cut kept) coexist; the host chooses the operator at call
  time (§T9 amended).
- **Q5. Bridge theater — RESOLVED (R31):** IN-GAME ONLY.
  Neither calls nor results post to the bridge (§T3 amended).
- **Q6. Cross-server cards — RESOLVED (R32):** renown and
  titles are SHARED ACROSS BOTH SERVERS via the shared store;
  the event itself stays per-server and physical (§T8
  amended).
- **Q7. Director hosting — RESOLVED (R33):** YES — a
  Director-run faction may host, under its mandate rules
  (§T3 amended).

---

## SETTLE IDEMPOTENCY + PAYOUT ORDERING (1.0.1, audit CRIT-2 + HIGH-5 fix, 2026-11-28)

**Audit traceability:** 2026-11-28 codebase audit, finding **CRIT-2** (CONFIRMED): `completeFormat` had no already-paid guard and recomputed the purse (seed + premium) from config on every call — a second `/tournament admin settle` minted a fresh seed+premium per completed format and paid the same winners again (plus renown/titles/prize re-grants). Also fixed under the same order: the Tournaments half of **HIGH-5** (crash-window double-pay: settle/refund/cancel moved external money before persisting local state). Tyler's order 2026-11-28 16:40 EST. Build + stage only; no purse size, split, or any §T15 number changed — idempotency and ordering only.

**What changed:**
- `TournamentRec` gains two persisted fields: `settledFormats` (formats whose purse has been paid) and `formatPurses` (format → purse recorded ONCE at first settlement, computed from the actual escrow: seed + escrowed/forfeited fees + artifact premium). Pre-1.0.1 saves load with both empty (never-settled), no migration needed.
- New pure gate `logic/SettlementMath`: `alreadySettled` / `beginSettlement` (records purse + sets the marker, returns -1 if already settled) / `recordedPurse`.
- `completeFormat`: returns immediately (with a log line) when the format is already settled; otherwise computes placements/fees as before, records the purse + settled marker, and **saves before any money moves** — placements, purse payouts, the outright pool, renown/titles and the §T12 prize all happen only after the persisted marker exists. A crash mid-payout reloads an already-settled format; it can never pay twice.
- `adminSettle`: already-settled formats are skipped and **reported** ("Already settled (purse paid once, not re-paid)") instead of re-paid.
- Payout ordering on the sibling paths (HIGH-5): `settlePool` marks stakes PAID + writes ledger lines + saves **before** Vault/company deposits; `refundFee` marks REFUNDED + saves before depositing; `refundAllStakes` marks all + saves before any deposit; `cancel` persists CANCELLED + withdrawn statuses before any refund or the seed's treasury return. Every external money move now happens only against already-persisted terminal markers.

**Tests:** `SettlementMathTest` (6 tests, both variants): first settle records the escrow-computed purse; double settle pays exactly once and never recomputes; per-format independence; crash simulation (marker saved → codec round trip as the reload → re-settle refused); refund/cancel markers persist so the reloaded selection predicates find nothing; legacy saves without markers load unsettled. Suite: 54/54 both variants (was 48).

---

## INTERFACE PARITY FIX PASS (1.0.3, interface-parity audit 2026-11-29)

**Audit traceability:** the 2026-11-29 interface-parity audit (~/workspace/parity-audit-20261129.md; per-plugin evidence in ~/workspace/parity-audit-parts/tournaments.md) found 15 violations in this plugin, V1–V15. Tyler's order 2026-11-29 15:39 EST ("release it all at once") put the SMALL set on the release train; his 16:06 EST ruling ("Fix them all") lifted the exclusion on the one LARGE item, V5. All 15 are fixed here. Build + stage only; no §T15 number changed — gates, reachability, filters, disclosure, validation and completion only.

**What changed:**

- **V1 — champion withdraw gate + GUI leg.** The text branch previously called `manager.withdraw` with NO check at all — any player could withdraw any faction's champion, forfeit consequences included. Text now carries the enter gate (caller's faction; leader or officer) PLUS an ownership check: the entry must belong to the caller's faction. The GUI gains the missing leg: a "Withdraw a Champion" button on the Detail card (leader/officer) with the identical gate + ownership check at execution.
- **V2 — champions in the field, text leg.** New `/tournament champions`: every citizen entrant across active tournaments with format/status/rating — the Champions panel's twin. In help + tab completion.
- **V3 — renown halves unified.** Text gains `/tournament leaderboard` (the panel's ranked table: points/wins/titles). The GUI focus card gains the placements history (latest 10 in lore, with a pointer to the full text list).
- **V4 — bracket/results/detail reachability.** The global Results panel now shows EVERY placement + the book handle (was: winners only), and each finished card is clickable into its Detail — previously Detail/Bracket/Book were reachable only for non-completed cards. Detail gains a per-card Results panel (every placement, ANY state — the text `results <t>` twin). Bracket items carry the bout id (text prints it; text betting needs it). Detail renders entry buttons only while the card is UPCOMING; finished/running cards show format state plainly.
- **V5 — the public book ledger is actually public (was LARGE).** `bookLedger` was written + persisted and called "public" by both legs, displayed by neither. Now: `/tournament ledger` prints every line, and the Book panel carries a Public ledger button opening a panel with the latest 36 lines (inventory cap; the panel says so and points at the text leg for the full list). Both legs read the same persisted `data.bookLedger`.
- **V6 — bout betting uncapped.** The Book panel spent a 9-slot row per bout and broke at slot 35: at most 3 pending bouts were ever offered. Now two buttons per bout, 18 bouts per page, arrow paging — every PENDING bout is reachable, as the text leg always could.
- **V7 — outright bets can be aimed.** The GUI chat input resolved the target by personName only; it now resolves by name OR personKey (the text rule) and accepts a faction key for team formats — the key the outright pool settles on. The prompt and button lore say so.
- **V8 — my-stakes scope.** The Book panel's bottom row showed only this tournament's stakes, max 7. Stakes now live on their own panel: ALL of the player's stakes across all tournaments (the `bets` scope), with this-card count shown on the button.
- **V9 — enter disclosure, text leg.** `/tournament enter` now prints the exact fee (escrowed at entry) or FREE, and the red DEATHMATCH warning when the format is one, BEFORE `enterPlayer` commits — the disclosure the GUI lore always gave (R27).
- **V10 — book operator validation + scoping.** The manager validates the operator at execution for both legs (new pure `logic/CallMath.bookOperatorValid`: SYSTEM, or an existing company while Companies is present — previously the manager validated nothing and only the text leg checked existence). The GUI cycle is scoped to "your companies" as its lore always claimed: companies the caller heads as CEO — the only ownership the Companies hook exposes (micro-choice, flagged for Tyler: CEO-scope, not faction-scope, because the hook carries no company→faction link). The wizard now displays the company NAME, not its raw id.
- **V11 — kit mode validation.** `logic/CallMath.kitMode` canonicalises HOST/OPEN; the manager rejects anything else at call time for both legs. The text leg's `--kit <anything>` previously stored a nonsense mode verbatim — no kit issued (kit check reads "HOST"), no renown multiplier (reads "OPEN").
- **V12 — cancel confirmation, text leg.** Text `cancel` now mirrors the GUI: first invocation arms and prints the refund math (seed back, fees to entrants, stakes to bettors); the second confirms. Post-first-bout, cancel still refuses toward forfeit in both legs, so no arm is offered there.
- **V13 — tab completion.** `call` arg 2 (the grounds-name position) no longer offers formats/flags; flag values complete (`--kit HOST|OPEN`, `--book SYSTEM|<company>`, `--faction <name>`); `champion` completes tournament (arg 4) + format (arg 5); `bar`/`invite` complete faction names; `bet` completes entrant names AND keys at arg 4 (bout fighters when arg 3 named a bout), including entrant faction keys for team bets; `champions`/`leaderboard`/`ledger` join arg 1. Residual, named: `champion` citizen names (arg 3) complete nothing — the NPCs hook exposes no citizen enumeration (per-faction counts and by-id lookups only), so there is no honest list to offer.
- **V14 — execution-time gates in the GUI.** The text leg re-checks at execution (`hostGate`, `isLeader`); the GUI checked only at render. Now: `handleManage` re-checks host-leader before any action; bar/invite chat inputs re-check host-leader; champion enter/withdraw chat inputs re-check leader/officer; call confirm re-checks leader. A rank/host change between opening a panel and clicking/typing is honoured identically by both legs.
- **V15 — call event-day clock.** The wizard's confirm lore computed the event day with `LocalDate.now()` in the JVM default zone; it now reads `manager.todayEpochDay()` (the configured zone, default America/Detroit) — the same day the manager actually calls and the text result reports.

**Tests:** `CallMathTest` (4 tests, both variants) pins the V10/V11 shared rules. Suite: 65/65 both variants (was 61).

---

## INTERFACE PARITY MOP-UP (1.0.4, parity re-audit 2026-11-29)

**Audit traceability:** the 2026-11-29 interface-parity RE-audit (~/workspace/parity-reaudit-20261129.md; per-plugin evidence in ~/workspace/parity-reaudit-parts/tournaments.md) verified 12 of the 15 original violations closed in 1.0.3 and left exactly three residuals: V4, V10, V13. This pass closes all three. Build + stage only; no §T15 number changed — one readout added, one offer scope narrowed to the stricter leg, one completion wired.

**What changed:**

- **V4 — the Detail card has a text twin.** New `/tournament info <tournament>` (aliases `view`/`detail`): the Detail header's full field set — host, grounds name + tier, event day, state, kit mode, book operator (SYSTEM named as the grounds book; a company operator named, resolved through the Companies hook as the hub resolves it) — plus the per-format fee/deathmatch/prize lines the card renders, all from the same record fields `TournamentHub.openDetail` reads. In help, arg-1 completion, arg-2 tournament-id completion, and the plugin.yml usage line. Pre-1.0.4 a text-only player could not read a card's grounds tier, kit mode, or book operator anywhere.
- **V10 — book-operator scope unified on the STRICTER leg.** 1.0.3 validated existence in the manager, but the text leg could still name ANY existing company and license the book (and its R30 cut) to a third party; the GUI cycle only ever offered the caller's own companies. `TournamentsManager.callTournament` now takes the caller id and validates the operator against the CALLER's companies (companies the calling player heads as CEO — still the only ownership the Companies hook exposes), enforced at execution for both legs. The text leg resolves `--book` to the same scope with the same refusal, and `--book` completion offers only the caller's own companies. Named consequence: a Director/console call has no player caller, so it can now only ever run the grounds book (SYSTEM) — an NPC faction's Director can no longer license a company book by console. The book is never licensed to a third party, by either leg, any more.
- **V13 — champion citizen names complete.** `NpcsHook` gains `citizenNames(UUID factionId)`: NPCs' citizen enumeration (ArgutusNPCs 1.5.26+), resolved reflectively as an OPTIONAL method in its own try/catch — the town() pattern — so NPCs builds without it, and NPCs absent entirely, degrade to an empty list; never an error, never a poisoned hook resolution. The champion completer offers the caller's faction's living citizen names at arg 3. Convention used for the knock-on: **underscores** — names are offered underscored (one argument per name, however many words it has), so the tournament (arg 4) and format (arg 5) positions never shift; the champion parser turns underscores back into spaces before resolution (a naturally typed spaced name and a UUID id are both untouched by the conversion). Pre-1.0.4 the honest position was that no enumeration existed to complete from; the enumeration now exists and is consumed the day the NPCs build carrying it deploys — until then the completion degrades to nothing rather than guessing.

**Tests:** `CallMathTest` gains `companyBookMustBeTheCallersOwn` (5 tests in the class, both variants): a company that exists but is not the caller's is refused, and an empty caller set admits only SYSTEM. The V4 readout and the V13 hook/completion wiring are Bukkit-bound surfaces with no unit seam in this codebase (the same reason `citizensOf` and friends carry no tests); they follow the established reflective-hook and end-anchored-parser patterns exactly. Suite: 66/66 both variants (was 65).

## INTERFACE PARITY PRE-DEPLOY FIX WAVE (1.0.5, pre-deploy audit 2026-11-29)

**Audit traceability:** the 2026-11-29 interface-parity PRE-DEPLOY audit (~/workspace/parity-predeploy-20261129.md; per-plugin evidence in ~/workspace/parity-predeploy-parts/tournaments.md) inventoried 26 surfaces: 16 parity-clean, 7 violations (0 LARGE, 7 SMALL — 3 RESIDUAL, 4 NEW). Tyler ruled B: fix all of them. This pass closes all seven. Build + stage only; no §T15 number changed — one gate added in the shared manager, two readouts completed, one name convention made bidirectional, two text grammars widened to the GUI's whole-string values, seven panels paginated, one usage string completed.

**What changed:**

- **PD-03 (NEW, the wave's worst item) — champion entry enforces citizen ownership, in the manager.** Completion offered only the caller's faction's citizens and both legs' prompts promised "your faction's citizens", but `TournamentsManager.enterChampion` resolved the citizen by global name/id lookup and never checked its faction — a leader/officer of faction A could enter faction B's citizen as A's champion on BOTH legs, and completion masked exactly that possibility. The manager now checks the citizen's faction of citizenship (`NpcsHook.citizenFaction`, previously callerless) against the entering faction via the pure rule `EntryMath.championBelongsTo` before any admission math; a mismatch — or an unreadable citizenship (null refuses, the stricter leg) — returns one refusal naming the rule. Both legs funnel through this one entry, so the gate cannot diverge again.
- **PD-01 (RESIDUAL, V4 remainder) — the Detail text twin prints the viewer's own entry status.** `/tournament info` now reads `entrantOf(t, format, viewer)` per format — the same read `TournamentHub.openDetail` renders from — and appends "your entry: <status>" to the per-format line. Pre-1.0.5 a text-only player could not see their own status on the card.
- **PD-02 (NEW, inverted divergence) — the GUI Detail card names the book operator and flags the prize.** The 1.0.4 text twin overshot the GUI: it resolved a company operator id to its NAME and flagged prize-enabled formats, while the card said only "licensed company book" and carried no prize flag. The Detail header now names the operator (the hub's existing `bookOperatorName`, the same resolution the Call wizard uses), the per-format lore flags "Champion's prize (§T12)" where the text line does, and the Book panel header names the operator too. A GUI-only player can now learn which company runs a card's book from the card.
- **PD-04 (RESIDUAL, V13 remainder) — completion and parser share ONE name convention.** New pure seam `logic/NameTokens`: `encode` (the completion's underscored token), `alternateForm` (the decoded fallback), `words` (one word sequence for both forms), `continuation` (the next word of a name given the committed words). The champion parser resolves the joined words LITERALLY first — a spaced name, and a name containing a literal underscore, both resolve as themselves — and tries the underscored alternate only when the literal names no citizen; the pre-1.0.5 blanket `replace('_',' ')` corrupted literal-underscore names on every path, the completed one included. Completion past the name follows the input instead of fixed positions: when the penultimate committed token names a tournament the position is the format; otherwise the next word of any continuing citizen of the caller's faction is offered; only when no citizen continues is the position the tournament. A naturally typed multi-word name now completes at every position.
- **PD-05 (NEW) — the text call takes whole-string values, as the GUI does.** The grounds spans every token up to the first known format or flag (`CallMath.groundsTokenCount`; legacy exception: a first token that is itself a format name keeps the single-token grammar), and a `--book` value spans every token up to the next flag or format token, so a multi-word company name resolves by `byName` exactly as typed. `--book` completion continues a multi-word company name word by word (`NameTokens.continuation`) once the first word is committed. Named ambiguity, accepted: a grounds name containing a format word past its first token is unrepresentable in the positional text grammar — the GUI remains its road. (Console `--faction` keeps the single-token pattern; console has no GUI leg.)
- **PD-06 (RESIDUAL, standing display-cap note) — no GUI list silently truncates.** Upcoming, Bracket, Champions, Renown's ranked list, My Stakes, Results and per-card Results each stopped at slot 44 (36 for the headered panels) with no disclosure, while every text twin printed the full collection. All seven now paginate on the Book panel's established pattern (per-view page state, arrows at 46/52 with the page count in lore, page reset on navigation); every entry is reachable by paging. The Renown panel keeps its searched focus record across pages.
- **PD-07 (NEW) — help surfaces tell the whole truth.** The plugin.yml usage line names `champions`, `leaderboard` and `ledger` (it already named `info`), and the arg-1 completer offers the `view`/`detail` aliases the parser accepts alongside `info`. The `/tournament help` subcommand was already complete and is unchanged.

**Tests:** `EntryMathTest` gains `championMustBelongToTheEnteringFaction` (the PD-03 rule incl. the null-citizenship refusal); `CallMathTest` gains the two `groundsTokenCount` pins (PD-05); new `NameTokensTest` (5 tests) pins the PD-04 convention — encode/alternate, the literal-underscore non-rewrite, word-by-word continuation for spaced typing, and the encoded token ending continuation. The Bukkit-bound wiring (hub pagination/rendering, completer positions, manager hook composition) follows the established patterns of the surfaces it extends, as in prior passes. Suite: 74/74 both variants (was 66).

## FULL-AUDIT FIX WAVE (1.0.6, full interface-parity audit 2026-11-29)

**Audit traceability:** the 2026-11-29 FULL interface-parity audit (~/workspace/parity-fullaudit-20261129.md; per-plugin evidence in ~/workspace/parity-fullaudit-parts/tournaments.md) inventoried 34 surfaces: 27 parity-clean, 8 violations (2 LARGE, 6 SMALL). Tyler ruled B: fix all of them. This pass closes all eight. Build + stage only; no §T15 number changed — two legs restored, one unsettleable pool closed at execution, one index added, one money disclosure completed, one console grammar widened, two readouts/completions completed.

**What changed:**

- **FA-T1 (LARGE) — text outright bets resolve the team faction key.** The text parser resolved an outright target by entrant name/personKey only and errored before the manager — even when the target WAS the faction key a team-melee outright pool settles on, and even though completion offered that key. The resolution now lives in exactly one place, the pure `EntryMath.resolveOutrightTarget` (name case-insensitively or exact personKey → the entrant's key; a reference equal to some entrant's faction id → itself, the TEAM key; else null), and BOTH legs walk it: the text parser (which previously refused) and the GUI chat input (whose inline copy is deleted). The manager's own `isTeamKey` acceptance is unchanged — the parser now reaches it, as the GUI always did.
- **FA-T2 (LARGE) — GUI self-withdraw in every tournament state.** The Detail card rendered the Withdraw button only while the card was UPCOMING; in READY / IN_PROGRESS / SUSPENDED the format row was a plain status item, stranding a GUI player whose text counterpart could withdraw freely. The button now renders whenever the viewer's entry is ENTERED or WAITLISTED, in any state; the manager's `withdraw` — which judges only the entry's status — governs, so pre-draw withdrawal refunds and post-draw withdrawal is the designed FORFEIT, exactly as text. The lore keys off `drawnFormats`, the manager's own criterion. (The champion-withdraw button on the same panel was never state-gated; the asymmetry was never a rule.)
- **FA-T3 — the grand-melee bout pool is closed on every leg.** The FIELD bout (bKey blank) could be staked by text into a pool no settlement path ever pays (grand melee settles only its outright pool; bout stakes were refundable only on cancellation). New pure rule `BookMath.boutPoolBettable` (PENDING + a named second fighter) now backs all four surfaces: the manager's `placeBet` refuses at execution with the reason named, the text parser refuses the same way, the bet completer no longer offers the FIELD bout's id, and the GUI Book's existing filter reads the shared rule instead of its inline copy.
- **FA-T4 — past cards are enumerable by text.** New `/tournament past`: every COMPLETED or CANCELLED card (id, host, grounds, event day, state, book handle, with a pointer to `results <id>`) — the GUI Results panel's index set, which no text list enumerated. NAMED CHOICE: a new verb `past`, not a `results` overload — `results` keeps its per-card meaning on both legs. In help, the arg-1 completer, and the plugin.yml usage line.
- **FA-T5 — the §T12 prize premium is disclosed on the text leg, before and after.** The manager debited seed + premium in one withdrawal while text named only the seed. The sum now has one home, `CallMath.escrowTotal`, read by the manager's debit, the GUI confirm's lore (unchanged number), the text leg's new PRE-COMMIT disclosure (printed before the manager is invoked, the V9 enter pattern: seed × formats + premium × prize formats = total), and the manager's post-call message, which now states the total escrow and its premium breakdown.
- **FA-T6 — console `--faction` takes the whole name.** The Director call consumed one token after `--faction`; completion offered full faction names, which arrive as several tokens, so any multi-word faction was unparseable by console. The flag now consumes every token up to the next flag or format token — the `--book` whole-string pattern (PD-05), applied to the one flag PD-05 left single-token.
- **FA-T7 — the GUI renown card prints titles won.** The focus card's lore gains the titles-WON counter the text record prints ("Titles won: N") alongside the held-titles list — a counter and a list, which diverge in fact once a title is stripped from a former holder; the ranked rows already carried the count, the record card now does too.
- **FA-T8 — bet completion offers fighter keys on the bout scope.** The arg-4 completer for a named bout offered only the fighters' NAMES; the parser accepts name OR key (aKey/bKey, including `npc:` citizen ids) and the format scope already offered both. Keys now complete on the bout scope too.

**Tests:** `BookMathTest` gains `boutPoolNeedsTwoFightersAndAPendingBout` (FA-T3); `EntryMathTest` gains `outrightTargetResolvesNameKeyAndTeamKey` (FA-T1: name, key, team key, miss, blank, empty field); `CallMathTest` gains `escrowTotalIsSeedPlusPremium` (FA-T5). The Bukkit-bound wiring (Detail rendering, completer positions, chat-input resolution) follows the established patterns of the surfaces it extends, as in prior passes. Suite: 77/77 both variants (was 74).

## RE-AUDIT 2 TAIL FIX (1.0.7, 2026-11-29)

**Traceability:** the re-audit of the 1.0.6 fix wave (~/workspace/parity-reaudit2-20261129.md; per-plugin evidence in ~/workspace/parity-reaudit2-parts/tournaments.md) confirmed all eight full-audit findings closed and raised one NEW SMALL observation, NEW-1. Tyler ruled (A): fix the tail, then ship. This pass closes NEW-1. Build + stage only; no §T15 number changed; no behaviour changed.

**What changed:**

- **NEW-1 — the GUI call-confirm total now reads the shared sum.** The 1.0.6 entry above lists the GUI confirm's lore among the surfaces reading `CallMath.escrowTotal`; in fact the hub computed the total inline (`seed × max(1, formats) + (prizeAll ? premium × max(1, formats) : 0)`), a second home for the arithmetic. It was numerically identical to the shared sum — but the day the wizard gains per-format prize selection, a disclosed total and a debited total computed in two places can silently diverge. `TournamentHub.openCall` now calls `CallMath.escrowTotal` directly, with the wizard's inputs mapped onto the sum's own terms, and the inline arithmetic is deleted. The manager's debit and the text leg's disclosure are untouched.

**Why the displayed number is byte-identical in every wizard state:** the equivalence rests on two facts about the states the wizard can actually produce, both verified in code. (1) *The prize flag is all-or-nothing:* the draft carries a single `prizeAll` boolean and the confirm handler passes `prize = prizeAll ? formats : none` to the manager, so the prize-format count at the call is the format count or zero — never anything between — and the hub passes exactly that (`prizeAll ? callFormats : 0`). (2) *The format count the wizard quotes is floored at one:* the draft's format set starts empty and formats toggle freely, so an unpicked draft is a renderable state whose confirm lore has always quoted a one-format card (`max(1, …)`); the hub keeps that floor as the count it passes in (`callFormats = max(1, formats.size())`), so the empty draft quotes exactly what it quoted before — the call itself still refuses an empty card at execution. With those two inputs, `escrowTotal(seed, callFormats, premium, prizeAll ? callFormats : 0)` expands to precisely the deleted inline expression for every seed, premium, format count ≥ 0, and flag value; for every committable state (≥ 1 format) it also equals the manager's debit term for term (the manager passes premium 0 with an empty prize set where the hub passes premium × 0 — the same product).

**Tests:** no new pin. The hub's computation is a Bukkit inventory render and is not unit-reachable; the shared sum it now reads is already pinned by `CallMathTest.escrowTotalIsSeedPlusPremium` (FA-T5), including the all-prize case (prize count == format count) the wizard produces. Suite: 77/77 both variants, unchanged.

## GUI-FLOW FIX WAVE (1.0.8, GUI-flow audit 2026-11-29)

**Audit traceability:** the 2026-11-29 GUI-flow audit (~/workspace/gui-flow-audit-20261129.md; per-plugin evidence in ~/workspace/gui-flow-parts/tournaments.md) walked all 13 of this plugin's screens and raised 2 LARGE + 9 SMALL flow findings — not parity violations (the legs agree) but places where a player walking the menus gets lost, stranded, or misled. Tyler ruled B: fix all of them. This pass closes all eleven. Build + stage only; no §T15 number changed.

**What changed:**

- **L1 — a refused Call no longer destroys the wizard draft.** `callconfirm` ran `callDrafts.remove(...)` and opened Upcoming unconditionally, on success and on every foreseeable refusal alike (seed below the minimum, treasury short of the escrow, concurrent-per-faction, the grand-melee tier refusal). The outcome is now read off the board through the pure rule `CallMath.callLanded` (the manager returns a status line either way, so the board's size is the fact): on success the draft is spent and the board shows, exactly as before; on refusal the draft survives untouched, the manager's reason is attached, and the player lands back in the wizard to fix the one thing. The seed step also judges where it is typed now: `CallMath.seedAcceptable` (finite, at or above the configured minimum the prompt itself states) — a bad seed keeps the draft's old value instead of riding to a confirm refusal. The manager re-checks at the call, as it always has.
- **L2 — the wizard's grand-melee toggle is gated, with the reason printed. NAMED CHOICE: gate, don't remove, don't leave live.** The wizard renders all five formats as equal toggles but calls at grounds tier 1 (the text leg hardcodes tier 1 as well), and the manager refuses grand-melee at tier 1 whenever its cap exceeds 16 — the shipped cap is 32, so any GUI card containing grand-melee could only fail at confirm, and per old L1 the failure ate the draft. The §T2 predicate now lives in exactly one place, `CallMath.grandMeleeAllowed(tier, cap)` — the manager's execution refusal reads it too — and the wizard reads it at render and at toggle: while the call would refuse, the format renders as a BARRIER naming the reason (full-size cap, tier-2 grounds, the wizard's tier 1, and the cap value that would light the toggle up). A draft that already holds grand-melee from an earlier configuration keeps it, flagged in lore; toggling it off always works, and the confirm refusal (now draft-preserving, per L1) is the backstop. The toggle lights up by itself the moment the configured cap makes the call viable.
- **S1 — Back returns to the parent screen.** `begin()` gains a back-target parameter: Detail's children (Bracket, Book, TResults, Manage) return to the card; Stakes/Ledger return to the Book or the hub, whichever opened them; Detail returns to the list it was opened from (Upcoming or Results — a fresh list click re-parents it, back-navigation into Detail does not). The hub renders no Back button: it is the root, and its old one merely reopened itself.
- **S2 — chat prompts gain a cancel word, an expiry, and a quit sweep.** Every prompt (champion entry/withdrawal, bout bet, outright bet, renown search, seed, grounds, bar, invite) now arms through one helper that stamps the arming instant, and every prompt message prints the way out. The pure rules are `PromptMath.isCancel` / `PromptMath.expired`: typing "cancel" (any case) is consumed as a cancellation and returns the player to the panel the prompt came from; after 60 seconds the capture lapses and the next message goes out as ordinary chat, unconsumed; a `PlayerQuitEvent` sweep clears armed prompts (and two-click arms), so nothing armed survives a relog.
- **S3 — the betting loop reopens the Book.** After a bout bet or an outright bet — success, refusal, or a mistyped amount — the Book panel reopens on the bet's own card, as champion entry already returned to Detail and bar/invite to Manage. The bout bet also resolves its card from the bout itself rather than the last selected tournament.
- **S4 — Forfeit takes Cancel's two-click arm.** The Manage panel's most destructive act fired on a single click, one slot from the two-click cancel. It now arms and confirms on the same pattern, with the armed state and the irreversibility printed. Enter/Withdraw stay single-click BY DESIGN: their full terms (fee, pre-draw refund / post-draw forfeit) are disclosed in the button lore, and withdrawal is the designed undo for entry.
- **S5 — My Stakes and the Public Ledger get hub doors.** Both panels are global in content; they hung only off one card's Book (slots 47/48, which still work). The hub now carries both doors directly.
- **S6 — the Call gate is signposted.** Non-leaders previously got no door, no greyed button, and no hint. The hub now renders the Call slot greyed for them, naming the gate: factionless players are told a host is a faction; members are told only their leader can call.
- **S7 — the purse rides the Detail header.** The commitment screen now prints "Purse so far" — the same sum the Upcoming card prints (seed × formats + escrowed fees) — where entry fees are actually committed.
- **S8 — Bracket bouts click through to the Book.** A bettable bout (the shared `BookMath.boutPoolBettable` rule) is now a door: clicking lands in the Book on the page holding that bout, computed in the Book's own list order and paging. Decided and live bouts have no pool and stay display-only.
- **S9 — arms and drafts expire, and say so.** A cancel/forfeit arm lives for 30 seconds (`PromptMath.expired` against the arming stamp): a stale arm neither renders as armed nor fires — the two-click protection can no longer collapse to one click in a later sitting. An untouched Call draft expires after 15 minutes; a live draft with content is announced at the hub door ("restored") and the wizard carries a Discard button that drops it deliberately.

**Tests:** `CallMathTest` gains `grandMeleeNeedsTierTwoGroundsOnlyAtFullSize` (L2: the tier/cap truth table), `callLandedOnlyWhenTheBoardGainsACard` (L1: the hub's success test) and `seedMustBeFiniteAndAtLeastTheMinimum` (L1: NaN/Infinity/below-minimum refused); new `PromptMathTest` pins `cancelWordIsTrimmedAndCaseInsensitive` and `promptExpiresOnlyAfterTheTimeout` (S2/S9). The Bukkit-bound wiring (renders, click dispatch, chat handling) follows the established patterns of the surfaces it extends, as in prior passes. Suite: 82/82 both variants (was 77).

## GUI-FLOW TAIL FIX (1.0.9, re-audit of the 1.0.8 wave 2026-11-29)

**Audit traceability:** the fresh re-audit of the shipped 1.0.8 code (~/workspace/gui-flow-reaudit-20261129.md; per-plugin evidence in ~/workspace/gui-flow-reaudit-parts/tournaments.md) closed all 11 original findings and raised 2 NEW SMALLs on the wave's own surfaces. Tyler ruled (A): fix the tail, then ship. This pass closes both. No §T15 number changed.

**What changed:**

- **NEW-1 — the Renown search is no longer a dead click before any Detail has been opened.** `TournamentHub.handle` runs its no-selection guard before the `renownprompt` branch, and the Renown panel is reachable straight from the hub with `selectedTournament` empty — so the search click was silently swallowed until the player had opened some card's Detail once in the session. The exemption now lives in one pure rule, `PromptMath.needsNoSelection(action)`: the renown search reads a global record and needs no card, so the guard lets its click through to arm the prompt; every other prompt-arming click acts on a card and keeps the guard exactly as before. **NAMED CHOICE: exempt the one selection-free prompt by name in the shared rule, rather than moving the guard below the prompt branches** — the guard still runs before every branch that dereferences the selection, and the exemption list is the pinned, greppable record of which prompts are selection-free.
- **NEW-2 — chat-input failure branches return to their panel.** The 1.0.8 wave made the cancel path and the success paths round-trip (S2/S3), but a set of `handleInput` failure branches sent a message and left the player panel-less. They now reopen the panel the prompt came from, on the same footing as `reopenAfterPrompt`: a renown search with no matching record returns to the Renown panel; champion entry/withdrawal refusals (the leader/officer re-check, a short input, and the no-faction case when a card exists) return to Detail, where the neighbouring branches already landed; bar/invite refusals (the host-leader re-check, an unknown faction name) return to Manage. No state or money was at stake in any of these branches; they were one-message dead ends in flows the same build otherwise made round-trip.

**Tests:** `PromptMathTest` gains `renownSearchArmsWithoutASelection` (NEW-1: `renownprompt` is the one selection-free prompt; champion/bet/nav actions, empty and null all keep the guard). The NEW-2 wiring is Bukkit-bound panel handling and follows the established reopen patterns of the surfaces it extends, as in prior passes. Suite: 83/83 both variants (was 82).

## FLOWTRAIN AUDIT FIXES (1.0.10, full audit of the shipped 1.0.9 code 2026-11-29)

**Audit traceability:** the post-ship full audit of the flow train (~/workspace/flowtrain-audit-20261129.md; per-plugin evidence in ~/workspace/flowtrain-audit-parts/tournaments.md) re-verified all 13 prior findings CLOSED on the shipped code and raised 4 NEW SMALLs, all at the text leg's edge — the GUI wave's confirm/expiry discipline had never been mirrored into `TournamentCommand`'s own arm state or its completer. Tyler ruled: fix all 40 findings suite-wide. This pass closes the four. Build + stage only; no §T15 number changed.

**What changed:**

- **NEW-A — text `forfeit` takes the two-invocation arm, and the arm discloses which act it will be.** `forfeit` fired `hostForfeit` on a single invocation; worse, before the first bout `hostForfeit` delegates to `cancel(t, false, "")`, so one typed command performed the full-refund cancellation the same leg's `cancel` deliberately makes two-step. Text forfeit now arms like text cancel: the first invocation arms and discloses, the second inside the window executes. The disclosure names the act for the card's actual state — pre-bout it states that forfeiting CANCELS the card outright, with the refund math (seed back = per-format seed × formats + §T12 premium × prize formats, the manager's own cancel sum, now read by the command through one helper) plus every fee to its entrant and every stake to its bettor; post-bout it states the suspension (§T7): completed placements pay out on the escrowed purse, the rest stays escrowed pending resume, the seed does not come back.
- **NEW-B — the text arms are timestamped, expire, and clear on quit.** The 1.0.3 cancel arm was a bare `Map<UUID, String>` — no timestamp, no expiry, no quit sweep — so an arm set in one sitting fired on a single invocation in a later one (the S9 defect, surviving on the text leg). Both text arms (cancel, forfeit) are now `ArmMath.Arm` values — tournament id + arming instant — confirmed through the one pure rule `ArmMath.fresh`, which judges the window (30 s, the hub's own ARM_TIMEOUT_MS) through `PromptMath.expired`, so the stack keeps one expiry rule. A stale arm never fires: the next invocation re-arms and re-discloses. `TournamentCommand` now also listens for `PlayerQuitEvent` and clears both arm maps, as the hub has since 1.0.8. The cancel arm's disclosure now states the 30-second window it lives in.
- **NEW-C — the two silent consumed-input branches speak.** In `TournamentHub.handleInput`: champion input with the tournament present but the player factionless at input time (e.g. they left their faction while the prompt was armed) reopened Detail with no word about why nothing was entered — it now refuses in chat ("You are not in a faction — champions are entered/withdrawn by their faction (§T4)"), and the tournament-gone case names itself too; bout-bet input whose bout no longer resolves parsed the stake and swallowed it — it now answers "That bout is gone — no stake was placed." Every consumed line answers, as NEW-2 (1.0.9) established for the neighbouring branches.
- **NEW-D — bar/invite completion continues multi-word faction names.** The parser joins every token after the tournament id into the faction name, but completion offered names only at the first token position. Past it, completion now offers the `NameTokens.continuation` next word of every faction the committed words continue — the same treatment the champion completer (and the call completer's --book value) already uses — so a two-word faction name completes word by word to exactly what the act accepts.

**Tests:** new `ArmMathTest` pins `freshArmConfirmsWithinTheWindow` (including the boundary: still fresh at exactly the timeout, per `PromptMath.expired`'s more-than rule), `staleArmNeverConfirms` (one millisecond past, and an hour past — the NEW-B fresh-sitting case), and `armNamesItsTournament` (an arm never confirms another card; nulls refuse). The NEW-C/NEW-D wiring is Bukkit-bound (chat handling, tab completion) and follows the established patterns of the surfaces it extends, as in prior passes. Suite: 86/86 both variants (was 83).

## CODE-QUALITY PASS (1.0.11, Tyler's optimize/legibility order 2026-11-29)

**Traceability:** behaviour-preserving only — no §T15 number moved, no semantics changed, no surface changed. Commands, permissions, config keys and persisted data keys are frozen. The pass measured the four hot paths named in the order (bout resolution, betting/escrow accounting, renown reads, hub rendering) and changed only what measurement or duplication condemned; the rest is recorded as left alone, with reasons, in the builder's report. `ARCHITECTURE.md` now sits at the repo root: entry points, the manager map, the seams, and where state lives.

**What changed:**

- **Single-person renown reads no longer scan the board.** `TournamentsManager.renownOf` fetched one record through `renown().of(...)` — a fresh directory scan that YAML-parses EVERY person file in the shared store on every call. It now delegates to `RenownStore.loadPerson`, the one-file load-fresh read the write path has used since 1.0.2. Measured on this machine with 200 person files (the store only grows): 193.1 ms per read before, 2.8 ms after — ~70x, and the gap widens linearly with the record count. Callers that benefit: the hub's Renown panel (which paid the scan twice per open — once for the viewer's record, once for the board; now once, for the board it genuinely renders), the text leg's self-renown, and the public `renownPoints`/`renownTitle` API other plugins read. Board reads (ranked tables, name search) keep the scan — they need the board. The load-fresh rule itself (R32/HIGH-6) is untouched: `loadPerson` triggers the same legacy import and reads the same file `savePerson` writes.
- **A dead renown read in `withdraw` is gone.** The post-draw branch assigned `RenownRec rr = renownOf(personKey);` and never read `rr` (the forfeit increment goes through `updateRenown`, which loads the record itself). Grep proof: the assignment was the only occurrence of the name in the file. The wasted read — a full board scan before this pass — is deleted with it.
- **The escrowed-fees sum has one home.** "Fees still escrowed on this card" was re-derived inline at three sites (the hub's Upcoming card, the hub's Detail header, the text upcoming list) as the same stream filter + sum. It is now `TournamentsData.escrowedFees(tournamentId)`, summed in the same entrant order, and all three sites call it. The look-alikes were deliberately NOT merged: `completeFormat`'s loop marks stakes SETTLED while summing (a mutation, §T7 settlement), and `refundFee`'s is a single-record state check — different concepts that happen to mention ESCROWED.
- **The money formatter has one home.** `money()` — the identical `String.format(Locale.US, "%.0f", v)` body — existed in three copies (manager, hub, command). The hub's and command's private copies are deleted; their 32 call sites now name the one concept once: `TournamentsManager.money`.
- **Dead code removed, grep-proven.** `TournamentsData.entrantById` — zero callers in main or test sources across both trees (the definition was the only hit). `RenownStore.save(RenownData)` — the whole-board save "kept for compatibility" since 1.0.2; zero callers anywhere (per-person `savePerson` has been the only write path since the HIGH-6 fix), and no sibling plugin references `RenownStore` at all. Both deleted.

**Left alone, deliberately:** the manager stays one class (its sections share one data model and the HIGH-5/CRIT-2 ordering law; single-act-home is the suite pattern the audits established). `RenownData.ofOrCreate` stays — test-only today, but it is the renown model's record-creation accessor and the codec tests pin the codec through it; deleting it would edit tests for no runtime gain. Bout resolution and pool settlement were measured and left: both are single passes over the bout's own records with no repeated scans — the waste in this plugin was in renown reads and duplicated concepts, not in the fight or the book.

**Tests:** none added, removed, or edited — every removal is grep-proven caller-free (tests included), and every change is behaviour-identical by construction (same file read, same sum order, same format string). Suite: 86/86 both variants (unchanged).
