package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The tracked Ledger contract (rf228), one line at the top right: what it asks, how far along, and how far away the
 * target is and which way ("Cut the Knots 1/3 · 412 NE").
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LedgerHud {
    private LedgerHud() {}

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "ledger_tracker", LedgerHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Contract c = ClientLedger.tracked;
        if (c == null || mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || mc.options.renderDebug) return;
        String where = LedgerView.where(c.offer(), mc.level.dimension().location().toString(), mc.player.getX(), mc.player.getZ()).substring(1);
        Component line = Component.translatable("ledger.relicforge.hud", Component.translatable(LedgerView.kindKey(c.offer().kind())),
                c.progress(), c.offer().goal(), where);
        int w = mc.font.width(line);
        int x = width - w - 6, y = 6;
        int colour = LedgerView.colour(c.offer().kind());
        // A plaque like the relic stack's labels: walnut, brass, the contract's colour along its top.
        int h = ClientLedger.trackedName != null ? 23 : 14;
        com.jams.relicforge.core.ui.ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, h, colour & 0xFFFFFF);
        g.drawString(mc.font, line, x, y, com.jams.relicforge.core.ui.ForgeFrame.INK, true);
        if (ClientLedger.trackedName != null) {
            String n = ClientLedger.trackedName;
            g.pose().pushPose();
            g.pose().translate(x, y + 10, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawString(mc.font, n, 0, 0, com.jams.relicforge.core.ui.ForgeFrame.MUTED, true);
            g.pose().popPose();
        }
    }
}
