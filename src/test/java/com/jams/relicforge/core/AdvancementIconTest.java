package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every advancement loads (P14a): vanilla drops one whose icon isn't a registered item ("Expected item to be an item,
 * was unknown string"), and with it every child. A model-override name such as {@code flask_splash} has a model file
 * but is no item, so an icon of ours must have both an item model and an item or block name. A model variant is the
 * real item plus the nbt its override reads (tools/gen_advancements.py).
 */
class AdvancementIconTest {
    static final Path ADV = Path.of("src/main/resources/data/relicforge/advancements");
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");

    @Test
    void everyIconIsAnItemAndEveryParentExists() throws IOException {
        String lang = Files.readString(ASSETS.resolve("lang/en_us.json"));
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(ADV)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject adv = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (adv.has("parent")) {
                    String parent = adv.get("parent").getAsString();
                    if (parent.startsWith("relicforge:") && !Files.exists(ADV.resolve(parent.substring(11) + ".json")))
                        bad.add(p + ": parent " + parent + " doesn't exist");
                }
                if (!adv.has("display")) continue;
                String icon = adv.getAsJsonObject("display").getAsJsonObject("icon").get("item").getAsString();
                if (!icon.startsWith("relicforge:")) continue;
                String id = icon.substring(11);
                boolean named = lang.contains("\"item.relicforge." + id + "\"") || lang.contains("\"block.relicforge." + id + "\"");
                if (!Files.exists(ASSETS.resolve("models/item/" + id + ".json")) || !named)
                    bad.add(p + ": icon " + icon + " is not an item");
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " advancements won't load:\n" + String.join("\n", bad));
    }
}
