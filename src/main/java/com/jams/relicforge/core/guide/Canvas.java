package com.jams.relicforge.core.guide;

/**
 * Where the Smith's Guide draws. The game draws it on screen ({@code client.guide.GuiCanvas}); the
 * tests draw it into a recorder, and previews into an image, so every page can be checked offline.
 *
 * <p>Text is always a lang key (formatted with {@code args}), or a literal when the key starts with
 * {@code "="} ({@link #literal}). Text is 9 pixels tall, with lines 10 apart.
 */
public interface Canvas {
    /** A filled rectangle, [x0, x1) by [y0, y1), in ARGB (alpha blends). */
    void fill(int x0, int y0, int x1, int y1, int argb);

    /** One line of text; returns its width. */
    int text(String key, int x, int y, int argb, Object... args);

    int width(String key, Object... args);

    /** One line of text scaled about its top-left corner (1 is normal size). */
    void scaled(String key, float x, float y, float scale, int argb, Object... args);

    /** A paragraph wrapped to {@code w}; returns how tall it was. */
    int paragraph(String key, int x, int y, int w, int argb);

    /** A paragraph wrapped to {@code w} at {@code scale}; returns how tall it was (where scaling can't be done, unscaled). */
    default int paragraph(String key, int x, int y, int w, int argb, float scale) {
        return paragraph(key, x, y, w, argb);
    }

    /**
     * A paragraph wrapped to {@code w} whose keyword links ({@link GuideLinks}) are drawn in {@code linkArgb},
     * underlined; {@code links} finds them in the paragraph's text as the reader sees it. Returns the caption key of
     * the page the hovered link opens, or null. Where links can't be drawn (tests, previews), a plain paragraph.
     */
    default String linkedParagraph(String key, int x, int y, int w, int argb, int linkArgb,
                                   java.util.function.Function<String, java.util.List<GuideLinks.Span>> links) {
        paragraph(key, x, y, w, argb);
        return null;
    }

    /** An item, {@code 16 * scale} pixels square, with its count; hovering it names it (and gives its note). */
    void icon(Icon icon, int x, int y, float scale);

    /**
     * An item with no hover tooltip of its own, for pictures that say what's under the mouse themselves (the
     * weapon rack names the hovered weapon under the rack).
     */
    default void iconQuiet(Icon icon, int x, int y, float scale) {
        icon(icon, x, y, scale);
    }

    /** Hovering this box shows the lang key's text. */
    void tip(int x, int y, int w, int h, String key, Object... args);

    /**
     * A live creature turning on the page, or false where it can't be drawn (the caller draws a
     * stand-in). {@code kind}: "facsimile", "winged" or "sunken".
     */
    default boolean creature(String kind, long seed, int x, int y, int size, float yaw) {
        return false;
    }

    /**
     * rf765: a block as the game draws it, for {@link #blocks}. {@code block} is a registry id ("minecraft:glass", or a
     * bare id for the mod's own), at a corner of the build ({@code x, y, z}, already centred), facing 0 north, 1 east,
     * 2 south, 3 west; {@code tint} scales its colour (1 as it is, under 1 dimmed, over 1 lit).
     */
    record Placed(String block, double x, double y, double z, int facing, float tint) {}

    /**
     * rf765: blocks drawn with their real models, as the world shows them, turned {@code yaw} about the vertical, tipped
     * {@code tilt} toward the reader, {@code scale} pixels a block, centred on ({@code ox, oy}); false where they can't be
     * (offline previews and tests), and the caller draws its own stand-ins.
     */
    default boolean blocks(java.util.List<Placed> blocks, double ox, double oy, double scale, double yaw, double tilt) {
        return false;
    }

    /**
     * A Ponder scene ({@code assets/relicforge/ponder/<id>}, e.g. "build_lathe"), played on a guide page
     * ({@code visual.ScenePlayer}). The page owns it: it ticks it, seeks it and draws it through {@link #scene(Scene, int, int, int, int, float)}.
     */
    interface Scene {
        /** One tick forward (twenty a second while playing). */
        void tick();

        /** A tick while paused: the scene stands still, but the view still turns. */
        default void idle() {}

        /** Ticks played, and the whole scene's length. */
        int time();

        int length();

        /** The keyframes' times, in order (the scene's beats: each new step of the build). */
        int[] keyframes();

        /** Jumps to {@code time}, from the start if it's behind. */
        void seek(int time);

        /** Turns the view a quarter turn (+1 clockwise, -1 back). */
        void turn(int quarters);

        /** The line the scene is saying now (rendered text, not a key), or null before the first. */
        String caption();
    }

    /** rf788: the Ponder scene {@code id}, or null where it can't be played (no Ponder, offline previews and tests). */
    default Scene scene(String id) {
        return null;
    }

    /** rf788: draws {@code scene} in the box; false where it can't. */
    default boolean scene(Scene scene, int x, int y, int w, int h, float partial) {
        return false;
    }

    /** The mouse is over this box (false where there's no mouse, as in tests). */
    default boolean hovering(int x, int y, int w, int h) {
        return false;
    }

    /**
     * Smooth shapes (a writ glyph's cartouche, core.rune.works.GlyphArt). The game draws them with soft edges; here they
     * fall back to filled pixels.
     */
    default void shapes(java.util.List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> prims) {
        for (var p : prims) {
            if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Line l)
                Draw.line(this, l.x0(), l.y0(), l.x1(), l.y1(), l.argb(), Math.max(1, (int) Math.round(l.width())));
            else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Disc d) Draw.disc(this, d.cx(), d.cy(), d.r(), d.argb());
            else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Annulus a)
                Draw.ring(this, a.cx(), a.cy(), (a.r0() + a.r1()) / 2, a.argb(), Math.max(1, (int) Math.round(a.r1() - a.r0())));
        }
    }

    /** Until {@link #unclip}, nothing shows outside this box. */
    default void clip(int x, int y, int w, int h) {}

    default void unclip() {}

    /** Draws {@code r}'s many small fills as one batch where the canvas can (the Margin's web). */
    default void batch(Runnable r) {
        r.run();
    }

    /** A lang key's words, unformatted (the key itself where there is no language, as in tests). */
    default String words(String key) {
        return key;
    }

    static String literal(String s) {
        return "=" + s;
    }
}
