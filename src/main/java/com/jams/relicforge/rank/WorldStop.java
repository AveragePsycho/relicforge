package com.jams.relicforge.rank;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.rite.Rite;
import net.minecraft.server.level.ServerPlayer;

/** The World Stops (rf118, core.rank.WorldStopCalamity): a still field round the caster, wide and long. */
final class WorldStop {
    private WorldStop() {}

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        int ticks = (int) Math.round(c.num("seconds", 3) * 20);
        StillTime.open(ctx, p.position().add(0, 1, 0), c.num("radius", 24), ticks, c.num("held", 1.1), StillTime.Kind.WORLD,
                () -> CalamityService.ended(p, ctx.genome()));
        return true;
    };
}
