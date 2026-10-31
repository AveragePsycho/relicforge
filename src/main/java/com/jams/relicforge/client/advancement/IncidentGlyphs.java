package com.jams.relicforge.client.advancement;

import com.jams.relicforge.core.secret.HouseScript;
import net.minecraft.client.gui.GuiGraphics;

import java.util.HashMap;
import java.util.Map;

/**
 * The Incidents divider's redactions as this world writes them (secrets step 9, core.secret.Incidents): drawn in pencil
 * under each page in House Script, blacked out until earned and plain once it is.
 */
public final class IncidentGlyphs {
    private IncidentGlyphs() {}

    private static final Map<String, int[]> GLYPHS = new HashMap<>();

    public static void set(Map<String, int[]> glyphs) {
        GLYPHS.clear();
        GLYPHS.putAll(glyphs);
    }

    /** The line for an incidents/ page, or null. */
    static int[] of(String path) {
        if (path.startsWith("incidents/")) return GLYPHS.get(path.substring("incidents/".length()));
        return GLYPHS.get("@" + path);   // the carriers pass: a Binder clue's bar under an ordinary page
    }

    /** The line centred under a page's frame at (cx, y): small stencilled glyphs, each 6 x 8. */
    static void draw(GuiGraphics g, int[] line, int cx, int y, int colour) {
        int w = 6, h = 8, x0 = cx - line.length * w / 2;
        for (int i = 0; i < line.length; i++) {
            for (int[] s : HouseScript.strokes(line[i])) {
                int ax = x0 + i * w + 1 + s[0] * 2, ay = y + (2 - s[1]) * 3, bx = x0 + i * w + 1 + s[2] * 2, by = y + (2 - s[3]) * 3;
                g.fill(Math.min(ax, bx), Math.min(ay, by), Math.max(ax, bx) + 1, Math.max(ay, by) + 1, colour);
            }
        }
    }
}
