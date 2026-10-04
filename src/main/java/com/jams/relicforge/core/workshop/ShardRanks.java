package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Map;

/**
 * How relic shards in the Hearth set an artifact's rank. Creatures only ever drop Common, Uncommon
 * and Rare shards (Fabled and Mythic are only forged), so the top two ranks are reached with piles
 * of Rare shards:
 * <ul>
 *   <li>3 or more shards of a rank make the artifact that rank (the highest such rank counts);</li>
 *   <li>6 or more Rare-or-better shards make it Fabled, 9 or more make it Mythic.</li>
 * </ul>
 * A Fabled or Mythic shard (a shattered forging can leave some) counts towards the Rare piles, and
 * three of one of them still makes that rank on its own.
 */
public final class ShardRanks {
    private ShardRanks() {}

    public static final int PER_RANK = 3;
    public static final int RARE_FOR_FABLED = 6;
    public static final int RARE_FOR_MYTHIC = 9;
    /** A Resonant upgrade takes this many Rare-or-better shards. */
    public static final int RESONANT_UPGRADE = 3;

    /** The rank the shards give (Common with none). */
    public static Rarity rank(Map<Rarity, Integer> shards) {
        Rarity out = Rarity.COMMON;
        int rare = 0;
        for (Map.Entry<Rarity, Integer> e : shards.entrySet()) {
            if (e.getValue() >= PER_RANK && e.getKey().atLeast(out)) out = e.getKey();
            if (e.getKey().atLeast(Rarity.RARE)) rare += e.getValue();
        }
        Rarity piles = rare >= RARE_FOR_MYTHIC ? Rarity.MYTHIC : rare >= RARE_FOR_FABLED ? Rarity.FABLED : Rarity.COMMON;
        return piles.atLeast(out) ? piles : out;
    }

    /** How many shards, and of which rank, take an artifact to {@code target}. */
    public static Need need(Rarity target) {
        return switch (target) {
            case FABLED -> new Need(RARE_FOR_FABLED, Rarity.RARE);
            case MYTHIC -> new Need(RARE_FOR_MYTHIC, Rarity.RARE);
            default -> new Need(PER_RANK, target);
        };
    }

    public record Need(int count, Rarity shard) {}
}
