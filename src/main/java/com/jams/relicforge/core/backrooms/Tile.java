package com.jams.relicforge.core.backrooms;

/**
 * What the Backrooms layout puts in a block: a kind in the low byte and a variant above it
 * (a wallpaper pattern, a facing, a door's axis and whether it's a real exit). The Minecraft side
 * maps each code to a block state; nothing here knows about blocks.
 */
public final class Tile {
    private Tile() {}

    public static final int AIR = 0, CARPET = 1, CEILING = 2, FILLER = 3, LEDGE = 4,
            /** Wallpaper; variant = pattern. */
            WALL = 5,
            /** Wallpaper with a baseboard at the bottom; variant = pattern. */
            BASEBOARD = 6,
            /** Wallpaper with the baseboard on top, for rooms hung upside down; variant = pattern. */
            CROWN = 7,
            /** A stair you climb walking toward its facing (variant); STAIR_TOP hangs upside down. */
            STAIR = 8, STAIR_TOP = 9,
            /** A fluorescent panel: lit, flickering or dead. Variant: bits 0-2 its facing, 3-4 the wallpaper on its back (wall panels). */
            LIGHT = 10, LIGHT_FLICKER = 11, LIGHT_DEAD = 12,
            /**
             * An office door set in a wall, two blocks tall, seen from one side only (the back is wallpaper).
             * Variant: bits 0-1 the way it faces, bit 2 a real exit, bits 3-4 the wallpaper, bit 5 hung upside down.
             */
            DOOR_LOWER = 13, DOOR_UPPER = 14,
            /** Still water, a block deep, over carpet (the flooded room). You wade through it. */
            WATER = 15,
            /** A cubicle partition, a block high; variant: which of N, E, S, W (bits 0-3) it joins. */
            PARTITION = 16,
            /**
             * Office furniture, variant = facing (N, E, S or W); a monitor's bit 2: still on. Bit 3 on furniture or
             * a partition ({@link #WET}): it stands in water.
             */
            DESK = 17, MONITOR = 18, CHAIR = 19;

    // ---- the Parkade (rf150) ----------------------------------------------------------------------------
    public static final int
            /** Bare concrete (walls, ceilings, ramp bodies, curbs); variant: 0 plain, 1 stained, 2 cracked. */
            CONCRETE = 20,
            /** A deck's floor; variant: a {@link #MARK_LINE_X painted mark}, oil, a crack. */
            PARKADE_FLOOR = 21,
            /** A square column; variant: 0 plain, 1 its hazard-striped foot, 2 + n a painted bay sign (n 0 to 7). */
            PILLAR = 22,
            /** A concrete slab; variant 0 bottom half, 1 top half. */
            CONCRETE_SLAB = 23,
            /** A sodium lamp hung under the ceiling; variant a {@link #LAMP_ON lamp state}. */
            SODIUM_LAMP = 24,
            /** One block of a parked car (two wide, four long); variant: {@link #car}. */
            CAR = 25;

    // ---- the Boiler Rooms (rf150) -----------------------------------------------------------------------
    public static final int
            /** Industrial brick; variant: 0 plain, 1 sooty, 2 damp-stained. */
            BRICK = 26,
            /** Stained concrete floor; variant: 0 plain, 1 stained, 2 a drain grate. */
            BOILER_FLOOR = 27,
            /** Pipes run along the top of a wall; variant: the way they face, away from the wall (N, E, S or W). */
            PIPES = 28,
            /** A catwalk grate (you see down through it). */
            GRATE = 29,
            /** A caged bulb on a wall; variant: bits 0-1 the way it faces, bits 2-3 a {@link #LAMP_ON lamp state}. */
            CAGED_LAMP = 30,
            /** A boiler; variant: {@link #BOILER_SHELL} and the rest, bits 3-4 a facing (the firebox's door). */
            BOILER = 31,
            /** A valve wheel on a pipe stub out of a wall; variant: the way it faces. */
            VALVE = 32,
            /** A floor grate that now and then blows scalding steam. */
            STEAM_VENT = 33;

    // ---- the Pool Rooms (rf150) -------------------------------------------------------------------------
    public static final int
            /** Glazed tile; variant: 0 white, 1 mosaic, 2 pool blue, 3 grimy grout, 4 a dark blue lane stripe. */
            POOL_TILE = 34,
            /** Tiled stairs (and the haunches of arches, upside down); variant: bits 0-1 facing, bit 2 upside down. */
            POOL_STAIR = 35,
            /** A square light set in the ceiling; variant a {@link #LAMP_ON lamp state}. */
            POOL_LIGHT = 36,
            /** A chrome ladder; variant: bits 0-1 the way it faces, bit 3 ({@link #WET}) in water. */
            POOL_LADDER = 37,
            /** A catwalk or ramp-edge railing; variant: the side it stands on (N, E, S or W). */
            RAILING = 38,
            /** Steel-plate stairs; variant: facing. */
            STEEL_STAIR = 39;

