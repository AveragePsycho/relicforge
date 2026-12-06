package com.jams.relicforge.core.decor;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The decor palette (plan 05, tools/gen_decor.py): every decor block has its files and can be had in survival. Each has
 * a blockstate, an item model, a loot table, a lang name and a mining tag (or the wool tags), and a recipe path that
 * starts from plain vanilla blocks and Swatches. Every Swatch's level hands it out. No secret place has decor.
 */
class DecorTableTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path A = RES.resolve("assets/relicforge"), D = RES.resolve("data/relicforge");
    private static final Path MC_TAGS = RES.resolve("data/minecraft/tags/blocks");
    private static final Pattern RESULT = Pattern.compile("\"result\"\\s*:\\s*(?:\\{[^}]*\"item\"\\s*:\\s*)?\"relicforge:([a-z0-9_]+)\"");
    private static final Pattern INGREDIENT = Pattern.compile("\"item\"\\s*:\\s*\"relicforge:([a-z0-9_]+)\"");

    @Test
    void everyBlockHasItsFiles() throws IOException {
        String lang = Files.readString(A.resolve("lang/en_us.json"));
        String mined = Files.readString(MC_TAGS.resolve("mineable/pickaxe.json")) + Files.readString(MC_TAGS.resolve("mineable/axe.json"));
        String soft = Files.readString(MC_TAGS.resolve("wool.json")) + Files.readString(MC_TAGS.resolve("wool_carpets.json"));
        List<String> problems = new ArrayList<>();
        for (DecorPalette.Entry e : DecorPalette.BLOCKS) {
            String id = e.id();
            if (!id.startsWith("decor_")) problems.add(id + ": id doesn't start with decor_");
            for (Path p : List.of(A.resolve("blockstates/" + id + ".json"), A.resolve("models/item/" + id + ".json"),
                    D.resolve("loot_tables/blocks/" + id + ".json"))) {
                if (!Files.exists(p)) problems.add(id + ": no " + RES.relativize(p));
            }
            if (Files.exists(A.resolve("blockstates/" + id + ".json"))) {
                Matcher m = Pattern.compile("\"model\"\\s*:\\s*\"relicforge:([a-z0-9_/]+)\"").matcher(Files.readString(A.resolve("blockstates/" + id + ".json")));
                while (m.find()) if (!Files.exists(A.resolve("models/" + m.group(1) + ".json"))) problems.add(id + ": missing model " + m.group(1));
            }
            if (!lang.contains("\"block.relicforge." + id + "\"")) problems.add(id + ": no lang name");
            String quoted = "\"relicforge:" + id + "\"";
            boolean tagged = "wool".equals(e.tool()) ? soft.contains(quoted) : mined.contains(quoted);
            if (!tagged) problems.add(id + ": not in its mining tag (" + e.tool() + ")");
            if (e.kind() == DecorPalette.Kind.STAIRS || e.kind() == DecorPalette.Kind.SLAB || e.kind() == DecorPalette.Kind.WALL) {
                String t = switch (e.kind()) { case STAIRS -> "stairs"; case SLAB -> "slabs"; default -> "walls"; };
                if (!Files.readString(MC_TAGS.resolve(t + ".json")).contains(quoted)) problems.add(id + ": not in minecraft:" + t);
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyBlockCanBeMadeFromPlainBlocksAndSwatches() throws IOException {
        Map<String, List<Set<String>>> makes = new HashMap<>();   // decor id -> the mod items each recipe for it needs
        try (Stream<Path> walk = Files.walk(D.resolve("recipes"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                String text = Files.readString(p);
                Matcher r = RESULT.matcher(text);
                if (!r.find() || !r.group(1).startsWith("decor_")) continue;
                Set<String> needs = new HashSet<>();
                Matcher i = INGREDIENT.matcher(text.substring(0, r.start()));
                while (i.find()) needs.add(i.group(1));
                makes.computeIfAbsent(r.group(1), k -> new ArrayList<>()).add(needs);
            }
        }
        Set<String> have = new HashSet<>();
        for (DecorPalette.Swatch s : DecorPalette.SWATCHES) have.add(s.item());
        boolean grew = true;
        while (grew) {
            grew = false;
            for (var e : makes.entrySet()) {
                if (have.contains(e.getKey())) continue;
                if (e.getValue().stream().anyMatch(have::containsAll)) grew = have.add(e.getKey()) || grew;
            }
        }
        List<String> stuck = new ArrayList<>();
        for (DecorPalette.Entry e : DecorPalette.BLOCKS) if (!have.contains(e.id())) stuck.add(e.id());
        assertTrue(stuck.isEmpty(), "no recipe path from plain blocks and Swatches to: " + stuck);
    }

    @Test
    void swatchesComeFromTheirLevelAndSecretsHaveNone() {
        assertEquals(DecorPalette.SWATCHES.size(), DecorPalette.SWATCHES.stream().map(DecorPalette.Swatch::level).distinct().count());
        for (DecorPalette.Swatch s : DecorPalette.SWATCHES) {
            assertEquals(s.item(), DecorPalette.swatchFor(s.level()));
            assertTrue(Files.exists(A.resolve("models/item/" + s.item() + ".json")), s.item() + " has no item model");
        }
        for (String secret : List.of("research_floor", "off_plan", "annex", "archivist", "abyss")) assertNull(DecorPalette.swatchFor(secret));
        for (DecorPalette.Entry e : DecorPalette.BLOCKS) {
            boolean known = e.place().equals("workshop") || DecorPalette.SWATCHES.stream().anyMatch(sw -> sw.place().equals(e.place()));
            assertTrue(known, e.id() + " comes from " + e.place() + ", which has no Swatch");
            if (e.parent() != null) assertNotNull(DecorPalette.BLOCKS.stream().filter(b -> b.id().equals(e.parent())).findAny().orElse(null));
        }
        assertTrue(DecorPalette.LOST_PROPERTY_CHANCE > 0 && DecorPalette.LOST_PROPERTY_CHANCE < 0.2);
    }
}
