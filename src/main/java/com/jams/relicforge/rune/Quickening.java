package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HourglassRite;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Quickening Engine (grand works step 5, rf409; design automation/grand-runeworks-design.md 2.9): a clock tower
 * round a pendulum shaft, its keystone at the shaft's foot and a Fabled hourglass-rite relic set in it, its gear wall
 * the conduit faces carved on its walls (4 for each x1 of rate). Its page sets a radius (8 to 24) and a rate (x2 to
 * x8); round it (a box that wide, half as high) random ticks come rate times as often, vanilla furnaces and brewing
 * stands tick rate times and Runeworks modules work rate times as fast (Jams, G8A). Not mobs, not other mods' blocks.
 * Upkeep rate squared x radius / 8 Mana a second. One per player; where two Engines' areas meet, the faster one has it
 * (they never stack).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Quickening {
    private Quickening() {}

    /** An Engine running this cycle: its middle, radius, rate, its carver, and until when it holds. */
    private record Area(long id, BlockPos centre, int radius, int rate, UUID owner, long until) {
        boolean covers(BlockPos p) {
            return Math.abs(p.getX() - centre.getX()) <= radius && Math.abs(p.getZ() - centre.getZ()) <= radius
                    && Math.abs(p.getY() - centre.getY()) <= radius / 2;
        }
    }

    private static final Map<ResourceKey<Level>, Map<Long, Area>> AREAS = new HashMap<>();

    /** Each carver's running Engine (one per player, in any dimension), timed by the Overworld's clock. */
    private record Running(ResourceKey<Level> dim, long id, long until) {}

    private static final Map<UUID, Running> RUNNING = new HashMap<>();

    /** Furnaces and brewing stands it quickens in one cycle, at most. */
    static final int MOST_BLOCK_ENTITIES = 64;

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        if (!hourglass(n.ins.focusGenome())) {
            down(c, n, "works.relicforge.status.quick_core");
            return;
        }
        Map<Long, Area> areas = AREAS.computeIfAbsent(c.level.dimension(), k -> new HashMap<>());
        // One per carver, across every dimension.
        Running other = RUNNING.get(n.ins.owner);
        if (other != null && (other.id != n.id || !other.dim.equals(c.level.dimension())) && other.until >= c.level.getServer().overworld().getGameTime()) {
            down(c, n, "works.relicforge.status.quick_one");
            return;
        }
        int cap = GrandRules.quickRateCap(gears(c, n));
        if (cap < GrandRules.QUICK_MIN_RATE) {
            down(c, n, "works.relicforge.status.quick_gears");
            return;
        }
        int r = radius(n.ins), rate = Math.min(cap, rate(n.ins));
        double cost = GrandRules.quickUpkeep(rate, r) * WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < cost) {
            down(c, n, "works.relicforge.status.quick_starved");
            return;
        }
        double before = n.ins.charge;
        n.ins.charge -= cost;
        WorksRuntime.syncCharge(c, n, before);
        Area area = new Area(n.id, n.pos, r, rate, n.ins.owner, c.now + 2L * WorksRules.CYCLE_TICKS);
        areas.put(n.id, area);
        RUNNING.put(n.ins.owner, new Running(c.level.dimension(), n.id, c.level.getServer().overworld().getGameTime() + 2L * WorksRules.CYCLE_TICKS));
        m.status = "works.relicforge.status.quick_running";
        randomTicks(c.level, area);
        blockEntities(c.level, area);
        c.level.playSound(null, n.pos.above(m.shape.size()), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.6f, 0.5f + rate * 0.1f);
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Map<Long, Area> areas = AREAS.get(c.level.dimension());
        if (areas != null) areas.remove(n.id);
    }

    private static void down(WorksRuntime.Cycle c, WorksRuntime.Node n, String why) {
        n.ins.module.status = why;
        idle(c, n);
    }

    static boolean hourglass(RelicGenome g) {
        return g != null && g.signature() != null && g.signature().rite() != null && HourglassRite.ID.equals(g.signature().rite().kind());
    }

    static int radius(Inscription ins) {
        return GrandRules.quickRadius(WorksPanel.number(ins.settings.get(WorksPanel.QUICK_RADIUS), GrandRules.QUICK_MIN_R));
    }

    static int rate(Inscription ins) {
        return GrandRules.quickRate(WorksPanel.number(ins.settings.get(WorksPanel.QUICK_RATE), GrandRules.QUICK_MIN_RATE));
    }

    /** Its gear wall: conduit faces carved on its blocks. */
    private static int gears(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int k = 0;
        for (Cell b : n.ins.module.shape.blocks()) for (Side s : Side.values()) if (c.conduits.contains(b.face(s))) k++;
        return k;
    }

    /** The Engine whose area {@code pos} is in (the fastest, then the first), or null. */
    private static Area at(Level level, BlockPos pos) {
        Map<Long, Area> areas = AREAS.get(level.dimension());
        if (areas == null || areas.isEmpty()) return null;
        long now = level.getGameTime();
        Area best = null;
        for (Area a : areas.values()) {
            if (a.until < now || !a.covers(pos)) continue;
            if (best == null || a.rate > best.rate || a.rate == best.rate && a.id < best.id) best = a;
        }
        return best;
    }

    /** How many times as fast things run at {@code pos}: a Runeworks module's speed (1 outside any Engine). */
    public static double factor(Level level, BlockPos pos) {
        Area a = at(level, pos);
        return a == null ? 1 : a.rate;
    }

    private static boolean mine(Level level, Area area, BlockPos pos) {
        Area a = at(level, pos);
        return a != null && a.id == area.id;
    }

    /** The random ticks (rate - 1) more seconds would have given its area, spread at random through it. */
    private static void randomTicks(ServerLevel level, Area a) {
        int r = a.radius, h = r / 2;
        long volume = (long) (2 * r + 1) * (2 * r + 1) * (2 * h + 1);
        int n = GrandRules.quickTicks(volume, a.rate, level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < n; i++) {
            p.set(a.centre.getX() + level.random.nextInt(2 * r + 1) - r, a.centre.getY() + level.random.nextInt(2 * h + 1) - h,
                    a.centre.getZ() + level.random.nextInt(2 * r + 1) - r);
            if (!level.isPositionEntityTicking(p)) continue;
            BlockState st = level.getBlockState(p);
            if (!st.isRandomlyTicking() || !mine(level, a, p)) continue;
            st.randomTick(level, p.immutable(), level.random);
        }
    }

    /** Vanilla furnaces and brewing stands in its area tick (rate - 1) more times a tick, for the last cycle's worth. */
    private static void blockEntities(ServerLevel level, Area a) {
        int extra = (a.rate - 1) * WorksRules.CYCLE_TICKS;
        int r = a.radius;
        List<BlockEntity> found = new ArrayList<>();
        for (int cx = (a.centre.getX() - r) >> 4; cx <= (a.centre.getX() + r) >> 4; cx++) {
            for (int cz = (a.centre.getZ() - r) >> 4; cz <= (a.centre.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    // Vanilla's own only: other mods' subclasses keep their own tickers.
                    BlockEntityType<?> t = be.getType();
                    boolean vanilla = t == BlockEntityType.FURNACE || t == BlockEntityType.BLAST_FURNACE || t == BlockEntityType.SMOKER
                            || t == BlockEntityType.BREWING_STAND;
                    if (vanilla && found.size() < MOST_BLOCK_ENTITIES && a.covers(be.getBlockPos()) && level.isPositionEntityTicking(be.getBlockPos())
                            && mine(level, a, be.getBlockPos())) found.add(be);
                }
            }
        }
        for (BlockEntity be : found) {
            for (int i = 0; i < extra && !be.isRemoved(); i++) {
                BlockState st = level.getBlockState(be.getBlockPos());
                if (be instanceof AbstractFurnaceBlockEntity f) AbstractFurnaceBlockEntity.serverTick(level, be.getBlockPos(), st, f);
                else if (be instanceof BrewingStandBlockEntity b) BrewingStandBlockEntity.serverTick(level, be.getBlockPos(), st, b);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        AREAS.clear();
        RUNNING.clear();
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.quick_core"));
        int r = radius(ins), rate = rate(ins);
        notes.add(Txt.of("works.relicforge.note.quick_area", (double) (2 * r + 1), (double) rate));
        notes.add(Txt.of("works.relicforge.note.quick_gears", (double) (rate * GrandRules.QUICK_GEARS)));
        notes.add(Txt.of("works.relicforge.note.quick_upkeep", GrandRules.quickUpkeep(rate, r)));
    }
}