    // ---- the Mall (rf158) ------------------------------------------------------------------------------
    public static final int
            /** Polished floor tile; variant: 0 cream, 1 dark checker, 2 grimy, 3 cracked, 4 a shop's blue carpet, 5 a shop's wood. */
            MALL_TILE = 40,
            /**
             * Painted plaster; variant: 0 cream, 1 water-stained, 2 a shop's fascia (colour 0-3 in bits 2-3), 3 a mullion,
             * {@link #MALL_SKIRTING}, {@link #MALL_CLADDING}, {@link #MALL_CEILING}.
             */
            MALL_WALL = 41,
            /** A shop window (you see into the shop); variant: 0 clear, 1 a faded poster behind it, 2 whitewashed, 3 cracked. */
            STOREFRONT = 42,
            /** A roll-down shop grille, pulled shut (you see through it, you don't get through it); variant 0 grille, 1 its bottom rail, 2 its housing. */
            SHUTTER = 43,
            /** A light panel set in the ceiling; variant a {@link #LAMP_ON lamp state}. */
            MALL_LIGHT = 44,
            /** A tiled planter of dry soil. */
            PLANTER = 45,
            /** A dead shrub (in a planter). */
            DEAD_PLANT = 46,
            /** A glass balustrade with a chrome rail; variant: the side it stands on (N, E, S or W). */
            GLASS_RAIL = 47;

    // ---- the Hotel (rf158) -----------------------------------------------------------------------------
    public static final int
            /**
             * Patterned carpet; variant: 0 red, 1 and 7 worn (rf172: worn patches), 2 stained, 3 the ballroom's gold, 4-6 a
             * guest room's rug, border and carpet (rf161), 8 lobby marble (rf172).
             */
            HOTEL_CARPET = 48,
            /** Walls; variant: 0 damask, 1 the dark wood wainscot, 2 damask water-stained, 3 the crown moulding. */
            HOTEL_WALL = 49,
            /** Plaster ceiling; variant: 0 plain, 1 a moulded rose, 2 coffered (rf161), 3 an atrium's glowing laylight (rf172). */
            HOTEL_CEILING = 50,
            /** A brass sconce on a wall; variant: bits 0-1 the way it faces, bits 2-3 a {@link #LAMP_ON lamp state}. */
            SCONCE = 51,
            /**
             * A crystal chandelier hung from the ceiling; variant a {@link #LAMP_ON lamp state}, plus {@link #HUNG} for one hung
             * on a chain in mid-air (rf172, an atrium's) instead of set in the ceiling.
             */
            CHANDELIER = 52,
            /** Carpeted stairs; variant: facing. */
            HOTEL_STAIR = 53;

    // ---- the School (rf158) ----------------------------------------------------------------------------
    public static final int
            /** Linoleum; variant: 0 cream fleck, 1 green fleck, 2 scuffed, 3 the dark border, 4 the canteen's red and cream check (polish pass). */
            LINOLEUM = 54,
            /** Painted block wall; variant: 0 cream, 1 the green dado, 2 stained. */
            SCHOOL_WALL = 55,
            /** A locker; variant: bits 0-1 the way it faces, bits 2-3 its colour. */
            LOCKER = 56,
            /**
             * A chalkboard set in a wall; variant: bits 0-1 the way it faces, bits 2-4 its face: 0 blank, 1 written on, 2-7
             * (polish pass) a section of the classroom board's writing, {@code 2 + column + 3 row} (row 0 the lower block),
             * {@link #BOARD_LOW} a blank board's lower block (its back is the green dado; bits 2-5 since the decor audit).
             */
            CHALKBOARD = 57,
            /** The gym's maple floor; variant: 0 plain, 1 a painted court line. */
            GYM_FLOOR = 58,
            /** Linoleum stairs with a metal nosing; variant: facing. */
            SCHOOL_STAIR = 59;

