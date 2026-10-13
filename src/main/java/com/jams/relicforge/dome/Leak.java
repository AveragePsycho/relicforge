package com.jams.relicforge.dome;

import com.jams.relicforge.core.backrooms.Tile;

/**
 * Backrooms leaks in the dome's wall (rf335): here and there a patch of the wall has gone over to one of the
 * Backrooms' levels, a ragged blob of its wallpaper, tile or brick set in the concrete in that level's storeys (floor,
 * skirting, wall, a light now and then), as if the building behind had worn through. A leak that reaches the ground
 * has a doorway at its foot into that level, and its floor creeps out over the apron in front.
 *
 * <p>Laid out along the wall ({@code u}) and up it ({@code v}, 0 = where you stand on the apron), like {@link WallFace}.
 * Pure, so the worldgen builds it and the sky paints it from the same numbers.
 */
public final class Leak {
    private Leak() {}

    /** One chance of a leak per this many blocks along the wall; its size runs between these. */
    public static final int EVERY = 1024, MIN = 9, MAX = 26;
    public static final float CHANCE = 0.3f;
    /** The rows of a level's storey, repeating up the leak. */
    static final int STOREY = 6;

    /** The levels a leak can be from, Level 0 the likeliest. */
    public static final String[] LEVELS = {"lobby", "lobby", "lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library"};

    /** One leak: its middle along the wall and up it, its size, the level it is from, and whether it reaches the ground. */
    public record Site(int u, int v, int size, String level, int seed) {
        public boolean grounded() {
            return v - size * 0.8 < 0;
        }
    }

    /** The leak in this slot of the wall, or null. None stand across the seam or touch a stair pillar. */
    public static Site site(int slot, int radius) {
        if (hash(slot, 0, 1) >= CHANCE) return null;
        int size = MIN + (int) (hash(slot, 0, 2) * (MAX - MIN + 1));
        int u = slot * EVERY + MAX + (int) (hash(slot, 0, 3) * (EVERY - 2 * MAX));
        boolean ground = hash(slot, 0, 4) < 0.5f;
        int v = ground ? (int) (size * 0.4f) : size + (int) (hash(slot, 0, 5) * 140);
        String level = LEVELS[(int) (hash(slot, 0, 6) * LEVELS.length) % LEVELS.length];
        long half = (long) Math.floor(Math.PI * radius);
        if (u - 2L * size < -half + 2 || u + 2L * size > half - 2) return null;
        for (int du = -2 * size; du <= 2 * size; du += Pillar.WIDE / 2) {
            if (Pillar.covering(u + du, radius) != Integer.MIN_VALUE) return null;
        }
        return new Site(u, v, size, level, slot);
    }

    /** The leak whose patch might cover {@code u}, or null. */
    public static Site near(int u, int radius) {
        int slot = Math.floorDiv(u, EVERY);
        for (int s = slot - 1; s <= slot + 1; s++) {
            Site site = site(s, radius);
            if (site != null && Math.abs(u - site.u()) <= 2 * site.size()) return site;
        }
        return null;
    }

    /** How far into the patch a point is: below 1 inside, its edge ragged. */
    public static float reach(Site s, int u, int v) {
        float du = (u - s.u()) / (float) s.size(), dv = (v - s.v()) / (s.size() * 0.8f);
        float d = (float) Math.sqrt(du * du + dv * dv);
        return d + 0.35f * (noise(u, v, 5, s.seed()) - 0.5f) + 0.15f * (noise(u, v, 2, s.seed() + 7) - 0.5f);
    }

    /** Whether the wall at {@code u}, {@code v} has gone over: wholly inside, or speckled along the ragged edge. */
    public static boolean covers(Site s, int u, int v) {
        float r = reach(s, u, v);
        if (r < 0.85f) return true;
        return r < 1 && hash(u, v, s.seed() + 11) < (1 - r) / 0.15f;
    }

    /** Whether the wall at {@code u}, {@code v} is the doorway at a grounded leak's foot (3 wide, 3 tall). */
    public static boolean doorway(Site s, int u, int v) {
        return s.grounded() && Math.abs(u - s.u()) <= 1 && v >= 0 && v < 3;
    }

    /** Whether the apron {@code out} blocks in front of the wall at {@code u} has the leak's floor creeping over it. */
    public static boolean onApron(Site s, int u, int out) {
        if (!s.grounded()) return false;
        float du = (u - s.u()) / (s.size() * 0.9f), dout = out / (s.size() * 0.55f);
        float d = (float) Math.sqrt(du * du + dout * dout) + 0.35f * (noise(u, out, 4, s.seed() + 3) - 0.5f);
        return d < 1;
    }

