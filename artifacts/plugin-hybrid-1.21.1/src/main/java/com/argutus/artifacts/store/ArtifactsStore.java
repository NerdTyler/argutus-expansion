package com.argutus.artifacts.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for ArtifactsData (artifacts.yml) — house pattern, mirrors JusticeStore. */
public final class ArtifactsStore {
    private final File file;

    public ArtifactsStore(File dataFolder) { this.file = new File(dataFolder, "artifacts.yml"); }

    public ArtifactsData load() {
        if (!file.exists()) return new ArtifactsData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : new String[]{"artifacts", "commissions", "ransoms", "displayPoints"})
            m.put(key, y.getMapList(key));
        for (String key : new String[]{"possession", "inheritancePending", "ritePending"}) {
            var sec = y.getConfigurationSection(key);
            Map<String, Object> sub = new LinkedHashMap<>();
            if (sec != null) for (String k : sec.getKeys(false)) sub.put(k, sec.get(k));
            m.put(key, sub);
        }
        m.put("foundingOffers", y.getStringList("foundingOffers"));
        m.put("ledger", y.getStringList("ledger"));
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("catchUpDone", y.getBoolean("catchUpDone", false));
        m.put("artifactSeq", y.getInt("artifactSeq", 0));
        m.put("commissionSeq", y.getInt("commissionSeq", 0));
        m.put("ransomSeq", y.getInt("ransomSeq", 0));
        m.put("pointSeq", y.getInt("pointSeq", 0));
        return ArtifactsData.fromMap(m);
    }

    public void save(ArtifactsData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        // Audit sweep 1.0.1 (MED-8): temp file + atomic rename — a crash
        // mid-save can never tear the plugin's only copy of its dataset.
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        y.save(tmp);
        try {
            Files.move(tmp.toPath(), file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
