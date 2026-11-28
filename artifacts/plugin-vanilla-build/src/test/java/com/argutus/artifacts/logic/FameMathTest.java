package com.argutus.artifacts.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.logic.FameMath.Band;
import java.util.List; import java.util.Map;
/** Fame math (ArgutusArtifacts SPEC A10): provenance is fame, weighted by entry class. */
class FameMathTest {
    static final Map<String, Double> W = Map.ofEntries(
            Map.entry("MINTED", 10.0), Map.entry("CANONIZED", 15.0), Map.entry("CAPTURED", 12.0),
            Map.entry("STOLEN", 8.0), Map.entry("RANSOMED", 10.0), Map.entry("INHERITED", 4.0),
            Map.entry("GIFTED", 3.0), Map.entry("DEFAULT", 1.0));

    @Test void quietCustodyIsNotFame() {
        // Ten quiet HELD changes (DEFAULT weight) barely move the needle...
        double quiet = FameMath.score(W, List.of("MINTED", "HELD", "HELD", "HELD", "HELD", "HELD",
                "HELD", "HELD", "HELD", "HELD", "HELD"), 2, 10, 0, 2, 0.1, 20);
        // ...while one theft-and-ransom arc outweighs them.
        double arc = FameMath.score(W, List.of("MINTED", "STOLEN", "RANSOMED"), 2, 10, 0, 2, 0.1, 20);
        assertTrue(arc > quiet, "a theft-and-ransom arc is fame; quiet custody is not");
    }

    @Test void mintBandStartsFamousNotPowerful() {
        double fresh = FameMath.score(W, List.of("MINTED"), 1, 0, 40, 2, 0.1, 20);
        assertEquals(52.0, fresh, 0.001); // 40 mint start + 10 MINTED + 2 holder bonus
        assertEquals(Band.KNOWN, FameMath.band(fresh, 25, 60, 120));
    }

    @Test void bandEdges() {
        assertEquals(Band.OBSCURE, FameMath.band(24.9, 25, 60, 120));
        assertEquals(Band.KNOWN, FameMath.band(25, 25, 60, 120));
        assertEquals(Band.RENOWNED, FameMath.band(60, 25, 60, 120));
        assertEquals(Band.LEGENDARY, FameMath.band(120, 25, 60, 120));
        assertEquals(Band.LEGENDARY, FameMath.band(999, 25, 60, 120));
    }

    @Test void ageBonusCaps() {
        double young = FameMath.score(W, List.of(), 0, 100, 0, 2, 0.1, 20);
        double ancient = FameMath.score(W, List.of(), 0, 100_000, 0, 2, 0.1, 20);
        assertEquals(10.0, young, 0.001);
        assertEquals(20.0, ancient, 0.001); // the cap holds no matter the age
    }

    @Test void canonizationWeighsHeaviest() {
        double relic = FameMath.score(W, List.of("CANONIZED"), 1, 0, 0, 2, 0.1, 20);
        double forged = FameMath.score(W, List.of("MINTED"), 1, 0, 0, 2, 0.1, 20);
        assertTrue(relic > forged);
    }

    @Test void bandParsingAndMultipliers() {
        assertEquals(Band.RENOWNED, FameMath.bandOf("renowned"));
        assertEquals(Band.OBSCURE, FameMath.bandOf("nonsense"));
        assertEquals(1.5, FameMath.multiplier(Band.RENOWNED, Map.of("RENOWNED", 1.5)), 0.001);
        assertEquals(1.0, FameMath.multiplier(Band.KNOWN, Map.of()), 0.001); // missing map entry = neutral
    }
}
