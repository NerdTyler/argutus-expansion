package com.argutus.tournaments.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One PENDING external payout (1.0.2, audit HIGH-5 / MED-10).
 *
 * When a payout's local record has already been persisted in its
 * terminal state (the crash-window discipline: state first, money
 * second, so nothing can ever be paid twice) but the external move
 * itself FAILS — a Vault deposit returning false, a treasury deposit
 * refused — the money must not silently vanish while the books claim
 * it was paid. The failed move is queued here as a PENDING record,
 * persisted in tournaments.yml, and retried by
 * TournamentsManager.retryPendingPayouts() (on enable, on the daily
 * cycle, and on admin settle) until it lands and is marked PAID.
 * The queue is the ONLY retry vehicle: the state-guarded caller
 * paths never re-enter, so a queued payout can never double-pay.
 *
 * kind: VAULT (player balance) | TREASURY (faction treasury) |
 *       COMPANY (company treasury)
 * targetKey: player UUID string, faction UUID string, or company
 *       UUID string, per kind.
 */
public final class PayoutRec {
    public String id = "";
    public String kind = "";
    public String targetKey = "";
    public double amount;
    public String label = "";
    public String state = "PENDING";   // PENDING | PAID

    public PayoutRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("kind", kind); m.put("targetKey", targetKey);
        m.put("amount", amount); m.put("label", label); m.put("state", state);
        return m;
    }

    public static PayoutRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        PayoutRec r = new PayoutRec();
        r.id = String.valueOf(m.get("id"));
        r.kind = Codec.str(m.get("kind"), "");
        r.targetKey = Codec.str(m.get("targetKey"), "");
        r.amount = Codec.dbl(m.get("amount"), 0);
        r.label = Codec.str(m.get("label"), "");
        r.state = Codec.str(m.get("state"), "PENDING");
        return r;
    }
}
