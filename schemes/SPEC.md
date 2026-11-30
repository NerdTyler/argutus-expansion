# ArgutusSchemes — SPEC (DESIGN chapter, Tyler approved the system 2026-11-27; spec of record — implementation wave to be scheduled with/after the Phase 9 espionage runtime; all numbers DESIGN DEFAULTS awaiting Tyler / the balance audit)

Schemes are espionage's offensive half. Phase 9 espionage
(NPCs SPEC §25.11) is the EYES: access, intel, fog. Schemes are
the HANDS: slow, deniable operations run over days against a
named target, powered by the access espionage already built.
This spec is a CONSUMER of §25.11 in the same posture as Crown
§C12.9 ("consumer, never a rebuild"): it builds no access model,
no agent-placement system, no counter-intelligence engine. It
cites them and spends them.

Implementation home: the Factions tree (schemes are a faction
act, surfaced in /f beside war and espionage), reading NPCs
§25.11 access state, Crown's claim and legitimacy ledgers,
Justice's evidence machinery, and NPCs politics math through
their existing hooks. No new plugin.

## S0. The law (governs every section)

- **Crown §C0 applies verbatim:** it must happen to the player
  or pay the player — never require maintenance. A scheme is
  STARTED once and RIDDEN: it advances on the daily cycle with
  no daily input, no feeding, no check-in chore. The schemer's
  decisions are initiation, abort, and (where a section says
  so) one execution confirmation. Anything that would ping the
  schemer mid-game to go fix the scheme is OUT by definition.
- **Espionage boundary (§25.11 is explicit):** the espionage
  runtime's mission list contains NO assassination and this
  spec does not add one to it. Assassination exists ONLY as a
  scheme (§S7) — a faction-level operation with a named human
  authorizer, never an agent's routine mission. The distinction
  is the accountability: missions are deniable errands; schemes
  are policy.
- **Legitimacy moves ONLY as Crown ledger events** (Crown §C4:
  derived, read-mostly, NO API path adds legitimacy outside the
  event ledger — tested invariant). Schemes file events into
  that ledger; nothing in this spec writes a legitimacy number.
- **Discovery produces Justice evidence, not scheme verdicts**
  (§S9): a blown scheme becomes evidence records, grievances
  and cases inside ArgutusJustice's own machinery (SPEC §J3).
  This spec decides what a scheme DOES; Justice decides what
  can be PROVEN and what it costs in court.
- **Citizen death is permanent** in this stack. Any scheme that
  can kill is priced, gated and consequenced on that basis
  (§S7). There is no respawn discount and no undo.
- **Zero-notification:** a scheme's existence, progress and
  success are invisible to the target (§C12.9's spirit: secrets
  are not announced). The target learns only through their own
  counter-intelligence (§25.11), their own HUNT counter-scheme
  (§S3.4), or the consequences arriving.

## S1. What a scheme is

A SCHEME is a persisted operation record: {schemer faction,
authorizer (the player who started it, or DIRECTOR for an NPC
faction under §S10), scheme type (§S4–§S7), target (a faction,
plus a target object: a claim, an officer/notable citizen, a
faction's legitimacy, a citizen leader/officer), agent asset
(§S2), stage, accumulated progress, accumulated exposure,
funding source, started day, state}.

STATES: RUNNING → (READY → EXECUTED) | ABORTED | EXPOSED |
SPENT. A scheme advances one stage-step per daily cycle
(§S3.1). READY means the operation can fire; some types fire
automatically at READY (Undermine's drip is continuous, §S6),
others hold at READY until the authorizer confirms execution
(Assassination, §S7 — the knife never falls on a timer the
authorizer forgot). EXECUTED = the effect landed; the record
then decays into the exposure tail (§S9.2) before going SPENT.
ABORTED = the authorizer pulled it: progress is lost, the
agent asset is withdrawn (or burned, §S2.3), a small exposure
residue remains — aborting is safer than being caught, never
free. EXPOSED = discovery with attribution (§S3.3): the
scheme dies and its consequences fire against the SCHEMER.

CONCURRENCY (all DESIGN DEFAULTS): a faction runs at most
`schemes.max-active-per-faction` (2) schemes at once, and at
most one scheme per (type, target faction) pair. Schemes are
deliberate acts of state, not a production queue.

## S2. Prerequisites & assets

### S2.1 Access — cited, never rebuilt

Every scheme type names a minimum §25.11 ACCESS LEVEL inside
the target faction: RESIDENT (public facts), WORKER (treasury
band, stockpiles), DESK/OFFICER (garrison strength, plots,
faith/ideology state). The access comes from an agent already
planted under §25.11's rules; this spec reads the access level
and its accuracy band and builds nothing. If access degrades
(agent caught, cover blown, §25.11 counter-intelligence), a
running scheme PAUSES (no progress, exposure still accrues at
the base rate — a headless network is a liability, not a
shield) until access is restored or the authorizer aborts.

### S2.2 The agent asset

A scheme rides ONE named asset:
- **A citizen spy** already in place under §25.11. The scheme
  consumes that agent's availability (an agent running a
  scheme cannot also run §25.11 missions — one pair of hands).
  If the scheme is EXPOSED, the agent is the one caught (§S9).
- **The player personally.** A player authorizer may run a
  scheme as their own asset (no planted agent required, access
  treated as RESIDENT plus whatever their faction's agents
  provide — the player is a tourist, not a resident). Personal
  participation is FASTER (progress modifier, config) and far
  more dangerous: exposure attributes instantly and personally
  — the grievance names the player, and if the scheme is
  Assassination the atrocity record names them too (§S7.4).
  A player is never a scheme's TARGET-victim (§S7.1) and never
  loses their character to a scheme; the risk they take is
  political, not mortal.

### S2.3 Funding

Schemes cost money over time (bribes, forgers, safehouses,
gifts): a per-day upkeep drawn from the schemer faction's
treasury (faction schemes) — transfers and burns under the
stack's normal money discipline, NO spawned funds. A scheme
whose upkeep cannot be paid STALLS (no progress) and after
`schemes.unpaid-grace-days` (DESIGN DEFAULT 3) collapses as
ABORTED with the agent asset burned (an unpaid network talks).
Upkeep is the scheme's main brake: deniable operations are
expensive precisely so they stay rare.

### S2.4 Authority to scheme

Starting a scheme requires the faction's scheme authority:
the leader, or an officer holding the config permission node
(`schemes.officer-rank`, DESIGN DEFAULT: senior officer
ranks). The authorizer is recorded on the scheme record and
in the faction ledger — deniability is outward-facing only;
inside the faction, someone signed. For NPC factions the
authorizer is the Director acting under §S10's law.

## S3. The engine (`SchemeMath`, pure logic, tested with the implementing build)

### S3.1 Progress

Per daily cycle, a RUNNING scheme gains progress:
`progressStep(access, agentQuality, fundingPaid, targetAlertness)`
— access above the minimum accelerates; a personal-participation
scheme accelerates more (§S2.2). Each type names a progress
THRESHOLD (in points) at which it reaches READY (§S4–§S7
config). Progress is invisible to the target (§S0).

### S3.2 Exposure accrual & discovery

Per daily cycle, a RUNNING scheme also accrues EXPOSURE:
`exposureStep(base, typeRisk, targetCounterIntelligence,
governmentDefenses)` where targetCounterIntelligence is the
target's §25.11 posture (sweep staffing, investigator desks,
double-agent coverage — cited values, not new ones) and
governmentDefenses applies §25.11's named defenses (Fascist
National Unity loyalty checks raise exposure; Technocracy
surveillance raises sweep efficiency — both cited from §25.11,
not re-derived here). When accrued exposure crosses the
type's discovery threshold, a DISCOVERY ROLL resolves
(`discoveryRoll`): outcomes, in order of severity —
1. **Quiet failure** (the operation collapses, no attribution:
   the forger vanishes, the officer stops answering). Scheme
   ends; agent asset survives on a config chance.
2. **Discovery without attribution** (the target learns a
   scheme of this TYPE was running against them — they see the
   wound, not the hand). Target gains a suspicion record and a
   HUNT discount (§S3.4); no grievance (nothing provable).
3. **Exposure with attribution** (the hand is named). §S3.3.

Discovery risk is PER-STAGE in effect: because exposure
accrues daily against a threshold, long schemes are
cumulative-risk schemes — the math's shape, stated plainly so
the audit can test it: expected lifetime falls as target
counter-intelligence rises, and no config makes a scheme
against a swept, surveilled target safe.

### S3.3 Exposure with attribution — the inversion