    // ---- the Library (rf158) ---------------------------------------------------------------------------
    public static final int
            /** A bookcase; variant: 0 full, 1 gaps, 2 dusty and cobwebbed, 3 empty shelves. */
            BOOKSHELF = 60,
            /** Floor; variant: 0 parquet, 1 worn parquet, 2 a red reading-room rug. */
            LIBRARY_FLOOR = 61,
            /** Walls; variant: 0 oak panelling, 1 dark panelling, 2 the coffered ceiling. */
            LIBRARY_WALL = 62,
            /** A green banker's lamp on a reading table; variant a {@link #LAMP_ON lamp state}. */
            READING_LAMP = 63,
            /** A pendant lamp hung from the ceiling; variant a {@link #LAMP_ON lamp state}. */
            PENDANT = 64,
            /** An oak balustrade round a gallery; variant: the side it stands on. */
            WOOD_RAIL = 65,
            /** Oak stairs; variant: facing. */
            LIBRARY_STAIR = 66;

    // ---- rf161: furnished rooms, machine shops, the Mall's odd corners -----------------------------------
    public static final int
            /** Hotel room furniture; variant {@link #piece}: one of the {@code FURN_} parts. */
            HOTEL_FURNITURE = 67,
            /** A gilt-framed painting (or a mirror) hung on a hotel room wall; variant {@link #piece}, part {@code 2 n + half}. */
            HOTEL_PAINTING = 68,
            /** A fringed table lamp on a nightstand; variant a {@link #LAMP_ON lamp state}. */
            HOTEL_LAMP = 69,
            /** Machine-shop machinery; variant {@link #piece}: one of the {@code MACH_} parts. */
            MACHINE = 70,
            /** The Mall's fittings; variant {@link #piece}: one of the {@code FIX_} parts. */
            MALL_FIXTURE = 71,
            /** A hanging chain (a machine shop's hoist). */
            CHAIN = 72;

    // ---- rf164: the Boiler Rooms' processing plant -------------------------------------------------------
    public static final int
            /** A processing line's fittings; variant {@link #piece}: one of the {@code LINE_} parts, facing the way the line runs. */
            PROCESS = 73,
            /** Goods on a line or stacked on a pallet; variant: one of the {@code GOODS_} kinds. */
            PRODUCT = 74;

    // ---- rf165: hotel guest room doors -------------------------------------------------------------------
    public static final int
            /** A guest room's door, which opens; variant {@link #roomDoor}. */
            ROOM_DOOR = 75;

    /**
     * A guest room door half: facing (N, E, S or W: out of the room), upper half, standing open, hinged on the right,
     * a do-not-disturb card on its handle, which of the room numbers (0-3) its plate shows.
     */
    public static int roomDoor(boolean upper, int facing, boolean open, boolean hingeRight, boolean tag, int number) {
        return of(ROOM_DOOR, (facing & 3) | (upper ? 4 : 0) | (open ? 8 : 0) | (hingeRight ? 16 : 0) | (tag ? 32 : 0) | ((number & 3) << 6));
    }

    // ---- rf172: the Hotel's lobbies, lounges and atriums -----------------------------------------------------
    public static final int
            /** The Hotel's public fittings; variant {@link #piece}: one of the {@code LOBBY_} parts. */
            HOTEL_FIXTURE = 76;

    /**
     * Hotel fittings (rf172): a dumbwaiter's hatch in a corridor wall (shut, or open with a covered tray in it), the
     * reception desk (plain, or with the bell and the register), the pigeonholes of room keys behind it, a settee, a
     * potted palm (pot and fronds), a brass luggage cart, a brass stanchion.
     */
    public static final int LOBBY_DUMBWAITER = 0, LOBBY_DUMBWAITER_OPEN = 1, LOBBY_DESK = 2, LOBBY_DESK_BELL = 3, LOBBY_KEYS = 4,
            LOBBY_SETTEE = 5, LOBBY_PALM = 6, LOBBY_PALM_TOP = 7, LOBBY_LUGGAGE = 8, LOBBY_STANCHION = 9;

    // ---- rf176: the Pool Rooms' halls ------------------------------------------------------------------------
    public static final int
            /** The Pool Rooms' fittings; variant {@link #piece}: one of the {@code POOL_} parts. */
            POOL_FIXTURE = 77;

    /**
     * Pool fittings (rf176): a diving board's stand, a length of board, its springy tip; a lifeguard's chair (its legs
     * and its seat); a lounger; a lane rope's floats lying on the water; a porthole into a pool's tank; a lamp set in a
     * pool's wall under the water; an enamel lamp hung on a chain over the water.
     */
    public static final int POOL_STAND = 0, POOL_BOARD = 1, POOL_BOARD_TIP = 2, POOL_CHAIR = 3, POOL_CHAIR_TOP = 4, POOL_LOUNGER = 5,
            POOL_ROPE = 6, POOL_PORTHOLE = 7, POOL_LAMP = 8, POOL_PENDANT = 9;

