package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
/**
 * Pre-deploy PD-3/PD-2 (parity law): multi-word faction-name resolution for
 * the text leg. The GUI pickers select by UUID, so any spaced name is
 * GUI-reachable; the text leg joins tokens back into the name — the longest
 * run that exactly names a faction is the target, and the tokens after it
 * keep their positional meaning. Completion offers name remainders (Bukkit
 * replaces only the token being typed) from the pool it is handed — the
 * command hands it a pool with the player's own faction removed (PD-2:
 * both acts refuse self-targeting, so completion never offers it).
 */
class NameMatchTest {

    private static final List<String> NAMES = List.of("Argutus", "Iron Pact", "Iron", "Collective Reach");

    @Test void singleWordNameResolves() {
        String[] args = {"start", "sway", "Argutus", "npc:1"};
        assertEquals(3, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void multiWordNameResolvesWhole() {
        String[] args = {"start", "sway", "Iron", "Pact", "npc:1"};
        assertEquals(4, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void longestMatchWinsOverPrefixFaction() {
        // Both "Iron" and "Iron Pact" exist: the typed full name wins whole,
        // exactly what completion offers and what the player means.
        String[] args = {"start", "fabricate", "Iron", "Pact"};
        assertEquals(4, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void trailingTokensAreNotSwallowed() {
        String[] args = {"start", "undermine", "Iron", "personal"};
        assertEquals(3, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void unknownNameResolvesNothing() {
        String[] args = {"start", "sway", "Nowhere", "npc:1"};
        assertEquals(-1, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void nameMatchIsCaseInsensitive() {
        String[] args = {"start", "sway", "iron", "pact", "npc:1"};
        assertEquals(4, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void limitBoundsTheScan() {
        // Completion resolves only the tokens before the one being typed:
        // limited to the first name token, "Collective" alone names nothing;
        // the full line resolves "Collective Reach".
        String[] args = {"start", "sway", "Collective", "Reach", "npc"};
        assertEquals(-1, NameMatch.nameEnd(NAMES, args, 2, 3));
        assertEquals(4, NameMatch.nameEnd(NAMES, args, 2, args.length));
    }

    @Test void completionOffersFullNameAtFirstToken() {
        assertEquals(List.of("Iron Pact", "Iron"), NameMatch.completions(NAMES, "", "iro"));
        assertEquals(List.of("Collective Reach"), NameMatch.completions(NAMES, "", "coll"));
        assertTrue(NameMatch.completions(NAMES, "", "zzz").isEmpty());
    }

    @Test void completionOffersRemainderAfterTypedHead() {
        // After a typed "Iron" head, the candidate that completes the line
        // is "Pact" — the full name would duplicate the head on the line.
        assertEquals(List.of("Pact"), NameMatch.completions(NAMES, "Iron", "pa"));
        assertEquals(List.of("Pact"), NameMatch.completions(NAMES, "Iron", ""));
        assertEquals(List.of("Reach"), NameMatch.completions(NAMES, "Collective", "re"));
        // A head no name continues offers nothing.
        assertTrue(NameMatch.completions(NAMES, "Argutus", "x").isEmpty());
    }

    @Test void completionRespectsTheGivenPool() {
        // PD-2: the command's pool excludes the player's own faction; the
        // helper offers only what the pool holds, at every name position.
        List<String> foreignOnly = List.of("Iron Pact", "Collective Reach");
        assertTrue(NameMatch.completions(foreignOnly, "", "arg").isEmpty());
        assertEquals(List.of("Iron Pact"), NameMatch.completions(foreignOnly, "", "iro"));
    }
}
