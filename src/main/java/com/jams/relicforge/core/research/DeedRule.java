package com.jams.relicforge.core.research;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf401): an advancement the Ledger takes note of, from {@code relicforge/deed/<id>.json}: earning it is an
 * {@link Verb#ACHIEVE} deed (or the {@code verb} given), once per player, worth {@code base}, carrying {@code tags} for
 * themes to answer, and written up in the words of the lang key {@code words}.
 * <pre>
 * {"advancement": "minecraft:adventure/hero_of_the_village", "base": 90, "tags": ["raid", "illager"],
 *  "words": "research.relicforge.deed.hero_of_the_village"}
 * </pre>
 */
public record DeedRule(String id, String advancement, Verb verb, double base, Set<String> tags, String words) {
    public DeedRule {
        tags = Set.copyOf(tags);
    }

    public static final String FOLDER = "deed/";

    public record Result(Map<String, DeedRule> byAdvancement, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, DeedRule> out = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                out.values().removeIf(r -> r.id().equals(id));
                if (Boolean.TRUE.equals(m.get("disabled"))) continue;
                DeedRule r = read(id, m);
                out.put(r.advancement(), r);
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(out, errors);
    }

    static DeedRule read(String id, Map<String, Object> m) {
        String adv = m.get("advancement") instanceof String s ? s : "";
        if (adv.isEmpty()) throw new IllegalArgumentException("a deed needs an \"advancement\"");
        Verb verb = m.get("verb") instanceof String s ? Verb.byId(s) : Verb.ACHIEVE;
        if (verb == null) throw new IllegalArgumentException("unknown verb \"" + m.get("verb") + "\"");
        double base = m.get("base") instanceof Number n ? n.doubleValue() : 20;
        if (base <= 0) throw new IllegalArgumentException("base must be above 0");
        Set<String> tags = new LinkedHashSet<>();
        if (m.get("tags") instanceof List<?> l) for (Object o : l) if (o instanceof String s) tags.add(s);
        String words = m.get("words") instanceof String s ? s : "research.relicforge.deed." + id;
        return new DeedRule(id, adv, verb, base, tags, words);
    }
}
