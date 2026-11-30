package com.argutus.schemes;

import com.argutus.schemes.hook.CrownHook;
import com.argutus.schemes.hook.EspionageHook;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.hook.JusticeHook;
import com.argutus.schemes.hook.NpcsHook;
import com.argutus.schemes.hook.VaultHook;
import com.argutus.schemes.logic.DailyStamp;
import com.argutus.schemes.logic.SchemeEngine;
import com.argutus.schemes.logic.SchemeMath;
import com.argutus.schemes.logic.SchemeSettings;
import com.argutus.schemes.logic.UndermineWindow;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import com.argutus.schemes.model.SuspicionRec;
import com.argutus.schemes.store.SchemesData;
import com.argutus.schemes.store.SchemesStore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * ArgutusSchemes' engine (SPEC §S1–§S14). Schemes are espionage's
 * offensive half: slow, deniable, faction-level operations STARTED
 * once and RIDDEN on the daily cycle (§S0 Crown §C0 law — no daily
 * input, no feeding, no check-in chore; the schemer's decisions
 * are initiation, abort, and where a section says so one execution
 * confirmation).
 *
 * ZERO-NOTIFICATION (§S0): nothing in this class messages a scheme's
 * target about a scheme's existence, progress or success. The only
 * player ever messaged about a scheme against them is the R56
 * bribe target — and that offer is OVERT by law, delivered openly
 * at READY. Discoveries reach the target only as their own
 * suspicion records (§S3.2 outcome 2), which their own surfaces
 * show them.
 *
 * Money discipline (§S2.3): upkeep is withdrawn from the schemer
 * faction's treasury daily; sway gifts TRANSFER to the target
 * faction's treasury (the money goes somewhere real); bribe prices
 * TRANSFER treasury -> player purse. No spawned funds anywhere.
 */
public final class SchemesManager {

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final EspionageHook espionage;
    private final CrownHook crown;
    private final JusticeHook justice;
    private final NpcsHook npcs;
    private final VaultHook vault;
    private SchemesStore store;
    private SchemesData data;
    private SchemeSettings cfg;
    private final Random rng = new Random();

    public SchemesManager(JavaPlugin plugin, FactionsHook factions, EspionageHook espionage,
                          CrownHook crown, JusticeHook justice, NpcsHook npcs, VaultHook vault) {
        this.plugin = plugin;
        this.factions = factions;
        this.espionage = espionage;
        this.crown = crown;
        this.justice = justice;
        this.npcs = npcs;
        this.vault = vault;
    }

    public void enable() {
        store = new SchemesStore(plugin.getDataFolder());
        data = store.load();
        cfg = loadSettings();
        startScheduler();
        plugin.getLogger().info("ArgutusSchemes state loaded - schemes=" + data.schemes.size()
                + ", notables=" + data.notables.size() + ", suspicions=" + data.suspicions.size()
                + ", espionageSeam=" + espionage.anyLiveSeam() + ", crownClaimSeam=" + crown.claimMintSeam()
                + ", crownEventSeam=" + crown.legitimacyEventSeam() + ", justice=" + justice.available());
    }

    public void disable() { save(); }

    public void save() {
        if (store == null || data == null) return;
        try { store.save(data); }
        catch (Exception e) { plugin.getLogger().warning("Schemes save failed: " + e.getMessage()); }
    }