    /** A pool lounger, two blocks long (rf180); variant {@link #piece}: {@link #LOUNGER_FOOT} or {@link #LOUNGER_HEAD}, facing the way its feet point. */
    public static final int LOUNGER = 78;
    public static final int LOUNGER_FOOT = 0, LOUNGER_HEAD = 1;

    // ---- the Mall's polish: concourse furniture, shop signs --------------------------------------------------
    public static final int
            /** The Mall's public furniture; variant {@link #piece}: one of the {@code DECOR_} parts. */
            MALL_DECOR = 79,
            /** A shop's sign over its open front, readable from both sides; variant {@link #mallSign}. */
            MALL_SIGN = 80;

    /**
     * Mall furniture: a slatted bench, a steel litter bin, a directory (its plinth and its lit map), a plastic palm (its
     * pot and its fronds), a skylight in the ceiling, a banner hung in an atrium (its rod and its tail), a wet-floor sign.
     */
    public static final int DECOR_BENCH = 0, DECOR_BIN = 1, DECOR_DIRECTORY = 2, DECOR_DIRECTORY_TOP = 3, DECOR_PALM = 4,
            DECOR_PALM_TOP = 5, DECOR_SKYLIGHT = 6, DECOR_BANNER_TOP = 7, DECOR_BANNER = 8, DECOR_WET_FLOOR = 9;

    /** The words over the Mall's shops: one per kind of shop (the empty ones say they're closed). */
    public static final int SIGN_STYLE = 0, SIGN_GAMES = 1, SIGN_DINER = 2, SIGN_COPIES = 3, SIGN_CLOSED = 4;

    /**
     * One of a shop sign's two blocks: {@code facing} N or E (the wall runs across it), {@code word} a {@code SIGN_} word,
     * {@code end} 0 for the block at the wall's lower x or z, 1 the other; {@code lit} its letters still glowing.
     */
    public static int mallSign(int facing, int word, int end, boolean lit) {
        return piece(MALL_SIGN, facing, word * 2 + end) | (lit ? of(0, 64) : 0);
    }

    public static boolean signLit(int code) {
        return (variant(code) & 64) != 0;
    }

    // ---- the polish pass: the School's, the Library's and the Parkade's own furniture --------------------------
    public static final int
            /** The School's fittings; variant {@link #piece}: one of the {@code SCH_} parts. */
            SCHOOL_FIXTURE = 81,
            /** The Library's furniture; variant {@link #piece}: one of the {@code LIB_} parts. */
            LIBRARY_FIXTURE = 82,
            /** The Parkade's fittings; variant {@link #piece}: one of the {@code PK_} parts. */
            PARKADE_FIXTURE = 83;

    /**
     * School fittings: a pupil's desk with its chair built on (facing the way the pupil looks), the teacher's desk, a wall
     * clock, a cork noticeboard, a drinking fountain, a trophy case (its cabinet and its glass top), a canteen table with its
     * benches, a basketball hoop on its backboard, the bell that rings the lessons in. The clock, the noticeboard, the hoop
     * and the bell hang flat on a wall (the block in front of it) and are walked past.
     */
    public static final int SCH_DESK = 0, SCH_TEACHER = 1, SCH_CLOCK = 2, SCH_NOTICES = 3, SCH_FOUNTAIN = 4, SCH_CASE = 5,
            SCH_CASE_TOP = 6, SCH_LUNCH = 7, SCH_HOOP = 8, SCH_BELL = 9;

    /**
     * Library furniture: a long reading table's section (a lamp stands on it), a reading chair, a card catalogue, a globe on
     * its stand, a book trolley, the circulation desk, books piled on the floor, a leather wing chair, a dictionary on its
     * lectern, a library ladder leaning on the stacks (you climb it). The pile and the ladder are walked through.
     */
    public static final int LIB_TABLE = 0, LIB_CHAIR = 1, LIB_CATALOGUE = 2, LIB_GLOBE = 3, LIB_CART = 4, LIB_DESK = 5, LIB_PILE = 6,
            LIB_ARMCHAIR = 7, LIB_LECTERN = 8, LIB_LADDER = 9;

