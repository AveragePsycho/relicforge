package com.jams.relicforge.core;

import com.jams.relicforge.core.drop.DropTable;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DropAndSacrificeTest {
    private static final DropTable.Settings S = DropTable.Settings.DEFAULT;

    @Test
    void shardsStopAtRare() {
        assertEquals(Rarity.COMMON, DropTable.shardRank(Rarity.COMMON));
        assertEquals(Rarity.RARE, DropTable.shardRank(Rarity.RARE));
        assertEquals(Rarity.RARE, DropTable.shardRank(Rarity.FABLED));
        assertEquals(Rarity.RARE, DropTable.shardRank(Rarity.MYTHIC));
    }

    @Test
    void dropsNeverFabledOrMythic() {
        SeededRandom rng = new SeededRandom(7);
        for (int i = 0; i < 20000; i++) {
            Optional<DropTable.Drop> d = DropTable.roll(rng, S, 300, 3);
            d.ifPresent(drop -> assertFalse(drop.rarity().atLeast(Rarity.FABLED)));
        }
    }

    @Test
    void tougherCreaturesDropMoreAndBetter() {
        assertTrue(DropTable.relicChance(S, 200, 0) > DropTable.relicChance(S, 20, 0));
        assertTrue(DropTable.shardChance(S, 20, 0) > DropTable.shardChance(S, 8, 0));
        assertTrue(meanRarity(300) > meanRarity(20) + 0.4, "bosses should lean Uncommon/Rare");
        assertTrue(meanRarity(20) < 0.5, "a zombie should mostly give Commons");
    }

    @Test
    void lootingRaisesChancesButCapsHold() {
        assertTrue(DropTable.relicChance(S, 20, 3) > DropTable.relicChance(S, 20, 0));
        DropTable.Settings greedy = new DropTable.Settings(1, 1, 10);
        assertEquals(DropTable.MAX_RELIC_CHANCE, DropTable.relicChance(greedy, 1000, 3), 1e-9);
        assertEquals(DropTable.MAX_SHARD_CHANCE, DropTable.shardChance(greedy, 1000, 3), 1e-9);
    }

    @Test
    void zombieRatesFeelRight() {
        SeededRandom rng = new SeededRandom(11);
        int relics = 0, shards = 0, n = 50000;
        for (int i = 0; i < n; i++) {
            Optional<DropTable.Drop> d = DropTable.roll(rng, S, 20, 0);
            if (d.isPresent()) {
                if (d.get().kind() == DropTable.Kind.RELIC) relics++;
                else shards += d.get().count();
            }
        }
        double relicRate = relics / (double) n, shardRate = shards / (double) n;
        assertTrue(relicRate > 0.015 && relicRate < 0.025, "relic rate " + relicRate);
        assertTrue(shardRate > 0.09 && shardRate < 0.15, "shard rate " + shardRate);
    }

    private static double meanRarity(double hp) {
        SeededRandom rng = new SeededRandom(3);
        double sum = 0;
        for (int i = 0; i < 20000; i++) sum += DropTable.rollRarity(rng, hp).ordinal();
        return sum / 20000;
    }

    @Test
    void sacrificesRollOverLevels() {
        int first = Leveling.sacrificesToAdvance(1);
        Leveling.Progress p = Leveling.sacrifice(new Leveling.Progress(1, 0), first - 1);
        assertEquals(1, p.level());
        assertEquals(first - 1, p.sacrificed());
        p = Leveling.sacrifice(p, 1);
        assertEquals(2, p.level());
        assertEquals(0, p.sacrificed());
        // Everything it takes to reach 5, and one more: that one counts toward 5 -> 6.
        p = Leveling.sacrifice(new Leveling.Progress(1, 0), Leveling.totalToReach(5) + 1);
        assertEquals(5, p.level());
        assertEquals(1, p.sacrificed());
        assertEquals(Leveling.sacrificesToAdvance(5), p.needed());
        int sum = 0;
        for (int l = 1; l < 10; l++) sum += Leveling.sacrificesToAdvance(l);
        assertEquals(sum, Leveling.totalToReach(10));
    }

    @Test
    void capRefusesExtraSacrifices() {
        Leveling.Progress start = new Leveling.Progress(1, 0);
        int all = Leveling.totalToReach(Leveling.MAX_LEVEL);
        assertEquals(all, Leveling.accepted(start, all + 50));
        Leveling.Progress top = Leveling.sacrifice(start, all);
        assertTrue(top.maxed());
        assertEquals(0, top.sacrificed());
        assertEquals(0, Leveling.accepted(top, 5));
        assertEquals(3, Leveling.accepted(new Leveling.Progress(Leveling.MAX_LEVEL - 1, 0), 3));
    }
}
