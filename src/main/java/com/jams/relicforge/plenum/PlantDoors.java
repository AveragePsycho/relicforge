package com.jams.relicforge.plenum;

import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The Boiler Rooms' staff doors (design 3.5): one exit door in {@link #ONE_IN} on the Boiler Rooms opens not onto where
 * you came from but onto the plant, at the Nether point under where you'd have stood: a Valve Hall's control room if one
 * hangs near there, else onto a Main, else safe ground. Its tell is an ember glow under it, embers and a hot draught
 * curling out, and the crackle of a firebox
 * (backrooms.OfficeDoorBlock). One way, like every exit: you're out, and your way back home is gone.
 */
public final class PlantDoors {
    private PlantDoors() {}

    /** One exit door in this many on the Boiler Rooms is a staff door (rf603: was 4, too common for a rare door). */
    static final int ONE_IN = 12;
    /** How far from the point under you a Valve Hall is looked for. */
    static final int HALL_REACH = 160;

    /** Whether the exit door whose lower half is at {@code lower} opens onto the plant (client and server agree). */
    public static boolean plantDoor(Level level, BlockPos lower) {
        if (BackroomsLevels.of(level) != BackroomsLevels.BOILER_ROOMS) return false;
        return Math.floorMod(Mains.mix(0x504C4E54L, lower.getX(), (long) lower.getZ() * 31 + lower.getY()), ONE_IN) == 0;
    }

    /** Sends {@code p} through a staff door into the Nether; false if nowhere there would take them (they go home instead). */
    public static boolean through(ServerPlayer p) {
        ServerLevel nether = p.server.getLevel(Level.NETHER);
        if (nether == null) return false;
        Vec3 from = DimensionTravel.returnPoint(p).map(r -> r.dimension() == Level.NETHER ? r.pos() : r.pos().scale(1 / 8.0))
                .orElseGet(() -> Vec3.atCenterOf(p.server.overworld().getSharedSpawnPos()).scale(1 / 8.0));
        Vec3 to = target(nether, p, (int) Math.floor(from.x), (int) Math.floor(from.z));
        if (to == null) return false;
        DimensionTravel.clearReturn(p);
        p.stopRiding();
        p.fallDistance = 0;
        p.teleportTo(nether, to.x, to.y, to.z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false));
        nether.playSound(null, p.getX(), p.getY(), p.getZ(), com.jams.relicforge.secret.BuildingSounds.HATCH, SoundSource.BLOCKS, 1f, 0.6f);
        return true;
    }

    @Nullable
    static Vec3 target(ServerLevel nether, ServerPlayer p, int x, int z) {
        long seed = nether.getSeed();
        if (com.jams.relicforge.config.ServerConfig.plenumMains()) {
            ValveHalls.Hall best = null;
            double bd = Double.MAX_VALUE;
            for (ValveHalls.Hall h : ValveHalls.near(seed, x, z, HALL_REACH)) {
                double d = Math.pow(h.x() - x, 2) + Math.pow(h.z() - z, 2);
                if (d < bd) {
                    bd = d;
                    best = h;
                }
            }
            if (best != null) {
                BlockPos at = new BlockPos(best.bx(2, 0), best.floor(best.rooms() - 1) + 1, best.bz(2, 0));
                nether.getChunk(at.getX() >> 4, at.getZ() >> 4);
                if (nether.getBlockState(at.below()).is(PlenumRegistry.CASING.get()) && nether.getBlockState(at).isAir()
                        && nether.getBlockState(at.above()).isAir()) return Vec3.atBottomCenterOf(at);
            }
            BlockPos onMain = MainsBuild.arrival(nether, new BlockPos(x, 64, z));
            if (onMain != null) return Vec3.atBottomCenterOf(onMain);
        }
        for (int n = 0; n < 16; n++) {
            int[] xz = com.jams.relicforge.core.interstice.Stitches.spiral(x, z, n, 12);
            Vec3 at = com.jams.relicforge.interstice.IntersticeArrivals.netherSpot(nether, p, xz[0], xz[1]);
            if (at != null) return at;
        }
        return null;
    }
}
