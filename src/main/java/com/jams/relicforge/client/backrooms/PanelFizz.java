package com.jams.relicforge.client.backrooms;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

/**
 * The fizz of a fluorescent panel cutting out (rf318), played by each client that sees it go. rf497: SoundEngine.play
 * blocks the render thread until the sound thread hands it a channel (longer with Sound Physics), and every panel in
 * the loaded lobby used to fizz, mostly out of earshot: up to 18% of frame time in Jams's client Spark profile. Now only
 * the fizzes that can be heard play, and only a couple a tick.
 */
public final class PanelFizz {
    private PanelFizz() {}

    /** At its volume the fizz is silent past 16 blocks (linear falloff). */
    private static final double RANGE = 16;
    /** Fizzes started in one tick at most. */
    private static final int PER_TICK = 2;

    private static long tick = Long.MIN_VALUE;
    private static int played;

    public static void play(Level level, BlockPos pos) {
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > RANGE * RANGE) return;
        long now = level.getGameTime();
        if (now != tick) {
            tick = now;
            played = 0;
        }
        if (++played > PER_TICK) return;
        level.playLocalSound(x, y, z, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.BLOCKS, 0.12f,
                1.8f + level.getRandom().nextFloat() * 0.2f, false);
    }
}
