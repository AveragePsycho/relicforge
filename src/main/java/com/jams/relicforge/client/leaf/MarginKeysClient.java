package com.jams.relicforge.client.leaf;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Set;

/** The client's copy of its own lit Rubrics and Seals (the Margin): Unflinching keeps it from sprinting. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class MarginKeysClient {
    private MarginKeysClient() {}

    private static Set<String> keys = Set.of();

    public static void set(List<String> lit) {
        keys = Set.copyOf(lit);
    }

    public static boolean has(String id) {
        return keys.contains(id);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var p = Minecraft.getInstance().player;
        if (p != null && p.isSprinting() && keys.contains("unflinching")) p.setSprinting(false);
    }

    @SubscribeEvent
    public static void out(ClientPlayerNetworkEvent.LoggingOut event) {
        keys = Set.of();
    }
}
