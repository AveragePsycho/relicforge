package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Visual;

/** Every shipped rune, by clause: When, Who, What, How (hover-free; the slate says what each does). */
public final class RuneTable implements Visual {
    private static final String[] CLAUSES = {"when", "who", "what", "how"};
    private static final int[] COLOURS = {Draw.WARN, Draw.ICE, Draw.EMBER, Draw.GOOD};
    private static final String[][] RUNES = {
            {"ward", "far_ward", "tripwire", "pressure", "sight", "pulse", "hearing", "struck", "powered", "stocked", "ripe", "and", "not"},
            {"enemies", "monsters", "players", "animals", "undead", "items", "nearest", "weakest", "strongest", "all"},
            {"emit", "bolt", "spike", "snare", "slow", "pull", "push", "signal", "pulse_out", "latch", "shove", "ferry", "harvest", "sow",
                    "craft", "kindle"},
            {"amplify", "repeat", "delay", "fork", "lead", "widen", "extend", "quicken", "hidden", "every"}};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int colW = w / 4;
        for (int i = 0; i < 4; i++) {
            int cx = x + i * colW + 4;
            c.text("guide.relicforge.ui.rune." + CLAUSES[i], cx, y + 2, COLOURS[i]);
            c.fill(cx, y + 12, cx + colW - 8, y + 13, Draw.FRAME);
            for (int k = 0; k < RUNES[i].length; k++) {
                c.scaled("rune.relicforge.name." + RUNES[i][k], cx, y + 16 + k * 6.6f, 0.6f, Draw.TEXT);
            }
        }
    }
}
