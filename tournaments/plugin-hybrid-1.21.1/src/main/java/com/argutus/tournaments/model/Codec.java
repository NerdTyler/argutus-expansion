package com.argutus.tournaments.model;

/** Shared codec helpers for the record classes (house pattern, cf. LawCodeRec.str/lng in ArgutusJustice). */
final class Codec {
    private Codec() {}
    static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    static long lng(Object o, long def) { return o instanceof Number n ? n.longValue() : def; }
    static int integer(Object o, int def) { return o instanceof Number n ? n.intValue() : def; }
    static double dbl(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }
}
