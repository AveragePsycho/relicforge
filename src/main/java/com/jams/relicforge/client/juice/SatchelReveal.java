package com.jams.relicforge.client.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.RevealRules;
import com.jams.relicforge.juice.JuiceItems;
import com.jams.relicforge.network.SatchelRevealPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.research.ResearchSatchelItem;
import com.jams.relicforge.research.ResearchSlipItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Opening a Research Satchel, felt (rf481). Held, the satchel shakes harder in the hand as the seal gives; then the seal
 * breaks in its grade's colour and what was inside is dealt across the upper screen as cards, plain things first and the
 * best last. Each card is framed in its rank's colour and sized by it; a Rare or better waits a beat (a drumroll of ticks)
 * before it flips over, a Fabled lands with a flash, a ring and its drop sting and keeps a slow fan of rays behind it. The
 * name of the card that just landed sits under the row, so the last one read is the best find. Nothing goes to chat.
 * The pacing is core.research.RevealRules'.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SatchelReveal {
    private SatchelReveal() {}

    private record Card(ItemStack stack, int rank, int colour, int at) {}

    private static final List<Card> CARDS = new ArrayList<>();
    private static int gradeColour, played, total;
    private static long startAt = -1;
    private static int drumBeat;

    public static void accept(SatchelRevealPacket p) {
        Grade g = Grade.values()[Mth.clamp(p.grade(), 0, Grade.values().length - 1)];
        gradeColour = g.colour & 0xFFFFFF;
        List<Integer> ranks = new ArrayList<>();
        for (ItemStack s : p.items()) {
            Rarity r = JuiceItems.rarity(s);
            ranks.add(r == null ? RevealRules.UNRANKED : r.ordinal());
        }
        List<Integer> order = RevealRules.order(ranks), dealt = new ArrayList<>();
        for (int i : order) dealt.add(ranks.get(i));
        CARDS.clear();
        for (int n = 0; n < order.size(); n++) {
            ItemStack s = p.items().get(order.get(n));
            int rank = dealt.get(n);
            int colour = rank >= 0 ? JuiceItems.color(Rarity.values()[rank])
                    : s.getItem() instanceof ResearchSlipItem ? gradeColour : 0x9A8A70;
            CARDS.add(new Card(s, rank, colour, RevealRules.dealAt(dealt, n)));
        }
        total = RevealRules.totalMs(dealt);
        played = 0;
        drumBeat = 0;
        startAt = Util.getMillis();
        JuiceClient.play("seal_break", 1.15f - 0.08f * g.ordinal(), 0.8f);
        if (g.atLeast(Grade.BREAKTHROUGH)) ScreenFx.flash(gradeColour, 0.12f, 6);
    }

    private static boolean live() {
        return startAt >= 0 && Util.getMillis() - startAt <= total;
    }

    // --- sounds: each card as it lands, a drumroll before the good ones --------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || startAt < 0) return;
        long t = Util.getMillis() - startAt;
        if (t > total) {
            startAt = -1;
            CARDS.clear();
            return;
        }
        while (played < CARDS.size() && t >= CARDS.get(played).at) land(CARDS.get(played), played++);
        if (played < CARDS.size()) {
            Card next = CARDS.get(played);
            int gap = RevealRules.gapBefore(next.rank);
            long waited = t - (next.at - gap);
            if (RevealRules.drumroll(next.rank) && waited > 120 && drumBeat++ % 2 == 0) {
                float f = Mth.clamp(waited / (float) gap, 0, 1);
                JuiceClient.play("charge_tick", 0.7f + 0.7f * f, 0.2f + 0.2f * f);
            }
        }
    }

    private static void land(Card c, int n) {
        drumBeat = 0;
        JuiceClient.play("card_deal", 0.9f + 0.035f * n + (c.rank >= 0 ? 0.04f * c.rank : 0), 0.55f);
        if (c.rank < 0) return;
        Rarity r = Rarity.values()[c.rank];
        String pick = JuiceRules.pickupSound(r);
        if (pick != null) JuiceClient.play(pick, 1f, 0.45f + 0.1f * c.rank);
        if (RevealRules.bigMoment(c.rank)) {
            String land = JuiceRules.landSound(r);
            if (land != null) JuiceClient.play(land, 1f, 0.8f);
            ScreenFx.flash(c.colour, 0.2f, 10);
            ScreenFx.shake(0.12f, 5);
        }
    }

    // --- the cards ---------------------------------------------------------------------------------------------------

    private static final int CARD_W = 26, CARD_H = 34, GAP = 5;

    static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (!live() || mc.options.hideGui) return;
        long t = Util.getMillis() - startAt;
        float fade = t > total - RevealRules.FADE_MS ? Mth.clamp((total - t) / (float) RevealRules.FADE_MS, 0, 1) : 1;
        float cx = width / 2f, cy = height * 0.34f;

        seal(g, t, cx, cy);

        // Lay the row out at full size, squeezed together if it won't fit the screen.
        int n = CARDS.size();
        float[] w = new float[n];
        float row = 0;
        for (int i = 0; i < n; i++) {
            w[i] = CARD_W * RevealRules.cardScale(CARDS.get(i).rank);
            row += w[i] + (i > 0 ? GAP : 0);
        }
        float squeeze = Math.min(1, (width - 32) / Math.max(1, row));
        float x = cx - row * squeeze / 2;
        Card caption = null;
        for (int i = 0; i < n; i++) {
            Card c = CARDS.get(i);
            float slot = x + w[i] * squeeze / 2;
            x += (w[i] + GAP) * squeeze;
            long since = t - c.at;
            if (since < 0) {
                // The next good card's slot pulses empty while the drumroll runs.
                if (i == played && RevealRules.drumroll(c.rank)) waiting(g, slot, cy, w[i] * squeeze, c, t);
                continue;
            }
            card(g, mc.font, c, since, slot, cy, squeeze, fade, t);
            caption = c;
        }
        if (caption != null) caption(g, mc.font, caption, cx, cy + CARD_H * 0.9f + 14, fade);
    }

    /** The seal breaking: the satchel swells and goes, a ring of its grade's colour spreads, scraps of paper fly. */
    private static void seal(GuiGraphics g, long t, float cx, float cy) {
        if (t > RevealRules.FIRST_MS + 200) return;
        float u = t / (float) (RevealRules.FIRST_MS + 200);
        float a = 1 - u;
        ring(g, cx, cy, 10 + 70 * easeOut(u), 3, gradeColour, a);
        PoseStack ps = g.pose();
        long seed = startAt;
        for (int i = 0; i < 14; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float ang = (float) (((seed >>> 33) % 360) * Math.PI / 180), sp = 30 + ((seed >>> 20) & 31);
            float px = cx + Mth.cos(ang) * sp * easeOut(u), py = cy + Mth.sin(ang) * sp * easeOut(u) + 24 * u * u;
            ps.pushPose();
            ps.translate(px, py, 0);
            ps.mulPose(Axis.ZP.rotationDegrees(ang * 57 + 400 * u));
            g.fill(-2, -1, 2, 2, argb(a, i % 3 == 0 ? gradeColour : 0xE8DCC0));
            ps.popPose();
        }
        if (t < RevealRules.FIRST_MS) {
            float s = 2.4f + 1.2f * u;
            ps.pushPose();
            ps.translate(cx, cy, 50);
            ps.scale(s, s, 1);
            ItemStack satchel = new ItemStack(ModItems.RESEARCH_SATCHEL.get());
            if (a > 0.35f) g.renderItem(satchel, -8, -8);
            ps.popPose();
        }
    }

    private static void waiting(GuiGraphics g, float x, float cy, float w, Card c, long t) {
        float h = w * CARD_H / CARD_W;
        float pulse = 0.35f + 0.25f * Mth.sin(t / 90f);
        outline(g, x - w / 2, cy - h / 2, x + w / 2, cy + h / 2, argb(pulse, c.colour));
    }

    private static void card(GuiGraphics g, Font font, Card c, long since, float slot, float cy, float squeeze, float fade, long t) {
        PoseStack ps = g.pose();
        float deal = Mth.clamp(since / 260f, 0, 1), e = easeOut(deal);
        float scale = RevealRules.cardScale(c.rank) * squeeze;
        // Flies out of the satchel to its slot, turning over on the way; lands a touch big and settles.
        float px = Mth.lerp(e, slotFrom(slot), slot), py = Mth.lerp(e, cy + 6, cy);
        float pop = since < 260 ? 1 : since < 400 ? 1 + 0.12f * (1 - (since - 260) / 140f) : 1;
        float turn = Mth.cos(e * Mth.PI); // 1 back .. -1 face
        boolean face = turn < 0;
        float sx = Math.max(0.06f, Math.abs(turn)) * scale * pop, sy = scale * pop;
        // Fading out, the cards sink and shrink back towards where they came from.
        if (fade < 1) {
            py += (1 - fade) * 10;
            sx *= 0.6f + 0.4f * fade;
            sy *= 0.6f + 0.4f * fade;
        }

        if (face && c.rank >= RevealRules.RARE) glow(g, px, py, scale, c, since, t, fade);

        ps.pushPose();
        ps.translate(px, py, 100);
        ps.scale(sx, sy, 1);
        float hw = CARD_W / 2f, hh = CARD_H / 2f;
        if (!face) {
            // The back: the satchel's leather, its seal in the grade's colour.
            g.fill((int) -hw, (int) -hh, (int) hw, (int) hh, argb(fade, 0x4A3220));
            outline(g, -hw, -hh, hw, hh, argb(fade, 0x2A1C10));
            g.fill(-4, -4, 4, 4, argb(fade, gradeColour));
            g.fill(-3, -3, 3, 3, argb(fade, darker(gradeColour)));
        } else {
            g.fill((int) -hw, (int) -hh, (int) hw, (int) hh, argb(0.88f * fade, 0x15100B));
            outline(g, -hw, -hh, hw, hh, argb(fade, c.colour));
            outline(g, -hw + 2, -hh + 2, hw - 2, hh - 2, argb(0.35f * fade, c.colour));
            g.fill((int) -hw + 2, (int) -hh + 2, (int) hw - 2, (int) -hh + 4, argb(fade, c.colour)); // the rank band
            if (fade > 0.45f) {
                ps.pushPose();
                ps.translate(0, 1, 10);
                ps.scale(1.25f, 1.25f, 1);
                g.renderItem(c.stack, -8, -8);
                ps.popPose();
                if (c.stack.getCount() > 1) {
                    String count = String.valueOf(c.stack.getCount());
                    ps.pushPose();
                    ps.translate(0, 0, 200);
                    g.drawString(font, count, (int) hw - 2 - font.width(count), (int) hh - 10, argb(fade, 0xFFFFFF), true);
                    ps.popPose();
                }
            }
        }
        ps.popPose();
    }

    private static float slotFrom(float slot) {
        return Mth.lerp(0.75f, slot, Minecraft.getInstance().getWindow().getGuiScaledWidth() / 2f);
    }

    /** Behind a Rare or better: a soft glow of its colour; Fabled and up, a slow fan of rays and a ring as it lands. */
    private static void glow(GuiGraphics g, float x, float y, float scale, Card c, long since, long t, float fade) {
        float pulse = 0.5f + 0.2f * Mth.sin(t / 220f);
        float hw = CARD_W * scale / 2 + 3, hh = CARD_H * scale / 2 + 3;
        for (int i = 3; i >= 1; i--) {
            float a = fade * pulse * 0.16f / i;
            g.fill((int) (x - hw - 2 * i), (int) (y - hh - 2 * i), (int) (x + hw + 2 * i), (int) (y + hh + 2 * i), argb(a, c.colour));
        }
        if (!RevealRules.bigMoment(c.rank)) return;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.mulPose(Axis.ZP.rotationDegrees(t / 40f));
        int rays = c.rank >= RevealRules.MYTHIC ? 12 : 8;
        float len = CARD_H * scale * 1.1f;
        for (int i = 0; i < rays; i++) {
            ps.pushPose();
            ps.mulPose(Axis.ZP.rotationDegrees(360f / rays * i));
            g.fill(-1, (int) (hh * 0.5f), 2, (int) len, argb(fade * 0.22f, c.colour));
            ps.popPose();
        }
        ps.popPose();
        if (since < 600) {
            float u = since / 600f;
            ring(g, x, y, hh + 40 * easeOut(u), 2, c.colour, (1 - u) * fade);
        }
    }

    private static void caption(GuiGraphics g, Font font, Card c, float cx, float y, float fade) {
        Component name = c.stack.getCount() > 1
                ? Component.literal(c.stack.getCount() + " × ").append(c.stack.getHoverName()) : c.stack.getHoverName();
        int w = font.width(name);
        int a = Mth.clamp((int) (fade * 255), 4, 255) << 24;
        g.fill((int) cx - w / 2 - 6, (int) y - 3, (int) cx + w / 2 + 6, (int) y + 11, argb(0.5f * fade, 0x0A0806));
        g.drawString(font, name, (int) cx - w / 2, (int) y, a | c.colour, true);
    }

    // --- drawing bits ------------------------------------------------------------------------------------------------

    private static void ring(GuiGraphics g, float cx, float cy, float r, int thick, int rgb, float a) {
        if (a <= 0.02f) return;
        int segs = 48;
        PoseStack ps = g.pose();
        for (int i = 0; i < segs; i++) {
            ps.pushPose();
            ps.translate(cx, cy, 0);
            ps.mulPose(Axis.ZP.rotationDegrees(360f / segs * i));
            float chord = (float) (2 * Math.PI * r / segs) + 1;
            g.fill((int) (-chord / 2), (int) r, (int) Math.ceil(chord / 2), (int) r + thick, argb(a, rgb));
            ps.popPose();
        }
    }

    private static void outline(GuiGraphics g, float x0, float y0, float x1, float y1, int argb) {
        int a = (int) x0, b = (int) y0, c = (int) x1, d = (int) y1;
        g.fill(a, b, c, b + 1, argb);
        g.fill(a, d - 1, c, d, argb);
        g.fill(a, b + 1, a + 1, d - 1, argb);
        g.fill(c - 1, b + 1, c, d - 1, argb);
    }

    private static int argb(float a, int rgb) {
        return (Mth.clamp((int) (a * 255), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static int darker(int rgb) {
        return ((rgb >> 1) & 0x7F7F7F);
    }

    private static float easeOut(float u) {
        float v = 1 - Mth.clamp(u, 0, 1);
        return 1 - v * v * v;
    }

    // --- the satchel in the hand, pulled at ------------------------------------------------------------------------

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        var p = Minecraft.getInstance().player;
        if (p == null || !p.isUsingItem() || !(event.getItemStack().getItem() instanceof ResearchSatchelItem)
                || p.getUsedItemHand() != event.getHand()) return;
        ItemStack s = p.getUseItem();
        int total = s.getUseDuration();
        float f = Mth.clamp((p.getTicksUsingItem() + event.getPartialTick()) / Math.max(1, total), 0, 1);
        float jit = 0.012f + 0.03f * f * f;
        long now = Util.getMillis();
        PoseStack ps = event.getPoseStack();
        float side = event.getHand() == InteractionHand.MAIN_HAND ? 1 : -1;
        ps.translate(jit * Mth.sin(now / 23f) - 0.08f * f * side, 0.05f * f + jit * Mth.cos(now / 31f), -0.06f * f);
        ps.mulPose(Axis.ZP.rotationDegrees(6 * f * Mth.sin(now / 41f) * side));
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        startAt = -1;
        CARDS.clear();
    }
}
