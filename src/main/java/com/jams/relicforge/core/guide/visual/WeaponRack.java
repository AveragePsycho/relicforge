package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * Every weapon kind on a rack, taken from {@link ArtifactKind} so a new kind shows up by itself.
 * One at a time lifts and glows, with its name under the rack and whether it sweeps.
 */
public final class WeaponRack extends Anim {
    private static final int EACH = 24;
    private final List<ArtifactKind> kinds = new ArrayList<>();

    public WeaponRack() {
        for (ArtifactKind k : ArtifactKind.values()) if (k.category == ArtifactCategory.WEAPON) kinds.add(k);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int perRow = (kinds.size() + 1) / 2;
        int cw = Math.min(34, w / Math.max(1, perRow));
        int left = x + (w - cw * perRow) / 2;
        int on = (int) (t / EACH) % kinds.size();
        for (int r = 0; r < 2; r++) {
            int ry = y + 8 + r * 38;
            c.fill(left - 4, ry + 28, left + cw * perRow + 4, ry + 30, 0xFF5A3A22);
        }
        for (int i = 0; i < kinds.size(); i++) {
            int col = i % perRow, row = i / perRow;
            int ix = left + col * cw + (cw - 24) / 2, iy = y + 8 + row * 38;
            boolean lit = i == on;
            if (lit) {
                Draw.disc(c, ix + 12, iy + 12, 13, Draw.alpha(Draw.EMBER, 0.25));
                iy -= 2 + (int) Math.round(Math.sin((t % EACH) / EACH * Math.PI) * 2);
            }
            c.icon(Icon.artifact(kinds.get(i).id(), "iron", "rare"), ix, iy, 1.5f);
        }
        ArtifactKind k = kinds.get(on);
        Draw.pill(c, "artifact.relicforge.kind." + k.id(), x + w / 2, y + 92, Draw.TEXT);
        if (k.sweeps()) Draw.centred(c, "guide.relicforge.ui.sweeps", x + w / 2, y + 106, Draw.EMBER);
    }
}
