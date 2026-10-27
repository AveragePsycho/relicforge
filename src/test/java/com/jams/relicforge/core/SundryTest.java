package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SetPiece;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryPool;
import com.jams.relicforge.core.sundry.SundryRoller;
import com.jams.relicforge.core.sundry.SundryRules;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Sundries (design v2.1, S1-S16 all A): the pool, the chassis, the rank rules, the Mainspring and the set pieces. */
class SundryTest {
    private static final AxisPool FULL = DefaultAxisPool.create();
    private static final AxisPool POOL = SundryPool.of(FULL);
    private static final SundryRoller ROLLER = new SundryRoller(FULL, POOL);
    private static final int ROLLS = 400;

    /** Every roll at every rank fits a chassis, holds 1 to 8 uses and carries nothing the pool leaves out. */
    @Test
    void everyRollFitsAChassisAndOnlyUsesThePool() {
        for (Rarity r : Rarity.values()) {
            for (int i = 0; i < ROLLS; i++) {
                SundryGenome g = ROLLER.roll(r, 1000L * i + r.ordinal(), Set.of(), Quality.PLAIN);
                RelicGenome relic = g.relic();
                assertEquals(r, relic.rarity());
                assertEquals(1, relic.level());
                assertEquals(g.chassis(), Chassis.of(relic, FULL), "chassis is what the roll decides");
                assertTrue(g.maxUses() >= 1 && g.maxUses() <= SundryRules.MAX_USES);
                if (!relic.delivery().isEmpty()) {
                    AxisEntry d = POOL.get(AxisType.DELIVERY, relic.delivery()).orElse(null);
                    assertNotNull(d, "delivery " + relic.delivery() + " is in the sundry pool");
                    for (String t : SundryPool.DELIVERY_OUT) assertFalse(d.provides().contains(t), relic.delivery() + " " + t);
                }
                for (String p : relic.payloads()) assertTrue(POOL.get(AxisType.PAYLOAD, p).isPresent(), p);
                if (!relic.boon().isEmpty()) assertTrue(SundryPool.RATION_BOONS.contains(relic.boon()), relic.boon());
            }
        }
    }

    /** Each body turns up somewhere across the ranks, so none is dead weight. */
    @Test
    void everyChassisTurnsUp() {
        Map<Chassis, Integer> seen = new EnumMap<>(Chassis.class);
        for (Rarity r : Rarity.values()) {
            for (int i = 0; i < ROLLS; i++) seen.merge(ROLLER.roll(r, 77L * i + r.ordinal(), Set.of(), Quality.PLAIN).chassis(), 1, Integer::sum);
        }
        assertEquals(EnumSet.allOf(Chassis.class), EnumSet.copyOf(seen.keySet()), seen.toString());
    }

    @Test
    void rollsAreSeeded() {
        for (int i = 0; i < 40; i++) {
            SundryGenome a = ROLLER.roll(Rarity.RARE, i, Set.of("summon"), Quality.FINE);
            SundryGenome b = new SundryRoller(FULL, SundryPool.of(FULL)).roll(Rarity.RARE, i, Set.of("summon"), Quality.FINE);
            assertEquals(a, b);
        }
    }

    /** Shards steer the roll: a Host-leaning batch makes figurines far more often than a plain one. */
    @Test
    void affinityLeansTheChassis() {
        int plain = 0, leaning = 0;
        for (int i = 0; i < ROLLS; i++) {
            if (ROLLER.roll(Rarity.RARE, i, Set.of(), Quality.PLAIN).chassis() == Chassis.FIGURINE) plain++;
            if (ROLLER.roll(Rarity.RARE, i, Set.of("summon", "turret"), Quality.PLAIN).chassis() == Chassis.FIGURINE) leaning++;
        }
        assertTrue(leaning > plain, plain + " vs " + leaning);
    }

    @Test
    void wearByRank() {
        assertEquals(SundryRules.Wear.CRUMBLE, SundryRules.wear(Rarity.COMMON));
        assertEquals(SundryRules.Wear.CRUMBLE, SundryRules.wear(Rarity.UNCOMMON));
        assertEquals(SundryRules.Wear.DULL, SundryRules.wear(Rarity.RARE));
        assertEquals(SundryRules.Wear.RECHARGE, SundryRules.wear(Rarity.FABLED));
        assertEquals(SundryRules.Wear.RECHARGE, SundryRules.wear(Rarity.MYTHIC));
        assertEquals(0, SundryRules.rechargeTicks(Rarity.RARE, 20, false));
        int fabled = SundryRules.rechargeTicks(Rarity.FABLED, 20, false);
        assertTrue(SundryRules.rechargeTicks(Rarity.MYTHIC, 20, false) < fabled);
        assertTrue(SundryRules.rechargeTicks(Rarity.FABLED, 20, true) < fabled);
    }

    /** S6 A: a forge alone never makes a sundry that lasts. */
    @Test
    void madeSundriesStopAtUncommon() {
        assertEquals(Rarity.COMMON, SundryRules.madeRank(List.of(Rarity.COMMON, Rarity.MYTHIC, Rarity.RARE)));
        assertEquals(Rarity.UNCOMMON, SundryRules.madeRank(List.of(Rarity.MYTHIC, Rarity.MYTHIC, Rarity.FABLED)));
        for (Rarity r : Rarity.values()) assertFalse(SundryRules.reusable(SundryRules.pressedRank(r)), r.id());
    }

