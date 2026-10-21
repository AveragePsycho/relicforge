package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.light.Flare;
import com.jams.relicforge.network.FlarePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The flare primitive (rf100): a flare pops up from where the power lands and hangs there burning
 * ({@link Flare}), lighting the area for real: a {@link com.jams.relicforge.block.FlareLightBlock} rides
 * along at the flame, only ever in open air. Clients get the flare's start and seed and fly the same path.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Flares {
    private Flares() {}

    private static final int MAX_PER_LEVEL = 32;

    private static final class Live {
        final Flare flare;
        BlockPos light;

        Live(Flare flare) {
            this.flare = flare;
        }
    }

    private static final Map<Level, List<Live>> LIVE = new HashMap<>();

    public static void light(CastContext ctx, Vec3 point, int ticks) {
        ServerLevel level = ctx.level();
        List<Live> list = LIVE.computeIfAbsent(level, k -> new ArrayList<>());
        if (list.size() >= MAX_PER_LEVEL) return;
        Vec3 start = point.add(0, 0.5, 0);
        long seed = ctx.genome().seed() ^ level.getGameTime() * 31 ^ BlockPos.containing(point).asLong();
        list.add(new Live(new Flare(new double[]{start.x, start.y, start.z}, seed, ticks, false, 0, 0, 0)));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(BlockPos.containing(start))),
                new FlarePacket(start.x, start.y, start.z, seed, ticks, ctx.genome().rarity().ordinal(), ctx.genome().elements()));
        level.playSound(null, start.x, start.y, start.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0f, 0.8f);
        level.playSound(null, start.x, start.y, start.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** Whether a burning flare keeps its light at {@code pos} (the light block asks, and goes if not). */
    public static boolean holds(Level level, BlockPos pos) {
        List<Live> list = LIVE.get(level);
        if (list == null) return false;
        for (Live l : list) if (pos.equals(l.light)) return true;
        return false;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        List<Live> list = LIVE.get(level);
        if (list == null || list.isEmpty()) return;
        FormWorld world = world(level);
        // A snapshot: setting the light blocks updates neighbours, and anything that lights a flare from there
        // would add to this list mid-walk.
        for (Live l : List.copyOf(list)) {
            l.flare.tick(world);
            double[] p = l.flare.position();
            BlockPos want = l.flare.burning() ? BlockPos.containing(p[0], p[1], p[2]) : null;
            if (want != null && !want.equals(l.light)) {
                BlockState there = level.getBlockState(want);
                if (!there.isAir() && !there.is(ModBlocks.FLARE_LIGHT.get())) want = l.light; // keep the old spot
            }
            if (want == null || !want.equals(l.light)) {
                BlockPos old = l.light;
                l.light = want;
                if (old != null && !holds(level, old) && level.getBlockState(old).is(ModBlocks.FLARE_LIGHT.get())) {
                    level.setBlock(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
                if (want != null && level.getBlockState(want).isAir()) {
                    level.setBlock(want, ModBlocks.FLARE_LIGHT.get().defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            if (!l.flare.burning() && l.light == null) list.remove(l);
        }
    }

    @SubscribeEvent
    public static void onUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) LIVE.remove(level);
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        LIVE.clear(); // the light blocks see no flare holds them and go on their own
    }

    /** Solid means inside a block's collision box (by height), as the client's form worlds see it. */
    public static FormWorld world(Level level) {
        return (x, y, z) -> {
            BlockPos pos = BlockPos.containing(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return false;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) return false;
            double ly = y - pos.getY();
            return ly >= shape.min(Direction.Axis.Y) && ly <= shape.max(Direction.Axis.Y);
        };
    }
}
