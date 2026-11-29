# ArgutusLetters — SPEC (design of record, 2026-11-27)

Physical letters and the couriers who carry them: written books,
real distance, real time, real theft — laid over a diplomacy
system that keeps its instant channel untouched. A module of the
Argutus stack; it owns LETTERS, COURIERS, SEALS and the FORMAL
INSTRUMENTS that ride them. It owns no war, no court, no faith
and no chronicle: it cites ArgutusFactions (war), ArgutusCrown
(legitimacy, exhaustion), ArgutusFaith (doctrine), ArgutusJustice
(evidence), ArgutusNPCs (citizens, desks, transport, espionage)
and ArgutusCore (the Annals) — and never re-implements any of
them.

## L0. TYLER'S RULING — the two-channel law (2026-11-27 20:04 EST)

Verbatim: **"for 3 keep both, with bonuses for using the
non-instant declaration."**

Meaning, and this section governs everything below:

- **BOTH channels exist.** Instant communication is NOT removed,
  taxed or shamed into disuse: chat stays instant, and Factions'
  instant diplomacy (including the existing instant war
  declaration — `/f war <target>`, Factions SPEC: "King declares
  instantly", and the typed `declareWar` path) stays exactly as
  it is. A player who never writes a letter loses nothing they
  have today.
- **Formal acts exist in both forms.** A declaration of war —
  and the other instruments of state in §L3 — may be made
  INSTANTLY (immediate, baseline effects, the law as it stands)
  or LETTER-BORNE: a physical sealed letter, carried by a
  courier, which takes effect on DELIVERY.
- **The letter form earns mechanical bonuses** (§L7). The
  letter's travel time IS the defender's warning: there are no
  instant-ambush wars with the bonus package attached. The
  bonuses are the price the system pays for honorable,
  telegraphed war — and they are forfeited, in full and
  retroactively, by any hostile act before the letter has
  arrived and its honor interval has run (§L7.4).
- **The instant form stays fully legal.** It earns none of the
  bonuses, and the Annals record its form permanently: an
  instant declaration is entered as what it was (§L7.6). Legality
  is not the question; honor is priced, not mandated.

## L1. Architecture & install-order independence

ArgutusLetters is an optional addon in the house pattern.
Factions runs unchanged without it (instant declarations remain
the whole of the law). With Letters installed:

- Factions' typed `declareWar` gains a `form` field — INSTANT
  (the existing path, untouched) or LETTER (this spec). Factions
  owns the war; Letters owns the envelope it arrived in.
- Letters soft-depends on the stack the way sibling addons do:
  no ArgutusNPCs → no citizen couriers (player-carried and
  contract-via-board paths degrade per §L5.3); no ArgutusCrown →
  the §L7.1/§L7.2 bonuses have no ledger to land in and are
  simply absent (the letter still delivers, the war still
  begins); no ArgutusFaith → §L7.5 is inert; no ArgutusJustice →
  a stolen letter is a grievance but never a court exhibit.
  Every degradation is stated in the enable log, house style.
- All state lives in Letters' own store (letter records, courier
  assignments, seal registry). Other plugins read Letters
  through its hook (`LettersHook`) exactly the way they read
  each other; Letters writes to NO other plugin's store. Crown
  ledger events, Factions war records and Annals entries are
  appended through those plugins' own public paths.

## L2. The letter as an object

A letter is TWO things at once, and the spec never confuses
them:

- **The BOOK** — a real Minecraft written book item. It can be
  held, read, dropped, stolen, burned. Its text is the actual
  words (for formal instruments, the book's text is generated
  from the instrument's terms in formal language, with the
  sender's own added words appended verbatim — a ruler may
  write their own declaration; the terms block is not editable).
  The book carries the letter's id in its item metadata; a book
  whose id matches no live record is just a book.
- **The RECORD** — Letters' server-side entry: id, sender
  (player or faction), recipient (player or faction), formality
  tier (§L3), instrument type if any, seal state (§L9), dispatch
  time, route estimate, carrier, and STATE: DRAFT / IN_TRANSIT /
  DELIVERED / INTERCEPTED_READ / SEIZED / LOST / RETURNED /
  EXPIRED. Mechanics read the record; drama happens to the book.

Consequences, stated once: destroying the book (lava, fire, a
courier killed over a ravine) moves the record to LOST and any
formal effect riding it FAILS — a declaration that never arrives
never happened. Stealing the book does not steal the record:
the law remembers a letter existed even when the paper is gone
(§L8). Copying a book in a crafting grid produces a book with
the same text and NO valid id — a transcript, readable by
anyone, mechanically inert. Transcripts are a feature: they are
how courts and chronicles quote letters.

## L3. Formality tiers — what rides the rails

**Tier 0 — Free correspondence.** Any player-written book, any
recipient, no mechanics at all beyond physical delivery (§L5,
§L6). Love letters, threats, shopping lists, a mercenary's
resignation. Letters charges the standard courier economics and
nothing else. Tier 0 letters may be sealed (§L9) for tamper
evidence; nobody is obliged to care.

**Tier 1 — Official correspondence.** Sent in a faction's name
by an officer with the diplomacy permission (Factions' existing
permission set — cited, not duplicated). Carries the faction
seal by default. No mechanical effect on arrival; its weight is
that it is ON THE RECORD — Tier 1+ letters are archived to the
faction's letter archive (record + transcript) and citable in
the Annals at a chronicler's discretion. Alliance proposals,
condolences, warnings, demands WITHOUT an ultimatum's teeth:
Tier 1.

**Tier 2 — Instruments of state.** Structured acts with legal
effect on delivery. The complete list (an act not on this list
cannot be made Tier 2):

1. **Declaration of war** — the letter form of Factions'
   `declareWar` (§L7 is its bonus package).
2. **Ultimatum** — demands + a deadline; may be marked FINAL,
   in which case it is also a declaration (§L10.2).
3. **Treaty offer & ratification** — terms structured in the
   record, prose in the book; ratification is a two-letter
   exchange (§L10.1).
