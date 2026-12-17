package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.IdleLife;

/**
 * Which baked clips a crowd body plays this frame and where in them (horde rework W2). Pure; the per-body state lives
 * in {@link CrowdBodies}; the answer is left in this object's fields for {@code Pose.compute}.
 *
 * <ul>
 *   <li>Moving: WALK (LIMP for a limping body, CRAWL with a leg lost) below 0.13 blocks a tick, SPRINT above 0.15,
 *   blended between. The moving phase runs with the distance walked, not with time, so feet don't slide: a loop is
 *   one stride pair, as long as the entity's own (see {@link #loopBlocks}).</li>
 *   <li>Standing: the authored idles by activity (REST slumps, LEAN leans, SHUFFLE and MILL sway, the rest stand),
 *   phase by time with a per-seed offset and rate (0.8..1.2) so a crowd isn't in step; now and then a twitch of the
 *   head or an arm laid over it (the old crowd figure's jerks: one window in 37 ticks).</li>
 *   <li>A change between moving and standing blends over {@link #SWITCH_TICKS}.</li>
 *   <li>One-shots (LUNGE, GRAB, HIT from AgentEvents) play additively, in over 2 ticks and out over 3; a death plays
 *   FALL as the main clip.</li>
 * </ul>
 */
public final class ClipPick {
    public static final float WALK_TOP = 0.13f, SPRINT_FROM = 0.15f;
    public static final float SWITCH_TICKS = 6;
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
     * Blocks one loop of a moving clip walks, for a body of {@code scale} at {@code speed} blocks a tick: the entity's
     * own stride. Walking, Minecraft's limb swing runs 4 a block and a loop is 2 pi / (0.6662 x tempo) of it; running,
     * Facsimile.runClock gives 9.43 / (1.2 + 5 x pace) a block; the crawl's arms pull at 0.8 of the stride's rate.
     */
    public static float loopBlocks(int clip, float scale, float speed) {
        float tempo = (float) Math.max(0.4, Math.min(1, 1 / Math.sqrt(Math.max(0.1, scale))));
        return switch (clip) {
            case ClipSet.SPRINT -> (1.2f + 5 * Math.min(0.6f, speed)) / tempo;
            case ClipSet.CRAWL -> WALK_LOOP / (tempo * 0.8f);
            default -> WALK_LOOP / tempo;
        };
    }

    /** 2 pi / (0.6662 x 4): blocks a walk loop covers at tempo 1. */
    static final float WALK_LOOP = (float) (Math.PI * 2 / (0.6662 * 4));

    /** Whether a seed's body limps (as BloomBodies.genome picks its gait). */
    public static boolean limps(long seed) {
        int stage = com.jams.relicforge.core.infected.BloomKind.of(seed).stage();
        return stage > 1 && ((IdleLife.mix(seed) >>> 1) & 3) == 0;
    }

    /** The idle a standing body plays. */
    static int idleClip(byte state, byte act) {
        if (state == Horde.REST) return ClipSet.IDLE_SLUMP;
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
        boolean moving = s.pmoving[i] > 0.2f;
        int want;
        float sprintW = 0;
        int lost = s.lost[i];
        boolean legLost = (lost & (com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_L | com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_R)) != 0;
        if (moving) {
            if (legLost) want = ClipSet.CRAWL;
            else {
                want = (s.gait[i] & LIMPS) != 0 ? ClipSet.LIMP : ClipSet.WALK;
                sprintW = Math.max(0, Math.min(1, (speed - WALK_TOP) / (SPRINT_FROM - WALK_TOP)));
            }
            float loop = sprintW <= 0 ? loopBlocks(want, scale, speed)
                    : loopBlocks(want, scale, speed) * (1 - sprintW) + loopBlocks(ClipSet.SPRINT, scale, speed) * sprintW;
            float ph = s.movePhase[i] + (float) (dd / loop);
            s.movePhase[i] = ph - (float) Math.floor(ph);
        } else {
            want = idleClip(s.state[i], s.act[i]);
        }
        int cur = s.main[i];
        if (cur != want) {
            if (cur >= 0) {
                s.prev[i] = (byte) cur;
                s.prevMovePhase[i] = s.movePhase[i];
                s.switchT[i] = t;
            } else {
                s.switchT[i] = -1e9f;
            }
            s.main[i] = (byte) want;
            cur = want;
        }
        float fade = 1 - Math.max(0, Math.min(1, (t - s.switchT[i]) / SWITCH_TICKS));
        a = cur;
        pa = phase(cur, s, i, seed, t);
        if (fade > 0 && s.prev[i] >= 0 && s.prev[i] != cur) {
            b = s.prev[i];
            pb = moving(b) ? s.prevMovePhase[i] : idlePhase(b, seed, t);
            blend = fade;
        } else if (sprintW > 0) {
            b = ClipSet.SPRINT;
            pb = pa;
            blend = sprintW;
        } else {
            b = a;
            pb = pa;
            blend = 0;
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
