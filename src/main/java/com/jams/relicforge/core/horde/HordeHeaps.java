package com.jams.relicforge.core.horde;

import java.util.Arrays;

/**
 * Round 7 B1 part 2: a heap against a wall is bodies, not a height. The crowd's pile height still decides when a climb
 * opens (Horde.updatePiles, step); this gives the bodies in a heaped wall cell and the cell behind it roles and places
 * the client draws them by (rules in core.bake.PileRoom, mirrored here; blocks, "dist" = distance from the wall face,
 * positive on the heap side):
 * <ul>
 * <li>BRACE: the first to arrive take slots (layer L 0 on the ground, row r 0 at the face), at dist BRACE_REACH +
 *   r x ROW and LAYER x L up, a ramp (layer L only over rows r with L + r below the heap's layers), gliding in over
 *   ~9 ticks; they stand still and are stood on.</li>
 * <li>CLIMB: the later ones, on the heap top under them, kept CLIMB_REACH or more from the face.</li>
 * <li>CREST: a body taking the climb link: CREST_TICKS, scripted (in to HAUL_REACH, up to the wall top + CREST_LIFT,
 *   then over the near top edge: it rises clear of the wall before it moves over it, never through the top block).</li>
 * <li>DROP: off a wall one block thick: DROP_TICKS, slide to the far face + DROP_BACK at the top, then fall away; -1
 *   when it lands. A thicker top is walked on.</li>
 * </ul>
 * Roles rotate: a heap's braces are let go (-1) once nobody has climbed it for RELEASE_TICKS, or after BRACE_MAX
 * ticks each (the slot goes to the next arrival), so nobody is buried for good. Bodies with a role face the wall
 * squarely. Only hunting bodies (CHASE) take roles; the role goes on the wire in the act bits (Horde.wireAct).
 */
final class HordeHeaps {
    public static final byte NONE = -1, BRACE = 0, CLIMB = 1, CREST = 2, DROP = 3;
    // The room rules are the animation thread's (core.bake.PileRoom, ClipPick's one-shot lengths): the client fits each
    // body's clips to exactly these places. Copied, not referenced (tools/horde_sim compiles core.horde without the
    // client libraries those classes pull in); HordeSpacingTest checks they still match.
    static final float BRACE_REACH = 0.5f, CLIMB_REACH = 0.85f, HAUL_REACH = 0.45f, CREST_LIFT = 0.3f, HAUL_END = 0.45f,
            SWING_END = 0.65f, DROP_SLIDE = 0.35f, DROP_BACK = 0.3f, OVER = 1.0f;
    static final int CREST_TICKS = 30, DROP_TICKS = 18;
    /** A row and a layer of the heap (blocks), the rows a heap has (the wall cell and the one behind) and most layers. */
    static final float ROW = 0.62f, LAYER = 0.62f;
    static final int ROWS = 3, LAYERS = 8;
    /** Glide into a slot: a share of the way a tick (~9 ticks to settle). */
    static final float GLIDE = 0.22f;
    /** A heap whose pile is under this (blocks) has no roles yet. */
    static final float MIN_PILE = 0.3f;
    static final int RELEASE_TICKS = 40, BRACE_MAX = 1200;
    /**
     * How far above its feet a body on the heap reaches and hauls itself up from: the climb opens once the heap's
     * second row (where climbers stand, CLIMB_REACH out) is within this of the wall top.
     */
    static final float HAUL_UP = 2.5f;

    private final Horde h;
    byte[] role = new byte[256], face = new byte[256], slotL = new byte[256], slotR = new byte[256];
    int[] roleT = new int[256], heapW = new int[256], since = new int[256], topNode = new int[256], landNode = new int[256];
    float[] plane = new float[256], lat = new float[256], y0 = new float[256], d0 = new float[256], topY = new float[256],
            landY = new float[256];

    // This tick's heaps: wall cell, face, the cell behind (-1), layers, slot marks, the oldest waiting body.
    private int heapN;
    private int[] hBraces = new int[16], hTo = new int[16];
    /** Columns either side a heap gathers from, and the braces every heap may take before it gives way to a bigger one. */
    static final int GATHER = 4, FOOTING = 2;
    private int[] hW = new int[16], hD = new int[16], hB = new int[16], hLayers = new int[16], hMarks = new int[16], hDy = new int[16],
            hOldest = new int[16], hOldestT = new int[16];
    private final LongIntMap heapAt = new LongIntMap(64);
    /** Last tick each heap (by wall cell) had a climber or a crest. */
    private final LongIntMap active = new LongIntMap(64);
    private long[] activeKeys = new long[16];
    private int activeN;

