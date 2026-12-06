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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Strange side OP2e, Clockwork floors ({@link OffPlanLevel.Mutation#CLOCKWORK}): every {@link OffPlanLevel#CLOCK_TICKS}
 * while anyone is on one, one piece nobody stands in shifts: the hum drops, and three seconds later the piece is redrawn
 * as another region of its level, a row at a time over four seconds, in front of whoever is watching. The count is kept
 * with the slot ({@code OffPlan.shift}), so the generator draws any part of the piece not yet loaded the same way.
 * Never the boss's arena, nor a piece anyone steps out of a lift into.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Clockwork {
    private Clockwork() {}

    /** Ticks from the hum dropping to the shift; ticks the shift takes. */
    static final int WARN = 60, SHIFT = 80;

    private static final class Shift {
        final int slot;
        final OffPlanLevel.Floor floor;
        final int[] window;   // world x0, z0, size
        int warn = WARN, row;
        final int rows;
        double acc;

        Shift(int slot, OffPlanLevel.Floor floor, int[] window) {
            this.slot = slot;
            this.floor = floor;
            this.window = window;
            this.rows = window[2];
        }
    }

    private static final Map<Integer, Long> NEXT = new HashMap<>();
    private static final List<Shift> SHIFTING = new ArrayList<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !level.dimension().equals(OffPlan.level())) return;
        for (Iterator<Shift> it = SHIFTING.iterator(); it.hasNext(); ) if (step(level, it.next())) it.remove();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        Map<Integer, List<ServerPlayer>> on = new HashMap<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int slot = OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ());
            OffPlanLevel.Floor f = OffPlan.floorAt(level, p.getX(), p.getZ());
            if (f != null && f.mutations.contains(OffPlanLevel.Mutation.CLOCKWORK)) on.computeIfAbsent(slot, k -> new ArrayList<>()).add(p);
        }
        for (Map.Entry<Integer, List<ServerPlayer>> e : on.entrySet()) {
            long next = NEXT.computeIfAbsent(e.getKey(), k -> now + OffPlanLevel.CLOCK_TICKS);
            if (now < next) continue;
            NEXT.put(e.getKey(), now + OffPlanLevel.CLOCK_TICKS);
            begin(level, e.getKey(), e.getValue());
        }
    }

    /** Picks a piece nobody's in, and the hum drops. */
    private static void begin(ServerLevel level, int slot, List<ServerPlayer> on) {
        OffPlanLevel.Floor f = OffPlan.floorAt(level, on.get(0).getX(), on.get(0).getZ());
        if (f == null) return;
        int[] o = OffPlanLevel.origin(slot);
        List<OffPlanLevel.Patch> can = new ArrayList<>();
        for (OffPlanLevel.Patch p : f.patches) {
            int x0 = o[0] + f.base + p.wx(), z0 = o[1] + f.base + p.wz();
            if (holds(f, p, f.arrival) || holds(f, p, f.entry) || holds(f, p, f.exit)) continue;
            if (f.arena != null && overlaps(f.arena[0] + o[0], f.arena[2] + o[1], f.arena[3] + o[0] + 1, f.arena[5] + o[1] + 1, x0, z0, p.size())) continue;
            boolean someone = false;
            for (ServerPlayer q : level.players())
                if (q.getX() >= x0 - 2 && q.getX() < x0 + p.size() + 2 && q.getZ() >= z0 - 2 && q.getZ() < z0 + p.size() + 2) someone = true;
            if (!someone) can.add(p);
        }
        if (can.isEmpty()) return;
        OffPlanLevel.Patch p = can.get(level.getRandom().nextInt(can.size()));
        for (ServerPlayer q : on) level.playSound(null, q.getX(), q.getY() + 2, q.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.AMBIENT, 0.7f, 0.5f);
        SHIFTING.add(new Shift(slot, f, new int[] {o[0] + f.base + p.wx(), o[1] + f.base + p.wz(), p.size(), p.index()}));
    }

    /** Whether floor-local point {@code at} (base included) lies in piece {@code p}'s window, or within 2 of it. */
    private static boolean holds(OffPlanLevel.Floor f, OffPlanLevel.Patch p, int[] at) {
        int x = at[0] - f.base - p.wx(), z = at[2] - f.base - p.wz();
        return x >= -2 && z >= -2 && x < p.size() + 2 && z < p.size() + 2;
    }

    private static boolean overlaps(int ax0, int az0, int ax1, int az1, int x0, int z0, int size) {
        return ax0 < x0 + size && ax1 > x0 && az0 < z0 + size && az1 > z0;
    }

    /** A tick of a shift: the warning, then the piece redrawn a row at a time. Whether it's done. */
    private static boolean step(ServerLevel level, Shift s) {
        if (s.warn > 0) {
            if (--s.warn == 0) {
                OffPlan.shift(level.getServer(), s.slot, s.window[3]);
                double cx = s.window[0] + s.window[2] / 2.0, cz = s.window[1] + s.window[2] / 2.0;
                level.playSound(null, cx, 2, cz, com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.AMBIENT, 2.0f, 0.4f);
            }
            return false;
        }
        OffPlanLevel layout = OffPlan.layout();
        if (layout == null) return true;
        s.acc += (double) s.rows / SHIFT;
        while (s.acc >= 1 && s.row < s.rows) {
            s.acc -= 1;
            redraw(level, layout, s.window[0], s.window[1] + s.row, s.window[2], 1);
            s.row++;
        }
        if (s.row < s.rows) return false;
        // GW11: the floor's model, on its table, shifts with it.
        int[] o = OffPlanLevel.origin(s.slot);
        for (OffPlanLevel.Patch p : s.floor.patches) {
            if (p.warps().stream().noneMatch(w -> w.kind() == com.jams.relicforge.core.backrooms.Warps.Kind.RECURSION)) continue;
            int[] mb = OffPlanLevel.modelBox(p);
            redraw(level, layout, o[0] + s.floor.base + p.wx() + mb[0], o[1] + s.floor.base + p.wz() + mb[1], mb[2], mb[2]);
        }
        return true;
    }

    /** A box of the floor drawn again as the layout has it now (only what differs is set). */
    private static void redraw(ServerLevel level, OffPlanLevel layout, int x0, int z0, int sx, int sz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        layout.fill(x0, z0, sx, sz, BackroomsLevels.epochs(BackroomsLevels.OFF_PLAN.id()), (x, y, z, tile) -> {
            m.set(x, y, z);
            if (!level.isLoaded(m)) return;
            BlockState want = BackroomsPalette.state(tile);
            if (level.getBlockState(m) != want) level.setBlock(m, want, Block.UPDATE_CLIENTS);
        });
        if (level.getRandom().nextInt(3) == 0)
            SceneFx.play(level, SceneVerb.DRIP, SceneLook.DRAWER_WOOD, new Vec3(x0 + sx / 2.0, 2.5, z0 + sz / 2.0), (float) Math.max(0.2, Math.max(sx / 3.0, sz / 3.0) * 1.5), 7); // was ASH
        for (ServerPlayer p : level.players()) {
            // Anyone who wandered in mid-shift and finds a wall where they stand steps up out of it.
            if (p.getX() < x0 || p.getX() >= x0 + sx || p.getZ() < z0 || p.getZ() >= z0 + sz || level.noCollision(p)) continue;
            @Nullable BlockPos up = null;
            for (int dy = 1; dy < 8 && up == null; dy++) up = FloorRules.stand(level, p.getX(), p.getY() + dy, p.getZ());
            if (up != null) p.teleportTo(p.getX(), up.getY(), p.getZ());
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        NEXT.clear();
        SHIFTING.clear();
    }
}
