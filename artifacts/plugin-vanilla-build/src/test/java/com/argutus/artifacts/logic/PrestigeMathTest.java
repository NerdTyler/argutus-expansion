package com.argutus.artifacts.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.logic.FameMath.Band;
import java.util.Map;
/** Prestige publication (ArgutusArtifacts SPEC A5.1a / A5.3 / A10). */
class PrestigeMathTest {
    static final Map<String, Double> MULT = Map.of("OBSCURE", 0.5, "KNOWN", 1.0, "RENOWNED", 1.5, "LEGENDARY", 2.5);
    static final Map<String, Double> BASES = Map.of("REGALIA", 10.0, "RELIC", 8.0, "MASTERWORK", 5.0, "PRIZE", 5.0, "TROPHY", 3.0);

    double w(double base, Band band, String state, boolean rightful) {
        return PrestigeMath.weight(base, band, MULT, state, rightful, 0.5, 1.0, 0.6, 0.3, 0.3);
    }

    @Test void displayedOutweighsHeldOutweighsVaulted() {
        double displayed = w(10, Band.KNOWN, "DISPLAYED", true);
        double held = w(10, Band.KNOWN, "HELD", true);
        double vaulted = w(10, Band.KNOWN, "VAULTED", true);
        assertEquals(10.0, displayed, 0.001);
        assertEquals(6.0, held, 0.001);
        assertEquals(3.0, vaulted, 0.001);
        assertTrue(displayed > held && held > vaulted, "what is shown rules men's minds (A5.3)");
    }

    @Test void lostAndDestroyedPublishNothing() {
        assertEquals(0.0, w(10, Band.LEGENDARY, "LOST", true), 0.001);
        assertEquals(0.0, w(10, Band.LEGENDARY, "DESTROYED", true), 0.001);
    }

    @Test void stolenGloryIsDiscounted() {
        double rightful = w(10, Band.KNOWN, "DISPLAYED", true);
        double stolen = w(10, Band.KNOWN, "DISPLAYED", false);
        assertEquals(rightful * 0.5, stolen, 0.001); // the discount is why ransom can be the better business
    }

    @Test void fameScalesWeight() {
        assertTrue(w(10, Band.LEGENDARY, "HELD", true) > w(10, Band.OBSCURE, "HELD", true));
        assertEquals(15.0, w(10, Band.RENOWNED, "DISPLAYED", true), 0.001);
    }

    @Test void classOrderingAndTrophyTier() {
        assertTrue(PrestigeMath.classBase("REGALIA", false, BASES) > PrestigeMath.classBase("RELIC", false, BASES));
        assertTrue(PrestigeMath.classBase("RELIC", false, BASES) > PrestigeMath.classBase("MASTERWORK", false, BASES));
        // A captured crown displayed as a trophy publishes at the TROPHY tier, not its own (A10).
        assertEquals(3.0, PrestigeMath.classBase("REGALIA", true, BASES), 0.001);
    }

    @Test void transitAndEscrowPublishLikeVaults() {
        assertEquals(w(10, Band.KNOWN, "VAULTED", true), w(10, Band.KNOWN, "IN_TRANSIT", true), 0.001);
        assertEquals(w(10, Band.KNOWN, "VAULTED", true), w(10, Band.KNOWN, "ESCROW", true), 0.001);
    }
}
