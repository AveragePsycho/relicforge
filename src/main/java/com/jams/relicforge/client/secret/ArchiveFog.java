package com.jams.relicforge.client.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.ResearchPlan;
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

    /** 0 outside the Archive, 1 well inside it. */
    static float depth(Vec3 cam) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ResearchFloor.is(mc.level)) return 0;
        double x = cam.x - ResearchFloor.ORIGIN.getX(), y = cam.y - ResearchFloor.ORIGIN.getY(), z = cam.z - ResearchFloor.ORIGIN.getZ();
        double[] box = ResearchPlan.ARCHIVE_BOX;
        if (y < box[1] || y > box[4]) return 0;
        double d = Math.min(Math.min(x - box[0], box[3] - x), Math.min(z - box[2], box[5] - z));
        return (float) Math.max(0, Math.min(1, d / EASE));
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
