package com.jams.relicforge.client.gun;

import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.SparkBehaviorComponent;

/**
 * A Lockwork shot drawn with Lodestone: a hot star at the muzzle that's gone in two frames, a cone of sparks thrown
 * forward, a breath of smoke, a brass case kicked out the side, a tracer that runs the length of the shot in a couple of
 * ticks, and a strike where it lands (sparks, a dust puff, chips of the block it hit). Heavy pieces throw more of
 * everything; muffled ones keep the flash small and the smoke low.
 */
final class GunFx {
    private GunFx() {}

    private static final RandomSource R = RandomSource.create();
    /** Hot core of every flash: white-yellow fading to orange. */
    private static final int FLASH_HOT = 0xFFF4C8, FLASH_EDGE = 0xFF8A2A;

    static void muzzleFlash(ClientLevel level, Vec3 at, Vec3 dir, int tint, boolean heavy, boolean compact, boolean muffled, boolean self) {
        float big = heavy ? 1.5f : compact ? 0.75f : 1f;
        if (muffled) big *= 0.35f;
        int edge = ColorMath.mix(FLASH_EDGE, tint, 0.35f);
        // the star: a bright core that's gone almost at once
        WorldParticleBuilder.create(LodestoneParticleRegistry.STAR_PARTICLE)
                .setColorData(color(FLASH_HOT, edge))
                .setScaleData(GenericParticleData.create(0.55f * big, 0f).setEasing(Easing.EXPO_OUT).build())
                .setTransparencyData(GenericParticleData.create(1f, 0f).setEasing(Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(R).build())
                .setLifetime(3)
                .enableNoClip()
                .spawn(level, at.x, at.y, at.z);
        // a lick of flame thrown forward along the bore
        for (int i = 0; i < (muffled ? 1 : 3); i++) {
            double k = 0.08 + i * 0.12 * big;
            WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                    .setColorData(color(FLASH_HOT, edge))
                    .setScaleData(GenericParticleData.create((0.35f - i * 0.08f) * big, 0f).setEasing(Easing.QUAD_OUT).build())
                    .setTransparencyData(GenericParticleData.create(0.9f, 0f).setEasing(Easing.QUAD_IN).build())
                    .setLifetime(2 + i)
                    .enableNoClip()
                    .setMotion(dir.x * 0.05, dir.y * 0.05, dir.z * 0.05)
                    .spawn(level, at.x + dir.x * k, at.y + dir.y * k, at.z + dir.z * k);
        }
        // sparks in a forward cone
        int sparks = muffled ? 2 : heavy ? 9 : 5;
        for (int i = 0; i < sparks; i++) {
            Vec3 v = jitter(dir, 0.35).scale(0.25 + R.nextDouble() * 0.35);
            spark(edge, FLASH_EDGE, 0.06f, 0.3f + R.nextFloat() * 0.3f, 3 + R.nextInt(3))
                    .setMotion(v.x, v.y, v.z)
                    .spawn(level, at.x, at.y, at.z);
        }
        // smoke that hangs in front and drifts up
        for (int i = 0; i < (heavy ? 4 : 2); i++) {
            double k = R.nextDouble() * 0.4;
            smoke(0xB8B2A8, (heavy ? 0.45f : 0.3f) * (muffled ? 1.3f : 1f), muffled ? 0.25f : 0.4f, 18 + R.nextInt(14))
                    .setMotion(dir.x * 0.03 + (R.nextDouble() - 0.5) * 0.01, 0.012 + R.nextDouble() * 0.01, dir.z * 0.03 + (R.nextDouble() - 0.5) * 0.01)
                    .spawn(level, at.x + dir.x * k, at.y + dir.y * k, at.z + dir.z * k);
        }
        if (self) ScreenFx.shake(heavy ? 0.22f : compact ? 0.07f : 0.12f, heavy ? 6 : 4);
    }

    /** A spent case flipped out of the action, to the shooter's right and up, tumbling as it falls. */
    static void casing(ClientLevel level, Vec3 at, Vec3 dir, Vec3 right) {
        Vec3 v = right.scale(0.12 + R.nextDouble() * 0.05).add(0, 0.14 + R.nextDouble() * 0.05, 0).add(dir.scale(-0.03));
        level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)), at.x, at.y, at.z, v.x, v.y, v.z);
    }

    /**
     * The round's flight: one long streak that crosses from muzzle to end in about two ticks, plus a short glow head, so a
     * shot reads as a line you see go out rather than a row of dots hanging in the air.
     */
    static void tracer(ClientLevel level, Vec3 from, Vec3 to, int tint, boolean heavy, boolean beam) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 0.5) return;
        Vec3 dir = d.scale(1 / len);
        int hot = ColorMath.mix(0xFFF0C0, tint, 0.4f);
        if (beam) {
            int n = (int) Math.min(48, Math.ceil(len / 0.5));
            for (int i = 0; i < n; i++) {
                Vec3 p = from.add(d.scale(i / (double) n));
                WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                        .setColorData(color(hot, tint))
                        .setScaleData(GenericParticleData.create(heavy ? 0.22f : 0.15f, 0f).setEasing(Easing.QUAD_IN).build())
                        .setTransparencyData(GenericParticleData.create(0.8f, 0f).build())
                        .setLifetime(6)
                        .enableNoClip()
                        .spawn(level, p.x, p.y, p.z);
            }
            return;
        }
        double speed = Math.max(6, len / 2.2);
        int life = (int) Math.max(1, Math.ceil(len / speed));
        // start a little out so the streak doesn't cover the muzzle flash
        Vec3 s = from.add(dir.scale(0.6));
        spark(hot, tint, heavy ? 0.09f : 0.06f, (float) Math.min(4.5, speed * 0.6), life)
                .setMotion(dir.x * speed, dir.y * speed, dir.z * speed)
                .spawn(level, s.x, s.y, s.z);
        // a fainter, longer wake that lingers a moment after
        int n = (int) Math.min(10, len / 3);
        for (int i = 1; i <= n; i++) {
            Vec3 p = from.add(d.scale(i / (double) (n + 1)));
            spark(tint, tint, 0.025f, 1.2f, 4 + R.nextInt(3))
                    .setTransparencyData(GenericParticleData.create(0.35f, 0f).setEasing(Easing.QUAD_IN).build())
                    .setMotion(dir.x * 0.3, dir.y * 0.3, dir.z * 0.3)
                    .spawn(level, p.x, p.y, p.z);
        }
    }

    /** Where a round stopped: sparks back off the face, chips of the block, and a puff of its dust. */
    static void impact(ClientLevel level, Vec3 from, Vec3 end, int tint, boolean heavy) {
        Vec3 d = end.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        BlockPos pos = BlockPos.containing(end.add(dir.scale(0.08)));
        BlockState state = level.getBlockState(pos);
        boolean block = !state.isAir();
        Vec3 back = dir.scale(-1);
        int sparks = heavy ? 7 : 4;
        for (int i = 0; i < sparks; i++) {
            Vec3 v = jitter(back, 0.9).scale(0.12 + R.nextDouble() * 0.2);
            spark(0xFFE8A0, ColorMath.mix(0xFF7A20, tint, 0.3f), 0.04f, 0.25f, 3 + R.nextInt(4))
                    .setMotion(v.x, v.y, v.z)
                    .spawn(level, end.x, end.y, end.z);
        }
        WorldParticleBuilder.create(LodestoneParticleRegistry.STAR_PARTICLE)
                .setColorData(color(0xFFF0C0, 0xFF9A40))
                .setScaleData(GenericParticleData.create(heavy ? 0.4f : 0.25f, 0f).setEasing(Easing.EXPO_OUT).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 0f).build())
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(R).build())
                .setLifetime(2)
                .enableNoClip()
                .spawn(level, end.x, end.y, end.z);
        if (block) {
            BlockParticleOption chips = new BlockParticleOption(ParticleTypes.BLOCK, state);
            for (int i = 0; i < (heavy ? 8 : 5); i++) {
                Vec3 v = jitter(back, 0.8).scale(0.08 + R.nextDouble() * 0.15);
                level.addParticle(chips, end.x, end.y, end.z, v.x, v.y + 0.05, v.z);
            }
            int dust = state.getMapColor(level, pos).col;
            smoke(dust == 0 ? 0x9A948A : ColorMath.mix(dust, 0xB0A898, 0.4f), heavy ? 0.4f : 0.28f, 0.55f, 16 + R.nextInt(10))
                    .setMotion(back.x * 0.03, 0.01, back.z * 0.03)
                    .spawn(level, end.x + back.x * 0.1, end.y + back.y * 0.1, end.z + back.z * 0.1);
        } else {
            level.addParticle(ParticleTypes.CRIT, end.x, end.y, end.z, back.x * 0.2, 0.1, back.z * 0.2);
        }
    }

    /** A puff after a jam or a crack: grey smoke rolling off the action. */
    static void puff(ClientLevel level, Vec3 at, int count, float size) {
        for (int i = 0; i < count; i++)
            smoke(0x8A847C, size, 0.5f, 22 + R.nextInt(12))
                    .setMotion((R.nextDouble() - 0.5) * 0.02, 0.02 + R.nextDouble() * 0.015, (R.nextDouble() - 0.5) * 0.02)
                    .spawn(level, at.x, at.y, at.z);
    }

    // --- builders ---------------------------------------------------------------------------------------

    private static WorldParticleBuilder spark(int from, int to, float width, float length, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.SPARK_PARTICLE,
                        new SparkBehaviorComponent(GenericParticleData.create(length, length * 0.3f).setEasing(Easing.QUAD_OUT).build()))
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(width, 0f).setEasing(Easing.QUAD_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 0f).setEasing(Easing.QUAD_IN).build())
                .setLifetime(life)
                .enableNoClip();
    }

    private static WorldParticleBuilder smoke(int colour, float size, float alpha, int life) {
        return WorldParticleBuilder.create(com.jams.relicforge.registry.ModParticles.PUFF)
                .setColorData(color(colour, ColorMath.mix(colour, 0x000000, 0.3f)))
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setScaleData(GenericParticleData.create(size * 0.5f, size * 1.8f).setEasing(Easing.SINE_OUT).build())
                .setTransparencyData(GenericParticleData.create(alpha, 0f).setEasing(Easing.QUAD_OUT).build())
                .setSpinData(SpinParticleData.create((R.nextFloat() - 0.5f) * 0.1f).randomSpinOffset(R).build())
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life);
    }

    private static ColorParticleData color(int from, int to) {
        return ColorParticleData.create(ColorMath.red(from), ColorMath.green(from), ColorMath.blue(from),
                ColorMath.red(to), ColorMath.green(to), ColorMath.blue(to)).setEasing(Easing.SINE_IN_OUT).build();
    }

    private static Vec3 jitter(Vec3 dir, double spread) {
        return dir.add((R.nextDouble() - 0.5) * spread, (R.nextDouble() - 0.5) * spread, (R.nextDouble() - 0.5) * spread).normalize();
    }
}
