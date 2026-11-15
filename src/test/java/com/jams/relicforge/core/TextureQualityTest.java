package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Block textures are indexed pixel art (plan 09, 2026-11-15): a 16 x 16 texture holds at most 12 colours, an animated
 * strip (16 x 16n) at most 12 a frame and 16 in all. Fully clear pixels do not count; glow layers ({@code *_glow}) are
 * exempt. Textures painted before the rule are listed in {@code src/test/resources/texture_allowlist.txt}; the list
 * can only shrink, so a listed texture that now passes fails the test until its line is taken out.
 * {@code python3 tools/texture_check.py} reports the same numbers (and gradients and off-palette colours) for a painter.
 */
class TextureQualityTest {
    static final Path BLOCK = Path.of("src/main/resources/assets/relicforge/textures/block");
    static final Path ALLOW = Path.of("src/test/resources/texture_allowlist.txt");
    static final int MAX_FRAME = 12, MAX_STRIP = 16;

    /** Textures that truly need more colours (a painting, a map), each with its reason. Keep it short. */
    static final Map<String, String> EXEMPT = Map.of();

    @Test
    void blockTexturesStayIndexed() throws IOException {
        Set<String> allowed = allowList();
        List<String> over = new ArrayList<>();
        List<String> fixed = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Stream<Path> files = Files.walk(BLOCK)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".png")).sorted().toList()) {
                String rel = BLOCK.relativize(p).toString().replace('\\', '/');
                String name = rel.substring(rel.lastIndexOf('/') + 1, rel.length() - 4);
                if (name.endsWith("_glow") || EXEMPT.containsKey(rel)) continue;
                seen.add(rel);
                String why = problem(ImageIO.read(p.toFile()));
                if (why != null && !allowed.contains(rel)) over.add(rel + ": " + why);
                if (why == null && allowed.contains(rel)) fixed.add(rel);
            }
        }
        List<String> stale = allowed.stream().filter(a -> !seen.contains(a)).toList();
        assertTrue(over.isEmpty(), over.size() + " block textures break the colour limit (12, strips 12 a frame and 16 in all). "
                + "Paint them on palette.py ramps with tools/pixel_kit.py:\n  " + String.join("\n  ", over));
        assertTrue(fixed.isEmpty(), fixed.size() + " textures on the allow-list now pass: take their lines out of "
                + ALLOW + ":\n  " + String.join("\n  ", fixed));
        assertTrue(stale.isEmpty(), stale.size() + " allow-list lines name no texture: take them out:\n  " + String.join("\n  ", stale));
    }

    /** Why a texture breaks the rule, or null when it keeps it. */
    static String problem(BufferedImage im) {
        int w = im.getWidth(), h = im.getHeight();
        int frames = h > w && h % w == 0 ? h / w : 1;
        int fh = h / frames;
        Set<Integer> all = new HashSet<>();
        int worst = 0;
        for (int f = 0; f < frames; f++) {
            Set<Integer> cs = new HashSet<>();
            for (int y = f * fh; y < (f + 1) * fh; y++)
                for (int x = 0; x < w; x++) {
                    int argb = im.getRGB(x, y);
                    if ((argb >>> 24) == 0) continue;
                    cs.add(argb);
                }
            all.addAll(cs);
            worst = Math.max(worst, cs.size());
        }
        if (worst > MAX_FRAME) return worst + " colours" + (frames > 1 ? " in a frame" : "");
        if (frames > 1 && all.size() > MAX_STRIP) return all.size() + " colours in the strip";
        return null;
    }

    static Set<String> allowList() throws IOException {
        Set<String> out = new TreeSet<>();
        if (!Files.exists(ALLOW)) return out;
        for (String line : Files.readAllLines(ALLOW)) {
            line = line.strip();
            if (!line.isEmpty() && !line.startsWith("#")) out.add(line);
        }
        return out;
    }
}
