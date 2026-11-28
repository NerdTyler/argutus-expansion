package com.argutus.artifacts.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A designated display point (SPEC A6.2): an item frame, armor
 * stand or display block inside a building, designated the way
 * buildings carry the banner point for heraldry (NPCs section
 * 28.15). A DISPLAYED artifact is ANCHORED — normal interaction
 * cannot remove it; removing it is a deliberate act the plugin
 * intercepts, which is what makes display theft a defined act
 * (A8.1) instead of a right-click. The rightful custodian
 * un-displays freely; anyone else's attempt IS the theft event.
 *
 * ownerKey is the owning faction uuid or player uuid string;
 * buildingLabel is the planner-building label the point belongs
 * to (points-per-building allowance reads it, A12).
 */
public final class DisplayPointRec {
    public String id;
    public String label = "";
    public String ownerKey = "";
    public String ownerLabel = "";
    public String buildingLabel = "";
    public String world = "";
    public int x, y, z;
    public String artifactId = "";     // "" = empty point

    public DisplayPointRec() {}

    public String locationKey() { return world + "," + x + "," + y + "," + z; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("label", label);
        m.put("ownerKey", ownerKey);
        m.put("ownerLabel", ownerLabel);
        m.put("buildingLabel", buildingLabel);
        m.put("world", world);
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        m.put("artifactId", artifactId);
        return m;
    }

    public static DisplayPointRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        DisplayPointRec r = new DisplayPointRec();
        r.id = String.valueOf(m.get("id"));
        r.label = ArtifactRec.str(m.get("label"), "");
        r.ownerKey = ArtifactRec.str(m.get("ownerKey"), "");
        r.ownerLabel = ArtifactRec.str(m.get("ownerLabel"), "");
        r.buildingLabel = ArtifactRec.str(m.get("buildingLabel"), "");
        r.world = ArtifactRec.str(m.get("world"), "");
        r.x = (int) ArtifactRec.lng(m.get("x"), 0);
        r.y = (int) ArtifactRec.lng(m.get("y"), 0);
        r.z = (int) ArtifactRec.lng(m.get("z"), 0);
        r.artifactId = ArtifactRec.str(m.get("artifactId"), "");
        return r;
    }
}
