package com.jams.relicforge.bloom.moves;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What the Bloom has heard lately (every noise through horde.HordeService#noise): a Stack's Pod Volley shells the last loud
 * one, a Blind rushes the spot of the last one it could hear (at {@link com.jams.relicforge.core.bloom.BloomMoveRules#BLIND_HEARING}
 * times the radius).
 */
public final class BloomEars {
    private BloomEars() {}

    /** One noise: where, how far it carries, how loud (0..1), when. */
    public record Noise(Vec3 at, double radius, float strength, long time) {}

    private static final int KEEP = 48;
    private static final Map<ServerLevel, Deque<Noise>> HEARD = new WeakHashMap<>();

    public static void heard(ServerLevel level, double x, double y, double z, double radius, float strength) {
        if (radius <= 0) return;
        Deque<Noise> d = HEARD.computeIfAbsent(level, l -> new ArrayDeque<>());
        if (d.size() >= KEEP) d.pollFirst();
        d.addLast(new Noise(new Vec3(x, y, z), radius, strength, level.getGameTime()));
    }

    /**
     * The newest noise within {@code memory} ticks that reaches {@code at} (its radius times {@code hearing}, at least
     * {@code minRadius} loud), newer than {@code after}; or null.
     */
    public static Noise last(ServerLevel level, Vec3 at, double hearing, double minRadius, long memory, long after) {
        Deque<Noise> d = HEARD.get(level);
        if (d == null) return null;
        long now = level.getGameTime();
        for (var it = d.descendingIterator(); it.hasNext(); ) {
            Noise n = it.next();
            if (now - n.time() > memory) return null;
            if (n.time() <= after || n.radius() < minRadius) continue;
            if (n.at().distanceToSqr(at) <= n.radius() * hearing * n.radius() * hearing) return n;
        }
        return null;
    }

    /** Whether a noise was made within {@code within} blocks of {@code at} in the last {@code memory} ticks. */
    public static boolean near(ServerLevel level, Vec3 at, double within, long memory) {
        Deque<Noise> d = HEARD.get(level);
        if (d == null) return false;
        long now = level.getGameTime();
        for (var it = d.descendingIterator(); it.hasNext(); ) {
            Noise n = it.next();
            if (now - n.time() > memory) return false;
            if (n.at().distanceToSqr(at) <= within * within) return true;
        }
        return false;
    }
}
