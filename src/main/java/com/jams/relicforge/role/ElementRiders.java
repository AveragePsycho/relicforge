package com.jams.relicforge.role;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;

/**
 * Riders written as data (rf255, core.element.ElementSpec#rider): a passive relic of an element with a rider of its own
 * keeps that rider's effects up on its wearer, renewed once a second the way a data boon holds its effects
 * (DataBoons.held: attributes and resists lapse about 2 s after the relic comes off, status effects up to 13 s). The
 * built-in elements' riders are code (BoonService, BoonEvents).
 */
public final class ElementRiders {
    private ElementRiders() {}

    static void tick(ServerPlayer player, SpatialCore core, RoleLoadout l) {
        if (player.tickCount % 20 != 5 || !player.isAlive() || l.riders().isEmpty()) return;
        for (String element : l.riders()) {
            if (!ElementBook.ownRider(element)) continue;
            int slot = slot(core, element);
            if (slot < 0) continue;
            RelicGenome g = core.genome(slot);
            CastProfile profile = core.profile(slot);
            if (g == null || profile == null) continue;
            // Under a seed of its own, so its armour or resist doesn't replace the same stat its relic's boon holds.
            RelicGenome keyed = g.withSeed(Seeds.combine(g.seed(), Seeds.ofString("rider:" + element)));
            CastContext ctx = CastContext.of(player, keyed, profile, 1.0, false, 0);
            for (EffectSpec fx : ElementBook.spec(element).rider()) EffectPrimitives.apply(ctx, DataBoons.held(fx, 1), null, player.position());
        }
    }

    /**
     * The first unmuted passive relic of {@code element} in the core (as RoleLoadout counts riders: a relic whose boon is
     * an idle duplicate still rides), or -1.
     */
    private static int slot(SpatialCore core, String element) {
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g != null && !core.isMuted(i) && g.isPassive() && !g.boon().isEmpty() && g.elements().contains(element)) return i;
        }
        return -1;
    }
}
