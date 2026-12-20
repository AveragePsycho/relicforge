package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Stride;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.IdleLife;

/**
 * Which baked clips a crowd body plays this frame and where in them (horde rework W2). Pure; the per-body state lives
 * in {@link CrowdBodies}; the answer is left in this object's fields for {@code Pose.compute}.
 *
 * <ul>
 *   <li>Moving: WALK (LIMP for a limping body, CRAWL with a leg lost) below 0.13 blocks a tick, SPRINT above 0.15,
 *   blended between. The moving phase runs with the distance walked, not with time, so feet don't slide: a loop is
 *   one stride pair, as far as the body's own baked feet carry it ({@link BakedBody#loopBlocks}); a slow walker
 *   takes short steps at a natural cadence ({@link #amplitude}).</li>
 *   <li>Standing: the authored idles by activity (REST slumps, LEAN leans, SHUFFLE and MILL sway, the rest stand),
 *   phase by time with a per-seed offset and rate (0.8..1.2) so a crowd isn't in step; now and then a twitch of the
 *   head or an arm laid over it (the old crowd figure's jerks: one window in 37 ticks).</li>
 *   <li>Starting and stopping blend the idle against the stride over {@link #SWITCH_TICKS}, with a margin between the
 *   speed that starts a walk and the one that ends it; the run only comes in once the stride is fully in. A change of
 *   idle fades the same way. No weight ever steps, so nothing snaps (the speed and facing are eased by
 *   {@link CrowdBodies#smooth}).</li>
 *   <li>One-shots (LUNGE, GRAB, HIT from AgentEvents) play additively, in over 2 ticks and out over 3; a death plays
 *   FALL as the main clip.</li>
 * </ul>
 */
public final class ClipPick {
    public static final float WALK_TOP = 0.13f, SPRINT_FROM = 0.15f;
    public static final float SWITCH_TICKS = 6;
    /** pmoving (speed x 12) above which a standing body starts to walk, and below which a walking one stops. */
    public static final float MOVE_ON = 0.2f, MOVE_OFF = 0.1f;
    /** One-shot lengths in ticks. */
    public static final float LUNGE_TICKS = 10, GRAB_TICKS = 12, HIT_TICKS = 6, FALL_TICKS = 14;
    /** Idle loop lengths in ticks (the old figure's sway: sin(t * 0.07), sleepers half as fast). */
    public static final float IDLE_TICKS = 90, SLUMP_TICKS = 180;
    /** Twitch windows (ticks) and how much of one the jerk takes. */
    private static final int TWITCH_WINDOW = 37;
    /** gait bit: limps. */
    public static final byte LIMPS = 1;

    // ---- the answer
    public int a, b, c;
    public float pa, pb, blend, pc, wc;

    /**
     * Blocks one loop of a moving clip walks for a body of {@code scale} with no measured stride (no baked body yet):
     * what a Bloomed's baked clips measure ({@link BakedBody#loopBlocks}, horde rework A1), about 1.1 blocks a walk
     * loop at scale 1, 0.62 limping, 1.3 sprinting, 1.03 crawling. (The old 2.36, Minecraft's limb swing constant, is
     * twice what the baked feet cover: they slid and stepped at half cadence.)
     */
    public static float loopBlocks(int clip, float scale, float speed) {
        return scale * switch (clip) {
            case ClipSet.SPRINT -> 1.3f;
            case ClipSet.LIMP -> 0.62f;
            case ClipSet.CRAWL -> 1.03f;
            default -> 1.1f;
        };
    }

    /** A body's blocks a loop for a moving clip: measured at bake when it has them, else {@link #loopBlocks}. */
    static float loopOf(BakedBody b, int clip, float scale, float speed) {
        if (b != null && b.loopBlocks != null) {
            float l = b.loopBlocks[clip];
            if (l > 0.05f) return l;
        }
        return loopBlocks(clip, scale, speed);
    }

    /**
     * Slow walkers take shorter steps, not full steps slowly (A1): the stride's amplitude is its share of a loop at
     * this cadence, ticks a loop at the least (a limp drags slower), never under {@link #AMP_MIN}; amplitude 1 above
     * that, the cadence rising with speed up to a loop each {@link #LOOP_TICKS_MIN} ticks (past that the feet slip).
     */
    public static final float AMP_TICKS = 18, CADENCE_TICKS = 26, LIMP_CADENCE_TICKS = 28, AMP_MIN = 0.2f, LOOP_TICKS_MIN = 7;

    /** Stride amplitude (0.35 .. 1) for clip {@code clip} covering {@code loop} blocks a loop at {@code speed}. */
    public static float amplitude(int clip, float loop, float speed) {
        float cad = clip == ClipSet.LIMP ? LIMP_CADENCE_TICKS : CADENCE_TICKS;
        return Math.max(AMP_MIN, Math.min(1, speed * cad / loop));
    }

