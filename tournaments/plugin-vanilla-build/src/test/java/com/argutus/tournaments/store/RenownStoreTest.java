package com.argutus.tournaments.store;

import com.argutus.tournaments.model.RenownRec;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HIGH-6 (1.0.2): renown is per-person files in a shared directory —
 * one person's write can never clobber another's record, and the
 * legacy single-file renown.yml imports exactly once.
 */
class RenownStoreTest {

    private static RenownRec rec(String key, String name, double points) {
        RenownRec r = new RenownRec();
        r.personKey = key; r.personName = name; r.points = points;
        return r;
    }

    @Test
    void fileNameIsFilesystemSafeForCitizenKeys() {
        assertEquals("npc%3Aabc-123.yml", RenownStore.fileNameFor("npc:abc-123"));
        assertTrue(RenownStore.fileNameFor("550e8400-e29b-41d4-a716-446655440000")
                .startsWith("550e8400-e29b-41d4-a716-446655440000"));
    }

    @Test
    void perPersonRoundTripAndIsolation(@TempDir Path tmp) throws Exception {
        RenownStore store = new RenownStore(tmp.toFile(), "renown.yml");
        store.savePerson(rec("npc:1", "Aldric", 10));
        store.savePerson(rec("npc:2", "Berta", 20));

        RenownRec a = store.loadPerson("npc:1");
        assertNotNull(a);
        assertEquals(10, a.points, 0.001);

        // Mutating one person touches only their file.
        a.points = 99;
        store.savePerson(a);
        assertEquals(20, store.loadPerson("npc:2").points, 0.001);
        assertEquals(99, store.loadPerson("npc:1").points, 0.001);
        assertEquals(2, store.load().records.size());
    }

    @Test
    void stripTitleOnlyRewritesHolders(@TempDir Path tmp) throws Exception {
        RenownStore store = new RenownStore(tmp.toFile(), "renown.yml");
        RenownRec a = rec("npc:1", "Aldric", 10); a.titles.add("Champion of Melee");
        RenownRec b = rec("npc:2", "Berta", 20); b.titles.add("Champion of Archery");
        store.savePerson(a); store.savePerson(b);
        store.stripTitle("Champion of Melee");
        assertTrue(store.loadPerson("npc:1").titles.isEmpty());
        assertEquals(List.of("Champion of Archery"), store.loadPerson("npc:2").titles);
    }

    @Test
    void legacyImportFiresOnceAndNeverOverwrites(@TempDir Path tmp) throws Exception {
        // Pre-1.0.2 single shared file with two records.
        File legacy = new File(tmp.toFile(), "renown.yml");
        RenownData old = new RenownData();
        old.records.add(rec("npc:1", "Aldric", 10));
        old.records.add(rec("npc:2", "Berta", 20));
        YamlConfiguration y = new YamlConfiguration();
        y.set("records", old.toMap().get("records"));
        y.save(legacy);

        RenownStore store = new RenownStore(tmp.toFile(), "renown.yml");
        RenownData loaded = store.load(); // triggers the import
        assertEquals(2, loaded.records.size());
        assertFalse(legacy.exists(), "legacy file renamed away after import");
        assertTrue(new File(tmp.toFile(), "renown.yml.imported").exists());

        // Per-person progress after import must survive any later load.
        RenownRec a = store.loadPerson("npc:1");
        a.points = 500;
        store.savePerson(a);
        assertEquals(500, new RenownStore(tmp.toFile(), "renown.yml").loadPerson("npc:1").points, 0.001);
    }

    @Test
    void noTmpFilesLeftBehindByAtomicSaves(@TempDir Path tmp) throws Exception {
        RenownStore store = new RenownStore(tmp.toFile(), "renown.yml");
        store.savePerson(rec("npc:1", "Aldric", 10));
        File[] files = store.dir().listFiles();
        assertNotNull(files);
        for (File f : files) assertFalse(f.getName().endsWith(".tmp"), f.getName());
    }
}
