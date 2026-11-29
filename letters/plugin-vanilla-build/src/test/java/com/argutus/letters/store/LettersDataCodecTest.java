package com.argutus.letters.store;

import com.argutus.letters.model.LetterRec;
import com.argutus.letters.model.SealRec;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LettersData codec (SPEC §L1, §L2, §L15): the whole Letters state
 * round-trips through its map form (the YAML store's shape), and the
 * ledger is append-only — a voiding writes a SECOND line answering
 * the first, never an edit (§L7.4: the pair stands forever).
 */
class LettersDataCodecTest {

    @Test
    void fullRecordRoundTrips() {
        LettersData d = new LettersData();
        LetterRec r = new LetterRec();
        r.id = "L7";
        r.senderKey = "faction:" + UUID.randomUUID();
        r.senderName = "Argutus";
        r.senderFaction = UUID.randomUUID();
        r.recipientKey = "faction:" + UUID.randomUUID();
        r.recipientName = "Resurection";
        r.recipientFaction = UUID.randomUUID();
        r.tier = 2; r.instrument = "DECLARATION"; r.channel = "PLAYER_CARRIER";
        r.carrierKey = UUID.randomUUID().toString();
        r.sealState = "INTACT"; r.sealMark = "Argutus";
        r.state = "DELIVERED";
        r.dispatchMillis = 1000; r.deliveredMillis = 5000; r.earliestMillis = 4600;
        r.expectedMillis = 5000; r.overdueMillis = 9000;
        r.distanceBlocks = 2400.5; r.routeSummary = "ROAD>SUBWAY"; r.escortStrength = 0.5;
        r.terms = "terms"; r.bodyText = "my own words";
        r.firstDeclaration = true; r.warPair = "a>b";
        d.letters.add(r);
        d.seals.add(new SealRec("faction:x", "Argutus", "a wolf"));
        d.mailboxes.put("player-1", "world,1,64,2");
        d.deskChests.put("faction-1", "world,3,64,4");
        d.letterSeq = 7;
        d.lastDailyDate = "2026-11-27";

        LettersData back = LettersData.fromMap(d.toMap());
        assertEquals(1, back.letters.size());
        LetterRec b = back.letters.get(0);
        assertEquals("L7", b.id);
        assertEquals(2, b.tier);
        assertEquals("DECLARATION", b.instrument);
        assertEquals("PLAYER_CARRIER", b.channel);
        assertEquals("INTACT", b.sealState);
        assertEquals("DELIVERED", b.state);
        assertEquals(5000, b.deliveredMillis);
        assertEquals(2400.5, b.distanceBlocks, 0.001);
        assertEquals(0.5, b.escortStrength, 0.001);
        assertEquals("my own words", b.bodyText);
        assertTrue(b.firstDeclaration);
        assertEquals(r.senderFaction, b.senderFaction);
        assertEquals(r.recipientFaction, b.recipientFaction);
        assertEquals(1, back.seals.size());
        assertEquals("a wolf", back.seals.get(0).emblem);
        assertEquals("world,1,64,2", back.mailboxes.get("player-1"));
        assertEquals("world,3,64,4", back.deskChests.get("faction-1"));
        assertEquals(7, back.letterSeq);
        assertEquals("2026-11-27", back.lastDailyDate);
    }

    @Test
    void ledgerIsAppendOnly() {
        LettersData d = new LettersData();
        d.appendLedger("LEGITIMACY|L1|4.0|CROWN");
        int sizeAfterFirst = d.ledger.size();
        // §L7.4 voiding: an equal and opposite SECOND line — the first is never edited
        d.appendLedger("PACKAGE_VOIDED|L1|the letter was a lie");
        assertEquals(sizeAfterFirst + 1, d.ledger.size());
        assertEquals("LEGITIMACY|L1|4.0|CROWN", d.ledger.get(0));
        assertTrue(d.ledger.get(1).startsWith("PACKAGE_VOIDED"));
        // and the pair survives the codec together, in order
        LettersData back = LettersData.fromMap(d.toMap());
        assertEquals(d.ledger, back.ledger);
    }

    @Test
    void decoysAreCountedPerDispatch() {
        LettersData d = new LettersData();
        for (int i = 0; i < 3; i++) {
            LetterRec decoy = new LetterRec();
            decoy.id = "L" + (10 + i); decoy.decoy = true; decoy.parentDispatch = "L1"; decoy.state = "IN_TRANSIT";
            d.letters.add(decoy);
        }
        LetterRec delivered = new LetterRec();
        delivered.id = "L99"; delivered.decoy = true; delivered.parentDispatch = "L1"; delivered.state = "DELIVERED";
        d.letters.add(delivered);
        assertEquals(3, d.decoysOf("L1")); // delivered decoys no longer ride (R65 counts the live screen)
        Map<String, Object> m = d.toMap();
        assertEquals(4, LettersData.fromMap(m).letters.size());
    }

    @Test
    void deliveryStateRoundTrips() {
        // MED-9 (audit 2026-11-28): intercept resolution, claimed books
        // and route legs are PERSISTED state — they must survive the
        // codec (i.e. a restart) exactly.
        LettersData d = new LettersData();
        d.interceptResolved.add("L3");
        d.interceptResolved.add("L4");
        d.bookClaimed.add("L3");
        d.putRouteLegs("L3", java.util.List.of(
                new com.argutus.letters.logic.LetterMath.Leg(2400.5, com.argutus.letters.logic.LetterMath.Mode.ROAD),
                new com.argutus.letters.logic.LetterMath.Leg(800, com.argutus.letters.logic.LetterMath.Mode.SHIP)));
        LettersData back = LettersData.fromMap(d.toMap());
        assertEquals(d.interceptResolved, back.interceptResolved);
        assertEquals(d.bookClaimed, back.bookClaimed);
        java.util.List<com.argutus.letters.logic.LetterMath.Leg> legs = back.routeLegs("L3");
        assertEquals(2, legs.size());
        assertEquals(2400.5, legs.get(0).distanceBlocks(), 0.001);
        assertEquals(com.argutus.letters.logic.LetterMath.Mode.ROAD, legs.get(0).mode());
        assertEquals(com.argutus.letters.logic.LetterMath.Mode.SHIP, legs.get(1).mode());
        assertTrue(back.routeLegs("unknown").isEmpty());
        // The persisted set is the re-roll guard: add() on the loaded
        // set must report the letter already resolved.
        assertTrue(!back.interceptResolved.add("L3"));
        assertTrue(back.bookClaimed.contains("L3"));
    }

    @Test
    void legacySaveWithoutDeliveryStateDefaultsEmpty() {
        // MED-9 migration: a pre-1.0.1 save has none of the new keys.
        // Absent keys default EMPTY (pre-fix behavior) — outcomes for
        // letters already delivered are not retroactively changed.
        java.util.Map<String, Object> legacy = new java.util.LinkedHashMap<>();
        legacy.put("letterSeq", 5);
        LettersData back = LettersData.fromMap(legacy);
        assertTrue(back.interceptResolved.isEmpty());
        assertTrue(back.bookClaimed.isEmpty());
        assertTrue(back.routes.isEmpty());
        assertEquals(5, back.letterSeq);
    }
}
