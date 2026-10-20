package com.jams.relicforge.core.archivist.inside;

/**
 * How a fill's tag and its place pick the look of its block (blight/archivist-inside-design.md Region 6, B2-B7): the
 * extra bits the plans set in a tag beside its meaning (a vein's connections, a battery's tip, a rib's facing), and the
 * cheap per-position picks the generator makes (a plate's place in its 3x3 armour panel). Pure, so the plans, the chunk
 * generator and the previews agree; nothing here moves anything a player stands on or fights over.
 */
public final class Looks {
    private Looks() {}

    // ---- VEIN: bit 0 cleansed (as before); bit 1 a band in a wall (a tendon), else a vein on the floor with its
    // connections to the floor veins beside it in bits 2..5 (north, east, south, west) ----
    public static final int VEIN_BAND = 2, VEIN_N = 4, VEIN_E = 8, VEIN_S = 16, VEIN_W = 32;

    /** A floor vein's tag: cleansed, and which of its four neighbours along the ring (r) and across (z) are veins too. */
    public static int veinTag(boolean clean, int r, int z) {
        int t = clean ? 1 : 0;
        if (RingPlan.vein(r, z - 1)) t |= VEIN_N;
        if (RingPlan.vein(RingPlan.wrap(r + 1), z)) t |= VEIN_E;
        if (RingPlan.vein(r, z + 1)) t |= VEIN_S;
        if (RingPlan.vein(RingPlan.wrap(r - 1), z)) t |= VEIN_W;
        return t;
    }

    // ---- a floor vein's links where the floor steps (as redstone dust goes up and down blocks): bits 6..9 per side
    // (north, east, south, west) the vein beside it lies higher and this one climbs that block's side face to meet it
    // (UP); bits 10..13 it lies lower and this one's tube wraps over its edge to meet the climb coming up (DOWN) ----
    public static final int VEIN_UP_N = 64, VEIN_DOWN_N = 1024;
    /** The side bits in order north, east, south, west; their UP and DOWN bits are these shifted 4 and 8 more. */
    public static final int[] VEIN_SIDES = {VEIN_N, VEIN_E, VEIN_S, VEIN_W};
    /** Each side's step along x and z (north is -z). */
    public static final int[] SIDE_DX = {0, 1, 0, -1}, SIDE_DZ = {-1, 0, 1, 0};
    /** No floor vein in a column ({@link InsidePlan#veinTop}). */
    public static final int NO_VEIN = Integer.MIN_VALUE;

    public static int veinUp(int side) {
        return VEIN_UP_N << side;
    }

    public static int veinDown(int side) {
        return VEIN_DOWN_N << side;
    }

    /** How a floor vein's tube meets its neighbour on {@code side}: 0 not at all, 1 flat, 2 climbing up to it, 3 over its edge down to it. */
    public static int veinLink(int tag, int side) {
        if ((tag & VEIN_SIDES[side]) == 0) return 0;
        return (tag & veinUp(side)) != 0 ? 2 : (tag & veinDown(side)) != 0 ? 3 : 1;
    }

    /**
     * A floor vein's tag joined to the floor veins really beside it (blight/archivist-inside-design.md, Jams' "like
     * redstone"): {@code top} its own top block, {@code tops} its neighbours' (north, east, south, west, {@link #NO_VEIN}
     * where none), {@code climb} per side whether a tube runs up the step between them (the lower one's climb, or for a
     * neighbour lower than this, its climb up to this one), so a vein crossing a ledge goes up its face unbroken.
     */
    public static int veinLinks(int tag, int top, int[] tops, boolean[] climb) {
        int t = tag & 1;
        for (int i = 0; i < 4; i++) {
            if (tops[i] == NO_VEIN) continue;
            t |= VEIN_SIDES[i];
            if (climb[i] && tops[i] > top) t |= veinUp(i);
            else if (climb[i] && tops[i] < top) t |= veinDown(i);
        }
        return t;
    }

    /** A vein running up a step's face in the air over a lower floor vein: cleansed, and the faces it lies on (north, east, south, west bits). */
    public static int wallVeinTag(boolean clean, int sides) {
        return (clean ? 1 : 0) | (sides & (VEIN_N | VEIN_E | VEIN_S | VEIN_W));
    }

