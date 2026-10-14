package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.Leviathan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Being swallowed, on the client (Abyss step 5, Q102 A): whoever the Leviathan holds isn't drawn (they're inside its
 * head), and the one held sees the inside of it: the screen gone dark red, pulsing with its heartbeat.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class LeviathanClient {
    private LeviathanClient() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (Leviathan.swallowed(event.getEntity())) event.setCanceled(true);
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Overlay {
        private Overlay() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("leviathan_inside", Overlay::render);
        }

        private static void render(ForgeGui gui, GuiGraphics graphics, float partial, int width, int height) {
            Minecraft mc = gui.getMinecraft();
            if (mc.player == null || !Leviathan.swallowed(mc.player)) return;
            float t = mc.player.tickCount + partial;
            // A heartbeat every second: two quick swells.
            float beat = (t % 20f) / 20f;
            float pulse = beat < 0.12f ? beat / 0.12f : beat < 0.25f ? 1 - (beat - 0.12f) / 0.13f
                    : beat < 0.35f ? (beat - 0.25f) / 0.1f * 0.6f : beat < 0.5f ? 0.6f * (1 - (beat - 0.35f) / 0.15f) : 0;
            int a = (int) (200 + 40 * pulse);
            graphics.fill(0, 0, width, height, (a << 24) | 0x2A0505);
            // Its gullet's ribs closing in at the edges.
            int edge = (int) (Math.min(width, height) * (0.12f + 0.04f * pulse));
            graphics.fillGradient(0, 0, width, edge, 0xF0100000, 0x00100000);
            graphics.fillGradient(0, height - edge, width, height, 0x00100000, 0xF0100000);
        }
    }
}
