package com.jams.relicforge.client.advancement;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.RelicForge;
import net.minecraft.advancements.Advancement;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What the binder knows about Relic Forge's advancements, from assets/relicforge/binder.json (written by
 * tools/gen_advancements.py): which root is which divider, and which pages stay redacted until earned.
 */
public final class BinderBook {
    /** The dividers in colour order (dividers.png columns, BinderArt.PAPERS). */
    public static final List<String> DIVIDERS = List.of("workshop", "relics", "cornerstones", "field", "personnel", "ledger", "beyond", "plenum", "interstice", "incidents");
    private static final ResourceLocation FILE = new ResourceLocation(RelicForge.MODID, "binder.json");

    private final Map<ResourceLocation, String> dividers;
    private final Set<ResourceLocation> redacted;

    private BinderBook(Map<ResourceLocation, String> dividers, Set<ResourceLocation> redacted) {
        this.dividers = dividers;
        this.redacted = redacted;
    }

    /** Read fresh each time the screen opens (it's small), so a resource reload picks up changes. */
    public static BinderBook load() {
        Map<ResourceLocation, String> dividers = new HashMap<>();
        Set<ResourceLocation> redacted = new HashSet<>();
        try {
            var res = Minecraft.getInstance().getResourceManager().getResource(FILE);
            if (res.isPresent()) {
                try (Reader r = res.get().openAsReader()) {
                    JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("dividers").entrySet())
                        dividers.put(new ResourceLocation(e.getKey()), e.getValue().getAsString());
                    for (JsonElement e : o.getAsJsonArray("redacted")) redacted.add(new ResourceLocation(e.getAsString()));
                }
            }
        } catch (Exception e) {
            RelicForge.LOGGER.warn("Couldn't read the advancement binder's {}: {}", FILE, e.toString());
        }
        return new BinderBook(dividers, redacted);
    }

    /** The divider a root advancement opens, if it's one of ours. */
    public Optional<String> divider(Advancement root) {
        return Optional.ofNullable(root == null ? null : dividers.get(root.getId()));
    }

    /** The divider any of our advancements is filed under (its root's). */
    public Optional<String> dividerOf(Advancement a) {
        while (a != null && a.getParent() != null) a = a.getParent();
        return divider(a);
    }

    public boolean redacted(Advancement a) {
        return redacted.contains(a.getId());
    }

    public static int index(String divider) {
        return Math.max(0, DIVIDERS.indexOf(divider));
    }
}
