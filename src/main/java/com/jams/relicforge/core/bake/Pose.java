package com.jams.relicforge.core.bake;

/**
 * Poses a baked body from its clips (horde rework W1): part world matrices for one frame, with no allocation and no
 * lookups, for a thousand bodies a frame.
 *
 * <p>Each part: {@code world[part] = world[parent] * base[part] * R(restRot + offsets)}, where {@code base} is the
 * part's link from its parent part (welded bones folded in) times the translation to its pivot, and the rotation turns
 * Z, then Y, then X as Mat4.rotate and Minecraft's model parts do. The root's world is first moved by the clips' root
 * channel (a dip, a pitch onto the ground). Output: 12 floats per part, a 3x4 row-major matrix in pixels, body space
 * (Y up, front -Z), the same frames BodyPose.fk gives.
 */
public final class Pose {
    private Pose() {}

    /** The most the head turns to look, degrees: yaw and pitch. */
    public static final float LOOK_YAW = 60, LOOK_PITCH = 40;

    /**
     * World matrices of every part: clip {@code a} at phase {@code pa} blended with clip {@code b} at {@code pb} by
     * {@code blend} (0 = all a), plus an additive one-shot (clip {@code c} at {@code pc}, weight {@code wc}; pass c = -1
     * for none), and the head's look (Minecraft's netHeadYaw / headPitch, degrees; clamped). Phases run 0..1 (a loop
     * wraps; a one-shot clamps). {@code out} holds at least {@code parts * 12} floats.
     */
    public static void compute(BakedBody body, ClipSet clips, int a, float pa, int b, float pb, float blend,
                               int c, float pc, float wc, float headYaw, float headPitch, float[] out) {
        compute(body, clips, a, pa, b, pb, blend, c, pc, wc, headYaw, headPitch, 1, out);
    }

    /**
     * As above, with the looping clips' root roll and yaw scaled by {@code sway} (ClipPick.sway: a quick cadence rocks
     * less, or the side to side runs several times a second and reads as stutter). One-shots keep theirs.
     */
    public static void compute(BakedBody body, ClipSet clips, int a, float pa, int b, float pb, float blend,
                               int c, float pc, float wc, float headYaw, float headPitch, float sway, float[] out) {
        compute(body, clips, a, pa, b, pb, blend, c, pc, wc, headYaw, headPitch, sway, pa, pb, out);
    }

