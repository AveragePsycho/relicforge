package com.jams.relicforge.client.plenum;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.plenum.PlenumRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The plant drone (design 5.6): near a Main, a low boiler roar with pipes knocking in it, sitting on the nearest of the
 * Main's steel, so it swells as you come up to one and fills the hollow inside. Found by looking round for mainsteel every
 * couple of seconds (the client doesn't know the layout). Under the {@code plantDrone} client setting.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PlantDrone {
    private PlantDrone() {}

    /** How far it looks for steel, and how far the drone carries. */
    static final int LOOK = 24;
    static final double REACH = 32;

    private static Drone drone;
    private static Vec3 near;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        if (mc.level.dimension() != Level.NETHER) {
            near = null;
            return;
        }
        if (mc.level.getGameTime() % 40 == 0) near = look(mc);
        // Design 5.6: by a Main the drone takes over from the Nether's music.
        if (near != null && ClientConfig.plantDrone() > 0 && mc.level.getGameTime() % 20 == 0) mc.getMusicManager().stopPlaying();
        if (near != null && ClientConfig.plantDrone() > 0 && (drone == null || drone.isStopped())) {
            drone = new Drone();
            mc.getSoundManager().play(drone);
        }
    }

    /** The nearest mainsteel round the player, by a sparse look (every other block each way), or null. */
    static Vec3 look(Minecraft mc) {
        BlockPos at = mc.player.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -LOOK; dx <= LOOK; dx += 2) {
            for (int dz = -LOOK; dz <= LOOK; dz += 2) {
                for (int dy = -LOOK / 2; dy <= LOOK / 2; dy += 2) {
                    m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    BlockState s = mc.level.getBlockState(m);
                    if (!s.is(PlenumRegistry.PLATE.get()) && !s.is(PlenumRegistry.BAND.get()) && !s.is(PlenumRegistry.SEAM.get())) continue;
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d < bestD) {
                        bestD = d;
                        best = Vec3.atCenterOf(m);
                    }
                }
            }
        }
        return best;
    }

    static final class Drone extends AbstractTickableSoundInstance {
        Drone() {
            super(PlenumRegistry.DRONE.get(), SoundSource.AMBIENT, RandomSource.create());
            looping = true;
            delay = 0;
            volume = 0.01f;
            relative = false;
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.level.dimension() != Level.NETHER || near == null) {
                volume -= 0.02f;
                if (volume <= 0) stop();
                return;
            }
            x = near.x;
            y = near.y;
            z = near.z;
            double d = Math.sqrt(near.distanceToSqr(mc.player.position()));
            float want = (float) (0.7 * Math.max(0, 1 - d / REACH)) * ClientConfig.plantDrone();
            volume += (want - volume) * 0.05f;
            if (want <= 0 && volume < 0.005f) stop();
        }
    }
}
