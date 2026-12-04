package dev.ragdoll.forge;

import com.sun.jna.NativeLibrary;
import com.sun.jna.Platform;
import dev.ragdoll.nm.NmSystem;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Properties;

/** Prepares local data for the SDK using a locally installed Delirium SDK. */
public final class GtaExport {
    private static final String LIBRARY = "delirium_physics.dll";
    private static final List<String> DATA = List.of("character.xrt", "build.txt", "taskparams.txt", NmSystem.NUMBERS_FILE);

    private GtaExport() {}

    public static boolean supported() {
        return Platform.isWindows() && Platform.is64Bit() && Platform.isIntel();
    }

    public static boolean available(Path config) {
        try {
            return Files.isRegularFile(library(config, loadSettings(config)));
        } catch (IOException | IllegalArgumentException error) {
            return false;
        }
    }

    public static Path gameDirectory(String input) {
        String value = input.strip();
        if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }
        Path directory = Path.of(value).normalize();
        if (!directory.isAbsolute() || !Files.isRegularFile(directory.resolve("GTAIV.exe"))) {
            throw new IllegalArgumentException("Expected the absolute path of the folder containing GTAIV.exe");
        }
        return directory;
    }

    private static Properties loadSettings(Path config) throws IOException {
        Path properties = config.resolve("activeragdoll.properties");
        Properties settings = new Properties();
        if (Files.isRegularFile(properties)) {
            try (InputStream input = Files.newInputStream(properties)) {
                settings.load(input);
            }
        }
        return settings;
    }

    private static Path library(Path config, Properties settings) {
        return config.resolve(settings.getProperty("library", LIBRARY));
    }

    public static void export(Path game, Path config) throws IOException {
        Path properties = config.resolve("activeragdoll.properties");
        Properties settings = loadSettings(config);
        Path library = library(config, settings);
        if (!Files.isRegularFile(library)) throw new IOException("Delirium library is missing: " + library);

        Path data = Files.createTempDirectory(config, "nm-export-");
        boolean saved = false;
        try {
            exportData(game, data, library);
            for (String name : DATA) {
                if (Files.size(data.resolve(name)) == 0) throw new IOException("Empty export: " + name);
            }
            settings.setProperty("nm", data.getFileName().toString());
            settings.setProperty("gta", "");
            Path temporary = Files.createTempFile(config, "activeragdoll-", ".part");
            try {
                try (var output = Files.newOutputStream(temporary)) {
                    settings.store(output, "Active Ragdoll");
                }
                Files.move(temporary, properties, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                saved = true;
            } finally {
                Files.deleteIfExists(temporary);
            }
        } finally {
            if (!saved) {
                for (String name : DATA) remove(data.resolve(name));
                remove(data);
            }
        }
    }

    private static void exportData(Path game, Path data, Path library) throws IOException {
        // The SDK stores the loaded character and tuning in process-wide native state. Export
        // with a second instance so failed exports cannot change the simulation's library state.
        Path temporaryLibrary = Files.createTempFile(data, "delirium-export-", ".dll");
        try {
            Files.copy(library, temporaryLibrary, StandardCopyOption.REPLACE_EXISTING);
            try (var sdk = NativeLibrary.getInstance(temporaryLibrary.toAbsolutePath().toString())) {
                var export = sdk.getFunction("nm_export_gta_files");
                int result = export.invokeInt(new Object[]{
                        NmSystem.utf8(game.toString()), NmSystem.utf8(data.toAbsolutePath().toString())
                });
                if (result == 0) return;
                byte[] error = new byte[1024];
                sdk.getFunction("nm_last_error").invokeInt(new Object[]{error, error.length});
                throw new IOException(NmSystem.cstr(error));
            } catch (UnsatisfiedLinkError error) {
                throw new IOException("In-game export needs the Delirium SDK with GTA IV export support", error);
            }
        } finally {
            remove(temporaryLibrary);
        }
    }

    private static void remove(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException error) {
            RagdollForge.LOG.warn("Could not clean up GTA IV export staging file {}", path, error);
        }
    }
}
