package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.element.ElementBook;
import java.util.ArrayList;
import java.util.List;

/**
 * Support visuals: the barrier shell, the plates and fragments thrown to an ally, the buff tablets
 * that circle whoever bears a buff, and what each element makes them of. Pure maths; the client draws
 * them ({@code client/vfx/Shells}, {@code client/vfx/Mending}, {@code client/vfx/Tokens}). Distances in
 * blocks, time in ticks, positions relative to the middle of the bearer's hitbox, Y up.
 *
 * <p>A barrier is a shell of thick six-sided plates set over an ellipsoid hugging the bearer, like
 * scale armour. Plates fly in and lock into place when it goes up; each hit knocks loose the plate
 * nearest the blow, so the shell visibly thins as it soaks damage; it bursts when it breaks, and its
 * plates drop when it fades.
 */
public final class ShellShape {
    private ShellShape() {}

    public static final int MIN_PLATES = 18, MAX_PLATES = 48;
    /** Gap between the hitbox and the shell. */
    public static final double CLEARANCE = 0.3;
    /** Plate thickness, as a share of its radius. */
    public static final double THICKNESS = 0.22;
    /** A plate takes this long to fly to its socket; the next one leaves this much later. */
    public static final int FLY_TICKS = 8;
    public static final double STAGGER = 0.35;
    /** The golden angle, for even Fibonacci spacing. */
    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));

    /**
     * One plate: where it sits (relative to the hitbox middle), the outward normal there, its radius
     * (centre to corner) and its turn about the normal.
     */
    public record Plate(double x, double y, double z, double nx, double ny, double nz, double radius, double twist) {}

    /** The shell's half extents for a bearer {@code width} wide and {@code height} tall. */
    public static double[] radii(double width, double height) {
        return new double[]{width * 0.5 + CLEARANCE, height * 0.5 + CLEARANCE * 0.8};
    }

    /** Surface area of the shell's ellipsoid (Knud Thomsen's approximation). */
    static double area(double a, double c) {
        double p = 1.6075;
        double ap = Math.pow(a, p), cp = Math.pow(c, p);
        return 4 * Math.PI * Math.pow((ap * ap + 2 * ap * cp) / 3, 1 / p);
    }

    /** How many plates cover a bearer this size. */
    public static int plateCount(double width, double height) {
        double[] r = radii(width, height);
        int n = (int) Math.round(area(r[0], r[1]) / 0.16);
        return Math.max(MIN_PLATES, Math.min(MAX_PLATES, n));
    }

    /** Plates evenly spread over the shell (a Fibonacci lattice), turned by {@code seed}. */
    public static List<Plate> layout(double width, double height, long seed) {
        double[] r = radii(width, height);
        double a = r[0], c = r[1];
        int n = plateCount(width, height);
        double size = Math.sqrt(area(a, c) / n) * 0.66;
        double spin = (seed & 0xFFFF) / 65536.0 * Math.PI * 2;
        List<Plate> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            double uy = 1 - 2 * (i + 0.5) / n;
            double ring = Math.sqrt(Math.max(0, 1 - uy * uy));
            double th = i * GOLDEN + spin;
            double ux = ring * Math.cos(th), uz = ring * Math.sin(th);
            double nx = ux / a, ny = uy / c, nz = uz / a;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            out.add(new Plate(a * ux, c * uy, a * uz, nx / len, ny / len, nz / len, size, (i * 0.618 % 1) * Math.PI / 3));
        }
        return out;
    }

    /** How many plates a shell of {@code total} shows when it holds {@code fraction} of its strength. */
    public static int attached(int total, double fraction) {
        if (fraction <= 0) return 0;
        return Math.max(1, Math.min(total, (int) Math.ceil(total * Math.min(1, fraction) - 1e-9)));
    }

    /**
     * The attached plate a blow from direction {@code (dx, dy, dz)} (pointing from the bearer toward
     * the attacker) knocks loose: the one facing it most squarely. -1 if none is left.
     */
    public static int struck(List<Plate> plates, boolean[] gone, double dx, double dy, double dz) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int best = -1;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < plates.size(); i++) {
            if (gone[i]) continue;
            Plate p = plates.get(i);
            double d = len < 1e-9 ? -p.y() : (p.nx() * dx + p.ny() * dy + p.nz() * dz) / len;
            if (d > bestDot) {
                bestDot = d;
                best = i;
            }
        }
        return best;
    }

    /** How far plate {@code index} is on its flight to its socket at {@code age} ticks: 0 to 1, eased. */
    public static double seat(double age, int index) {
        double t = (age - index * STAGGER) / FLY_TICKS;
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        return 1 - Math.pow(1 - t, 3);
    }

    /** Ticks until the last of {@code total} plates is seated. */
    public static int assembleTicks(int total) {
        return (int) Math.ceil(FLY_TICKS + Math.max(0, total - 1) * STAGGER);
    }

    // --- thrown pieces -------------------------------------------------------------------------

    /**
     * A point on an arc from {@code from} to {@code to} at {@code t} (0 to 1): a thrown piece rising by
     * {@code lift} at the middle. Returns x, y, z.
     */
    public static double[] arc(double[] from, double[] to, double t, double lift) {
        double u = Math.max(0, Math.min(1, t));
        double h = 4 * u * (1 - u) * lift;
        return new double[]{from[0] + (to[0] - from[0]) * u, from[1] + (to[1] - from[1]) * u + h, from[2] + (to[2] - from[2]) * u};
    }

    /** How high a throw over {@code distance} blocks arcs. */
    public static double lift(double distance) {
        return Math.min(2.5, 0.15 + distance * 0.12);
    }

    /** Ticks a throw over {@code distance} blocks takes. */
    public static int flight(double distance) {
        return (int) Math.round(Math.max(FLY_TICKS, Math.min(24, 5 + distance * 0.8)));
    }

    // --- buff tablets --------------------------------------------------------------------------

    /** Tablets circling one bearer, at most. */
    public static final int MAX_TABLETS = 4;
    /** Radians a tablet travels per tick. */
    public static final double ORBIT_SPEED = 0.045;

    /**
     * Where tablet {@code index} of {@code count} circles a bearer {@code width} wide and {@code height}
     * tall at time {@code t}: x, y, z relative to the hitbox middle, then its facing (radians about Y).
     */
    public static double[] tablet(int index, int count, double t, double width, double height) {
        double ring = width * 0.5 + 0.45;
        double ang = t * ORBIT_SPEED + index * Math.PI * 2 / Math.max(1, count);
        double bob = Math.sin(t * 0.09 + index * 1.7) * 0.06;
        double y = height * 0.08 + bob + (index % 2 == 0 ? 0.0 : 0.12);
        return new double[]{Math.cos(ang) * ring, y, Math.sin(ang) * ring, -ang + Math.PI / 2};
    }

    /** The glyph (in {@code core.ui.StackGlyphs}) carved on the tablet for a buff, by its effect id. */
    public static String glyph(String effectId) {
        String path = effectId.contains(":") ? effectId.substring(effectId.indexOf(':') + 1) : effectId;
        return switch (path) {
            case "strength" -> "fervor";
            case "speed" -> "quicken";
            case "resistance" -> "shell";
            case "regeneration" -> "mend";
            case "haste" -> "keen";
            case "absorption", "fire_resistance" -> "ward";
            case "jump_boost", "slow_falling" -> "poise";
            default -> "radiance";
        };
    }

    // --- materials -----------------------------------------------------------------------------

    /**
     * What an element's plates, fragments and tablets are made of: a block whose texture they wear,
     * or glass ({@code block} empty) tinted {@code rgb}. {@code sound} names how they ring: stone,
     * glass, metal, bone or flesh.
     */
    public record Material(String block, int rgb, String sound) {
        public boolean glass() {
            return block.isEmpty();
        }
    }

    public static Material material(String element) {
        return switch (ElementBook.base(element)) {
            case "earth" -> new Material("minecraft:polished_granite", 0xA07A4A, "stone");
            case "fire" -> new Material("minecraft:magma_block", 0xFF6A2B, "stone");
            case "ice" -> new Material("", 0xBDEBFF, "glass");
            case "water" -> new Material("", 0x5FB8F5, "glass");
            case "corrosive" -> new Material("", 0xA6E04A, "glass");
            case "force" -> new Material("", 0xE6EEF4, "glass");
            case "spatial" -> new Material("", 0x7FE0D0, "glass");
            case "psychic" -> new Material("minecraft:amethyst_block", 0xC77DFF, "glass");
            case "lightning" -> new Material("minecraft:cut_copper", 0xFFB060, "metal");
            case "blood" -> new Material("", 0x9E1028, "flesh");
            case "void" -> new Material("minecraft:crying_obsidian", 0x5B4A8A, "stone");
            case "necrotic" -> new Material("minecraft:bone_block", 0xD8D2B8, "bone");
            case "verdant" -> new Material("minecraft:mangrove_roots", 0x5DBB3F, "wood");
            default -> new Material("minecraft:polished_andesite", 0xC8C8C8, "stone");
        };
    }
}
