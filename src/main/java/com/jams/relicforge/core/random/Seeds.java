package com.jams.relicforge.core.random;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;

/**
 * Stable seed arithmetic. Everything here must give identical results on every JVM,
 * client and server, forever: never use {@code String.hashCode}, {@code Object.hashCode}
 * or {@code java.util.Random} for anything that feeds relic generation.
 */
public final class Seeds {
    private Seeds() {}

    /** SplitMix64 finaliser: scrambles a 64-bit value so nearby inputs give unrelated outputs. */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 64-bit FNV-1a over UTF-8, then mixed. Use for registry names such as "minecraft:zombie". */
    public static long ofString(String s) {
        long h = 0xCBF29CE484222325L;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xFF);
            h *= 0x100000001B3L;
        }
        return mix(h);
    }

    /** Order-sensitive combination. */
    public static long combine(long a, long b) {
        return mix(a * 0x9E3779B97F4A7C15L + b);
    }

    /**
     * Order-independent combination: the same multiset of seeds always gives the same result,
     * so fusing A+B equals fusing B+A.
     */
    public static long combineUnordered(long... seeds) {
        long[] sorted = seeds.clone();
        Arrays.sort(sorted);
        long h = 0x51ED270B2A1F4C3DL ^ sorted.length;
        for (long s : sorted) h = combine(h, s);
        return h;
    }

    public static long combineUnordered(Collection<Long> seeds) {
        return combineUnordered(seeds.stream().mapToLong(Long::longValue).toArray());
    }
}
