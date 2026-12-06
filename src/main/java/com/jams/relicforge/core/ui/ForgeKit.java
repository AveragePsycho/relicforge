package com.jams.relicforge.core.ui;

import com.jams.relicforge.core.guide.Draw;

import java.util.ArrayList;
import java.util.List;

/**
 * The Forge Kit (UI/UX design, 2026-11-07): the one look every screen, tooltip, overlay and Ponder scene draws with, so
 * they read as one mod. "The player asks, the mod shows": what a player pulls (a hover, Shift, a key, a held tool) is
 * answered fully; nothing is pushed into chat or onto the HUD unasked.
 *
 * <p>New UI takes its colours from here rather than writing hex. The palette is ForgeFrame's walnut and brass
 * ({@link ForgeFrame}) and the guide's ink ({@link Draw}); this class names them by job, so a screen says "the text
 * colour" or "a part that counts" instead of choosing a shade.
 *
 * <p>Lens colours: every in-world readout (the Smith's Square's ghost outlines, a Ponder scene's highlights, a guide
 * picture's lit blocks) uses the same three: {@link #FREE} where something could go, {@link #COUNTS} what is counted now,
 * {@link #NOT_COUNTING} what is close but not counted.
 *
 * <p>Tooltips follow one ladder ({@link Ladder}): the name, then one grey line saying what the thing is for, always;
 * then a short summary while Shift is held. A Ponder scene, when the thing has one, adds Ponder's own "Hold [W]" line.
 */
public final class ForgeKit {
    private ForgeKit() {}

    // --- palette, by job --------------------------------------------------------------------------

    /** Body text, quiet text (roles, hints), a heading or key word, good news, a warning, bad news. */
    public static final int TEXT = Draw.TEXT, MUTED = Draw.MUTED, ACCENT = Draw.EMBER, GOOD = Draw.GOOD, WARN = Draw.WARN, BAD = Draw.BAD;
    /** Chrome: a frame's brass, its lit and shadowed edges, the dark edge round everything, a card's fill. */
    public static final int BRASS = ForgeFrame.BRASS, BRASS_LIGHT = Draw.BRASS_LIGHT, BRASS_DARK = Draw.BRASS_DARK, EDGE = ForgeFrame.EDGE,
            CARD = Draw.CARD, STAGE = Draw.STAGE;

    /** Pure white and black, for a flash at full strength and for the darkest shadow. */
    public static final int WHITE = Draw.WHITE, BLACK = 0xFF000000;

    // --- light, shade and alpha (plan 08: screens never write hex) ----------------------------------

    /** White at {@code alpha} (0 to 255): a sheen or highlight laid over a colour. */
    public static int light(int alpha) {
        return (alpha & 255) << 24 | 0xFFFFFF;
    }

    /** Black at {@code alpha} (0 to 255): a shadow or a dimming laid over a colour. */
    public static int shade(int alpha) {
        return (alpha & 255) << 24;
    }

    /** {@code argb}'s colour at {@code alpha} (0 to 255). */
    public static int alpha(int argb, int alpha) {
        return (alpha & 255) << 24 | argb & 0xFFFFFF;
    }

    /** {@code argb} without its alpha, as vanilla's text and tint calls take it. */
    public static int rgb(int argb) {
        return argb & 0xFFFFFF;
    }

    /** {@code rgb} made fully opaque. */
    public static int opaque(int rgb) {
        return 0xFF000000 | rgb;
    }

    // --- lens colours -----------------------------------------------------------------------------

    /** Where a part (or anything placeable) could go and would count: green. */
    public static final int FREE = 0xFF6BE08A;
    /** What is counted now: gold. */
    public static final int COUNTS = 0xFFE8C77A;
    /** Close but not counted (wrong spot, over its cap, the wrong grade): red. */
    public static final int NOT_COUNTING = 0xFFE0524D;