    /**
     * Parkade fittings: a wheel stop at a stall's head, a traffic cone, a pay station, a fire extinguisher's cabinet on a
     * column, a lit exit sign hung from the ceiling, an abandoned shopping trolley, a convex mirror on a column, a steel
     * bollard, a sprinkler main run under the ceiling (along its facing's axis), a jet fan hung from the ceiling. All but the
     * cone, the pay station, the trolley and the bollard are walked through (or over, or under).
     */
    public static final int PK_WHEELSTOP = 0, PK_CONE = 1, PK_PAY = 2, PK_EXTINGUISHER = 3, PK_EXIT = 4, PK_TROLLEY = 5,
            PK_MIRROR = 6, PK_BOLLARD = 7, PK_PIPE = 8, PK_FAN = 9;

    // ---- the Lobby's walls (generation step 1, 2026-10-25) ---------------------------------------------------
    public static final int
            /** What hangs on the Lobby's walls; variant {@link #piece}: one of the {@code OFF_} parts, facing out of its wall. */
            OFFICE_FIXTURE = 90;

    /**
     * Lobby wall fittings: a wall clock, a framed poster, a framed print, a corkboard of memos, a whiteboard, an
     * evacuation plan, a fire alarm's pull station, an extinguisher on its bracket, a thermostat, a light switch. Every one
     * hangs flat on the wall (the block in front of it) and is walked past.
     */
    public static final int OFF_CLOCK = 0, OFF_POSTER = 1, OFF_PRINT = 2, OFF_CORK = 3, OFF_WHITEBOARD = 4, OFF_PLAN = 5,
            OFF_ALARM = 6, OFF_EXTINGUISHER = 7, OFF_THERMOSTAT = 8, OFF_SWITCH = 9;

    // ---- the Lobby's rooms (generation step 2, 2026-10-25) ---------------------------------------------------
    public static final int
            /** The Lobby's furniture; variant {@link #piece}: one of the {@code OFU_} parts, facing out of the wall it stands against. */
            LOBBY_FURNITURE = 91;

    /**
     * Lobby furniture: a filing cabinet, a water cooler, a vending machine (its base and its lit top), a photocopier, archive
     * boxes piled up (part 6, once stacked chairs, is retired), a coat stand, a waste bin, a dead fern in its pot. The fern and the coat stand are
     * thin enough to walk round, not through.
     */
    public static final int OFU_FILING = 0, OFU_COOLER = 1, OFU_VENDING = 2, OFU_VENDING_TOP = 3, OFU_COPIER = 4, OFU_BOXES = 5,
            OFU_RETIRED = 6, OFU_COAT = 7, OFU_BIN = 8, OFU_FERN = 9;

    /** A chalkboard face: a blank board's lower block, set in the wall's dado band (its back matches the dado). */
    public static final int BOARD_LOW = 8;

    /** Whether a School, Library or Parkade fitting is nothing to bump into (it hangs on a wall, lies flat, or hangs overhead). */
    static boolean openFixture(int kind, int part) {
        return switch (kind) {
            case SCHOOL_FIXTURE -> part == SCH_CLOCK || part == SCH_NOTICES || part == SCH_HOOP || part == SCH_BELL;
            case LIBRARY_FIXTURE -> part == LIB_PILE || part == LIB_LADDER;
            case PARKADE_FIXTURE -> part == PK_WHEELSTOP || part == PK_EXTINGUISHER || part == PK_EXIT || part == PK_MIRROR
                    || part == PK_PIPE || part == PK_FAN;
            default -> false;
        };
    }

    /**
     * STEEL_STAIR's variant bits for the Mall's dead escalators (their own grooved steps), and for the balustrade on the
     * step's right going up (else its left).
     */
    public static final int ESCALATOR = 4, ESCALATOR_FAR = 8;

    /** MALL_WALL variants past the sign colours: plaster with a granite skirting, an escalator's steel cladding, the ceiling. */
    public static final int MALL_SKIRTING = 16, MALL_CLADDING = 17, MALL_CEILING = 18;

    /** A chandelier's variant bit: hung on its chain in mid-air (rf172). */
    public static final int HUNG = 4;

