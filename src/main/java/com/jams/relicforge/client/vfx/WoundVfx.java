package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.LiquidShape;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.DirectionalBehaviorComponent;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * The damage payloads' wounds on the body (core.visual.PowerCue WOUND_*, effect.Wounds): blocky shards and crystals in the
 * relic's colours, real blood drops, dust and rubble, each with a sound of its own. Nothing here explains itself; the
 * player reads it.
 */
final class WoundVfx {
    private WoundVfx() {}

    private static final int INK = 0x0C0A14, DUST = 0x9A8F7E, STEEL = 0xC8CCD4, ASH = 0x8C8C8C;

    /** A rupture crystal: grows in three steps with quickening ticks, then pops into shards with a glass crack. */
    static void rupture(Fx f, Vec3 at, float width, int stage) {
        int light = f.highlight(), core = ColorMath.mix(light, 0xFFFFFF, 0.35f);
        if (stage >= 4) {
            WorldFx.flash(at, 0.8f + width * 0.4f, core, 5);
            for (int i = 0; i < f.count(12); i++) {
                Vec3 d = randomDir();
                Rubble.throwShard(at.add(d.scale(0.15)), d.scale(0.22).add(0, 0.12, 0), 0.05f + RANDOM.nextFloat() * 0.04f, light);
            }
            for (int i = 0; i < f.count(8); i++) {
                f.streak(0.4f, 0.3f, 6).setColorData(Fx.color(0xFFFFFF, light)).setMotion(randomDir().scale(0.3)).spawn(f.level, at.x, at.y, at.z);
            }
            f.sound(() -> SoundEvents.GLASS_BREAK, at, 0.9f, 1.3f);
            f.sound(() -> SoundEvents.AMETHYST_CLUSTER_BREAK, at, 0.8f, 0.9f);
            return;
        }
        // The cluster: a few shards set round one point, bigger each step, redrawn as it grows so it rides the creature.
        int shards = 2 + stage * 2;
        float size = 0.1f + 0.07f * stage;
        for (int i = 0; i < shards; i++) {
            double ang = i * 2.39996, up = (i % 3 - 1) * 0.08 * stage;
            Vec3 p = at.add(Math.cos(ang) * 0.06 * stage, up, Math.sin(ang) * 0.06 * stage);
            PowerCueVfx.sprite(ModParticles.SHARD, core, light, size, 7).setMotion(0, 0, 0).spawn(f.level, p.x, p.y, p.z);
        }
        f.glow(0.3f + 0.15f * stage, 6).spawn(f.level, at.x, at.y, at.z);
        f.sound(() -> SoundEvents.NOTE_BLOCK_HAT.value(), at, 0.35f + 0.1f * stage, 1.1f + 0.25f * stage);
    }

