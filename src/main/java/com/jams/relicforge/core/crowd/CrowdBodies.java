package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.horde.IdleLife;
import com.jams.relicforge.core.horde.WoundRecord;

import com.jams.relicforge.core.bake.BakedBody;

/**
 * Every crowd agent the client knows (horde rework W2), as parallel primitive arrays indexed by slot: the server's
 * samples, playback state, the body it is drawn with, its clip state and what this frame found. No object per body on
 * the hot path; a removed slot is filled by the last one. Arrays grow by doubling (the only allocation).
 *
 * <p>Playback ({@link #play}) is the old {@code HordeClient.pose}/{@code sample} math unchanged in behaviour: each agent
 * walks its path through the server's samples a little behind (one update interval and a tick), at the pace it really
 * went, facing the way it walks once it is moving.
 *
 * <p>One thread (the client main thread: packets and frames both run there).
 */
public final class CrowdBodies {
    /** Samples a body keeps. */
    public static final int HIST = 5;
    /** No time yet (goneAt, dieAt): NaN. */
    public static final float NEVER = Float.NaN;

    public int n;
    private int cap;
    private final IdSlots slots = new IdSlots();

    // ---- server samples and playback
    public int[] id;
    /** Samples, HIST per slot: server tick, position, distance walked; facing (atan2(z, x)). */
    public double[] ht, hx, hy, hz, hs;
    public float[] hyaw;
    public int[] hn;
    public float[] delay, delayWant;
    public long[] seed;
    public boolean[] hasSeed;
    public byte[] state, act;
    public long[] seenAt;
    /** When the server said it went (fading out where it was), when it died (falling): NaN if not. */
    public float[] goneAt, dieAt;

    // ---- what this frame's playback found (read by the melee pick and proxies)
    public double[] px, py, pz, pstride;
    public float[] pyaw, pmoving, pspeed;
    /** Eased facing and speed ({@link #smooth}), and when they were last eased (NEVER before the first frame). */
    public float[] sYaw, sSpeed, sT;
    /** ClipPick: how far into moving (0 standing .. 1 moving), and whether it counts as moving (with a margin). */
    public float[] moveW;
    /** The stride's amplitude, eased (ClipPick.amplitude, horde rework A1): short steps for a slow walker. */
    public float[] strideAmp;
    /** ClipPick (animation A2): how far into the hunting gait (0 the body's own walk .. 1 the hunt), eased. */
    public float[] huntW;
    /**
     * Turning on its own (Jams's playtest 2026-12-20: they turned together like a hive mind): the heading this body is
     * answering (radians), when the path first swung away from it (NaN if it hasn't), its overshoot (radians) and when
     * that began, and how far its look has gone over to the viewer (0..1).
     */
    public float[] sGoal, sDiv, sOver, sOverAt, lookW, lookT;
    /**
     * Round 7 B1 pile-ups: pile role from the sim (-1 none, else 0 brace, 1 climb, 2 crest, 3 drop); ClipPick's fade
     * state: the role it is fading to ({@code pileRole}, -1 while fading back out to the stride), when that began, and
     * the clip, body phase, leg phase and root sway it began from.
     */
    public byte[] pile, pileFrom, pileRole;
    /** The newest role from the sim and the server tick of its sample: it takes effect when playback reaches that tick. */
    public byte[] pileNext;
    public int[] pileTick;
    public float[] pileAt, pileFromPh, pileFromLeg, pileFromSway;
    /** ClipPick: the stride's last leading clip, its body and leg phases and sway (what a pile fades in from). */
    public byte[] strideClip;
    public float[] stridePh, strideLeg, strideSway;
    /** ClipPick: the sim state seen last frame (an alert snap plays when it turns to ALERT or CHASE); -1 none yet. */
    public byte[] lastState;
    /** ClipPick: eased rise (blocks a tick, + up) from the playback height, and the y it was read from (NaN none). */
    public float[] climbV, lastY;
    /** ClipPick: the clip in the run's slot (SPRINT, SCRAMBLE, SCRAMBLE_LOW or CLAMBER), chosen while the run is out. */
    public byte[] runClip;
    public boolean[] moveOn;
    /** Squared distance to the camera, set each frame. */
    public float[] d2;

