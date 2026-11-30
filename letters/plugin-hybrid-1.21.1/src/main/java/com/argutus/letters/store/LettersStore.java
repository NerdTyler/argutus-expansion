package com.argutus.letters.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for LettersData (letters.yml) — house pattern, mirrors JusticeStore.
 *  §L1: this is the ONLY store Letters writes — the plugin keeps no
 *  state in any sibling plugin's files.
 *  MED-8 (audit 2026-11-28): save() writes a temp file in the same
 *  directory and atomically renames it over the live file, so a
 *  crash/power-loss mid-save can never corrupt the only copy. */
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
        // MED-9 persisted delivery state (absent in pre-1.0.1 saves -> empty defaults in fromMap)
        m.put("interceptResolved", y.getStringList("interceptResolved"));
        m.put("bookClaimed", y.getStringList("bookClaimed"));
        var rsec = y.getConfigurationSection("routes");
        Map<String, Object> rsub = new LinkedHashMap<>();
        if (rsec != null) for (String k : rsec.getKeys(false)) rsub.put(k, rsec.getStringList(k));
        m.put("routes", rsub);
        return LettersData.fromMap(m);
    }

    public void save(LettersData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Object> e : d.toMap().entrySet()) y.set(e.getKey(), e.getValue());
        file.getParentFile().mkdirs();
        // MED-8: temp file in the SAME directory + atomic rename.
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
