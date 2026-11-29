package com.argutus.tournaments.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Atomic YAML persistence (1.0.2, audit MED-8): every store save in
 * this plugin writes a temp file in the SAME directory and then
 * renames it over the live file, so a crash or power loss mid-save
 * can never leave the plugin's only copy of its dataset torn —
 * readers see either the whole old file or the whole new one.
 * (The MC Bridge's address state already worked this way.)
 */
public final class AtomicYaml {
    private AtomicYaml() {}

    public static void save(YamlConfiguration y, File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        File tmp = new File(parent, file.getName() + ".tmp");
        y.save(tmp);
        try {
            Files.move(tmp.toPath(), file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
