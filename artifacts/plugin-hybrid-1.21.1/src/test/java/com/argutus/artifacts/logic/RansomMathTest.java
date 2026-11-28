package com.argutus.artifacts.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.logic.FameMath.Band;
import java.util.Map;
/** Ransom pricing (ArgutusArtifacts SPEC A7.3 / A10): an offer anchor, never a faucet. */
class RansomMathTest {
    static final Map<String, Double> MULT = Map.of("OBSCURE", 0.5, "KNOWN", 1.0, "RENOWNED", 1.5, "LEGENDARY", 2.5);
    static final Map<String, Double> REL = Map.of("WAR_CAPTIVE", 1.5, "LAWFUL_CAPTOR", 1.0, "THIEF_FENCE", 0.6);
    static final Map<String, Double> BASES = Map.of("REGALIA", 500.0, "RELIC", 400.0, "MASTERWORK", 150.0);

    @Test void relationOrdering() {
        double war = RansomMath.price(500, Band.KNOWN, MULT, "WAR_CAPTIVE", REL);
        double lawful = RansomMath.price(500, Band.KNOWN, MULT, "LAWFUL_CAPTOR", REL);
        double fence = RansomMath.price(500, Band.KNOWN, MULT, "THIEF_FENCE", REL);
        assertEquals(750.0, war, 0.001);
        assertEquals(500.0, lawful, 0.001);
        assertEquals(300.0, fence, 0.001);
        assertTrue(war > lawful && lawful > fence, "war captive > lawful captor > thief's fence (A10)");
    }

    @Test void classAndFamePricing() {
        assertEquals(500.0, RansomMath.price(RansomMath.classBase("REGALIA", BASES), Band.KNOWN, MULT, "LAWFUL_CAPTOR", REL), 0.001);
        assertEquals(1250.0, RansomMath.price(500, Band.LEGENDARY, MULT, "LAWFUL_CAPTOR", REL), 0.001);
        assertTrue(RansomMath.price(400, Band.KNOWN, MULT, "LAWFUL_CAPTOR", REL)
                > RansomMath.price(150, Band.KNOWN, MULT, "LAWFUL_CAPTOR", REL));
    }

    @Test void unknownRelationIsNeutral() {
        assertEquals(1.0, RansomMath.relationFactor("SOMETHING_ELSE", REL), 0.001);
        assertEquals(500.0, RansomMath.price(500, Band.KNOWN, MULT, "SOMETHING_ELSE", REL), 0.001);
    }
}
