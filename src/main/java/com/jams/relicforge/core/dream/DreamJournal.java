package com.jams.relicforge.core.dream;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Dreamwalker relic's dream trophies (cornerstone 25), kept on its stack: each kind of creature whose dream it won,
 * how often, and which were bosses, plus what the bearer means to take out of the next dream. Trophies change what can
 * be brought back: a kind's loyalty can only be taken once one of its dreams is won, each trophy of a kind makes its
 * fears weaker, and every kind kept makes what's taken out a little stronger. Immutable.
 *
 * @param trophies entity type id to dreams of that kind won
 * @param bosses   the kinds among them that were bosses' dreams
 * @param take     what the next dream is walked for ({@link #MEMORY}, {@link #WEAKNESS} or {@link #LOYALTY})
 */
public record DreamJournal(Map<String, Integer> trophies, Set<String> bosses, String take) {
    /** A memory (its loot), a weakness (it takes more harm for a while), or its loyalty (it serves, or is tamed). */
    public static final String MEMORY = "memory", WEAKNESS = "weakness", LOYALTY = "loyalty";
    public static final List<String> TAKES = List.of(MEMORY, WEAKNESS, LOYALTY);
    /** At most this many kinds are kept (the oldest one-offs go first). */
    public static final int MAX_KINDS = 64;

    public static final DreamJournal NEW = new DreamJournal(Map.of(), Set.of(), MEMORY);

    public DreamJournal {
        trophies = Map.copyOf(trophies);
        bosses = Set.copyOf(bosses);
        if (!TAKES.contains(take)) take = MEMORY;
    }

    public int of(String kind) {
        return trophies.getOrDefault(kind, 0);
    }

    public int kinds() {
        return trophies.size();
    }

    public int total() {
        return trophies.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Whether {@code take} can be had from a creature of {@code kind} (a boss never gives its loyalty). */
    public boolean canTake(String take, String kind, boolean boss) {
        if (!take.equals(LOYALTY)) return TAKES.contains(take);
        return !boss && of(kind) > 0;
    }

    /** What a dream of {@code kind} is walked for: the chosen take if it can be had, else its memory. */
    public String takeFor(String kind, boolean boss) {
        return canTake(take, kind, boss) ? take : MEMORY;
    }

    public DreamJournal withTake(String t) {
        return TAKES.contains(t) ? new DreamJournal(trophies, bosses, t) : this;
    }

    /** A dream of {@code kind} won. */
    public DreamJournal won(String kind, boolean boss) {
        Map<String, Integer> t = new LinkedHashMap<>(trophies);
        t.merge(kind, 1, Integer::sum);
        Set<String> b = new LinkedHashSet<>(bosses);
        if (boss) b.add(kind);
        while (t.size() > MAX_KINDS) {
            String drop = t.entrySet().stream().filter(e -> !b.contains(e.getKey())).min(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey).orElse(t.keySet().iterator().next());
            t.remove(drop);
            b.remove(drop);
        }
        return new DreamJournal(t, b, take);
    }

    /** The trophies, most dreams first (bosses first among equals), then by name. */
    public List<Map.Entry<String, Integer>> shelf() {
        List<Map.Entry<String, Integer>> out = new ArrayList<>(trophies.entrySet());
        out.sort((a, b) -> {
            int c = Integer.compare(b.getValue(), a.getValue());
            if (c != 0) return c;
            c = Boolean.compare(bosses.contains(b.getKey()), bosses.contains(a.getKey()));
            return c != 0 ? c : a.getKey().compareTo(b.getKey());
        });
        return out;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> t = new LinkedHashMap<>();
        trophies.forEach((k, v) -> t.put(k, (double) v));
        m.put("trophies", t);
        m.put("bosses", new ArrayList<>(bosses));
        m.put("take", take);
        return Json.write(m);
    }

    public static DreamJournal fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Map<String, Integer> t = new LinkedHashMap<>();
            if (m.get("trophies") instanceof Map<?, ?> tm) {
                for (Map.Entry<?, ?> e : tm.entrySet()) {
                    if (e.getValue() instanceof Number n && n.intValue() > 0) t.put(String.valueOf(e.getKey()), n.intValue());
                }
            }
            Set<String> b = new LinkedHashSet<>();
            if (m.get("bosses") instanceof List<?> l) for (Object o : l) if (t.containsKey(String.valueOf(o))) b.add(String.valueOf(o));
            return new DreamJournal(t, b, String.valueOf(m.getOrDefault("take", MEMORY)));
        } catch (RuntimeException e) {
            return NEW;
        }
    }
}