    public SchemesData data() { return data; }
    public SchemeSettings settings() { return cfg; }
    public JavaPlugin plugin() { return plugin; }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }

    public static long today() { return System.currentTimeMillis() / 86_400_000L; }

    private SchemeSettings loadSettings() {
        // §S14: every schemes.* key lands on its SchemeSettings field of the
        // same cluster (the POJO's field groups mirror these comment heads);
        // the field's current value is the default, so an absent key changes
        // nothing. Keys are frozen — renaming one orphans live config.
        var c = plugin.getConfig();
        SchemeSettings s = new SchemeSettings();
        // §S1/R57 concurrency + §S3.4/R60 hunt postures
        s.maxActivePerFaction = c.getInt("schemes.max-active-per-faction", s.maxActivePerFaction);
        s.npcMaxActive = c.getInt("schemes.npc-max-active", s.npcMaxActive);
        s.huntBlindCostMult = c.getDouble("schemes.hunt-blind-cost-mult", s.huntBlindCostMult);
        s.huntBlindPressureMult = c.getDouble("schemes.hunt-blind-pressure-mult", s.huntBlindPressureMult);
        s.huntUnspecifiedFactor = c.getDouble("schemes.hunt.unspecified-target-factor", s.huntUnspecifiedFactor);
        s.huntBasePressure = c.getDouble("schemes.hunt.base-pressure", s.huntBasePressure);
        s.huntUpkeep = c.getDouble("schemes.hunt.upkeep", s.huntUpkeep);
        // §S2.3 funding + §S2.2 personal participation
        s.unpaidGraceDays = c.getInt("schemes.unpaid-grace-days", s.unpaidGraceDays);
        s.personalProgressFactor = c.getDouble("schemes.personal-progress-factor", s.personalProgressFactor);
        s.personalExposureFactor = c.getDouble("schemes.personal-exposure-factor", s.personalExposureFactor);
        // §S9.2 exposure tail + §S3/§S15 progress shape
        s.tailDays = c.getInt("schemes.tail-days", s.tailDays);
        s.assassinationTailDays = c.getInt("schemes.assassination.tail-days", s.assassinationTailDays);
        s.tailHalfLifeDays = c.getDouble("schemes.tail-half-life-days", s.tailHalfLifeDays);
        s.tailBaseChance = c.getDouble("schemes.tail-base-chance", s.tailBaseChance);
        s.baseProgress = c.getDouble("schemes.base-progress", s.baseProgress);
        s.accessBonusPerLevel = c.getDouble("schemes.access-bonus-per-level", s.accessBonusPerLevel);
        s.npcCompetenceFactor = c.getDouble("schemes.npc-competence-factor", s.npcCompetenceFactor);
        s.quietAgentSurvivalChance = c.getDouble("schemes.quiet-agent-survival-chance", s.quietAgentSurvivalChance);
        // FABRICATE (§S4)
        s.fabricateThreshold = c.getDouble("schemes.fabricate.threshold-points", s.fabricateThreshold);
        s.fabricateUpkeep = c.getDouble("schemes.fabricate.upkeep", s.fabricateUpkeep);
        s.fabricateBaseExposure = c.getDouble("schemes.fabricate.base-exposure", s.fabricateBaseExposure);
        s.fabricateDiscoveryThreshold = c.getDouble("schemes.fabricate.discovery-threshold", s.fabricateDiscoveryThreshold);
        s.fabricateCrudeCbFactor = c.getDouble("schemes.fabricate.crude-cb-factor", s.fabricateCrudeCbFactor);
        // SWAY (§S5)
        s.swayThreshold = c.getDouble("schemes.sway.threshold-points", s.swayThreshold);
        s.swayUpkeep = c.getDouble("schemes.sway.upkeep", s.swayUpkeep);
        s.swayBaseExposure = c.getDouble("schemes.sway.base-exposure", s.swayBaseExposure);
        s.swayDiscoveryThreshold = c.getDouble("schemes.sway.discovery-threshold", s.swayDiscoveryThreshold);
        s.swayDriftPerDay = c.getDouble("schemes.sway.drift-per-day", s.swayDriftPerDay);
        s.swayInoculationDays = c.getInt("schemes.sway.inoculation-days", s.swayInoculationDays);
        // UNDERMINE (§S6)
        s.undermineUpkeep = c.getDouble("schemes.undermine.upkeep", s.undermineUpkeep);
        s.undermineBaseExposure = c.getDouble("schemes.undermine.base-exposure", s.undermineBaseExposure);
        s.undermineDiscoveryThreshold = c.getDouble("schemes.undermine.discovery-threshold", s.undermineDiscoveryThreshold);
        s.undermineMaxEventsPerWindow = c.getInt("schemes.undermine.max-events-per-window", s.undermineMaxEventsPerWindow);
        s.undermineWindowDays = c.getInt("schemes.undermine.window-days", s.undermineWindowDays);
        s.undermineFloor = c.getDouble("schemes.undermine.erosion-floor", s.undermineFloor);
        s.undermineTickSize = c.getDouble("schemes.undermine.tick-size", s.undermineTickSize);
        s.undermineExposureMultiple = c.getDouble("schemes.undermine.exposure-multiple", s.undermineExposureMultiple);
        // ASSASSINATION (§S7)
        s.assassinationThreshold = c.getDouble("schemes.assassination.threshold-points", s.assassinationThreshold);
        s.assassinationUpkeep = c.getDouble("schemes.assassination.upkeep", s.assassinationUpkeep);
        s.assassinationBaseExposure = c.getDouble("schemes.assassination.base-exposure", s.assassinationBaseExposure);
        s.assassinationDiscoveryThreshold = c.getDouble("schemes.assassination.discovery-threshold", s.assassinationDiscoveryThreshold);
        // §S12 republic pair
        s.republicExposureFactor = c.getDouble("schemes.republic.exposure-factor", s.republicExposureFactor);
        s.republicScandalMultiple = c.getDouble("schemes.republic.scandal-multiple", s.republicScandalMultiple);
        return s;
    }

    // ------------------------------------------------------------ authority (§S2.4)

    /** Scheme authority: the leader, or an officer at/above the config officer-rank gate. */
    public boolean hasSchemeAuthority(FactionsHook.FactionInfo f, UUID player) {
        if (f == null || player == null) return false;
        int minRank = plugin.getConfig().getInt("schemes.officer-rank", 2);
        return f.rankOf(player) >= Math.min(3, Math.max(2, minRank)) || player.equals(f.leader());
    }

    public boolean isLeader(FactionsHook.FactionInfo f, UUID player) {
        return f != null && player != null && player.equals(f.leader());
    }

    // ------------------------------------------------------------ access & posture (cited §25.11 values)

    /** Live §25.11 access (deeper-of-two seams), falling back to the admin seam-bridge grants. */
    public SchemeMath.Access accessOf(UUID schemer, UUID target) {
        SchemeMath.Access live = espionage.accessLevel(schemer, target);
        if (live != SchemeMath.Access.NONE) return live;
        String grant = data.accessGrant(schemer, target);
        return grant.isBlank() ? SchemeMath.Access.NONE : SchemeMath.Access.parse(grant);
    }

    public double ciOf(UUID targetFaction, String governmentId) {
        double live = espionage.counterIntelligence(targetFaction);
        if (live >= 0) return live;
        Double bridge = data.ciPosture.get(targetFaction.toString());
        double base = bridge != null ? bridge : plugin.getConfig().getDouble("schemes.default-ci-posture", 0.25);
        // Fascist National Unity loyalty posture bump is §25.11's named defense (cited in EspionageHook).
        if ("fascist".equalsIgnoreCase(governmentId == null ? "" : governmentId)) base = Math.min(1.0, base + 0.10);
        return Math.max(0, Math.min(1, base));
    }

    public double legitimacyOf(UUID faction) {
        double live = crown.legitimacyOf(faction);
        if (live >= 0) return live;
        return data.legitimacyMirror.getOrDefault(faction.toString(), 70.0);
    }

    // ------------------------------------------------------------ initiation (§S1–§S7, §S10, §S11)

    public static final class StartRequest {
        public SchemeMath.Type type;
        public FactionsHook.FactionInfo schemer;
        public FactionsHook.FactionInfo target;
        public String targetObject = "";
        public String targetObjectName = "";
        public String authorizerKey = "";     // player UUID string or "DIRECTOR"
        public String authorizerName = "";
        public boolean directorInitiated;
        public boolean schemerIsNpc;          // Director-run NPC faction
        public boolean targetIsPlayerFaction; // target faction has player members / is player-led
        public String assetKind = "CITIZEN_AGENT";
        public String assetKey = "";
        public String assetName = "";
        public String executionMode = "CONFIRM_AT_READY";
        public double bribePrice;             // SWAY vs player (R56)
        public String bribeAsk = "DEFECT";
    }

    /** Returns "" on success (the new scheme id is in {@code idOut}), or the rejection reason. */
    public String startScheme(StartRequest req, String[] idOut) {
        if (!factions.available()) return "ArgutusFactions is not present — a scheme is a faction act (§S1).";
        if (req.schemer == null || req.target == null) return "Schemer and target factions are required.";
        NotableRec notable = (req.type == SchemeMath.Type.SWAY || req.type == SchemeMath.Type.ASSASSINATION)
                ? data.notableByKey(req.targetObject) : null;
        // Object eligibility (parity law): the GUI picker only ever offers living notables of the
        // target faction; the manager enforces the same filter so the text leg cannot start a
        // Sway/Assassination against another faction's notable, a dead one — or, since the
        // re-audit (N3), a phantom key that names no registered notable at all — or, since the
        // pre-deploy audit (PD-1), with no object at all: the wizard has no skip, so the
        // object is required for the two notable-object kinds on every leg.
        String objectError = data.objectEligibilityError(req.type, req.targetObject, notable, req.target.id());
        if (objectError != null) return objectError;
        // Execution mode (parity law, full-audit V5): PRE_AUTHORIZED is an assassination
        // signature (R59) — the engine reads executionMode only for ASSASSINATION and the
        // GUI offers the mode choice only there, so the signature is refused for every
        // other kind here, in the shared path (text, GUI and Director seam alike), rather
        // than stored as record data one leg can mint and no rule ever reads.
        String modeError = SchemeMath.executionModeError(req.type, req.executionMode);
        if (modeError != null) return modeError;
        // Bribe-price sanity (audit fix, 1.0.8): judged HERE, at the one gate
        // every leg passes through, under the shared rule — a negative, NaN
        // or infinite price never signs. No money could move wrongly before
        // (respondBribe pays only a positive price); the harm closed is a
        // nonsense OFFER minted through the shared path both legs trust.
        String priceError = SchemeMath.bribePriceError(req.bribePrice);
        if (priceError != null) return priceError;
        boolean victimIsPlayer = notable != null && notable.isPlayer();
        boolean swayImmune = notable != null && SchemeMath.swayImmune(
                notable.kinToAuthorizerLine, notable.accreditedAmbassador, notable.privilegedHostage);
        boolean crownProject = req.type == SchemeMath.Type.FABRICATE
                && (crown.crownProjectActive(req.schemer.id(), req.targetObject)
                    || data.crownProjectActive(req.schemer.id(), req.targetObject));
        SchemeMath.Access access = accessOf(req.schemer.id(), req.target.id());
        // §S2.1/§S2.2: the type's minimum must be met by the combined reading — a personal asset
        // rides RESIDENT plus whatever the faction's agents provide, and accessOf already returns
        // the deeper of the two, so one check serves both asset kinds. HUNT needs no access (§S3.4).
        boolean accessOk = req.type == SchemeMath.Type.HUNT
                || access.depth >= SchemeMath.requiredAccess(req.type).depth;
        String verdict = SchemeMath.validateInitiation(req.type, req.schemer.id().toString(), req.target.id().toString(),
                victimIsPlayer, req.schemerIsNpc, req.targetIsPlayerFaction, req.directorInitiated,
                !req.schemerIsNpc, req.authorizerKey,
                data.activeCount(req.schemer.id()),
                data.duplicateTypeTarget(req.schemer.id(), req.type.name(), req.target.id()),
                crownProject, swayImmune, accessOk, cfg);
        if ("FLAVOR".equals(verdict)) {
            // §S10: NPC offensive scheme vs a player faction = FLAVOR ONLY. No record, no state, no effect.
            data.flavorEvents.add(today() + "|" + req.schemer.name() + "|" + req.type.name() + "|" + req.target.name()
                    + "|A gazette rumor of a plot — nothing more.");
            save();
            if (idOut != null && idOut.length > 0) idOut[0] = "";
            return "";
        }
        if (verdict != null) return verdict;
        SchemeRec r = new SchemeRec();
        r.id = "SC" + (++data.schemeSeq);
        r.type = req.type.name();
        r.state = "RUNNING";
        r.schemerFaction = req.schemer.id();
        r.schemerName = req.schemer.name();
        r.targetFaction = req.target.id();
        r.targetName = req.target.name();
        r.targetObject = req.targetObject == null ? "" : req.targetObject;
        r.targetObjectName = req.targetObjectName == null ? "" : req.targetObjectName;
        r.targetIsPlayer = victimIsPlayer;
        r.authorizerKey = req.authorizerKey == null ? "" : req.authorizerKey;
        r.authorizerName = req.authorizerName == null ? "" : req.authorizerName;
        r.executionMode = "PRE_AUTHORIZED".equals(req.executionMode) ? "PRE_AUTHORIZED" : "CONFIRM_AT_READY";
        r.signedDay = today();
        r.assetKind = req.assetKind == null ? "CITIZEN_AGENT" : req.assetKind;
        r.assetKey = req.assetKey == null ? "" : req.assetKey;
        r.assetName = req.assetName == null ? "" : req.assetName;
        r.npcSchemer = req.schemerIsNpc;
        r.bribePrice = req.bribePrice;
        r.bribeAsk = req.bribeAsk == null ? "DEFECT" : req.bribeAsk;
        if (victimIsPlayer && notable != null) r.bribeTargetPlayer = notable.playerUuid;
        r.startedDay = today();
        data.schemes.add(r);
        data.ledger.add(today() + "|START|" + r.id + "|" + r.type + "|" + r.schemerName + " -> " + r.targetName
                + "|authorizer=" + r.authorizerName + "|mode=" + r.executionMode + "|asset=" + r.assetKind);
        save();
        if (idOut != null && idOut.length > 0) idOut[0] = r.id;
        return "";
    }

    /** §S3.4/R60: start a HUNT — suspicion-backed (named suspect) or blind standing, or unspecified. */
    public String startHunt(FactionsHook.FactionInfo hunter, FactionsHook.FactionInfo suspectOrNull,
                            String authorizerKey, String authorizerName, boolean npcHunter, String[] idOut) {
        if (hunter == null) return "Your faction is required.";
        if (suspectOrNull != null && suspectOrNull.id().equals(hunter.id())) return "A faction does not hunt itself.";
        for (SchemeRec r : data.schemes)
            if (r.active() && r.isHunt() && hunter.id().equals(r.schemerFaction)
                    && (suspectOrNull == null ? r.targetFaction == null : suspectOrNull.id().equals(r.targetFaction)))
                return "That HUNT is already riding.";
        if (data.activeCount(hunter.id()) >= (npcHunter ? cfg.npcMaxActive : cfg.maxActivePerFaction))
            return "Concurrency cap reached (§S1/R57).";
        SchemeRec r = new SchemeRec();
        r.id = "SC" + (++data.schemeSeq);
        r.type = "HUNT";
        r.state = "RUNNING";
        r.schemerFaction = hunter.id();
        r.schemerName = hunter.name();
        r.targetFaction = suspectOrNull == null ? null : suspectOrNull.id();
        r.targetName = suspectOrNull == null ? "UNSPECIFIED" : suspectOrNull.name();
        r.blind = suspectOrNull == null || !data.hasSuspicion(hunter.id(), suspectOrNull.id());
        r.authorizerKey = authorizerKey == null ? "" : authorizerKey;
        r.authorizerName = authorizerName == null ? "" : authorizerName;
        r.signedDay = today();
        r.npcSchemer = npcHunter;
        r.startedDay = today();
        data.schemes.add(r);
        data.ledger.add(today() + "|HUNT-START|" + r.id + "|" + r.schemerName + " hunts " + r.targetName
                + (r.blind ? " (blind standing, R60)" : " (suspicion-backed)"));
        save();
        if (idOut != null && idOut.length > 0) idOut[0] = r.id;
        return "";
    }

    /** Abort (§S1): progress lost, asset withdrawn (or burned on unpaid collapse only), small exposure residue. */
    public String abortScheme(SchemeRec r, String byName) {
        if (r == null || !r.active()) return "That scheme is not riding.";
        r.state = "ABORTED";
        r.endedDay = today();
        r.endReason = "ABORTED by " + byName;
        r.exposure = Math.round((r.exposure + 5.0) * 10.0) / 10.0; // residue: aborting is safer than being caught, never free
        data.ledger.add(today() + "|ABORT|" + r.id + "|" + r.type + "|" + r.schemerName + " -> " + r.targetName);
        save();
        return "Scheme " + r.id + " pulled. Progress lost; a small exposure residue remains.";
    }

    /** Admin/RCON void (§S13): the operator tool — no in-world consequences, the record simply ends. */
    public String voidScheme(SchemeRec r) {
        if (r == null) return "No such scheme.";
        r.state = "SPENT";
        r.endedDay = today();
        r.endReason = "VOIDED by operator";
        save();
        return "Scheme " + r.id + " voided.";
    }

    // ------------------------------------------------------------ execution (§S4, §S5, §S7)

    /**
     * The execution act. FABRICATE: mint the claim (authorizer's act
     * at READY). ASSASSINATION (CONFIRM_AT_READY): the authorizer's
     * hand on the knife. SWAY turned citizen: activation choice
     * (defect / listening post — spec triggers ride the same act).
     * Returns a result line for the SCHEMER's surface only.
     */
    public String executeScheme(SchemeRec r, String activation) {
        if (r == null) return "No such scheme.";
        SchemeMath.Type type = SchemeMath.Type.valueOf(r.type);
        switch (type) {
            case FABRICATE -> {
                if (!"READY".equals(r.state)) return "The forgery is not READY.";
                return executeFabricate(r);
            }
            case ASSASSINATION -> {
                if (!"READY".equals(r.state)) return "The knife is not READY.";
                if (!"CONFIRM_AT_READY".equals(r.executionMode)) return "This scheme was PRE-AUTHORIZED — it fires at READY on its own signed act (R59).";
                r.state = "EXECUTED"; r.executedDay = today();
                applyAssassination(r);
                save();
                return "It is done. The record keeps the truth; the world sees weather (§S7.3).";
            }
            case SWAY -> {
                if (!r.turned || !"EXECUTED".equals(r.state)) return "No turned officer waits on that scheme.";
                return activateTurned(r, activation);
            }
            default -> { return "That scheme type has no execution act."; }
        }
    }

    private String executeFabricate(SchemeRec r) {
        SchemeMath.ClaimQuality q = SchemeMath.claimQuality(r.progress, cfg.fabricateThreshold);
        r.claimQuality = q.name();
        String minted = crown.createFabricatedClaim(r.schemerFaction, r.targetFaction, r.targetObject, q.name());
        r.mintedClaimId = minted.isBlank() ? ("schemes-ledger:" + r.id) : minted;
        r.state = "EXECUTED"; r.executedDay = today();
        data.ledger.add(today() + "|FABRICATE-EXECUTED|" + r.id + "|claim=" + r.targetObject + "|quality=" + q.name()
                + "|cbFactor=" + SchemeMath.claimCbFactor(q, cfg) + "|annexation=" + SchemeMath.claimAnnexationAllowed(q)
                + "|crownSeam=" + (!minted.isBlank()));
        save();
        return "Claim forged and filed (" + q.name() + "). It rides the §S9.2 exposure tail now.";
    }

    /** §S7.3: the victim dies; succession is the stack's existing machinery — this adds a cause, not an engine. */
    private void applyAssassination(SchemeRec r) {
        NotableRec victim = data.notableByKey(r.targetObject);
        boolean seamKill = npcs.killCitizen(r.targetObject);
        if (victim != null) victim.alive = false;
        String gov = "";
        var tf = factions.byId(r.targetFaction);
        if (tf != null) gov = tf.governmentId() == null ? "" : tf.governmentId();
        data.deaths.add(today() + "|" + r.targetObject + "|" + r.targetObjectName + "|faction=" + r.targetName
                + "|cause=SCHEME-ASSASSINATION|scheme=" + r.id + "|npcsSeam=" + seamKill);
        data.ledger.add(today() + "|ASSASSINATION-EXECUTED|" + r.id + "|victim=" + r.targetObjectName
                + "|authorizer=" + r.authorizerName + "|mode=" + r.executionMode);
        if (SchemeMath.warbandBrawlReading(gov, false)) {
            // R54: unattributed Warband chief = open succession brawl; no atrocity inquest, no investigation posture.
            data.ledger.add(today() + "|WARBAND-BRAWL|" + r.id + "|The strong sort out the succession — a vacancy, not a crime scene (R54).");
        }
    }

    private String activateTurned(SchemeRec r, String activation) {
        NotableRec n = data.notableByKey(r.targetObject);
        String act = activation == null ? "DEFECT" : activation.toUpperCase(Locale.ROOT);
        if (n != null) {
            n.turned = true;
            n.turnedTo = r.schemerFaction;
        }
        r.state = "SPENT"; r.endedDay = today();
        r.endReason = "TURNED_ACTIVATED:" + act;
        data.ledger.add(today() + "|SWAY-ACTIVATED|" + r.id + "|officer=" + r.targetObjectName + "|act=" + act);
        save();
        return switch (act) {
            case "LISTEN" -> "The officer stays in place as a listening post — a §25.11 agent asset now (register the access grant when the runtime confirms).";
            case "SABOTAGE" -> "The officer sabotages from inside for one cycle (garrison stand-down at their post, via the military system's garrison terms), then flees or is caught by the §S9.2 tail.";
            default -> "The officer defects to your faction with their household (§28 family machinery).";
        };
    }

    // ------------------------------------------------------------ overt bribe (R56, §S5)

    /** The bribed player's own view of offers addressed to them. */
    public List<SchemeRec> bribeOffersFor(UUID player) { return data.bribeOffersFor(player); }

    /** Sealed records a player HOLDS: refused/reported offers name the approach as fact in their court. */
    public List<SchemeRec> bribeRecordsHeldBy(UUID player) { return data.bribeRecordsHeldBy(player); }

    /**
     * R56 panel entry (parity law): the bribe panel is worth opening
     * when the player has a pending offer OR a held record to report —
     * both surfaces' entry conditions read this one predicate.
     */
    public boolean hasBribeBusiness(UUID player) {
        return !data.bribeOffersFor(player).isEmpty() || !data.bribeRecordsHeldBy(player).isEmpty();
    }

    public String respondBribe(SchemeRec r, Player p, boolean accept) {
        if (r == null || !"OFFERED".equals(r.bribeState)) return "That offer is no longer open.";
        if (!p.getUniqueId().toString().equals(r.bribeTargetPlayer)) return "That offer was not made to you.";
        if (!accept) {
            // Refusal spends the scheme entire; the player holds the record.
            r.bribeState = "REFUSED";
            r.state = "SPENT"; r.endedDay = today(); r.endReason = "BRIBE_REFUSED";
            data.ledger.add(today() + "|BRIBE-REFUSED|" + r.id + "|by=" + p.getName() + "|price=" + r.bribePrice);
            save();
            return "Refused. The scheme is spent and its upkeep sunk — and the offer record is yours to hold, report or sit on (R56).";
        }
        // Acceptance: the price is a real transfer, treasury -> the player's purse.
        boolean paid = false;
        if (r.bribePrice > 0) {
            if (vault.available() && factions.treasuryWithdraw(r.schemerFaction, r.bribePrice)) {
                paid = vault.deposit(p.getUniqueId(), r.bribePrice);
                if (!paid) factions.treasuryDeposit(r.schemerFaction, r.bribePrice);
            }
            if (!paid) {
                var pf = factions.factionOf(p.getUniqueId());
                if (pf != null) paid = factions.transfer(r.schemerFaction, pf.id(), r.bribePrice) >= r.bribePrice;
            }
            if (!paid) return "The schemer's treasury could not pay the price — the offer cannot settle.";
        }
        r.bribeState = "ACCEPTED";
        r.state = "EXECUTED"; r.executedDay = today();
        data.ledger.add(today() + "|BRIBE-ACCEPTED|" + r.id + "|by=" + p.getName() + "|price=" + r.bribePrice + "|ask=" + r.bribeAsk
                + "|sealed record rides the §S9.2 evidence tail");
        save();
        return switch (r.bribeAsk) {
            case "STAND_DOWN" -> "Accepted and paid. The stand-down is a garrison order YOU issue at your post for one cycle — the record of the promise and the payment is sealed in the scheme record.";
            case "LISTENING_POST" -> "Accepted and paid. You are enrolled as a §25.11 agent asset for the schemer, with your knowledge, for the stated term — the record is sealed while you serve.";
            default -> "Accepted and paid. Defection is a membership act: leave your faction and take the schemer's invitation — the record of the promise and the payment is sealed in the scheme record.";
        };
    }

    /** Reporting a held offer makes the approach attributed FACT in the player's court at once (R56). */
    public String reportBribe(SchemeRec r, Player p) {
        if (r == null || !p.getUniqueId().toString().equals(r.bribeTargetPlayer)) return "That record is not yours to report.";
        if (!"REFUSED".equals(r.bribeState) && !"OFFERED".equals(r.bribeState)) return "That offer is already settled in the record.";
        r.bribeState = "REPORTED";
        if ("OFFERED".equals(r.state) || r.active()) { r.state = "EXPOSED"; r.endedDay = today(); r.endReason = "BRIBE_REPORTED"; }
        data.grievances.add(today() + "|BRIBE-REPORTED|" + r.schemerName + " approached " + p.getName()
                + " with an overt bribe of " + r.bribePrice + " for " + r.bribeAsk + " — reported, attributed fact.");
        data.annals.add(today() + "|BRIBE-REPORTED|" + r.schemerName + " -> " + r.targetName + " (scheme " + r.id + ")");
        data.evidenceRecords.add(today() + "|BRIBE-OFFER|" + r.id + "|witness=" + p.getName() + "|class=LIVING_WITNESS");
        justice.recordEvidence(r.targetFaction, r.authorizerKey, r.authorizerName, "bribery");
        save();
        return "Reported. The approach is now attributed fact in your court — grievance and evidence filed.";
    }

    // ------------------------------------------------------------ attribution & consequences (§S3.3, §S9)

    /** The inversion: an attributed scheme fires its consequences against the SCHEMER. */
    private void applyAttribution(SchemeRec r, String how) {
        SchemeMath.Type type = SchemeMath.Type.valueOf(r.type);
        var schemer = factions.byId(r.schemerFaction);
        boolean schemerRepublic = schemer != null && "republic".equalsIgnoreCase(schemer.governmentId() == null ? "" : schemer.governmentId());
        data.annals.add(today() + "|EXPOSED|" + r.id + "|" + r.type + "|" + r.schemerName + " -> " + r.targetName + "|via=" + how);
        data.grievances.add(today() + "|SCHEME-EXPOSED|" + r.targetName + " holds a grievance against " + r.schemerName
                + " for " + r.type + " (scheme " + r.id + ", via " + how + ")");
        // Justice evidence (§S9.1): the caught agent is a LIVING witness — the strongest class.
        String offense = switch (type) {
            case FABRICATE -> "forgery";
            case SWAY -> "bribery";
            case ASSASSINATION -> "murder-of-civilian";
            case UNDERMINE -> "sedition";
            case HUNT -> "espionage";
        };
        String jid = justice.recordEvidence(r.targetFaction, r.assetKey.isBlank() ? r.authorizerKey : r.assetKey,
                r.assetName.isBlank() ? r.authorizerName : r.assetName, offense);
        data.evidenceRecords.add(today() + "|EXPOSURE|" + r.id + "|type=" + r.type + "|witness=" + r.assetName
                + "|class=LIVING_WITNESS|justiceRecord=" + (jid.isBlank() ? "internal" : jid));
        switch (type) {
            case FABRICATE -> {
                if (r.executedDay > 0 || !r.mintedClaimId.isBlank()) {
                    // §S4 late exposure (R55): claim destroyed, annexation stands, annexation-grade CB.
                    lateForgeryExposure(r);
                } else {
                    // §S4 pre-completion exposure: the claim never exists (§S3.3 fires only).
                    fileLegitimacy(r.schemerFaction, "Fabricated claim exposed before completion", -8, schemerRepublic);
                }
            }
            case SWAY -> {
                fileLegitimacy(r.schemerFaction, "Bought officer exposed", -6, schemerRepublic);
                // §S5 inoculation: the target court checks every purse for a window.
                if (r.targetFaction != null)
                    data.inoculationUntil.put(r.targetFaction.toString(), today() + cfg.swayInoculationDays);
                NotableRec n = data.notableByKey(r.targetObject);
                if (n != null && r.loyaltyDrift > 0) data.ledger.add(today() + "|SWAY-BURNED|" + r.id + "|officer=" + n.name
                        + " is compromised in both directions — his faction's Justice takes him (§S9).");
            }
            case UNDERMINE -> {
                // §S6: ONE attributed scandal, larger than any single tick; the target's legitimacy is NOT refunded.
                double size = SchemeMath.undermineExposureEventSize(cfg.undermineTickSize, cfg);
                fileLegitimacy(r.schemerFaction, "Undermine campaign exposed — attributed scandal", -size, schemerRepublic);
            }
            case ASSASSINATION -> applyAtrocity(r);
            case HUNT -> { /* a hunt is defense; its exposure is a grievance only */ }
        }
        save();
    }

    /** §S4 late exposure (R55): claim DESTROYED, annexation NEVER voided, victim gains an annexation-grade CB. */
    private void lateForgeryExposure(SchemeRec r) {
        if (!r.mintedClaimId.isBlank()) {
            boolean seam = crown.destroyClaim(r.mintedClaimId);
            data.ledger.add(today() + "|FORGERY-LATE-EXPOSURE|" + r.id + "|claim " + r.mintedClaimId + " DESTROYED in Crown's store (seam=" + seam + ").");
            r.mintedClaimId = "";
        }
        fileLegitimacy(r.schemerFaction, "Fabricated claim exposed — unconstitutional-seizure class", -12, false);
        data.evidenceRecords.add(today() + "|FORGERY-EVIDENCE|" + r.id + "|forged documents with named witnesses — Justice-grade, strongest evidence class (§S4)");
        justice.recordEvidence(r.targetFaction, r.authorizerKey, r.authorizerName, "forgery");
        // Wars already fought are NOT unwound; the annexation stands. The price is a license (R55).
        boolean seam = crown.grantAnnexationCasusBelli(r.targetFaction, r.schemerFaction, "FORGERY_EXPOSED:" + r.id);
        data.casusBelli.add(today() + "|ANNEXATION-GRADE|" + r.targetName + " against " + r.schemerName
                + "|reason=forgery exposed (scheme " + r.id + ")|war goal NOT limited to the stolen land — recover it or take other land instead"
                + "|persists until answered or formally renounced|crownSeam=" + seam);
        data.grievances.add(today() + "|FORGERY-EXPOSED|" + r.targetName + " holds a Justice-grade grievance + annexation-grade CB against " + r.schemerName + " (R55).");
    }

    /** §S7.4: atrocity-class attribution, benchmarked on FosterMath.harmWeight classes. */
    private void applyAtrocity(SchemeRec r) {
        NotableRec victim = data.notableByKey(r.targetObject);
        String victimClass = victim == null ? "LEADER" : victim.roleClass;
        if (victim != null && victim.privilegedHostage) victimClass = "PRIVILEGED_HOSTAGE";
        if (victim != null && victim.accreditedAmbassador) victimClass = "AMBASSADOR";
        int weight = SchemeMath.atrocityWeight(victimClass);
        boolean personal = "PLAYER_PERSONAL".equals(r.assetKind);
        data.grievances.add(today() + "|ATROCITY|" + r.targetName + " house grievance at maximum against " + r.schemerName
                + "|assassinated=" + r.targetObjectName + "|weight=" + weight + (personal ? "|authorizer personally named: " + r.authorizerName : "")
                + "|permanent grievance casus until answered (§S7.4)");
        data.evidenceRecords.add(today() + "|ASSASSINATION-EVIDENCE|" + r.id + "|witness class never fully decays (§S7.4)|weight=" + weight);
        justice.recordEvidence(r.targetFaction, r.authorizerKey, r.authorizerName, "murder-of-civilian");
        fileLegitimacy(r.schemerFaction, "Assassination attributed — atrocity class " + weight, -15, false);
    }

    /** File a Crown §C4 ledger EVENT (never a value — §S0 law). Crown seam first, internal ledger always. */
    private void fileLegitimacy(UUID faction, String cause, double size, boolean schemerRepublic) {
        double sized = SchemeMath.scandalEventSize(size, schemerRepublic, cfg);
        boolean seam = crown.fileLegitimacyEvent(faction, cause, sized);
        data.legitimacyEvents.add(today() + "|" + faction + "|" + cause + "|" + sized + "|crownSeam=" + seam);
        // The mirror only tracks the seam-bridge reading for Undermine's floor when Crown is absent.
        if (!crown.legitimacyEventSeam()) {
            double cur = data.legitimacyMirror.getOrDefault(faction.toString(), 70.0);
            data.legitimacyMirror.put(faction.toString(), Math.max(0, Math.min(100, cur + sized)));
        }
    }

    // ------------------------------------------------------------ daily cycle (§S3, 04:00 America/Detroit)

    private void startScheduler() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                var c = plugin.getConfig();
                ZoneId zone = ZoneId.of(c.getString("timezone", "America/Detroit"));
                LocalTime reset = LocalTime.parse(c.getString("daily-reset-time", "04:00"));
                ZonedDateTime nowZ = ZonedDateTime.now(zone);
                String todayStr = LocalDate.now(zone).toString();
                if (DailyStamp.due(data.lastDailyDate, todayStr, nowZ.toLocalTime(), reset)) {
                    runScheduledDailyCycle(todayStr);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Schemes daily check failed: " + e.getMessage());
            }
        }, 1200L, 1200L);
    }

    /**
     * MED-7 fix (1.0.1): the watermark is stamped ONLY after the
     * cycle body fully succeeds. The 1.0.0 code stamped
     * lastDailyDate BEFORE the body (and dailyCycle's own save then
     * persisted it), so a partial/failed cycle was recorded as
     * done. Now: an exception in the body is logged, the stamp
     * stays on the previous day, and the next scheduler check
     * retries the day. Saves inside the body persist the OLD stamp,
     * never the new day as done.
     */
    private void runScheduledDailyCycle(String todayStr) {
        boolean succeeded;
        try {
            dailyCycle();
            succeeded = true;
        } catch (Exception e) {
            plugin.getLogger().warning("Schemes daily cycle failed (" + e.getMessage()
                    + ") - day NOT marked done; will retry on the next check.");
            succeeded = false;
        }
        String before = data.lastDailyDate;
        data.lastDailyDate = DailyStamp.stampAfterSuccess(before, todayStr, succeeded);
        if (succeeded) save();
    }

    /** One full daily cycle — also the admin/RCON manual trigger. Riding schemes need no player input (§S0). */
    public String dailyCycle() {
        long day = today();
        int advanced = 0, exposed = 0;
        // §S6 window reads ride one parsed view of the legitimacy ledger
        // (1.0.9): each filed line is split/parsed once per cycle instead
        // of once per scheme, and lines filed DURING the cycle (an
        // UNDERMINE_TICK against a target) still count for later schemes
        // judged against that target — the view extends over appends.
        UndermineWindow undermineWindow = new UndermineWindow(data.legitimacyEvents);
        // HUNT pressure map: target(schemer being hunted) -> pressure against schemes BY that schemer INTO the hunter.
        for (SchemeRec r : new ArrayList<>(data.schemes)) {
            if ("EXECUTED".equals(r.state)) {
                String tail = SchemeEngine.tailStep(r, day, cfg, rng);
                if ("TAIL_ATTRIBUTED".equals(tail)) { applyAttribution(r, "exposure tail (§S9.2)"); exposed++; }
                continue;
            }
            if (!r.active() || r.flavorOnly) continue;
            SchemeMath.Type type = SchemeMath.Type.valueOf(r.type);
            double upkeep = type == SchemeMath.Type.HUNT ? SchemeMath.huntUpkeep(r.blind, cfg) : cfg.upkeepFor(type);
            boolean paid = upkeep <= 0 || factions.treasuryWithdraw(r.schemerFaction, upkeep);
            if (paid && type == SchemeMath.Type.SWAY && r.targetFaction != null) {
                // §S5: gifts are transfers to the target's purse — the money goes somewhere real.
                factions.treasuryDeposit(r.targetFaction, upkeep);
            }
            var targetInfo = r.targetFaction == null ? null : factions.byId(r.targetFaction);
            String targetGov = targetInfo == null ? "" : (targetInfo.governmentId() == null ? "" : targetInfo.governmentId());
            double huntPressure = 0;
            boolean hunted = false;
            if (r.targetFaction != null) {
                for (SchemeRec h : data.huntsAgainst(r.targetFaction, r.schemerFaction)) {
                    huntPressure += SchemeMath.huntDailyPressure(h.blind, h.targetFaction != null, cfg);
                    hunted = true;
                }
            }
            SchemeEngine.Inputs in = new SchemeEngine.Inputs();
            in.paid = paid;
            in.access = r.targetFaction == null ? SchemeMath.Access.OFFICER : accessOf(r.schemerFaction, r.targetFaction);
            in.accessAvailable = in.access != SchemeMath.Access.NONE || type == SchemeMath.Type.HUNT;
            in.targetCI = r.targetFaction == null ? 0 : ciOf(r.targetFaction, targetGov);
            in.governmentDefenses = EspionageHook.governmentDefenseMultiplier(targetGov);
            in.huntPressure = huntPressure;
            in.hunted = hunted;
            in.doubleAgent = r.targetFaction != null && espionage.doubleAgent(r.schemerFaction, r.targetFaction);
            in.targetIsRepublic = "republic".equalsIgnoreCase(targetGov);
            in.targetInoculated = r.targetFaction != null && data.inoculated(r.targetFaction, day);
            in.targetLegitimacy = r.targetFaction == null ? 70 : legitimacyOf(r.targetFaction);
            in.undermineEventsInWindow = r.targetFaction == null ? 0
                    : undermineWindow.eventsInWindow(r.targetFaction.toString(), day, cfg.undermineWindowDays);
            SchemeEngine.Result res = SchemeEngine.dailyStep(r, in, cfg, day, rng);
            advanced++;
            for (String ev : res.events) {
                switch (ev) {
                    case "UNDERMINE_TICK" -> {
                        // §S6: file ONE small negative event into the TARGET's Crown ledger; the recorded cause is generic weather.
                        String[] causes = {"corruption whispers", "court scandal", "clergy criticism"};
                        String cause = causes[rng.nextInt(causes.length)];
                        var tf = factions.byId(r.targetFaction);
                        boolean theocracy = tf != null && "theocracy".equalsIgnoreCase(tf.governmentId() == null ? "" : tf.governmentId());
                        fileLegitimacy(r.targetFaction, theocracy ? cause + " (faith-sanction line — heresy whispers)" : cause,
                                -res.undermineTickSize, false);
                        data.ledger.add(day + "|UNDERMINE-TICK|" + r.id + "|target=" + r.targetName + "|size=" + res.undermineTickSize);
                    }
                    case "DISCOVERY_UNATTRIBUTED" -> {
                        // The target sees the wound, not the hand: suspicion record + Gazette rumor flavor (§S9.3).
                        data.suspicions.add(new SuspicionRec(r.targetFaction, null, r.type, day, "DISCOVERY_UNATTRIBUTED"));
                        data.ledger.add(day + "|DISCOVERY-UNATTRIBUTED|" + r.id + "|target=" + r.targetName + " suspects a " + r.type + " scheme (no hand named)");
                    }
                    case "DISCOVERY_ATTRIBUTED" -> { applyAttribution(r, "discovery roll (§S3.2)"); exposed++; }
                    case "DISCOVERY_QUIET" -> data.ledger.add(day + "|QUIET-FAILURE|" + r.id + "|the operation collapses, no attribution");
                    case "EXECUTE" -> {
                        if (type == SchemeMath.Type.ASSASSINATION) applyAssassination(r);
                        if (type == SchemeMath.Type.SWAY && r.turned) {
                            NotableRec n = data.notableByKey(r.targetObject);
                            if (n != null) { n.turned = true; n.turnedTo = r.schemerFaction; n.loyaltyToSchemer = r.loyaltyDrift; }
                            data.ledger.add(day + "|SWAY-TURNED|" + r.id + "|officer=" + r.targetObjectName + " is a dormant asset of " + r.schemerName);
                        }
                    }
                    case "BRIBE_OFFER" -> notifyBribeTarget(r);
                    case "READY" -> notifySchemer(r, "Scheme " + r.id + " (" + r.type + " vs " + r.targetName + ") is READY.");
                    default -> { /* PAUSED_ACCESS / FALSE_PROGRESS / UNPAID_* are ledger-quiet by design */ }
                }
            }
            if (res.events.contains("UNPAID_COLLAPSE"))
                data.ledger.add(day + "|UNPAID-COLLAPSE|" + r.id + "|an unpaid network talks — asset burned (§S2.3)");
        }
        save();
        return "Schemes daily cycle complete (day " + day + "): advanced=" + advanced + ", attributed=" + exposed
                + ", active=" + data.schemes.stream().filter(SchemeRec::active).count() + ".";
    }

    // ------------------------------------------------------------ notifications (schemer-side + the one overt offer)

    private void notifySchemer(SchemeRec r, String msg) {
        if (r.authorizerKey == null || r.authorizerKey.isBlank() || "DIRECTOR".equals(r.authorizerKey)) return;
        try {
            Player p = Bukkit.getPlayer(UUID.fromString(r.authorizerKey));
            if (p != null) p.sendMessage("§5[Schemes] " + msg);
        } catch (IllegalArgumentException ignored) {}
    }

    /** R56: the ONLY target notification in the system — the overt bribe offer, shown openly at READY. */
    private void notifyBribeTarget(SchemeRec r) {
        if (r.bribeTargetPlayer == null || r.bribeTargetPlayer.isBlank()) return;
        try {
            Player p = Bukkit.getPlayer(UUID.fromString(r.bribeTargetPlayer));
            if (p != null) {
                p.sendMessage("§6[Schemes] An overt offer reaches you from " + r.schemerName + ": " + r.bribePrice
                        + " to " + r.bribeAsk.replace('_', ' ') + ". It is yours to accept or refuse — /schemes bribe (R56).");
            }
        } catch (IllegalArgumentException ignored) {}
    }

    public String statusLine() {
        long active = data.schemes.stream().filter(SchemeRec::active).count();
        long executed = data.schemes.stream().filter(s -> "EXECUTED".equals(s.state)).count();
        long exposed = data.schemes.stream().filter(s -> "EXPOSED".equals(s.state)).count();
        return "schemes total=" + data.schemes.size() + ", active=" + active + ", executed(tail)=" + executed
                + ", exposed=" + exposed + ", notables=" + data.notables.size() + ", suspicions=" + data.suspicions.size()
                + ", grievances=" + data.grievances.size() + ", casusBelli=" + data.casusBelli.size();
    }
}