    // ---- drawing
    /** The body drawn (a stand-in until the bake is in; null before either). */
    public BakedBody[] body;
    /** Tier (Governor constants; NONE before the first, or out of range): kept while the body is outside the view. */
    public byte[] tier;
    /** When the tier last changed (the governor holds it a while after). */
    public float[] tierAt;
    /**
     * A dissolve (R4): the tier going out ({@code from}, SKIP = nothing, so the new tier fades in; NONE = no dissolve),
     * when it started and how long it lasts (ticks).
     */
    public byte[] from;
    public float[] fromAt, fromLen;
    /** The frame the body was last drawn. */
    public int[] drawnFrame;
    /** Bit 1: limps (from the seed). */
    public byte[] gait;
    public int[] lost;
    // ---- wounds (crowd wounds: core/crowd/WoundDecals, core/horde/WoundRecord)
    /** Broken limbs (the arm and leg AgentEvents.LOST_* bits). */
    public byte[] broken;
    /** Kept blows: {@link WoundRecord#KEEP} HIT args a slot, and how many. */
    public int[] hits;
    public byte[] nHits;
    /** The blows as decals on the body they were placed on (WoundDecals.pos/aux), how many, and that body. */
    public int[] decalPos, decalAux;
    public byte[] decalN;
    public BakedBody[] decalFor;
    /**
     * A far body's last pose (R4c follow-up, the lead's rule): bodies drawn FAR past the FAR line pose every second
     * frame and reuse it between. {@link #POSE_KEEP} floats a slot (parts x 12), the frame it was made and its body.
     */
    public float[] keptPose;
    public int[] keptFrame;
    public BakedBody[] keptBody;
    public static final int POSE_KEEP = 16 * 12;
    /** Corpse fit (CorpseFit): 0 not yet, 1 asked, 2 done; the fitted lean (radians about the body's x and z) and drop (px). */
    public byte[] fit;
    public float[] fitPitch, fitRoll, fitDrop;
    /** Packed light, the frame it was sampled, the block it was sampled at. */
    public int[] light, lightFrame, lightX, lightY, lightZ;
    public float[] hurtUntil;

    // ---- clips (ClipPick)
    public byte[] main, prev;
    public float[] switchT, movePhase, lastT, prevMovePhase;
    public double[] lastWalked;
    public byte[] shot;
    public float[] shotT;
    /** ClipPick: an event one-shot waiting while a stumble or alert snap fades out (-1 none), and when it came. */
    public byte[] pendShot;
    public float[] pendAt;

    /**
     * Server ticks ahead of the client clock (the least lag seen, drifting down slowly so a run of late packets is
     * forgiven): sample times are server ticks, drawn at the client's time plus this, less each body's delay.
     */
    public double clockOff = Double.NaN;

    public CrowdBodies() {
        alloc(64);
    }

