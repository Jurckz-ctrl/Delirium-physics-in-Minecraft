package dev.ragdoll.forge;

import com.sun.jna.Platform;
import dev.ragdoll.nm.NmSystem;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Prepares local data for the SDK using the exporter included in the Windows Forge build. */
public final class GtaExport {
    private static final String EXPORTER = "gta-export.exe";
    private static final String LIBRARY = "delirium_physics.dll";
    private static final String RESOURCES = "/activeragdoll-native/windows-x64/";
    private static final List<String> DATA = List.of("character.xrt", "build.txt", "taskparams.txt", NmSystem.NUMBERS_FILE);

    private GtaExport() {}

    public static boolean supported() {
        return Platform.isWindows() && Platform.is64Bit() && Platform.isIntel();
    }

    public static boolean available() {
        return GtaExport.class.getResource(RESOURCES + EXPORTER) != null;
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

    public static void installLibrary(Path config) throws IOException {
        Path library = config.resolve(LIBRARY);
        if (!supported() || Files.isRegularFile(library)) return;
        try (InputStream source = GtaExport.class.getResourceAsStream(RESOURCES + LIBRARY)) {
            if (source == null) return;
            Files.createDirectories(config);
            Path temporary = Files.createTempFile(config, "delirium-", ".part");
            try {
                Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporary, library, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    public static void export(Path game, Path config) throws IOException, InterruptedException {
        installLibrary(config);
        Path properties = config.resolve("activeragdoll.properties");
        Properties settings = new Properties();
        if (Files.isRegularFile(properties)) {
            try (InputStream input = Files.newInputStream(properties)) {
                settings.load(input);
            }
        }
        Path library = config.resolve(settings.getProperty("library", LIBRARY));
        if (!Files.isRegularFile(library)) throw new IOException("Delirium library is missing: " + library);

        Files.createDirectories(config);
        Path data = Files.createTempDirectory(config, "nm-export-");
        Path executable = data.resolve(EXPORTER);
        Path log = data.resolve("export.log");
        boolean saved = false;
        try {
            try (InputStream source = GtaExport.class.getResourceAsStream(RESOURCES + EXPORTER)) {
                if (source == null) throw new IOException("The GTA IV exporter is missing from this mod build");
                Files.copy(source, executable);
            }
            runExporter(game, data, executable, log);
            for (String name : DATA) {
                if (Files.size(data.resolve(name)) == 0) throw new IOException("Empty export: " + name);
            }
            settings.setProperty("nm", data.getFileName().toString());
            // The next startup can use numbers.kv in the export directory without storing the GTA IV path.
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
            remove(executable);
            remove(log);
            if (!saved) {
                for (String name : DATA) remove(data.resolve(name));
                remove(data);
            }
        }
    }

    private static void runExporter(Path game, Path data, Path executable, Path log)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(executable.toAbsolutePath().toString(), game.toString(),
                data.toAbsolutePath().toString())
                .directory(data.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            if (!process.waitFor(90, TimeUnit.SECONDS)) throw new IOException("GTA IV export timed out");
            if (process.exitValue() == 0) return;
            try (InputStream input = Files.newInputStream(log)) {
                String detail = new String(input.readNBytes(512), java.nio.charset.StandardCharsets.UTF_8).strip();
                throw new IOException(detail.isEmpty() ? "Exporter exited with code " + process.exitValue() : detail);
            }
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor();
            }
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
