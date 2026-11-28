package com.argutus.schemes.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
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
        file.getParentFile().mkdirs();
        y.save(file);
    }
}