    private void alloc(int c) {
        cap = c;
        id = grow(id, c);
        ht = grow(ht, c * HIST); hx = grow(hx, c * HIST); hy = grow(hy, c * HIST); hz = grow(hz, c * HIST); hs = grow(hs, c * HIST);
        hyaw = grow(hyaw, c * HIST);
        hn = grow(hn, c);
        delay = grow(delay, c); delayWant = grow(delayWant, c);
        seed = grow(seed, c);
        hasSeed = grow(hasSeed, c);
        state = grow(state, c); act = grow(act, c);
        seenAt = grow(seenAt, c);
        goneAt = grow(goneAt, c); dieAt = grow(dieAt, c);
        px = grow(px, c); py = grow(py, c); pz = grow(pz, c); pstride = grow(pstride, c);
        pyaw = grow(pyaw, c); pmoving = grow(pmoving, c); pspeed = grow(pspeed, c); d2 = grow(d2, c);
        sYaw = grow(sYaw, c); sSpeed = grow(sSpeed, c); sT = grow(sT, c); moveW = grow(moveW, c); strideAmp = grow(strideAmp, c);
        huntW = grow(huntW, c); lastState = grow(lastState, c);
        sGoal = grow(sGoal, c); sDiv = grow(sDiv, c); sOver = grow(sOver, c); sOverAt = grow(sOverAt, c);
        lookW = grow(lookW, c); lookT = grow(lookT, c);
        pile = grow(pile, c); pileNext = grow(pileNext, c); pileTick = grow(pileTick, c); pileFrom = grow(pileFrom, c); pileRole = grow(pileRole, c); pileAt = grow(pileAt, c); pileFromPh = grow(pileFromPh, c);
        pileFromLeg = grow(pileFromLeg, c); pileFromSway = grow(pileFromSway, c);
        strideClip = grow(strideClip, c); stridePh = grow(stridePh, c); strideLeg = grow(strideLeg, c); strideSway = grow(strideSway, c);
        climbV = grow(climbV, c); lastY = grow(lastY, c); runClip = grow(runClip, c);
        moveOn = moveOn == null ? new boolean[c] : java.util.Arrays.copyOf(moveOn, c);
        body = body == null ? new BakedBody[c] : java.util.Arrays.copyOf(body, c);
        tier = grow(tier, c); gait = grow(gait, c);
        tierAt = grow(tierAt, c); from = grow(from, c); fromAt = grow(fromAt, c); fromLen = grow(fromLen, c);
        drawnFrame = grow(drawnFrame, c);
        lost = grow(lost, c);
        broken = grow(broken, c); nHits = grow(nHits, c); decalN = grow(decalN, c); fit = grow(fit, c);
        hits = grow(hits, c * WoundRecord.KEEP); decalPos = grow(decalPos, c * WoundRecord.KEEP); decalAux = grow(decalAux, c * WoundRecord.KEEP);
        decalFor = decalFor == null ? new BakedBody[c] : java.util.Arrays.copyOf(decalFor, c);
        fitPitch = grow(fitPitch, c); fitRoll = grow(fitRoll, c); fitDrop = grow(fitDrop, c);
        light = grow(light, c); lightFrame = grow(lightFrame, c); lightX = grow(lightX, c); lightY = grow(lightY, c); lightZ = grow(lightZ, c);
        hurtUntil = grow(hurtUntil, c);
        keptPose = grow(keptPose, c * POSE_KEEP); keptFrame = grow(keptFrame, c); keptBody = keptBody == null ? new BakedBody[c] : java.util.Arrays.copyOf(keptBody, c);
        main = grow(main, c); prev = grow(prev, c);
        switchT = grow(switchT, c); movePhase = grow(movePhase, c); lastT = grow(lastT, c); prevMovePhase = grow(prevMovePhase, c);
        lastWalked = grow(lastWalked, c);
        shot = grow(shot, c);
        shotT = grow(shotT, c);
        pendShot = grow(pendShot, c);
        pendAt = grow(pendAt, c);
    }

    /** The slot of an agent, or -1. */
    public int slot(int agentId) {
        return slots.get(agentId);
    }

