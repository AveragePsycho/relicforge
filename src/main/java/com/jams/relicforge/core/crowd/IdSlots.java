package com.jams.relicforge.core.crowd;

/**
 * Agent id to slot, open addressing with linear probing and backward-shift removal (horde rework W2). No boxing, no
 * allocation except when it grows. Ids are never 0 on the wire; 0 marks an empty cell.
 */
final class IdSlots {
    private int[] keys = new int[256], vals = new int[256];
    private int mask = 255, size;

    int get(int id) {
        int i = hash(id) & mask;
        while (true) {
            int k = keys[i];
            if (k == 0) return -1;
            if (k == id) return vals[i];
            i = i + 1 & mask;
        }
    }

    void put(int id, int slot) {
        if ((size + 1) * 2 > keys.length) grow();
        int i = hash(id) & mask;
        while (true) {
            int k = keys[i];
            if (k == 0) { keys[i] = id; vals[i] = slot; size++; return; }
            if (k == id) { vals[i] = slot; return; }
            i = i + 1 & mask;
        }
    }

    void remove(int id) {
        int i = hash(id) & mask;
        while (true) {
            int k = keys[i];
            if (k == 0) return;
            if (k == id) break;
            i = i + 1 & mask;
        }
        size--;
        // Backward shift: pull later cells of the run into the hole so lookups never stop early.
        int hole = i;
        int j = hole;
        while (true) {
            j = j + 1 & mask;
            int k = keys[j];
            if (k == 0) break;
            int home = hash(k) & mask;
            boolean between = hole <= j ? home > hole && home <= j : home > hole || home <= j;
            if (between) continue;
            keys[hole] = k;
            vals[hole] = vals[j];
            hole = j;
        }
        keys[hole] = 0;
    }

    void clear() {
        java.util.Arrays.fill(keys, 0);
        size = 0;
    }

    int size() {
        return size;
    }

    private void grow() {
        int[] ok = keys, ov = vals;
        keys = new int[ok.length * 2];
        vals = new int[ok.length * 2];
        mask = keys.length - 1;
        size = 0;
        for (int i = 0; i < ok.length; i++) if (ok[i] != 0) put(ok[i], ov[i]);
    }

    private static int hash(int id) {
        int h = id * 0x9E3779B9;
        return h ^ h >>> 16;
    }
}
