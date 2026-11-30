package com.argutus.schemes.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * §S6 window counting (code-quality pass, 1.0.9): UndermineWindow
 * replaced the manager's per-scheme re-scan of the legitimacy
 * ledger (split + parse of every line, per scheme, per cycle).
 * The pins are the old loop's semantics, kept exact — including
 * the two easy-to-break ones: malformed lines skip silently, and
 * a line APPENDED mid-cycle (an UNDERMINE_TICK just filed) counts
 * toward a later ask in the same cycle. The randomized pin runs
 * the view against a verbatim copy of the pre-1.0.9 loop as its
 * oracle, appends included.
 */
class UndermineWindowTest {

    private static final String TARGET = "11111111-1111-1111-1111-111111111111";
    private static final String OTHER = "22222222-2222-2222-2222-222222222222";

    private static String line(long day, String faction, String cause, String size) {
        return day + "|" + faction + "|" + cause + "|" + size + "|crownSeam=false";
    }

    @Test void countsOnlyWeatherTicksAgainstTheTargetInsideTheWindow() {
        var lines = new ArrayList<>(List.of(
                line(100, TARGET, "corruption whispers", "-2.0"),                    // counts
                line(99, TARGET, "court scandal", "-2.0"),                           // counts
                line(98, TARGET, "clergy criticism (faith-sanction line — heresy whispers)", "-2.0"), // counts (theocracy wording)
                line(93, TARGET, "corruption whispers", "-2.0"),                     // 100-93 = 7, NOT < 7 — outside
                line(100, OTHER, "corruption whispers", "-2.0"),                     // wrong faction
                line(100, TARGET, "corruption whispers", "2.0"),                     // positive size never counts
                line(100, TARGET, "Undermine campaign exposed — attributed scandal", "-12.0"), // campaign cause, not weather
                line(100, TARGET, "Bought officer exposed", "-6.0")));               // not weather
        var view = new UndermineWindow(lines);
        assertEquals(3, view.eventsInWindow(TARGET, 100, 7));
        assertEquals(1, view.eventsInWindow(OTHER, 100, 7));
        assertEquals(0, view.eventsInWindow("33333333-3333-3333-3333-333333333333", 100, 7));
    }

    @Test void malformedLinesSkipSilently() {
        var lines = new ArrayList<>(List.of(
                "garbage",
                "100|" + TARGET,
                "notaday|" + TARGET + "|corruption whispers|-2.0|crownSeam=false",
                "100|" + TARGET + "|corruption whispers|notasize|crownSeam=false",
                line(100, TARGET, "corruption whispers", "-2.0")));
        var view = new UndermineWindow(lines);
        assertEquals(1, view.eventsInWindow(TARGET, 100, 7));
    }

    @Test void appendsAfterTheFirstAskAreSeenByLaterAsks() {
        // The behaviour a per-cycle memo would have broken: a tick
        // filed DURING the cycle counts for schemes judged after it.
        var lines = new ArrayList<>(List.of(line(100, TARGET, "corruption whispers", "-2.0")));
        var view = new UndermineWindow(lines);
        assertEquals(1, view.eventsInWindow(TARGET, 100, 7));
        lines.add(line(100, TARGET, "court scandal", "-2.0"));
        assertEquals(2, view.eventsInWindow(TARGET, 100, 7));
    }

    /** The pre-1.0.9 manager loop, verbatim, as the equivalence oracle. */
    private static int oracle(List<String> legitimacyEvents, UUID targetFaction, long day, int windowDays) {
        if (targetFaction == null) return 0;
        int n = 0;
        for (String line : legitimacyEvents) {
            String[] parts = line.split("\\|");
            if (parts.length < 4) continue;
            try {
                long d = Long.parseLong(parts[0]);
                if (targetFaction.toString().equals(parts[1]) && Double.parseDouble(parts[3]) < 0 && day - d < windowDays
                        && (parts[2].contains("whispers") || parts[2].contains("court scandal") || parts[2].contains("clergy criticism"))) n++;
            } catch (NumberFormatException ignored) {}
        }
        return n;
    }

    @Test void matchesTheOldLoopOnRandomLedgersIncludingAppends() {
        String[] causes = {"corruption whispers", "court scandal", "clergy criticism",
                "Undermine campaign exposed — attributed scandal", "Bought officer exposed", "weather"};
        String[] sizes = {"-2.0", "-12.0", "0.0", "3.5", "NaN-ish", ""};
        String[] factions = {TARGET, OTHER, "33333333-3333-3333-3333-333333333333"};
        Random rnd = new Random(20261129L);
        for (int trial = 0; trial < 25; trial++) {
            var lines = new ArrayList<String>();
            int n = rnd.nextInt(60);
            for (int i = 0; i < n; i++) {
                if (rnd.nextInt(10) == 0) { lines.add("malformed " + i); continue; }
                lines.add(line(90 + rnd.nextInt(20), factions[rnd.nextInt(3)],
                        causes[rnd.nextInt(causes.length)], sizes[rnd.nextInt(sizes.length)]));
            }
            var view = new UndermineWindow(lines);
            for (String f : factions) {
                UUID u = UUID.fromString(f);
                assertEquals(oracle(lines, u, 100, 7), view.eventsInWindow(f, 100, 7),
                        "trial " + trial + ", faction " + f);
            }
            // Append mid-flight, then re-judge: both must still agree.
            lines.add(line(100, TARGET, "corruption whispers", "-2.0"));
            assertEquals(oracle(lines, UUID.fromString(TARGET), 100, 7),
                    view.eventsInWindow(TARGET, 100, 7), "trial " + trial + ", after append");
        }
    }
}
