package com.argutus.tournaments.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * YAML persistence for the shared RenownData. The file path comes
 * from config (tournaments.renown-file): an absolute path, or a
 * name resolved inside this plugin's data folder. At deploy time
 * the file is shared between both servers exactly like the Races
 * players.yml (single-file bind mount, hybrid copy is master) —
 * renown earned on either server is one record (R32).
 */
public final class RenownStore {
    private final File file;

    public RenownStore(File dataFolder, String configuredPath) {
        String p = configuredPath == null || configuredPath.isBlank() ? "renown.yml" : configuredPath.trim();
        File f = new File(p);
        this.file = f.isAbsolute() ? f : new File(dataFolder, p);
    }

    public File file() { return file; }

    /** Load fresh from disk — callers reload before every write (shared-store discipline). */
    public RenownData load() {
        if (!file.exists()) return new RenownData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("records", y.getMapList("records"));
        return RenownData.fromMap(m);
    }

    public void save(RenownData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        y.set("records", d.toMap().get("records"));
        file.getParentFile().mkdirs();
        y.save(file);
    }
}
