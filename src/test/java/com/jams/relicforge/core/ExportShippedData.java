package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.data.PoolLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Writes the built-in pool out as the mod's own datapack (data/relicforge/relicforge/...).
 * Run after changing DefaultAxisPool; DataPoolTest fails until the shipped files match.
 * Usage: java ... com.jams.relicforge.core.ExportShippedData [repoRoot]
 */
public final class ExportShippedData {
    public static final String DIR = "src/main/resources/data/relicforge/relicforge";

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args.length > 0 ? args[0] : ".").resolve(DIR);
        if (Files.exists(root)) {
            try (var walk = Files.walk(root)) {
                // The Facsimile's parts, the runes and the alchemy reagents live here too but don't come from the
                // relic axes (tools/gen_facsimile.py, tools/gen_runes.py, the alchemy data): leave them be.
                Path body = root.resolve("facsimile"), runes = root.resolve("rune"), reagents = root.resolve("reagent");
                for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    if (!p.startsWith(body) && !p.startsWith(runes) && !p.startsWith(reagents) && !p.equals(root)) Files.delete(p);
                }
            }
        }
        Map<String, String> files = shipped();
        for (Map.Entry<String, String> f : files.entrySet()) {
            Path out = root.resolve(f.getKey());
            Files.createDirectories(out.getParent());
            Files.writeString(out, f.getValue());
        }
        System.out.println("wrote " + files.size() + " files to " + root);
    }

    /** Every file the mod ships from code: the relic axes and synergies, and the artifacts. */
    public static Map<String, String> shipped() {
        Map<String, String> files = new java.util.LinkedHashMap<>(PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies()));
        files.putAll(com.jams.relicforge.core.artifact.DefaultArtifactPool.create().export());
        files.putAll(com.jams.relicforge.core.rite.RiteData.export(com.jams.relicforge.core.rite.RiteData.shipped()));
        return files;
    }
}