    /** Blocks one loop advances the phase by: the stride's share of the loop, no shorter than the fastest cadence. */
    static float phaseBlocks(float loop, float amp, float speed) {
        return Math.max(loop * amp, speed * LOOP_TICKS_MIN);
    }

    /** Whether a seed's body limps (as BloomBodies.genome picks its gait). */
    public static boolean limps(long seed) {
        int stage = com.jams.relicforge.core.infected.BloomKind.of(seed).stage();
        return stage > 1 && ((IdleLife.mix(seed) >>> 1) & 3) == 0;
    }

    /** The idle a standing body plays ({@code restIdle}: the body's own idle at rest, {@link BakedBody#restIdle}). */
    static int idleClip(byte state, byte act, int restIdle) {
        if (state == Horde.REST) return restIdle;
        if (state == Horde.CHASE || state == Horde.ALERT) return ClipSet.IDLE_STAND;
        return switch (act) {
            case IdleLife.LEAN -> ClipSet.IDLE_LEAN;
            case IdleLife.SHUFFLE, IdleLife.MILL -> ClipSet.IDLE_SWAY;
            default -> ClipSet.IDLE_STAND;
        };
    }

    static boolean moving(int clip) {
        return clip == ClipSet.WALK || clip == ClipSet.LIMP || clip == ClipSet.SPRINT || clip == ClipSet.CRAWL;
    }

    /** Idle phase at time t for a seed (offset and rate from the seed). */
    static float idlePhase(int clip, long seed, float t) {
        float rate = 0.8f + (seed >>> 20 & 255) / 255f * 0.4f;
        float off = (seed >>> 28 & 1023) / 1024f;
        float len = clip == ClipSet.IDLE_SLUMP ? SLUMP_TICKS : IDLE_TICKS;
        float p = t * rate / len + off;
        return p - (float) Math.floor(p);
    }

    /** Starts a one-shot (LUNGE, GRAB, HIT) on body s at time t. */
    public static void shot(CrowdBodies s, int i, int clip, float t) {
        s.shot[i] = (byte) clip;
        s.shotT[i] = t;
    }

    static float shotTicks(int clip) {
        return clip == ClipSet.LUNGE ? LUNGE_TICKS : clip == ClipSet.GRAB ? GRAB_TICKS : HIT_TICKS;
    }

