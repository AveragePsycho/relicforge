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
import org.joml.Vector3f;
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
 * A Lockwork shot, stylized (Jams 2026-12-10, mockups in assemblies/mockups/fx): a blocky cross star at the muzzle that's
 * gone in a blink ({@link GunShapes}), a breath of smoke, a brass case kicked out the side, a streak tracer that runs the
 * length of the shot in a couple of ticks, and a square strike flat on what it hit with a cross of sparks, chips of the
 * block and a dust puff. Heavy pieces throw more of everything; a flash hider splits the flash, a suppressor hides it.
 */
final class GunFx {
    private GunFx() {}

    private static final RandomSource R = RandomSource.create();
    /** Hot core of every flash: white-yellow fading to orange. */
    private static final int FLASH_HOT = 0xFFF4C8, FLASH_MID = 0xFFD25A, FLASH_EDGE = 0xFF8A2A;

    /**
     * The cross star (Jams's pick, 2026-12-10): a forward spike, a flat cross of four arms and a hot core, bright for a
     * moment and gone, small enough not to blind. Every shot rolls its own cross angle, arm lengths, spike and a few
     * thrown sparks so a burst never repeats (Jams: "enough deviance ... that it feels satisfying and not cheap"). A
     * flash hider splits it into four short slivers out of its slots; a suppressor shows none, only a breath of smoke.
     */
    static void muzzleFlash(ClientLevel level, Vec3 at, Vec3 dir, int tint, boolean heavy, boolean compact, boolean muffled,
                            boolean hider, boolean self) {
        // Jams 2026-12-10: the heavy frame's flash is right; the rest read thin, so they're brought up toward it
        float big = heavy ? 1.4f * (self ? 0.8f : 1f) : (compact ? 1.05f : 1.3f) * (self ? 0.92f : 1f);
        int edge = ColorMath.mix(FLASH_EDGE, tint, 0.35f);
        int mid = ColorMath.mix(FLASH_MID, tint, 0.2f);
        if (muffled) {
            Vector3f[] f = GunShapes.frame(dir, 0);
            GunShapes.box(at, f, 0, -0.012f, -0.012f, 0.025f, 0.012f, 0.012f, edge, 0.6f).time(0.02f, 0.06f);
            for (int i = 0; i < 2; i++) {
                double k = 0.1 + R.nextDouble() * 0.25;
                smoke(0xB8B2A8, 0.22f, 0.22f, 14 + R.nextInt(10))
                        .setMotion(dir.x * 0.02, 0.01, dir.z * 0.02)
                        .spawn(level, at.x + dir.x * k, at.y + dir.y * k, at.z + dir.z * k);
            }
            return;
        }
        if (hider) {
            double spin0 = R.nextDouble() * 0.3;
            for (int i = 0; i < 4; i++) {
                Vector3f[] f = GunShapes.frame(dir, spin0 + Math.PI / 4 + i * Math.PI / 2);
                float l = big * (0.07f + R.nextFloat() * 0.05f);
                GunShapes.box(at, f, -0.02f * big, 0.03f * big, -0.006f * big, l, 0.03f * big + l * 0.9f, 0.006f * big, edge, 0.5f)
                        .time(0.025f, 0.07f);
                GunShapes.box(at, f, -0.01f * big, 0.03f * big, -0.003f * big, l * 0.6f, 0.03f * big + l * 0.5f, 0.003f * big, mid, 0.65f)
                        .time(0.025f, 0.06f);
            }
            GunShapes.box(at, GunShapes.frame(dir, 0), 0, -0.015f * big, -0.015f * big, 0.04f * big, 0.015f * big, 0.015f * big, FLASH_HOT, 0.6f)
                    .time(0.02f, 0.05f);
        } else {
            double spin = R.nextDouble() * Math.PI / 2;
            float spike = big * (0.26f + R.nextFloat() * 0.16f);
            Vector3f[] f = GunShapes.frame(dir, spin);
            float hold = 0.025f + R.nextFloat() * 0.015f, life = 0.075f + R.nextFloat() * 0.03f;
            // the spike: an outer glow and a white line down the middle
            GunShapes.box(at, f, 0, -0.028f * big, -0.028f * big, spike, 0.028f * big, 0.028f * big, edge, 0.45f).time(hold, life).grow(0.7f);
            GunShapes.box(at, f, 0, -0.013f * big, -0.013f * big, spike * 0.8f, 0.013f * big, 0.013f * big, FLASH_HOT, 0.85f).time(hold, life).grow(0.7f);
            // the cross: four arms, each its own length, a little forward of the muzzle, sometimes a short fifth between
            float x0 = 0.024f * big, x1 = 0.048f * big;
            for (int i = 0; i < 4; i++) {
                Vector3f[] a = GunShapes.frame(dir, spin + i * Math.PI / 2 + (R.nextFloat() - 0.5f) * 0.25f);
                float l = big * (0.07f + R.nextFloat() * 0.07f);
                GunShapes.box(at, a, x0, 0.01f * big, -0.012f * big, x1, l, 0.012f * big, mid, 0.7f).time(hold, life).grow(1.25f);
            }
            if (R.nextFloat() < 0.6f) {
                Vector3f[] a = GunShapes.frame(dir, spin + Math.PI / 4 + R.nextInt(4) * Math.PI / 2);
                float l = big * (0.04f + R.nextFloat() * 0.04f);
                GunShapes.box(at, a, x0, 0.01f * big, -0.008f * big, x1, l, 0.008f * big, edge, 0.55f).time(hold * 0.7f, life * 0.8f).grow(1.3f);
            }
            // the core: a hot square, turned against the cross
            Vector3f[] c = GunShapes.frame(dir, spin + Math.PI / 4);
            float cs = big * (0.032f + R.nextFloat() * 0.012f);
            GunShapes.box(at, c, 0, -cs, -cs, cs * 1.6f, cs, cs, FLASH_HOT, 0.8f).time(hold, life * 0.8f).grow(0.6f);
            // a few square sparks thrown forward and out
            int sparks = 2 + R.nextInt(heavy ? 4 : 3);
            for (int i = 0; i < sparks; i++) {
                Vec3 v = jitter(dir, 0.9).scale(1.5 + R.nextDouble() * 2.5);
                float r = big * (0.006f + R.nextFloat() * 0.006f);
                GunShapes.box(at.add(dir.scale(0.04)), GunShapes.frame(dir, R.nextDouble() * 3), -r, -r, -r, r, r, r, R.nextBoolean() ? mid : edge, 0.9f)
                        .time(0.02f, 0.09f + R.nextFloat() * 0.08f).drift(v);
            }
        }
        // smoke that hangs in front and drifts up
        for (int i = 0; i < (heavy ? 3 : 1); i++) {
            double k = R.nextDouble() * 0.4;
            smoke(0xB8B2A8, heavy ? 0.4f : 0.26f, hider ? 0.3f : 0.35f, 16 + R.nextInt(12))
                    .setMotion(dir.x * 0.03 + (R.nextDouble() - 0.5) * 0.01, 0.012 + R.nextDouble() * 0.01, dir.z * 0.03 + (R.nextDouble() - 0.5) * 0.01)
                    .spawn(level, at.x + dir.x * k, at.y + dir.y * k, at.z + dir.z * k);
        }
        if (self) ScreenFx.shake(heavy ? 0.22f : compact ? 0.07f : 0.12f, heavy ? 6 : 4);
    }

