package com.argutus.artifacts;

import com.argutus.artifacts.hook.CompaniesHook;
import com.argutus.artifacts.hook.CoreHook;
import com.argutus.artifacts.hook.CrownHook;
import com.argutus.artifacts.hook.FactionsHook;
import com.argutus.artifacts.hook.FaithHook;
import com.argutus.artifacts.hook.JusticeHook;
import com.argutus.artifacts.hook.NpcsHook;
import com.argutus.artifacts.hook.VaultHook;
import com.argutus.artifacts.logic.ArtifactLogic;
import com.argutus.artifacts.logic.DayBoundary;
import com.argutus.artifacts.logic.FameMath;
import com.argutus.artifacts.logic.PrestigeMath;
import com.argutus.artifacts.logic.RansomMath;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.CommissionRec;
import com.argutus.artifacts.model.DisplayPointRec;
import com.argutus.artifacts.model.RansomOfferRec;
import com.argutus.artifacts.store.ArtifactsData;
import com.argutus.artifacts.store.ArtifactsStore;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * ArgutusArtifacts' engine (SPEC A1–A15). One-of-one PHYSICAL
 * artifacts: the registry records facts about items in the world
 * and never replaces the world (A0.1). Custody is tracked at the
 * granularity the world gives for free — pickup, drop, container
 * close, display, death of the item — never per-click (A2.2).
 * Everything else (reconciliation, commission progress, rite
 * preparation, capture vesting, LOST transitions, prestige
 * republication) runs on the 04:00 America/Detroit daily cycle
 * (A6.3): the upkeep is the Director's, not the player's (A0.3).
 *
 * Effects leave this plugin ONLY as events into other systems'
 * ledgers (A5): Crown legitimacy events of the five classes in
 * ArtifactLogic.CROWN_EVENT_CLASSES (I2 — there is no score path
 * anywhere in this class), Faith's relic-resting fact, Justice
 * theft cases, and Core Annals lines for A4.2-class events.
 * Prestige is computed and published for Crown to READ (A5.1a).
 *
 * Money is always a transfer (I5): commission escrow and ransom
 * move between Vault balances and faction treasuries; the rite's
 * cost is consumed at an altar, which is a purchase of a service,
 * not a faucet — nothing here creates currency, and nothing
 * creates items beyond the minted artifact itself.
 */
public final class ArtifactsManager {

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final NpcsHook npcs;
    private final FaithHook faith;
    private final CrownHook crown;
    private final JusticeHook justice;
    private final CompaniesHook companies;
    private final CoreHook core;
    private final VaultHook vault;
    private ArtifactsStore store;
    private ArtifactsData data;
    private NamespacedKey idKey;

    // Transient (never persisted): pending player-to-player gifts awaiting the
    // recipient's confirmation (A7.1), and dropped-item first-despawn shields
    // (A9.1's extended window: artifactId -> drop time millis).
    private final Map<String, String> pendingGifts = new HashMap<>(); // artifactId -> giver player uuid
    private final Map<String, Long> dropShield = new HashMap<>();

