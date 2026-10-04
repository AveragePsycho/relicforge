package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rite kinds from datapacks ({@code relicforge/rite/<id>.json}, see {@link ComposedRiteKind}), and
 * the ones the mod ships that way ({@link #shipped}). Pure, like the axis loader: the Minecraft side
 * hands over the files and installs the result with {@link Rites#installData}.
 */
public final class RiteData {
    private RiteData() {}

    public static final String FOLDER = "rite/";

    public record Result(List<ComposedRiteKind> kinds, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, ComposedRiteKind> byId = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> j = Json.parseObject(f.text());
                if (Boolean.TRUE.equals(j.get("disabled"))) {
                    byId.remove(id);
                    continue;
                }
                byId.put(id, ComposedRiteKind.read(id, j));
            } catch (RuntimeException | StackOverflowError e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(List.copyOf(byId.values()), errors);
    }

    /**
     * The composed rites the mod ships as data (worked examples for pack authors, and real content):
     * the Sundering Rift (spatial), the Grave Bloom (necrotic) and the Frozen Moment (ice, psychic; rf63).
     */
    public static List<ComposedRiteKind> shipped() {
        List<ComposedRiteKind> out = new ArrayList<>();
        out.add(new ComposedRiteKind("sundering_rift", Rarity.RARE, 0.25, ordered("element:spatial", 3, "element:void", 1),
                List.of(Rite.KILL, Rite.MARKED),
                ordered("radius", List.of(3.0, 5.0), "seconds", ordered("base", 1.5, "per_tier", 0.5, "spread", 0.25)),
                Map.of("*", List.of(EffectSpec.of("gravity_well", "radius", "$radius", "seconds", "$seconds", "strength", 1.0, "target", "point"))),
                List.of("the Sundering Rift", "the Torn Seam"),
                Map.of("*", List.of("What it kills tears open a rift that drags in everything within $radius blocks for $seconds s.")),
                ordered("radius", 1.25, "seconds", 1.5), Rites.ALONE_CHANCE));
        out.add(new ComposedRiteKind("grave_bloom", Rarity.RARE, 0.25, ordered("element:necrotic", 3, "element:corrosive", 1),
                List.of(Rite.KILL, Rite.MARKED),
                ordered("radius", List.of(3.0, 4.0), "share", ordered("base", 0.3, "per_tier", 0.1, "spread", 0.05), "seconds", 6.0),
                Map.of("*", List.of(EffectSpec.of("area", "radius", "$radius", "effects", List.of(
                        EffectSpec.of("damage", "share", "$share"),
                        EffectSpec.of("mob_effect", "effect", "minecraft:wither", "seconds", "$seconds", "amplifier", 0.0))))),
                List.of("the Grave Bloom", "the Corpse Flower"),
                Map.of("*", List.of("What it kills bursts into grave-rot: everything within $radius blocks takes $share of a hit and withers for $seconds s.")),
                ordered("radius", 1.25, "share", 1.5), Rites.ALONE_CHANCE));
        // rf63: a hit rite with per-trigger lines, an example of both for pack authors.
        out.add(new ComposedRiteKind("frozen_moment", Rarity.RARE, 0.25, ordered("element:ice", 2, "element:psychic", 2),
                List.of(Rite.HIT, Rite.KILL),
                ordered("radius", List.of(3.0, 4.0), "seconds", ordered("base", 1.5, "per_tier", 0.5, "spread", 0.25),
                        "chance", ordered("base", 0.06, "per_tier", 0.02, "spread", 0.0), "cooldown", 8.0),
                Map.of("*", List.of(EffectSpec.of("area", "radius", "$radius", "effects", List.of(
                        EffectSpec.of("time_slow", "seconds", "$seconds"))))),
                List.of("the Frozen Moment", "the Held Breath", "the Stopped Clock"),
                ordered(Rite.HIT, List.of("A hit has a $chance chance to stop time around it: everything within $radius blocks "
                                + "is slowed nearly to a halt for $seconds s."),
                        Rite.KILL, List.of("What it kills stops time around it: everything within $radius blocks is slowed nearly to a "
                                + "halt for $seconds s.")),
                ordered("radius", 1.25, "seconds", 1.5, "chance", 1.5), Rites.ALONE_CHANCE));
        return out;
    }

    /** A map that keeps the order it was written in (Map.of's order changes from run to run). */
    @SuppressWarnings("unchecked")
    static <V> Map<String, V> ordered(Object... keyValues) {
        Map<String, V> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], (V) keyValues[i + 1]);
        return m;
    }

    /** The shipped rites as datapack files ({@code rite/<id>.json}). */
    public static Map<String, String> export(List<ComposedRiteKind> kinds) {
        Map<String, String> out = new LinkedHashMap<>();
        for (ComposedRiteKind k : kinds) out.put(FOLDER + k.id() + ".json", Json.write(k.write()));
        return out;
    }
}
