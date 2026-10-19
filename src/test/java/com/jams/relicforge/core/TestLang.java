package com.jams.relicforge.core;

import com.jams.relicforge.core.explain.PowerExplainer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The shipped English lang file, read once for every test, and the checks tests run against it: a key exists, its
 * placeholders match the arguments it is given, and explainer lines read all the way down.
 */
public final class TestLang {
    public static final Path FILE = Path.of("src/main/resources/assets/relicforge/lang/en_us.json");
    /** Vanilla's own names come from the game's lang, not ours. */
    private static final List<String> VANILLA = List.of("effect.minecraft.", "entity.minecraft.", "block.minecraft.", "attribute.name.",
            "biome.minecraft.", "item.minecraft.", "enchantment.minecraft.");
    private static String raw;
    private static Map<String, String> map;

    private TestLang() {}

    /** The file as text. */
    public static synchronized String raw() {
        if (raw == null) {
            try {
                raw = Files.readString(FILE);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return raw;
    }

    /** Key to template. */
    public static synchronized Map<String, String> map() {
        if (map == null) {
            Map<String, String> out = new HashMap<>();
            Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(raw());
            while (m.find()) out.put(m.group(1), m.group(2));
            map = Map.copyOf(out);
        }
        return map;
    }

    public static boolean has(String key) {
        return map().containsKey(key);
    }

    /** Fails naming every key in the list that has no text. */
    public static void assertHas(Iterable<String> keys) {
        StringBuilder missing = new StringBuilder();
        for (String k : keys) if (!has(k)) missing.append(' ').append(k);
        assertEquals("", missing.toString(), "missing lang:");
    }

    public static void assertHas(String... keys) {
        assertHas(List.of(keys));
    }

    public static int placeholders(String template) {
        return template.replace("%%", "").split("%s", -1).length - 1;
    }

    /** The key has text taking exactly these arguments, and every key argument does too, all the way down. */
    public static void check(String key, List<Object> args) {
        for (String vanilla : VANILLA) if (key.startsWith(vanilla)) return;
        String template = map().get(key);
        assertNotNull(template, "missing lang " + key);
        assertEquals(args.size(), placeholders(template), key + " argument count");
        for (Object a : args) if (a instanceof PowerExplainer.Key k) check(k.key(), k.args());
    }

    /** Every line reads (see {@link #check}), and there is at least one. */
    public static void checkLines(List<PowerExplainer.Line> lines, String what) {
        assertFalse(lines.isEmpty(), what + ": nothing explained");
        for (PowerExplainer.Line l : lines) check(l.key(), l.args());
    }

    /** Every key and argument of the lines, space separated, for contains() checks. */
    public static String flat(List<PowerExplainer.Line> lines) {
        StringBuilder sb = new StringBuilder();
        for (PowerExplainer.Line l : lines) {
            sb.append(l.key()).append(' ');
            for (Object a : l.args()) flatArg(a, sb);
        }
        return sb.toString();
    }

    private static void flatArg(Object a, StringBuilder sb) {
        if (a instanceof PowerExplainer.Key k) {
            sb.append(k.key()).append(' ');
            for (Object x : k.args()) flatArg(x, sb);
        } else sb.append(a).append(' ');
    }
}
