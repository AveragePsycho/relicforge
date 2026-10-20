package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.core.juice.JuiceRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiConsumer;

/**
 * Where the cracks in the wall lead: the dark beyond the wall (Act 2) is its own dimension, built by its own part of
 * the finale, which sets {@link #handler} when it starts up. Until it does, the rift only pushes you back, as the wall
 * always did.
 */
public final class CrackTravel {
    private CrackTravel() {}

    /** Takes a player through a crack: the player, and the angle round the dome (radians from +x) they went through at. */
    public static volatile BiConsumer<ServerPlayer, Double> handler = null;

    static void through(ServerPlayer player, double angle) {
        BiConsumer<ServerPlayer, Double> h = handler;
        if (h != null) {
            h.accept(player, angle);
            return;
        }
        Juice.refused(player, -1, JuiceRules.Refusal.OTHER);
        Vec3 in = new Vec3(-Math.cos(angle), 0.3, -Math.sin(angle));
        player.setDeltaMovement(in.scale(0.8));
        player.hurtMarked = true;
    }
}
