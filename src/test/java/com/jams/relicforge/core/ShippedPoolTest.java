package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.jams.relicforge.core.RulesFixture.raw;
import static org.junit.jupiter.api.Assertions.*;

/** Checks over everything the mod ships, so a new entry is covered without a test naming it. */
class ShippedPoolTest {
    private static final AxisPool POOL = DefaultAxisPool.create();
    /** Ordinary relics rolled at each rank before the stragglers get help. */
    private static final int ROLLS = 2000;
    /** Seeds tried at each rank on each carrier for an entry that never came up. */
    private static final int CARRIER_SEEDS = 20;

    /** Every entry is written to its file, loads back without a complaint (AxisJson.problem and the pool checks) and writes the same. */
    @Test
    void theRelicPoolExportsAndLoadsBackIdentically() {
        Map<String, String> files = PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies());
        PoolLoader.Result r = PoolLoader.load(raw(files));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals(files, PoolLoader.export(r.pool(), r.synergies()));
        assertEquals(POOL.size(), r.pool().size());
    }

    /**
     * rf494: every effect written to a file keeps its own type. A damage effect's damage type ("shock", "steam") once
     * overwrote it, so the copper property loaded back as an effect nobody knew; it's written "damage_type" now.
     */
    @Test
    void everyWrittenEffectKeepsAKnownType() {
        Map<String, String> files = new java.util.LinkedHashMap<>(PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies()));
        files.putAll(DefaultArtifactPool.create().export());
        List<String> bad = new ArrayList<>();
        files.forEach((path, text) -> walk(path, com.google.gson.JsonParser.parseString(text), false, bad));
        assertEquals(List.of(), bad);
    }

    private static void walk(String path, com.google.gson.JsonElement e, boolean effectList, List<String> bad) {
        if (e.isJsonArray()) {
            for (com.google.gson.JsonElement x : e.getAsJsonArray()) {
                if (effectList && x.isJsonObject() && x.getAsJsonObject().has("type")) {
                    String type = x.getAsJsonObject().get("type").getAsString();
                    if (!com.jams.relicforge.core.compose.Primitives.known(type)) bad.add(path + ": " + type);
                }
                walk(path, x, false, bad);
            }
        } else if (e.isJsonObject()) {
            for (Map.Entry<String, com.google.gson.JsonElement> m : e.getAsJsonObject().entrySet()) {
                boolean list = m.getKey().equals("do") || m.getKey().equals("effects");
                walk(path, m.getValue(), list, bad);
            }
        }
    }

    /** The artifact pool too (bases, materials, affixes, sets and sigils), and it rolls the same pieces. */
    @Test
    void theArtifactPoolExportsAndLoadsBackIdentically() {
        ArtifactPool pool = DefaultArtifactPool.create();
        Map<String, String> files = pool.export();
        assertTrue(files.keySet().stream().anyMatch(p -> p.startsWith("artifact/sigil/")));
        ArtifactPool.Result r = ArtifactPool.load(raw(files));
        assertEquals(List.of(), r.errors());
        assertEquals(files, r.pool().export());
        assertEquals(pool.size(), r.pool().size());
        assertEquals(pool.sigils().size(), r.pool().sigils().size());
        ArtifactGenerator a = new ArtifactGenerator(pool), b = new ArtifactGenerator(r.pool());
        for (long seed = 0; seed < 200; seed++) {
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE);
            assertEquals(a.generate(seed, req), b.generate(seed, req));
        }
    }

    /**
     * Every ordinary entry with a weight rolls onto some relic, and nothing rolls below its rank. Payoffs come from their
     * motif and resources are never rolled. An entry that needs a tag only a few entries give (a shield's guard, a minimap's
     * map) and didn't come up is tried on relics built around each entry that gives it.
     */
    @Test
    void everyEntryWithAWeightRollsAndNeverBelowItsRank() {
        RelicGenerator gen = new RelicGenerator(POOL);
        Map<AxisType, Set<String>> seen = new EnumMap<>(AxisType.class);
        for (AxisType axis : AxisType.values()) seen.put(axis, new HashSet<>());
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < ROLLS; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                for (AxisType axis : AxisType.values()) {
                    for (String id : on(g, axis)) {
                        seen.get(axis).add(id);
                        AxisEntry e = POOL.require(axis, id);
                        assertTrue(r.atLeast(e.minRarity()), id + " rolled at " + r);
                    }
                }
                if (!g.activeMotifs().isEmpty()) {
                    EffectProfile fx = EffectProfile.of(g, POOL);
                    if (fx.hasPayoff()) seen.get(AxisType.PAYOFF).add(fx.payoff());
                }
            }
        }
        List<String> never = new ArrayList<>();
        for (AxisType axis : AxisType.values()) {
            if (axis == AxisType.RESOURCE) continue;
            for (AxisEntry e : POOL.entries(axis)) {
                if (e.weight() <= 0 || e.hasOrigin() || seen.get(axis).contains(e.id()) || rollsOnACarrier(gen, e)) continue;
                never.add(axis.id() + "/" + e.id());
            }
        }
        assertEquals(List.of(), never, "never rolled");
    }

    private static boolean rollsOnACarrier(RelicGenerator gen, AxisEntry e) {
        if (e.requiresAny().isEmpty()) return false;
        Rarity[] ranks = Rarity.values();
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry carrier : POOL.entries(axis)) {
                if (carrier.weight() <= 0 || carrier.hasOrigin() || java.util.Collections.disjoint(carrier.provides(), e.requiresAny())) continue;
                for (int i = ranks.length - 1; i >= 0; i--) {
                    Rarity r = ranks[i];
                    if (!r.atLeast(e.minRarity()) || !r.atLeast(carrier.minRarity())) break;
                    for (long seed = 0; seed < CARRIER_SEEDS; seed++) {
                        if (on(gen.generateWith(r, seed, Set.of(e.id()), carrier), e.axis()).contains(e.id())) return true;
                    }
                }
            }
        }
        return false;
    }

    /** The ids a relic carries on one axis (none for the axes it doesn't roll). */
    private static List<String> on(RelicGenome g, AxisType axis) {
        List<String> ids = switch (axis) {
            case DELIVERY -> List.of(g.delivery());
            case FORM -> List.of(g.form());
            case PAYLOAD -> g.payloads();
            case MOTIF -> g.motifs();
            case MODIFIER -> g.modifiers();
            case ELEMENT -> g.elements();
            case ROLE -> g.roles();
            case TRIGGER -> List.of(g.trigger());
            case BOON -> List.of(g.boon());
            default -> List.of();
        };
        return ids.stream().filter(id -> !id.isEmpty()).toList();
    }
}
