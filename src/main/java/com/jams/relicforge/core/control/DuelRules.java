package com.jams.relicforge.core.control;

import com.jams.relicforge.core.element.ElementBook;
import java.util.ArrayList;
import java.util.List;

/**
 * Duels (rf97f): the caster and what they hit are taken out of the world into an arena of the relic's
 * own, rolled from its seed and element (an ice rink, a scorched ring, a blood pit...), and fight to
 * the death. If nobody has died when time runs out, both are sent back. This class lays the arena out;
 * effect.DuelService builds it, block by block names it gives, and runs the fight. Distances in blocks.
 */
public final class DuelRules {
    private DuelRules() {}

    /** How long a duel lasts before both are sent back, and how long the winner stands there after a kill. */
    public static final int LIMIT_TICKS = 60 * 20, AFTERMATH_TICKS = 60;
    /** Arrival settles before the walls start rising, then they rise a course at a time. */
    public static final int SETTLE_TICKS = 10, COURSE_TICKS = 3;
    /** Floor thickness under the fight, and the walls' height above it. */
    public static final int FLOOR_DEPTH = 2, WALL_HEIGHT = 4;
    /**
     * Tiers of stands stepping up and back from the wall's top (rf136), so the fight has an arena round
     * it rather than a rim over the void; and the highest block anything of the arena reaches.
     */
    public static final int STANDS = 3, TOP = WALL_HEIGHT + STANDS + 1;

    /** What one block of the arena is. */
    public enum Part { AIR, FLOOR, ACCENT, WALL, PILLAR, LIGHT }

    /**
     * An arena's look: which block each part is made of (block ids), and how it reads.
     * {@code under} lights go into the floor (glow from below, as through ice); otherwise they crown the pillars.
     */
    public enum Theme {
        SCORCHED("minecraft:blackstone", "minecraft:magma_block", "minecraft:polished_blackstone_bricks", "minecraft:basalt",
                "minecraft:shroomlight", false),
        RINK("minecraft:packed_ice", "minecraft:blue_ice", "minecraft:snow_block", "minecraft:packed_ice", "minecraft:sea_lantern", true),
        TIDEPOOL("minecraft:prismarine", "minecraft:dark_prismarine", "minecraft:prismarine_bricks", "minecraft:dark_prismarine",
                "minecraft:sea_lantern", true),
        COLOSSEUM("minecraft:smooth_sandstone", "minecraft:cut_red_sandstone", "minecraft:sandstone", "minecraft:chiseled_sandstone",
                "minecraft:lantern", false),
        BLOOD_PIT("minecraft:red_nether_bricks", "minecraft:nether_wart_block", "minecraft:nether_bricks", "minecraft:bone_block",
                "minecraft:shroomlight", false),
        OSSUARY("minecraft:soul_soil", "minecraft:bone_block", "minecraft:deepslate_tiles", "minecraft:bone_block",
                "minecraft:soul_lantern", false),
        FOUNDRY("minecraft:cut_copper", "minecraft:oxidized_cut_copper", "minecraft:waxed_copper_block", "minecraft:exposed_cut_copper",
                "minecraft:end_rod", false),
        ABYSS("minecraft:obsidian", "minecraft:crying_obsidian", "minecraft:obsidian", "minecraft:crying_obsidian",
                "minecraft:end_rod", false),
        GEODE("minecraft:calcite", "minecraft:amethyst_block", "minecraft:smooth_basalt", "minecraft:amethyst_block",
                "minecraft:pearlescent_froglight", true),
        MIRE("minecraft:mud_bricks", "minecraft:moss_block", "minecraft:packed_mud", "minecraft:mud_bricks",
                "minecraft:verdant_froglight", true),
        PIT("minecraft:stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:stone_bricks", "minecraft:mossy_stone_bricks",
                "minecraft:lantern", false);

        public final String floor, accent, wall, pillar, light;
        public final boolean under;

        Theme(String floor, String accent, String wall, String pillar, String light, boolean under) {
            this.floor = floor;
            this.accent = accent;
            this.wall = wall;
            this.pillar = pillar;
            this.light = light;
            this.under = under;
        }

