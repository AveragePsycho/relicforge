package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.works.WritStone;

import java.util.Locale;

/**
 * Every stone a writ can be cut on (core.rune.works.WritStone), a block of each in a grid: hover one (else each in turn)
 * for its name, what it's good for and the rule it bends. Lang keys {@code guide.relicforge.stone.<id>} and
 * {@code .good} / {@code .bad} (Jams 2026-10-27).
 */
public final class StoneChart extends Anim {
    /** A block standing for each stone, in {@link WritStone} order. */
    public static final String[] BLOCKS = {"stone_bricks", "mossy_stone_bricks", "polished_andesite", "polished_granite", "polished_diorite", "bricks",
            "mud_bricks", "cut_sandstone", "tuff", "calcite", "netherrack", "deepslate_bricks", "cut_copper", "weathered_cut_copper", "nether_bricks",
            "polished_blackstone_bricks", "polished_basalt", "red_nether_bricks", "quartz_block", "dripstone_block", "amethyst_block",
            "prismarine_bricks", "dark_prismarine", "gilded_blackstone", "obsidian", "magma_block", "end_stone_bricks", "purpur_block",
            "crying_obsidian", "netherite_block", "sculk", "packed_ice"};
    private static final int PER_TURN = 40, PER = 8, CELL = 18;

    /** The lang id of a stone ("weathered_copper"). */
    public static String id(WritStone s) {
        return s.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        WritStone[] all = WritStone.values();
        int gx = x + 2, gy = y + 2;
        int shown = (int) (time(partial) / PER_TURN) % all.length;
        for (int i = 0; i < all.length; i++) {
            int sx = gx + (i % PER) * CELL, sy = gy + (i / PER) * CELL;
            if (c.hovering(sx, sy, CELL, CELL)) shown = i;
        }
        for (int i = 0; i < all.length; i++) {
            int sx = gx + (i % PER) * CELL, sy = gy + (i / PER) * CELL;
            Draw.box(c, sx, sy, CELL - 1, CELL - 1, i == shown ? Draw.INSET : Draw.STAGE, i == shown ? Draw.BRASS_LIGHT : Draw.EDGE);
            c.iconQuiet(Icon.of("minecraft:" + BLOCKS[i]), sx, sy, 1);
        }
        String id = id(all[shown]);
        int px = gx + PER * CELL + 6, pw = x + w - px - 2;
        c.text("guide.relicforge.stone." + id, px, y + 2, 0xFFF2C14E);
        int ty = y + 13;
        ty += c.paragraph("guide.relicforge.stone." + id + ".good", px, ty, pw, Draw.GOOD) + 3;
        c.paragraph("guide.relicforge.stone." + id + ".bad", px, ty, pw, Draw.WARN);
    }
}