    HordeHeaps(Horde h) {
        this.h = h;
    }

    void grow(int n) {
        role = Arrays.copyOf(role, n); face = Arrays.copyOf(face, n); slotL = Arrays.copyOf(slotL, n); slotR = Arrays.copyOf(slotR, n);
        roleT = Arrays.copyOf(roleT, n); heapW = Arrays.copyOf(heapW, n); since = Arrays.copyOf(since, n);
        topNode = Arrays.copyOf(topNode, n); landNode = Arrays.copyOf(landNode, n);
        plane = Arrays.copyOf(plane, n); lat = Arrays.copyOf(lat, n); y0 = Arrays.copyOf(y0, n); d0 = Arrays.copyOf(d0, n);
        topY = Arrays.copyOf(topY, n); landY = Arrays.copyOf(landY, n);
    }

    void reset(int i) {
        role[i] = NONE;
        heapW[i] = -1;
        since[i] = 0;
    }

    void moveFrom(int last, int i) {
        role[i] = role[last]; face[i] = face[last]; slotL[i] = slotL[last]; slotR[i] = slotR[last];
        roleT[i] = roleT[last]; heapW[i] = heapW[last]; since[i] = since[last]; topNode[i] = topNode[last];
        landNode[i] = landNode[last]; plane[i] = plane[last]; lat[i] = lat[last]; y0[i] = y0[last]; d0[i] = d0[last];
        topY[i] = topY[last]; landY[i] = landY[last];
    }

    boolean heapAt(int node) {
        return heapAt.get(node) >= 0;
    }

    /** A role the sim moves by script or slot (no steering, no walking, not shoved by the spacing pass). */
    boolean owned(int i) {
        byte r = role[i];
        return r == BRACE || r == CREST || r == DROP;
    }

    boolean scripted(int i) {
        return role[i] == CREST || role[i] == DROP;
    }

    // ------------------------------------------------------------------ geometry along a face

    static float plane(int col, int d) {
        int ax = NavWorld.DX[d], az = NavWorld.DZ[d];
        return ax > 0 ? col + 1 : ax < 0 ? -col : az > 0 ? col + 1 : -col;
    }

    /** Distance of (x, z) from body i's face (positive on the heap side). */
    private float dist(int i, float x, float z) {
        int d = face[i];
        return plane[i] - (x * NavWorld.DX[d] + z * NavWorld.DZ[d]);
    }

    private void place(int i, float dist, float y) {
        int d = face[i], ax = NavWorld.DX[d], az = NavWorld.DZ[d];
        float s = plane[i] - dist, t = lat[i];
        h.x[i] = s * ax - t * az;
        h.z[i] = s * az + t * ax;
        h.y[i] = y;
    }

    private void faceWall(int i) {
        int d = face[i];
        h.face[i] = (float) Math.atan2(NavWorld.DZ[d], NavWorld.DX[d]);
        h.vx[i] = h.vz[i] = h.vy[i] = 0;
    }

    private void aim(int i, int w, int d) {
        face[i] = (byte) d;
        NavWorld nav = h.nav;
        int ax = NavWorld.DX[d], az = NavWorld.DZ[d];
        plane[i] = plane(ax != 0 ? nav.x(w) : nav.z(w), d);
        // Lateral (x * -az + z * ax): the wall column's middle, each body a little off it by seed.
        float j = (float) (Horde.hash01(h.seed[i] * 31 + 7) - 0.5) * 0.3f;
        lat[i] = -(nav.x(w) + 0.5f) * az + (nav.z(w) + 0.5f) * ax + j;
    }

    // ------------------------------------------------------------------ the crest (from Horde.move)

    /**
     * Body i (hunting) takes the climb link from node w toward d (orthogonal) up to node m: it crests instead of
     * stepping. False when it can't (not orthogonal): Horde.move then treats the link as shut.
     */
    boolean crest(int i, int w, int d, int m) {
        if ((d & 1) != 0) return false;
        aim(i, w, d);
        role[i] = CREST;
        roleT[i] = h.tick;
        heapW[i] = w;
        y0[i] = h.y[i];
        d0[i] = Math.max(HAUL_REACH, Math.min(CLIMB_REACH, dist(i, h.x[i], h.z[i])));
        topNode[i] = m;
        topY[i] = h.nav.footY(m);
        faceWall(i);
        noteActive(w);
        return true;
    }

