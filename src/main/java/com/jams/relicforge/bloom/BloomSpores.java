package com.jams.relicforge.bloom;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Spore clouds (core rules: "bites and spore clouds"). Whatever makes a cloud (thread E's strain moves: Cap Breath,
 * Sac Toss, Smokestack...) calls {@link #second} once a second for as long as it hangs: each player inside takes a
 * second's worth of Bloom, and each creature inside a city that stays in it long enough turns.
 */
public final class BloomSpores {
    private BloomSpores() {}

    /**
     * One second of a cloud of {@code radius} round {@code centre}; {@code strength} 1 is a full cloud (thinner at its
     * edge). (There are no masks yet.)
     */
    public static void second(ServerLevel level, Vec3 centre, double radius, float strength) {
        if (radius <= 0 || strength <= 0) return;
        AABB box = new AABB(centre, centre).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            double d = e.getEyePosition().distanceTo(centre);
            if (d > radius) continue;
            float s = strength * (float) (1 - 0.5 * d / radius);
            if (e instanceof ServerPlayer p) BloomPlayers.spores(p, s);
            else if (e instanceof Mob m) BloomTurning.breathed(m, s);
        }
    }
}
