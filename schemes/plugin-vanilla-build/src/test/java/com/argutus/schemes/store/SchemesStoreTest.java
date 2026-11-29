package com.argutus.schemes.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * MED-8 (1.0.1): every save goes through a temp file + atomic
 * rename — the live schemes.yml is never written onto directly,
 * no temp file is left behind, and a re-save fully replaces the
 * previous content.
 */
class SchemesStoreTest {

    @Test void saveRoundTripsAndLeavesNoTempFile(@TempDir Path dir) throws Exception {
        SchemesStore store = new SchemesStore(dir.toFile());
        SchemesData d = new SchemesData();
        d.lastDailyDate = "2026-11-28";
        d.schemeSeq = 7;
        d.ledger.add("0|START|SC1");
        store.save(d);

        File live = dir.resolve("schemes.yml").toFile();
        assertTrue(live.exists(), "live file exists after save");
        assertFalse(dir.resolve("schemes.yml.tmp").toFile().exists(), "temp file renamed away, not left behind");

        SchemesData back = store.load();
        assertEquals("2026-11-28", back.lastDailyDate);
        assertEquals(7, back.schemeSeq);
        assertEquals(java.util.List.of("0|START|SC1"), back.ledger);
    }

    @Test void secondSaveFullyReplacesFirst(@TempDir Path dir) throws Exception {
        SchemesStore store = new SchemesStore(dir.toFile());
        SchemesData d = new SchemesData();
        d.schemeSeq = 1;
        store.save(d);
        d.schemeSeq = 2;
        d.lastDailyDate = "2026-11-29";
        store.save(d);
        SchemesData back = store.load();
        assertEquals(2, back.schemeSeq);
        assertEquals("2026-11-29", back.lastDailyDate);
        assertFalse(dir.resolve("schemes.yml.tmp").toFile().exists());
    }

    @Test void writeAtomicallyCreatesParentsAndReplaces(@TempDir Path dir) throws Exception {
        File target = dir.resolve("nested/deep/schemes.yml").toFile();
        SchemesStore.writeAtomically(target, "first");
        assertEquals("first", Files.readString(target.toPath()));
        SchemesStore.writeAtomically(target, "second");
        assertEquals("second", Files.readString(target.toPath()));
        assertFalse(new File(target.getParentFile(), "schemes.yml.tmp").exists());
    }
}
