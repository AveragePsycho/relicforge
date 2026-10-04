package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Every Facsimile part, by slot, read from the same datapack files as the relic axes: the ones
 * under {@code relicforge/facsimile/<slot>/<id>.json}. Ids are the file name (or "namespace:name"
 * outside relicforge); a later pack overrides by path; {@code "disabled": true} removes a part.
 * Parts roll in id order, so the same seed builds the same body from the same pool.
 */
public final class BodyPool {
    public static final String FOLDER = "facsimile/";

    private final Map<BodyPart.Slot, List<BodyPart>> bySlot = new EnumMap<>(BodyPart.Slot.class);
    private final Map<String, BodyPart> byKey = new LinkedHashMap<>();

    public record Result(BodyPool pool, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        List<String> errors = new ArrayList<>();
        Map<String, BodyPart> parts = new TreeMap<>();
        for (PoolLoader.RawFile f : files) {
            String path = f.path();
            if (!path.startsWith(FOLDER) || !path.endsWith(".json")) continue;
            String rest = path.substring(FOLDER.length(), path.length() - 5);
            int slash = rest.indexOf('/');
            if (slash < 0) continue;
            BodyPart.Slot slot = BodyPart.Slot.byId(rest.substring(0, slash));
            if (slot == null) {
                errors.add(f.namespace() + ":" + path + ": unknown slot");
                continue;
            }
            String name = rest.substring(slash + 1);
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            String key = slot.id() + "/" + id;
            try {
                Map<String, Object> json = Json.parseObject(f.text());
                if (Boolean.TRUE.equals(json.get("disabled"))) {
                    parts.remove(key);
                    continue;
                }
                parts.put(key, BodyJson.read(slot, id, json));
            } catch (RuntimeException | StackOverflowError e) {
                errors.add(f.namespace() + ":" + path + ": " + e.getMessage());
            }
        }
        BodyPool pool = new BodyPool();
        parts.values().forEach(pool::add);
        return new Result(pool, errors);
    }

    public void add(BodyPart p) {
        bySlot.computeIfAbsent(p.slot(), k -> new ArrayList<>()).add(p);
        byKey.put(p.slot().id() + "/" + p.id(), p);
    }

    public List<BodyPart> parts(BodyPart.Slot slot) {
        return bySlot.getOrDefault(slot, List.of());
    }

    public Optional<BodyPart> get(BodyPart.Slot slot, String id) {
        return Optional.ofNullable(byKey.get(slot.id() + "/" + id));
    }

    /** Enough to build a body: at least one plan, torso, head, skin, gait and quirk. */
    public boolean complete() {
        for (BodyPart.Slot s : List.of(BodyPart.Slot.PLAN, BodyPart.Slot.TORSO, BodyPart.Slot.HEAD, BodyPart.Slot.SKIN,
                BodyPart.Slot.GAIT, BodyPart.Slot.QUIRK)) {
            if (parts(s).isEmpty()) return false;
        }
        return true;
    }

    public int size() {
        return byKey.size();
    }
}
