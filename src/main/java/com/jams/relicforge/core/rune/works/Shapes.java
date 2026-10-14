package com.jams.relicforge.core.rune.works;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the shape a module's keystone completes (Runeworks). Shapes are parametric: a Crushing Wheel is any disc
 * of frame blocks 3, 5 or 7 across, a Wash Basin any flat pool of water walled and floored with them, and so on.
 * Bigger only means faster ({@link WorksRules#rate}); it never changes what the module does. Every module's
 * keystone is a frame block itself, and the module works at the lowest tier among its blocks.
 */
public final class Shapes {
    private Shapes() {}

    /** Largest pool a Wash Basin may hold, grates a Sifter may have, and hollow a Cistern may enclose. */
    public static final int MAX_WATER = 24, MAX_GRATES = 9, MAX_HOLLOW = 125, MAX_ANCHOR_HOLLOW = 343;
    /** A Kiln's flue: at least this tall to draw, and no taller counts. */
    public static final int MIN_FLUE = 3, MAX_FLUE = 6;
    /** The smallest inside of an Anchor, each way. */
    public static final int ANCHOR_INSIDE = 3;

    /**
     * What a keystone completes.
     *
     * @param problem null when it's whole, else a key under {@code works.relicforge.problem}
     * @param blocks  the frame blocks it's made of (the keystone among them)
     * @param space   what it works in: a basin's water, a sifter's grates, a kiln's flue, a hollow's inside
     * @param size    how big: a wheel's width, a basin's water, a sifter's grates, a flue's height, a hollow's volume
     * @param tier    0 Crude, 1 Tempered, 2 Resonant: its weakest block's
     */
    public record Shape(ModuleKind kind, String problem, Set<Cell> blocks, Set<Cell> space, int size, int tier) {
        public boolean ok() {
            return problem == null;
        }

        static Shape broken(ModuleKind kind, String problem) {
            return new Shape(kind, problem, Set.of(), Set.of(), 0, 0);
        }
    }

    public static Shape find(ModuleKind kind, Terrain t, Cell key, Side face) {
        if (!t.frame(key)) return Shape.broken(kind, "not_frame");
        return switch (kind) {
            case CRUSH -> wheel(t, key, face);
            case WASH -> basin(t, key, face);
            case SIFT -> sifter(t, key);
            case KILN -> kiln(t, key, face);
            case CISTERN -> hollow(kind, t, key, face, MAX_HOLLOW);
            case ANCHOR -> anchor(t, key, face);
        };
    }

    private static Shape made(ModuleKind kind, Set<Cell> blocks, Set<Cell> space, int size, Terrain t) {
        int tier = 2;
        for (Cell c : blocks) tier = Math.min(tier, Math.max(0, t.tier(c)));
        return new Shape(kind, null, Collections.unmodifiableSet(blocks), Collections.unmodifiableSet(space), size, tier);
    }

    /** The two directions across a face, square to each other. */
    static Side[] axes(Side face) {
        List<Side> across = face.across();
        Side a = across.get(0), b = null;
        for (Side s : across) if (s != a && s != a.opposite()) b = s;
        return new Side[] {a, b};
    }

    /** Whether offset (u, v) from a wheel's hub lies in a disc of radius r (3 wide is the full square). */
    public static boolean inDisc(int u, int v, int r) {
        return u * u + v * v <= r * r + r;
    }

    // --- Crushing Wheel ------------------------------------------------------------------------------

    private static Shape wheel(Terrain t, Cell key, Side face) {
        Side[] ax = axes(face);
        for (int r = 3; r >= 1; r--) {
            Set<Cell> disc = new LinkedHashSet<>();
            boolean whole = true;
            for (int u = -r; u <= r && whole; u++) {
                for (int v = -r; v <= r && whole; v++) {
                    if (!inDisc(u, v, r)) continue;
                    Cell c = key.step(ax[0], u).step(ax[1], v);
                    if (!t.frame(c)) whole = false;
                    else disc.add(c);
                }
            }
            if (whole) return made(ModuleKind.CRUSH, disc, Set.of(), 2 * r + 1, t);
        }
        return Shape.broken(ModuleKind.CRUSH, "crush_disc");
    }

    // --- Wash Basin ----------------------------------------------------------------------------------

    private static Shape basin(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.WASH, "wash_side");
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.WATER) return Shape.broken(ModuleKind.WASH, "wash_water");
        Set<Cell> water = flood(start, Side.FLAT, c -> t.kind(c) == Terrain.Kind.WATER, MAX_WATER);
        if (water == null) return Shape.broken(ModuleKind.WASH, "wash_big");
        if (water.size() < 2) return Shape.broken(ModuleKind.WASH, "wash_small");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        for (Cell w : water) {
            Cell below = w.step(Side.DOWN);
            if (!t.frame(below)) return Shape.broken(ModuleKind.WASH, "wash_floor");
            blocks.add(below);
            for (Side s : Side.FLAT) {
                Cell n = w.step(s);
                if (water.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(ModuleKind.WASH, "wash_walls");
                blocks.add(n);
            }
        }
        return made(ModuleKind.WASH, blocks, water, water.size(), t);
    }

    // --- Sifter --------------------------------------------------------------------------------------

    private static Shape sifter(Terrain t, Cell key) {
        Set<Cell> grates = new LinkedHashSet<>();
        for (Side s : Side.FLAT) {
            Cell n = key.step(s);
            if (t.kind(n) != Terrain.Kind.GRATE || grates.contains(n)) continue;
            Set<Cell> mesh = flood(n, Side.FLAT, c -> t.kind(c) == Terrain.Kind.GRATE, MAX_GRATES - grates.size());
            if (mesh == null) return Shape.broken(ModuleKind.SIFT, "sift_big");
            grates.addAll(mesh);
        }
        if (grates.isEmpty()) return Shape.broken(ModuleKind.SIFT, "sift_mesh");
        for (Cell g : grates) if (t.kind(g.step(Side.DOWN)) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.SIFT, "sift_drop");
        Set<Cell> blocks = new LinkedHashSet<>();
        blocks.add(key);
        return made(ModuleKind.SIFT, blocks, grates, grates.size(), t);
    }

    // --- Kiln ----------------------------------------------------------------------------------------

    private static Shape kiln(Terrain t, Cell key, Side face) {
        if (face.vertical()) return Shape.broken(ModuleKind.KILN, "kiln_side");
        Cell base = key.step(face.opposite());
        if (t.kind(base) != Terrain.Kind.AIR) return Shape.broken(ModuleKind.KILN, "kiln_flue");
        Cell floor = base.step(Side.DOWN);
        if (!t.frame(floor)) return Shape.broken(ModuleKind.KILN, "kiln_floor");
        Set<Cell> blocks = new LinkedHashSet<>();
        Set<Cell> flue = new LinkedHashSet<>();
        blocks.add(floor);
        for (int h = 0; h < MAX_FLUE; h++) {
            Cell c = base.step(Side.UP, h);
            if (t.kind(c) != Terrain.Kind.AIR) break;
            List<Cell> walls = new ArrayList<>(4);
            for (Side s : Side.FLAT) walls.add(c.step(s));
            if (!walls.stream().allMatch(t::frame)) break;
            blocks.addAll(walls);
            flue.add(c);
        }
        if (flue.size() < MIN_FLUE) return Shape.broken(ModuleKind.KILN, "kiln_short");
        return made(ModuleKind.KILN, blocks, flue, flue.size(), t);
    }

    // --- Cistern and Anchor --------------------------------------------------------------------------

    private static Shape hollow(ModuleKind kind, Terrain t, Cell key, Side face, int limit) {
        Cell start = key.step(face.opposite());
        if (t.kind(start) != Terrain.Kind.AIR) return Shape.broken(kind, "hollow_none");
        Set<Cell> inside = flood(start, List.of(Side.values()), c -> t.kind(c) == Terrain.Kind.AIR, limit);
        if (inside == null) return Shape.broken(kind, "hollow_leak");
        Set<Cell> blocks = new LinkedHashSet<>();
        for (Cell c : inside) {
            for (Side s : Side.values()) {
                Cell n = c.step(s);
                if (inside.contains(n)) continue;
                if (!t.frame(n)) return Shape.broken(kind, "hollow_walls");
                blocks.add(n);
            }
        }
        return made(kind, blocks, inside, inside.size(), t);
    }

    private static Shape anchor(Terrain t, Cell key, Side face) {
        Shape s = hollow(ModuleKind.ANCHOR, t, key, face, MAX_ANCHOR_HOLLOW);
        if (!s.ok()) return s;
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Cell c : s.space()) {
            x0 = Math.min(x0, c.x()); y0 = Math.min(y0, c.y()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); y1 = Math.max(y1, c.y()); z1 = Math.max(z1, c.z());
        }
        int dx = x1 - x0 + 1, dy = y1 - y0 + 1, dz = z1 - z0 + 1;
        if (dx * dy * dz != s.space().size()) return Shape.broken(ModuleKind.ANCHOR, "anchor_box");
        if (Math.min(dx, Math.min(dy, dz)) < ANCHOR_INSIDE) return Shape.broken(ModuleKind.ANCHOR, "anchor_small");
        if (s.tier() < 2) return Shape.broken(ModuleKind.ANCHOR, "anchor_tier");
        return s;
    }

    /**
     * The faces of a hollow's walls that look outward (away from its inside): where an Anchor's ring of conduits
     * is carved.
     */
    public static Set<Cell.Face> outerFaces(Shape s, Terrain t) {
        Set<Cell.Face> out = new LinkedHashSet<>();
        for (Cell b : s.blocks()) {
            for (Side side : Side.values()) {
                Cell front = b.step(side);
                if (s.space().contains(front) || s.blocks().contains(front) || t.solid(front)) continue;
                out.add(b.face(side));
            }
        }
        return out;
    }

    /** Cells reachable from {@code start} through {@code ok} cells along {@code sides}; null if more than {@code limit}. */
    static Set<Cell> flood(Cell start, List<Side> sides, java.util.function.Predicate<Cell> ok, int limit) {
        Set<Cell> seen = new LinkedHashSet<>();
        Deque<Cell> todo = new ArrayDeque<>();
        seen.add(start);
        todo.add(start);
        while (!todo.isEmpty()) {
            Cell c = todo.poll();
            for (Side s : sides) {
                Cell n = c.step(s);
                if (seen.contains(n) || !ok.test(n)) continue;
                if (seen.size() >= limit) return null;
                seen.add(n);
                todo.add(n);
            }
        }
        return seen;
    }
}
