package com.jams.relicforge.core.crowd.hero;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.AgentEvents;

/**
 * The hero layer's posing (horde rework W6): the nearest {@link #MAX_HEROES} crowd bodies within {@link #HERO_R} blocks
 * get feet planted on the ground under them, arms and head kept out of walls and a lunge that reaches for its prey,
 * all laid analytically over the baked clip's pose. Block lookups happen once a client tick ({@link #tick}, through
 * {@link Blocks}); frames only ease toward what the tick found and turn parts. No allocation.
 *
 * <p>Foot planting: each leg's sole is moved by the ground's height under it (raised up to {@link #RAISE_MAX}, lowered
 * up to {@link #LOWER_MAX} blocks; past that the clip is left alone), weighted by how planted the clip has the foot
 * (within 1 px of its standing height: all; 3 px up: none), so a swinging foot isn't pinned. The hips drop by the lower
 * foot's deficit, then both legs solve ({@link LegIk}). A body standing on a crowd pile (well above the blocks under
 * it) plants on its own height. Crawling, climbing and falling bodies are left to their clips.
 */
public final class HeroSet implements ArmClear.Probe {
    public static final int MAX_HEROES = 8;
    public static final float HERO_R = 12;
    /** Rigs kept: heroes, and a few that just left (their eased state carries over if they come back at once). */
    static final int RIGS = 12;
    public static final float RAISE_MAX = 0.6f, LOWER_MAX = 0.4f;
    /** The most the hips come down past the lower foot's deficit so a foot lands without a locked knee (body px). */
    public static final float EXTRA_DROP = 2;
    /** Past the range, the correction fades out over this many blocks (no pop at the line). */
    static final float RANGE_FADE = 0.1f;
    /** Ground eases toward what the tick found at this share a tick. */
    static final float GROUND_EASE = 0.5f;
    /** A body this far above the blocks under its middle stands on a pile (blocks). */
    static final double PILE_ABOVE = 0.3;
    /** Lunge reach: arms aim at the prey's chest, turned at most this far from the clip's aim (degrees). */
    public static final float REACH_MAX = 35;
    public static final double PREY_R = 3.5;
    /** A rig not seen for this many ticks is freed. */
    static final float FORGET_TICKS = 20;

    /** World lookups for the client tick (the client's level; fakes in tests). */
    public interface Blocks {
        /** Top of the highest collision box at or below y, at most {@code down} blocks down; NaN if none. */
        double ground(double x, double y, double z, double down);

        /** Whether the point is inside a block's collision. */
        boolean solid(double x, double y, double z);

        /** The chest of the nearest player within r blocks into out3; false if none. */
        boolean prey(double x, double y, double z, double r, double[] out3);
    }

    private final HeroRig[] rigs = new HeroRig[RIGS];
    private final float[] s3 = new float[3], r9 = new float[9], scratchWorld = new float[16 * 12];
    private final double[] w3 = new double[3];
    private final float[] p6 = new float[6];
    private int count;
    private float now;
    private Blocks probeBlocks;
    private HeroRig probeRig;
    /** Heroes posed last frame (for counters). */
    public int heroes;

    public HeroSet() {
        for (int i = 0; i < RIGS; i++) {
            rigs[i] = new HeroRig();
            rigs[i].free();
        }
    }

    /** Start of a frame (not the shadow pass). */
    public void begin(float t) {
        heroes = count;
        count = 0;
        now = t;
    }

    /** Whether an agent was a hero within the last {@code ticks}. */
    public boolean isHero(int agentId, float ticks) {
        for (HeroRig r : rigs) if (r.agentId == agentId && now - r.lastT <= ticks) return true;
        return false;
    }

    /** The rig of an agent, or null. */
    public HeroRig rig(int agentId) {
        for (HeroRig r : rigs) if (r.agentId == agentId) return r;
        return null;
    }

