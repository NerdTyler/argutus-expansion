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

---

## Changelog — 1.0.3 (2026-11-29, interface-parity sweep)

Interface-parity audit `~/workspace/parity-audit-20261129.md`
(Blockades part) violations V1–V8 fixed in 1.0.3 / 1.0.3-hybrid1
(both variants, sources in sync). No locked design numbers changed;
every fix is a surface gaining the leg it was missing, on the same
manager calls and the same rules:

- **V1 (reinforce GUI):** the REINFORCE button's dead-end stub is
  now a real ship picker (the commit picker's twin) calling
  `manager.reinforce` — same B10 gate, same B2.3 hull rule.
- **V2 (decline GUI):** an incoming PENDING offer now opens a
  detail screen with ACCEPT and DECLINE side by side, calling
  `manager.declineOffer` — refusal is a GUI act, as R68's "free
  act" always implied.
- **V3 (buy-off targeting):** text buy-off is port-exact —
  `/blockade buyoff <faction> <port> <amount>`, the record the GUI
  offers against. The legacy 3-arg form resolves only when the
  blockader closes exactly one of your ports; ambiguity is an
  error naming the new syntax, never the last record in a list.
- **V4 (coalition pooling, R69 — wired, per Tyler's "fix them
  all"):** both surfaces could never pool (both hard-coded
  `pooled=false`) and `withdrawContribution` had no caller. Now:
  a commit opens as a pool from the GUI confirm screen's toggle
  or the text trailing `pool` flag (part of the armed B3 bill);
  a new `BlockadesManager.contribute` lets an ally in the SAME
  war add its own berthed hulls to another ally's open pool
  (B10 rank gate; pooling never crosses wars; upkeep splits by
  hull under the existing cycle); `/blockade contribute` +
  `/blockade withdraw` and the hub's Coalition pools panel
  (list → detail → contribute picker / withdraw) are the two
  legs, added to both parity lists (`ACTIONS`/`SUBCOMMANDS`).
  War-level decisions stay the issuer's, per §B2.
- **V5 (runner gate):** the factionless hub screen now renders
  the RUN panel entry — neutrals may run (B9), and the GUI no
  longer strands the exact operator class the runner rules
  exist for.
- **V6 (commit confirmation):** text commit is two-step on the
  GUI's B3 rule: first invocation prints the full bill (ships,
  crews, transit, upkeep/day, projected E — computed ONCE in
  `BlockadesManager.commitBill`, which the GUI confirm screen
  now also reads) and arms it for 5 minutes; only the identical
  command with `confirm` appended executes.
- **V7 (tab completion):** `run` completes port, cargo-value
  suggestions and tier (and completes for factionless players);
  `buyoff` completes port and amount; `contribute`/`withdraw`
  complete their ports and hulls; the commit branch's exemption
  from prefix filtering is removed.
- **V8 (GUI truncation):** every hub list (ours, theirs, war /
  port / ship pickers, offers, run targets, pools) pages at 45
  with prev/next and a page indicator over the same query the
  text lists iterate — nothing is silently hidden past slot 45.

55/55 tests per variant (45 baseline + HubPagingTest 3,
BuyoffTargetTest 4, PoolWiringTest 3; ParityTest now also holds
the widened contribute/withdraw contract). Staged only — NOT
deployed.

---

## Changelog — 1.0.4 (2026-11-29, parity re-audit mop-up)

Re-audit `~/workspace/parity-reaudit-20261129.md` (Blockades part)
verified all 9 original violations closed and filed 2 NEW small
violations on the 1.0.3 build's own surfaces; both fixed in
1.0.4 / 1.0.4-hybrid1 (both variants, sources in sync). No locked
design numbers changed; the parity lists (`ACTIONS` /
`SUBCOMMANDS`) are unchanged — contribute/withdraw gain an
optional issuer argument, no new subcommands.

- **N1 (pool identity):** contribute/withdraw presented a SPECIFIC
  pool record but executed against its PORT — the manager
  re-resolved by port (`poolAt` took the last open pool at the
  port; `withdrawContribution` the first record the actor funded),
  so with two pools closing one port under different wars (B2)
  either act could hit the wrong war's pool. Now the record's
  identity is threaded end to end: the manager's selectors are
  set-valued (`poolsAt` / `contributionsAt`), the single-record
  `poolAt` resolves only when unique, and record-exact
  `contribute(actor, record, ships)` /
  `withdrawContribution(actor, record)` overloads carry the act.
  The hub's pool detail passes THE record on screen; the text legs
  resolve a candidate set by port and, when several pools close
  one port, require the issuer's name
  (`/blockade contribute <port> [issuer] <ship...>`,
  `/blockade withdraw <port> [issuer]`) — ambiguity refuses and
  names the candidate issuers, exactly the V3 buy-off rule. The
  port-addressed manager overloads keep the same contract for any
  other caller: unique match or a named refusal, never a silent
  first/last pick.
