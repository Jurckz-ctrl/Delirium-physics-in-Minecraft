package dev.ragdoll.forge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GtaExportTest {
    @TempDir Path root;

    @Test
    void acceptsPastedPathsWithSpacesAndNonAsciiCharacters() throws Exception {
        Path directory = Files.createDirectory(root.resolve("游戏 GTA IV"));
        Files.createFile(directory.resolve("GTAIV.exe"));
        assertEquals(directory, GtaExport.gameDirectory(directory.toString()));
        assertEquals(directory, GtaExport.gameDirectory("\"" + directory + "\""));
    }

    @Test
    void requiresTheFolderThatDirectlyContainsTheExecutable() throws Exception {
        Path directory = Files.createDirectory(root.resolve("GTAIV"));
        Path executable = Files.createFile(directory.resolve("GTAIV.exe"));
        assertThrows(IllegalArgumentException.class, () -> GtaExport.gameDirectory(root.toString()));
        assertThrows(IllegalArgumentException.class, () -> GtaExport.gameDirectory(executable.toString()));
        assertThrows(IllegalArgumentException.class, () -> GtaExport.gameDirectory("GTAIV"));
    }
}