    /** What the patch shows at row {@code v}, as a Backrooms tile ({@link Tile}); {@code face} the way it faces (Tile.N..W). */
    public static int tile(Site s, int u, int v, int face) {
        int row = Math.floorMod(v, STOREY);
        boolean light = row == STOREY - 2 && Math.floorMod(u, 7) == 3;
        return switch (s.level()) {
            case "parkade" -> row == 0 ? Tile.of(Tile.PARKADE_FLOOR, 0) : light ? Tile.of(Tile.LIGHT, face)
                    : row == STOREY - 1 ? Tile.of(Tile.CONCRETE, 1) : Math.floorMod(u, 9) < 2 ? Tile.of(Tile.PILLAR, 1) : Tile.of(Tile.CONCRETE, 0);
            case "boiler_rooms" -> row == 0 ? Tile.of(Tile.BOILER_FLOOR, 1) : light ? Tile.of(Tile.CAGED_LAMP, face)
                    : Tile.of(Tile.BRICK, hash(u, v, 17) < 0.3f ? 1 : 0);
            case "pool_rooms" -> row == 0 ? Tile.of(Tile.POOL_TILE, 2) : light ? Tile.of(Tile.LIGHT, face)
                    : row == 1 ? Tile.of(Tile.POOL_TILE, 1) : Tile.of(Tile.POOL_TILE, 0);
            case "mall" -> row == 0 ? Tile.of(Tile.MALL_TILE, 0) : light ? Tile.of(Tile.LIGHT, face)
                    : row == 1 ? Tile.of(Tile.MALL_WALL, Tile.MALL_SKIRTING) : Tile.of(Tile.MALL_WALL, 0);
            case "hotel" -> row == 0 ? Tile.of(Tile.HOTEL_CARPET, 0) : light ? Tile.of(Tile.SCONCE, face)
                    : row <= 2 ? Tile.of(Tile.HOTEL_WALL, 1) : Tile.of(Tile.HOTEL_WALL, 0);
            case "school" -> row == 0 ? Tile.of(Tile.LINOLEUM, 0) : light ? Tile.of(Tile.LIGHT, face)
                    : row <= 2 ? Tile.of(Tile.SCHOOL_WALL, 1) : Tile.of(Tile.SCHOOL_WALL, 0);
            case "library" -> row == 0 ? Tile.of(Tile.LIBRARY_FLOOR, 0) : light ? Tile.of(Tile.LIGHT, face)
                    : row <= 3 ? Tile.of(Tile.BOOKSHELF, 0) : Tile.of(Tile.LIBRARY_WALL, 0);
            default -> row == 0 ? Tile.of(Tile.CARPET, 1) : light ? Tile.of(Tile.LIGHT, face)
                    : row == 1 ? Tile.wall(Tile.BASEBOARD, 0, 0, false) : Tile.wall(Tile.WALL, 0, 0, false);
        };
    }

    /** The floor that creeps out over the apron. */
    public static int floor(Site s) {
        return switch (s.level()) {
            case "parkade" -> Tile.of(Tile.PARKADE_FLOOR, 0);
            case "boiler_rooms" -> Tile.of(Tile.BOILER_FLOOR, 1);
            case "pool_rooms" -> Tile.of(Tile.POOL_TILE, 0);
            case "mall" -> Tile.of(Tile.MALL_TILE, 2);
            case "hotel" -> Tile.of(Tile.HOTEL_CARPET, 2);
            case "school" -> Tile.of(Tile.LINOLEUM, 2);
            case "library" -> Tile.of(Tile.LIBRARY_FLOOR, 0);
            default -> Tile.of(Tile.CARPET, 1);
        };
    }

    /** The colour a level's patch reads as from afar, for the sky's painted copy of the wall. */
    public static int colour(String level) {
        return switch (level) {
            case "parkade" -> 0x8A8A84;
            case "boiler_rooms" -> 0x7A3E2C;
            case "pool_rooms" -> 0xC8D8D8;
            case "mall" -> 0xD8CDB2;
            case "hotel" -> 0x6E2228;
            case "school" -> 0xC9C79E;
            case "library" -> 0x5E4430;
            default -> 0xC9B45E;
        };
    }

    /** Smooth value noise with cells {@code cell} blocks across. */
    static float noise(int x, int y, int cell, int seed) {
        int ix = Math.floorDiv(x, cell), iy = Math.floorDiv(y, cell);
        float fx = (x - ix * cell) / (float) cell, fy = (y - iy * cell) / (float) cell;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy, seed), b = hash(ix + 1, iy, seed), c = hash(ix, iy + 1, seed), d = hash(ix + 1, iy + 1, seed);
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }

    static float hash(int a, int b, int seed) {
        long h = (a * 374761393L + b * 668265263L + seed * 1442695041L + 53 * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
