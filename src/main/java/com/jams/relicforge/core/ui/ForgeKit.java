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
}