    /**
     * After Pose, for a body drawn at full detail: if it is one of this frame's heroes, turns its parts in {@code world}
     * (body pixels). {@code clip}: the clip that leads its pose. Returns false (and touches nothing) if it isn't a hero.
     */
    public boolean adjust(CrowdBodies b, int slot, BakedBody body, float[] world, int clip, float t) {
        if (count >= MAX_HEROES || b.d2[slot] > HERO_R * HERO_R || body.standIn || body.parts > 16) return false;
        HeroRig r = take(b.id[slot]);
        count++;
        float dt = Float.isNaN(r.lastT) ? 0 : Math.max(0, Math.min(2, t - r.lastT));
        r.lastT = t;
        if (r.body != body) r.setup(body, scratchWorld, s3);
        r.ax = b.px[slot];
        r.ay = b.py[slot];
        r.az = b.pz[slot];
        r.yaw = b.pyaw[slot];
        r.scale = body.scale;
        int lost = b.lost[slot];
        boolean dead = !Float.isNaN(b.dieAt[slot]);

        // 1. Feet.
        r.drop = 0;
        r.legsDrawn = false;
        boolean legsFree = !dead && clip != ClipSet.CRAWL && clip != ClipSet.CLIMB && clip != ClipSet.FALL
                && clip != ClipSet.CLAMBER && clip != ClipSet.CLAW_CRAWL;
        float pxPerBlock = 16f / body.scale;
        boolean pile = !Double.isNaN(r.centreT) && r.ay - r.centreT > PILE_ABOVE;
        float dL = 0, dR = 0;
        for (int f = 0; f < 2; f++) {
            double g = r.groundT[f];
            if (Double.isNaN(r.groundE[f])) r.groundE[f] = g;
            else if (!Double.isNaN(g)) r.groundE[f] += (g - r.groundE[f]) * Math.min(1, dt * GROUND_EASE);
            if (r.legL[f] < 0 || r.legU[f] < 0) continue;
            Rigid.point(world, r.legL[f], r.sole[f * 3], r.sole[f * 3 + 1], r.sole[f * 3 + 2], r.pSole, f * 3);
            r.legsDrawn = true;
            if (!legsFree || pile || Double.isNaN(r.groundE[f]) || (lost & (f == 0 ? AgentEvents.LOST_LEG_L : AgentEvents.LOST_LEG_R)) != 0) continue;
            float d = (float) (r.groundE[f] - r.ay);
            float reach = d > RAISE_MAX ? 1 - (d - RAISE_MAX) / RANGE_FADE : d < -LOWER_MAX ? 1 - (-LOWER_MAX - d) / RANGE_FADE : 1;
            if (reach <= 0) continue;
            float planted = 1 - (r.pSole[f * 3 + 1] - r.soleLow[f] - 1) / 2;
            planted = planted < 0 ? 0 : planted > 1 ? 1 : planted;
            float px = d * pxPerBlock * reach * planted;
            if (f == 0) dL = px; else dR = px;
        }
        float drop = Math.max(0, -Math.min(dL, dR));
        if (drop > 0) Rigid.lower(world, r.parts, drop);
        // A foot that can't reach its ground with the knee bent at least MIN_FLEX: the hips come down a little more
        // (at most EXTRA_DROP) rather than the knee locking straight or bending back.
        float extra = 0;
        for (int f = 0; f < 2; f++) {
            float want = (f == 0 ? dL : dR) + drop;
            if (want < 0 && r.legL[f] >= 0 && r.legU[f] >= 0)
                extra = Math.max(extra, LegIk.shortBy(world, r.legU[f], r.legL[f], r.sole[f * 3], r.sole[f * 3 + 1], r.sole[f * 3 + 2], want, s3));
        }
        extra = Math.min(EXTRA_DROP, extra);
        if (extra > 0) Rigid.lower(world, r.parts, extra);
        r.drop = drop + extra;
        // The knees' hinge: the pelvis's own right, +X (follows its yaw and lean).
        int rw = r.root * 12;
        float fx = world[rw], fy = world[rw + 4], fz = world[rw + 8];
        for (int f = 0; f < 2; f++) {
            if (r.legL[f] < 0 || r.legU[f] < 0) continue;
            boolean legLost = (lost & (f == 0 ? AgentEvents.LOST_LEG_L : AgentEvents.LOST_LEG_R)) != 0;
            float want = (f == 0 ? dL : dR) + r.drop;
            if (want != 0 && !legLost)
                LegIk.solve(world, r.parts, r.anc, r.legU[f], r.legL[f], r.sole[f * 3], r.sole[f * 3 + 1], r.sole[f * 3 + 2], want,
                        fx, fy, fz, s3, r9);
        }

        // 2. Arms out of walls, 3. head under ceilings: record the clip's pose for the tick, then fold in as it found.
        r.armsDrawn = false;
        for (int f = 0; f < 2; f++) {
            int u = r.armU[f];
            if (u < 0 || (lost & (f == 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_ARM_R)) != 0) continue;
            r.armsDrawn = true;
            int w = u * 12;
            r.pShoulder[f * 3] = world[w + 3];
            r.pShoulder[f * 3 + 1] = world[w + 7];
            r.pShoulder[f * 3 + 2] = world[w + 11];
            Rigid.point(world, u, r.elbow[f * 3], r.elbow[f * 3 + 1], r.elbow[f * 3 + 2], r.pElbow, f * 3);
            Rigid.point(world, r.handOnUpper[f] ? u : r.armL[f], r.hand[f * 3], r.hand[f * 3 + 1], r.hand[f * 3 + 2], r.pHand, f * 3);
            r.armE[f] = ArmClear.ease(r.armE[f], ArmClear.STEPS[r.armStep[f]], dt);
            float frac = r.armE[f];
            if (frac > 0) {
                downIn(r, f, p6);
                float ex = r.pElbow[f * 3] - r.pShoulder[f * 3], ey = r.pElbow[f * 3 + 1] - r.pShoulder[f * 3 + 1], ez = r.pElbow[f * 3 + 2] - r.pShoulder[f * 3 + 2];
                float el = LegIk.len(ex, ey, ez);
                if (el > 1e-3f) {
                    Rigid.toward(ex / el, ey / el, ez / el, p6[0], p6[1], p6[2], frac, 360, r9);
                    Rigid.turn(world, r.parts, r.anc, 1 << u, r9, r.pShoulder[f * 3], r.pShoulder[f * 3 + 1], r.pShoulder[f * 3 + 2]);
                }
            }
        }
        r.headDrawn = false;
        if (r.head >= 0 && (lost & AgentEvents.LOST_HEAD) == 0) {
            r.headDrawn = true;
            int w = r.head * 12;
            r.pNeck[0] = world[w + 3];
            r.pNeck[1] = world[w + 7];
            r.pNeck[2] = world[w + 11];
            Rigid.point(world, r.head, r.top[0], r.top[1], r.top[2], r.pTop, 0);
            r.headE = ArmClear.ease(r.headE, ArmClear.STEPS[r.headStep], dt);
            if (r.headE > 0) {
                headTurn(r.headE, r9);
                Rigid.turn(world, r.parts, r.anc, 1 << r.head, r9, r.pNeck[0], r.pNeck[1], r.pNeck[2]);
            }
        }

        // 4. Reach: a lunging hero's arms aim at its prey's chest.
        int sc = b.shot[slot];
        if (sc == ClipSet.LUNGE && r.hasPrey && !dead) {
            float age = t - b.shotT[slot], len = ClipPick.LUNGE_TICKS;
            float wgt = Math.min(1, age / 2) * Math.min(1, (len - age) / 3);
            if (wgt > 0) {
                r.toBody(r.preyX, r.preyY, r.preyZ, s3, 0);
                for (int f = 0; f < 2; f++) {
                    int u = r.armU[f];
                    if (u < 0 || (lost & (f == 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_ARM_R)) != 0) continue;
                    int w = u * 12;
                    float sx = world[w + 3], sy = world[w + 7], sz = world[w + 11];
                    Rigid.point(world, r.handOnUpper[f] ? u : r.armL[f], r.hand[f * 3], r.hand[f * 3 + 1], r.hand[f * 3 + 2], p6, 0);
                    float hx = p6[0] - sx, hy = p6[1] - sy, hz = p6[2] - sz;
                    float gx = s3[0] - sx, gy = s3[1] - sy, gz = s3[2] - sz;
                    float hl = LegIk.len(hx, hy, hz), gl = LegIk.len(gx, gy, gz);
                    if (hl < 1e-3f || gl < 1e-3f) continue;
                    Rigid.toward(hx / hl, hy / hl, hz / hl, gx / gl, gy / gl, gz / gl, wgt, REACH_MAX * wgt, r9);
                    Rigid.turn(world, r.parts, r.anc, 1 << u, r9, sx, sy, sz);
                }
            }
        }
        return true;
    }