    /** Slammed into something: a puff of dust and bits of what it hit, and a low thud. */
    static void impact(Fx f, Vec3 where, Vec3 mid, float width) {
        WorldFx.flash(where, 0.5f + width * 0.3f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.3f), 4);
        for (int i = 0; i < f.count(9); i++) {
            Vec3 d = randomDir();
            f.smoke(DUST, 0.7f, 0.6f, 22).setMotion(d.x * 0.06, Math.abs(d.y) * 0.04, d.z * 0.06).spawn(f.level, where.x, where.y, where.z);
        }
        BlockPos hit = solidNear(f, where);
        if (hit != null) {
            BlockState state = f.level.getBlockState(hit);
            for (int i = 0; i < f.count(5); i++) {
                Vec3 d = mid.subtract(where).normalize().add(jitter(0.6), 0.4 + RANDOM.nextDouble() * 0.3, jitter(0.6));
                Rubble.throwChunk(f.level, state, hit, where, d.scale(0.15), 0.08f + RANDOM.nextFloat() * 0.06f, 24);
            }
        }
        f.sound(() -> SoundEvents.ANVIL_LAND, where, 0.45f, 0.5f);
        f.sound(() -> SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, where, 0.6f, 0.6f);
    }

    private static BlockPos solidNear(Fx f, Vec3 at) {
        BlockPos c = BlockPos.containing(at);
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            if (!f.level.getBlockState(p).isAir()) return p.immutable();
        }
        return null;
    }

    /**
     * Barbs stuck in a body, redrawn every half second at the same spots round it ({@code count} of them); with
     * {@code count} over 8 they're torn out: they spin away with a splinter crack.
     */
    static void barbs(Fx f, Vec3 mid, Vec3 from, float width, int count) {
        boolean torn = count >= 8;
        int n = Math.max(1, Math.min(3, torn ? count - 8 : count));
        int light = f.highlight(), deep = ColorMath.mix(f.primary(), INK, 0.3f);
        for (int i = 0; i < n; i++) {
            double ang = 0.7 + i * 2.1;
            Vec3 p = mid.add(Math.cos(ang) * width * 0.5, (i - 1) * 0.28, Math.sin(ang) * width * 0.5);
            if (torn) {
                Vec3 out = p.subtract(mid).normalize().add(0, 0.3, 0);
                Rubble.throwShard(p, out.scale(0.2), 0.06f, light);
                f.streak(0.3f, 0.25f, 6).setColorData(Fx.color(0xFFFFFF, light)).setMotion(out.scale(0.25)).spawn(f.level, p.x, p.y, p.z);
            } else {
                PowerCueVfx.sprite(ModParticles.SHARD, light, deep, 0.16f, 11).setSpinData(SpinParticleData.create(0f).build())
                        .setMotion(0, 0, 0).spawn(f.level, p.x, p.y, p.z);
            }
        }
        if (torn) {
            f.sound(() -> SoundEvents.BAMBOO_BREAK, mid, 0.9f, 1.4f);
            f.sound(() -> SoundEvents.PLAYER_ATTACK_CRIT, mid, 0.7f, 1.2f);
        }
    }

    /** A bleed: blood drops from the wound, a run of them and a drip on the move, hardly any standing still. */
    static void bleed(Fx f, Vec3 mid, float width, boolean moving) {
        LiquidShape.Liquid blood = LiquidShape.BLOOD;
        int drops = moving ? 2 + RANDOM.nextInt(2) : RANDOM.nextInt(3) == 0 ? 1 : 0;
        for (int i = 0; i < drops; i++) {
            Vec3 p = mid.add(jitter(width * 0.4), jitter(0.25), jitter(width * 0.4));
            Liquids.drop(p, new Vec3(jitter(0.02), -0.02, jitter(0.02)), 0.05f + RANDOM.nextFloat() * 0.04f, blood, blood.rgb());
        }
        if (moving) f.sound(() -> SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, mid, 0.5f, 0.6f);
    }

    /** Shrapnel out of the far side: shards and sparks flying on along the blow, with a crunch. */
    static void shrapnel(Fx f, Vec3 out, Vec3 toward, float range, int count) {
        Vec3 dir = toward.subtract(out);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        int light = f.highlight();
        WorldFx.fan(out, dir, range * 0.6f, 0.26f, ColorMath.mix(light, 0xFFFFFF, 0.3f), 5);
        for (int i = 0; i < f.count(Math.max(3, count) * 2); i++) {
            Vec3 v = dir.add(jitter(0.25), jitter(0.2), jitter(0.25)).normalize().scale(0.5 + RANDOM.nextDouble() * 0.3);
            Rubble.throwShard(out, v, 0.04f + RANDOM.nextFloat() * 0.03f, light);
            f.streak(0.6f, 0.25f, 5).setColorData(Fx.color(0xFFFFFF, light)).setMotion(v.scale(1.2)).spawn(f.level, out.x, out.y, out.z);
        }
        f.sound(() -> SoundEvents.SHIELD_BREAK, out, 0.7f, 1.6f);
        f.sound(() -> SoundEvents.GLASS_BREAK, out, 0.5f, 1.8f);
    }

    /** A whetted hit: a glint along the blow and a ting that climbs with the streak; at the top, a bright spark. */
    static void hone(Fx f, Vec3 mid, Vec3 hand, float width, int step) {
        int light = f.highlight(), core = ColorMath.mix(light, 0xFFFFFF, 0.5f);
        Vec3 dir = mid.subtract(hand);
        if (dir.lengthSqr() > 1e-4) WorldFx.crescent(mid, dir.normalize(), 0.4f + width * 0.2f, 1.8f, 0.06f + 0.015f * step, core, 6);
        for (int i = 0; i < f.count(2 + step); i++) {
            f.streak(0.3f, 0.2f, 6).setColorData(Fx.color(0xFFFFFF, light)).setMotion(randomDir().scale(0.18)).spawn(f.level, mid.x, mid.y, mid.z);
        }
        f.sound(() -> SoundEvents.NOTE_BLOCK_BELL.value(), mid, 0.45f, 0.8f + 0.18f * step);
        if (step >= 5) {
            WorldFx.flash(mid, 0.9f + width * 0.3f, core, 6);
            f.sound(() -> SoundEvents.AMETHYST_BLOCK_CHIME, mid, 0.9f, 1.5f);
        }
    }

    /** A wound-up relic gathering: a glint in the hand, brighter each step (the hum is its bearer's alone). */
    static void haymaker(Fx f, Vec3 hand, int stage) {
        int light = f.highlight(), core = ColorMath.mix(light, 0xFFFFFF, 0.25f * stage);
        WorldFx.flash(hand, 0.15f + 0.12f * stage, core, 6 + stage * 2);
        for (int i = 0; i < f.count(2 + stage * 2); i++) {
            Vec3 start = hand.add(randomDir().scale(0.4 + 0.1 * stage));
            f.glow(0.25f, 8).setMotion(hand.subtract(start).scale(1 / 8.0)).spawn(f.level, start.x, start.y, start.z);
        }
        if (stage >= 3) {
            for (int i = 0; i < f.count(6); i++) {
                f.streak(0.25f, 0.2f, 6).setColorData(Fx.color(0xFFFFFF, light)).setMotion(randomDir().scale(0.12)).spawn(f.level, hand.x, hand.y, hand.z);
            }
        }
    }

    /** A hit the moment made heavy: a coup de grace's dark crack, an ambush's white snap, a giant's sparks, a lone prey's dust. */
    static void heavy(Fx f, Vec3 mid, Vec3 from, float width, int theme) {
        int light = f.highlight();
        switch (theme) {
            case 0 -> {
                int dark = ColorMath.mix(f.primary(), INK, 0.6f);
                WorldFx.flash(mid, 0.7f + width * 0.3f, dark, 6);
                for (int i = 0; i < f.count(6); i++) {
                    Vec3 p = mid.add(randomDir().scale(width * 0.4));
                    PowerCueVfx.sprite(ModParticles.CRACK, dark, INK, 0.3f, 12).spawn(f.level, p.x, p.y, p.z);
                }
                f.sound(() -> SoundEvents.WARDEN_ATTACK_IMPACT, mid, 0.8f, 0.7f);
            }
            case 1 -> {
                Vec3 dir = mid.subtract(from);
                WorldFx.flash(mid, 1.0f + width * 0.3f, 0xFFFFFF, 4);
                if (dir.lengthSqr() > 1e-4) WorldFx.crescent(mid, dir.normalize(), 0.8f + width * 0.3f, 2.6f, 0.14f, 0xFFFFFF, 7);
                f.sound(() -> SoundEvents.PLAYER_ATTACK_STRONG, mid, 1.0f, 1.4f);
                f.sound(() -> SoundEvents.TRIDENT_HIT, mid, 0.7f, 1.6f);
            }
            case 2 -> {
                WorldFx.flash(mid, 0.6f + width * 0.6f, ColorMath.mix(light, 0xFFFFFF, 0.4f), 6);
                for (int i = 0; i < f.count(6 + width * 6); i++) {
                    f.streak(0.5f + width * 0.2f, 0.3f + width * 0.1f, 8).setColorData(Fx.color(0xFFFFFF, light))
                            .setMotion(randomDir().scale(0.25 + width * 0.08)).spawn(f.level, mid.x, mid.y, mid.z);
                }
                f.sound(() -> SoundEvents.ANVIL_LAND, mid, 0.5f, 1.3f);
            }
            default -> {
                Vec3 ground = f.onGround(mid).add(0, 0.1, 0);
                double r = width * 0.5 + 1.2;
                for (int i = 0; i < f.count(14); i++) {
                    double ang = i * Math.PI * 2 / 14;
                    Vec3 p = ground.add(Math.cos(ang) * r * 0.4, 0, Math.sin(ang) * r * 0.4);
                    f.smoke(DUST, 0.6f, 0.5f, 18).setMotion(Math.cos(ang) * 0.09, 0.005, Math.sin(ang) * 0.09).spawn(f.level, p.x, p.y, p.z);
                }
                f.sound(() -> SoundEvents.SAND_BREAK, ground, 0.8f, 0.7f);
                f.sound(() -> SoundEvents.PLAYER_ATTACK_STRONG, mid, 0.8f, 1.1f);
            }
        }
    }

    /** A status used up: it bursts out of the creature as motes in its own colour. */
    static void catalyst(Fx f, Vec3 mid, float width, int rgb) {
        int hot = ColorMath.mix(rgb, 0xFFFFFF, 0.3f);
        WorldFx.flash(mid, 0.6f + width * 0.3f, hot, 5);
        for (int i = 0; i < f.count(12); i++) {
            Vec3 d = randomDir();
            PowerCueVfx.mote(f, hot, rgb, 0.35f, 14).setMotion(d.scale(0.14)).spawn(f.level, mid.x + d.x * width * 0.3, mid.y + d.y * 0.4, mid.z + d.z * width * 0.3);
            if (i % 3 == 0) PowerCueVfx.sprite(ModParticles.SHARD, hot, rgb, 0.12f, 12).setMotion(d.scale(0.18)).spawn(f.level, mid.x, mid.y, mid.z);
        }
        f.sound(() -> SoundEvents.BOTTLE_EMPTY, mid, 0.8f, 0.7f);
        f.sound(() -> SoundEvents.FIRE_EXTINGUISH, mid, 0.4f, 1.6f);
    }

    /** Overkill leaping on: a blocky ember arcs from the fallen to the next one and lands with a thunk. */
    static void spill(Fx f, Vec3 from, Vec3 to) {
        int light = f.highlight(), ember = ColorMath.mix(light, 0xFF8A2B, 0.4f);
        double dist = from.distanceTo(to);
        int steps = Math.max(6, (int) (dist * 3));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            Vec3 p = from.lerp(to, t).add(0, Math.sin(t * Math.PI) * Math.min(2.5, dist * 0.35), 0);
            PowerCueVfx.sprite(ModParticles.SHARD, 0xFFFFFF, ember, 0.12f, 3 + (int) (t * 5)).setMotion(0, 0, 0).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.glow(0.3f, 4 + (int) (t * 5)).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.FIRECHARGE_USE, from, 0.5f, 1.6f);
        WorldFx.flash(to, 0.6f, ember, 6);
        f.sound(() -> SoundEvents.SHULKER_BULLET_HIT, to, 0.8f, 0.8f);
    }

    /** A guard broken through: a shell of light cracks off the creature and its pieces fall. */
    static void breach(Fx f, Vec3 mid, Vec3 from, float width) {
        int shell = ColorMath.mix(f.highlight(), STEEL, 0.5f);
        WorldFx.flash(mid, 0.9f + width * 0.4f, ColorMath.mix(shell, 0xFFFFFF, 0.5f), 5);
        WorldFx.dome(mid, width * 0.7f + 0.4f, shell, 5, 0.3f, true);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 d = randomDir();
            Rubble.throwShard(mid.add(d.scale(width * 0.5 + 0.2)), d.scale(0.12).add(0, 0.08, 0), 0.05f, shell);
        }
        f.sound(() -> SoundEvents.SHIELD_BREAK, mid, 1.0f, 0.9f);
        f.sound(() -> SoundEvents.CHAIN_BREAK, mid, 0.8f, 1.2f);
    }

    /** No healing: dark cracks over the creature; a heal that's refused goes grey and fizzles with a hiss. */
    static void grievous(Fx f, Vec3 mid, float width, boolean refused) {
        if (refused) {
            for (int i = 0; i < f.count(6); i++) {
                Vec3 p = mid.add(jitter(width * 0.5), jitter(0.4), jitter(width * 0.5));
                f.smoke(ASH, 0.5f, 0.55f, 16).setMotion(jitter(0.01), 0.04, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
            }
            f.sound(() -> SoundEvents.FIRE_EXTINGUISH, mid, 0.5f, 1.4f);
            return;
        }
        int dark = ColorMath.mix(f.primary(), INK, 0.7f);
        for (int i = 0; i < f.count(3); i++) {
            Vec3 p = mid.add(jitter(width * 0.45), jitter(0.45), jitter(width * 0.45));
            PowerCueVfx.sprite(ModParticles.CRACK, dark, INK, 0.25f, 22).setSpinData(SpinParticleData.create(0f).randomSpinOffset(RANDOM).build())
                    .setMotion(0, 0, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** An aftershock: cracks run out over the ground from the blow, then the ground goes off in a ring. */
    static void aftershock(Fx f, Vec3 at, float radius, boolean goes) {
        Vec3 ground = f.onGround(at);
        if (!goes) {
            for (int ray = 0; ray < 6; ray++) {
                double ang = ray * Math.PI / 3 + jitter(0.3);
                for (int s = 1; s <= Math.max(2, (int) radius); s++) {
                    Vec3 p = ground.add(Math.cos(ang) * s * 0.9, 0, Math.sin(ang) * s * 0.9);
                    crack(f, p, 0.5f + 0.1f * s, 22 + s * 2);
                }
            }
            f.sound(() -> SoundEvents.DEEPSLATE_BREAK, ground, 0.9f, 0.5f);
            return;
        }
        WorldFx.shockwave(ground.add(0, 0.05, 0), radius, f.highlight(), 10);
        BlockPos under = Rubble.groundBlock(f.level, ground);
        BlockState state = under == null ? null : f.level.getBlockState(under);
        for (int i = 0; i < f.count(14); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, r = radius * (0.5 + RANDOM.nextDouble() * 0.5);
            Vec3 p = ground.add(Math.cos(ang) * r, 0.1, Math.sin(ang) * r);
            if (state != null && i % 2 == 0) {
                Rubble.throwChunk(f.level, state, under, p, new Vec3(jitter(0.05), 0.2 + RANDOM.nextDouble() * 0.15, jitter(0.05)), 0.1f + RANDOM.nextFloat() * 0.08f, 24);
            }
            f.smoke(DUST, 0.7f, 0.5f, 20).setMotion(Math.cos(ang) * 0.05, 0.03, Math.sin(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.GENERIC_EXPLODE, ground, 0.4f, 1.6f);
        f.sound(() -> SoundEvents.DEEPSLATE_BREAK, ground, 1.0f, 0.6f);
    }

    /** A crack lying flat on the ground. */
    private static void crack(Fx f, Vec3 at, float size, int life) {
        int dark = ColorMath.mix(f.secondary(), INK, 0.6f);
        WorldParticleBuilder.create(ModParticles.CRACK, new DirectionalBehaviorComponent(new Vec3(0, 1, 0)))
                .setColorData(Fx.color(dark, dark))
                .setScaleData(GenericParticleData.create(size * 0.4f, size, size).setEasing(Easing.EXPO_OUT, Easing.LINEAR).build())
                .setTransparencyData(GenericParticleData.create(0.8f, 0.7f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(RANDOM).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setLifetime(life)
                .enableNoClip()
                .setMotion(0, 0, 0)
                .spawn(f.level, at.x, f.groundY(at.x, at.y, at.z) + 0.03, at.z);
    }
}
