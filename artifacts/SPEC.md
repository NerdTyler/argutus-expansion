# ArgutusArtifacts — SPEC (expansion wave design of record, 2026-11-27)

Named, unique, PHYSICAL things with real history: the sword
forged for a faction's founding, the saint's relic resting in a
Faith cathedral, the coronation regalia a dynasty would go to
war to get back. A SIXTH stack addon (working name
"ArgutusArtifacts" — Tyler may rename, Crown QC1 precedent).
Separate jar, both variants, house architecture law: softdepend
ArgutusFactions / ArgutusCore / ArgutusNPCs / ArgutusFaith /
ArgutusCrown / ArgutusJustice / ArgutusCompanies / Vault,
graceful degradation, INSTALL-ORDER INDEPENDENT with first-run
catch-up (A1.4). Build slot: the post-Phase 9 expansion wave,
alongside the other five approved systems (Banking, Traditions,
Great Projects, Charters, Tournaments) — Artifacts is a
CONSUMER of several of them (A3) and blocks on none of them:
every creation path that depends on a sibling system degrades
to the paths that exist today.

## A0. THE LAW (governs every section)

1. **PHYSICAL OR IT DOESN'T EXIST.** An artifact is a real
   Minecraft item in a real inventory, chest, frame or hand.
   There is no virtual artifact inventory, no menu-only item,
   no artifact that lives in a GUI. If the item is not
   somewhere in the world, the artifact is LOST (A9) — the
   registry records facts about the world, it never replaces
   the world.
2. **ONE OF ONE.** Each artifact id has exactly ONE live bound
   item in the world. Ever. Duplication is not a balance
   problem to be tuned; it is a defect to be detected and
   destroyed (A2.3, invariant I1).
3. **NO MAINTENANCE.** Nothing here pings a player to go do a
   chore (Crown §C0 law, adopted verbatim). Custody, display,
   inheritance and reconciliation all run on the daily cycle
   or on events that were already happening. An artifact asks
   nothing of its holder except existing.