- **N2 (paging state):** the V8 page index is keyed by player
  only and carried across click-flow transitions (war → port →
  ship pickers, pool detail → contribute picker, detail →
  reinforce picker), so a chained picker could open on page 2+
  after a >45-entry list. `BlockadesHub.keepsPage` now names the
  only actions that carry the index — paging itself and the ship
  toggles that re-render the picker being paged; every other
  action is a flow transition and resets to the first page.
  In-panel paging is untouched, and nothing was ever hidden or
  unreachable (the V8 substance stays closed).

64/64 tests per variant (55 from 1.0.3 + PoolWiringTest 3
multi-pool selector pins, PoolTargetTest 5 text-resolution pins,
HubPagingTest 1 page-reset pin). Staged only — NOT deployed.

## Changelog — 1.0.5 (2026-11-29, pre-deploy parity fix wave)

Pre-deploy audit `~/workspace/parity-predeploy-20261129.md`
(Blockades part) verified all 9 original violations and both
1.0.4 re-audit items closed, and filed 3 NEW small violations —
one of them (PD-3) inside the 1.0.4 mop-up's own new text code.
All three fixed in 1.0.5 / 1.0.5-hybrid1 (both variants, sources
in sync). No locked design numbers changed; the parity lists
(`ACTIONS` / `SUBCOMMANDS`) are unchanged — break gains an
optional blockader argument, no new subcommands.

- **PD-1 (break identity):** BREAK presented a SPECIFIC record
  (the hub's theirs-detail, the text leg's own scan) but executed
  against its PORT — both legs and the manager resolved by port,
  last match wins, so with two fleets closing one port under
  different wars (B2) BREAK could break the wrong war's fleet:
  the N1 shape on the one record-presenting surface 1.0.4 did
  not touch. Now the record's identity is threaded end to end,
  exactly as N1 did for pools: record-exact
  `breakBlockade(actor, record, ...)` carries the act (the
  record must be open and close one of the actor's own ports);
  the hub passes THE record on screen; the text leg resolves a
  candidate set by port (`/blockade break <port> [blockader]`) —
  a bare port must be unambiguous, the blockader's name picks
  the record, ambiguity refuses and names the candidates, and
  the blockader position completes those names. The manager's
  selectors are set-valued (`blockadesAt`), the single-record
  `blockadeAt` resolves only when unique, and the
  port-addressed overload keeps the same contract for any other
  caller: unique match or a named refusal.
- **PD-2 (usage string):** `plugin.yml`'s usage omitted the two
  R69 player subcommands (`contribute`, `withdraw`) that
  in-command help and tab completion already covered. The usage
  string now lists all ten subcommands plus help and admin.
- **PD-3 (withdraw silent drop):** the 1.0.4 text withdraw read
  its optional issuer token with `byName` and, when the token
  matched NO faction at all, silently proceeded as if no issuer
  had been named — a single-candidate set then executed despite
  the player's explicit (typo'd) argument. Now a named issuer
  resolves through `pickNamedTarget`: a name resolving to no
  faction refuses and names the candidate pools; an omitted
  issuer keeps the unique-match path (and ambiguity without a
  name still refuses naming the pools). Break's blockader
  argument follows the same rule.

70/70 tests per variant (64 from 1.0.4 + BreakWiringTest 3
manager-selector pins, BreakTargetTest 3 text-resolution pins
including the PD-3 no-fall-through pin). Staged only — NOT
deployed.

## Changelog — 1.0.6 (2026-11-29, full-audit fix wave — Tyler's ruling B: fix ALL)

The fresh full parity audit of the 1.0.5 shipping tree (622 surfaces
across the suite; Blockades: 15 surfaces, 7 clean) found six SMALL
violations in this plugin. All six fixed in 1.0.6 / 1.0.6-hybrid1
(both variants, sources byte-identical except plugin.yml version/API
lines, as always):