    /**
     * As above, the legs at their own phases {@code legPa} / {@code legPb} (ClipPick: the stride warp that keeps the
     * standing foot on the ground runs the legs quick through each change of feet; the rest of the body keeps an even
     * phase, or the whole body leapt there and read as stutter, Jams's playtest 2026-12-20).
     */
    public static void compute(BakedBody body, ClipSet clips, int a, float pa, int b, float pb, float blend,
                               int c, float pc, float wc, float headYaw, float headPitch, float sway, float legPa, float legPb,
                               float[] out) {
        final int parts = body.parts, frames = clips.frames;
        // How much of the arm carriage to take back: the weight of the clips playing that use the arms.
        final float[] carry = body.carry;
        float back = 0;
        if (carry != null) {
            if (ClipSet.usesArms(a)) back += 1 - blend;
            if (ClipSet.usesArms(b)) back += blend;
            if (c >= 0 && wc != 0 && ClipSet.usesArms(c)) back += wc;
            if (back > 1) back = 1;
        }
        // Keyframes and weights for each clip.
        int a0, a1, b0, b1, c0 = 0, c1 = 0;
        float aw, bw, cw = 0;
        {
            float f = frame(clips, a, pa);
            a0 = (int) f;
            aw = f - a0;
            a1 = next(clips, a, a0);
            f = frame(clips, b, pb);
            b0 = (int) f;
            bw = f - b0;
            b1 = next(clips, b, b0);
            if (c >= 0 && wc != 0) {
                f = frame(clips, c, pc);
                c0 = (int) f;
                cw = f - c0;
                c1 = next(clips, c, c0);
            } else {
                c = -1;
            }
        }
        final float[] rot = clips.rot, root = clips.root, cb = clips.base, rest = body.restRot, base = body.base;
        final int[] parent = body.parent;
        final int stride = parts * 3;
        final int ra0 = (a * frames + a0) * stride, ra1 = (a * frames + a1) * stride;
        final int rb0 = (b * frames + b0) * stride, rb1 = (b * frames + b1) * stride;
        final int rc0 = c < 0 ? 0 : (c * frames + c0) * stride, rc1 = c < 0 ? 0 : (c * frames + c1) * stride;
        // The legs' keyframes (the same as the body's unless their phase differs).
        int la0 = a0, la1 = a1, lb0 = b0, lb1 = b1;
        float law = aw, lbw = bw;
        if (legPa != pa) {
            float f = frame(clips, a, legPa);
            la0 = (int) f;
            law = f - la0;
            la1 = next(clips, a, la0);
        }
        if (legPb != pb) {
            float f = frame(clips, b, legPb);
            lb0 = (int) f;
            lbw = f - lb0;
            lb1 = next(clips, b, lb0);
        }
        final int lra0 = (a * frames + la0) * stride, lra1 = (a * frames + la1) * stride;
        final int lrb0 = (b * frames + lb0) * stride, lrb1 = (b * frames + lb1) * stride;
        final int head = body.headPart;
        final float yaw = clamp(headYaw, LOOK_YAW), pitch = clamp(headPitch, LOOK_PITCH);
        // The body's room for the clips' trunk turns (TrunkRoom): the loop pair's share and the one-shot's.
        final float[] ts = body.trunkScale;
        final float tsLoop = ts == null ? 1 : ts[a] + (ts[b] - ts[a]) * blend, tsShot = ts == null || c < 0 ? 1 : ts[c];
        final byte[] role = body.role;
        for (int p = 0; p < parts; p++) {
            int k = p * 3;
            byte r = role[p];
            boolean leg = r >= BakedBody.LEG_UPPER_L && r <= BakedBody.LEG_LOWER_R;
            int ka0 = leg ? lra0 : ra0, ka1 = leg ? lra1 : ra1, kb0 = leg ? lrb0 : rb0, kb1 = leg ? lrb1 : rb1;
            float wa = leg ? law : aw, wb = leg ? lbw : bw;
            float x = blendAngle(rot, ka0 + k, ka1 + k, wa, kb0 + k, kb1 + k, wb, blend);
            float y = blendAngle(rot, ka0 + k + 1, ka1 + k + 1, wa, kb0 + k + 1, kb1 + k + 1, wb, blend);
            float z = blendAngle(rot, ka0 + k + 2, ka1 + k + 2, wa, kb0 + k + 2, kb1 + k + 2, wb, blend);
            boolean trunk = ts != null && (role[p] == BakedBody.TORSO || role[p] == BakedBody.CHEST);
            if (trunk) {
                x = cb[k] + (x - cb[k]) * tsLoop;
                y = cb[k + 1] + (y - cb[k + 1]) * tsLoop;
                z = cb[k + 2] + (z - cb[k + 2]) * tsLoop;
            }
            if (c >= 0) {
                float w1 = trunk ? wc * tsShot : wc;
                x += w1 * (lerpAngle(rot[rc0 + k], rot[rc1 + k], cw) - cb[k]);
                y += w1 * (lerpAngle(rot[rc0 + k + 1], rot[rc1 + k + 1], cw) - cb[k + 1]);
                z += w1 * (lerpAngle(rot[rc0 + k + 2], rot[rc1 + k + 2], cw) - cb[k + 2]);
            }
            if (p == head) {
                // As BodyAnimator turns a head: Minecraft's pitch is + looking down and our model space is upside down
                // from its, so both turns change sign.
                y -= yaw;
                x -= pitch * 0.85f;
            }
            x += rest[k];
            y += rest[k + 1];
            z += rest[k + 2];
            if (back != 0) {
                x -= back * carry[k];
                y -= back * carry[k + 1];
                z -= back * carry[k + 2];
            }
            // R = Rz(z) * Ry(y) * Rx(x).
            float sx = sin(x), cx = cos(x), sy = sin(y), cy = cos(y), sz = sin(z), cz = cos(z);
            float r00 = cz * cy, r01 = -sz * cx + cz * sy * sx, r02 = sz * sx + cz * sy * cx;
            float r10 = sz * cy, r11 = cz * cx + sz * sy * sx, r12 = -cz * sx + sz * sy * cx;
            float r20 = -sy, r21 = cy * sx, r22 = cy * cx;
            // L = base * R (base is a 3x4 with a translation; R has none).
            int bo = p * 12;
            float b00 = base[bo], b01 = base[bo + 1], b02 = base[bo + 2], b03 = base[bo + 3];
            float b10 = base[bo + 4], b11 = base[bo + 5], b12 = base[bo + 6], b13 = base[bo + 7];
            float b20 = base[bo + 8], b21 = base[bo + 9], b22 = base[bo + 10], b23 = base[bo + 11];
            float l00 = b00 * r00 + b01 * r10 + b02 * r20, l01 = b00 * r01 + b01 * r11 + b02 * r21, l02 = b00 * r02 + b01 * r12 + b02 * r22;
            float l10 = b10 * r00 + b11 * r10 + b12 * r20, l11 = b10 * r01 + b11 * r11 + b12 * r21, l12 = b10 * r02 + b11 * r12 + b12 * r22;
            float l20 = b20 * r00 + b21 * r10 + b22 * r20, l21 = b20 * r01 + b21 * r11 + b22 * r21, l22 = b20 * r02 + b21 * r12 + b22 * r22;
            int pp = parent[p];
            if (pp < 0) {
                // The root: moved by the clips' root channel first (T(0, y, 0) * Rz(roll) * Ry(yaw) * Rx(pitch)).
                int qa0 = (a * frames + a0) * 4, qa1 = (a * frames + a1) * 4, qb0 = (b * frames + b0) * 4, qb1 = (b * frames + b1) * 4;
                float dy = lerp(lerp(root[qa0], root[qa1], aw), lerp(root[qb0], root[qb1], bw), blend);
                float rp = blendAngle(root, qa0 + 1, qa1 + 1, aw, qb0 + 1, qb1 + 1, bw, blend);
                float rr = blendAngle(root, qa0 + 2, qa1 + 2, aw, qb0 + 2, qb1 + 2, bw, blend) * sway;
                float ry = blendAngle(root, qa0 + 3, qa1 + 3, aw, qb0 + 3, qb1 + 3, bw, blend) * sway;
                if (c >= 0) {
                    int qc0 = (c * frames + c0) * 4, qc1 = (c * frames + c1) * 4;
                    dy += wc * lerp(root[qc0], root[qc1], cw);
                    rp += wc * lerpAngle(root[qc0 + 1], root[qc1 + 1], cw);
                    rr += wc * lerpAngle(root[qc0 + 2], root[qc1 + 2], cw);
                    ry += wc * lerpAngle(root[qc0 + 3], root[qc1 + 3], cw);
                }
                if (dy == 0 && rp == 0 && rr == 0 && ry == 0) {
                    set(out, bo, l00, l01, l02, b03, l10, l11, l12, b13, l20, l21, l22, b23);
                } else {
                    float px = sin(rp), qx = cos(rp), py = sin(ry), qy = cos(ry), pz = sin(rr), qz = cos(rr);
                    float m00 = qz * qy, m01 = -pz * qx + qz * py * px, m02 = pz * px + qz * py * qx;
                    float m10 = pz * qy, m11 = qz * qx + pz * py * px, m12 = -qz * px + pz * py * qx;
                    float m20 = -py, m21 = qy * px, m22 = qy * qx;
                    mul(out, bo, m00, m01, m02, 0, m10, m11, m12, dy, m20, m21, m22, 0,
                            l00, l01, l02, b03, l10, l11, l12, b13, l20, l21, l22, b23);
                }
            } else {
                int po = pp * 12;
                mul(out, bo, out[po], out[po + 1], out[po + 2], out[po + 3], out[po + 4], out[po + 5], out[po + 6], out[po + 7],
                        out[po + 8], out[po + 9], out[po + 10], out[po + 11],
                        l00, l01, l02, b03, l10, l11, l12, b13, l20, l21, l22, b23);
            }
        }
    }