EXPOSED schemes invert: every scheme type carries an exposure
clause (§S4–§S7) that fires against the schemer — legitimacy
ledger events (Crown §C4), grievances (Factions diplomacy;
a grievance is evidence-backed diplomatic fact, and where the
scheme touched faith, Faith §F11.1's evidence rules apply),
and Justice evidence (§S9). Attribution is what converts a
scheme from weather into history: EXPOSED schemes are entered
in the Annals (ArgutusCore — cited; the chronicle is not a
highlight reel, §30.10's pattern). Unexposed schemes are never
Annals-entered as schemes; only their effects exist in the
world.

### S3.4 Counter-schemes

The target's standing defense is §25.11 counter-intelligence
(sweeps, double agents — cited; a turned agent feeds the
scheme FALSE progress: `SchemeMath` reads the §25.11
double-agent flag and converts progress steps into exposure
steps — the cruellest outcome in this spec is a scheme that
"progresses" beautifully into a courtroom). On top of that,
one ACTIVE counter-scheme exists:

- **HUNT** (defensive scheme): a faction that suspects it is
  being schemed against (suspicion sources: a discovery-
  without-attribution event, Desk-access espionage reporting
  "unusual activity") runs HUNT against a suspected schemer
  faction (or UNSPECIFIED — slower, dearer). **Both postures
  are lawful (R60, Tyler 2026-11-27):** a faction may also run
  HUNT BLIND, on standing paranoia with no suspicion record at
  all — paranoia is a posture a court may simply hold. The
  tradeoff is priced, not prohibited (DESIGN DEFAULTS): blind
  HUNT costs MORE (`schemes.hunt-blind-cost-mult`, default
  1.5×) and its discovery pressure runs WEAKER
  (`schemes.hunt-blind-pressure-mult`, default 0.6×) than a
  suspicion-backed HUNT pointed at a named suspect — hunters
  with a scent ride faster than hunters sweeping the dark.
  HUNT adds a daily discovery-pressure term against every
  scheme that faction runs against the hunter, and on a
  discovery it FORCES the attribution outcome (skips outcome 1,
  weights outcome 3). HUNT is the only scheme an NPC faction
  may run against a player faction (§S10). HUNT itself is
  invisible to the schemer — hunters don't announce.

## S4. FABRICATE CLAIM — the forged pedigree

**Relation to Crown §C2 (read first):** fabricated claims
ALREADY exist in Crown as a faction-level claim PROJECT —
months, cost, attribution risk — and §C2 states espionage
"accelerates/improves it when espionage ships." This scheme
IS that acceleration, formalized: the §C2 project remains the
baseline path (no agents, slow, safe-ish); the SCHEME is the
agent-run form (faster, quality-tiered, dangerous). A faction
runs one or the other against a given claim, never both
(the project and the scheme are two speeds of one road —
QS5 asks Tyler to confirm this reading).

- **Requires:** WORKER access in the target faction (the
  forgers need the target's records, seals, census paper).
- **Product:** a Crown claim on a named target claim, created
  in Crown's claim store through Crown's own claim API
  (cited — claims, their pressing CB, expiry and renewal are
  §C2's objects; this spec mints one with a `fabricated` flag
  and a quality tier, nothing more).
- **Quality tiers** (by final progress overshoot, config
  bands): **CRUDE** (pressing CB at reduced strength — war
  score cost discount halved, annexation at peace NOT allowed:
  a crude forgery buys a raid's excuse, not a province),
  **PLAUSIBLE** (full pressing CB; annexation allowed),
  **COMPELLING** (plausible + reduced occupation friction as
  §C2's genuine claims, and the claim survives its first
  exposure roll — §S4 exposure — once). Genuine claims
  (demographic/holy/historical, §C2) remain strictly better:
  they cannot be "exposed" at all, because they are true.
- **EXPOSURE (the inversion):** if the scheme is exposed
  before completion, the claim never exists and §S3.3 fires.
  If a COMPLETED fabricated claim is later exposed (the
  target's HUNT, a turned agent's confession, a Justice
  investigation reaching the fabrication evidence — §S9.2's
  tail), the claim is DESTROYED in Crown's store, and:
  - the fabricator takes a legitimacy ledger event (Crown §C4)
    sized as an unconstitutional-seizure-class entry;
  - the victim receives a **Justice-grade grievance**: a §J3
    evidence record of the fabrication (forged documents are
    physical traces with named witnesses — the strongest
    evidence class Justice has), usable in court and citable
    as casus belli evidence in Factions' declaration flow;
  - wars already fought on the claim are NOT unwound and the
    annexation is NOT voided (history stands — the dead stay
    dead) — **instead, exposure grants the victim an
    ANNEXATION-GRADE casus belli against the fabricator
    (R55, Tyler 2026-11-27: "casus belli to get the land back
    or more")**: a standing, recorded war justification whose
    war goal is NOT limited to recovering the annexed land —
    the victim may prosecute it as a full annexation war in
    its own right, taking the stolen land back or taking other
    land instead, as the war goes. The forgery's price is not
    restitution; it is a license for the victim to answer in
    kind, at scale, whenever they choose (the CB persists
    until answered or formally renounced in diplomacy).
  Justice §J4's line on fabricated evidence — "discovered
  fabrications stain twice" — is the design's own precedent
  for this asymmetry: forging is the one scheme whose exposure
  is worse than its success is good.

## S5. SWAY / TURN — the bought officer

- **Target:** ONE foreign officer or citizen notable (a named
  citizen with rank or standing — the §25.9 politics cast).
  Citizen targets are swayed covertly, as below. PLAYER
  officers are never loyalty-drifted — players have free will
  and a keyboard — but they may be approached through the
  OVERT BRIBE variant (R56, below): the offer is shown, and
  the decision is the player's own.
- **Requires:** DESK/OFFICER access (you cannot buy a man you
  cannot reach) and the highest per-day upkeep of the
  non-lethal schemes (gifts are transfers to the target's
  purse — the money goes somewhere real, and a Miser notices
  a fattening purse: §25.9's coup-pressure inputs read purses,
  and so does the target's counter-intelligence — a turned
  officer living beyond his wages is a §J3 trace).
- **Effect while running:** the target's loyalty (the value
  Crown §C4 names as a legitimacy OUTPUT read by coup math,
  and §25.9's `PoliticsMath.coupChance` cohesion terms) drifts
  toward the schemer by `swayStep` per cycle. The drift is an
  input into §25.9's existing math — this spec moves the
  needle; `PoliticsMath` decides what the needle means.
- **At READY — TURN resolves:** the officer is TURNED. A
  turned officer is a dormant asset: on a trigger the schemer
  chooses (a coup attempt per §25.9, a civil war per §25.9, a
  war involving their faction, or the authorizer's direct
  activation) the officer DEFECTS — joins the schemer faction
  (with their household; §28 family machinery cited) or, if
  defection is impossible, sabotages from inside for one cycle
  (garrison stand-down at their post — expressed through the
  military system's existing garrison terms, cited, not a new
  combat rule) and then flees or is caught (§S9 decides which,
  by the exposure tail). A turned officer may instead be held
  indefinitely as a listening post (the scheme goes SPENT, the
  officer becomes a §25.11 agent asset for the schemer — the
  two systems shake hands and part).
- **Immunities (hard rules):** KIN never plot against kin —
  a target who is kin to the schemer-authorizer's LINE under
  the §28.11/§28.13 bloodline machinery is IMMUNE (family
  loyalty is mechanical in this stack, and schemes do not
  repeal it). AMBASSADORS are immune while accredited (§28.12:
  diplomatic immunity — a swayed ambassador is a contradiction;
  attempting it and being exposed is the highest-class
  grievance, §28.12's own rule). PRIVILEGED HOSTAGES (§28.14)
  are immune — they are not officers of the host court for
  scheme purposes, and targeting one is treated as targeting
  the hostage class itself (§S7.4's weights apply to the
  exposure).
- **EXPOSURE:** the officer, if he has taken money, is
  compromised in BOTH directions — exposure burns him (his
  faction's Justice takes him; §S9) and the schemer takes
  §S3.3's inversion; the target faction's officer corps gains
  an INOCULATION window (config days) during which sway
  exposure accrual against it doubles — a court that has
  caught one bought man checks every purse.
- **THE OVERT BRIBE — players (R56, Tyler 2026-11-27).** A
  scheme against a PLAYER officer never touches his loyalty
  value; instead, at READY the scheme resolves as an OFFER
  delivered to the player in the open (GUI panel + text
  parity, §S13's surfaces): the price (a purse transfer, real
  money from the schemer faction's treasury — transfers,
  never faucets) and the ASK, stated in plain terms — the
  same menu a turned citizen performs: defect to the schemer
  faction, stand a named garrison down for one cycle, or serve
  as a listening post for a stated term. The player ACCEPTS
  or REFUSES as a free act; nothing about the player's
  character, record or standing is altered by the scheme
  itself. **Acceptance** pays the price, performs the ask
  through the ordinary machinery (defection is a membership
  act; a stand-down is a garrison order the player himself
  issues; a listening post enrolls him as a §25.11 agent
  asset with his knowledge), and leaves a RECORD: the offer,
  the price and the acceptance are entered in the scheme
  record — sealed while the asset serves, and §S9.2's
  evidence tail applies to it exactly as to a citizen's
  compromise (a bribed player is discoverable history, never
  retroactively secret). **Refusal** costs the schemer the
  attempt entire: the scheme is SPENT, its upkeep is sunk, and
  the refusing player holds the offer record — he may report
  it to his faction (making the approach attributed FACT in
  his court at once) or sit on it. A player may also accept
  and then betray the arrangement in play; the stack does not
  police his conscience, only the record of what was promised
  and paid (§S9 decides what courts make of it).

## S6. UNDERMINE — the slow poison

- **Target:** a rival faction's legitimacy itself.
- **Requires:** RESIDENT access only (rumor needs no desk) —
  the cheapest scheme to start, the slowest to matter.
- **Effect:** continuous, not threshold-fired: each daily
  cycle the scheme files ONE small negative event into the
  TARGET's Crown legitimacy ledger (§C4 — cited; the event's
  recorded cause is generic weather: "corruption whispers",
  "court scandal", "clergy criticism" — the ledger records
  causes, and a deniable scheme's cause is a lie the ledger
  cannot tell from truth, which is precisely what makes the
  ledger's OTHER rule matter: events are capped). Caps (all
  DESIGN DEFAULTS): undermine events are limited to
  `schemes.undermine.max-events-per-window` per rolling
  window and a total erosion floor — Undermine alone can
  never push a faction below `schemes.undermine.floor`
  legitimacy; it softens a rival for real blows (war, scandal,
  a pretender per §C4) and feeds §C3/§25.9 coup fuel at the
  margins. It is weather-making, not murder.
- **Faith flavor:** against a THEOCRACY, undermine events file
  against the §C4 faith-sanction input line (heresy whispers
  erode the sanction first) — same math, the ledger line
  differs (Faith marks it, Crown prices it — §30.10's pattern).
- **EXPOSURE:** accumulated deniability collapses at once:
  the schemer takes ONE attributed scandal event (Crown §C4)
  sized larger than any single undermine tick (DESIGN DEFAULT:
  equal to `schemes.undermine.exposure-multiple` × the median
  tick), the target's legitimacy is NOT refunded (the whispers
  were believed; exposure proves malice, not innocence), and
  the target gains a grievance. Undermine is the scheme whose
  exposure hurts the schemer more than its success ever hurt
  the target — by design, so it stays a spice and not a diet.

## S7. ASSASSINATION — the knife

The gravest scheme. Read §25.11's boundary first (§S0): this
is not an espionage mission and never becomes one.

### S7.1 Targets

A named CITIZEN leader or officer of a foreign faction:
a faction leader, an heir in a succession line (§28.13), a
senior officer, a pretender (§C4 — killing a pretender is a
legitimate, if ugly, use: it removes the claimant record's
living anchor). CITIZENS ONLY — **a scheme can never target a
player character.** Players die by gameplay (war, Justice
execution under law, their own risks), never by a menu another
player rode for a fortnight. A scheme record naming a player
UUID as victim is invalid at initiation (tested invariant).

### S7.2 Requirements

DESK/OFFICER access (the knife must know the household's
rhythms); the longest progress threshold and the highest
upkeep of any scheme; the highest per-cycle exposure accrual;
and a named human authorizer (§S2.4) — an NPC faction's
Director may authorize only under §S10's law (never against
player factions). At READY the scheme HOLDS for its final
human gate — in one of two forms, chosen per scheme at
initiation (R59, Tyler 2026-11-27):
- **CONFIRM-AT-READY (default):** execution requires the
  authorizer's explicit confirmation at READY (GUI + text
  parity, §S13) — a hand on the knife at the moment.
- **PRE-AUTHORIZED:** the authorizer signs the execution at
  initiation ("fire when ready"); when the scheme reaches
  READY it executes on that cycle with no further act. A
  ruler may pre-authorize — the signature is still his.
Either form is a SIGNED ACT in the scheme record: who
authorized, in which form, and when are recorded at
initiation and are part of what §S9.2's evidence tail can
find. The gate's shape is a choice; its existence is not —
an assassination with no named human signature anywhere in
its record is invalid at initiation (tested invariant), in
both forms.

### S7.3 Success

The victim DIES. Permanently — citizen death in this stack
has no respawn, no clone, no undo (§S0). The death presents as
the cover story (accident, illness, a fall — the scheme record
keeps the truth; the world sees weather) unless/until the
exposure tail (§S9.2) attributes it. Succession fires through
the ordinary machinery: §25.9's per-government succession,
Crown §C4's succession-smoothness legitimacy inputs (a leader
dying mid-reign is a ledger event whether or not anyone knows
why), §28.13 lines and heirs. The scheme's strategic value is
exactly the stack's existing death machinery — this spec adds
a cause, not a consequence engine.

### S7.4 Attribution — the worst entry class

If assassination is attributed — at exposure, or later through
§S9.2's evidence tail (a cold case closing: §J3's
`coldCaseProgress` means an assassination is never safely
deniable FOREVER; traces decay on `JusticeMath.traceFreshness`
half-lives but witnesses and the caught agent do not decay) —
the consequences are atrocity-class, benchmarked against the
stack's own weight table (`FosterMath.harmWeight`, NPCs
§28.14: PRIVILEGED_HOSTAGE 100 > NAMED_KIN 80 > CIVILIAN 50 >
SOLDIER 30):

- The victim is a NAMED leader/officer: atrocity weight at the
  **NAMED_KIN class (80)** against the schemer faction and,
  if personally participated (§S2.2) or the authorizer is
  identified, the authorizer personally — infamy, outlaw
  consequences and grievances per §13.1's atrocity machinery
  (cited; war softens nothing by default there, and neither
  does peace here).
- If the victim was a PRIVILEGED HOSTAGE or an accredited
  AMBASSADOR, the **100 class** applies — §28.14 names
  executing a privileged hostage "the single worst ledger
  entry the system has"; assassinating one inherits that
  sentence verbatim.
- The victim's HOUSE gains a grievance at maximum (§28.14's
  pattern: house grievance at maximum, a permanent grievance
  casus until answered) and coalition sympathy (Crown §C5's
  threshold math reads the infamy).
