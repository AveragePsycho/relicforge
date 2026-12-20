package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.PileRoom;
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
    public static final float LUNGE_TICKS = 10, GRAB_TICKS = 12, HIT_TICKS = 6, FALL_TICKS = 14, STUMBLE_TICKS = 10, ALERT_TICKS = 8;
    /** Ticks for the hunting gait to come in over the body's own walk (or go back out). */
    public static final float HUNT_TICKS = 8;
    /** Rise (blocks a tick, eased) above which a moving body clambers, and below which it stops; how fast it eases. */
    public static final float CLIMB_ON = 0.06f, CLIMB_OFF = 0.025f, CLIMB_EASE_TICKS = 8;
    /**
     * How much steeper than its walk a body must be rising to start clambering: stairs and slabs rise one block a block
     * (about its own pace, once averaged over CLIMB_EASE_TICKS), a wall climb rises at 0.2 a tick going nowhere.
     */
    public static final float CLIMB_STEEP = 1.25f;
    /** A chasing body's stumbles: one chance a window of this many ticks, taken 3 times in 5. */
    public static final int STUMBLE_WINDOW = 140;
    /** Idle loop lengths in ticks (the old figure's sway: sin(t * 0.07), sleepers half as fast). */
    public static final float IDLE_TICKS = 90, SLUMP_TICKS = 180;
    /** Twitch windows (ticks) and how much of one the jerk takes. */
    private static final int TWITCH_WINDOW = 37;
    /** gait bit: limps. */
    public static final byte LIMPS = 1;

    // ---- the answer
    public int a, b, c;
    public float pa, pb, blend, pc, wc;
    /** How much of the looping clips' root roll and yaw to play (Pose.compute's sway): less as the cadence quickens. */
    public float sway = 1;
    /** The legs' own phases for a and b (Pose.compute): the full stride warp, where pa / pb are evened. */
    public float legPa, legPb;

    /** The legs' phase for clip a (pa where the legs have none of their own). */
    public float legA() {
        return Float.isNaN(legPa) ? pa : legPa;
    }

    /** The legs' phase for clip b. */
    public float legB() {
        return Float.isNaN(legPb) ? pb : legPb;
    }
    /** Loop lengths (ticks) at which the root sways fully, and down to SWAY_MIN of it. */
    static final float SWAY_FULL_TICKS = 26, SWAY_MIN_TICKS = 7, SWAY_MIN = 0.35f;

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
    /** The root sway for a loop of {@code ticks}: whole at SWAY_FULL_TICKS and slower, SWAY_MIN at SWAY_MIN_TICKS. */
    static float swayFor(float ticks) {
        float u = Math.max(0, Math.min(1, (ticks - SWAY_MIN_TICKS) / (SWAY_FULL_TICKS - SWAY_MIN_TICKS)));
        u = u * u * (3 - 2 * u);
        return SWAY_MIN + (1 - SWAY_MIN) * u;
    }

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
        return switch (clip) {
            case ClipSet.WALK, ClipSet.LIMP, ClipSet.SPRINT, ClipSet.CRAWL, ClipSet.HUNT, ClipSet.HUNT_DRAG, ClipSet.SCRAMBLE,
                 ClipSet.SCRAMBLE_LOW, ClipSet.CLAMBER, ClipSet.CLAW_CRAWL -> true;
            default -> false;
        };
    }

    /** The hunting walk a body uses (animation A2): the drag variant for limpers and one seed in four. */
    public static int huntClip(long seed, boolean limping, boolean legLost) {
        if (legLost) return ClipSet.CLAW_CRAWL;
        return limping || (IdleLife.mix(seed ^ 0x5EEDL) >>> 7 & 3) == 0 ? ClipSet.HUNT_DRAG : ClipSet.HUNT;
    }

    /** The desperate run a body uses when it hunts: the stooped variant for one seed in three. */
    public static int scrambleClip(long seed) {
        return (IdleLife.mix(seed ^ 0x5EEDL) >>> 11) % 3 == 0 ? ClipSet.SCRAMBLE_LOW : ClipSet.SCRAMBLE;
    }

    /** Idle phase at time t for a seed (offset and rate from the seed). */
    static float idlePhase(int clip, long seed, float t) {
        float rate = 0.8f + (seed >>> 20 & 255) / 255f * 0.4f;
        float off = (seed >>> 28 & 1023) / 1024f;
        float len = clip == ClipSet.IDLE_SLUMP ? SLUMP_TICKS : IDLE_TICKS;
        float p = t * rate / len + off;
        return p - (float) Math.floor(p);
    }

    /** Ticks a playing one-shot takes to fade out when another cuts in (one additive slot: swapped outright, it snaps). */
    public static final float CUT_TICKS = 3;

    /** Whether a one-shot is one of the body's own (not from an event): it gives way to an event's. */
    static boolean soft(int clip) {
        return clip == ClipSet.STUMBLE || clip == ClipSet.ALERT_SNAP;
    }

    /**
     * Starts a one-shot (LUNGE, GRAB, HIT, STUMBLE, ALERT_SNAP) on body s at time t. One cutting into another that is
     * still playing waits up to {@link #CUT_TICKS} while that fades out; the body's own (a stumble, a snap) never cut
     * into an event's.
     */
    public static void shot(CrowdBodies s, int i, int clip, float t) {
        int cur = s.shot[i];
        boolean playing = cur >= 0 && t - s.shotT[i] < shotTicks(cur) && t >= s.shotT[i];
        if (playing && soft(clip)) return;
        if (playing) {
            if (s.pendShot[i] < 0) s.pendAt[i] = t;
            s.pendShot[i] = (byte) clip;
            return;
        }
        s.shot[i] = (byte) clip;
        s.shotT[i] = t;
        s.pendShot[i] = -1;
    }

    static float shotTicks(int clip) {
        return switch (clip) {
            case ClipSet.LUNGE -> LUNGE_TICKS;
            case ClipSet.GRAB -> GRAB_TICKS;
            case ClipSet.STUMBLE -> STUMBLE_TICKS;
            case ClipSet.ALERT_SNAP -> ALERT_TICKS;
            default -> HIT_TICKS;
        };
    }

    /** Whether a chasing body's stumble starts in this window at time t (stateless: seed and window). */
    static boolean stumbleStarts(long seed, float t, float last) {
        float off = (seed >>> 40 & 1023) / 1024f * STUMBLE_WINDOW;
        float a = t + off, b = Float.isNaN(last) ? a : last + off;
        long win = (long) Math.floor(a / STUMBLE_WINDOW);
        long h = IdleLife.mix(seed ^ win * 0xC2B2AE3D27D4EB4FL);
        if ((h & 7) >= 5) return false;
        float at = win * STUMBLE_WINDOW + (h >>> 3 & 1023) / 1024f * (STUMBLE_WINDOW - STUMBLE_TICKS);
        return b < at && a >= at;
    }

    /**
     * Picks body i's clips at time t (its playback for this frame already in px.. pspeed) and advances its state.
     * {@code scale}: the body's scale (stride length).
     */
    public void pick(CrowdBodies s, int i, float t, float scale) {
        pickClips(s, i, t, scale);
        if (s.pile != null && Float.isNaN(s.dieAt[i]) && !(b >= ClipSet.PILE_BRACE && b <= ClipSet.PILE_DROP)) afterStride(s, i, t);
    }

    private void pickClips(CrowdBodies s, int i, float t, float scale) {
        long seed = s.seed[i];
        sway = 1;
        legPa = legPb = Float.NaN;
        // Dead: the fall, held at its end.
        if (!Float.isNaN(s.dieAt[i])) {
            a = b = ClipSet.FALL;
            pa = pb = Math.min(1, (t - s.dieAt[i]) / FALL_TICKS);
            blend = 0;
            c = -1;
            pc = wc = 0;
            return;
        }
        if (s.pile != null && (s.pile[i] >= 0 || s.pileRole[i] >= 0)) {
            if (pile(s, i, t, seed)) return;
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
        boolean limping = (s.gait[i] & LIMPS) != 0 || legBroken;
        int walk = legLost ? ClipSet.CRAWL : limping ? ClipSet.LIMP : ClipSet.WALK;
        int hunt = huntClip(seed, limping, legLost);
        byte state = s.state[i];
        boolean hunting = state == Horde.CHASE;
        BakedBody own = s.body == null || i >= s.body.length ? null : s.body[i];

        // Rising (a step, a wall climb, a heap of bodies: the sim's y, horde thread): eased, with a margin.
        float y = (float) s.py[i];
        float ly = s.lastY[i];
        float vy = Float.isNaN(ly) || dt <= 0 ? 0 : Math.max(-1, Math.min(1, (y - ly) / dt));
        s.lastY[i] = y;
        float cv = s.climbV[i];
        cv = first ? 0 : cv + (vy - cv) * Math.min(1, dt / CLIMB_EASE_TICKS);
        s.climbV[i] = cv;
        boolean clambering = s.runClip[i] == ClipSet.CLAMBER;
        boolean climbing = !legLost && moving && (clambering ? cv > CLIMB_OFF : cv > CLIMB_ON && cv > CLIMB_STEEP * s.pspeed[i]);

        // The hunting gait (A2) against the body's own walk: one eased weight. It only moves where nothing else does: at
        // once while the body stands (the stride is unseen), else while the full stride plays with no run in. While it
        // is part-way, the stride is held full and the run kept out, so three clips never need blending.
        float hw = s.huntW[i], hGoal = hunting ? 1 : 0;
        if (first || s.moveW[i] <= 0 && !(hw > 0 && hw < 1)) hw = hGoal;
        else if (s.moveW[i] >= 1 && s.moveW[i] <= 1 && s.strideAmp[i] >= 1)
            hw = hGoal > hw ? Math.min(hGoal, hw + dt / HUNT_TICKS) : Math.max(hGoal, hw - dt / HUNT_TICKS);
        s.huntW[i] = hw;
        boolean huntMid = hw > 0 && hw < 1;
        int loco = hw >= 1 ? hunt : walk;

        float run = legLost || legBroken ? 0 : Math.max(0, Math.min(1, (speed - WALK_TOP) / (SPRINT_FROM - WALK_TOP)));
        if (climbing) run = 1;
        // One eased weight: 0 standing, 1 striding, 1 to 2 the share of the run. It moves at most a full blend in
        // SWITCH_TICKS, whatever the speed does (the walk/run band is narrow: raw, a pace on the line flicks).
        float stepLoop = huntMid ? loopOf(own, walk, scale, speed) * (1 - hw) + loopOf(own, hunt, scale, speed) * hw
                : loopOf(own, loco, scale, speed);
        // Stride amplitude (A1): short steps for a slow walker, full once the run is due. Eased (slower than the moving
        // weight, as the two multiply), so a run dropping straight to a dawdle doesn't step the stride's weight.
        // (Held at 1 while the run is still in, or the hunt part-way: the stride only shortens once both are settled.)
        float ampGoal = run > 0 || s.moveW[i] > 1 || huntMid ? 1 : amplitude(loco, stepLoop, speed);
        float amp = s.strideAmp[i];
        amp = first || amp <= 0 ? ampGoal
                : ampGoal > amp ? Math.min(ampGoal, amp + dt / AMP_TICKS) : Math.max(ampGoal, amp - dt / AMP_TICKS);
        s.strideAmp[i] = amp;
        // The run only comes in over a full stride (three clips can't blend); the hunt part-way holds the stride full.
        // The run's clip: changed only while the run is out (unseen): a clamber while rising, a scramble while hunting.
        if (first || s.moveW[i] <= 1) s.runClip[i] = (byte) (climbing ? ClipSet.CLAMBER : hw >= 1 ? scrambleClip(seed) : ClipSet.SPRINT);
        float mw = s.moveW[i], goal = huntMid ? 1 : moving ? 1 + (amp >= 1 ? run : 0) : 0;
        boolean fading = !first && t - s.switchT[i] < SWITCH_TICKS;
        // An idle still fading into another finishes before the stride starts (two blends, not three).
        if (fading && mw <= 0) goal = 0;
        mw = first ? goal : goal > mw ? Math.min(goal, mw + dt / SWITCH_TICKS) : Math.max(goal, mw - dt / SWITCH_TICKS);
        s.moveW[i] = mw;
        float sprintW = legLost ? 0 : Math.max(0, mw - 1);
        int runClip = s.runClip[i];
        {
            float loop = sprintW <= 0 ? stepLoop : stepLoop * (1 - sprintW) + loopOf(own, runClip, scale, speed) * sprintW;
            float pb = phaseBlocks(loop, amp, speed);
            float loopTicks = pb / Math.max(1e-3f, speed);
            sway = swayFor(loopTicks);
            if (dd > 0) {
                float ph = s.movePhase[i] + (float) (dd / pb);
                s.movePhase[i] = ph - (float) Math.floor(ph);
            }
        }

        // The standing clip (main/prev hold only idles): a change of idle fades over SWITCH_TICKS.
        int idle = idleClip(state, s.act[i], own == null ? ClipSet.IDLE_STAND : own.restIdle);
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

        if (huntMid && mw >= 1) {
            // The hunt coming in over the walk (or going back out), at one phase: both lead with the left foot.
            a = walk;
            pa = Stride.phase(own, walk, s.movePhase[i], 1); legPa = Stride.phase(own, walk, s.movePhase[i], 0);
            b = hunt;
            pb = Stride.phase(own, hunt, s.movePhase[i], 1); legPb = Stride.phase(own, hunt, s.movePhase[i], 0);
            blend = hw;
        } else if (mw >= 1 && sprintW <= 0 && amp < 1) {
            // Moving slowly: a short stride, the standing pose under it (amplitude follows the eased speed).
            a = idle;
            pa = idlePhase(idle, seed, t);
            b = loco;
            pb = Stride.phase(own, loco, s.movePhase[i], 1); legPb = Stride.phase(own, loco, s.movePhase[i], 0);
            blend = amp;
        } else if (mw >= 1) {
            // Moving: the stride, run blended in by speed (eased by the playback, so it never steps).
            a = loco;
            pa = Stride.phase(own, loco, s.movePhase[i], 1); legPa = Stride.phase(own, loco, s.movePhase[i], 0);
            if (sprintW > 0) { b = runClip; pb = Stride.phase(own, runClip, s.movePhase[i], 1); legPb = Stride.phase(own, runClip, s.movePhase[i], 0); blend = sprintW; }
            else { b = a; pb = pa; legPb = legPa; blend = 0; }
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
            pb = Stride.phase(own, loco, s.movePhase[i], 1); legPb = Stride.phase(own, loco, s.movePhase[i], 0);
            blend = mw * mw * (3 - 2 * mw) * amp;
        }

        // Idles, and the idle side of a blend, have no stride warp: their legs keep the body's phase.
        if (!moving(a)) legPa = pa;
        if (!moving(b)) legPb = pb;

        // Noticing you: the head and shoulders snap up as the body turns to alert or to the hunt.
        byte was = s.lastState[i];
        s.lastState[i] = state;
        if (was >= 0 && was != state && (state == Horde.ALERT || state == Horde.CHASE) && was != Horde.ALERT
                && was != Horde.CHASE && s.shot[i] < 0) shot(s, i, ClipSet.ALERT_SNAP, t);
        // Hunting at a run or a lurch, now and then a knee gives (not on a clamber or a crawl).
        if (hunting && mw >= 1 && s.shot[i] < 0 && !legLost && runClip != ClipSet.CLAMBER && stumbleStarts(seed, t, last))
            shot(s, i, ClipSet.STUMBLE, t);

        // One-shots from events, else an idle twitch.
        c = -1;
        pc = wc = 0;
        if (s.pendShot[i] >= 0 && t - s.pendAt[i] >= CUT_TICKS) {
            // The stumble or snap has faded: the waiting event's one-shot starts.
            s.shot[i] = s.pendShot[i];
            s.shotT[i] = t;
            s.pendShot[i] = -1;
        }
        int sc = s.shot[i];
        if (sc >= 0) {
            float age = t - s.shotT[i], len = shotTicks(sc);
            if (age >= len || age < 0) {
                s.shot[i] = -1;
                if (s.pendShot[i] >= 0) { s.shot[i] = s.pendShot[i]; s.shotT[i] = t; s.pendShot[i] = -1; }
            } else {
                c = sc;
                pc = age / len;
                wc = Math.min(1, age / 2) * Math.min(1, (len - age) / 3);
                if (s.pendShot[i] >= 0) wc = Math.min(wc, Math.max(0, 1 - (t - s.pendAt[i]) / CUT_TICKS));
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

    /** Pile roles' fade, ticks; a brace's loop, ticks; the crest's and the drop's length, ticks (the sim times its moves
     * of a cresting or dropping body by these). */
    public static final float PILE_FADE = 6, BRACE_TICKS = 26, CREST_TICKS = 30, DROP_TICKS = 18;

    /**
     * A body in a pile: its role's clip, faded in over PILE_FADE from whatever it was playing. Returns false
     * once it has left the pile (the usual pick takes over from a standing start).
     */
    private boolean pile(CrowdBodies s, int i, float t, long seed) {
        int role = s.pile[i];
        float off = (IdleLife.mix(seed ^ 0x9113L) >>> 40 & 1023) / 1023f;
        if (role < 0) {
            // Out of the pile: fade from the pile clip where it is back into the stride (afterStride), which starts
            // again at once at the body's pace (no stride across the time in the pile).
            int was = ClipSet.PILE_BRACE + s.pileRole[i];
            s.pileFromPh[i] = s.pileFromLeg[i] = phaseOf(s, i, was, t, off, 0);
            s.pileFrom[i] = (byte) was;
            s.pileFromSway[i] = 1;
            s.pileAt[i] = t;
            s.pileRole[i] = -1;
            s.lastT[i] = Float.NaN;
            return false;
        }
        int clip = ClipSet.PILE_BRACE + role;
        float last = s.lastT[i];
        double walked = s.pstride[i];
        double dd = Float.isNaN(last) ? 0 : walked - s.lastWalked[i];
        if (dd < 0 || dd > 8) dd = 0;
        s.lastWalked[i] = walked;
        s.lastT[i] = t;
        if (s.pileRole[i] < 0 && s.pileFrom[i] < 0) {
            // Into the pile: from the stride's own clip where it was (or standing, if it never strode).
            boolean strode = s.strideClip[i] >= 0;
            s.pileFrom[i] = (byte) (strode ? s.strideClip[i] : ClipSet.IDLE_STAND);
            s.pileFromPh[i] = strode ? s.stridePh[i] : 0;
            s.pileFromLeg[i] = strode ? s.strideLeg[i] : 0;
            s.pileFromSway[i] = strode ? s.strideSway[i] : 1;
            s.pileAt[i] = t;
            s.pileRole[i] = (byte) role;
        } else if (s.pileRole[i] != role) {
            // Another role (or back into the pile while fading out of it): from wherever the pose is now.
            int was = s.pileRole[i] >= 0 ? ClipSet.PILE_BRACE + s.pileRole[i] : s.pileFrom[i];
            float ph = s.pileRole[i] >= 0 ? phaseOf(s, i, was, t, off, 0) : s.pileFromPh[i];
            s.pileFrom[i] = (byte) was;
            s.pileFromPh[i] = s.pileFromLeg[i] = ph;
            s.pileFromSway[i] = 1;
            s.pileAt[i] = t;
            s.pileRole[i] = (byte) role;
        }
        if (clip == ClipSet.PILE_CLIMB && dd > 0) {
            float loop = loopOf(s.body == null ? null : s.body[i], clip, 1, s.pspeed[i]);
            float ph = s.movePhase[i] + (float) (dd / Math.max(0.2f, loop));
            s.movePhase[i] = ph - (float) Math.floor(ph);
        }
        a = s.pileFrom[i];
        pa = s.pileFromPh[i];
        b = clip;
        pb = phaseOf(s, i, clip, t, off, 0);
        float u = Math.max(0, Math.min(1, (t - s.pileAt[i]) / PILE_FADE));
        blend = u * u * (3 - 2 * u);
        c = -1;
        pc = wc = 0;
        legPa = s.pileFromLeg[i];
        legPb = pb;
        sway = s.pileFromSway[i] + (1 - s.pileFromSway[i]) * blend;
        return true;
    }

    /**
     * After a stride pick (not in a pile): remembers its leading clip for a pile to fade in from, and while a body is
     * fading out of a pile, fades from the pile clip into that leading clip.
     */
    private void afterStride(CrowdBodies s, int i, float t) {
        boolean second = blend >= 0.5f;
        int lead = second ? b : a;
        float ph = second ? pb : pa, leg = second ? legB() : legA(), own = sway;
        if (s.pileFrom[i] >= 0 && s.pileRole[i] < 0) {
            float u = (t - s.pileAt[i]) / PILE_FADE;
            if (u >= 1 || u < 0) {
                s.pileFrom[i] = -1;
            } else {
                float w = u * u * (3 - 2 * u);
                a = s.pileFrom[i];
                pa = legPa = s.pileFromPh[i];
                b = lead;
                pb = ph;
                legPb = leg;
                blend = w;
                sway = 1 + (sway - 1) * w;
            }
        }
        s.strideClip[i] = (byte) lead;
        s.stridePh[i] = ph;
        s.strideLeg[i] = leg;
        s.strideSway[i] = own;
    }

    /**
     * Where to draw a piled body, after {@link #pick} put it in a pile clip: out[0] blocks back along its facing
     * (negative: forward), out[1] up, so its own pose stays out of the wall the sim piled it on ({@link PileRoom}),
     * blended like the clips are. Zero outside a pile.
     */
    public void pileOffset(BakedBody body, float[] out) {
        float bx = 0, by = 0;
        if (b >= ClipSet.PILE_BRACE && b <= ClipSet.PILE_DROP) {
            PileRoom.offset(body, b, pb, out);
            bx = out[0] * blend;
            by = out[1] * blend;
        }
        if (a >= ClipSet.PILE_BRACE && a <= ClipSet.PILE_DROP && blend < 1) {
            PileRoom.offset(body, a, pa, out);
            bx += out[0] * (1 - blend);
            by += out[1] * (1 - blend);
        }
        out[0] = bx;
        out[1] = by;
    }

    private final float[] pileOff = new float[2];

    /**
     * Moves a pose {@link #pick} put in a pile clip by {@link #pileOffset} (body px, before the drawer's yaw and scale):
     * every draw of a piled body stays out of its wall. Nothing for a body not in a pile.
     */
    public void shiftPile(BakedBody body, float[] world) {
        if (!(b >= ClipSet.PILE_BRACE && b <= ClipSet.PILE_DROP) && !(a >= ClipSet.PILE_BRACE && a <= ClipSet.PILE_DROP && blend < 1)) return;
        pileOffset(body, pileOff);
        float k = 16f / body.scale, dy = pileOff[1] * k, dz = pileOff[0] * k;   // back along the facing is +Z in model space
        if (dy == 0 && dz == 0) return;
        for (int p = 0; p < body.parts; p++) {
            world[p * 12 + 7] += dy;
            world[p * 12 + 11] += dz;
        }
    }

    private static float phaseOf(CrowdBodies s, int i, int clip, float t, float off, int unused) {
        return switch (clip) {
            case ClipSet.PILE_BRACE -> frac((t + off * BRACE_TICKS) / BRACE_TICKS);
            case ClipSet.PILE_CREST -> Math.min(1, (t - s.pileAt[i]) / CREST_TICKS);
            case ClipSet.PILE_DROP -> Math.min(1, (t - s.pileAt[i]) / DROP_TICKS);
            default -> s.movePhase[i];
        };
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }
}
