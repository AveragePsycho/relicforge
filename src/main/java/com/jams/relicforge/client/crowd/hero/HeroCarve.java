package com.jams.relicforge.client.crowd.hero;

import com.jams.relicforge.client.gore.FacsCarve;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomDress;
import com.jams.relicforge.core.infected.BloomKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Carved wounds on heroes (horde rework W6): the blows a hero takes (W5's HIT events, with the point in body pixels)
 * are cut into its body as the entity path cuts them ({@link FacsCarve}: each blow into the whole piece), off the
 * render thread, and the parts they touch are drawn from carved copies of their full meshes. A lost limb on a hero
 * leaves a carved socket instead of the stump box.
 *
 * <p>Kept per agent, at most {@link #CAPACITY}; one carve job in flight; a body that stays out of hero range for
 * {@link #KEEP_TICKS} is forgotten (back in range it shows the crowd's stump until hit again). Main thread only,
 * apart from the job itself.
 */
public final class HeroCarve {
    static final int CAPACITY = 256;
    /** Blows remembered per body (the oldest dropped). */
    static final int MAX_BLOWS = 8;
    /** Ticks a body's wounds are kept unseen: the 30 s a crowd corpse lies too. */
    static final long KEEP_TICKS = 600;
    /** Share of a limb a blow carves (a Broken-making blow cuts deeper); the HIT carries the weapon's style and family. */
    static final double BLOW_SHARE = 0.15, DEEP_SHARE = 0.25, BROKEN_SHARE = 0.35, SOCKET_SHARE = 0.35;
    static final int LIMB_BITS = AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R | AgentEvents.LOST_LEG_L | AgentEvents.LOST_LEG_R
            | AgentEvents.LOST_HEAD;

    private static final class Entry {
        int id = -1;
        final int[] hits = new int[MAX_BLOWS];
        int nHits, hitCount;
        int lost;
        float seen;
        boolean dirty;
        /** The body the carve was made from, and the carved copy; the lost mask it was carved with. */
        BakedBody base, carved;
        int carvedLost;
    }

    private record Done(int id, BakedBody base, BakedBody carved, int lost) {}

    private final Entry[] entries = new Entry[CAPACITY];
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private boolean inFlight;
    /** Carves finished (counter) and failed. */
    int carves, failures;

    HeroCarve() {
        for (int i = 0; i < CAPACITY; i++) entries[i] = new Entry();
    }

    private Entry find(int id) {
        for (Entry e : entries) if (e.id == id) return e;
        return null;
    }

    private Entry make(int id, float t) {
        Entry e = find(id);
        if (e != null) return e;
        Entry stale = null;
        for (Entry x : entries) {
            if (x.id < 0) { stale = x; break; }
            if (stale == null || x.seen < stale.seen) stale = x;
        }
        stale.id = id;
        stale.nHits = stale.hitCount = 0;
        stale.lost = 0;
        stale.seen = t;
        stale.dirty = false;
        stale.base = stale.carved = null;
        stale.carvedLost = 0;
        return stale;
    }

    /**
     * A hero's blows and lost parts from the crowd's own record (CrowdBodies.hits, the server's WoundRecord): the hero
     * carves exactly what the crowd body shows as decals, so nothing appears or heals when it turns hero or back.
     */
    void sync(int id, int[] rec, int off, int n, int lost, float t) {
        Entry e = find(id);
        if (e == null) {
            if (n == 0 && (lost & LIMB_BITS) == 0) return;
            e = make(id, t);
        }
        boolean same = e.nHits == n && e.lost == (lost & LIMB_BITS);
        for (int k = 0; same && k < n; k++) same = e.hits[k] == rec[off + k];
        if (same) return;
        System.arraycopy(rec, off, e.hits, 0, n);
        e.nHits = n;
        e.hitCount++;
        e.lost = lost & LIMB_BITS;
        e.dirty = true;
    }

    /** A hit on a hero (arg as AgentEvents.hit). */
    void hit(int id, int arg, float t) {
        Entry e = make(id, t);
        if (e.nHits == MAX_BLOWS) {
            System.arraycopy(e.hits, 1, e.hits, 0, MAX_BLOWS - 1);
            e.nHits--;
        }
        e.hits[e.nHits++] = arg;
        e.hitCount++;
        e.dirty = true;
    }

    /** A hero's lost parts changed. */
    void lost(int id, int mask, float t) {
        Entry e = make(id, t);
        if (e.lost == (mask & LIMB_BITS)) return;
        e.lost = mask & LIMB_BITS;
        e.dirty = true;
    }

    /** The body to draw for a hero this frame: its carved copy when that is current. */
    BakedBody drawn(int id, BakedBody body, float t) {
        Entry e = find(id);
        if (e == null) return body;
        e.seen = t;
        if (e.base != body && (e.nHits > 0 || e.lost != 0)) e.dirty = true;   // a new bake (its full meshes came in)
        return e.carved != null && e.base == body ? e.carved : body;
    }

    /** Lost mask to draw with: a carved copy that already shows the socket needs no stump box. */
    int lostMask(int id, BakedBody drawn, int lost) {
        if (lost == 0) return 0;
        Entry e = find(id);
        if (e == null || e.carved != drawn) return lost;
        return (lost & LIMB_BITS) == e.carvedLost ? lost | com.jams.relicforge.core.crowd.BodyEmitter.NO_STUMP : lost;
    }

    /**
     * Takes finished carves in (a reference swap each: far below the 0.3 ms a frame finishing may take) and forgets
     * bodies out of hero range too long. New jobs start from {@link #want}, where the drawn body is known.
     */
    void pump(float t) {
        Done d;
        while ((d = done.poll()) != null) {
            inFlight = false;
            Entry e = find(d.id);
            if (e != null && e.base == d.base && d.carved != null) {
                e.carved = d.carved;
                e.carvedLost = d.lost;
                carves++;
            } else if (d.carved == null) {
                failures++;
            }
        }
        if (inFlight) return;
        for (Entry e : entries) {
            if (e.id < 0) continue;
            if (t - e.seen > KEEP_TICKS || t < e.seen - 1) { e.id = -1; e.base = e.carved = null; }
        }
    }

    /** Starts a carve for an entry whose body is the one given (called from the layer, which knows the drawn body). */
    void want(int id, BakedBody body, Executor exec) {
        if (inFlight || body.full == null || body.source == null) return;
        Entry e = find(id);
        if (e == null || !e.dirty) return;
        e.dirty = false;
        e.base = body;
        if (e.carved != null && e.carved.seed != body.seed) e.carved = null;
        int[] hits = java.util.Arrays.copyOf(e.hits, e.nHits);
        int lost = e.lost, n = e.hitCount;
        inFlight = true;
        exec.execute(() -> {
            BakedBody out = null;
            try {
                out = carve(body, hits, lost, n);
            } catch (RuntimeException ex) {
                out = null;   // (a body the carver can't read keeps the crowd's marks rather than failing the frame)
            }
            done.add(new Done(id, body, out, lost));
        });
    }

    void clear() {
        for (Entry e : entries) { e.id = -1; e.base = e.carved = null; }
        done.clear();
        inFlight = false;
    }

    // ------------------------------------------------------------------------------------------------- the job

    /** Faces of a carve ({@code axis * 2 + positive}) to the bake's face order (north, south, west, east, up, down). */
    private static final int[] TO_BAKE_FACE = {2, 3, 5, 4, 0, 1};
    /** {@code src} cube index marking a carved quad. */
    public static final int CARVED_CUBE = 0x1FFE;

    /** Carves a body: hits (AgentEvents.hit args) and lost parts; a copy of the body with the touched parts re-meshed. */
    @SuppressWarnings("unchecked")
    public static BakedBody carve(BakedBody base, int[] hits, int lost, int salt) {
        BodyAssembly.Assembled src = base.source;
        List<BodyAssembly.Placed> bones = src.bones();
        Mat4[] rest = BodyPose.fk(src, null).world();
        int[] slots = HitParts.boneSlots(src);
        BodyPlan plan = BodyPlan.fromHitParts("facsimile", HitParts.of(src), true);
        List<FacsCarve.Blow>[] blows = new List[plan.size()];
        long state = 0;
        float scale = Math.max(0.05f, base.scale);
        float[] p = new float[3];
        for (int k = 0; k < hits.length; k++) {
            int a = hits[k];
            // AgentEvents: x to its left, y up, z to its front, world pixels; body space: right +X, front -Z, its own pixels.
            p[0] = -AgentEvents.hitX(a) / scale;
            p[1] = AgentEvents.hitY(a) / scale;
            p[2] = -AgentEvents.hitZ(a) / scale;
            int slot = slotFor(plan, AgentEvents.hitLimb(a), lost, p);
            if (slot < 0) continue;
            WoundStyle style = styleOf(a);
            WoundFamily family = familyOf(a);
            boolean broke = AgentEvents.hitBroken(a);
            boolean deep = (a & com.jams.relicforge.core.horde.WoundRecord.DEEP) != 0;
            // (The cut's shape is rolled from the blow itself, never from its place in the record or the count of blows:
            // a kept wound is cut the same every time the hero is carved again.)
            int face = addBlow(plan, blows, slot, p, broke ? BROKEN_SHARE : deep ? DEEP_SHARE : BLOW_SHARE, broke, style, family,
                    base.seed * 31 + com.jams.relicforge.core.horde.WoundRecord.look(a) * 0x9E3779B97F4A7C15L);
            int stage = Math.max(broke ? LimbState.BROKEN : LimbState.HURT, LimbState.stage(state, slot));
            state = LimbState.with(state, slot, stage, family == WoundFamily.NONE ? WoundFamily.CUT : family, sideOf(face));
        }
        // Lost parts: gone from the plan, and a broken socket carved where each joined.
        for (int bit = 1; bit <= AgentEvents.LOST_HEAD; bit <<= 1) {
            if ((lost & bit) == 0) continue;
            int slot = slotFor(plan, bit, 0, null);
            if (slot < 0 || plan.limb(slot).role() == BodyPlan.Role.TRUNK) continue;
            state = LimbState.with(state, slot, LimbState.GONE, WoundFamily.CUT, LimbState.FRONT);
            int trunk = trunkNear(plan, plan.limb(slot));
            if (trunk < 0) continue;
            socket(plan.limb(slot), plan.limb(trunk), p);
            int face = addBlow(plan, blows, trunk, p, SOCKET_SHARE, true, WoundStyle.FAMILY, WoundFamily.CUT, base.seed * 17 + bit);
            if (LimbState.stage(state, trunk) < LimbState.BROKEN)
                state = LimbState.with(state, trunk, LimbState.BROKEN, WoundFamily.CUT, sideOf(face));
        }
        String biome = BloomBodies.bloomed(BloomBodies.genome(base.seed)) ? BloomKind.of(base.seed).biomeId() : null;
        Map<Integer, FacsCarve.Carved> carved = FacsCarve.carve(bones, rest, slots, plan, blows, state, GoreFluid.SPORE, biome,
                base.skinMaterial, base.seed);
        if (carved.isEmpty()) return base.withMeshes(base.full.clone());
        return remesh(base, carved);
    }

    /** The weapon style a HIT carries (FAMILY when the server didn't know). */
    static WoundStyle styleOf(int arg) {
        int i = AgentEvents.hitStyle(arg);
        WoundStyle[] all = WoundStyle.values();
        return i < all.length ? all[i] : WoundStyle.FAMILY;
    }

    /** The wound family a HIT carries (NONE when the server didn't know). */
    static WoundFamily familyOf(int arg) {
        int i = AgentEvents.hitFamily(arg);
        WoundFamily[] all = WoundFamily.values();
        return i < all.length ? all[i] : WoundFamily.NONE;
    }

    private static int sideOf(int face) {
        return switch (face) {
            case 0 -> LimbState.LEFT;
            case 1 -> LimbState.RIGHT;
            case 5 -> LimbState.BACK;
            default -> LimbState.FRONT;
        };
    }

    /** The plan slot a hit lands on: the limb of its LOST_* bit (by side), else the trunk or head nearest the point. */
    static int slotFor(BodyPlan plan, int limbBit, int lost, float[] p) {
        BodyPlan.Role role;
        int side;
        switch (limbBit) {
            case AgentEvents.LOST_ARM_L -> { role = BodyPlan.Role.ARM; side = -1; }
            case AgentEvents.LOST_ARM_R -> { role = BodyPlan.Role.ARM; side = 1; }
            case AgentEvents.LOST_LEG_L -> { role = BodyPlan.Role.LEG; side = -1; }
            case AgentEvents.LOST_LEG_R -> { role = BodyPlan.Role.LEG; side = 1; }
            case AgentEvents.LOST_HEAD -> { role = BodyPlan.Role.HEAD; side = 0; }
            default -> { role = null; side = 0; }
        }
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            BodyPlan.Limb l = plan.limb(i);
            if (role != null) {
                if (l.role() != role || (side != 0 && l.side() != side)) continue;
            } else if (l.role() != BodyPlan.Role.TRUNK && l.role() != BodyPlan.Role.HEAD) {
                continue;
            }
            double d = p == null ? i : outside(l, p);
            if (d < bestD) { bestD = d; best = i; }
        }
        if (best < 0 && p != null) {
            for (int i = 0; i < plan.size(); i++) {
                double d = outside(plan.limb(i), p);
                if (d < bestD) { bestD = d; best = i; }
            }
        }
        return best;
    }

    /** The trunk piece a limb hangs from: the trunk limb nearest it. */
    static int trunkNear(BodyPlan plan, BodyPlan.Limb limb) {
        double[] c = limb.centre();
        float[] p = {(float) c[0], (float) c[1], (float) c[2]};
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            if (plan.limb(i).role() != BodyPlan.Role.TRUNK) continue;
            double d = outside(plan.limb(i), p);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** Where a limb joined the trunk: the point of the trunk's box nearest the limb's middle, into p. */
    static void socket(BodyPlan.Limb limb, BodyPlan.Limb trunk, float[] p) {
        double[] c = limb.centre();
        for (int k = 0; k < 3; k++) p[k] = (float) Math.max(trunk.min()[k], Math.min(trunk.max()[k], c[k]));
    }

    /** Adds a blow at body point p on a slot; returns the face struck. */
    private static int addBlow(BodyPlan plan, List<FacsCarve.Blow>[] blows, int slot, float[] p, double share, boolean broken,
            WoundStyle style, WoundFamily family, long seed) {
        BodyPlan.Limb l = plan.limb(slot);
        double[] mn = l.min(), mx = l.max();
        // The face struck: the one the point lies farthest out toward, measured in half-sizes.
        int axis = 0;
        double best = -1;
        for (int k = 0; k < 3; k++) {
            double half = Math.max(0.5, (mx[k] - mn[k]) / 2), c = (mn[k] + mx[k]) / 2;
            double v = Math.abs(p[k] - c) / half;
            if (v > best) { best = v; axis = k; }
        }
        boolean pos = p[axis] > (mn[axis] + mx[axis]) / 2;
        int face = axis * 2 + (pos ? 1 : 0);
        float[] f = new float[3];
        for (int k = 0; k < 3; k++) {
            double span = Math.max(1e-3, mx[k] - mn[k]);
            f[k] = (float) Math.max(0, Math.min(1, (p[k] - mn[k]) / span));
        }
        f[axis] = pos ? 1 : 0;
        if (blows[slot] == null) blows[slot] = new ArrayList<>();
        blows[slot].add(new FacsCarve.Blow(face, f[0], f[1], f[2], share, style,
                family == WoundFamily.NONE ? WoundFamily.CUT : family, null, broken, 0, false, seed));
        return face;
    }

    private static double outside(BodyPlan.Limb l, float[] p) {
        double d = 0;
        for (int k = 0; k < 3; k++) {
            double e = Math.max(Math.max(l.min()[k] - p[k], p[k] - l.max()[k]), 0);
            d += e * e;
        }
        return d;
    }

    /** The body with every part a carving touched re-meshed: its own quads less the replaced cubes', plus the cut. */
    static BakedBody remesh(BakedBody base, Map<Integer, FacsCarve.Carved> carved) {
        double[][] welds = BodyBaker.welds(base.source);
        BakedMesh[] full = base.full.clone();
        boolean bloomed = BloomBodies.bloomed(BloomBodies.genome(base.seed));
        int tint = BloomBodies.genome(base.seed).tint() & 0xFFFFFF;
        int[] dyes = bloomed ? BloomDress.of(base.seed).dyes() : null;
        boolean[] touched = new boolean[base.parts];
        for (int bone : carved.keySet()) if (bone >= 0 && bone < base.partOf.length) touched[base.partOf[bone]] = true;
        for (int part = 0; part < base.parts; part++) {
            if (!touched[part]) continue;
            BakedMesh m = base.full[part];
            int extra = 0;
            for (Map.Entry<Integer, FacsCarve.Carved> e : carved.entrySet())
                if (base.partOf[e.getKey()] == part) extra += e.getValue().quads().size();
            float[] q = new float[(m.quads + extra) * BakedMesh.STRIDE];
            byte[] flags = new byte[m.quads + extra];
            int[] srcs = new int[m.quads + extra];
            int n = 0;
            // Coat quads (mould, and the plain head's eyes and mouth) on carved cubes: put back below where the carved
            // surface still runs under them (CoatCover), so a wound takes only the coat it opened.
            java.util.List<Integer> coatOnCut = new ArrayList<>();
            for (int i = 0; i < m.quads; i++) {
                int s = m.src[i];
                int bone = s >>> 16, cube = s >> 3 & 0x1FFF;
                FacsCarve.Carved c = carved.get(bone);
                if (c != null && cube < c.replaced().length && c.replaced()[cube]) {
                    if ((m.flags[i] & BakedMesh.MOULD) != 0) coatOnCut.add(i);
                    continue;
                }
                System.arraycopy(m.q, i * BakedMesh.STRIDE, q, n * BakedMesh.STRIDE, BakedMesh.STRIDE);
                flags[n] = m.flags[i];
                srcs[n] = s;
                n++;
            }
            int firstCut = n;
            for (Map.Entry<Integer, FacsCarve.Carved> e : carved.entrySet()) {
                int bone = e.getKey();
                if (base.partOf[bone] != part) continue;
                double[] w = welds[bone];
                for (FacsCarve.CQuad cq : e.getValue().quads()) {
                    int o = n * BakedMesh.STRIDE;
                    int ax = cq.face() / 2;
                    double sign = (cq.face() & 1) == 1 ? 1 : -1;
                    double nx = w[ax] * sign, ny = w[4 + ax] * sign, nz = w[8 + ax] * sign;
                    double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (nl < 1e-9) nl = 1;
                    q[o] = (float) (nx / nl);
                    q[o + 1] = (float) (ny / nl);
                    q[o + 2] = (float) (nz / nl);
                    float[] pos = cq.pos(), uv = cq.uv();
                    for (int k = 0; k < 4; k++) {
                        double x = pos[k * 3], y = pos[k * 3 + 1], z = pos[k * 3 + 2];
                        int c = o + 3 + k * 5;
                        q[c] = (float) (w[0] * x + w[1] * y + w[2] * z + w[3]);
                        q[c + 1] = (float) (w[4] * x + w[5] * y + w[6] * z + w[7]);
                        q[c + 2] = (float) (w[8] * x + w[9] * y + w[10] * z + w[11]);
                        q[c + 3] = uv[k * 2];
                        q[c + 4] = uv[k * 2 + 1];
                    }
                    String mat = cq.mat();
                    boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
                    int rgb = skin ? tint : 0xFFFFFF;
                    if (!skin && dyes != null) {
                        int ds = BloomDress.slot(mat);
                        if (ds >= 0) rgb = dyes[ds] & 0xFFFFFF;
                    }
                    rgb = shade(rgb, cq.shade());
                    q[o + BakedMesh.COLOUR] = Float.intBitsToFloat(rgb & 0xFFFFFF);
                    int bakeFace = TO_BAKE_FACE[cq.face()];
                    flags[n] = (byte) (bakeFace | (mat.equals("glow") ? BakedMesh.GLOW : 0));
                    srcs[n] = bone << 16 | CARVED_CUBE << 3 | bakeFace;
                    n++;
                }
            }
            if (!coatOnCut.isEmpty() && n > firstCut) {
                int cn = n - firstCut;
                BakedMesh cut = BakedMesh.of(java.util.Arrays.copyOfRange(q, firstCut * BakedMesh.STRIDE, n * BakedMesh.STRIDE),
                        java.util.Arrays.copyOfRange(flags, firstCut, n), java.util.Arrays.copyOfRange(srcs, firstCut, n), cn);
                int[] keep = new int[coatOnCut.size()];
                int nk = 0;
                for (int i : coatOnCut) if (com.jams.relicforge.core.bake.CoatCover.covered(m, i, cut)) keep[nk++] = i;
                if (nk > 0) {
                    q = java.util.Arrays.copyOf(q, (n + nk) * BakedMesh.STRIDE);
                    flags = java.util.Arrays.copyOf(flags, n + nk);
                    srcs = java.util.Arrays.copyOf(srcs, n + nk);
                    for (int k = 0; k < nk; k++) {
                        System.arraycopy(m.q, keep[k] * BakedMesh.STRIDE, q, n * BakedMesh.STRIDE, BakedMesh.STRIDE);
                        flags[n] = m.flags[keep[k]];
                        srcs[n] = m.src[keep[k]];
                        n++;
                    }
                }
            }
            full[part] = BakedMesh.of(n == q.length / BakedMesh.STRIDE ? q : java.util.Arrays.copyOf(q, n * BakedMesh.STRIDE),
                    n == flags.length ? flags : java.util.Arrays.copyOf(flags, n), n == srcs.length ? srcs : java.util.Arrays.copyOf(srcs, n), n);
        }
        return base.withMeshes(full);
    }

    private static int shade(int rgb, float s) {
        if (s >= 0.999f) return rgb;
        int r = Math.round((rgb >> 16 & 255) * s), g = Math.round((rgb >> 8 & 255) * s), b = Math.round((rgb & 255) * s);
        return Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }
}
