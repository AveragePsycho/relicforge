package com.jams.relicforge.client.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.secret.ResearchFloor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Archive's haze (Jams 2026-10-31): inside the endless filing room the fog closes in to a few stacks, a dusty yellow,
 * so nobody sees the far wall jump when an aisle folds. Eases in over the first few blocks past the door.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ArchiveFog {
    private ArchiveFog() {}

    /** How far you see down an aisle, and how many blocks the haze takes to close in. */
    static final float FAR = 15f, EASE = 4f;

    private static float depth;
    private static long lastNanos;
    /**
     * Seconds the haze holds after the last step that read as inside (Jams 2026-11-05: the fog pulsed while walking). One
     * step off the carpet (a shelf foot, a dropped page) must not start it easing out.
     */
    static final float HOLD = 1.5f;
    private static float sinceIn = HOLD;

    /**
     * 0 outside the Archive, 1 well inside it. The Archive moves from floor to floor now (the unstable floor), so it's
     * found by what's underfoot: the Lobby's carpet under a tiled ceiling. The haze eases in and out over EASE blocks'
     * worth of walking time.
     */
    static float depth(Vec3 cam) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.25f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        boolean on = mc.level != null && ResearchFloor.is(mc.level);
        if (on && archive(mc, cam)) sinceIn = 0;
        else sinceIn = on ? Math.min(HOLD, sinceIn + dt) : HOLD;
        boolean in = sinceIn < HOLD;
        // (walking pace is about four blocks a second: EASE blocks' worth)
        float rate = 4f / EASE;
        depth = in ? Math.min(1, depth + dt * rate) : Math.max(0, depth - dt * rate);
        return depth;
    }

    private static boolean archive(Minecraft mc, Vec3 cam) {
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(cam);
        boolean carpet = false, tiles = false;
        for (int d = 1; d <= 3 && !carpet; d++) carpet = mc.level.getBlockState(at.below(d)).is(ModBlocks.BACKROOMS_CARPET.get());
        // The Archive's lights sit in the ceiling in place of tiles: walking under one used to read as outside, so the
        // haze thinned and came back under every light down an aisle (the pulse).
        for (int d = 1; d <= 6 && !tiles; d++) {
            net.minecraft.world.level.block.state.BlockState s = mc.level.getBlockState(at.above(d));
            tiles = s.is(ModBlocks.BACKROOMS_CEILING.get()) || s.is(ModBlocks.FLUORESCENT_PANEL.get());
        }
        return carpet && tiles;
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        float f = depth(event.getCamera().getPosition());
        if (f <= 0) return;
        float far = event.getFarPlaneDistance();
        event.setFarPlaneDistance(far + (Math.min(far, FAR) - far) * f);
        event.setNearPlaneDistance(event.getNearPlaneDistance() * (1 - f) + 2f * f);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void colour(ViewportEvent.ComputeFogColor event) {
        float f = depth(event.getCamera().getPosition());
        if (f <= 0) return;
        event.setRed(event.getRed() + (0.36f - event.getRed()) * f);
        event.setGreen(event.getGreen() + (0.33f - event.getGreen()) * f);
        event.setBlue(event.getBlue() + (0.22f - event.getBlue()) * f);
    }
}
