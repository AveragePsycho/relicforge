package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.leaf.ascend.AscendTree;
import com.jams.relicforge.core.leaf.ascend.AscendTrees;
import com.jams.relicforge.leaf.NewLeaf;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumSet;
import java.util.Set;

/**
 * The Unbound Ascendancy (New Leaf depth pass, step 5d). Roots: Plain Hand, Plain Body, Plain Mind. Borrower wears
 * Crowns kept from earlier pages ({@link com.jams.relicforge.core.leaf.ascend.Ascends#borrow}: one with Borrowed Crown,
 * two with Palimpsest Soul; their rules run through {@link AscendKit#has}), Plainsong leans on the Margin (Strokes
 * stronger; Unwritten holds one more Rubric or Seal), Student learns from every page (Crib Sheet: trials come quicker;
 * Every Page lends the next page's first new Echo for the run). Trials: Crowns taken on three different Paths' pages,
 * a Department Head, a boss, thirty elites. Tells: parchment-pale motes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendUnbound {
    private AscendUnbound() {}

    static final int PARCHMENT = 0xB9A27A;
    /** Worn Paths: everything dealt, per Path walked on an earlier page, up to the cap. */
    static final double WORN_PATHS = 0.02, WORN_MAX = 0.10;
    /** Lesson Learned: everything dealt, per trial cleared this run. */
    static final double LESSON = 0.03;
    /** Plain Strokes and Full Margin: what the Margin's places give, multiplied. */
    static final double PLAIN_STROKES = 1.10, FULL_MARGIN = 1.20;
    /** Crib Sheet: what each step toward a trial counts for. */
    static final double CRIB_SHEET = 1.25;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.UNBOUND, id);
    }

    /** Paths walked on earlier pages (not this one's). */
    static Set<Path> earlier(PlayerStats st) {
        Set<Path> out = EnumSet.noneOf(Path.class);
        var pages = st.leaf().pages();
        for (int i = 0; i < pages.size() - 1; i++) if (pages.get(i).path() != Path.UNBOUND) out.add(pages.get(i).path());
        return out;
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p) return 1;
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            double f = 1;
            if (has(p, "worn_paths")) f *= 1 + Math.min(WORN_MAX, WORN_PATHS * earlier(st).size());
            if (has(p, "lesson_learned")) f *= 1 + LESSON * st.leaf().ascend().done().size();
            return f;
        }).orElse(1.0);
    }

    /** What the Margin's places give an Unbound walker, multiplied (Plain Strokes, Full Margin). */
    public static double plainsong(PlayerStats st) {
        if (st.leaf().path() != Path.UNBOUND) return 1;
        if (AscendService.has(st, "full_margin")) return FULL_MARGIN;
        return AscendService.has(st, "plain_strokes") ? PLAIN_STROKES : 1;
    }

    /** A step toward a trial, as Crib Sheet counts it. */
    static int crib(PlayerStats st, int by) {
        return st.leaf().path() == Path.UNBOUND && AscendService.has(st, "crib_sheet") ? (int) Math.ceil(by * CRIB_SHEET) : by;
    }

    /** Different Paths a Crown was taken on, over every page. */
    static int crownedPaths(AscendBook b) {
        Set<Path> paths = EnumSet.noneOf(Path.class);
        for (String c : b.capstones()) {
            AscendTree t = AscendTrees.holding(c);
            if (t != null) paths.add(t.path());
        }
        return paths.size();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.head(dead)) for (ServerPlayer p : AscendKit.walkersNear(dead, Path.UNBOUND)) AscendService.advance(p, "unbound_head", 1);
        if (AscendKit.boss(dead)) for (ServerPlayer p : AscendKit.walkersNear(dead, Path.UNBOUND)) AscendService.advance(p, "unbound_boss", 1);
        if (!AscendKit.elite(dead)) return;
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && AscendKit.walks(k, Path.UNBOUND)) AscendService.advance(k, "unbound_elites", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 100 != 41) return;
        if (!NewLeaf.walks(p, Path.UNBOUND)) return;
        SpatialCore.get(p).ifPresent(core -> {
            AscendBook b = core.stats().leaf().ascend();
            int n = crownedPaths(b) - b.progress("unbound_crowns");
            if (n > 0 && !b.cleared("unbound_crowns")) AscendService.advance(p, "unbound_crowns", n);
        });
    }
}
