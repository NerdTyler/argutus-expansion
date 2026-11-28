package com.argutus.schemes.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A scheme-addressable person: a named citizen of the §25.9 politics
 * cast (leader / heir / senior officer / notable) or — for the R56
 * overt-bribe path only — a PLAYER officer. The registry is the
 * seam-bridge for the Phase 9 NPCs politics cast: when ArgutusNPCs
 * exposes its cast reflectively the manager syncs from it; until
 * then notables are registered through the admin surface and the
 * record shape is the contract.
 *
 * playerUuid != null marks a PLAYER: assassination validation
 * rejects the record as a victim (§S7.1) and SWAY routes to the
 * overt bribe (§S5/R56) — a player's loyalty value is never drifted.
 */
public final class NotableRec {
    public String key = "";               // citizen key ("npc:<id>") or player UUID string
    public String name = "";
    public UUID faction;
    public String roleClass = "NOTABLE";  // LEADER | HEIR | OFFICER | NOTABLE | CIVILIAN
    public String playerUuid = "";        // non-blank = a player character
    public boolean kinToAuthorizerLine;   // §S5 immunity input (§28.11/§28.13 bloodline seam)
    public boolean accreditedAmbassador;  // §S5 immunity (§28.12)
    public boolean privilegedHostage;     // §S5 immunity (§28.14)
    public boolean alive = true;
    public boolean turned;
    public UUID turnedTo;                 // faction the turned officer now serves as an asset
    public double loyaltyToSchemer;       // §S5 drift accumulator (citizens only)
    public long inoculatedUntilDay;       // per-officer marker; court-wide window lives in SchemesData

    public NotableRec() {}

    public boolean isPlayer() { return playerUuid != null && !playerUuid.isBlank(); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key); m.put("name", name);
        m.put("faction", faction == null ? "" : faction.toString());
        m.put("roleClass", roleClass); m.put("playerUuid", playerUuid);
        m.put("kin", kinToAuthorizerLine); m.put("ambassador", accreditedAmbassador);
        m.put("hostage", privilegedHostage); m.put("alive", alive); m.put("turned", turned);
        m.put("turnedTo", turnedTo == null ? "" : turnedTo.toString());
        m.put("loyaltyToSchemer", loyaltyToSchemer);
        m.put("inoculatedUntilDay", inoculatedUntilDay);
        return m;
    }

    public static NotableRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("key") == null) return null;
        NotableRec r = new NotableRec();
        r.key = Codec.str(m.get("key"), "");
        r.name = Codec.str(m.get("name"), "");
        String f = Codec.str(m.get("faction"), "");
        if (!f.isBlank()) { try { r.faction = UUID.fromString(f); } catch (Exception ignored) {} }
        r.roleClass = Codec.str(m.get("roleClass"), "NOTABLE");
        r.playerUuid = Codec.str(m.get("playerUuid"), "");
        r.kinToAuthorizerLine = Codec.bool(m.get("kin"), false);
        r.accreditedAmbassador = Codec.bool(m.get("ambassador"), false);
        r.privilegedHostage = Codec.bool(m.get("hostage"), false);
        r.alive = Codec.bool(m.get("alive"), true);
        r.turned = Codec.bool(m.get("turned"), false);
        String tt = Codec.str(m.get("turnedTo"), "");
        if (!tt.isBlank()) { try { r.turnedTo = UUID.fromString(tt); } catch (Exception ignored) {} }
        r.loyaltyToSchemer = Codec.dbl(m.get("loyaltyToSchemer"), 0);
        r.inoculatedUntilDay = Codec.lng(m.get("inoculatedUntilDay"), 0);
        return r;
    }
}