    /** The slot of an agent, made if new ({@code delay} in ticks: one update interval and a bit). */
    public int add(int agentId, float startDelay) {
        int s = slots.get(agentId);
        if (s >= 0) return s;
        if (n == cap) alloc(cap * 2);
        s = n++;
        slots.put(agentId, s);
        id[s] = agentId;
        hn[s] = 0;
        delay[s] = delayWant[s] = startDelay;
        seed[s] = 0;
        hasSeed[s] = false;
        state[s] = act[s] = 0;
        seenAt[s] = 0;
        goneAt[s] = dieAt[s] = NEVER;
        body[s] = null;
        tier[s] = Governor.NONE;
        tierAt[s] = -1e9f;
        from[s] = Governor.NONE;
        fromAt[s] = fromLen[s] = 0;
        drawnFrame[s] = Integer.MIN_VALUE / 2;
        gait[s] = 0;
        lost[s] = 0;
        broken[s] = 0;
        nHits[s] = decalN[s] = 0;
        decalFor[s] = null;
        fit[s] = 0;
        fitPitch[s] = fitRoll[s] = fitDrop[s] = 0;
        light[s] = 0;
        lightFrame[s] = Integer.MIN_VALUE / 2;
        lightX[s] = lightY[s] = lightZ[s] = Integer.MIN_VALUE;
        hurtUntil[s] = -1e9f;
        main[s] = prev[s] = -1;
        switchT[s] = -1e9f;
        movePhase[s] = prevMovePhase[s] = 0;
        lastT[s] = NEVER;
        lastWalked[s] = 0;
        sT[s] = NEVER;
        sYaw[s] = sSpeed[s] = moveW[s] = 0;
        strideAmp[s] = 1;
        huntW[s] = 0;
        sGoal[s] = sOver[s] = lookW[s] = 0;
        sDiv[s] = sOverAt[s] = lookT[s] = Float.NaN;
        pile[s] = pileNext[s] = pileFrom[s] = pileRole[s] = -1;
        pileTick[s] = 0;
        pileAt[s] = Float.NaN;
        pileFromPh[s] = pileFromLeg[s] = 0;
        pileFromSway[s] = strideSway[s] = 1;
        strideClip[s] = -1;
        stridePh[s] = strideLeg[s] = 0;
        lastState[s] = -1;
        climbV[s] = 0;
        lastY[s] = Float.NaN;
        runClip[s] = (byte) com.jams.relicforge.core.bake.ClipSet.SPRINT;
        moveOn[s] = false;
        shot[s] = -1;
        pendShot[s] = -1;
        pendAt[s] = 0;
        shotT[s] = 0;
        return s;
    }

    /** Frees a slot: the last slot moves into it. */
    public void remove(int s) {
        slots.remove(id[s]);
        int last = --n;
        if (s != last) {
            move(last, s);
            slots.put(id[s], s);
        }
        body[last] = null;
        decalFor[last] = null;
        keptBody[last] = null;
    }

    /** A blow on slot s (a HIT arg): kept as the server keeps it; its decals are placed again. */
    public void hit(int s, int arg) {
        nHits[s] = (byte) WoundRecord.push(hits, s * WoundRecord.KEEP, nHits[s], arg);
        decalFor[s] = null;
    }

    /** The server's kept blows for slot s (a first sight of a wounded body): they replace what the slot had. */
    public void setHits(int s, int[] args) {
        int n = Math.min(args.length, WoundRecord.KEEP);
        System.arraycopy(args, 0, hits, s * WoundRecord.KEEP, n);
        nHits[s] = (byte) n;
        decalFor[s] = null;
    }

    public void clear() {
        for (int i = 0; i < n; i++) { body[i] = null; decalFor[i] = null; keptBody[i] = null; }
        n = 0;
        slots.clear();
        clockOff = Double.NaN;
    }

    /** Drops every slot's body (new body data): each bakes again from its seed. */
    public void clearBodies() {
        for (int i = 0; i < n; i++) {
            body[i] = null;
            main[i] = -1;
            tier[i] = Governor.NONE;
            from[i] = Governor.NONE;
        }
    }

