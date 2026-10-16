package com.jams.relicforge.client.pocket;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.CoreScreen;
import com.jams.relicforge.client.ModKeys;
import com.jams.relicforge.client.RelicForgeScreen;
import com.jams.relicforge.network.PocketActionPacket;
import com.jams.relicforge.pocket.PocketSpend;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenPocketPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Pocket's way in from the inventory and the Spatial Core screen: a brass tab on top of the window's right edge.
 * Placed from the window each frame, so the recipe book sliding the inventory along doesn't leave it behind. On the
 * Hearth the same tab opens the pile picker instead, to load the Hearth's inputs from the Pocket.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PocketTab {
    private PocketTab() {}

    private static final int W = 22, H = 17;

    private static int[] rect(Screen s) {
        if (!(s instanceof InventoryScreen || s instanceof CoreScreen || s instanceof RelicForgeScreen)) return null;
        AbstractContainerScreen<?> c = (AbstractContainerScreen<?>) s;
        return new int[] {c.getGuiLeft() + c.getXSize() - W - 4, c.getGuiTop() - H + 1};
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        int[] r = rect(event.getScreen());
        if (r == null) return;
        GuiGraphics g = event.getGuiGraphics();
        int mx = event.getMouseX(), my = event.getMouseY();
        boolean over = mx >= r[0] && mx < r[0] + W && my >= r[1] && my < r[1] + H;
        int x = r[0], y = r[1];
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x - 1, y - 1, x + W + 1, y + H, ForgeFrame.EDGE);
        g.fill(x, y, x + W, y + H, over ? 0xFF3A2C1F : 0xFF241A12);
        g.fill(x + 1, y, x + W - 1, y + 1, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS);
        g.fill(x, y + 1, x + 1, y + H, ForgeFrame.BRASS_DARK);
        g.fill(x + W - 1, y + 1, x + W, y + H, ForgeFrame.BRASS_DARK);
        // A little rift: a violet slit with a pale core, wider when hovered.
        int cx = x + W / 2, cy = y + H / 2 + 1, half = over ? 7 : 6;
        for (int dy = -3; dy <= 3; dy++) {
            int w = (int) Math.round(half * Math.sqrt(1 - dy * dy / 12.0));
            g.fill(cx - w, cy + dy, cx + w, cy + dy + 1, 0xFF4A2A8A);
        }
        for (int dy = -1; dy <= 1; dy++) {
            int w = dy == 0 ? half - 2 : half - 4;
            g.fill(cx - w, cy + dy, cx + w, cy + dy + 1, dy == 0 ? 0xFFC8A0FF : 0xFF8A6AE0);
        }
        g.pose().popPose();
        if (over) {
            Component tip = event.getScreen() instanceof RelicForgeScreen ? Component.translatable("screen.relicforge.pocket.tab_hearth")
                    : Component.translatable("screen.relicforge.pocket.tab", ModKeys.POCKET.getTranslatedKeyMessage());
            g.renderTooltip(Minecraft.getInstance().font, tip, mx, my);
        }
    }

    @SubscribeEvent
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        int[] r = rect(event.getScreen());
        if (r == null || event.getButton() != 0) return;
        double mx = event.getMouseX(), my = event.getMouseY();
        if (mx >= r[0] && mx < r[0] + W && my >= r[1] && my < r[1] + H) {
            if (event.getScreen() instanceof RelicForgeScreen) ModNetwork.CHANNEL.sendToServer(PocketActionPacket.pick(PocketSpend.HEARTH));
            else ModNetwork.CHANNEL.sendToServer(new OpenPocketPacket());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKey(ScreenEvent.KeyPressed.Pre event) {
        // The Pocket key works from the inventory and the Core screen too, and closes the Pocket from inside it.
        Screen s = event.getScreen();
        if (!ModKeys.POCKET.matches(event.getKeyCode(), event.getScanCode())) return;
        if (s instanceof PocketScreen ps) {
            if (ps.typing()) return;
            ps.onClose();
            event.setCanceled(true);
        } else if (rect(s) != null && !(s instanceof RelicForgeScreen)) {
            ModNetwork.CHANNEL.sendToServer(new OpenPocketPacket());
            event.setCanceled(true);
        }
    }
}
