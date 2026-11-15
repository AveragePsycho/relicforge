package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Block textures are painted in vanilla's manner (plan 09, revision 2, 2026-11-15). Colour count is not checked: what
 * vanilla's textures share is tone. This test fails only on the two faults that are never right in a fully opaque
 * 16 px block texture: a tonal range (95th minus 5th percentile of luminance) under 10, which reads as featureless
 * mud, or more than 70% of neighbouring pixels dead flat, which reads as vector art. Measured on the first frame,
 * wrapping at the border, the same way as {@code tools/texture_check.py}, which also reports vanilla's softer bands for
 * a person to look at. Textures painted before the rule are listed in {@code src/test/resources/texture_allowlist.txt};
 * the list only shrinks, so a listed texture that now passes fails the test until its line is taken out.
 */
class TextureQualityTest {
    static final Path BLOCK = Path.of("src/main/resources/assets/relicforge/textures/block");
    static final Path ALLOW = Path.of("src/test/resources/texture_allowlist.txt");
    static final double MIN_RANGE = 10, MAX_FLAT = 0.70;

    @Test
    void opaqueBlockTexturesHaveToneAndTexture() throws IOException {
        Set<String> allowed = allowList();
        List<String> bad = new ArrayList<>();
        List<String> fixed = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Stream<Path> files = Files.walk(BLOCK)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".png")).sorted().toList()) {
                String rel = BLOCK.relativize(p).toString().replace('\\', '/');
                seen.add(rel);
                String why = problem(ImageIO.read(p.toFile()));
                if (why != null && !allowed.contains(rel)) bad.add(rel + ": " + why);
                if (why == null && allowed.contains(rel)) fixed.add(rel);
            }
        }
        List<String> stale = allowed.stream().filter(a -> !seen.contains(a)).toList();
        assertTrue(bad.isEmpty(), bad.size() + " opaque block textures are featureless or dead flat "
                + "(python3 tools/texture_check.py; paint them beside their vanilla reference):\n  " + String.join("\n  ", bad));
        assertTrue(fixed.isEmpty(), fixed.size() + " textures on the allow-list now pass: take their lines out of "
                + ALLOW + ":\n  " + String.join("\n  ", fixed));
        assertTrue(stale.isEmpty(), stale.size() + " allow-list lines name no texture: take them out:\n  " + String.join("\n  ", stale));
    }

    /** Why an opaque 16 px texture breaks the rule, or null when it keeps it (or is not one the rule covers). */
    static String problem(BufferedImage im) {
        if (im == null || im.getWidth() != 16 || im.getHeight() % 16 != 0) return null;
        double[][] lum = new double[16][16];
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                int argb = im.getRGB(x, y);
                if ((argb >>> 24) != 0xFF) return null;                 // see-through textures are not covered
                lum[y][x] = 0.299 * ((argb >> 16) & 0xFF) + 0.587 * ((argb >> 8) & 0xFF) + 0.114 * (argb & 0xFF);
            }
        double[] flat = new double[256];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) flat[y * 16 + x] = lum[y][x];
        Arrays.sort(flat);
        double range = round1(flat[256 - 13] - flat[12]);
        int still = 0;
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                if (Math.abs(lum[y][x] - lum[y][(x + 1) % 16]) < 1.5) still++;
                if (Math.abs(lum[y][x] - lum[(y + 1) % 16][x]) < 1.5) still++;
            }
        double flatShare = Math.round(still / 512.0 * 100) / 100.0;
        if (range < MIN_RANGE) return "tonal range " + range + " under " + MIN_RANGE;
        if (flatShare > MAX_FLAT) return flatShare + " of neighbours dead flat, over " + MAX_FLAT;
        return null;
    }

    static double round1(double v) { return Math.round(v * 10) / 10.0; }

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
