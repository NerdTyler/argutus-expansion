package com.argutus.tournaments;

import com.argutus.tournaments.hook.CompaniesHook;
import com.argutus.tournaments.hook.CoreHook;
import com.argutus.tournaments.hook.CrownHook;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.hook.FaithHook;
import com.argutus.tournaments.hook.JusticeHook;
import com.argutus.tournaments.hook.NpcsHook;
import com.argutus.tournaments.hook.VaultHook;
import com.argutus.tournaments.logic.BookMath;
import com.argutus.tournaments.logic.BracketMath;
import com.argutus.tournaments.logic.EntryMath;
import com.argutus.tournaments.logic.GamblingGate;
import com.argutus.tournaments.logic.PurseMath;
import com.argutus.tournaments.logic.RenownMath;
import com.argutus.tournaments.logic.SettlementMath;
import com.argutus.tournaments.logic.SimMath;
import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.PayoutRec;
import com.argutus.tournaments.model.RenownRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;
import com.argutus.tournaments.store.RenownData;
import com.argutus.tournaments.store.RenownStore;
import com.argutus.tournaments.store.TournamentsData;
import com.argutus.tournaments.store.TournamentsStore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * ArgutusTournaments' engine (SPEC §T1–§T15). A tournament is a
 * CALLED event: a host faction spends treasury to stage a day of
 * judged combat; the system runs entries, brackets, bouts, payouts
 * and records by itself. Between tournaments it holds no state that
 * needs tending and runs no daily chore — the only scheduled work
 * is the 04:00 America/Detroit cycle check that draws brackets on
 * an event day (§T13, the no-maintenance law).
 *
 * Money is transfers, never faucets (§T7): seed and fees escrow in
 * the records (the coins leave their sources at call/entry and are
 * tracked here until settlement or refund); the only sink is the
 * book's house cut, burned on the system book (R30).
 *
 * RESULTS STAY IN-GAME (ruling R31): nothing here posts to any
 * bridge — the board, the hub and the Annals are the theater.
 */
public final class TournamentsManager {

    public static final List<String> FORMATS = List.of("melee", "archery", "archery-duel", "team-melee", "grand-melee");

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final NpcsHook npcs;
    private final FaithHook faith;
    private final CoreHook core;
    private final VaultHook vault;
    private final CompaniesHook companies;
    private final JusticeHook justice;
    private final CrownHook crown;
    private TournamentsStore store;
    private TournamentsData data;
    private RenownStore renownStore;
    private final Random random = new Random();

    // Transient live-bout runtime (never persisted): stored inventories and team survival.
    private final Map<UUID, ItemStack[]> storedInventories = new HashMap<>();
    private final Map<UUID, ItemStack[]> storedArmor = new HashMap<>();
    private final Map<String, Set<String>> aliveA = new HashMap<>();
    private final Map<String, Set<String>> aliveB = new HashMap<>();
    private final Map<String, List<String>> grandMeleeEliminationOrder = new HashMap<>();
    private final Map<UUID, Long> disconnectedAt = new HashMap<>();

