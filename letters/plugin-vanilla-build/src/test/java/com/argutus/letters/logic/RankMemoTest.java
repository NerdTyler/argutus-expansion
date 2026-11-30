package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * §L14 / 1.0.9 — the render memo's contract: the underlying rank read
 * fires at most once per distinct faction, a null faction reads -1
 * without consulting the source at all, and the values the gates are
 * fed are exactly the source's values (the memo caches; LetterRules
 * still judges). This is also the pass's before/after evidence: a
 * render that today pays two reflective rankOf calls per record pays
 * one per distinct faction under the memo.
 */
class RankMemoTest {

    @Test
    void sourceFiresOncePerDistinctFaction() {
        AtomicInteger calls = new AtomicInteger();
        Map<UUID, Integer> table = new HashMap<>();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        table.put(a, 3);
        table.put(b, 1);
        RankMemo memo = new RankMemo(f -> { calls.incrementAndGet(); return table.getOrDefault(f, 0); });
        for (int i = 0; i < 50; i++) {
            assertEquals(3, memo.rankIn(a));
            assertEquals(1, memo.rankIn(b));
        }
        assertEquals(2, calls.get()); // 100 record reads, 2 source reads
    }

    @Test
    void nullFactionReadsMinusOneWithoutTheSource() {
        RankMemo memo = new RankMemo(f -> { throw new AssertionError("source consulted for null"); });
        assertEquals(-1, memo.rankIn(null));
        assertEquals(-1, memo.rankIn(null));
    }

    @Test
    void valuesPassThroughUnchangedIncludingNotAMember() {
        UUID a = UUID.randomUUID();
        RankMemo memo = new RankMemo(f -> -1); // the manager's no-hook / not-a-member read
        assertEquals(-1, memo.rankIn(a));
        assertEquals(-1, memo.rankIn(a)); // cached, still -1 — the gate sees the same value either way
    }
}
