package com.jams.relicforge.sigil;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import net.minecraft.world.item.ItemStack;

/**
 * Where sigil stones come from (rf270). Plain stones: a Hegemon's unmaking (always one), the Mutant's table, and
 * any loot table through {@code relicforge:roll_sigil}. Blighted stones: the Annex only. The Annex's rewards (its
 * step 7) call {@link #annex} or use the {@code relicforge:gameplay/sigils_annex} table; nothing else rolls them.
 */
public final class SigilDrops {
    private SigilDrops() {}

    /** A stone for a request, or empty when the pool has nothing that fits. */
    public static ItemStack roll(long seed, Sigils.Request req) {
        return Sigils.generate(RelicContent.artifacts(), seed, req).map(SigilNbt::toStack).orElse(ItemStack.EMPTY);
    }

    /** A Hegemon's stone: Fabled, Mythic one time in four. */
    public static ItemStack hegemon(long seed) {
        SeededRandom r = new SeededRandom(seed).fork("sigil");
        return roll(r.nextLong(), Sigils.Request.of(r.chance(0.25) ? Rarity.MYTHIC : Rarity.FABLED));
    }

    /** The share of the Annex's stones that come Blighted at a Breach tier (1 up): 30%, rising 5% a tier to 70%. */
    public static double annexBlightedChance(int tier) {
        return Math.min(0.7, 0.3 + 0.05 * Math.max(0, tier - 1));
    }

    /** The share of the Annex's stones that come Mythic at a tier: 20%, rising 5% a tier to 60%. */
    public static double annexMythicChance(int tier) {
        return Math.min(0.6, 0.2 + 0.05 * Math.max(0, tier - 1));
    }

    /**
     * An Annex reward stone at a Breach tier (for the Annex thread's step 7: vaults, Constructs, extraction). Blighted
     * more often and Mythic more often the higher the tier; never below Fabled.
     */
    public static ItemStack annex(long seed, int tier) {
        SeededRandom r = new SeededRandom(seed).fork("annex_sigil");
        Rarity rank = r.chance(annexMythicChance(tier)) ? Rarity.MYTHIC : Rarity.FABLED;
        boolean blighted = r.chance(annexBlightedChance(tier));
        ItemStack s = roll(r.nextLong(), blighted ? Sigils.Request.blighted(rank) : Sigils.Request.of(rank));
        return s.isEmpty() && blighted ? roll(r.nextLong(), Sigils.Request.of(rank)) : s;
    }
}
