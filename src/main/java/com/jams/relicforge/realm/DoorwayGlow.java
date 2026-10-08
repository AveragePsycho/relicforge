package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.Doorstep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A door anchored to a fold (rf142's doorways) gives itself away (rf157): shut, violet motes leak from round
 * its edges and the crack under it, drifting out onto its step; open, the doorway shimmers with them, and now
 * and then something hums thinly behind it. The door inside the room that leads back out does the same. Only
 * near a player, and only while its chunk is loaded.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DoorwayGlow {
    private DoorwayGlow() {}

    /** How often the doors are looked at (ticks), and how near someone has to be to see it. */
    private static final int EVERY = 4;
    private static final double NEAR = 24;

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        for (RoomLinks.Doorway d : RoomLinks.get(server).doorways()) {
            glow(server, d.door());
            if (d.inner() != null) glow(server, d.inner());
        }
    }

    private static void glow(MinecraftServer server, RoomLinks.Spot spot) {
        ServerLevel level = server.getLevel(spot.dimension());
        BlockPos pos = spot.pos();
        if (level == null || !level.isLoaded(pos)) return;
        if (level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, NEAR, false) == null) return;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock)) return;
        boolean open = state.getValue(DoorBlock.OPEN);
        RandomSource r = level.getRandom();
        int[] step = Doorstep.step(spot.side());
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        // Across the opening: the axis at right angles to the way through.
        double ax = step[1] != 0 ? 1 : 0, az = step[0] != 0 ? 1 : 0;
        int motes = open ? 5 : 1 + (r.nextInt(3) == 0 ? 1 : 0);
        for (int i = 0; i < motes; i++) {
            double across, up;
            if (open) {
                across = r.nextDouble() - 0.5;
                up = r.nextDouble() * 2;
            } else if (r.nextInt(3) == 0) {
                across = r.nextDouble() - 0.5; // the crack under it
                up = 0.05;
            } else {
                across = r.nextBoolean() ? -0.48 : 0.48; // up the jambs
                up = r.nextDouble() * 2;
            }
            double px = x + ax * across + step[0] * 0.45, pz = z + az * across + step[1] * 0.45;
            // Count 0: the offsets are the mote's drift, out onto the step.
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, px, pos.getY() + up, pz, 0,
                    step[0] * 0.6 + (r.nextDouble() - 0.5) * 0.2, 0.15, step[1] * 0.6 + (r.nextDouble() - 0.5) * 0.2, 0.05);
        }
        if (r.nextInt(open ? 20 : 90) == 0) {
            level.playSound(null, pos, SoundEvents.PORTAL_AMBIENT, SoundSource.BLOCKS, open ? 0.12f : 0.05f, 1.6f + r.nextFloat() * 0.3f);
        }
    }
}