    private void move(int a, int b) {
        id[b] = id[a];
        System.arraycopy(ht, a * HIST, ht, b * HIST, HIST);
        System.arraycopy(hx, a * HIST, hx, b * HIST, HIST);
        System.arraycopy(hy, a * HIST, hy, b * HIST, HIST);
        System.arraycopy(hz, a * HIST, hz, b * HIST, HIST);
        System.arraycopy(hs, a * HIST, hs, b * HIST, HIST);
        System.arraycopy(hyaw, a * HIST, hyaw, b * HIST, HIST);
        hn[b] = hn[a]; delay[b] = delay[a]; delayWant[b] = delayWant[a];
        seed[b] = seed[a]; hasSeed[b] = hasSeed[a]; state[b] = state[a]; act[b] = act[a]; seenAt[b] = seenAt[a];
        goneAt[b] = goneAt[a]; dieAt[b] = dieAt[a];
        px[b] = px[a]; py[b] = py[a]; pz[b] = pz[a]; pstride[b] = pstride[a];
        pyaw[b] = pyaw[a]; pmoving[b] = pmoving[a]; pspeed[b] = pspeed[a]; d2[b] = d2[a];
        sYaw[b] = sYaw[a]; sSpeed[b] = sSpeed[a]; sT[b] = sT[a]; moveW[b] = moveW[a]; strideAmp[b] = strideAmp[a]; moveOn[b] = moveOn[a];
        huntW[b] = huntW[a]; lastState[b] = lastState[a];
        sGoal[b] = sGoal[a]; sDiv[b] = sDiv[a]; sOver[b] = sOver[a]; sOverAt[b] = sOverAt[a]; lookW[b] = lookW[a]; lookT[b] = lookT[a];
        pile[b] = pile[a]; pileNext[b] = pileNext[a]; pileTick[b] = pileTick[a]; pileFrom[b] = pileFrom[a]; pileRole[b] = pileRole[a]; pileAt[b] = pileAt[a]; pileFromPh[b] = pileFromPh[a];
        pileFromLeg[b] = pileFromLeg[a]; pileFromSway[b] = pileFromSway[a];
        strideClip[b] = strideClip[a]; stridePh[b] = stridePh[a]; strideLeg[b] = strideLeg[a]; strideSway[b] = strideSway[a];
        climbV[b] = climbV[a]; lastY[b] = lastY[a]; runClip[b] = runClip[a];
        body[b] = body[a]; tier[b] = tier[a]; gait[b] = gait[a]; lost[b] = lost[a];
        broken[b] = broken[a]; nHits[b] = nHits[a]; decalN[b] = decalN[a]; decalFor[b] = decalFor[a]; fit[b] = fit[a];
        fitPitch[b] = fitPitch[a]; fitRoll[b] = fitRoll[a]; fitDrop[b] = fitDrop[a];
        System.arraycopy(hits, a * WoundRecord.KEEP, hits, b * WoundRecord.KEEP, WoundRecord.KEEP);
        System.arraycopy(decalPos, a * WoundRecord.KEEP, decalPos, b * WoundRecord.KEEP, WoundRecord.KEEP);
        System.arraycopy(decalAux, a * WoundRecord.KEEP, decalAux, b * WoundRecord.KEEP, WoundRecord.KEEP);
        tierAt[b] = tierAt[a]; from[b] = from[a]; fromAt[b] = fromAt[a]; fromLen[b] = fromLen[a];
        drawnFrame[b] = drawnFrame[a];
        light[b] = light[a]; lightFrame[b] = lightFrame[a]; lightX[b] = lightX[a]; lightY[b] = lightY[a]; lightZ[b] = lightZ[a];
        hurtUntil[b] = hurtUntil[a];
        System.arraycopy(keptPose, a * POSE_KEEP, keptPose, b * POSE_KEEP, POSE_KEEP);
        keptFrame[b] = keptFrame[a]; keptBody[b] = keptBody[a];
        main[b] = main[a]; prev[b] = prev[a]; switchT[b] = switchT[a]; movePhase[b] = movePhase[a]; lastT[b] = lastT[a];
        prevMovePhase[b] = prevMovePhase[a]; lastWalked[b] = lastWalked[a]; shot[b] = shot[a]; shotT[b] = shotT[a]; pendShot[b] = pendShot[a]; pendAt[b] = pendAt[a];
    }

    /** Blocks a tick past which two samples are a jump, not a walk: 3x the crowd's sprint (HordeTuning.runSpeed 0.17). */
    public static final double JUMP_SPEED = 0.51;
    /** Jumps cut since last taken (count.crowd.jumps). */
    public static int jumps;

    public static int takeJumps() { int j = jumps; jumps = 0; return j; }

    /** Folds a snapshot's server tick into the clock offset ({@code now} = client game time plus partial tick). */
    public void clock(int serverTick, double now) {
        double off = serverTick - now;
        clockOff = Double.isNaN(clockOff) || Math.abs(off - clockOff) > 60 ? off : Math.max(off, clockOff - 0.02);
    }

