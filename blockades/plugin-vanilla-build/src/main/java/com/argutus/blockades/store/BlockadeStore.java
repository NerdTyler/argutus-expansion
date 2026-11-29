package com.argutus.blockades.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for BlockadeData (blockades.yml) - house pattern, mirrors JusticeStore. */
public final class BlockadeStore {
    private final File file;

    public BlockadeStore(File dataFolder) { this.file = new File(dataFolder, "blockades.yml"); }

    public BlockadeData load() {
        if (!file.exists()) return new BlockadeData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : new String[]{"blockades", "offers", "runs"}) m.put(key, y.getMapList(key));
        m.put("ledger", y.getStringList("ledger"));
        var g = y.getConfigurationSection("grievance");
        Map<String, Object> grievance = new LinkedHashMap<>();
        if (g != null) for (String k : g.getKeys(false)) grievance.put(k, g.get(k));
        m.put("grievance", grievance);
        var i = y.getConfigurationSection("immunity");
        Map<String, Object> immunity = new LinkedHashMap<>();
        if (i != null) for (String k : i.getKeys(false)) immunity.put(k, i.get(k));
        m.put("immunity", immunity);
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("blockadeSeq", y.getInt("blockadeSeq", 0));
        m.put("offerSeq", y.getInt("offerSeq", 0));
        m.put("runSeq", y.getInt("runSeq", 0));
        return BlockadeData.fromMap(m);
    }

    public void save(BlockadeData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Object> e : d.toMap().entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        // MED-8: write to a temp file in the same directory, then atomic rename over the live file.
        java.nio.file.Path target = file.toPath();
        java.nio.file.Path temp = AtomicFiles.tempFor(target);
        y.save(temp.toFile());
        AtomicFiles.moveAtomically(temp, target);
    }
}
