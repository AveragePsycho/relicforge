package com.jams.relicforge.core.horde;

import java.util.Arrays;

/** Open-addressing long to int map (no boxing); -1 means absent. Small and only what the horde needs. */
final class LongIntMap {
    private static final long EMPTY = Long.MIN_VALUE;
    private long[] keys;
    private int[] vals;
    private int size, mask;

    LongIntMap(int cap) {
        int n = Integer.highestOneBit(Math.max(4, cap) * 2 - 1) << 1;
        keys = new long[n];
        vals = new int[n];
        Arrays.fill(keys, EMPTY);
        mask = n - 1;
    }

    private static int mix(long k) {
        k ^= k >>> 33; k *= 0xff51afd7ed558ccdL; k ^= k >>> 33;
        return (int) k;
    }

    int get(long k) {
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == k) return vals[i];
            if (kk == EMPTY) return -1;
            i = (i + 1) & mask;
        }
    }

    void put(long k, int v) {
        if ((size + 1) * 2 > keys.length) grow();
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == k) { vals[i] = v; return; }
            if (kk == EMPTY) { keys[i] = k; vals[i] = v; size++; return; }
            i = (i + 1) & mask;
        }
    }

    void remove(long k) {
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == EMPTY) return;
            if (kk == k) break;
            i = (i + 1) & mask;
        }
        keys[i] = EMPTY;
        size--;
        // Re-seat the run after the hole (linear probing delete).
        int j = (i + 1) & mask;
        while (keys[j] != EMPTY) {
            long kk = keys[j];
            int v = vals[j];
            keys[j] = EMPTY;
            size--;
            put(kk, v);
            j = (j + 1) & mask;
        }
    }

    int size() { return size; }

    void clear() {
        if (size == 0) return;
        Arrays.fill(keys, EMPTY);
        size = 0;
    }

    /** Calls back every entry; the map must not change meanwhile. */
    void forEach(java.util.function.LongConsumer k) {
        for (long kk : keys) if (kk != EMPTY) k.accept(kk);
    }

    private void grow() {
        long[] ok = keys;
        int[] ov = vals;
        keys = new long[ok.length * 2];
        vals = new int[ok.length * 2];
        Arrays.fill(keys, EMPTY);
        mask = keys.length - 1;
        size = 0;
        for (int i = 0; i < ok.length; i++) if (ok[i] != EMPTY) put(ok[i], ov[i]);
    }
}
