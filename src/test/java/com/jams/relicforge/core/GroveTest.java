package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.grove.Crossing;
import com.jams.relicforge.core.grove.GrovePanel;
import com.jams.relicforge.core.grove.GroveSpec;
import com.jams.relicforge.core.grove.Seed;
import com.jams.relicforge.core.grove.SeedLibrary;
import com.jams.relicforge.core.grove.Species;
import com.jams.relicforge.core.grove.WildSeeds;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.GroveRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The Grove cornerstone: seeds, crossing, the library, wild seeds, growth, the rite's tiers, its cast bindings and its page. */
class GroveTest {
    private static final AxisPool POOL = DefaultAxisPool.create();

    private static RiteContext ctx(Rarity r, String delivery, List<String> components, String... elements) {
        return Rites.context(11, r, List.of("active"), List.of(elements), Signature.Side.BLESSING, delivery, components);
    }

    private static Rite compose(Rarity r, boolean alone, String delivery, List<String> components) {
        RiteContext c = ctx(r, delivery, components, "verdant");
        return new GroveRite().compose(alone ? c.alone() : c, new SeededRandom(5), 1.0);
    }

    @Test
    void seedsRoundTripAndStayInBounds() {
        Seed s = new Seed("spitter", "frost", 9, -3, 1.23, 4);
        assertEquals(Seed.MAX_VIGOUR, s.vigour());
        assertEquals(Seed.MIN_HASTE, s.haste());
        assertEquals(s.encode(), Seed.decode(s.encode()).encode());
        assertNull(Seed.decode("nonsense"));
        assertEquals("", new Seed("thorn", "thorn", 1, 1, 1, 0).graft(), "a plant isn't grafted with its own kind");
    }

    @Test
    void crossingGraftsTheSecondParentAndIsDeterministic() {
        Seed a = Seed.wild("thorn"), b = Seed.wild("spitter");
        Seed child = Crossing.cross(a, b, 0);
        assertEquals("thorn", child.species());
        assertEquals("spitter", child.graft());
        assertEquals(1, child.gen());
        assertEquals(child, Crossing.cross(a, b, 0));
        for (long salt = 0; salt < 50; salt++) {
            Seed c = Crossing.cross(a, b, salt);
            assertTrue(Math.abs(c.vigour() - 1) <= Crossing.DRIFT + 0.01 && Math.abs(c.haste() - 1) <= Crossing.DRIFT + 0.01);
        }
        // A kin cross sharpens: it keeps the first parent's graft.
        Seed kin = Crossing.cross(child, Seed.wild("thorn"), 3);
        assertEquals("spitter", kin.graft());
        assertEquals(2, kin.gen());
    }

    @Test
    void theLibraryKeepsItsSeedsAndCapacity() {
        SeedLibrary start = SeedLibrary.starting(42, true);
        assertEquals(2, start.seeds().size());
        assertEquals("thorn", start.seeds().get(0).species());
        assertNotEquals(start.seeds().get(0).species(), start.seeds().get(1).species());
        for (long seed = 0; seed < 40; seed++) {
            SeedLibrary s = SeedLibrary.starting(seed, false);
            assertNotEquals(s.seeds().get(0).species(), s.seeds().get(1).species());
            assertTrue(Species.GREEN.contains(Species.of(s.seeds().get(1).species())));
        }
        SeedLibrary lib = start.with(Seed.wild("cactus"), 3, false);
        assertEquals(3, lib.seeds().size());
        assertSame(lib, lib.with(Seed.wild("lamp"), 3, false), "full");
        assertSame(lib, lib.with(Seed.wild("cactus"), 9, false), "already kept");
        SeedLibrary crossed = lib.picking(2).crossing(2, 0, 6);
        assertEquals(4, crossed.seeds().size());
        assertEquals(3, crossed.selected(), "the child is picked");
        assertEquals(1, crossed.crosses());
        assertEquals("cactus", crossed.next().species());
        assertEquals("thorn", crossed.next().graft());
        assertEquals(crossed.encode(), SeedLibrary.decode(crossed.encode()).encode());
        SeedLibrary less = crossed.without(0);
        assertEquals(3, less.seeds().size());
        assertEquals(2, less.selected(), "the picked seed stays picked");
        assertEquals(SeedLibrary.EMPTY, SeedLibrary.decode("garbage"));
    }

