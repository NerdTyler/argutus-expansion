package com.argutus.tournaments.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** YAML persistence for TournamentsData (tournaments.yml) — house pattern, mirrors JusticeStore. */
public final class TournamentsStore {
    private final File file;

    public TournamentsStore(File dataFolder) { this.file = new File(dataFolder, "tournaments.yml"); }

    public TournamentsData load() {
        if (!file.exists()) return new TournamentsData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : new String[]{"tournaments", "entrants", "bouts", "stakes", "payouts"}) m.put(key, y.getMapList(key));
        for (String key : new String[]{"bookLedger", "refereeFlags"}) m.put(key, y.getStringList(key));
        var sec = y.getConfigurationSection("pendingPrizes");
        Map<String, Object> prizes = new LinkedHashMap<>();
        if (sec != null) for (String k : sec.getKeys(false)) prizes.put(k, sec.get(k));
        m.put("pendingPrizes", prizes);
        m.put("lastDailyDate", y.getString("lastDailyDate", ""));
        m.put("tournamentSeq", y.getInt("tournamentSeq", 0));
        m.put("entrantSeq", y.getInt("entrantSeq", 0));
        m.put("boutSeq", y.getInt("boutSeq", 0));
        m.put("stakeSeq", y.getInt("stakeSeq", 0));
        m.put("payoutSeq", y.getInt("payoutSeq", 0));
        return TournamentsData.fromMap(m);
    }

    public void save(TournamentsData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) y.set(e.getKey(), e.getValue());
        AtomicYaml.save(y, file); // temp + atomic rename (1.0.2, audit MED-8)
    }
}
