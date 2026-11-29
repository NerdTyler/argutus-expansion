package com.argutus.blockades.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** MED-8: temp + atomic rename replaces the live file and leaves no temp behind. */
class AtomicFilesTest {
    @Test void moveAtomicallyReplaces(@TempDir Path dir) throws Exception {
        Path target = dir.resolve("blockades.yml");
        Files.writeString(target, "old");
        Path temp = AtomicFiles.tempFor(target);
        Files.writeString(temp, "new");
        AtomicFiles.moveAtomically(temp, target);
        assertEquals("new", Files.readString(target));
        assertFalse(Files.exists(temp));
    }
}
