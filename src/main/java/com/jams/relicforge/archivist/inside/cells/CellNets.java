package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.InsideCues;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The sticky nets dead Swarmers burst into (I4A): a patch of strands on the ground for a few seconds that slows and all
 * but holds whatever of the Swarmer's foes walks into it (players and gold cells for a blighted one, blighted cells for
 * a gold one). Nothing is placed in the world: it's a spot, its strands shown in light, and it's gone after.
 */
public final class CellNets {
    private CellNets() {}

    /** How long a net lasts, and its radius. */
    public static final int LASTS = 100;
    public static final double RADIUS = 2.4;


    private record Net(ServerLevel level, Vec3 at, boolean gold, long until) {}

    private static final List<Net> NETS = new ArrayList<>();

    static void burst(ServerLevel level, Vec3 at, boolean gold) {
        NETS.add(new Net(level, at, gold, level.getGameTime() + LASTS));
        // the burst: strands flung out over the ground
        InsideCues.netBurst(level, at, RADIUS, gold);
    }

    static void tick() {
        Iterator<Net> it = NETS.iterator();
        while (it.hasNext()) {
            Net n = it.next();
            long now = n.level.getGameTime();
            if (now >= n.until || n.until - now > LASTS) {
                it.remove();
                continue;
            }
            AABB box = new AABB(n.at, n.at).inflate(RADIUS, 1.0, RADIUS).move(0, 0.5, 0);
            for (LivingEntity e : n.level.getEntitiesOfClass(LivingEntity.class, box, e -> caught(e, n.gold))) {
                if (e.position().distanceToSqr(n.at.x, e.getY(), n.at.z) > RADIUS * RADIUS) continue;
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 5, false, false, true));
                // a player's own client moves them; the slowness holds them. A creature is held here and now
                if (!(e instanceof Player)) e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1, 0.2));
            }
            if (now % 5 == 0) InsideCues.netHold(n.level, n.at, RADIUS, n.gold, now);
        }
    }

    /** Whether a net of a blighted (or gold) Swarmer holds {@code e}. */
    private static boolean caught(LivingEntity e, boolean gold) {
        if (!e.isAlive()) return false;
        if (e instanceof Cell c) return c.gold() != gold;
        if (gold) return false;
        return e instanceof Player p && !p.isCreative() && !p.isSpectator();
    }

    static void clear() {
        NETS.clear();
    }
}
