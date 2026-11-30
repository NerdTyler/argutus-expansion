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
import com.argutus.artifacts.logic.ParityRules;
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
    // artifactId -> ParityRules gift record "giverKey|recipientKey" — the
    // recipient is recorded so acceptance can be gated to them (1.0.2, V1).
    private final Map<String, String> pendingGifts = new HashMap<>();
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

    // The five parsed maps below are parsed ONCE and cached on the
    // manager (1.0.12). The plugin has no config-reload path —
    // config.yml is read at enable and a restart builds a fresh
    // manager with it — so a parse cannot go stale inside an
    // enable. Before the cache, every hub row rebuilt these
    // maps for every figure it printed (nine builds per row,
    // seven of them config-section scans; see displayFigures).
    // The returned maps are the cached parses: read-only for
    // callers. Scalar cfg() reads stay live, as everywhere else
    // in the suite.

    private Map<String, Double> fameWeightsCache;
    private Map<String, Double> fameMultipliersCache;
    private Map<String, Double> prestigeBasesCache;
    private Map<String, Double> ransomBasesCache;
    private Map<String, Double> relationFactorsCache;

    public Map<String, Double> fameWeights() {
        if (fameWeightsCache == null) {
            Map<String, Double> out = new LinkedHashMap<>();
            var sec = plugin.getConfig().getConfigurationSection("artifacts.fame.weights");
            if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
            out.putIfAbsent("DEFAULT", 1.0);
            fameWeightsCache = out;
        }
        return fameWeightsCache;
    }

    public Map<String, Double> fameMultipliers() {
        if (fameMultipliersCache == null) {
            Map<String, Double> out = new LinkedHashMap<>();
            var sec = plugin.getConfig().getConfigurationSection("artifacts.prestige.fame-multipliers");
            if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
            out.putIfAbsent("KNOWN", 1.0);
            fameMultipliersCache = out;
        }
        return fameMultipliersCache;
    }

    public Map<String, Double> prestigeBases() {
        if (prestigeBasesCache == null) {
            Map<String, Double> out = new LinkedHashMap<>();
            out.put("REGALIA", cfg("artifacts.prestige.regalia", 10));
            out.put("RELIC", cfg("artifacts.prestige.relic", 8));
            out.put("MASTERWORK", cfg("artifacts.prestige.masterwork", 5));
            out.put("PRIZE", cfg("artifacts.prestige.prize", 5));
            out.put("TROPHY", cfg("artifacts.prestige.trophy", 3));
            prestigeBasesCache = out;
        }
        return prestigeBasesCache;
    }

    public Map<String, Double> ransomBases() {
        if (ransomBasesCache == null) {
            Map<String, Double> out = new LinkedHashMap<>();
            out.put("REGALIA", cfg("artifacts.ransom.regalia-base", 500));
            out.put("RELIC", cfg("artifacts.ransom.relic-base", 400));
            out.put("MASTERWORK", cfg("artifacts.ransom.masterwork-base", 150));
            out.put("PRIZE", cfg("artifacts.ransom.prize-base", 150));
            out.put("TROPHY", cfg("artifacts.ransom.trophy-base", 150));
            ransomBasesCache = out;
        }
        return ransomBasesCache;
    }

    public Map<String, Double> relationFactors() {
        if (relationFactorsCache == null) {
            Map<String, Double> out = new LinkedHashMap<>();
            var sec = plugin.getConfig().getConfigurationSection("artifacts.ransom.relation-factors");
            if (sec != null) for (String k : sec.getKeys(false)) out.put(k.toUpperCase(Locale.ROOT), sec.getDouble(k));
            out.putIfAbsent("LAWFUL_CAPTOR", 1.0);
            relationFactorsCache = out;
        }
        return relationFactorsCache;
    }

    /** The one fame-score computation (A5/A10 inputs), shared by every figure below. */
    private double fameScoreOf(ArtifactRec r) {
        return FameMath.score(fameWeights(), r.entryKinds(), r.holders.size(),
                Math.max(0, today() - r.mintDay), r.mintBandStart,
                cfg("artifacts.fame.holder-bonus", 2), cfg("artifacts.fame.age-bonus-per-day", 0.1),
                cfg("artifacts.fame.age-bonus-cap", 20));
    }

    private FameMath.Band bandOf(double score) {
        return FameMath.band(score, cfg("artifacts.fame.band-known", 25),
                cfg("artifacts.fame.band-renowned", 60), cfg("artifacts.fame.band-legendary", 120));
    }

    public FameMath.Band fameBand(ArtifactRec r) { return bandOf(fameScoreOf(r)); }

    public double fameScore(ArtifactRec r) { return fameScoreOf(r); }

    /** The A5.1a publication for one artifact in its current custody. */
    public double prestigeWeight(ArtifactRec r) { return prestigeWeight(r, fameBand(r)); }

    private double prestigeWeight(ArtifactRec r, FameMath.Band band) {
        double base = PrestigeMath.classBase(r.clazz, r.trophy, prestigeBases());
        return PrestigeMath.weight(base, band, fameMultipliers(), r.state, r.rightfulCustody,
                cfg("artifacts.prestige.stolen-factor", 0.5),
                cfg("artifacts.prestige.display-multiplier", 1.0), cfg("artifacts.prestige.held-multiplier", 0.6),
                cfg("artifacts.prestige.vault-multiplier", 0.3), cfg("artifacts.prestige.transit-multiplier", 0.3));
    }

    /**
     * The four figures a hub row prints for one artifact — fame
     * band, fame score, prestige weight and the LAWFUL_CAPTOR
     * ransom anchor — computed in ONE pass (1.0.12): the fame
     * score is evaluated once and shared by the other three,
     * where the row used to evaluate it four times (once per
     * figure, through fameBand). The values are exactly
     * fameBand / fameScore / prestigeWeight /
     * ransomPrice(r, "LAWFUL_CAPTOR") — one home for the row's
     * arithmetic, no number changed.
     */
    public record DisplayFigures(FameMath.Band band, double score, double prestigeWeight, double ransomAnchor) {}

    public DisplayFigures displayFigures(ArtifactRec r) {
        double score = fameScoreOf(r);
        FameMath.Band band = bandOf(score);
        return new DisplayFigures(band, score, prestigeWeight(r, band), ransomPrice(r, "LAWFUL_CAPTOR", band));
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
        // The display-point location map is built only when some
        // artifact actually rests at a display point (1.0.12):
        // relicAtLocation consults the map solely for DISPLAY
        // custody, so with nothing displayed the map cannot
        // change the answer and is skipped (null is the data
        // layer's "no display locations" input, as its tests pin).
        Map<String, String> pointLocations = null;
        for (ArtifactRec r0 : data.artifacts) {
            if (!"DISPLAY".equals(r0.custodianKind)) continue;
            pointLocations = new HashMap<>();
            for (DisplayPointRec p : data.displayPoints) pointLocations.put(p.id, p.locationKey());
            break;
        }
        ArtifactRec r = data.relicAtLocation(locRef, pointLocations);
        return r == null || r.boundId.isBlank() ? null : r.boundId;
    }

    public double ransomPrice(ArtifactRec r, String relation) { return ransomPrice(r, relation, fameBand(r)); }

    private double ransomPrice(ArtifactRec r, String relation, FameMath.Band band) {
        return RansomMath.price(RansomMath.classBase(r.clazz, ransomBases()), band,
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
     * What posting a commission of this class would escrow —
     * the quote the GUI draft shows BEFORE the click (1.0.8,
     * GUI-flow fix L3: the founding banner promised the seeded
     * discount and the flow never showed a number at all).
     * postCommission charges exactly this.
     */
    public double commissionQuote(FactionsHook.FactionInfo f, String classWanted, boolean forFaction) {
        String cls = classWanted == null ? "" : classWanted.trim().toUpperCase(Locale.ROOT);
        double base = cfg("artifacts.commission.base-cost", 300);
        boolean founding = forFaction && "REGALIA".equals(cls) && foundingEligible(f);
        return founding ? base * cfg("artifacts.commission.founding-discount", 0.5) : base;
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
        // 1.0.6 (pre-deploy audit PD-2): the class is validated HERE,
        // in the manager both legs share. The GUI draft can only ever
        // produce MASTERWORK / REGALIA / PRIZE, but the text leg passed
        // any token straight through and delivery minted it — RELIC
        // included, a class whose only legitimate mint is Faith
        // canonization (A3.2). The class is also normalised here, so
        // both legs store the same value for the same ask.
        String cls = classWanted == null ? "" : classWanted.trim().toUpperCase(Locale.ROOT);
        if (!ParityRules.isCommissionClass(cls))
            return "No forge takes a commission for that class — a commission's class is MASTERWORK, REGALIA or PRIZE.";
        double cost = commissionQuote(f, cls, forFaction);
        boolean founding = forFaction && "REGALIA".equals(cls) && foundingEligible(f);
        CommissionRec c = new CommissionRec();
        c.id = "com-" + (++data.commissionSeq);
        c.posterKey = poster.getUniqueId().toString();
        c.posterName = poster.getName();
        c.factionId = forFaction && f != null ? f.id().toString() : "";
        c.nameWanted = nameWanted;
        c.material = material == null || material.isBlank() ? "IRON_SWORD" : material.toUpperCase(Locale.ROOT);
        c.classWanted = cls;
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
                "Forging commission: " + nameWanted + " (" + cls + ")");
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
    /**
     * May this player use this display point at all? The point's
     * owner only — the player themselves, or their faction for a
     * faction point (ParityRules.pointInScope). The GUI Display
     * page renders nothing else; the manager now speaks the same
     * rule so the text leg cannot resolve its way past it
     * (1.0.2 parity fix V4).
     */
    public boolean canUsePoint(Player p, DisplayPointRec point) {
        if (p == null || point == null) return false;
        var f = factions.available() ? factions.factionOf(p.getUniqueId()) : null;
        return ParityRules.pointInScope(point.ownerKey, p.getUniqueId().toString(),
                f != null ? f.id().toString() : null);
    }

    public String displayArtifact(Player p, ArtifactRec r, DisplayPointRec point) {
        if (point == null) return "No such display point.";
        if (!canUsePoint(p, point)) return "That display point is not yours or your faction's to use.";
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
        // The point gate is the OWNER's (V4); the artifact-side theft
        // semantics below are untouched — un-displaying an artifact
        // that is not rightfully yours FROM YOUR OWN point is still
        // the A8.1 theft act, exactly as the GUI leg has it.
        if (!canUsePoint(p, point)) return "That display point is not yours or your faction's to use.";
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
            pendingGifts.put(r.id, ParityRules.giftRecord(giver.getUniqueId().toString(), recipientKey));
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
        String record = pendingGifts.get(r.id);
        if (record == null) return "No gift of " + r.name + " is waiting for you.";
        // Two-sided means the RECIPIENT's side (A7.1): the giver cannot
        // accept their own gift, and no third party can take one addressed
        // to someone else (1.0.2 parity fix V1 — the check used to be
        // "a gift exists", whoever asked).
        if (!ParityRules.canAcceptGift(record, recipient.getUniqueId().toString()))
            return "That gift of " + r.name + " is not addressed to you — a gift confirms on its recipient's side.";
        String giverKey = ParityRules.giftGiverOf(record);
        Player giver = Bukkit.getPlayer(parseUuid(giverKey));
        if (giver == null) return "The giver is offline — the gift waits for their return.";
        ItemStack it = takeItemFromPlayer(giver, r.id);
        if (it == null) return "The giver no longer holds " + r.name + ".";
        // Consumed only once the item has actually moved — a failed
        // acceptance (giver offline / no longer holding) leaves the
        // offer standing, as its own refusal messages promise.
        pendingGifts.remove(r.id);
        recipient.getInventory().addItem(it);
        String before = r.state;
        setCustody(r, "HELD", "PLAYER", recipient.getUniqueId().toString(), "held by " + recipient.getName(), true);
        record(r, "GIFTED", giver.getName(), "gifted to " + recipient.getName(), before);
        save();
        return r.name + " is yours. Its provenance remembers the gift.";
    }

    public boolean hasPendingGift(String artifactId) { return pendingGifts.containsKey(artifactId); }

    /** The recorded giver key of a pending player-to-player gift, "" when none is pending. */
    public String pendingGiftGiver(String artifactId) {
        String rec = pendingGifts.get(artifactId);
        return rec == null ? "" : ParityRules.giftGiverOf(rec);
    }

    /** The recorded recipient key of a pending player-to-player gift, "" when none is pending. */
    public String pendingGiftRecipient(String artifactId) {
        String rec = pendingGifts.get(artifactId);
        return rec == null ? "" : ParityRules.giftRecipientOf(rec);
    }

    // ------------------------------------------------------------------
    // Ransom (A7.3) — the plugin is the escrow
    // ------------------------------------------------------------------

    /**
     * Open a ransom offer. Default direction: the caller is the
     * rightful owner offering price-for-return (payer = caller,
     * payee = current custodian). With holderOpens=true the caller
     * is the custodian offering return-for-price (payer = owner).
     * The price anchor is RansomMath unless a price is named.
     *
     * The open is gated HERE, in the manager (1.0.3 re-audit fix
     * N1 — ParityRules.canOpenRansom): only the custodian or the
     * rightful side may open, the parties the GUI Transfer page
     * exposes opens to. Before 1.0.3 this method checked nothing
     * about the caller, so the text leg let any third party open
     * an offer on any artifact — and stamped it openedBy "OWNER"
     * besides. The recorded direction is likewise derived from
     * the caller's actual role (ParityRules.opensAsHolder), so
     * openedBy is true by construction on both legs.
     *
     * 1.0.4 (parity closure check): the gate's rightful term is
     * additionally guarded by a non-blank rightful owner. For an
     * UNBOUND artifact isRightfulSide returns true for anyone
     * (the A1.2 custody rule), which in 1.0.3 still let any
     * stranger open an unbound artifact's ransom as its "OWNER";
     * an unbound artifact's ransom is now the custodian's alone
     * to open. The A1.2 rule itself is untouched everywhere it
     * governs custody.
     *
     * 1.0.6 (pre-deploy audit PD-3/PD-4): the offer's terms are
     * validated in this method as well — the relation must be
     * one of the priced three and a named price must be
     * positive (ParityRules.isPricedRelation /
     * validNamedPrice), the rules the GUI draft enforced by
     * construction while the text leg enforced neither.
     */
    public String openRansom(Player caller, ArtifactRec r, String relation, Double namedPrice, boolean holderOpens) {
        if ("DESTROYED".equals(r.state)) return r.name + " is destroyed. There is nothing to ransom — only a successor to commission.";
        String callerKey = caller.getUniqueId().toString();
        boolean custodian = callerKey.equals(r.custodianId);
        String ownerKey = rightfulOwnerKey(r);
        // 1.0.4 (closure check): the rightful term is guarded by a
        // non-blank owner — isRightfulSide's A1.2 blank-owner rule
        // ("whoever holds it, holds it") is custody law, not a
        // ransom credential: unguarded, any stranger counted as
        // the rightful side of an UNBOUND artifact and could open
        // its ransom stamped "OWNER". The hub's row predicate
        // already carried this condition; the manager now does too.
        boolean rightful = ParityRules.ransomRightful(
                isRightfulSide(r, callerKey, caller.getUniqueId()), ownerKey);
        if (!ParityRules.canOpenRansom(callerKey, r.custodianId, rightful, ownerKey))
            return "A ransom offer for " + r.name + " is the holder's or the rightful owner's to open — you are neither.";
        // 1.0.6 (pre-deploy audit PD-4 + PD-3): the offer's TERMS are
        // validated here too, on the far side of the gate. The GUI
        // draft enforces both by construction — its relation comes
        // only from the three priced rows and its price only from a
        // capture requiring v > 0 — while the text leg stored any
        // relation token verbatim (pricing at the default factor 1.0,
        // a state the GUI cannot produce) and passed any parsed price
        // through, zero and negative included, which payKey treats as
        // success: the item moved for no money. The relation is
        // normalised here so both legs record the same value.
        String rel = relation == null ? "LAWFUL_CAPTOR" : relation.trim().toUpperCase(Locale.ROOT);
        if (!ParityRules.isPricedRelation(rel))
            return "No ransom runs on that relation — the priced relations are LAWFUL_CAPTOR, WAR_CAPTIVE and THIEF_FENCE.";
        if (!ParityRules.validNamedPrice(namedPrice))
            return "A ransom price must be positive — name a price above zero, or none and the anchor stands.";
        boolean asHolder = ParityRules.opensAsHolder(custodian, rightful, holderOpens);
        String custodianKey = r.custodianId;
        // The recorded direction, computed before the record exists
        // so the refusal below mints nothing (1.0.11).
        String payerKey, payeeKey, receiverKey;
        if (asHolder) {
            payerKey = ownerKey.isBlank() ? custodianKey : ownerKey;
            payeeKey = callerKey;
            receiverKey = payerKey;
        } else {
            payerKey = callerKey;
            payeeKey = custodianKey;
            receiverKey = callerKey;
        }
        // 1.0.11 (shipped-code full-audit fix N2): refuse an offer
        // whose payer and payee are the same key. The holder
        // direction lands there whenever the caller is custodian
        // AND the rightful side — every unbound piece they hold
        // (blank owner: the payer falls back to the custodian) and
        // any PERSON-bound piece they hold. The accept gate makes
        // such an offer unanswerable in fact (the only party is
        // the opener, and the opener may never accept), yet it
        // rendered as awaiting "the other side" — there is none.
        // No money could move wrongly; this is state honesty, and
        // the refusal names the shape instead of minting an inert
        // offer.
        if (ParityRules.ransomSelfPriced(payerKey, payeeKey))
            return "No ransom can open for " + r.name + " — you are both its holder and its rightful side, "
                    + "so the payer and the payee would be the same purse and no one could ever answer it. "
                    + "It is already yours: keep it, gift it, or display it.";
        RansomOfferRec o = new RansomOfferRec();
        o.id = "ran-" + (++data.ransomSeq);
        o.artifactId = r.id;
        o.openedBy = asHolder ? "HOLDER" : "OWNER";
        // 1.0.8 (GUI-flow fix L2): stamp WHO opened it. openedBy
        // has always recorded only the direction; with no opener
        // identity on the record, the accept path could not tell
        // the opener from the counterparty — and let them accept
        // their own offer (see acceptRansom).
        o.openerKey = callerKey;
        o.relation = rel;
        o.price = namedPrice != null ? namedPrice : ransomPrice(r, o.relation);
        o.openedDay = today();
        o.payerKey = payerKey;
        o.payeeKey = payeeKey;
        o.receiverKey = receiverKey;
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
    /**
     * The ransom offers a player may BROWSE: every OPEN offer they
     * are a party to under the one party test ({@link #isRansomParty})
     * — payer, payee, or the artifact's rightful side. Both browse
     * legs (the GUI Transfer rows and /artifact ransom list) read
     * this set (1.0.6, pre-deploy audit PD-1). They used to read a
     * payer/payee-only data filter, so a rightful-side party — a
     * faction officer on a faction-keyed offer — could accept or
     * decline by text yet never saw the offer in their Transfer
     * page. Display only: the accept/decline gate is unchanged.
     */
    public List<RansomOfferRec> ransomOffersFor(Player p) {
        List<RansomOfferRec> out = new ArrayList<>();
        if (p == null) return out;
        for (RansomOfferRec o : data.ransoms)
            if ("OPEN".equals(o.status) && isRansomParty(p, o)) out.add(o);
        return out;
    }

    /**
     * The one party test for ransom offers (ParityRules.isRansomParty):
     * payer, payee, or the artifact's rightful side. Accept and decline
     * both gate on it, in the GUI and in text (1.0.2 parity fix V3 —
     * decline used to gate on nothing).
     *
     * 1.0.5 (N1-family follow-on): the rightful term is composed
     * through the same blank-owner guard the 1.0.4 fix put on the
     * ransom-OPEN gate (ParityRules.ransomRightful, via the 5-arg
     * isRansomParty). Unguarded, isRightfulSide's A1.2 rule handed
     * any caller a true rightful read on an UNBOUND artifact, so a
     * stranger counted as a party and could accept or decline an
     * existing offer — killing or intercepting a negotiation that
     * was never theirs. An unbound artifact's parties are now only
     * the parties the offer itself names: its payer and its payee.
     * Bound artifacts compose exactly as before.
     */
    public boolean isRansomParty(Player p, RansomOfferRec o) {
        if (p == null || o == null) return false;
        ArtifactRec r = data.byId(o.artifactId);
        String key = p.getUniqueId().toString();
        boolean rightful = r != null && isRightfulSide(r, key, p.getUniqueId());
        return ParityRules.isRansomParty(key, o.payerKey, o.payeeKey, rightful,
                r == null ? null : rightfulOwnerKey(r));
    }

    /**
     * The player key that OPENED an offer (1.0.8, GUI-flow fix
     * L2): the identity stamped at open, or — for offers opened
     * before the stamp existed — derived from the recorded
     * direction (ParityRules.ransomOpenerKey reads openedBy at
     * last). Blank when the opener cannot be identified — and a
     * blank opener makes the offer unanswerable at accept time
     * (1.0.9, the fail-closed gate in acceptRansom).
     */
    public String ransomOpenerKey(RansomOfferRec o) {
        if (o == null) return "";
        return ParityRules.ransomOpenerKey(o.openerKey, o.openedBy, o.payerKey, o.payeeKey);
    }

    public String acceptRansom(Player accepter, RansomOfferRec o) {
        if (o == null || !"OPEN".equals(o.status)) return "That offer is not open.";
        ArtifactRec r = data.byId(o.artifactId);
        if (r == null) return "The artifact is gone from the registry.";
        if (!isRansomParty(accepter, o)) return "You are not a party to that offer.";
        // 1.0.8 (GUI-flow fix L2): the opener may never accept
        // their own offer — acceptance is the OTHER side's act,
        // the mirror of the gift rule 1.0.2 pinned. Ungated, a
        // holder opened at a self-named price and accepted in the
        // same breath, charging the rightful owner's balance; an
        // owner opened at 1 coin and accepted, taking the item.
        // The GUI rendered the self-accept button without a
        // warning, and the text leg reached the same hole. The
        // gate sits HERE, in the manager both legs share, keyed
        // on the opener identity openRansom now stamps (derived
        // from openedBy for pre-1.0.8 offers).
        // 1.0.9 (GUI-flow re-audit N2): the gate FAILS CLOSED —
        // ParityRules.ransomAcceptRefused also refuses when the
        // opener cannot be positively identified at all (a
        // pre-stamp legacy offer with neither openerKey nor
        // openedBy recorded). Such an offer is unanswerable: it
        // may be declined, never accepted, because either party
        // could be its opener and both exploit shapes run
        // through opposite parties. The parties decline it and
        // open a fresh, stamped offer.
        String openerKey = ransomOpenerKey(o);
        if (ParityRules.ransomAcceptRefused(accepter.getUniqueId().toString(), openerKey)) {
            if (openerKey == null || openerKey.isBlank())
                return "This offer predates the opener stamp — the books cannot say who opened it, so no one may accept it: either side could be its opener. Decline it and open a fresh offer; the new one is stamped.";
            return "An offer is the other side's to accept — you opened this one. It stands until they answer it, or decline it.";
        }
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
        // Same party gate as accept (1.0.2 parity fix V3): an offer is
        // the parties' business — a stranger who learns its (sequential)
        // id cannot kill it from the text leg, exactly as the GUI leg,
        // which only ever renders parties' offers, already implied.
        if (!isRansomParty(p, o)) return "You are not a party to that offer — it is not yours to refuse.";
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
        double cost = riteCost();
        Material mat = riteMaterial();
        int count = riteMaterialCount();
        if (mat != null && !holder.getInventory().contains(mat, count))
            return "The altar wants " + count + "x " + mat.name() + " burned with the offering — you do not carry them.";
        if (!vault.withdraw(holder.getUniqueId(), cost))
            return "The rite costs " + (long) cost + ", consumed. Your balance cannot carry it.";
        if (mat != null) holder.getInventory().removeItem(new ItemStack(mat, count));
        data.ritePending.put(r.id, riteDays());
        save();
        return "The rite begins at " + templeLabel + ": " + (long) cost + " and the offerings are consumed. "
                + riteDays() + " day(s) of preparation — when they pass, " + r.name + " cannot be destroyed. It can still be stolen.";
    }

    // The rite's price, as named accessors (1.0.8, GUI-flow fix
    // L1): the GUI confirm page and the hub lore quote THESE, and
    // startRite charges THESE — one source, so the price a player
    // reads is the price the altar takes. Before 1.0.8 the flow
    // showed no number anywhere and disclosed the amounts only
    // in the result message, after consumption.

    /** The rite's money cost (config artifacts.rite.cost). */
    public double riteCost() { return cfg("artifacts.rite.cost", 2500); }

    /** The material burned at the altar (config artifacts.rite.material); null if unmatched. */
    public Material riteMaterial() { return Material.matchMaterial(cfgS("artifacts.rite.material", "NETHERITE_INGOT")); }

    /** How many of the material burn (config artifacts.rite.material-count). */
    public int riteMaterialCount() { return cfgI("artifacts.rite.material-count", 4); }

    /** Preparation days before the effect lands (config artifacts.rite.material-days). */
    public int riteDays() { return cfgI("artifacts.rite.material-days", 7); }

    /** The rite's full price in one line — the confirm page's wording and the hub's. */
    public String ritePriceLine() {
        Material mat = riteMaterial();
        return (long) riteCost() + " coins" + (mat == null ? "" : " + " + riteMaterialCount() + "x " + mat.name())
                + ", consumed · " + riteDays() + " day(s) of preparation";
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
        if (ArtifactLogic.isTheft(before, rightful, false)) {
            // Taken out of an anchored display or a vault by unrightful hands:
            // the theft event (container-close scans land here too). The
            // classification is ArtifactLogic.isTheft (A8.1) — no lawful
            // channel explains a bare pickup.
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
     * Scan one online player's inventory (join-time, A2.2): refresh
     * lastSeen for what the player carries. The daily dupe sweep
     * across ALL online players lives in reconcile(), which folds
     * this same refresh into its single sightings walk (1.0.12).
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
        // One walk per inventory (1.0.12): the sightings collection and
        // scanPlayer's lastSeen refresh read the same slots, so they
        // share the pass — each bound slot pays one boundIdOf + one
        // byId instead of two of each.
        Map<String, List<Player>> sightings = new LinkedHashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (ItemStack it : p.getInventory().getContents()) {
                String id = boundIdOf(it);
                if (id == null) continue;
                sightings.computeIfAbsent(id, k -> new ArrayList<>()).add(p);
                ArtifactRec r = data.byId(id);
                if (r != null && !"DESTROYED".equals(r.state)) r.lastSeenDay = today();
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
