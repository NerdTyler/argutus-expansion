package com.argutus.schemes.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * §S6 window counting over the legitimacy-ledger lines this plugin
 * filed (SchemesData.legitimacyEvents) — pure logic, no Bukkit.
 *
 * One daily cycle asks, for every riding scheme, how many §S6
 * "weather" ticks (corruption whispers / court scandal / clergy
 * criticism, negative size) were filed against its target inside
 * the window. The pre-1.0.9 manager answered each ask by splitting
 * and re-parsing EVERY ledger line — and the ledger only grows —
 * so a cycle cost O(schemes × ledger) regex splits and number
 * parses. This view parses each line ONCE and answers every ask
 * from the parsed rows.
 *
 * Semantics are the old loop's, exactly:
 *   - a line counts only when it has at least 4 pipe fields, its
 *     day and size parse, the faction field equals the target key,
 *     the size is negative, the day is inside the window, and the
 *     cause is one of the three weather causes (the attributed
 *     scandal files against the SCHEMER under a campaign cause and
 *     never counts);
 *   - lines APPENDED after this view was created are seen by later
 *     asks (rows extend lazily over the live list): a tick filed
 *     earlier in the same cycle counts toward a later scheme's
 *     window, exactly as the re-scanning loop saw it. The ledger
 *     is append-only during a cycle (its one mutation site is
 *     SchemesManager.fileLegitimacy), which is what makes the
 *     index-based extension exact.
 *
 * One view serves one cycle; the manager builds a fresh one per
 * dailyCycle() call.
 */
public final class UndermineWindow {

    /** One parsed ledger line; parseable=false mirrors the old loop's skip (short line or bad numbers). */
    private record Row(long day, String factionKey, boolean weather, double size, boolean parseable) {}

    private final List<String> lines;
    private final List<Row> rows = new ArrayList<>();

    public UndermineWindow(List<String> legitimacyEvents) { this.lines = legitimacyEvents; }

    /** Weather-tick count against {@code targetKey} with {@code day - filedDay < windowDays}. */
    public int eventsInWindow(String targetKey, long day, int windowDays) {
        extend();
        int n = 0;
        for (Row r : rows) {
            if (!r.parseable()) continue;
            if (targetKey.equals(r.factionKey()) && r.size() < 0 && day - r.day() < windowDays && r.weather()) n++;
        }
        return n;
    }

    /** Parse lines appended since the last ask — each line is split and parsed at most once per view. */
    private void extend() {
        while (rows.size() < lines.size()) rows.add(parse(lines.get(rows.size())));
    }

    private static Row parse(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 4) return new Row(0, "", false, 0, false);
        try {
            long d = Long.parseLong(parts[0]);
            double size = Double.parseDouble(parts[3]);
            boolean weather = parts[2].contains("whispers") || parts[2].contains("court scandal")
                    || parts[2].contains("clergy criticism");
            return new Row(d, parts[1], weather, size, true);
        } catch (NumberFormatException e) {
            return new Row(0, "", false, 0, false);
        }
    }
}