    /** Hotel furniture parts: a double bed's four blocks (head or foot, its left or right), and the rest. */
    public static final int FURN_BED_HEAD_L = 0, FURN_BED_HEAD_R = 1, FURN_BED_FOOT_L = 2, FURN_BED_FOOT_R = 3,
            FURN_NIGHTSTAND = 4, FURN_ARMCHAIR = 5, FURN_WARDROBE = 6, FURN_WARDROBE_TOP = 7, FURN_DESK = 8, FURN_FIREPLACE = 9;
    /** Machine parts: a press is a die plate on the floor, its ram over it and the crosshead over that. */
    public static final int MACH_LATHE = 0, MACH_DRILL = 1, MACH_DRILL_HEAD = 2, MACH_SAW = 3, MACH_PRESS_DIE = 4,
            MACH_PRESS_RAM = 5, MACH_PRESS_HEAD = 6, MACH_GRINDER = 7, MACH_FLYWHEEL = 8, MACH_CABINET = 9;
    /**
     * Processing-line parts (rf164): a conveyor belt, the belt under a band saw, the curtained hatch the line ends in
     * (low and top), the overhead rail, a wrapped form hung from it (top and low), a strip curtain, a scalding vat, the
     * feed chute out of the ceiling.
     */
    public static final int LINE_BELT = 0, LINE_BLADE = 1, LINE_END = 2, LINE_END_TOP = 3, LINE_RAIL = 4, LINE_FORM = 5,
            LINE_FORM_LOW = 6, LINE_CURTAIN = 7, LINE_VAT = 8, LINE_CHUTE = 9;
    /** The goods a line makes: the raw lump, halved, pressed into a brick, papered; the orb, tinned, labelled. */
    public static final int GOODS_LUMP = 0, GOODS_HALVED = 1, GOODS_BRICK = 2, GOODS_PARCEL = 3, GOODS_ORB = 4, GOODS_TIN = 5,
            GOODS_LABELLED = 6;
    /** Mall fittings. */
    public static final int FIX_MANNEQUIN = 0, FIX_MANNEQUIN_TOP = 1, FIX_ARCADE = 2, FIX_ARCADE_TOP = 3, FIX_TABLE = 4,
            FIX_CHAIR = 5, FIX_RACK = 6, FIX_COUNTER = 7, FIX_HORSE = 8, FIX_PAYPHONE = 9;

    // ---- the Abyss (Abyss step 1) ---------------------------------------------------------------------------
    public static final int
            /** An air bladder on a chain: a pale sac you burst for air; variant 0 full. */
            AIR_BLADDER = 84,
            /** The drain grate at the bottom of a Pool Rooms hall's deep end: it pulls you down into the Abyss. */
            DRAIN = 85,
            /** The Abyss's odds and ends, standing in water; variant one of the {@code PROP_} kinds. */
            ABYSS_PROP = 86,
            /** Abyss step 4: a block of bone (a whale fall's); variant its axis, 0 up, 1 along x, 2 along z. */
            BONE = 87,
            /** Silt settled in a heap (mud). */
            SILT = 88,
            /** A floor's Lost Property container, lost down here; variant: bits 0-1 the way it faces, bits 2-4 its floor (FloorStock order). */
            LOST = 89;

    /**
     * Abyss props: a chain hanging (waterlogged), a lifeboat's planking and its gunwale slab, a buoy's red and white
     * bands, a lamp hung on a chain.
     */
    public static final int PROP_CHAIN = 0, PROP_HULL = 1, PROP_GUNWALE = 2, PROP_BUOY_RED = 3, PROP_BUOY_WHITE = 4,
            PROP_LAMP = 5,
            /** Abyss step 2: a black cable, a bare bulb on the end of one (lit, or dead), rusted iron (an anchor chain's), the Riser's lift controls. */
            PROP_CABLE = 6, PROP_BULB = 7, PROP_BULB_DEAD = 8, PROP_IRON = 9, PROP_LIFT = 10,
            /**
             * Abyss step 4: a filter screen's grille (water through it, you don't get through it), the Aquarium tunnel's
             * thick glass (dry behind it), a whale fall's heap of picked parts (and the heap once you've picked it over), a
             * bubble vent's grating.
             */
            PROP_SCREEN = 11, PROP_GLASS = 12, PROP_HEAP = 13, PROP_HEAP_PICKED = 14, PROP_VENT = 15,
            /** A prop's variant bit: it hangs in air, not water (the chain in the Riser's lift well). */
            PROP_DRY = 16;

    /** Whether an Abyss prop is a whole block (no water in it): the planking, the buoys, the iron, the lift controls. */
    public static boolean propSolid(int variant) {
        return variant == PROP_HULL || variant == PROP_BUOY_RED || variant == PROP_BUOY_WHITE || variant == PROP_IRON || variant == PROP_LIFT
                || variant == PROP_GLASS;
    }

    /**
     * Abyss step 2: a variant bit any tile can carry, for a block standing under water (a sunken floor's furniture, a
     * chandelier hung in the Abyss). The Minecraft side waterlogs it if it can be, and puts water there instead if it
     * can't and you could swim into it (so nothing in the water holds a dry pocket you could breathe in).
     */
    public static final int SUNK = 1 << 20;

    public static int sunk(int code) {
        return code == AIR ? of(WATER, 0) : code | (SUNK << 8);
    }