    /** Adds a server sample (tick st) to a body's path. */
    public void sample(int s, int st, float x, float y, float z, float yaw) {
        int o = s * HIST;
        int k = hn[s];
        if (k > 0 && st <= ht[o + k - 1]) {
            // A resend of the same tick (or out of order): replace the newest.
            if (st < ht[o + k - 1]) return;
            k = --hn[s];
        }
        double walked = k == 0 ? 0 : hs[o + k - 1] + Math.hypot(x - hx[o + k - 1], z - hz[o + k - 1]);
        if (k > 0) {
            double gap = st - ht[o + k - 1];
            if (gap > 0 && gap < 40) delayWant[s] = (float) Math.min(12, gap + 1.5);
            double step = Math.hypot(x - hx[o + k - 1], z - hz[o + k - 1]);
            // A jump: more than 8 blocks (a fold and back), faster than any body goes (3x a sprint: a body moved
            // server-side, or a sample from a different body), or a catch-up after a long unsent gap. Never slid across
            // (Jams 2026-12-20: "infected moving at blazing speeds between buildings"): the path starts again there.
            if (step > 8 || gap > 0 && step / gap > JUMP_SPEED || gap > 24 && step > 2) {
                k = hn[s] = 0;
                jumps++;
            }
        }
        if (k == HIST) {
            System.arraycopy(ht, o + 1, ht, o, HIST - 1); System.arraycopy(hx, o + 1, hx, o, HIST - 1);
            System.arraycopy(hy, o + 1, hy, o, HIST - 1); System.arraycopy(hz, o + 1, hz, o, HIST - 1);
            System.arraycopy(hyaw, o + 1, hyaw, o, HIST - 1); System.arraycopy(hs, o + 1, hs, o, HIST - 1);
            k = --hn[s];
        }
        int i = o + k;
        hn[s] = k + 1;
        ht[i] = st; hx[i] = x; hy[i] = y; hz[i] = z; hyaw[i] = yaw; hs[i] = walked;
    }

    /**
     * Where body {@code s} is drawn at client time t, into px/py/pz, pyaw (atan2(z, x)), pstride (distance walked),
     * pmoving (0..1) and pspeed (blocks a tick along its path).
     */
    /**
     * A heap role (-1 none) with the server tick of the sample it came in: applied by {@link #play} once the body's
     * playback reaches that tick, so the crest and drop one-shots run in step with the path the sim scripted for them.
     */
    public void pileSample(int s, int st, int role) {
        if (role == pileNext[s]) return;
        pileNext[s] = (byte) role;
        pileTick[s] = st;
    }

    public void play(int s, float t) {
        int o = s * HIST;
        int n = hn[s];
        if (n == 0) return;
        if (delay[s] < delayWant[s]) delay[s] = Math.min(delayWant[s], delay[s] + 0.05f);
        else if (delay[s] > delayWant[s]) delay[s] = Math.max(delayWant[s], delay[s] - 0.05f);
        double r = t + (Double.isNaN(clockOff) ? 0 : clockOff) - delay[s];
        if (pile[s] != pileNext[s] && r >= pileTick[s]) pile[s] = pileNext[s];
        int k = n - 1;
        while (k > 0 && ht[o + k] > r) k--;
        if (k >= n - 1 || n == 1) {
            k = n - 1;
            px[s] = hx[o + k]; py[s] = hy[o + k]; pz[s] = hz[o + k]; pstride[s] = hs[o + k];
            pyaw[s] = hyaw[o + k];
            pmoving[s] = 0;
            pspeed[s] = 0;
            if (n > 1) moveYaw(s, o + k - 1, o + k, 0);
            return;
        }
        int a = o + k, b = a + 1;
        double span = Math.max(1e-3, ht[b] - ht[a]);
        double f = Math.max(0, Math.min(1, (r - ht[a]) / span));
        px[s] = hx[a] + (hx[b] - hx[a]) * f;
        py[s] = hy[a] + (hy[b] - hy[a]) * f;
        pz[s] = hz[a] + (hz[b] - hz[a]) * f;
        pstride[s] = hs[a] + (hs[b] - hs[a]) * f;
        pyaw[s] = lerpAngle((float) f, hyaw[a], hyaw[b]);
        double speed = (hs[b] - hs[a]) / span;
        pmoving[s] = (float) Math.min(1, speed * 12);
        pspeed[s] = (float) speed;
        moveYaw(s, a, b, speed);
    }