- **FA-V1 (record-exact port names — the sharp one):** PD-1 made
  `break` record-exact in 1.0.5, but four text paths still resolved a
  typed port NAME by iteration — `run` took the LAST match,
  `reinforce`/`recall` the FIRST (via `findOurs`), `buyoff` with a
  port argument the LAST (`pickBuyoffTarget`), and `commit`'s
  `portByName` the FIRST within the target's ports. Port names are
  per-faction records with no uniqueness rule, so every one of those
  could act on the wrong record. Now all five resolve candidate sets
  (`portCandidates`, `oursCandidates`, `runTargetPortIds`): an exact
  port id is record-exact; a unique match proceeds; a name matching
  several records REFUSES and names the candidates.
  `reinforce`/`recall` accept an optional target-faction name that
  picks the record (the N1 issuer pattern `contribute` already uses;
  a typed name resolving to no faction refuses, per PD-3). `run`
  resolves the PORT — several fleets closing one port are one target,
  several ports sharing a name refuse. `findOurs` survives only on
  the admin-lift operator path (in-addition RCON surface, B11).
- **FA-V2 (read panels get text twins):** the coalition pools panel
  and the run-target panel were GUI-only reads. `/blockade list`
  now prints both sections — pools with pooled hulls, contributor
  counts and whether our hulls are in (the exact `poolsFor` query,
  mirrored as `poolPanelFor`), and every blockaded port with its
  live effectiveness. NAMED CHOICE: the twins ride the existing
  `list` subcommand rather than new subcommands — the hub reaches
  both panels as views under the same read family, and the parity
  set (ACTIONS == SUBCOMMANDS) is unchanged. A factionless reader
  gets the run-target section (open to neutrals, B9) with the
  war-state note, mirroring the factionless hub.
- **FA-V3 (run tier optionality):** text required `<tier>`; the
  GUI chat capture accepts cargo alone and defaults tier to 1.
  NAMED DIRECTION: the GUI's accepted shape wins — text now takes
  `/blockade run <port> <cargoValue> [tier]`, tier defaulting to 1,
  one manager call either way.
- **FA-V4 (one shared list field set):** text `list` now prints the
  TRANSIT arrival day the GUI prints ("arrives day N"). Offers: the
  text list already printed offer id + target port; the GUI offers
  list now carries both in lore and the offer detail prints the
  offer id — id, port, parties, amount, status and expiry are the
  same field set on both legs.
- **FA-V5 (admin completion gate):** first-level completion offered
  `admin` only to `argutusblockades.admin` holders, but the deeper
  admin completion (status/lift/cycle, faction and port names) ran
  for anyone who typed the word. The completer now returns nothing
  for the admin branch without the permission — completion no
  longer offers what the executor refuses.
- **FA-V6 (commit flag positions):** ship-position completion
  offered `confirm` and `pool` at every position ≥4, but the parser
  honours them only as TRAILING flags; a flag completed into a
  middle ship slot parsed as a ship name and the commit failed
  resolution. Completion now offers the flags only once at least
  one ship token is already in place (args ≥ 5) — exactly where
  the parser reads them.

77/77 tests per variant (70 from 1.0.5 + PortNameResolutionTest 7
pins: commit-port id collapse and shared-name candidates,
ours-candidate collection and faction disambiguation, run targets
as ports-not-records with closed records skipped, buyoff shared-name
ambiguity with exact-id resolution). Staged only — NOT deployed.

## Changelog — 1.0.7 (2026-11-29, re-audit 2 tail fix — Tyler's ruling A: fix the tail, then ship)

The re-audit of the 1.0.6 fix wave closed V2–V6 but left FA-V1
PARTIAL plus one NEW SMALL of the same class. The 1.0.6 candidate
sets were right, but the NAMED picks still disambiguated on the
faction axis only: `pickOursTarget` returned the FIRST candidate
whose target faction matched, and `pickPoolTarget`/`pickNamedTarget`
the first whose blockader/issuer matched. Port names carry no
per-faction uniqueness — the premise of V1 itself — so when ONE
faction holds two same-named ports and both are blockaded, the
name+faction form silently took the first record: `reinforce` and
`recall` on the target-faction axis (the V1 partial), and `break`,
`contribute` and `withdraw` on the blockader/issuer axis (NEW-1).

Fixed in 1.0.7 / 1.0.7-hybrid1 (both variants, sources
byte-identical except plugin.yml version/API lines, as always):

