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
 * One at a time lifts and glows, with its name under the rack and whether it sweeps; hovering one picks it
 * instead (and holds it while the mouse stays), so the name under the rack is always the one you point at.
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
        boolean held = false;
        for (int i = 0; i < kinds.size(); i++) {
            int[] at = slot(i, left, cw, perRow, y);
            if (c.hovering(at[0] - (cw - 24) / 2, at[1] - 4, cw, 34)) {
                on = i;
                held = true;
            }
        }
        for (int r = 0; r < 2; r++) {
            int ry = y + 8 + r * 38;
            c.fill(left - 4, ry + 28, left + cw * perRow + 4, ry + 30, 0xFF5A3A22);
        }
        for (int i = 0; i < kinds.size(); i++) {
            int[] at = slot(i, left, cw, perRow, y);
            int ix = at[0], iy = at[1];
            if (i == on) {
                Draw.disc(c, ix + 12, iy + 12, 13, Draw.alpha(Draw.EMBER, held ? 0.4 : 0.25));
                iy -= held ? 3 : 2 + (int) Math.round(Math.sin((t % EACH) / EACH * Math.PI) * 2);
            }
            // The name goes under the rack, so no item tooltip on top of the weapons.
            c.iconQuiet(Icon.artifact(kinds.get(i).id(), "iron", "rare"), ix, iy, 1.5f);
        }
        ArtifactKind k = kinds.get(on);
        Draw.pill(c, "artifact.relicforge.kind." + k.id(), x + w / 2, y + 92, Draw.TEXT);
        if (k.sweeps()) Draw.centred(c, "guide.relicforge.ui.sweeps", x + w / 2, y + 106, Draw.EMBER);
    }

    /** Where weapon {@code i}'s 24 px icon sits on the rack. */
    private static int[] slot(int i, int left, int cw, int perRow, int y) {
        return new int[] {left + (i % perRow) * cw + (cw - 24) / 2, y + 8 + (i / perRow) * 38};
    }
}
