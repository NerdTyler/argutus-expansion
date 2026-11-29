package com.argutus.tournaments.store;

import com.argutus.tournaments.model.RenownRec;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persistence for the SHARED renown store (ruling R32, §T8) —
 * per-person files since 1.0.2 (audit HIGH-6).
 *
 * Pre-1.0.2 this was ONE bind-mounted renown.yml written whole-file
 * by both servers (load-fresh -> modify -> whole-file save, no
 * locking): two servers completing formats concurrently overwrote
 * each other, last writer won, and the other server's renown/titles
 * were silently lost.
 *
 * Now, mirroring ArgutusCore's PlayerFiles treatment: the shared
 * location is a DIRECTORY (derived from the configured
 * tournaments.renown-file path: "renown.yml" -> the sibling
 * directory "renown/"), holding ONE file per person
 * (renown/<personKey>.yml). A write loads ONLY that person's file
 * fresh from disk, mutates it, and atomically saves ONLY that file
 * (temp + rename, MED-8) — a record updated on the other server is
 * never clobbered, and two servers writing DIFFERENT people never
 * touch the same file at all. Reads that need the whole board scan
 * the directory fresh. The documented residual is Core's own: the
 * same person updated on both servers at the same instant is
 * last-writer-wins on that one person's file only.
 *
 * Legacy import: a pre-1.0.2 renown.yml still sitting at the
 * configured path is imported ONCE — each record is written to its
 * per-person file only when that file does not already exist (so
 * the import can never overwrite newer per-person data and can
 * never fire twice), and the legacy file is then renamed to
 * renown.yml.imported. If the rename fails (e.g. a single-file bind
 * mount that cannot be renamed), the existence check alone still
 * makes every later import a no-op.
 */
public final class RenownStore {
    private final File legacyFile;
    private final File dir;
    private boolean legacyChecked;

    public RenownStore(File dataFolder, String configuredPath) {
        String p = configuredPath == null || configuredPath.isBlank() ? "renown.yml" : configuredPath.trim();
        File f = new File(p);
        this.legacyFile = f.isAbsolute() ? f : new File(dataFolder, p);
        String name = legacyFile.getName();
        String base = name.toLowerCase(java.util.Locale.ROOT).endsWith(".yml") ? name.substring(0, name.length() - 4) : name;
        this.dir = new File(legacyFile.getParentFile(), base);
    }

    /** The shared per-person directory. */
    public File dir() { return dir; }

    /** The pre-1.0.2 single-file location (legacy import source). */
    public File file() { return legacyFile; }

    /** Filename for a person key: filesystem-safe, reversible percent-encoding of unsafe chars. */
    public static String fileNameFor(String personKey) {
        StringBuilder sb = new StringBuilder();
        for (char c : personKey.toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-') sb.append(c);
            else sb.append('%').append(String.format("%02X", (int) c));
        }
        return sb.append(".yml").toString();
    }

    public File fileFor(String personKey) { return new File(dir, fileNameFor(personKey)); }

    private synchronized void importLegacyOnce() {
        if (legacyChecked) return;
        legacyChecked = true;
        if (!legacyFile.isFile()) return;
        try {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(legacyFile);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("records", y.getMapList("records"));
            RenownData legacy = RenownData.fromMap(m);
            dir.mkdirs();
            for (RenownRec r : legacy.records) {
                if (r.personKey == null || r.personKey.isBlank()) continue;
                if (!fileFor(r.personKey).exists()) savePerson(r); // never overwrite per-person data
            }
            try {
                Files.move(legacyFile.toPath(),
                        new File(legacyFile.getParentFile(), legacyFile.getName() + ".imported").toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // Cannot rename (e.g. single-file bind mount): the
                // per-file existence check above keeps this import
                // one-time in effect — later runs find every record
                // already present and write nothing.
            }
        } catch (Exception ignored) { /* a broken legacy file must never block the store */ }
    }

    /** Load the whole board fresh from the per-person directory (read-only scan). */
    public RenownData load() {
        importLegacyOnce();
        RenownData d = new RenownData();
        File[] files = dir.listFiles((f, n) -> n.endsWith(".yml"));
        if (files == null) return d;
        java.util.Arrays.sort(files);
        for (File f : files) {
            RenownRec r = readPerson(f);
            if (r != null) d.records.add(r);
        }
        return d;
    }

    /** Load ONE person's record fresh from disk, or null when they have none. */
    public RenownRec loadPerson(String personKey) {
        importLegacyOnce();
        if (personKey == null) return null;
        File f = fileFor(personKey);
        return f.exists() ? readPerson(f) : null;
    }

    private RenownRec readPerson(File f) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        var sec = y.getConfigurationSection("record");
        if (sec == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : sec.getKeys(false)) m.put(k, sec.get(k));
        RenownRec r = RenownRec.fromMap(m);
        return r == null || r.personKey.isBlank() ? null : r;
    }

    /** Atomically save ONLY this person's file (temp + rename, MED-8). */
    public void savePerson(RenownRec r) throws IOException {
        if (r == null || r.personKey == null || r.personKey.isBlank()) return;
        YamlConfiguration y = new YamlConfiguration();
        y.set("record", r.toMap());
        AtomicYaml.save(y, fileFor(r.personKey));
    }

    /** Whole-board save kept for compatibility: writes each record to its own per-person file. */
    public void save(RenownData d) throws IOException {
        importLegacyOnce();
        for (RenownRec r : d.records) savePerson(r);
    }

    /** Remove a held title from every record that holds it, saving only the files that change. */
    public void stripTitle(String title) throws IOException {
        importLegacyOnce();
        File[] files = dir.listFiles((f, n) -> n.endsWith(".yml"));
        if (files == null) return;
        for (File f : files) {
            RenownRec r = readPerson(f);
            if (r != null && r.titles.remove(title)) savePerson(r);
        }
    }
}
