package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientCoreState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * Truesight (rf100), a passive boon: within its reach you see what hides. Invisible creatures and
 * vanished players are drawn whole, armour and all; a player in an intangible form shows their body
 * inside it; a mimic's disguise shows the thing crouched in it; hidden rune arrays show their cuts.
 * Only on the client of whoever has it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientTruesight {
    private ClientTruesight() {}

    private static final Set<Integer> UNHIDDEN = new HashSet<>();

    /** How far the local player's truesight reaches, or 0 without it. */
    public static double reach() {
        var l = ClientCoreState.loadout();
        return l.has("truesight") ? l.magnitude("truesight") : 0;
    }

    public static boolean sees(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e == mc.player) return false;
        double r = reach();
        return r > 0 && mc.player.distanceToSqr(e) <= r * r;
    }

    public static boolean sees(Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        double r = reach();
        return r > 0 && mc.player.position().distanceToSqr(at) <= r * r;
    }

    /** Invisible creatures within reach are drawn as if they weren't, for this frame only. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preRender(RenderLivingEvent.Pre<?, ?> event) {
        Entity e = event.getEntity();
        if (!e.isInvisible() || !sees(e)) return;
        e.setInvisible(false);
        UNHIDDEN.add(e.getId());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void postRender(RenderLivingEvent.Post<?, ?> event) {
        if (UNHIDDEN.remove(event.getEntity().getId())) event.getEntity().setInvisible(true);
    }
}
