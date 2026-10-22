package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactAlloy;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A named alloy the reader has made (rf489): its name in its colour, what goes into it (each part's materials, turning
 * through them, and the share of the clutch it may be) and its property's name. The caption says what the property does.
 */
public final class AlloyPage extends Anim {
    private final ArtifactAlloy alloy;
    private final Map<String, ArtifactMaterial> materials;

    public AlloyPage(ArtifactAlloy alloy, Map<String, ArtifactMaterial> materials) {
        this.alloy = alloy;
        this.materials = materials;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int tint = 0xFF000000 | alloy.tint();
        String name = Canvas.literal(alloy.name());
        float scale = Math.min(1.6f, (w - 16) / (float) Math.max(1, c.width(name)));
        c.scaled(name, x + w / 2f - c.width(name) * scale / 2, y + 6, scale, tint);
        int n = alloy.parts().size(), col = (w - 16) / n, top = y + 30;
        for (int i = 0; i < n; i++) {
            ArtifactAlloy.Part part = alloy.parts().get(i);
            List<ArtifactMaterial> options = options(part);
            int px = x + 8 + i * col, mid = px + col / 2;
            Draw.box(c, px + 2, top, col - 4, 54, Draw.CARD, i == 0 ? Draw.EMBER : Draw.FRAME);
            if (!options.isEmpty()) {
                ArtifactMaterial m = options.get((ticks / 40) % options.size());
                Draw.slot(c, mid - 9, top + 6);
                c.icon(Icon.of(m.repair()), mid - 8, top + 7, 1);
            }
            Draw.centred(c, "guide.relicforge.ui.alloy.share", mid, top + 30, Draw.TEXT,
                    Math.round(part.min() * 100), Math.round(part.max() * 100));
            if (i < n - 1) Draw.plus(c, px + col - 2, top + 22, Draw.MUTED);
            c.tip(px + 2, top, col - 4, 54, "guide.relicforge.ui.alloy.share.tip");
        }
        if (!alloy.property().name().isEmpty()) Draw.pill(c, Canvas.literal(alloy.property().name()), x + w / 2, y + h - 18, Draw.WARN);
    }

    /** The materials a part takes, a set opened out. */
    private List<ArtifactMaterial> options(ArtifactAlloy.Part part) {
        List<ArtifactMaterial> out = new ArrayList<>();
        for (String s : part.materials()) {
            if (s.startsWith("#")) {
                for (ArtifactMaterial m : materials.values()) if (m.set().equals(s.substring(1)) && !out.contains(m)) out.add(m);
            } else if (materials.get(s) != null && !out.contains(materials.get(s))) {
                out.add(materials.get(s));
            }
        }
        return out;
    }
}
