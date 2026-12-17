package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * rf767 (smeltery pass, Jams 2026-11-07: "a clearer path to players making items with the new system"): the whole way
 * from a stocked shelf to a finished piece, one row of stations in the order the work visits them. The glowing work
 * steps along the row; under it, what goes in at that station and one line on what you do there. It plays the gear
 * path, then the relic path, and over again. The stops follow {@code Stage.CAST_ORDER} and {@code Stage.RELIC_ORDER}
 * (the tests hold them to it); a dashed stop can be skipped.
 */
public final class ForgePath extends Anim {
    /** One stop: the station, what it takes (an item icon, or null), its line's key, and whether it can be skipped. */
    public record Stop(String station, Icon takes, String line, boolean optional) {}

    public static final List<Stop> GEAR = List.of(
            new Stop("relic_forge", Icon.of("minecraft:iron_ingot", 3), "guide.relicforge.ui.path.gear.stock", false),
            new Stop("casting_table", Icon.of("mold"), "guide.relicforge.ui.path.gear.pour", false),
            new Stop("forge_anvil", Icon.workpiece(0.9), "guide.relicforge.ui.path.gear.shape", false),
            new Stop("quench_trough", Icon.workpiece(0.6), "guide.relicforge.ui.path.gear.quench", false),
            new Stop("grindstone_mill", Icon.workpiece(0.2), "guide.relicforge.ui.path.gear.finish", true),
            new Stop("fitters_bench", Icon.of("fitting"), "guide.relicforge.ui.path.gear.fit", true),
            new Stop("soul_font", Icon.artifact("blade", "iron", "rare"), "guide.relicforge.ui.path.gear.soul", false),
            new Stop("inlay_bench", Icon.artifact("blade", "iron", "rare"), "guide.relicforge.ui.path.gear.inscribe", false));

    public static final List<Stop> RELIC = List.of(
            new Stop("relic_forge", Icon.shard("rare", 10), "guide.relicforge.ui.path.relic.stock", false),
            new Stop("casting_table", Icon.of("matrix"), "guide.relicforge.ui.path.relic.pour", false),
            new Stop("resonance_altar", Icon.workpiece(0.8), "guide.relicforge.ui.path.relic.align", true),
            new Stop("quench_trough", Icon.workpiece(0.6), "guide.relicforge.ui.path.relic.quench", false),
            new Stop("jewellers_bench", Icon.workpiece(0.3), "guide.relicforge.ui.path.relic.facet", false),
            new Stop("fitters_bench", Icon.of("fitting"), "guide.relicforge.ui.path.relic.fit", true),
            new Stop("inlay_bench", Icon.relic("rare"), "guide.relicforge.ui.path.relic.inscribe", false));

    private static final int HOLD = 46, MOVE = 12, LEG = HOLD + MOVE;

    /**
     * Workshop guidance T8 (Jams 2026-12-17): where the reader's own held piece stands, as {path ("gear" or "relic"),
     * station id of its next stop}, or null. Set by the guide screen; when it names a stop, the page holds there instead
     * of playing the whole path.
     */
    public static volatile java.util.function.Supplier<String[]> HERE = () -> null;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int gearLoop = GEAR.size() * LEG, relicLoop = RELIC.size() * LEG;
        float r = t % (gearLoop + relicLoop);
        boolean relic = r >= gearLoop;
        List<Stop> path = relic ? RELIC : GEAR;
        float into = relic ? r - gearLoop : r;
        int at = Math.min(path.size() - 1, (int) (into / LEG));
        float leg = into - at * LEG;
        String[] mine = HERE.get();
        if (mine != null) {
            List<Stop> want = "relic".equals(mine[0]) ? RELIC : GEAR;
            for (int i = 0; i < want.size(); i++) {
                if (!want.get(i).station().equals(mine[1])) continue;
                relic = want == RELIC;
                path = want;
                at = i;
                leg = 0;
                break;
            }
        }