    @Test
    void wildSeedsComeFromTheirPlaces() {
        assertEquals("cactus", WildSeeds.of("minecraft:overworld", "minecraft:desert"));
        assertEquals("frost", WildSeeds.of("minecraft:overworld", "minecraft:snowy_slopes"));
        assertEquals("frost", WildSeeds.of("minecraft:overworld", "minecraft:grove"));
        assertEquals("snare", WildSeeds.of("minecraft:overworld", "minecraft:bamboo_jungle"));
        assertEquals("bog", WildSeeds.of("minecraft:overworld", "minecraft:mangrove_swamp"));
        assertEquals("spore", WildSeeds.of("minecraft:overworld", "minecraft:dark_forest"));
        assertEquals("kelp", WildSeeds.of("minecraft:overworld", "minecraft:deep_ocean"));
        assertEquals("ward", WildSeeds.of("minecraft:overworld", "minecraft:birch_forest"));
        assertEquals("mend", WildSeeds.of("minecraft:overworld", "minecraft:plains"));
        assertEquals("spitter", WildSeeds.of("minecraft:overworld", "minecraft:savanna"));
        assertEquals("ember", WildSeeds.of("minecraft:the_nether", "minecraft:crimson_forest"));
        assertEquals("chorus", WildSeeds.of("minecraft:the_end", "minecraft:end_highlands"));
        assertEquals("lamp", WildSeeds.of("relicforge:backrooms", "relicforge:backrooms"));
        assertEquals("lamp", WildSeeds.of("relicforge:parkade", "relicforge:parkade"));
        assertEquals("kelp", WildSeeds.of("relicforge:abyss", "relicforge:abyss"));
        assertEquals("chitin", WildSeeds.of("relicforge:annex", "relicforge:annex"));
        for (Species s : Species.all()) assertTrue(Species.known(s.id()));
    }

    @Test
    void plantsGrowAndWorkByTheRules() {
        GroveSpec spec = new GroveSpec(4, 150, 1, 24, 6, false, false, 0);
        assertEquals(1.0, spec.growth(Seed.wild("thorn"), 1, 150 * 20), 1e-9, "untended, plain haste: grown in its time");
        assertEquals(0, GroveSpec.strength(GroveSpec.ACT_FROM - 0.01));
        assertEquals(0.5, GroveSpec.strength(GroveSpec.ACT_FROM), 1e-9);
        assertEquals(1, GroveSpec.strength(1));
        assertEquals(1, GroveSpec.tended(0, false, false), 1e-9);
        double most = GroveSpec.tended(99, true, true);
        assertEquals((1 + GroveSpec.PER_NEIGHBOUR * GroveSpec.MAX_NEIGHBOURS + GroveSpec.KEEPER_BONUS) * GroveSpec.TREE_GROWTH, most, 1e-9);
        assertTrue(spec.health(new Seed("thorn", "", 1.5, 1, 1, 0)) > spec.health(Seed.wild("thorn")));
    }

    @Test
    void tiersAndStandingAlone() {
        Rite rare = compose(Rarity.RARE, false, "sow", List.of("sow")), fabled = compose(Rarity.FABLED, false, "sow", List.of("sow")),
                mythic = compose(Rarity.MYTHIC, false, "sow", List.of("sow")), alone = compose(Rarity.RARE, true, "sow", List.of("sow"));
        assertEquals(Rite.CAST, rare.trigger());
        assertFalse(GroveSpec.of(rare).cross());
        assertTrue(GroveSpec.of(fabled).cross());
        assertFalse(GroveSpec.of(fabled).tree());
        assertTrue(GroveSpec.of(mythic).tree());
        assertTrue(GroveSpec.of(mythic).plants() > GroveSpec.of(rare).plants());
        assertEquals(GroveSpec.of(rare).plants() + 2, GroveSpec.of(alone).plants());
        assertEquals(GroveSpec.of(rare).library() + 2, GroveSpec.of(alone).library());
        assertTrue(GroveSpec.of(alone).grow() < GroveSpec.of(rare).grow());
        Rite bloom = compose(Rarity.RARE, false, "sow", List.of("sow", "fast_bloom"));
        assertTrue(GroveSpec.of(bloom).grow() < GroveSpec.of(rare).grow() * 0.6);
        // Off a relic that doesn't cast it: its kills or hits plant.
        Rite off = compose(Rarity.RARE, false, "bolt", List.of("bolt"));
        assertTrue(off.trigger().equals(Rite.KILL) || off.trigger().equals(Rite.HIT));
        assertTrue(off.cooldownSeconds() > 0);
    }