    /** Down along the body, a little in toward its middle (unit), for arm f, into out[0..2]. */
    private static void downIn(HeroRig r, int f, float[] out) {
        float sx = r.pShoulder[f * 3];
        float in = sx > 0.5f ? -0.2f : sx < -0.5f ? 0.2f : 0;
        float l = (float) Math.sqrt(1 + in * in);
        out[0] = in / l;
        out[1] = -1 / l;
        out[2] = 0;
    }

    /** The head's pitch down by share frac of HEAD_MAX, about body X (top toward the front, -Z). */
    private static void headTurn(float frac, float[] r9) {
        double a = -Math.toRadians(frac * ArmClear.HEAD_MAX);
        Rigid.axisAngle(1, 0, 0, (float) Math.cos(a), (float) Math.sin(a), r9);
    }

    private HeroRig take(int agentId) {
        HeroRig free = null, stalest = null;
        for (HeroRig r : rigs) {
            if (r.agentId == agentId) return r;
            if (r.agentId < 0) { if (free == null) free = r; }
            else if (now - r.lastT > 0.5f && (stalest == null || r.lastT < stalest.lastT)) stalest = r;
        }
        HeroRig r = free != null ? free : stalest;
        if (r == null) {
            // (All taken this frame: cannot happen with RIGS > MAX_HEROES, but never fail a frame over it.)
            r = rigs[0];
        }
        r.free();
        r.agentId = agentId;
        return r;
    }