    // ------------------------------------------------------------------ the tick (after move and spacing)

    void tick() {
        findHeaps();
        int now = h.tick;
        // Scripts, and who is in which heap.
        for (int i = 0; i < h.size; i++) {
            byte r = role[i];
            if (r == CREST) { crestStep(i, now); continue; }
            if (r == DROP) { dropStep(i, now); continue; }
            int k = h.node[i] < 0 || h.state[i] != Horde.CHASE ? -1 : heapAt.get(h.node[i]);
            if (r == BRACE && heapW[i] >= 0) {
                // A brace stays in its heap's slot while the heap lasts (its own node may read as either cell).
                int kk = heapAt.get(heapW[i]);
                if (kk >= 0 && h.state[i] == Horde.CHASE) k = kk;
            }
            if (k < 0) {
                if (r != NONE) { role[i] = NONE; heapW[i] = -1; }
                since[i] = 0;
                continue;
            }
            if (heapW[i] != hW[k]) { heapW[i] = hW[k]; since[i] = now; }
            if (r == BRACE) {
                int L = slotL[i], R = slotR[i], bit = 1 << (L * ROWS + R);
                boolean fits = L + R < hLayers[k] && (R == 0 || hB[k] >= 0) && (hMarks[k] & bit) == 0;
                boolean stale = now - roleT[i] > BRACE_MAX || now - active.get(hW[k]) > RELEASE_TICKS;
                if (fits && !stale) { hMarks[k] |= bit; continue; }
                role[i] = stale ? NONE : CLIMB;
                if (stale) { heapW[i] = -1; since[i] = now + RELEASE_TICKS * 3; }   // let go; not straight back in
                continue;
            }
            if (since[i] > now) continue;   // just let go of a slot
            role[i] = CLIMB;
            aim(i, hW[k], hD[k]);
            // The oldest arrival not bracing yet takes the next free slot (one a heap a tick).
            if (hOldest[k] < 0 || since[i] < hOldestT[k]) { hOldest[k] = i; hOldestT[k] = since[i]; }
            noteActive(hW[k]);
        }
        // Heaps along one wall gather into a few tall ones, not a low one in every column: a heap only grows while it
        // is the biggest within GATHER columns either side (or still a footing); the rest's climbers move along the
        // wall to the biggest (below), and they go over there.
        for (int k = 0; k < heapN; k++) hBraces[k] = Integer.bitCount(hMarks[k]);
        for (int k = 0; k < heapN; k++) {
            hTo[k] = -1;
            int best = hBraces[k];
            for (int side = -1; side <= 1; side += 2) {
                int w = hW[k];
                for (int step = 0; step < GATHER; step++) {
                    int sd = (hD[k] + (side < 0 ? 6 : 2)) & 7;
                    int nw = h.nav.link(w, sd);
                    if (nw < 0 || Math.abs(h.nav.linkDy(w, sd)) > 1) break;
                    int kk = heapAt.get(nw);
                    if (kk < 0 || hW[kk] != nw || hD[kk] != hD[k]) break;
                    if (hBraces[kk] > best) { best = hBraces[kk]; hTo[k] = kk; }
                    w = nw;
                }
            }
        }
        // New braces: lowest layer first, then nearest the face.
        for (int k = 0; k < heapN; k++) {
            int i = hOldest[k];
            if (i < 0) continue;
            if (hTo[k] >= 0 && hBraces[k] >= FOOTING) continue;
            outer:
            for (int L = 0; L < hLayers[k]; L++)
                for (int R = 0; R < ROWS && L + R < hLayers[k]; R++) {
                    if (R > 0 && hB[k] < 0) break;
                    int bit = 1 << (L * ROWS + R);
                    if ((hMarks[k] & bit) != 0) continue;
                    // A slot above another needs the one under it filled.
                    if (L > 0 && (hMarks[k] & 1 << ((L - 1) * ROWS + R)) == 0) continue;
                    hMarks[k] |= bit;
                    role[i] = BRACE;
                    roleT[i] = now;
                    slotL[i] = (byte) L;
                    slotR[i] = (byte) R;
                    break outer;
                }
        }
        // Places: braces glide into their slots, climbers keep off the face on the heap top under them.
        for (int i = 0; i < h.size; i++) {
            byte r = role[i];
            if (r != BRACE && r != CLIMB) continue;
            int k = heapAt.get(heapW[i]);
            if (k < 0) continue;
            float ground = h.nav.footY(hW[k]);
            if (r == BRACE) {
                float td = BRACE_REACH + slotR[i] * ROW, ty = ground + slotL[i] * LAYER;
                float cd = dist(i, h.x[i], h.z[i]);
                place(i, cd + (td - cd) * GLIDE, h.y[i] + (ty - h.y[i]) * GLIDE);
                h.node[i] = slotR[i] == 0 || cd + (td - cd) * GLIDE < 1 ? hW[k] : hB[k];
                faceWall(i);
            } else {
                float cd = dist(i, h.x[i], h.z[i]);
                if (cd < CLIMB_REACH) { place(i, CLIMB_REACH, h.y[i]); cd = CLIMB_REACH; if (h.node[i] != hW[k] && cd < 1) h.node[i] = hW[k]; }
                int row = Math.max(0, Math.min(ROWS - 1, Math.round((cd - BRACE_REACH) / ROW)));
                int filled = 0;
                while (filled < LAYERS && (hMarks[k] & 1 << (filled * ROWS + row)) != 0) filled++;
                float top = ground + filled * LAYER;
                if (h.y[i] < top) h.y[i] = Math.min(top, h.y[i] + 0.2f);
                h.face[i] = (float) Math.atan2(NavWorld.DZ[face[i]], NavWorld.DX[face[i]]);
            }
        }
        // The heap opens the climb (Horde.step reads the pile): once the second row's top is within HAUL_UP of the
        // wall top (the first row's, with no cell behind). The crowd's own pile height still counts too.
        NavWorld nav = h.nav;
        for (int k = 0; k < heapN; k++) {
            int row = hB[k] >= 0 ? 1 : 0, filled = 0;
            while (filled < LAYERS && (hMarks[k] & 1 << (filled * ROWS + row)) != 0) filled++;
            float reach = filled * LAYER + HAUL_UP - 1;
            NavChunk c = nav.slots[hW[k] >>> NavWorld.IDX_BITS];
            int n = hW[k] & NavWorld.IDX_MASK;
            if (c.pile[n] < reach) c.pile[n] = reach;
        }
        // Climbers of a heap that stopped growing go along the wall toward the bigger one.
        for (int i = 0; i < h.size; i++) {
            if (role[i] != CLIMB) continue;
            int k = heapAt.get(heapW[i]);
            if (k < 0 || hTo[k] < 0 || hBraces[k] < FOOTING) continue;
            NavWorld nv = h.nav;
            int tw = hW[hTo[k]];
            double dx = nv.x(tw) + 0.5 - h.x[i], dz = nv.z(tw) + 0.5 - h.z[i];
            int d = face[i];
            // Only the part along the wall.
            double along = dx * -NavWorld.DZ[d] + dz * NavWorld.DX[d];
            double mv = Math.max(-0.12, Math.min(0.12, along));
            h.shift(i, mv * -NavWorld.DZ[d], mv * NavWorld.DX[d]);
        }
        // Climbers at the front of the heap top go over once the climb is open.
        for (int i = 0; i < h.size; i++) {
            if (role[i] != CLIMB) continue;
            int k = heapAt.get(heapW[i]);
            if (k < 0) continue;
            int w = hW[k], d = hD[k];
            if (h.node[i] != w || dist(i, h.x[i], h.z[i]) > CLIMB_REACH + 0.05f) continue;
            int m = h.step(i, w, NavWorld.DX[d], NavWorld.DZ[d]);
            if (m >= 0) crest(i, w, d, m);
        }
        if (now % 100 == 0) forgetQuiet(now);
    }

