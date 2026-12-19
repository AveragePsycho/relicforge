package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.FacsimileAtlas;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The Facsimile atlas's texels (assets/relicforge/textures/entity/facsimile.png), read once for the bake (horde rework
 * R3): the mid and far meshes are coloured by the texels the full mesh shows. Read from the mod's own resources (the
 * jar, or the source tree for tools and tests). If the picture can't be read, every texel reads mid grey and the bake
 * still works, only flat.
 */
public final class AtlasTexels {
    private AtlasTexels() {}

    static final String RESOURCE = "/assets/relicforge/textures/entity/facsimile.png";
    private static volatile int[] argb;

    /** The atlas, {@code SIZE * SIZE} ARGB texels, row by row. */
    static int[] argb() {
        int[] a = argb;
        if (a != null) return a;
        synchronized (AtlasTexels.class) {
            if (argb == null) argb = load();
            return argb;
        }
    }

    /** Whether the real picture was read (false: grey stand-in). */
    public static boolean loaded() {
        return argb()[0] != GREY_MARK;
    }

    /** ARGB of the texel under atlas coordinates {@code u, v} (0..1). */
    static int at(float u, float v) {
        int n = FacsimileAtlas.SIZE;
        int x = (int) Math.floor(u * n), y = (int) Math.floor(v * n);
        if (x < 0) x = 0;
        else if (x >= n) x = n - 1;
        if (y < 0) y = 0;
        else if (y >= n) y = n - 1;
        return argb()[y * n + x];
    }

    // A grey stand-in carries this odd value in its first texel, so loaded() can tell.
    private static final int GREY_MARK = 0xFF808081;

    private static int[] load() {
        int n = FacsimileAtlas.SIZE;
        BufferedImage img = null;
        try (InputStream in = AtlasTexels.class.getResourceAsStream(RESOURCE)) {
            if (in != null) img = javax.imageio.ImageIO.read(in);
        } catch (Exception | LinkageError ignored) {
            // fall through to the source tree
        }
        if (img == null) {
            Path p = Path.of("src/main/resources" + RESOURCE);
            if (Files.isRegularFile(p)) {
                try {
                    img = javax.imageio.ImageIO.read(p.toFile());
                } catch (Exception | LinkageError ignored) {
                    // grey
                }
            }
        }
        int[] out = new int[n * n];
        if (img == null || img.getWidth() < n || img.getHeight() < n) {
            BodyBaker.warn.accept("Relicforge: the bake couldn't read facsimile.png; crowd bodies far off will be grey");
            java.util.Arrays.fill(out, 0xFF808080);
            out[0] = GREY_MARK;
            return out;
        }
        img.getRGB(0, 0, n, n, out, 0, n);
        if (out[0] == GREY_MARK) out[0] = 0xFF808080;
        return out;
    }
}
