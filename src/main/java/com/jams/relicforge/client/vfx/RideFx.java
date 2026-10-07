package com.jams.relicforge.client.vfx;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * The rf127 rides on the client. Possession: a ribbon of pale motes and ink pours out of the possessor's eyes
 * into the creature, which flares inside its outline; your view swims as you go. Waking runs the other way, back
 * into the body. A Behemoth: the ground heaves and breaks up in real chunks as it rises; its slam is a ring of
 * thrown earth, a ground shockwave and a jolt; it crumbles into dust and chunks that sink back.
 */
final class RideFx {
    private RideFx() {}

    static void possession(Fx f, Vec3 from, Vec3 to, float height, boolean in) {
        int ink = ColorMath.mix(f.secondary(), 0x0A0810, 0.6f);
        int n = f.count(26);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            Vec3 p = from.lerp(to, t).add(0, Math.sin(t * Math.PI) * 0.9, 0).add(jitter(0.12), jitter(0.12), jitter(0.12));
            Vec3 v = to.subtract(from).normalize().scale(0.05);
            f.glow(0.35f, 10 + (int) (t * 12)).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.smoke(ink, 0.35f, 0.45f, 14).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
        }
        // The vessel lights up inside its outline.
        for (int i = 0; i < f.count(16); i++) {
            Vec3 p = to.add(jitter(0.4), (RANDOM.nextDouble() - 0.5) * height, jitter(0.4));
            f.glow(0.5f, 12).setMotion(0, 0.02, 0).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(to, Math.max(0.8f, height * 0.6f), f.highlight(), 6);
        AirDistortion.wave(to, 1.4f + height * 0.4f, 0.5f, false);
        var me = Minecraft.getInstance().player;
        if (me != null && me.position().distanceToSqr(in ? from : to) < 4) {
            ScreenFx.flash(ColorMath.mix(f.primary(), 0x101018, 0.5f), 0.45f, 14);
            ScreenFx.shake(0.2f, 10);
        }
        f.sound(() -> in ? SoundEvents.SOUL_ESCAPE : SoundEvents.ZOMBIE_VILLAGER_CURE, to, 1.0f, in ? 0.7f : 1.6f);
    }

    static void behemoth(Fx f, Vec3 at, Vec3 b, float r, int s) {
        switch (s) {
            case 1 -> rise(f, at, r);
            case 2 -> slam(f, at, r);
            default -> crumble(f, at, r, (float) b.y);
        }
    }

    private static void rise(Fx f, Vec3 at, float width) {
        if (ClientConfig.physicalVfx()) {
            Heave.start(f.level, at, width * 1.4f, 0.5f);
            for (int i = 0; i < 18; i++) chunk(f, at.add(jitter(width), 0, jitter(width)), new Vec3(jitter(0.3), 0.3 + RANDOM.nextDouble() * 0.35, jitter(0.3)), 0.18f + RANDOM.nextFloat() * 0.18f);
        }
        for (int i = 0; i < f.count(40); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, d = RANDOM.nextDouble() * width;
            f.smoke(0x7A6A58, 0.9f, 0.5f, 30 + RANDOM.nextInt(20)).setMotion(Math.cos(a) * 0.06, 0.06 + RANDOM.nextDouble() * 0.05, Math.sin(a) * 0.06)
                    .spawn(f.level, at.x + Math.cos(a) * d, at.y + 0.1, at.z + Math.sin(a) * d);
        }
        for (int i = 0; i < f.count(20); i++) {
            Vec3 p = at.add(jitter(width * 0.6), RANDOM.nextDouble() * 0.5, jitter(width * 0.6));
            f.body(f.look(), 0.9f, 24).setMotion(0, 0.08, 0).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.groundGlow(at, width * 1.2f, f.primary(), 40);
        WorldFx.shockwave(at.add(0, 0.1, 0), width * 2.5f, f.primary(), 16);
        ScreenFx.impact(at, f.primary(), 0.7f, 24);
        f.sound(() -> SoundEvents.WARDEN_EMERGE, at, 1.5f, 0.7f);
    }

    private static void slam(Fx f, Vec3 at, float radius) {
        if (ClientConfig.physicalVfx()) {
            for (int i = 0; i < 14; i++) {
                double a = i * Math.PI * 2 / 14;
                Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
                chunk(f, at.add(out.scale(radius * (0.4 + RANDOM.nextDouble() * 0.5))), out.scale(0.15 + RANDOM.nextDouble() * 0.15).add(0, 0.35, 0),
                        0.15f + RANDOM.nextFloat() * 0.15f);
            }
            Rubble.blast(at, radius * 1.5, 0.35);
        }
        WorldFx.shockwave(at.add(0, 0.1, 0), radius, f.primary(), 12);
        WorldFx.edge(at.add(0, 0.05, 0), radius, f.highlight(), 10);
        AirDistortion.wave(at, radius, 0.8f, true);
        for (int i = 0; i < f.count(24); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2;
            f.body(f.look(), 0.8f, 16).setMotion(Math.cos(a) * 0.25, 0.1 + RANDOM.nextDouble() * 0.1, Math.sin(a) * 0.25)
                    .spawn(f.level, at.x, at.y + 0.2, at.z);
        }
        ScreenFx.impact(at, f.primary(), 0.9f, radius * 4);
    }

    private static void crumble(Fx f, Vec3 at, float width, float height) {
        if (ClientConfig.physicalVfx()) {
            for (int i = 0; i < 20; i++) {
                Vec3 p = at.add(jitter(width * 0.5), RANDOM.nextDouble() * height, jitter(width * 0.5));
                chunk(f, p, new Vec3(jitter(0.15), RANDOM.nextDouble() * 0.1, jitter(0.15)), 0.2f + RANDOM.nextFloat() * 0.2f);
            }
        }
        for (int i = 0; i < f.count(50); i++) {
            Vec3 p = at.add(jitter(width * 0.5), RANDOM.nextDouble() * height, jitter(width * 0.5));
            f.smoke(0x6E6050, 0.8f, 0.55f, 30 + RANDOM.nextInt(20)).setMotion(jitter(0.02), -0.02, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
            if (i % 3 == 0) f.body(f.look(), 0.7f, 20).setMotion(0, -0.05, 0).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.groundGlow(at, width, f.secondary(), 30);
        f.sound(() -> SoundEvents.ROOTED_DIRT_BREAK, at, 1.4f, 0.5f);
    }

    /** A chunk of whatever the ground there is made of. */
    private static void chunk(Fx f, Vec3 at, Vec3 v, float size) {
        BlockPos pos = Rubble.groundBlock(f.level, at);
        BlockState s = f.level.getBlockState(pos);
        if (s.isAir()) return;
        Rubble.throwChunk(f.level, s, pos, at.add(0, 0.2, 0), v, size, 30 + RANDOM.nextInt(30));
    }
}
