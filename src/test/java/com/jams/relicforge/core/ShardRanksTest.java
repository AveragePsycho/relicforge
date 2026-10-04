package com.jams.relicforge.core;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.ShardRanks;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShardRanksTest {
    private static Map<Rarity, Integer> of(Object... pairs) {
        Map<Rarity, Integer> m = new EnumMap<>(Rarity.class);
        for (int i = 0; i < pairs.length; i += 2) m.put((Rarity) pairs[i], (Integer) pairs[i + 1]);
        return m;
    }

    @Test
    void everyRankIsReachableWithShardsThatDrop() {
        assertEquals(Rarity.COMMON, ShardRanks.rank(of()));
        assertEquals(Rarity.UNCOMMON, ShardRanks.rank(of(Rarity.UNCOMMON, 3, Rarity.RARE, 2)));
        assertEquals(Rarity.RARE, ShardRanks.rank(of(Rarity.RARE, 3)));
        assertEquals(Rarity.RARE, ShardRanks.rank(of(Rarity.RARE, 5)));
        assertEquals(Rarity.FABLED, ShardRanks.rank(of(Rarity.RARE, 6)));
        assertEquals(Rarity.MYTHIC, ShardRanks.rank(of(Rarity.RARE, 9)));
        assertEquals(Rarity.FABLED, ShardRanks.rank(of(Rarity.RARE, 4, Rarity.FABLED, 2)), "forged shards join the Rare piles");
        assertEquals(Rarity.MYTHIC, ShardRanks.rank(of(Rarity.MYTHIC, 3)));
        for (Rarity r : Rarity.values()) {
            if (r == Rarity.COMMON) continue;
            ShardRanks.Need n = ShardRanks.need(r);
            assertEquals(r, ShardRanks.rank(of(n.shard(), n.count())), "the Hearth's hint for " + r + " works");
            assertEquals(true, !n.shard().atLeast(Rarity.FABLED), "the hint never asks for a shard that can't drop");
        }
    }
}