    /** Ticks the eased speed takes to cover most of a change, and the same for the facing. */
    static final float SPEED_EASE = 3f, YAW_EASE = 2.5f;
    /** The most the drawn facing turns, radians a tick. */
    static final float TURN_MAX = 0.45f;

    /**
     * Eases this frame's facing and speed (call after {@link #play}; it rewrites pyaw, pspeed and pmoving). The path
     * is straight lines between the server's samples, so its direction and speed change in steps at every sample (five
     * times a second up close): drawn raw, a body snapped to each new heading and its clips flicked between walk and
     * run. A body seen for the first time, or again after a gap, takes the raw values.
     */
    public void smooth(int s, float t) {
        float last = sT[s], dt = t - last;
        if (Float.isNaN(last) || dt < 0 || dt > 10) {
            sYaw[s] = sGoal[s] = pyaw[s];
            sSpeed[s] = pspeed[s];
            sDiv[s] = Float.NaN;
            sOver[s] = 0;
        } else if (dt > 0) {
            // Slowing eases twice as fast as speeding up: a body that has stopped shouldn't stride on the spot.
            float ease = pspeed[s] < sSpeed[s] ? SPEED_EASE * 0.5f : SPEED_EASE;
            sSpeed[s] += (pspeed[s] - sSpeed[s]) * (1 - (float) Math.exp(-dt / ease));
            long h = IdleLife.mix(seed[s] ^ 0x7E1A7E1AL);
            // Each body answers a new heading in its own time and at its own rate (no two wheel together).
            float raw = pyaw[s];
            float off = (float) Math.toRadians(wrapDegrees(Math.toDegrees(raw - sGoal[s])));
            float delay = turnDelay(h, state[s]);
            if (Math.abs(off) < SMALL_TURN) {
                sGoal[s] = raw;
                sDiv[s] = Float.NaN;
            } else {
                if (Float.isNaN(sDiv[s])) sDiv[s] = t;
                // Moving, it can't face far from the way it goes (it would walk sideways): a wide swing is answered at once.
                float travel = Math.abs((float) Math.toRadians(wrapDegrees(Math.toDegrees(raw - sYaw[s]))));
                float moving = Math.min(1, sSpeed[s] / 0.03f);
                float wide = Math.max(0, Math.min(1, (travel - MAX_SIDEWAYS) / (MAX_SIDEWAYS * 0.7f)));
                if (t - sDiv[s] >= delay * (1 - 0.75f * moving * wide)) {
                    // A share of bodies swing past the new heading a little and come back.
                    if (overshoots(h) && Math.abs(off) > OVERSHOOT_FROM) {
                        sOver[s] = Math.signum(off) * Math.min(OVERSHOOT_MAX, Math.abs(off) * 0.18f);
                        sOverAt[s] = t;
                    }
                    sGoal[s] = raw;
                    sDiv[s] = Float.NaN;
                }
            }
            float over = 0;
            if (sOver[s] != 0) {
                float u = (t - sOverAt[s]) / OVERSHOOT_TICKS;
                if (u >= 1 || Float.isNaN(u)) sOver[s] = 0;
                else over = sOver[s] * (float) Math.sin(Math.PI * Math.max(0, u));
            }
            float rate = turnRate(h);
            float d = (float) Math.toRadians(wrapDegrees(Math.toDegrees(sGoal[s] + over - sYaw[s])));
            float step = d * (1 - (float) Math.exp(-dt * rate / YAW_EASE)), max = TURN_MAX * rate * dt;
            sYaw[s] += Math.max(-max, Math.min(max, step));
        }
        sT[s] = t;
        pyaw[s] = sYaw[s];
        pspeed[s] = sSpeed[s];
        pmoving[s] = Math.min(1, sSpeed[s] * 12);
    }

    /** A swing smaller than this (radians) is followed at once: only real changes of heading wait. */
    static final float SMALL_TURN = (float) Math.toRadians(12);
    /** How far a moving body's facing may lag the way it goes before it must turn (radians). */
    static final float MAX_SIDEWAYS = (float) Math.toRadians(35);
    /** Overshoot: only past this swing (radians), at most this far, over this many ticks. */
    static final float OVERSHOOT_FROM = (float) Math.toRadians(30), OVERSHOOT_MAX = (float) Math.toRadians(14), OVERSHOOT_TICKS = 12;
    /** The longest a calm body waits before answering a new heading, ticks. */
    static final float TURN_DELAY_MAX = 12;

