package com.jams.relicforge.client.vfx;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;

/**
 * Plan 01 (living blocks): what moving workshop parts throw off, in the mod's own sprites: embers off a grinding wheel's
 * rim, a drop off a water wheel's top paddle. Counts follow the density setting.
 */
public final class LivingVfx {
    private LivingVfx() {}

    private static final int SPARK = 0xFFE2A0, EMBER = 0xFF8A2B, WATER = 0x9FC8E8, WATER_DEEP = 0x4A78A8;

    /** True this often, scaled by the density setting (so half density throws half as many). */
    private static boolean dense(double chance) {
        return RANDOM.nextDouble() < chance * Math.min(1.5, ClientConfig.vfxDensity());
    }

    /** One ember thrown off a wheel's rim at {@code at}, flying along {@code way} (blocks a tick). */
    public static void rimSpark(ClientLevel level, Vec3 at, Vec3 way) {
        if (!dense(1)) return;
        PowerCueVfx.sprite(ModParticles.EMBER, SPARK, EMBER, 0.05f + RANDOM.nextFloat() * 0.03f, 7 + RANDOM.nextInt(6))
                .setGravityStrength(0.9f)
                .setMotion(way.x + (RANDOM.nextDouble() - 0.5) * 0.04, way.y + (RANDOM.nextDouble() - 0.5) * 0.03, way.z + (RANDOM.nextDouble() - 0.5) * 0.04)
                .spawn(level, at.x, at.y, at.z);
    }

    /** A drop of water falling off a wheel's paddle. */
    public static void drip(ClientLevel level, Vec3 at) {
        if (!dense(1)) return;
        PowerCueVfx.sprite(ModParticles.DROPLET, WATER, WATER_DEEP, 0.08f, 22).setGravityStrength(1.2f)
                .setMotion(0, -0.02, 0).spawn(level, at.x, at.y, at.z);
    }
}