    /** A wall band's vein (the tendon between the armour panels' courses). */
    public static int bandTag(boolean clean) {
        return (clean ? 1 : 0) | VEIN_BAND;
    }

    /**
     * A band's tag with the sides it shows (its cord stands proud only toward open air, bits as a floor vein's: north,
     * east, south, west), from what the plan puts beside it. Two open sides side by side are an outside corner: the
     * cords meet there in a mitre ({@link #bandCorner}); no open side is an inside corner's block, the runs either side
     * meeting in front of it.
     */
    public static int bandSides(int tag, int x, int y, int z, InsidePlan.View v) {
        int t = tag & ~(VEIN_N | VEIN_E | VEIN_S | VEIN_W);
        if (open(InsidePlan.at(x, y, z - 1, v))) t |= VEIN_N;
        if (open(InsidePlan.at(x + 1, y, z, v))) t |= VEIN_E;
        if (open(InsidePlan.at(x, y, z + 1, v))) t |= VEIN_S;
        if (open(InsidePlan.at(x - 1, y, z, v))) t |= VEIN_W;
        return t;
    }

    private static boolean open(InsidePlan.Fill f) {
        // a floor vein climbing a step's face is a thin tube in the air: the band's cord still shows behind it
        return f == null || f == InsidePlan.Fill.BARRIER || f == InsidePlan.Fill.VEIN_WALL;
    }

    /** A band turning an outside corner (two neighbouring sides open). */
    public static boolean bandCorner(int tag) {
        boolean n = (tag & VEIN_N) != 0, e = (tag & VEIN_E) != 0, s = (tag & VEIN_S) != 0, w = (tag & VEIN_W) != 0;
        return n && e || e && s || s && w || w && n;
    }

    /** A band's clamp: every third block along a straight run, never on a corner (nor on a block showing no side). */
    public static boolean bandClamp(int tag, int x, int z) {
        int sides = Integer.bitCount(tag & (VEIN_N | VEIN_E | VEIN_S | VEIN_W));
        return Math.floorMod(x + z, 3) == 0 && sides >= 1 && !bandCorner(tag);
    }

    /** The three-step stage the Blight's hold shows: 0 held, 1 sinking (unused until the server has a moment for it), 2 won. */
    public static int stage(boolean clean) {
        return clean ? 2 : 0;
    }

    // ---- TISSUE: tag 3 is tissue the crust once covered, won back (a scar with a few chitin flakes) ----
    public static final int TISSUE_SCAR = 3;

    // ---- BATTERY_SHELL / BATTERY_CORE: bits 0..1 the charge; bit 2 the crystal's (or an inkwell's) top layer ----
    public static final int TIP = 4;

    public static int charge(int tag) {
        return tag & 3;
    }

    // ---- PLATE: tag 0 picks its column in the 3x3 panel from where it is; 1..3 is column 0..2, set by a wall that
    // knows where its ribs fall ----

    /**
     * A plate's place in its 3x3 armour panel, 0..8 (row * 3 + column, row 0 the top): the column from the tag (a
     * wall between ribs) or from x + z (so a wall along x and a bulkhead along z both run across their panels), the
     * row from the height over the floor (each course three high from the floor up).
     */
    public static int panel(int tag, int x, int y, int z) {
        int col = tag >= 1 && tag <= 3 ? tag - 1 : Math.floorMod(x + z, 3);
        int row = 2 - Math.floorMod(y - RingPlan.FLOOR - 1, 3);
        return row * 3 + col;
    }

    /** A wall plate's tag for its place between ribs {@code every} apart (the rib at 0). */
    public static int plateTag(int along, int every) {
        int k = Math.floorMod(along, every);
        return k == 0 ? 0 : 1 + (k - 1) % 3;
    }

    // ---- PLATE_RIB: tag 0 a plain fluted rib; else (part | facing << 2): part 1 the pilaster's shaft, 2 its capital,
    // 3 its plinth, standing proud toward facing (0 north, 1 east, 2 south, 3 west) ----
    public static final int RIB_SHAFT = 1, RIB_CAP = 2, RIB_BASE = 3;

    public static int ribTag(int part, int facing) {
        return part | (facing & 3) << 2;
    }

    public static int ribPart(int tag) {
        return tag & 3;
    }

