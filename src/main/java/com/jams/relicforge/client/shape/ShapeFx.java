package com.jams.relicforge.client.shape;

import com.jams.relicforge.client.vfx.AirDistortion;
import com.jams.relicforge.client.vfx.Heave;
import com.jams.relicforge.client.vfx.Liquids;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.visual.LiquidShape;
import com.jams.relicforge.network.ShapeFxPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * What a shape's moves look like (rf122): sinew lashing out and reeling in, the ground cracking under a slam, blood
 * thrown up as something is devoured, a ring of tendrils skewering everything as the full body tears apart.
 */
public final class ShapeFx {
    private ShapeFx() {}

    private static final RandomSource RANDOM = RandomSource.create();
    private static final ParticleOptions SINEW = new DustParticleOptions(new Vector3f(0.42f, 0.03f, 0.05f), 1.1f);
    private static final ParticleOptions FLESH = new DustParticleOptions(new Vector3f(0.12f, 0.02f, 0.03f), 1.6f);
    private static final ParticleOptions BONE = new DustParticleOptions(new Vector3f(0.86f, 0.80f, 0.68f), 1.0f);

    public static void event(ShapeFxPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 at = new Vec3(msg.x(), msg.y(), msg.z());
        Vec3 to = new Vec3(msg.x2(), msg.y2(), msg.z2());
        Entity who = level.getEntity(msg.entityId());
        switch (msg.kind()) {
            case ShapeFxPacket.KNIT -> knit(level, who, at, msg.size() > 0);
            case ShapeFxPacket.SLAM -> slam(level, at, msg.size());
            case ShapeFxPacket.LASH -> strand(level, at, to, 0.18);
            case ShapeFxPacket.SEIZE -> ClientShapes.hold(msg.entityId(), (int) msg.x2());
            case ShapeFxPacket.THROW -> {
                for (int i = 0; i < 12; i++) level.addParticle(ParticleTypes.POOF, at.x, at.y + 0.5, at.z, to.x * 0.3 + jitter(0.1), 0.05, to.z * 0.3 + jitter(0.1));
            }
            case ShapeFxPacket.CONSUME -> consume(level, at, to, msg.size());
            case ShapeFxPacket.DEVASTATOR -> devastator(level, at, msg.size());
            case ShapeFxPacket.POUNCE -> {
                for (int i = 0; i < 10; i++) level.addParticle(SINEW, at.x + jitter(0.4), at.y + 0.2 + RANDOM.nextDouble(), at.z + jitter(0.4),
                        -to.x * 0.1, 0.02, -to.z * 0.1);
            }
            case ShapeFxPacket.WHIRL -> whirl(level, at, msg.size());
            case ShapeFxPacket.PARRY -> {
                int n = msg.size() >= 1 ? 16 : 8;
                for (int i = 0; i < n; i++) level.addParticle(BONE, at.x, at.y, at.z, jitter(0.3), jitter(0.3), jitter(0.3));
                for (int i = 0; i < n / 2; i++) level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, jitter(0.5), jitter(0.5), jitter(0.5));
            }
            case ShapeFxPacket.APEX -> apex(level, who, at);
            case ShapeFxPacket.IMPACT -> impact(level, who, at, to, msg.size());
            default -> {}
        }
    }

    /** Flesh splits and knits: sinew threads and a spatter around the body. */
    private static void knit(ClientLevel level, Entity who, Vec3 at, boolean grew) {
        double h = who == null ? 1.8 : who.getBbHeight();
        Vec3 base = who == null ? at : who.position();
        for (int i = 0; i < (grew ? 24 : 14); i++) {
            double y = base.y + 0.3 + RANDOM.nextDouble() * h * 0.8;
            double q = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 p = new Vec3(base.x + Math.cos(q) * 0.35, y, base.z + Math.sin(q) * 0.35);
            Vec3 v = new Vec3(Math.cos(q), 0, Math.sin(q)).scale(grew ? 0.06 : -0.04);
            level.addParticle(i % 3 == 0 ? FLESH : SINEW, p.x, p.y, p.z, v.x, 0.02, v.z);
        }
        if (grew) Liquids.burst(base.add(0, h * 0.55, 0), 4, LiquidShape.BLOOD, 0x2A0508);
    }

    private static void slam(ClientLevel level, Vec3 at, float radius) {
        BlockPos g = Rubble.groundBlock(level, at);
        BlockState ground = g == null ? Blocks.DIRT.defaultBlockState() : level.getBlockState(g);
        BlockPos from = g == null ? BlockPos.containing(at) : g;
        Heave.start(level, at, radius, 0.45f);
        int n = 14 + (int) (radius * 4);
        for (int i = 0; i < n; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2, d = radius * (0.2 + RANDOM.nextDouble() * 0.8);
            Vec3 p = at.add(Math.cos(q) * d, 0.1, Math.sin(q) * d);
            Vec3 v = new Vec3(Math.cos(q) * 0.08, 0.25 + RANDOM.nextDouble() * 0.25, Math.sin(q) * 0.08);
            Rubble.throwChunk(level, ground, from, p, v, 0.12f + RANDOM.nextFloat() * 0.2f, 8 + RANDOM.nextInt(12));
        }
        for (int i = 0; i < 30; i++) {
            double q = i / 30.0 * Math.PI * 2;
            level.addParticle(ParticleTypes.CLOUD, at.x + Math.cos(q) * 0.8, at.y + 0.1, at.z + Math.sin(q) * 0.8,
                    Math.cos(q) * radius * 0.06, 0.01, Math.sin(q) * radius * 0.06);
        }
        AirDistortion.wave(at.add(0, 0.2, 0), radius + 1.5f, 0.6f, true);
        ScreenFx.impact(at, 0x5A1010, 0.45f, radius * 3);
    }

    /**
     * A shaped arm's blow landed (rf147): a spray off the hit thrown on along the blow, bone chips for the heavy ones,
     * the striking arm recoiling, and a jolt through your own view when it's yours.
     */
    private static void impact(ClientLevel level, Entity who, Vec3 at, Vec3 dir, float size) {
        int n = 6 + (int) (size * 14);
        for (int i = 0; i < n; i++) {
            Vec3 v = dir.scale(0.12 + RANDOM.nextDouble() * 0.2).add(jitter(0.18), 0.04 + RANDOM.nextDouble() * 0.12, jitter(0.18));
            level.addParticle(i % 3 == 0 ? FLESH : SINEW, at.x, at.y, at.z, v.x, v.y, v.z);
        }
        if (size >= 0.6f) {
            for (int i = 0; i < 6; i++) level.addParticle(BONE, at.x, at.y, at.z, jitter(0.25), RANDOM.nextDouble() * 0.2, jitter(0.25));
            AirDistortion.wave(at, 0.8f + size, 0.35f, false);
        }
        ClientShapes.Entry e = ClientShapes.entry(who);
        if (e != null) e.rig.recoil(size);
        if (who != null && who == Minecraft.getInstance().player) ScreenFx.shake(0.15f + size * 0.35f, 3 + (int) (size * 4));
    }

    /**
     * Landing with shapes out (rf147): dust kicked out in a ring, more from higher; pillars crack the ground; your own
     * view jolts on a hard one. Client side, from {@link ShapeRig}, so every player's lands look the same to everyone.
     */
    static void landed(Player p, float hard, @Nullable Shape legs) {
        if (!(p.level() instanceof ClientLevel level)) return;
        Vec3 at = p.position();
        BlockPos g = BlockPos.containing(at.x, at.y - 0.2, at.z);
        BlockState ground = level.getBlockState(g);
        if (ground.isAir()) return;
        boolean pillars = legs == Shape.PILLARS;
        int n = 6 + (int) (hard * (pillars ? 26 : 14));
        ParticleOptions dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
        for (int i = 0; i < n; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2, sp = 0.08 + hard * 0.16;
            level.addParticle(dust, at.x + Math.cos(q) * 0.35, at.y + 0.05, at.z + Math.sin(q) * 0.35, Math.cos(q) * sp, 0.05 + hard * 0.1, Math.sin(q) * sp);
        }
        if (pillars && hard > 0.4f) {
            for (int i = 0; i < 4 + (int) (hard * 6); i++) {
                double q = RANDOM.nextDouble() * Math.PI * 2;
                Vec3 v = new Vec3(Math.cos(q) * 0.07, 0.2 + RANDOM.nextDouble() * 0.15, Math.sin(q) * 0.07);
                Rubble.throwChunk(level, ground, g, at.add(Math.cos(q) * 0.5, 0.1, Math.sin(q) * 0.5), v, 0.1f + RANDOM.nextFloat() * 0.12f, 8 + RANDOM.nextInt(10));
            }
        }
        if (p == Minecraft.getInstance().player && hard > 0.3f) ScreenFx.shake((pillars ? 0.5f : 0.25f) * hard, 4 + (int) (hard * 4));
    }

    /** A clinger shifting its grip on a wall: grit off the wall where its hands dig in. */
    static void grip(Player p) {
        if (!(p.level() instanceof ClientLevel level)) return;
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        BlockPos wall = BlockPos.containing(p.position().add(look.scale(0.6)).add(0, 1, 0));
        BlockState state = level.getBlockState(wall);
        if (state.isAir()) return;
        ParticleOptions dust = new BlockParticleOption(ParticleTypes.BLOCK, state);
        Vec3 at = p.position().add(look.scale(0.35)).add(0, 1.2, 0);
        for (int i = 0; i < 5; i++) level.addParticle(dust, at.x + jitter(0.3), at.y + jitter(0.3), at.z + jitter(0.3), 0, -0.05, 0);
        p.playSound(state.getSoundType().getHitSound(), 0.3f, 0.8f);
    }

    /** A sinew strand from {@code a} to {@code b}, drawn in dust. */
    private static void strand(ClientLevel level, Vec3 a, Vec3 b, double spacing) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        int n = Math.min(120, (int) (len / spacing));
        for (int i = 0; i <= n; i++) {
            double t = i / (double) Math.max(1, n);
            // A slight sag, as a rope of muscle would.
            Vec3 p = a.add(d.scale(t)).add(0, -Math.sin(t * Math.PI) * len * 0.04, 0);
            level.addParticle(i % 4 == 0 ? FLESH : SINEW, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    /** Each tick tendrils hold a creature: a pair of strands from the shoulders to it. */
    static void holdStrand(Player p, Entity held) {
        if (held == null || !(p.level() instanceof ClientLevel level)) return;
        Vec3 c = held.position().add(0, held.getBbHeight() * 0.5, 0);
        Vec3 side = Vec3.directionFromRotation(0, p.yBodyRot + 90).scale(0.3);
        Vec3 shoulder = p.position().add(0, p.getBbHeight() * 0.75, 0);
        strand(level, shoulder.add(side), c, 0.3);
        strand(level, shoulder.subtract(side), c, 0.3);
    }

    private static void consume(ClientLevel level, Vec3 at, Vec3 mouth, float size) {
        Liquids.burst(at, 10 + (int) (size * 6), LiquidShape.BLOOD, LiquidShape.BLOOD.rgb());
        for (int i = 0; i < 4; i++) strand(level, mouth.add(jitter(0.3), jitter(0.3), jitter(0.3)), at.add(jitter(size * 0.4), jitter(size * 0.4), jitter(size * 0.4)), 0.25);
        for (int i = 0; i < 24; i++) {
            Vec3 p = at.add(jitter(size * 0.5), jitter(size * 0.5), jitter(size * 0.5));
            Vec3 v = mouth.subtract(p).scale(0.12);
            level.addParticle(i % 2 == 0 ? FLESH : SINEW, p.x, p.y, p.z, v.x, v.y, v.z);
        }
    }

    private static void whirl(ClientLevel level, Vec3 at, float radius) {
        for (int i = 0; i < 16; i++) {
            double q = i / 16.0 * Math.PI * 2;
            double r = radius * 0.7;
            level.addParticle(ParticleTypes.SWEEP_ATTACK, at.x + Math.cos(q) * r, at.y, at.z + Math.sin(q) * r, 0, 0, 0);
        }
        for (int i = 0; i < 20; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2;
            level.addParticle(SINEW, at.x + Math.cos(q) * radius * 0.5, at.y + jitter(0.4), at.z + Math.sin(q) * radius * 0.5,
                    -Math.sin(q) * 0.25, 0, Math.cos(q) * 0.25);
        }
    }

    /** Tendrils burst out in a ring and skewer everything round: strands out, spikes of bone at their ends. */
    private static void devastator(ClientLevel level, Vec3 at, float radius) {
        Vec3 core = at.add(0, 1.2, 0);
        int n = com.jams.relicforge.core.shape.ShapeRules.DEVASTATOR_TENDRILS;
        for (int i = 0; i < n; i++) {
            double q = i / (double) n * Math.PI * 2 + RANDOM.nextDouble() * 0.3;
            double r = radius * (0.65 + RANDOM.nextDouble() * 0.35);
            Vec3 tip = at.add(Math.cos(q) * r, 0.2 + RANDOM.nextDouble() * 2.2, Math.sin(q) * r);
            strand(level, core, tip, 0.22);
            for (int k = 0; k < 4; k++) level.addParticle(BONE, tip.x, tip.y, tip.z, jitter(0.15), jitter(0.15), jitter(0.15));
        }
        Liquids.burst(core, 24, LiquidShape.BLOOD, LiquidShape.BLOOD.rgb());
        slam(level, at, radius * 0.6f);
        AirDistortion.wave(core, radius + 3, 1.0f, false);
        ScreenFx.impact(at, 0x7A0A0A, 1.0f, radius * 3);
    }

    /** The whole body lets go: flesh boils up over the player. */
    private static void apex(ClientLevel level, Entity who, Vec3 at) {
        for (int i = 0; i < 60; i++) {
            Vec3 p = at.add(jitter(1.2), RANDOM.nextDouble() * 3.2, jitter(1.2));
            level.addParticle(i % 3 == 0 ? FLESH : SINEW, p.x, p.y, p.z, jitter(0.1), 0.05, jitter(0.1));
        }
        Liquids.burst(at.add(0, 1.6, 0), 18, LiquidShape.BLOOD, 0x2A0508);
        AirDistortion.wave(at.add(0, 1, 0), 6, 0.7f, true);
        ScreenFx.impact(at, 0x5A0A0A, 0.6f, 16);
    }

    private static double jitter(double r) {
        return (RANDOM.nextDouble() * 2 - 1) * r;
    }
}