    private void crestStep(int i, int now) {
        float u = Math.min(1, (now - roleT[i]) / (float) CREST_TICKS);
        float lift = topY[i] + CREST_LIFT, dist, y;
        if (u < 0.2f) {
            dist = d0[i] + (HAUL_REACH - d0[i]) * (u / 0.2f);
            y = y0[i];
        } else if (u < HAUL_END) {
            float v = (u - 0.2f) / (HAUL_END - 0.2f);
            dist = HAUL_REACH;
            y = y0[i] + (lift - y0[i]) * v * v * (3 - 2 * v);
        } else if (u < SWING_END) {
            // Only once clear of the top: over the near top edge.
            float v = (u - HAUL_END) / (SWING_END - HAUL_END);
            dist = HAUL_REACH * (1 - v) - 0.1f * v;
            y = lift;
        } else {
            dist = -0.1f;
            y = lift;
        }
        place(i, dist, y);
        faceWall(i);
        noteActive(heapW[i]);
        if (u < 1) return;
        int m = topNode[i];
        h.node[i] = m;
        // A wall one block thick: down the far side. Else it walks on along the top.
        int land = h.nav.link(m, face[i]);
        if (land >= 0 && h.nav.linkDy(m, face[i]) <= -2) {
            role[i] = DROP;
            roleT[i] = now;
            landNode[i] = land;
            landY[i] = h.nav.footY(land);
        } else {
            role[i] = NONE;
            heapW[i] = -1;
            h.y[i] = topY[i];
        }
    }

