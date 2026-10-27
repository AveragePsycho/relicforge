package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.rune.works.WritLook;
import com.jams.relicforge.core.rune.works.WritScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What drifts off a writ that's running (writ visuals, p3, p6, p9): a few gold motes rising off its lit cells, its dialect's
 * stuff where its bead runs, sparks off white-hot cells; up close only, with the writVfx setting at FULL, and fewer as the
 * vanilla Particles setting comes down (none at Minimal). And what the nearest writs' beads sound like (writSound).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class WritParticles {
    private WritParticles() {}

    private static final Random RANDOM = new Random();
    /** Chance a tick that a running writ lets off a mote (at the Particles setting's All). */
    static final double MOTES = 0.14;

    /** How much of a writ's particles the vanilla Particles setting leaves: all, under half, none. */
    static double scale() {
        return switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 1;
            case DECREASED -> 0.4;
            case MINIMAL -> 0;
        };
    }

    /** Writs heard at once (the nearest), and how far off one is still heard. */
    static final int HEARD = 2;
    static final double HEARING = 10;
    /** Where the bead clock was last tick, to hear the beats it has passed since. */
    private static double lastTime = Double.NaN;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) {
            lastTime = Double.NaN;
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        double time = (level.getGameTime() + 1) / 20.0;
        sounds(level, eye, lastTime, time);
        lastTime = time;
        if (ClientConfig.writVfx() != WritLook.Setting.FULL) return;
        double scale = scale();
        if (scale <= 0) return;
        for (ClientWrits.Shown w : ClientWrits.shown()) {
            if (!w.lang() || Math.sqrt(w.anchor().distToCenterSqr(eye)) > WritLook.FULL_RANGE) continue;
            heat(level, w, scale);
            if (w.path().isEmpty()) continue;
            dialect(level, w, time, scale);
            if (RANDOM.nextDouble() >= MOTES * scale) continue;
            List<WritScene.Cell> lit = new ArrayList<>();
            for (WritScene.Cell c : w.cells()) if (c.lit()) lit.add(c);
            if (lit.isEmpty()) continue;
            WritScene.Cell c = lit.get(RANDOM.nextInt(lit.size()));
            double[] m = c.centre();
            Vec3 out = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
            Vec3 at = ClientInscriptions.at(face(w), m[0] + (RANDOM.nextDouble() - 0.5) * c.span(), m[1] + (RANDOM.nextDouble() - 0.5) * c.span(),
                    0.08 + RANDOM.nextDouble() * 0.3);
            mote(level, at, out.scale(0.002 + RANDOM.nextDouble() * 0.004).add(0, 0.006 + RANDOM.nextDouble() * 0.006, 0), w.colour());
        }
    }

    /** The beats each of the nearest writs' beads passed since last tick, as sounds at the bead (WritLook.sounds). */
    private static void sounds(ClientLevel level, Vec3 eye, double from, double to) {
        float volume = ClientConfig.writSound();
        if (volume <= 0 || Double.isNaN(from)) return;
        List<ClientWrits.Shown> near = new ArrayList<>();
        for (ClientWrits.Shown w : ClientWrits.shown()) {
            if (w.lang() && w.path().size() >= 2 && w.anchor().distToCenterSqr(eye) < HEARING * HEARING) near.add(w);
        }
        near.sort(java.util.Comparator.comparingDouble(w -> w.anchor().distToCenterSqr(eye)));
        for (int i = 0; i < Math.min(HEARD, near.size()); i++) {
            ClientWrits.Shown w = near.get(i);
            List<String> heard = WritLook.sounds(w.path(), from, to);
            if (heard.isEmpty()) continue;
            double[] at = WritLook.bead(w.path(), to);
            if (at == null) at = new double[] {w.path().get(0).u(), w.path().get(0).v(), 0, 0};
            Vec3 p = ClientInscriptions.at(face(w), at[0], at[1], 0.1);
            for (String name : heard) {
                // Ticks quiet and rising a little along the run; what the writ does louder.
                boolean tick = name.equals("writ_tick");
                float vol = volume * (tick ? 0.12f : 0.35f), pitch = tick ? 0.9f + 0.015f * (float) Math.min(20, at[2]) : 0.95f + RANDOM.nextFloat() * 0.1f;
                level.playLocalSound(p.x, p.y, p.z, com.jams.relicforge.registry.ModSounds.juice(name), net.minecraft.sounds.SoundSource.BLOCKS, vol, pitch, false);
            }
        }
    }

    /** What a writ's dialect lets off where its bead runs (p6): fire's embers, water's drops, lightning's sparks... */
    private static void dialect(ClientLevel level, ClientWrits.Shown w, double time, double scale) {
        if (w.dialect() == null || RANDOM.nextDouble() >= 0.5 * scale) return;
        double[] at = WritLook.bead(w.path(), time);
        if (at == null) return;
        com.jams.relicforge.client.vfx.ElementLook look = com.jams.relicforge.client.vfx.ElementLook.of(w.dialect());
        int c = WritLook.dialectColour(w.dialect(), w.colour());
        Vec3 out = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
        Vec3 p = ClientInscriptions.at(face(w), at[0], at[1], 0.06);
        float fall = look.debrisGravity();
        Vec3 motion = out.scale(0.01 + RANDOM.nextDouble() * 0.02).add((RANDOM.nextDouble() - 0.5) * 0.02, -fall * 0.02, (RANDOM.nextDouble() - 0.5) * 0.02);
        WorldParticleBuilder b = WorldParticleBuilder.create(look.debris())
                .setColorData(ColorParticleData.create(r(light(c)), g(light(c)), bl(light(c)), r(c), g(c), bl(c)).build())
                .setScaleData(GenericParticleData.create(0.08f, 0.05f, 0f).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 0f).build())
                .setLifetime(14 + RANDOM.nextInt(10))
                .setGravityStrength(fall)
                .setMotion(motion.x, motion.y, motion.z)
                .enableNoClip();
        if (!look.debrisGlows() && look.debris().getId().getNamespace().equals(RelicForge.MODID)) {
            b.setRenderType(team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType.TRANSPARENT);
        }
        b.spawn(level, p.x, p.y, p.z);
    }

    /** Sparks spitting off white-hot cells (p9). */
    private static void heat(ClientLevel level, ClientWrits.Shown w, double scale) {
        for (WritScene.Cell c : w.cells()) {
            if (c.mark() != com.jams.relicforge.core.rune.works.Writs.HOT || RANDOM.nextDouble() >= 0.2 * scale) continue;
            double[] m = c.centre();
            Vec3 out = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
            Vec3 p = ClientInscriptions.at(face(w), m[0] + (RANDOM.nextDouble() - 0.5) * c.span() * 0.6, m[1] + (RANDOM.nextDouble() - 0.5) * c.span() * 0.6, 0.04);
            Vec3 v = out.scale(0.04 + RANDOM.nextDouble() * 0.05).add((RANDOM.nextDouble() - 0.5) * 0.06, 0.03 + RANDOM.nextDouble() * 0.04, (RANDOM.nextDouble() - 0.5) * 0.06);
            WorldParticleBuilder.create(LodestoneParticleRegistry.SPARK_PARTICLE,
                            new team.lodestar.lodestone.systems.particle.world.behaviors.components.SparkBehaviorComponent(GenericParticleData.create(0.12f, 0f).build()))
                    .setColorData(ColorParticleData.create(1f, 0.95f, 0.8f, 1f, 0.35f, 0.1f).build())
                    .setScaleData(GenericParticleData.create(0.04f, 0f).build())
                    .setTransparencyData(GenericParticleData.create(1f, 0f).build())
                    .setLifetime(8 + RANDOM.nextInt(8))
                    .setGravityStrength(0.6f)
                    .setMotion(v.x, v.y, v.z)
                    .enableNoClip()
                    .spawn(level, p.x, p.y, p.z);
        }
    }

    /** A writ's cells newly white-hot crack aloud, once each (p9). */
    static void heated(ClientLevel level, ClientWrits.Shown was, ClientWrits.Shown now) {
        if (!now.lang() || ClientConfig.writSound() <= 0) return;
        java.util.Set<Long> hot = new java.util.HashSet<>();
        if (was != null) for (WritScene.Cell c : was.cells()) if (c.mark() == com.jams.relicforge.core.rune.works.Writs.HOT) hot.add(com.jams.relicforge.core.rune.works.WritGrid.key(c.col(), c.row()));
        for (WritScene.Cell c : now.cells()) {
            if (c.mark() != com.jams.relicforge.core.rune.works.Writs.HOT || hot.contains(com.jams.relicforge.core.rune.works.WritGrid.key(c.col(), c.row()))) continue;
            double[] m = c.centre();
            Vec3 p = ClientInscriptions.at(face(now), m[0], m[1], 0.05);
            level.playLocalSound(p.x, p.y, p.z, com.jams.relicforge.registry.ModSounds.juice("writ_crack"), net.minecraft.sounds.SoundSource.BLOCKS,
                    0.5f * ClientConfig.writSound(), 0.9f + RANDOM.nextFloat() * 0.2f, false);
            return;
        }
    }

    private static int light(int c) {
        return com.jams.relicforge.core.rune.works.GlyphArt.lighten(c, 0.5);
    }

    private static float r(int c) {
        return ((c >> 16) & 255) / 255f;
    }

    private static float g(int c) {
        return ((c >> 8) & 255) / 255f;
    }

    private static float bl(int c) {
        return (c & 255) / 255f;
    }

    /** A soft mote of light, gold fading to {@code colour}. */
    static void mote(ClientLevel level, Vec3 at, Vec3 motion, int colour) {
        float[] gold = {1f, 0.86f, 0.52f}, to = {((colour >> 16) & 255) / 255f, ((colour >> 8) & 255) / 255f, (colour & 255) / 255f};
        WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                .setColorData(ColorParticleData.create(gold[0], gold[1], gold[2], to[0], to[1], to[2]).setEasing(Easing.SINE_IN_OUT).build())
                .setScaleData(GenericParticleData.create(0.04f, 0.07f + RANDOM.nextFloat() * 0.03f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(0f, 0.75f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setLifetime(40 + RANDOM.nextInt(30))
                .setMotion(motion.x, motion.y, motion.z)
                .enableNoClip()
                .spawn(level, at.x, at.y, at.z);
    }

    static ClientInscriptions.Face face(ClientWrits.Shown w) {
        return new ClientInscriptions.Face(w.anchor(), w.side(), List.of(), 0, 0, false, 0, false, (byte) 0, 0);
    }
}
