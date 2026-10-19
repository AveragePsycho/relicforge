package com.jams.relicforge.core.exo;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Exosuit looks like, as boxes on a humanoid's model parts (client.exo.ExoLayer draws them; tests and the
 * preview tool read them too). Coordinates are model pixels in each part's own space, as a humanoid model has them: the
 * front faces -z and y runs down; the body's top is y 0, an arm's shoulder pivot is its origin (the right arm hangs from
 * x -5 on the body, so its own x runs -3 to 1), a leg's hip is its origin. +x is the model's left.
 *
 * <p>The frame (the bare suit) is always there: a collar, a spine, a belt, bracers and shin guards in gunmetal with a
 * stripe of the relic's colour. Each fitted module adds its own boxes in its slot.
 */
public final class ExoMesh {
    private ExoMesh() {}

    public enum Part { BODY, ARM_R, ARM_L, LEG_R, LEG_L }

    /** How a box is coloured: the frame's gunmetal, the relic's paint, the module's colour, or its full-bright glow. */
    public enum Tone { FRAME, PAINT, MODULE, GLOW, DARK }

    /** One box: on a part, from (x0, y0, z0) to (x1, y1, z1) in pixels; module is the module's ordinal (-1 for the frame). */
    public record Box(Part part, float x0, float y0, float z0, float x1, float y1, float z1, Tone tone, int module) {
        public Box {
            if (x1 < x0 || y1 < y0 || z1 < z0) throw new IllegalArgumentException("inside-out box");
        }

        /** The same box mirrored to the model's other side (x negated), on {@code to}. */
        public Box mirrored(Part to) {
            return new Box(to, -x1, y0, z0, -x0, y1, z1, tone, module);
        }
    }

    /** Hover height of a drone above where it's drawn, in pixels, at animation time {@code t} (ticks). */
    public static float droneBob(float t) {
        return (float) Math.sin(t * 0.12) * 0.8f;
    }

    /**
     * Every box for a suit with {@code modules} in its slots (by {@link ExoSlot} ordinal, the module's ordinal or -1).
     */
    public static List<Box> boxes(int[] modules) {
        List<Box> out = new ArrayList<>();
        frame(out);
        for (ExoSlot s : ExoSlot.values()) {
            int m = s.ordinal() < modules.length ? modules[s.ordinal()] : -1;
            if (m < 0 || m >= ExoModule.values().length) continue;
            module(out, s, ExoModule.values()[m]);
        }
        return out;
    }

    private static void box(List<Box> out, Part p, float x0, float y0, float z0, float x1, float y1, float z1, Tone tone, int module) {
        out.add(new Box(p, x0, y0, z0, x1, y1, z1, tone, module));
    }

    /**
     * A box on the right arm or leg and its mirror on the left: a humanoid's left limbs are its right ones with x negated
     * (the right arm's box runs x -3 to 1, the left's -1 to 3), so the outer side is -x on the right and +x on the left.
     */
    private static void pair(List<Box> out, Part right, Part left, float x0, float y0, float z0, float x1, float y1, float z1, Tone tone, int module) {
        Box b = new Box(right, x0, y0, z0, x1, y1, z1, tone, module);
        out.add(b);
        out.add(b.mirrored(left));
    }

