package com.jams.relicforge.role;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactRules;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;

/**
 * Runs boons written as data (rf213, core.role.DataBoons): once a second, each working data boon renews its
 * held effects on the wearer (or the wearer and allies) and offers its interval rules a chance to fire.
 * Held effects are short renewals, so taking the relic off (or muting it) lets them lapse: attributes and resists in
 * about 2 s, status effects in up to 13 s (DataBoons.HELD_STATUS_SECONDS, so night vision doesn't flicker).
 */
public final class DataBoonService {
    private DataBoonService() {}

    static void tick(ServerPlayer player, SpatialCore core, RoleLoadout l) {
        if (player.tickCount % 20 != 0 || !player.isAlive() || l.boons().isEmpty()) return;
        for (Map.Entry<String, RoleLoadout.Boon> b : l.boons().entrySet()) {
            if (!Boons.isData(b.getKey())) continue;
            AxisEntry entry = RelicContent.pool().get(AxisType.BOON, b.getKey()).orElse(null);
            RelicGenome g = core.genome(b.getValue().slot());
            if (entry == null || g == null) continue;
            // the core works the profile out once per equip (and on rule changes), with the same rules casts use
            CastProfile profile = core.profile(b.getValue().slot());
            if (profile == null) continue;
            double magnitude = b.getValue().magnitude();
            if (!entry.effects().isEmpty()) {
                CastContext ctx = CastContext.of(player, g, profile, 1.0, false, 0);
                for (EffectSpec fx : entry.effects()) EffectPrimitives.apply(ctx, DataBoons.held(fx, magnitude), null, player.position());
            }
            List<MotifRule> rules = entry.rules();
            for (int i = 0; i < rules.size(); i++) {
                MotifRule r = rules.get(i);
                List<EffectSpec> grown = r.actions().stream().map(a -> DataBoons.scaled(a, magnitude)).toList();
                MotifRule scaled = new MotifRule(r.when(), r.conditions(), grown, r.scope());
                ArtifactRules.runRule(player, scaled, "boon/" + b.getKey() + "/" + i, g, profile);
            }
        }
    }
}
