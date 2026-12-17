package com.jams.relicforge.workshop;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WorkState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Workshop guidance T5 (Jams 2026-12-17): the job a smith left behind in an Abandoned Smithy. A Common iron cast, poured
 * and set cold but never hammered, its Traveller punched once: the first thing a new player forges is someone else's
 * work, at a smithy that already stands, learning the back half of the route before they build a kiln. Each ruin rolls
 * its own, so a late joiner on a server finds one too.
 */
public final class SiteJobs {
    private SiteJobs() {}

    /** What the smith was making: small, everyday pieces. */
    static final List<String> KINDS = List.of("blade", "dagger", "hatchet", "pickaxe", "shovel", "hoe");

    public static ItemStack make(RandomSource r) {
        WorkState w = new WorkState();
        w.kind = JobKind.ARTIFACT;
        w.rules = WorkState.CAST_RULES;
        w.rarity = Rarity.COMMON;
        w.seed = r.nextLong();
        w.tier = StationLevel.tier(1);
        w.lean = KINDS.get(r.nextInt(KINDS.size()));
        w.base = "";
        w.integrity = 0.55 + r.nextDouble() * 0.2;
        w.clutch.put("iron", 3);
        w.scores.put(Stage.CAST, 0.5 + r.nextDouble() * 0.2);
        ItemStack piece = WorkpieceNbt.create(w, "iron", List.of(new ItemStack(Items.IRON_INGOT, 3)), 0);
        WorkpieceNbt.cold(piece);
        return piece;
    }
}
