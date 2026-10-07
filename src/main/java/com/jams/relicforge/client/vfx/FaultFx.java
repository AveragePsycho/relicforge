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
 * A fault line on the client (rf125, rank.FaultLine), a column at a time. Opening: the blocks the crack takes
 * are thrown up and out to both sides as real chunks (read before the server takes them), dust jets out of the
 * gap and a glow of the relic's colour shows deep in it. Shutting: the walls grind together, dust squeezed up
 * in a sheet and a jolt you feel if you're close.
 */
final class FaultFx {
    private FaultFx() {}

    static void column(Fx f, Vec3 top, Vec3 dir, float width, int depth) {
        if (depth > 0) open(f, top, dir, (int) width, depth);
        else shut(f, top, width, -depth);
    }

    private static void open(Fx f, Vec3 top, Vec3 dir, int width, int depth) {
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
        side = side.normalize();
        int dust = ColorMath.mix(0x8A7C68, f.secondary(), 0.15f);
        for (int w = 0; w < width; w++) {
            Vec3 at = top.add(side.scale(w - (width - 1) / 2.0));
            BlockPos surface = BlockPos.containing(at.x, top.y - 0.5, at.z);
            if (ClientConfig.physicalVfx()) {
                for (int d = 0; d < Math.min(depth, 3); d++) {
                    BlockPos pos = surface.below(d);
                    BlockState s = f.level.getBlockState(pos);
                    if (s.isAir() || RANDOM.nextFloat() < 0.35f * d) continue;
                    // Thrown to whichever side of the line it was on.
                    double lean = (w - (width - 1) / 2.0) + jitter(0.6);
                    Vec3 out = side.scale(Math.signum(lean == 0 ? jitter(1) : lean));
                    Vec3 v = out.scale(0.12 + RANDOM.nextDouble() * 0.18).add(dir.scale(jitter(0.05))).add(0, 0.3 + RANDOM.nextDouble() * 0.3 - d * 0.05, 0);
                    Rubble.throwChunk(f.level, s, pos, Vec3.atCenterOf(pos).add(0, 0.3, 0), v, 0.25f + RANDOM.nextFloat() * 0.25f, 50 + RANDOM.nextInt(40));
                }
            }
            for (int i = 0; i < f.count(3); i++) {
                f.smoke(dust, 0.9f, 0.5f, 26 + RANDOM.nextInt(16)).setMotion(side.x * jitter(0.1), 0.12 + RANDOM.nextDouble() * 0.1, side.z * jitter(0.1))
                        .spawn(f.level, at.x + jitter(0.4), at.y, at.z + jitter(0.4));
            }
        }
        // A glow deep in the gap: the relic's colour, where the ground split.
        Vec3 deep = top.add(0, -depth + 0.6, 0);
        WorldFx.flash(deep, width * 0.9f, f.highlight(), 18);
        for (int i = 0; i < f.count(2); i++) {
            f.debris(f.look(), 0.8f, 18).setMotion(jitter(0.06), 0.25 + RANDOM.nextDouble() * 0.15, jitter(0.06)).spawn(f.level, deep.x, deep.y, deep.z);
        }
        near(top, 0.18f, 5);
    }

    private static void shut(Fx f, Vec3 top, float width, int depth) {
        int dust = ColorMath.mix(0x8A7C68, f.secondary(), 0.15f);
        // Dust squeezed out in a sheet along the seam.
        for (int i = 0; i < f.count(6 + width * 2); i++) {
            Vec3 v = new Vec3(jitter(0.2), 0.08 + RANDOM.nextDouble() * 0.12, jitter(0.2));
            f.smoke(dust, 1.1f, 0.55f, 30 + RANDOM.nextInt(20)).setMotion(v.x, v.y, v.z)
                    .spawn(f.level, top.x + jitter(width * 0.5), top.y, top.z + jitter(width * 0.5));
        }
        for (int i = 0; i < f.count(4); i++) {
            f.debris(f.look(), 0.7f, 16).setMotion(jitter(0.25), 0.2, jitter(0.25)).spawn(f.level, top.x, top.y + 0.1, top.z);
        }
        WorldFx.shockwave(top.add(0, 0.05, 0), width * 0.9f, f.primary(), 10);
        if (ClientConfig.physicalVfx() && RANDOM.nextFloat() < 0.3f) Heave.start(f.level, top, width * 0.9f, 0.35f);
        if (RANDOM.nextFloat() < 0.3f) f.sound(() -> SoundEvents.STONE_BREAK, top, 1.0f, 0.5f);
        near(top, 0.35f, 6);
    }

    /** A jolt for a player standing close to the crack. */
    private static void near(Vec3 at, float power, int ticks) {
        var p = Minecraft.getInstance().player;
        if (p != null && p.position().distanceToSqr(at) < 64) ScreenFx.shake(power, ticks);
    }
}
