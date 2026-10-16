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

    /**
     * The tab's box {x, y, w, h}: on top of the window's right edge, or hanging off its right side on the Core screen
     * (whose top is busy and sits close to the screen's edge) and wherever there is no room above the window.
     */
    private static int[] rect(Screen s) {
        if (!(s instanceof InventoryScreen || s instanceof CoreScreen || s instanceof RelicForgeScreen)) return null;
        AbstractContainerScreen<?> c = (AbstractContainerScreen<?>) s;
        if (s instanceof CoreScreen || c.getGuiTop() < H + 2) {
            return new int[] {c.getGuiLeft() + c.getXSize() - 1, c.getGuiTop() + 10, H, W};
        }
        return new int[] {c.getGuiLeft() + c.getXSize() - W - 4, c.getGuiTop() - H + 1, W, H};
    }

    private static boolean over(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        int[] r = rect(event.getScreen());
        if (r == null) return;
        GuiGraphics g = event.getGuiGraphics();
        int mx = event.getMouseX(), my = event.getMouseY();
        boolean over = over(r, mx, my);
        int x = r[0], y = r[1], w = r[2], h = r[3];
        boolean side = h > w;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        // The tab: walnut with a brass edge on the side away from the window.
        g.fill(x - (side ? 0 : 1), y - 1, x + w + 1, y + h + (side ? 1 : 0), ForgeFrame.EDGE);
        g.fill(x, y, x + w, y + h, over ? 0xFF3A2C1F : 0xFF241A12);
        int lit = over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS;
        if (side) {
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, lit);
            g.fill(x, y, x + w - 1, y + 1, ForgeFrame.BRASS_DARK);
            g.fill(x, y + h - 1, x + w - 1, y + h, ForgeFrame.BRASS_DARK);
        } else {
            g.fill(x + 1, y, x + w - 1, y + 1, lit);
            g.fill(x, y + 1, x + 1, y + h, ForgeFrame.BRASS_DARK);
            g.fill(x + w - 1, y + 1, x + w, y + h, ForgeFrame.BRASS_DARK);
        }
        swirl(g, x + w / 2, y + h / 2 + (side ? 0 : 1), over ? 7 : 6, over);
        g.pose().popPose();
        if (over) {
            Component tip = event.getScreen() instanceof RelicForgeScreen ? Component.translatable("screen.relicforge.pocket.tab_hearth")
                    : Component.translatable("screen.relicforge.pocket.tab", ModKeys.POCKET.getTranslatedKeyMessage());
            g.renderTooltip(Minecraft.getInstance().font, tip, mx, my);
        }
    }

    /** The Pocket's mark, as in the guide: a round rift, three arms turning into a dark eye. */
    static void swirl(GuiGraphics g, int cx, int cy, int radius, boolean fast) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.round(Math.sqrt(radius * radius - dy * dy + 0.5));
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0xFF1C1034);
        }
        float spin = (System.currentTimeMillis() % 1_000_000L) / (fast ? 220f : 600f);
        for (int arm = 0; arm < 3; arm++) {
            for (float r = 1.2f; r < radius - 0.4f; r += 0.5f) {
                double ang = arm * Math.PI * 2 / 3 + r * 0.55 - spin;
                int px = (int) Math.floor(cx + Math.cos(ang) * r), py = (int) Math.floor(cy + Math.sin(ang) * r);
                g.fill(px, py, px + 1, py + 1, r < radius * 0.55f ? 0xFFC8A0FF : 0xFF8A6AE0);
            }
        }
        g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF0A0614);
    }

    @SubscribeEvent
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        int[] r = rect(event.getScreen());
        if (r == null || event.getButton() != 0) return;
        double mx = event.getMouseX(), my = event.getMouseY();
        if (over(r, mx, my)) {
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