4. **Peace offer** — terms to end a running war; rides the
   existing Factions peace-terms machinery (cited — Letters
   delivers the offer, Factions settles the war).
5. **Ransom demand** — for prisoners held under NPCs §28.4 /
   Justice §J6 (cited — Letters is the envelope; the ransom
   law lives in those specs).
6. **Alliance ratification** — the act that makes an alliance
   REAL (R64, Tyler 2026-11-27: Tier 2 from the first build,
   not a later pass). An alliance PROPOSAL is Tier 1
   correspondence (§L3, above — talk is cheap); the
   RATIFICATION is the instrument of state: a two-letter
   exchange on §L10.1's treaty pattern (offer letter +
   countersigned return), taking effect on the countersign's
   delivery, recorded in the Annals with its form, and inside
   the Tier 2 seal rule (§L9.3): a ratification delivered with
   its seal intact is an HONORED instrument — the signer
   warned the world, in writing, at courier speed — and any
   §L7-class legitimacy treatment of open dealing reads it as
   such through Crown's ledger path (cited, priced there).

Tier 2 instruments REQUIRE the faction seal intact at delivery
for their bonus package (§L7, §L9.3). Tier 2 dispatch requires
the sender to hold the faction's declare/diplomacy authority
under its government (Factions' government tables — a Republic
votes its declaration first, exactly as today; the vote produces
the instrument, the courier carries the result).

## L4. Composing & dispatch — one act, no chores

Sending a letter is ONE act, per the no-maintenance law:

- Compose in the `/letter` composer (GUI) or by handing a
  written book to the dispatch flow (`/letter send`, §L14). For
  Tier 2, the composer builds the terms block from pickers
  (target, war type — the existing Factions war types including
  religious, cited; demands for an ultimatum; terms for a
  treaty) and leaves a free page for the sender's own words.
- Dispatch choices at send time: carrier (§L5), seal on/off
  (default ON for Tier 1+), escort (§L8.4), and — for a
  declaration — nothing else: the war type and CB evidence are
  Factions' existing declaration data, shown in the composer
  exactly as the instant confirm screen shows them today.
- On dispatch: the book leaves the sender's hands (or is
  consumed from the post desk's stock), the record goes
  IN_TRANSIT, the courier departs. The sender is told the
  ESTIMATED delivery window — a band, not a promise (the route
  math of §L6, fogged the way Crown §C3 fogs an enemy's
  exhaustion: honest band, spies narrow it, nobody sees the
  die rolls).
- No feeding, no checking-in, no progress bar to babysit. The
  next thing the sender hears is: delivered (with the hour),
  overdue (§L6.5), or — if their counter-intelligence is good —
  worse (§L8).

## L5. Couriers — who carries

### L5.1 The faction courier (NPCs desk machinery, cited)

A faction staffs a **POST DESK** — a service desk in the NPCs
desk system, same pattern as Banker/Broker/Shopkeeper (NPCs
SPEC §8 service desks; desk slots by settlement tier as
specced there). A citizen assigned to the post desk is the
faction's COURIER: they physically walk the route (NPCs
transport/routing machinery, cited), wearing the sender
faction's colors, carrying the book in their inventory like
any physical output. A courier is a citizen in every respect
NPCs law already defines: they eat, they are paid from the
purse system, they can be killed — and killing one is killing
a CIVILIAN under NPCs atrocity law (reparation + infamy, cited
from the NPCs SPEC atrocity table), with the addition of §L8.5.

Player factions without citizens use §L5.2 or §L5.3. An
Anarchist faction (NPCs: faction-owned NPCs banned) has no
post desk by its own constitution — its letters travel by
§L5.2/§L5.3, which is not a penalty: it is the anarchists'
chosen world, and the contract board is open to them.

### L5.2 The player carrier

Any player may carry any letter — their own, their faction's,
a stranger's (Tier 0 post is a flavor-contract staple, NPCs
§2.1 citizen delivery contracts, cited). A player-carried
Tier 2 instrument is delivered by handing the book to the
recipient or depositing it at the recipient faction's post
desk / mailbox (§L6.4) — the record flips to DELIVERED at the
deposit, not at the sender's dispatch. Until then the carrier
holds a live instrument of state in their backpack, with
everything that implies (§L8.6). A player carrier is never
teleported, escorted by the plugin, or protected by it.

### L5.3 The contract courier (the board path)

A letter may be posted to the contract board (Companies/NPCs
contract machinery, cited) as a delivery contract: fee escrowed
(§L13), first eligible carrier — a citizen of a neutral
faction, a mercenary band's runner (§29 bands may take post
contracts in peacetime — cited, §29.2 contract classes), or a
player — takes the book and the route. This is the path for
factions with no post desk and players with no legs. The
contract courier's legal status while on a posted contract is
§L5.1's civilian status, whatever their day job.

### L5.4 The diplomatic pouch

A letter carried by an accredited AMBASSADOR (NPCs §28.12,
cited — the ambassador keeps their job and gains the role; the
pouch rides the embassy channel: resident ambassador + embassy
= full channel) is a DIPLOMATIC POUCH. It travels at courier
speeds like everything else, but it is NOT interceptable by
espionage (§L8.2) and seizing it by force is the highest class
of grievance the stack defines — the same class as harming the
ambassador themselves (NPCs §28.12: harming an ambassador is a
highest-class grievance; this spec extends the ambassador's
immunity to the sealed pouch in their hands, and no further).
The pouch is the slow, safe, expensive channel: it requires an
embassy relationship to exist at all. Declarations MAY travel
by pouch — the instrument is valid, the war opens, the record
is honest — but **a pouch-carried declaration earns ZERO §L7
bonuses (R61, Tyler 2026-11-27)**. The package is paid for
risk: the full §L7 package (legitimacy event, exhaustion rest,
warning/honor structure) is earned ONLY by hand-carried,
risk-bearing delivery — a courier on a road where the letter
can be read, seized or lost. The pouch's value is what it has
always been: certainty. A king who wants his declaration to
arrive sends the pouch; a king who wants the honors of the
declaration sends a rider.

## L6. Travel & delivery — distance is the mechanic

### L6.1 The route

