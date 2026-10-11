package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.data.KnownIds;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.role.DataBoons;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf246: datapack entries that used to load and then do nothing (or make a relic free) are refused at load. */
class LoadValidationTest {
    private static List<PoolLoader.RawFile> base() {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies())
                .forEach((path, text) -> out.add(new PoolLoader.RawFile("relicforge", path, text)));
        return out;
    }

    /** Loads the defaults plus {@code path -> json} in the "pack" namespace; returns the errors naming the pack's files. */
    private static List<String> load(KnownIds ids, Map<String, String> pack, AxisPool[] poolOut) {
        List<PoolLoader.RawFile> files = base();
        pack.forEach((path, text) -> files.add(new PoolLoader.RawFile("pack", path, text)));
        PoolLoader.Result r = PoolLoader.load(files, ids);
        if (poolOut != null) poolOut[0] = r.pool();
        return r.errors();
    }

    private static String only(KnownIds ids, String path, String json) {
        AxisPool[] pool = new AxisPool[1];
        List<String> errors = load(ids, Map.of(path, json), pool);
        String folder = path.substring(0, path.indexOf('/'));
        String id = "pack:" + path.substring(path.indexOf('/') + 1, path.length() - 5);
        AxisType axis = com.jams.relicforge.core.data.AxisJson.axisOfFolder(folder);
        if (errors.isEmpty()) {
            assertTrue(pool[0].get(axis, id).isPresent());
            return null;
        }
        assertEquals(1, errors.size(), errors.toString());
        assertTrue(pool[0].get(axis, id).isEmpty(), "a refused entry isn't in the pool");
        return errors.get(0);
    }

    private static String only(String path, String json) {
        return only(KnownIds.ANY, path, json);
    }

    @Test
    void theShippedDataStillLoadsClean() {
        assertEquals(List.of(), load(KnownIds.ANY, Map.of(), null));
    }

    @Test
    void resourcesMustExistAndSpendsMustFit() {
        assertNull(only("payload/fury.json", "{\"effects\": [{\"type\": \"spend\", \"resource\": \"rage\", \"amount\": 40}, {\"type\": \"damage\", \"share\": 1}]}"));
        String typo = only("payload/fury.json", "{\"effects\": [{\"type\": \"spend\", \"resource\": \"rgae\", \"amount\": 40}, {\"type\": \"damage\", \"share\": 1}]}");
        assertNotNull(typo);
        assertTrue(typo.contains("rgae"), typo);
        // Gains and conditions name resources too.
        assertNotNull(only("motif/hoard.json", "{\"rules\": [{\"when\": \"kill\", \"do\": [{\"type\": \"gain\", \"resource\": \"sould\", \"amount\": 1}]}]}"));
        assertNotNull(only("motif/hoard.json", "{\"rules\": [{\"when\": \"cast\", \"if\": {\"resource_above\": {\"rag\": 5}}, \"do\": [{\"type\": \"refund\", \"share\": 0.5}]}]}"));
        // Charges hold 3: a spend of 5 could never be paid.
        String tooMuch = only("payload/volley.json", "{\"effects\": [{\"type\": \"spend\", \"resource\": \"charges\", \"amount\": 5}, {\"type\": \"damage\", \"share\": 1}]}");
        assertNotNull(tooMuch);
        assertTrue(tooMuch.contains("never be paid"), tooMuch);
        String grows = only("payload/volley.json", "{\"effects\": [{\"type\": \"spend\", \"resource\": \"charges\", \"amount\": {\"base\": 1, \"per_tier\": 1}}, {\"type\": \"damage\", \"share\": 1}]}");
        assertNotNull(grows);
        assertTrue(grows.contains("tier 4"), grows);
        // A resource added by the same pack counts.
        Map<String, String> pack = new LinkedHashMap<>();
        pack.put("resource/focus.json", "{\"resource\": {\"max\": 10}}");
        pack.put("payload/focused.json", "{\"effects\": [{\"type\": \"spend\", \"resource\": \"pack:focus\", \"amount\": 10}, {\"type\": \"damage\", \"share\": 1}]}");
        assertEquals(List.of(), load(KnownIds.ANY, pack, null));
    }

    @Test
    void aTriggersIfCountsAsUsingTheResource() {
        AxisPool[] pool = new AxisPool[1];
        assertEquals(List.of(), load(KnownIds.ANY, Map.of("trigger/seething.json",
                "{\"settings\": {\"on\": \"struck\", \"if\": {\"resource_above\": {\"rage\": 50}}}}"), pool));
        AxisEntry t = pool[0].require(AxisType.TRIGGER, "pack:seething");
        assertTrue(ResourceRules.named(t).contains("rage"));
        assertNotNull(only("trigger/seething.json", "{\"settings\": {\"on\": \"struck\", \"if\": {\"resource_below\": {\"rgae\": 50}}}}"));
    }

    @Test
    void shotNumbersMustBeNumbers() {
        assertNull(only("modifier/piercing2.json", "{\"projectile\": {\"pierce\": 2}}"));
        assertNotNull(only("modifier/piercing2.json", "{\"projectile\": {\"pierce\": \"2\"}}"));
        assertNotNull(only("modifier/piercing2.json", "{\"projectile\": {\"returns\": \"yes\"}}"));
        assertNotNull(only("modifier/piercing2.json", "{\"projectile\": {\"pierce\": {\"base\": 1, \"per_tier\": 1}}}"));
        assertNotNull(only("modifier/piercing2.json", "{\"projectile\": {\"add\": {\"pierce\": \"1\"}}}"));
        assertNotNull(only("modifier/piercing2.json", "{\"projectile\": {\"per_tier\": 1}}"));
    }

    @Test
    void idsMustBeInTheGame() {
        // The game here has every id but these misspellings.
        List<String> missing = List.of("minecraft:sharpnes", "minecraft:diamnod", "minecraft:dimond", "minecraft:wolff", "minecraft:chets",
                "minecraft:emerld");
        KnownIds game = (kind, id) -> !missing.contains(id);
        assertNull(only(game, "payload/edge.json", "{\"effects\": [{\"type\": \"enchant\", \"enchantment\": \"sharpness\", \"seconds\": 10, \"target\": \"self\"}]}"));
        assertNotNull(only(game, "payload/edge.json", "{\"effects\": [{\"type\": \"enchant\", \"enchantment\": \"sharpnes\", \"seconds\": 10, \"target\": \"self\"}]}"));
        assertNotNull(only(game, "payload/gift.json", "{\"effects\": [{\"type\": \"give\", \"item\": \"diamnod\", \"target\": \"self\"}]}"));
        assertNull(only(game, "payload/alchemy2.json", "{\"effects\": [{\"type\": \"transmute\", \"into\": {\"#minecraft:coals\": \"diamond\", \"stone\": \"coal\"}, \"radius\": 3}]}"));
        assertNotNull(only(game, "payload/alchemy2.json", "{\"effects\": [{\"type\": \"transmute\", \"into\": {\"coal\": \"dimond\"}, \"radius\": 3}]}"));
        assertNotNull(only(game, "payload/wolfskin.json", "{\"effects\": [{\"type\": \"shape\", \"entity\": \"wolff\", \"seconds\": 10, \"target\": \"self\"}]}"));
        assertNotNull(only(game, "payload/seek.json", "{\"effects\": [{\"type\": \"reveal\", \"what\": \"blocks\", \"blocks\": [\"chets\"], \"radius\": 8, \"seconds\": 5}]}"));
        // Ids inside a rule's effects are checked too.
        assertNotNull(only(game, "motif/windfall.json", "{\"rules\": [{\"when\": \"kill\", \"do\": [{\"type\": \"give\", \"item\": \"emerld\", \"target\": \"self\"}]}]}"));
    }

    @Test
    void deliverySettingsMustFitTheDelivery() {
        assertNotNull(only("delivery/flicker.json", "{\"provides\": [\"area\"], \"settings\": {\"shape\": \"area\", \"cooldown\": 0}}"));
        assertNull(only("delivery/flicker.json", "{\"provides\": [\"area\"], \"settings\": {\"shape\": \"area\", \"cooldown\": 0.25}}"));
        assertNotNull(only("delivery/stream.json", "{\"provides\": [\"beam\"], \"settings\": {\"shape\": \"beam\"}}"));
        assertNull(only("delivery/stream.json", "{\"provides\": [\"channel\"], \"settings\": {\"shape\": \"beam\"}}"));
        String martial = com.jams.relicforge.core.martial.MartialArt.values()[0].id;
        AxisPool[] pool = new AxisPool[1];
        List<PoolLoader.RawFile> files = base();
        files.add(new PoolLoader.RawFile("relicforge", "delivery/" + martial + ".json", "{\"settings\": {\"range\": 30}}"));
        PoolLoader.Result r = PoolLoader.load(files);
        assertEquals(1, r.errors().size(), r.errors().toString());
        assertTrue(r.errors().get(0).contains("martial"), r.errors().toString());
    }

    @Test
    void aBuiltInFormCantBeMadeLikeAnother() {
        List<PoolLoader.RawFile> files = base();
        files.add(new PoolLoader.RawFile("relicforge", "form/dagger.json",
                "{\"requires_any\": [\"wielded\"], \"settings\": {\"like\": \"katana\"}}"));
        PoolLoader.Result r = PoolLoader.load(files);
        assertEquals(1, r.errors().size(), r.errors().toString());
        assertTrue(r.errors().get(0).contains("built-in form"), r.errors().toString());
    }

    @Test
    void boonsMustDoSomethingAndNeverGrowIntoImmunity() {
        String block = "\"boon\": {\"group\": \"stance\", \"cost\": 0.2, \"base\": 1, \"per_tier\": 0.25, \"cap\": 2}";
        assertNotNull(only("boon/idle.json", "{\"provides\": [\"boon\"], " + block + "}"));
        assertNull(only("boon/ward.json", "{\"provides\": [\"boon\"], \"effects\": [{\"type\": \"resist\", \"damage\": [\"any\"], "
                + "\"share\": 0.4, \"scales\": [\"share\"], \"target\": \"self\"}], " + block + "}"));
        String immune = only("boon/ward.json", "{\"provides\": [\"boon\"], \"effects\": [{\"type\": \"resist\", \"damage\": [\"any\"], "
                + "\"share\": 0.5, \"scales\": [\"share\"], \"target\": \"self\"}], " + block + "}");
        assertNotNull(immune);
        assertTrue(immune.contains("immunity"), immune);
        // A growing share is checked where it ends up.
        assertNotNull(only("boon/ward.json", "{\"provides\": [\"boon\"], \"effects\": [{\"type\": \"resist\", \"damage\": [\"any\"], "
                + "\"share\": {\"base\": 0.2, \"per_tier\": 0.1}, \"scales\": [\"share\"], \"target\": \"self\"}], " + block + "}"));
        // Scaling a growing number keeps both: magnitude times what it grows to.
        assertNull(only("boon/stout.json", "{\"provides\": [\"boon\"], \"effects\": [{\"type\": \"attribute\", \"attribute\": \"minecraft:generic.armor\", "
                + "\"amount\": {\"base\": 2, \"per_tier\": 1}, \"scales\": [\"amount\"], \"target\": \"self\"}], " + block + "}"));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("attribute", "minecraft:generic.armor");
        p.put("amount", Map.of("base", 2.0, "per_tier", 1.0));
        p.put("scales", List.of("amount"));
        EffectSpec grown = DataBoons.scaled(new EffectSpec("attribute", p), 1.5);
        var top = new com.jams.relicforge.core.compose.Scaling.Scale(4, 1);
        assertEquals(1.5 * (2 + 4), com.jams.relicforge.core.compose.Scaling.resolve(grown, top).num("amount", 0), 1e-9);
    }
}
