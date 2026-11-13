package com.jams.relicforge.workshop;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * rf754 (forging rework polish, Q16 A): the optional two-smith moments. A second smith crouched at the station when a
 * game opens takes the other role: at the anvil the striker (two more swings per heat), at the Casting Forge the one on
 * the bellows (a steadier melt, the window 15% wider). Never required; a lone smith loses nothing. The game's aids line
 * names the partner.
 */
public final class Coop {
    private Coop() {}

    public static final int STRIKER_SWINGS = 2;
    public static final double BELLOWS = 1.15;
    /**
     * A shared kiln (workshop review, item 5): while one smith plays a melt, another working the kiln's own bellows
     * (sneak-use on the Casting Forge) lifts that melt's purity by this much a pump, for up to this many pumps.
     */
    public static final double PUMP = 0.03;
    public static final int PUMPS = 3;
    /** How near the station the partner must crouch. */
    public static final double REACH = 3.5;

    /** The other smith crouched within {@link #REACH} of {@code at}, or null. */
    @Nullable
    public static ServerPlayer partner(ServerPlayer smith, BlockPos at) {
        Vec3 c = Vec3.atCenterOf(at);
        ServerPlayer best = null;
        double bestD = REACH * REACH;
        for (ServerPlayer p : smith.serverLevel().players()) {
            if (p == smith || p.isSpectator() || !p.isAlive() || !p.isCrouching()) continue;
            double d = p.distanceToSqr(c);
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }
}