    /** Pressing keeps the relic's own ability where the sundry pool has it. */
    @Test
    void pressingKeepsTheAbility() {
        RelicGenerator gen = new RelicGenerator(FULL);
        int kept = 0, tried = 0;
        for (int i = 0; i < 200; i++) {
            RelicGenome relic = gen.generate(Rarity.RARE, 5000L + i, Set.of());
            String first = relic.payloads().stream().filter(p -> POOL.get(AxisType.PAYLOAD, p).isPresent()).findFirst().orElse(null);
            SundryGenome s = ROLLER.press(relic, SundryRules.pressedRank(relic.rarity()), i, Quality.PLAIN);
            assertTrue(s.made());
            assertEquals(Rarity.UNCOMMON, s.rarity());
            if (first == null || !Rarity.UNCOMMON.atLeast(POOL.get(AxisType.PAYLOAD, first).get().minRarity())) continue;
            tried++;
            if (s.relic().payloads().contains(first)) kept++;
        }
        assertTrue(tried > 50 && kept >= tried * 0.9, kept + "/" + tried);
    }

    /** Rare most, Fabled some, Mythic seldom; tougher bosses shift it up; the finale's floor holds. */
    @Test
    void mainspringRanks() {
        int[] easy = new int[5], hard = new int[5];
        for (int i = 0; i < 4000; i++) {
            easy[SundryRules.mainspringRank(i, 0, Rarity.RARE).ordinal()]++;
            hard[SundryRules.mainspringRank(i, 3, Rarity.RARE).ordinal()]++;
            assertTrue(SundryRules.mainspringRank(i, 0, Rarity.FABLED).atLeast(Rarity.FABLED));
        }
        assertEquals(0, easy[0] + easy[1]);
        assertTrue(easy[2] > easy[3] && easy[3] > easy[4] && easy[4] > 0);
        assertTrue(hard[3] > easy[3] && hard[4] > easy[4]);
        assertEquals(1.0, SundryRules.mainspringChance("archivist"));
        assertEquals(0.0, SundryRules.mainspringChance("zombie"));
    }

    /** A datapack line takes an entry out of (or into) the pool and sets its weight there. */
    @Test
    void entryLinesOverrideThePool() {
        String bolt = "{\"order\": 1, \"weight\": 12, \"provides\": [\"missile\", \"projectile\"], \"sundry\": false}";
        String beam = "{\"order\": 2, \"weight\": 5, \"provides\": [\"channel\"], \"sundry_weight\": 40}";
        var o = SundryPool.overrides(List.of(new PoolLoader.RawFile("relicforge", "delivery/bolt.json", bolt),
                new PoolLoader.RawFile("relicforge", "delivery/beam.json", beam)));
        AxisPool p = SundryPool.of(FULL, o);
        assertTrue(p.get(AxisType.DELIVERY, "bolt").isEmpty());
        assertEquals(40, p.get(AxisType.DELIVERY, "beam").orElseThrow().weight());
        assertTrue(POOL.get(AxisType.DELIVERY, "bolt").isPresent());
    }

    @Test
    void uses() {
        RelicGenome g = ROLLER.roll(Rarity.COMMON, 3, Set.of(), Quality.PLAIN).relic();
        int plain = SundryRules.uses(g, Quality.PLAIN, FULL);
        assertEquals(plain + 2, SundryRules.uses(g, Quality.MASTERWORK, FULL));
    }

    /** The shipped set pieces load, build at every rank they allow, and are the chassis they say. */
    @Test
    void shippedSetPiecesBuild() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path root = Path.of("src/main/resources/data/relicforge/relicforge");
        Path dir = root.resolve("sundry");
        if (Files.isDirectory(dir)) {
            try (var walk = Files.walk(dir)) {
                for (Path f : walk.filter(Files::isRegularFile).toList()) {
                    files.add(new PoolLoader.RawFile("relicforge", root.relativize(f).toString().replace('\\', '/'), Files.readString(f)));
                }
            }
        }
        SetPiece.Result r = SetPiece.load(files);
        assertEquals(List.of(), r.errors());
        for (SetPiece sp : r.pieces().values()) {
            assertTrue(FULL.get(AxisType.DELIVERY, sp.delivery()).isPresent() || sp.delivery().isEmpty(), sp.id() + " delivery");
            for (String p : sp.payloads()) assertTrue(FULL.get(AxisType.PAYLOAD, p).isPresent(), sp.id() + " payload " + p);
            for (String e : sp.elements()) assertTrue(FULL.get(AxisType.ELEMENT, e).isPresent(), sp.id() + " element " + e);
            if (!sp.trigger().isEmpty()) assertTrue(FULL.get(AxisType.TRIGGER, sp.trigger()).isPresent(), sp.id() + " trigger");
            assertTrue(sp.runtime().isEmpty() || List.of(SetPiece.BRIDGE, SetPiece.SHELTER, SetPiece.EXIT_SIGN).contains(sp.runtime()),
                    sp.id() + " runtime " + sp.runtime());
            for (Rarity rar : Rarity.values()) {
                if (!rar.atLeast(sp.minRarity())) continue;
                SundryGenome g = ROLLER.setPiece(sp, rar, 11, Quality.PLAIN);
                assertEquals(sp.chassis(), g.chassis());
                assertEquals(sp.id(), g.setPiece());
                if (sp.uses() > 0) assertEquals(sp.uses(), g.maxUses());
            }
        }
    }
}
