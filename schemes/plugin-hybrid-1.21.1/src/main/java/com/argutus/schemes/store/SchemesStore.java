package com.argutus.schemes.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for SchemesData (schemes.yml) — house pattern, mirrors JusticeStore. */
public final class SchemesStore {
    private final File file;

    public SchemesStore(File dataFolder) { this.file = new File(dataFolder, "schemes.yml"); }

    public SchemesData load() {
        if (!file.exists()) return new SchemesData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : new String[]{"schemes", "notables", "suspicions"}) m.put(key, y.getMapList(key));
        for (String key : new String[]{"ledger", "annals", "grievances", "evidenceRecords", "legitimacyEvents",
                "casusBelli", "flavorEvents", "deaths"}) m.put(key, y.getStringList(key));
        for (String key : new String[]{"accessGrants", "ciPosture", "legitimacyMirror", "inoculationUntil", "crownProjects"}) {
            var sec = y.getConfigurationSection(key);
            Map<String, Object> sub = new LinkedHashMap<>();
            if (sec != null) for (String k : sec.getKeys(false)) sub.put(k, sec.get(k));
            m.put(key, sub);
        }
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("schemeSeq", y.getInt("schemeSeq", 0));
        return SchemesData.fromMap(m);
    }

    public void save(SchemesData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) y.set(e.getKey(), e.getValue());
        writeAtomically(file, y.saveToString());
    }

    /**
     * MED-8 fix (1.0.1): write to a sibling temp file, then rename
     * onto the live file — a crash/power-loss mid-save can no longer
     * tear the plugin's only copy of its dataset (the 1.0.0 code
     * wrote directly onto the live file). Falls back to a plain
     * replacing move on filesystems without atomic rename. Static
     * and file-only so the discipline is unit-testable.
     */
    static void writeAtomically(File target, String content) throws IOException {
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null) parent.mkdirs();
        File tmp = new File(parent, target.getName() + ".tmp");
        Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