    /** A spent case flipped out of the action, to the shooter's right and up, tumbling as it falls. */
    static void casing(ClientLevel level, Vec3 at, Vec3 dir, Vec3 right) {
        Vec3 v = right.scale(0.12 + R.nextDouble() * 0.05).add(0, 0.14 + R.nextDouble() * 0.05, 0).add(dir.scale(-0.03));
        level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)), at.x, at.y, at.z, v.x, v.y, v.z);
        // and its clink on the ground a moment later, about where it lands
        GunClient.soundLater(at.add(right.scale(0.6)).add(0, -1.3, 0), "casing", 0.35f, 9 + R.nextInt(5));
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
        // the streak (Jams's pick): a hot square head running out with a thin tail, pulled in after it lands
        double speed = Math.max(6, len / 2.2) * 20;
        Vec3 s = from.add(dir.scale(0.6));
        double run = len - 0.6;
        if (run < 0.3) return;
        GunShapes.streak(s, dir, run, speed, Math.min(4.0, run * 0.6), heavy ? 0.022f : 0.016f, 0xFFF8E8, hot,
                ColorMath.mix(FLASH_EDGE, tint, 0.4f));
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
        // the face it struck: a square flash flat on it, turned 45, and a cross of sparks running out along the face
        Vec3 normal = back;
        if (block) {
            var hit = level.clip(new net.minecraft.world.level.ClipContext(end.subtract(dir.scale(0.4)), end.add(dir.scale(0.4)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, null));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK)
                normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        }
        float k = heavy ? 1.4f : 1f;
        double spin = Math.PI / 4 + (R.nextDouble() - 0.5) * 0.4;
        Vec3 face = end.add(normal.scale(0.01));
        Vector3f[] f = GunShapes.frame(normal, spin);
        GunShapes.box(face, f, 0, -0.1f * k, -0.1f * k, 0.008f, 0.1f * k, 0.1f * k, ColorMath.mix(FLASH_EDGE, tint, 0.3f), 0.55f).time(0.03f, 0.12f).grow(1.4f);
        GunShapes.box(face, f, 0.004f, -0.05f * k, -0.05f * k, 0.012f, 0.05f * k, 0.05f * k, FLASH_HOT, 0.85f).time(0.03f, 0.09f).grow(1.2f);
        for (int i = 0; i < 4; i++) {
            Vector3f[] a = GunShapes.frame(normal, spin + Math.PI / 4 + i * Math.PI / 2 + (R.nextFloat() - 0.5f) * 0.5f);
            float l = k * (0.1f + R.nextFloat() * 0.1f);
            GunShapes.box(face, a, 0.004f, 0.06f * k, -0.008f, 0.014f, 0.06f * k + l, 0.008f, FLASH_MID, 0.8f).time(0.02f, 0.1f).grow(1.5f);
        }
        int sparks = heavy ? 5 : 3;
        for (int i = 0; i < sparks; i++) {
            Vec3 v = jitter(normal, 1.2).scale(1.2 + R.nextDouble() * 1.8).add(0, 0.6, 0);
            float r = 0.008f + R.nextFloat() * 0.006f;
            GunShapes.box(face, GunShapes.frame(normal, R.nextDouble() * 3), -r, -r, -r, r, r, r, FLASH_MID, 0.9f)
                    .time(0.03f, 0.12f + R.nextFloat() * 0.1f).drift(v);
        }
        if (block) {
            level.playLocalSound(end.x, end.y, end.z, com.jams.relicforge.registry.ModSounds.gun("impact"), net.minecraft.sounds.SoundSource.PLAYERS,
                    heavy ? 0.9f : 0.6f, 0.9f + R.nextFloat() * 0.2f, false);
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
