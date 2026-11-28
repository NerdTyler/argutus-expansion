package com.argutus.tournaments.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * §T13: one TOURNAMENT record — a called event (§T3). The call
 * commits grounds, date, formats, purse seed (escrowed at call
 * time) and entry modes in one action. States: UPCOMING (called,
 * entries open) -> READY (brackets drawn) -> IN_PROGRESS ->
 * COMPLETED; SUSPENDED is a pause, never a cancellation (§T6);
 * CANCELLED only by host decision before the first bout or by
 * §T10 evacuation / admin void, always with full refunds (§T7).
 *
 * Formats: melee, archery (target), archery-duel, team-melee,
 * grand-melee. Per-format flags ride in lists: feeFormats (FEE
 * entry mode), deathmatchFormats (R27 opt-in player-only card),
 * prizeFormats (§T12 champion's prize enabled).
 * bookOperator: "SYSTEM" (grounds book, cut burned) or a company
 * UUID string (licensed book, cut kept) — ruling R30, both exist.
 */
public final class TournamentRec {
    public String id = "";
    public UUID hostFaction;
    public String hostName = "";
    public String groundsId = "";       // designated ARENA id/name via the NPCs designation path (§T2)
    public String groundsName = "";
    public int groundsTier = 1;         // §T2: catalog/designated = 1, great-project arena = 2
    public String world = "";
    public double groundsX, groundsY, groundsZ;
    public long eventDay;               // epoch day of the event (lead-time-days after the call, §T3)
    public long calledAtMillis;
    public String state = "UPCOMING";
    public final List<String> formats = new ArrayList<>();
    public final List<String> feeFormats = new ArrayList<>();
    public final List<String> deathmatchFormats = new ArrayList<>();
    public final List<String> prizeFormats = new ArrayList<>();
    public String kitMode = "HOST";     // HOST | OPEN (§T5 kit law, per call)
    public double seedPerFormat;        // treasury seed per format, escrowed at call (§T3)
    public double artifactPremiumPerFormat;
    public String bookOperator = "SYSTEM";
    public final List<String> barredFactions = new ArrayList<>();   // host's barred list, faction UUID strings (§T4)
    public final List<String> invitedFactions = new ArrayList<>();  // R28: war enemies admitted only by invitation
    public final List<String> drawnFormats = new ArrayList<>();     // formats whose brackets are drawn (withdrawal = forfeit after)
    public double bookHandle;           // total stakes taken across all pools (Annals, §T8)
    public boolean firstBoutFought;
    // Settlement idempotency (1.0.1, audit CRIT-2): a format's purse is
    // computed ONCE from the actual escrow (seed + escrowed/forfeited
    // fees + premium) at first settlement, recorded here, and the
    // format is marked settled BEFORE any coin moves — a repeat
    // settle (admin command, reload after a crash) is a no-op and can
    // never mint a second purse.
    public final List<String> settledFormats = new ArrayList<>();
    public final Map<String, Double> formatPurses = new LinkedHashMap<>();

    public TournamentRec() {}

    public boolean deathmatch(String format) { return deathmatchFormats.contains(format); }
    public boolean feeCharged(String format) { return feeFormats.contains(format); }
    public boolean prizeEnabled(String format) { return prizeFormats.contains(format); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("hostFaction", String.valueOf(hostFaction));
        m.put("hostName", hostName);
        m.put("groundsId", groundsId);
        m.put("groundsName", groundsName);
        m.put("groundsTier", groundsTier);
        m.put("world", world);
        m.put("groundsX", groundsX); m.put("groundsY", groundsY); m.put("groundsZ", groundsZ);
        m.put("eventDay", eventDay);
        m.put("calledAtMillis", calledAtMillis);
        m.put("state", state);
        m.put("formats", new ArrayList<>(formats));
        m.put("feeFormats", new ArrayList<>(feeFormats));
        m.put("deathmatchFormats", new ArrayList<>(deathmatchFormats));
        m.put("prizeFormats", new ArrayList<>(prizeFormats));
        m.put("kitMode", kitMode);
        m.put("seedPerFormat", seedPerFormat);
        m.put("artifactPremiumPerFormat", artifactPremiumPerFormat);
        m.put("bookOperator", bookOperator);
        m.put("barredFactions", new ArrayList<>(barredFactions));
        m.put("invitedFactions", new ArrayList<>(invitedFactions));
        m.put("drawnFormats", new ArrayList<>(drawnFormats));
        m.put("bookHandle", bookHandle);
        m.put("firstBoutFought", firstBoutFought);
        m.put("settledFormats", new ArrayList<>(settledFormats));
        m.put("formatPurses", new LinkedHashMap<>(formatPurses));
        return m;
    }

    public static TournamentRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        TournamentRec r = new TournamentRec();
        r.id = String.valueOf(m.get("id"));
        try { r.hostFaction = UUID.fromString(String.valueOf(m.get("hostFaction"))); } catch (Exception e) { return null; }
        r.hostName = Codec.str(m.get("hostName"), "");
        r.groundsId = Codec.str(m.get("groundsId"), "");
        r.groundsName = Codec.str(m.get("groundsName"), "");
        r.groundsTier = Codec.integer(m.get("groundsTier"), 1);
        r.world = Codec.str(m.get("world"), "");
        r.groundsX = Codec.dbl(m.get("groundsX"), 0); r.groundsY = Codec.dbl(m.get("groundsY"), 0); r.groundsZ = Codec.dbl(m.get("groundsZ"), 0);
        r.eventDay = Codec.lng(m.get("eventDay"), 0);
        r.calledAtMillis = Codec.lng(m.get("calledAtMillis"), 0);
        r.state = Codec.str(m.get("state"), "UPCOMING");
        strList(m.get("formats"), r.formats);
        strList(m.get("feeFormats"), r.feeFormats);
        strList(m.get("deathmatchFormats"), r.deathmatchFormats);
        strList(m.get("prizeFormats"), r.prizeFormats);
        r.kitMode = Codec.str(m.get("kitMode"), "HOST");
        r.seedPerFormat = Codec.dbl(m.get("seedPerFormat"), 0);
        r.artifactPremiumPerFormat = Codec.dbl(m.get("artifactPremiumPerFormat"), 0);
        r.bookOperator = Codec.str(m.get("bookOperator"), "SYSTEM");
        strList(m.get("barredFactions"), r.barredFactions);
        strList(m.get("invitedFactions"), r.invitedFactions);
        strList(m.get("drawnFormats"), r.drawnFormats);
        r.bookHandle = Codec.dbl(m.get("bookHandle"), 0);
        r.firstBoutFought = Boolean.TRUE.equals(m.get("firstBoutFought"));
        strList(m.get("settledFormats"), r.settledFormats);
        if (m.get("formatPurses") instanceof Map<?, ?> purses)
            for (var e : purses.entrySet()) r.formatPurses.put(String.valueOf(e.getKey()), Codec.dbl(e.getValue(), 0));
        return r;
    }

    static void strList(Object o, List<String> into) {
        if (o instanceof List<?> l) for (Object e : l) if (e != null) into.add(String.valueOf(e));
    }
}
