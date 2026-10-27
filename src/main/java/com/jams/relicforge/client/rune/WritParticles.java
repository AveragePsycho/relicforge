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
 * What drifts off a writ that's running (writ visuals, p3): a few gold motes rising off its lit cells, up close only,
 * with the writVfx setting at FULL, and fewer as the vanilla Particles setting comes down (none at Minimal).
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

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused() || ClientConfig.writVfx() != WritLook.Setting.FULL) return;
        double scale = scale();
        if (scale <= 0) return;
        Vec3 eye = mc.player.getEyePosition();
        for (ClientWrits.Shown w : ClientWrits.shown()) {
            if (!w.lang() || w.path().isEmpty() || Math.sqrt(w.anchor().distToCenterSqr(eye)) > WritLook.FULL_RANGE) continue;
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
