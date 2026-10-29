package com.jams.relicforge.client.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.juice.JuiceItems;
import com.jams.relicforge.network.JuicePacket;
import com.jams.relicforge.registry.ModSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The juice pass, client side (rf442): what network.JuicePacket says, felt. Hit confirms (a tick at the ear, a mark at the
 * crosshair, a crunch, a crit's ting, a kill's two notes), the heaviest blows hanging for a moment, a cast kicking the view
 * and the arm, a refused press shaking the relic panel, a relic coming off cooldown, an overcharge filling, a ranked
 * pickup, a banner. The numbers are core.juice.JuiceRules'; the HUD bits are drawn by CoreHudOverlay and JuiceOverlays.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class JuiceClient {
    private JuiceClient() {}

    public static void accept(JuicePacket p) {
        switch (p.kind()) {
            case HITS -> hits(p);
            case REFUSED -> refused(p.a(), p.b());
            case CHARGE -> charge(p.a(), p.b() == 1, (int) p.x());
            case CAST -> cast(Rarity.values()[Mth.clamp(p.a(), 0, Rarity.values().length - 1)], p.x());
            case PICKUP -> pickup(Rarity.values()[Mth.clamp(p.a(), 0, Rarity.values().length - 1)]);
            case BANNER -> {
                JuiceOverlays.banner(p.title(), p.line(), p.a());
                if (p.b() >= 0 && p.b() < ModSounds.JUICE_NAMES.size()) play(ModSounds.JUICE_NAMES.get(p.b()), 1f, 0.8f);
            }
            case SOUND -> {
                if (p.a() >= 0 && p.a() < ModSounds.JUICE_NAMES.size()) play(ModSounds.JUICE_NAMES.get(p.a()), p.x(), p.y());
            }
            case PLAQUE -> JuiceOverlays.plaque(p.title(), p.line(), p.a());
            case PAIN -> PainClient.accept(p);
        }
    }

    /** A juice sound at the ear, at the player's feedback volume. */
    public static void play(String name, float pitch, float volume) {
        float v = volume * ClientConfig.feedbackVolume();
        if (v <= 0.001f || !ModSounds.JUICE.containsKey(name)) return;
        SoundEvent sound = ModSounds.juice(name);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, v));
    }

    private static long now() {
        return Util.getMillis();
    }

    // --- hits -------------------------------------------------------------------------------------------------------

    private static long lastTick;
    static long markAt = -1;
    static float markWeight;
    static boolean markKill, markCrit;

    private static void hits(JuicePacket p) {
        if (!ClientConfig.hitFeedback()) return;
        long now = now();
        int flags = p.b();
        boolean kill = (flags & JuicePacket.HIT_KILL) != 0, crit = (flags & JuicePacket.HIT_CRIT) != 0;
        boolean melee = (flags & JuicePacket.HIT_MELEE) != 0, ranged = (flags & JuicePacket.HIT_RANGED) != 0;
        float w = p.x();
        // A channel's pulses or a swarm of hits: the tick thins out rather than rattling.
        long gap = now - lastTick;
        if (gap >= 70 || kill || crit) {
            float soften = gap < 160 ? 0.5f : 1f;
            play("hit", JuiceRules.hitPitch(w) * (0.97f + 0.06f * (float) Math.random()), 0.6f * soften);
            if (JuiceRules.heavy(w)) play("hit_heavy", 1f - 0.2f * w, 0.6f * soften);
            if (crit) play("crit", 1f, 0.6f);
            if (kill) play("kill", 1f, 0.75f);
            lastTick = now;
        }
        markAt = now;
        markWeight = w;
        markKill = kill;
        markCrit = crit;

        Minecraft mc = Minecraft.getInstance();
        Entity target = mc.level == null ? null : mc.level.getEntity(p.a());
        JuiceRules.Blow blow = melee ? JuiceRules.Blow.MELEE : ranged ? JuiceRules.Blow.RANGED : JuiceRules.Blow.RELIC;
        int ms = JuiceRules.hitStopMillis(blow, w);
        if (ms > 0 && ClientConfig.hitStop() && target instanceof LivingEntity && mc.player != null
                && target.distanceToSqr(mc.player) < 10 * 10) {
            FROZEN.put(target.getId(), new Freeze(now + ms));
            if (melee) ScreenFx.shake(0.1f + 0.25f * w, 3 + (int) (4 * w));
        }
        if (kill && melee) ScreenFx.shake(0.18f, 5);
        // An artifact weapon of rank throws sparks of its colour off what it strikes.
        if (melee && target != null && mc.player != null && mc.level != null) {
            int weapon = (flags >> 8) - 1;
            Rarity r = weapon >= 0 && weapon < ArtifactKind.values().length ? JuiceItems.rarity(mc.player.getMainHandItem()) : null;
            if (r != null && r.atLeast(Rarity.UNCOMMON)) sparks(target, JuiceItems.color(r), 3 + 3 * r.ordinal() + (crit ? 6 : 0), w);
        }
    }

    private static void sparks(Entity target, int rgb, int count, float w) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 c = target.getBoundingBox().getCenter();
        Vector3f colour = new Vector3f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
        DustParticleOptions dust = new DustParticleOptions(colour, 0.7f + 0.5f * w);
        var rng = mc.level.random;
        for (int i = 0; i < count; i++) {
            double sp = 0.25 + 0.35 * w;
            mc.level.addParticle(dust, c.x + (rng.nextDouble() - 0.5) * target.getBbWidth(), c.y + (rng.nextDouble() - 0.5) * target.getBbHeight() * 0.6,
                    c.z + (rng.nextDouble() - 0.5) * target.getBbWidth(), (rng.nextDouble() - 0.5) * sp, rng.nextDouble() * sp, (rng.nextDouble() - 0.5) * sp);
        }
    }

    // --- hit-stop: the struck creature holds where the blow found it, shivering, then snaps on ------------------------

    private static final class Freeze {
        final long until;
        Vec3 at;

        Freeze(long until) {
            this.until = until;
        }
    }

    private static final Map<Integer, Freeze> FROZEN = new HashMap<>();
    private static final Set<Integer> PUSHED = new HashSet<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void freezePre(RenderLivingEvent.Pre<?, ?> event) {
        if (FROZEN.isEmpty()) return;
        LivingEntity e = event.getEntity();
        Freeze f = FROZEN.get(e.getId());
        if (f == null) return;
        long now = now();
        if (now > f.until) {
            FROZEN.remove(e.getId());
            return;
        }
        Vec3 here = e.getPosition(event.getPartialTick());
        if (f.at == null) f.at = here;
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        double shiver = 0.035 * ((now / 16) % 2 == 0 ? 1 : -1);
        ps.translate(f.at.x - here.x + shiver, f.at.y - here.y, f.at.z - here.z - shiver * 0.5);
        PUSHED.add(e.getId());
    }

    @SubscribeEvent
    public static void freezePost(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().getId())) event.getPoseStack().popPose();
    }

    // --- casts: the view kicks up and eases back, the arm recoils ---------------------------------------------------

    private static long kickAt = -1;
    private static float kickDeg, fovPunch;
    private static final long KICK_MS = 260;

    private static void cast(Rarity rarity, float intensity) {
        double scale = ClientConfig.screenEffects();
        if (scale <= 0) return;
        kickAt = now();
        kickDeg = (float) (JuiceRules.castKick(rarity, intensity) * Math.min(1.5, scale));
        fovPunch = (float) (JuiceRules.castFovPunch(rarity, intensity) * Math.min(1.5, scale));
    }

    /** 0..1: snaps up in the first 40 ms, eases back over the rest. */
    private static float kick(long now) {
        if (kickAt < 0) return 0;
        long t = now - kickAt;
        if (t > KICK_MS) return 0;
        if (t < 40) return t / 40f;
        float u = (t - 40) / (float) (KICK_MS - 40);
        return (1 - u) * (1 - u);
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        float k = kick(now());
        if (k <= 0) return;
        event.setPitch(event.getPitch() - kickDeg * k);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        float k = kick(now());
        if (k <= 0 || fovPunch <= 0) return;
        event.setFOV(event.getFOV() * (1 + fovPunch * k));
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        float k = kick(now());
        if (k <= 0) return;
        PoseStack ps = event.getPoseStack();
        float d = Math.min(1, kickDeg / 3f) * k;
        ps.translate(0, 0.03 * d, 0.14 * d);
        ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(9 * d));
    }

    // --- refused presses --------------------------------------------------------------------------------------------

    private static long refusedAt = -1, lastThunk = -1;
    private static int refusedWhy;

    private static void refused(int seat, int why) {
        long now = now();
        refusedAt = now;
        refusedWhy = why;
        if (now - lastThunk >= JuiceRules.REFUSE_GAP_MS) {
            play("refuse", why == JuiceRules.Refusal.COOLDOWN.ordinal() ? 1.1f : 0.9f, 0.6f);
            lastThunk = now;
        }
    }

    /** How far the relic panel is jolted sideways now (a refused press shakes it), in GUI pixels. */
    public static int panelJolt(long now) {
        long t = now - refusedAt;
        if (refusedAt < 0 || t > 260) return 0;
        float a = 3 * (1 - t / 260f);
        return Math.round(a * Mth.sin(t / 260f * 6 * Mth.PI));
    }

    /** How strongly bar {@code bar} (0 Mana, 1 Stamina) flashes red now for a press it couldn't pay for, 0..1. */
    public static float barRefused(int bar, long now) {
        long t = now - refusedAt;
        int want = bar == 0 ? JuiceRules.Refusal.MANA.ordinal() : JuiceRules.Refusal.STAMINA.ordinal();
        if (refusedAt < 0 || refusedWhy != want || t > 450) return 0;
        return 1 - t / 450f;
    }

    /** How strongly the picked slot flashes for a press refused while it cools, 0..1. */
    public static float slotRefused(long now) {
        long t = now - refusedAt;
        if (refusedAt < 0 || refusedWhy != JuiceRules.Refusal.COOLDOWN.ordinal() || t > 300) return 0;
        return 1 - t / 300f;
    }

    // --- cooldowns coming back ----------------------------------------------------------------------------------

    private static final int[] LONGEST = new int[com.jams.relicforge.spatial.SpatialCore.SEATS];
    private static final long[] READY_AT = new long[com.jams.relicforge.spatial.SpatialCore.SEATS];

    /** ClientCoreState saw seat {@code seat}'s cooldown go from {@code was} to {@code now} (ticks). */
    public static void cooldown(int seat, int was, int now) {
        if (seat < 0 || seat >= LONGEST.length) return;
        if (now > was) LONGEST[seat] = now; // a fresh cooldown: remember how long it was
        if (was > 0 && now == 0) {
            boolean pings = JuiceRules.pingsReady(LONGEST[seat]);
            LONGEST[seat] = 0;
            if (!pings || ClientCoreState.stack(seat).isEmpty()) return;
            READY_AT[seat] = now();
            boolean picked = seat == ClientCoreState.selected;
            var g = ClientCoreState.genome(seat);
            float pitch = 1f + 0.06f * (g == null ? 0 : g.rarity().ordinal());
            play("ready", pitch, picked ? 0.55f : 0.3f);
        }
    }

    /** How strongly seat {@code seat}'s slot glows for having just come back, 0..1. */
    public static float readyGlow(int seat, long now) {
        if (seat < 0 || seat >= READY_AT.length || READY_AT[seat] == 0) return 0;
        long t = now - READY_AT[seat];
        return t < 0 || t > 500 ? 0 : 1 - t / 500f;
    }

    // --- overcharge -------------------------------------------------------------------------------------------------

    private static int chargeSeat = -1, chargeFull = 20, chargeBeats;
    private static long chargeAt;
    private static boolean chargePinged;

    private static void charge(int seat, boolean on, int fullTicks) {
        if (on) {
            chargeSeat = seat;
            chargeAt = now();
            chargeFull = Math.max(1, fullTicks);
            chargeBeats = 0;
            chargePinged = false;
        } else if (seat == chargeSeat || seat < 0) {
            chargeSeat = -1;
        }
    }

    /** How full seat {@code seat}'s overcharge is, 0..1, or -1 when it isn't charging. */
    public static float chargeFill(int seat, long now) {
        if (seat != chargeSeat || chargeSeat < 0) return -1;
        return Math.min(1, (now - chargeAt) / (chargeFull * 50f));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!FROZEN.isEmpty()) {
            long t = now();
            FROZEN.values().removeIf(f -> t > f.until + 1000); // struck creatures that went out of sight
        }
        drawn();
        if (chargeSeat < 0) return;
        float f = chargeFill(chargeSeat, now());
        if (f >= 1) {
            if (!chargePinged) {
                chargePinged = true;
                play("charge_full", 1f, 0.6f);
                var g = ClientCoreState.genome(chargeSeat);
                ScreenFx.flash(g == null ? 0xFFE7A0 : JuiceItems.color(g.rarity()), 0.18f, 8);
            }
            return;
        }
        // A beat every few ticks, quickening and climbing as it fills.
        int every = f < 0.5f ? 4 : f < 0.8f ? 3 : 2;
        if (chargeBeats++ % every == 0) play("charge_tick", 0.8f + 0.9f * f, 0.25f + 0.2f * f);
        // Held past full and then some, the server lets it go by itself; a dropped release packet shouldn't leave it lit.
        if (now() - chargeAt > chargeFull * 50L + 4000) chargeSeat = -1;
    }

    // --- bows: an artifact bow at full draw ---------------------------------------------------------------------------

    private static void drawn() {
        var p = Minecraft.getInstance().player;
        if (p == null || !p.isUsingItem() || !(p.getUseItem().getItem() instanceof com.jams.relicforge.artifact.ArtifactBowItem)) return;
        if (p.getTicksUsingItem() == 20) { // vanilla's full draw
            Rarity r = JuiceItems.rarity(p.getUseItem());
            play("draw_ready", 1f + 0.05f * (r == null ? 0 : r.ordinal()), 0.45f);
        }
    }

    // --- pickups ----------------------------------------------------------------------------------------------------

    private static void pickup(Rarity r) {
        String s = JuiceRules.pickupSound(r);
        if (s != null) play(s, 1f, 0.5f + 0.1f * r.ordinal());
        if (r.atLeast(Rarity.FABLED)) ScreenFx.flash(JuiceItems.color(r), 0.22f, 12);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        FROZEN.clear();
        PUSHED.clear();
        chargeSeat = -1;
        kickAt = refusedAt = markAt = -1;
        java.util.Arrays.fill(LONGEST, 0);
        java.util.Arrays.fill(READY_AT, 0);
        JuiceOverlays.clear();
    }
}