    // ------------------------------------------------------------------------------------------------- tick

    /**
     * Once a client tick: the ground under each hero's feet and middle; every other tick per hero (half the heroes a
     * tick), the arm and head probes; the prey of each. {@code tick}: the client's tick count.
     */
    public void tick(Blocks blocks, long tick) {
        for (int i = 0; i < RIGS; i++) {
            HeroRig r = rigs[i];
            if (r.agentId < 0) continue;
            if (now - r.lastT > FORGET_TICKS) { r.free(); continue; }
            if (now - r.lastT > 2) continue;   // not a hero right now: nothing to look up
            double top = r.ay + RAISE_MAX + RANGE_FADE + 0.05, down = RAISE_MAX + LOWER_MAX + 2 * RANGE_FADE + 0.1;
            r.toWorld(0, 0, 0, w3);
            r.centreT = blocks.ground(w3[0], top, w3[2], down);
            for (int f = 0; f < 2; f++) {
                if (!r.legsDrawn || r.legL[f] < 0) { r.groundT[f] = Double.NaN; continue; }
                r.toWorld(r.pSole[f * 3], 0, r.pSole[f * 3 + 2], w3);
                r.groundT[f] = blocks.ground(w3[0], top, w3[2], down);
            }
            if (((i + tick) & 1) == 0) {
                probeBlocks = blocks;
                probeRig = r;
                for (int f = 0; f < 2; f++) r.armStep[f] = r.armsDrawn && r.armU[f] >= 0 ? ArmClear.pick(this, f) : 0;
                r.headStep = r.headDrawn ? ArmClear.pick(this, 2) : 0;
                probeBlocks = null;
                probeRig = null;
            }
            r.hasPrey = blocks.prey(r.ax, r.ay, r.az, PREY_R, w3);
            if (r.hasPrey) {
                r.preyX = w3[0];
                r.preyY = w3[1];
                r.preyZ = w3[2];
            }
        }
    }

    /** ArmClear.Probe: limb 0/1 an arm (elbow and hand), 2 the head (its top), folded in by a step. */
    @Override
    public boolean clear(int limb, int step) {
        HeroRig r = probeRig;
        float frac = ArmClear.STEPS[step];
        if (limb == 2) {
            headTurn(frac, r9);
            return clearTurned(r, r9, r.pNeck, 0, r.pTop, 0);
        }
        int f = limb;
        float sx = r.pShoulder[f * 3], sy = r.pShoulder[f * 3 + 1], sz = r.pShoulder[f * 3 + 2];
        float ex = r.pElbow[f * 3] - sx, ey = r.pElbow[f * 3 + 1] - sy, ez = r.pElbow[f * 3 + 2] - sz;
        float el = LegIk.len(ex, ey, ez);
        if (el < 1e-3f) return true;
        downIn(r, f, p6);
        Rigid.toward(ex / el, ey / el, ez / el, p6[0], p6[1], p6[2], frac, 360, r9);
        return clearTurned(r, r9, r.pShoulder, f * 3, r.pElbow, f * 3) && clearTurned(r, r9, r.pShoulder, f * 3, r.pHand, f * 3);
    }

    private boolean clearTurned(HeroRig r, float[] rot, float[] pivot, int po, float[] pt, int o) {
        float cx = pivot[po], cy = pivot[po + 1], cz = pivot[po + 2];
        float x = pt[o] - cx, y = pt[o + 1] - cy, z = pt[o + 2] - cz;
        r.toWorld(cx + rot[0] * x + rot[1] * y + rot[2] * z, cy + rot[3] * x + rot[4] * y + rot[5] * z,
                cz + rot[6] * x + rot[7] * y + rot[8] * z, w3);
        return !probeBlocks.solid(w3[0], w3[1], w3[2]);
    }

    /** Frees every rig (a world change). */
    public void clear() {
        for (HeroRig r : rigs) r.free();
        count = heroes = 0;
    }
}
