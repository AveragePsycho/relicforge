package com.jams.relicforge.core.viewer;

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

    static ProcessBook shipped() throws IOException {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(DATA.resolve("process"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", DATA.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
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
}
