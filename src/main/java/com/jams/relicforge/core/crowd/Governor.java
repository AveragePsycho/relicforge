package com.jams.relicforge.core.crowd;

/**
 * The frame governor (horde rework W2, made stable in R4): picks each body's detail (FULL, MID, FAR or SKIP) so the
 * crowd stays under a vertex budget, nearest bodies first, and so that a body's detail changes rarely. Pure;
 * preallocated; no sort (bodies are bucketed into 1-block rings by a counting sort and the rings walked).
 *
 * <p>Wanted detail by (apparent) distance, with 20% hysteresis on each line so a body walking along one doesn't
 * flicker: FULL within 12 blocks (at most {@link #MAX_FULL_NEAR} of them, and only with its full mesh baked), MID to
 * 24, FAR to the far line, SKIP past it.
 *
 * <p>Bodies new this frame ({@code prev == NONE}) are placed at once, as one plan: wanted tiers, then over budget FULL
 * bodies farthest first go to MID (never below 2 FULL while any body is within 6 blocks), then MID farthest first to
 * FAR, then the farthest FAR bodies are skipped; under 60% of the budget the nearest MID bodies with a full mesh go to
 * FULL until 80% is used.
 *
 * <p>Bodies already drawn only change for a reason that lasts:
 * <ul>
 *   <li>distance: past a line by 20%; a change then holds the body ({@link #held}) for a while (the caller's lock,
 *       20 ticks) unless the body crossed a whole band;</li>
 *   <li>pressure: the drawn ({@link #culled} false) vertices over the eased budget for {@link #HOLD_FRAMES} frames in a
 *       row; then at most {@link #MOVES} bodies a frame step down one tier, farthest first ({@link #RUSH_MOVES} when
 *       over by half);</li>
 *   <li>room: every body in range (drawn or culled, so turning round changes nothing) under 90% of the eased budget
 *       for {@link #HOLD_FRAMES} frames; then at most {@link #MOVES} bodies a frame step up toward their wanted tier,
 *       nearest first, and under 60% the nearest MID bodies with a full mesh go to FULL (to 80%). A body that wants
 *       more detail while there is no room can take it from a body twice as far that has more than its distance
 *       wants ({@link #TRADES} a frame).</li>
 * </ul>
 */
public final class Governor {
    public static final byte FULL = 0, MID = 1, FAR = 2, SKIP = 3, NONE = 4;
    /** FULL bodies chosen by distance (heroes); promotions with headroom may add more. */
    public static final int MAX_FULL_NEAR = 8;
    public static final float FULL_R = 12, MID_R = 24, FAR_R = 64, FAR_R_NO_CELLS = 128;
    /** Hysteresis on every line, as a share of its distance. */
    public static final float HYST = 0.2f;
    /** Rings (1 block each); everything past the last ring shares it. */
    public static final int RINGS = 130;
    /** Frames pressure or room must last before bodies move for it. */
    public static final int HOLD_FRAMES = 10;
    /** Bodies moved a frame for pressure or room; for pressure over 1.5x the budget. */
    public static final int MOVES = 8, RUSH_MOVES = 32;
    /** Detail trades (a near body takes a far body's detail) a frame. */
    public static final int TRADES = 4;
    /** Promotions to restore detail stop at this share of the budget. */
    public static final float ROOM = 0.9f;
    /** Headroom makes FULL bodies only nearer than this (apparent blocks). */
    public static final float HEADROOM_R = 18;
    /** Budget easing a frame (the learned budget moves; the plan follows it slowly). */
    public static final float EASE = 0.05f;

    // ---- inputs, per body k in range (set by the caller, then run)
    public float[] dist = new float[0];
    public int[] vFull = new int[0], vMid = new int[0], vFar = new int[0];
    public boolean[] hasFull = new boolean[0];
    /** The body's tier now (NONE when new). */
    public byte[] prev = new byte[0];
    /** Changed lately: hold it (except across a whole band). */
    public boolean[] held = new boolean[0];
    /** Outside the view this frame (still planned for, not counted as drawn). */
    public boolean[] culled = new boolean[0];
    /** The most detail the body may have (FULL: no ceiling). Crowd corpses (R5) get one by their rank. */
    public byte[] ceiling = new byte[0];
    /** Stepped down first under pressure, before any other body (crowd corpses, R5). */
    public boolean[] yields = new boolean[0];
    // ---- output
    public byte[] tier = new byte[0];
    /** Bodies near to far (indices into the arrays above), valid after run. */
    public int[] order = new int[0];

