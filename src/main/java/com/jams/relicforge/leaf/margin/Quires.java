package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.margin.Quire;
import com.jams.relicforge.core.random.SeededRandom;
import net.minecraft.server.level.ServerPlayer;

/** Quires, server side (New Leaf step 6c): where they drop. Stitching them in is {@link MarginService#socket}. */
public final class Quires {
    private Quires() {}

    /** A Quire drops for {@code p} at {@code lift} (0 a relic-bearer, 1 a Head or Sovereign, 2 a Hegemon or worse). */
    static void drop(ServerPlayer p, int lift, SeededRandom rng) {
        MarginDrops.give(p, QuireItem.of(Quire.roll(lift, rng)));
    }
}
