package com.jams.relicforge.rank;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.rite.Rite;

/**
 * What a calamity kind (core.rank.CalamityKind, rf118) does in the world. Register one per kind in
 * {@link CalamityService}. A handler that keeps going after the unleash (a stopped world, a rain of
 * weapons) calls {@link CalamityService#ended} when it's over; the burnout starts then.
 */
public interface CalamityHandler {
    /**
     * The calamity was unleashed (paid, announced). {@code ctx} is a full cast of the relic by its owner.
     *
     * @return false if it couldn't happen after all (nowhere to strike): the cost is refunded and nothing burns out
     */
    boolean unleash(CastContext ctx, Rite calamity);
}
