package com.jams.relicforge.client.archivist.fight;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.fight.CrackShape;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.fight.Arms;
import com.jams.relicforge.archivist.fight.FightPacket;
import com.jams.relicforge.client.vfx.ScreenFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Act 1 on the client: what the server says the Archivist is doing to the dish ({@link FightPacket}). The sky's part of
 * the finale draws the tear and the far body from {@link #tear()} and its arms from {@link #reaches()}; this draws the
 * ground being lifted away ({@link LiftedGround}), shakes the screen on each blow, and, so a reach is never invisible,
 * lets a thin fall of light down where each arm comes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FightClient {
    private FightClient() {}

    /**
     * An arm reaching into the dish: {@code kind} one of {@link Arms#TAKE}, {@link Arms#PUT_BACK}, {@link Arms#DROP},
     * {@link Arms#CRACK}; it lowers from {@code start} (game time) for {@code lower} ticks, acts, then draws back.
     */
    public record Reach(int id, int kind, double x, double z, int groundY, long start, int lower, boolean blighted, int size) {
        /** 0 to 1 while it comes down, 1 to 2 while it draws back up afterwards, over 2 once it's gone. */
        public float phase(long now, float partial) {
            float t = now - start + partial;
            if (t < lower) return Math.max(0, t / lower);
            return 1 + Math.min(1.01f, (t - lower) / 360f);
        }
    }

    private static List<Reach> reaches = List.of();

    /** rf439: a crack in the wall, as the server laid it out; {@code split} once its arm has struck. */
    public record Crack(int id, CrackShape shape, boolean split) {}

    private static List<Crack> cracks = List.of();

    /** Every crack in the wall (they stay after the fight, until the Godbox). */
    public static List<Crack> cracks() {
        return cracks;
    }
    private static float tear;
    private static int strikes;

    public static List<Reach> reaches() {
        return reaches;
    }

    /** How torn the dome is, 0 to 1 (cracked, bowed, burst at 0.35, wider with every later blow). */
    public static float tear() {
        return tear;
    }

    /** How many times it has struck the dome. */
    public static int strikes() {
        return strikes;
    }

    /** The cores of ground lifting away now. */
    public static List<LiftedGround.Lift> taken() {
        return LiftedGround.lifts();
    }

    public static void receive(FightPacket m) {
        switch (m.kind()) {
            case FightPacket.ARMS -> {
                tear = m.f();
                List<Reach> out = new ArrayList<>();
                int[] v = m.ints();
                for (int i = 0; i + 7 < v.length && i / 8 < m.longs().length; i += 8) {
                    out.add(new Reach(v[i], v[i + 1], v[i + 2] + 0.5, v[i + 3] + 0.5, v[i + 4], m.longs()[i / 8], v[i + 5], v[i + 6] != 0, v[i + 7]));
                }
                reaches = List.copyOf(out);
            }
            case FightPacket.CAPTURE -> LiftedGround.capture(m.ints(), m.time());
            case FightPacket.STRIKE -> strike(m);
            case FightPacket.CRACKS -> {
                List<Crack> out = new ArrayList<>();
                int[] v = m.ints();
                for (int i = 0; i + 5 < v.length; i += 6) out.add(new Crack(v[i], new CrackShape(v[i + 1], v[i + 2], v[i + 3], v[i + 4]), v[i + 5] != 0));
                cracks = List.copyOf(out);
            }
            default -> {}
        }
    }

    private static void strike(FightPacket m) {
        strikes = m.ints().length > 0 ? m.ints()[0] : strikes + 1;
        tear = m.f();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean burst = strikes == com.jams.relicforge.core.archivist.fight.Pace.STRIKES;
        ScreenFx.shake(burst ? 1.1f : 0.6f, burst ? 60 : 30);
        mc.player.playSound(ArchivistSounds.BURST, 2, 0.2f);
        mc.player.playSound(SoundEvents.WARDEN_SONIC_BOOM, burst ? 2 : 1, 0.3f);
        if (burst) mc.player.playSound(SoundEvents.GLASS_BREAK, 2, 0.4f);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || reaches.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        long now = level.getGameTime();
        RandomSource rng = level.getRandom();
        Vec3 eye = mc.player.getEyePosition();
        for (Reach r : reaches) {
            float ph = r.phase(now, 0);
            if (ph >= 2 || Math.hypot(r.x - eye.x, r.z - eye.z) > 400) continue;
            // a fall of light from the sky down to where it will touch, the tip lowering as it comes
            double top = 380, tip = ph < 1 ? top - (top - r.groundY) * ph : r.groundY + (top - r.groundY) * (ph - 1);
            for (int i = 0; i < 6; i++) {
                double y = tip + rng.nextDouble() * (top - tip);
                double a = rng.nextDouble() * Math.PI * 2, rad = r.size * 0.5 * rng.nextDouble();
                level.addParticle(r.blighted ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD,
                        r.x + Math.cos(a) * rad, y, r.z + Math.sin(a) * rad, 0, -0.05, 0);
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        reaches = List.of();
        LiftedGround.clear();
    }
}
