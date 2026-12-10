package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.LimbState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Broken and lost limbs swing from their joint like the dead weight they are (Jams playtest 2026-12-10: they held
 * stiff with a fixed sway). One damped pendulum a limb, two ways (fore-aft and side to side), pushed by how the body
 * moves: speeding up swings it back, stopping throws it forward, walking trails it a little and kicks it each step,
 * turning flings it out. Client only, per creature, stepped by the frame's own time so it's smooth at any frame rate.
 */
final class GoreDangle {
    private GoreDangle() {}

    /** Spring back to hanging, damping, and the pushes from the body (all per tick). */
    static final float SPRING = 0.22f, DAMP = 0.16f, SPEED_UP = 2.5f, TRAIL = 2.2f, STEP = 0.10f, TURN = 0.4f, MAX = 1.3f;

    private static final class Swing {
        final float[] a = new float[LimbState.MAX * 4];
        float last = Float.NaN, lastFwd, lastSide;
    }

    private static final Map<LivingEntity, Swing> SWINGS = new WeakHashMap<>();

    /**
     * Steps the creature's pendulums to {@code age} (ticks + partial) and returns them: for limb i, {@code [i*4]} is
     * its swing back (+) and forward (-), {@code [i*4+2]} its swing out to the creature's right (+), radians.
     */
    static float[] step(LivingEntity e, float age, float partial, float walkPhase, float walkAmount) {
        Swing s = SWINGS.computeIfAbsent(e, k -> new Swing());
        float dt = Float.isNaN(s.last) ? 0 : Mth.clamp(age - s.last, 0, 3);
        s.last = age;
        // The body's motion, along its facing and across it, blocks a tick.
        double vx = e.getX() - e.xo, vz = e.getZ() - e.zo;
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot) * Mth.DEG_TO_RAD;
        float fwd = (float) (-vx * Mth.sin(yaw) + vz * Mth.cos(yaw));
        float side = (float) (vx * Mth.cos(yaw) + vz * Mth.sin(yaw));
        float turn = Mth.wrapDegrees(e.yBodyRot - e.yBodyRotO) * Mth.DEG_TO_RAD;
        if (dt <= 0) return s.a;
        float accFwd = (fwd - s.lastFwd) / Math.max(dt, 1e-3f), accSide = (side - s.lastSide) / Math.max(dt, 1e-3f);
        s.lastFwd = fwd;
        s.lastSide = side;
        float kick = STEP * walkAmount * Mth.sin(walkPhase * 2);
        int steps = Math.max(1, (int) Math.ceil(dt / 0.5f));
        float h = dt / steps;
        for (int n = 0; n < steps; n++) {
            for (int i = 0; i < LimbState.MAX; i++) {
                int b = i * 4;
                float phase = i * 0.9f;
                // Fore-aft: trails behind a walking body, swings back as it speeds up, forward as it stops.
                float fx = -SPRING * (s.a[b] - fwd * TRAIL) - DAMP * s.a[b + 1] + accFwd * SPEED_UP + kick * Mth.cos(walkPhase + phase);
                // Side to side: flung out of a turn, swung by a sideways step.
                float fz = -SPRING * s.a[b + 2] - DAMP * s.a[b + 3] + turn * TURN + accSide * SPEED_UP * 0.6f;
                s.a[b + 1] += fx * h;
                s.a[b] = Mth.clamp(s.a[b] + s.a[b + 1] * h, -MAX, MAX);
                s.a[b + 3] += fz * h;
                s.a[b + 2] = Mth.clamp(s.a[b + 2] + s.a[b + 3] * h, -MAX, MAX);
            }
        }
        return s.a;
    }
}
