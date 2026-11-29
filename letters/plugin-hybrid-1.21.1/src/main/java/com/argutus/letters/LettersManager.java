package com.argutus.letters;

import com.argutus.letters.hook.CoreHook;
import com.argutus.letters.hook.CrownHook;
import com.argutus.letters.hook.FaithHook;
import com.argutus.letters.hook.FactionsHook;
import com.argutus.letters.hook.NpcsHook;
import com.argutus.letters.hook.VaultHook;
import com.argutus.letters.logic.LetterMath;
import com.argutus.letters.logic.LetterRules;
import com.argutus.letters.model.LetterRec;
import com.argutus.letters.model.SealRec;
import com.argutus.letters.store.LettersData;
import com.argutus.letters.store.LettersStore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ArgutusLetters' engine (SPEC §L1–§L14). Letters owns LETTERS,
 * COURIERS, SEALS and the FORMAL INSTRUMENTS that ride them — and
 * nothing else: war is Factions', legitimacy and exhaustion are
 * Crown's, doctrine is Faith's, evidence is Justice's, citizens and
 * transport are NPCs', the chronicle is Core's Annals. Every effect
 * enters through the owning plugin's own public path (§L1); this
 * class writes to NO other plugin's store.
 *
 * §L0 INVARIANT: nothing in this class touches Factions' instant
 * diplomacy. There is no hook, delay, tax or gate on the instant
 * path — Letters only ADDS the letter channel beside it, and
 * LetterRules.instantDeclarationProfile is its tested shape.
 *
 * Sending is ONE act (§L4): compose -> dispatch -> the courier
 * departs. Travel reconciles on a minute tick; arrivals, losses,
 * expiries (R63) and overdue notices settle on the 04:00
 * America/Detroit daily cycle. No feeding, no check-ins, no chores.
 */
public final class LettersManager {

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final CrownHook crown;
    private final FaithHook faith;
    private final NpcsHook npcs;
    private final CoreHook core;
    private final VaultHook vault;
    private LettersStore store;
    private LettersData data;
    private NamespacedKey letterKey;

    // Transient (never persisted): hostile-act log per war pair (§L7.4 —
    // LetterMath judges, Factions' war record is the cited source at
    // runtime; acts reported through the public API land here).
    // MED-9 (audit 2026-11-28): route legs, intercept resolution and
    // claimed-book state are NO LONGER kept here — they are persisted
    // in LettersData (data.routes / data.interceptResolved /
    // data.bookClaimed) so a restart can neither re-roll an intercept
    // nor issue a second copy of a claimed book.
    private final Map<String, List<LetterMath.HostileAct>> actLog = new HashMap<>();

    public LettersManager(JavaPlugin plugin, FactionsHook factions, CrownHook crown, FaithHook faith,
                          NpcsHook npcs, CoreHook core, VaultHook vault) {
        this.plugin = plugin; this.factions = factions; this.crown = crown; this.faith = faith;
        this.npcs = npcs; this.core = core; this.vault = vault;
    }

    public void enable() {
        store = new LettersStore(plugin.getDataFolder());
        data = store.load();
        letterKey = new NamespacedKey(plugin, "letter_id");
        startScheduler();
    }

    public void disable() { save(); }

    public void save() {
        if (store == null || data == null) return;
        try { store.save(data); }
        catch (Exception e) { plugin.getLogger().warning("Letters save failed: " + e.getMessage()); }
    }

    public LettersData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public FactionsHook factions() { return factions; }
    public CrownHook crown() { return crown; }
    public FaithHook faith() { return faith; }
    public NpcsHook npcs() { return npcs; }
    public CoreHook core() { return core; }
    public VaultHook vault() { return vault; }
    public NamespacedKey letterKey() { return letterKey; }

    public static long today() { return System.currentTimeMillis() / 86_400_000L; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble("letters." + path, def); }
    private int cfgI(String path, int def) { return plugin.getConfig().getInt("letters." + path, def); }

    private Map<String, Double> multipliers() {
        Map<String, Double> m = new HashMap<>();
        var sec = plugin.getConfig().getConfigurationSection("letters.leg-multipliers");
        if (sec != null) for (String k : sec.getKeys(false)) m.put(k, sec.getDouble(k));
        return m;
    }

    // ------------------------------------------------------------------
    // Books (§L2): the book is a real written book; the record is the law
    // ------------------------------------------------------------------

