package com.argutus.tournaments.store;

import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.PayoutRec;
import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The whole per-server Tournaments state as a pure in-memory model
 * (no Bukkit types) so the codec stays unit-testable (house
 * pattern). TournamentsStore persists it to tournaments.yml (§T13:
 * TOURNAMENT / ENTRANT / BOUT / BOOK records). Renown is NOT here —
 * it lives in the shared store (RenownData, ruling R32).
 *
 * String ledgers:
 *   bookLedger:   the book's PUBLIC ledger lines (§T9 — every stake
 *                 and settlement; Justice J3 evidence reads it)
 *   refereeFlags: §T11 referee flag evidence lines (a flag is an
 *                 evidence record, not a verdict)
 *   pendingPrizes: personKey -> §T12 prize description awaiting
 *                 delivery to an offline winner
 */
public final class TournamentsData {
    public final List<TournamentRec> tournaments = new ArrayList<>();
    public final List<EntrantRec> entrants = new ArrayList<>();
    public final List<BoutRec> bouts = new ArrayList<>();
    public final List<StakeRec> stakes = new ArrayList<>();
    public final List<PayoutRec> pendingPayouts = new ArrayList<>();
    public final List<String> bookLedger = new ArrayList<>();
    public final List<String> refereeFlags = new ArrayList<>();
    public final Map<String, String> pendingPrizes = new LinkedHashMap<>();

    public String lastDailyDate = "";
    public int tournamentSeq, entrantSeq, boutSeq, stakeSeq, payoutSeq;

    // ---- lookups ----

    public TournamentRec tournamentById(String id) {
        if (id == null) return null;
        for (TournamentRec r : tournaments) if (id.equals(r.id)) return r;
        return null;
    }

    /** Find by id or by a unique id prefix (command convenience). */
    public TournamentRec tournamentByRef(String ref) {
        TournamentRec exact = tournamentById(ref);
        if (exact != null || ref == null) return exact;
        TournamentRec found = null;
        for (TournamentRec r : tournaments) if (r.id.startsWith(ref)) {
            if (found != null) return null; // ambiguous
            found = r;
        }
        return found;
    }

    public BoutRec boutById(String id) {
        if (id == null) return null;
        for (BoutRec r : bouts) if (id.equals(r.id)) return r;
        return null;
    }

    public List<EntrantRec> entrantsOf(String tournamentId, String format) {
        List<EntrantRec> out = new ArrayList<>();
        for (EntrantRec r : entrants)
            if (r.tournamentId.equals(tournamentId) && (format == null || r.format.equals(format))) out.add(r);
        return out;
    }

    /**
     * Entry fees still escrowed on this card — the purse's fee
     * component (§T7). One concept, one home (1.0.11 quality):
     * pre-1.0.11 the hub's two purse lines and the text upcoming
     * list each re-derived this sum inline.
     */
    public double escrowedFees(String tournamentId) {
        double sum = 0;
        for (EntrantRec r : entrants)
            if (r.tournamentId.equals(tournamentId) && r.feeState.equals("ESCROWED")) sum += r.feePaid;
        return sum;
    }

    public EntrantRec entrantOf(String tournamentId, String format, String personKey) {
        for (EntrantRec r : entrants)
            if (r.tournamentId.equals(tournamentId) && r.format.equals(format) && r.personKey.equals(personKey)
                    && !r.status.equals("WITHDRAWN")) return r;
        return null;
    }

    public List<BoutRec> boutsOf(String tournamentId, String format) {
        List<BoutRec> out = new ArrayList<>();
        for (BoutRec r : bouts)
            if (r.tournamentId.equals(tournamentId) && (format == null || r.format.equals(format))) out.add(r);
        return out;
    }

    public List<StakeRec> stakesOfPool(String poolKey) {
        List<StakeRec> out = new ArrayList<>();
        for (StakeRec r : stakes) if (r.poolKey.equals(poolKey)) out.add(r);
        return out;
    }

    public List<StakeRec> stakesOfBettor(String bettorKey) {
        List<StakeRec> out = new ArrayList<>();
        for (StakeRec r : stakes) if (r.bettorKey.equals(bettorKey)) out.add(r);
        return out;
    }