- If the victim shared a FAITH with third-party factions, the
  atrocity enters the faith-filtered atrocity ledger that
  Faith §F11.1's persecution CB reads — an attributed
  assassination of a co-religionist is casus belli evidence
  for every faction of that faith, not only the victim's.
- Against a THEOCRACY, killing its leader-priest is also a
  faith offense (the ecclesiastical court's jurisdiction,
  §J4) — the political and religious cases run in parallel.

### S7.5 Non-targets and the own-citizen line

Schemes are FOREIGN only. Killing your OWN citizens is not a
scheme — it is the Dread track (§13.2, cited) and the purge
politics of §25.9. A scheme record whose schemer and victim
share a faction is invalid at initiation (tested invariant).
Internal murder wears no deniability in this stack; it wears
Dread, in the open, as designed.

## S8. SABOTAGE — CUT (with reasons)

Sabotage is NOT a scheme type, because the stack already owns
it twice, cleanly, and a third owner would give one act three
attribution rules:

1. **Espionage owns operational sabotage:** §25.11's mission
   list includes *sabotage stockpiles* (bounded loss, fire-risk
   roll, attribution roll) — an agent errand, already specced
   with its counter-intelligence interplay.
2. **War and Justice own project sabotage:** Great Projects
   §30.9 rules that project damage in war is a Factions war
   action, and peacetime wrecking of a project site is a
   property crime running through Justice's evidence/court
   machinery with the §28.5 crime basics as intake.

Granary/project targeting therefore needs no scheme: in war it
is §30.9; in peace it is §25.11's mission or a §J3 crime. What
schemes add — duration, deniability, inversion — is already
the shape of those two systems. CUT, and recorded here so the
audit doesn't re-propose it.

## S9. Exposure, evidence & Justice

### S9.1 The attribution pipeline

