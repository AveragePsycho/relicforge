package com.jams.relicforge.archivist.inside.cells;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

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

    private static final DustParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.18f, 0.61f, 1f), 1.0f);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.54f), 1.0f);

    private record Net(ServerLevel level, Vec3 at, boolean gold, long until) {}

    private static final List<Net> NETS = new ArrayList<>();

    static void burst(ServerLevel level, Vec3 at, boolean gold) {
        NETS.add(new Net(level, at, gold, level.getGameTime() + LASTS));
        // the burst: strands flung out over the ground
        DustParticleOptions dust = gold ? GOLD : BLUE;
        for (int i = 0; i < 7; i++) {
            double a = Math.PI * 2 * i / 7;
            for (int k = 1; k <= 6; k++) {
                double r = RADIUS * k / 6;
                level.sendParticles(dust, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r, 1, 0.02, 0.02, 0.02, 0);
            }
        }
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
            if (now % 5 == 0) {
                DustParticleOptions dust = n.gold ? GOLD : BLUE;
                for (int i = 0; i < 7; i++) {
                    double a = Math.PI * 2 * i / 7 + now * 0.01, r = RADIUS * (0.3 + 0.7 * ((i * 37 + now) % 10) / 10.0);
                    n.level.sendParticles(dust, n.at.x + Math.cos(a) * r, n.at.y + 0.1, n.at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
                }
            }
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