    public List<TournamentRec> hostedBy(UUID factionId) {
        List<TournamentRec> out = new ArrayList<>();
        if (factionId == null) return out;
        for (TournamentRec r : tournaments) if (factionId.equals(r.hostFaction)) out.add(r);
        return out;
    }

    /** Active (not completed/cancelled) tournaments — the truce and suspension checks read these. */
    public List<TournamentRec> active() {
        List<TournamentRec> out = new ArrayList<>();
        for (TournamentRec r : tournaments)
            if (!r.state.equals("COMPLETED") && !r.state.equals("CANCELLED")) out.add(r);
        return out;
    }

    // ---- codec ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> l1 = new ArrayList<>(); tournaments.forEach(r -> l1.add(r.toMap())); m.put("tournaments", l1);
        List<Map<String, Object>> l2 = new ArrayList<>(); entrants.forEach(r -> l2.add(r.toMap())); m.put("entrants", l2);
        List<Map<String, Object>> l3 = new ArrayList<>(); bouts.forEach(r -> l3.add(r.toMap())); m.put("bouts", l3);
        List<Map<String, Object>> l4 = new ArrayList<>(); stakes.forEach(r -> l4.add(r.toMap())); m.put("stakes", l4);
        m.put("bookLedger", new ArrayList<>(bookLedger));
        m.put("refereeFlags", new ArrayList<>(refereeFlags));
        m.put("pendingPrizes", new LinkedHashMap<>(pendingPrizes));
        m.put("lastDailyDate", lastDailyDate);
        m.put("tournamentSeq", tournamentSeq);
        m.put("entrantSeq", entrantSeq);
        m.put("boutSeq", boutSeq);
        m.put("stakeSeq", stakeSeq);
        List<Map<String, Object>> l5 = new ArrayList<>(); pendingPayouts.forEach(r -> l5.add(r.toMap())); m.put("payouts", l5);
        m.put("payoutSeq", payoutSeq);
        return m;
    }

    public static TournamentsData fromMap(Map<String, Object> m) {
        TournamentsData d = new TournamentsData();
        if (m == null) return d;
        for (Map<String, Object> r : mapList(m.get("tournaments"))) { TournamentRec x = TournamentRec.fromMap(r); if (x != null) d.tournaments.add(x); }
        for (Map<String, Object> r : mapList(m.get("entrants"))) { EntrantRec x = EntrantRec.fromMap(r); if (x != null) d.entrants.add(x); }
        for (Map<String, Object> r : mapList(m.get("bouts"))) { BoutRec x = BoutRec.fromMap(r); if (x != null) d.bouts.add(x); }
        for (Map<String, Object> r : mapList(m.get("stakes"))) { StakeRec x = StakeRec.fromMap(r); if (x != null) d.stakes.add(x); }
        strList(m.get("bookLedger"), d.bookLedger);
        strList(m.get("refereeFlags"), d.refereeFlags);
        if (m.get("pendingPrizes") instanceof Map<?, ?> map)
            for (var e : map.entrySet()) d.pendingPrizes.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
        d.lastDailyDate = m.get("lastDailyDate") == null ? "" : String.valueOf(m.get("lastDailyDate"));
        d.tournamentSeq = intOf(m.get("tournamentSeq"));
        d.entrantSeq = intOf(m.get("entrantSeq"));
        d.boutSeq = intOf(m.get("boutSeq"));
        d.stakeSeq = intOf(m.get("stakeSeq"));
        for (Map<String, Object> r : mapList(m.get("payouts"))) { PayoutRec x = PayoutRec.fromMap(r); if (x != null) d.pendingPayouts.add(x); }
        d.payoutSeq = intOf(m.get("payoutSeq"));
        return d;
    }

    private static int intOf(Object o) { return o instanceof Number n ? n.intValue() : 0; }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object e : l) if (e instanceof Map<?, ?>) out.add((Map<String, Object>) e);
        return out;
    }

    private static void strList(Object o, List<String> into) {
        if (o instanceof List<?> l) for (Object e : l) if (e != null) into.add(String.valueOf(e));
    }
}
