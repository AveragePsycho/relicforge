package com.jams.relicforge.core.viewer;

import com.jams.relicforge.core.alchemy.ReagentBook;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The recipe viewer's rows (create-tier plan 02) come from the shipped data and name only real items. */
class ViewerRecipesTest {
    private static final Path DATA = Path.of("src/main/resources/data/relicforge/relicforge");

    static List<PoolLoader.RawFile> data(String dir) throws IOException {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(DATA.resolve(dir))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", DATA.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        return files;
    }

    static ProcessBook shipped() throws IOException {
        List<PoolLoader.RawFile> files = new ArrayList<>(data("process"));
        files.addAll(data("byproduct"));
        ProcessBook.Result r = ProcessBook.load(files);
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        return r.book();
    }

    /** The mod's own registered item and block ids, read from its registry sources (as RegistryIdsTest does). */
    static Set<String> ownIds() throws IOException {
        Pattern reg = Pattern.compile("\\.register\\(\\s*\"([a-z0-9_./-]+)\"");
        Set<String> ids = new HashSet<>();
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java/com/jams/relicforge/registry"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = reg.matcher(Files.readString(p));
                while (m.find()) ids.add("relicforge:" + m.group(1));
            }
        }
        return ids;
    }

    @Test
    void everyWorksOperationHasRows() throws IOException {
        ProcessBook book = shipped();
        for (String op : ProcessBook.OPERATIONS) {
            List<ViewerRecipes.WorksRecipe> rows = ViewerRecipes.works(book, op);
            assertFalse(rows.isEmpty(), op + " has no rows");
            for (ViewerRecipes.WorksRecipe r : rows) {
                assertEquals(op, r.op());
                assertFalse(r.inputs().isEmpty());
                assertFalse(r.outputs().isEmpty());
                assertTrue(r.outputs().size() <= ViewerRecipes.MAX_OUTPUTS);
            }
        }
        // Plain rows come before the module's Rich ones.
        List<ViewerRecipes.WorksRecipe> mill = ViewerRecipes.works(book, "mill");
        assertTrue(mill.stream().anyMatch(ViewerRecipes.WorksRecipe::rich));
        assertFalse(mill.get(0).rich());
    }

    @Test
    void everyIdIsReal() throws IOException {
        Set<String> own = ownIds();
        Pattern id = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");
        for (String op : ProcessBook.OPERATIONS) {
            for (ViewerRecipes.WorksRecipe r : ViewerRecipes.works(shipped(), op)) {
                List<String> ids = new ArrayList<>(r.inputs());
                r.outputs().forEach(o -> ids.add(o.item()));
                for (String s : ids) {
                    assertTrue(id.matcher(s).matches(), op + ": " + s + " is not an id");
                    if (s.startsWith("relicforge:")) assertTrue(own.contains(s), op + ": no item " + s);
                }
            }
        }
        for (String s : List.of(ViewerRecipes.GRIT, ViewerRecipes.DUST)) assertTrue(own.contains(s), "no item " + s);
    }

    @Test
    void oreRuleMatchesTheGame() {
        List<ViewerRecipes.WorksRecipe> rows = ViewerRecipes.oreCrush(List.of("minecraft:raw_iron", "minecraft:iron_ore"), "minecraft:iron_ingot");
        assertEquals(2, rows.size());
        ViewerRecipes.WorksRecipe plain = rows.get(0), rich = rows.get(1);
        assertFalse(plain.rich());
        assertTrue(rich.rich());
        // 1.5 grit: one sure, one at 50%, and the slots add up to the game's average.
        double sum = plain.outputs().stream().mapToDouble(o -> o.count() * o.chance()).sum();
        assertEquals(WorksRules.CRUSH_YIELD, sum, 1e-9);
        assertEquals(List.of("", "50%"), plain.outputs().stream().map(ViewerRecipes.Out::chanceLabel).toList());
        assertTrue(plain.outputs().stream().allMatch(o -> o.item().equals(ViewerRecipes.GRIT) && o.source().equals("minecraft:iron_ingot")));
        assertEquals(ViewerRecipes.DUST, rich.outputs().get(0).item());
    }

    @Test
    void chanceLabels() {
        assertEquals("", ViewerRecipes.chanceLabel(1));
        assertEquals("30%", ViewerRecipes.chanceLabel(0.3));
        assertEquals("5%", ViewerRecipes.chanceLabel(0.05));
        assertEquals("2.5%", ViewerRecipes.chanceLabel(0.025));
        assertEquals("<1%", ViewerRecipes.chanceLabel(0.004));
        assertEquals(List.of(new ViewerRecipes.Out("a:b", "", 2, 1)), ViewerRecipes.yieldSlots("a:b", "", 2));
    }

    @Test
    void cardFitsItsOutputs() {
        for (int n = 1; n <= ViewerRecipes.MAX_OUTPUTS; n++) {
            int w = ViewerCard.width(n);
            assertTrue(ViewerCard.outX(n - 1) + 16 + 6 <= w, "outputs overrun a card for " + n);
        }
        assertTrue(ViewerCard.GROOVE_X0 > ViewerCard.IN_X + 17 && ViewerCard.GROOVE_X1 + 5 < ViewerCard.OUT_X - 1);
        // The light runs, holds, then fades, and is back to dark when the loop starts again.
        double[] start = ViewerCard.light(0), end = ViewerCard.light(ViewerCard.LOOP - 1);
        assertTrue(start[0] < 0.1 && start[1] == 0);
        assertEquals(1, end[1], 1e-9);
    }

    static ArtifactPool pool() throws IOException {
        ArtifactPool.Result r = ArtifactPool.load(data("artifact"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        return r.pool();
    }

    static ReagentBook reagentBook() throws IOException {
        ReagentBook.Result r = ReagentBook.load(data("reagent"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        return r.book();
    }

    static final Set<String> HIDDEN = Set.of("relicforge:blight_ichor", "relicforge:blight_chitin", "relicforge:blight_comb",
            "relicforge:hegemon_kernel", "relicforge:lattice_ingot", "relicforge:regalia_annex", "relicforge:regalia_index");

    @Test
    void hiddenTagMatchesTheTest() throws IOException {
        String tag = Files.readString(Path.of("src/main/resources/data/relicforge/tags/items/viewer_hidden.json"));
        for (String s : HIDDEN) assertTrue(tag.contains("\"" + s + "\""), "tag lacks " + s);
        Set<String> own = ownIds();
        // Regalia are registered in a loop (one per Aspect), so they're checked against their materials instead.
        Set<String> repairs = new HashSet<>();
        pool().materials().forEach(m -> repairs.add(m.repair()));
        for (String s : HIDDEN) assertTrue(own.contains(s) || repairs.contains(s), "no item " + s);
    }

    @Test
    void oreChainRows() throws IOException {
        String iron = "minecraft:iron_ingot";
        List<ViewerRecipes.WorksRecipe> wash = ViewerRecipes.oreWash(iron);
        assertEquals(2, wash.size());
        assertEquals(List.of(ViewerRecipes.GRIT), wash.get(0).inputs());
        assertEquals(ViewerRecipes.SLURRY, wash.get(0).outputs().get(wash.get(0).outputs().size() - 1).item());
        assertTrue(wash.get(0).outputs().size() <= ViewerRecipes.MAX_OUTPUTS);
        assertTrue(wash.get(1).rich());
        ViewerRecipes.WorksRecipe mill = ViewerRecipes.oreMill(iron);
        assertEquals(List.of(ViewerRecipes.WASHED), mill.inputs());
        assertTrue(mill.outputs().stream().allMatch(o -> o.item().equals(ViewerRecipes.DUST)));
        ViewerRecipes.WorksRecipe sift = ViewerRecipes.oreSift(shipped(), iron);
        assertFalse(sift.outputs().isEmpty(), "iron slurry sifts to nothing");
        assertTrue(sift.outputs().size() <= ViewerRecipes.MAX_OUTPUTS);
    }

    @Test
    void meltsCoverTheMaterialsAndHideTheSecret() throws IOException {
        ArtifactPool pool = pool();
        List<ViewerRecipes.MeltRecipe> all = ViewerRecipes.melts(pool, Set.of()), shown = ViewerRecipes.melts(pool, HIDDEN);
        assertFalse(shown.isEmpty());
        assertTrue(shown.size() <= all.size());
        for (ViewerRecipes.MeltRecipe r : shown) {
            assertFalse(r.items().isEmpty());
            assertTrue(r.heat() >= 1 && r.heat() <= ViewerRecipes.MAX_HEAT, r.material() + " heat " + r.heat());
            for (String i : r.items()) assertFalse(HIDDEN.contains(i), "hidden item melts in view: " + i);
        }
        // A shard row per rank ends the list.
        assertTrue(shown.get(shown.size() - 1).material().startsWith(ViewerRecipes.ESSENCE));
        assertTrue(shown.stream().anyMatch(r -> r.items().contains("minecraft:iron_ingot")));
    }

    @Test
    void oresMeltAsTheirMetal() throws IOException {
        assertEquals("iron", ViewerRecipes.oreMetal("minecraft:raw_iron"));
        assertEquals("iron", ViewerRecipes.oreMetal("minecraft:deepslate_iron_ore"));
        assertEquals("gold", ViewerRecipes.oreMetal("minecraft:nether_gold_ore"));
        assertEquals(null, ViewerRecipes.oreMetal("minecraft:raw_iron_block"));
        assertEquals(null, ViewerRecipes.oreMetal("minecraft:iron_ingot"));
        ArtifactPool pool = pool();
        List<ViewerRecipes.MeltRecipe> rows = ViewerRecipes.withOres(ViewerRecipes.melts(pool, Set.of()), pool, List.of("minecraft:raw_iron"));
        assertTrue(rows.stream().anyMatch(r -> r.items().contains("minecraft:iron_ingot") && r.items().contains("minecraft:raw_iron")));
        assertTrue(rows.stream().filter(r -> r.items().contains("minecraft:raw_iron")).allMatch(r -> r.items().contains("minecraft:iron_ingot")));
    }

    @Test
    void alloysOpenOutTheirParts() throws IOException {
        List<ViewerRecipes.AlloyRecipe> alloys = ViewerRecipes.alloys(pool(), HIDDEN);
        assertFalse(alloys.isEmpty());
        for (ViewerRecipes.AlloyRecipe a : alloys) {
            assertFalse(a.parts().isEmpty());
            int w = ViewerCard.alloyWidth(a.parts().size());
            assertTrue(ViewerCard.alloyOutX(a.parts().size()) + 16 <= w - 6, a.id() + " overruns its card");
            for (ViewerRecipes.AlloyPart p : a.parts()) {
                assertFalse(p.items().isEmpty());
                assertTrue(p.min() <= p.max());
                for (String i : p.items()) assertFalse(HIDDEN.contains(i));
            }
        }
        assertEquals("30-50%", new ViewerRecipes.AlloyPart(List.of("a:b"), 0, 0.3, 0.5).share());
        assertEquals("25%", new ViewerRecipes.AlloyPart(List.of("a:b"), 0, 0.25, 0.25).share());
    }

    @Test
    void castsRunSmallestFirst() {
        List<ViewerRecipes.CastRecipe> casts = ViewerRecipes.casts();
        assertEquals(ViewerRecipes.CastShape.INGOT, casts.get(0).shape());
        assertEquals(ViewerRecipes.CastShape.BLOCK, casts.get(1).shape());
        for (int i = 3; i < casts.size(); i++) assertTrue(casts.get(i - 1).units() <= casts.get(i).units());
        assertTrue(casts.stream().allMatch(c -> c.units() > 0));
    }

    @Test
    void reagentsSkipBasesAndKeepFourAspects() throws IOException {
        ReagentBook book = reagentBook();
        List<ViewerRecipes.ReagentRecipe> rows = ViewerRecipes.reagents(book, HIDDEN);
        assertFalse(rows.isEmpty());
        for (ViewerRecipes.ReagentRecipe r : rows) {
            assertTrue(r.aspects().size() <= ViewerRecipes.MAX_ASPECTS);
            for (int i = 1; i < r.aspects().size(); i++) assertTrue(r.aspects().get(i - 1).value() >= r.aspects().get(i).value());
            for (ViewerRecipes.AspectLine l : r.aspects()) assertTrue(l.value() <= ViewerRecipes.FULL_ASPECT + 1e-9, r.id() + " " + l.aspect());
            assertTrue(r.toxicity() <= ViewerRecipes.MAX_TOXICITY, r.id() + " toxicity");
            assertFalse(HIDDEN.contains(r.item()));
        }
        assertTrue(book.all().stream().filter(com.jams.relicforge.core.alchemy.Reagent::isBase)
                .noneMatch(b -> rows.stream().anyMatch(r -> r.id().equals(b.id()))), "a base is shown");
    }
}
