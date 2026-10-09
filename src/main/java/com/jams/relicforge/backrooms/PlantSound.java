package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.BoilerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * The Boiler Rooms' workshops and plants are heard on their own floor only (rf181). The slabs between storeys keep
 * the rattle in: from the floor above or below, all that comes through is now and then a thin hiss of steam in the
 * pipes.
 */
public final class PlantSound {
    private PlantSound() {}

    /** How many floors up or down the pipes still carry a hiss. */
    private static final int HISS_FLOORS = 1;

    static int floor(double y) {
        return Math.floorDiv((int) Math.floor(y), BoilerLevel.STOREY);
    }

    /** A machine's sound, sent to those on its floor; those just above or below may hear steam instead. */
    static void play(Level world, BlockPos pos, SoundEvent sound, float volume, float pitch) {
        if (!(world instanceof ServerLevel level)) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        int floor = floor(pos.getY());
        double range = sound.getRange(volume);
        RandomSource random = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) > range * range) continue;
            int away = Math.abs(floor(p.getY()) - floor);
            if (away == 0) {
                send(p, sound, x, y, z, volume, pitch, random);
            } else if (away <= HISS_FLOORS && random.nextInt(4) == 0) {
                send(p, SoundEvents.FIRE_EXTINGUISH, x, y, z, 0.12f, 0.5f + random.nextFloat() * 0.15f, random);
            }
        }
    }

    private static void send(ServerPlayer p, SoundEvent sound, double x, double y, double z, float volume, float pitch, RandomSource random) {
        p.connection.send(new ClientboundSoundPacket(Holder.direct(sound), SoundSource.BLOCKS, x, y, z, volume, pitch, random.nextLong()));
    }

    /** The same for a sound a machine makes on the client (its running noise from animateTick). */
    static void local(Level level, BlockPos pos, SoundEvent sound, float volume, float pitch, RandomSource random) {
        Player me = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> com.jams.relicforge.client.ClientHooks::localPlayer);
        if (me == null) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        int away = Math.abs(floor(me.getY()) - floor(pos.getY()));
        if (away == 0) {
            level.playLocalSound(x, y, z, sound, SoundSource.BLOCKS, volume, pitch, false);
        } else if (away <= HISS_FLOORS && random.nextInt(12) == 0) {
            level.playLocalSound(x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.06f, 0.5f + random.nextFloat() * 0.15f, false);
        }
    }
}
