package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.motion.SkyGuardRules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The local player's side of the sky guard (rf551): whatever set it (a boon, a chain, a bubble, another mod), their
 * speed is a real number and held to {@link SkyGuardRules#MAX_SPEED} a tick on each axis, so no client-side push can
 * run away with them before the server's guard ({@code dimension.SkyGuard}) catches it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientSkyGuard {
    private ClientSkyGuard() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !event.player.level().isClientSide()) return;
        if (event.player != Minecraft.getInstance().player) return;
        Vec3 v = event.player.getDeltaMovement();
        if (!SkyGuardRules.tooFast(v.x, v.y, v.z)) return;
        event.player.setDeltaMovement(SkyGuardRules.clamp(v.x), SkyGuardRules.clamp(v.y), SkyGuardRules.clamp(v.z));
    }
}