        // Which path: two tabs along the top.
        int tx = x + 4;
        for (int i = 0; i < 2; i++) {
            String key = i == 0 ? "guide.relicforge.ui.path.gear" : "guide.relicforge.ui.path.relic";
            boolean on = (i == 1) == relic;
            int tw = c.width(key) + 10;
            c.fill(tx, y + 3, tx + tw, y + 15, on ? Draw.BRASS_DARK : Draw.CARD);
            Draw.outline(c, tx, y + 3, tw, 12, on ? Draw.BRASS_LIGHT : Draw.FRAME);
            c.text(key, tx + 5, y + 5, on ? Draw.TEXT : Draw.MUTED);
            tx += tw + 4;
        }

        // The row of stations, spread over the page.
        int n = path.size(), step = (w - 8) / n, x0 = x + 4 + step / 2, iy = y + 34;
        for (int i = 0; i < n; i++) {
            Stop s = path.get(i);
            int sx = x0 + i * step;
            boolean here = i == at, done = i < at;
            if (i < n - 1) {
                int ax = sx + 11, len = step - 22;
                if (len > 5) Draw.arrow(c, ax, iy + 10, len, done ? Draw.EMBER : Draw.EDGE, done || here ? t : 0);
            }
            if (here) Draw.disc(c, sx, iy + 10, 13, Draw.alpha(Draw.EMBER, 0.3 + 0.12 * Math.sin(t * 0.4)));
            if (s.optional()) dashed(c, sx - 12, iy - 2, 24, 24, here ? Draw.EMBER : Draw.EDGE);
            c.icon(Icon.block(s.station(), "").note("block.relicforge." + s.station()), sx - 10, iy, 1.25f);
            int chip = here ? Draw.EMBER : done ? Draw.BRASS_DARK : Draw.FRAME;
            c.fill(sx - 4, iy + 24, sx + 5, iy + 33, chip);
            Draw.centred(c, "=" + (i + 1), sx + 1, iy + 25, here ? 0xFF2A1A0A : Draw.TEXT);
        }

        // The work itself, resting over its station or carried to the next.
        double wx = x0 + at * step;
        if (leg > HOLD && at < n - 1) {
            double f = (leg - HOLD) / MOVE, e = f * f * (3 - 2 * f);
            wx += step * e;
        }
        double heat = Math.max(0.15, 0.95 - at * 0.12);
        Draw.disc(c, wx, iy - 9, 6, Draw.alpha(Draw.heat(heat), 0.35));
        c.icon(at == n - 1 && leg > HOLD / 3 ? path.get(n - 1).takes() : Icon.workpiece(heat), (int) wx - 6, iy - 16, 0.75f);

        // What this stop takes, and what you do there.
        Stop s = path.get(at);
        int by = iy + 40;
        c.fill(x + 4, by, x + w - 4, y + h - 3, Draw.CARD);
        Draw.outline(c, x + 4, by, w - 8, y + h - 3 - by, Draw.FRAME);
        if (s.takes() != null) c.icon(s.takes(), x + 10, by + 6, 1.25f);
        c.text("block.relicforge." + s.station(), x + 36, by + 5, Draw.EMBER);
        c.paragraph(s.line(), x + 36, by + 16, w - 46, Draw.TEXT, 0.85f);
        if (s.optional()) c.text("guide.relicforge.ui.path.optional", x + w - 8 - c.width("guide.relicforge.ui.path.optional"), by + 5, Draw.MUTED);
    }

    /** A dashed square round a stop that can be skipped. */
    private static void dashed(Canvas c, int x, int y, int w, int h, int colour) {
        for (int i = 0; i < w; i += 4) {
            c.fill(x + i, y, x + Math.min(w, i + 2), y + 1, colour);
            c.fill(x + i, y + h - 1, x + Math.min(w, i + 2), y + h, colour);
        }
        for (int i = 0; i < h; i += 4) {
            c.fill(x, y + i, x + 1, y + Math.min(h, i + 2), colour);
            c.fill(x + w - 1, y + i, x + w, y + Math.min(h, i + 2), colour);
        }
    }
}