        public String block(Part part) {
            return switch (part) {
                case FLOOR -> floor;
                case ACCENT -> accent;
                case WALL -> wall;
                case PILLAR -> pillar;
                case LIGHT -> light;
                case AIR -> "minecraft:air";
            };
        }
    }

    /** The theme for a relic: its first element decides, its seed picks between the fits. */
    public static Theme theme(List<String> elements, long seed) {
        String e = elements.isEmpty() ? "" : ElementBook.base(elements.get(0));
        Theme[] fits = switch (e) {
            case "fire" -> new Theme[]{Theme.SCORCHED};
            case "ice" -> new Theme[]{Theme.RINK};
            case "water" -> new Theme[]{Theme.TIDEPOOL, Theme.RINK};
            case "earth" -> new Theme[]{Theme.COLOSSEUM, Theme.PIT};
            case "blood" -> new Theme[]{Theme.BLOOD_PIT};
            case "necrotic" -> new Theme[]{Theme.OSSUARY, Theme.BLOOD_PIT};
            case "lightning" -> new Theme[]{Theme.FOUNDRY};
            case "void", "spatial" -> new Theme[]{Theme.ABYSS};
            case "psychic" -> new Theme[]{Theme.GEODE};
            case "corrosive", "verdant" -> new Theme[]{Theme.MIRE};
            case "force" -> new Theme[]{Theme.PIT, Theme.COLOSSEUM};
            default -> Theme.values();
        };
        return fits[(int) Math.floorMod(mix(seed), (long) fits.length)];
    }

    /** One arena: its look, size and outline (0 sides is round), the pillars standing in it, and its floor pattern. */
    public record Arena(Theme theme, int radius, int sides, double turn, List<int[]> pillars, int pattern) {
        /** Where the caster and the target arrive (x, z offsets from the centre), facing each other. */
        public double[] start(boolean caster) {
            double r = radius * 0.6, a = turn + (caster ? Math.PI : 0);
            return new double[]{Math.cos(a) * r, Math.sin(a) * r};
        }

        /** How far out from the centre the arena reaches, stands included (for building and clearing it). */
        public int reach() {
            return radius + 1 + STANDS;
        }

        /** Is (dx, dz) on the floor (inside the wall)? */
        public boolean inside(double dx, double dz) {
            return edge(dx, dz) <= radius - 1.0;
        }

        /**
         * The outline's "distance": for a round arena the plain distance, for a polygon the distance
         * measured to its flat sides, so its walls run straight.
         */
        public double edge(double dx, double dz) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (sides < 3 || d < 1e-9) return d;
            double sector = Math.PI * 2 / sides;
            double a = Math.atan2(dz, dx) - turn;
            double off = a - sector * Math.floor(a / sector) - sector / 2; // from the middle of this side
            return d * Math.cos(off) / Math.cos(sector / 2);
        }

        /** What block {@code dx, dy, dz} from the centre of the floor's top is ({@code dy} 0 is the standing layer). */
        public Part part(int dx, int dy, int dz) {
            // The wall is every block just outside the floor (any of its eight neighbours on it), so it's
            // closed however the outline falls on the grid: nothing slips out at a corner.
            boolean wall = !inside(dx, dz);
            if (wall && !touchesFloor(dx, dz)) return stand(dx, dy, dz);
            if (dy < -FLOOR_DEPTH) return Part.AIR;
            if (dy < 0) {
                if (wall) return Part.WALL;
                if (dy == -1 && theme.under && light(dx, dz)) return Part.LIGHT;
                return dy == -1 && accent(dx, dz) ? Part.ACCENT : Part.FLOOR;
            }
            if (wall) {
                if (dy < WALL_HEIGHT) return Part.WALL;
                // Crenellations on top, every other block round the rim.
                return dy == WALL_HEIGHT && ((dx + dz) & 1) == 0 ? Part.WALL : Part.AIR;
            }
            for (int[] p : pillars) {
                if (p[0] == dx && p[1] == dz) {
                    if (dy < p[2]) return Part.PILLAR;
                    if (dy == p[2] && !theme.under) return Part.LIGHT;
                }
            }
            return Part.AIR;
        }

