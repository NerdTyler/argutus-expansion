package com.argutus.schemes.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §S1: a SCHEME is a persisted operation record — schemer faction,
 * authorizer (the signing player, or DIRECTOR for an NPC faction
 * under §S10), type, target faction + target object, agent asset,
 * stage, accumulated progress/exposure, funding source, started
 * day, state.
 *
 * States: RUNNING → (READY → EXECUTED) | ABORTED | EXPOSED | SPENT.
 * EXECUTED records ride the §S9.2 exposure tail before SPENT.
 *
 * The R59 execution signature lives here: executionMode +
 * authorizerKey + signedDay are recorded at initiation, in BOTH
 * forms, and are part of what the evidence tail can find.
 *
 * The R56 overt-bribe fields live here too: when a SWAY scheme's
 * target is a PLAYER, bribeState walks OFFERED → ACCEPTED |
 * REFUSED | REPORTED and the sealed record (offer, price, ask,
 * outcome) persists on the scheme record itself.
 */
public final class SchemeRec {
    public String id = "";
    public String type = "";              // SchemeMath.Type name
    public String state = "RUNNING";      // RUNNING | READY | EXECUTED | ABORTED | EXPOSED | SPENT
    public UUID schemerFaction;
    public String schemerName = "";
    public UUID targetFaction;            // null only for an UNSPECIFIED hunt
    public String targetName = "";
    /** claim key (FABRICATE) / citizen key (SWAY, ASSASSINATION) / "" (UNDERMINE, HUNT). */
    public String targetObject = "";
    public String targetObjectName = "";
    public boolean targetIsPlayer;        // SWAY overt-bribe path (R56); assassination rejects this (§S7.1)
    public String authorizerKey = "";     // player UUID string, or "DIRECTOR"
    public String authorizerName = "";
    public String executionMode = "CONFIRM_AT_READY"; // R59: CONFIRM_AT_READY | PRE_AUTHORIZED
    public long signedDay;
    public String assetKind = "CITIZEN_AGENT";        // CITIZEN_AGENT | PLAYER_PERSONAL
    public String assetKey = "";          // citizen key of the planted agent, or the authorizer's UUID
    public String assetName = "";
    public boolean assetBurned;
    public double progress;
    public double exposure;
    public double loyaltyDrift;           // SWAY: accumulated drift toward the schemer (§S5)
    public boolean turned;                // SWAY citizen resolved TURNED at READY
    public String claimQuality = "";      // FABRICATE at execution: CRUDE | PLAUSIBLE | COMPELLING
    public String mintedClaimId = "";     // FABRICATE: the Crown claim record this scheme minted
    public boolean blind;                 // HUNT posture (R60)
    public boolean npcSchemer;
    public boolean flavorOnly;            // §S10 NPC→player offensive flavor: never advances, never effects
    public int unpaidDays;
    public long startedDay;
    public long readyDay;
    public long executedDay;
    public long endedDay;
    public String endReason = "";
    // R56 overt bribe (SWAY vs player)
    public String bribeState = "";        // "" | OFFERED | ACCEPTED | REFUSED | REPORTED
    public double bribePrice;
    public String bribeAsk = "";          // DEFECT | STAND_DOWN | LISTENING_POST
    public String bribeTargetPlayer = ""; // player UUID string the offer was delivered to

    public SchemeRec() {}