At dispatch, Letters computes a route from sender seat to
recipient seat (faction capitals / post desks; for a player
recipient, their faction's desk or their mailbox, §L6.4) over
the NPCs transport network where one exists — the route is a
chain of legs, each leg riding a transport mode (NPCs
`TransportMath` mode ladder, cited: ROAD / BRIDGE / TUNNEL /
SUBWAY / SHIP) or open country where no route exists. The
courier's position advances on travel ticks; the daily cycle
reconciles arrivals, losses and overdue notices (house pattern:
ticks move the world, the 04:00 cycle settles its books).

### L6.2 Speed (all values DESIGN DEFAULTS, §L13)

- Base courier rate: **1,200 blocks per in-game day** cross-
  country (`letters.courier-blocks-per-day`).
- Route legs multiply the base rate by mode
  (`LetterMath.legRate`, §L12): ROAD ×1.5 · BRIDGE ×1.6 ·
  TUNNEL ×1.75 · SUBWAY ×2.5 · SHIP ×1.2 on a sailing schedule
  (ships are built assets on sea routes, NPCs §28.6, cited —
  a cross-water letter waits for and rides the sea route's
  caravans-by-sea; no teleport-with-delay fakery, per §28.6's
  own named rule).
- **Great Projects highways** (§30, cited): a leg riding a
  completed inter-claim ROAD project rides at ×2.0 instead of
  the plain ROAD rate — the monumental layer literally speeds
  the mail, which is part of what a highway is FOR. Damaged
  segments (§30.9) revert to base until repaired — a broken
  highway is just dirt, for letters as for armies.
- Player carriers travel at player speed, obviously. The record
  estimates their arrival from the same math at ×2.0 and is
  routinely wrong; the estimate is flavor, the deposit is fact.

### L6.3 The formal floor — telegraphing cannot be rushed

For Tier 2 instruments, delivery cannot complete faster than
`letters.minimum-formal-delivery-hours` (DESIGN DEFAULT **1
real hour**) after dispatch, however close the recipient is.
A declaration for the faction across the river still takes the
floor hour: heralds are received with ceremony, seals are
checked, courts assemble. The floor is the honest core of the
whole system — without it, a "letter" to a neighbor is an
instant declaration wearing a costume, and §L7 pays for
costumes exactly nothing (a delivery inside the floor earns
the package only if the floor was genuinely served).

### L6.4 Delivery points & the mailbox

Delivery completes when the book reaches: the recipient
faction's POST DESK chest (NPC courier / contract courier
deposit it there — physical output to a chest, the NPCs
house rule), an accredited recipient officer's hands (player
carrier hand-off), or a lone player's MAILBOX — a chest the
player designates with `/letter mailbox` (one per player;
factionless players and Tier 0 post depend on it). On delivery
of a Tier 2 instrument, the recipient faction's officers are
notified in-game at once (the letter has ARRIVED — its effects,
§L7/§L10, run from that hour). The book itself sits in the desk
chest to be read; the record and the archive copy are the law's
memory even if nobody opens the chest.

### L6.5 Loss, return & overdue

A courier who cannot complete the route (route destroyed
mid-transit, recipient desk gone, recipient faction dissolved)
turns for home: state RETURNED on arrival back, instrument
void, sender informed. A courier who never arrives triggers an
OVERDUE notice to the sender at expected-travel ×
`letters.overdue-margin` (DESIGN DEFAULT 1.5) — the sender
learns a letter is lost the way rulers actually learned it:
late, and by the silence. What happened to it is §L8's story,
and the sender may never know.

## L7. THE BONUS PACKAGE — what the letter buys (Tyler's ruling, §L0)

A Tier 2 **declaration of war** delivered by letter, seal
intact, with §L7.4's honor kept, earns the declaring faction
ALL of the following. Every value is a DESIGN DEFAULT (§L13).
**Eligibility (R61, Tyler 2026-11-27): the delivery must be
hand-carried and risk-bearing.** A declaration sent by a
guaranteed-delivery channel — the diplomatic pouch (§L5.4) or
any future safe route — earns NONE of this package: not the
legitimacy event, not the exhaustion rest, not the honor
structure. Safety and honors are alternatives, never a stack;
`bonusEligibility` (§L12) reads the delivery channel first
and returns the empty package for any guaranteed channel
before it reads anything else.
Every effect enters through the owning plugin's existing
machinery — this section grants Letters NO write access to
anyone's numbers.

### L7.1 The honorable declaration — Crown legitimacy credit