    @Test
    void theEntriesBindTheRite() {
        assertTrue(POOL.get(AxisType.DELIVERY, "sow").isPresent());
        assertTrue(POOL.get(AxisType.PAYLOAD, "seedling").isPresent());
        assertTrue(POOL.get(AxisType.MOTIF, "overgrowth").isPresent());
        assertTrue(POOL.get(AxisType.MODIFIER, "fast_bloom").isPresent());
        assertTrue(Rites.castBound("sow", GroveRite.ID));
        assertTrue(Rites.bindings().get("seedling").contains(GroveRite.ID));
        RiteContext sow = ctx(Rarity.RARE, "sow", List.of("sow"), "fire");
        assertEquals(GroveRite.ID, Rites.pick(sow, new SeededRandom(1)).id());
        assertNull(Rites.pick(ctx(Rarity.UNCOMMON, "sow", List.of("sow"), "fire"), new SeededRandom(1)), "Rare up only");
        assertTrue(new GroveRite().affinity(ctx(Rarity.RARE, "bolt", List.of("bolt"), "verdant")) >= Rites.FULL_AFFINITY);
    }

    @Test
    void castBindingsNeverFight() {
        CastBindings.Bindings b = CastBindings.assign(GroveRite.actions(true, true));
        assertEquals(GroveRite.PLANT, b.idFor(CastBindings.Input.CAST));
        assertEquals(GroveRite.UPROOT, b.idFor(CastBindings.Input.SNEAK_CAST));
        b = CastBindings.assign(GroveRite.actions(false, true));
        assertEquals(GroveRite.ROAD, b.idFor(CastBindings.Input.SNEAK_CAST));
        List<CastBindings.Action> withSecondary = new ArrayList<>(GroveRite.actions(false, false));
        withSecondary.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
        b = CastBindings.assign(withSecondary);
        assertEquals(CastBindings.SECONDARY, b.idFor(CastBindings.Input.SNEAK_CAST), "with nothing of its own, sneak-cast stays the secondary's");
        assertTrue(b.unbound().isEmpty());
    }

    private static Panel panel(Page page) {
        return new Panel("relic:1", Txt.lit("Grove"), 0x7FD36B, List.of(page));
    }

    private static List<Widget> active(Widget w) {
        List<Widget> out = new ArrayList<>();
        if (Widgets.ACTIVE.contains(w.kind())) out.add(w);
        for (Widget c : w.children()) out.addAll(active(c));
        return out;
    }