    public static int ribFacing(int tag) {
        return tag >> 2 & 3;
    }

    /** The way a wall on side {@code z} of a band faces into it: north (0) for the high side, south (2) for the low. */
    public static int wallFacing(int zAcross) {
        return zAcross >= 0 ? 0 : 2;
    }

    // ---- INDEX: bit 0 lit; bit 1 the lectern's pedestal, bit 2 its head (the index stone itself, ring two) ----
    public static final int LECTERN_BASE = 2, LECTERN_HEAD = 4;

    // ---- WAX: bit 0 poured (lit); bits 2..5 a seal's piece + 1 (0 plain wax): (dl + 1) * 3 + (dz + 1) round its middle ----
    public static int sealTag(boolean lit, int dl, int dz) {
        return (lit ? 1 : 0) | (1 + (dl + 1) * 3 + (dz + 1)) << 2;
    }

    /** A wax tag's seal piece, 0 for plain wax, else 1..9. */
    public static int sealPiece(int tag) {
        int p = tag >> 2 & 15;
        return p <= 9 ? p : 0;
    }

    // ---- INK: which look the ink takes, from the ring and the height ----
    /** 0 written (walls, a lectern's book), 1 a faded margin rule on vellum, 2 one on a page, 3 a gutter's stitched seam. */
    public static int ink(int ring, int y) {
        if (ring == 2) return 1;
        if (ring == 3) return y == RingPlan.FLOOR ? 2 : y == RingPlan.FLOOR - 1 ? 3 : 0;
        return 0;
    }

    /** The ring a block's look follows (the Heart's chamber dresses as ring one). */
    public static int ring(int z) {
        int r = Bands.ring(z);
        return r == 2 || r == 3 ? r : 1;
    }

    // ---- BOOKS / SHELF on a falling stack (ring two): bit 2 loose (books jutting a pixel or two, a board cracked and
    // sagging), bits 3..4 the face toward the way (0 north, 1 east, 2 south, 3 west); BOOKS' bits 0..1 stay its shuffle ----
    public static final int LOOSE = 4;

    public static int looseTag(int shuffle, int facing) {
        return (shuffle & 3) | LOOSE | (facing & 3) << 3;
    }

    // ---- ... and torn out once the stack has fallen: bit 5 torn, bits 3..4 the face toward the way (as loose's);
    // BOOKS' bits 0..1 which remains are left (0, 1 books leaning on a lip; 2 a torn page hanging; 3 bare), SHELF's what is left
    // of its board (gone to a lip, its broken end on the left or the right, a gap's lintel stub) ----
    public static final int TORN = 32, TORN_GONE = 0, TORN_LEFT = 1, TORN_RIGHT = 2, TORN_STUB = 3;

    public static int tornTag(int kind, int facing) {
        return (kind & 3) | TORN | (facing & 3) << 3;
    }

    /** The torn look a SHELF (1 + its kind) or BOOKS (1) block takes, 0 for none. */
    public static int torn(int tag, boolean shelf) {
        if ((tag & TORN) == 0) return 0;
        return shelf ? 1 + (tag & 3) : 1;
    }

    public static boolean loose(int tag) {
        return (tag & LOOSE) != 0;
    }

    public static int looseFacing(int tag) {
        return tag >> 3 & 3;
    }

    // ---- CYST (ring one): bit 0 burst (its husk, as before); bit 1 the top of its patch's stack (a dome with a lit
    // yolk eye), bit 2 on the patch's edge (a low dark blister instead) ----
    public static final int CYST_TOP = 2, CYST_EDGE = 4;

    /** A whole cyst's tag: the top of its stack or not, on its patch's edge or not. */
    public static int cystTag(boolean top, boolean edge) {
        return (top ? CYST_TOP : 0) | (top && edge ? CYST_EDGE : 0);
    }

    /** Whether a cyst's tag is its burst husk. */
    public static boolean cystBurst(int tag) {
        return (tag & 1) != 0;
    }

    /** Which blister a whole cyst's block shows: 0 plain skin under its patch's top, 1 a dome, 2 a low edge blister. */
    public static int cystBlister(int tag) {
        if (cystBurst(tag) || (tag & CYST_TOP) == 0) return 0;
        return (tag & CYST_EDGE) != 0 ? 2 : 1;
    }
}