    /** A lens colour at {@code alpha} (0 to 1), for ghost faces drawn under their outline. */
    public static int ghost(int argb, double alpha) {
        int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    // --- the tooltip ladder -----------------------------------------------------------------------

    /** One tooltip line: a translation key (with its args) and the colour it is drawn in. */
    public record Line(String key, int colour, Object... args) {}

    /**
     * A thing's tooltip: {@code role} is the one line under its name that says what it is for (always shown, grey);
     * {@code summary} the lines shown while Shift is held (what it does when placed, used or fed; which station takes it).
     */
    public record Ladder(String role, List<String> summary) {
        public Ladder {
            summary = List.copyOf(summary);
        }

        public static Ladder of(String role, String... summary) {
            return new Ladder(role, List.of(summary));
        }

        /** The lines under the name: the role, then the summary with Shift held, or a quiet "Shift for more" without. */
        public List<Line> lines(boolean shift) {
            List<Line> out = new ArrayList<>();
            if (role != null && !role.isEmpty()) out.add(new Line(role, MUTED));
            if (summary.isEmpty()) return out;
            if (shift) for (String s : summary) out.add(new Line(s, TEXT));
            else out.add(new Line(SHIFT_HINT, EDGE_HINT));
            return out;
        }
    }

    /** The quiet line that says more is under Shift. */
    public static final String SHIFT_HINT = "tooltip.relicforge.kit.shift";
    /** Its colour: darker than a role line, so it never reads as part of the description. */
    public static final int EDGE_HINT = 0xFF6A6050;

    /** The Spatial Core screen (K): slot rims by what a slot holds, the core's glow, the sacrifice's sparks. */
    public static final class SpatialCore {
        private SpatialCore() {}

        /** The selected ring slot's rim, a toggled-on slot's rim. */
        public static final int SELECTED = 0xFFE8C860, TOGGLED = 0xFF5BC0DE;
        /** Rims: the pyre's offerings, worn trinkets, the inventory, the Kit. */
        public static final int PYRE_EDGE = 0xFF7A3A22, TRINKET_EDGE = 0xFF4F807A, INV_EDGE = 0xFF2A1F15, KIT_EDGE = 0xFF8A6A3A;
        /** A plate that cannot be pressed now, and its label. */
        public static final int PLATE_OFF = 0xFF241A12, LABEL_OFF = 0xFF5A5048;
        /** The core's white-hot heart, a Lattice Ingot's Hive blue, an emblem with no purpose colour, the sacrifice's violet. */
        public static final int HEART = 0xFFFFF4D8, LATTICE = 0xFF3FD0FF, EMBLEM = 0xFFC8A050, SACRIFICE = 0xFFE070FF;
    }

    /** The radial wheels (relics R, the Kit, Metamorph shapes): slot numbers, the picked wedge, the refusal cross. */
    public static final class Wheel {
        private Wheel() {}

        /** A wedge's number: picked, plain, empty, and the faint second number under an emblem. */
        public static final int PICKED = 0xFFFFD24A, NUMBER = 0xFFB8AE9C, NUMBER_EMPTY = 0xFF6A6058, NUMBER_FAINT = 0xFF5A4E44,
                NUMBER_DIM = 0xFF8A7A6A;
        /** A relic or sundry with no rank colour, a wedge that cannot be picked (the red cross), the hub's lit centre. */
        public static final int UNRANKED = 0xFF8A7A60, BLOCKED = 0xD0FF5050, HEART = 0xFFFFF4D8;
        /** Metamorph: the biomass bar (top, bottom, its number), the shed button (hover wash, off, on), a worn part's accent. */
        public static final int BIOMASS_TOP = 0xFFC03030, BIOMASS_BOTTOM = 0xFF6A1010, BIOMASS_TEXT = 0xFFCC8888,
                SHED_WASH = 0x60601010, SHED_OFF = 0xFF6A4040, SHED = 0xFFFF6A5A, FLESH = 0xFF9A1A1A;
        /** Metamorph part slots: arms, hide, senses, legs. */
        public static final int ARMS = 0xFFFF8A70, HIDE = 0xFFD8C8A8, SENSES = 0xFFE8D060, LEGS = 0xFF8FD06A;
    }

    /** The workshop and alchemy stations' games (Instrument): grades, part kinds, metals, the dimming behind a plaque. */
    public static final class Workshop {
        private Workshop() {}

        /** The dimming behind a Leave / Stay plaque, and the black the result card fades in from. */
        public static final int DIM = 0x900A0705, FADE = 0xFF0A0705;
        /** A bench surface's lamp light. */
        public static final int LAMP = 0x30FFF0D0;
        /** Grades on the result card: S (and a new best), B. A, C and below take GOOD, WARN, BAD. */
        public static final int GRADE_S = 0xFFFFD86B, GRADE_B = 0xFF8FC8FF;
        /** Part kinds: a motif's gold, a boon's luck, a trigger's hazard, a modifier's ice, a face holding nothing. */
        public static final int GOLD = 0xFFFFD86B, LUCK = 0xFF7EE08A, HAZARD = 0xFFE8743C, MODIFIER = 0xFF7FD6E8, BARE = 0xFFE6E0F0;
        /** The rig plan's ink beside a station, a pattern's blueprint blue, a perfect streak's glow, clay enough to cast. */
        public static final int RIG_INK = 0xFFF0E6D2, BLUEPRINT = 0xFF8CC4F0, STREAK = 0xFFFFE8A0, CLAY = 0xFFE8D8B0;
        /** Molten metal with no tint of its own. */
        public static final int MOLTEN = 0xFFF2C14E;
        /** Wire by metal: gold, iron, lattice, copper (any other). */
        public static final int WIRE_GOLD = 0xFFF2C94A, WIRE_IRON = 0xFFC8CCD2, WIRE_LATTICE = 0xFF9FE6F0, WIRE_COPPER = 0xFFD9824A;
        /** The Athanor: the output slot's rim, the bottles' rim, an affliction's aspect, a blessing's aspect. */
        public static final int OUTPUT_EDGE = 0xFF5AB08A, BOTTLE_EDGE = 0xFF6A8AA0, AFFLICTION = 0xFFE08080, BLESSING = 0xFF8AB0FF;
    }

    /** Alchemy Seal screen: the press frame, flask, wax and lever. */
    public static final class Seal {
        private Seal() {}

        public static final int BENCH = 0xFF6A4628, BENCH_SHADOW = 0xFF3A2614, GLASS = 0xFFB8CCD8, NECK = 0xFF20242C;
        public static final int WAX = 0xFFB0303A, BAND_DONE = 0xFF3A5A3A, LEVER = 0xFF5A3A22, KNOB = 0xFF4A4650;
        public static final int ARM = 0xFF5A5660, STEM = 0xFF8A6A3A, STAMP = 0xFFC8A040, STAMP_SHADOW = 0xFF8A6A20;
        public static final int TRACK_GREEN = 0xFF2E5A3A;
    }

    /** Casting screen: the relic lumen, the mold ledge and the kiln picker. */
    public static final class Cast {
        private Cast() {}

        public static final int LUMEN = 0xFFC8B4FF, LEDGE = 0xFF6A4A2A, LIT = 0xFFFF8A1A, LABEL = 0xFFFFE6C0;
        public static final int WELL = 0xFF140C08, ROW_CHOSEN = 0xFF4A2A14, ROW_HOVER = 0xFF3A2A1C, ROW = 0xFF1C140E;
        public static final int ROW_GLOW = 0x40FF8A30, SLOT = 0xFF100A06, MOLTEN = 0xFFE8742C, TOO_COLD = 0xA0303844;
    }

    /** Inscription Table: mark grades, the stakes bar, rune hints and the four weave aspects. */
    public static final class Inscription {
        private Inscription() {}

        public static final int OVER = 0xFFFFD86B, PLUS = 0xFF0F2A14, MINUS = 0xFF3A0A0A, NEUTRAL = 0xFF202020;
        /** RGB only: used through a text style's colour. */
        public static final int DOT = 0x8E84A3;
        public static final int MEMORY = 0xFFC9A0FF, PAR = 0xFF24452F, PAST_PAR = 0xFF4A4424;
        public static final int MIGHT = 0xFFE0603A, WARD = 0xFF7FA8D8, FLOW = 0xFF5FD4A0, RITE = 0xFFC77DFF;
    }

    /** Sub-space Pocket and its picker: violet void, parchment tags, slots, the key panel and element hues. */
    public static final class Pocket {
        private Pocket() {}

        public static final int VIOLET = 0xFF8A6AE0, VIOLET_LIGHT = 0xFFC8A0FF, PARCH = 0xFFE6D6B0, PARCH_DARK = 0xFFCDB98E;
        public static final int INK_DARK = 0xFF3A2A1A, INK_SOFT = 0xFF6A5A42, TAG_INK = 0xFF1A1208, OFF = 0xFF5A5048, OFF_TEXT = 0xFF4A4038;
        public static final int SLOT_EDGE = 0xFF2E241A, SLOT_EDGE_DARK = 0xFF2A2017, SLOT = 0xFF0E0A07;
        public static final int VOID_TOP = 0xFF231236, VOID_BOTTOM = 0xFF06040C, VOID_TEXT = 0xFFB8A8E0;
        /** RGB only: alpha is set where they are drawn. */
        public static final int GLOW = 0xAA6EFF, STAR = 0xD8C8FF, VIGNETTE = 0x08040E;
        public static final int KEY_EDGE = 0xFF3A2860, KEY_PANEL = 0xD00A0614, TAB_OFF = 0xFF6A5A48, TAB_OFF_TEXT = 0xFFB0A48C;
        public static final int ROW_HOVER = 0x30A07030, NONE = 0xFF8A7A5A, LOCK_KEPT = 0xFF8A5A20, LOCK_HOVER = 0xFF8A7050;
        public static final int LOCK = 0x506A5A42, TIP = 0xF5140F0A, FACET = 0xFFD8C8A0;
        public static final int CHOSEN = 0x308A6AE0, RULE = 0x30B08A48, KEPT = 0x90120D09;
        public static final int FIRE = 0xFFFF7832, ICE = 0xFF6ED2FF, WATER = 0xFF4C8CFF, VOID = 0xFF8A6AE0, EARTH = 0xFFB08850;
        public static final int BLOOD = 0xFFE63C46, PSYCHIC = 0xFFE070D0, CORROSIVE = 0xFF9AD040, LIGHTNING = 0xFFF0F078;
        public static final int RADIANCE = 0xFFFFE08A, SHADOW = 0xFF7A6AA0, NECROTIC = 0xFF7FA070, VERDANT = 0xFF6FCF5A;
        public static final int METAL = 0xFFB8B8C8, FORCE = 0xFFD0C0A0, SOUND = 0xFFE0C8F0, SPATIAL = 0xFFB0A0F0, WIND = 0xFFC8F0E0;
        public static final int ELEMENT = 0xFFB0A090;
    }

    /** Crew and Inspect screens: own-row wash, levels, the downed bar. */
    public static final class Crew {
        private Crew() {}

        /** RGB only. */
        public static final int SWATCH_NONE = 0x5A4630, TITLE = 0xE8C77A;
        public static final int ME = 0x22E8C77A, LEVEL = 0xFFC9A0FF, DOWNED = 0xFFE07060, HEALTH = 0xFFE05050, HEALTH_BACK = 0xFF902828;
    }

    /** Relic panels: tabs, pips, the writ stone (grooves, chalk, stylus), chart and map marks. */
    public static final class Panel {
        private Panel() {}

        public static final int DANGER = 0xFFB0493A, TAB_IDLE = 0xFF231912, PIP_EMPTY = 0xFF2A2018, ASKING = 0xFFFFB0A0;
        public static final int VEIL = 0xE01C140E, VEIL_EDGE = 0x60B08A5A, GROOVE = 0xE0140E08, GROOVE_LIGHT = 0x70FFF2D8;
        public static final int CHALK = 0xD8EDE6D6, CHALK_SENT = 0x90EDE6D6, CHALK_FAINT = 0x48EDE6D6, CHALK_GHOST = 0x50E8D8B0;
        /** RGB only: alpha is set where they are drawn. */
        public static final int HOLE = 0xE8DCC4, HOT = 0xFFF6E0;
        public static final int STYLUS_TIP = 0xFFC8D0D8, STYLUS = 0xFF8A6A32, STYLUS_LIGHT = 0xFFE0C080;
        public static final int DIM = 0xFF8A7448, CRACKED = 0xFF8E3A2A, HINT_BACK = 0xA0140E08, HINT = 0xA0E8DCC4;
        public static final int GRID = 0x30E8DCC4, CELL = 0x18FFF2D8, NUMBER = 0xFFF0D9A0, PULSE = 0xFFFFF6E0;
        public static final int MARK_ERROR = 0xFFFF6B5E, MARK = 0xFFE8C46A, PLATE_OFF = 0xFF261D15, INPUT_HINT = 0xFF5A5040;
        public static final int MINE = 0xFFF2C14E, MAP_EDGE = 0xFF3A3024, MAP_UNCHARTED = 0xFF4A4238;
        public static final int MAP_KIND3 = 0xFFC03030, MAP_KIND2 = 0xFF8A3A9A, MAP_MARK = 0xFF2A3A7A, MAP_KIND1_RING = 0xFFFFE070;
        public static final int ARROW = 0xFFB02020, ARROW_DOT = 0xFF701010;
    }
}
