package dev.ragdoll.nm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A player's private build of the mod may carry their own config folder inside the jar (`private-config/`, listed in
 * `private-config/index.txt`, one path per line). On start the files missing from the config folder are written
 * there; files already there are never touched. The public jar has no such folder, so this does nothing there.
 * Such a jar holds GTA IV data from the player's own copy: local use only, never shared.
 */
public final class BundledConfig {
    private BundledConfig() {}

    static final String ROOT = "private-config/";

    /** The paths written into `configDir`, empty when the jar carries no config or nothing was missing. */
    public static List<String> restore(Path configDir, ClassLoader loader) throws IOException {
        List<String> written = new ArrayList<>();
        InputStream index = loader.getResourceAsStream(ROOT + "index.txt");
        if (index == null) return written;
        List<String> entries = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                line = line.strip();
                if (!line.isEmpty()) entries.add(line);
            }
        }
        Path root = configDir.toAbsolutePath().normalize();
        for (String entry : entries) {
            Path target = root.resolve(entry).normalize();
            if (!target.startsWith(root) || target.equals(root)) throw new IOException("bad bundled config path: " + entry);
            if (Files.exists(target)) continue;
            try (InputStream data = loader.getResourceAsStream(ROOT + entry)) {
                if (data == null) throw new IOException("bundled config file missing from the jar: " + entry);
                Files.createDirectories(target.getParent());
                Path partial = target.resolveSibling(target.getFileName() + ".part");
                Files.copy(data, partial, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(partial, target);
            }
            written.add(entry);
        }
        return written;
    }
}
