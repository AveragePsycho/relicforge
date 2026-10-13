package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.client.HudCorners;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The tracked Ledger contract (rf228), one line at the top right: what it asks, how far along, and how far away the
 * target is and which way ("Cut the Knots 1/3 · 412 NE"). It steps below the status effect icons ({@link HudCorners}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LedgerHud {
    private LedgerHud() {}

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "ledger_tracker", LedgerHud::render);
    }

    /** The plaque's height this frame (0 when nothing is tracked), so the haul can sit under it. */
    static int height() {
        return ClientLedger.tracked == null ? 0 : ClientLedger.trackedName != null ? 23 : 14;
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Contract c = ClientLedger.tracked;
        if (c == null || mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || mc.options.renderDebug) return;
        String where = LedgerView.where(c.offer(), mc.level.dimension().location().toString(), mc.player.getX(), mc.player.getZ()).substring(1);
        Component line = Component.translatable("ledger.relicforge.hud", Component.translatable(LedgerView.kindKey(c.offer().kind())),
                c.progress(), c.offer().goal(), where);
        // Under the status effect icons, short of the boss bars, and cut with an ellipsis past that.
        int room = HudCorners.rightRoom(width);
        FormattedCharSequence shown = HudCorners.fit(mc.font, line, room);
        FormattedCharSequence name = ClientLedger.trackedName == null ? null
                : HudCorners.fit(mc.font, FormattedText.of(ClientLedger.trackedName), Math.round(room / 0.75f));
        int w = mc.font.width(shown);
        if (name != null) w = Math.max(w, Math.round(mc.font.width(name) * 0.75f));
        int x = width - w - 6, y = HudCorners.rightTop(mc);
        int colour = LedgerView.colour(c.offer().kind());
        // A plaque like the relic stack's labels: walnut, brass, the contract's colour along its top.
        ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, height(), colour & 0xFFFFFF);
        g.drawString(mc.font, shown, x, y, ForgeFrame.INK, true);
        if (name != null) {
            g.pose().pushPose();
            g.pose().translate(x, y + 10, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawString(mc.font, name, 0, 0, ForgeFrame.MUTED, true);
            g.pose().popPose();
        }
    }
}