On the war's opening, Crown appends a legitimacy LEDGER EVENT
to the declarer's record: cause "declared openly, by letter,
with warning given", delta `letters.declaration-legitimacy-
delta` (DESIGN DEFAULT **+4** — the scale of Crown's existing
smooth-succession credit, deliberately not larger than a
victory's +6). This respects Crown §C4 absolutely: legitimacy
has NO API path outside the event ledger, so the bonus IS a
ledger event, appended by Crown through its own event path
when Factions reports a war opened in LETTER form — Letters
never touches the score. Anti-farm, all tested invariants:
the credit is paid ONCE per war, on the war's FIRST
declaration, only if that declaration was letter-borne and
delivered intact; a faction that declares by letter monthly
against rotating targets earns the credit per war and pays
for each war in exhaustion and enemies, which is the audit's
balance question, not a loophole in this spec.

### L7.2 The rested sword — reduced opening exhaustion

The declarer's war-exhaustion accrual (Crown §C3, cited —
accrual is Crown's math and stays Crown's) is multiplied by
`letters.declaration-exhaustion-factor` (DESIGN DEFAULT
**0.5**) for the war's first `letters.declaration-exhaustion-
days` (DESIGN DEFAULT **3 days**). The story the number tells:
a people told honestly that war is coming, by a ruler who
declared it openly, bears the opening shock better than a
people dragged in overnight. Implementation shape, stated so
the build cannot drift: Factions' war record carries the
declaration FORM; Crown's daily accrual reads the form and
applies the factor the way §C3 already applies the mercenary
casualty weight — a cited modifier on Crown's own function,
never a Letters-side adjustment.

### L7.3 The defender's preparation — the warning is real

The mirror side, and the reason the package is fair: the
defender's preparation is not a number Letters grants, it is
TIME the letter physically spent on the road — during which
the defender's border posts, spies and lookouts may see the
courier coming (§L8 cuts both ways: a defender whose espionage
catches the declaration en route has been warned by their own
service). On delivery, the war begins — and the HONOR INTERVAL
runs: for `letters.defender-grace-hours` (DESIGN DEFAULT **6
real hours**) after delivery, the declarer may not conduct
offensive operations (damage, kills, claim actions, occupation)
against the defender without voiding the package (§L7.4). The
defender labors under no such interval — a warned defender who
strikes first at hour one has simply been warned well. Muster,
movement, fortification and alliance-calling by the DECLARER
during the interval are all lawful: arraying your army is not
an attack. The interval is the ceremony made mechanical: the
letter said war is coming; honor lets them form up to meet it.

### L7.4 The honor kept — voiding

ANY hostile act by the declaring faction **as a faction** (or
its mercenaries under contract — §29 command responsibility,
cited: the hirer owns their rented swords' conduct) against
the defender faction between DISPATCH and the end of the honor
interval voids the ENTIRE package retroactively: the §L7.1
ledger event is answered by an equal and opposite ledger event
("the letter was a lie" — append-only, Crown's ledger is never
edited, the pair stands in the record forever), the §L7.2
factor is struck for the remaining days, and the war is
reclassified in the Annals as an AMBUSH (§L7.6) with the
grievance of §L7.6 granted to the defender. **What counts is a
faction act**: an ordered operation, a member's act in the war
context against the defender (raiding, claim actions, killing
its soldiers or citizens as war conduct), or a contracted
band's act under the hirer's ROE. **What does NOT count
(R62, Tyler 2026-11-27): a carrier's private brawl.** If the
player hand-carrying the declaration picks a personal fight
en route — a tavern scuffle, a duel, a revenge killing of his
own — the package is untouched: the letter's honor binds the
faction's WAR conduct, not the private temper of the legs it
rode on. The brawler answers for his own act under the
ordinary law (Justice, grievances between the persons
involved); the declaration he carries is not his to dishonor.
There is no partial credit for genuine faction acts and no
appeal to "it was just one guy" when the guy was acting as
the faction: command responsibility is the stack's settled
law for rented swords and citizens alike, and a faction that
cannot hold its own line for six hours did not declare
honorably. Borderline cases — was the act the faction's or
the man's? — are adjudicated by ArgutusJustice on evidence
(§J3, cited): a voiding may be contested in court like
anything else, and a court that finds no faction act restores
the record by the same append-only answer.

### L7.5 The faith's blessing — doctrine honors open dealing

Faith supplies a doctrine predicate through its own machinery
(FAITH-SPEC §F10 tenet-compliance + the censure-pressure value
Faith already exposes, cited): `honorsOpenDealing(factionId)`
reads the faction's STATE FAITH — DESIGN DEFAULT: state faiths
carrying the **War tenet** return TRUE (open challenge is
sacred; the ambush is the sacrilege), as does any faith whose
tenet flags Faith marks with the open-dealing doctrine; faiths
with no position return FALSE and this section is inert for
them. For a faction whose state faith honors open dealing:

- A LETTER declaration earns the faith's SANCTION — which
  enters Crown §C4 through its existing "faith sanction"
  input, as a ledger cause, in the amount Faith's sanction
  machinery already defines for a sanctioned act. Letters
  defines no number here on purpose: sanction is Faith's
  currency, spent through Faith's own pipes.
- An INSTANT declaration accrues CENSURE pressure through
  Faith's existing at-war/violated-tenet accrual (FAITH-SPEC:
  censure is "a standing pressure VALUE accrued daily (at war
  + violated tenet)") — the priesthood's displeasure at a
  ruler who made their god's people ambushers. Theocracy
  fusion (§C4) makes this bite exactly where it should.
- A faith of the NATION whose god is the leader (state cult,
  FAITH-SPEC) follows the leader's form without censure —
  the cult's doctrine is the ruler, and this spec does not
  pretend otherwise.

### L7.6 The ambush stigma — what the instant form costs

An instant declaration remains legal (§L0) and pays:

- **The Annals entry** (ArgutusCore's append-only chronicle,
  cited as in NPCs §30.10) records the declaration's FORM
  permanently: "declared by letter, seal intact, warning
  given" or "declared without warning". The chronicle is
  append-only; no later act rewrites the entry. A voided
  letter declaration (§L7.4) gains a SECOND entry recording
  the ambush — the pair is the history.
- **A grievance** for the defender: the ambush class, recorded
  in the defender's grievance ledger at
  `letters.ambush-grievance-points` (DESIGN DEFAULT: one full
  grievance, the weight Factions' CB machinery gives a
  border outrage — cited, not redefined here), usable as
  casus-belli support in the defender's future declarations
  and readable by Justice where grievances are evidence.
- Nothing else. No fine, no lockout, no cooldown on the
  instant path. A Fascist state that prefers the knife in the
  dark may pay this price every time and call it policy; the
  system's whole position is that honor is worth buying, not
  that dishonor is banned.

### L7.7 Who else earns the package

The package attaches to the DECLARATION, not the declarer:
treaty ratifications and peace offers delivered by letter earn
their own smaller honors where §L10 says so (a peace offered by
letter carries Faith sanction for open-dealing faiths on the
same §L7.5 hook, and a ratified treaty's Annals entry records
its form). Ultimatums marked FINAL earn the full §L7.1–§L7.5
package when the war opens at deadline (§L10.2) — the warning
was the longest one the system can give. Ordinary Tier 1
correspondence earns nothing mechanical, ever: the package is
for instruments of state, not for writing a lot of letters.

## L8. Interception — the letter can be stolen

### L8.1 The mission

Phase 9 espionage (NPCs §25.11, cited — access levels, mission
classes, attribution rolls, counter-intelligence) gains ONE
mission class here: **INTERCEPT COURIER**. An agent (recruited
citizen or planted player, per §25.11's recruitment law) is
tasked against a faction PAIR or a ROUTE; when a courier of the
watched faction crosses the agent's ground (the route leg
through the agent's cover territory), the interception resolves
through `LetterMath.interceptRoll` (§L12) on the inputs §25.11
already weighs — agent access depth, counter-intelligence
staffing at both ends, route mode danger (the TransportMath
ladder: ROAD is the most dangerous way to travel, SUBWAY the
least — a declaration sent by subway is a declaration that
wants to arrive), escort strength (§L8.4), and the seal (§L9:
a sealed letter cannot be READ without breaking the seal, which
changes the outcome table, §L8.2).

### L8.2 Outcomes

- **UNSEEN PASS.** The courier walks by. Nothing is learned,
  nothing is recorded against anyone. Most interceptions end
  here; espionage is a patient trade.
- **READ & RELEASED** (unsealed letters, or the thief accepts
  a broken seal): the thief READS THE BOOK — it is a real
  item with real text; a Tier 2 thief now knows the terms, the
  war type, the deadline, before the recipient does. The
  letter continues (state INTERCEPTED_READ, invisible in the
  record the SENDER can see — espionage fog cuts both ways and
  Letters reports states honestly only to those entitled).
  If the seal was broken to read it, §L9.3's broken-seal law
  applies at delivery.
- **SEIZED.** The book is taken; the courier is turned back
  (or worse, §L8.5). Delivery FAILS (state SEIZED). The
  instrument never takes effect. The thief holds the physical
  book — evidence, trophy, or blackmail, their choice (§L8.3).
- **THE POUCH EXCEPTION.** A diplomatic pouch (§L5.4) cannot
  be targeted by INTERCEPT COURIER at all. Taking one requires
  open violence against an ambassador — which is not espionage,
  it is the highest-class grievance in the stack (NPCs §28.12,
  cited) committed in daylight, with attribution.

### L8.3 The stolen letter in law

A seized or read letter is **EVIDENCE** under Justice §J3
(cited — evidence records, `JusticeMath.evidenceStrength`):
the physical book in a court's hands proves a declaration was
sent, by whom, in what words. Its THEFT is a crime in the
sender's jurisdiction and a grievance in the sender's ledger
(theft of state papers — casus-belli support of the same class
as §L7.6's ambush grievance). An exposed intercept agent
routes to Justice exactly as §25.11 already routes exposed
spies (trial / exchange / quiet execution under atrocity law).
A defender who lawfully comes by the text — their agent read
it, a transcript reaches them — may ACT on the knowledge: that
is what intelligence is for. There is no rule that a warned
defender must pretend surprise; the honor interval (§L7.3)
binds the DECLARER's sword, never the defender's eyes.

### L8.4 Counter-measures (sender's side)

- **Escort.** Attach soldiers (faction enlisted, NPCs military
  machinery, cited) or a mercenary ESCORT/BODYGUARD contract
  (§29.2 contract classes, cited) to the dispatch. Escort
  strength feeds `interceptRoll` and converts SEIZED outcomes
  toward UNSEEN PASS or a FIGHT — a real fight, in the world,
  between the escort and whoever the agent brings; espionage
  that escalates to steel stops being quiet, with attribution
  consequences under §25.11's existing law.
- **Route choice.** The composer shows the route and its modes;
  sending by tunnel/subway/ship instead of the open road is a
  counter-measure the map itself provides (§L6.2, §L8.1).
- **Decoys.** A sender may dispatch DECOY letters (Tier 0
  books, sealed, identical satchel) on other routes at the
  standard fee: an intercept spent on a decoy is spent. Decoys
  are lawful cunning, recorded in the sender's archive as
  decoys — the Annals do not chronicle them, and a decoy can
  never carry a Tier 2 effect even if delivered first (the
  record knows which book is the instrument).
- **The pouch** (§L5.4), where an embassy exists: slow, sure,
  and priced in diplomacy rather than guards.

### L8.5 The courier's person

A courier under dispatch is a CIVILIAN in transit under a
custom of safe passage the whole stack can read: killing one
is a civilian kill under NPCs atrocity law (reparation +
infamy, cited) AND — where the courier carried a Tier 2
instrument — the §L7.6-class grievance to the sender (state
papers again). Robbing a courier of OTHER cargo is ordinary
crime (§J3). A courier who is merely DELAYED (route blocked,
war closes a road) reroutes or returns per §L6.5; couriers do
not path through active battle claims — they are postmen, not
soldiers, and the routing math treats a claim at war as closed
ground unless the courier's own faction is a belligerent
delivering its own instrument (a declaration courier rides TO
the enemy, by definition; their protection is this section's
law and the escort the sender was wise enough to buy).

### L8.6 Player carriers, honestly

A player carrying a letter can be robbed by ordinary PvP under
the server's ordinary rules — Letters adds NO protection and
NO special drop rules: the book drops or doesn't as the
carrier's inventory does. What Letters adds is the RECORD:
the sender knows a player-carried instrument is only as safe
as the legs carrying it, the estimate band (§L4) says so, and
a faction that hands its declaration to a stranger has made a
diplomatic decision the chronicle will remember if it ends in
a ditch. NPCs §25.11's handicap law binds here too: no NPC
faction's agents rob PLAYER carriers offensively (§L11).

## L9. Seals — tamper evidence, not magic

### L9.1 What a seal is

A FACTION SEAL is a credential in Letters' seal registry: the
faction's registered mark (name + emblem text), applied to a
letter at dispatch, recorded in the letter record and written
into the book's lore ("Sealed with the mark of —"). This spec
deliberately does NOT create a physical signet item class:
signets, matrices and wax belong to the Artifacts design space
(forward-reference only — if Artifacts later makes a signet a
physical artifact, the registry reads the artifact; the law in
this section does not change). A personal seal exists for
Tier 0/1 player mail on the same registry (a player's mark is
their name until they register better).

### L9.2 What a seal does

A sealed letter's book cannot be OPENED (read) through the
dispatch/delivery flow without breaking the seal: the record's
seal state flips INTACT → BROKEN and the book's lore gains
"the seal is broken". Anyone can still read a book they
physically hold — Minecraft is Minecraft — but the RECORD
knows, the recipient is told at delivery, and §L9.3 runs. A
seal is tamper EVIDENCE: it does not keep secrets from thieves,
it makes thievery visible. Confidentiality comes from §L8's
failures never happening, not from wax.

### L9.3 Broken-seal law

A Tier 2 instrument delivered under a BROKEN seal is
**contestable**: its legal effect (the war, the treaty) STANDS
— a declaration read by thieves is still a declaration, and
the defender may not pretend otherwise — but its BONUS
PACKAGE (§L7) is VOID: the honor of the thing was compromised
on the road, and the package pays for honor. The Annals entry
records "delivered under a broken seal". Forging a seal —
applying a mark not one's own, by espionage mission or any
other path — is a Justice crime (fraud class, §J3 evidence,
cited) and a grievance of the §L7.6 class to the forged
faction; a forged instrument is VOID IN FULL (unlike a broken
seal, a forged seal means the act never happened) and its
delivery triggers an automatic investigation record in the
victim faction's jurisdiction.

## L10. The other instruments, briefly

### L10.1 Treaties — the two-letter exchange

A treaty OFFER travels as a Tier 2 letter with structured
terms (the Factions diplomacy relation set, cited — Letters
adds no new treaty types). The recipient's answer is one of:
ACCEPT (countersign in the `/letter` inbox or by command —
the countersign is the recipient's seal applied to the
record), DECLINE (a Tier 1 reply is customary; silence is
also an answer, and the offer EXPIRES per §L13), or COUNTER
(a new offer letter back). On countersign, the treaty TAKES
EFFECT AT ONCE — law reads the record — and a ratified COPY
travels back to the sender by courier for their archive. If
the return copy is intercepted, the peace still holds: theft
steals paper, not peace (§L8's record/book split, §L2). The
Annals entry records both forms (offer by letter, ratified by
letter / at the sword's point in person, as the case may be).

### L10.2 Ultimatums — the longest warning

An ultimatum is a Tier 2 letter carrying DEMANDS (structured:
the Factions peace-terms/goal set, cited — tribute, claims,
subject status, the existing vocabulary of surrender) and a
DEADLINE that runs from DELIVERY (`letters.ultimatum-deadline-
hours`, DESIGN DEFAULT 48 real hours). Compliance within the
deadline = the demands execute as a treaty (§L10.1's effect
path). Refusal (an explicit reply) or expiry UNMARKED = the
sender holds a fresh casus belli of the strongest documentary
class (the ultimatum itself is the evidence, §J3). An ultimatum
marked **FINAL** is a declaration in an envelope: at deadline,
unmet, the war OPENS automatically with the FULL §L7 package —
legitimacy credit, rested sword, faith sanction — because no
declaration in the stack was ever more warned. A FINAL
ultimatum met at the deadline hour is a surrender without a
war, and the Annals record it as exactly that.

### L10.3 Peace offers & ransom notes

A peace offer by letter (§L3 item 4) earns the sender §L7.5's
faith sanction where doctrine applies — open dealing in peace
as in war — and its form is recorded with the war's closing
Annals entry. A ransom demand (§L3 item 5) is a Tier 2 letter
to the prisoner's faction (or family, for citizens — NPCs
§28.13 lines hold people, cited): amount, prisoner, deadline;
payment rides the existing purse/treasury rails on acceptance
(countersign, §L10.1), release rides §28.4/J6's own machinery.
A ransom note intercepted tells the thief where the prisoner
is worth money — intelligence, with all §L8's consequences
and none of §L8's protections for the thief.

## L11. NPC factions & the Director — the NEVER list holds

- **The Director NEVER declares war** (NPCs §25.7 NEVER list,
  cited — no wars, under any mandate). It follows that no
  Director may DISPATCH a Tier 2 declaration or FINAL ultimatum
  for a player faction, under ANY mandate, ever. An ADVISOR-
  mandate Director may DRAFT an instrument into the leader's
  outbox (composed, sealed-pending, one click from dispatch);
  the dispatch act itself — the click, the command — is the
  human leader's alone. Steward and Viceroy mandates change
  nothing here: formal instruments of war are the one envelope
  the machine never sends.
- **NPC factions' own declarations** come only from genuine
  faction decisions — the politics machinery of NPCs §25.9
  (votes, warlord's word, the government tables, cited) —
  never from a Director's initiative. Where an NPC faction may
  lawfully declare at all (the handicap law of §25.11 governs
  WHETHER: no offensive war on player factions, full stop), it
  chooses its form by persona: `letters.npc-letter-share`
  (DESIGN DEFAULT 0.7 of lawful NPC declarations travel by
  letter — most rulers in this world are honorable, and the
  player who is declared on by letter was warned by the road).
  NPC factions earn the §L7 package on the same terms as
  players when they earn it — symmetry is the stack's law —
  and pay the §L7.6 stigma when they ambush, in the same
  Annals, in the same ink.
- **NPC interception of player letters: defensive only.**
  §25.11's handicap (no offensive espionage against player
  factions) binds INTERCEPT COURIER exactly as it binds every
  other mission: an NPC faction's agents may watch their own
  borders and catch a courier ENTERING their ground on a
  mission against them (counter-intelligence, §25.11 cited);
  they do not hunt player couriers on the open road. Player
  factions' agents face no such limit against NPC couriers —
  the handicap protects players, not the simulated.
- **NPC factions receive letters** at their post desks like
  anyone; a player declaration delivered to an NPC faction
  opens war under Factions' law with the §L7 package intact —
  the machine's factions are owed the same warning as kings,
  and the Annals will say the player gave it (or didn't).

## L12. Math-as-spec — `LetterMath` (pure logic, tested with the implementing build)

- `legTicks(distanceBlocks, mode) → ticks` — one route leg:
  distance ÷ (base rate × mode multiplier), mode multipliers
  from §L6.2; SHIP legs snap to the sea route's schedule
  (NPCs ShipMath, cited — LetterMath consumes its departure
  table, never recomputes it).
- `travelTicks(legs) → ticks` and `deliveryWindow(dispatch,
  legs) → [earliest, expected, overdue]` — the §L4 estimate
  band and the §L6.5 overdue trigger; `earliest` is never
  before the §L6.3 formal floor for Tier 2.
- `honorKept(hostileActs, dispatch, delivery, graceHours) →
  bool` — §L7.4's voiding as a pure predicate over the war
  record's act log: any qualifying act in (dispatch,
  delivery + grace] → false. The act log is Factions' war
  record (cited); LetterMath judges, it does not watch.
- `bonusEligibility(record) → {legitimacy, exhaustionFactor,
  sanction}` — §L7 as one function over the delivered record:
  requires tier 2, form LETTER, seal INTACT at delivery,
  `honorKept` true, first declaration of the war. Every
  consumer (Crown accrual, Crown ledger, Faith sanction) reads
  THIS verdict; no consumer re-derives it.
- `interceptRoll(access, counterIntel, modeDanger, escort,
  sealed) → outcome` — §L8.2's table as weighted bands over
  §25.11's input set; mode danger from the TransportMath
  ladder (cited values, ROAD 1.0 → SUBWAY 0.1). Sealed letters
  shift READ outcomes toward UNSEEN PASS (the thief must
  choose the broken seal) — the roll decides opportunity, the
  seal decides price.
- `courierFee(distanceBlocks, tier) → amount` — §L5.3 board
  pricing: base + per-distance, Tier 2 carrying a state-papers
  premium (and the board shows why).

## L13. Config (`letters.*` — ALL DESIGN DEFAULTS, awaiting Tyler / the balance audit)

```yaml
letters:
  courier-blocks-per-day: 1200        # §L6.2 base rate
  leg-multipliers: { road: 1.5, bridge: 1.6, tunnel: 1.75,
                     subway: 2.5, ship: 1.2, project-road: 2.0 }
  minimum-formal-delivery-hours: 1    # §L6.3 the floor
  declaration-legitimacy-delta: 4     # §L7.1 Crown ledger event
  declaration-exhaustion-factor: 0.5  # §L7.2
  declaration-exhaustion-days: 3      # §L7.2
  defender-grace-hours: 6             # §L7.3 honor interval
  ambush-grievance-points: 1.0        # §L7.6 one full grievance
  ultimatum-deadline-hours: 48        # §L10.2
  offer-expiry-days: 7                # §L10.1 unanswered offers lapse
  overdue-margin: 1.5                 # §L6.5
  npc-letter-share: 0.7               # §L11
  courier-fee-base: 10                # §L5.3 / courierFee
  courier-fee-per-1000-blocks: 5
  courier-fee-tier2-multiplier: 2.0
  decoys-per-dispatch: 3              # §L8.4 cap