4. **EFFECTS ARE EVENTS, NOT AURAS.** Artifacts grant NO
   standing buffs and NO direct score adds anywhere. Their
   mechanical weight enters other systems exclusively as
   ledger EVENTS those systems already know how to price
   (A5) — above all Crown §C4: there is NO API path that adds
   legitimacy outside the event ledger, and Artifacts does not
   create one (invariant I2, tested like Crown's own).
5. **HISTORY IS THE CONTENT.** The provenance ledger (A4) is
   append-only and is the artifact. A sword anyone can craft
   is loot; a sword whose ledger reads *forged for the
   founding of Argutus → held by three rulers → stolen in the
   Night of the Long Raid → ransomed back* is an artifact.
   Fame is provenance length, priced by `FameMath` (A10).

## A1. What an artifact is

### A1.1 The record

Each artifact is a registry record owned by this plugin
(`artifacts.yml`): id (UUID), class (A1.2), display name
(minted at creation, renameable only by a Crown-class event —
coronation, canonization, united-kingdom merge; casual renames
do not exist), base item description (material + cosmetic
components captured at mint so a lost artifact's description
survives it and a forgery can be told from the real thing),
minted-by / minted-for (person, line, faction or faith),
mint event + day, current custody (A6.1), fame inputs
(provenance length, holder count), state (HELD / DISPLAYED /
IN-TRANSIT / LOST / DESTROYED), sanctified flag (A9.3), and
the provenance ledger
(A4). The physical item carries the artifact id in its
persistent data; the item's visible name/lore is presentation
only — the binding is the id, never the name (names can be
anvil-copied; ids cannot be player-forged).

### A1.2 Classes

- **REGALIA** — the insignia of a faction or line: crown,
  scepter, founding charter-seal, enthronement sword. Bound
  at mint to a FACTION or a LINE (NPCs §28.13). The class
  Crown prices (A5.1).
- **RELIC** — a faith object: saint's remains, prophet's
  staff, the first altar-stone of a founding temple. Bound at
  mint to a FAITH (Faith §F1). The class Faith prices (A5.2).
- **NAMED WEAPON / MASTERWORK** — a commissioned piece whose
  fame is its makers and holders (A3.1). Bound to a PERSON or
  LINE; unbound masterworks (held by whoever holds them) are
  legal and common at the low end.
- **TROPHY** — an artifact (or former banner/standard, Factions
  military addendum's flag-concession precedent) CAPTURED in
  war and displayed by the captor (A8.3). Trophy is a custody
  STATE layered on the original class, never a mint class: the
  loser's regalia in your hall is still their regalia — that
  is precisely the humiliation, and precisely why they will
  pay ransom (A7.3) or declare to get it back (A8.3).
- **PRIZE** — minted by a tournament host as the stake of a
  named tournament (A3.4). Becomes a MASTERWORK in the
  winner's hands with the tournament as its mint event.

### A1.3 Who can hold one

Players, citizens (a citizen ruler holds the faction's regalia
exactly as §28.13 citizen leaders hold office), factions (the
faction vault = a designated container, A6.2), and faiths (a
relic's home temple, A6.2). A holder is a custody FACT, not a
permission: anyone physically holding the item holds the
artifact, rightfully or not — rightfulness is what the
provenance ledger and Justice are for (A8).

### A1.4 First-run catch-up

Install-order independence (Faith §F12 / Justice §J1
principle): on first enable against an existing world,
Artifacts seeds nothing retroactively into players' hands. It
(a) offers each existing faction ONE founding-regalia mint
through the commission flow at the seeded discount (A3.1 — a
prompt in the /artifact hub, highlighted, un-nagged, no
penalties, exactly the Justice law-pending pattern), (b)
registers any Faith holy-site temples (Faith §F4 definition:
founding temples + highest-tier cathedrals) as relic-eligible
homes awaiting canonization events, and (c) mints the seeded
world artifacts (A3.5). No existing item in any inventory is
ever retroactively bound.

## A2. Binding, tracking, anti-duplication

### A2.1 The binding

At mint, the physical item is created by the plugin (never
taken from a player's hand) and stamped with the artifact id.
From that moment the item IS the artifact wherever it goes:
inventory, chest, item frame, armor stand, dropped entity,
another player's inventory. Enchantments, damage and cosmetic
changes to the item do not affect the binding.

### A2.2 Tracking — coarse, honest, free

The registry tracks custody at the granularity the world gives
for free, updated on events that already fire (pickup, drop,
container close, frame place/break, entity death, inventory
clicks are NOT tracked — no per-click surveillance, ThinkPad
performance budget NPCs §9 applies): current holder (player /
citizen / container position + claim / display point / dropped
entity), last-change day. Location shown in surfaces is
custody-level ("held by <name>", "displayed in the hall of
<faction>", "in a container in claim <x>"), never live
coordinates of a person. A holder's location is their own
business; the artifact's custody is history's business.

### A2.3 Duplication — detection and deletion

If two live items ever present the same artifact id (dupe
glitch, plugin conflict, admin error), the daily reconciliation
(A6.3) and any custody event detect it: the instance with the
older continuous custody chain keeps the binding; the other is
DELETED — removed from the world outright (Tyler's ruling R3,
2026-11-27: dupes are deleted; there is no replica state). The
deletion is written into the true artifact's provenance
(DUPE-DELETED entry, with the circumstances as recorded) —
the item dies silently, its death does not. A look-alike item
with no binding is just an unbound item; selling one AS the
artifact is fraud under the theft article's family in Justice
(§J2 offense list is Justice's to extend; Artifacts supplies
the attestation — the genuine item carries the binding, the
fake does not). Invariant I1 is tested: after any
reconciliation pass, live bound instances per id ≤ 1.

## A3. Creation paths

Four mint paths plus seeding. Every mint writes the MINTED
provenance entry and an Annals line (A4.2) — an artifact nobody
heard of being made is a contradiction.

### A3.1 Commissioned forging (Companies + NPCs)

The primary path. A faction, company, line head or player posts
a FORGING COMMISSION on the Companies contract board (§6 —
escrowed payment, poster confirmation, the existing machinery;
Artifacts adds the commission TYPE, not a second board).
Fulfillment requires: a SMITHY (the town-planner building set,
NPCs §19.1 — Smithy already exists in the planner's template
list) staffed by a smith citizen, materials consumed from the
material chest (NPCs §21.1 — the three-stores discipline:
materials are consumed, never conjured, never a faucet), and
time on the daily cycle (a commission is a project with a day
count, not an anvil click). The smith's level and the material
tier set the artifact's starting fame band (A10) — a masterwork
from a legendary smith starts famous; it does not start
powerful (A0.4: fame is all it starts with). The commissioner
names it at delivery. A commission posted by a faction's leader
within its founding window (or via the A1.4 catch-up) may be
classed REGALIA/founding; all others are MASTERWORK unless the
commission is a faith's (A3.2) or a tournament host's (A3.4).
Player smiths: a player may fulfill a commission personally if
they hold the anvil-side role the contract specifies — the
zero-build guarantee cuts the other way here: no PLAYER is ever
required to smith; the citizen path always exists.

### A3.2 Faith relics — canonization (Faith)

Relics are not commissioned; they are RECOGNIZED. Faith owns
the sacred facts — Artifacts cites them: a canonization event
in Faith (a prophet's death, §F1/F7 funerals; a martyr under
religious-war persecution, §F11; the founding of a holy site,
§F4) designates an object associated with the event (the
prophet's staff, the martyr's blade, a stone of the founding
altar — the physical item is supplied by the temple's stores or
the deceased's effects, converted by the canonization, never
conjured from nothing) and Artifacts mints it as a RELIC bound
to that faith, provenance opening with the canonization entry.
The relic's home is the temple of the event (shrine → temple →
cathedral tiers, §F3); a relic resting in a cathedral is the
faith's public face (A5.2, A11.3). Canonization cadence is
Faith's pacing law (slow, season-scale, §F8) — Artifacts adds
no second trigger and no way to farm saints.

### A3.3 Discovery (Charters)

When the Charters & frontier system ships, its discovery events
(a stronghold vault, a drowned temple, a monument cache) may
designate a found object as an artifact: mint class by find
(REGALIA of a dead faction, RELIC of a dead faith, MASTERWORK
otherwise), provenance opening *"Recovered at <site> by
<discoverer>"* — the discoverer's name is the artifact's second
entry forever, which is the charter system's reward made
permanent. UNTIL Charters ships, this path is inert: no
discovery events exist, none are faked, and the path is named
here as a remainder, not silently absent.

### A3.4 Tournament prizes

A tournament host (the Tournaments system; festivals, NPCs
§24.4, are its calendar cousins) may stake a PRIZE artifact:
minted by the host faction/company through the commission path
(A3.1) with the tournament as its declared purpose, held in
escrow custody (A6.2) until the result, then transferred to
the winner by the prize ceremony — a provenance entry and an
Annals line with the tournament's name. A prize never fought
for (cancelled tournament) returns to the host unblooded, its
provenance saying so.

### A3.5 Seeded world artifacts + admin grant

At install, a config list seeds a handful of world artifacts
into the world the way Faith seeds world religions (§F1): a
drowned king's regalia in a named vault, a nameless saint's
relic in a seeded cathedral — LOST-state artifacts (A9.2) with
provenance but no holder, discoverable by whoever physically
finds the container. Admin/RCON grant (A11.4) exists for story
correction, is ledgered as ADMIN-GRANTED (provenance never
lies about an OOC mint), and is the only mint path with no
in-world cost.

### A3.6 The Great Work (NPCs §30 masterwork project)

Completion of the masterwork Great Project (NPCs §30.2,
type 7 — added by Tyler's ruling R7, 2026-11-27) mints
exactly ONE artifact through these rules: the class
(REGALIA or NAMED WEAPON / MASTERWORK) and the name are
chosen at the project's dedication, the commissioner is the
building faction, the makers are the project's master crew,
and the mint event is the project's completion. No other
creation rule changes — the Great Work is a commission
(A3.1) whose price is a monument.

## A4. The provenance ledger

### A4.1 Entries

Append-only, per artifact, forever — including after
destruction (a destroyed artifact's ledger is its memorial).
Entry kinds: MINTED (path, maker, commissioner, day) ·
COMMISSIONED · CANONIZED · RECOVERED (discovery) · HELD
(custody change to a person) · VAULTED / DISPLAYED /
UNDISPLAYED (A6) · INHERITED (heir, line, A7.2) · GIFTED
(from, to, occasion) · RANSOMED (from, to, price) · STOLEN
(circumstances as known; attribution may land later, A8.1) ·
RECOVERED-AFTER-THEFT · CAPTURED (war, captor, place) ·
TROPHY-DISPLAYED · LOST (last known custody) · DESTROYED
(cause, actor if any, A9.1) · DUPE-DELETED (A2.3) ·
SANCTIFIED (the rite of preservation, A9.3) ·
ADMIN-GRANTED. Entries are facts with days, never editable;
a corrected fact is a new entry, not an edit (the Annals'
own discipline).

### A4.2 The Annals

Significant entries (mints, canonizations, thefts of
DISPLAYED artifacts, captures of regalia, destructions,
ransoms above the fame threshold) are written to the Annals
through ArgutusCore's chronicle write path — the same seam
NPCs uses for band foundings and quarterings (§28.15, §29.7).
Artifacts keeps no second chronicle. Routine custody changes
stay in the artifact's own ledger, viewable in its provenance
panel (A11.1) — the Annals are for history, not for tracking
who held a sword on Tuesday.

## A5. Effects — events into other people's ledgers

Artifacts own exactly three outputs. Everything else a player
might expect an artifact to "do" is another system's business,
reading these outputs through its own hooks.

### A5.1 Crown — prestige publication + legitimacy EVENTS

(a) **Prestige (a published fact).** `ArtifactPrestigeMath`
(A10) computes a per-faction / per-line prestige contribution
from artifacts currently in that owner's rightful custody
(held, vaulted or displayed — stolen and captured artifacts
publish for their CUSTODIAN's glory and their owner's shame,
which is the point of A8.3). Crown READS this where Crown
already reads prestige: subject liberty desire (Crown §C1)
and the prestige map mode (§C7). Artifacts computes and
publishes; Crown decides what it is worth. If Crown is absent
the number is computed for the /artifact surfaces only.

(b) **Legitimacy events (the only legitimacy interface).**
Crown §C4's law stands untouched: legitimacy is derived from
an event ledger and there is NO API path that adds it from
outside. Artifacts therefore appends EVENTS — of classes
Crown's derivation already prices (victories/triumphs, faith
sanction, reign record) — through Crown's ledger write seam,
never a score. The defined artifact event classes, each firing
on a TRANSITION (never a daily drip — a held crown is a fact,
not a wage):

- `REGALIA_ENTHRONED` — a line/faction's regalia is displayed
  or held at a succession/coronation moment (maps to Crown's
  succession-smoothness input; fires once per reign).
- `REGALIA_CAPTURED` / `REGALIA_RECOVERED` — a triumph event
  for the captor/recoverer, a wound event for the loser (maps
  to victories/triumphs, both directions — Crown prices the
  magnitudes from its config, Artifacts supplies only the
  class, the parties and the artifact's fame as context).
- `RELIC_ENSHRINED` — a canonized relic reaches its home
  cathedral (maps to faith sanction for a state faith of that
  religion; for Theocracies, the fusion reading of §C4/§F4).
- `REGALIA_DESTROYED` — the anti-triumph: the owner's ledger
  takes the wound whether the destroyer is known or not (A9.1).
Deltas are CROWN's config, cited not copied. A test pins the
invariant: no code path in Artifacts mutates a legitimacy
value; the only writes are event appends of the classes above
(I2).

### A5.2 Faith — the relic in the temple

A RELIC resting in a temple OF ITS OWN FAITH is an input to
Faith's temple-presence drift (Faith §F2): the temple converts
as if one tier more present (the drift composition — temple +
priest + missionary + state pressure — is FaithMath's, cited;
Artifacts supplies the single fact "relic of this faith rests
here" through the hook, Faith prices it). A relic in a temple
of ANOTHER faith does nothing but be a grievance with a
location (A8.2). A relic in a Theocracy's seat temple also
feeds the Theocracy tithe correctness already specced in §F2
(priest + temple) — no new money path is created. Pilgrim
flavor (citizen requests to visit the relic's temple, §24.3
request family) is a Faith/NPCs surface reading the same fact;
Artifacts builds no pilgrim mechanics of its own.

### A5.3 Display — identity, with one priced exception

Display (A6.2) is identity and theater, in the heraldry
precedent (NPCs §28.15: arms are pure identity — "no mechanics
read the arms"). Artifacts differ from arms in exactly one
priced way: displayed artifacts publish prestige (A5.1a) at
their full weight while held artifacts publish at a reduced
weight (`PrestigeMath.displayWeight` > `heldWeight`) — what is
shown rules men's minds; what sits in a vault merely exists.
No other mechanic reads a display. Nobody's crops grow faster
because a sword is in a frame.

## A6. Custody & display

### A6.1 Custody states

HELD (a person carries it) · VAULTED (in a designated faction/
company/temple container) · DISPLAYED (on a display point,
A6.2) · IN-TRANSIT (dropped entity, caravan custody — caravans
are NPCs §24.5's; an artifact in a caravan chest is in the
caravan's custody, and a caravan raid is a theft/capture event
under A8's rules, priced by the war it happens in) · ESCROW
(tournament prize or ransom-in-negotiation, A7.3) · LOST (A9.2)
· DESTROYED (A9.1, terminal for the item, not the record).

### A6.2 Display points & vaults

A DISPLAY POINT is a designated item frame, armor stand or
display block inside a faction building — designated the way
buildings carry the banner point for heraldry (§28.15) and
registered in the town-planner building record (NPCs §19).
Faction halls, temples/cathedrals (relics), and embassy
postings are the natural homes; any building the planner knows
can carry one point per config allowance. A DISPLAYED artifact
is ANCHORED: normal interaction cannot remove it — removing
it is a deliberate act the plugin intercepts, which is what
makes display theft a defined act (A8.1) instead of a
right-click. The rightful custodian un-displays freely; anyone
else's attempt IS the theft event, succeeded or not. A VAULT
is a designated container (faction vault chest, company vault,
temple treasury chest): contents are custody facts (A2.2), and
opening rights are the container owner's existing rules —
Artifacts adds no lock system; a vault raid in war is capture
(A8.3), in peace it is theft (A8.1), and the difference is the
war state, not the chest.

### A6.3 The daily reconciliation

Once per daily cycle (and on enable), Artifacts reconciles:
every bound item seen since last pass updates custody; every
artifact unseen past the LOST threshold (A9.2) changes state;
duplication is checked (A2.3); prestige is republished (A5.1a);
pending inheritances settle (A7.2). No player is notified of
routine reconciliation — the gazette and Annals carry only
A4.2-class events. This is the entire upkeep of the system,
and it is the Director's, not the player's (A0.3).

## A7. Transfer

### A7.1 Gift

Holder → recipient, in the /artifact hub or by command
(A11): player-to-player gifts confirm on both sides; gifts to
a citizen, line, faction or faith are one-sided (the receiving
institution's acceptance is its leader's/Director's standing
policy, set once — the no-maintenance rule again). A gift of
REGALIA bound to a line is not the holder's to give outside
the line: regalia transfers ride succession and capture law
(A7.2, A8.3), and the gift surface says so instead of failing
silently. Every gift is a GIFTED provenance entry; a gift
between factions is a diplomacy fact the gazette may note
(fame threshold, A4.2).

### A7.2 Inheritance — artifacts follow the LINE

Artifacts are property with a memory, and inheritance is
where the bloodline system (NPCs §28) does the work —
Artifacts cites it, never re-implements it:

- **Citizen death:** the death-purse waterfall (§4.6.1) moves
  MONEY; artifacts are not money and never enter the waterfall.
  A citizen's personal artifacts pass to their children first
  (children are the first heirs — §28.11's inheritance rule),
  then to the LINE's head (§28.13), then to the faction vault.
  The funeral discount/priest facts of §F7 are Faith's; the
  artifact simply changes custody at the same reset the
  waterfall runs, ledgered INHERITED.
- **Player death (the character, not the respawn):** artifacts
  in a dead player's custody pass per the player's designated
  heir — the `heirs` store and its `designatedHeirOf` read API
  (§28.11) — with faction succession reading its own /f heir
  exactly as Factions 1.4.0 already does. No designated heir:
  line head, then faction vault, then LOST-with-provenance
  (A9.2) if no institution exists to receive it.
- **Line extinction:** if a line ends (no heirs, no head),
  its regalia pass to the faction vault as STATE regalia
  (bound re-reads faction, provenance records the extinction);
  if the faction is also gone, the regalia become LOST world
  artifacts — the drowned king's crown of A3.5 is what a dead
  dynasty's regalia looks like two generations later.
- **Regalia and succession:** at a succession, the faction's/
  line's regalia custody follows the new holder automatically
  at the succession reset — the crown goes to the crowned.
  A contested succession (Crown §C4 pretenders) leaves regalia
  custody with whoever PHYSICALLY holds them: a pretender
  holding the crown is a fact Crown's pressure math may read;
  Artifacts adjudicates nothing.

### A7.3 Ransom & negotiated return

A captured or stolen artifact may be ransomed back. The flow
mirrors prisoner ransom (NPCs §28.4: price = base + per-level,
a TRANSFER, never a faucet): `RansomMath` (A10) prices by
class and fame; either side may open the offer (holder offers
return-for-price, owner offers price-for-return); acceptance
moves money through Vault/faction treasuries and the item
through ESCROW custody (A6.1) in the same transaction — no
trust-me trades, no item-first scams; the plugin is the
escrow, as Companies §6 escrows contracts. A ransom completed
is a RANSOMED provenance entry and, above the fame threshold,
an Annals line. Refusal is free and final for that offer;
siege, theft-back and war remain the other negotiators.

## A8. Theft, espionage, war

### A8.1 Theft — a Justice case class

Stealing an artifact is THEFT under the victim faction's law
code (Justice §J2 — theft is already an article; Artifacts
registers artifact theft as the theft article's named
aggravated class, severity floor SERIOUS for displayed or
regalia/relic theft, config). The case machinery is Justice's,
cited whole: evidence records with presence sampled at the
event (§J3) — and display theft is evidence-RICH by design:
breaking an anchored display in a built hall leaves a strong
physical trace and the witness sampling of a populated
building, fed into `JusticeMath.evidenceStrength` as inputs
(Artifacts supplies the facts; JusticeMath prices them — no
second evidence math). Warrants, bounties and courts follow
§J3/§J4 unchanged. An unattributed theft still writes the
STOLEN provenance entry (circumstances known, actor unknown)
and the victim's grievance; attribution arriving later (a
caught spy talks, §25.11's exposure path) amends by new entry,
never by edit (A4.1).

### A8.2 Theft across borders — espionage act, war act

Taking a DISPLAYED artifact from a FOREIGN faction's hall or
temple is not domestic crime with a longer walk home; it is
an act of state. Two shapes: (a) **Espionage theft** — an
agent operation under NPCs §25.11 (observation, theft,
sabotage, influence — artifact theft is the theft mission's
high end; access level Desk/Officer required to reach a
display; attribution rolls are espionage's, exposure routes
the agent to Justice exactly as §25.11 already routes exposed
spies). The Director NEVER rule extends by citation: no
Director runs artifact theft against a player faction.
(b) **Open theft / raid** — a player (or a war party) takes it
in person: if the factions are at war, it is CAPTURE (A8.3);
if at peace, it is a grievance + casus belli input to the
victim faction, in the pattern of Faith §F11 (seizure or
desecration of temples/holy sites grants a standing CB to
every faction of that faith — relic theft from a temple IS
desecration under that definition, cited, and co-religionist
factions receive the CB, not only the victim). Justice still
records the offense for any court that ever gets the thief.

### A8.3 Capture in war — the trophy law

When a claim containing displayed or vaulted artifacts falls
(occupation, Crown §C8) or a carrier is defeated in war, the
artifacts there may be CAPTURED by the victor: custody moves,
provenance records CAPTURED (war, captor, place), and the
captor may display them as TROPHIES (A1.2) — the Factions
banner-concession precedent (the loser's banner displayed at
the winner's hall) generalized to everything a hall can hold.
Capture fires the Crown events of A5.1b both directions.
**The vesting rule (Tyler's ruling R4, 2026-11-27):** an
artifact dropped by a defeated or slain carrier and picked
up by an enemy is mere POSSESSION, not capture. Capture —
and with it trophy rights, the CAPTURED provenance entry and
the A5.1b Crown events — vests only after the enemy side
holds the artifact continuously for a full day
(`artifacts.capture.vest-hours`, DESIGN DEFAULT 24). Before
vesting, recovery by the owner's side is simple repossession
and writes no capture history; a possession interrupted
resets the clock.
Peace terms may include artifact RETURN as a clause — the
peace-terms GUI gains artifact clauses the way it lists
privileged hostages by name (NPCs §28.14's precedent: persons
as first-class peace clauses; artifacts join that list by the
same pattern, cited). An artifact NOT returned at peace stays
captured, lawfully: ransom (A7.3), a later war, or a thief
(A8.1) are its roads home. Executing the parallel exactly:
destroying a captured artifact is A9.1's worst class.

## A9. Loss & destruction

### A9.1 Destruction — permanent, priced, remembered

An artifact item destroyed by the world (lava, fire, void,
cactus, explosion, despawn past recovery) is DESTROYED: the
record closes (state DESTROYED), the provenance takes its
final entry, the Annals record it, and Crown takes the
`REGALIA_DESTROYED` event where applicable (A5.1b). Design
choices, stated plainly:
- **Environmental destruction is REAL by default.** Carrying
  the founding sword into a lava lake is a decision with a
  price; a system that makes regalia fireproof makes carrying
  them meaningless. The dropped-item despawn window for bound
  items is EXTENDED (config, A12) so a battlefield death is
  recoverable by whoever wins the field — destruction should
  come from the world's hazards, not from a five-minute timer
  nobody could beat.
- **Deliberate destruction is an act.** A player who destroys
  an artifact (the lava is aimed, not stumbled into — the
  plugin cannot read intent, so ANY destruction of a CAPTURED
  or STOLEN artifact by its non-owner custodian is treated as
  deliberate) commits the system's worst ledger act, parallel
  to executing a privileged hostage (NPCs §28.14: "the single
  worst ledger entry the system has"): maximum grievance to
  the owner line/faction, infamy input, and — for a RELIC —
  desecration under Faith §F11 with its standing CB to every
  co-religionist faction. Justice records it under the theft
  article's family (destruction of another's property,
  aggravated) for any court that gets them.
- **No resurrection.** A destroyed artifact is never re-minted
  with its history. A faction may commission a SUCCESSOR
  (A3.1) — a new artifact whose provenance opens by citing the
  destroyed one ("forged to replace <name>, lost to <cause>").
  History continues; it does not rewind.
Tyler ruled on the alternative (R2, 2026-11-27): destruction
stays REAL as above — and a single artifact may be exempted
from it by rite. That exemption is A9.3.

### A9.3 The rite of preservation — making one artifact indestructible

An artifact may be made INDESTRUCTIBLE by an officiated rite
(Tyler's ruling R2, 2026-11-27):

- **Venue and officiant:** a cathedral-tier temple (Faith
  §F3) of the artifact's bound faith — for REGALIA, the
  owning faction's state-faith cathedral; for an unbound
  MASTERWORK, any cathedral whose faith does not forbid the
  item's nature (Faith's tenets decide; Artifacts supplies
  the request). A priest officiates (Faith's officiant
  machinery, cited); the artifact's lawful holder presents
  it — a thief cannot sanctify stolen goods.
- **Cost:** heavy, and consumed — treasury money plus rare
  materials burned at the altar (config, A12:
  `artifacts.rite.cost` 2500, `artifacts.rite.material-days`
  7 of preparation; both DESIGN DEFAULTS). The rite is a
  project-grade expense for a permanent exemption.
- **Effect:** the item becomes immune to environmental and
  deliberate destruction alike — lava, fire, void, cactus,
  explosion and despawn cannot take it, and a custodian's
  attempt to destroy it simply fails. It can still be
  STOLEN, captured (A8.3), ransomed, inherited and LOST
  (A9.2) exactly as before: the rite removes death, not
  drama. Provenance records SANCTIFIED (temple, officiant,
  day). The rite is one-way; there is no un-sanctifying.

### A9.2 Loss — the unknown grave

An artifact unseen by reconciliation past the LOST threshold
(config days, A12) becomes LOST: last known custody is its
provenance tail, prestige publication stops (nobody is
impressed by a crown nobody can find), and it waits in
whatever chest, ruin or inventory corner the world left it
in. A LOST artifact found is a custody event like any other —
for seeded and extinct-line artifacts (A3.5, A7.2), the finder
is recorded as a RECOVERED entry and holds it rightfully
unless it is bound REGALIA/RELIC with a living owner, in which
case the old law wakes up: keeping it is lawful salvage until
the owner ransoms or sues (Justice) — the finder's name is in
the ledger either way, which is the honest middle between
"finders keepers" and "the crown's lawyers teleport in".

## A10. Math — pure functions, as spec

Three functions, all pure, all unit-tested with the build
(the house math-as-spec discipline, NPCs §29.8 pattern):

- **`FameMath.fame(record, today)`** → fame band (OBSCURE /
  KNOWN / RENOWNED / LEGENDARY). Inputs: provenance entry
  count weighted by entry class (a theft-and-ransom arc is
  fame; ten quiet custody changes are not — class weights in
  config), distinct holders count, age in days, mint band
  (A3.1's maker/material start). Fame NEVER feeds a combat or
  production number anywhere; it prices prestige weight,
  ransom, and Annals thresholds only.
- **`PrestigeMath.weight(artifact, custodyState)`** → the
  A5.1a publication weight: class base (REGALIA > RELIC >
  MASTERWORK/PRIZE > TROPHY-as-held) × fame multiplier ×
  custody multiplier (DISPLAYED full, HELD reduced, VAULTED
  least, LOST/DESTROYED zero). Stolen/captured artifacts
  publish at a DISCOUNTED weight for the custodian
  (`stolenWeightFactor`) — stolen glory is real glory, but
  the world discounts it, and the discount is why ransom
  (A7.3) can be the better business.
- **`RansomMath.price(artifact, relation)`** → the A7.3
  opening price: class base × fame multiplier × relation
  factor (war captive > thief's fence > lawful captor —
  relation classes in config). A price is an OFFER anchor,
  not a value truth; negotiation is the parties' business.

## A11. Surfaces — the Interface Law applied

Standing rule (Crown SPEC, INTERFACE LAW): every player-facing
function ships TWICE — GUI in the hub AND text command with
full parity + tab completion; admin/RCON in addition;
controller parity rides the GUI side. The parity line for this
plugin: **no exceptions requested.**

### A11.1 The /artifact hub (GUI) + /artifact command family

Hub pages: **Registry** (search/browse all known artifacts —
known = minted on this server; provenance of an artifact is
readable by anyone who can hold the item or view its display,
and by faction officers for their own regalia from anywhere;
a thief's name appears only when attribution exists) ·
**Mine** (your custody: held, vaulted, displayed, inherited-
pending) · **Provenance** (the full ledger of one artifact,
scrollable, with its fame band and current custody) ·
**Commission** (post/track forging commissions, A3.1 — the
Companies board is the system of record; this page is the
artifact-shaped window onto it) · **Transfer** (gift, ransom
offers in/out, inheritance claims) · **Display** (your display
points, what rests on them, anchor/un-anchor).
Text parity: `/artifact` (hub) · `/artifact list [mine|
faction|faith|all]` · `/artifact info <name|id>` ·
`/artifact provenance <name|id>` · `/artifact commission
<...>` (mirrors the board flow) · `/artifact gift <artifact>
<to>` · `/artifact ransom offer|accept|decline <...>` ·
`/artifact display <artifact> <point>` / `undisplay` ·
`/artifact claim-inheritance` — every subcommand tab-completed
(artifact names from the registry, points from the caller's
buildings), every GUI action reachable by command and vice
versa.

### A11.2 Hooks into existing hubs

- **/f** gains a **Regalia page**: the faction's bound
  artifacts, their custody, the faction's published artifact
  prestige (A5.1a), and trophy shelf (what we hold of theirs,
  what they hold of ours — the war panel's memory).
- **/faith** gains a **Relics page**: the faith's relics, home
  temples, which are enshrined vs lost — the directory §F6's
  panel grows, it is not duplicated.
- **/npc dynasty view** gains an **Heirlooms line** in the
  family view: the line's artifacts by holder, beside the two
  benefit channels (§28.13) — artifacts are a third, purely
  historical channel and are labeled as such.
- **Peace-terms GUI** (Factions): artifact return clauses
  (A8.3). **Bounty board / case view** (Justice): artifact
  theft cases carry the artifact's name and fame (A8.1).

### A11.3 BlueMap — NONE, by law

There are NO BlueMap markers for artifacts — not for relics,
not for displayed trophies, not by owner opt-in (Tyler's
ruling R5, 2026-11-27: "no markers, only word of mouth").
A hall's trophy shelf is intelligence; where the founding
sword rests is a thing the world learns by rumor, theft and
war, never by opening a map. No config key exists for this.

### A11.4 Admin / RCON

`/artifact admin grant <class> <name> <to>` (A3.5, ledgered) ·
`admin audit` (duplication + custody reconciliation report,
runs A6.3 on demand) · `admin setstate <id> <state>` (story
correction; every use is a provenance entry) · console status
(counts by class/state) in the house pattern.

## A12. Config — every number a DESIGN DEFAULT

**Every value below is a DESIGN DEFAULT awaiting Tyler's
ruling / the balance audit — none is presented as locked.**
All keys under `artifacts.*`:

| Key | Default | Meaning |
|---|---|---|
| `artifacts.commission.days` | 3 | forging project length (daily cycles) |
| `artifacts.commission.founding-discount` | 0.5 | A1.4 catch-up regalia cost factor |
| `artifacts.despawn-minutes` | 30 | bound dropped-item despawn window (A9.1) |
| `artifacts.lost-after-days` | 14 | unseen → LOST (A9.2) |
| `artifacts.prestige.regalia` | 10 | PrestigeMath class base |
| `artifacts.prestige.relic` | 8 | " |
| `artifacts.prestige.masterwork` | 5 | " |
| `artifacts.prestige.display-multiplier` | 1.0 | DISPLAYED custody weight |
| `artifacts.prestige.held-multiplier` | 0.6 | HELD custody weight |
| `artifacts.prestige.vault-multiplier` | 0.3 | VAULTED custody weight |
| `artifacts.prestige.stolen-factor` | 0.5 | custodian discount (A10) |
| `artifacts.fame.annals-threshold` | RENOWNED | Annals-worthy fame (A4.2) |
| `artifacts.ransom.regalia-base` | 500 | RansomMath class bases |
| `artifacts.ransom.relic-base` | 400 | " |
| `artifacts.ransom.masterwork-base` | 150 | " |
| `artifacts.display.points-per-building` | 1 | A6.2 allowance |
| `artifacts.capture.vest-hours` | 24 | enemy possession → capture (A8.3, R4) |
| `artifacts.rite.cost` | 2500 | rite of preservation, money (A9.3, R2) |
| `artifacts.rite.material-days` | 7 | rite preparation, days (A9.3, R2) |

Crown-side legitimacy deltas for A5.1b event classes live in
CROWN's config (cited, not copied); Faith's relic drift term
lives in FAITH's config; Justice's severity floor lives in
JUSTICE's config. Each plugin prices its own domain.

## A13. Invariants & tests (build slot)

- **I1 Uniqueness:** after any mint/reconciliation/deletion,
  live bound items per artifact id ≤ 1 (A2.3) — unit +
  integration (simulated dupe).
- **I2 No legitimacy API:** static + unit proof that Artifacts
  writes Crown legitimacy ONLY as A5.1b event appends (the
  Crown §C9 no-grind invariant, extended across the seam).
- **I3 Provenance append-only:** no code path mutates or
  removes a ledger entry; correction = new entry (A4.1).
- **I4 Physicality:** no artifact state exists without a
  custody fact; registry-only artifacts are impossible outside
  LOST/DESTROYED bookkeeping (A0.1).
- **I5 No faucet:** commissions consume materials + escrowed
  money (transfers); ransom is a transfer; nothing in the
  plugin creates currency or items beyond the minted artifact
  itself (NPCs §5 discipline, cited).
- Math suites: FameMath band edges, PrestigeMath custody/
  stolen weights, RansomMath class/fame/relation pricing.
- Flow suites: inheritance routing (citizen → child → line →
  vault; player heir via designatedHeirOf; extinction →
  LOST), theft → Justice case creation with evidence inputs,
  capture at claim fall, ransom escrow atomicity (money and
  item move together or not at all), dupe deletion (A2.3).

## A14. Interlocks — cited, never re-implemented

- **Crown §C4** legitimacy event ledger + no-grind invariant;
  **§C1** liberty desire & **§C7** prestige map read the A5.1a
  publication; **§C8** occupation defines capture ground;
  **§C11/§28.13** succession defines regalia custody flow.
- **Faith §F1/§F7** canonization facts & funerals; **§F2**
  temple drift composition gains the relic fact; **§F3**
  temple tiers are relic homes; **§F4** holy-site definition;
  **§F11** desecration CB covers relic theft/destruction.
- **NPCs §4.6.1** waterfall (money only — artifacts route
  beside it); **§19** planner buildings & display points;
  **§21.1** material chest consumption; **§24.3** pilgrim
  requests; **§25.11** espionage theft missions & exposure;
  **§28.11** heirs (`designatedHeirOf`); **§28.13** the LINE;
  **§28.14** worst-ledger-entry precedent; **§28.15** heraldry
  identity precedent.
- **Justice §J2** theft article (aggravated class registered);
  **§J3** evidence (`evidenceStrength` inputs), warrants,
  bounties; **§J4** courts try artifact cases unchanged.
- **Companies §6** contract board + escrow carry commissions
  and ransom escrow pattern; **§11** theater (a famous smithy
  is a public presence — flavor only).
- **Factions** war states define theft vs capture (A8.2);
  peace-terms GUI gains artifact clauses; the banner-
  concession precedent (military addendum) is the trophy law's
  ancestor.
- **Core** Annals write seam (A4.2); guide book gains an
  artifacts page in the book-update pass.

## A15. Degradation matrix

No Crown → prestige computed for local surfaces only; A5.1b
events are dropped silently (no ledger exists to take them).
No Faith → no RELIC mints; regalia/masterwork unaffected.
No Justice → theft is grievance + provenance only; cases do
not exist, bounties do not post. No NPCs → no citizen smiths
(player-fulfilled commissions only), no citizen inheritance
(player heir path only), no espionage theft (player raids
only). No Companies → commissions post to the NPC smithy
directly (no board, no escrow — poster confirmation only).
No Factions → faction regalia/vaults/displays do not exist;
personal masterworks, gifts and provenance still work. The
plugin enables with ANY subset and says in console which
interlocks are live (the Justice §J1 pattern).

## OPEN QUESTIONS — RULING PASS 1 (Tyler, 2026-11-27)

All seven questions below were ruled in Ruling Pass 1
(2026-11-27 20:46 EST) and the design text above amended to
match. Nothing in this section remains open.

- **Q-A1 — Plugin name. RESOLVED (R1, Tyler 2026-11-27):**
  its own plugin — **ArgutusArtifacts**. Confirmed.
- **Q-A2 — Destruction rule (A9.1). RESOLVED (R2, Tyler
  2026-11-27):** destruction is REAL, as designed — and a
  RITE can make a single artifact indestructible (A9.3, the
  rite of preservation: cathedral-tier venue, officiated,
  heavy consumed cost). An indestructible artifact can still
  be stolen, captured, ransomed and lost — never destroyed.
- **Q-A3 — Dupes (A2.3). RESOLVED (R3, Tyler 2026-11-27):**
  dupes are DELETED on detection. The struck-replica design
  is removed; no replica state exists (A2.3 amended).
- **Q-A4 — Player respawn death / capture. RESOLVED (R4,
  Tyler 2026-11-27):** enemy pickup of a dropped artifact is
  mere POSSESSION; CAPTURE vests only after the enemy holds
  it for a full day (24h, `artifacts.capture.vest-hours`),
  and only then do trophy rights, the CAPTURED entry and the
  Crown events fire (A8.3 amended).
- **Q-A5 — BlueMap markers (A11.3). RESOLVED (R5, Tyler
  2026-11-27):** NO markers, ever — "only word of mouth."
  A11.3 rewritten as law; the config option is removed.
- **Q-A6 — Citizen holders of regalia. RESOLVED (R6, Tyler
  2026-11-27):** citizens and NPC rulers MAY hold artifacts
  and regalia, exactly as specced in A1.3. Confirmed.
- **Q-A7 — Great Projects interplay. RESOLVED AND EXTENDED
  (R7, Tyler's own addition, 2026-11-27):** there IS an
  artifact-producing Great Project — a masterwork
  forge-monument (NPCs §30.2, type 7) priced "extremely
  extremely expensive" (Tyler's words), whose completion
  mints one artifact through A3.6.

---

## Changelog — 1.0.1 (2026-11-28 audit-fix sweep)

Findings fixed (audit: `~/workspace/argutus-audit-2026-11-28.md`):
HIGH-1 (all hooks converted to the NPCs 1.4.2 RetryableHook pattern —
transients never latch, genuine post-enable signature failures
hard-cache with a distinguishing log line, retry driver with a
Factions late-connect callback), HIGH-3 (`catchUpDone` set only after
the founding-regalia offers actually ran), MED-7 (daily watermark
stamped only after the cycle body succeeds), MED-8 (store saves are
temp-file + atomic rename), MED-14 (`today()` aligned to the
America/Detroit 04:00 service day the scheduler uses, via
`logic/DayBoundary`). No design number or mechanic changed. Full
detail in BUILD_LOG.md.

---

## Changelog — 1.0.2 (2026-11-29 interface-parity fix pass)

Findings fixed (audit: `~/workspace/parity-audit-20261129.md`,
Artifacts part V1–V11 — every player-facing function checked for
a GUI leg, a text leg, and SAME data/same rules in both): V1
(gift acceptance lived on the GIVER's hub page and the recipient
was never recorded — pending gifts now record giver|recipient,
acceptance renders on the recipient's Transfer page, the manager
refuses giver self-accepts and third-party takes, and a failed
acceptance no longer consumes the offer), V2 (ransom opening in
the GUI was holder-direction-only at the default relation/price —
a draft page now offers both directions, all three relations and
a named price, and rightful owners get a "yours, held by others"
section to open price-for-return offers), V3 (declineRansom had
NO party check while acceptRansom did — one manager party test
now gates both, and the text completer offers offer ids only to
parties), V4 (text display/undisplay resolved points through an
any-owner wildcard — resolution and completion are owner-scoped,
and the manager itself refuses a point the player may not use;
the A8.1 theft semantics for the artifact are unchanged), V5
(every GUI browse list silently truncated at a hard slot cap —
Registry/Mine/Commission/Transfer/Display/Rite now page over the
full row list), V6 (the faction scope is bound-OR-custodied in
both legs via one definition — GUI Mine showed custodied-only;
the Registry gained the faith/RELIC scope toggle), V7 (the
registry name filter exists in text too: /artifact list [scope]
[fragment...], sharing the GUI's one filter test), V8 (the
founding-regalia catch-up offer is announced by /artifact help,
list and status, as the hub banner announces it), V9 (/artifact
status carries the hub's world-state counts ungated — they were
text-visible only inside admin status), V10 (the GUI artifact
header now prints prestige weight and the ransom anchor, as
printInfo does), V11 (tab completion: commission-post material
names, rite cathedral names from Faith's registry — underscores
read as spaces, the house convention — and giftaccept restored
to plugin.yml usage). The shared party/scope/filter decisions
live in logic/ParityRules so the suite can pin them. No design
number or mechanic changed. Full detail in BUILD_LOG.md.

## Changelog — 1.0.12 (2026-11-29, code-quality pass)

Behaviour-preserving throughout: no design number, mechanic,
command, permission, config key or persisted key changed. The
pass buys legibility and removes measured waste on the render
and reconciliation paths; every value every surface prints is
computed exactly as before. ARCHITECTURE.md at the repo root
is new — entry points, the manager map, the seams, where
state lives.

- **One figures pass per hub row.** A registry/Mine/Transfer
  row used to evaluate the fame score FOUR times (band, score,
  prestige weight and the ransom anchor each recomputed it
  through fameBand) and rebuild the config maps NINE times
  per row (seven of them config-section scans, the two class-
  base maps rebuilt from scalar reads). The manager now
  computes a row's four figures in one pass —
  `displayFigures` over a single shared `fameScoreOf` — and
  the five config-derived maps are parsed once and cached on
  the manager (the plugin has no config-reload path; a
  restart rebuilds the manager with the config, so a parse
  cannot go stale inside an enable). Scalar cfg() reads stay
  live. Measured floor on this VM: FameMath.score ≈ 1.05 µs
  and one small map build ≈ 4.25 µs (without the
  config-section scan the real builders also paid), so a
  full 45-row page drops 180 score evaluations to 45 and
  405 map builds to zero.
- **Transfer page: one custody scan.** The HELD, ESCROW and
  DISPLAYED/VAULTED row groups each walked custodyOf afresh
  (a full registry scan + list apiece); they now bucket one
  scan by state and render the same rows in the same order.
- **Reconciliation: one inventory walk.** reconcile() ran
  scanPlayer and then a second sightings loop over the same
  slots — every bound slot paid two PDC reads and two byId
  scans. The refresh is folded into the sightings walk;
  scanPlayer remains the join-time entry.
- **The relic seam skips its map.** relicFaithAt built the
  display-point location map on every call; relicAtLocation
  consults it only for DISPLAY custody, so the map is now
  built only when some artifact actually rests at a display
  point (null remains the data layer's pinned "no display
  locations" input).
- **The A8.1 classification has one home.** onPickup judged
  theft with an inline condition that duplicated
  ArtifactLogic.isTheft (including a redundant IN_TRANSIT
  clause the custody test already implied); it now calls the
  predicate, which is production-live rather than test-only.
- **The ransom gate composes in code.** ransomAcceptRefused
  used to re-derive the self-accept comparison inline; it now
  composes ransomSelfAccept after its two fail-closed blank
  checks. The gate's truth table is unchanged — blank
  accepter refuses, blank opener refuses (fail CLOSED), else
  the positive identification decides — and the Transfer
  render still keys on this same composed gate (1.0.10's
  invariant, untouched).
- **Dead code removed, grep-proven.** ArtifactsManager.
  todayString and ArtifactsData.boundTo had zero callers in
  main, test and every sibling repo (todayString is also not
  on the plugin class's documented reflective API). Left
  alone, deliberately: the hook classes' unused seam methods
  and the manager's hook accessors — hook classes are
  reflective mirrors of the sibling APIs and their method
  sets are the seam vocabulary; ArtifactsData.byId's linear
  scans — artifact counts are small by design (one-of-one
  items) and an index would need invalidation discipline
  against the model's public mutable lists; the per-row
  scalar cfg() reads — the suite's live-config convention,
  and not the measured cost.
- **Legibility.** Fully-qualified java.util.Set/HashSet and
  ParityRules references in ArtifactsData and the hub's Mine
  page became imports; the pagination furniture at 45/46/47,
  hand-copied in renderPage and openProvenance, is one
  pageControls helper (each page keeps its own indicator
  wording); scanPlayer's javadoc no longer names a method
  that does not exist (reconcileSightings → reconcile).

No test touched: the refactors sit behind the existing pure
surfaces, and the suites pin them as before — 69 per variant,
all green, both variants. Full detail in BUILD_LOG.md.

## Changelog — 1.0.11 (2026-11-29, shipped-code full-audit fix)

The full audit of the shipped 1.0.10 code re-verified
all 12 prior findings CLOSED and found three NEW
SMALLs at the edges plus one uncounted nit; 1.0.11
fixes exactly those four and nothing else. No design
number or mechanic changed.

- **N1 — the text leg of un-display gets its theft
  confirm twin.** The GUI leg of S3 got its Undisplay
  Confirm page in 1.0.8; the text leg still called
  `undisplayArtifact` directly, so one command
  committed the A8.1 theft act (STOLEN entry +
  aggravated Justice case) with no warning anywhere.
  Now, when the act would be a theft — judged exactly
  as the manager judges it: the caller's own point, a
  piece present, the caller not its rightful side —
  the first `/artifact undisplay <point>` warns in the
  GUI page's own words and arms; only the identical
  repeat inside 60 seconds commits, judged by the pure
  `ParityRules.undisplayRepeatConfirms`. The rightful
  take-down stays one-step on both legs, and the usage
  and help lines name the theft note.
- **N2 — a ransom with payer == payee cannot be
  opened.** The holder direction assigns payer =
  rightful owner, payee = caller; when the caller is
  custodian AND the rightful side (every unbound piece
  they hold, any PERSON-bound piece they hold) the
  keys coincide, the only party is the opener, and the
  opener may never accept — the offer could stand
  forever "awaiting the other side" when there is
  none. `openRansom` now computes the direction before
  minting the record and refuses the shape on the pure
  `ParityRules.ransomSelfPriced`, with the reason
  stated. No money could ever move wrongly; this is
  state honesty at the open gate.
- **N3 — Transfer direction lore fits the actual
  viewer.** The row set is every offer the viewer is a
  party to (PD-1), including a rightful-side officer
  who is NEITHER payer nor payee; the binary render
  ("You pay X" / "X pays you") named that officer as
  the payee. The line is now computed by the pure
  `ParityRules.transferDirection`: the viewer pays,
  the viewer is paid, or two other keys settle. (The
  text leg prints "payer → payee" neutrally and never
  had the defect.)
- **Nit — relogging now disarms the text rite, as
  its comment always claimed.** The 1.0.9 arming doc
  said "relogging disarms, exactly as the hub's chat
  captures do", but ArtifactCommand was not a listener
  and nothing cleared `riteArmed` on quit. The
  command now implements Listener with an onQuit that
  clears both arming maps (rite + the new undisplay
  arm), registered in onEnable; the behaviour matches
  the comment.

New tests: ParityRulesTest +3 (self-priced ransom,
transfer direction, undisplay repeat-to-confirm) —
69 per variant, all green, both variants. Full
detail in BUILD_LOG.md.

## Changelog — 1.0.10 (2026-11-29, targeted-verification micro-fix)

Targeted verification of 1.0.9 closed both tail items
and flagged one cosmetic honesty defect at the render
edge; 1.0.10 fixes exactly that and nothing else. No
design number moved; the gate, the decline and every
money path are untouched.

**The Transfer row no longer invites an accept the
gate will refuse.** The 1.0.9 fail-closed gate refuses
every accept on an offer whose opener cannot be
identified — but the GUI Transfer page still rendered
"Click: accept (money + item move together)" on
exactly those offers: a pre-stamp legacy offer derives
a BLANK opener (`ParityRules.ransomOpenerKey` names
nobody), the viewer's key never equals the blank, so
the row fell through to the accept invitation for both
parties, and the click was refused only in the manager.
Now the row's accept line is keyed on the manager's
own gate — `ParityRules.ransomAcceptRefused` over the
same derived opener — so render and gate can never
disagree: a blank-opener offer renders "This offer
cannot be answered — who opened it is not recorded (a
pre-stamp offer). Decline it and open a fresh one.",
the viewer's own offer still renders as theirs to
await, and the accept invitation appears only when the
gate would let the click through. Decline
(shift-click, free and final) is offered on every row
as before.

No new tests: the change is render-only, in the
Bukkit-coupled hub layer the logic suite does not
reach; the gate it keys on is the 1.0.9-pinned
`ParityRules.ransomAcceptRefused`. 66 per variant, all
green, both variants. Full detail in BUILD_LOG.md.

## Changelog — 1.0.9 (2026-11-29, GUI-flow re-audit tail fix)

The re-audit of the 1.0.8 fix build closed all ten
original findings and found two NEW SMALLs at the edges;
Tyler ruled (A) — fix the tail, then ship. 1.0.9 fixes
exactly those two and nothing else. No design number
moved; the rite's price reads from the same accessors
before and after.

**N2 — the ransom self-accept gate FAILS CLOSED.** The
1.0.8 gate fired only on a POSITIVELY identified
self-accept, so an offer carrying neither `openerKey`
nor `openedBy` (opened before `openedBy` existed at
all) derived a blank opener and stayed self-acceptable
by either party. The reading, named: **an offer whose
opener cannot be positively identified is unanswerable
— it may be declined, never accepted.** The softer
reading (presume the opener is the party who profits
from an accept) was rejected on the facts: both sides
profit in their own coin — the payee takes the price,
the payer takes the item — and the two exploit shapes
run through opposite parties (the holder who opened
accepts and pockets a self-named price; the owner who
opened at 1 coin accepts and takes the item), so
presuming either party leaves the other shape open on
exactly the offers whose opener is unknown.
`acceptRansom` now enforces the pure composed gate
`ParityRules.ransomAcceptRefused` — refused when the
accepter IS the opener, and when the opener is blank —
with a refusal sentence that names the way out: decline
the legacy offer and open a fresh one; fresh offers are
stamped at open. Decline is untouched, and identified
offers answer exactly as in 1.0.8.

**N1 — the text rite commits sighted, on a confirming
repeat.** `/artifact rite` called `startRite` directly
and quoted the price nowhere — a text-leg player
learned the 2,500 + 4× netherite cost only from the
result message, after consumption. The deliberate step,
named: **repeat-to-confirm** — the text leg's own idiom
(the shape Crown's text renounce uses), twin to the
GUI's 1.0.8 confirm page. The first call prints the
full price via `ritePriceLine()` — the accessors
`startRite` charges through, one source — and ARMS the
rite; only the identical repeat (same artifact, same
cathedral) inside 60 seconds begins it. Any other rite
command re-arms instead; relogging disarms. The usage
and help lines quote the price and name the step. The
pure decision is `ParityRules.riteRepeatConfirms`.

New tests: ParityRulesTest +3 (the fail-closed gate on
a both-fields-absent legacy offer, for both parties;
identified offers still answer under the composed gate;
the repeat-to-confirm matrix) — 66 per variant, all
green, both variants. Full detail in BUILD_LOG.md.

## Changelog — 1.0.8 (2026-11-29, GUI-flow fix wave)

Tyler's GUI-flow audit of the shipped train code (a
usability walk, not a parity pass: can a player actually
walk the menus?) found 3 LARGE + 7 SMALL in this plugin;
ruling B fixed all ten. No design number moved; the rite's
price and the commission escrow read from the same config
and quote code before and after.

**L1 — the Rite of Preservation commits sighted, and
confirmed.** The flow showed no number anywhere (hub lore
said only "heavy consumed cost") and one click + a chat
line consumed 2,500 + 4× NETHERITE_INGOT, the amounts
first disclosed in the result message. Now: the hub lore
and every Rite row print the full price via
`ArtifactsManager.ritePriceLine()`; the row click opens a
CONFIRM page (the Ransom Draft's shape) printing the
price from the new named accessors (`riteCost` /
`riteMaterial` / `riteMaterialCount` / `riteDays` —
`startRite` charges through the same accessors, one
source); the cathedral name lands in a draft; only the
page's explicit Begin button calls `startRite`.

**L2 — ransom self-accept closed in the manager.**
`acceptRansom` gated only on party status, and the
record's `openedBy` stamps only the DIRECTION — the
opener's identity was recorded nowhere, so a holder
could open at a self-named price and accept it in the
same breath (charging the rightful owner's balance), or
an owner open at 1 coin and accept (taking the item);
the GUI rendered the self-accept button without a
warning. Now: `openRansom` stamps `openerKey` on the
record (persisted; pre-1.0.8 offers derive it from
`openedBy` — HOLDER ⇒ payee, OWNER ⇒ payer — via the
pure `ParityRules.ransomOpenerKey`), and `acceptRansom`
refuses a positively identified self-accept
(`ParityRules.ransomSelfAccept`) on BOTH legs, the
mirror of the gift rule. The Transfer row for an offer
the viewer opened renders "your offer — acceptance is
the other side's act", with no accept invitation.
Decline is unchanged (an opener declining is a
withdrawal). Pinned in ParityRulesTest + the codec
round-trip.

**L3 — the founding-regalia banner delivers its
promise.** The banner opened the generic Commission
page, whose draft starts MASTERWORK; the class was
changeable only by an undocumented `REGALIA:` chat
prefix, so a banner-follower posted a full-price
MASTERWORK (300) instead of the discounted REGALIA
(150). Now: the banner starts a draft PRESET to REGALIA
and quotes both prices in its lore; the draft's class
is set by three GUI buttons (MASTERWORK / REGALIA /
PRIZE) on the Commission page; the Post button shows
the exact escrow via `ArtifactsManager.commissionQuote`
(the single source `postCommission` charges), naming
the founding discount when it applies. The chat prefix
survives as a shortcut, disclosed at the material step.

**S1** — Search (Registry) and Register-a-point
(Display) moved off slot 49, the Back button's slot
they silently overwrote; the Hub's self-pointing Back
is removed. **S2** — Transfer, Commission, Registry
(filtered-empty) and Display render guidance papers
when empty, matching Mine/Rite. **S3** — un-display
opens a confirm page that names the act: free removal
for the rightful side, or THEFT (A8.1) spelled out —
STOLEN entry + Justice case — before the click that
commits it. **S4** — every chat capture arms through
one pattern: the arming message names the prompt, the
'cancel' word (which abandons the flow and reopens
its page) and the 60-second expiry; an expired capture
no longer consumes the chat line; quitting disarms.
The Commission draft's waiting step is re-armable by
click. **S5** — DELIVERED/CANCELLED commissions are
shelved: rendered after the live rows, greyed and
inert; taking your OWN commission is signposted as
such. **S6** — Transfer gains ransom rows for the
viewer's own DISPLAYED and VAULTED custody (the
manager's open gate always admitted the custodian in
any state; the GUI's doors were narrower). **S7** —
Display wording knows the shared pagination: the
selection is remembered across pages, a standing
selection indicator renders on every page, and empty
points say so.

## Changelog — 1.0.7 (2026-11-29, full-audit fix wave)

The full interface-parity audit of the final shipping code
(Tyler's order: audit before ship; ruling B: fix all 79)
found one NEW SMALL violation in this plugin — a GUI
reachability gap on the ransom-open surface. It closes
here; every 1.0.4–1.0.6 ransom guard is unchanged in
behaviour.

**FA-1 — the escrow custodian gets a Transfer opener
row.** A ransom accepted while its receiver is offline
settles into ESCROW custody under the receiver's key
(`ArtifactsManager.acceptRansom`). The manager's open
gate admits the custodian in any custody state — only
DESTROYED is refused at the head of `openRansom` — and
the text leg honours that, so the receiver could open a
fresh offer by text. The Transfer page gave them no row:
the `held:` rows render only for state HELD, and the
`ransomfor:` rows require the custodian to be someone
else — the exact complement of this case. The Transfer
page now renders an opener row for ESCROW-state artifacts
custodied by the viewer (`ArtifactHub.openTransfer`); its
click (`escrow:` dispatch) opens the same ransom draft
page as the `held:` shift-click, and the manager derives
the recorded direction from the caller's actual role, as
everywhere (`ParityRules.opensAsHolder`). Render
reachability only — the manager rule does not change,
and no design number or mechanic moved.

Tests: 60 per variant, all green, both variants (the fix
is GUI render code; the manager gate it exposes was
already pinned by the N1-family tests). Full detail in
BUILD_LOG.md.

## Changelog — 1.0.6 (2026-11-29, pre-deploy audit fix wave)

The pre-deploy audit of the final train code (Tyler's ruling
B: fix all 56) found four NEW SMALL violations in this
plugin — one ransom reachability gap and three text-parser
validation gaps where the GUI's construction enforced a rule
the shared manager path did not. All four close here; the
1.0.4/1.0.5 ransom guards are byte-for-byte in behavior.

**PD-1 — the browse set is the party set.** The Transfer
rows and /artifact ransom list read a payer/payee-only data
filter, so a rightful-side party (a faction officer on a
faction-keyed offer) could accept or decline by text yet
never saw the offer in their Transfer page. Both browse
legs now read `ArtifactsManager.ransomOffersFor` — the
OPEN offers the one party test (`isRansomParty`) admits —
and the narrow data filter is deleted, so browse and act
are the same set by construction. Display only; the
accept/decline gate itself does not change.

**PD-2 — commission class validated in the manager.**
`postCommission` now refuses any class outside
{MASTERWORK, REGALIA, PRIZE} (`ParityRules.isCommissionClass`)
before escrow moves. The text leg used to pass any token
through and delivery minted it — RELIC included, whose
only legitimate mint is Faith canonization (A3.2). The
class is normalised in the manager, so both legs store
the same value for the same ask.

**PD-3 — ransom price must be positive.** `openRansom`
refuses a named price that is not > 0
(`ParityRules.validNamedPrice`; null still names the
anchor). A text-opened offer at 0 — or negative, which
behaves as 0 — used to move the item for no money, since
payKey treats ≤ 0 as success. The text leg also refuses a
NON-numeric price with the reason instead of silently
swallowing it (the GUI capture's words, both legs).

**PD-4 — ransom relation must be priced.** `openRansom`
refuses any relation outside the priced three
{LAWFUL_CAPTOR, WAR_CAPTIVE, THIEF_FENCE}
(`ParityRules.isPricedRelation`). An unknown token used
to store verbatim and price at the default factor 1.0 —
a pricing state the GUI cannot produce. The relation is
normalised in the manager before it is stored or priced.

New tests: ParityRulesTest +3 (commission class set with
RELIC/TROPHY refused; priced-relation set; named price
positive-or-absent, NaN refused) — 60 per variant, all
green, both variants. No design number or mechanic
changed; no locked number moved. Full detail in
BUILD_LOG.md.

## Changelog — 1.0.5 (2026-11-29, N1-family follow-on)

The 1.0.4 build fixed the ransom-OPEN gate and reported one
adjacent reader of the same unguarded term as observed but
deliberately untouched: `isRansomParty` — the party test both
`acceptRansom` and `declineRansom` gate on (and the text
offer-list filter reads). It composed its rightful term from
`isRightfulSide` unguarded, so on an UNBOUND artifact the
A1.2 blank-owner rule handed ANY player a true rightful read
and any player counted as a party to an EXISTING offer: a
stranger could decline somebody else's negotiation dead, or
accept it and intercept the exchange. Same defect class, same
gate family as N1; under Tyler's standing "fix them all"
order it closes in the same train rather than riding as a
known hole.

**The fix (the same guard, one composition wide):**
`ArtifactsManager.isRansomParty` now composes its rightful
term through `ParityRules.ransomRightful(...)` — the exact
guard 1.0.4 built — via the new 5-arg
`ParityRules.isRansomParty(player, payer, payee, rightful,
ownerKey)`. For an unbound artifact the parties are only the
parties the offer itself names: its payer and its payee (the
recorded opener and the custodian, in whichever direction
the offer runs). Accept, decline, and the offer-list filter
all read the one manager test, so no leg keeps a second,
unguarded copy. Bound artifacts compose byte-for-byte as
1.0.4 shipped. The A1.2 rule itself is untouched everywhere
it governs custody.

New tests: ParityRulesTest +2 (the manager's party
composition: unbound + stranger refused for accept/decline
with the A1.2 true in hand, unbound + recorded opener
allowed, unbound + custodian allowed, null owner = blank;
bound party set unchanged) — 57 per variant, all green, both
variants. No design number or mechanic changed. Full detail
in BUILD_LOG.md.

## Changelog — 1.0.4 (2026-11-29 parity closure-check fix)

The targeted closure check of the 42 re-audit items closed 40,
waived 1 by Tyler's recorded order (Bridge), and found ONE
still open — in this plugin's own 1.0.3 N1 fix. The manager's
ransom-open gate composed its rightful term from
`isRightfulSide`, whose A1.2 blank-owner rule ("unbound
masterwork: whoever holds it, holds it") returns true for ANY
caller when the artifact is unbound. For bound artifacts the
1.0.3 gate held; for an UNBOUND artifact any third party still
counted as the rightful side, could open its ransom, and was
stamped `openedBy "OWNER"` with themselves as payer/receiver —
the original N1 act, surviving for the unbound class. The GUI
hub's row predicate already required a non-blank owner; the
manager gate omitted it, and the 1.0.3 tests pinned the pure
predicate with a caller-supplied boolean, never the manager's
composition.

**The fix (one condition wide, in the manager):** the gate's
rightful term is now `isRightfulSide(...) &&
!rightfulOwnerKey(r).isBlank()` — composed in
`ParityRules.canOpenRansom(player, custodian, rightful,
ownerKey)` / `ransomRightful(...)`, which `openRansom` calls,
so both legs inherit it. An unbound artifact's ransom can be
opened only by its custodian. The A1.2 rule is untouched
everywhere it legitimately governs custody (display,
undisplay, pickup); observed but deliberately NOT changed:
`isRansomParty` (accept/decline) also reads `isRightfulSide`
— it is not a ransom-open and stays as shipped.

New tests: ParityRulesTest +2 (the manager's composition:
unbound + stranger refused even with the A1.2 true in hand,
unbound + custodian allowed, null owner = blank; bound cases
unchanged) — 55 per variant, all green, both variants. No
design number or mechanic changed. Full detail in
BUILD_LOG.md.

## Changelog — 1.0.3 (2026-11-29 parity re-audit mop-up)

The re-audit of the 1.0.2 fix build closed all 11 original
violations and found 3 new ones, all SMALL; 1.0.3 fixes exactly
those three and nothing else.

- **N1 — ransom OPEN gate:** `openRansom` checked only that the
  artifact was not DESTROYED, so the text leg let any third
  party open a ransom offer on any artifact — an act the GUI
  exposes only to the custodian (held rows) and the rightful
  side (yours-held-by-others rows). The gate now lives in the
  manager (`ParityRules.canOpenRansom`: caller is custodian or
  `isRightfulSide`), so both legs — and any future caller —
  inherit it. The recorded direction is likewise derived from
  the caller's actual role (`ParityRules.opensAsHolder`): only
  a custodian opens as HOLDER, a custodian who is not the
  rightful side can only open as HOLDER, and a non-custodian
  always opens as OWNER — `openedBy` is true by construction,
  no longer stamped "OWNER" for a caller who was neither.
- **N2 — provenance pagination:** the GUI provenance page was
  the one list the 1.0.2 pagination pass missed — it rendered
  from slot 9 to slot 54 and entries past the 45th were
  unreachable, while `/artifact provenance` prints the whole
  ledger. The ledger now pages newest-first at 36 entries under
  the header, with the same Previous/Next + page-indicator
  furniture as the other list pages; page turns re-open the
  page for the artifact being read.
- **N3 — commission browse fields:** the text commission list
  omitted the material and the IN_PROGRESS days-left that the
  GUI rows show — the two fields that decide whether taking a
  commission is viable. The text list now prints both, from the
  same record fields the GUI reads.

New tests: ParityRulesTest +2 (ransom-open party gate, the
recorded-direction matrix) — 53 per variant, all green, both
variants. No design number or mechanic changed. Full detail in
BUILD_LOG.md.
