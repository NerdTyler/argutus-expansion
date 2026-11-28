package com.argutus.schemes.model;

/** Shared map-codec helpers (house pattern, cf. Justice LawCodeRec.str/lng). */
public final class Codec {
    private Codec() {}
    public static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    public static long lng(Object o, long def) { return o instanceof Number n ? n.longValue() : def; }
    public static double dbl(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }
    public static boolean bool(Object o, boolean def) { return o instanceof Boolean b ? b : def; }
}