Discovery (§S3.2) → attribution roll (the same roll §25.11
uses for its steal-funds mission — cited, one roll for the
whole stack) → on attribution, Justice §J3 evidence records
are created by Justice's own intake: witnesses (the caught
agent is a LIVING witness — the strongest class), physical
traces at the scheme's point of contact (forged paper, gift
money trails, the assassin's access pattern), guard/investigator
observations. Evidence strength is `JusticeMath.evidenceStrength`;
warrants, courts and sentences are §J3–§J5's, unmodified. The
caught agent routes exactly as §25.11 already routes exposed
spies: **trial / prisoner exchange / quiet execution under
existing atrocity law** — executing a spy is ledgered like any
execution (§25.11's words; §13.1 prices it).

### S9.2 The exposure tail

An EXECUTED scheme is not instantly safe: for
`schemes.tail-days` (DESIGN DEFAULT 30) after execution, the
target's investigations (§J3 cold cases, HUNT §S3.4, a turned
agent's later confession under §25.11) may still attribute it,
with probability decaying on the evidence half-life Justice
already defines. After the tail, the record goes SPENT and
only its effects remain in the world. Assassination's tail is
the longest (DESIGN DEFAULT 90 days) and its witness class
never fully decays (§S7.4).

### S9.3 What the schemer's own people see

The schemer faction's authorized ranks see their schemes in
full (§S13). The schemer's CITIZENS see nothing (a citizen
cannot leak what he doesn't know — and the agent asset's own
record shows a §25.11 cover, not a scheme). The Annals see
only EXPOSED schemes (§S3.3). The Gazette prints rumors of
discoveries-without-attribution as flavor (a court scandal
with no named hand — theater, no mechanics).

## S10. NPC factions & the handicap law

The standing handicap law (NPCs §25 head) binds schemes
exactly as it binds espionage and coups: **no offensive
espionage/coups against player factions.** Applied:

- **NPC → NPC:** the full scheme menu, at handicapped cadence
  (scheme progress steps ride the ×0.7 competence factor and
  the every-N-days decision gate of the §25 block — cited
  values) and handicapped concurrency (DESIGN DEFAULT 1 active
  scheme). NPC factions scheming against each other is world
  texture: gazette scandals, a forged claim between two
  Director-run states, an assassination that starts an NPC–NPC
  war through §25.9's machinery.