    /** One clip held at one phase (no blend, no one-shot, no look). */
    public static void compute(BakedBody body, ClipSet clips, int clip, float phase, float[] out) {
        compute(body, clips, clip, phase, clip, phase, 0, -1, 0, 0, 0, 0, out);
    }

    /** The fractional keyframe of {@code phase} in a clip. */
    private static float frame(ClipSet clips, int clip, float phase) {
        int n = clips.frames;
        if (clips.loops(clip)) {
            float f = (phase - (float) Math.floor(phase)) * n;
            return f >= n ? 0 : f;
        }
        float t = phase <= 0 ? 0 : phase >= 1 ? 1 : phase;
        float f = t * (n - 1);
        return f >= n - 1 ? n - 1 - 1e-6f : f;
    }

    private static int next(ClipSet clips, int clip, int f) {
        int n = clips.frames;
        return clips.loops(clip) ? (f + 1 == n ? 0 : f + 1) : Math.min(f + 1, n - 1);
    }

    private static float blendAngle(float[] v, int a0, int a1, float aw, int b0, int b1, float bw, float blend) {
        float x = lerpAngle(v[a0], v[a1], aw);
        if (blend == 0) return x;
        float y = lerpAngle(v[b0], v[b1], bw);
        return x + blend * wrap(y - x);
    }

