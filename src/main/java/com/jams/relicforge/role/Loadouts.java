package com.jams.relicforge.role;

import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.bearer.RelicBearer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * A player's {@link RoleLoadout} on either side: the server's Spatial Core, or on the client the
 * local player's synced copy (other players' boons aren't known there, and don't need to be).
 */
public final class Loadouts {
    private Loadouts() {}

    public static RoleLoadout of(Player player) {
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() ? ClientCoreState.loadout() : RoleLoadout.EMPTY;
        }
        return SpatialCore.get(player).map(SpatialCore::loadout).orElse(RoleLoadout.EMPTY);
    }

    /** Any creature's: a player's core, or a relic-bearing mob's relics (server side only for mobs). */
    public static RoleLoadout of(LivingEntity entity) {
        if (entity instanceof Player p) return of(p);
        if (entity.level().isClientSide() || !(entity instanceof Mob)) return RoleLoadout.EMPTY;
        return RelicBearer.get(entity).filter(RelicBearer::bears).map(RelicBearer::loadout).orElse(RoleLoadout.EMPTY);
    }

    /** The relic in a creature's slot (its core, or a bearer's relics), or null. */
    @javax.annotation.Nullable
    public static com.jams.relicforge.core.relic.RelicGenome genome(LivingEntity entity, int slot) {
        if (entity instanceof Player p) return SpatialCore.get(p).map(c -> c.genome(slot)).orElse(null);
        return RelicBearer.get(entity).filter(b -> slot >= 0 && slot < b.count()).map(b -> b.genome(slot)).orElse(null);
    }

    /** Sends a boon cue from any creature's boon, in the colours of its relic (server side). */
    public static void show(LivingEntity who, @javax.annotation.Nullable RoleLoadout.Boon b, com.jams.relicforge.core.role.BoonCue cue,
                            net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 dir,
                            @javax.annotation.Nullable net.minecraft.server.level.ServerPlayer except) {
        if (b == null || who.isInvisible() || !(who.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        com.jams.relicforge.core.relic.RelicGenome g = genome(who, b.slot());
        if (g != null) com.jams.relicforge.cast.Visuals.boon(level, g, cue, a, dir, (float) b.magnitude(), except);
    }
}