    /** Ticks this body waits before answering a new heading: its own, shorter the more roused it is. */
    static float turnDelay(long h, byte state) {
        float own = ((h >>> 3) & 1023) / 1023f * TURN_DELAY_MAX;
        return own * (state == com.jams.relicforge.core.horde.Horde.CHASE ? 0.3f
                : state == com.jams.relicforge.core.horde.Horde.ALERT ? 0.5f : 1f);
    }

    /** How fast this body turns, x0.6 to x1.5 of the base ease and limit. */
    static float turnRate(long h) {
        return 0.6f + ((h >>> 17) & 1023) / 1023f * 0.9f;
    }

    /** Whether this body swings past a new heading (about a quarter of them). */
    static boolean overshoots(long h) {
        return ((h >>> 29) & 3) == 0;
    }

    /**
     * Eases how far body s's look has gone over to the viewer (0..1) toward {@code want}, at its own pace (3 to 15
     * ticks), and returns it. Not every calm body looks: an alert one looks only if its seed says it does.
     */
    public float look(int s, float t, boolean want, boolean alertOnly) {
        long h = IdleLife.mix(seed[s] ^ 0x100C100CL);
        if (want && alertOnly && ((h >>> 5) & 3) == 0) want = false;
        float last = lookT[s], dt = Float.isNaN(last) ? 0 : Math.max(0, Math.min(10, t - last));
        lookT[s] = t;
        float pace = 3 + ((h >>> 9) & 1023) / 1023f * 12;
        float goal = want ? 1 : 0;
        lookW[s] += (goal - lookW[s]) * (1 - (float) Math.exp(-dt / pace));
        return lookW[s];
    }

    /** How far ahead of the body its head is turned into the turn it is making (degrees): the head leads, the hips follow. */
    public float turnLead(int s) {
        long h = IdleLife.mix(seed[s] ^ 0x7E1A7E1AL);
        float lead = 0.35f + ((h >>> 41) & 255) / 255f * 0.45f;
        float d = wrapDegrees(Math.toDegrees(sGoal[s] - sYaw[s]));
        return Math.max(-40, Math.min(40, d * lead));
    }

    /** Turns the drawn facing to the way samples a -> b go, more the faster it goes (sideways sliding otherwise). */
    private void moveYaw(int s, int a, int b, double speed) {
        double dx = hx[b] - hx[a], dz = hz[b] - hz[a];
        if (dx * dx + dz * dz < 1e-4) return;
        float w = (float) Math.max(0, Math.min(1, (speed - 0.02) / 0.05));
        if (w > 0) pyaw[s] = lerpAngle(w, pyaw[s], (float) Math.atan2(dz, dx));
    }

    /** As the old code: the difference wrapped through degrees (Mth.wrapDegrees), radians in and out. */
    static float lerpAngle(float f, float a, float b) {
        float d = wrapDegrees(Math.toDegrees(b - a));
        return a + (float) Math.toRadians(d) * f;
    }

    /** Mth.wrapDegrees(double), as a float. */
    static float wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return (float) d;
    }

    private static int[] grow(int[] a, int c) { return a == null ? new int[c] : java.util.Arrays.copyOf(a, c); }
    private static long[] grow(long[] a, int c) { return a == null ? new long[c] : java.util.Arrays.copyOf(a, c); }
    private static float[] grow(float[] a, int c) { return a == null ? new float[c] : java.util.Arrays.copyOf(a, c); }
    private static double[] grow(double[] a, int c) { return a == null ? new double[c] : java.util.Arrays.copyOf(a, c); }
    private static byte[] grow(byte[] a, int c) { return a == null ? new byte[c] : java.util.Arrays.copyOf(a, c); }
    private static boolean[] grow(boolean[] a, int c) { return a == null ? new boolean[c] : java.util.Arrays.copyOf(a, c); }
}
