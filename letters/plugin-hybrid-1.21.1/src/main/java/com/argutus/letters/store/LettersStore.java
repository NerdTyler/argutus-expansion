package com.argutus.letters.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for LettersData (letters.yml) — house pattern, mirrors JusticeStore. */
public final class LettersStore {
    private final File file;

    public LettersStore(File dataFolder) { this.file = new File(dataFolder, "letters.yml"); }

    public LettersData load() {
        if (!file.exists()) return new LettersData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("letters", y.getMapList("letters"));
        m.put("seals", y.getMapList("seals"));
        m.put("ledger", y.getStringList("ledger"));
        for (String key : new String[]{"mailboxes", "deskChests"}) {
            var sec = y.getConfigurationSection(key);
            Map<String, Object> sub = new LinkedHashMap<>();
            if (sec != null) for (String k : sec.getKeys(false)) sub.put(k, sec.get(k));
            m.put(key, sub);
        }
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("letterSeq", y.getInt("letterSeq", 0));
        return LettersData.fromMap(m);
    }

    public void save(LettersData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Object> e : d.toMap().entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        y.save(file);
    }
}
