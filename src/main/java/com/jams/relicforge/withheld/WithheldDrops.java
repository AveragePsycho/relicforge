package com.jams.relicforge.withheld;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WithheldRules;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What the Withheld Index does to a creature's relic drop (Q2 A, Q3 A): in a suite's dimension a filed suite's entries
 * roll at their own weight, and a withheld one's now and then drops struck. Elsewhere, nothing changes.
 */
public final class WithheldDrops {
    private WithheldDrops() {}

    /**
     * The relic a creature drops in {@code level}, or null for the ordinary roll. {@code seed} is the drop's own seed, so
     * the same kill rolls the same relic.
     */
    @Nullable
    public static ItemStack relic(@Nullable ServerLevel level, Rarity rarity, long seed, Set<String> affinity) {
        if (level == null || Suite.BUILT.isEmpty()) return null;
        String dim = level.dimension().location().toString();
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        String floor = def == null ? null : def.id();
        Set<Suite> filed = Withheld.filedSet(level.getServer());
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, Seeds.ofString("withheld")));
        // A struck line: one in STRUCK_IN of the good drops here, while a suite of this dimension is still withheld.
        if (WithheldRules.struckRank(rarity) && rng.nextInt(WithheldRules.STRUCK_IN) == 0) {
            List<Suite> withheld = new ArrayList<>();
            for (Suite s : Suite.BUILT) if (!filed.contains(s) && WithheldRules.homeAt(s, dim, floor)) withheld.add(s);
            if (!withheld.isEmpty()) {
                ItemStack st = struck(rng.pick(withheld), rarity, seed, affinity, rng);
                if (st != null) return st;
            }
        }
        Set<String> origins = WithheldRules.filedOrigins(filed, dim, floor);
        if (origins.isEmpty()) return null;
        return RelicNbt.toStack(RelicContent.generator().generateAmong(rarity, seed, affinity, origins));
    }

    /** A relic built round one of a withheld suite's payloads or motifs, the entry taken off it and kept struck. */
    @Nullable
    static ItemStack struck(Suite s, Rarity rarity, long seed, Set<String> affinity, SeededRandom rng) {
        List<AxisEntry> can = WithheldRules.strikable(RelicContent.pool(), s, rarity);
        if (can.isEmpty()) return null;
        AxisEntry e = rng.pick(can);
        RelicGenome g = RelicContent.generator().generateWith(rarity, seed, affinity, e);
        WithheldRules.Slot slot = e.axis() == AxisType.MOTIF ? WithheldRules.Slot.MOTIF : WithheldRules.Slot.PAYLOAD;
        RelicGenome cut = WithheldRules.strike(g, slot, e.id());
        if (cut == g) return null;   // it never took the entry (or it was the only payload): an ordinary drop instead
        ItemStack st = RelicNbt.toStack(cut);
        StruckLines.add(st, new WithheldRules.Struck(s, slot, e.id()));
        return st;
    }
}
