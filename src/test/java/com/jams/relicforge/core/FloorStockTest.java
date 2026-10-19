package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf281: the Backrooms floors' stock (backrooms/floor-relics/floor-relics-design.md; Jams's answers 89C to 95A). */
class FloorStockTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    @Test
    void everyFloorHasItsStockAndItsFinds() {
        assertFalse(FloorStock.all().isEmpty());
        Set<String> ids = new HashSet<>();
        List<String> problems = new java.util.ArrayList<>();
        for (FloorStock.Floor f : FloorStock.all()) {
            List<AxisEntry> all = FloorStock.entries(pool, f);
            assertEquals(f.finds().size(), FloorStock.finds(pool, f).size(), f.level() + " finds " + f.finds());
            assertFalse(f.finds().isEmpty(), f.level() + " has finds");
            assertEquals(all.size(), FloorStock.stock(pool, f, Rarity.MYTHIC).size() + f.finds().size(), f.level() + ": stock and finds are all of it");
            assertFalse(FloorStock.stock(pool, f, Rarity.COMMON).isEmpty(), f.level() + " has Common stock");
            for (AxisEntry e : all) {
                String problem = AxisJson.problem(e);
                if (problem != null) problems.add(e.id() + ": " + problem);
                assertTrue(ids.add(e.axis() + ":" + e.id()), "twice: " + e.id());
                assertSame(f, FloorStock.ofOrigin(e.origin()));
            }
            assertSame(f, FloorStock.ofOrigin(f.levelOrigin()));
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void provenanceNames() {
        assertEquals("relicforge:floor/parkade", Provenance.floorOf("relicforge:parkade"));
        assertEquals("relicforge:floor/parkade", Provenance.floorOf("relicforge:floor/parkade"));
        assertEquals("relicforge:parkade", Provenance.levelOf("relicforge:floor/parkade"));
        assertEquals("relicforge:parkade", Provenance.levelOf("relicforge:parkade"));
        assertTrue(Provenance.isFloor("relicforge:floor/hotel"));
        assertFalse(Provenance.isFloor(Provenance.LOBBY));
    }

    @Test
    void floorStockNeverRollsOnOrdinaryRelics() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 800; seed++) {
                RelicGenome g = gen.generate(r, seed * 7919 + r.ordinal(), Set.of("fire", "water"));
                assertTrue(Provenance.originsOf(g, pool).isEmpty(), g.toString());
            }
        }
    }

    @Test
    void generateWithPlacesExactlyThatOneEntry() {
        for (FloorStock.Floor f : FloorStock.all()) {
            for (AxisEntry e : FloorStock.entries(pool, f)) {
                Rarity r = e.minRarity().atLeast(Rarity.UNCOMMON) ? e.minRarity() : Rarity.UNCOMMON;
                int placed = 0;
                for (long seed = 0; seed < 12; seed++) {
                    RelicGenome g = gen.generateWith(r, seed, f.affinity(), e);
                    assertEquals(g, gen.generateWith(r, seed, f.affinity(), e), "deterministic");
                    Set<String> origins = Provenance.originsOf(g, pool);
                    assertTrue(origins.isEmpty() || origins.equals(Set.of(f.origin())), origins.toString());
                    if (carries(g, e)) {
                        placed++;
                        assertEquals(1, floorEntries(g), "never two floor entries (90A): " + g);
                    }
                }
                assertTrue(placed >= 10, e.axis() + " " + e.id() + " placed " + placed + "/12");
            }
        }
    }

    @Test
    void facsimilesCanCarryTheStockButNotTheFinds() {
        for (FloorStock.Floor f : FloorStock.all()) {
            for (AxisEntry e : FloorStock.stock(pool, f, Rarity.MYTHIC)) {
                Rarity r = e.minRarity().atLeast(Rarity.UNCOMMON) ? e.minRarity() : Rarity.UNCOMMON;
                int usable = 0;
                for (long seed = 0; seed < 12; seed++) {
                    RelicGenome g = gen.generateWith(r, seed, f.affinity(), e);
                    if (carries(g, e) && !BearerRules.forPlayers(g, pool, true) && BearerRules.rolesSuitMob(g, pool)) usable++;
                }
                assertTrue(usable > 0, "no Facsimile could carry " + e.axis() + " " + e.id());
            }
            for (AxisEntry e : FloorStock.finds(pool, f)) {
                if (e.axis() != AxisType.PAYLOAD) continue;
                for (long seed = 0; seed < 6; seed++) {
                    RelicGenome g = gen.generateWith(Rarity.UNCOMMON, seed, f.affinity(), e);
                    if (carries(g, e)) assertTrue(BearerRules.forPlayers(g, pool, true), "a find a mob could carry: " + e.id());
                }
            }
        }
    }

    @Test
    void aDepartmentHeadMayRollItsFloorsStock() {
        int withStock = 0;
        for (long seed = 0; seed < 400; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.LOBBY);
            if (Provenance.originsOf(g, pool).contains(Provenance.floorOf(Provenance.LOBBY))) withStock++;
        }
        assertTrue(withStock > 0, "94A: a boss relic may roll floor stock too");
    }

    @Test
    void pickingStockFollowsWeight() {
        FloorStock.Floor f = FloorStock.PARKADE;
        SeededRandom rng = new SeededRandom(5);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) seen.add(FloorStock.pick(FloorStock.stock(pool, f, Rarity.MYTHIC), rng).id());
        assertEquals(FloorStock.stock(pool, f, Rarity.MYTHIC).size(), seen.size(), "every piece of stock turns up");
        for (String find : f.finds()) assertFalse(seen.contains(find));
    }

    private int floorEntries(RelicGenome g) {
        int n = 0;
        n += count(AxisType.DELIVERY, List.of(g.delivery()));
        n += count(AxisType.FORM, List.of(g.form()));
        n += count(AxisType.TRIGGER, List.of(g.trigger()));
        n += count(AxisType.BOON, List.of(g.boon()));
        n += count(AxisType.PAYLOAD, g.payloads());
        n += count(AxisType.MOTIF, g.motifs());
        n += count(AxisType.MODIFIER, g.modifiers());
        return n;
    }

    private int count(AxisType axis, List<String> ids) {
        int n = 0;
        for (String id : ids) {
            if (id != null && pool.get(axis, id).filter(AxisEntry::hasOrigin).isPresent()) n++;
        }
        return n;
    }

    private static boolean carries(RelicGenome g, AxisEntry e) {
        return switch (e.axis()) {
            case DELIVERY -> g.delivery().equals(e.id());
            case FORM -> g.form().equals(e.id());
            case TRIGGER -> g.trigger().equals(e.id());
            case BOON -> g.boon().equals(e.id());
            case PAYLOAD -> g.payloads().contains(e.id());
            case MOTIF -> g.motifs().contains(e.id());
            case MODIFIER -> g.modifiers().contains(e.id());
            default -> false;
        };
    }
}
