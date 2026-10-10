package com.jams.relicforge.core.realm;

import com.jams.relicforge.core.rite.Rite;

import java.util.List;

/**
 * A pocket realm's numbers, read from its rite ({@code core.rite.PocketRealmRite}).
 *
 * @param width     blocks across (x, odd, centred on the caster)
 * @param height    blocks from the floor layer up (the floor layer under the caster's feet is the first)
 * @param depth     blocks front to back (z, odd)
 * @param shape     tent (a ridge roof, narrowing upward across x), box, or dome (half an ellipsoid)
 * @param rooms     pockets the relic can hold at once
 * @param guests    allies who may come in with you or through the threshold
 * @param entry     threshold (in and out through the fort's flap) or anywhere (recast to step in from anywhere)
 * @param sanctuary share of max health healed a second inside
 * @param cooldownSeconds seconds between two folds
 * @param capture   move (the space leaves the world until folded back) or copy (the world keeps it)
 * @param joined    (rf64, the Mythic quilted motif) each new fold joins the relic's earlier ones, side by
 *                  side in one pocket with the walls between them gone, instead of a pocket of its own
 * @param regrow    (rf64, on by default) a moved space grows back in the world after it's taken: the world
 *                  heals and the pocket keeps what it took; folding it back (rf237) puts the room back over
 *                  the regrown ground
 */
public record RealmSpec(int width, int height, int depth, String shape, int rooms, int guests, String entry,
                        double sanctuary, int cooldownSeconds, String capture, boolean joined, boolean regrow) {

    public static final String TENT = "tent", BOX = "box", DOME = "dome";
    public static final List<String> SHAPES = List.of(TENT, BOX, DOME);
    public static final String THRESHOLD = "threshold", ANYWHERE = "anywhere";
    public static final String MOVE = "move", COPY = "copy";

    /** Largest half-width and height a realm may have, whatever modifiers do (cells are sized for it). */
    public static final int MAX_HALF = 12, MAX_HEIGHT = 16;

    public RealmSpec {
        width = clampOdd(width);
        depth = clampOdd(depth);
        height = Math.max(3, Math.min(MAX_HEIGHT, height));
        if (!SHAPES.contains(shape)) shape = BOX;
        rooms = Math.max(1, rooms);
        guests = Math.max(0, guests);
        if (!entry.equals(ANYWHERE)) entry = THRESHOLD;
        sanctuary = Math.max(0, sanctuary);
        cooldownSeconds = Math.max(0, cooldownSeconds);
        if (!capture.equals(COPY)) capture = MOVE;
    }

    /** A spec as rf58 knew it: its own pocket, and a moved space stays gone until folded back. */
    public RealmSpec(int width, int height, int depth, String shape, int rooms, int guests, String entry,
                     double sanctuary, int cooldownSeconds, String capture) {
        this(width, height, depth, shape, rooms, guests, entry, sanctuary, cooldownSeconds, capture, false, false);
    }

    private static int clampOdd(int v) {
        v = Math.max(3, Math.min(2 * MAX_HALF + 1, v));
        return v % 2 == 0 ? v - 1 : v;
    }

    public static RealmSpec of(Rite r) {
        return new RealmSpec(r.integer("width", 7), r.integer("height", 5), r.integer("depth", 7), r.str("shape", TENT),
                r.integer("rooms", 1), r.integer("guests", 0), r.str("entry", THRESHOLD), r.num("sanctuary", 0),
                r.integer("cooldown", 60), r.str("capture", MOVE), r.integer("joined", 0) != 0, r.integer("regrow", 1) != 0);
    }

    public int halfWidth() {
        return width / 2;
    }

    public int halfDepth() {
        return depth / 2;
    }

    public boolean anywhere() {
        return entry.equals(ANYWHERE);
    }

    public boolean moves() {
        return capture.equals(MOVE);
    }

    /** Whether the world grows back over a moved space (only a moved space has anything to regrow). */
    public boolean regrows() {
        return moves() && regrow;
    }

    /**
     * Whether the taken space left a hole in the world that stays open until it's folded back (a copy,
     * or a regrown spot, has the world's own blocks there again).
     */
    public boolean returns() {
        return moves() && !regrow;
    }

    /**
     * Whether folding it back puts the pocket's blocks back in the world (rf237): any moved space, regrown
     * or not. A regrown spot gives way to the room again; only a copy just closes its pocket.
     */
    public boolean goesBack() {
        return moves();
    }
}
