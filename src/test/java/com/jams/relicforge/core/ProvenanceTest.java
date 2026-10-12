package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.rank.Twins;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf279: relic provenance. Entries with an origin (the Lobby's five) roll only where that origin is asked for or inherited. */
class ProvenanceTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    private static final List<String> LOBBY = List.of("noclip", "lights_out", "damp", "housekeeping", "rearranged");
    private static final Set<String> LOBBY_ORIGINS = Set.of(Provenance.LOBBY, Provenance.floorOf(Provenance.LOBBY));

    @Test
    void theLobbysFiveCarryItsOriginAndAreValid() {
        int n = 0;
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : pool.entries(axis)) {
                // rf281 floor stock (FloorStockTest) and rf282 boss levels (their own tests) are checked elsewhere.
                if (!e.hasOrigin() || !e.origin().equals(Provenance.LOBBY)) continue;
                n++;
                assertTrue(LOBBY.contains(e.id()), e.id());
                assertEquals(Rarity.UNCOMMON, e.minRarity(), e.id());
                assertFalse(e.words().isEmpty(), e.id() + " needs words");
                assertNull(AxisJson.problem(e), e.id());
            }
        }
        assertEquals(LOBBY.size(), n);
    }

    @Test
    void originEntriesNeverRollOnOrdinaryRelics() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 2000; seed++) {
                RelicGenome g = gen.generate(r, seed * 104729 + r.ordinal(), Set.of());
                assertTrue(Provenance.originsOf(g, pool).isEmpty(), "an origin entry on an ordinary relic: " + g);
            }
        }
    }

    @Test
    void anOriginsRelicAlwaysCarriesOneOfItsEntries() {
        int[] seen = new int[LOBBY.size()];
        for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of(), Provenance.LOBBY);
                // rf281 (94A): the Lobby's floor stock may join its own entries.
                Set<String> origins = Provenance.originsOf(g, pool);
                assertTrue(origins.contains(Provenance.LOBBY), "no lobby entry: " + g);
                assertTrue(LOBBY_ORIGINS.containsAll(origins), "another origin: " + g);
                assertEquals(g, gen.generate(r, seed, Set.of(), Provenance.LOBBY), "deterministic");
                for (int i = 0; i < LOBBY.size(); i++) {
                    String id = LOBBY.get(i);
                    if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
                }
            }
        }
        for (int i = 0; i < LOBBY.size(); i++) assertTrue(seen[i] > 0, LOBBY.get(i) + " never came up");
    }

    @Test
    void noOriginIsTheOrdinaryRollUnchanged() {
        // The same draws as a pool without the origin entries at all: their weight is 0, so they drop out of every pick.
        AxisPool without = new AxisPool();
        for (AxisType axis : AxisType.values()) for (AxisEntry e : pool.entries(axis)) if (!e.hasOrigin()) without.add(e);
        RelicGenerator plain = new RelicGenerator(without);
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 300; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                assertEquals(plain.generate(r, seed, Set.of()), g);
                assertEquals(g, gen.generate(r, seed, Set.of(), ""));
            }
        }
    }

    @Test
    void forgingRollsAnOriginOnlyIfAnInputCarriesIt() {
        Fusion fusion = new Fusion(pool);
        for (long seed = 0; seed < 400; seed++) {
            RelicGenome a = gen.generate(Rarity.RARE, seed, Set.of()), b = gen.generate(Rarity.RARE, seed + 5000, Set.of());
            RelicGenome fused = fusion.fuse(List.of(a, b), seed);
            assertTrue(Provenance.originsOf(fused, pool).isEmpty(), "forged an origin from nothing: " + fused);
        }
        int carried = 0;
        for (long seed = 0; seed < 200; seed++) {
            RelicGenome a = gen.generate(Rarity.RARE, seed, Set.of(), Provenance.LOBBY), b = gen.generate(Rarity.RARE, seed + 5000, Set.of());
            if (!Provenance.originsOf(fusion.fuse(List.of(a, b), seed), pool).isEmpty()) carried++;
        }
        assertTrue(carried > 50, "a lobby input should often hand its entries on: " + carried);
    }

    @Test
    void shardsNeverRollAnOrigin() {
        for (long s = 0; s < 300; s++) {
            List<RelicGenerator.Shard> shards = new java.util.ArrayList<>();
            for (int i = 0; i < RelicGenerator.SHARDS_PER_RELIC; i++) shards.add(new RelicGenerator.Shard(s * 31 + i, Rarity.RARE, Set.of("blink")));
            assertTrue(Provenance.originsOf(gen.fromShards(shards), pool).isEmpty());
        }
    }

    @Test
    void twinsShareTheirRelicsProvenance() {
        for (long seed = 0; seed < 60; seed++) {
            RelicGenome lobby = gen.generate(Rarity.FABLED, seed, Set.of(), Provenance.LOBBY);
            Set<String> twin = Provenance.originsOf(Twins.twinOf(lobby, gen), pool);
            assertTrue(twin.contains(Provenance.LOBBY) && LOBBY_ORIGINS.containsAll(twin), twin.toString());
            RelicGenome plain = gen.generate(Rarity.FABLED, seed, Set.of());
            assertTrue(Provenance.originsOf(Twins.twinOf(plain, gen), pool).isEmpty());
        }
    }

    @Test
    void bearersNeverCarryAnOriginUnlessAllowed() {
        RelicGenome g = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("lights_out"), List.of(), List.of(), List.of("fire"),
                List.of(), List.of(), "Test Bolt");
        assertTrue(BearerRules.forPlayers(g, pool));
        assertFalse(BearerRules.forPlayers(g, pool, true), "a Department Head may carry its own");
        RelicGenome plain = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire"),
                List.of(), List.of(), "Test Bolt");
        assertFalse(BearerRules.forPlayers(plain, pool));
    }

    @Test
    void originRoundTripsAndIsChecked() {
        for (String id : LOBBY) {
            AxisEntry e = pool.get(AxisType.PAYLOAD, id).or(() -> pool.get(AxisType.MOTIF, id)).or(() -> pool.get(AxisType.DELIVERY, id)).orElseThrow();
            AxisEntry back = AxisJson.read(e.axis(), id, Json.parseObject(Json.write(AxisJson.write(e, 0))));
            assertEquals(Provenance.LOBBY, back.origin(), id);
        }
        AxisEntry bolt = pool.require(AxisType.DELIVERY, "bolt");
        assertFalse(AxisJson.write(bolt, 0).containsKey("origin"));
        assertNotNull(AxisJson.problem(bolt.withOrigin("Not An Id")));
        assertNotNull(AxisJson.problem(bolt.withOrigin("lobby")), "an origin is namespaced");
        assertNull(AxisJson.problem(bolt.withOrigin("mypack:floor_9")));
    }

    @Test
    void throughIsForBlinksOnly() {
        assertEquals(4, pool.require(AxisType.DELIVERY, "noclip").settings().num("through", 1, 0), 1e-9);
        AxisEntry fan = pool.require(AxisType.DELIVERY, "fan");
        assertNotNull(AxisJson.problem(fan.withSettings(com.jams.relicforge.core.cast.DeliverySpec.of("cone", "", "through", 2))));
        AxisEntry noclip = pool.require(AxisType.DELIVERY, "noclip");
        assertNotNull(AxisJson.problem(noclip.withSettings(com.jams.relicforge.core.cast.DeliverySpec.of("blink", "", "through", 20))));
    }
}