    public boolean active() { return "RUNNING".equals(state) || "READY".equals(state); }
    public boolean isHunt() { return "HUNT".equals(type); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("type", type); m.put("state", state);
        m.put("schemerFaction", String.valueOf(schemerFaction));
        m.put("schemerName", schemerName);
        m.put("targetFaction", targetFaction == null ? "" : targetFaction.toString());
        m.put("targetName", targetName);
        m.put("targetObject", targetObject); m.put("targetObjectName", targetObjectName);
        m.put("targetIsPlayer", targetIsPlayer);
        m.put("authorizerKey", authorizerKey); m.put("authorizerName", authorizerName);
        m.put("executionMode", executionMode); m.put("signedDay", signedDay);
        m.put("assetKind", assetKind); m.put("assetKey", assetKey); m.put("assetName", assetName);
        m.put("assetBurned", assetBurned);
        m.put("progress", progress); m.put("exposure", exposure); m.put("loyaltyDrift", loyaltyDrift);
        m.put("turned", turned); m.put("claimQuality", claimQuality); m.put("mintedClaimId", mintedClaimId);
        m.put("blind", blind); m.put("npcSchemer", npcSchemer); m.put("flavorOnly", flavorOnly);
        m.put("unpaidDays", unpaidDays);
        m.put("startedDay", startedDay); m.put("readyDay", readyDay);
        m.put("executedDay", executedDay); m.put("endedDay", endedDay); m.put("endReason", endReason);
        m.put("bribeState", bribeState); m.put("bribePrice", bribePrice);
        m.put("bribeAsk", bribeAsk); m.put("bribeTargetPlayer", bribeTargetPlayer);
        return m;
    }

    public static SchemeRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        SchemeRec r = new SchemeRec();
        r.id = Codec.str(m.get("id"), "");
        r.type = Codec.str(m.get("type"), "");
        r.state = Codec.str(m.get("state"), "RUNNING");
        try { r.schemerFaction = UUID.fromString(Codec.str(m.get("schemerFaction"), "")); }
        catch (Exception e) { return null; }
        r.schemerName = Codec.str(m.get("schemerName"), "");
        String tf = Codec.str(m.get("targetFaction"), "");
        if (!tf.isBlank()) { try { r.targetFaction = UUID.fromString(tf); } catch (Exception ignored) {} }
        r.targetName = Codec.str(m.get("targetName"), "");
        r.targetObject = Codec.str(m.get("targetObject"), "");
        r.targetObjectName = Codec.str(m.get("targetObjectName"), "");
        r.targetIsPlayer = Codec.bool(m.get("targetIsPlayer"), false);
        r.authorizerKey = Codec.str(m.get("authorizerKey"), "");
        r.authorizerName = Codec.str(m.get("authorizerName"), "");
        r.executionMode = Codec.str(m.get("executionMode"), "CONFIRM_AT_READY");
        r.signedDay = Codec.lng(m.get("signedDay"), 0);
        r.assetKind = Codec.str(m.get("assetKind"), "CITIZEN_AGENT");
        r.assetKey = Codec.str(m.get("assetKey"), "");
        r.assetName = Codec.str(m.get("assetName"), "");
        r.assetBurned = Codec.bool(m.get("assetBurned"), false);
        r.progress = Codec.dbl(m.get("progress"), 0);
        r.exposure = Codec.dbl(m.get("exposure"), 0);
        r.loyaltyDrift = Codec.dbl(m.get("loyaltyDrift"), 0);
        r.turned = Codec.bool(m.get("turned"), false);
        r.claimQuality = Codec.str(m.get("claimQuality"), "");
        r.mintedClaimId = Codec.str(m.get("mintedClaimId"), "");
        r.blind = Codec.bool(m.get("blind"), false);
        r.npcSchemer = Codec.bool(m.get("npcSchemer"), false);
        r.flavorOnly = Codec.bool(m.get("flavorOnly"), false);
        r.unpaidDays = (int) Codec.lng(m.get("unpaidDays"), 0);
        r.startedDay = Codec.lng(m.get("startedDay"), 0);
        r.readyDay = Codec.lng(m.get("readyDay"), 0);
        r.executedDay = Codec.lng(m.get("executedDay"), 0);
        r.endedDay = Codec.lng(m.get("endedDay"), 0);
        r.endReason = Codec.str(m.get("endReason"), "");
        r.bribeState = Codec.str(m.get("bribeState"), "");
        r.bribePrice = Codec.dbl(m.get("bribePrice"), 0);
        r.bribeAsk = Codec.str(m.get("bribeAsk"), "");
        r.bribeTargetPlayer = Codec.str(m.get("bribeTargetPlayer"), "");
        return r;
    }
}