    private static void frame(List<Box> out) {
        // Collar and yoke.
        box(out, Part.BODY, -4.4f, -0.4f, -2.45f, 4.4f, 1.3f, 2.45f, Tone.FRAME, -1);
        // Spine: a plate down the back with a painted stripe.
        box(out, Part.BODY, -2.6f, 1.0f, 2.0f, 2.6f, 10.5f, 2.8f, Tone.FRAME, -1);
        box(out, Part.BODY, -0.6f, 1.6f, 2.8f, 0.6f, 9.8f, 3.0f, Tone.PAINT, -1);
        // Belt, with a buckle in the relic's colour.
        box(out, Part.BODY, -4.35f, 9.9f, -2.4f, 4.35f, 11.4f, 2.4f, Tone.FRAME, -1);
        box(out, Part.BODY, -1.1f, 10.1f, -2.6f, 1.1f, 11.2f, -2.4f, Tone.PAINT, -1);
        // Bracers.
        pair(out, Part.ARM_R, Part.ARM_L, -3.45f, 6.2f, -2.45f, 1.45f, 9.6f, 2.45f, Tone.FRAME, -1);
        pair(out, Part.ARM_R, Part.ARM_L, -3.55f, 7.4f, -1.0f, -3.45f, 8.4f, 1.0f, Tone.PAINT, -1);
        // Shin guards and knees.
        pair(out, Part.LEG_R, Part.LEG_L, -2.45f, 6.6f, -2.6f, 2.45f, 11.2f, -1.9f, Tone.FRAME, -1);
        pair(out, Part.LEG_R, Part.LEG_L, -1.2f, 5.2f, -2.8f, 1.2f, 6.8f, -2.2f, Tone.PAINT, -1);
        // Boot cuffs.
        pair(out, Part.LEG_R, Part.LEG_L, -2.5f, 11.0f, -2.55f, 2.5f, 12.2f, 2.55f, Tone.FRAME, -1);
    }

