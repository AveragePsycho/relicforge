package com.jams.relicforge.core.crowd.gpu;

/**
 * Where each body model sits in the Direct path's one vertex buffer (round 7c): a free list over {@code [0, size)} in
 * vertices, first fit, neighbours merged when a range is freed. Nothing is ever moved, so a model is uploaded once
 * (glBufferSubData of its own bytes) and freeing it costs nothing on the GPU. {@link #grow} doubles the range when a
 * model doesn't fit anywhere (the buffer is copied once then, on the GPU).
 *
 * <p>Free ranges are kept sorted by start in two int arrays (a few hundred at most); no allocation unless they grow.
 */
public final class VertexArena {
    private int size;
    private int n;
    private int[] start = new int[64], len = new int[64];
    private int used;

    public VertexArena(int size) {
        this.size = size;
        if (size > 0) {
            start[0] = 0;
            len[0] = size;
            n = 1;
        }
    }

    /** Vertices the arena spans. */
    public int size() {
        return size;
    }

    /** Vertices handed out. */
    public int used() {
        return used;
    }

    /** Free ranges (fragmentation). */
    public int freeRanges() {
        return n;
    }

    /** The largest free range. */
    public int largestFree() {
        int m = 0;
        for (int i = 0; i < n; i++) m = Math.max(m, len[i]);
        return m;
    }

    /** First vertex of a new range of {@code count}, or -1 when none is big enough. */
    public int alloc(int count) {
        if (count <= 0) throw new IllegalArgumentException("count " + count);
        for (int i = 0; i < n; i++) {
            if (len[i] < count) continue;
            int at = start[i];
            start[i] += count;
            len[i] -= count;
            if (len[i] == 0) remove(i);
            used += count;
            return at;
        }
        return -1;
    }

    /** Gives back a range {@link #alloc} handed out. */
    public void free(int at, int count) {
        if (count <= 0 || at < 0 || at + count > size) throw new IllegalArgumentException(at + "+" + count);
        // The first free range starting after it.
        int lo = 0, hi = n;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (start[mid] < at) lo = mid + 1;
            else hi = mid;
        }
        int i = lo;
        if (i > 0 && start[i - 1] + len[i - 1] > at || i < n && at + count > start[i])
            throw new IllegalStateException("freeing a range that is (partly) free: " + at + "+" + count);
        used -= count;
        boolean joinPrev = i > 0 && start[i - 1] + len[i - 1] == at;
        boolean joinNext = i < n && at + count == start[i];
        if (joinPrev && joinNext) {
            len[i - 1] += count + len[i];
            remove(i);
        } else if (joinPrev) {
            len[i - 1] += count;
        } else if (joinNext) {
            start[i] = at;
            len[i] += count;
        } else {
            insert(i, at, count);
        }
    }

    /** Extends the arena to {@code newSize} vertices (the new tail is free). */
    public void grow(int newSize) {
        if (newSize <= size) return;
        int add = newSize - size;
        if (n > 0 && start[n - 1] + len[n - 1] == size) len[n - 1] += add;
        else insert(n, size, add);
        size = newSize;
    }

    /** Forgets every range (all free). */
    public void clear() {
        n = 0;
        used = 0;
        if (size > 0) insert(0, 0, size);
    }

    private void remove(int i) {
        System.arraycopy(start, i + 1, start, i, n - i - 1);
        System.arraycopy(len, i + 1, len, i, n - i - 1);
        n--;
    }

    private void insert(int i, int s, int l) {
        if (n == start.length) {
            start = java.util.Arrays.copyOf(start, n * 2);
            len = java.util.Arrays.copyOf(len, n * 2);
        }
        System.arraycopy(start, i, start, i + 1, n - i);
        System.arraycopy(len, i, len, i + 1, n - i);
        start[i] = s;
        len[i] = l;
        n++;
    }
}
