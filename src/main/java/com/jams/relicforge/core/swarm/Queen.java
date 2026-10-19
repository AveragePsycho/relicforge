package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One queen of a swarm (the Swarm cornerstone, Fabled up): a name and her traits with their levels. The reigning queen's
 * traits shape the whole swarm. She is raised from what the swarm ate ({@link Colony#raise}) or bred from two others
 * ({@link #cross}).
 *
 * @param seed   where her name comes from, and the tie-breaks of any crossing she's part of
 * @param traits her traits, each 1 to {@link Trait#MAX_LEVEL}, in {@link Trait} order
 */
public record Queen(long seed, Map<Trait, Integer> traits) {
    public Queen {
        EnumMap<Trait, Integer> clean = new EnumMap<>(Trait.class);
        if (traits != null) traits.forEach((t, l) -> {
            if (t != null && l != null && l > 0) clean.put(t, Math.min(Trait.MAX_LEVEL, l));
        });
        traits = java.util.Collections.unmodifiableMap(clean);
    }

    public int level(Trait t) {
        return traits.getOrDefault(t, 0);
    }

    private static final List<String> HEAD = List.of("Vess", "Ombr", "Zil", "Kha", "Mer", "Ith", "Saar", "Bel", "Quor", "Nym", "Thes", "Aur");
    private static final List<String> TAIL = List.of("a", "ia", "elle", "ix", "ora", "ene", "ith", "ae", "yne", "ara");

    /** Her name, the same for the same seed. */
    public String name() {
        SeededRandom r = new SeededRandom(seed);
        return r.pick(HEAD) + r.fork("tail").pick(TAIL);
    }

    /**
     * A daughter of {@code a} and {@code b}: every trait either carries, a trait both carry one level above the higher
     * of theirs; then, past {@code limit} traits, the weakest go (ties broken by the seed).
     */
    public static Queen cross(Queen a, Queen b, int limit, long seed) {
        EnumMap<Trait, Integer> mix = new EnumMap<>(Trait.class);
        for (Trait t : Trait.values()) {
            int x = a.level(t), y = b.level(t);
            if (x > 0 && y > 0) mix.put(t, Math.min(Trait.MAX_LEVEL, Math.max(x, y) + 1));
            else if (x + y > 0) mix.put(t, Math.max(x, y));
        }
        SeededRandom rng = new SeededRandom(seed).fork("cross");
        while (mix.size() > Math.max(1, limit)) {
            int low = mix.values().stream().mapToInt(Integer::intValue).min().orElse(1);
            List<Trait> weakest = mix.entrySet().stream().filter(e -> e.getValue() == low).map(Map.Entry::getKey).toList();
            mix.remove(rng.pick(weakest));
        }
        return new Queen(seed, mix);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seed", Long.toString(seed));
        Map<String, Object> t = new LinkedHashMap<>();
        traits.forEach((k, v) -> t.put(k.id(), v.doubleValue()));
        m.put("traits", t);
        return m;
    }

    public static Queen fromMap(Map<?, ?> m) {
        long seed;
        try {
            seed = Long.parseLong(String.valueOf(m.get("seed")));
        } catch (NumberFormatException e) {
            seed = 0;
        }
        EnumMap<Trait, Integer> traits = new EnumMap<>(Trait.class);
        if (m.get("traits") instanceof Map<?, ?> t) t.forEach((k, v) -> {
            Trait trait = Trait.byId(String.valueOf(k));
            if (trait != null && v instanceof Number n) traits.put(trait, n.intValue());
        });
        return new Queen(seed, traits);
    }
}
