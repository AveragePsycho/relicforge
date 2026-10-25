package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.annex.Haul;
import com.jams.relicforge.client.HudCorners;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The haul in the Annex (part 5, step 2): a plaque at the top left while you're there (top right when a narrow window
 * has put the relic panel there), counting what you carry that isn't yours until you get out, and a line on each haul
 * item's tooltip.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HaulHud {
    private HaulHud() {}

    private static final ResourceLocation ANNEX = RelicForge.id("annex");
    private static final int BLUE = 0x2E9BFF;
    /** The region's Attention, as the server last sent it (step 3). */
    private static float attention;

    public static void attention(float value) {
        attention = value;
    }

    /** P4: the key's risks (KeyRisk bits) and its main site (a SiteKind ordinal, -1 none, and its yard), from AnnexPacket. */
    private static int risks, mainKind = -1, mainX, mainZ;
    /** When the risks were first seen this visit: their descriptions show for a while, then only their names. */
    private static long riskSeen = -1;
    private static int seenFor = Integer.MIN_VALUE;
    private static final long RISK_DETAIL_MS = 20_000;

    public static void key(int riskBits, int kind, int x, int z) {
        int stamp = riskBits * 31 + kind;
        if (riskSeen < 0 || stamp != seenFor) {
            riskSeen = net.minecraft.Util.getMillis();
            seenFor = stamp;
        }
        risks = riskBits;
        mainKind = kind;
        mainX = x;
        mainZ = z;
    }

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "annex_haul", HaulHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || mc.options.renderDebug) return;
        if (!mc.level.dimension().location().equals(ANNEX)) {
            riskSeen = -1; // a new visit shows the descriptions again
            return;
        }
        Component line = Component.translatable("annex.relicforge.haul_hud", Haul.count(mc.player.getInventory()));
        Component hint = Component.translatable("annex.relicforge.haul_hud_hint");
        int w = Math.max(mc.font.width(line), Math.round(mc.font.width(hint) * 0.75f));
        // Top left; but when a narrow window has put the relic panel there, top right under the Ledger tracker.
        int x, y;
        if (HudCorners.panelInCorner(mc, width, height)) {
            int ledger = LedgerHud.height();
            x = width - w - 40;
            y = HudCorners.rightTop(mc) + (ledger > 0 ? ledger + 4 : 0);
        } else {
            x = 6;
            y = HudCorners.leftTop();
        }
        ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, 23, BLUE);
        g.drawString(mc.font, line, x, y, ForgeFrame.INK, true);
        g.pose().pushPose();
        g.pose().translate(x, y + 10, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(mc.font, hint, 0, 0, ForgeFrame.MUTED, true);
        g.pose().popPose();
        ring(g, mc, x + w + 22, y + 7);
        keyLines(g, mc, x, y + 23);
    }

    /**
     * P4: under the plaque, the key's main site with an arrow that turns as you do and its distance, then the risks in red
     * (each with what it does for the first twenty seconds of a visit, then just their names). Was chat at arrival, which
     * scrolled away and that a late joiner never saw.
     */
    private static void keyLines(GuiGraphics g, Minecraft mc, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        int ly = 0;
        com.jams.relicforge.core.blight.annex.AnnexPlan.SiteKind[] kinds = com.jams.relicforge.core.blight.annex.AnnexPlan.SiteKind.values();
        if (mainKind >= 0 && mainKind < kinds.length && mc.player != null) {
            double dx = mainX + 0.5 - mc.player.getX(), dz = mainZ + 0.5 - mc.player.getZ();
            int dist = (int) Math.hypot(dx, dz);
            // The bearing to the site against where you face: 0 straight ahead, counted clockwise in eighths.
            double bearing = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot();
            int k = Math.floorMod((int) Math.round(bearing / 45.0), 8);
            String arrow = String.valueOf("\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196".charAt(k));
            Component site = Component.translatable(kinds[mainKind].key()).withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(dist < 12 ? "  \u25CF" : "  " + arrow + " " + dist).withStyle(ChatFormatting.WHITE));
            g.drawString(mc.font, site, 0, ly, ForgeFrame.INK, true);
            ly += 11;
        }
        boolean detail = riskSeen >= 0 && net.minecraft.Util.getMillis() - riskSeen < RISK_DETAIL_MS;
        for (com.jams.relicforge.core.blight.annex.KeyRisk r : com.jams.relicforge.core.blight.annex.KeyRisk.values()) {
            if (!com.jams.relicforge.core.blight.annex.KeyRisk.has(risks, r)) continue;
            net.minecraft.network.chat.MutableComponent line = Component.translatable("annex.relicforge.risk." + r.key()).withStyle(ChatFormatting.RED);
            if (detail) line.append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable("annex.relicforge.risk." + r.key() + ".desc").withStyle(ChatFormatting.GRAY));
            g.drawString(mc.font, line, 0, ly, ForgeFrame.INK, true);
            ly += 10;
        }
        g.pose().popPose();
    }

    /**
     * Attention as a ring of 40 cells that fill clockwise from the top, the stage marks (25, 50, 75) brighter, and the
     * number inside. It turns from the Annex's blue to red as it climbs.
     */
    private static void ring(GuiGraphics g, Minecraft mc, int cx, int cy) {
        int cells = 40;
        float lit = attention / 100f * cells;
        int colour = attention >= 75 ? 0xFF4A3A : attention >= 50 ? 0xFF9A3A : attention >= 25 ? 0xFFE04A : BLUE;
        for (int i = 0; i < cells; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / cells;
            int px = cx + (int) Math.round(Math.cos(a) * 11), py = cy + (int) Math.round(Math.sin(a) * 11);
            boolean mark = i % 10 == 0 && i > 0;
            int c = i < lit ? 0xFF000000 | colour : mark ? 0xFF8A8A9A : 0xFF3A3A44;
            g.fill(px - 1, py - 1, px + 1, py + 1, c);
        }
        String n = String.valueOf((int) attention);
        g.drawString(mc.font, n, cx - mc.font.width(n) / 2, cy - 4, 0xFF000000 | colour, true);
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class Tips {
        private Tips() {}

        @SubscribeEvent
        public static void onTooltip(ItemTooltipEvent event) {
            if (Haul.is(event.getItemStack())) event.getToolTip().add(1, Component.translatable("annex.relicforge.haul_tip").withStyle(ChatFormatting.AQUA));
        }
    }
}