    private static void module(List<Box> out, ExoSlot slot, ExoModule m) {
        int id = m.ordinal();
        switch (m) {
            case PLATING -> {
                if (slot == ExoSlot.CHEST) {
                    box(out, Part.BODY, -4.5f, 1.0f, -3.0f, 4.5f, 7.6f, -2.0f, Tone.MODULE, id);
                    box(out, Part.BODY, -3.4f, 7.6f, -2.8f, 3.4f, 9.8f, -2.0f, Tone.MODULE, id);
                    box(out, Part.BODY, -0.5f, 1.6f, -3.15f, 0.5f, 7.0f, -3.0f, Tone.PAINT, id);
                } else if (slot == ExoSlot.ARMS) {
                    pair(out, Part.ARM_R, Part.ARM_L, -3.8f, -2.7f, -2.7f, 1.6f, 2.6f, 2.7f, Tone.MODULE, id);
                    pair(out, Part.ARM_R, Part.ARM_L, -3.9f, -1.0f, -1.2f, -3.8f, 1.6f, 1.2f, Tone.PAINT, id);
                } else {
                    pair(out, Part.LEG_R, Part.LEG_L, -2.6f, 0.4f, -2.75f, 2.6f, 5.4f, -1.9f, Tone.MODULE, id);
                    pair(out, Part.LEG_R, Part.LEG_L, -2.75f, 0.4f, -2.0f, -2.4f, 5.4f, 2.0f, Tone.MODULE, id);
                }
            }
            case SERVOS -> {
                // Pistons down the outside of each leg, a glowing joint at the knee.
                pair(out, Part.LEG_R, Part.LEG_L, -3.2f, 1.0f, -0.7f, -2.3f, 10.5f, 0.7f, Tone.MODULE, id);
                pair(out, Part.LEG_R, Part.LEG_L, -3.5f, 5.3f, -1.0f, -2.2f, 6.7f, 1.0f, Tone.GLOW, id);
                pair(out, Part.LEG_R, Part.LEG_L, -2.0f, 10.4f, 1.9f, 2.0f, 12.0f, 2.9f, Tone.MODULE, id);
            }
            case SHIELD -> {
                // On the left forearm, broad and tall.
                box(out, Part.ARM_L, 3.0f, 0.5f, -3.8f, 3.8f, 11.0f, 3.8f, Tone.MODULE, id);
                box(out, Part.ARM_L, 3.8f, 2.5f, -0.6f, 4.0f, 9.0f, 0.6f, Tone.GLOW, id);
                box(out, Part.ARM_L, 2.6f, 4.5f, -1.0f, 3.0f, 7.0f, 1.0f, Tone.FRAME, id);
            }
            case HEAT_SINK -> {
                if (slot == ExoSlot.CHEST) {
                    for (int i = 0; i < 4; i++) {
                        float x = -3.0f + i * 1.8f;
                        box(out, Part.BODY, x, 7.8f, -3.1f, x + 0.6f, 9.6f, -2.0f, Tone.MODULE, id);
                    }
                    box(out, Part.BODY, -3.3f, 8.2f, -2.2f, 3.3f, 9.2f, -2.05f, Tone.GLOW, id);
                } else {
                    for (int i = 0; i < 3; i++) {
                        float y = 2.0f + i * 2.6f;
                        box(out, Part.BODY, -4.2f, y, 2.8f, 4.2f, y + 0.6f, 4.6f, Tone.MODULE, id);
                    }
                    box(out, Part.BODY, -0.4f, 1.5f, 2.9f, 0.4f, 8.8f, 4.0f, Tone.GLOW, id);
                }
            }
            case BLADE -> {
                // Wrist blades running past each fist.
                pair(out, Part.ARM_R, Part.ARM_L, -3.9f, 5.0f, -0.35f, -3.4f, 14.5f, 0.35f, Tone.MODULE, id);
                pair(out, Part.ARM_R, Part.ARM_L, -4.0f, 9.5f, -0.15f, -3.9f, 14.3f, 0.15f, Tone.GLOW, id);
            }
            case DRONE -> {
                // A small drone hovering beside the shoulder (or behind the head), its eye lit.
                float x0, y0 = -6.5f, z0;
                if (slot == ExoSlot.BACK) {
                    x0 = -1.5f;
                    z0 = 4.0f;
                } else {
                    x0 = slot == ExoSlot.SHOULDER_R ? -9.5f : 6.5f;
                    z0 = -1.5f;
                }
                box(out, Part.BODY, x0, y0, z0, x0 + 3f, y0 + 2.2f, z0 + 3f, Tone.MODULE, id);
                box(out, Part.BODY, x0 + 0.9f, y0 + 0.6f, z0 - 0.2f, x0 + 2.1f, y0 + 1.6f, z0, Tone.GLOW, id);
                box(out, Part.BODY, x0 - 0.8f, y0 - 0.3f, z0 + 1.2f, x0 + 3.8f, y0, z0 + 1.8f, Tone.FRAME, id);
            }
            case THRUSTERS -> {
                for (float x : new float[] {-3.7f, 1.2f}) {
                    box(out, Part.BODY, x, 0.8f, 2.8f, x + 2.5f, 8.6f, 5.3f, Tone.MODULE, id);
                    box(out, Part.BODY, x + 0.2f, 8.6f, 3.0f, x + 2.3f, 10.0f, 5.1f, Tone.FRAME, id);
                    box(out, Part.BODY, x + 0.5f, 10.0f, 3.3f, x + 2.0f, 10.4f, 4.8f, Tone.GLOW, id);
                }
            }
            case BEAM -> {
                box(out, Part.BODY, -1.8f, 2.2f, -3.7f, 1.8f, 5.8f, -2.3f, Tone.FRAME, id);
                box(out, Part.BODY, -1.1f, 2.9f, -3.95f, 1.1f, 5.1f, -3.7f, Tone.GLOW, id);
            }
            case LAUNCHER -> {
                float sx = slot == ExoSlot.SHOULDER_R ? -1 : 1;
                float a = 4.0f * sx, b = 8.6f * sx;
                box(out, Part.BODY, Math.min(a, b), -4.2f, -2.6f, Math.max(a, b), -0.4f, 2.6f, Tone.MODULE, id);
                // Three tube mouths on its front.
                for (int i = 0; i < 3; i++) {
                    float cx = (4.9f + i * 1.3f) * sx;
                    box(out, Part.BODY, Math.min(cx, cx + 0.8f * sx), -3.3f, -2.75f, Math.max(cx, cx + 0.8f * sx), -1.3f, -2.6f, Tone.DARK, id);
                }
                box(out, Part.BODY, Math.min(a, b), -0.4f, -1.6f, Math.max(a, b), 0.2f, 1.6f, Tone.FRAME, id);
            }
        }
    }
}
