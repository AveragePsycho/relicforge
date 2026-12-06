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
}
