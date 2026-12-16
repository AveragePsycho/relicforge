package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.core.bloom.BloomMoveRules;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.entity.BloomedFacsimile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A Fruiting Blind's Knock: two heavy knocks on the floor, and for {@link BloomMoveRules#KNOCK_TICKS} every Blind within
 * {@link BloomMoveRules#KNOCK_RANGE} hears every moving player in that range at once, through stone. Freeze when you hear it.
 */
final class Knocks {
    private Knocks() {}

    private record Knock(Vec3 at, long until) {}

    private static final Map<ServerLevel, List<Knock>> LIVE = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<Player, Vec3>> WAS = new WeakHashMap<>();

    static void start(ServerLevel level, Vec3 at) {
        LIVE.computeIfAbsent(level, k -> new ArrayList<>()).add(new Knock(at, level.getGameTime() + BloomMoveRules.KNOCK_TICKS));
    }

    static boolean near(ServerLevel level, Vec3 at, double r) {
        List<Knock> l = LIVE.get(level);
        if (l == null) return false;
        long now = level.getGameTime();
        for (Knock k : l) if (k.until() > now && k.at().distanceToSqr(at) < r * r) return true;
        return false;
    }

    /** Each Blind's tick: within a live knock's range, it hears everyone who moves. */
    static void tick(ServerLevel level, net.minecraft.world.entity.Mob b, BloomMoveSet set) {
        if (((BloomBody) b).kind().strain() != BloomStrain.BLIND || b.tickCount % 5 != 0) return;
        List<Knock> l = LIVE.get(level);
        if (l == null || l.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<Knock> it = l.iterator(); it.hasNext(); ) if (it.next().until() <= now) it.remove();
        Map<Player, Vec3> was = WAS.computeIfAbsent(level, k -> new WeakHashMap<>());
        double r2 = BloomMoveRules.KNOCK_RANGE * BloomMoveRules.KNOCK_RANGE;
        for (Knock k : l) {
            if (k.at().distanceToSqr(b.position()) > r2) continue;
            Player nearest = null;
            double best = Double.MAX_VALUE;
            for (Player p : level.players()) {
                if (!BloomMoveSet.targetable(p) || p.position().distanceToSqr(k.at()) > r2) continue;
                Vec3 before = was.put(p, p.position());
                if (before == null || before.distanceToSqr(p.position()) < 0.0025) continue;
                set.heardPlayer(p);
                double d = p.distanceToSqr(b);
                if (d < best) {
                    best = d;
                    nearest = p;
                }
            }
            if (nearest != null && b.getTarget() == null) b.setTarget(nearest);
            return;
        }
    }
}
