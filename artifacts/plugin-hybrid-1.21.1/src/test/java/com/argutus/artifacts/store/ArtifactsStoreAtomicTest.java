package com.argutus.artifacts.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** MED-8 (1.0.1): save() writes via temp file + atomic rename. */
class ArtifactsStoreAtomicTest {
    @Test void saveLeavesNoTempFileAndRoundTrips(@TempDir Path dir) throws Exception {
        ArtifactsStore store = new ArtifactsStore(dir.toFile());
        ArtifactsData d = new ArtifactsData();
        d.catchUpDone = true;
        d.lastDailyDate = "2026-11-28";
        store.save(d);
        File live = new File(dir.toFile(), "artifacts.yml");
        assertTrue(live.exists());
        assertFalse(new File(dir.toFile(), "artifacts.yml.tmp").exists(), "temp file must be renamed away");
        ArtifactsData back = store.load();
        assertTrue(back.catchUpDone);
        assertEquals("2026-11-28", back.lastDailyDate);
        // Second save replaces atomically too.
        d.lastDailyDate = "2026-11-29";
        store.save(d);
        assertEquals("2026-11-29", store.load().lastDailyDate);
        assertFalse(new File(dir.toFile(), "artifacts.yml.tmp").exists());
    }
}
