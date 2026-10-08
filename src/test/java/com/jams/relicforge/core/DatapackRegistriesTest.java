package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Catches the datapack registry mistakes that only show up as a crash in RegistryDataLoader when a
 * world is created: a dimension naming a chunk generator, dimension type or biome that doesn't exist,
 * a dimension type with a bad height, a damage type missing a field.
 */
class DatapackRegistriesTest {
    private static final Path DATA = Path.of("src/main/resources/data/relicforge");
    private static final Set<String> VANILLA_GENERATORS = Set.of("minecraft:noise", "minecraft:flat", "minecraft:debug");
    private static final Set<String> VANILLA_DIMENSION_TYPES =
            Set.of("minecraft:overworld", "minecraft:overworld_caves", "minecraft:the_nether", "minecraft:the_end");

    @Test
    void dimensionsReferToThingsThatExist() throws IOException {
        Set<String> generators = registeredGenerators();
        List<String> problems = new ArrayList<>();
        for (Path file : jsons("dimension")) {
            String json = Files.readString(file);
            String name = file.getFileName().toString();
            String type = first(json, "^\\s*\\{\\s*\"type\"\\s*:\\s*\"([^\"]+)\"");
            if (type == null || !(VANILLA_DIMENSION_TYPES.contains(type) || exists("dimension_type", type)))
                problems.add(name + ": dimension type " + type + " has no dimension_type json");
            String generator = first(json, "\"generator\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"([^\"]+)\"");
            if (generator == null || !(VANILLA_GENERATORS.contains(generator) || generators.contains(generator)))
                problems.add(name + ": chunk generator " + generator + " is not registered (have " + generators + ")");
            Matcher biome = Pattern.compile("\"biome\"\\s*:\\s*\"(relicforge:[^\"]+)\"").matcher(json);
            while (biome.find())
                if (!exists("worldgen/biome", biome.group(1))) problems.add(name + ": biome " + biome.group(1) + " has no json");
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void dimensionTypeHeightsAreLegal() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : jsons("dimension_type")) {
            String json = Files.readString(file);
            String name = file.getFileName().toString();
            int height = number(json, "height"), minY = number(json, "min_y"), logical = number(json, "logical_height");
            if (height < 16 || height % 16 != 0 || minY % 16 != 0 || minY + height > 2032 || minY < -2032)
                problems.add(name + ": height " + height + " / min_y " + minY + " must be multiples of 16 within +-2032");
            if (logical > height) problems.add(name + ": logical_height " + logical + " is above height " + height);
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void damageTypesHaveTheirFields() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : jsons("damage_type")) {
            String json = Files.readString(file);
            for (String field : new String[] {"message_id", "exhaustion", "scaling"})
                if (!json.contains("\"" + field + "\"")) problems.add(file.getFileName() + ": missing " + field);
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** Ids registered on ModDimensions.CHUNK_GENERATORS anywhere in the mod's source. */
    private static Set<String> registeredGenerators() throws IOException {
        Set<String> ids = new TreeSet<>();
        Pattern register = Pattern.compile("CHUNK_GENERATORS\\.register\\(\\s*\"([a-z0-9_/.-]+)\"");
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = register.matcher(Files.readString(file));
                while (m.find()) ids.add("relicforge:" + m.group(1));
            }
        }
        return ids;
    }

    private static List<Path> jsons(String folder) throws IOException {
        try (Stream<Path> files = Files.list(DATA.resolve(folder))) {
            return files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
    }

    private static boolean exists(String folder, String id) {
        return id.startsWith("relicforge:") && Files.exists(DATA.resolve(folder).resolve(id.substring(11) + ".json"));
    }

    private static String first(String json, String regex) {
        Matcher m = Pattern.compile(regex).matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static int number(String json, String field) {
        String v = first(json, "\"" + field + "\"\\s*:\\s*(-?\\d+)");
        return v == null ? Integer.MIN_VALUE : Integer.parseInt(v);
    }
}