    /** Results of the last run: vertices planned for every body in range, of them the drawn ones; moves. */
    public int used, drawnUsed, demoted, promoted;
    public float farLine = FAR_R;
    /** Promote with headroom (off only in benches that compare a fixed amount of work). */
    public boolean promote = true;

    /** The eased budget (0 before the first run). */
    public float eased;
    /**
     * The drawn vertices' recent peak (decays by 0.5% of the budget a frame, so about 3 s from a full budget): room
     * and headroom are judged by it, so turning away from a crowd for a moment frees nothing.
     */
    public float peak;
    private int pressureFrames, roomFrames, headroomFrames;

    private final int[] ringCount = new int[RINGS + 1];

    /** Room for n bodies (grows; allocation only when the crowd outgrows the arrays). */
    public void ensure(int n) {
        if (dist.length >= n) return;
        int c = Math.max(n, dist.length * 2);
        dist = java.util.Arrays.copyOf(dist, c);
        vFull = java.util.Arrays.copyOf(vFull, c);
        vMid = java.util.Arrays.copyOf(vMid, c);
        vFar = java.util.Arrays.copyOf(vFar, c);
        hasFull = java.util.Arrays.copyOf(hasFull, c);
        prev = java.util.Arrays.copyOf(prev, c);
        held = java.util.Arrays.copyOf(held, c);
        culled = java.util.Arrays.copyOf(culled, c);
        ceiling = java.util.Arrays.copyOf(ceiling, c);
        yields = java.util.Arrays.copyOf(yields, c);
        tier = java.util.Arrays.copyOf(tier, c);
        order = java.util.Arrays.copyOf(order, c);
    }

    /** Forgets the pressure and room counts and the eased budget (a new world, a reset crowd). */
    public void reset() {
        eased = peak = 0;
        used = drawnUsed = 0;
        pressureFrames = roomFrames = headroomFrames = 0;
    }

    private int verts(int k, byte t) {
        return t == FULL ? vFull[k] : t == MID ? vMid[k] : t == FAR ? vFar[k] : 0;
    }

    /** The detail a body wants by distance alone, against its tier now (NONE: the plain lines). */
    public static byte wanted(float d, byte prev, float farLine) {
        if (d < line(FULL_R, FULL, prev)) return FULL;
        if (d < line(MID_R, MID, prev)) return MID;
        if (d < line(farLine, FAR, prev)) return FAR;
        return SKIP;
    }

    private static float line(float r, byte tierInside, byte prev) {
        if (prev == NONE) return r;
        return prev <= tierInside ? r * (1 + HYST) : r * (1 - HYST);
    }

