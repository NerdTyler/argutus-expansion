# ArgutusBlockades — SPEC (design of record, 2026-11-27)

**Status: DESIGN — approved by Tyler 2026-11-27 ("Yes for all" on
the second-shelf list). NO CODE in this document's wave.** This is a
standalone spec for ONE war action, deliberately small. There is
**no new plugin**: blockade state lives in ArgutusFactions (it is
war state and dies with the war), ship/port/effectiveness data is
supplied by ArgutusNPCs through the house hook pattern, the bite
lands in ArgutusCrown through ONE additive exhaustion term, and
caught runners land in ArgutusJustice through its existing
smuggling article. Every number in this document is a **DESIGN
DEFAULT awaiting Tyler's ruling / the closing balance audit** —
none is Tyler-locked, and all of them live in config.

Companion reading (cited, never duplicated): NPCs SPEC §28.6
(ports & ships), §24.5 (caravans), §24.6 (transport network),
§28.5 (crime & smuggling), §13.1 (grievance flags), §25.7
(Director NEVER list); Companies SPEC §17.9 (route control and
the international-incident rule), §6 (contracts); Factions SPEC
Diplomacy & war, the Military Addendum (muster, dispatched
operations, command presence) and the war-goals/settlement
machinery; Crown SPEC §C3 (war exhaustion); Justice SPEC §J2
(smuggling article), §J3 (evidence).

---

## B1. The one action

A **blockade** is a commitment made inside a DECLARED war: a
faction stations armed ships off an enemy port and strangles its
sea trade until the fleet is beaten, bought off, recalled, or the
war ends. That is the whole system. There are no ship entities,
no sailing minigame, no new map layer, no new currency, no new
panel hub — a blockade is a war-party commitment whose battlefield
is a port's capacity number.

**Refinement of record.** NPCs §28.6 already carries the sentence
"war blockades close enemy sea routes grievance-free." This spec
is the system that sentence was holding a place for, and it
refines the sentence in exactly one place: closing the
**belligerent's** sea routes is grievance-free (it is an act of
the declared war, §B9), but a blockade also chokes **neutral**
traffic through the same port, and neutral harm is NOT
grievance-free — it accrues grievances against the blockader
(§B9). The §28.6 sentence stands for the enemy; §B9 governs
everyone else.

**What a blockade is not.** It is not a siege of land claims (no
claim interaction at all), not an occupation (Crown §C8 untouched),
not a route seizure (Companies §17.9 is a legal case system; a
blockade is a wartime act that needs no case and files none), and
not a peacetime tool — outside a declared war the action does not
exist (§B2).

## B2. The gate — geography is the whole prerequisite list

A blockade commitment is valid only when ALL of the following
hold. Each failed condition is an honest, specific denial in both
surfaces (GUI grey-out with the reason shown; command error with
the same text) — never a silent no-op.

1. **Declared war.** `FactionsHook.atWarBetween(blockader,
   portOwner)` is true. Relations are pairwise: in a coalition
   war (Crown §C5), each blockader needs its OWN declared war
   with the port's owner.
2. **The target has a port.** The target faction holds at least
   one port asset (NPCs §28.6 PORT template / port record,
   including a Grand Harbor, §30.4 — a Grand Harbor is a port
   with a bigger capacity number, not a different kind of
   target). **A landlocked faction cannot be blockaded.** The
   action simply does not exist against it, the way you cannot
   besiege a navy that isn't there.
3. **The blockader has a fleet.** At least
   `blockade.min-ships` (DESIGN DEFAULT 1) commissioned armed
   ships (NPCs §28.6 ship assets, `ShipMath.shipBill` tiers 1–3)
   berthed at the blockader's own ports, not already committed
   to trade or another blockade. **A faction with no port
   strength cannot blockade** — no ships, no blockade, full stop.
4. **Crews.** Each committed ship needs enlisted citizen crew
   (DESIGN DEFAULTS by tier: 4 / 8 / 14) drawn from the
   blockader's standing soldiers (Factions Military Addendum —
   the ladder, standing caps and payroll are cited, not
   restated). Crew are soldiers on a posting: they draw military
   wages through `MilitaryMath.dailyPay` exactly as garrison
   troops do. Players are never crew and never required (§B10).
5. **Same sea.** Blockader's port and target port are connected
   on the sea-route graph (NPCs §28.6 `town.routes`, mode SHIP).
   A fleet cannot blockade across a landmass the route graph
   doesn't sail around.

**One blockade per port per war.** A port is blockaded or it is
not; a second belligerent's fleet against the same port in a
different pairwise war is a separate commitment, and the choke
takes the STRONGER single effectiveness (§B4), never a sum —
two sieges of one harbor don't multiply, the harbor is simply
closed to the worse degree.