- **NPC → PLAYER faction:** NO offensive schemes with
  mechanical effect. An NPC faction may run **HUNT** (§S3.4 —
  defense is always legal) and nothing else against a player
  faction. Offensive "schemes" by NPC factions against players
  exist only as FLAVOR EVENTS (§25's own phrase): a gazette
  rumor of a plot, an Advisor briefing line — no progress, no
  exposure, no effect, ever (tested invariant). A player
  faction's citizens cannot be assassinated by an NPC faction,
  full stop; its officers cannot be turned; its legitimacy
  cannot be undermined; no claim on its land can be fabricated
  by a Director.
- **PLAYER → NPC / PLAYER → PLAYER:** the full menu. Player
  factions are the schemers of this world; NPC factions are
  legitimate targets (their handicap is weakness, not
  immunity — §25: "no fenced-off mechanics").
- **Graduation:** a graduated NPC faction (§25.4) sheds the
  block at the config lift rate like every other handicap —
  including becoming a lawful offensive schemer and a lawful
  full target.

## S11. The Director NEVER (addition to §25.7)

Stated as an amendment to §25.7's hard-limits list, in its own
register: **the Director NEVER initiates, funds, advances,
renews or executes a scheme for a player faction, at any
mandate level — OFF, ADVISOR, STEWARD or VICEROY alike.**
Scheming is a signature act of state, in the same class as
§25.7's existing "never declares war": it is the leader's
signature or it does not happen. Two clarifications that do
not soften the rule: an ADVISOR may REPORT a suspected
incoming scheme in the daily briefing (reporting is not
scheming; the briefing already carries threat weather), and a
Director running an NPC faction schemes only inside §S10's
law — the NEVER here governs player factions, the handicap
block governs NPC ones, and neither is config-relaxable
(§25.7's own "never config-relaxed" clause covers this
addition).

## S12. Government & faith modifiers

Modifiers are few, named, and mostly cited rather than new:
- **Fascist National Unity / Technocracy surveillance**
  (§25.11's defenses, cited): raise exposure accrual /
  discovery efficiency for schemes targeting those factions.
- **Republic openness** (new, DESIGN DEFAULT, flagged for the
  audit): schemes against Republics accrue exposure slightly
  slower (an open court is a porous court) but EXPOSURE, when
  it comes, files its legitimacy scandal at a multiple (a free
  press prints it) — one config pair, symmetric by design.
- **Junta/Fascist targets:** Sway/Turn's loyalty drift feeds
  §25.9 governments whose coup base rates are already high —
  no scheme-side modifier; the politics math owns the
  consequence (cited, deliberately not double-counted here).
- **Faith:** a scheme whose authorizer or agent has sworn
  fealty into the target's house (Crown §C1 subject terms;
  Factions' oath-renegotiation records) is OATH-BREAKING when
  exposed — the grievance carries the oath-broken flag, which
  Faith's courts (§J4 ecclesiastical jurisdiction for faith
  offenses) and the target faith's ledger read as an
  aggravator. Desecration-adjacent schemes do not exist
  (temple desecration is a war act under Faith §F11.1's CB
  evidence, not a scheme — stated so nobody files it here).
- **Warband succession (R54, Tyler 2026-11-27):** a Warband
  chief killed by an unattributed knife is read by Warband
  custom as an **open succession brawl**: the succession
  machinery (§S7.3's cited §25.9 path) fires at once and the
  strong sort it out — there is NO atrocity inquest, no
  special unrest reading, no investigation posture the other
  governments' courts would take. Warbands do not care much
  for atrocities, and an unattributed dead chief is a vacancy,
  not a crime scene. (Attribution, if it ever lands through
  §S9.2's tail, prices normally under §S7.4 — the brawl
  reading governs the UNATTRIBUTED case only.)

## S13. Surfaces (INTERFACE LAW — full parity, no exceptions)

- **/f hub gains a SCHEMES page** inside the war/espionage
  surface group: my faction's active schemes (type, target,
  stage bar, exposure band — shown as a BAND, never a number:
  the schemer feels risk the way §C3's peace-pressure display
  shows it, honestly but not exactly), start-a-scheme flow
  (type picker → target picker → asset picker → confirm with
  upkeep quote), abort button, execution confirmation for
  Assassination at READY, incoming-suspicion page (discoveries
  without attribution against us; HUNT start/status).
  Visibility: leader + scheme-authority ranks ONLY (§S2.4) —
  the page does not exist for other ranks (not greyed: absent).
- **TEXT parity:** `/f scheme list | info <id> | start <type>
  <target> [asset] | abort <id> | execute <id> | hunt
  [faction] | hunt off` — full tab completion (types, own
  scheme ids, faction names, asset names), help output in the
  house pattern. Every GUI action has its text twin and vice
  versa; execution confirmation exists in both.
- **ADMIN/RCON:** `/f admin schemes` (all active schemes,
  schemers, targets, states — the god view is an operator
  tool, never a player surface) + `/f admin scheme void <id>`.
- **BLUEMAP:** no scheme layer, ever. Secrets are not map data
  (§C7's fog doctrine: the map is an intelligence product, and
  even estimated layers are public-signal estimates — a scheme
  is neither). Stated as a rule so no future wave adds one.
- Controller parity rides the hub GUI, per the standing law.

## S14. Config (`schemes.*` — ALL DESIGN DEFAULTS, awaiting Tyler / the balance audit)

schemes.max-active-per-faction 2 · npc-max-active 1
schemes.hunt-blind-cost-mult 1.5 · hunt-blind-pressure-mult 0.6
schemes.unpaid-grace-days 3
schemes.personal-progress-factor 1.5 · personal-exposure-factor 2.0
schemes.tail-days 30 · assassination.tail-days 90
fabricate.access WORKER · threshold-points 60 · upkeep 25/day
fabricate.quality crude<40% overshoot / plausible / compelling>100%
  (bands in SchemeMath; crude CB discount factor 0.5, no annexation)
sway.access DESK · threshold-points 50 · upkeep 40/day
sway.inoculation-days 14
undermine.access RESIDENT · upkeep 10/day
undermine.max-events-per-window 1 per 7 days · erosion-floor 35
undermine.exposure-multiple 6
assassination.access DESK · threshold-points 90 · upkeep 60/day
assassination.requires-execution-confirm true (never config-off
  for player authorizers — QS6)
hunt.upkeep 15/day · unspecified-target-factor 0.5
republic.exposure-factor 0.85 · republic.scandal-multiple 1.5
(Upkeep in treasury units/day; all values placeholders for the
audit's economy pass, none Tyler-locked.)

## S15. Math-as-spec — `SchemeMath` (pure logic, tested with the implementing build)

- `progressStep(access, quality, paid, personal)` — daily
  progress; unpaid = 0; paused-access = 0.
- `exposureStep(type, targetCI, govDefenses, huntPressure)` —
  daily exposure; double-agent flag converts progress to
  exposure (input from §25.11, cited).
- `discoveryRoll(exposure, threshold)` → QUIET_FAILURE /
  UNATTRIBUTED / ATTRIBUTED bands.
- `claimQuality(progressRatio)` → CRUDE / PLAUSIBLE /
  COMPELLING (§S4 bands).
- `swayStep(officer, giftsPaid, inoculation)` — loyalty drift
  fed to §25.9's inputs; kin/ambassador/hostage immunity
  checked BEFORE the step (immune target = invalid scheme).
- `undermineTick(ledgerState, window)` — files at most the
  capped events; floor enforced inside the tick.
- `tailAttribution(daysSince, evidenceClass)` — decaying
  attribution chance on Justice's half-life (cited constant).
- INVARIANTS (tested): no scheme record may name a player
  UUID as an assassination victim; no scheme may have schemer
  == victim's faction; no legitimacy value is written by this
  module (ledger events only); NPC-schemer vs player-target
  offensive schemes resolve as flavor (no state change);
  Director initiation for a player faction is rejected at the
  API, not merely unprompted.

## S16. Tests (build-time, both variants)

Lifecycle (RUNNING→READY→EXECUTED; abort residue; unpaid
collapse burns the asset); access pause/resume; discovery band
distribution under CI extremes (a swept Technocracy is a
graveyard; an unswept target is not safe, only safer);
double-agent conversion (progress becomes exposure);
fabricate quality bands + exposure inversion (claim destroyed,
grievance evidence created, pressed war not unwound); sway
immunities (kin, ambassador, hostage — initiation rejected);
sway→coup input wiring (drift reaches PoliticsMath inputs,
scheme module computes no coup itself); undermine caps/floor
(never below floor, window cap holds); assassination gates
(confirm required, citizen-only, foreign-only invariants);
atrocity benchmarking (attributed leader kill files at
NAMED_KIN weight; hostage/ambassador at 100); handicap law
(NPC→player offensive = flavor no-op; HUNT allowed; cadence
×0.7 applied); Director NEVER (initiation rejected at every
mandate); zero-notification (no event, message or map change
reaches the target on initiation/progress/success).

## OPEN QUESTIONS for Tyler — RULING PASS 2 (Tyler, 2026-11-27): ALL RESOLVED

- **QS1 — Warband assassination reading:** a Warband chief
  killed by an unattributed knife — in a challenge culture,
  does the faction read the death as a (brutal) succession and
  move on with LESS unrest than other governments, or is that
  a flavor too far? Spec currently treats all governments'
  unattributed deaths identically (succession weather only).
  **RESOLVED (R54, Tyler 2026-11-27): the brawl reading.**
  "Open succession brawl, war bands dont care much for
  atrocities usually." §S12 carries the rule: an unattributed
  dead Warband chief is a vacancy, not a crime scene — the
  succession fires at once and there is no atrocity inquest.
- **QS2 — Forgery discovered after annexation:** spec keeps
  annexed land in the annexer's hands (history stands) with a
  permanent grievance CB for the victim line. Alternative:
  exposure voids the annexation at the next peace. Which
  injustice do you want?
  **RESOLVED (R55, Tyler 2026-11-27): neither restitution nor
  a mere grievance — a license.** "It just gives casus belli
  to get the land back or more." §S4 now grants the victim an
  ANNEXATION-GRADE CB whose war goal is not limited to the
  stolen land; the annexation itself is never voided.
- **QS3 — Swaying players:** spec bars Sway/Turn against
  player officers outright (citizens only). A softer variant —
  sway attempts on players become OVERT bribe offers the
  player can accept/refuse/report — is possible but changes
  the system's secrecy shape. Citizens-only, or the overt
  variant for players?
  **RESOLVED (R56, Tyler 2026-11-27): the overt variant.**
  Players are approached with a visible OFFER and decide for
  themselves; §S5 designs the surface, the acceptance acts,
  and the record. Silent loyalty-drift against players
  remains impossible.
- **QS4 — Concurrency:** 2 active schemes per faction
  (1 for NPC factions) is a guess at the right rarity. More
  makes scheming a ministry; fewer makes it a coronation-only
  act. Your call on the temperature.
  **RESOLVED (R57, Tyler 2026-11-27): the caps stand** —
  2 active schemes per faction, 1 for NPC factions.
  No design change.
- **QS5 — Fabricate Claim vs the §C2 project:** spec reads
  the scheme as the powered form of Crown §C2's existing
  fabrication project (one road, two speeds, never both on
  one claim). Confirm or replace — if the project should die
  and only the scheme remain, §C2 needs the amendment, not
  this spec.
  **RESOLVED (R58, Tyler 2026-11-27): confirmed.** One road,
  two speeds — the §C2 project XOR the scheme against any
  given claim, never both. No design change.
- **QS6 — Assassination's human gate:** spec requires the
  authorizer's explicit execution confirmation at READY and
  marks it never-config-off for player authorizers. Confirm
  the gate is Tyler-law, or should a leader be able to
  pre-authorize ("fire when ready") and own the result?
  **RESOLVED (R59, Tyler 2026-11-27): both forms are law.**
  A ruler may PRE-AUTHORIZE at initiation; confirm-at-READY
  remains the default. §S7.2 designs the per-scheme option —
  either way the authorization is a signed act in the record.
- **QS7 — HUNT without suspicion:** spec allows blind HUNT at
  full cost (paranoia is a posture). Should blind HUNT exist,
  or must a faction hold at least a suspicion record before
  its hunters ride?
  **RESOLVED (R60, Tyler 2026-11-27): BOTH modes are legal.**
  Blind standing HUNT and suspicion-backed HUNT coexist;
  §S3.4 prices the difference (blind costs more, pressures
  weaker — DESIGN DEFAULTS).

## S17. Audit-fix record — 1.0.1 / 1.0.1-hybrid1 (2026-11-28, STAGED not deployed)

Implements the Schemes lane of Tyler's 2026-11-28 audit-fix sweep
(audit: ~/workspace/argutus-audit-2026-11-28.md). No locked design
number or mechanic changed; the bribe money path (verified SAFE by
the audit — withdraw → checked deposit → refund-on-failure) was
not touched.

- **HIGH-1 (hooks):** every hook (Factions, Crown, Justice, NPCs,
  the NPCs espionage seam, Vault) was lazy-starvable + cache-first;
  CrownHook was additionally a verified null-seam (a null
  manager() mid-enable NPE'd into a permanent "absent" latch).
  All hooks now resolve through the shared HookLatch state machine
  (hook/HookLatch.java, hook/RetryableHook.java — the ArgutusNPCs
  1.4.2 pattern): transients (target absent / not yet enabled /
  manager() null or throwing) NEVER latch and retry on next use;
  only a genuine post-enable reflective signature failure
  hard-caches, logged with a distinguishing HARD-FAILED line.
  Enable-path available() calls can no longer poison state.
  VaultHook's one-shot `tried` latch (froze "no economy provider
  registered yet" forever) is gone the same way. NpcsHook's
  record-shape probe now latches only when the id() accessor
  actually resolved.
- **MED-7 (daily watermark):** the scheduler stamped
  lastDailyDate BEFORE the cycle body and the body's own save
  persisted it, so a partial cycle read as done. Now the stamp
  advances only after the body fully succeeds
  (logic/DailyStamp.java: due / stampAfterSuccess); a body
  exception is logged, the day stays un-done, and the next check
  retries it. Saves inside the body persist the OLD stamp.
- **MED-8 (atomic saves):** SchemesStore.save() writes a sibling
  temp file and atomically renames it onto schemes.yml (plain
  replacing move as fallback) instead of writing directly onto
  the live file.

Tests: 50 per variant (was 36) — +HookLatchTest 6, +DailyStampTest
5, +SchemesStoreTest 3 — all green on both variants. Jars staged
at staged-auditsweep/ (+ ThinkPad .new files); NOT deployed.

## S18. Parity-fix record — 1.0.2 / 1.0.2-hybrid1 (2026-11-29, STAGED not deployed)

Implements the Schemes lane of the 2026-11-29 interface-parity
audit (~/workspace/parity-audit-20261129.md; Schemes evidence:
~/workspace/parity-audit-parts/schemes.md — 9 SMALL violations,
no LARGE). No locked design number or mechanic changed; every fix
aligns a surface leg to the stricter/existing rule the other leg
already enforced. Both variant trees remain byte-identical in Java.

- **V1 (execute gate):** the R59 authorizer/leader gate existed
  only in the text leg — the GUI rendered EXECUTE for any
  scheme-authority viewer and its dispatch checked own-faction
  only. The gate is now ONE predicate, `SchemeMath.mayExecute`
  (authorizer, or the faction leader in their place), consulted by
  /schemes execute, by the GUI dispatch at the act itself, and by
  the detail panel, which no longer renders the button for
  non-qualifying viewers.
- **V2 (object eligibility):** the GUI start picker only ever
  offered living notables of the target faction, but text/manager
  enforced nothing — a Sway/Assassination could be started by text
  against another faction's notable or a dead one.
  `SchemesData.objectEligibilityError` now states the rule and
  `SchemesManager.startScheme` rejects on it before validation, so
  every leg (and the Director/API callers) inherits it.
- **V3 (bribe entry):** the bribe panel's GUI entry tested pending
  offers only, so a held-only player (refused earlier, record in
  hand) had no GUI route back to report. Entry now reads
  `SchemesManager.hasBribeBusiness` — offers OR held records — in
  the non-authority hub routing and the hub button (which shows a
  held-records form when only records wait). The offer/held filters
  moved into SchemesData; the manager delegates.
- **V4 (stand down ALL hunts):** text-only bulk act; the HUNT
  panel gains a "Stand down ALL hunts" button dispatching the same
  per-hunt abortScheme calls (shown only while a hunt rides).
- **V5 (hub count query):** the hub counted activeOf (RUNNING/
  READY) while both lists show active OR EXECUTED OR EXPOSED. One
  query now: `SchemesData.listedOf`, read by the hub count, the
  GUI list and /schemes list alike.
- **V6 (GUI caps):** the schemes list (44), suspicion panel (35)
  and bribe panel (5 offers / 17 held) hard-capped with no way
  onward while text lists are uncapped. All three panels paginate
  (prev/next arrows, per-panel page state, reset on entry); the
  bribe panel paginates offers and held records independently.
- **V7 (bribe view):** the per-offer "view" item re-opened the
  panel it sat in. It now opens an offer detail view — schemer,
  price, ask, state, and ACCEPT/REFUSE when the offer is open —
  the GUI twin of the text list's inline price/ask/commands.
- **V8 (tab completion):** start-object completion offered every
  notable key regardless of the typed target faction or alive
  state; id completion offered ABORTED/SPENT records. Completion
  now suggests only the actionable set: living notables of the
  typed target faction (the picker's filter), listedOf ids for
  info/abort/execute/activate, active hunts for hunt off, and for
  bribe the exact pools each act accepts (pending offers for
  accept/refuse; REFUSED-or-OFFERED records for report).
- **V9 (text intel preview):** the GUI target pickers show
  per-faction government + §25.11 access (start) and
  suspicion-backed vs blind (hunt); text showed neither before
  committing. /schemes start now prints the target-intel lines on
  its usage and unknown-faction paths, and /schemes hunt (no arg)
  appends the per-faction hunt-posture lines — same accessOf /
  hasSuspicion readings, no rule change.

Tests: 60 per variant (was 50) — +ParityGateTest 4 (the V1
predicate: authorizer yes, leader yes, mere authority officer NO,
anonymous NO) and +SchemesDataParityTest 6 (listedOf vs activeOf
divergence pinned, wrong-faction and dead notables rejected,
held-only bribe business, addressee scoping) — all green on both
variants. Jars staged at staged-parity/; NOT deployed — rides the
current §65+§66 release train.

### S18.1. Re-audit mop-up — 1.0.3 / 1.0.3-hybrid1 (2026-11-29, STAGED not deployed)

The interface-parity RE-audit of the 1.0.2 fix build
(~/workspace/parity-reaudit-20261129.md; Schemes evidence:
~/workspace/parity-reaudit-parts/schemes.md) confirmed all 9
original violations CLOSED and found 3 NEW SMALL ones. This build
fixes exactly those three; no other behavior changes.

- **N1 (picker caps):** the V6 pagination covered the three list
  panels but not the pickers — start-target, start-object and
  hunt-target silently broke at 44 entries, leaving factions and
  notables past slot 44 unreachable in the GUI while text reaches
  all by name/key. All three pickers now paginate on the V6
  pattern (44/page, prev/next arrows on the reserved bottom row,
  per-picker page state reset on entry).
- **N2 (bribe panel slot collision — a defect the V6 fix itself
  introduced):** the 45-slot bribe panel drew its page nav AFTER
  the held-records loop, into slots the loop also used — nav
  arrows overwrote held records at slots 36/37/43 (unreportable
  in the GUI) and a full held page overwrote the Back arrow at
  slot 40. The panel is now 54 slots, laid out like the schemes
  panel: record areas (offers rows 0–2, held records 27–43) never
  reach the bottom row, which is reserved for controls — offers
  nav at 45/46, Back at 49, held nav at 52/53 — so controls drawn
  last can never collide with a record.
- **N3 (phantom notable gate):** V2's eligibility rule judged
  only a FOUND notable; its null carve-out ("not a notable object
  at all") is correct for Fabricate claim keys but was applied to
  Sway/Assassination too, so text could start one against an
  unregistered key — a scheme against a person who does not exist.
  `SchemesData.objectEligibilityError` now takes the scheme kind
  and the raw key: for SWAY/ASSASSINATION a non-blank key that
  resolves to no registered notable is rejected in the shared
  path (manager, hence text, GUI and the Director seam alike);
  Fabricate/Undermine/HUNT objects stay unjudged, exactly as
  before.

Tests: 62 per variant (was 60) — SchemesDataParityTest +2
(phantom key rejected for Sway and Assassination; unregistered
keys stay unjudged for Fabricate/Undermine/HUNT and for no-key
starts), existing eligibility calls re-pinned to the kind-scoped
signature — all green on both variants. Jars staged at
staged-parity/; NOT deployed — rides the current release train.

### S18.2. Pre-deploy fix wave — 1.0.4 / 1.0.4-hybrid1 (2026-11-29, STAGED not deployed)

The interface-parity PRE-DEPLOY audit of the 1.0.3 train build
(~/workspace/parity-predeploy-20261129.md; Schemes evidence:
~/workspace/parity-predeploy-parts/schemes.md) re-confirmed
N1/N2/N3 CLOSED and found 3 SMALL violations, all on surface 4/9
(start + hunt target addressing). Tyler ruled B — fix all 56
audit-wide. This build fixes exactly Schemes' three; no other
behavior changes.

- **PD-1 (object required — TYLER POLICY CALL, decided under his
  standing stricter-leg rule; reversible by Tyler):** N3 scoped
  its eligibility rule to a NAMED key, so a Sway/Assassination
  could still be started by text with NO object at all — a sway
  that can never turn anyone, an assassination whose execution
  finds no victim. The GUI wizard cannot produce one (it has no
  skip past the object picker). The stricter leg wins:
  `SchemesData.objectEligibilityError` now refuses a blank/missing
  object for SWAY/ASSASSINATION in the shared path (manager, hence
  text, GUI and the Director seam alike — a Director object-less
  Sway now errors instead of riding against nobody). Fabricate's
  claim-key carve-out and Undermine/HUNT's blank objects stay
  unjudged, exactly as before. Start usage + help now state the
  requirement. This flips the 1.0.3 test pin ("no key named at
  all: nothing to judge") for the two notable-object kinds only.
- **PD-2 (completion offered the refused value):** start and hunt
  tab completion offered EVERY faction name — including the
  player's OWN faction, which both acts refuse (validateInitiation's
  foreign-only rule; "A faction does not hunt itself") and which
  both GUI pickers exclude. Completion now draws from a pool with
  the caller's own faction removed, at every name position.
  Parsing still resolves all names; the refusal stays the shared
  rule's, with its reason.
- **PD-3 (multi-word faction names unreachable by text):** start
  read its target from a single token (args[2]) and hunt from
  args[1], so a faction whose name contains a space — offered
  whole by completion, selectable in the GUI by UUID — could
  never be addressed by text, and a spaced name shifted start's
  whole positional train. Text now joins tokens (new pure helper
  `logic/NameMatch`, the Faith /faith cbs cure of 1.2.4): start
  resolves the LONGEST run of tokens from args[2] that exactly
  names a faction and reads object/asset/mode/price/ask from the
  tokens after it; hunt joins the whole remaining line. Completion
  mirrors the parse: positions count from the end of the resolved
  name, and while a name is still being typed it offers name
  REMAINDERS (Bukkit replaces only the current token, so a full
  name offered after a typed head would duplicate the head).

Tests: 73 per variant (was 62) — SchemesDataParityTest +1
(missing object refused for Sway/Assassination, blank stays
unjudged for Fabricate/Undermine) with the flipped pin named in
the test, and +NameMatchTest 10 (longest-match resolution, prefix
factions, trailing-token safety, case-insensitivity, scan limit,
remainder completion, pool scoping) — all green on both variants.
Jars staged at staged-parity/; NOT deployed — rides the release
train on the standing gates.

### S18.3. Full-audit fix wave — 1.0.5 / 1.0.5-hybrid1 (2026-11-29, STAGED not deployed)

The interface-parity FULL audit of the final 1.0.4 shipping tree
(~/workspace/parity-fullaudit-20261129.md; Schemes evidence:
~/workspace/parity-fullaudit-parts/schemes.md) re-walked all 26
player-facing surfaces fresh and found 6 SMALL violations. Tyler
ruled B — fix all 79 audit-wide. This build fixes exactly Schemes'
six; no other behavior changes.

- **V1 (GUI detail ⊂ text info):** the GUI scheme detail lore now
  carries the full /schemes info field set — started day, unpaid
  days, the minted claim id, bribe state/price/ask, and end reason
  + ended day (previously an EXECUTED/EXPOSED record's outcome was
  text-only). GUI hunt rows likewise print the riding-day count
  the text hunt list prints.
- **V2 (latent read-gate asymmetry):** SchemesHub.openDetail now
  enforces the schemer-ownership check the text leg enforces
  ("No such scheme of your faction.") before rendering anything.
  Reachability was nil (panel actions are minted only from the
  viewer's own listedOf list, and act dispatches already re-check),
  but the read gate now exists on both legs, not one.
- **V3 (Undermine grammar):** the text start parser no longer
  consumes an object token for UNDERMINE — the GUI wizard skips
  the object step for Undermine entirely, so the token after an
  Undermine target is the ASSET on both legs (one pure rule,
  SchemeMath.takesObject, read by the parser and the completer
  alike). A token naming a notable can no longer be judged by the
  eligibility rule as an Undermine "object" or stored/printed as
  one. Fabricate's claim-key carve-out and the PD-1 Sway/
  Assassination object requirement are untouched.
- **V4 (completion scoped per act):** abort/execute/activate tab
  completion no longer draws from the whole listedOf pool. Each
  act completes from its own actionable set — new SchemesData
  pools (abortableOf / executableOf / activatableOf) cut listedOf
  by the act's own SchemeMath predicate, mirroring the manager's
  state gates (abort: riding only; execute: FABRICATE/ASSASSI-
  NATION at READY, or a turned SWAY in its EXECUTED record;
  activate: turned + EXECUTED). Info keeps the full listedOf pool.
- **V5 (inert execution mode — NAMED CHOICE, reversible by
  Tyler):** PRE_AUTHORIZED is an assassination signature (R59):
  the engine reads executionMode only for Assassination, and the
  GUI offers the mode choice only there. Text start previously
  accepted and stored PRE_AUTHORIZED for Fabricate/Sway/Undermine
  — record data one leg could mint that the other never can and
  no rule ever reads. The signature is now REFUSED for non-
  assassination kinds in the shared path (SchemeMath.
  executionModeError, consulted by SchemesManager.startScheme —
  text, GUI and the Director seam inherit one rule); CONFIRM_AT_
  READY remains lawful for every kind, and completion offers
  "preauthorized" only for assassination.
- **V6 (Back-slot collisions):** begin()'s reserved Back slot
  (size−5) is never overwritten by content. HUB's bribe button
  22→20, START_CONFIRM's SIGN & START 22→23, DETAIL's EXECUTE
  31→34, HUNT's info paper 40→41, SUSPICION's inoculation shield
  40→41. The HUNT paper is now an honest non-click display at its
  new slot — it no longer sits on Back's action performing Back
  while reading "Click a riding hunt above to stand it down."

Tests: 82 per variant (was 73) — new logic/ParityScopeTest 7
(takesObject, the V5 mode rule incl. the named choice, the V4
predicate truth tables) and SchemesDataParityTest +2 (the scoped
completion pools against mixed records) — all green on both
variants. Jars staged at staged-parity/; NOT deployed — rides the
release train on the standing gates.

## S19. GUI-flow fix record — 1.0.6 / 1.0.6-hybrid1 (2026-11-29, STAGED not deployed)

Tyler's GUI-flow audit (ruling B: fix all 13 findings — 1 LARGE +
12 SMALL) applied to SchemesHub. No manager rule moved; every fix
is in the GUI's own flow, plus two pure rules in the logic layer
(logic/ChatPrompt, SchemeMath.pickerObjectRefusal).

- **L1 (chat capture):** the wizard's chat steps are now ARMED
  PROMPTS. A prompt is visible (the arming message states the
  60-second window and the cancel word), expires (ChatPrompt.
  TTL_MILLIS; an expired prompt consumes nothing — the message
  posts as ordinary chat, and a scheduled sweep clears + reports
  an unused prompt), cancels back INTO the GUI (claim key →
  target picker; bribe steps → person picker), and is cleared on
  quit along with flows and pending confirmations — nothing
  survives a relog armed.
- **S1:** START_CONFIRM restates the R56 bribe price and ask.
- **S2:** the object picker refuses at the pick (SchemeMath.
  pickerObjectRefusal — the manager's own §S7.1/§S5 object law,
  judged on the picked person); INVALID / IMMUNE rows no longer
  advance the wizard to a post-sign error.
- **S3:** START_TARGET prints requirement and holding on one
  line with an INSUFFICIENT mark; START_CONFIRM restates access.
- **S4/S5/S6:** abort, hunt stand-down, stand-down-all and bribe
  ACCEPT route through ONE confirm panel (fact at 13, affirmative
  at 11, negative at 15). Bribe REFUSE stays one click — refusal
  is the safe direction and spends nothing of the clicker's.
- **S7:** Back retraces steps (detail → list; wizard step →
  previous step; hunt target → hunt). An in-progress flow is
  PRESERVED (NAMED CHOICE): the hub door becomes "Resume the
  scheme you're building", re-entry resumes at the standing
  step, changing type mid-flow clears the later picks at the
  pick, and an explicit Discard button on START_TYPE is the one
  way to throw a flow away. Closing a panel never discards it.
- **S8:** the HUNT riding list paginates (36/page, prev/next on
  the bottom row) — it can no longer overwrite its own controls
  or Back.
- **S9:** the bribe ask parses exactly (ChatPrompt.parseBribeAsk);
  unrecognized input re-prompts. Nothing defaults to DEFECT.
  A non-numeric bribe price likewise re-prompts instead of
  cancelling the flow.
- **S10:** the empty-object paper speaks plainly (officers appear
  once the faction's court is on the politics register) — no
  internal document references.
- **S11:** Fabricate has a click path: "Forge the claim I am
  standing on" writes the world:x:z key from the player's own
  position; typing a key remains as the second door.
- **S12 (NAMED CHOICE):** one decision geometry — affirmative
  left, negative right, same row. BRIBE offers are one per row
  (item, ACCEPT, REFUSE left→right; offers page 5→3), SIGN &
  START moves to slot 11 with a Not-yet at 15, BRIBE_DETAIL
  already conformed. Access on wizard rows prints DESK for
  SchemeMath's OFFICER, matching START_TYPE's wording.

Tests: 91 per variant (was 82) — new logic/ChatPromptTest 5
(expiry window, never-armed, cancel shape, ask parse table,
the no-silent-DEFECT pins) and logic/GuiFlowRulesTest 4
(picker-refusal truth table incl. manager parity on immune
players) — all green on both variants. Jars staged at
staged-flow/; NOT deployed — rides the release train on the
standing gates.

## S20. GUI-flow tail fix — 1.0.7 / 1.0.7-hybrid1 (2026-11-29, STAGED not deployed)

The re-audit of the §S19 wave closed all 13 findings and found
one NEW defect in the fixes' interaction (NEW-1): the resume
door did not model the R56 bribe sub-steps. The price and ask
live only inside the armed chat prompts, so a prompt that
lapsed (the §S19 expiry working as designed) left the flow
standing with its object picked and no completion state:
Resume walked straight to the asset step, and the scheme could
be signed with a price never entered (0, restated nowhere —
the confirm's bribe lines were conditioned on price > 0) or
with the ask never chosen (the StartFlow field default,
DEFECT — §S19's S9 silent default re-entering through the
resume door).

- **Completion is tracked, not inferred.** StartFlow carries
  bribeFlow (a SWAY aimed at a player — the only bribe shape)
  and bribePriceEntered / bribeAskEntered, stamped only when a
  prompt answer actually lands. The pure rule
  ChatPrompt.bribePromptOwed(priceEntered, askEntered) names
  the step still owed — "bribeprice" first, then "bribeask",
  null when both were entered.
- **Every advancing door reads the one rule.** The object
  pick, the resume door, the signing screen and the sign click
  itself all funnel through it (the hub's armBribePrompt): an
  unfinished step is re-entered wherever the flow is picked
  up, and the signing screen does not render — nor the sign
  click execute — for a bribe whose terms are incomplete.
  Completed steps are never re-asked: a landed price resumes
  into the ask alone, and a landed ask is not re-asked after
  the price.
- **Terms belong to their target.** Picking a different
  object clears the bribe terms and their completion state;
  re-picking the same player keeps what was entered. A type
  change clears them with the rest of the later picks, as
  before.
- **The restatement is keyed on entry.** START_CONFIRM prints
  the bribe lines whenever a price was entered — a deliberately
  typed 0 is a chosen term and is restated like any other.
- **Scope (NAMED):** the gate lives in the GUI hub only. The
  text leg's grammar still permits an omitted price
  (/schemes start sway …), as the re-audit noted — that is
  the text leg's own long-standing shape, not this defect,
  and no manager rule moved.

Tests: 95 per variant (was 91) — ChatPromptTest +4 pinning
the owed-step table (expired price re-asked, expired ask
re-asked, completed steps not re-asked, price judged first).
Jars staged at staged-tail/; NOT deployed — ships with the
flow train on the standing gates.

## S21. Post-ship audit fix — 1.0.8 / 1.0.8-hybrid1 (2026-11-29, STAGED not deployed)

The full audit of the SHIPPED flow-train code (both lenses,
fresh readers) re-verified all 14 prior Schemes findings CLOSED
and found four NEW SMALLs — each a surviving instance of a class
the earlier waves killed somewhere else. All four are fixed
here; nothing else moved.

- **NEW-1 — a TARGET change now clears the later picks.** S7
  gave a type change the clear-at-the-pick treatment, but
  `start-target:` overwrote only the target: an officer picked
  against faction A, with bribe terms typed for them, could be
  carried through Resume onto a signing screen against faction
  B (the manager refused at signing — the impossible
  combination was presented as signable until the final click).
  The field set now has one home, `StartFlow.clearLaterPicks`,
  read by both transitions. A target change to a DIFFERENT
  faction clears object, asset, mode and the bribe terms with
  their completion state; re-picking the SAME target keeps the
  picks, mirroring the 1.0.7 same-object rule. NAMED: the clear
  is uniform across types — a Fabricate claim key clears too,
  though claim keys are not faction-bound; one rule, no
  per-type exceptions to drift.
- **NEW-2 — the text leg validates bribe terms like the GUI.**
  `/schemes start … [price] [ask]` stored any uppercased token
  as the ask (it printed verbatim in the target's offer and
  silently behaved as DEFECT at accept — the S9 default, alive
  on this leg) and swallowed a non-numeric price into a silent
  0. The ask now parses through the shared
  `ChatPrompt.parseBribeAsk` and an unrecognized ask refuses
  the line; a non-numeric price refuses the line. Nothing is
  started on a refused term.
- **NEW-3 — bribe-price sanity in the shared path.** Both legs
  parse with raw `Double.parseDouble`, which accepts negative
  values, NaN and Infinity, and no rule downstream inspected
  the price — a nonsense price could sign and be shown to the
  target. The pure rule `SchemeMath.bribePriceError` (finite,
  ≥ 0; 0 stays lawful) is judged in
  `SchemesManager.startScheme`, the one gate GUI, text and the
  Director seam all pass through, and the GUI price prompt
  re-prompts on it at the step. No money could move wrongly
  before (respondBribe pays only a positive price); the harm
  closed is a nonsense OFFER minted through the shared path.
- **NEW-4 — claimkey cancel returns to its true parent.** A
  cancelled `claimkey` prompt landed on the target picker; the
  prompt is armed from the Fabricate claim panel, which is the
  object step. Cancel now returns to `openStartObject`, where
  the bribe cancels already landed — one routing for every
  prompt the object step arms.

Tests: 98 per variant (was 95) — SchemeMathTest +1
(bribePriceError: lawful 0/positives; negative, NaN and both
infinities refused) and new gui/StartFlowTest +2
(clearLaterPicks resets every later step including the bribe
completion flags; type/target untouched by the shared clear).
Jars staged at staged-auditfix/; NOT deployed — the wave is
fix-only and holds for the ship word.

## S22. Code-quality pass — 1.0.9 / 1.0.9-hybrid1 (2026-11-29, STAGED not deployed)

Behaviour-preserving: no design number moved, no semantics
changed, no surface changed (commands, permissions, config keys,
persisted keys all frozen). One measured optimization, two
legibility consolidations, traceability completed.

- **§S6 window counting parses the ledger once per cycle
  (optimization, measured).** The daily cycle asked, per riding
  scheme, how many §S6 weather ticks were filed against its
  target inside the window — and the old private loop answered
  by splitting and re-parsing EVERY legitimacy-ledger line per
  ask, over a ledger that only grows. Measured on the build VM
  (best of 5, 30 scheme asks): 5,000-line ledger 601.8 ms →
  27.1 ms; 50,000-line ledger 2,596.0 ms → 235.3 ms. The count
  now rides `logic.UndermineWindow`: one parsed view per
  `dailyCycle()`, each line split/parsed at most once per cycle.
  Semantics are the old loop's exactly — malformed lines skip,
  only the three weather causes with negative size inside the
  window count, and lines APPENDED mid-cycle (an UNDERMINE_TICK
  filed by an earlier scheme in the same cycle) count toward
  later asks, because the view extends lazily over the live,
  append-only list. A naive per-cycle memo was rejected for
  exactly that append case. Pinned by `UndermineWindowTest`,
  including a randomized equivalence check against a verbatim
  copy of the old loop as oracle.
- **Bribe-term resets have one home (legibility).** The 4-field
  bribe-term reset (price, ask, both entered flags) existed in
  two hand-copied places: `StartFlow.clearLaterPicks` and the
  start-object dispatch's different-person branch. It is now
  `StartFlow.clearBribeTerms()`; `clearLaterPicks` calls it and
  still owns the `bribeFlow=false` write, and the object pick
  calls it alone (it reassigns `bribeFlow` itself right after) —
  each site keeps exactly its old field writes. Pinned by a new
  StartFlowTest case: the term set clears, everything else
  stands.
- **`SchemesData.activeCount` counts in place** instead of
  building `activeOf`'s list to read its size; `activeOf` itself
  stays for the callers that render the list.
- **Traceability.** `SchemesManager.loadSettings` now carries
  §-cluster comment heads mirroring SchemeSettings' own field
  groups (§S14); the plugin class header no longer claims a
  stale version (it said 1.0.1). `ARCHITECTURE.md` at the repo
  root maps entry points, the manager's job list, the hooks and
  seams, and where state lives.
- **Measured and deliberately left alone.** The cycle's
  per-scheme `huntsAgainst` scans are O(schemes²) in shape but
  measured 0.64 ms per cycle at 100 schemes (the plausible
  ceiling is far lower: §S1 caps are 2 per player faction, 1
  per NPC faction) — not worth restructuring a summation whose
  order the hunt-pressure arithmetic relies on. Hub rendering
  scans are per-open, small-N, and allocation-light. The caller
  sweep found NO removable dead code: every zero-caller method
  is framework-called (Bukkit lifecycle, inventory/chat events,
  the RetryableHook contract), the documented reflective
  cross-plugin API, a §S15 spec rule pinned by tests
  (`directorMayInitiateForPlayerFaction`, `huntIsBlind`,
  `claimSurvivesFirstExposure`,
  `npcOffensiveAllowedAgainstPlayerFaction`), record/model
  surface, or hook-seam surface. No private member or import is
  unused. Nothing was renamed; the ChatPrompt discipline is
  untouched.

Tests: 103 per variant (was 98) — new logic/UndermineWindowTest
+4 (window/weather/faction predicate, malformed-line skips,
mid-cycle append visibility, randomized oracle equivalence) and
gui/StartFlowTest +1 (clearBribeTerms resets exactly the term
set). Jars staged at staged-quality/; NOT deployed — holds for
the ship word.