    public ItemStack makeBook(LetterRec rec) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        String title = rec.tier == 2 ? titleFor(rec.instrument) : "Letter";
        meta.setTitle(title + " " + rec.id);
        meta.setAuthor(rec.senderName.isEmpty() ? "Unknown" : rec.senderName);
        List<String> pages = new ArrayList<>();
        if (rec.tier == 2 && !rec.terms.isEmpty()) pages.add(rec.terms); // the terms block is not editable (§L2)
        if (!rec.bodyText.isEmpty()) pages.add(rec.bodyText);
        if (pages.isEmpty()) pages.add("(blank)");
        meta.setPages(pages);
        List<String> lore = new ArrayList<>();
        lore.add("§7ArgutusLetters " + rec.id);
        if (!"NONE".equals(rec.sealState)) {
            lore.add("§7Sealed with the mark of " + (rec.sealMark.isEmpty() ? rec.senderName : rec.sealMark));
            if ("BROKEN".equals(rec.sealState)) lore.add("§cthe seal is broken");
            if ("FORGED".equals(rec.sealState)) lore.add("§cthe seal is not theirs");
        }
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(letterKey, PersistentDataType.STRING, rec.id);
        book.setItemMeta(meta);
        return book;
    }

    /** A book whose id matches no live record is just a book (§L2); copies are transcripts. */
    public String letterIdOf(ItemStack item) {
        if (item == null || item.getType() != Material.WRITTEN_BOOK || !item.hasItemMeta()) return "";
        String id = item.getItemMeta().getPersistentDataContainer().get(letterKey, PersistentDataType.STRING);
        return id == null ? "" : id;
    }

    private static String titleFor(String instrument) {
        return switch (instrument) {
            case "DECLARATION" -> "Declaration of War";
            case "ULTIMATUM" -> "Ultimatum";
            case "TREATY" -> "Treaty Offer";
            case "PEACE_OFFER" -> "Peace Offer";
            case "RANSOM" -> "Ransom Demand";
            case "ALLIANCE_RATIFICATION" -> "Alliance Ratification";
            default -> "Instrument of State";
        };
    }

    /** The formal-language terms block for a Tier 2 instrument (§L2: generated, not editable). */
    public static String termsBlock(LetterRec rec) {
        StringBuilder sb = new StringBuilder();
        sb.append(titleFor(rec.instrument)).append("\n\n");
        sb.append("From: ").append(rec.senderName).append("\n");
        sb.append("To: ").append(rec.recipientName).append("\n\n");
        switch (rec.instrument) {
            case "DECLARATION" -> sb.append("War is declared. The terms of this instrument are the war itself; ")
                    .append("its form is the warning. What follows is the sender's own word.");
            case "ULTIMATUM" -> sb.append("Demands are made, with a deadline that runs from delivery. ")
                    .append(rec.finalUltimatum ? "This ultimatum is FINAL: unmet at deadline, the war opens. " : "")
                    .append("Terms: ").append(rec.terms);
            case "TREATY" -> sb.append("Terms offered for ratification by countersign: ").append(rec.terms);
            case "PEACE_OFFER" -> sb.append("Terms offered to end the running war: ").append(rec.terms);
            case "RANSOM" -> sb.append("A ransom is demanded. Amount, prisoner and deadline: ").append(rec.terms);
            case "ALLIANCE_RATIFICATION" -> sb.append("The alliance is RATIFIED by this instrument on the countersign's ")
                    .append("delivery — an honored instrument, warned to the world in writing, at courier speed (R64).");
            default -> sb.append(rec.terms);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Seals (§L9)
    // ------------------------------------------------------------------

    /** The owner's registered mark, or the §L9.1 default (a faction's name / a player's name). */
    public String sealMarkFor(String ownerKey, String ownerName) {
        SealRec s = data.sealOf(ownerKey);
        return s != null && !s.mark.isEmpty() ? s.mark : ownerName;
    }

    public void registerSeal(String ownerKey, String mark, String emblem) {
        SealRec s = data.sealOf(ownerKey);
        if (s == null) { s = new SealRec(ownerKey, mark, emblem); data.seals.add(s); }
        else { s.mark = mark; s.emblem = emblem; }
        save();
    }

    /** §L9.2: opening a sealed letter through the flow breaks the seal — tamper EVIDENCE.
     *  The recipient opening their own delivered letter is not tampering. */
    public void breakSeal(LetterRec rec, String byWhom) {
        if (!"INTACT".equals(rec.sealState)) return;
        rec.sealState = "BROKEN";
        data.appendLedger("SEAL_BROKEN|" + rec.id + "|" + byWhom + "|" + System.currentTimeMillis());
        save();
    }

    // ------------------------------------------------------------------
    // Compose & dispatch (§L4, §L5)
    // ------------------------------------------------------------------

    public LetterRec createDraft(Player sender, int tier, String instrument, boolean finalUltimatum,
                                 String recipientKey, String recipientName, UUID recipientFaction,
                                 String terms, String bodyText) {
        LetterRec rec = new LetterRec();
        rec.id = "L" + (++data.letterSeq);
        rec.senderKey = sender.getUniqueId().toString();
        rec.senderName = sender.getName();
        FactionsHook.FactionInfo sf = factions.available() ? factions.factionOf(sender.getUniqueId()) : null;
        if (tier >= 1 && sf != null) {
            rec.senderFaction = sf.id();
            rec.senderKey = "faction:" + sf.id();
            rec.senderName = sf.name();
        }
        rec.tier = tier;
        rec.instrument = instrument == null ? "NONE" : instrument.toUpperCase(Locale.ROOT);
        rec.finalUltimatum = finalUltimatum && "ULTIMATUM".equals(rec.instrument);
        rec.recipientKey = recipientKey == null ? "" : recipientKey;
        rec.recipientName = recipientName == null ? "" : recipientName;
        rec.recipientFaction = recipientFaction;
        rec.terms = terms == null ? "" : terms;
        rec.bodyText = bodyText == null ? "" : bodyText;
        rec.state = "DRAFT";
        rec.createdMillis = System.currentTimeMillis();
        if (rec.isTier2()) rec.terms = termsBlock(rec);
        data.letters.add(rec);
        save();
        return rec;
    }

    /** Route estimate (§L6.1): seat to seat over one open-country leg when no NPCs
     *  transport chain is readable; the leg list is kept for the intercept danger read. */
    private List<LetterMath.Leg> routeFor(LetterRec rec, Player sender) {
        Location from = sender != null ? sender.getLocation() : null;
        Location to = null;
        if (rec.recipientFaction != null) {
            FactionsHook.FactionInfo rf = factions.byId(rec.recipientFaction);
            if (rf != null && !rf.homeWorld().isEmpty()) {
                World w = Bukkit.getWorld(rf.homeWorld());
                if (w != null) to = new Location(w, rf.homeX(), 64, rf.homeZ());
            }
            FactionsHook.FactionInfo sf = rec.senderFaction != null ? factions.byId(rec.senderFaction) : null;
            if (from == null && sf != null && !sf.homeWorld().isEmpty()) {
                World w = Bukkit.getWorld(sf.homeWorld());
                if (w != null) from = new Location(w, sf.homeX(), 64, sf.homeZ());
            }
        }
        if (to == null && rec.recipientKey != null && !rec.recipientKey.startsWith("faction:")) {
            try {
                Player rp = Bukkit.getPlayer(UUID.fromString(rec.recipientKey));
                if (rp != null) to = rp.getLocation();
            } catch (IllegalArgumentException ignored) {}
        }
        double dist = (from != null && to != null && from.getWorld() == to.getWorld()) ? from.distance(to) : 1000.0;
        rec.distanceBlocks = dist;
        rec.routeSummary = "OPEN";
        return List.of(new LetterMath.Leg(dist, LetterMath.Mode.OPEN));
    }

    /**
     * Dispatch (§L4): ONE act. The book leaves the sender's hands (or is
     * consumed from stock), the record goes IN_TRANSIT, the courier
     * departs, and the sender is told the estimate BAND — honest band,
     * nobody sees the die rolls.
     * Returns an error string, or "" on success (rec carries the window).
     */
    public String dispatch(Player sender, LetterRec rec, LetterMath.Channel channel, String carrierKey,
                           boolean sealed, double escortStrength) {
        if (rec == null || !"DRAFT".equals(rec.state)) return "That letter is not a dispatchable draft.";
        if (rec.decoy && rec.tier >= 2) return "A decoy can never carry a Tier 2 effect (§L8.4).";
        long now = System.currentTimeMillis();
        List<LetterMath.Leg> legs = routeFor(rec, sender);
        data.putRouteLegs(rec.id, legs);
        double rate = cfg("courier-blocks-per-day", 1200);
        if (channel == LetterMath.Channel.PLAYER_CARRIER) rate *= cfg("player-carrier-estimate-factor", 2.0);
        long ticks = LetterMath.travelTicks(legs, rate, multipliers());
        LetterMath.DeliveryWindow win = LetterMath.deliveryWindow(now, ticks, rec.tier,
                cfg("minimum-formal-delivery-hours", 1), cfg("overdue-margin", 1.5));
        rec.earliestMillis = win.earliestMillis();
        rec.expectedMillis = win.expectedMillis();
        rec.overdueMillis = win.overdueMillis();
        rec.dispatchMillis = now;
        rec.channel = channel.name();
        rec.carrierKey = carrierKey == null ? "" : carrierKey;
        rec.escortStrength = Math.max(0, Math.min(1, escortStrength));
        if (sealed) {
            String ownerKey = rec.senderFaction != null ? "faction:" + rec.senderFaction : rec.senderKey;
            rec.sealMark = sealMarkFor(ownerKey, rec.senderName);
            rec.sealState = "INTACT";
        }
        if (channel == LetterMath.Channel.CONTRACT_COURIER) {
            double fee = LetterMath.courierFee(rec.distanceBlocks, rec.tier, cfg("courier-fee-base", 10),
                    cfg("courier-fee-per-1000-blocks", 5), cfg("courier-fee-tier2-multiplier", 2.0));
            if (sender != null && !vault.charge(sender, fee))
                return "The board fee is " + fee + " — the escrow could not be taken (§L5.3).";
            if (fee > 0) data.appendLedger("FEE|" + rec.id + "|" + fee + "|" + now);
        }
        rec.state = "IN_TRANSIT";
        data.appendLedger("DISPATCH|" + rec.id + "|" + rec.channel + "|" + now);
        save();
        return "";
    }

    /** §L8.4 decoys: Tier 0 sealed look-alikes on other routes, capped per dispatch (R65). */
    public String dispatchDecoy(Player sender, LetterRec parent) {
        if (parent == null || !"IN_TRANSIT".equals(parent.state)) return "Decoys ride with a live dispatch.";
        int cap = cfgI("decoys-per-dispatch", 3);
        if (!LetterRules.decoyAllowed(data.decoysOf(parent.id), cap))
            return "The decoy cap is " + cap + " per dispatch (R65).";
        LetterRec d = createDraft(sender, 0, "NONE", false, parent.recipientKey, parent.recipientName,
                parent.recipientFaction, "", parent.bodyText);
        d.decoy = true;
        d.parentDispatch = parent.id;
        String err = dispatch(sender, d, LetterMath.Channel.CONTRACT_COURIER, "", true, 0);
        if (!err.isEmpty()) { data.letters.remove(d); save(); return err; }
        sender.getInventory().addItem(makeBook(d));
        return "";
    }

    // ------------------------------------------------------------------
    // Delivery (§L6.4) and Tier 2 effects (§L7, §L10)
    // ------------------------------------------------------------------

    /** Deposit targets: the recipient faction's post-desk chest, or a lone player's mailbox. */
    public boolean depositBook(LetterRec rec) {
        String locStr = null;
        if (rec.recipientFaction != null) locStr = data.deskChests.get(rec.recipientFaction.toString());
        if (locStr == null && rec.recipientKey != null && !rec.recipientKey.startsWith("faction:"))
            locStr = data.mailboxes.get(rec.recipientKey);
        Location loc = parseLoc(locStr);
        if (loc == null) return false;
        Block b = loc.getBlock();
        if (b.getState() instanceof Container c) {
            c.getInventory().addItem(makeBook(rec));
            data.bookClaimed.add(rec.id);
            return true;
        }
        return false;
    }

    /** The §L6.4 delivery act itself. Effects run from this hour (§L10). */
    public boolean deliver(LetterRec rec, boolean adminForced) {
        LetterRules.State from = stateOf(rec);
        if (!LetterRules.canTransition(from, LetterRules.State.DELIVERED)) return false;
        long now = System.currentTimeMillis();
        // §L6.3: the formal floor — a Tier 2 delivery inside the floor has not happened yet.
        if (rec.isTier2() && !adminForced && now < rec.earliestMillis) return false;
        rec.state = "DELIVERED";
        rec.deliveredMillis = now;
        rec.adminForced = adminForced;
        depositBook(rec);
        notifyRecipientOfficers(rec, "§e[Letters] A letter has ARRIVED: " + titleFor(rec.instrument)
                + " " + rec.id + " from " + rec.senderName
                + ("BROKEN".equals(rec.sealState) ? " — §cthe seal is broken" : "") + ".");
        data.appendLedger("DELIVERED|" + rec.id + "|" + now + (adminForced ? "|ADMIN" : ""));
        if (rec.isTier2() && !adminForced) onInstrumentDelivered(rec);
        if (rec.tier >= 1) rec.archived = true; // §L3: Tier 1+ letters are archived to the faction archive
        save();
        return true;
    }

    private void onInstrumentDelivered(LetterRec rec) {
        switch (rec.instrument) {
            case "DECLARATION" -> openLetterWar(rec, "DECLARATION");
            case "ULTIMATUM" -> {
                rec.deadlineMillis = rec.deliveredMillis
                        + Math.round(cfg("ultimatum-deadline-hours", 48) * LetterMath.HOUR_MILLIS);
                core.annals("ULTIMATUM", rec.senderName + " delivered an ultimatum"
                        + (rec.finalUltimatum ? " (FINAL)" : "") + " to " + rec.recipientName
                        + "; the deadline runs from delivery.");
                data.appendLedger("ULTIMATUM_DELIVERED|" + rec.id + "|" + rec.deadlineMillis);
            }
            case "TREATY", "ALLIANCE_RATIFICATION", "PEACE_OFFER", "RANSOM" ->
                    core.annals("INSTRUMENT", rec.senderName + " delivered " + titleFor(rec.instrument)
                            + " to " + rec.recipientName + " by letter; it awaits the countersign.");
            default -> {}
        }
    }

    /** A delivered declaration opens its war through Factions' own path, then the §L7 verdict runs. */
    private void openLetterWar(LetterRec rec, String instrumentKind) {
        if (rec.senderFaction == null || rec.recipientFaction == null) return;
        rec.warPair = rec.senderFaction + ">" + rec.recipientFaction;
        boolean opened = factions.reportLetterDeclaration(rec.senderFaction, rec.recipientFaction,
                instrumentKind.equals("FINAL_ULTIMATUM") ? "ULTIMATUM_FINAL" : "STANDARD", rec.id);
        if (!opened) plugin.getLogger().warning("Letters: declaration " + rec.id + " delivered, but Factions' "
                + "declareWar form surface was not found — the delivery stands in the record; the war opening "
                + "is Factions' own act (named integration remainder, SPEC L1).");
        boolean intact = "INTACT".equals(rec.sealState);
        core.annals("DECLARATION", rec.senderName + " declared war on " + rec.recipientName + ": "
                + LetterRules.annalsFormFor("LETTER", intact, !rec.honorVoided) + ".");
        applyPackage(rec, instrumentKind);
    }

    /** The §L7 verdict, consumed ONCE through LetterMath.bonusEligibility — no consumer re-derives it. */
    public LetterMath.BonusPackage verdictFor(LetterRec rec) {
        LetterMath.Channel channel;
        try { channel = LetterMath.Channel.valueOf(rec.channel); }
        catch (IllegalArgumentException e) { channel = LetterMath.Channel.NPC_COURIER; }
        LetterMath.SealState seal;
        try { seal = LetterMath.SealState.valueOf(rec.sealState); }
        catch (IllegalArgumentException e) { seal = LetterMath.SealState.NONE; }
        boolean floorServed = rec.deliveredMillis >= rec.earliestMillis;
        LetterMath.EligibilityInput in = new LetterMath.EligibilityInput(rec.tier,
                rec.finalUltimatum && "ULTIMATUM".equals(rec.instrument) ? "FINAL_ULTIMATUM" : rec.instrument,
                channel, seal, "DELIVERED".equals(rec.state), !rec.honorVoided, rec.firstDeclaration, floorServed);
        return LetterMath.bonusEligibility(in, cfg("declaration-legitimacy-delta", 4),
                cfg("declaration-exhaustion-factor", 0.5), cfgI("declaration-exhaustion-days", 3));
    }

    private void applyPackage(LetterRec rec, String instrumentKind) {
        LetterMath.BonusPackage pkg = verdictFor(rec);
        if (pkg.isEmpty()) {
            data.appendLedger("PACKAGE_NONE|" + rec.id + "|" + rec.channel + "|" + rec.sealState);
            return;
        }
        if (pkg.legitimacyDelta() != 0 && rec.senderFaction != null) {
            boolean landed = crown.appendLegitimacyEvent(rec.senderFaction, today(), pkg.legitimacyDelta(),
                    "LETTER_DECLARATION", "declared openly, by letter, with warning given");
            data.appendLedger("LEGITIMACY|" + rec.id + "|" + pkg.legitimacyDelta() + "|" + (landed ? "CROWN" : "NO_CROWN"));
        }
        if (pkg.sanctionEligible() && rec.senderFaction != null && faith.honorsOpenDealing(rec.senderFaction)) {
            double amount = faith.sanctionAmount(rec.senderFaction);
            if (!Double.isNaN(amount) && amount != 0) {
                crown.appendLegitimacyEvent(rec.senderFaction, today(), amount, "FAITH_SANCTION",
                        "faith sanction for open dealing (letter declaration)");
                data.appendLedger("SANCTION|" + rec.id + "|" + amount);
            } else {
                data.appendLedger("SANCTION_NOTED|" + rec.id + "|doctrine honors open dealing; Faith's pipe defines the amount");
            }
        }
        rec.bonusGranted = true;
        data.appendLedger("PACKAGE|" + rec.id + "|" + pkg.legitimacyDelta() + "|"
                + pkg.exhaustionFactor() + "x" + pkg.exhaustionDays() + "d|" + instrumentKind);
    }

    /**
     * §L7.4 voiding: an append-only ANSWER. The §L7.1 event is answered by
     * an equal and opposite event ("the letter was a lie" — Crown's ledger
     * is never edited), the factor is struck, the Annals gain a SECOND
     * entry reclassifying the war as an AMBUSH, and the defender is
     * granted the §L7.6 grievance. Only FACTION acts qualify (R62).
     */
    public boolean voidPackage(LetterRec rec, String reason) {
        if (rec.honorVoided) return false;
        rec.honorVoided = true;
        if (rec.bonusGranted && rec.senderFaction != null) {
            double delta = cfg("declaration-legitimacy-delta", 4);
            crown.appendLegitimacyEvent(rec.senderFaction, today(), -delta, "LETTER_WAS_A_LIE",
                    "the letter was a lie (" + reason + ")");
            rec.bonusGranted = false;
        }
        core.annals("AMBUSH", rec.senderName + "'s letter declaration on " + rec.recipientName
                + " is reclassified an AMBUSH: " + reason + ".");
        double pts = cfg("ambush-grievance-points", 1.0);
        boolean landed = rec.recipientFaction != null && rec.senderFaction != null
                && factions.reportGrievance(rec.recipientFaction, rec.senderFaction, pts, "AMBUSH");
        data.appendLedger("PACKAGE_VOIDED|" + rec.id + "|" + reason + "|grievance:" + pts + (landed ? ":FACTIONS" : ":LEDGER_ONLY"));
        save();
        return true;
    }

    /** Public-API entry (§L7.4): a hostile act is reported; LetterMath judges the log. */
    public void reportHostileAct(String declarerFaction, String defenderFaction, long atMillis, boolean factionAct, String kind) {
        String pair = declarerFaction + ">" + defenderFaction;
        actLog.computeIfAbsent(pair, k -> new ArrayList<>())
                .add(new LetterMath.HostileAct(atMillis, factionAct, kind == null ? "" : kind));
        for (LetterRec rec : data.letters) {
            if (!pair.equals(rec.warPair) || !"DELIVERED".equals(rec.state) || rec.honorVoided) continue;
            long graceEnd = rec.deliveredMillis + Math.round(cfg("defender-grace-hours", 6) * LetterMath.HOUR_MILLIS);
            if (atMillis > graceEnd) continue;
            boolean kept = LetterMath.honorKept(actLog.get(pair), rec.dispatchMillis, rec.deliveredMillis,
                    cfg("defender-grace-hours", 6));
            if (!kept) voidPackage(rec, "hostile faction act (" + kind + ") inside the honor interval");
        }
    }

    // ------------------------------------------------------------------
    // Countersign / decline (§L10.1)
    // ------------------------------------------------------------------

    public String countersign(Player actor, LetterRec rec) {
        if (!"DELIVERED".equals(rec.state) || rec.answered) return "Nothing awaiting a countersign there.";
        rec.answered = true;
        switch (rec.instrument) {
            case "TREATY" -> {
                boolean ok = rec.senderFaction != null && rec.recipientFaction != null
                        && factions.reportRelation(rec.senderFaction, rec.recipientFaction, "TREATY");
                core.annals("TREATY", rec.recipientName + " countersigned " + rec.senderName
                        + "'s treaty — ratified by letter" + (ok ? "" : " (relation surface: Factions' own act)") + ".");
                data.appendLedger("COUNTERSIGN|" + rec.id + "|TREATY");
                spawnRatifiedCopy(rec);
            }
            case "ALLIANCE_RATIFICATION" -> {
                boolean ok = rec.senderFaction != null && rec.recipientFaction != null
                        && factions.reportRelation(rec.senderFaction, rec.recipientFaction, "ALLIANCE");
                core.annals("ALLIANCE", "Alliance between " + rec.senderName + " and " + rec.recipientName
                        + " RATIFIED by letter (R64) — an honored instrument, seal "
                        + rec.sealState.toLowerCase(Locale.ROOT) + (ok ? "" : " (relation surface: Factions' own act)") + ".");
                data.appendLedger("COUNTERSIGN|" + rec.id + "|ALLIANCE_RATIFICATION");
                // §L3 item 6: an intact-seal ratification is an HONORED instrument — sanction reads it (§L7.5 hook).
                if ("INTACT".equals(rec.sealState) && rec.senderFaction != null && faith.honorsOpenDealing(rec.senderFaction))
                    data.appendLedger("SANCTION_NOTED|" + rec.id + "|honored alliance ratification");
                spawnRatifiedCopy(rec);
            }
            case "PEACE_OFFER" -> {
                boolean ok = rec.senderFaction != null && rec.recipientFaction != null
                        && factions.reportRelation(rec.senderFaction, rec.recipientFaction, "PEACE");
                core.annals("PEACE", rec.recipientName + " accepted " + rec.senderName
                        + "'s peace offer, delivered by letter" + (ok ? "" : " (settlement: Factions' peace-terms machinery)") + ".");
                data.appendLedger("COUNTERSIGN|" + rec.id + "|PEACE_OFFER");
            }
            case "RANSOM" -> {
                data.appendLedger("COUNTERSIGN|" + rec.id + "|RANSOM|payment rides the purse/treasury rails; release rides NPCs 28.4 / Justice J6");
                core.annals("RANSOM", rec.recipientName + " accepted the ransom demand of " + rec.senderName + " by countersign.");
            }
            case "ULTIMATUM" -> {
                // Compliance within the deadline = the demands execute as a treaty (§L10.2).
                boolean ok = rec.senderFaction != null && rec.recipientFaction != null
                        && factions.reportRelation(rec.senderFaction, rec.recipientFaction, "TREATY");
                core.annals("ULTIMATUM", rec.recipientName + " complied with " + rec.senderName
                        + "'s ultimatum; the demands execute as a treaty" + (ok ? "" : " (Factions' terms machinery)") + ".");
                data.appendLedger("COUNTERSIGN|" + rec.id + "|ULTIMATUM_COMPLIED");
            }
            default -> { return "That instrument is not countersigned."; }
        }
        save();
        return "";
    }

    /** §L10.1: a ratified COPY travels back for the sender's archive. If the copy is
     *  intercepted, the peace still holds: theft steals paper, not peace. */
    private void spawnRatifiedCopy(LetterRec rec) {
        LetterRec copy = new LetterRec();
        copy.id = "L" + (++data.letterSeq);
        copy.senderKey = rec.recipientKey; copy.senderName = rec.recipientName;
        copy.senderFaction = rec.recipientFaction;
        copy.recipientKey = rec.senderKey; copy.recipientName = rec.senderName;
        copy.recipientFaction = rec.senderFaction;
        copy.tier = 1; copy.instrument = "NONE";
        copy.bodyText = "Ratified copy of " + rec.id + " (" + titleFor(rec.instrument) + "), countersigned and in force.";
        copy.state = "DRAFT"; copy.createdMillis = System.currentTimeMillis();
        data.letters.add(copy);
        dispatch(null, copy, LetterMath.Channel.CONTRACT_COURIER, "", true, 0);
    }

    public String decline(Player actor, LetterRec rec) {
        if (!"DELIVERED".equals(rec.state) || rec.answered) return "Nothing open to decline there.";
        rec.answered = true;
        data.appendLedger("DECLINED|" + rec.id + "|" + actor.getName());
        core.annals("INSTRUMENT", rec.recipientName + " declined " + rec.senderName + "'s "
                + titleFor(rec.instrument) + " (" + rec.id + ").");
        save();
        return "";
    }

    // ------------------------------------------------------------------
    // Player-carrier delivery (§L5.2, §L6.4)
    // ------------------------------------------------------------------

    /** Hand-off / deposit by the player physically carrying the book. No teleport, no protection (§L5.2). */
    public String deliverHeldBook(Player carrier) {
        ItemStack hand = carrier.getInventory().getItemInMainHand();
        String id = letterIdOf(hand);
        LetterRec rec = id.isEmpty() ? null : data.byId(id);
        if (rec == null) return "You are not holding a live letter book.";
        if (!"PLAYER_CARRIER".equals(rec.channel) || !carrier.getUniqueId().toString().equals(rec.carrierKey))
            return "That letter is not in your charge to deliver.";
        if (!"IN_TRANSIT".equals(rec.state) && !"INTERCEPTED_READ".equals(rec.state))
            return "That letter is no longer in transit.";
        if (rec.isTier2() && System.currentTimeMillis() < rec.earliestMillis)
            return "The formal floor has not run (§L6.3) — heralds are received with ceremony.";
        // Proximity: recipient player, an officer of the recipient faction, their mailbox or the desk chest.
        boolean near = false;
        Location cl = carrier.getLocation();
        String chestLoc = rec.recipientFaction != null ? data.deskChests.get(rec.recipientFaction.toString())
                : data.mailboxes.get(rec.recipientKey);
        Location chest = parseLoc(chestLoc);
        if (chest != null && chest.getWorld() == cl.getWorld() && chest.distance(cl) <= 8) near = true;
        if (!near) for (Player other : Bukkit.getOnlinePlayers()) {
            if (other == carrier || other.getWorld() != cl.getWorld() || other.getLocation().distance(cl) > 8) continue;
            if (other.getUniqueId().toString().equals(rec.recipientKey)) { near = true; break; }
            if (rec.recipientFaction != null && factions.available()
                    && factions.rankOf(rec.recipientFaction, other.getUniqueId()) >= 2) { near = true; break; }
        }
        if (!near) return "No recipient, officer, mailbox or post desk within reach — delivery is a deposit, not a wish (§L6.4).";
        hand.setAmount(hand.getAmount() - 1);
        if (deliver(rec, false)) return "";
        return "Delivery failed — the record refused the transition.";
    }

    // ------------------------------------------------------------------
    // Interception resolution for courier channels (§L8)
    // ------------------------------------------------------------------

    private void resolveIntercept(LetterRec rec) {
        if ("DIPLOMATIC_POUCH".equals(rec.channel)) return; // §L8.2: the pouch cannot be targeted at all
        List<LetterMath.Leg> legs = data.routeLegs(rec.id);
        if (legs.isEmpty()) legs = List.of(new LetterMath.Leg(rec.distanceBlocks, LetterMath.Mode.OPEN));
        double danger = 0;
        for (LetterMath.Leg leg : legs) danger = Math.max(danger, LetterMath.modeDanger(leg.mode()));
        boolean sealed = "INTACT".equals(rec.sealState);
        LetterMath.InterceptOutcome outcome = LetterMath.interceptRoll(0.4, 0.3, danger, rec.escortStrength,
                sealed, ThreadLocalRandom.current().nextDouble());
        switch (outcome) {
            case UNSEEN_PASS -> data.appendLedger("INTERCEPT_PASS|" + rec.id);
            case READ_RELEASED -> {
                rec.state = "INTERCEPTED_READ";
                if (sealed) rec.sealState = "BROKEN"; // the thief accepted a broken seal (§L8.2, §L9.3 runs at delivery)
                data.appendLedger("INTERCEPTED_READ|" + rec.id + "|sender not informed (espionage fog)");
                plugin.getLogger().info("Letters: " + rec.id + " was READ en route"
                        + (sealed ? " under a broken seal" : "") + " — the sender is not informed.");
            }
            case SEIZED -> {
                rec.state = "SEIZED";
                data.appendLedger("SEIZED|" + rec.id);
                core.annals("INTERCEPTION", "A letter of " + rec.senderName + " (" + rec.id
                        + ") was SEIZED on the road. The instrument never takes effect; the theft of state papers is a grievance.");
                if (rec.senderFaction != null && rec.recipientFaction != null)
                    factions.reportGrievance(rec.senderFaction, rec.recipientFaction, cfg("ambush-grievance-points", 1.0), "STATE_PAPERS_THEFT");
                notifySender(rec, "§c[Letters] Word reaches you: your letter " + rec.id + " was seized on the road.");
            }
            case FIGHT -> data.appendLedger("INTERCEPT_FIGHT|" + rec.id + "|the escort held the road");
        }
    }

    // ------------------------------------------------------------------
    // Schedulers: travel ticks + the 04:00 daily cycle (§L6.1)
    // ------------------------------------------------------------------

    private void startScheduler() {
        long period = Math.max(1, cfgI("travel-tick-minutes", 1)) * 1200L;
        new BukkitRunnable() {
            @Override public void run() { tickTravel(); checkDaily(); }
        }.runTaskTimer(plugin, 1200L, period);
    }

    private void tickTravel() {
        long now = System.currentTimeMillis();
        boolean dirty = false;
        for (LetterRec rec : new ArrayList<>(data.letters)) {
            if ("IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state)) {
                if (!"PLAYER_CARRIER".equals(rec.channel)) {
                    long mid = rec.dispatchMillis + (rec.expectedMillis - rec.dispatchMillis) / 2;
                    if (now >= mid && data.interceptResolved.add(rec.id)) { resolveIntercept(rec); dirty = true; }
                    if (("IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state)) && now >= rec.expectedMillis) {
                        if (deliver(rec, false)) dirty = true;
                    }
                }
                if (("IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state))
                        && now >= rec.overdueMillis && !rec.overdueNotified) {
                    rec.overdueNotified = true;
                    notifySender(rec, "§e[Letters] Your letter " + rec.id + " is OVERDUE — no word of its arrival (§L6.5).");
                    data.appendLedger("OVERDUE|" + rec.id + "|" + now);
                    dirty = true;
                }
            }
            // §L10.2: a FINAL ultimatum, unmet at deadline, opens its war with the FULL package.
            if ("ULTIMATUM".equals(rec.instrument) && rec.finalUltimatum && "DELIVERED".equals(rec.state)
                    && !rec.answered && rec.deadlineMillis > 0 && now >= rec.deadlineMillis && !rec.bonusGranted) {
                rec.answered = true; // the deadline has spoken; compliance is no longer possible
                core.annals("ULTIMATUM", rec.senderName + "'s FINAL ultimatum to " + rec.recipientName
                        + " expired unmet — the war opens, the longest warning the system can give.");
                openLetterWar(rec, "FINAL_ULTIMATUM");
                dirty = true;
            }
        }
        if (dirty) save();
    }

    private void checkDaily() {
        ZoneId zone = ZoneId.of(plugin.getConfig().getString("timezone", "America/Detroit"));
        LocalDate todayDate = LocalDate.now(zone);
        if (LocalTime.now(zone).isBefore(LocalTime.of(4, 0))) return;
        if (todayDate.toString().equals(data.lastDailyDate)) return;
        data.lastDailyDate = todayDate.toString();
        runDaily();
        save();
    }

    /** The daily cycle settles the books (§L6.1): R63 Tier 0 expiry, §L10.1 offer lapse, sender notices. */
    public void runDaily() {
        long now = System.currentTimeMillis();
        for (LetterRec rec : data.letters) {
            LetterRules.State st = stateOf(rec);
            if (rec.tier == 0 && LetterRules.tier0Expired(rec.dispatchMillis > 0 ? rec.dispatchMillis : rec.createdMillis,
                    now, cfgI("tier0-expiry-days", 30), st)) {
                if (LetterRules.canTransition(st, LetterRules.State.EXPIRED)) rec.state = "EXPIRED";
                rec.archived = true; // record archived, the book left as a mundane book (R63)
                data.appendLedger("EXPIRED_T0|" + rec.id + "|" + now);
            }
            if (rec.isTier2() && ("TREATY".equals(rec.instrument) || "ALLIANCE_RATIFICATION".equals(rec.instrument)
                    || "RANSOM".equals(rec.instrument) || "PEACE_OFFER".equals(rec.instrument))
                    && LetterRules.offerExpired(rec.dispatchMillis, now, cfgI("offer-expiry-days", 7), st, rec.answered)) {
                if (LetterRules.canTransition(st, LetterRules.State.EXPIRED)) rec.state = "EXPIRED";
                else rec.archived = true; // a delivered offer lapses in the archive; silence was the answer
                data.appendLedger("OFFER_LAPSED|" + rec.id + "|" + now);
            }
        }
        data.appendLedger("DAILY|" + data.lastDailyDate);
    }

    // ------------------------------------------------------------------
    // Notices & small helpers
    // ------------------------------------------------------------------

    public LetterRules.State stateOf(LetterRec rec) {
        try { return LetterRules.State.valueOf(rec.state); }
        catch (IllegalArgumentException e) { return LetterRules.State.DRAFT; }
    }

    private void notifySender(LetterRec rec, String msg) {
        if (rec.senderKey != null && !rec.senderKey.startsWith("faction:")) {
            try {
                Player p = Bukkit.getPlayer(UUID.fromString(rec.senderKey));
                if (p != null) p.sendMessage(msg);
            } catch (IllegalArgumentException ignored) {}
        }
        if (rec.senderFaction != null) notifyFaction(rec.senderFaction, msg);
    }

    public void notifyRecipientOfficers(LetterRec rec, String msg) {
        if (rec.recipientKey != null && !rec.recipientKey.startsWith("faction:")) {
            try {
                Player p = Bukkit.getPlayer(UUID.fromString(rec.recipientKey));
                if (p != null) p.sendMessage(msg);
            } catch (IllegalArgumentException ignored) {}
        }
        if (rec.recipientFaction != null) notifyFaction(rec.recipientFaction, msg);
    }

    private void notifyFaction(UUID factionId, String msg) {
        if (!factions.available()) return;
        for (Player p : Bukkit.getOnlinePlayers())
            if (factions.rankOf(factionId, p.getUniqueId()) >= 2) p.sendMessage(msg);
    }

    public static String locString(Location l) {
        return l.getWorld().getName() + "," + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
    }

    public static Location parseLoc(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split(",");
        if (p.length != 4) return null;
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        try { return new Location(w, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])); }
        catch (NumberFormatException e) { return null; }
    }

    /** §L11 persona share for NPC factions' own lawful declarations (their politics decide; the form is persona). */
    public boolean npcWouldDeclareByLetter(double roll) {
        return LetterRules.npcChoosesLetterForm(cfg("npc-letter-share", 0.7), roll);
    }

    /** Delivered, unclaimed books wait in the inbox (§L6.4 fallback when no chest is designated). */
    public boolean claimBook(Player p, LetterRec rec) {
        if (!"DELIVERED".equals(rec.state) || data.bookClaimed.contains(rec.id)) return false;
        p.getInventory().addItem(makeBook(rec));
        data.bookClaimed.add(rec.id);
        save(); // MED-9: the claim is durable before the copy can be lost/duplicated across a restart
        return true;
    }
}
