package com.jams.relicforge.core.horde;

import java.util.Arrays;

/**
 * Horde snapshots on the wire (brief B: batched, quantised, at most ~20 kB/s per player). One snapshot is the agents a
 * player can see, nearest first, positions in sixteenths of a block round the player's anchor block. Ids are sorted
 * and sent as gaps (one byte for most). An agent's body seed goes only the first time that player sees it. Near
 * agents are sent every {@link #NEAR_EVERY} ticks, far ones every {@link #FAR_EVERY}; the client interpolates.
 *
 * <p>Per agent: id gap (varint, usually 1 byte), x and z (2 bytes each), y (2 bytes), facing (1), state + idle activity + seed flag + lost flag (1),
 * plus 8 seed bytes once, plus 1 lost-parts byte for a wounded body. About 9 bytes steady.
 */
public final class HordeWire {
    public static final int NEAR = 48, NEAR_EVERY = 4, FAR_EVERY = 10;
    public static final int FLAG_SEED = 0x80;
    /** State byte bit: one more byte follows (after any seed), the body's lost parts (AgentEvents.LOST_*), sent while non-zero (W5). */
    public static final int FLAG_LOST = 0x40;
    /**
     * Wounds byte bits (crowd wounds): low 6 = lost parts; BROKEN: a byte of Broken limbs follows; HITS (only with the
     * seed, to a player first seeing the body): a count and that many kept HIT args (4 bytes each) follow. An unwounded
     * body sends no wounds byte at all.
     */
    public static final int WOUND_BROKEN = 0x80, WOUND_HITS = 0x40;

    private byte[] buf = new byte[1024];
    private int pos;

    public byte[] bytes() { return Arrays.copyOf(buf, pos); }

    public int length() { return pos; }

    public void reset() { pos = 0; }

    private void put(int b) {
        if (pos == buf.length) buf = Arrays.copyOf(buf, pos * 2);
        buf[pos++] = (byte) b;
    }

    private void varint(int v) {
        while ((v & ~0x7F) != 0) { put((v & 0x7F) | 0x80); v >>>= 7; }
        put(v);
    }

    private void s16(int v) { put(v >> 8); put(v); }

    /**
     * Writes one snapshot. {@code ids} must be ascending; {@code known} says whether the player already has that
     * agent's seed (the caller tracks it per player).
     */
    public void write(int anchorX, int anchorZ, int tick, Horde h, int[] ids, int n, java.util.function.IntPredicate known) {
        varint(anchorX << 1 ^ anchorX >> 31); // zig-zag
        varint(anchorZ << 1 ^ anchorZ >> 31);
        varint(tick);
        varint(n);
        int prev = 0;
        for (int k = 0; k < n; k++) {
            int i = h.index(ids[k]);
            varint(ids[k] - prev);
            prev = ids[k];
            s16(Math.round((h.x(i) - anchorX) * 16));
            s16(Math.round((h.z(i) - anchorZ) * 16));
            s16(Math.round(h.y(i) * 16));
            double yaw = h.face(i);
            put((int) Math.round(yaw / (Math.PI * 2) * 256) & 0xFF);
            boolean sendSeed = !known.test(ids[k]);
            int broken = h.brokenParts(i), kept = sendSeed ? h.keptHits(i) : 0;
            int wounds = h.lostParts(i) & 0x3F | (broken != 0 ? WOUND_BROKEN : 0) | (kept > 0 ? WOUND_HITS : 0);
            put(h.state(i) & 7 | (h.wireAct(i) & 7) << 3 | (sendSeed ? FLAG_SEED : 0) | (wounds != 0 ? FLAG_LOST : 0));
            if (sendSeed) {
                long s = h.seed(i);
                for (int b = 7; b >= 0; b--) put((int) (s >>> (b * 8)));
            }
            if (wounds != 0) {
                put(wounds);
                if (broken != 0) put(broken);
                if (kept > 0) {
                    put(kept);
                    for (int q = 0; q < kept; q++) {
                        int a = h.keptHit(i, q);
                        put(a >>> 24); put(a >>> 16); put(a >>> 8); put(a);
                    }
                }
            }
        }
    }

    /** A decoded snapshot (the client's side). */
    public static final class Snapshot {
        public int tick, n;
        public int[] id;
        public float[] x, y, z, yaw;
        public byte[] state;
        /** Idle activity ({@link IdleLife}), meaningful only while not chasing. */
        public byte[] act;
        public long[] seed;
        public boolean[] hasSeed;
        /** Lost parts (AgentEvents.LOST_* bits; 0 whole). */
        public byte[] lost;
        /** Broken limbs (the arm and leg LOST_* bits). */
        public byte[] broken;
        /** Kept blows (WoundRecord; HIT args), sent with the seed; null when none came. */
        public int[][] hits;
    }

    public static Snapshot read(byte[] b) {
        int[] p = {0};
        Snapshot s = new Snapshot();
        int ax = readVar(b, p), az = readVar(b, p);
        ax = ax >>> 1 ^ -(ax & 1);
        az = az >>> 1 ^ -(az & 1);
        s.tick = readVar(b, p);
        int n = s.n = readVar(b, p);
        s.id = new int[n]; s.x = new float[n]; s.y = new float[n]; s.z = new float[n]; s.yaw = new float[n];
        s.state = new byte[n]; s.act = new byte[n]; s.seed = new long[n]; s.hasSeed = new boolean[n]; s.lost = new byte[n];
        s.broken = new byte[n]; s.hits = new int[n][];
        int prev = 0;
        for (int k = 0; k < n; k++) {
            prev += readVar(b, p);
            s.id[k] = prev;
            s.x[k] = ax + readS16(b, p) / 16f;
            s.z[k] = az + readS16(b, p) / 16f;
            s.y[k] = readS16(b, p) / 16f;
            s.yaw[k] = (float) ((b[p[0]++] & 0xFF) / 256.0 * Math.PI * 2);
            int st = b[p[0]++] & 0xFF;
            s.state[k] = (byte) (st & 7);
            s.act[k] = (byte) (st >> 3 & 7);
            if ((st & FLAG_SEED) != 0) {
                long v = 0;
                for (int q = 0; q < 8; q++) v = v << 8 | (b[p[0]++] & 0xFF);
                s.seed[k] = v;
                s.hasSeed[k] = true;
            }
            if ((st & FLAG_LOST) != 0) {
                int w = b[p[0]++] & 0xFF;
                s.lost[k] = (byte) (w & 0x3F);
                if ((w & WOUND_BROKEN) != 0) s.broken[k] = b[p[0]++];
                if ((w & WOUND_HITS) != 0) {
                    int c = b[p[0]++] & 0xFF;
                    int[] a = new int[c];
                    for (int q = 0; q < c; q++) {
                        a[q] = (b[p[0]] & 0xFF) << 24 | (b[p[0] + 1] & 0xFF) << 16 | (b[p[0] + 2] & 0xFF) << 8 | (b[p[0] + 3] & 0xFF);
                        p[0] += 4;
                    }
                    s.hits[k] = a;
                }
            }
        }
        return s;
    }

    private static int readVar(byte[] b, int[] p) {
        int v = 0, shift = 0;
        while (true) {
            int c = b[p[0]++] & 0xFF;
            v |= (c & 0x7F) << shift;
            if ((c & 0x80) == 0) return v;
            shift += 7;
        }
    }

    private static int readS16(byte[] b, int[] p) {
        int v = (b[p[0]] << 8) | (b[p[0] + 1] & 0xFF);
        p[0] += 2;
        return (short) v;
    }
}