        /**
         * The stands behind the wall: tier k (1 to {@link #STANDS}) has its seat at WALL_HEIGHT + k over a
         * riser, so they climb away from the fight. Lamps stand along the back row (glow in the risers for
         * themes lit from below), twelve round the ring.
         */
        private Part stand(int dx, int dy, int dz) {
            double o = edge(dx, dz) - radius + 0.5;
            if (o < 0 || o >= STANDS) return Part.AIR;
            int tier = 1 + (int) Math.floor(o), seat = WALL_HEIGHT + tier;
            boolean lamp = false;
            if (tier == STANDS) {
                double a = Math.atan2(dz, dx) - turn, slot = Math.PI * 2 / 12;
                double off = a - slot * Math.round(a / slot);
                lamp = Math.abs(off) * (radius + STANDS - 0.5) < 0.5;
            }
            if (dy == seat) return Part.PILLAR;
            if (dy == seat - 1) return lamp && theme.under ? Part.LIGHT : Part.WALL;
            if (dy == seat + 1 && lamp && !theme.under) return Part.LIGHT;
            return Part.AIR;
        }

        private boolean touchesFloor(int dx, int dz) {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (inside(dx + x, dz + z)) return true;
            return false;
        }

        /** The floor's pattern: rings, spokes or a checker of the accent block. */
        public boolean accent(int dx, int dz) {
            double d = Math.sqrt(dx * dx + dz * dz);
            return switch (pattern) {
                case 0 -> Math.abs(d - radius * 0.35) < 0.5 || Math.abs(d - radius * 0.75) < 0.5;
                case 1 -> {
                    double a = Math.atan2(dz, dx) - turn;
                    double s = Math.abs(Math.sin(a * 3));
                    yield d > 1.5 && s * d < 0.5;
                }
                case 2 -> ((dx >> 1) + (dz >> 1) & 1) == 0 && d < radius * 0.8;
                default -> d < 1.5;
            };
        }

        /** Floor lights (themes that glow from below): a ring of them under the fight. */
        public boolean light(int dx, int dz) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (Math.abs(d - radius * 0.55) >= 0.5) return d < 0.5;
            double a = Math.atan2(dz, dx);
            return Math.floorMod((long) Math.round(a / (Math.PI * 2) * 16), 2L) == 0;
        }
    }

    /** Rolls the arena for a relic. */
    public static Arena arena(List<String> elements, long seed) {
        Theme theme = theme(elements, seed);
        long s = mix(seed ^ 0xD0E1L);
        int radius = 9 + (int) Math.floorMod(s, 5L);
        s = mix(s);
        int[] outlines = {0, 6, 8, 0, 12};
        int sides = outlines[(int) Math.floorMod(s, (long) outlines.length)];
        s = mix(s);
        double turn = unit(s) * Math.PI * 2;
        s = mix(s);
        int count = 4 + 2 * (int) Math.floorMod(s, 3L);
        s = mix(s);
        int pattern = (int) Math.floorMod(s, 4L);
        List<int[]> pillars = new ArrayList<>(count);
        double ring = radius * (0.38 + 0.2 * unit(mix(s ^ 0x51L)));
        for (int i = 0; i < count; i++) {
            // Offset half a step from the start line, so neither duellist arrives inside one.
            double a = turn + Math.PI * 2 * (i + 0.5) / count;
            int height = 2 + (int) Math.floorMod(mix(s + i), 3L);
            pillars.add(new int[]{(int) Math.round(Math.cos(a) * ring), (int) Math.round(Math.sin(a) * ring), height});
        }
        return new Arena(theme, radius, sides, turn, pillars, pattern);
    }

    /** Seconds left, for the bar. */
    public static int secondsLeft(long now, long until) {
        return (int) Math.max(0, (until - now + 19) / 20);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    private static double unit(long v) {
        return (v >>> 11) * 0x1.0p-53;
    }
}
