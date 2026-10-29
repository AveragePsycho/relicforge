package com.jams.relicforge.client.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.juice.PainRules;
import com.jams.relicforge.network.JuicePacket;
import com.jams.relicforge.registry.ModDamageTypes;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Pain, client side (2026-10-29): being hurt by relic damage, felt our way instead of vanilla's. Vanilla's hurt tilt and red
 * flash run off a creature's hurtTime; for relic damage (and health you paid) it is put back to 0 before anything draws, so
 * neither shows. In their place, for you: an edge glow on the side the hit came from in its element's colour, a camera kick
 * sized by the health it took (from a budget, so stacked beams can't rattle the view), a steady all-round glow while damage
 * keeps ticking, and a heartbeat with the health plaque pulsing when you pay health. For onlookers a creature struck by
 * relics flashes red, and you hear your own hurt sound, at most once every half second. The numbers are
 * core.juice.PainRules'; juice.Pain sends what this plays.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PainClient {
    private PainClient() {}

    /** Client ticks since joining: everything here is timed by it. */
    private static long ticks;
    /** Until when your own hurt tilt is put away: a relic hit or a spend just landed. */
    private static long quietUntil = -1;
    /** Until when a drop in your health is a spend (whatever hurt you last). */
    private static long spendUntil = -1;
    private static long lastOwnSound = -1, lastHeartbeat = -1, plaqueAt = -100;

    /** Edge glows (0 ahead/top, 1 right, 2 behind/bottom, 3 left): strength, colour, when they started. */
    private static final float[] EDGE = new float[4];
    private static final int[] EDGE_COLOUR = new int[4];
    private static final long[] EDGE_AT = new long[4];
    /** The steady glow of damage that keeps ticking, and when its last tick landed. */
    private static float sustain;
    private static int sustainColour = 0xB3122E;
    private static long sustainAt = -1000;

    private static final PainRules.Budget BUDGET = new PainRules.Budget();
    /** When each onlooked creature last flashed for relic damage, by entity id. */
    private static final Int2LongOpenHashMap FLASHED = new Int2LongOpenHashMap();

    public static void accept(JuicePacket p) {
        PainRules.Kind kind = PainRules.Kind.of(p.b());
        double share = Math.max(0, p.x());
        float feel = (float) ClientConfig.painFeedback();
        quietUntil = ticks + 6;
        if (kind == PainRules.Kind.SPEND) {
            spendUntil = ticks + 6;
            plaqueAt = ticks;
            if (feel > 0 && PainRules.mayRepeat(lastHeartbeat, ticks)) {
                lastHeartbeat = ticks;
                Minecraft.getInstance().getSoundManager()
                        .play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 1.15f, PainRules.heartbeat(share) * feel));
            }
            return;
        }
        if (feel <= 0) return;
        LocalPlayer me = Minecraft.getInstance().player;
        if (kind == PainRules.Kind.TICK) {
            sustain = Math.min(PainRules.SUSTAIN_MAX, Math.max(sustainNow(), 0) + PainRules.sustain(share) * 0.5f);
            sustainColour = p.a();
            sustainAt = ticks;
            return;
        }
        float glow = PainRules.glow(kind, share);
        int edge = me == null ? -1 : PainRules.edge(p.y(), me.getYRot());
        for (int i = 0; i < 4; i++) {
            if (edge >= 0 && i != edge) continue;
            float g = edge >= 0 ? glow : glow * 0.6f;
            if (g >= edgeNow(i, 0)) {
                EDGE[i] = g;
                EDGE_COLOUR[i] = p.a();
                EDGE_AT[i] = ticks;
            }
        }
        float kick = BUDGET.take(PainRules.kick(kind, share), ticks);
        if (kick > 0) ScreenFx.shake(kick * feel, PainRules.kickTicks(share));
    }

    /** How strongly the health plaque pulses now (0..1), after a spend. */
    public static float plaque(float partial) {
        float t = (ticks + partial - plaqueAt) / PainRules.PLAQUE_TICKS;
        if (t < 0 || t >= 1 || ClientConfig.painFeedback() <= 0) return 0;
        return (1 - t) * (1 - t);
    }

    // --- putting vanilla's hurt look away -------------------------------------------------------------------------------

    private static boolean relic(DamageSource source) {
        return source != null && source.is(ModDamageTypes.VARIANT);
    }

    /** Before every tick and every frame, so a fresh relic hurt is never drawn. */
    private static void quiet() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        LocalPlayer me = mc.player;
        if (me != null && me.hurtTime > 0 && ticks <= quietUntil) {
            DamageSource last = me.getLastDamageSource();
            if (ticks <= spendUntil || last == null || relic(last)) me.hurtTime = 0;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == me || !(e instanceof LivingEntity le) || le.hurtTime <= 0 || le.hurtTime != le.hurtDuration) continue;
            if (!relic(le.getLastDamageSource())) continue;
            long last = FLASHED.getOrDefault(le.getId(), -1L);
            if (last == ticks) continue; // the flash let through this tick, seen again by a frame
            if (PainRules.mayRepeat(last, ticks)) FLASHED.put(le.getId(), ticks);
            else le.hurtTime = 0;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            quiet();
            return;
        }
        ticks++;
        if (FLASHED.size() > 512) FLASHED.clear();
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) quiet();
    }

    /** Your own hurt sound plays at most once every half second while relics hurt you. */
    @SubscribeEvent
    public static void sound(PlaySoundEvent event) {
        if (event.getSound() == null || ticks > quietUntil || !event.getName().startsWith("entity.player.hurt")) return;
        if (PainRules.mayRepeat(lastOwnSound, ticks)) lastOwnSound = ticks;
        else event.setSound(null);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ticks = 0;
        quietUntil = spendUntil = lastOwnSound = lastHeartbeat = -1;
        plaqueAt = sustainAt = -1000;
        sustain = 0;
        java.util.Arrays.fill(EDGE, 0);
        FLASHED.clear();
    }

    // --- the glow ------------------------------------------------------------------------------------------------------

    private static float edgeNow(int i, float partial) {
        float t = (ticks + partial - EDGE_AT[i]) / PainRules.GLOW_TICKS;
        if (EDGE[i] <= 0 || t < 0 || t >= 1) return 0;
        return EDGE[i] * (1 - t) * (1 - t);
    }

    private static float sustainNow() {
        float since = ticks - sustainAt;
        if (since <= PainRules.SUSTAIN_HOLD) return sustain;
        float t = (since - PainRules.SUSTAIN_HOLD) / PainRules.SUSTAIN_HOLD;
        return t >= 1 ? 0 : sustain * (1 - t);
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Overlay {
        private Overlay() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("pain_edges", PainClient::render);
        }
    }

    /** Bands of falling strength along each lit edge: blocky steps, in keeping with the rest of the mod's look. */
    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        float feel = (float) ClientConfig.painFeedback();
        if (feel <= 0 || Minecraft.getInstance().options.hideGui) return;
        float steady = sustainNow() * feel;
        for (int i = 0; i < 4; i++) {
            float a = edgeNow(i, partialTick) * feel;
            int colour = EDGE_COLOUR[i];
            if (steady > a) {
                a = steady;
                colour = sustainColour;
            }
            if (a > 0.01f) edge(g, i, Math.min(1, a), colour, width, height);
        }
    }

    private static final int STEPS = 8;

    private static void edge(GuiGraphics g, int side, float a, int colour, int width, int height) {
        int depth = Math.max(STEPS, (int) (Math.min(width, height) * (0.06f + 0.12f * a)));
        int step = Math.max(1, depth / STEPS);
        for (int s = 0; s < STEPS; s++) {
            float k = 1 - s / (float) STEPS;
            int alpha = (int) (a * k * k * 200);
            if (alpha <= 0) break;
            int argb = (alpha << 24) | (colour & 0xFFFFFF);
            int o = s * step, p = o + step;
            switch (side) {
                case 0 -> g.fill(0, o, width, p, argb);
                case 2 -> g.fill(0, height - p, width, height - o, argb);
                case 3 -> g.fill(o, 0, p, height, argb);
                default -> g.fill(width - p, 0, width - o, height, argb);
            }
        }
    }
}
