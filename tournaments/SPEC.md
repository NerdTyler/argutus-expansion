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