- **One port-axis rule on every named-form picker:** after the
  existing faction-axis disambiguation, a pick resolves only when
  its axis matches span ONE distinct port id (`distinctPortIds`
  over `oursAxisMatches` / `poolAxisMatches`). Several ports
  refuse, and the caller names each candidate port WITH ITS ID —
  the refusal shape `commit` and `run` already used ("… by port
  id: Harbor (harbor-1), Harbor (harbor-2)"). All five named forms
  covered: reinforce, recall, break, contribute, withdraw.
- **Re-checked clean:** `commit` (candidate set itself refuses,
  naming name+id), `run` (distinct port ids, refuses naming each)
  and `buyoff` (exact-id wins, shared name refuses naming the
  matches) had no residual — the port axis was already their only
  axis. Bare-name and port-id forms are byte-identical in
  behaviour; `findOurs` still serves only the admin-lift path.

81/81 tests per variant (77 from 1.0.6 + 4 new pins:
PortNameResolutionTest same-faction two-port refusal for
reinforce/recall, PoolTargetTest one-issuer two-port refusals for
contribute and withdraw, BreakTargetTest one-blockader two-port
refusal for break — each with the port-id collapse resolving
exactly). Staged only — NOT deployed.

## Changelog — 1.0.8 (2026-11-29, GUI-flow fix wave — Tyler's ruling B: fix all 151)

The GUI-flow audit walked the shipped 1.0.7 hub menu by menu and
found the spine (commit: war → port → ships → full B3 bill →
confirm) exemplary — and the three OTHER commitment doors beneath
that standard: break, buy-off and run each committed on a single
click or a raw chat line with nothing shown first, against the
plugin's own B3 principle that no commitment is ever a surprise.
Fixed in 1.0.8 / 1.0.8-hybrid1 (both variants, sources
byte-identical except plugin.yml version/API lines, as always):

- **L1 — BREAK gets the B3 treatment.** Theirs-detail's BREAK no
  longer dispatches from the list click. It opens a stakes screen
  naming every hull committed (ALL berthed armed hulls, as the
  manager call has always sailed), stating that resolution is
  INSTANT combat (B8.1) with no sailing and no recall, and quoting
  the outcome range across the fogged fleet band (B11) — best and
  worst over the band's ±40% ends via `breakOutcomeBand`, never
  the exact enemy count the fog withholds. Only CONFIRM dispatches,
  through the same record-exact manager call; the presence
  expression execution sails with is the one the screen quotes
  (`leaderSails`, shared). With no berthed fleet the confirm is
  replaced by the explanation.
- **L2 — Chat capture is disarmed (the wave CHAT-CAPTURE
  pattern).** Buy-off and run entries are now visibly ARMED: the
  arming message names the state, the 60-second expiry
  (`INPUT_TTL_MILLIS`) and the CANCEL word. An expired entry eats
  nothing — the message is ordinary chat. CANCEL returns the
  player to the GUI they armed from. A quit clears the entry and
  any unconfirmed draft: nothing armed survives a relog. And the
  chat line itself commits NOTHING: a valid amount lands on a
  CONFIRM screen (below) instead of executing.
- **L2 — Confirm screens for buy-off and run.** The buy-off
  confirm shows the amount, the blockader, the treasury balance
  (with a cannot-cover warning), what acceptance moves, the
  immunity window, the offer's standing life, and the retract
  door — CONFIRM sends, Back sends nothing. The run confirm shows
  cargo, tier, the EXACT B7 interception chance the roll uses,
  the premium a clean run pays, and the full caught stakes
  (seizure, impound, POW custody, smuggling case) — CONFIRM
  resolves, Back risks nothing. A fumbled entry reopens the
  panel it came from with the error, instead of stranding the
  player in chat.
- **L3 — The runner's words match its mechanics.** Hub, panel
  and help text no longer promise sailing: a run is ONE
  interception roll, resolved the moment it is confirmed, and
  every surface says so before commitment. Mechanics unchanged
  (R72 as designed) — the framing was the defect. **Named: the
  honest-stakes-screen reading was chosen; no sailing gameplay
  was built.**
- **S6 — Outgoing offers can be retracted.** New manager act
  `retractOffer`: offerer-only, B10 rank-gated like accept/
  decline, PENDING-only (an expired offer first settles to
  EXPIRED, the lazy settlement accept performs). Offers are
  never escrowed, so a retract moves no money. `OfferState`
  gains RETRACTED, settled like ACCEPTED/DECLINED (never
  acceptable, never rewritten by expiry). **Named: retract rides
  the existing `offers` function on BOTH legs** — GUI outgoing
  rows open a detail carrying RETRACT beside the incoming
  detail's ACCEPT/DECLINE, text is `/blockade offers retract
  <id>` — so the ACTIONS/SUBCOMMANDS parity set is unchanged.
- **S1 — Ship pickers gain Back** (slot 48, beside the proceed
  button; 45/47/53 stay the page bar): commit-ships returns to
  the port picker, reinforce-ships to the blockade detail,
  contribute-ships to the pool detail.
- **S2 — Detail Back returns to its list**: ours detail → ours,
  theirs detail → theirs (offer/pool details already did this).
- **S3 — Ours/theirs empty states**: an explanatory item where
  the blank grid was, matching every other panel.
- **S4 — No bill for an empty fleet**: the three proceed buttons
  render greyed and inert ("Pick at least one hull first") at
  zero picks, and `openConfirm` itself refuses an empty
  selection however reached.
- **S5 — The commit confirm's exit returns into the flow**: it
  is now "Back to ships" and says the war, port and ship picks
  are kept — because they are.

89/89 tests per variant (81 from 1.0.7 + 8 new pins: FlowFixTest
7 — cancel-word shape, expiry boundary, the break odds band
across overwhelming/hopeless/straddling/empty fleets — and
BuyoffTest's retractability pin, with RETRACTED added to the
settled-states pin). Staged only — NOT deployed.

## Changelog — 1.0.9 (2026-11-29, GUI-flow re-audit tail — Tyler's ruling A: fix the tail, then ship)

The fresh re-audit of the 1.0.8 code closed all 9 original
findings and found 2 SMALL defects the new surfaces themselves
introduced — both feedback gaps, neither touching money, ships,
or state. Fixed in 1.0.9 / 1.0.9-hybrid1 (both variants, sources
byte-identical except plugin.yml version/API lines, as always):

- **NEW-1 — The break stakes screen names the B10 gate.** The
  theirs-detail BREAK button and the stakes screen rendered for
  every faction member and quoted outcomes unconditionally, but
  `breakBlockade` refuses anyone without command rank — a
  non-officer walked detail → stakes → CONFIRM and only then
  learned it. The stakes screen's header now carries
  `BREAK_GATE_LORE` ("Dispatch (B10): only your leader or a
  command-rank officer may confirm a break."), rendered in both
  branches of the screen, fleet or no fleet. The manager's
  refusal is unchanged — the screen now says beforehand what
  the refusal used to say afterwards.
- **NEW-2 — An armed buy-off whose record closes mid-window
  speaks.** In `onChat`'s buy-off branch, a record closed
  between arming and typing (lifted, broken, bought off by a
  factionmate) returned in silence — the line was already eaten
  from chat, no message, no panel. The branch now judges the
  target through `buyoffTargetGone` (absent OR no longer open)
  and, when gone, messages "That blockade is gone - no offer
  sent." and reopens the theirs panel — the same courtesy the
  run branch already gave its closed-port race.

91/91 tests per variant (89 from 1.0.8 + 2 new FlowFixTest
pins: the gate lore names leader / command-rank officer / B10;
`buyoffTargetGone` covers absent, CLOSED, ACTIVE and TRANSIT
records). Staged only — NOT deployed.

## Changelog — 1.0.10 (2026-11-29, shipped-code audit fix — fix all 40)

The fresh full audit of the shipped 1.0.9 code re-verified all
11 prior findings CLOSED and found 2 new SMALL defects, both
fixed in 1.0.10 / 1.0.10-hybrid1 (both variants, sources
byte-identical except plugin.yml version/API lines, as always):

- **NEW-1 — Non-finite amounts pass the positivity gate.**
  `Double.parseDouble` accepts "NaN" and "Infinity", and NaN
  slips past both `amount <= 0` and `balance < amount` (both
  comparisons are false for NaN), so a NaN buy-off offer could
  be created and persisted, and `premiumPayout` propagated NaN
  (`Math.max(0, NaN)` is NaN) into a run's treasury draw. The
  fix is one shared rule at the layer both legs funnel through:
  `BlockadeMath.amountSane` (finite AND positive), judged in
  the manager at `offerBuyoff` (replacing the bare `<= 0`
  check), at `resolveRun` (refused before any run record is
  written), and at `acceptOffer` — so an offer persisted by a
  pre-1.0.10 build carrying an unreal amount can never reach
  the transfer. The settlement lift's informational indemnity
  is sanitized the same way for its gazette line (it moves no
  money; Factions settles it). All four parse sites (hub chat
  buy-off/run, text buy-off/run) judge by the same rule up
  front, which also closes the carried secondary point: a
  non-positive buy-off amount typed in chat no longer renders
  a live CONFIRM screen — the refusal comes at entry, not only
  at send.
- **NEW-2 — Stale-row navigation clicks silently no-op.** The
  row doors `detail:` / `theirdetail:` / `pooldetail:` /
  `breakconfirm:` resolved the record by id and returned in
  silence when it was gone. Closed records persist in the
  store, so the doors now judge through `recordGone` (absent
  OR no longer open — the one judgement, which
  `buyoffTargetGone` now delegates to) and, when gone, speak
  ("That blockade is gone.") and hand back the parent list
  (ours / theirs / pools / theirs) — the courtesy the 1.0.9
  buy-off race fix established, extended to navigation.

96/96 tests per variant (91 from 1.0.9 + 5 new pins:
BlockadeMathTest's sane / non-positive / non-finite amount
sets, FlowFixTest's `recordGone` coverage and the
buyoff/navigation shared-judgement pin). Staged only — NOT
deployed.

## Changelog — 1.0.11 (2026-11-29, code-quality pass — behaviour-preserving)

Tyler's order: "optimize the code and make it legible for agents
and humans." No design number moved, no semantics changed, no
surface changed; commands, permissions, config keys and
persisted data keys are frozen. Both variants, sources
byte-identical except plugin.yml version/API lines, as always.

Optimized (measured, scratch benchmarks against the shipped
patterns - not estimates):

- **Daily grievance no longer re-scans all run history per
  pair.** `dailyGrievance` tested every (record x neutral) pair
  against the ENTIRE runs list, which is never pruned - cost
  grew with total server history. Today's caught runner keys
  are now collected once per cycle and the pairs test only
  those. The per-pair predicate is byte-for-byte the shipped
  one (same day/caught/substring test, same outcomes). At
  20,000 historical runs / 30 records / 10 neutrals the scan
  step measured ~393 ms before, ~14 ms after, identical
  results.
- **NPCs hook manager calls are cached.** `NpcsHook
  .callManager` ran `Class.getMethods()` - a fresh full
  method array - on every call (~30 us measured vs ~0.3 us
  for a map hit), and hub renders plus the daily cycle make
  dozens of calls. Resolved methods are now cached by name +
  arity + argument runtime types; resolution semantics are
  unchanged (first name+arity match, invoke failure reads as
  null, unresolved names are NOT cached so a late-enabling
  sibling still resolves).
- **Hub renders stop repeating per-row scans.** The THEIRS
  panel computes a port's choked capacity once per render
  (was: once per row, each re-scanning the port's blockades);
  the reinforce/contribute pickers collect the record's
  committed ship ids into one set per render (was: a stream
  scan per berthed row). The manager's commit family resolves
  requested hulls through one by-id index with first-match /
  first-occurrence-wins semantics identical to the nested
  loops they replaced.

Legibility:

- `BlockadeRecord.onStation()` names the ACTIVE-or-DECAYING
  state pair that effectiveness (B4) and grievance (B9) judge
  by; both call sites use it (pinned by BlockadeRecordTest).
- Fully-qualified inline references removed where the import
  already exists (HookLatch x3, BlockadeMath x2, ZonedDateTime,
  java.nio.file.Path x2); `resolveRun` computes the
  premium-claimable verdict once instead of twice.
- One dead line removed: a second `if (!r.open()) continue;`
  in the daily upkeep loop, unreachable behind the identical
  guard above it.
- `VaultHook`'s class header described Justice's fines and
  bail - a copy-paste from that plugin. It now describes what
  this hook actually serves (the R72 runner premium). The
  plugin class header no longer carries a stale version
  number.
- ARCHITECTURE.md added at the repo root (entry points,
  manager map, seams, state homes).

Deliberately left alone: `BlockadeData.openUnderWar` (no
production caller, but a member of the data layer's symmetric
lookup family and pinned by the codec test);
`BlockadeMath.pooledShipCount` and `belligerentGrievance`
(test-only, but they ARE the SPEC pins for the R69 pooling
worked example and the B9 belligerent invariant);
`BlockadeMath.amountSane` remains the ONE amount-sanity rule
at the manager gates - not forked, not moved.

98/98 tests per variant (96 from 1.0.10 + 2 new
BlockadeRecordTest pins for the onStation truth table). No
existing test touched. Staged only — NOT deployed.