**Coalition pooling (R69, Tyler 2026-11-27: "Pooling is
allowed").** The exception to separateness is the COALITION
(Crown §C5): allies fighting the SAME war against the port's
owner may commit their fleets into ONE pooled commitment
against that port. A pooled commitment sums every contributing
ally's armed ships into the single `ShipMath.
blockadeEffectiveness` input (§B4) — ten allied hulls choke as
ten hulls, not as the strongest squadron among them — and the
port's posted guards answer the pooled count. The rules of the
pool: ONE commitment record, opened by one ally (the pool's
issuing authority, who holds operational command of the pooled
fleet for §B3.3's conduct purposes); each ally contributes
whole ships with their own crews, and UPKEEP splits by hull
(each ally funds its own ships' §B5 bill — a partner who stops
paying watches its own hulls decay and sail home under §B8.5's
ladder, shrinking the pool, never sinking it); COMMAND
RESPONSIBILITY stays personal per hull — an atrocity by an
ally's crew ledgers to THAT ally as commander of its own
squadron (the pool shares a harbor, not a conscience), while
the commitment's war-level decisions (recall of the pool,
buy-off acceptance for the pool) belong to the issuing
authority, with any ally free to withdraw its own hulls at
will (§B8.3 recall, applied per-contributor). Pooling never
crosses wars: hulls from a DIFFERENT pairwise war against the
same port remain a separate commitment under the stronger-of
rule above. Hired hulls (§29.11 BLOCKADE SERVICE, §B10) join a
pool as their HIRER's contribution.

## B3. Committing — one decision, then the daily cycle owns it

The commitment flow (leader or an officer holding command rank,
per the muster rules — the same authority that may muster a war
party):

1. Pick the war (must satisfy §B2.1), pick the enemy port (must
   satisfy §B2.2), pick the ships from the faction's berthed
   armed fleet (must satisfy §B2.3–2.4) — its own hulls, plus
   any hulls under a §29.11 BLOCKADE SERVICE contract, which
   commit as the hirer's contribution (§B10).
2. The confirm screen shows the whole bill BEFORE anyone
   confirms: ships and crews committed, transit time (§B3.1),
   daily upkeep (§B5), projected effectiveness band against the
   port's CURRENT posted guards (exact for the committer — he
   can see the harbor he's sailing to; the number re-computes
   daily as guards change), and the projected choke on the
   port's capacity. No commitment is ever a surprise invoice.
3. On confirm, the record persists and the fleet enters TRANSIT.

**B3.1 Transit.** Ships relocate along the sea-route graph:
`blockade.transit-days-per-hop` (DESIGN DEFAULT 1) per route
hop between home port and target. In transit a ship carries no
trade, counts toward no effectiveness, and cannot be recalled
instantly (recall during transit turns it home with the same
transit back). Arrival is processed on the daily cycle; the
blockade becomes ACTIVE the cycle the last committed ship
arrives. A commitment whose war ends mid-transit dissolves —
ships sail home, no upkeep owed beyond days actually sailed
(upkeep accrues from commitment day, §B5).

**B3.2 The record.** A blockade is a child of the war:

```
BlockadeRecord (persisted with WarData in factions.yml)
  warId            the declared war it belongs to
  blockader        faction UUID
  targetFaction    faction UUID (the port's owner)
  targetPortId     NPCs port record id
  ships[]          { shipId, tier } — NPCs ship asset ids
  crews            total enlisted citizens committed
  committedDay     day index of the order
  state            TRANSIT / ACTIVE / DECAYING (§B5)
  upkeepPaidDays   settled through the daily cycle
```

When the WarData goes, every BlockadeRecord under it goes
(§B8.2). There is no orphaned blockade state anywhere else;
NPCs keeps its ship assets and merely reports them committed,
Crown keeps nothing, Justice keeps only its cases.

**B3.3 Conduct.** Fleet crews are soldiers under orders: the
commitment is issued under the muster system's command
responsibility — the issuing authority (and faction) owns the
fleet's conduct exactly as for a dispatched party (Factions
Military Addendum, cited). Interception violence against runner
crews ledgers under the existing rules — citizens killed are
citizens killed, atrocity/Dread machinery (§13.1/§13.2) reads
the events as it reads any war event; a blockade grants no
atrocity exemption beyond what declared war already grants.

## B4. The choke — what an ACTIVE blockade does each day

Effectiveness is **not computed here**. It is NPCs'
`ShipMath.blockadeEffectiveness(armedShips, portGuards)` —
shipped, tested, cited verbatim:

- coverage = 1 − 0.6^(armed ships) (diminishing per ship),
- guard relief: −4% per posted port guard, up to 10 guards,
- result floored at 0, capped at **0.95**; zero ships = 0.

`portGuards` = soldiers on garrison posting at the port's claim
(the Military Addendum's real-postings rule — the same count the
war GUI's expected-defenders reads; mercenary garrison contracts
posted at the port count in full — **R71, Tyler 2026-11-27:
posted strength is posted strength, whoever pays it**). This
spec's only arithmetic
is applying E to the port:

- **Capacity choke.** The port's effective capacity for
  sea-route purposes = capacity × (1 − E), where capacity is
  the number NPCs §28.6 ports and §30.4 Grand Harbor define and
  §24.5 caravans consume. At E = 0.66 the harbor works at a
  third of itself; at the 0.95 cap it is a harbor in name only.
- **What consumes the choked capacity:** caravan-by-sea
  departures and arrivals (§24.5), NPC trade sailings (§28.6),
  migration by sea (§28.6/§22). Sailings beyond the day's
  effective capacity **do not sail** — cargo waits in the
  warehouse; nothing is deleted, nothing teleports.
- **Rerouting.** A sailing whose destination (or origin) port
  is blockaded may reroute to another port of the same owner
  if one is reachable on the route graph, at the transport
  network's normal cost/danger for the longer path (NPCs
  §24.6 math, cited). Rerouting is the transport layer's
  decision under its existing rules — this spec only changes
  the capacity input it reads. If no alternate port exists,
  the sailing waits.
- **Income loss is real, not scripted.** Port fees (§28.6 —
  tolls via `TransportMath.toll`, Mode.SHIP), toll shares and
  trade income the port would have earned simply don't arrive,
  because the sailings didn't happen. No debit is ever posted
  to the blockaded faction; a blockade starves by absence.
- **What does NOT change:** land routes and their tolls, the
  port's land-side functions, port fees on the traffic that
  DOES get through (rates are the owner's, unchanged), the
  port's buildings, and the blockaded faction's own ships in
  port (they may sail out under the choke like any sailing —
  or sortie, §B8.1).

## B5. The bill — a blockade is a siege you fund

- **Upkeep.** Per committed ship per day, from the blockader's
  faction treasury, drawn on the daily cycle:
  `blockade.upkeep-per-ship-per-day` by tier (DESIGN DEFAULTS
  10 / 22 / 40). This is stores, maintenance and wear — the
  SHIP row of the transport ladder already prices maintenance
  at 1.5× (§28.6); crew WAGES are separate and already flow
  through military payroll (`MilitaryMath.dailyPay`, cited —
  soldiers are paid even when idle; a blockade crew is a
  posting, not a new payroll).
- **Opportunity cost.** A committed ship carries no caravans
  and earns no port fees for its owner for the duration. The
  confirm screen (§B3) shows the committed hulls by name so
  the trade is explicit: these ships strangle, they do not
  earn.
- **Insolvency — honest collapse, never credit.** If the
  treasury cannot meet a day's upkeep, the blockade enters
  DECAYING: effectiveness is computed with one fewer ship
  each unpaid day (the hungriest hulls sail home first —
  largest tier first), and when no funded ships remain the
  blockade LIFTS automatically (§B8.5) with a gazette line.
  This mirrors the stack's standing invariants — the unpaid
  mercenary band departs (NPCs §29.2), unpaid soldiers accrue
  arrears and stop being yours (Military Addendum) — a
  blockade never fights on credit and never posts a negative
  treasury.

## B6. The bite — one additive term in Crown's exhaustion

A blockaded faction's suffering must land in the ledgers that
already exist. The treasury side lands by absence (§B4). The
morale side lands in Crown §C3 war exhaustion — as a PROPOSED
ADDITIVE TERM, in the exact pattern Crown itself used when
espionage narrowed its fog (an optional input that defaults to
"as before" when absent):

**Proposed Crown change (for the Crown build, not this spec's
code):** `ExhaustionMath.accrue` gains a trailing parameter
`blockadePressure` (default 0 at every existing call site;
existing tests untouched), and Crown's config gains:

```
exhaustion:
  blockade-per-day: 0.8   # §B6 (ArgutusBlockades): × blockaded
                          # trade share × effectiveness, per day
```

Daily, for each blockaded faction at war, Crown pulls a single
number from Factions' manager surface (house hook style, cf.
the `espionageFogWidth` contract):

```
blockadePressureOf(faction) -> double   // 0..1, -1 = no data
pressure = seaTradeShare × E
```

where **seaTradeShare** = the share of the faction's active
trade routes (by route count over the trailing
`blockade.share-window-days`, DESIGN DEFAULT 7) that are sea
routes through its currently blockaded ports, and **E** = the
strongest active blockade effectiveness against it (§B2) —
for a pooled coalition commitment (§B2, R69), E is computed
from the POOLED ship count; across separate commitments the
stronger-of rule still governs. A
faction with no sea trade has share 0 and feels nothing; a
pure island port-city feels the whole term.

**Worked example (the math, on the table).** Island faction,
seaTradeShare 1.0, blockaded by 3 armed ships against 4 posted
port guards: coverage = 1 − 0.6³ = 0.784; guard relief =
1 − 0.04×4 = 0.84; E ≈ 0.66. Blockade term = 0.8 × 1.0 × 0.66
≈ **+0.53/day**, on top of the war's base 1.2/day (Crown
config `exhaustion.base-per-war-day`) — the blockade raises
that faction's exhaustion clock by ~44% before any casualty,
occupation or score-deficit term. Choke side: the port works
at 34% capacity. Meaningful, not decisive: a blockade is
pressure, not a win button — winning still takes the war.

No other Crown ledger is touched. Legitimacy moves only if the
war's outcome moves it, through §C4's existing event ledger —
a blockade is not a legitimacy event in either direction.

## B7. Running the blockade — smugglers

A closed harbor creates its own criminals. Blockade-running is
specced as a consumer of the EXISTING crime machinery — NPCs
§28.5 `CrimeMath` and the black market — with Justice §J2's
**smuggling** article as the charge. Nothing here builds a
second smuggling system.

**Who runs.**
- **NPC caravans** of the blockaded faction (and of neutrals,
  §B9): per §28.5's pattern, evasion propensity rises with the
  prize — here the prize is the scarcity premium (below), so
  propensity rises with E. Guard coverage in §28.5 is read as
  blockade coverage here: the same E that chokes honest
  traffic is the coverage the runner must beat.
- **Companies** — the blockaded faction's own, foreign, or
  neutral — through **shadow-board running contracts** (§28.5
  black market: anonymous, no escrow, scam fraction modeled —
  cited unchanged). A company caught running takes the case
  as a company (Justice), and its charter government reads the
  conviction under Companies §7 like any corporate crime.
- **The blockader's own people** running goods INTO the port
  for the premium is still smuggling — against their own
  faction's war measure. The law does not care whose flag the
  greed flies (§B7, attribution).
- **Player runners (R72, Tyler 2026-11-27: "Why not allow
  players?").** A PLAYER may run the blockade in person: he
  loads his own cargo into his own hull and physically sails
  the blockaded port's sea approach himself. This reopens the
  v1.1 named remainder — player passage at sea is freight-only
  (§28.6) — **for runners only, and the scope is exact**: a
  runner carries CARGO (his own goods, in his hold, at his
  risk); he is not a ferry, carries no passengers, and player
  passage as TRANSPORT remains freight-only everywhere else.
  The run is real traversal, never a menu roll: while the
  player's hull is inside the blockade's coverage (the sea
  approach of the blockaded port, read from the route graph),
  the run is live, and interception resolves against the SAME
  E every runner faces — per approach crossing, the blockading
  fleet's posted strength makes its interception attempt
  (probability E, modified by his hull's tier exactly as
  §B7's tier bonus reads — a tier-1 sloop is the runner's
  hull for a reason). **Through:** he docks, and his cargo
  sells at §B7's scarcity premium TO THE RUNNER PERSONALLY —
  the premium is the wage for the risk, paid from the port's
  buyers on the normal rails (a transfer, never a faucet).
  **Caught:** the cargo is seized to the blockader (spoils, as
  any runner's), the hull is impounded as any runner's, and
  the PLAYER is taken into the existing capture machinery —
  POW/custody under the cited rules (NPCs prisoners, Justice
  §J6), ransomable and exchangeable like any prisoner — with
  the smuggling case filed against him personally in the
  blockader's court (§J2's article, §J3's evidence: the
  interception is the observation). No new jail, no new crime,
  no exception for having hands: a player who runs a blockade
  is a runner the whole way down.

**The premium.** Delivered runner cargo sells at a scarcity
premium in the blockaded port: delivery value ×
`blockade.runner-premium-multiplier` (DESIGN DEFAULT 2.0),
scaled by E (no choke, no premium: multiplier applies as
1 + (multiplier − 1) × E). The premium is paid by the port's
buyers out of real balances through the normal contract/market
rails — a transfer, never a faucet (the §28.5 rule: crime
converts at a loss or transfers; it never spawns money).

**Interception.** Each attempted run resolves once, on the
daily cycle (or on caravan arrival, following §24.5's event
points): the runner beats the blockade with probability
(1 − E), modified by ship tier (a tier-1 sloop is the runner's
hull: `blockade.runner-tier-bonus` DESIGN DEFAULT +0.10 for
tier 1, 0 for tier 2, −0.05 for the big tier-3 hull — speed
and silhouette, stated as a modifier on the SAME E, not a
second formula). Outcomes:

- **Through:** cargo delivers at the premium; the run is a
  §28.5 crimeLog entry (the port's records know goods moved;
  attribution is a separate roll, below).
- **Caught:** cargo is **seized to the blockader** (real goods
  into the blockading faction's designated store — spoils, a
  transfer), the ship is impounded at the blockader's port
  (asset state in NPCs; ransom/return is a diplomacy act or a
  peace term, §B8), and the crew is taken into custody under
  the existing capture machinery — POW/custody rules cited
  (NPCs prisoners, Justice §J6), never a new jail.
- **The case:** a caught run files a **smuggling** offense
  (Justice §J2 article, severity per the BLOCKADER's law code
  — it is his war measure being run) with evidence generated
  under §J3 (the interception IS the guard observation;
  witnesses = the intercepting crews). Jurisdiction is the
  blockading faction's court, because the offense is against
  its blockade; the runner's home faction may ransom, exchange
  or plead through diplomacy, as with any prisoner.
- **Attribution:** an uncaught run may still be attributed on
  the §25.11 espionage attribution pattern (roll, deniable,
  grievance if attributed): an attributed company run gives
  the blockader a grievance against the runner's faction
  (§B9 machinery) and a Justice case if the evidence
  threshold (§J3) is met. False-flag running (a neutral hull
  carrying belligerent cargo) attributes to the CARGO's owner
  when attributed — flags are paint; ledgers read ownership.

## B8. Lifting — five ways a blockade ends

**B8.1 Beaten — break the blockade.** The port's faction (or a
co-belligerent ally in its own pairwise war) dispatches a
**BREAK BLOCKADE** operation — a new standing order on the
dispatched-operations list (Factions Military Addendum: DEFEND
/ PATROL / RAID / ESCORT / GARRISON RELIEF gain a sibling),
manned by its own armed ships and crews under a citizen
officer, resolved by the SAME operations model (party strength
from real postings and hulls, commander competence by rank and
experience, PresenceMath if the leader/officer sails — leader
+8% / officer +4% / cap +12%, cited). Outcomes by margin:
**broken** (blockading fleet driven off — surviving hulls sail
home, damaged condition per NPCs ship condition; the blockade
record closes), **repelled** (attackers driven off; blockade
stands, both sides take hull/crew losses per the ops model's
casualty tables), **costly draw** (blockade lifts but the
breaker fleet is mauled — the harbor opens and nobody
celebrates). Sunk ships are sunk: the asset is removed (NPCs
ship record), crews ledgered as war casualties (Crown §C3
class weights — citizens at citizen weight, cited). The
blockader may likewise dispatch a **REINFORCE** operation to
add hulls to an existing commitment (same transit rules,
§B3.1) or to meet a breakout.

**B8.2 The war ends.** A blockade ends when its WAR ends or
when the blockade itself is closed: by battle (§B8.1 —
broken), by recall (§B8.3), by an accepted buy-off (§B8.4),
by unfunding (§B8.5), or with the war — truce, settlement,
forced peace through exhaustion (Crown §C3's bands run their
course and Factions' peace machinery closes the war), or war
deletion. When the WarData goes, every BlockadeRecord under
it lifts the same cycle, fleets sail home (transit applies to
their return availability, not to the lifting: the port opens
the day the war ends). **There is no lapse ending (R67,
Tyler 2026-11-27: "no auto peace after 7 days — make it
longer or not at all", recorded as NOT AT ALL):** wars do NOT
self-extinguish after any contest-free interval. The shipped
Factions 7-day auto-peace default is REMOVED; a config knob
may reintroduce a lapse for a future server that wants one,
defaulting to NONE. A pure blockade war therefore runs until
someone wins it, settles it, buys it off, or is exhausted
into peace — the siege cannot be waited out by a calendar.
**AMENDMENT NOTE:** this ruling amends SHIPPED Factions
behavior (the 7-day auto-peace shipped with the war system).
It is recorded here, where Blockades cites Factions war
behavior, and lands with the Phase 10 build; the Factions
spec is deliberately NOT edited in this pass — the code
change rides the build, and this paragraph is its paper
trail.

**B8.3 Recall.** The committing authority recalls at will
(GUI/command, §B11): state → recalled, ships transit home,
upkeep stops the day the recall is given. Recall is free and
dishonorless — fleets are instruments, not oaths.

**B8.4 Bought off.** Two doors, one price mechanism — an
**indemnity**: a treasury-to-treasury transfer (Companies/
Vault rails, cited) from the blockaded faction to the
blockader, in exchange for lifting:
- **As a settlement term:** when the war settles, `LIFT
  BLOCKADE` joins the settlement-term list (Factions
  settlement machinery — winner's leader chooses terms BEFORE
  peace via `/f settlement`, cited): the term lifts all the
  winner's blockades in that war and may carry an indemnity
  amount as its price.
- **Mid-war buy-off:** the blockaded faction OFFERS an
  indemnity through the diplomacy panel (an offer record with
  amount + expiry, DESIGN DEFAULT 3 days); the blockader
  accepts, declines, or lets it lapse. **Acceptance is the
  blockader's free act, at any price (R68, Tyler 2026-11-27:
  "Only if the blockader accepts the money"):** no sum —
  however large, however desperate the siege — compels it;
  the system never lifts a blockade over an unaccepted offer,
  and an offer refused or lapsed leaves no record against the
  blockader but the offer itself. On acceptance the
  transfer executes and THAT blockade lifts — the war itself
  continues unless the offer was explicitly framed as a peace
  offer (the diplomacy panel's existing distinction, cited).
  A bought-off port gains `blockade.buyoff-immunity-days`
  (DESIGN DEFAULT 7) against re-blockade by the same faction
  in the same war — you cannot sell the same siege twice in a
  week.

**B8.5 Unfunded.** §B5's DECAYING ladder reaches zero funded
ships: the blockade lifts automatically, gazette line to both
factions, record closed as `lifted-unfunded`. No debt is
posted; the blockader simply could not afford his siege.

## B9. Neutrals — the anger is the diplomacy

A blockade closes a PORT, not a relationship: every sailing
through it is choked, including **neutral** factions' caravans
and companies' routes that call at the blockaded port under
their own agreements (§24.5/§24.6 route records know their
operators — the choke reads the same capacity number for
everyone; war does not sort cargo by flag at the harbor
mouth).

- **The belligerent's own loss is grievance-free** (§B1,
  §28.6's sentence). The war is declared; the harbor is a
  front.
- **Neutral harm accrues grievance against the BLOCKADER.**
  For each day a neutral operator's scheduled sailing fails
  to sail (or is forced to reroute) because of the choke,
  the neutral faction gains standing grievance against the
  blockading faction, recorded through the §13.1 grievance
  machinery (standing flags stored for Factions to consume —
  cited, same store, same consumption). Accrual is per
  affected operator-faction per day, capped daily
  (`blockade.neutral-grievance-per-day`, DESIGN DEFAULT 1
  flag-step), and it stops the day the blockade lifts.
- **Casus threshold.** When a neutral's accumulated
  blockade grievance crosses
  `blockade.neutral-casus-threshold` (DESIGN DEFAULT: the
  same step-count the stack uses for a recorded war
  justification — the Companies §17.9 foreign-seizure rule is
  the pattern: grievance + a recorded war justification for
  the victim), the neutral holds a **recorded war
  justification** against the blockader and may answer the
  blockade with its own declaration — or sell that
  justification's weight in diplomacy (demanding compensation:
  a treasury transfer that, on payment, clears the
  blockade-accrued grievance — the diplomacy panel's
  grievance-settlement pattern, cited).
- **Neutrals may run the blockade** (§B7 applies to them
  unchanged) — and a neutral caught running forfeits the
  grievance it would have earned that day: you cannot both
  profit from the siege and bill for it.
- **Subjects and allies of the blockaded** are not neutrals
  for this section: a subject's harm ledgers to its overlord
  per Crown §C1's standing rules, and a co-belligerent ally
  is a belligerent. The section protects only genuine third
  parties — which is what makes it a cost worth counting
  before you close a harbor the whole coast trades through.

## B10. Who may order — authority and the Director

- **Player factions:** the leader, or an officer holding
  command rank under the muster rules (the same authority
  that dispatches operations). Commitment, reinforcement,
  recall and buy-off acceptance are war decisions and sit at
  exactly that rank, no lower.
- **The Director NEVER initiates a blockade** — committing a
  fleet is a war act, and war acts are on the NEVER list
  (NPCs §25.7: the Director never declares war; §29.5's
  restatement for contracts: war declarations remain on the
  NEVER list). Two narrow survivals, both inside wars that
  already exist:
  - **NPC factions** (Phase 9 politics layer, handicaps
    cited): a faction already at war — declared by its
    politics, never by its Director — may have blockades
    committed by its war machinery under the §25 handicap
    rules (no offensive war against player factions: an NPC
    faction may blockade a PLAYER faction only in a war the
    player declared on it — defense answers, it does not
    reach).
  - **Player-faction Directors** (Advisor/Steward/Viceroy
    mandates): a Director may RECOMMEND a blockade in its
    briefing and may execute RECALL of a blockade the leader
    ordered recalled; it may not commit, reinforce, or
    accept a buy-off. Viceroy proposes only (Crown §C1's
    pattern for war/diplomacy acts).
- **Mercenaries:** §29.11's FLEET SERVICE group (R70, Tyler
  2026-11-27) makes rented navies lawful: a band holding the
  NAVAL or DUAL-SERVICE attribute may be hired under a
  BLOCKADE SERVICE contract, and its hulls and crews join the
  hirer's blockade commitment (or a coalition pool, §B2) as
  the hirer's contribution, under the hirer's command
  responsibility — rented hulls rent the ledger line too.
  The contract law is §29.2's, at sea unchanged: UNPAID = THEY
  SAIL HOME (first miss WARNING, second voids; the band
  departs under safe conduct and the owed wages become the
  ledger debt on the hirer's employer record), and the
  contract-loyal invariant binds afloat — a fleet-service band
  cannot be hired away mid-term by the very faction it is
  blockading. Fleet-service strength counts against the
  hirer's §29.3 caps, war-host majority rule included.
  Mercenary GARRISON contracts posted at a port DO count in
  that port's `portGuards` — posted strength is posted
  strength (§B4; confirmed R71, Tyler 2026-11-27) — and a
  fleet-service band under PORT GUARD AFLOAT posts to the
  same count from the water side (§29.11).

## B11. Surfaces — INTERFACE LAW

Every player-facing function ships TWICE (the standing
Interface Law, quoted in every sibling SPEC): a GUI path in
the hub AND a text command with FULL parity and tab
completion; admin/RCON in addition, never instead.
Controller parity rides on the GUI side. The release report
for any build of this spec carries the parity line; silence
is not a waiver.

**GUI — the /f WAR PANEL gains a BLOCKADES section** (no new
hub; blockades are war state and live where war lives):
- **Ours:** each active blockade — target port, war, ships
  committed (hulls by name/tier), state (TRANSIT with arrival
  day / ACTIVE / DECAYING), today's effectiveness (exact —
  ours), today's upkeep and the treasury's funded-days
  projection, buttons: REINFORCE (ship picker), RECALL
  (confirm), and the standing BREAK/BUY-OFF offers inbox.
- **Theirs (blockades against us):** each blockade on our
  ports — port, blockading faction, our choked capacity %
  (exact — it's our harbor), the enemy fleet size as a
  **fogged band** (espionage-narrowed, the §C3 fog pattern:
  bands, never exact hull counts), buttons: BREAK (opens
  the dispatched-operations composer with BREAK BLOCKADE
  preselected), OFFER BUY-OFF (amount + expiry form).
- **Commit flow:** war picker → enemy port picker (only
  §B2-valid ports enabled, invalid ones greyed WITH the
  reason) → ship multi-picker → the §B3 confirm screen with
  the full bill.

**Text parity — `/f blockade`:**
```
/f blockade list
/f blockade commit <faction> <port> <ships>
/f blockade reinforce <port> <ships>
/f blockade recall <port>
/f blockade break <port>            (dispatch BREAK BLOCKADE)
/f blockade buyoff <faction> <amount>
/f blockade offers                  (inbox: accept/decline)
/f blockade offers accept <id> | decline <id>
```
Tab completion at every argument (factions at war with,
their ports by name, berthed ship names, our blockaded
ports). Anything the GUI does, the command does — including
the §B2 denial reasons, worded identically.

**Admin/RCON (in addition):** `/f admin blockade status
<faction>` (all blockades by/against, exact numbers),
`/f admin blockade lift <faction> <port>` (operator
override, logged to FactionEvents with the console as
issuer).

**Theater:** imposition, breaking, buy-off and unfunded
lifting post to the Gazette (both factions' editions) and
follow the war-declaration theater rules of the MC Bridge
(war events are bridged; this spec adds no new channel and
no new spam class). Daily choke numbers are NOT posted
anywhere — they are read in the war panel, like exhaustion.

## B12. Config — ALL values DESIGN DEFAULTS

In ArgutusFactions' config (blockade state is Factions
state), plus ONE proposed key in ArgutusCrown's (§B6).
None of these numbers is Tyler-locked; all await Tyler /
the closing balance audit.

```yaml
blockade:
  enabled: true
  min-ships: 1                    # §B2.3
  crew-per-ship: [4, 8, 14]       # §B2.4, by ship tier 1/2/3
  upkeep-per-ship-per-day: [10, 22, 40]  # §B5, by tier
  transit-days-per-hop: 1         # §B3.1
  share-window-days: 7            # §B6 sea-trade share window
  runner-premium-multiplier: 2.0  # §B7 at full effectiveness
  runner-tier-bonus: [0.10, 0.0, -0.05]  # §B7, by tier
  buyoff-immunity-days: 7         # §B8.4
  buyoff-offer-expiry-days: 3     # §B8.4
  neutral-grievance-per-day: 1    # §B9, per affected operator
  neutral-casus-threshold: 5      # §B9 grievance steps to casus
# ArgutusCrown config (proposed addition, §B6):
# exhaustion:
#   blockade-per-day: 0.8
```

## B13. Tests (build-time, both variants)

Pure-logic first (`BlockadeMath` in Factions: upkeep totals,
transit days, choke application, DECAYING ladder, grievance
accrual caps), hook contracts stubbed:

1. **Gate invariants:** no declared war → commit refused;
   target without a port → refused; blockader without an
   armed berthed ship → refused; insufficient enlisted crew
   → refused; unconnected sea graph → refused. Each refusal
   carries its §B2 reason string.
2. **Effectiveness is cited, never recomputed:** the
   Factions tree contains no second coverage formula — the
   hook stub returns `ShipMath` values and the choke applies
   them (0 ships ⇒ E 0 ⇒ no choke, no record).
3. **Strongest-single rule:** two pairwise blockades on one
   port apply max(E), never E₁ + E₂.
4. **Insolvency ladder:** treasury shortfall steps
   effectiveness down one hull per unpaid day and lifts at
   zero; no negative treasury is ever posted.
5. **War-death cleanup:** truce / settlement / forced peace
   removes WarData and every BlockadeRecord under it the same
   cycle; no orphaned state survives in any store. (No lapse
   ending exists — R67.)
6. **Grievance asymmetry:** belligerent traffic loss accrues
   ZERO grievance (the §28.6 invariant); neutral operator
   loss accrues, caps daily, stops at lift, and a neutral
   caught running that day accrues none.
7. **Exhaustion back-compat (Crown tree):** `accrue` with
   the default blockade term reproduces Crown 1.0.0 outputs
   bit-for-bit on the existing test corpus; the term at
   share 0 is 0 at any E.
8. **Buy-off hygiene:** acceptance moves exactly the
   offered amount treasury→treasury; immunity window blocks
   re-commit by the same faction in the same war; an
   expired offer cannot be accepted.
9. **Parity:** every `/f blockade` subcommand has a war-
   panel path performing the same state transition
   (the Interface Law test pattern from the sibling builds).

## B14. Implementation note (design only — no code in this spec)

Homes: **ArgutusFactions** owns `BlockadeRecord`,
`BlockadeMath`, the war-panel section, `/f blockade`, and
the daily-cycle driver (upkeep, transit arrival, DECAYING,
grievance accrual). **ArgutusNPCs** exposes, house
reflection-hook style: `portsOf(faction)` → port records
(id, name, capacity, claim), `armedShipsAt(port)` →
berthed uncommitted armed hulls, `portGuards(port)` →
posted garrison count (incl. mercenary garrisons), and
`blockadeEffectiveness(armed, guards)` as a passthrough to
`ShipMath` — Factions never links NPCs internals directly.
**ArgutusCrown** pulls `blockadePressureOf(faction)` from
Factions' manager surface (the `espionageFogWidth`
contract shape: ≥ 0 wins, negative/absent = term 0) and
applies §B6's additive term. **ArgutusJustice** receives
cases through its existing offense intake (smuggling
article, §J3 evidence generated at interception) — no
Justice change beyond accepting the new evidence source.
**ArgutusCompanies** is untouched: running contracts ride
the §28.5 shadow board it already reads.

Sequencing: this system consumes Phase 9's dispatched
operations and war machinery; it builds AFTER them, in the
expansion wave, and its numbers feed the closing balance
audit like every other system's.

---

## Open questions — for Tyler — RULING PASS 2: ALL RESOLVED (Tyler, 2026-11-27)

**Q1. The lapse interlock (§B8.2).** **RESOLVED (R67):
ABOLISHED — the question is moot.** Tyler: "no auto peace
after 7 days — make it longer or not at all," recorded as
NOT AT ALL. Wars do not self-extinguish on a contest-free
lapse; the shipped Factions 7-day auto-peace default is
removed (a config knob may reintroduce a lapse, defaulting
to NONE). No interlock is needed because there is no lapse
to interlock with. §B8.2 carries the rule and the amendment
note: this amends SHIPPED Factions behavior and lands with
the Phase 10 build; the Factions spec is not edited in this
pass.

**Q2. Mid-war buy-off (§B8.4).** **RESOLVED (R68): the
mid-war door stays, and it is an OFFER, never a lever.**
The buy-off exists only as an offer the blockader may
accept or refuse — no sum compels a lifting. §B8.4 states
the consent in terms.

**Q3. Coalition pooling (§B2).** **RESOLVED (R69): pooling
is IN.** Allied fleets committed to the same blockade pool
their armed ships into the single `ShipMath` effectiveness
input — one commitment record, upkeep split by hull,
command responsibility per §B2's pooling rule. The
strongest-single exclusion survives only between SEPARATE
blockades of the same port.

**Q4. Naval mercenaries (§B10).** **RESOLVED (R70): fleet
service is IN.** NPCs §29 gains the FLEET SERVICE contract
group (§29.11 — blockade duty, convoy escort at sea, port
guard afloat; naval capability is an earned band attribute,
some bands dual-service). Hired hulls serve under the same
contract law: unpaid = they sail home; the contract-loyal
invariant applies at sea. §B10 states the cross-reference.

**Q5. Mercenary garrisons in `portGuards` (§B4).**
**RESOLVED (R71): they COUNT.** Posted mercenary garrison
strength is posted strength for the blockade math, as
drafted. §B4 carries the ruling marker.

**Q6. Player-hands running (§B7).** **RESOLVED (R72):
players MAY pilot blockade-runners — the absent-by-design
stance is flipped.** A player physically sails a runner
through the blockaded port's sea approach; interception
risk is personal (caught = cargo seized, hull impounded,
player into POW/custody machinery, personal smuggling case
in Justice); success pays the scarcity premium to the
runner personally. Scope stated precisely in §B7: this
reopens the v1.1 freight-only remainder FOR RUNNERS ONLY —
player passage as transport remains freight-only. §B7
carries the design.

---

## Changelog — 1.0.2 (2026-11-28, audit-fix sweep)

Audit `~/workspace/argutus-audit-2026-11-28.md` findings fixed in
1.0.2 / 1.0.2-hybrid1 (both variants, sources in sync): HIGH-5
(acceptOffer persists ACCEPTED before the transfer commits;
reloaded ACCEPTED offers never pay twice; failed transfer reverts
to PENDING), MED-7 (daily cycle saves immediately after the upkeep
withdrawal, watermark stamped only after the body succeeds, body
exception-safe), MED-8 (atomic temp+rename saves in BlockadeStore),
MED-10 (runner premium checks the Vault deposit result; failure =
zeroed, treasury refunded, logged unpaid), HIGH-1 (all hooks on the
NPCs 1.4.2 RetryableHook pattern — transients never latch, only
genuine post-enable reflective failures hard-cache with a
distinguishing log line). No locked design numbers changed.
45/45 tests per variant. Staged only — NOT deployed.
