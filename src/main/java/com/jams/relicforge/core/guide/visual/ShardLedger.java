package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import com.jams.relicforge.core.drop.DropTable;

import java.util.function.Supplier;

/**
 * The shard ledger (guide pass 2026-10-27, Q4 A): the reader's relic shards by rank, Common to Rare (no shard ranks higher,
 * {@link DropTable#SHARD_MAX}) ({@link #HELD}, counted by the client
 * from the inventory) against what each use of them costs, so a pile of Rares can be weighed between a relic, an Effigy,
 * a Resonant workshop and the rest. Hover a use to light the ranks it takes and see whether the reader has enough.
 */
public final class ShardLedger extends Anim {
    /** The shards the reader carries, Common to Mythic (only Common to Rare drop); null offline (the page then shows no counts). */
    public static Supplier<int[]> HELD = () -> null;

    /**
     * Each use: its lang id, the ranks of shard it takes, whether all of one rank (true) or any of them together, how
     * many, and its icon. The station counts are the forge's six and the lab's five (WorkshopService.tryUpgrade).
     */
    private record Use(String id, int from, int to, boolean oneRank, int count, Icon icon) {}

    /** The highest shard rank. */
    private static final int TOP = DropTable.SHARD_MAX.ordinal();

    private static final Use[] USES = {
            new Use("relic", 0, TOP, true, 10, Icon.relic("rare")),
            new Use("temper", 0, TOP, false, 2 * 11, Icon.block("forge_anvil", "tempered")),
            new Use("resonant", 2, TOP, false, 3 * 11, Icon.block("forge_anvil", "resonant")),
            new Use("effigy", 2, 2, true, 1, Icon.of("mutant_effigy")),
            new Use("seam", 2, 2, true, 4, Icon.of("resonant_pocket_seam")),
    };
    private static final int EACH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int[] held = HELD.get();
        // The shelf of shards, one stack per rank.
        int cw = (w - 12) / (TOP + 1);
        int pick = (ticks / EACH) % USES.length;
        int uy = y + 46, row = 15;
        for (int i = 0; i < USES.length; i++) if (c.hovering(x + 4, uy + i * row - 2, w - 8, row)) pick = i;
        Use u = USES[pick];
        for (int r = 0; r <= TOP; r++) {
            int sx = x + 6 + r * cw + cw / 2;
            boolean takes = r >= u.from && r <= u.to;
            Draw.slot(c, sx - 9, y + 4);
            c.icon(Icon.shard(Draw.RANKS[r], 1), sx - 8, y + 5, 1);
            int col = Draw.rank(r);
            String n = held == null ? "=-" : "=" + held[r];
            Draw.centred(c, n, sx, y + 25, takes ? col : Draw.alpha(col, 0.4));
            if (takes) c.fill(sx - 10, y + 36, sx + 10, y + 38, col);
        }
        // The uses.
        for (int i = 0; i < USES.length; i++) {
            Use use = USES[i];
            int ry = uy + i * row;
            boolean on = i == pick;
            if (on) c.fill(x + 4, ry - 2, x + w - 4, ry + row - 3, 0x30F2C14E);
            c.icon(use.icon, x + 6, ry - 2, 0.75f);
            c.text("guide.relicforge.ui.shard_ledger." + use.id, x + 22, ry, on ? Draw.TEXT : Draw.MUTED);
            String cost = "guide.relicforge.ui.shard_ledger." + use.id + ".cost";
            c.text(cost, x + w - 30 - c.width(cost, use.count), ry, on ? Draw.WARN : Draw.MUTED, use.count);
            if (held != null) {
                if (enough(use, held)) Draw.check(c, x + w - 18, ry, Draw.GOOD);
                else Draw.cross(c, x + w - 17, ry + 1, Draw.alpha(Draw.BAD, 0.7));
            }
            c.tip(x + 4, ry - 2, w - 8, row, "guide.relicforge.ui.shard_ledger." + use.id + ".tip");
        }
    }

    private static boolean enough(Use u, int[] held) {
        int sum = 0;
        for (int r = u.from; r <= u.to; r++) {
            if (u.oneRank && held[r] >= u.count) return true;
            sum += held[r];
        }
        return !u.oneRank && sum >= u.count;
    }
}
