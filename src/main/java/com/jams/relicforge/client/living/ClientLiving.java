package com.jams.relicforge.client.living;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.LivingVfx;
import com.jams.relicforge.core.living.LivingSpec;
import com.jams.relicforge.core.living.LivingSpecs;
import com.jams.relicforge.core.living.PartSpec;
import com.jams.relicforge.core.living.PartState;
import com.jams.relicforge.core.visual.StationMove;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Plan 01 (living blocks), client side: where every moving part near the camera is. A block's states are made when
 * {@link LivingRenderer} first draws it and dropped when the block goes or the level unloads. Every tick the states
 * within 48 blocks step (farther ones freeze where they are); station moments ({@link #cue}) kick the parts that
 * listen for them. Nothing here is sent or saved: each player's client works out the same motion from the same moments.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientLiving {
    private ClientLiving() {}

    /** Beyond this the parts freeze and are drawn where they stopped. */
    static final double NEAR = 48;
    /** A station moment kicks the living blocks this close to it. */
    static final double CUE_REACH = 5;

    /** One placed living block's motion. */
    static final class Live {
        final LivingSpec spec;
        final PartState[] parts;
        final BlockPos pos;
        final net.minecraft.world.level.block.Block block;
        int age, dripIn = 20;

        Live(LivingSpec spec, BlockPos pos, net.minecraft.world.level.block.Block block) {
            this.spec = spec;
            this.pos = pos;
            this.block = block;
            this.parts = spec.states(PartState.seed(pos.getX(), pos.getY(), pos.getZ()));
        }
    }

    private static final Map<Long, Live> LIVE = new HashMap<>();
    private static final java.util.Random RANDOM = new java.util.Random();
    private static ClientLevel owner;

    /** The spec for a block, or null. */
    static LivingSpec spec(BlockState state) {
        var id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return id == null || !id.getNamespace().equals(RelicForge.MODID) ? null : LivingSpecs.of(id.getPath());
    }

    /** The motion of a block entity in the world the player is in, made on first sight; null elsewhere (the guide, Ponder). */
    static Live of(BlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        if (be.getLevel() == null || be.getLevel() != mc.level) return null;
        if (owner != mc.level) {
            LIVE.clear();
            owner = mc.level;
        }
        long key = be.getBlockPos().asLong();
        Live live = LIVE.get(key);
        if (live != null && live.block == be.getBlockState().getBlock()) return live;
        LivingSpec spec = spec(be.getBlockState());
        if (spec == null) return null;
        live = new Live(spec, be.getBlockPos().immutable(), be.getBlockState().getBlock());
        LIVE.put(key, live);
        return live;
    }

    /** A station moment at {@code at}: every living block near it that listens for this one gets the beat. */
    public static void cue(StationMove move, Vec3 at) {
        if (LIVE.isEmpty()) return;
        double r2 = CUE_REACH * CUE_REACH;
        for (Live live : LIVE.values()) {
            if (!live.spec.listensFor(move) || Vec3.atCenterOf(live.pos).distanceToSqr(at) > r2) continue;
            for (PartState s : live.parts) {
                PartSpec p = s.spec();
                if (p.stops().contains(move)) s.release();
                else if (p.listens().contains(move)) s.kick(p.gainOf(move) * (p.randomSide() && RANDOM.nextBoolean() ? -1 : 1));
            }
            if (move == StationMove.LAB_DRIP) live.dripIn = 1; // a drop falls in the receiver now
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || owner != level) {
            if (!LIVE.isEmpty()) LIVE.clear();
            owner = level;
            return;
        }
        if (mc.isPaused() || LIVE.isEmpty()) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double near2 = NEAR * NEAR;
        for (Iterator<Live> it = LIVE.values().iterator(); it.hasNext(); ) {
            Live live = it.next();
            live.age++;
            if (live.age % 20 == 0 && (!level.isLoaded(live.pos) || level.getBlockState(live.pos).getBlock() != live.block)) {
                it.remove();
                continue;
            }
            if (Vec3.atCenterOf(live.pos).distanceToSqr(eye) > near2) continue;
            if (live.spec.wantsWater() && (live.age % 40 == 1)) {
                boolean wet = wet(level, live.pos);
                for (PartState s : live.parts) if (s.spec().wet()) s.idle(wet);
            }
            for (PartState s : live.parts) s.tick();
            if (live.spec.emit() != null) emit(level, live);
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() == owner) {
            LIVE.clear();
            owner = null;
        }
    }

    /** Water (a source or a flow) in the block or touching it. */
    private static boolean wet(ClientLevel level, BlockPos pos) {
        if (level.getFluidState(pos).is(FluidTags.WATER)) return true;
        for (Direction d : Direction.values()) if (level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) return true;
        return false;
    }

    private static void emit(ClientLevel level, Live live) {
        LivingSpec.Emit e = live.spec.emit();
        PartState s = e.part() >= 0 ? live.parts[e.part()] : null;
        PartSpec p = s == null ? null : s.spec();
        BlockState state = level.getBlockState(live.pos);
        Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        switch (e.kind()) {
            case RIM_SPARKS -> {
                if (s.run() <= 0.5) return;
                double sign = Math.signum(p.amount());
                for (int i = 0; i < 2; i++) {
                    // The front of the rim (towards the tool rest), across the wheel's width; it moves down there when the
                    // wheel turns as it does, so the sparks go down and out along the tangent.
                    double x = p.px() + (level.random.nextDouble() - 0.5) * 3, y = p.py(), z = p.pz() - e.radius();
                    Vec3 at = world(live.pos, facing, x, y, z);
                    Vec3 way = turn(facing, new Vec3(0, sign * 0.16 * s.run(), -0.05 - level.random.nextDouble() * 0.04));
                    LivingVfx.rimSpark(level, at, way);
                }
            }
            case DRIPS -> {
                if (s.run() < 0.3 || --live.dripIn > 0) return;
                live.dripIn = 15 + level.random.nextInt(11);
                Vec3 at = world(live.pos, facing, p.px() + (level.random.nextDouble() - 0.5) * 2, p.py() + e.radius(), p.pz() + (level.random.nextDouble() - 0.5) * 5);
                LivingVfx.drip(level, at);
            }
            case SHAVINGS -> {
                if (s.run() <= 0.5 || live.age % 3 != 0) return;
                // A curl of wood off the front of the work, where the tool rests, thrown forward and up.
                Vec3 at = world(live.pos, facing, e.x() + (level.random.nextDouble() - 0.5) * 3, e.y(), e.z());
                LivingVfx.shaving(level, at, turn(facing, new Vec3((level.random.nextDouble() - 0.5) * 0.04, 0.06, -0.07)));
            }
            case SPOUT_DRIPS -> {
                if (--live.dripIn > 0) return;
                live.dripIn = 30 + level.random.nextInt(21);
                LivingVfx.spoutDrip(level, world(live.pos, facing, e.x(), e.y(), e.z()));
            }
        }
    }

    /** A point in model pixels (block facing north) to the world, for a block facing {@code facing}. */
    static Vec3 world(BlockPos pos, Direction facing, double x, double y, double z) {
        Vec3 r = turn(facing, new Vec3(x / 16 - 0.5, y / 16, z / 16 - 0.5));
        return new Vec3(pos.getX() + 0.5 + r.x, pos.getY() + r.y, pos.getZ() + 0.5 + r.z);
    }

    /** Turns a north-facing vector the way the blockstate turns the model (y 90 for east, and so on). */
    static Vec3 turn(Direction facing, Vec3 v) {
        return switch (facing) {
            case EAST -> new Vec3(-v.z, v.y, v.x);
            case SOUTH -> new Vec3(-v.x, v.y, -v.z);
            case WEST -> new Vec3(v.z, v.y, -v.x);
            default -> v;
        };
    }

    /** Degrees the blockstate turns the model about y for this facing. */
    static int yRot(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }
}