    public static boolean isSunk(int code) {
        return (variant(code) & SUNK) != 0;
    }

    /** The tile without its {@link #SUNK} bit. */
    public static int dry(int code) {
        return code & ~(SUNK << 8);
    }

    /** A furnishing: its kind, the way its front faces (N, E, S or W) and its part. */
    public static int piece(int kind, int facing, int part) {
        return of(kind, (facing & 3) | (part << 2));
    }

    public static int piecePart(int code) {
        return (variant(code) >> 2) & 15;
    }

    /** Lamp states (the sodium lamps, caged bulbs and pool lights). */
    public static final int LAMP_ON = 0, LAMP_FLICKER = 1, LAMP_DEAD = 2;

    /** Parkade floor marks: a painted line along x or z, oil, a painted arrow (N, E, S, W), a crack. */
    public static final int MARK_NONE = 0, MARK_LINE_X = 1, MARK_LINE_Z = 2, MARK_OIL = 3, MARK_ARROW = 4, MARK_CRACK = 8;

    /** Boiler parts: plain riveted shell, a band of rivets, the firebox (glowing), the flue going up. */
    public static final int BOILER_SHELL = 0, BOILER_BAND = 1, BOILER_FIREBOX = 2, BOILER_FLUE = 3;

    /** rf161: a car is three blocks wide, five long and two high (the cabin and roof stand on the middle three rows). */
    public static final int CAR_WIDTH = 3, CAR_LENGTH = 5;

    /**
     * A car block: {@code facing} the way its front points, {@code w} 0 (its left, seen from behind) to 2,
     * {@code l} 0 (the front row) to 4, {@code layer} 0 (the body) or 1 (the cabin), {@code colour} 0 to 3.
     */
    public static int car(int facing, int w, int l, int layer, int colour) {
        return of(CAR, facing | (carPart(w, l, layer) << 2) | (colour << 7));
    }

    /** A car block's part, 0 to 29: {@code w + 3 l + 15 layer}. */
    public static int carPart(int w, int l, int layer) {
        return w + CAR_WIDTH * l + CAR_WIDTH * CAR_LENGTH * layer;
    }

    /** Whether a car has a cabin block over row {@code l} (the bonnet and boot rows are one block high). */
    public static boolean carCabin(int l) {
        return l >= 1 && l <= 3;
    }

    /** A door's style: which level's door it is (the office door, the stairwell door, the boiler door, the pool door). */
    public static final int STYLE_OFFICE = 0, STYLE_STAIRWELL = 1, STYLE_BOILER = 2, STYLE_POOL = 3,
            /** rf158: a hotel room's door, a lift's doors, a classroom door, a library's oak door. */
            STYLE_HOTEL = 4, STYLE_ELEVATOR = 5, STYLE_SCHOOL = 6, STYLE_LIBRARY = 7;

    /**
     * One half of a level's door. {@code kind}: 0 locked, 1 the way out ({@code exit}), 2 a way to another
     * level ({@link #passage}). They all look alike: you have to try them.
     */
    public static int door(boolean upper, int facing, int kind, int style) {
        return of(upper ? DOOR_UPPER : DOOR_LOWER, facing | (kind == 1 ? 4 : 0) | (kind == 2 ? 64 : 0) | (style << 7));
    }

    public static boolean passage(int code) {
        return (variant(code) & 64) != 0;
    }

    public static int doorStyle(int code) {
        return (variant(code) >> 7) & 7;
    }

    /** The variant bit for furniture and partitions standing in water (waterlogged). */
    public static final int WET = 8, PARTITION_WET = 16;

    /**
     * A desk's place in a long desk (variant bits 4-5): on its own, the end with the panel leg, between, the end
     * with the drawer pedestal. The leg is at the desk's left seen from its front (the model's low x), the
     * pedestal at its right.
     */
    public static final int DESK_SINGLE = 0, DESK_LEG = 1, DESK_MIDDLE = 2, DESK_PEDESTAL = 3, DESK_SECTION = 16;

    public static int deskSection(int variant) {
        return (variant >> 4) & 3;
    }

    /** Carpet variants: a damp patch, and its dark core. */
    public static final int DAMP = 1, MOLD = 2;
    /** Ceiling variants: a water-stained tile, a tile gone (a dark gap above), an air vent. */
    public static final int STAINED = 1, MISSING = 2, VENT = 3;
    /**
     * Wallpaper wear and fixtures (bits 2-4 of a WALL or BASEBOARD variant): an outlet above the baseboard,
     * an air vent under the ceiling, a water streak (its top block and where it fades), a tear in the paper
     * (rf371: its top block, the blocks it carries on through, its bottom; bits 6-7 are {@link #tear}).
     */
    public static final int PLAIN = 0, OUTLET = 1, WALL_VENT = 2, STREAK = 3, STREAK_END = 4, PEEL = 5, PEEL_MID = 6, PEEL_END = 7;

