package com.jams.relicforge.rank;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SlipStreamRite;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Slip Stream in play (rf127, core.rite.SlipStreamRite), the noclip. Facing a wall: the caster sinks into it over
 * {@code sink} ticks and comes out on the far side, the first room for them within {@code depth} blocks. Looking
 * down: they sink through the floor into the Backrooms (Backrooms.drop, so the way home is kept), and where they
 * went in and where they arrived are remembered. Cast in the Backrooms: they rise out of the floor of the world
 * they came from, displaced by {@link SlipStreamRite#surfacing}: {@link SlipStreamRite#STRIDE} blocks for every
 * block walked down there. With no record (they got in some other way), it takes them home.
 */
public final class SlipStream {
    private SlipStream() {}

    /** Below this pitch (looking down this steeply) it's the floor. */
    static final float DOWN_PITCH = 55;
    private static final String TAG = "RelicforgeSlip";

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            int sink = Math.max(4, rite.integer("sink", 8));
            if (Backrooms.inside(p.level())) surface(ctx.genome(), p, sink);
            else if (p.getXRot() >= DOWN_PITCH) floor(ctx.genome(), p, sink);
            else wall(ctx.genome(), p, rite.integer("depth", 8), sink);
            return Targeting.Hit.none();
        }
    };

    private static void wall(RelicGenome genome, ServerPlayer p, int depth, int sink) {
        ServerLevel level = p.serverLevel();
        Vec3 look = p.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        dir = dir.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : dir.normalize();
        Vec3 feet = p.position();
        // There has to be a wall right in front.
        if (room(level, BlockPos.containing(feet.add(dir.scale(0.9))))) {
            CalamityService.bar(p, Component.translatable("message.relicforge.slip_stream.wall"), ChatFormatting.GRAY);
            return;
        }
        Vec3 out = null;
        for (double k = 1.5; k <= depth + 1.5 && out == null; k += 0.5) {
            for (int dy : new int[]{0, 1, -1}) {
                BlockPos cell = BlockPos.containing(feet.add(dir.scale(k))).above(dy);
                if (!level.isLoaded(cell) || !level.getWorldBorder().isWithinBounds(cell)) continue;
                if (room(level, cell) && !level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty()) {
                    out = Vec3.atBottomCenterOf(cell);
                    break;
                }
            }
        }
        if (out == null) {
            CalamityService.bar(p, Component.translatable("message.relicforge.slip_stream.solid"), ChatFormatting.GRAY);
            return;
        }
        Vec3 to = out;
        Vec3 facing = dir;
        hold(p, sink);
        Visuals.send(level, VfxPacket.Kind.SLIP, genome, feet.add(dir.scale(0.45)), facing, p.getBbHeight(), 0);
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.2f, 0.6f);
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 1.0f, 0.5f);
        RelicScheduler.later(sink, () -> {
            if (!p.isAlive() || p.level() != level) return;
            p.stopRiding();
            p.teleportTo(to.x, to.y, to.z);
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
            Visuals.send(level, VfxPacket.Kind.SLIP, genome, to.subtract(facing.scale(0.45)), facing, p.getBbHeight(), 1);
            RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.2f, 0.7f);
        });
    }

    /** Two blocks of nothing solid to stand in. */
    private static boolean room(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getFluidState(feet).isEmpty();
    }

    private static void floor(RelicGenome genome, ServerPlayer p, int sink) {
        ServerLevel level = p.serverLevel();
        Vec3 feet = p.position();
        hold(p, sink * 2);
        Visuals.send(level, VfxPacket.Kind.SLIP, genome, feet, new Vec3(0, -1, 0), p.getBbHeight(), 2);
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.4f, 0.4f);
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.AMBIENT_CAVE.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
        RelicScheduler.later(sink * 2, () -> {
            if (!p.isAlive() || p.level() != level) return;
            Vec3 from = p.position();
            if (!Backrooms.drop(p, Backrooms.Cause.NOCLIP)) return;
            CompoundTag t = new CompoundTag();
            t.putDouble("X", from.x);
            t.putDouble("Z", from.z);
            t.putDouble("BX", p.getX());
            t.putDouble("BZ", p.getZ());
            data(p).put(TAG, t);
        });
    }

    private static void surface(RelicGenome genome, ServerPlayer p, int sink) {
        ServerLevel here = p.serverLevel();
        Vec3 feet = p.position();
        CompoundTag t = data(p).getCompound(TAG);
        Optional<DimensionTravel.Point> home = DimensionTravel.returnPoint(p);
        hold(p, sink * 2);
        Visuals.send(here, VfxPacket.Kind.SLIP, genome, feet, new Vec3(0, -1, 0), p.getBbHeight(), 2);
        RelicSounds.play(here, feet.x, feet.y, feet.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.4f, 0.4f);
        RelicScheduler.later(sink * 2, () -> {
            if (!p.isAlive() || p.level() != here) return;
            data(p).remove(TAG);
            ServerLevel to = home.map(h -> p.server.getLevel(h.dimension())).orElse(null);
            if (to == null || !t.contains("X")) {
                DimensionTravel.returnHome(p);
            } else {
                long[] xz = SlipStreamRite.surfacing(Math.round(t.getDouble("X")), Math.round(t.getDouble("Z")),
                        p.getX() - t.getDouble("BX"), p.getZ() - t.getDouble("BZ"));
                BlockPos column = to.getWorldBorder().isWithinBounds(new BlockPos((int) xz[0], 64, (int) xz[1]))
                        ? new BlockPos((int) xz[0], 64, (int) xz[1]) : BlockPos.containing(home.get().pos());
                Vec3 at = ground(to, column, home.get().pos().y);
                DimensionTravel.clearReturn(p);
                p.stopRiding();
                p.fallDistance = 0;
                p.teleportTo(to, at.x, at.y, at.z, p.getYRot(), p.getXRot());
                p.setDeltaMovement(Vec3.ZERO);
            }
            if (p.level() instanceof ServerLevel now) {
                Visuals.send(now, VfxPacket.Kind.SLIP, genome, p.position(), new Vec3(0, 1, 0), p.getBbHeight(), 3);
                RelicSounds.play(now, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.4f, 0.6f);
            }
        });
    }

    /** Where to come up in {@code column}: the surface, or (under a roof, as in the Nether) room near {@code nearY}. */
    private static Vec3 ground(ServerLevel level, BlockPos column, double nearY) {
        level.getChunk(column);
        if (!level.dimensionType().hasCeiling()) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            return new Vec3(column.getX() + 0.5, Math.max(level.getMinBuildHeight() + 1, y), column.getZ() + 0.5);
        }
        int from = (int) Math.round(nearY);
        for (int dy = 0; dy < 48; dy++) {
            for (int s : new int[]{1, -1}) {
                BlockPos p = new BlockPos(column.getX(), from + dy * s, column.getZ());
                if (p.getY() <= level.getMinBuildHeight() || p.getY() >= level.getMaxBuildHeight() - 2) continue;
                if (room(level, p) && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()
                        && !level.getFluidState(p.below()).is(net.minecraft.tags.FluidTags.LAVA)) return Vec3.atBottomCenterOf(p);
            }
        }
        return new Vec3(column.getX() + 0.5, from, column.getZ() + 0.5);
    }

    /** Held still while they sink. */
    private static void hold(ServerPlayer p, int ticks) {
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6, false, false));
        if (ticks > 10) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, ticks + 20, 0, false, false));
    }

    private static CompoundTag data(Player p) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains(Player.PERSISTED_NBT_TAG)) d.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return d.getCompound(Player.PERSISTED_NBT_TAG);
    }
}