    public ArtifactsManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, FaithHook faith,
                            CrownHook crown, JusticeHook justice, CompaniesHook companies,
                            CoreHook core, VaultHook vault) {
        this.plugin = plugin;
        this.factions = factions;
        this.npcs = npcs;
        this.faith = faith;
        this.crown = crown;
        this.justice = justice;
        this.companies = companies;
        this.core = core;
        this.vault = vault;
    }

    public void enable() {
        idKey = new NamespacedKey(plugin, "artifact_id");
        configureDayBoundary();
        store = new ArtifactsStore(plugin.getDataFolder());
        data = store.load();
        if (!data.catchUpDone) catchUp();
        startScheduler();
    }

    /** Re-run the first-run catch-up when its hook-dependent work was deferred (HIGH-3). */
    public void retryCatchUp() {
        if (data != null && !data.catchUpDone) catchUp();
    }

    public void disable() { save(); }

    public void save() {
        if (store == null || data == null) return;
        try { store.save(data); }
        catch (Exception e) { plugin.getLogger().warning("Artifacts save failed: " + e.getMessage()); }
    }

    public ArtifactsData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public FaithHook faith() { return faith; }
    public CrownHook crown() { return crown; }
    public JusticeHook justice() { return justice; }
    public CompaniesHook companies() { return companies; }
    public VaultHook vault() { return vault; }

    // Audit sweep 1.0.1 (MED-14): today() is the Detroit service day (04:00
    // reset, configured zone) — the SAME boundary the daily scheduler uses —
    // not the UTC epoch day. Zone/reset are set from config at enable; the
    // defaults match the shipped config so pre-enable calls stay consistent.
    private static volatile ZoneId dayZone = DayBoundary.DEFAULT_ZONE;
    private static volatile LocalTime dayReset = DayBoundary.DEFAULT_RESET;

    private void configureDayBoundary() {
        try { dayZone = ZoneId.of(cfgS("timezone", "America/Detroit")); }
        catch (Exception e) { plugin.getLogger().warning("Bad timezone in config - falling back to America/Detroit."); dayZone = DayBoundary.DEFAULT_ZONE; }
        try { dayReset = LocalTime.parse(cfgS("daily-reset-time", "04:00")); }
        catch (Exception e) { plugin.getLogger().warning("Bad daily-reset-time in config - falling back to 04:00."); dayReset = DayBoundary.DEFAULT_RESET; }
    }

    public static long today() { return DayBoundary.epochDayNow(dayZone, dayReset); }

    /** The service-date string the daily watermark is stamped with. */
    public static String todayString(ZonedDateTime now) { return DayBoundary.serviceDate(now, dayReset).toString(); }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }
    private int cfgI(String path, int def) { return plugin.getConfig().getInt(path, def); }
    private String cfgS(String path, String def) { return plugin.getConfig().getString(path, def); }

    static UUID parseUuid(String s) {
        if (s == null || s.isBlank()) return null;
        try { return UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------
    // Config-derived math inputs (A12 — every number lives in config.yml)
    // ------------------------------------------------------------------

    public Map<String, Double> fameWeights() {
        Map<String, Double> out = new LinkedHashMap<>();
        var sec = plugin.getConfig().getConfigurationSection("artifacts.fame.weights");
        if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
        out.putIfAbsent("DEFAULT", 1.0);
        return out;
    }

    public Map<String, Double> fameMultipliers() {
        Map<String, Double> out = new LinkedHashMap<>();
        var sec = plugin.getConfig().getConfigurationSection("artifacts.prestige.fame-multipliers");
        if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
        out.putIfAbsent("KNOWN", 1.0);
        return out;
    }

    public Map<String, Double> prestigeBases() {
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("REGALIA", cfg("artifacts.prestige.regalia", 10));
        out.put("RELIC", cfg("artifacts.prestige.relic", 8));
        out.put("MASTERWORK", cfg("artifacts.prestige.masterwork", 5));
        out.put("PRIZE", cfg("artifacts.prestige.prize", 5));
        out.put("TROPHY", cfg("artifacts.prestige.trophy", 3));
        return out;
    }

    public Map<String, Double> ransomBases() {
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("REGALIA", cfg("artifacts.ransom.regalia-base", 500));
        out.put("RELIC", cfg("artifacts.ransom.relic-base", 400));
        out.put("MASTERWORK", cfg("artifacts.ransom.masterwork-base", 150));
        out.put("PRIZE", cfg("artifacts.ransom.prize-base", 150));
        out.put("TROPHY", cfg("artifacts.ransom.trophy-base", 150));
        return out;
    }

    public Map<String, Double> relationFactors() {
        Map<String, Double> out = new LinkedHashMap<>();
        var sec = plugin.getConfig().getConfigurationSection("artifacts.ransom.relation-factors");
        if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
        out.putIfAbsent("LAWFUL_CAPTOR", 1.0);
        return out;
    }

    public FameMath.Band fameBand(ArtifactRec r) {
        double s = FameMath.score(fameWeights(), r.entryKinds(), r.holders.size(),
                Math.max(0, today() - r.mintDay), r.mintBandStart,
                cfg("artifacts.fame.holder-bonus", 2), cfg("artifacts.fame.age-bonus-per-day", 0.1),
                cfg("artifacts.fame.age-bonus-cap", 20));
        return FameMath.band(s, cfg("artifacts.fame.band-known", 25),
                cfg("artifacts.fame.band-renowned", 60), cfg("artifacts.fame.band-legendary", 120));
    }

    public double fameScore(ArtifactRec r) {
        return FameMath.score(fameWeights(), r.entryKinds(), r.holders.size(),
                Math.max(0, today() - r.mintDay), r.mintBandStart,
                cfg("artifacts.fame.holder-bonus", 2), cfg("artifacts.fame.age-bonus-per-day", 0.1),
                cfg("artifacts.fame.age-bonus-cap", 20));
    }

    /** The A5.1a publication for one artifact in its current custody. */
    public double prestigeWeight(ArtifactRec r) {
        double base = PrestigeMath.classBase(r.clazz, r.trophy, prestigeBases());
        return PrestigeMath.weight(base, fameBand(r), fameMultipliers(), r.state, r.rightfulCustody,
                cfg("artifacts.prestige.stolen-factor", 0.5),
                cfg("artifacts.prestige.display-multiplier", 1.0), cfg("artifacts.prestige.held-multiplier", 0.6),
                cfg("artifacts.prestige.vault-multiplier", 0.3), cfg("artifacts.prestige.transit-multiplier", 0.3));
    }

    /**
     * Published artifact prestige per owner key (A5.1a): the sum over
     * artifacts currently in that owner's custody (rightful or not —
     * stolen and captured artifacts publish for their CUSTODIAN's
     * glory, at the stolen discount inside the weight). Crown reads
     * this through the plugin's public API; without Crown it feeds
     * the /artifact surfaces only.
     */
    public Map<String, Double> publishedPrestige() {
        Map<String, Double> out = new LinkedHashMap<>();
        for (ArtifactRec r : data.artifacts) {
            if (r.custodianId == null || r.custodianId.isBlank()) continue;
            double w = prestigeWeight(r);
            if (w > 0) out.merge(r.custodianId, w, Double::sum);
        }
        return out;
    }

    // ------------------------------------------------------------------
    // The relic fact for Faith (A5.2 / Faith section F13.2 seam)
    // ------------------------------------------------------------------

    /**
     * SEAM (Faith 1.2.0 pilgrimage): the faith id of the relic
     * whose home temple is the given temple key (Faith's temple
     * UUID as recorded at canonization, or the temple label), or
     * null when no relic is present. Probed reflectively by
     * ArgutusFaith's ArtifactsHook as relicFaithAtTemple(UUID).
     */
    public String relicFaithAtTemple(UUID templeId) {
        if (templeId == null) return null;
        ArtifactRec r = data.relicAtTempleKey(templeId.toString());
        return r == null || r.boundId.isBlank() ? null : r.boundId;
    }

    /** The label-shaped twin of {@link #relicFaithAtTemple(UUID)}: home-temple label match. */
    public String relicFaithAtTemple(String templeLabel) {
        ArtifactRec r = data.relicAtTempleKey(templeLabel);
        return r == null || r.boundId.isBlank() ? null : r.boundId;
    }

    /**
     * SEAM (Faith 1.2.0 pilgrimage): the faith id of the relic
     * resting at a world location — Faith's locRef shape
     * "world;x;y;z" or this plugin's "world,x,y,z" — resolved
     * through the relic's home temple, its vault container, or
     * its display point. Null when no relic rests there. Probed
     * reflectively by ArgutusFaith's ArtifactsHook as
     * relicFaithAt(String).
     */
    public String relicFaithAt(String locRef) {
        if (locRef == null) return null;
        Map<String, String> pointLocations = new HashMap<>();
        for (DisplayPointRec p : data.displayPoints) pointLocations.put(p.id, p.locationKey());
        ArtifactRec r = data.relicAtLocation(locRef, pointLocations);
        return r == null || r.boundId.isBlank() ? null : r.boundId;
    }

    public double ransomPrice(ArtifactRec r, String relation) {
        return RansomMath.price(RansomMath.classBase(r.clazz, ransomBases()), fameBand(r),
                fameMultipliers(), relation, relationFactors());
    }

    // ------------------------------------------------------------------
    // The binding (A2.1): the item IS the artifact wherever it goes
    // ------------------------------------------------------------------

    public ItemStack createBoundItem(ArtifactRec r) {
        Material m = Material.matchMaterial(r.material);
        if (m == null) m = Material.IRON_SWORD;
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6" + r.name);
            List<String> lore = new ArrayList<>();
            lore.add("§7" + r.clazz.charAt(0) + r.clazz.substring(1).toLowerCase(Locale.ROOT)
                    + " · fame: " + fameBand(r).name().toLowerCase(Locale.ROOT));
            lore.add("§8One of one. Its history is its own.");
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, r.id);
            it.setItemMeta(meta);
        }
        return it;
    }

    /** The artifact id bound into an item, or null — the binding is the id, never the name (A1.1). */
    public String boundIdOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return null;
        String id = meta.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        return id != null && data.byId(id) != null ? id : null;
    }

    // ------------------------------------------------------------------
    // Provenance + Annals (A4)
    // ------------------------------------------------------------------

    /**
     * Append a provenance entry and, when the entry is A4.2-class,
     * an Annals line through Core's chronicle seam (Artifacts keeps
     * no second chronicle). Routine custody changes stay in the
     * artifact's own ledger.
     */
    public void record(ArtifactRec r, String kind, String actor, String detail, String custodyBefore) {
        r.addEntry(kind, today(), actor, detail);
        FameMath.Band threshold = FameMath.bandOf(cfgS("artifacts.fame.annals-threshold", "RENOWNED"));
        if (ArtifactLogic.annalsWorthy(kind, r.clazz, custodyBefore, fameBand(r), threshold)) {
            core.annals("ARTIFACT_" + kind, r.name + " — " + kind.toLowerCase(Locale.ROOT).replace('_', ' ')
                    + (detail == null || detail.isBlank() ? "" : ": " + detail));
        }
        if (kind.equals("MINTED") || kind.equals("DESTROYED") || kind.equals("STOLEN") || kind.equals("CAPTURED"))
            data.ledger.add(today() + "|" + kind + "|" + r.name + "|" + (detail == null ? "" : detail));
    }

    /** Fire a Crown legitimacy EVENT for a transition (A5.1b) — the only Crown write in the plugin (I2). */
    public void fireCrownEvent(String transition, ArtifactRec r, UUID factionId, String context) {
        String eventClass = ArtifactLogic.crownEventFor(transition, r.clazz);
        if (eventClass.isBlank() || factionId == null) return;
        crown.appendLegitimacyEvent(factionId, eventClass,
                r.name + " (fame " + fameBand(r) + ")" + (context == null ? "" : " — " + context));
    }

    // ------------------------------------------------------------------
    // Custody (A6.1 / A2.2)
    // ------------------------------------------------------------------

    public void setCustody(ArtifactRec r, String state, String custodianKind, String custodianId,
                           String custodianLabel, boolean rightful) {
        r.state = state;
        r.custodianKind = custodianKind;
        r.custodianId = custodianId == null ? "" : custodianId;
        r.custodianLabel = custodianLabel == null ? "" : custodianLabel;
        r.custodySinceDay = today();
        r.lastSeenDay = today();
        r.rightfulCustody = rightful;
        r.noteHolder(r.custodianId);
    }

    /** The rightful owner key of an artifact: its binding (faction / faith / person), "" when unbound. */
    public String rightfulOwnerKey(ArtifactRec r) {
        return switch (r.boundKind) {
            case "FACTION", "FAITH", "PERSON", "LINE" -> r.boundId;
            default -> "";
        };
    }

    /** Is this key the artifact's rightful side (owner institution, its leader/officers, or the bound person)? */
    public boolean isRightfulSide(ArtifactRec r, String key, UUID playerUuid) {
        String owner = rightfulOwnerKey(r);
        if (owner.isBlank()) return true; // unbound masterwork: whoever holds it, holds it (A1.2)
        if (owner.equals(key)) return true;
        if (playerUuid != null) {
            UUID factionId = parseUuid(owner);
            if (factionId != null && factions.available()) {
                FactionsHook.FactionInfo f = factions.byId(factionId);
                if (f != null && f.rankOf(playerUuid) >= 1) return true;
            }
            if (owner.equals(playerUuid.toString())) return true;
        }
        return false;
    }

    public String playerLabel(UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) return p.getName();
        var off = Bukkit.getOfflinePlayer(uuid);
        return off.getName() != null ? off.getName() : uuid.toString();
    }

    public String factionLabel(String factionUuid) {
        UUID id = parseUuid(factionUuid);
        if (id != null && factions.available()) {
            FactionsHook.FactionInfo f = factions.byId(id);
            if (f != null) return f.name();
        }
        return factionUuid;
    }

    // ------------------------------------------------------------------
    // Minting (A3) — every path funnels through mint()
    // ------------------------------------------------------------------

    /**
     * The single mint. The physical item is created BY THE PLUGIN
     * (never taken from a player's hand, A2.1) and delivered to the
     * recipient: an online player's inventory, a display point's
     * container, or — for LOST seeded pieces — nowhere (record
     * only, A3.5). Writes the MINTED provenance entry (or the
     * path's own opening kind) and the Annals line (A3: an artifact
     * nobody heard of being made is a contradiction).
     */
    public ArtifactRec mint(String name, String clazz, String material, String mintPath,
                            String mintedBy, String mintedFor, String boundKind, String boundId,
                            double mintBandStart, String openingKind, String openingDetail,
                            UUID deliverToPlayer, DisplayPointRec deliverToPoint, String homeTemple) {
        ArtifactRec r = new ArtifactRec();
        r.id = UUID.randomUUID().toString();
        r.name = name;
        r.clazz = clazz;
        r.material = material == null || material.isBlank() ? "IRON_SWORD" : material.toUpperCase(Locale.ROOT);
        r.mintPath = mintPath;
        r.mintedBy = mintedBy == null ? "" : mintedBy;
        r.mintedFor = mintedFor == null ? "" : mintedFor;
        r.boundKind = boundKind == null ? "NONE" : boundKind;
        r.boundId = boundId == null ? "" : boundId;
        r.mintDay = today();
        r.mintBandStart = mintBandStart;
        r.homeTemple = homeTemple == null ? "" : homeTemple;
        data.artifacts.add(r);
        record(r, openingKind, mintedBy, openingDetail, "");
        if (deliverToPoint != null) {
            if (placeItemInPointContainer(deliverToPoint, createBoundItem(r))) {
                deliverToPoint.artifactId = r.id;
                setCustody(r, "DISPLAYED", "DISPLAY", deliverToPoint.id,
                        "displayed at " + deliverToPoint.label, true);
            } else {
                setCustody(r, "LOST", "NONE", "", "minted for a display that could not receive it", true);
                r.addEntry("LOST", today(), "", "display container unavailable at mint");
            }
        } else if (deliverToPlayer != null) {
            deliverItem(deliverToPlayer, r);
            setCustody(r, "HELD", "PLAYER", deliverToPlayer.toString(), "held by " + playerLabel(deliverToPlayer), true);
        } else {
            setCustody(r, "LOST", "NONE", "", "in the world, unheld", true);
            r.state = "LOST";
        }
        save();
        return r;
    }

    /** Give the bound item to an online player (drops at their feet when the inventory is full). */
    public boolean deliverItem(UUID playerUuid, ArtifactRec r) {
        Player p = Bukkit.getPlayer(playerUuid);
        if (p == null) return false;
        var leftovers = p.getInventory().addItem(createBoundItem(r));
        for (ItemStack left : leftovers.values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
        return true;
    }

    /** A3.6 / R7: THE GREAT WORK hook — NPCs section 30 project type 7 mints through here. */
    public ArtifactRec mintGreatWork(String factionUuid, String clazz, String name, String material,
                                     String makersLabel, UUID deliverToPlayer) {
        String cls = "REGALIA".equals(clazz) ? "REGALIA" : "MASTERWORK";
        return mint(name, cls, material, "GREAT_WORK", makersLabel, factionLabel(factionUuid),
                "FACTION", factionUuid == null ? "" : factionUuid, 40,
                "MINTED", "minted by the completion of a Great Work (masterwork forge-monument)",
                deliverToPlayer, null, "");
    }

    /** A3.2: Faith canonization — Faith designates the event; Artifacts mints the RELIC. */
    public ArtifactRec canonizeRelic(String faithId, String name, String material, String templeLabel,
                                     String officiant, UUID deliverToPlayer) {
        ArtifactRec r = mint(name, "RELIC", material, "CANONIZATION", officiant,
                faith.religionName(faithId), "FAITH", faithId == null ? "" : faithId, 25,
                "CANONIZED", "canonized; its home is " + templeLabel, deliverToPlayer, null, templeLabel);
        return r;
    }

    /** A3.3: Charters discovery — inert until Charters ships and calls this; nothing is faked. */
    public ArtifactRec mintDiscovery(String name, String clazz, String material, String siteLabel,
                                     String discovererKey, UUID deliverToPlayer) {
        return mint(name, clazz, material, "DISCOVERY", discovererKey, siteLabel, "NONE", "", 15,
                "RECOVERED", "Recovered at " + siteLabel + " by " + discovererKey, deliverToPlayer, null, "");
    }

    /** A3.5: admin grant — ledgered ADMIN-GRANTED; provenance never lies about an OOC mint. */
    public ArtifactRec adminGrant(String clazz, String name, String material, UUID deliverToPlayer, String adminName) {
        return mint(name, clazz, material, "ADMIN", adminName, playerLabel(deliverToPlayer), "NONE", "", 0,
                "ADMIN-GRANTED", "granted by " + adminName + " (story correction)", deliverToPlayer, null, "");
    }

    // ------------------------------------------------------------------
    // First-run catch-up (A1.4): install-order independence
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void catchUp() {
        // (a) each existing faction is OFFERED one founding-regalia mint at the
        // seeded discount — a prompt in the hub, highlighted, un-nagged.
        boolean factionsRan = false;
        if (factions.available()) {
            for (FactionsHook.FactionInfo f : factions.allFactions())
                if (!data.foundingOffers.contains(f.id().toString())) data.foundingOffers.add(f.id().toString());
            factionsRan = true;
        }
        // (b) Faith holy-site temples as relic-eligible homes: registered by
        // reference — canonization reads Faith's own registry live (FaithHook),
        // so there is nothing to copy and nothing to go stale.
        // (c) the seeded world artifacts (A3.5).
        var seeded = plugin.getConfig().getMapList("artifacts.seeded");
        for (Map<?, ?> rawEntry : seeded) {
            Map<String, Object> e = (Map<String, Object>) rawEntry;
            String name = String.valueOf(e.get("name"));
            boolean exists = data.artifacts.stream().anyMatch(a -> a.name.equals(name));
            if (exists) continue;
            ArtifactRec r = new ArtifactRec();
            r.id = UUID.randomUUID().toString();
            r.name = name;
            r.clazz = String.valueOf(e.getOrDefault("class", "MASTERWORK")).toUpperCase(Locale.ROOT);
            r.material = String.valueOf(e.getOrDefault("material", "IRON_SWORD")).toUpperCase(Locale.ROOT);
            r.mintPath = "SEEDED";
            r.mintedBy = "the world";
            r.boundKind = String.valueOf(e.getOrDefault("bound-kind", "NONE")).toUpperCase(Locale.ROOT);
            r.boundId = String.valueOf(e.getOrDefault("bound-id", ""));
            r.mintDay = today();
            r.mintBandStart = 10;
            data.artifacts.add(r);
            r.addEntry("MINTED", today(), "the world", String.valueOf(e.getOrDefault("story", "seeded world artifact")));
            setCustody(r, "LOST", "NONE", "", "lost in the world, awaiting a finder", true);
            r.state = "LOST";
            if (Boolean.TRUE.equals(e.get("place"))) {
                DisplayPointRec tmp = new DisplayPointRec();
                tmp.world = String.valueOf(e.getOrDefault("world", "world"));
                tmp.x = e.get("x") instanceof Number n ? n.intValue() : 0;
                tmp.y = e.get("y") instanceof Number n ? n.intValue() : 0;
                tmp.z = e.get("z") instanceof Number n ? n.intValue() : 0;
                if (placeItemInPointContainer(tmp, createBoundItem(r))) {
                    setCustody(r, "VAULTED", "CONTAINER", tmp.locationKey(), "in a container at " + tmp.locationKey(), true);
                }
            }
        }
        // Audit sweep 1.0.1 (HIGH-3): catchUpDone is set ONLY after the
        // hook-dependent work (the founding-regalia offers) actually ran.
        // If Factions was unavailable, it stays false and a later boot /
        // enable / Factions late-connect retries — the seeded-artifact work
        // above is idempotent (name-checked), so re-running is safe.
        if (factionsRan) {
            data.catchUpDone = true;
        } else {
            plugin.getLogger().info("ArgutusArtifacts catch-up DEFERRED: ArgutusFactions unavailable, "
                    + "so founding-regalia offers were not made - catchUpDone left false; will retry.");
        }
        save();
        plugin.getLogger().info("ArgutusArtifacts catch-up: founding-regalia offers for "
                + data.foundingOffers.size() + " faction(s); " + seeded.size() + " seeded world artifact(s) on the books.");
    }

    // ------------------------------------------------------------------
    // Display points & containers (A6.2)
    // ------------------------------------------------------------------

    public DisplayPointRec addPoint(String label, String ownerKey, String ownerLabel, String buildingLabel, Block block) {
        DisplayPointRec p = new DisplayPointRec();
        p.id = "point-" + (++data.pointSeq);
        p.label = label;
        p.ownerKey = ownerKey;
        p.ownerLabel = ownerLabel;
        p.buildingLabel = buildingLabel == null ? "" : buildingLabel;
        p.world = block.getWorld().getName();
        p.x = block.getX(); p.y = block.getY(); p.z = block.getZ();
        data.displayPoints.add(p);
        save();
        return p;
    }

    public Block pointBlock(DisplayPointRec p) {
        World w = Bukkit.getWorld(p.world);
        return w == null ? null : w.getBlockAt(p.x, p.y, p.z);
    }

    /** Place a bound item into the container at a point (display/vault placement). */
    public boolean placeItemInPointContainer(DisplayPointRec p, ItemStack item) {
        Block b = pointBlock(p);
        if (b == null || !(b.getState() instanceof Container c)) return false;
        var leftovers = c.getInventory().addItem(item);
        return leftovers.isEmpty();
    }

    /** Remove the bound item from a point's container; returns the stack or null. */
    public ItemStack takeItemFromPointContainer(DisplayPointRec p, String artifactId) {
        Block b = pointBlock(p);
        if (b == null || !(b.getState() instanceof Container c)) return null;
        for (int i = 0; i < c.getInventory().getSize(); i++) {
            ItemStack it = c.getInventory().getItem(i);
            if (artifactId.equals(boundIdOf(it))) {
                c.getInventory().setItem(i, null);
                return it;
            }
        }
        return null;
    }

    /** Find and remove a bound item in a player's inventory; returns the stack or null. */
    public ItemStack takeItemFromPlayer(Player p, String artifactId) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (artifactId.equals(boundIdOf(it))) {
                p.getInventory().setItem(i, null);
                return it;
            }
        }
        return null;
    }

    public boolean playerHolds(Player p, String artifactId) {
        for (ItemStack it : p.getInventory().getContents())
            if (artifactId.equals(boundIdOf(it))) return true;
        return false;
    }

    // ------------------------------------------------------------------
    // Commissions (A3.1)
    // ------------------------------------------------------------------

    /** Whether a faction is inside its founding window (or holds the A1.4 catch-up offer). */
    public boolean foundingEligible(FactionsHook.FactionInfo f) {
        if (f == null) return false;
        if (data.foundingOffers.contains(f.id().toString())) return true;
        long ageDays = (System.currentTimeMillis() - f.createdAt()) / 86_400_000L;
        return ageDays <= cfgI("artifacts.commission.founding-window-days", 14);
    }

    /**
     * Post a forging commission. Money escrows from the poster
     * (faction treasury for faction commissions, Vault for personal
     * ones) — a transfer into the contract, refunded whole on
     * cancel (I5). The founding discount (A1.4) applies to a
     * faction's catch-up/founding regalia.
     */
    public String postCommission(Player poster, FactionsHook.FactionInfo f, String nameWanted, String material,
                                 String classWanted, boolean forFaction) {
        double base = cfg("artifacts.commission.base-cost", 300);
        boolean founding = forFaction && "REGALIA".equals(classWanted) && foundingEligible(f);
        double cost = founding ? base * cfg("artifacts.commission.founding-discount", 0.5) : base;
        CommissionRec c = new CommissionRec();
        c.id = "com-" + (++data.commissionSeq);
        c.posterKey = poster.getUniqueId().toString();
        c.posterName = poster.getName();
        c.factionId = forFaction && f != null ? f.id().toString() : "";
        c.nameWanted = nameWanted;
        c.material = material == null || material.isBlank() ? "IRON_SWORD" : material.toUpperCase(Locale.ROOT);
        c.classWanted = classWanted;
        c.founding = founding;
        c.cost = cost;
        c.daysTotal = cfgI("artifacts.commission.days", 3);
        c.daysLeft = c.daysTotal;
        c.status = "OPEN";
        c.postedDay = today();
        // Escrow: faction treasury or the poster's own balance.
        boolean paid;
        if (!c.factionId.isBlank()) {
            paid = factions.treasuryWithdraw(parseUuid(c.factionId), cost);
        } else {
            paid = vault.withdraw(poster.getUniqueId(), cost);
        }
        if (!paid) { data.commissionSeq--; return "The escrow could not be raised (" + (long) cost + " needed)."; }
        data.commissions.add(c);
        if (founding) data.foundingOffers.remove(c.factionId);
        companies.postToBoard(c.id, poster.getName(), cost,
                "Forging commission: " + nameWanted + " (" + classWanted + ")");
        save();
        return "Commission " + c.id + " posted — " + (long) cost + " escrowed, " + c.daysTotal
                + " day(s) at the forge once a smith takes it.";
    }

    public String cancelCommission(Player p, CommissionRec c) {
        if (c == null || !"OPEN".equals(c.status) && !"IN_PROGRESS".equals(c.status))
            return "That commission is not open.";
        boolean mine = c.posterKey.equals(p.getUniqueId().toString());
        if (!mine && !c.factionId.isBlank() && factions.available()) {
            FactionsHook.FactionInfo f = factions.byId(parseUuid(c.factionId));
            mine = f != null && f.isOfficer(p.getUniqueId());
        }
        if (!mine) return "Only the poster (or a faction officer) can cancel that commission.";
        c.status = "CANCELLED";
        refundCommission(c);
        save();
        return "Commission " + c.id + " cancelled; escrow refunded.";
    }

    private void refundCommission(CommissionRec c) {
        if (!c.factionId.isBlank() && factions.available()) {
            factions.treasuryDeposit(parseUuid(c.factionId), c.cost);
        } else {
            UUID poster = parseUuid(c.posterKey);
            if (poster != null) vault.deposit(poster, c.cost);
        }
    }

    /** A smith takes a commission: a citizen smith key, or a player fulfilling it personally (A3.1). */
    public String takeCommission(String smithKey, String smithName, double smithLevel, CommissionRec c) {
        if (c == null || !"OPEN".equals(c.status)) return "That commission is not open.";
        c.smithKey = smithKey;
        c.smithName = smithName;
        c.smithLevel = smithLevel;
        c.status = "IN_PROGRESS";
        save();
        return "Commission " + c.id + " is on the anvil — " + c.daysLeft + " day(s) of work.";
    }

    /** Delivery (daily cycle): the smith's level and the material tier set the starting fame band. */
    private void deliverCommission(CommissionRec c) {
        c.status = "DELIVERED";
        double mintStart = 5 + c.smithLevel * 3 + materialTier(c.material) * 2;
        UUID deliverTo = parseUuid(c.posterKey);
        ArtifactRec r = mint(c.nameWanted, c.classWanted, c.material, "COMMISSION",
                c.smithName.isBlank() ? "the smithy" : c.smithName,
                c.posterName, c.factionId.isBlank() ? "PERSON" : "FACTION",
                c.factionId.isBlank() ? c.posterKey : c.factionId, mintStart,
                "COMMISSIONED", "forged on commission " + c.id + " by " + c.smithName, deliverTo, null, "");
        c.artifactId = r.id;
        // The escrow pays the smith's side: a player smith is paid directly;
        // a citizen smith's fee settles to the poster's faction story (treasury
        // stays whole — the fee was the poster's own escrow, I5 transfer).
        UUID smithPlayer = parseUuid(c.smithKey);
        if (smithPlayer != null) vault.deposit(smithPlayer, c.cost);
        // A citizen smith's fee settles inside the smithy: the escrow is
        // consumed as the commission's price (a sink the poster agreed to,
        // never a faucet — nothing is created).
        plugin.getLogger().info("Commission " + c.id + " delivered: " + r.name + " (" + r.id + ").");
    }

    private static double materialTier(String material) {
        if (material == null) return 1;
        if (material.contains("NETHERITE")) return 4;
        if (material.contains("DIAMOND")) return 3;
        if (material.contains("GOLD")) return 2;
        return 1;
    }

    // ------------------------------------------------------------------
    // Display & undisplay (A6.2 / A8.1)
    // ------------------------------------------------------------------

    /**
     * Anchor an artifact on a display point. The item leaves the
     * holder's hand into the point's container and custody becomes
     * DISPLAYED. A captured artifact displayed by its captor gains
     * the TROPHY layer (A1.2/A8.3) and the TROPHY-DISPLAYED entry.
     */
    public String displayArtifact(Player p, ArtifactRec r, DisplayPointRec point) {
        if (point == null) return "No such display point.";
        if (!point.artifactId.isBlank()) return "That point already holds an artifact.";
        long inBuilding = data.displayPoints.stream()
                .filter(x -> x.buildingLabel.equals(point.buildingLabel) && !x.buildingLabel.isBlank()).count();
        if (!point.buildingLabel.isBlank() && inBuilding > cfgI("artifacts.display.points-per-building", 1))
            return "That building is at its display-point allowance.";
        ItemStack it = takeItemFromPlayer(p, r.id);
        if (it == null) return "You are not holding " + r.name + ".";
        if (!placeItemInPointContainer(point, it)) {
            p.getInventory().addItem(it);
            return "The point's container could not receive it — display needs a container block at the point.";
        }
        String before = r.state;
        point.artifactId = r.id;
        boolean rightful = isRightfulSide(r, p.getUniqueId().toString(), p.getUniqueId());
        setCustody(r, "DISPLAYED", "DISPLAY", point.id, "displayed at " + point.label, rightful || r.rightfulCustody);
        record(r, "DISPLAYED", p.getName(), "displayed at " + point.label, before);
        if (!r.rightfulCustody && !r.trophy) {
            r.trophy = true;
            record(r, "TROPHY-DISPLAYED", p.getName(), "the captor displays it as a trophy", before);
        }
        save();
        return r.name + " is anchored at " + point.label + ". Removing it now is a deliberate act — the ledger watches.";
    }

    /**
     * Un-display. The rightful custodian un-displays freely; anyone
     * else's successful removal IS the theft event (A8.1): STOLEN
     * entry, an aggravated Justice case under the victim faction's
     * code, and custody in unrightful hands.
     */
    public String undisplayArtifact(Player p, DisplayPointRec point) {
        if (point == null || point.artifactId.isBlank()) return "That point holds nothing.";
        ArtifactRec r = data.byId(point.artifactId);
        if (r == null) { point.artifactId = ""; save(); return "The point's record was stale; cleared."; }
        ItemStack it = takeItemFromPointContainer(point, r.id);
        if (it == null) return "The item is not in the point's container — reconciliation will sort the record.";
        point.artifactId = "";
        p.getInventory().addItem(it);
        String before = r.state;
        boolean rightful = isRightfulSide(r, p.getUniqueId().toString(), p.getUniqueId());
        setCustody(r, "HELD", "PLAYER", p.getUniqueId().toString(), "held by " + p.getName(), rightful);
        if (rightful) {
            record(r, "UNDISPLAYED", p.getName(), "taken down by its custodian", before);
            save();
            return r.name + " is back in your hands.";
        }
        recordTheft(r, p.getUniqueId().toString(), p.getName(), before, "taken from its display at " + point.label);
        save();
        return "You take " + r.name + " from its display. That was a deliberate act — the ledger has it, and so may a court.";
    }

    // ------------------------------------------------------------------
    // Theft (A8.1 / A8.2)
    // ------------------------------------------------------------------

    /**
     * Write the STOLEN entry and file the aggravated theft case
     * with Justice (evidence facts supplied; JusticeMath prices
     * them). Cross-border, the same act is also a grievance/casus
     * belli input — recorded in the entry; the CB machinery is
     * Factions/Faith's, cited (A8.2).
     */
    public void recordTheft(ArtifactRec r, String thiefKey, String thiefName, String custodyBefore, String circumstances) {
        record(r, "STOLEN", thiefName, circumstances + " (attribution: " + thiefName + ")", custodyBefore);
        r.rightfulCustody = false;
        UUID victimFaction = parseUuid(r.boundKind.equals("FACTION") ? r.boundId : "");
        if (victimFaction == null && !r.custodianId.isBlank()) victimFaction = parseUuid(r.custodianId);
        if (victimFaction != null && justice.available()) {
            String caseId = justice.recordArtifactTheft(victimFaction, thiefKey, thiefName);
            if (!caseId.isBlank())
                r.addEntry("HELD", today(), "", "Justice case " + caseId + " opened for the theft of " + r.name);
        }
    }

    // ------------------------------------------------------------------
    // Gift (A7.1)
    // ------------------------------------------------------------------

    /**
     * Offer a gift. Player-to-player gifts confirm on BOTH sides
     * (the recipient accepts from the hub or /artifact gift accept);
     * gifts to a citizen, line, faction or faith are one-sided —
     * the receiving institution's acceptance is standing policy.
     * REGALIA bound to a line is not the holder's to give outside
     * the line: the surface says so instead of failing silently.
     */
    public String giftArtifact(Player giver, ArtifactRec r, String recipientKey, String recipientLabel, boolean recipientIsPlayer) {
        if (!playerHolds(giver, r.id)) return "You are not holding " + r.name + ".";
        if ("REGALIA".equals(r.clazz) && "LINE".equals(r.boundKind) && !r.boundId.equals(recipientKey))
            return r.name + " is regalia bound to a line — it is not yours to give outside the line. Regalia moves by succession and capture (A7.2/A8.3).";
        if (recipientIsPlayer) {
            pendingGifts.put(r.id, giver.getUniqueId().toString());
            Player target = Bukkit.getPlayer(parseUuid(recipientKey));
            if (target != null) target.sendMessage("§6[Artifacts] " + giver.getName() + " offers you " + r.name
                    + " as a gift. /artifact giftaccept " + r.name + " — or the Transfer page of /artifact.");
            return "Gift offered. " + recipientLabel + " must confirm — player-to-player gifts confirm on both sides.";
        }
        ItemStack it = takeItemFromPlayer(giver, r.id);
        if (it == null) return "You are not holding " + r.name + ".";
        String before = r.state;
        setCustody(r, "VAULTED", "FACTION", recipientKey, "gifted to " + recipientLabel, true);
        record(r, "GIFTED", giver.getName(), "gifted to " + recipientLabel, before);
        // The physical item rests in the giver's faction vault story: hand it
        // back as a vaulted item the institution holds — deliver to the
        // recipient faction leader when online, else it stays with the giver
        // as the institution's vault-keeper.
        UUID leader = null;
        UUID fid = parseUuid(recipientKey);
        if (fid != null && factions.available()) {
            FactionsHook.FactionInfo f = factions.byId(fid);
            if (f != null) leader = f.leader();
        }
        Player leaderPlayer = leader != null ? Bukkit.getPlayer(leader) : null;
        if (leaderPlayer != null) leaderPlayer.getInventory().addItem(it);
        else giver.getInventory().addItem(it);
        save();
        return r.name + " is gifted to " + recipientLabel + " — a GIFTED entry in its provenance.";
    }

    public String acceptGift(Player recipient, ArtifactRec r) {
        String giverKey = pendingGifts.remove(r.id);
        if (giverKey == null) return "No gift of " + r.name + " is waiting for you.";
        Player giver = Bukkit.getPlayer(parseUuid(giverKey));
        if (giver == null) return "The giver is offline — the gift waits for their return.";
        ItemStack it = takeItemFromPlayer(giver, r.id);
        if (it == null) return "The giver no longer holds " + r.name + ".";
        recipient.getInventory().addItem(it);
        String before = r.state;
        setCustody(r, "HELD", "PLAYER", recipient.getUniqueId().toString(), "held by " + recipient.getName(), true);
        record(r, "GIFTED", giver.getName(), "gifted to " + recipient.getName(), before);
        save();
        return r.name + " is yours. Its provenance remembers the gift.";
    }

    public boolean hasPendingGift(String artifactId) { return pendingGifts.containsKey(artifactId); }

    // ------------------------------------------------------------------
    // Ransom (A7.3) — the plugin is the escrow
    // ------------------------------------------------------------------

    /**
     * Open a ransom offer. Default direction: the caller is the
     * rightful owner offering price-for-return (payer = caller,
     * payee = current custodian). With holderOpens=true the caller
     * is the custodian offering return-for-price (payer = owner).
     * The price anchor is RansomMath unless a price is named.
     */
    public String openRansom(Player caller, ArtifactRec r, String relation, Double namedPrice, boolean holderOpens) {
        if ("DESTROYED".equals(r.state)) return r.name + " is destroyed. There is nothing to ransom — only a successor to commission.";
        String callerKey = caller.getUniqueId().toString();
        String ownerKey = rightfulOwnerKey(r);
        String custodianKey = r.custodianId;
        RansomOfferRec o = new RansomOfferRec();
        o.id = "ran-" + (++data.ransomSeq);
        o.artifactId = r.id;
        o.openedBy = holderOpens ? "HOLDER" : "OWNER";
        o.relation = relation == null ? "LAWFUL_CAPTOR" : relation;
        o.price = namedPrice != null ? namedPrice : ransomPrice(r, o.relation);
        o.openedDay = today();
        if (holderOpens) {
            o.payerKey = ownerKey.isBlank() ? custodianKey : ownerKey;
            o.payeeKey = callerKey;
            o.receiverKey = o.payerKey;
        } else {
            o.payerKey = callerKey;
            o.payeeKey = custodianKey;
            o.receiverKey = callerKey;
        }
        o.payerName = callerKey.equals(o.payerKey) ? caller.getName() : labelOf(o.payerKey);
        o.payeeName = callerKey.equals(o.payeeKey) ? caller.getName() : labelOf(o.payeeKey);
        data.ransoms.add(o);
        save();
        return "Ransom offer " + o.id + " opened for " + r.name + " at " + (long) o.price
                + " (" + o.relation.toLowerCase(Locale.ROOT).replace('_', ' ') + "). Acceptance moves money and item together, through escrow.";
    }

    /**
     * Accept a ransom: money and item move in the same transaction
     * or not at all. The item must be physically reachable — in the
     * payee's hands, on a display point, or in a point container —
     * before any money moves; if it cannot be produced, the accept
     * fails with the offer still open and no coin spent.
     */
    public String acceptRansom(Player accepter, RansomOfferRec o) {
        if (o == null || !"OPEN".equals(o.status)) return "That offer is not open.";
        ArtifactRec r = data.byId(o.artifactId);
        if (r == null) return "The artifact is gone from the registry.";
        boolean party = accepter.getUniqueId().toString().equals(o.payerKey)
                || accepter.getUniqueId().toString().equals(o.payeeKey)
                || isRightfulSide(r, accepter.getUniqueId().toString(), accepter.getUniqueId());
        if (!party) return "You are not a party to that offer.";
        // 1) Locate the item first (escrow discipline: no item, no money).
        ItemStack item = null;
        Player payeePlayer = parseUuid(o.payeeKey) != null ? Bukkit.getPlayer(parseUuid(o.payeeKey)) : null;
        if (payeePlayer != null) item = takeItemFromPlayer(payeePlayer, r.id);
        DisplayPointRec point = data.pointHolding(r.id);
        if (item == null && point != null) item = takeItemFromPointContainer(point, r.id);
        if (item == null && playerHolds(accepter, r.id)) item = takeItemFromPlayer(accepter, r.id);
        if (item == null) return "The item itself cannot be produced right now — no money moved. The offer stays open.";
        // 2) Move the money payer -> payee; on any failure, put the item back and stop.
        if (!payKey(o.payerKey, o.price)) {
            returnItem(item, payeePlayer, point);
            return "The payer cannot raise " + (long) o.price + " — no money moved, the item stays where it was.";
        }
        if (!receiveKey(o.payeeKey, o.price)) {
            receiveKey(o.payerKey, o.price); // refund
            returnItem(item, payeePlayer, point);
            return "The payee could not receive — refunded in full, the item stays where it was.";
        }
        // 3) Deliver the item to the receiver and close the books.
        if (point != null) point.artifactId = "";
        UUID receiver = parseUuid(o.receiverKey);
        String before = r.state;
        Player receiverPlayer = receiver != null ? Bukkit.getPlayer(receiver) : null;
        if (receiverPlayer != null) {
            receiverPlayer.getInventory().addItem(item);
            setCustody(r, "HELD", "PLAYER", o.receiverKey, "held by " + labelOf(o.receiverKey), true);
        } else {
            setCustody(r, "ESCROW", "NONE", o.receiverKey, "ransomed; awaiting its receiver", true);
            if (accepter.getUniqueId().toString().equals(o.receiverKey)) accepter.getInventory().addItem(item);
            else if (payeePlayer != null) payeePlayer.getInventory().addItem(item);
            else accepter.getInventory().addItem(item);
        }
        r.trophy = false;
        o.status = "ACCEPTED";
        record(r, "RANSOMED", o.payeeName, "ransomed back to " + o.payerName + " for " + (long) o.price, before);
        String ev = ArtifactLogic.crownEventFor("RECOVERED", r.clazz);
        if (!ev.isBlank()) {
            UUID ownerFaction = parseUuid(r.boundKind.equals("FACTION") ? r.boundId : "");
            if (ownerFaction != null) fireCrownEvent("RECOVERED", r, ownerFaction, "ransomed home");
        }
        save();
        return r.name + " is ransomed home for " + (long) o.price + ". Money and item moved together — that is the escrow's whole promise.";
    }

    private void returnItem(ItemStack item, Player payeePlayer, DisplayPointRec point) {
        if (point != null && placeItemInPointContainer(point, item)) return;
        if (payeePlayer != null) { payeePlayer.getInventory().addItem(item); return; }
        // Last resort: the item rests with whoever ran the accept — custody
        // reconciliation will re-find it on the next scan.
    }

    public String declineRansom(Player p, RansomOfferRec o) {
        if (o == null || !"OPEN".equals(o.status)) return "That offer is not open.";
        o.status = "DECLINED";
        save();
        return "Offer " + o.id + " declined. Refusal is free and final for that offer — siege, theft-back and war remain the other negotiators.";
    }

    /** Pay from a key: a faction uuid pays from its treasury; a player uuid from Vault. */
    public boolean payKey(String key, double amount) {
        UUID id = parseUuid(key);
        if (id == null || amount <= 0) return amount <= 0;
        if (factions.available() && factions.byId(id) != null) return factions.treasuryWithdraw(id, amount);
        return vault.withdraw(id, amount);
    }

    public boolean receiveKey(String key, double amount) {
        UUID id = parseUuid(key);
        if (id == null || amount <= 0) return amount <= 0;
        if (factions.available() && factions.byId(id) != null) return factions.treasuryDeposit(id, amount);
        return vault.deposit(id, amount);
    }

    public String labelOf(String key) {
        if (key == null || key.isBlank()) return "no one";
        UUID id = parseUuid(key);
        if (id != null) {
            if (factions.available() && factions.byId(id) != null) return factionLabel(key);
            return playerLabel(id);
        }
        return key;
    }

    // ------------------------------------------------------------------
    // Inheritance (A7.2) — artifacts follow the LINE
    // ------------------------------------------------------------------

    /**
     * Settle one holder's artifacts at their death/reset. The route
     * is ArtifactLogic's waterfall (children, line head, faction
     * vault, LOST) — money's waterfall (NPCs 4.6.1) never sees an
     * artifact. Player heirs come from the heirs store
     * (designatedHeirOf, NPCs 28.11) when NPCs is present; a
     * pending inheritance waits for the heir's claim
     * (/artifact claim-inheritance) rather than teleporting items
     * out of the dead holder's story.
     */
    public List<String> settleInheritance(String holderKey, String heirKey, String lineHeadKey, String factionId) {
        List<String> out = new ArrayList<>();
        String heir = heirKey;
        UUID holderPlayer = parseUuid(holderKey);
        if ((heir == null || heir.isBlank()) && holderPlayer != null && npcs.available())
            heir = npcs.designatedHeirKeyOf(holderPlayer);
        for (ArtifactRec r : new ArrayList<>(data.custodyOf(holderKey))) {
            if ("DESTROYED".equals(r.state)) continue;
            String route = ArtifactLogic.inheritanceRoute(
                    heir != null && !heir.isBlank(), lineHeadKey != null && !lineHeadKey.isBlank(),
                    factionId != null && !factionId.isBlank());
            String before = r.state;
            switch (route) {
                case "CHILDREN" -> {
                    data.inheritancePending.put(r.id, heir);
                    out.add(r.name + " passes to the heir " + labelOf(heir) + " — awaiting their claim.");
                }
                case "LINE_HEAD" -> {
                    data.inheritancePending.put(r.id, lineHeadKey);
                    out.add(r.name + " passes to the line head — awaiting their claim.");
                }
                case "FACTION_VAULT" -> {
                    setCustody(r, "VAULTED", "FACTION", factionId, "in the vault of " + factionLabel(factionId), true);
                    if ("REGALIA".equals(r.clazz) && "LINE".equals(r.boundKind)) {
                        r.boundKind = "FACTION";
                        r.boundId = factionId;
                        out.add(r.name + ": the line is extinct — its regalia are now STATE regalia of " + factionLabel(factionId) + ".");
                    }
                    record(r, "INHERITED", "", "inherited by the faction vault on the death of " + labelOf(holderKey), before);
                    out.add(r.name + " rests in the faction vault.");
                }
                default -> {
                    setCustody(r, "LOST", "NONE", "", "lost on the death of " + labelOf(holderKey) + " — no institution to receive it", true);
                    r.state = "LOST";
                    record(r, "LOST", "", "no heir, no line, no faction — a dead dynasty's piece, waiting in the world", before);
                    out.add(r.name + " is LOST — the drowned king's crown is what this looks like two generations later.");
                }
            }
            if (route.equals("CHILDREN") || route.equals("LINE_HEAD"))
                record(r, "INHERITED", "", "inherited from " + labelOf(holderKey) + " (claim pending)", before);
        }
        save();
        return out;
    }

    /** The heir claims: custody transfers and, where the item is reachable, so does the item. */
    public String claimInheritance(Player heir) {
        List<String> claimed = new ArrayList<>();
        var it = data.inheritancePending.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!heir.getUniqueId().toString().equals(e.getValue())) continue;
            ArtifactRec r = data.byId(e.getKey());
            if (r == null) { it.remove(); continue; }
            // Physical delivery when the item is reachable: a display point
            // or the heir already holding it. Otherwise custody (the legal
            // fact) transfers and the item's whereabouts stay ledgered.
            DisplayPointRec point = data.pointHolding(r.id);
            if (point != null) {
                ItemStack item = takeItemFromPointContainer(point, r.id);
                if (item != null) { point.artifactId = ""; heir.getInventory().addItem(item); }
            }
            setCustody(r, "HELD", "PLAYER", heir.getUniqueId().toString(), "held by " + heir.getName(), true);
            it.remove();
            claimed.add(r.name);
        }
        save();
        if (claimed.isEmpty()) return "No inheritance awaits your claim.";
        return "You claim your inheritance: " + String.join(", ", claimed) + ". The ledgers record the line continuing.";
    }

    // ------------------------------------------------------------------
    // Capture vesting (A8.3, R4)
    // ------------------------------------------------------------------

    /**
     * An enemy picked up a dropped artifact: POSSESSION begins (or
     * continues). No provenance entry, no Crown event — capture is
     * not real until the vesting clock completes. Owner-side
     * recovery clears the clock with no capture history written.
     */
    public void notePossession(ArtifactRec r, UUID holderFaction, boolean holderIsEnemySide) {
        if (!holderIsEnemySide) {
            if (data.possession.remove(r.id) != null) save();
            return;
        }
        String cur = data.possession.get(r.id);
        String want = holderFaction + "|" + System.currentTimeMillis();
        if (cur == null || !cur.startsWith(holderFaction + "|")) {
            data.possession.put(r.id, want);
            save();
        }
    }

    /** Check every possession clock; vest the ones that completed (called on the minute tick + daily). */
    public void checkVesting() {
        double vestHours = cfg("artifacts.capture.vest-hours", 24);
        long now = System.currentTimeMillis();
        List<String> vested = new ArrayList<>();
        for (Map.Entry<String, String> e : data.possession.entrySet()) {
            String[] parts = e.getValue().split("\\|");
            if (parts.length != 2) continue;
            long since;
            try { since = Long.parseLong(parts[1]); } catch (NumberFormatException ex) { continue; }
            if (ArtifactLogic.captureVested(since, now, vestHours)) vested.add(e.getKey());
        }
        for (String artifactId : vested) {
            String[] parts = data.possession.remove(artifactId).split("\\|");
            ArtifactRec r = data.byId(artifactId);
            if (r == null || "DESTROYED".equals(r.state)) continue;
            UUID captor = parseUuid(parts[0]);
            String before = r.state;
            r.trophy = false; // trophy begins if they DISPLAY it; capture itself is the fact
            setCustody(r, r.state, r.custodianKind, r.custodianId, r.custodianLabel, false);
            record(r, "CAPTURED", factionLabel(parts[0]), "captured in war by " + factionLabel(parts[0])
                    + " — possession vested after a full day in enemy hands", before);
            if (captor != null) fireCrownEvent("CAPTURED", r, captor, "captured from its owner");
            UUID ownerFaction = parseUuid(r.boundKind.equals("FACTION") ? r.boundId : "");
            if (ownerFaction != null && !ownerFaction.equals(captor))
                fireCrownEvent("CAPTURED", r, ownerFaction, "its regalia was captured");
            plugin.getLogger().info("Capture vested: " + r.name + " is now lawfully captured by " + factionLabel(parts[0]) + ".");
        }
        if (!vested.isEmpty()) save();
    }

    // ------------------------------------------------------------------
    // The rite of preservation (A9.3, R2)
    // ------------------------------------------------------------------

    /**
     * Begin the rite: cathedral-tier venue of the artifact's bound
     * faith (for REGALIA, the owning faction's state-faith
     * cathedral; for an unbound masterwork, any cathedral), a
     * lawful holder presenting it (a thief cannot sanctify stolen
     * goods), heavy consumed cost — treasury money plus rare
     * materials burned at the altar — and preparation days on the
     * daily cycle. The effect lands when preparation completes:
     * indestructible forever, still stealable.
     */
    public String startRite(Player holder, ArtifactRec r, String templeLabel) {
        if (r.sanctified) return r.name + " is already preserved. The rite is one-way, and it is done.";
        if (!faith.available()) return "No Faith, no rite — the rite of preservation is an officiated temple act (A9.3).";
        if (!playerHolds(holder, r.id)) return "You must present " + r.name + " yourself — the lawful holder brings it to the altar.";
        if (!r.rightfulCustody) return "A thief cannot sanctify stolen goods. The rite refuses unrightful hands.";
        String venueFaith = "";
        if ("FAITH".equals(r.boundKind)) venueFaith = r.boundId;
        else if ("FACTION".equals(r.boundKind)) {
            UUID fid = parseUuid(r.boundId);
            if (fid != null) venueFaith = faith.stateFaithOf(fid);
        }
        if (!faith.isCathedral(venueFaith, templeLabel))
            return templeLabel + " is not a cathedral of the right faith in Faith's registry — the rite needs a cathedral-tier temple (A9.3).";
        double cost = cfg("artifacts.rite.cost", 2500);
        Material mat = Material.matchMaterial(cfgS("artifacts.rite.material", "NETHERITE_INGOT"));
        int count = cfgI("artifacts.rite.material-count", 4);
        if (mat != null && !holder.getInventory().contains(mat, count))
            return "The altar wants " + count + "x " + mat.name() + " burned with the offering — you do not carry them.";
        if (!vault.withdraw(holder.getUniqueId(), cost))
            return "The rite costs " + (long) cost + ", consumed. Your balance cannot carry it.";
        if (mat != null) holder.getInventory().removeItem(new ItemStack(mat, count));
        data.ritePending.put(r.id, cfgI("artifacts.rite.material-days", 7));
        save();
        return "The rite begins at " + templeLabel + ": " + (long) cost + " and the offerings are consumed. "
                + cfgI("artifacts.rite.material-days", 7) + " day(s) of preparation — when they pass, " + r.name + " cannot be destroyed. It can still be stolen.";
    }

    // ------------------------------------------------------------------
    // Destruction (A9.1) — real, priced, remembered
    // ------------------------------------------------------------------

    /**
     * An artifact item died to the world (or to a custodian's aim).
     * The record closes, the provenance takes its final entry, the
     * Annals record it, Crown takes REGALIA_DESTROYED where
     * applicable. Destruction of a CAPTURED or STOLEN artifact by
     * its non-owner custodian is treated as DELIBERATE — the
     * system's worst ledger act, parallel to executing a
     * privileged hostage (NPCs 28.14).
     */
    public void onArtifactDestroyed(ArtifactRec r, String cause, String actorKey, String actorName) {
        if ("DESTROYED".equals(r.state)) return;
        String before = r.state;
        boolean deliberate = actorKey != null && !r.rightfulCustody;
        r.state = "DESTROYED";
        r.custodianKind = "NONE";
        record(r, "DESTROYED", actorName == null ? "" : actorName,
                "destroyed by " + cause + (deliberate ? " — DELIBERATE: a non-owner custodian destroyed what was not theirs; the worst ledger act this system has" : ""), before);
        data.possession.remove(r.id);
        DisplayPointRec point = data.pointHolding(r.id);
        if (point != null) point.artifactId = "";
        UUID ownerFaction = parseUuid(r.boundKind.equals("FACTION") ? r.boundId : "");
        if (ownerFaction != null) fireCrownEvent("DESTROYED", r, ownerFaction, "destroyed by " + cause);
        if (deliberate && ownerFaction != null && justice.available())
            justice.recordArtifactTheft(ownerFaction, actorKey, actorName);
        save();
        plugin.getLogger().warning("Artifact DESTROYED: " + r.name + " by " + cause + (deliberate ? " (deliberate)" : "") + ". No resurrection — a successor may be commissioned.");
    }

    // ------------------------------------------------------------------
    // Custody events (A2.2) — pickup / drop / scan
    // ------------------------------------------------------------------

    /** A player picked up a bound item: custody follows the item. War context decides possession vs simple holding. */
    public void onPickup(Player p, String artifactId) {
        ArtifactRec r = data.byId(artifactId);
        if (r == null || "DESTROYED".equals(r.state)) return;
        dropShield.remove(artifactId);
        String before = r.state;
        boolean wasDisplayedOrVaulted = "DISPLAYED".equals(before) || "VAULTED".equals(before);
        boolean rightful = isRightfulSide(r, p.getUniqueId().toString(), p.getUniqueId());
        // Enemy possession clock (A8.3): only meaningful across a war line.
        UUID myFaction = null, ownerFaction = parseUuid(r.boundKind.equals("FACTION") ? r.boundId : "");
        if (factions.available()) {
            FactionsHook.FactionInfo f = factions.factionOf(p.getUniqueId());
            if (f != null) myFaction = f.id();
        }
        boolean enemy = myFaction != null && ownerFaction != null && !myFaction.equals(ownerFaction)
                && factions.atWarBetween(myFaction, ownerFaction);
        setCustody(r, "HELD", "PLAYER", p.getUniqueId().toString(), "held by " + p.getName(), rightful || (r.rightfulCustody && !enemy));
        if (enemy) notePossession(r, myFaction, true);
        else notePossession(r, null, false);
        if (wasDisplayedOrVaulted && !rightful && !"IN_TRANSIT".equals(before)) {
            // Taken out of an anchored display or a vault by unrightful hands:
            // the theft event (container-close scans land here too).
            recordTheft(r, p.getUniqueId().toString(), p.getName(), before, "taken from " + before.toLowerCase(Locale.ROOT) + " custody");
        } else if ("LOST".equals(before)) {
            record(r, "RECOVERED", p.getName(), "found by " + p.getName() + " — a LOST artifact returns to the world's knowledge", before);
            if (ownerFaction != null && rightful) fireCrownEvent("RECOVERED", r, ownerFaction, "recovered");
        } else {
            r.addEntry("HELD", today(), p.getName(), "taken up by " + p.getName());
        }
        save();
    }

    /** A bound item was dropped: IN-TRANSIT, with the extended despawn shield armed (A9.1). */
    public void onDrop(Player p, String artifactId) {
        ArtifactRec r = data.byId(artifactId);
        if (r == null || "DESTROYED".equals(r.state)) return;
        dropShield.put(artifactId, System.currentTimeMillis());
        setCustody(r, "IN_TRANSIT", "DROPPED", p.getWorld().getName(), "dropped in " + p.getWorld().getName(), r.rightfulCustody);
        r.addEntry("HELD", today(), p.getName(), "dropped by " + p.getName());
        save();
    }

    /** The despawn shield: true while a bound dropped item is inside its extended window. */
    public boolean despawnShielded(String artifactId) {
        Long since = dropShield.get(artifactId);
        if (since == null) return false;
        return System.currentTimeMillis() - since < cfg("artifacts.despawn-minutes", 30) * 60_000.0;
    }

    public void clearDropShield(String artifactId) { dropShield.remove(artifactId); }

    /**
     * Scan one online player's inventory: refresh custody sightings
     * and feed the dupe detector. Returns artifactId -> instance
     * sightings across ALL online players when called via
     * reconcileSightings; this per-player pass just refreshes
     * lastSeen for what the player carries.
     */
    public void scanPlayer(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            String id = boundIdOf(it);
            if (id == null) continue;
            ArtifactRec r = data.byId(id);
            if (r != null && !"DESTROYED".equals(r.state)) r.lastSeenDay = today();
        }
    }

    // ------------------------------------------------------------------
    // The daily reconciliation (A6.3) + audit (A11.4)
    // ------------------------------------------------------------------

    /**
     * One reconciliation pass: dupe detection across online
     * inventories (I1 — dupes DELETED, R3), LOST transitions past
     * the threshold (A9.2), capture vesting, commission progress,
     * rite preparation, and prestige republication (a log line —
     * the publication itself is the API). Returns a short report
     * for the admin audit surface.
     */
    public String reconcile() {
        List<String> notes = new ArrayList<>();
        // -- dupe detection (I1/A2.3): sightings across online players.
        Map<String, List<Player>> sightings = new LinkedHashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            scanPlayer(p);
            for (ItemStack it : p.getInventory().getContents()) {
                String id = boundIdOf(it);
                if (id != null) sightings.computeIfAbsent(id, k -> new ArrayList<>()).add(p);
            }
        }
        List<ArtifactLogic.Instance> instances = new ArrayList<>();
        for (Map.Entry<String, List<Player>> e : sightings.entrySet()) {
            ArtifactRec r = data.byId(e.getKey());
            long since = (r == null ? today() : r.custodySinceDay) * 86_400_000L;
            for (Player p : e.getValue()) instances.add(new ArtifactLogic.Instance(e.getKey(), "player:" + p.getUniqueId(), since));
        }
        Map<String, List<String>> deletions = ArtifactLogic.duplicateDeletions(instances);
        for (Map.Entry<String, List<String>> e : deletions.entrySet()) {
            ArtifactRec r = data.byId(e.getKey());
            for (String instanceKey : e.getValue()) {
                UUID holder = parseUuid(instanceKey.substring("player:".length()));
                Player p = holder != null ? Bukkit.getPlayer(holder) : null;
                if (p != null) takeItemFromPlayer(p, e.getKey());
                if (r != null) record(r, "DUPE-DELETED", "reconciliation",
                        "a duplicate bound instance was deleted from " + (p != null ? p.getName() : instanceKey)
                                + " — the instance with the older custody chain keeps the binding (R3)", r.state);
                notes.add("dupe deleted: " + (r != null ? r.name : e.getKey()));
            }
        }
        // -- LOST transitions (A9.2).
        long lostAfter = cfgI("artifacts.lost-after-days", 14);
        for (ArtifactRec r : data.artifacts) {
            if ("LOST".equals(r.state) || "DESTROYED".equals(r.state)) continue;
            if (today() - r.lastSeenDay > lostAfter) {
                String before = r.state;
                String lastCustody = r.custodianLabel;
                r.state = "LOST";
                record(r, "LOST", "", "unseen past the threshold; last known custody: " + lastCustody, before);
                notes.add("lost: " + r.name);
            }
        }
        // -- capture vesting (A8.3).
        checkVesting();
        // -- commissions progress on the daily cycle (A3.1).
        for (CommissionRec c : new ArrayList<>(data.commissions)) {
            if (!"IN_PROGRESS".equals(c.status)) continue;
            if (--c.daysLeft <= 0) { deliverCommission(c); notes.add("commission delivered: " + c.id); }
        }
        // -- rite preparation (A9.3).
        var riteIt = data.ritePending.entrySet().iterator();
        while (riteIt.hasNext()) {
            var e = riteIt.next();
            int left = e.getValue() - 1;
            if (left > 0) { e.setValue(left); continue; }
            riteIt.remove();
            ArtifactRec r = data.byId(e.getKey());
            if (r != null && !"DESTROYED".equals(r.state)) {
                r.sanctified = true;
                record(r, "SANCTIFIED", "", "the rite of preservation completed — indestructible, still stealable", r.state);
                notes.add("sanctified: " + r.name);
            }
        }
        save();
        return notes.isEmpty() ? "Reconciliation clean — no dupes, no losses, nothing due." : String.join("; ", notes);
    }

    /** Admin audit (A11.4): reconciliation on demand + counts by class/state (the console status pattern). */
    public String audit() {
        String rec = reconcile();
        Map<String, Integer> byState = new LinkedHashMap<>(), byClass = new LinkedHashMap<>();
        for (ArtifactRec r : data.artifacts) {
            byState.merge(r.state, 1, Integer::sum);
            byClass.merge(r.clazz, 1, Integer::sum);
        }
        return "Artifacts: " + data.artifacts.size() + " records | by class " + byClass + " | by state " + byState
                + " | commissions " + data.commissions.size() + " | ransoms open "
                + data.ransoms.stream().filter(o -> "OPEN".equals(o.status)).count()
                + " | display points " + data.displayPoints.size() + " || " + rec;
    }

    // ------------------------------------------------------------------
    // Scheduler: the 04:00 America/Detroit daily cycle (A6.3)
    // ------------------------------------------------------------------

    public void startScheduler() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                ZoneId zone = ZoneId.of(cfgS("timezone", "America/Detroit"));
                LocalTime reset = LocalTime.parse(cfgS("daily-reset-time", "04:00"));
                ZonedDateTime nowZ = ZonedDateTime.now(zone);
                String todayStr = DayBoundary.serviceDate(nowZ, reset).toString();
                if (!todayStr.equals(data.lastDailyDate) && !nowZ.toLocalTime().isBefore(reset)) {
                    // Audit sweep 1.0.1 (MED-7): the watermark is stamped ONLY
                    // after the cycle body succeeds. An exception leaves
                    // lastDailyDate untouched (logged, not marked done), so
                    // the cycle retries on the next tick instead of silently
                    // skipping the rest of the day.
                    try {
                        String report = reconcile();
                        plugin.getLogger().info("ArgutusArtifacts daily reconciliation: " + report);
                        data.lastDailyDate = todayStr;
                        save();
                    } catch (Exception cycleError) {
                        plugin.getLogger().warning("ArgutusArtifacts daily cycle failed (watermark NOT stamped, will retry): "
                                + cycleError.getMessage());
                    }
                }
                checkVesting();
            } catch (Exception e) {
                plugin.getLogger().warning("Artifacts daily tick failed: " + e.getMessage());
            }
        }, 1200L, 1200L);
    }
}
