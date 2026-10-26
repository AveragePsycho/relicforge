package com.jams.relicforge.interstice;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.Stitches;
import com.jams.relicforge.dome.Dome;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.BiFunction;

/**
 * Where a Stitch lets you out (Nether/End expansion 4.2), worked out once when it opens so everyone through the same
 * tear lands together. A Backrooms level: a random cold region, with the level's own exit rules after (Backrooms.drop,
 * cause STITCH). The Abyss: the same, which lands at a diving bell's moon pool two strokes from air, never the
 * Leviathan's Sump. The overworld: the point matching the Seam's place, scaled, inside the dome's wall, on open ground
 * nobody's claim keeps you off. The Plenum: on a Main ({@link #MAIN_FINDER}, set by the Plenum's step once Mains are
 * laid), else a safe spot in the Nether under the same point. Never the pocket, the Demesne, the Witness rite's space or
 * the dark between: no Strand runs to them. The Annex's Seam has a Breach Gate, not a Stitch.
 */
public final class IntersticeArrivals {
    private IntersticeArrivals() {}

    /**
     * The Plenum's step 1 hook: given the Nether and a point, the top of a Main near it to arrive on (or null for none).
     * Until it's set, a Plenum Stitch lands you on safe ground in the Nether.
     */
    public static volatile BiFunction<ServerLevel, BlockPos, BlockPos> MAIN_FINDER;

    /** Where a tear lets out: a Backrooms level (by {@code salt}) or a place in a dimension. */
    public record Target(@Nullable BackroomsLevels.Def level, long salt, @Nullable ResourceKey<Level> dimension, @Nullable Vec3 pos) {}

    /** Where a Stitch on {@code seam} lets out now, or null if nowhere will do (the toll isn't taken then). */
    @Nullable
    public static Target find(ServerPlayer p, SeamPlan.Seam seam, long salt) {
        Room room = seam.room();
        if (room.backrooms()) {
            BackroomsLevels.Def def = BackroomsLevels.byId(room.level);
            if (def == null || p.server.getLevel(def.key()) == null) return null;
            if (def == BackroomsLevels.ABYSS && !ServerConfig.abyss()) return null;
            return new Target(def, salt, null, null);
        }
        int[] over = Stitches.overworld(seam.ix(), seam.iz(), Dome.wall() ? Dome.radius() : 0);
        if (room == Room.OVERWORLD) {
            ServerLevel level = p.server.overworld();
            for (int n = 0; n < 25; n++) {
                int[] xz = Stitches.spiral(over[0], over[1], n, 24);
                Vec3 at = surface(level, p, xz[0], xz[1]);
                if (at != null) return new Target(null, salt, Level.OVERWORLD, at);
            }
            return null;
        }
        if (room == Room.PLENUM) {
            ServerLevel nether = p.server.getLevel(Level.NETHER);
            if (nether == null) return null;
            BlockPos under = new BlockPos(over[0] / 8, 64, over[1] / 8);
            BiFunction<ServerLevel, BlockPos, BlockPos> mains = MAIN_FINDER;
            if (mains != null) {
                BlockPos onMain = mains.apply(nether, under);
                if (onMain != null) return new Target(null, salt, Level.NETHER, Vec3.atBottomCenterOf(onMain));
            }
            for (int n = 0; n < 16; n++) {
                int[] xz = Stitches.spiral(under.getX(), under.getZ(), n, 12);
                Vec3 at = netherSpot(nether, p, xz[0], xz[1]);
                if (at != null) return new Target(null, salt, Level.NETHER, at);
            }
        }
        return null;
    }

    /** Open ground at column (x, z) of the overworld: dry, not leaves, and somewhere {@code p} could build (no claim against them). */
    @Nullable
    private static Vec3 surface(ServerLevel level, ServerPlayer p, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() + 1 || y >= level.getMaxBuildHeight() - 2) return null;
        BlockPos feet = new BlockPos(x, y, z), ground = feet.below();
        BlockState g = level.getBlockState(ground);
        if (!g.getFluidState().isEmpty() || !g.isFaceSturdy(level, ground, Direction.UP)) return null;
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) return null;
        if (!Casters.mayEdit(level, p, ground, null)) return null;
        return Vec3.atBottomCenterOf(feet);
    }

    /** Safe ground in the Nether at column (x, z): two blocks of air over something solid, no lava beside or under (also plenum.PlantDoors). */
    @Nullable
    public static Vec3 netherSpot(ServerLevel level, ServerPlayer p, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = 100; y >= 32; y--) {
            at.set(x, y, z);
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
            if (!level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) continue;
            BlockPos ground = at.below();
            BlockState g = level.getBlockState(ground);
            if (!g.isFaceSturdy(level, ground, Direction.UP) || g.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) continue;
            boolean lava = false;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (!level.getFluidState(q).isEmpty() || level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.FIRE)) {
                    lava = true;
                    break;
                }
            }
            if (lava || !Casters.mayEdit(level, p, ground, null)) continue;
            return Vec3.atBottomCenterOf(at);
        }
        return null;
    }

    /** Sends {@code p} through to {@code t}. False if the trip didn't happen. */
    public static boolean send(ServerPlayer p, Target t) {
        if (t.level() != null) return Backrooms.drop(p, Backrooms.Cause.STITCH, t.level(), t.salt());
        ServerLevel to = p.server.getLevel(t.dimension());
        if (to == null || t.pos() == null) return false;
        p.stopRiding();
        p.fallDistance = 0;
        p.teleportTo(to, t.pos().x, t.pos().y, t.pos().z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false));
        to.playSound(null, p.getX(), p.getY(), p.getZ(), IntersticeRegistry.STITCH_CLOSE.get(), SoundSource.PLAYERS, 0.9f, 0.8f);
        return true;
    }
}