    private void dropStep(int i, int now) {
        float u = Math.min(1, (now - roleT[i]) / (float) DROP_TICKS);
        float lift = topY[i] + CREST_LIFT, far = -OVER - DROP_BACK, dist, y;
        if (u < DROP_SLIDE) {
            dist = -0.1f + (far + 0.1f) * (u / DROP_SLIDE);
            y = lift;
        } else {
            float v = (u - DROP_SLIDE) / (1 - DROP_SLIDE);
            dist = far - 0.5f * v;
            y = lift + (landY[i] - lift) * v * v;
            h.node[i] = landNode[i];
        }
        place(i, dist, y);
        faceWall(i);
        if (u < 1) return;
        role[i] = NONE;
        heapW[i] = -1;
        h.y[i] = landY[i];
    }

    // ------------------------------------------------------------------ heaps

    private void findHeaps() {
        heapAt.clear();
        heapN = 0;
        NavWorld nav = h.nav;
        for (int q = 0; q < h.piledN; q++) {
            int w = h.piled[q];
            NavChunk c = nav.slots[w >>> NavWorld.IDX_BITS];
            int n = w & NavWorld.IDX_MASK;
            if (c == null || n >= c.pile.length || c.pile[n] < MIN_PILE) continue;
            int dw = h.field.dist(w);
            if (dw == FlowField.UNKNOWN) continue;
            int best = -1, bestDist = dw;
            for (int d = 0; d < 8; d += 2) {
                int m = c.linkNode[n * 8 + d];
                short dy = c.linkDy[n * 8 + d];
                if (m < 0 || dy < 2) continue;
                int md = h.field.dist(m);
                if (md != FlowField.UNKNOWN && md < bestDist) { bestDist = md; best = d; }
            }
            if (best < 0) continue;
            int back = (best + 4) & 7;
            int b = c.linkNode[n * 8 + back];
            if (b >= 0 && Math.abs(c.linkDy[n * 8 + back]) > 1) b = -1;
            if (heapN == hW.length) {
                int sz = heapN * 2;
                hW = Arrays.copyOf(hW, sz); hD = Arrays.copyOf(hD, sz); hB = Arrays.copyOf(hB, sz);
                hLayers = Arrays.copyOf(hLayers, sz); hMarks = Arrays.copyOf(hMarks, sz); hDy = Arrays.copyOf(hDy, sz);
                hOldest = Arrays.copyOf(hOldest, sz); hOldestT = Arrays.copyOf(hOldestT, sz);
                hBraces = Arrays.copyOf(hBraces, sz); hTo = Arrays.copyOf(hTo, sz);
            }
            int k = heapN++;
            hW[k] = w; hD[k] = best; hB[k] = b;
            // Enough layers that the second row stands within HAUL_UP of the top: a ramp of rows 0-2 under it.
            int dy = c.linkDy[n * 8 + best];
            hLayers[k] = Math.max(1, Math.min(LAYERS, (int) Math.ceil((dy - HAUL_UP) / LAYER) + 2));
            hDy[k] = dy;
            hMarks[k] = 0;
            hOldest[k] = -1;
            hOldestT[k] = Integer.MAX_VALUE;
            heapAt.put(w, k);
            if (b >= 0 && heapAt.get(b) < 0) heapAt.put(b, k);
            if (active.get(w) < 0) noteActive(w);
        }
    }

    private void noteActive(int w) {
        if (w < 0) return;
        if (active.get(w) < 0) {
            if (activeN == activeKeys.length) activeKeys = Arrays.copyOf(activeKeys, activeN * 2);
            activeKeys[activeN++] = w;
        }
        active.put(w, h.tick);
    }

    private void forgetQuiet(int now) {
        for (int q = 0; q < activeN; q++) {
            long w = activeKeys[q];
            if (now - active.get(w) > RELEASE_TICKS * 10) {
                active.remove(w);
                activeKeys[q--] = activeKeys[--activeN];
            }
        }
    }
}