    public TournamentsManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, FaithHook faith,
                              CoreHook core, VaultHook vault, CompaniesHook companies,
                              JusticeHook justice, CrownHook crown) {
        this.plugin = plugin;
        this.factions = factions; this.npcs = npcs; this.faith = faith; this.core = core;
        this.vault = vault; this.companies = companies; this.justice = justice; this.crown = crown;
    }

    public void enable() {
        store = new TournamentsStore(plugin.getDataFolder());
        data = store.load();
        renownStore = new RenownStore(plugin.getDataFolder(), cfgS("tournaments.renown-file", "renown.yml"));
        retryPendingPayouts();
        startScheduler();
    }

    public void disable() { save(); }

    public void save() {
        if (store == null || data == null) return;
        try { store.save(data); } catch (Exception e) { plugin.getLogger().warning("Tournaments save failed: " + e.getMessage()); }
    }

    public TournamentsData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public VaultHook vault() { return vault; }
    public CompaniesHook companies() { return companies; }

    // ------------------------------------------------------------ config

    private String cfgS(String path, String def) { return plugin.getConfig().getString(path, def); }
    private int cfgI(String path, int def) { return plugin.getConfig().getInt(path, def); }
    private double cfgD(String path, double def) { return plugin.getConfig().getDouble(path, def); }
    private boolean cfgB(String path, boolean def) { return plugin.getConfig().getBoolean(path, def); }

    public double[] purseSplit() {
        List<Double> l = plugin.getConfig().getDoubleList("tournaments.purse-split");
        if (l.size() >= 3) return new double[]{l.get(0), l.get(1), l.get(2)};
        return new double[]{0.60, 0.25, 0.15};
    }

    public int capFor(String format) {
        return Math.max(1, cfgI("tournaments.caps." + format, switch (format) {
            case "team-melee" -> 8;
            default -> 32;
        }));
    }

    /** The configured zone (config "timezone") — ALL day math in this plugin reads it (1.0.2, audit LOW-11). */
    public ZoneId zone() {
        try { return ZoneId.of(cfgS("timezone", "America/Detroit")); }
        catch (Exception e) { return ZoneId.of("America/Detroit"); }
    }

    public long todayEpochDay() { return epochDayAt(System.currentTimeMillis(), zone()); }

    /** Pure day math (unit-tested): the epoch day of an instant in a zone. */
    public static long epochDayAt(long epochMillis, ZoneId zone) {
        return LocalDate.ofInstant(java.time.Instant.ofEpochMilli(epochMillis), zone).toEpochDay();
    }

    public boolean isLeader(FactionsHook.FactionInfo f, UUID player) {
        return f != null && (player.equals(f.leader()) || f.memberRanks().getOrDefault(player, 0) >= 3);
    }

    public boolean isOfficerOrLeader(FactionsHook.FactionInfo f, UUID player) {
        return f != null && f.memberRanks().getOrDefault(player, 0) >= 2;
    }

    // ------------------------------------------------------------ renown (shared store, R32)

    /** Load-fresh read of the shared renown store — the other server's fame is never stale here. */
    public RenownData renown() { return renownStore.load(); }

    /**
     * One person's record, load-fresh (§T8) — reads ONLY that
     * person's file. 1.0.11 (quality): pre-1.0.11 this fetched one
     * record through renown().of(...), scanning and YAML-parsing
     * EVERY person file on the shared board (~70x the cost at 200
     * records, measured). The board scan remains for the reads that
     * genuinely need the board: ranked tables and name search.
     */
    public RenownRec renownOf(String personKey) { return renownStore.loadPerson(personKey); }

    /**
     * Load-fresh, mutate, save — ONE person's file only (1.0.2, audit
     * HIGH-6, the ArgutusCore PlayerFiles treatment): the other
     * server's records are never even read into this write, let alone
     * clobbered by it.
     */
    private synchronized void updateRenown(String personKey, String personName, java.util.function.Consumer<RenownRec> fn) {
        RenownRec r = renownStore.loadPerson(personKey);
        if (r == null) {
            r = new RenownRec();
            r.personKey = personKey;
            r.personName = personName == null ? "" : personName;
        } else if (personName != null && !personName.isBlank()) {
            r.personName = personName;
        }
        fn.accept(r);
        try { renownStore.savePerson(r); } catch (Exception e) { plugin.getLogger().warning("Renown save failed: " + e.getMessage()); }
    }

    // ------------------------------------------------------------ pending external payouts (HIGH-5 / MED-10)

    /**
     * Queue a failed external payout for retry (1.0.2, audit MED-10).
     * The caller's local record is already persisted in its terminal
     * state (HIGH-5 ordering), so the caller path can never re-enter
     * and double-pay; this persisted PENDING record is the single
     * retry vehicle. Deduped on kind+target+amount+label so a repeat
     * failure never stacks copies.
     */
    private void queuePendingPayout(String kind, String targetKey, double amount, String label) {
        if (amount <= 0 || targetKey == null || targetKey.isBlank()) return;
        for (PayoutRec q : data.pendingPayouts)
            if (q.state.equals("PENDING") && q.kind.equals(kind) && q.targetKey.equals(targetKey)
                    && Math.abs(q.amount - amount) < 0.001 && q.label.equals(label)) return;
        PayoutRec q = new PayoutRec();
        q.id = "P" + (++data.payoutSeq);
        q.kind = kind; q.targetKey = targetKey; q.amount = amount; q.label = label;
        data.pendingPayouts.add(q);
        save();
        plugin.getLogger().warning("External payout FAILED and was queued for retry (pending payout " + q.id + "): "
                + kind + " " + targetKey + " +" + money(amount) + " — " + label);
    }

    private boolean attemptPayout(PayoutRec q) {
        try {
            return switch (q.kind) {
                case "VAULT" -> vault.deposit(UUID.fromString(q.targetKey), q.amount);
                case "TREASURY" -> factions.available() && factions.treasuryDeposit(UUID.fromString(q.targetKey), q.amount);
                case "COMPANY" -> companies.available() && companies.treasuryDeposit(UUID.fromString(q.targetKey), q.amount);
                default -> false;
            };
        } catch (IllegalArgumentException e) { return false; }
    }

    /** Retry every PENDING external payout; successes are marked PAID and persisted. Runs on enable, daily cycle, admin settle. */
    public void retryPendingPayouts() {
        if (data == null) return;
        boolean changed = false;
        for (PayoutRec q : data.pendingPayouts) {
            if (!q.state.equals("PENDING")) continue;
            if (attemptPayout(q)) {
                q.state = "PAID";
                changed = true;
                plugin.getLogger().info("Pending payout " + q.id + " landed on retry: " + q.kind + " " + q.targetKey
                        + " +" + money(q.amount) + " — " + q.label);
            }
        }
        if (changed) save();
    }

    // ------------------------------------------------------------ §T3: calling a tournament

    /**
     * The call (§T3): commits grounds, date (lead-time-days out),
     * formats, purse seed and entry modes in ONE action; the seed
     * (plus any artifact premium) leaves the host treasury into
     * escrow at call time. directorAct marks a Director call for an
     * NPC faction (R33 — ordinary treasury business under its
     * mandate; the caller checks the mandate, this records it).
     * callerId is the calling player (null for a Director/console
     * call) and scopes the book operator: a company book must be a
     * company the caller heads as CEO (1.0.4, re-audit V10).
     */
    public String callTournament(FactionsHook.FactionInfo host, String groundsId, String groundsName,
                                 Location groundsLoc, int groundsTier, List<String> formats,
                                 List<String> feeFormats, List<String> deathmatchFormats, List<String> prizeFormats,
                                 String kitMode, double seedPerFormat, String bookOperator, boolean directorAct,
                                 UUID callerId) {
        if (host == null) return "The host must be a faction (§T3).";
        long active = data.hostedBy(host.id()).stream().filter(x -> !x.state.equals("COMPLETED") && !x.state.equals("CANCELLED")).count();
        if (active >= cfgI("tournaments.concurrent-per-faction", 1))
            return "Your faction already has a tournament on the board (concurrent-per-faction: " + cfgI("tournaments.concurrent-per-faction", 1) + ").";
        if (formats == null || formats.isEmpty()) return "A tournament needs at least one format on the card (§T3).";
        for (String f : formats) if (!FORMATS.contains(f)) return "Unknown format: " + f + " (melee, archery, archery-duel, team-melee, grand-melee).";
        // 1.0.8 (GUI-flow audit L2): the predicate is CallMath's — the
        // GUI wizard reads the same rule to gate its grand-melee toggle.
        if (formats.contains("grand-melee") && !com.argutus.tournaments.logic.CallMath.grandMeleeAllowed(groundsTier, capFor("grand-melee")))
            return "The Grand Melee at full size needs a tier-2 grounds (§T2) — this grounds is tier " + groundsTier + ".";
        // 1.0.3 parity (audit V11): kit mode validated HERE, at execution, for both
        // legs — the GUI could only produce HOST/OPEN but the text leg's --kit
        // passed any string through to storage, a state neither downstream check
        // ("HOST" kit issue, "OPEN" renown multiplier) recognises.
        String kit;
        if (kitMode == null) {
            kit = com.argutus.tournaments.logic.CallMath.kitMode(cfgS("tournaments.kit-mode", "HOST"));
            if (kit == null) kit = "HOST";
        } else {
            kit = com.argutus.tournaments.logic.CallMath.kitMode(kitMode);
            if (kit == null) return "Kit mode must be HOST or OPEN (§T5) — '" + kitMode + "' is not a mode either leg can run.";
        }
        // 1.0.3 parity (audit V10): the book operator is validated for both legs —
        // SYSTEM, or an existing company while Companies is present (the text
        // leg's rule; the GUI previously cycled every company unvalidated).
        // 1.0.4 (re-audit V10): existence was not enough — the text leg could
        // still name ANY company and license the book (and its R30 cut) to a
        // third party, while the GUI cycle only ever offered the caller's own.
        // The scope is now unified on the STRICTER (GUI) rule, enforced here:
        // SYSTEM, or a company the CALLER heads as CEO. A Director/console
        // call (callerId null) has no player caller, so it passes an empty
        // set and can only ever run the grounds book.
        String operator = bookOperator == null || bookOperator.isBlank() ? "SYSTEM" : bookOperator;
        java.util.Set<String> ownCompanyIds = new java.util.HashSet<>();
        if (callerId != null && companies.available())
            for (var c : companies.companies()) if (callerId.equals(c.ceo())) ownCompanyIds.add(c.id().toString());
        if (!com.argutus.tournaments.logic.CallMath.bookOperatorValid(operator, companies.available(), ownCompanyIds))
            return "The book must be run by the grounds book (SYSTEM) or a company the caller heads as CEO (§T9/R30) — it is never licensed to a third party.";
        double minSeed = cfgD("tournaments.min-purse-seed", 250);
        if (seedPerFormat < minSeed) return "The purse seed per format must be at least " + money(minSeed) + " — a purse is never an insult (§T3).";
        double premium = prizeFormats == null || prizeFormats.isEmpty() ? 0 : cfgD("tournaments.prize.premium", 500);
        double total = com.argutus.tournaments.logic.CallMath.escrowTotal(seedPerFormat, formats.size(),
                premium, prizeFormats == null ? 0 : prizeFormats.size());
        if (!factions.available() || !factions.treasuryWithdraw(host.id(), total))
            return "The host treasury cannot cover the escrow of " + money(total) + " (seed + artifact premium) (§T3).";
        TournamentRec t = new TournamentRec();
        t.id = "T" + (++data.tournamentSeq);
        t.hostFaction = host.id();
        t.hostName = host.name();
        t.groundsId = groundsId == null ? "" : groundsId;
        t.groundsName = groundsName == null || groundsName.isBlank() ? t.groundsId : groundsName;
        t.groundsTier = Math.max(1, groundsTier);
        if (groundsLoc != null) {
            t.world = groundsLoc.getWorld() == null ? "" : groundsLoc.getWorld().getName();
            t.groundsX = groundsLoc.getX(); t.groundsY = groundsLoc.getY(); t.groundsZ = groundsLoc.getZ();
        }
        t.eventDay = todayEpochDay() + cfgI("tournaments.lead-time-days", 3);
        t.calledAtMillis = System.currentTimeMillis();
        t.formats.addAll(formats);
        if (feeFormats != null) t.feeFormats.addAll(feeFormats);
        if (deathmatchFormats != null) t.deathmatchFormats.addAll(deathmatchFormats);
        if (prizeFormats != null) t.prizeFormats.addAll(prizeFormats);
        t.kitMode = kit;
        t.seedPerFormat = seedPerFormat;
        t.artifactPremiumPerFormat = premium;
        t.bookOperator = operator;
        data.tournaments.add(t);
        save();
        String msg = "Tournament " + t.id + " called by " + t.hostName + " at " + t.groundsName
                + " — event day " + LocalDate.ofEpochDay(t.eventDay) + ", formats " + String.join(", ", formats)
                + ", purse seed " + money(seedPerFormat) + " per format escrowed"
                // 1.0.6 (full-audit FA-T5): the post-call message states
                // the TOTAL debited — seed plus the §T12 premium — the
                // number the GUI confirm disclosed before the click.
                + " — total escrow " + money(total) + " from the treasury"
                + (premium > 0 && prizeFormats != null && !prizeFormats.isEmpty()
                        ? " (seed " + money(seedPerFormat * formats.size()) + " + champion's-prize premium "
                          + money(premium) + " × " + prizeFormats.size() + " prize format(s), §T12)" : "")
                + (directorAct ? " (called by the Director, R33)" : "") + ".";
        announceHost(host.id(), "§6[Tournaments] " + msg);
        plugin.getLogger().info(msg);
        return msg;
    }

    private void announceHost(UUID factionId, String msg) {
        if (!factions.available()) return;
        var info = factions.byId(factionId);
        if (info == null) return;
        for (UUID member : info.memberRanks().keySet()) {
            Player p = Bukkit.getPlayer(member);
            if (p != null) p.sendMessage(msg);
        }
    }

    // ------------------------------------------------------------ §T4: entries

    private String entryWindowError(TournamentRec t) {
        if (t == null) return "No such tournament.";
        if (!t.state.equals("UPCOMING")) return "Entries are not open for " + t.id + " (state: " + t.state + ").";
        long closeMillis = t.eventDay * 86_400_000L - (long) (cfgD("tournaments.entry-closes-hours-before", 1) * 3_600_000L);
        if (System.currentTimeMillis() > closeMillis) return "The entry window has closed for " + t.id + " (§T4).";
        return null;
    }

    /** A player enters themselves (§T4). Fee escrows at entry on FEE formats. */
    public String enterPlayer(TournamentRec t, String format, Player player) {
        String err = entryWindowError(t);
        if (err != null) return err;
        if (!t.formats.contains(format)) return format + " is not on the card for " + t.id + ".";
        if (data.entrantOf(t.id, format, player.getUniqueId().toString()) != null) return "You are already entered in " + format + ".";
        var myFaction = factions.available() ? factions.factionOf(player.getUniqueId()) : null;
        UUID myFactionId = myFaction == null ? null : myFaction.id();
        boolean barred = myFactionId != null && t.barredFactions.contains(myFactionId.toString());
        boolean atWar = myFactionId != null && factions.available() && factions.atWarBetween(myFactionId, t.hostFaction);
        boolean invited = myFactionId != null && t.invitedFactions.contains(myFactionId.toString());
        var admission = EntryMath.admission(false, t.deathmatch(format), barred, atWar, invited);
        if (admission == EntryMath.Admission.BARRED) return "Your faction is barred by the host (§T4).";
        if (admission == EntryMath.Admission.WAR_NEEDS_INVITATION)
            return "Your faction is at war with the host — war enemies are admitted only by the host's explicit invitation (R28).";
        EntrantRec e = new EntrantRec();
        e.id = "E" + (++data.entrantSeq);
        e.tournamentId = t.id; e.format = format;
        e.personKey = player.getUniqueId().toString(); e.personName = player.getName();
        e.kind = "PLAYER"; e.faction = myFactionId;
        e.entryOrder = data.entrantSeq;
        int entered = (int) data.entrantsOf(t.id, format).stream()
                .filter(x -> x.status.equals("ENTERED")).count();
        e.status = EntryMath.entrantSlotOpen(entered, capFor(format)) ? "ENTERED" : "WAITLISTED";
        if (t.feeCharged(format)) {
            double fee = cfgD("tournaments.entry-fee", 25);
            if (!vault.available() || !vault.withdraw(player.getUniqueId(), fee)) {
                return "The entry fee is " + money(fee) + " and your purse cannot cover it (§T4).";
            }
            e.feePaid = fee; e.feeState = "ESCROWED";
        }
        data.entrants.add(e);
        save();
        return "Entered " + format + " in " + t.id + (e.status.equals("WAITLISTED") ? " — WAITLISTED (the format is full; entry order holds your place, §T4)" : "")
                + (e.feePaid > 0 ? " — fee " + money(e.feePaid) + " escrowed" : "") + ".";
    }

    /**
     * A faction enters a citizen CHAMPION (§T4): a named, persistent
     * citizen whose combat rating IS their place on the military
     * rank ladder. Citizens can never be entered in a deathmatch
     * card (R27 invariant — EntryMath, tested).
     */
    public String enterChampion(TournamentRec t, String format, FactionsHook.FactionInfo faction, String citizenRef) {
        String err = entryWindowError(t);
        if (err != null) return err;
        if (faction == null) return "Champions are entered by their faction (§T4).";
        if (!t.formats.contains(format)) return format + " is not on the card for " + t.id + ".";
        if (!npcs.available()) return "ArgutusNPCs is not present — there are no citizens to enter.";
        String citizenId = npcs.citizenExists(citizenRef) ? citizenRef : npcs.citizenIdByName(citizenRef);
        if (citizenId == null) return "No citizen named or numbered '" + citizenRef + "' (§T4).";
        // 1.0.5 (pre-deploy audit PD-03): the ownership gate that existed
        // NOWHERE — completion offered only the caller's citizens and both
        // legs' prompts promised "your faction's citizens", but entry
        // resolved the citizen globally, so any leader/officer could field
        // ANOTHER faction's citizen as their champion. The gate lives here,
        // in the one manager entry both legs call, on the citizen's faction
        // of citizenship (the hook's citizenFaction, previously callerless).
        if (!EntryMath.championBelongsTo(npcs.citizenFaction(citizenId), faction.id()))
            return "That citizen is not a citizen of " + faction.name()
                    + " — a faction enters only its OWN citizens as champions (§T4).";
        String name = npcs.citizenName(citizenId);
        String personKey = "npc:" + citizenId;
        if (data.entrantOf(t.id, format, personKey) != null) return name + " is already entered in " + format + ".";
        boolean barred = t.barredFactions.contains(faction.id().toString());
        boolean atWar = factions.available() && factions.atWarBetween(faction.id(), t.hostFaction);
        boolean invited = t.invitedFactions.contains(faction.id().toString());
        var admission = EntryMath.admission(true, t.deathmatch(format), barred, atWar, invited);
        if (admission == EntryMath.Admission.DEATHMATCH_CITIZEN_FORBIDDEN)
            return "REFUSED: a citizen champion can NEVER be entered in a deathmatch card (§T5 invariant, R27).";
        if (admission == EntryMath.Admission.BARRED) return "That faction is barred by the host (§T4).";
        if (admission == EntryMath.Admission.WAR_NEEDS_INVITATION)
            return "That faction is at war with the host — admission needs the host's explicit invitation (R28).";
        Set<String> champions = new HashSet<>();
        for (EntrantRec x : data.entrantsOf(t.id, null))
            if (x.citizen() && faction.id().equals(x.faction) && !x.status.equals("WITHDRAWN")) champions.add(x.personKey);
        if (!champions.contains(personKey)
                && !EntryMath.championSlotOpen(champions.size(), cfgI("tournaments.champions-per-faction", 2)))
            return "Your faction already fields " + champions.size() + " champions in " + t.id + " (cap " + cfgI("tournaments.champions-per-faction", 2) + ", §T4).";
        EntrantRec e = new EntrantRec();
        e.id = "E" + (++data.entrantSeq);
        e.tournamentId = t.id; e.format = format;
        e.personKey = personKey; e.personName = name == null ? citizenRef : name;
        e.kind = "CITIZEN"; e.faction = faction.id();
        e.entryOrder = data.entrantSeq;
        e.rating = npcs.championRating(citizenId);
        int entered = (int) data.entrantsOf(t.id, format).stream().filter(x -> x.status.equals("ENTERED")).count();
        e.status = EntryMath.entrantSlotOpen(entered, capFor(format)) ? "ENTERED" : "WAITLISTED";
        data.entrants.add(e);
        save();
        return "Champion entered: " + e.personName + " (" + faction.name() + ") in " + format + " — combat rating " + e.rating
                + " from the military rank ladder (§T4)" + (e.status.equals("WAITLISTED") ? " — WAITLISTED" : "") + ".";
    }

    /** Withdrawal (§T4): full fee refund before the draw; a FORFEIT after it. */
    public String withdraw(TournamentRec t, String format, String personKey) {
        EntrantRec e = data.entrantOf(t.id, format, personKey);
        if (e == null) return "No live entry for that person in " + format + ".";
        if (!e.status.equals("ENTERED") && !e.status.equals("WAITLISTED")) return "That entry is already settled (" + e.status + ").";
        boolean drawn = t.drawnFormats.contains(format);
        if (EntryMath.withdrawalRefundsFee(drawn)) {
            refundFee(e);
            e.status = "WITHDRAWN";
            promoteWaitlist(t, format);
            save();
            return "Withdrawn from " + format + " — fee refunded in full (§T4).";
        }
        e.status = "FORFEIT";
        e.feeState = e.feePaid > 0 ? "FORFEIT" : e.feeState;
        updateRenown(personKey, e.personName, r -> r.forfeits++);
        save();
        return "Withdrawn after the draw — that is a FORFEIT; the fee stays in the purse (§T4).";
    }

    private void refundFee(EntrantRec e) {
        if (e.feePaid > 0 && e.feeState.equals("ESCROWED")) {
            // Mark + PERSIST before the deposit (1.0.1, audit HIGH-5): the
            // fee reloads as REFUNDED after a crash, so it can never be
            // refunded twice.
            e.feeState = "REFUNDED";
            save();
            if (!e.citizen()) {
                boolean paid = false;
                try { paid = vault.deposit(UUID.fromString(e.personKey), e.feePaid); } catch (IllegalArgumentException ignored) {}
                if (!paid) queuePendingPayout("VAULT", e.personKey, e.feePaid,
                        "entry fee refund " + e.id + " (" + e.tournamentId + " " + e.format + ")");
            }
        }
    }

    private void promoteWaitlist(TournamentRec t, String format) {
        if (t.drawnFormats.contains(format)) return;
        int entered = (int) data.entrantsOf(t.id, format).stream().filter(x -> x.status.equals("ENTERED")).count();
        for (EntrantRec x : data.entrantsOf(t.id, format)) {
            if (entered >= capFor(format)) break;
            if (x.status.equals("WAITLISTED")) { x.status = "ENTERED"; entered++; }
        }
    }

    // ------------------------------------------------------------ §T6: brackets

    /** Draw one format's bracket: seeding by renown (§T6/§T8), byes to the top seeds, waitlist fees refunded. */
    public String drawBrackets(TournamentRec t, String format) {
        if (t.drawnFormats.contains(format)) return format + " is already drawn in " + t.id + ".";
        List<EntrantRec> entered = new ArrayList<>();
        for (EntrantRec e : data.entrantsOf(t.id, format)) {
            if (e.status.equals("ENTERED")) entered.add(e);
            else if (e.status.equals("WAITLISTED")) { refundFee(e); e.status = "WITHDRAWN"; }
        }
        if (entered.size() < 2 && !format.equals("grand-melee"))
            return "Not enough entrants to draw " + format + " (" + entered.size() + ").";
        if (format.equals("grand-melee")) {
            if (entered.size() < 2) return "Not enough entrants to draw grand-melee (" + entered.size() + ").";
            seedEntrants(t, format, entered);
            BoutRec b = newBout(t, format, 1, 0);
            for (EntrantRec e : entered) b.aMembers.add(e.personKey);
            b.aKey = "FIELD"; b.aName = "The Field (" + entered.size() + ")";
            grandMeleeEliminationOrder.put(b.id, new ArrayList<>());
            t.drawnFormats.add(format);
            if (t.state.equals("UPCOMING")) t.state = "READY";
            save();
            return "Grand Melee drawn in " + t.id + ": " + entered.size() + " fighters, one pit, last un-yielded wins (§T5).";
        }
        if (format.equals("team-melee")) return drawTeamBrackets(t, format, entered);
        seedEntrants(t, format, entered);
        createRound(t, format, 1, seededKeys(entered));
        t.drawnFormats.add(format);
        if (t.state.equals("UPCOMING")) t.state = "READY";
        save();
        return "Bracket drawn for " + format + " in " + t.id + ": " + entered.size() + " entrants, "
                + BracketMath.rounds(entered.size()) + " rounds, seeding published (§T6).";
    }

    private void seedEntrants(TournamentRec t, String format, List<EntrantRec> entered) {
        RenownData rd = renown();
        List<BracketMath.SeedInput> inputs = new ArrayList<>();
        for (EntrantRec e : entered) {
            RenownRec r = rd.of(e.personKey);
            inputs.add(new BracketMath.SeedInput(e.personKey, r == null ? -1 : r.points, e.entryOrder));
        }
        List<String> order = BracketMath.seedOrder(inputs);
        for (int i = 0; i < order.size(); i++) {
            EntrantRec e = data.entrantOf(t.id, format, order.get(i));
            if (e != null) e.seed = i + 1;
        }
        entered.sort((a, b) -> Integer.compare(a.seed, b.seed));
    }

    private List<String> seededKeys(List<EntrantRec> enteredSeeded) {
        List<String> out = new ArrayList<>();
        for (EntrantRec e : enteredSeeded) out.add(e.personKey);
        return out;
    }

    private String drawTeamBrackets(TournamentRec t, String format, List<EntrantRec> entered) {
        // Teams are faction units (§T5): group members by faction, bracket the factions.
        Map<String, List<EntrantRec>> teams = new LinkedHashMap<>();
        for (EntrantRec e : entered) teams.computeIfAbsent(String.valueOf(e.faction), k -> new ArrayList<>()).add(e);
        if (teams.size() < 2) return "Team melee needs at least two faction teams (§T5).";
        List<String> teamKeys = new ArrayList<>(teams.keySet());
        teamKeys.sort(String::compareTo);
        for (int i = 0; i < teamKeys.size(); i++)
            for (EntrantRec e : teams.get(teamKeys.get(i))) e.seed = i + 1;
        List<String[]> pairings = BracketMath.roundOnePairings(teamKeys);
        int idx = 0;
        for (String[] pair : pairings) {
            BoutRec b = newBout(t, format, 1, idx++);
            b.aKey = pair[0]; b.aName = teamName(pair[0], teams);
            for (EntrantRec e : teams.get(pair[0])) b.aMembers.add(e.personKey);
            if (pair[1] == null) {
                b.bKey = ""; b.bName = "BYE";
                b.state = "DONE"; b.howDecided = "BYE"; b.winnerKey = pair[0];
            } else {
                b.bKey = pair[1]; b.bName = teamName(pair[1], teams);
                for (EntrantRec e : teams.get(pair[1])) b.bMembers.add(e.personKey);
            }
        }
        t.drawnFormats.add(format);
        if (t.state.equals("UPCOMING")) t.state = "READY";
        save();
        return "Team bracket drawn in " + t.id + ": " + teams.size() + " faction teams (§T5).";
    }

    private String teamName(String factionKey, Map<String, List<EntrantRec>> teams) {
        if (factions.available()) {
            try { var f = factions.byId(UUID.fromString(factionKey)); if (f != null) return f.name(); } catch (IllegalArgumentException ignored) {}
        }
        return "Team " + factionKey;
    }

    private BoutRec newBout(TournamentRec t, String format, int round, int idx) {
        BoutRec b = new BoutRec();
        b.id = "B" + (++data.boutSeq);
        b.tournamentId = t.id; b.format = format; b.round = round; b.boutIndex = idx;
        data.bouts.add(b);
        return b;
    }

    /** Create a round of 1v1 bouts from an ordered winner/seed key list (fold pairing in round 1, sequential after). */
    private void createRound(TournamentRec t, String format, int round, List<String> keysInOrder) {
        List<String[]> pairings;
        if (round == 1) pairings = BracketMath.roundOnePairings(keysInOrder);
        else {
            pairings = new ArrayList<>();
            for (int i = 0; i < keysInOrder.size(); i += 2)
                pairings.add(new String[]{keysInOrder.get(i), i + 1 < keysInOrder.size() ? keysInOrder.get(i + 1) : null});
        }
        int idx = 0;
        for (String[] pair : pairings) {
            BoutRec b = newBout(t, format, round, idx++);
            EntrantRec a = data.entrantOf(t.id, format, pair[0]);
            b.aKey = pair[0]; b.aName = a == null ? pair[0] : a.personName;
            if (pair[1] == null) {
                b.bKey = ""; b.bName = "BYE";
                b.state = "DONE"; b.howDecided = "BYE"; b.winnerKey = pair[0];
            } else {
                EntrantRec bb = data.entrantOf(t.id, format, pair[1]);
                b.bKey = pair[1]; b.bName = bb == null ? pair[1] : bb.personName;
            }
        }
    }

    // ------------------------------------------------------------ §T5: bouts

    /** The next PENDING bout of a tournament, in card order (formats as the host listed them, then round/index). */
    public BoutRec nextBout(TournamentRec t) {
        for (String format : t.formats)
            for (BoutRec b : data.boutsOf(t.id, format))
                if (b.state.equals("PENDING")) return b;
        return null;
    }

    public BoutRec liveBoutOf(String personKey) {
        for (TournamentRec t : data.active())
            for (BoutRec b : data.boutsOf(t.id, null))
                if (b.state.equals("LIVE") && (b.aKey.equals(personKey) || b.bKey.equals(personKey)
                        || b.aMembers.contains(personKey) || b.bMembers.contains(personKey))) return b;
        return null;
    }

    /**
     * Start a bout (§T5): NPC-vs-NPC champion bouts resolve by sim
     * when either fighter is a citizen who is not standing in the
     * loaded pit (REAL_THEN_SIM — citizens are real entities when
     * present; a bout that must resolve off-stage resolves by
     * combat rating and is MARKED simmed). Player bouts go LIVE:
     * inventories escrow, effects clear, format kit issues.
     */
    public String startBout(BoutRec b) {
        TournamentRec t = data.tournamentById(b.tournamentId);
        if (t == null) return "Tournament gone.";
        if (!b.state.equals("PENDING")) return "Bout " + b.id + " is not pending.";
        if (b.format.equals("grand-melee")) {
            b.state = "LIVE"; b.startedAtMillis = System.currentTimeMillis();
            t.state = "IN_PROGRESS"; t.firstBoutFought = true;
            for (String key : b.aMembers) prepareFighter(t, b, key);
            save();
            return "Grand Melee LIVE in " + t.id + " — " + b.aMembers.size() + " fighters in the pit (§T5).";
        }
        boolean anyCitizen = isCitizenKey(b.aKey) || isCitizenKey(b.bKey) || isTeamKey(b.aKey) || isTeamKey(b.bKey);
        // Citizen-vs-citizen (or team) bouts with no online player in the pit resolve by sim.
        boolean anyPlayerInPit = playerOnline(b.aKey) || playerOnline(b.bKey)
                || b.aMembers.stream().anyMatch(this::playerOnline) || b.bMembers.stream().anyMatch(this::playerOnline);
        if (anyCitizen && !anyPlayerInPit) {
            int ra = ratingOf(t, b.format, b.aKey, b.aMembers);
            int rb = ratingOf(t, b.format, b.bKey, b.bMembers);
            boolean aWins = SimMath.aWins(ra, rb, cfgI("tournaments.sim-rating-gap-floor", 3), random);
            b.simmed = true;
            return resolveBout(b, aWins ? b.aKey : b.bKey, "SIMMED");
        }
        b.state = "LIVE"; b.startedAtMillis = System.currentTimeMillis();
        t.state = "IN_PROGRESS"; t.firstBoutFought = true;
        Set<String> fighters = new HashSet<>();
        fighters.add(b.aKey); fighters.add(b.bKey);
        fighters.addAll(b.aMembers); fighters.addAll(b.bMembers);
        for (String key : fighters) prepareFighter(t, b, key);
        if (b.format.equals("team-melee")) {
            aliveA.put(b.id, new HashSet<>(b.aMembers));
            aliveB.put(b.id, new HashSet<>(b.bMembers));
        }
        save();
        return "Bout LIVE: " + b.aName + " vs " + b.bName + " (" + b.format + ", " + t.id + ")"
                + (t.deathmatch(b.format) ? " — DEATHMATCH: this card fights to actual death (R27)" : " — to the yield at "
                + (int) (cfgD("tournaments.yield-health-fraction", 0.20) * 100) + "% health (§T5)") + ".";
    }

    private boolean isCitizenKey(String key) { return key != null && key.startsWith("npc:"); }
    private boolean isTeamKey(String key) {
        if (key == null || key.startsWith("npc:")) return false;
        try { UUID.fromString(key); return data.entrants.stream().anyMatch(e -> key.equals(String.valueOf(e.faction))); }
        catch (IllegalArgumentException e) { return false; }
    }
    private boolean playerOnline(String key) {
        if (key == null || key.startsWith("npc:")) return false;
        try { return Bukkit.getPlayer(UUID.fromString(key)) != null; } catch (IllegalArgumentException e) { return false; }
    }

    private int ratingOf(TournamentRec t, String format, String key, List<String> members) {
        EntrantRec e = data.entrantOf(t.id, format, key);
        if (e != null) return e.rating;
        int best = 0;
        for (String m : members) {
            EntrantRec me = data.entrantOf(t.id, format, m);
            if (me != null) best = Math.max(best, me.rating);
        }
        return best;
    }

    /** Kit law (§T5): escrow the fighter's inventory, clear effects, full food, issue the format kit in HOST mode. */
    private void prepareFighter(TournamentRec t, BoutRec b, String personKey) {
        if (personKey == null || personKey.startsWith("npc:")) return;
        UUID uuid;
        try { uuid = UUID.fromString(personKey); } catch (IllegalArgumentException e) { return; }
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return;
        storedInventories.put(uuid, p.getInventory().getContents());
        storedArmor.put(uuid, p.getInventory().getArmorContents());
        p.getInventory().clear();
        for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
        p.setFoodLevel(20); p.setSaturation(20f);
        if ("HOST".equalsIgnoreCase(t.kitMode)) {
            switch (b.format) {
                case "archery", "archery-duel" -> {
                    p.getInventory().addItem(new ItemStack(Material.BOW));
                    p.getInventory().addItem(new ItemStack(Material.ARROW, 64));
                    p.getInventory().setArmorContents(new ItemStack[]{new ItemStack(Material.LEATHER_BOOTS),
                            new ItemStack(Material.LEATHER_LEGGINGS), new ItemStack(Material.LEATHER_CHESTPLATE), new ItemStack(Material.LEATHER_HELMET)});
                }
                default -> {
                    p.getInventory().addItem(new ItemStack(Material.IRON_SWORD));
                    p.getInventory().setArmorContents(new ItemStack[]{new ItemStack(Material.IRON_BOOTS),
                            new ItemStack(Material.IRON_LEGGINGS), new ItemStack(Material.IRON_CHESTPLATE), new ItemStack(Material.IRON_HELMET)});
                }
            }
        }
        Location gate = groundsLocation(t);
        if (gate != null) p.teleport(gate);
    }

    /** Bout end: the escrowed inventory returns whole, win or lose (§T5 kit law). */
    public void restoreFighter(String personKey) {
        if (personKey == null || personKey.startsWith("npc:")) return;
        UUID uuid;
        try { uuid = UUID.fromString(personKey); } catch (IllegalArgumentException e) { return; }
        Player p = Bukkit.getPlayer(uuid);
        ItemStack[] contents = storedInventories.remove(uuid);
        ItemStack[] armor = storedArmor.remove(uuid);
        if (p == null) return;
        if (contents != null) { p.getInventory().clear(); p.getInventory().setContents(contents); }
        if (armor != null) p.getInventory().setArmorContents(armor);
        for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
    }

    public Location groundsLocation(TournamentRec t) {
        if (t == null || t.world == null || t.world.isBlank()) return null;
        World w = Bukkit.getWorld(t.world);
        return w == null ? null : new Location(w, t.groundsX, t.groundsY, t.groundsZ);
    }

    /**
     * Resolve a bout (§T5/§T6): record the result and how it was
     * decided, credit renown (a draw credits NEITHER fighter a win;
     * a BYE credits nothing), settle the bout's book pool, restore
     * fighters, then advance the bracket or complete the format.
     */
    public String resolveBout(BoutRec b, String winnerKey, String how) {
        TournamentRec t = data.tournamentById(b.tournamentId);
        if (t == null || b.state.equals("DONE")) return "Bout already settled.";
        b.state = "DONE"; b.winnerKey = winnerKey; b.howDecided = how; b.endedAtMillis = System.currentTimeMillis();
        b.loserKey = winnerKey.equals(b.aKey) ? b.bKey : b.aKey;
        boolean openKit = "OPEN".equalsIgnoreCase(t.kitMode);
        double mult = cfgD("tournaments.open-kit-renown-multiplier", 0.5);
        if (!how.equals("BYE")) {
            creditBoutRenown(t, b, openKit, mult);
            settlePool(b.poolKey(), winnerKey, t);
        }
        // Restore + elimination bookkeeping for 1v1 formats.
        if (!b.format.equals("team-melee") && !b.format.equals("grand-melee")) {
            restoreFighter(b.aKey); restoreFighter(b.bKey);
            EntrantRec loser = data.entrantOf(t.id, b.format, b.loserKey);
            if (loser != null && !how.equals("DRAW")) loser.status = "ELIMINATED";
            if (how.equals("FORFEIT")) {
                EntrantRec f = data.entrantOf(t.id, b.format, b.loserKey);
                if (f != null) { f.feeState = f.feePaid > 0 ? "FORFEIT" : f.feeState; }
            }
        }
        aliveA.remove(b.id); aliveB.remove(b.id);
        advanceOrComplete(t, b);
        save();
        return "Bout " + b.id + " decided (" + how + "): " + nameOf(t, b.format, winnerKey) + " advances.";
    }

    private void creditBoutRenown(TournamentRec t, BoutRec b, boolean openKit, double mult) {
        boolean draw = b.howDecided.equals("DRAW");
        for (String key : new String[]{b.aKey, b.bKey}) {
            if (key == null || key.isBlank() || isTeamKey(key)) continue;
            EntrantRec e = data.entrantOf(t.id, b.format, key);
            String nm = e == null ? key : e.personName;
            updateRenown(key, nm, r -> {
                r.boutsFought++;
                if (draw) { r.draws++; r.points += RenownMath.drawPoints(openKit, mult); }
                else if (key.equals(b.winnerKey)) { r.boutsWon++; r.points += RenownMath.applyKitMultiplier(RenownMath.boutWinPoints(), openKit, mult); }
            });
        }
    }

    private void advanceOrComplete(TournamentRec t, BoutRec b) {
        String format = b.format;
        if (format.equals("grand-melee")) return; // placements drive completion (grandMeleeEliminate)
        List<BoutRec> roundBouts = new ArrayList<>();
        for (BoutRec x : data.boutsOf(t.id, format)) if (x.round == b.round) roundBouts.add(x);
        if (roundBouts.stream().anyMatch(x -> !x.state.equals("DONE"))) return;
        List<String> winners = new ArrayList<>();
        roundBouts.sort((x, y) -> Integer.compare(x.boutIndex, y.boutIndex));
        for (BoutRec x : roundBouts) winners.add(x.winnerKey);
        if (winners.size() <= 1) { completeFormat(t, format, winners.isEmpty() ? "" : winners.get(0)); return; }
        if (format.equals("team-melee")) {
            // Next round of team bouts from the surviving factions.
            for (int i = 0; i < winners.size(); i += 2) {
                BoutRec nb = newBout(t, format, b.round + 1, i / 2);
                nb.aKey = winners.get(i);
                nb.aMembers.addAll(memberKeysOf(t, format, winners.get(i)));
                nb.aName = nameOf(t, format, winners.get(i));
                if (i + 1 < winners.size()) {
                    nb.bKey = winners.get(i + 1);
                    nb.bMembers.addAll(memberKeysOf(t, format, winners.get(i + 1)));
                    nb.bName = nameOf(t, format, winners.get(i + 1));
                } else { nb.bName = "BYE"; nb.state = "DONE"; nb.howDecided = "BYE"; nb.winnerKey = winners.get(i); }
            }
            // A BYE-created final still needs its completion pass.
            List<BoutRec> newRound = new ArrayList<>();
            for (BoutRec x : data.boutsOf(t.id, format)) if (x.round == b.round + 1) newRound.add(x);
            if (newRound.stream().allMatch(x -> x.state.equals("DONE")) && newRound.size() == 1)
                completeFormat(t, format, newRound.get(0).winnerKey);
            return;
        }
        createRound(t, format, b.round + 1, winners);
        List<BoutRec> newRound = new ArrayList<>();
        for (BoutRec x : data.boutsOf(t.id, format)) if (x.round == b.round + 1) newRound.add(x);
        if (newRound.size() == 1 && newRound.get(0).state.equals("DONE"))
            completeFormat(t, format, newRound.get(0).winnerKey);
    }

    private List<String> memberKeysOf(TournamentRec t, String format, String factionKey) {
        List<String> out = new ArrayList<>();
        for (EntrantRec e : data.entrantsOf(t.id, format))
            if (factionKey.equals(String.valueOf(e.faction)) && !e.status.equals("WITHDRAWN")) out.add(e.personKey);
        return out;
    }

    public String nameOf(TournamentRec t, String format, String key) {
        if (key == null || key.isBlank()) return "—";
        EntrantRec e = data.entrantOf(t.id, format, key);
        if (e != null) return e.personName;
        if (isTeamKey(key) && factions.available()) {
            try { var f = factions.byId(UUID.fromString(key)); if (f != null) return f.name(); } catch (IllegalArgumentException ignored) {}
        }
        return key;
    }

    /** A fighter yields / is eliminated from a team or grand-melee bout (§T5). Returns a status line. */
    public String fighterYielded(BoutRec b, String loserKey, String how) {
        TournamentRec t = data.tournamentById(b.tournamentId);
        if (t == null) return "Tournament gone.";
        if (b.format.equals("grand-melee")) return grandMeleeEliminate(b, loserKey, how);
        if (b.format.equals("team-melee")) {
            Set<String> side = aliveA.getOrDefault(b.id, new HashSet<>()).contains(loserKey) ? aliveA.get(b.id) : aliveB.get(b.id);
            if (side != null) side.remove(loserKey);
            restoreFighter(loserKey);
            Set<String> a = aliveA.getOrDefault(b.id, Set.of()), bb = aliveB.getOrDefault(b.id, Set.of());
            if (a.isEmpty() || bb.isEmpty()) {
                String winner = a.isEmpty() ? b.bKey : b.aKey;
                for (String k : a) restoreFighter(k);
                for (String k : bb) restoreFighter(k);
                return resolveBout(b, winner, how);
            }
            save();
            return nameOf(t, b.format, loserKey) + " yields — their team fights on (§T5).";
        }
        return resolveBout(b, loserKey.equals(b.aKey) ? b.bKey : b.aKey, how);
    }

    /** Grand Melee elimination (§T5): placement by elimination order; the last un-yielded fighter wins. */
    public String grandMeleeEliminate(BoutRec b, String loserKey, String how) {
        TournamentRec t = data.tournamentById(b.tournamentId);
        if (t == null) return "Tournament gone.";
        List<String> order = grandMeleeEliminationOrder.computeIfAbsent(b.id, k -> new ArrayList<>());
        if (order.contains(loserKey)) return "Already eliminated.";
        order.add(loserKey);
        restoreFighter(loserKey);
        int field = b.aMembers.size();
        int placement = field - order.size() + 1;
        EntrantRec e = data.entrantOf(t.id, b.format, loserKey);
        if (e != null) { e.placement = placement; e.status = "ELIMINATED"; }
        updateRenown(loserKey, e == null ? loserKey : e.personName, r -> {
            r.boutsFought++;
            r.points += RenownMath.applyKitMultiplier(RenownMath.placementPoints(placement, field),
                    "OPEN".equalsIgnoreCase(t.kitMode), cfgD("tournaments.open-kit-renown-multiplier", 0.5));
            r.placements.add(b.format + " #" + placement + " at " + t.groundsName);
        });
        if (order.size() >= field - 1) {
            String survivor = b.aMembers.stream().filter(k -> !order.contains(k)).findFirst().orElse("");
            Map<String, Integer> placements = BracketMath.grandMeleePlacements(order, survivor);
            EntrantRec w = data.entrantOf(t.id, b.format, survivor);
            if (w != null) { w.placement = 1; w.status = "CHAMPION"; }
            b.state = "DONE"; b.winnerKey = survivor; b.howDecided = "PLACEMENT"; b.endedAtMillis = System.currentTimeMillis();
            restoreFighter(survivor);
            completeFormat(t, b.format, survivor);
            save();
            return "Grand Melee decided: " + nameOf(t, b.format, survivor) + " is the last un-yielded (§T5). Placements: " + placements.size() + " recorded.";
        }
        save();
        return nameOf(t, b.format, loserKey) + " eliminated at #" + placement + " (§T5).";
    }

    // ------------------------------------------------------------ §T7/§T8: format completion, purse, titles

    /**
     * A format completes (§T7/§T8): placements are read off the
     * bracket, the purse splits exactly (remainder to the winner),
     * citizen champions split their winnings with their faction
     * (R29), the outright book settles, the winner takes the title
     * in the SHARED renown store (R32), the §T12 prize is presented,
     * and when every format is done the tournament concludes —
     * Crown triumphs append and the Annals take the entry (host,
     * grounds, formats, placements, purse totals, book handle,
     * deathmatch deaths by name).
     */
    public void completeFormat(TournamentRec t, String format, String winnerKey) {
        // Idempotency (1.0.1, audit CRIT-2): this format's purse has
        // already been paid — a repeat settle pays NOTHING again.
        if (SettlementMath.alreadySettled(t, format)) {
            plugin.getLogger().info("Format " + format + " in " + t.id + " is already settled (recorded purse "
                    + money(SettlementMath.recordedPurse(t, format, 0)) + ") — repeat settlement ignored (§T7).");
            return;
        }
        List<EntrantRec> field = data.entrantsOf(t.id, format);
        // Placements for bracket formats: champion, final loser (runner-up), semifinal losers.
        String runnerUp = "";
        List<String> semifinalists = new ArrayList<>();
        if (!format.equals("grand-melee")) {
            int maxRound = 0;
            for (BoutRec b : data.boutsOf(t.id, format)) maxRound = Math.max(maxRound, b.round);
            for (BoutRec b : data.boutsOf(t.id, format)) {
                if (b.state.equals("DONE") && b.round == maxRound && !b.howDecided.equals("BYE"))
                    runnerUp = b.winnerKey.equals(winnerKey) ? b.loserKey : "";
                if (b.state.equals("DONE") && b.round == maxRound - 1 && maxRound > 1 && !b.howDecided.equals("BYE")
                        && !b.loserKey.isBlank()) semifinalists.add(b.loserKey);
            }
            EntrantRec w = data.entrantOf(t.id, format, winnerKey);
            if (w != null && !format.equals("team-melee")) { w.placement = 1; w.status = "CHAMPION"; }
            EntrantRec ru = data.entrantOf(t.id, format, runnerUp);
            if (ru != null && !format.equals("team-melee")) ru.placement = 2;
            for (String s : semifinalists) {
                EntrantRec se = data.entrantOf(t.id, format, s);
                if (se != null && se.placement == 0) se.placement = 3;
            }
        }
        // Purse: seed + escrowed/forfeited fees + artifact premium (§T7) —
        // computed ONCE from the actual escrow and RECORDED, and the format
        // marked settled, before any coin moves (1.0.1, audit CRIT-2/HIGH-5):
        // the save() below persists the marker first, so a crash anywhere
        // in the payout can never pay this format twice on reload.
        double fees = 0;
        for (EntrantRec e : field)
            if (e.feeState.equals("ESCROWED") || e.feeState.equals("FORFEIT")) { fees += e.feePaid; e.feeState = "SETTLED"; }
        double purse = SettlementMath.beginSettlement(t, format,
                PurseMath.purseTotal(t.seedPerFormat, fees, t.prizeEnabled(format) ? t.artifactPremiumPerFormat : 0));
        save();
        double[] split = format.equals("grand-melee")
                ? PurseMath.grandMeleeSplit(purse, purseSplit(), (int) field.stream().filter(e -> e.placement > 0).count())
                : PurseMath.split(purse, purseSplit(), !runnerUp.isBlank(), semifinalists.size());
        if (format.equals("team-melee")) {
            payFaction(winnerKey, split[0], t, format, "team winnings");
            if (!runnerUp.isBlank()) payFaction(runnerUp, split[1], t, format, "runner-up share");
        } else if (format.equals("grand-melee")) {
            for (EntrantRec e : field) {
                if (e.placement == 1) payPerson(t, format, e, split[0]);
                else if (e.placement == 2) payPerson(t, format, e, split[1]);
                else if (e.placement == 3) payPerson(t, format, e, split[2]);
            }
        } else {
            EntrantRec w = data.entrantOf(t.id, format, winnerKey);
            if (w != null) payPerson(t, format, w, split[0]);
            EntrantRec ru = data.entrantOf(t.id, format, runnerUp);
            if (ru != null) payPerson(t, format, ru, split[1]);
            double each = PurseMath.semifinalistEach(split[2], semifinalists.size());
            for (String s : semifinalists) {
                EntrantRec se = data.entrantOf(t.id, format, s);
                if (se != null) payPerson(t, format, se, each);
            }
        }
        // Outright book pool settles on the champion (§T9).
        settlePool(t.id + "|" + format + "|outright", winnerKey, t);
        // Title + placement renown in the shared store (R32).
        if (!format.equals("team-melee")) {
            String title = RenownMath.titleFor(format, t.groundsName);
            try { renownStore.stripTitle(title); } catch (Exception ignored) {}
            int fieldSize = (int) field.stream().filter(e -> !e.status.equals("WITHDRAWN")).count();
            updateRenown(winnerKey, nameOf(t, format, winnerKey), r -> {
                r.titles.add(title); r.titlesWon++;
                r.points += RenownMath.applyKitMultiplier(RenownMath.placementPoints(1, fieldSize),
                        "OPEN".equalsIgnoreCase(t.kitMode), cfgD("tournaments.open-kit-renown-multiplier", 0.5));
                r.placements.add(format + " #1 at " + t.groundsName + " (" + LocalDate.ofEpochDay(t.eventDay) + ")");
                r.lastGrounds = t.groundsName;
                int wins = r.boutsWon;
                String ep = RenownMath.epithet(RenownMath.epithetTier(wins), format, t.groundsName);
                if (!ep.isBlank()) r.epithet = ep;
            });
        }
        // §T12: the champion's prize — interim fallback: a named mundane blade (Artifacts not yet shipped).
        if (t.prizeEnabled(format) && !format.equals("team-melee")) presentPrize(t, format, winnerKey);
        plugin.getLogger().info("Format complete in " + t.id + ": " + format + " won by " + nameOf(t, format, winnerKey)
                + " — purse " + money(purse) + " split " + money(split[0]) + "/" + money(split[1]) + "/" + money(split[2]) + ".");
        // Tournament conclusion when every drawn format has a champion.
        boolean allDone = true;
        for (String f : t.formats) {
            if (!t.drawnFormats.contains(f)) { allDone = false; break; }
            boolean formatDone = data.boutsOf(t.id, f).stream().noneMatch(b -> b.state.equals("PENDING") || b.state.equals("LIVE"))
                    && data.boutsOf(t.id, f).stream().anyMatch(b -> b.state.equals("DONE"));
            if (!formatDone) { allDone = false; break; }
        }
        if (allDone && !t.state.equals("COMPLETED")) concludeTournament(t);
        save();
    }

    private void concludeTournament(TournamentRec t) {
        t.state = "COMPLETED";
        // Crown triumphs (§T8): host staged it; winner's faction won it. Ledger appends only — no score path (Crown §C4).
        crown.triumph(t.hostFaction.toString(), "TRIUMPH", "Hosted tournament " + t.id + " at " + t.groundsName);
        for (String f : t.formats) {
            for (EntrantRec e : data.entrantsOf(t.id, f))
                if (e.placement == 1 && e.faction != null)
                    crown.triumph(e.faction.toString(), "TRIUMPH", "Champion of " + f + " at tournament " + t.id);
        }
        // The Annals take the conclusion entry (§T8) — never the call, never the bridge (R31).
        StringBuilder sb = new StringBuilder();
        sb.append("Tournament ").append(t.id).append(" concluded at ").append(t.groundsName)
          .append(" — host ").append(t.hostName).append(", date ").append(LocalDate.ofEpochDay(t.eventDay))
          .append(", formats ").append(String.join(", ", t.formats))
          .append(", book handle ").append(money(t.bookHandle)).append(". Placements:");
        for (String f : t.formats) {
            List<EntrantRec> placed = new ArrayList<>();
            for (EntrantRec e : data.entrantsOf(t.id, f)) if (e.placement > 0) placed.add(e);
            placed.sort((a, b) -> Integer.compare(a.placement, b.placement));
            for (EntrantRec e : placed) sb.append(" ").append(f).append(" #").append(e.placement).append(" ").append(e.personName).append(";");
        }
        for (BoutRec b : data.boutsOf(t.id, null))
            if (b.howDecided.equals("DEATH"))
                sb.append(" Deathmatch death: ").append(b.loserKey.equals(b.aKey) ? b.aName : b.bName).append(" in ").append(b.format).append(".");
        core.annals("TOURNAMENT", sb.toString());
    }

    /** Pay an individual winner (§T7): players by Vault; citizen champions split R29 — personal share + faction remainder. */
    private void payPerson(TournamentRec t, String format, EntrantRec e, double amount) {
        if (amount <= 0) return;
        if (e.citizen()) {
            double[] parts = PurseMath.championSplit(amount, cfgD("tournaments.champion-personal-share", 0.25));
            if (e.faction != null && parts[1] > 0) {
                boolean deposited = factions.available() && factions.treasuryDeposit(e.faction, parts[1]);
                if (!deposited) queuePendingPayout("TREASURY", e.faction.toString(), parts[1],
                        "champion faction share " + t.id + " " + format + " (" + e.personName + ")");
            }
            // LOW-10 (1.0.2): the champion's personal share has NO real
            // rail — ArgutusNPCs' published API (manager(), citizen
            // counts; re-checked 2026-11-28) exposes no purse credit,
            // and the citizen purse lives on NPCs-internal records.
            // So the books must NOT claim it was credited: the share is
            // recorded UNPAID / PENDING a NPCs purse API, never as paid.
            data.bookLedger.add("CHAMPION-PERSONAL-UNPAID " + t.id + " " + e.personName + " +" + money(parts[0])
                    + " PENDING — no NPCs purse API exists, share NOT credited (§T7/R29; faction share "
                    + money(parts[1]) + " paid separately)");
            plugin.getLogger().warning("Champion personal share UNPAID (pending a NPCs purse API — no rail exists, NOT credited): "
                    + e.personName + " +" + money(parts[0]) + " in " + t.id + " " + format);
        } else {
            boolean paid = false;
            try { paid = vault.deposit(UUID.fromString(e.personKey), amount); } catch (IllegalArgumentException ignored) {}
            if (!paid) queuePendingPayout("VAULT", e.personKey, amount,
                    "purse winnings " + t.id + " " + format + " (" + e.personName + ")");
        }
    }

    private void payFaction(String factionKey, double amount, TournamentRec t, String format, String what) {
        if (amount <= 0) return;
        boolean paid = false;
        if (factions.available()) {
            try { paid = factions.treasuryDeposit(UUID.fromString(factionKey), amount); } catch (IllegalArgumentException ignored) {}
        }
        if (!paid) queuePendingPayout("TREASURY", factionKey, amount, what + " " + t.id + " " + format);
    }

    /** §T12 prize presentation at the podium: a named mundane blade until ArgutusArtifacts ships. */
    private void presentPrize(TournamentRec t, String format, String winnerKey) {
        String bladeName = "Blade of " + t.groundsName;
        String inscription = bladeName + ", won by " + nameOf(t, format, winnerKey) + " at " + t.groundsName
                + ", " + LocalDate.ofEpochDay(t.eventDay) + " (" + format + ")";
        Player p = null;
        if (!winnerKey.startsWith("npc:")) {
            try { p = Bukkit.getPlayer(UUID.fromString(winnerKey)); } catch (IllegalArgumentException ignored) {}
        }
        if (p != null) {
            ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
            ItemMeta meta = sword.getItemMeta();
            if (meta != null) {
                meta.setDisplayName("§6" + bladeName);
                meta.setLore(List.of("§7" + inscription, "§8Interim prize — a named mundane blade until ArgutusArtifacts ships (§T12)."));
                sword.setItemMeta(meta);
            }
            p.getInventory().addItem(sword);
            p.sendMessage("§6[Tournaments] At the podium you are presented with " + bladeName + " (§T12).");
        } else {
            data.pendingPrizes.put(winnerKey, inscription);
        }
    }

    /** Deliver a pending §T12 prize when its winner logs in. */
    public void deliverPendingPrize(Player p) {
        String inscription = data.pendingPrizes.remove(p.getUniqueId().toString());
        if (inscription == null) return;
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6Champion's Blade");
            meta.setLore(List.of("§7" + inscription, "§8Interim prize — a named mundane blade until ArgutusArtifacts ships (§T12)."));
            sword.setItemMeta(meta);
        }
        p.getInventory().addItem(sword);
        p.sendMessage("§6[Tournaments] Your champion's prize is presented: " + inscription);
        save();
    }

    // ------------------------------------------------------------ §T9: the book

    /** The GamblingGate verdict for a tournament's book (§T9): law code x faith stance, nothing else. */
    public GamblingGate.Verdict bookVerdict(TournamentRec t) {
        Boolean law = justice.gamblingEnabled(t.hostFaction);
        boolean faithForbids = faith.available() && faith.gamblingForbidden(t.hostFaction);
        String gov = factions.available() ? factions.governmentId(t.hostFaction) : "";
        String mode = cfgS("tournaments.faith-gate", "");
        if (mode == null || mode.isBlank()) mode = GamblingGate.defaultMode(gov);
        return GamblingGate.verdict(law, faithForbids, gov, mode);
    }

    /**
     * Place a pari-mutuel stake (§T9). scope "bout" backs a fighter
     * in a specific pending bout; scope "format" is the outright
     * pool (pick the champion). Stakes escrow at placement; the
     * ledger line is PUBLIC the moment the stake lands.
     */
    public String placeBet(Player bettor, TournamentRec t, String scope, String boutIdOrFormat, String targetKey, double amount) {
        var verdict = bookVerdict(t);
        if (!GamblingGate.bookOpen(verdict)) return GamblingGate.reason(verdict);
        if (amount <= 0) return "A stake must be a positive amount.";
        String poolKey; String targetName;
        if (scope.equalsIgnoreCase("bout")) {
            BoutRec b = data.boutById(boutIdOrFormat);
            if (b == null || !b.tournamentId.equals(t.id)) return "No such bout in " + t.id + ".";
            // 1.0.6 (full-audit FA-T3): the execution gate behind the
            // GUI Book's filter — a bout with no second fighter (the
            // grand-melee FIELD card) has NO bout pool: eliminations
            // never settle one, so a stake there could only ever be
            // refunded on cancellation. Refused here, in the manager,
            // so no leg can escrow into an unsettleable pool.
            if (!com.argutus.tournaments.logic.BookMath.boutPoolBettable(b.state, b.bKey))
                return b.bKey == null || b.bKey.isBlank()
                        ? "That bout has no two-fighter pool — grand melee stakes ride the outright pool; bet the format (§T9)."
                        : "That bout is no longer open for stakes.";
            if (!targetKey.equals(b.aKey) && !targetKey.equals(b.bKey)) return "You can only back one of the bout's fighters.";
            poolKey = b.poolKey();
            targetName = targetKey.equals(b.aKey) ? b.aName : b.bName;
        } else {
            String format = boutIdOrFormat.toLowerCase(Locale.ROOT);
            if (!t.formats.contains(format)) return format + " is not on the card.";
            EntrantRec e = data.entrantOf(t.id, format, targetKey);
            if (e == null && !isTeamKey(targetKey)) return "That entrant is not in " + format + ".";
            poolKey = t.id + "|" + format + "|outright";
            targetName = nameOf(t, format, targetKey);
        }
        if (!vault.available() || !vault.withdraw(bettor.getUniqueId(), amount))
            return "Your purse cannot cover a stake of " + money(amount) + ".";
        StakeRec s = new StakeRec();
        s.id = "S" + (++data.stakeSeq);
        s.poolKey = poolKey; s.tournamentId = t.id;
        s.bettorKey = bettor.getUniqueId().toString(); s.bettorName = bettor.getName();
        s.targetKey = targetKey; s.targetName = targetName; s.amount = amount;
        data.stakes.add(s);
        t.bookHandle += amount;
        data.bookLedger.add("STAKE " + s.id + " " + s.bettorName + " " + money(amount) + " on " + targetName + " [" + poolKey + "]");
        save();
        return "Stake placed: " + money(amount) + " on " + targetName + " — escrowed in the pool, on the public ledger (§T9)."
                + (verdict == GamblingGate.Verdict.OPEN_WITH_WARNING ? " " + GamblingGate.reason(verdict) : "");
    }

    /** Settle one pool on a winning target (§T9): cut burned (system book) or kept (licensed company book, R30). */
    public void settlePool(String poolKey, String winningTargetKey, TournamentRec t) {
        List<StakeRec> pool = new ArrayList<>();
        for (StakeRec s : data.stakesOfPool(poolKey)) if (s.state.equals("ESCROWED")) pool.add(s);
        if (pool.isEmpty()) return;
        Map<String, Double> all = new LinkedHashMap<>(), winning = new LinkedHashMap<>();
        Map<String, List<StakeRec>> byBettor = new HashMap<>();
        for (StakeRec s : pool) {
            all.merge(s.bettorKey, s.amount, Double::sum);
            byBettor.computeIfAbsent(s.bettorKey, k -> new ArrayList<>()).add(s);
            if (s.targetKey.equals(winningTargetKey)) winning.merge(s.bettorKey, s.amount, Double::sum);
        }
        var settlement = BookMath.settle(all, winning, cfgD("tournaments.book-house-cut", 0.10));
        // Mark + ledger + PERSIST before any money moves (1.0.1, audit
        // HIGH-5): stakes reload as PAID after a crash, so the deposits
        // below can never execute twice for the same pool.
        for (var e : settlement.payouts().entrySet()) {
            List<StakeRec> mine = byBettor.getOrDefault(e.getKey(), List.of());
            boolean first = true;
            for (StakeRec s : mine) {
                s.state = "PAID";
                s.payout = first ? e.getValue() : 0; // the bettor's total rides on their first stake record
                first = false;
            }
            data.bookLedger.add("SETTLE " + poolKey + " " + e.getKey() + " +" + money(e.getValue()));
        }
        for (StakeRec s : pool) if (s.state.equals("ESCROWED")) { s.state = "PAID"; s.payout = 0; }
        UUID licensedCompany = null;
        if (settlement.houseCut() > 0 && t != null && !"SYSTEM".equals(t.bookOperator)) {
            try { licensedCompany = UUID.fromString(t.bookOperator); } catch (IllegalArgumentException ignored) {}
            data.bookLedger.add(licensedCompany != null
                    ? "CUT " + poolKey + " " + money(settlement.houseCut()) + " kept by licensed company book " + t.bookOperator + " (R30)"
                    : "CUT " + poolKey + " " + money(settlement.houseCut()) + " BURNED (system book)");
        } else if (settlement.houseCut() > 0) {
            data.bookLedger.add("CUT " + poolKey + " " + money(settlement.houseCut()) + " BURNED (system book, §T9)");
        }
        save();
        // Money moves only now, against already-persisted PAID markers.
        // Every deposit result is CHECKED (1.0.2, audit MED-10): a failed
        // deposit is queued as a pending payout for retry — never
        // silently destroyed while the stakes read PAID.
        for (var e : settlement.payouts().entrySet()) {
            if (!e.getKey().startsWith("npc:")) {
                boolean paid = false;
                try { paid = vault.deposit(UUID.fromString(e.getKey()), e.getValue()); } catch (IllegalArgumentException ignored) {}
                if (!paid) queuePendingPayout("VAULT", e.getKey(), e.getValue(), "book settle " + poolKey);
            }
        }
        // Licensed company book: the company keeps its cut as a transfer (R30).
        if (licensedCompany != null && settlement.houseCut() > 0) {
            boolean paid = companies.available() && companies.treasuryDeposit(licensedCompany, settlement.houseCut());
            if (!paid) queuePendingPayout("COMPANY", licensedCompany.toString(), settlement.houseCut(),
                    "licensed book cut " + poolKey);
        }
    }

    /** Refund every escrowed stake in a tournament (cancellation, §T7/§T9). */
    private void refundAllStakes(TournamentRec t) {
        // Mark + ledger + PERSIST before any deposit (1.0.1, audit HIGH-5):
        // stakes reload as REFUNDED after a crash and are never paid twice.
        List<StakeRec> refunds = new ArrayList<>();
        for (StakeRec s : data.stakes)
            if (s.tournamentId.equals(t.id) && s.state.equals("ESCROWED")) {
                s.state = "REFUNDED"; s.payout = s.amount;
                data.bookLedger.add("REFUND " + s.id + " " + s.bettorName + " " + money(s.amount) + " (tournament cancelled)");
                refunds.add(s);
            }
        if (refunds.isEmpty()) return;
        save();
        for (StakeRec s : refunds)
            if (!s.citizen) {
                boolean paid = false;
                try { paid = vault.deposit(UUID.fromString(s.bettorKey), s.amount); } catch (IllegalArgumentException ignored) {}
                if (!paid) queuePendingPayout("VAULT", s.bettorKey, s.amount, "stake refund " + s.id + " (" + t.id + " cancelled)");
            }
    }

    // ------------------------------------------------------------ §T6/§T7: suspend, resume, cancel, admin

    /** Suspension is a pause, never a cancellation (§T6): state persists, purses stay escrowed. */
    public String suspend(TournamentRec t, String reason) {
        if (t.state.equals("COMPLETED") || t.state.equals("CANCELLED")) return t.id + " is already " + t.state + ".";
        t.state = "SUSPENDED";
        data.refereeFlags.add("SUSPEND " + t.id + " " + reason);
        save();
        return t.id + " suspended — remaining bouts resume on the host's word, purses stay escrowed (§T6).";
    }

    public String resume(TournamentRec t) {
        if (!t.state.equals("SUSPENDED")) return t.id + " is not suspended.";
        t.state = t.firstBoutFought ? "IN_PROGRESS" : (t.drawnFormats.isEmpty() ? "UPCOMING" : "READY");
        save();
        return t.id + " resumed (state: " + t.state + ").";
    }

    /**
     * Cancellation (§T7): the host's decision BEFORE the first bout
     * (or a §T10 evacuation) — seed returns to the host treasury,
     * fees return to entrants, book stakes return to bettors. After
     * the first bout a tournament cannot be cancelled, only
     * suspended or host-forfeited.
     */
    public String cancel(TournamentRec t, boolean adminVoid, String actorName) {
        if (t.state.equals("COMPLETED") || t.state.equals("CANCELLED")) return t.id + " is already " + t.state + ".";
        if (t.firstBoutFought && !adminVoid)
            return "The first bout has been fought — " + t.id + " cannot be cancelled, only suspended or forfeited by the host (§T7).";
        double seedBack = t.seedPerFormat * t.formats.size()
                + (t.prizeFormats.isEmpty() ? 0 : t.artifactPremiumPerFormat * t.prizeFormats.size());
        // State first, money second (1.0.1, audit HIGH-5): CANCELLED is
        // persisted BEFORE any coin moves, and each refund marks + saves
        // before its own deposit — a crash mid-cancel reloads a cancelled
        // tournament with REFUNDED markers, so nothing can be paid twice.
        t.state = "CANCELLED";
        for (EntrantRec e : data.entrantsOf(t.id, null)) {
            if (e.status.equals("ENTERED") || e.status.equals("WAITLISTED")) e.status = "WITHDRAWN";
        }
        save();
        for (EntrantRec e : data.entrantsOf(t.id, null)) refundFee(e);
        refundAllStakes(t);
        if (seedBack > 0) {
            boolean returned = factions.available() && factions.treasuryDeposit(t.hostFaction, seedBack);
            if (!returned) queuePendingPayout("TREASURY", t.hostFaction.toString(), seedBack,
                    "tournament seed return " + t.id + " (cancelled)");
        }
        String line = "Tournament " + t.id + (adminVoid ? " VOIDED by admin " + actorName : " cancelled by the host")
                + " — seed " + money(seedBack) + " returned, all fees and stakes refunded (§T7).";
        core.annals("TOURNAMENT", line);
        save();
        return line;
    }

    /** Host forfeit after the first bout (§T7): the seed stays in the purse and pays out on completed results. */
    public String hostForfeit(TournamentRec t) {
        if (!t.firstBoutFought) return cancel(t, false, "");
        t.state = "SUSPENDED";
        save();
        return t.id + " forfeited by the host — completed placements pay out on the escrowed purse; the rest stays escrowed pending resume (§T7). Use /tournament admin settle to pay completed placements.";
    }

    /** Admin settle (§T14): force-settle a suspended card's COMPLETED placements; unfinished formats stay escrowed. */
    public String adminSettle(TournamentRec t, String actorName) {
        retryPendingPayouts();
        List<String> settled = new ArrayList<>();
        List<String> alreadySettled = new ArrayList<>();
        for (String format : new ArrayList<>(t.drawnFormats)) {
            boolean formatDone = data.boutsOf(t.id, format).stream().noneMatch(b -> b.state.equals("PENDING") || b.state.equals("LIVE"))
                    && data.boutsOf(t.id, format).stream().anyMatch(b -> b.state.equals("DONE"));
            if (formatDone) {
                // Idempotency (1.0.1, audit CRIT-2): a format whose purse
                // already paid is reported, never re-paid.
                if (SettlementMath.alreadySettled(t, format)) { alreadySettled.add(format); continue; }
                BoutRec finalBout = null;
                for (BoutRec b : data.boutsOf(t.id, format))
                    if (b.state.equals("DONE") && (finalBout == null || b.round > finalBout.round)) finalBout = b;
                if (finalBout != null && !finalBout.winnerKey.isBlank()) {
                    completeFormat(t, format, finalBout.winnerKey);
                    settled.add(format);
                }
            }
        }
        core.annals("TOURNAMENT", "Admin " + actorName + " force-settled completed placements of " + t.id + ": "
                + (settled.isEmpty() ? "none" : String.join(", ", settled)) + " (§T14).");
        save();
        String already = alreadySettled.isEmpty() ? ""
                : " Already settled (purse paid once, not re-paid): " + String.join(", ", alreadySettled) + ".";
        if (settled.isEmpty() && alreadySettled.isEmpty())
            return "No completed formats to settle in " + t.id + " — the rest stays escrowed pending resume (§T7).";
        if (settled.isEmpty())
            return "Nothing new to settle in " + t.id + "." + already;
        return "Settled completed placements: " + String.join(", ", settled) + " (admin " + actorName + ", Annals-recorded, §T14)." + already;
    }

    // ------------------------------------------------------------ §T10: truce helpers (read by RefereeListener)

    /** The active tournament whose grounds region contains this location, inside its truce window, or null. */
    public TournamentRec groundsTournamentAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        double radius = cfgD("tournaments.grounds-radius", 48);
        long today = todayEpochDay();
        for (TournamentRec t : data.active()) {
            if (!t.world.equals(loc.getWorld().getName())) continue;
            long window = cfgI("tournaments.safe-conduct-days", 1);
            if (today < t.eventDay - window || today > t.eventDay + window) continue;
            double dx = loc.getX() - t.groundsX, dy = loc.getY() - t.groundsY, dz = loc.getZ() - t.groundsZ;
            if (dx * dx + dy * dy + dz * dz <= radius * radius) return t;
        }
        return null;
    }

    public boolean isEntered(String tournamentId, String personKey) {
        for (EntrantRec e : data.entrantsOf(tournamentId, null))
            if (e.personKey.equals(personKey) && (e.status.equals("ENTERED") || e.status.equals("CHAMPION"))) return true;
        return false;
    }

    /** A referee flag is an EVIDENCE record, not a verdict (§T11) — retained and Justice-readable. */
    public void refereeFlag(String line) {
        data.refereeFlags.add(line);
        plugin.getLogger().info("[Referee flag] " + line);
        save();
    }

    /** §T10: harming an entrant under safe-conduct files a Justice offense in the victim's home jurisdiction. */
    public void fileSafeConductOffense(Player victim, Player attacker, TournamentRec t) {
        refereeFlag("SAFE-CONDUCT " + t.id + " " + attacker.getName() + " harmed entrant " + victim.getName()
                + " under the tournament truce (§T10)");
        if (factions.available() && justice.available()) {
            var vf = factions.factionOf(victim.getUniqueId());
            if (vf != null) justice.recordOffense(vf.id(), attacker.getUniqueId().toString(), attacker.getName(), "assault");
        }
    }

    // ------------------------------------------------------------ scheduler: 04:00 Detroit cycle + bout clocks

    public void startScheduler() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                ZoneId zone = ZoneId.of(cfgS("timezone", "America/Detroit"));
                LocalTime reset = LocalTime.parse(cfgS("daily-reset-time", "04:00"));
                var nowZ = java.time.ZonedDateTime.now(zone);
                String todayStr = LocalDate.now(zone).toString();
                if (!todayStr.equals(data.lastDailyDate) && !nowZ.toLocalTime().isBefore(reset)) {
                    // Watermark AFTER the work (1.0.2, audit MED-7): the
                    // day is stamped done only when the cycle body has
                    // completed; an exception is logged and the day
                    // stays un-stamped, so the cycle retries next tick
                    // instead of being silently skipped forever.
                    try {
                        runDailyCycle();
                        data.lastDailyDate = todayStr;
                        save();
                    } catch (Exception cycleError) {
                        plugin.getLogger().warning("Tournaments daily cycle FAILED for " + todayStr
                                + " — day NOT marked done, will retry: " + cycleError.getMessage());
                    }
                }
            } catch (Exception e) { plugin.getLogger().warning("Tournaments daily check failed: " + e.getMessage()); }
            try { processBoutClocks(); } catch (Exception e) { plugin.getLogger().warning("Bout clock check failed: " + e.getMessage()); }
        }, 1200L, 1200L);
    }

    /** The daily cycle (§T13): the ONLY scheduled processing — event-day bracket draws. No tournament called = zero work. */
    public void runDailyCycle() {
        retryPendingPayouts();
        long today = todayEpochDay();
        for (TournamentRec t : data.active()) {
            if (t.eventDay <= today && t.state.equals("UPCOMING")) {
                for (String format : new ArrayList<>(t.formats)) drawBrackets(t, format);
                plugin.getLogger().info("Event day: " + t.id + " brackets drawn at " + t.groundsName + ".");
            }
            // §T10 evacuation: a host that lost its grounds claim mid-window suspends the event.
            if ((t.state.equals("READY") || t.state.equals("IN_PROGRESS")) && factions.available()) {
                var host = factions.byId(t.hostFaction);
                if (host != null && !t.groundsId.isBlank() && !host.claims().isEmpty()) {
                    // Occupation state is Crown's read; the grounds claim key, when recorded as a
                    // claim key in groundsId, must still be among the host's claims.
                    if (t.groundsId.contains(":") && !host.claims().contains(t.groundsId))
                        suspend(t, "grounds claim lost (§T10 evacuation)");
                }
            }
        }
        save();
    }

    /** Bout clocks (§T5): expiry decides by health fraction; exact tie is a draw and the higher seed advances. */
    private void processBoutClocks() {
        long now = System.currentTimeMillis();
        long boutMillis = (long) cfgI("tournaments.bout-seconds", 180) * 1000L;
        long disconnectMillis = (long) cfgI("tournaments.disconnect-grace-seconds", 60) * 1000L;
        for (TournamentRec t : data.active()) {
            for (BoutRec b : data.boutsOf(t.id, null)) {
                if (!b.state.equals("LIVE")) continue;
                // Disconnect forfeits.
                for (String key : new String[]{b.aKey, b.bKey}) {
                    if (key == null || key.isBlank() || key.startsWith("npc:")) continue;
                    UUID uuid;
                    try { uuid = UUID.fromString(key); } catch (IllegalArgumentException e) { continue; }
                    if (Bukkit.getPlayer(uuid) == null) {
                        long gone = disconnectedAt.getOrDefault(uuid, now);
                        disconnectedAt.putIfAbsent(uuid, now);
                        if (now - gone > disconnectMillis && BracketMath.disconnectForfeit((now - gone) / 1000.0, cfgI("tournaments.disconnect-grace-seconds", 60))) {
                            disconnectedAt.remove(uuid);
                            fighterYielded(b, key, "FORFEIT");
                            refereeFlag("FORFEIT " + b.id + " " + nameOf(t, b.format, key) + " disconnected beyond grace (§T5)");
                        }
                    } else disconnectedAt.remove(uuid);
                }
                if (!b.state.equals("LIVE")) continue;
                if (now - b.startedAtMillis <= boutMillis) continue;
                if (b.format.equals("team-melee") || b.format.equals("grand-melee")) continue; // last-standing formats end by yield
                double fa = healthFraction(b.aKey), fb = healthFraction(b.bKey);
                String winner = BracketMath.decisionWinner(b.aKey, fa, b.bKey, fb);
                if (winner.isBlank()) {
                    EntrantRec a = data.entrantOf(t.id, b.format, b.aKey);
                    EntrantRec bb = data.entrantOf(t.id, b.format, b.bKey);
                    winner = BracketMath.drawAdvances(b.aKey, a == null ? 99 : a.seed, b.bKey, bb == null ? 99 : bb.seed);
                    resolveBout(b, winner, "DRAW");
                } else {
                    resolveBout(b, winner, "DECISION");
                }
            }
        }
    }

    private double healthFraction(String personKey) {
        if (personKey == null || personKey.startsWith("npc:")) return 1.0; // citizens off-pit read whole; their bouts sim instead
        try {
            Player p = Bukkit.getPlayer(UUID.fromString(personKey));
            if (p == null) return 0;
            var attr = p.getAttribute(maxHealthAttribute());
            double max = attr == null ? 20 : attr.getValue();
            return max <= 0 ? 0 : p.getHealth() / max;
        } catch (IllegalArgumentException e) { return 1.0; }
    }

    /** Cross-version max-health attribute: 1.21.1 names it GENERIC_MAX_HEALTH, Paper 26.3 MAX_HEALTH. */
    static org.bukkit.attribute.Attribute maxHealthAttribute() {
        try { return (org.bukkit.attribute.Attribute) org.bukkit.attribute.Attribute.class.getField("GENERIC_MAX_HEALTH").get(null); }
        catch (ReflectiveOperationException e) {
            try { return (org.bukkit.attribute.Attribute) org.bukkit.attribute.Attribute.class.getField("MAX_HEALTH").get(null); }
            catch (ReflectiveOperationException e2) { return null; }
        }
    }

    public void noteDisconnect(UUID uuid) { disconnectedAt.put(uuid, System.currentTimeMillis()); }
    public void noteReconnect(UUID uuid) { disconnectedAt.remove(uuid); }

    public static String money(double v) { return String.format(Locale.US, "%.0f", v); }
}
