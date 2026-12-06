package com.jams.relicforge.strange;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BackroomsPalette;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.secret.OffPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Strange side step 5: a Redacted floor's black bars ({@link OffPlanLevel.Floor#bar}) are solid black over part of a
 * piece, until someone stands at their edge: then the bar lifts, a row at a time from where they stand, and whatever
 * was under it is drawn back (the layout drawn again without it). Only black blocks are given back, so nothing a player
 * put there is touched; a bar half lifted when the server stopped lifts the rest next time someone stands by it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlackBars {
    private BlackBars() {}

    /** How near its edge you stand for a bar to lift, blocks; rows lifted a tick. */
    static final double EDGE = 1.5;
    static final int ROWS_A_TICK = 1;

    private record Lift(int[] box, int axis, boolean upward, int row) {}

    private static final Deque<Lift> LIFTING = new ArrayDeque<>();
    /** Bars already lifting or lifted this run, by world corner. */
    private static final Set<Long> LIFTED = new HashSet<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !level.dimension().equals(OffPlan.level())) return;
        for (int i = 0; i < ROWS_A_TICK && !LIFTING.isEmpty(); i++) liftRow(level, LIFTING.poll());
        if (level.getGameTime() % 10 != 0) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            OffPlanLevel.Floor f = OffPlan.floorAt(level, p.getX(), p.getZ());
            if (f == null || f.stratum != OffPlanLevel.Stratum.REDACTED) continue;
            int slot = OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ());
            int[] o = OffPlanLevel.origin(slot);
            int[] c = f.canonical(p.getBlockX() - o[0], p.getBlockZ() - o[1]);
            if (c == null) continue;
            // The copy of the floor they're in starts here (on a wrapping floor, one of its copies).
            int cx = p.getBlockX() - c[0], cz = p.getBlockZ() - c[1];
            for (OffPlanLevel.Patch q : f.patches) {
                int[] bar = f.bar(q);
                if (bar == null) continue;
                int wx = cx + q.wx(), wz = cz + q.wz();
                // The bar's world box, x0, z0, x1, z1 (exclusive).
                int[] box = bar[0] == 0 ? new int[] {wx, wz + bar[1], wx + q.size(), wz + bar[2]}
                        : new int[] {wx + bar[1], wz, wx + bar[2], wz + q.size()};
                double dx = Math.max(Math.max(box[0] - p.getX(), p.getX() - box[2]), 0);
                double dz = Math.max(Math.max(box[1] - p.getZ(), p.getZ() - box[3]), 0);
                if (Math.hypot(dx, dz) > EDGE) continue;
                long key = ((long) box[0] << 32) ^ (box[1] & 0xffffffffL);
                if (!LIFTED.add(key)) continue;
                // From the side they stand on, a row at a time.
                boolean upward = bar[0] == 0 ? p.getZ() < (box[1] + box[3]) / 2.0 : p.getX() < (box[0] + box[2]) / 2.0;
                int rows = bar[0] == 0 ? box[3] - box[1] : box[2] - box[0];
                for (int r = 0; r < rows; r++) LIFTING.add(new Lift(box, bar[0], upward, r));
                level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.AMBIENT, 1.6f, 0.5f);
            }
        }
    }

    /** One row of a bar drawn back as it was under the black. */
    private static void liftRow(ServerLevel level, Lift l) {
        OffPlanLevel layout = OffPlan.layout();
        if (layout == null) return;
        int[] b = l.box;
        int rows = l.axis == 0 ? b[3] - b[1] : b[2] - b[0];
        int r = l.upward ? l.row : rows - 1 - l.row;
        int x0 = l.axis == 0 ? b[0] : b[0] + r, z0 = l.axis == 0 ? b[1] + r : b[1];
        int sx = l.axis == 0 ? b[2] - b[0] : 1, sz = l.axis == 0 ? 1 : b[3] - b[1];
        BlockState black = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        OffPlanLevel.UNBARRED.set(true);
        try {
            layout.fill(x0, z0, sx, sz, BackroomsLevels.epochs(BackroomsLevels.OFF_PLAN.id()), (x, y, z, tile) -> {
                m.set(x, y, z);
                if (!level.isLoaded(m) || level.getBlockState(m) != black) return;
                level.setBlock(m, BackroomsPalette.state(tile), Block.UPDATE_CLIENTS);
            });
        } finally {
            OffPlanLevel.UNBARRED.set(false);
        }
        if (l.row % 2 == 0) {
            double cx = x0 + sx / 2.0, cz = z0 + sz / 2.0;
            SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(cx, 3, cz), (float) Math.max(0.2, Math.max(sx / 3.0, sz / 3.0) * 1.5), 3); // was SQUID_INK
        }
    }
}
