package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.infected.BloomInfection;
import com.jams.relicforge.core.infected.BloomThreads;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The Bloom's tells in your own view (mockup approved by Jams 2026-12-16; layout in core.infected.BloomThreads): threads
 * creeping in from the screen's edges and over your first-person hand, by your level, pushed further in when you cough.
 * Exposed shows only for a moment after a cough. No bar and no words (tells only).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BloomTells {
    private BloomTells() {}

    private static final int CREAM = 0xE8DCC0, NODE = 0xB0967A, CAP = 0x96482E, CAP_DARK = 0x683020;
    /** Ticks a cough's push lasts. */
    private static final int COUGH_TICKS = 40;

    private static long coughAt = Long.MIN_VALUE / 2;
    private static List<BloomThreads.Px> screen = List.of();
    private static BloomInfection.Level screenLevel = BloomInfection.Level.CLEAR;
    private static int screenW, screenH;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.VIGNETTE.id(), "bloom_tells", BloomTells::render);
    }

    private static BloomInfection.Level level(Player p) {
        return p == null ? BloomInfection.Level.CLEAR : ClientBloom.level(p.getId());
    }

    /** 0 at rest, rising fast to 1 just after a cough, back to 0 over {@link #COUGH_TICKS}. */
    static float cough(Player p, float partial) {
        double since = p.level().getGameTime() + partial - coughAt;
        if (since < 0 || since > COUGH_TICKS) return 0;
        return since < 4 ? (float) (since / 4) : (float) (1 - (since - 4) / (COUGH_TICKS - 4));
    }

    // Jams 2026-12-16: one fill per thread pixel (thousands a frame, each a draw) took 120 fps to 27 at Rooting. The
    // threads are now painted into one screen-sized image, repainted only when the reach or the sway step changes
    // (about twice a second at rest), and drawn with a single blit.
    private static DynamicTexture screenTex;
    private static ResourceLocation screenLoc;
    private static long screenKey = Long.MIN_VALUE;

    private static void render(ForgeGui gui, GuiGraphics g, float partial, int w, int h) {
        Minecraft mc = gui.getMinecraft();
        Player p = mc.player;
        if (p == null || p.isSpectator() || w <= 0 || h <= 0) return;
        BloomInfection.Level lvl = level(p);
        if (lvl == BloomInfection.Level.CLEAR) return;
        float c = cough(p, partial);
        float reach = lvl == BloomInfection.Level.EXPOSED ? c : 1 + (BloomThreads.COUGH_REACH - 1) * c;
        if (reach <= 0.01f) return;
        if (lvl != screenLevel || w != screenW || h != screenH) {
            screen = BloomThreads.screen(lvl, w, h, p.getUUID().getLeastSignificantBits());
            screenLevel = lvl;
            screenW = w;
            screenH = h;
            screenKey = Long.MIN_VALUE;
            if (screenTex != null) {
                screenTex.close();
                screenTex = null;
            }
        }
        if (screenTex == null) {
            screenTex = new DynamicTexture(w, h, true);
            screenLoc = mc.getTextureManager().register("relicforge_bloom_tells", screenTex);
        }
        int reachStep = Math.round(reach * 20);
        long swayStep = p.level().getGameTime() / 10;
        long key = (long) lvl.ordinal() << 56 | (long) reachStep << 40 | (swayStep & 0xFFFFFFFFFFL);
        if (key != screenKey) {
            paint(screenTex.getPixels(), w, h, lvl, reachStep / 20f, swayStep * 10 * 0.05);
            screenTex.upload();
            screenKey = key;
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(screenLoc, 0, 0, 0, 0, w, h, w, h);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    private static void paint(NativeImage img, int w, int h, BloomInfection.Level lvl, float reach, double time) {
        if (img == null) return;
        img.fillRect(0, 0, w, h, 0);
        if (lvl != BloomInfection.Level.EXPOSED) vignette(img, w, h, lvl == BloomInfection.Level.ROOTING ? 80 : 40);
        for (BloomThreads.Px px : screen) {
            int a = BloomThreads.alpha(px, reach);
            if (a <= 8) continue;
            int sway = (int) Math.round(Math.sin(time + px.thread() * 1.7) * 0.7 * Math.min(1, px.t() * 2));
            int x = px.x() + sway * px.nx(), y = px.y() + sway * px.ny();
            if (x < 0 || y < 0 || x >= w || y >= h) continue;
            over(img, x, y, a, px.node() ? NODE : CREAM);
        }
        if (lvl == BloomInfection.Level.ROOTING) {
            for (int[] cap : BloomThreads.caps(w, h)) {
                int x = cap[0], y = cap[1];
                rect(img, w, h, x + 1, y + 1, x + 6, y + 2, 0xE6, CAP);
                rect(img, w, h, x, y + 2, x + 7, y + 4, 0xE6, CAP);
                rect(img, w, h, x, y + 4, x + 7, y + 5, 0xE6, CAP_DARK);
                rect(img, w, h, x + 1, y + 5, x + 6, y + 6, 0xC8, CREAM);
            }
        }
    }

    /** A faint earthy darkening in stepped bands round the screen's rim. */
    private static void vignette(NativeImage img, int w, int h, int max) {
        int steps = 8, bw = Math.max(1, w / 50), bh = Math.max(1, h / 50);
        for (int i = steps - 1; i >= 0; i--) {
            int a = max * (steps - i) / steps / 3;
            rect(img, w, h, 0, 0, (i + 1) * bw, h, a, 0x282218);
            rect(img, w, h, w - (i + 1) * bw, 0, w, h, a, 0x282218);
            rect(img, w, h, 0, 0, w, (i + 1) * bh, a, 0x282218);
            rect(img, w, h, 0, h - (i + 1) * bh, w, h, a, 0x282218);
        }
    }

    private static void rect(NativeImage img, int w, int h, int x0, int y0, int x1, int y1, int a, int rgb) {
        for (int y = Math.max(0, y0); y < Math.min(h, y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(w, x1); x++) over(img, x, y, a, rgb);
    }

    /** Lays a colour over what's painted, keeping the stronger alpha (bands overlap; the edge ends up darkest). */
    private static void over(NativeImage img, int x, int y, int a, int rgb) {
        int old = img.getPixelRGBA(x, y);
        if ((old >>> 24) >= a) return;
        img.setPixelRGBA(x, y, abgr(a, rgb));
    }

    // --- the hand ------------------------------------------------------------------------------------------

    private static DynamicTexture handTex;
    private static ResourceLocation handLoc;
    private static BloomInfection.Level handLevel = BloomInfection.Level.CLEAR;

    /** A skin-sized texture with only the sleeve layers painted: threads from the hand up, Rooting's wrist brackets. */
    private static ResourceLocation hand(Player p, BloomInfection.Level lvl) {
        if (handTex == null) {
            handTex = new DynamicTexture(64, 64, true);
            handLoc = Minecraft.getInstance().getTextureManager().register("relicforge_bloom_hand", handTex);
        }
        if (lvl != handLevel) {
            NativeImage img = handTex.getPixels();
            if (img == null) return handLoc;
            img.fillRect(0, 0, 64, 64, 0);
            long seed = p.getUUID().getMostSignificantBits();
            paintArm(img, 40, 36, lvl, seed);         // right sleeve layer, sides of the arm
            paintArm(img, 48, 52, lvl, seed + 1);     // left sleeve layer
            handTex.upload();
            handLevel = lvl;
        }
        return handLoc;
    }

    private static void paintArm(NativeImage img, int u, int v, BloomInfection.Level lvl, long seed) {
        int w = 16, h = 12;
        for (BloomThreads.Px px : BloomThreads.hand(lvl, w, h, seed)) {
            int a = BloomThreads.alpha(px, 1);
            if (px.t() > 1 || a <= 8) continue;
            img.setPixelRGBA(u + px.x(), v + px.y(), abgr(Math.max(a, 150), px.node() ? NODE : CREAM));
        }
        if (lvl == BloomInfection.Level.ROOTING) {
            for (int bx : new int[]{1, 9}) {            // two little brackets at the wrist, front and inner side
                int by = h - 4;
                for (int i = 0; i < 4; i++) img.setPixelRGBA(u + bx + i, v + by, abgr(255, CAP));
                for (int i = -1; i < 5; i++) if (bx + i >= 0 && bx + i < w) img.setPixelRGBA(u + bx + i, v + by + 1, abgr(255, CAP_DARK));
                for (int i = 0; i < 4; i++) img.setPixelRGBA(u + bx + i, v + by + 2, abgr(255, CREAM));
            }
        }
    }

    private static int abgr(int a, int rgb) {
        return (a << 24) | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF);
    }

    /** Game-bus events: the cough heard on yourself, and the hand drawn after it. */
    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void sound(PlaySoundEvent event) {
            var s = event.getSound();
            Player p = Minecraft.getInstance().player;
            if (s == null || p == null || !RelicForge.id("bloom.cough").equals(s.getLocation())) return;
            if (p.distanceToSqr(s.getX(), s.getY(), s.getZ()) < 4) coughAt = p.level().getGameTime();
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void arm(RenderArmEvent event) {
            AbstractClientPlayer p = event.getPlayer();
            BloomInfection.Level lvl = level(p);
            if (lvl == BloomInfection.Level.CLEAR) return;
            if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer r)) return;
            PlayerModel<AbstractClientPlayer> m = r.getModel();
            m.attackTime = 0;
            m.crouching = false;
            m.swimAmount = 0;
            m.setupAnim(p, 0, 0, 0, 0, 0);
            ModelPart sleeve = event.getArm() == HumanoidArm.RIGHT ? m.rightSleeve : m.leftSleeve;
            boolean was = sleeve.visible;
            sleeve.visible = true;
            sleeve.xRot = 0;
            var pose = event.getPoseStack();
            pose.pushPose();
            pose.scale(1.01f, 1.01f, 1.01f);   // a hair proud of the skin's own sleeve layer
            sleeve.render(pose, event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(hand(p, lvl))),
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            pose.popPose();
            sleeve.visible = was;
        }
    }
}
