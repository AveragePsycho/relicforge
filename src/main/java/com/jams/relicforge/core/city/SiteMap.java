package com.jams.relicforge.core.city;

/**
 * The containers of one chunk, packed one int each (brief C: "computed once per chunk and cached"), and the nearest-
 * container rule that turns them into a site for any block. A mark is the site (4 bits), the block's x and z inside the
 * chunk (4 bits each) and its height (12 bits, offset so -2048..2047 fit).
 *
 * <p>A spot takes the site of the nearest marked container within {@link #REACH} blocks across and {@link #DEPTH}
 * blocks up or down, height counting double (so a sewer under a house and the house over it stay apart). Nothing that
 * close: {@link CitySite#NONE}.
 */
public final class SiteMap {
    private SiteMap() {}

    /** How far across a container's site reaches (a city building is rarely wider). */
    public static final int REACH = 20;
    /** How far up or down. */
    public static final int DEPTH = 10;

    public static int pack(CitySite site, int localX, int localZ, int y) {
        return (site.ordinal() & 0xF) << 20 | (localX & 0xF) << 16 | (localZ & 0xF) << 12 | ((y + 2048) & 0xFFF);
    }

    public static CitySite site(int mark) {
        int o = mark >>> 20 & 0xF;
        CitySite[] v = CitySite.values();
        return o < v.length ? v[o] : CitySite.NONE;
    }

    public static int localX(int mark) {
        return mark >>> 16 & 0xF;
    }

    public static int localZ(int mark) {
        return mark >>> 12 & 0xF;
    }

    public static int y(int mark) {
        return (mark & 0xFFF) - 2048;
    }

    /**
     * The site at block ({@code x}, {@code y}, {@code z}) given a lookup of each chunk's marks (null or empty: none).
     * Looks through the chunk the block is in and every chunk within {@link #REACH}.
     */
    public static CitySite at(int x, int y, int z, java.util.function.LongFunction<int[]> marks) {
        int cx = x >> 4, cz = z >> 4, r = (REACH + 15) >> 4;
        long best = Long.MAX_VALUE;
        CitySite site = CitySite.NONE;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int[] m = marks.apply(chunkKey(cx + dx, cz + dz));
            if (m == null) continue;
            int bx = (cx + dx) << 4, bz = (cz + dz) << 4;
            for (int mark : m) {
                CitySite s = site(mark);
                if (s == CitySite.NONE) continue;
                int ex = bx + localX(mark) - x, ez = bz + localZ(mark) - z, ey = y(mark) - y;
                if (Math.abs(ex) > REACH || Math.abs(ez) > REACH || Math.abs(ey) > DEPTH) continue;
                long d = (long) ex * ex + (long) ez * ez + 4L * ey * ey;
                if (d < best) {
                    best = d;
                    site = s;
                }
            }
        }
        return site;
    }

    /** Same packing as Minecraft's ChunkPos.asLong. */
    public static long chunkKey(int cx, int cz) {
        return (long) cx & 0xFFFFFFFFL | ((long) cz & 0xFFFFFFFFL) << 32;
    }
}