    @Test
    void thePageOffersOnlyWhatItCanDo() {
        SeedLibrary lib = SeedLibrary.starting(7, true).with(Seed.wild("cactus"), 10, false);
        List<GrovePanel.Plant> plants = List.of(new GrovePanel.Plant("thorn", "", 0.5, false, 4), new GrovePanel.Plant("mend", "spitter", -1, false, -1));
        GroveSpec rare = GroveSpec.of(compose(Rarity.RARE, false, "sow", List.of("sow")));
        Page p = GrovePanel.page(lib, rare, plants, GrovePanel.Tree.NONE, null, Map.of());
        Panel panel = panel(p);
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.CROSS, "").check(panel), "no crossing below Fabled");
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_RAISE, "").check(panel), "no tree below Mythic");
        assertNull(new PanelAction(GrovePanel.PAGE, GrovePanel.SEED, "2").check(panel));
        assertEquals(2, GrovePanel.apply(lib, rare, new PanelAction(GrovePanel.PAGE, GrovePanel.SEED, "2"), Map.of()).library().selected());
        assertNull(new PanelAction(GrovePanel.PAGE, GrovePanel.DISCARD, "").check(panel));
        assertEquals(2, GrovePanel.apply(lib, rare, new PanelAction(GrovePanel.PAGE, GrovePanel.DISCARD, ""), Map.of()).library().seeds().size());

        // One seed: nothing to throw out.
        SeedLibrary one = new SeedLibrary(List.of(Seed.wild("thorn")), 0, 0);
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.DISCARD, "").check(panel(GrovePanel.page(one, rare, List.of(),
                GrovePanel.Tree.NONE, null, Map.of()))));

        // Fabled crosses, and pays for it on the world side.
        GroveSpec fabled = GroveSpec.of(compose(Rarity.FABLED, false, "sow", List.of("sow")));
        Map<String, String> view = new HashMap<>(Map.of(GrovePanel.PARTNER, "2"));
        Panel fp = panel(GrovePanel.page(lib, fabled, plants, GrovePanel.Tree.NONE, null, view));
        assertNull(new PanelAction(GrovePanel.PAGE, GrovePanel.CROSS, "").check(fp));
        GrovePanel.Change c = GrovePanel.apply(lib, fabled, new PanelAction(GrovePanel.PAGE, GrovePanel.CROSS, ""), view);
        assertEquals(GrovePanel.CROSS, c.world());
        assertEquals("cactus", c.library().next().graft());
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.CROSS, "").check(panel(GrovePanel.page(lib, fabled, plants,
                GrovePanel.Tree.NONE, "panel.relicforge.grove.no_levels", view))), "no levels, no crossing");
        GroveSpec tight = new GroveSpec(4, 150, 1, 24, 3, true, false, 0);
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.CROSS, "").check(panel(GrovePanel.page(lib, tight, plants,
                GrovePanel.Tree.NONE, null, view))), "a full library can't take a child");

        // Mythic raises and fells its tree.
        GroveSpec mythic = GroveSpec.of(compose(Rarity.MYTHIC, false, "sow", List.of("sow")));
        Panel mp = panel(GrovePanel.page(lib, mythic, plants, GrovePanel.Tree.NONE, null, view));
        assertNull(new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_RAISE, "").check(mp));
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_FELL, "").check(mp));
        assertEquals(GrovePanel.TREE_RAISE, GrovePanel.apply(lib, mythic, new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_RAISE, ""), view).world());
        Panel standing = panel(GrovePanel.page(lib, mythic, plants, new GrovePanel.Tree(true, 1, 64, 2, "overworld", null), null, view));
        assertNull(new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_FELL, "").check(standing));
        assertNotNull(new PanelAction(GrovePanel.PAGE, GrovePanel.TREE_RAISE, "").check(standing));

        // Every widget the page offers can be used as it says, and does nothing it shouldn't.
        for (Widget w : active(mp.pages().get(0).body())) {
            String value = w.options().isEmpty() ? "" : String.valueOf(w.options().get(0).get("value"));
            if (!w.enabled()) continue;
            assertNull(new PanelAction(GrovePanel.PAGE, w.id(), value).check(mp), w.id());
            GrovePanel.Change ch = GrovePanel.apply(lib, mythic, new PanelAction(GrovePanel.PAGE, w.id(), value), view);
            assertTrue(ch.library().seeds().size() >= lib.seeds().size() - 1 && ch.library().seeds().size() <= lib.seeds().size() + 1, w.id());
        }
    }

    @Test
    void everyGroveTextHasItsWords() throws IOException {
        Map<String, String> lang;
        try (InputStream in = GroveTest.class.getResourceAsStream("/assets/relicforge/lang/en_us.json")) {
            assertNotNull(in);
            lang = new com.google.gson.Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8),
                    new com.google.gson.reflect.TypeToken<Map<String, String>>() {}.getType());
        }
        for (Species s : Species.all()) {
            assertTrue(lang.containsKey("grove.relicforge.species." + s.id()), s.id());
            assertTrue(lang.containsKey("grove.relicforge.does." + s.id()), s.id());
        }
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, "sow", List.of("sow"));
                for (var line : new GroveRite().explain(rite, "the Wild Grove", 6)) assertTrue(lang.containsKey(line.key()), line.key());
            }
        }
        SeedLibrary lib = SeedLibrary.starting(3, true).with(Crossing.cross(Seed.wild("thorn"), Seed.wild("lamp"), 0), 9, true);
        Page p = GrovePanel.page(lib, GroveSpec.of(compose(Rarity.MYTHIC, false, "sow", List.of("sow"))),
                List.of(new GrovePanel.Plant("thorn", "lamp", 1, false, 3), new GrovePanel.Plant("thorn", "", -1, false, -1)),
                new GrovePanel.Tree(false, 0, 0, 0, "", "panel.relicforge.grove.tree_on_foot"), "panel.relicforge.grove.no_levels", Map.of());
        for (String key : keys(p.body().toMap())) assertTrue(lang.containsKey(key), key);
    }

    private static List<String> keys(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) out.addAll(keys(v));
        } else if (o instanceof List<?> l) {
            for (Object v : l) out.addAll(keys(v));
        }
        return out;
    }
}