    /**
     * Picks body i's clips at time t (its playback for this frame already in px.. pspeed) and advances its state.
     * {@code scale}: the body's scale (stride length).
     */
    public void pick(CrowdBodies s, int i, float t, float scale) {
        long seed = s.seed[i];
        // Dead: the fall, held at its end.
        if (!Float.isNaN(s.dieAt[i])) {
            a = b = ClipSet.FALL;
            pa = pb = Math.min(1, (t - s.dieAt[i]) / FALL_TICKS);
            blend = 0;
            c = -1;
            pc = wc = 0;
            return;
        }
        float last = s.lastT[i];
        double walked = s.pstride[i];
        double dd = Float.isNaN(last) ? 0 : walked - s.lastWalked[i];
        if (dd < 0 || dd > 8) dd = 0;   // its path started over (a jump): no stride across it
        s.lastWalked[i] = walked;
        s.lastT[i] = t;

        float speed = s.pspeed[i];
        boolean first = s.main[i] < 0;
        // Moving or standing, with a margin so a body at the line doesn't flick between the two.
        boolean moving = s.pmoving[i] > (s.moveOn[i] ? MOVE_OFF : MOVE_ON);
        s.moveOn[i] = moving;
        float dt = Float.isNaN(last) ? 0 : Math.max(0, Math.min(5, t - last));
        int lost = s.lost[i];
        boolean legLost = (lost & (com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_L | com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_R)) != 0;
        boolean legBroken = (s.broken[i] & (com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_L | com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_R)) != 0;
        int loco = legLost ? ClipSet.CRAWL : (s.gait[i] & LIMPS) != 0 || legBroken ? ClipSet.LIMP : ClipSet.WALK;
        float run = legLost || legBroken ? 0 : Math.max(0, Math.min(1, (speed - WALK_TOP) / (SPRINT_FROM - WALK_TOP)));
        // One eased weight: 0 standing, 1 striding, 1 to 2 the share of the run. It moves at most a full blend in
        // SWITCH_TICKS, whatever the speed does (the walk/run band is narrow: raw, a pace on the line flicks).
        BakedBody own = s.body == null || i >= s.body.length ? null : s.body[i];
        float stepLoop = loopOf(own, loco, scale, speed);
        // Stride amplitude (A1): short steps for a slow walker, full once the run is due. Eased (slower than the moving
        // weight, as the two multiply), so a run dropping straight to a dawdle doesn't step the stride's weight.
        // (Held at 1 while the run is still in: the stride only shortens once the run is out.)
        float ampGoal = run > 0 || s.moveW[i] > 1 ? 1 : amplitude(loco, stepLoop, speed);
        float amp = s.strideAmp[i];
        amp = first || amp <= 0 ? ampGoal
                : ampGoal > amp ? Math.min(ampGoal, amp + dt / AMP_TICKS) : Math.max(ampGoal, amp - dt / AMP_TICKS);
        s.strideAmp[i] = amp;
        // The run only comes in over a full stride (three clips can't blend).
        float mw = s.moveW[i], goal = moving ? 1 + (amp >= 1 ? run : 0) : 0;
        boolean fading = !first && t - s.switchT[i] < SWITCH_TICKS;
        // An idle still fading into another finishes before the stride starts (two blends, not three).
        if (fading && mw <= 0) goal = 0;
        mw = first ? goal : goal > mw ? Math.min(goal, mw + dt / SWITCH_TICKS) : Math.max(goal, mw - dt / SWITCH_TICKS);
        s.moveW[i] = mw;
        float sprintW = legLost ? 0 : Math.max(0, mw - 1);
        if (dd > 0) {
            float loop = sprintW <= 0 ? stepLoop : stepLoop * (1 - sprintW) + loopOf(own, ClipSet.SPRINT, scale, speed) * sprintW;
            float ph = s.movePhase[i] + (float) (dd / phaseBlocks(loop, amp, speed));
            s.movePhase[i] = ph - (float) Math.floor(ph);
        }

        // The standing clip (main/prev hold only idles): a change of idle fades over SWITCH_TICKS.
        int idle = idleClip(s.state[i], s.act[i], own == null ? ClipSet.IDLE_STAND : own.restIdle);
        if (s.main[i] != idle) {
            if (first || mw >= 1 && amp >= 1) {
                // Unseen under the stride: swap it outright.
                s.switchT[i] = -1e9f;
                s.main[i] = (byte) idle;
            } else if (mw <= 0 && !fading) {
                s.prev[i] = s.main[i];
                s.switchT[i] = t;
                s.main[i] = (byte) idle;
            }
            // Else part-way into or out of the stride, or mid-fade: keep the idle in hand until that blend is done.
            idle = s.main[i];
        }
        float fade = 1 - Math.max(0, Math.min(1, (t - s.switchT[i]) / SWITCH_TICKS));

        if (mw >= 1 && sprintW <= 0 && amp < 1) {
            // Moving slowly: a short stride, the standing pose under it (amplitude follows the eased speed).
            a = idle;
            pa = idlePhase(idle, seed, t);
            b = loco;
            pb = Stride.phase(own, loco, s.movePhase[i]);
            blend = amp;
        } else if (mw >= 1) {
            // Moving: the stride, run blended in by speed (eased by the playback, so it never steps).
            a = loco;
            pa = Stride.phase(own, loco, s.movePhase[i]);
            if (sprintW > 0) { b = ClipSet.SPRINT; pb = Stride.phase(own, ClipSet.SPRINT, s.movePhase[i]); blend = sprintW; }
            else { b = a; pb = pa; blend = 0; }
        } else if (mw <= 0) {
            a = idle;
            pa = idlePhase(idle, seed, t);
            if (fade > 0 && s.prev[i] >= 0 && s.prev[i] != idle) { b = s.prev[i]; pb = idlePhase(b, seed, t); blend = fade; }
            else { b = a; pb = pa; blend = 0; }
        } else {
            // Starting or stopping: the idle against the stride it is going to or coming from.
            a = idle;
            pa = idlePhase(idle, seed, t);
            b = loco;
            pb = Stride.phase(own, loco, s.movePhase[i]);
            blend = mw * mw * (3 - 2 * mw) * amp;
        }

        // One-shots from events, else an idle twitch.
        c = -1;
        pc = wc = 0;
        int sc = s.shot[i];
        if (sc >= 0) {
            float age = t - s.shotT[i], len = shotTicks(sc);
            if (age >= len || age < 0) {
                s.shot[i] = -1;
            } else {
                c = sc;
                pc = age / len;
                wc = Math.min(1, age / 2) * Math.min(1, (len - age) / 3);
            }
        }
        if (c < 0 && !moving && s.state[i] != Horde.CHASE) {
            int ph = (int) (seed & 63);
            float tt = t + ph * 7;
            long win = (long) Math.floor(tt / TWITCH_WINDOW);
            long h = IdleLife.mix(seed ^ win * 0x9E3779B97F4A7C15L);
            float jerkT = (tt - win * TWITCH_WINDOW) / TWITCH_WINDOW;
            int clip = (h & 7) == 0 ? ClipSet.TWITCH_HEAD : (h >>> 3 & 7) == 1 ? ClipSet.TWITCH_ARM : -1;
            if (clip >= 0 && jerkT < 0.2f) {
                c = clip;
                pc = jerkT * 5;
                wc = 1;
            }
        }
    }

    private static float phase(int clip, CrowdBodies s, int i, long seed, float t) {
        return moving(clip) ? s.movePhase[i] : idlePhase(clip, seed, t);
    }
}
