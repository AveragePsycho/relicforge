package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiFunction;

/**
 * Every artifact base, material, affix and set, read from the same datapack files as the relic
 * axes: {@code relicforge/artifact/<base|material|affix|set|sigil|alloy>/<id>.json}. Ids are the file name
 * (or "namespace:name" outside relicforge); a later pack overrides by path; {@code "disabled": true}
 * removes an entry. Entries roll in id order, so the same seed makes the same piece from the same pool.
 */
public final class ArtifactPool {
    public static final String FOLDER = "artifact/";

    private final Map<String, ArtifactBase> bases;
    private final Map<String, ArtifactMaterial> materials;
    private final Map<String, ArtifactAffix> affixes;
    private final Map<String, ArtifactSet> sets;
    private final Map<String, SigilDef> sigils;
    private final Map<String, ArtifactAlloy> alloys;

    public ArtifactPool(Map<String, ArtifactBase> bases, Map<String, ArtifactMaterial> materials,
                        Map<String, ArtifactAffix> affixes, Map<String, ArtifactSet> sets) {
        this(bases, materials, affixes, sets, Map.of());
    }

    public ArtifactPool(Map<String, ArtifactBase> bases, Map<String, ArtifactMaterial> materials,
                        Map<String, ArtifactAffix> affixes, Map<String, ArtifactSet> sets, Map<String, SigilDef> sigils) {
        this(bases, materials, affixes, sets, sigils, Map.of());
    }

    public ArtifactPool(Map<String, ArtifactBase> bases, Map<String, ArtifactMaterial> materials, Map<String, ArtifactAffix> affixes,
                        Map<String, ArtifactSet> sets, Map<String, SigilDef> sigils, Map<String, ArtifactAlloy> alloys) {
        this.alloys = java.util.Collections.unmodifiableMap(new TreeMap<>(alloys));
        this.bases = java.util.Collections.unmodifiableMap(new TreeMap<>(bases));
        this.materials = java.util.Collections.unmodifiableMap(new TreeMap<>(materials));
        this.affixes = java.util.Collections.unmodifiableMap(new TreeMap<>(affixes));
        this.sets = java.util.Collections.unmodifiableMap(new TreeMap<>(sets));
        this.sigils = java.util.Collections.unmodifiableMap(new TreeMap<>(sigils));
    }

    public static final ArtifactPool EMPTY = new ArtifactPool(Map.of(), Map.of(), Map.of(), Map.of());

    public record Result(ArtifactPool pool, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        List<String> errors = new ArrayList<>();
        Map<String, ArtifactBase> bases = new TreeMap<>();
        Map<String, ArtifactMaterial> materials = new TreeMap<>();
        Map<String, ArtifactAffix> affixes = new TreeMap<>();
        Map<String, ArtifactSet> sets = new TreeMap<>();
        Map<String, SigilDef> sigils = new TreeMap<>();
        Map<String, ArtifactAlloy> alloys = new TreeMap<>();
        for (PoolLoader.RawFile f : files) {
            String path = f.path();
            if (!path.startsWith(FOLDER) || !path.endsWith(".json")) continue;
            String rest = path.substring(FOLDER.length(), path.length() - 5);
            int slash = rest.indexOf('/');
            if (slash < 0) continue;
            String folder = rest.substring(0, slash);
            String name = rest.substring(slash + 1);
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> json = Json.parseObject(f.text());
                boolean off = Boolean.TRUE.equals(json.get("disabled"));
                switch (folder) {
                    case "base" -> put(bases, id, json, off, ArtifactJson::base);
                    case "material" -> put(materials, id, json, off, ArtifactJson::material);
                    case "affix" -> put(affixes, id, json, off, ArtifactJson::affix);
                    case "set" -> put(sets, id, json, off, ArtifactJson::set);
                    case "sigil" -> put(sigils, id, json, off, ArtifactJson::sigil);
                    case "alloy" -> put(alloys, id, json, off, ArtifactJson::alloy);
                    default -> errors.add(f.namespace() + ":" + path + ": unknown artifact folder " + folder);
                }
            } catch (RuntimeException | StackOverflowError e) {
                errors.add(f.namespace() + ":" + path + ": " + e.getMessage());
            }
        }
        return new Result(new ArtifactPool(bases, materials, affixes, sets, sigils, alloys), errors);
    }

    private static <T> void put(Map<String, T> into, String id, Map<String, Object> json, boolean off,
                                BiFunction<String, Map<String, Object>, T> read) {
        if (off) into.remove(id);
        else into.put(id, read.apply(id, json));
    }

    /** The files that reproduce this pool exactly (used to ship the defaults). */
    public Map<String, String> export() {
        Map<String, String> out = new LinkedHashMap<>();
        bases.forEach((id, b) -> out.put(FOLDER + "base/" + id + ".json", Json.write(ArtifactJson.write(b))));
        materials.forEach((id, m) -> out.put(FOLDER + "material/" + id + ".json", Json.write(ArtifactJson.write(m))));
        affixes.forEach((id, a) -> out.put(FOLDER + "affix/" + id + ".json", Json.write(ArtifactJson.write(a))));
        sets.forEach((id, s) -> out.put(FOLDER + "set/" + id + ".json", Json.write(ArtifactJson.write(s))));
        sigils.forEach((id, s) -> out.put(FOLDER + "sigil/" + id + ".json", Json.write(ArtifactJson.write(s))));
        alloys.forEach((id, a) -> out.put(FOLDER + "alloy/" + id + ".json", Json.write(ArtifactJson.write(a))));
        return out;
    }

    public List<ArtifactBase> bases() {
        return List.copyOf(bases.values());
    }

    public List<ArtifactMaterial> materials() {
        return List.copyOf(materials.values());
    }

    public List<ArtifactAffix> affixes() {
        return List.copyOf(affixes.values());
    }

    public List<ArtifactSet> sets() {
        return List.copyOf(sets.values());
    }

    /** Sigil stones' sigils (rf270), in id order. */
    public List<SigilDef> sigils() {
        return List.copyOf(sigils.values());
    }

    /** Named alloys (rf489), in id order. */
    public List<ArtifactAlloy> alloys() {
        return List.copyOf(alloys.values());
    }

    public Optional<ArtifactAlloy> alloy(String id) {
        return id == null || id.isEmpty() ? Optional.empty() : Optional.ofNullable(alloys.get(id));
    }

    /** The materials by id. */
    public Map<String, ArtifactMaterial> materialMap() {
        return materials;
    }

    public Optional<SigilDef> sigil(String id) {
        return Optional.ofNullable(sigils.get(id));
    }

    public Optional<ArtifactBase> base(String id) {
        return Optional.ofNullable(bases.get(id));
    }

    public Optional<ArtifactMaterial> material(String id) {
        return Optional.ofNullable(materials.get(id));
    }

    public Optional<ArtifactAffix> affix(String id) {
        return Optional.ofNullable(affixes.get(id));
    }

    public Optional<ArtifactSet> set(String id) {
        return Optional.ofNullable(sets.get(id));
    }

    public List<ArtifactBase> bases(ArtifactKind kind) {
        return bases.values().stream().filter(b -> b.kind() == kind).toList();
    }

    public boolean isEmpty() {
        return bases.isEmpty() || materials.isEmpty();
    }

    public int size() {
        return bases.size() + materials.size() + affixes.size() + sets.size() + sigils.size() + alloys.size();
    }
}