    /** Directions for variants. North is -z, east +x. */
    public static final int N = 0, E = 1, S = 2, W = 3, UP = 4, DOWN = 5;

    /** Strange side: a black bar over part of a Redacted floor (filler, drawn black until someone stands at its edge). */
    public static final int REDACTED = FILLER | (1 << 8);
    /**
     * Strange side GW12-GW13: what an Outside piece is made of (grass, an oak's log and leaves, the painted sky and the
     * pale lights set in it) and a grafted Plenum Main's plating and its clamp bands. Filler kinds, so nothing in the
     * levels' rules treats them as anything but solid.
     */
    public static final int GRASS = FILLER | (2 << 8), LOG = FILLER | (3 << 8), LEAVES = FILLER | (4 << 8),
            SKY = FILLER | (5 << 8), SKY_LIGHT = FILLER | (6 << 8), MAIN = FILLER | (7 << 8), MAIN_BAND = FILLER | (8 << 8);

    public static int of(int kind, int variant) {
        return kind | (variant << 8);
    }

    public static int kind(int code) {
        return code & 0xFF;
    }

    public static int variant(int code) {
        return code >>> 8;
    }

    /**
     * Wallpaper (WALL or BASEBOARD) with {@code decor} on the two faces across the wall line: {@code alongZ}
     * for a wall running north-south (decor on its east and west faces), else on its north and south faces.
     */
    public static int wall(int kind, int pattern, int decor, boolean alongZ) {
        return wall(kind, pattern, decor, alongZ, 0);
    }

    /** With a tear's look: bit 0 the other face, bit 1 leaning the other way. */
    public static int wall(int kind, int pattern, int decor, boolean alongZ, int tear) {
        return of(kind, pattern | (decor << 2) | (alongZ ? 32 : 0) | ((tear & 3) << 6));
    }

    /** A wallpaper tile's pattern, decor and axis. */
    public static int pattern(int code) {
        return variant(code) & 3;
    }

    public static int decor(int code) {
        return (variant(code) >> 2) & 7;
    }

    public static boolean alongZ(int code) {
        return (variant(code) & 32) != 0;
    }

    public static int tear(int code) {
        return (variant(code) >> 6) & 3;
    }

    /** One half of an office door facing {@code facing} (N, E, S or W), backed by wallpaper {@code pattern}. */
    public static int door(boolean upper, int facing, boolean exit, int pattern, boolean flipped) {
        return of(upper ? DOOR_UPPER : DOOR_LOWER, facing | (exit ? 4 : 0) | (pattern << 3) | (flipped ? 32 : 0));
    }

    /** A fluorescent panel on a wall, facing {@code facing}, backed by wallpaper {@code pattern}. */
    public static int wallLight(int kind, int facing, int pattern) {
        return of(kind, facing | (pattern << 3));
    }

    /** Whether you can stand in it (air, or the shallow water of a flooded room). */
    public static boolean open(int code) {
        int k = kind(code);
        return k == AIR || k == WATER || k == VALVE || k == CAGED_LAMP || k == POOL_LADDER || k == DEAD_PLANT || k == SCONCE
                || k == READING_LAMP || k == HOTEL_PAINTING || k == HOTEL_LAMP || k == CHAIN
                || k == MALL_FIXTURE && piecePart(code) == FIX_PAYPHONE // it hangs flat on the wall
                || k == ROOM_DOOR // it opens
                || k == OFFICE_FIXTURE // flat on the wall
                || k == HOTEL_FIXTURE && (piecePart(code) == LOBBY_KEYS || piecePart(code) == LOBBY_PALM_TOP)
                || k == MALL_DECOR && (piecePart(code) == DECOR_PALM_TOP || piecePart(code) == DECOR_BANNER_TOP
                        || piecePart(code) == DECOR_BANNER || piecePart(code) == DECOR_WET_FLOOR)
                || k == POOL_FIXTURE && (piecePart(code) == POOL_ROPE || piecePart(code) == POOL_PENDANT)
                || k == PROCESS && (piecePart(code) == LINE_FORM || piecePart(code) == LINE_FORM_LOW || piecePart(code) == LINE_CURTAIN)
                || openFixture(k, piecePart(code));
    }
}
