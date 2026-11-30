package com.argutus.letters.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * RankMemo — memoized faction-rank reads for ONE list render (§L14,
 * 1.0.9 code-quality pass). A render (the GUI inbox / outbox /
 * transit board / archive, or a text list) judges every record
 * against the viewer's rank in the record's sender and recipient
 * factions. The underlying read (FactionsHook.rankOf) is reflective
 * and comparatively expensive — a reflective byId invoke plus a
 * FactionInfo build of up to eight reflective accessor calls — while
 * the number of DISTINCT factions in any one render is tiny: the
 * viewer's rank in a given faction cannot change while the render
 * runs (renders and hook reads all happen on the main thread, and a
 * memo is created per render and discarded with it). So the memo
 * pays the reflective read once per distinct faction and answers
 * every later record from the map: a render over N records costs
 * O(distinct factions) hook reads instead of O(N).
 *
 * The memo caches VALUES ONLY — it judges nothing. Every gate stays
 * in LetterRules, fed the same rank values the un-memoized reads
 * would have returned; a null faction reads -1 (the manager's
 * rankIn convention) without consulting the source at all.
 */
public final class RankMemo {
    private final ToIntFunction<UUID> source;
    private final Map<UUID, Integer> cache = new HashMap<>();

    public RankMemo(ToIntFunction<UUID> source) { this.source = source; }

    /** The viewer's rank in this faction, read through the source at most once per faction. */
    public int rankIn(UUID factionId) {
        if (factionId == null) return -1;
        Integer cached = cache.get(factionId);
        if (cached != null) return cached;
        int rank = source.applyAsInt(factionId);
        cache.put(factionId, rank);
        return rank;
    }
}
