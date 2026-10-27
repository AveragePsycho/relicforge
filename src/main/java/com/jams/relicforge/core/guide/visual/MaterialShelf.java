package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactAlloy;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * The material shelf (guide pass 2026-10-27, Q4 A): every artifact material on shelves by rank, from the live pool, so a
 * datapack's own show too. Hover one (or let the shelf pick) for its rank and the stats it leans a piece towards, and
 * the named alloys it went into that the reader has made ({@link #FOUND}, set by the client), never the ones still to find.
 */
public final class MaterialShelf extends Anim {
    /** The named alloys this reader has made (the client's FoundAlloys); nothing, offline. */
    public static Predicate<String> FOUND = id -> false;

    private static final int COLS = 15, PITCH = 16, EACH = 40;
    private final ArtifactPool pool = DefaultArtifactPool.create();
    private final List<ArtifactMaterial> shelf = new ArrayList<>(pool.materials());

    public MaterialShelf() {
        shelf.sort(Comparator.comparingInt((ArtifactMaterial m) -> m.minRarity().ordinal()).thenComparing(ArtifactMaterial::id));
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        if (shelf.isEmpty()) return;
        int left = x + (w - COLS * PITCH) / 2, top = y + 3;
        int pick = (ticks / EACH) % shelf.size();
        for (int i = 0; i < shelf.size(); i++) {
            int sx = left + (i % COLS) * PITCH, sy = top + (i / COLS) * PITCH;
            if (c.hovering(sx, sy, PITCH, PITCH)) pick = i;
        }
        int rows = (shelf.size() + COLS - 1) / COLS;
        for (int i = 0; i < shelf.size(); i++) {
            ArtifactMaterial m = shelf.get(i);
            int sx = left + (i % COLS) * PITCH, sy = top + (i / COLS) * PITCH;
            int col = Draw.rank(m.minRarity().ordinal());
            c.fill(sx, sy + PITCH - 2, sx + PITCH - 1, sy + PITCH - 1, Draw.alpha(col, i == pick ? 1 : 0.45));
            if (i == pick) Draw.outline(c, sx - 1, sy - 1, PITCH + 1, PITCH + 1, col);
            c.iconQuiet(Icon.of(m.repair()), sx, sy, 0.875f);
        }
        // What the picked one is.
        ArtifactMaterial m = shelf.get(pick);
        int iy = top + rows * PITCH + 3;
        c.fill(x + 2, iy - 2, x + w - 2, y + h - 2, 0x40000000);
        int lx = x + 6;
        lx += c.text(name(c, m), lx, iy, Draw.TEXT) + 6;
        Draw.rankChip(c, m.minRarity().ordinal(), lx + c.width("rarity.relicforge." + Draw.RANKS[m.minRarity().ordinal()]) / 2 + 4, iy);
        int ly = iy + 12;
        lx = x + 6;
        lx += c.text("guide.relicforge.ui.shelf.leans", lx, ly, Draw.MUTED) + 4;
        if (m.leanings().isEmpty()) c.text("guide.relicforge.ui.element.none", lx, ly, Draw.MUTED);
        for (StatLine l : m.leanings()) {
            String key = l.stat().contains("{") ? "guide.relicforge.ui.shelf.element_power" : "attribute.name.relicforge." + l.stat();
            int sw = c.width(key);
            if (lx + sw > x + w - 6) break;
            lx += c.text(key, lx, ly, Draw.GOOD) + 8;
        }
        List<String> made = alloys(m);
        if (!made.isEmpty()) {
            lx = x + 6;
            lx += c.text("guide.relicforge.ui.shelf.alloys", lx, ly + 11, Draw.MUTED) + 4;
            for (String a : made) {
                if (lx + c.width(Canvas.literal(a)) > x + w - 6) break;
                lx += c.text(Canvas.literal(a), lx, ly + 11, Draw.WARN) + 8;
            }
        }
    }

    private static String name(Canvas c, ArtifactMaterial m) {
        return "artifact.relicforge.material." + m.id();
    }

    /** The named alloys made of {@code m} that this reader has made. */
    private List<String> alloys(ArtifactMaterial m) {
        List<String> out = new ArrayList<>();
        for (ArtifactAlloy a : pool.alloys()) {
            if (!FOUND.test(a.id())) continue;
            boolean in = false;
            for (ArtifactAlloy.Part p : a.parts())
                for (String s : p.materials()) in |= s.equals(m.id()) || s.startsWith("#") && s.substring(1).equals(m.set());
            if (in) out.add(a.name());
        }
        return out;
    }
}