    /** Linear between two angles, the shortest way round (degrees). */
    static float lerpAngle(float a, float b, float t) {
        return t == 0 ? a : a + t * wrap(b - a);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** An angle difference brought into -180..180. */
    static float wrap(float d) {
        if (d > 180 || d < -180) d -= 360 * (float) Math.floor((d + 180) / 360);
        return d;
    }

    private static float clamp(float v, float lim) {
        return v < -lim ? -lim : v > lim ? lim : v;
    }

    private static void set(float[] o, int i, float a, float b, float c, float d, float e, float f, float g, float h,
                            float j, float k, float l, float m) {
        o[i] = a; o[i + 1] = b; o[i + 2] = c; o[i + 3] = d;
        o[i + 4] = e; o[i + 5] = f; o[i + 6] = g; o[i + 7] = h;
        o[i + 8] = j; o[i + 9] = k; o[i + 10] = l; o[i + 11] = m;
    }

    /** out[i..] = P * L, both 3x4 affine (the implied last row 0 0 0 1). P may alias nothing in out[i..]. */
    private static void mul(float[] o, int i,
                            float p00, float p01, float p02, float p03, float p10, float p11, float p12, float p13,
                            float p20, float p21, float p22, float p23,
                            float l00, float l01, float l02, float l03, float l10, float l11, float l12, float l13,
                            float l20, float l21, float l22, float l23) {
        o[i] = p00 * l00 + p01 * l10 + p02 * l20;
        o[i + 1] = p00 * l01 + p01 * l11 + p02 * l21;
        o[i + 2] = p00 * l02 + p01 * l12 + p02 * l22;
        o[i + 3] = p00 * l03 + p01 * l13 + p02 * l23 + p03;
        o[i + 4] = p10 * l00 + p11 * l10 + p12 * l20;
        o[i + 5] = p10 * l01 + p11 * l11 + p12 * l21;
        o[i + 6] = p10 * l02 + p11 * l12 + p12 * l22;
        o[i + 7] = p10 * l03 + p11 * l13 + p12 * l23 + p13;
        o[i + 8] = p20 * l00 + p21 * l10 + p22 * l20;
        o[i + 9] = p20 * l01 + p21 * l11 + p22 * l21;
        o[i + 10] = p20 * l02 + p21 * l12 + p22 * l22;
        o[i + 11] = p20 * l03 + p21 * l13 + p22 * l23 + p23;
    }

    // Sine and cosine of degrees from a table of 4096 steps a turn, linearly between (error under 3e-7: as exact as
    // the floats they feed, and several times quicker than Math.sin).
    private static final int STEPS = 4096, MASK = STEPS - 1, QUARTER_STEPS = STEPS / 4;
    private static final float PER_DEGREE = STEPS / 360f;
    private static final float[] SIN = new float[STEPS + 1];

    static {
        for (int i = 0; i <= STEPS; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2 / STEPS);
    }

    public static float sin(float deg) {
        float f = deg * PER_DEGREE;
        int i = (int) f;
        if (f < i) i--;
        float t = f - i;
        i &= MASK;
        return SIN[i] + (SIN[i + 1] - SIN[i]) * t;
    }

    public static float cos(float deg) {
        float f = deg * PER_DEGREE + QUARTER_STEPS;
        int i = (int) f;
        if (f < i) i--;
        float t = f - i;
        i &= MASK;
        return SIN[i] + (SIN[i + 1] - SIN[i]) * t;
    }
}