```

No value in this block is Tyler-locked. The two with balance
teeth — the legitimacy delta and the exhaustion factor — are
flagged for the closing audit by name.

## L14. Surfaces (INTERFACE LAW — full parity, no exceptions)

Per the standing INTERFACE LAW (Tyler 2026-11-27, quoted in
full in the Crown SPEC): every function below ships as a GUI
path AND a text command with full parity, tab completion and
help; admin/RCON in addition; controller parity rides the GUI.

- **`/letter` hub (GUI)** — inbox (delivered letters, seal
  state shown, read in place), outbox (drafts incl. Director-
  drafted instruments awaiting a leader's dispatch, §L11),
  in-transit board (own letters: state + estimate band),
  archive (the faction's Tier 1+ record, transcripts readable),
  composer (tier picker → terms pickers for Tier 2 → free
  page), mailbox designation, seal registry view.
- **`/f` diplomacy panel** — the existing relation panel gains
  the declaration FORM choice on its declare confirm screen
  (INSTANT / BY LETTER, with the §L7 package listed on the
  letter option and the §L7.6 stigma named on the instant
  one — the choice is informed or it is not a choice), and a
  letters tab mirroring the `/letter` hub for the faction.
- **Commands** — `/letter` (hub) · `/letter compose|send|
  inbox|outbox|transit|archive|read <id>|seal|mailbox|
  countersign <id>|decline <id>|decoy` · `/f war <target>
  [type] letter` extends the existing declaration command with
  the form flag (the instant path's syntax is untouched) ·
  admin: `/letter admin status|trace <id>|void <id>` (RCON:
  delivery states, route inspection, a stuck-letter release —
  never a silent delivery: an admin-forced delivery is logged
  and Annals-exempt, flagged in the record as carried by the
  gods, which is to say by staff).

## L15. Tests (build-time, both variants)

LetterMath suites (leg/window math incl. the formal floor,
honor predicate over synthetic act logs, eligibility matrix —
every §L7 condition independently falsifiable, intercept bands
monotonic in each input); record state-machine tests (no path
from SEIZED/LOST to DELIVERED; broken-seal delivery voids the
package but not the act; forged seal voids the act); the
TWO-CHANNEL invariant (instant declaration byte-identical in
effect to a world without Letters installed — the module's
presence must be provably free to ignore); Director NEVER
tests (no mandate state from which a dispatch call is
reachable); handicap tests (no NPC offensive intercept against
player couriers); append-only tests (voiding writes a second
ledger/Annals entry, never edits the first).

## L16. Interlocks — the citation table

| Letters needs | From | Cited as |
|---|---|---|
| War, war types, declaration, CBs, peace terms | ArgutusFactions SPEC | `declareWar` + form field; government declare tables; diplomacy panel |
| Legitimacy ledger events; exhaustion accrual | ArgutusCrown §C4 / §C3 | ledger-event-only rule; accrual modifier pattern (§C3 mercenary precedent) |
| Doctrine predicate; sanction; censure pressure | ArgutusFaith FAITH-SPEC §F10 | tenet-compliance machinery; `censurePressure`; state-cult exception |
| Evidence; fraud; theft of state papers | ArgutusJustice §J3 | evidence records; `evidenceStrength`; exposed-spy routing |
| Citizens, desks, purses, atrocity law | ArgutusNPCs SPEC §8, atrocity table | POST DESK as a service desk; civilian-kill law |
| Transport modes, routes, sea schedules | ArgutusNPCs `TransportMath`, §28.6 | mode ladder + danger order; ShipMath departures |
| Highway speed | ArgutusNPCs §30 (Great Projects) | completed inter-claim ROAD project legs |
| Espionage missions, access, handicap | ArgutusNPCs §25.11 | INTERCEPT COURIER as one mission class |
| Ambassadors & embassies | ArgutusNPCs §28.12 | the diplomatic pouch; highest-class grievance |
| Mercenary escorts; band post contracts | ArgutusNPCs §29 | escort/bodyguard classes; command responsibility |
| Prisoners & ransom law | ArgutusNPCs §28.4, Justice §J6 | ransom note is an envelope only |
| Politics; Director mandates & NEVER list | ArgutusNPCs §25.9 / §25.7 | genuine decisions declare; the machine never dispatches |
| The chronicle | ArgutusCore (the Annals) | append-only; form recorded permanently (§30.10 citation pattern) |

## OPEN QUESTIONS for Tyler — RULING PASS 2 (Tyler, 2026-11-27)

Q1. **The pouch and declarations.** §L5.4 lets a declaration
travel by diplomatic pouch and earn the full package — the
herald in the hall. Alternative: pouch-carried declarations
earn everything EXCEPT §L7.2 (the pouch is too safe for the
rested sword). Draft position: full package — the ceremony is
the point. Your call.
**RESOLVED (R61, Tyler 2026-11-27): guaranteed delivery earns
ZERO bonuses — stricter than either option drafted.** A
declaration sent by the pouch (or any safe channel) is valid
and opens its war, but earns no part of the §L7 package; the
full package is earned only by hand-carried, risk-bearing
delivery. §L5.4 and the §L7 eligibility rule now state this
as law; the pouch keeps its true value, certainty.
Q2. **Player-carried Tier 2 and the honor interval.** If a
player carries a declaration and simply WALKS INTO the enemy
capital fighting, is the package void at dispatch-of-violence
even before deposit? Draft position: yes — §L7.4 reads the
act log, not the carrier type; a carrier brawling en route is
the faction's hostile act. Flagged because it makes factions
answerable for their chosen legs.
**RESOLVED (R62, Tyler 2026-11-27): the draft is REJECTED.**
"No, the carrier fighting doesnt make anything void." §L7.4
now voids only on FACTION acts — ordered operations and
members' acts in the war context (a carrier who walks into
the capital fighting AS the war's opening is a faction act;
a carrier's private brawl en route is his own affair and his
own liability). The distinction is written into §L7.4's text.
Q3. **Tier 0 mail to offline players** holds at the recipient's
mailbox chest indefinitely in draft. Should stale mail EXPIRE
(record-archived, book left as a mundane book) after a config
span — draft says 30 days — or is a letter that waits forever
the correct postal service?
**RESOLVED (R63, Tyler 2026-11-27): expiry stands at 30
days.** Undelivered Tier 0 mail expires at the config span
(record archived, the book left as a mundane book).
No design change.
Q4. **Alliance proposals** are Tier 1 in draft (no letter
bonus, no letter requirement). If alliances gain mechanical
weight later (Crown coalitions, §C5, are war-side), should
ratifying one join the Tier 2 list? Draft: not until an
alliance DOES something a signature should gate.
**RESOLVED (R64, Tyler 2026-11-27): NOW.** Alliance
RATIFICATION is a Tier 2 instrument from the first build —
§L3's list gains item 6 (proposals remain Tier 1 talk; the
ratification is the signature that gates).
Q5. **Decoy cap** (`decoys-per-dispatch: 3`) — is a decoy
economy war you want? Unlimited decoys at full fee is self-
balancing in draft's view; the cap exists so one rich faction
cannot flood every road with fake state papers. Keep, raise,
or cut?
**RESOLVED (R65, Tyler 2026-11-27): the cap stands at 3.**
No design change.
Q6. **The broken-seal declaration** (§L9.3): effect stands,
bonus void. The harder alternative — a broken-seal declaration
is void in full and the war never opens — rewards interception
with the power to PREVENT wars by stealing one letter. Draft
rejected it (theft should inform and shame, not veto), but it
is the single most consequential call in this spec and it is
yours.
**RESOLVED (R66, Tyler 2026-11-27): the draft stands.**
A broken seal voids the BONUS, never the act — theft informs
and shames; it does not veto a war. No design change.

---

## Changelog

### 1.0.1 / 1.0.1-hybrid1 (2026-11-28, audit fix sweep)
Fixes from the 2026-11-28 codebase audit (~/workspace/argutus-audit-2026-11-28.md). No locked design number or mechanic changed.
- **HIGH-1 (Letters hooks):** all six hooks (Factions, Crown, Faith, NPCs, Core, Vault) converted to the NPCs 1.4.2 RetryableHook pattern — transients (target absent / not yet enabled / manager() or data() null / Vault provider not yet registered) NEVER latch; only genuine post-enable reflective signature failures hard-cache, with a distinguishing "HARD FAILURE (cached)" log line. Enable-path available() calls are log-only and cannot poison state. A HookRetryDriver (config hooks.retry-interval-ticks 300 / hooks.retry-max-attempts 40, additive keys) retries pending hooks until they settle. New pure logic: logic/HookRetryMath (+9 tests).
- **MED-8:** LettersStore.save() now writes a temp file in the same directory and atomically renames it over letters.yml (fallback to plain replace where ATOMIC_MOVE is unsupported) — a crash mid-save can no longer corrupt the only copy.
- **MED-9:** delivery state is persisted in the Letters store (LettersData: interceptResolved, bookClaimed, routes). An intercept outcome is rolled at most once ever, a claimed book stays claimed (claimBook saves immediately), and route legs survive restart. Migration-safe: pre-1.0.1 saves lack the keys and default empty (pre-fix behavior), so no outcome for a letter already delivered is retroactively changed.
- Tests: 49 per variant (was 38), all green on both variants.
