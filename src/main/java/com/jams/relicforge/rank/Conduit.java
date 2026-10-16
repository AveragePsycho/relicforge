package com.jams.relicforge.rank;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.Set;

/**
 * The Conduit motif, a Fabled entry (rf124): an instant cast of a conduit relic also fires the instant
 * relics in the two core slots beside it, the one before first, at {@link RankRules#CONDUIT_POWER} of their
 * power and {@link RankRules#CONDUIT_STEP} ticks apart, as one combo. Slot order in the core becomes a build
 * choice. A neighbour only joins when it is ready: off cooldown, not muted or sealed, an instant cast that
 * isn't a rite or a set piece and doesn't charge. It costs nothing more, but the neighbour does go on its
 * own cooldown. A conduit never chains into another conduit.
 */
public final class Conduit {
    private Conduit() {}

    public static final String ID = "conduit";

    public static boolean is(RelicGenome g) {
        return g.activeMotifs().contains(ID);
    }

    /** {@code slot} was just cast as an instant; fire its ready neighbours if it is a conduit. */
    public static void fired(ServerPlayer player, SpatialCore core, int slot, RelicGenome genome) {
        if (!is(genome)) return;
        int step = 0;
        for (int n : new int[]{core.neighbour(slot, -1, false), core.neighbour(slot, 1, false)}) {
            if (n < 0 || !ready(player, core, n)) continue;
            RelicGenome g = core.genome(n);
            CastProfile profile = core.profile(n);
            core.setCooldown(n, profile.cooldownTicks());
            core.markStateDirty();
            int delay = RankRules.CONDUIT_STEP * ++step;
            RelicScheduler.later(delay, () -> {
                if (!player.isAlive() || player.isRemoved()) return;
                EffectRunner.fire(CastContext.of(player, g, profile, RankRules.CONDUIT_POWER, false, 0));
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.8f, 1.2f + 0.2f * delay / RankRules.CONDUIT_STEP);
            });
        }
    }

    static boolean ready(ServerPlayer player, SpatialCore core, int slot) {
        RelicGenome g = core.genome(slot);
        CastProfile profile = core.profile(slot);
        if (g == null || profile == null || !g.isActive() || core.isMuted(slot) || core.cooldown(slot) > 0) return false;
        if (profile.mode() != CastMode.INSTANT || is(g) || BargainService.sealed(core, slot)) return false;
        if (EffectProfile.of(g, RelicContent.pool(), core.book()).overcharge()) return false;
        Set<String> tags = RelicContent.pool().get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides()).orElse(Set.of());
        return !tags.contains("rite_cast") && !tags.contains("set_piece");
    }
}