    /**
     * Chooses tiers for {@code n} bodies under {@code budget} vertices. Returns the vertices planned for all of them
     * (drawn and culled).
     */
    public int run(int n, int budget) {
        demoted = promoted = 0;
        if (eased <= 0) eased = budget;
        else eased += (budget - eased) * EASE;
        float b = eased;
        // Counting sort into 1-block rings.
        java.util.Arrays.fill(ringCount, 0);
        for (int k = 0; k < n; k++) ringCount[ring(dist[k]) + 1]++;
        for (int r = 1; r <= RINGS; r++) ringCount[r] += ringCount[r - 1];
        for (int k = 0; k < n; k++) order[ringCount[ring(dist[k])]++] = k;

        // 1. Bodies already drawn: their wanted tier by distance (sticky FULL heroes first: a hero keeps its place
        //    until it walks out, a newcomer takes a free one).
        int full = 0, uOld = 0, uOldDrawn = 0;
        boolean close = false;
        // A FULL body past its line keeps FULL (the headroom's) while the drawn crowd's peak is under 80%.
        boolean keepFull = promote && peak < b * 0.8f;
        for (int i = 0; i < n; i++) {
            int k = order[i];
            if (dist[k] < 6) close = true;
            byte p = prev[k];
            if (p == NONE) continue;
            byte w = wanted(dist[k], p, farLine);
            byte t = p;
            if (w > p) {
                // Farther than its tier's line by 20%: down, unless held (then only a whole band moves it). A FULL
                // body still within MID keeps FULL while there is headroom.
                boolean headroomFull = keepFull && p == FULL && w == MID;
                if (!headroomFull && (!held[k] || w - p >= 2)) t = w;
            }
            if (t == FULL && !hasFull[k]) t = MID;
            if (t < ceiling[k]) t = ceiling[k];
            tier[k] = t;
            if (t == FULL && dist[k] < FULL_R * (1 + HYST)) full++;
        }
        for (int i = 0; i < n; i++) {
            int k = order[i];
            if (prev[k] == NONE) continue;
            uOld += verts(k, tier[k]);
            if (!culled[k]) uOldDrawn += verts(k, tier[k]);
        }

        // 2. New bodies: one plan in what the drawn others leave (new bodies out of view take their wanted tier; if
        //    that is too much once they show, pressure moves them).
        int uNew = 0;
        int fullNew = 0;
        for (int i = 0; i < n; i++) {
            int k = order[i];
            if (prev[k] != NONE) continue;
            byte t = wanted(dist[k], NONE, farLine);
            if (t < ceiling[k] && ceiling[k] != SKIP) t = ceiling[k];
            if (t == FULL) {
                if (full >= MAX_FULL_NEAR || !hasFull[k]) t = MID;
                else { full++; fullNew++; }
            }
            tier[k] = t;
            uNew += verts(k, t);
        }
        int uNewDrawn = 0;
        for (int k = 0; k < n; k++) if (prev[k] == NONE && !culled[k]) uNewDrawn += verts(k, tier[k]);
        if (uNew > 0) {
            float left = b - uOldDrawn;
            uNew = uNewDrawn;
            for (int i = n - 1; i >= 0 && uNew > left; i--) {
                int k = order[i];
                if (prev[k] != NONE || culled[k] || tier[k] != FULL) continue;
                if (close && full <= 2) break;
                tier[k] = MID;
                full--;
                uNew += vMid[k] - vFull[k];
                demoted++;
            }
            for (int i = n - 1; i >= 0 && uNew > left; i--) {
                int k = order[i];
                if (prev[k] != NONE || culled[k] || tier[k] != MID) continue;
                tier[k] = FAR;
                uNew += vFar[k] - vMid[k];
                demoted++;
            }
            for (int i = n - 1; i >= 0 && uNew > left; i--) {
                int k = order[i];
                if (prev[k] != NONE || culled[k] || tier[k] != FAR) continue;
                tier[k] = SKIP;
                uNew -= vFar[k];
                demoted++;
            }
            if (promote && Math.max(peak, uOldDrawn) + uNew < b * 0.6f) {
                int cap = (int) (b * 0.8f - Math.max(peak, uOldDrawn));
                for (int i = 0; i < n; i++) {
                    int k = order[i];
                    if (prev[k] != NONE || culled[k] || tier[k] != MID || !hasFull[k] || ceiling[k] > FULL) continue;
                    int add = vFull[k] - vMid[k];
                    if (uNew + add > cap) continue;
                    tier[k] = FULL;
                    uNew += add;
                    promoted++;
                }
            }
        }
        int u = uOld;
        int uDrawn = uOldDrawn;
        for (int k = 0; k < n; k++) {
            if (prev[k] != NONE) continue;
            u += verts(k, tier[k]);
            if (!culled[k]) uDrawn += verts(k, tier[k]);
        }

        // 3. Pressure: drawn bodies over the budget for a while step down, farthest first, a few a frame.
        boolean rush = uDrawn > b * 1.5f;
        pressureFrames = uDrawn > b ? pressureFrames + 1 : 0;
        if (pressureFrames >= HOLD_FRAMES || rush) {
            int moves = rush ? RUSH_MOVES : MOVES;
            // Bodies that yield (corpses) go first, any tier, farthest first, down to nothing if need be.
            for (byte from = FULL; from <= FAR && moves > 0 && uDrawn > b; from++) {
                for (int i = n - 1; i >= 0 && moves > 0 && uDrawn > b; i--) {
                    int k = order[i];
                    if (!yields[k] || prev[k] == NONE || culled[k] || tier[k] != from) continue;
                    byte to = (byte) (from + 1);
                    int d = verts(k, to) - verts(k, from);
                    tier[k] = to;
                    if (from == FULL && dist[k] < FULL_R * (1 + HYST)) full--;
                    uDrawn += d;
                    u += d;
                    moves--;
                    demoted++;
                }
            }
            // FULL to MID first (keeping 2 while a body is within 6), then MID to FAR, then FAR out.
            for (byte from = FULL; from <= FAR && moves > 0 && uDrawn > b; from++) {
                for (int i = n - 1; i >= 0 && moves > 0 && uDrawn > b; i--) {
                    int k = order[i];
                    if (prev[k] == NONE || culled[k] || held[k] || tier[k] != from) continue;
                    if (from == FULL && close && full <= 2) break;
                    byte to = (byte) (from + 1);
                    int d = verts(k, to) - verts(k, from);
                    tier[k] = to;
                    if (from == FULL) full--;
                    uDrawn += d;
                    u += d;
                    moves--;
                    demoted++;
                }
            }
        }

        // 4. Room (by the drawn peak): step bodies up toward what their distance wants, nearest first.
        peak = Math.max(uDrawn, peak - b * 0.005f);
        roomFrames = peak <= b * ROOM ? roomFrames + 1 : 0;
        headroomFrames = peak < b * 0.6f ? headroomFrames + 1 : 0;
        int moves = MOVES, trades = TRADES;
        for (int i = 0; i < n && (moves > 0 || trades > 0); i++) {
            int k = order[i];
            byte p = prev[k];
            if (p == NONE || held[k]) continue;
            byte cur = tier[k];
            if (cur != p) continue;   // moved already this frame
            // Wanted: by the 20% lines toward a body coming nearer, by the plain lines for one held back by budget.
            byte w = (byte) Math.min(wanted(dist[k], p, farLine), wanted(dist[k], NONE, farLine));
            if (w >= cur) continue;
            byte to = (byte) (cur - 1);
            if (to < ceiling[k]) continue;
            if (to == FULL && (!hasFull[k] || full >= MAX_FULL_NEAR)) continue;
            int add = verts(k, to) - verts(k, cur);
            if (moves > 0 && roomFrames >= HOLD_FRAMES && peak + add <= b * ROOM) {
                tier[k] = to;
                u += add;
                peak += add;
                if (!culled[k]) uDrawn += add;
                if (to == FULL) full++;
                moves--;
                promoted++;
                continue;
            }
            if (trades <= 0) continue;
            // No room: take it from the farthest body (twice as far or more) that has more than its distance wants
            // (a few tries a frame; the search walks from the far end and stops at twice the distance).
            trades--;
            for (int j = n - 1; j > i; j--) {
                int q = order[j];
                if (dist[q] < dist[k] * 2) break;
                byte qt = tier[q];
                if (prev[q] == NONE || held[q] || qt != prev[q] || qt >= FAR) continue;
                if (wanted(dist[q], NONE, farLine) <= qt) continue;
                byte qto = (byte) (qt + 1);
                int give = verts(q, qt) - verts(q, qto);
                if (give < add) continue;
                tier[q] = qto;
                tier[k] = to;
                u += add - give;
                if (!culled[k]) uDrawn += add;
                if (!culled[q]) uDrawn -= give;
                if (qt == FULL) full--;
                if (to == FULL) full++;
                promoted++;
                demoted++;
                break;
            }
        }
        // Headroom: the nearest MID bodies with a full mesh up to FULL (mid meshes lose growth and mould detail).
        if (promote && headroomFrames >= HOLD_FRAMES) {
            int cap = (int) (b * 0.8f);
            moves = MOVES;
            for (int i = 0; i < n && moves > 0; i++) {
                int k = order[i];
                if (prev[k] == NONE || held[k] || culled[k] || tier[k] != MID || prev[k] != MID || !hasFull[k] || ceiling[k] > FULL) continue;
                // Only well inside MID: walking out to the FAR line (a whole band down) then takes longer than the hold.
                if (dist[k] >= HEADROOM_R) continue;
                int add = vFull[k] - vMid[k];
                if (peak + add > cap) continue;
                tier[k] = FULL;
                u += add;
                uDrawn += add;
                peak += add;
                moves--;
                promoted++;
            }
        }
        used = u;
        drawnUsed = uDrawn;
        return u;
    }

    private static int ring(float d) {
        int r = (int) d;
        return r < 0 ? 0 : Math.min(RINGS - 1, r);
    }
}
