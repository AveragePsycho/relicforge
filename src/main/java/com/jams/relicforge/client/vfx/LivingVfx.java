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

    private static final int SPARK = 0xFFE2A0, EMBER = 0xFF8A2B, WATER = 0x9FC8E8, WATER_DEEP = 0x4A78A8,
            OAK = 0xB8945F, OAK_DARK = 0x7A5E3A, FLAME = 0xFFC060, FLAME_DEEP = 0xE8602A, BREW = 0x7FE0B0, BREW_DEEP = 0x2F7A58,
            STEAM = 0xE8ECEF;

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

    /** A curl of wood off a lathe's work, tinted oak, thrown forward. */
    public static void shaving(ClientLevel level, Vec3 at, Vec3 way) {
        if (!dense(1)) return;
        PowerCueVfx.sprite(ModParticles.ROCK, OAK, OAK_DARK, 0.05f + RANDOM.nextFloat() * 0.03f, 14 + RANDOM.nextInt(8))
                .setGravityStrength(0.8f).setMotion(way.x, way.y, way.z).spawn(level, at.x, at.y, at.z);
    }

    /** A drop of distillate falling from a spout into the receiver below. */
    public static void spoutDrip(ClientLevel level, Vec3 at) {
        if (!dense(1)) return;
        PowerCueVfx.sprite(ModParticles.DROPLET, BREW, BREW_DEEP, 0.05f, 16).setGravityStrength(1.0f)
                .setMotion(0, -0.01, 0).spawn(level, at.x, at.y, at.z);
    }

    /**
     * The lab's fires (plan 01 phase B), in the mod's own sprites instead of vanilla flames and pops: a flame and an
     * ember from a fire mouth or a bed of coals, a bubble off a brew, a breath of steam. Called from the blocks'
     * animateTick, on the client only; takes a plain Level so the blocks never name a client class.
     */
    public static void labFlame(net.minecraft.world.level.Level level, double x, double y, double z) {
        if (!(level instanceof ClientLevel cl) || !dense(1)) return;
        PowerCueVfx.sprite(ModParticles.FLAME, FLAME, FLAME_DEEP, 0.06f + RANDOM.nextFloat() * 0.03f, 8 + RANDOM.nextInt(5))
                .setMotion(0, 0.01 + RANDOM.nextDouble() * 0.01, 0).spawn(cl, x, y, z);
    }

    public static void labEmber(net.minecraft.world.level.Level level, double x, double y, double z) {
        if (!(level instanceof ClientLevel cl) || !dense(1)) return;
        PowerCueVfx.sprite(ModParticles.EMBER, SPARK, EMBER, 0.03f + RANDOM.nextFloat() * 0.02f, 14 + RANDOM.nextInt(8))
                .setMotion((RANDOM.nextDouble() - 0.5) * 0.01, 0.025 + RANDOM.nextDouble() * 0.02, (RANDOM.nextDouble() - 0.5) * 0.01).spawn(cl, x, y, z);
    }

    public static void labBubble(net.minecraft.world.level.Level level, double x, double y, double z) {
        if (!(level instanceof ClientLevel cl) || !dense(1)) return;
        PowerCueVfx.sprite(ModParticles.BUBBLE, BREW, BREW_DEEP, 0.04f + RANDOM.nextFloat() * 0.03f, 10 + RANDOM.nextInt(6))
                .setMotion(0, 0.015, 0).spawn(cl, x, y, z);
    }

    public static void labSteam(net.minecraft.world.level.Level level, double x, double y, double z) {
        if (!(level instanceof ClientLevel cl) || !dense(1)) return;
        PowerCueVfx.sprite(ModParticles.PUFF, STEAM, STEAM, 0.12f + RANDOM.nextFloat() * 0.06f, 24 + RANDOM.nextInt(10))
                .setMotion((RANDOM.nextDouble() - 0.5) * 0.005, 0.02, (RANDOM.nextDouble() - 0.5) * 0.005).spawn(cl, x, y, z);
    }
}
