package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No two DeferredRegisters in the mod register the same id into the same registry. Forge doesn't refuse a second
 * relicforge:x at registration; it keeps the later one as an "override" with no owner and the game dies on load in
 * ForgeRegistry.sync ("One of more entry values did not copy to the correct id"). rf797's Vault lamp took the id
 * house_lamp, which the Research Floor's lab lamp already had (rf702).
 */
class RegistryIdsTest {
    private static final Path SRC = Path.of("src/main/java");
    private static final Pattern DECLARE = Pattern.compile(
            "(\\w+)\\s*=\\s*DeferredRegister\\.create(?:Items|Blocks)?\\(\\s*([\\w.]+)");
    private static final Pattern REGISTER = Pattern.compile("(?:\\b(\\w+)\\.)?(\\w+)\\.register\\(\\s*\"([a-z0-9_./-]+)\"\\s*,");

    @Test
    void noIdIsRegisteredTwice() throws IOException {
        Map<String, String> fields = new HashMap<>();   // Class.field -> registry
        Map<Path, String> sources = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(SRC)) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".java")).toList()) sources.put(p, Files.readString(p));
        }
        for (var e : sources.entrySet()) {
            String cls = className(e.getKey());
            String text = e.getValue();
            if (text.contains("DeferredRegister.createItems(")) fields.put(cls + ".ITEMS", "item");
            Matcher m = DECLARE.matcher(text);
            while (m.find()) fields.put(cls + "." + m.group(1), registry(m.group(2)));
        }
        Map<String, String> seen = new HashMap<>();
        List<String> problems = new ArrayList<>();
        for (var e : sources.entrySet()) {
            String cls = className(e.getKey());
            Matcher m = REGISTER.matcher(e.getValue());
            while (m.find()) {
                String owner = m.group(1) != null && fields.containsKey(m.group(1) + "." + m.group(2)) ? m.group(1) : cls;
                String registry = fields.get(owner + "." + m.group(2));
                if (registry == null) continue;
                String key = registry + " " + m.group(3);
                String where = e.getKey().getFileName().toString();
                String before = seen.putIfAbsent(key, where);
                if (before != null) problems.add(registry + " relicforge:" + m.group(3) + " in " + before + " and " + where);
            }
        }
        assertTrue(seen.size() > 100, "found only " + seen.size() + " registrations; is the scan still working?");
        assertTrue(problems.isEmpty(), "ids registered twice:\n" + String.join("\n", problems));
    }

    private static String className(Path p) {
        String n = p.getFileName().toString();
        return n.substring(0, n.length() - ".java".length());
    }

    /** ForgeRegistries.BLOCKS, Registries.BLOCK and BuiltInRegistries.BLOCK all name the same registry. */
    private static String registry(String expr) {
        String last = expr.substring(expr.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return last.endsWith("s") && !last.endsWith("ss") ? last.substring(0, last.length() - 1) : last;
    }
}
