package com.jams.relicforge.core.emblem;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The purposes, from data packs, and which a relic serves (Emblems Q2: worked out from its parts, one or two each). Pure.
 * <pre>
 * relicforge/purpose/&lt;id&gt;.json   {"order": 1, "colour": "#C8463C", "tags": ["damage", "finisher"], "resonance": {"damage": 1}}
 * </pre>
 * A relic scores each purpose by the tags and ids of its parts: a payload or boon counts {@link #STRONG}, its delivery or
 * form {@link #WEAK}. It serves its best purpose, and its second too when that scores at least half as well. A relic that
 * scores nothing is unaligned and joins no emblem. {@code "disabled": true} removes a purpose.
 */
public final class PurposeTable {
    public static final String FOLDER = "purpose/";
    public static final int STRONG = 2, WEAK = 1;
    /** The most purposes one relic serves. */
    public static final int MOST = 2;

    private final Map<String, Purpose> purposes = new LinkedHashMap<>();

    public static final PurposeTable EMPTY = new PurposeTable();

    public Optional<Purpose> get(String id) {
        return Optional.ofNullable(purposes.get(id));
    }

    /** Every purpose, in order. */
    public List<Purpose> all() {
        List<Purpose> out = new ArrayList<>(purposes.values());
        out.sort(Comparator.comparingInt(Purpose::order).thenComparing(Purpose::id));
        return out;
    }

    public int size() {
        return purposes.size();
    }

    /** How well {@code g} serves each purpose (only those it scores on), best first. */
    public Map<String, Integer> scores(RelicGenome g, AxisPool pool) {
        List<Set<String>> strong = new ArrayList<>(), weak = new ArrayList<>();
        weak.add(tags(pool, AxisType.DELIVERY, g.delivery()));
        if (g.hasForm()) weak.add(tags(pool, AxisType.FORM, g.form()));
        for (String p : g.payloads()) strong.add(tags(pool, AxisType.PAYLOAD, p));
        if (!g.boon().isEmpty()) strong.add(tags(pool, AxisType.BOON, g.boon()));
        Map<String, Integer> score = new LinkedHashMap<>();
        for (Purpose p : all()) {
            int s = 0;
            for (Set<String> t : strong) if (hits(t, p.tags())) s += STRONG;
            for (Set<String> t : weak) if (hits(t, p.tags())) s += WEAK;
            if (s > 0) score.put(p.id(), s);
        }
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(score.entrySet());
        sorted.sort(Map.Entry.<String, Integer>comparingByValue().reversed()); // stable: ties keep purpose order
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : sorted) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** The purposes {@code g} serves, best first: at most {@link #MOST}, the second only if it scores half the first. */
    public List<String> purposesOf(RelicGenome g, AxisPool pool) {
        List<String> out = new ArrayList<>();
        int best = 0;
        for (Map.Entry<String, Integer> e : scores(g, pool).entrySet()) {
            if (out.isEmpty()) best = e.getValue();
            else if (e.getValue() * 2 < best) break;
            out.add(e.getKey());
            if (out.size() == MOST) break;
        }
        return List.copyOf(out);
    }

    public boolean serves(RelicGenome g, String purpose, AxisPool pool) {
        return purposesOf(g, pool).contains(purpose);
    }

    /** The profile changes resonance {@code r} (0.03 is +3%) makes for {@code purpose}, on relics in {@code scope}. */
    public List<ProfileModifier> resonance(String purpose, double r, com.jams.relicforge.core.compose.Scope scope) {
        Purpose p = purposes.get(purpose);
        if (p == null || r <= 0) return List.of();
        List<ProfileModifier> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : p.resonance().entrySet()) {
            out.add(ProfileModifier.multiply(e.getKey(), Math.max(0.05, 1 + e.getValue() * r), scope));
        }
        return out;
    }

    private static Set<String> tags(AxisPool pool, AxisType axis, String id) {
        Set<String> t = new LinkedHashSet<>();
        if (id == null || id.isEmpty()) return t;
        t.add(id);
        pool.get(axis, id).ifPresent(e -> t.addAll(e.provides()));
        return t;
    }

    private static boolean hits(Set<String> have, Set<String> want) {
        for (String t : have) if (want.contains(t)) return true;
        return false;
    }

    public record Result(PurposeTable table, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        PurposeTable t = new PurposeTable();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String id = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (id.contains("/")) continue;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                t.purposes.remove(id);
                if (Boolean.TRUE.equals(m.get("disabled"))) continue;
                for (Object k : m.keySet()) {
                    if (!List.of("order", "colour", "tags", "resonance").contains(String.valueOf(k))) throw new IllegalArgumentException("unknown key " + k);
                }
                int order = m.get("order") instanceof Number n ? n.intValue() : 0;
                Set<String> tags = new LinkedHashSet<>();
                if (m.get("tags") instanceof List<?> l) for (Object o : l) tags.add(String.valueOf(o));
                if (tags.isEmpty()) throw new IllegalArgumentException("a purpose needs tags");
                Map<String, Integer> res = new LinkedHashMap<>();
                if (m.get("resonance") instanceof Map<?, ?> r) {
                    for (Map.Entry<?, ?> e : r.entrySet()) {
                        String stat = String.valueOf(e.getKey());
                        if (!ProfileModifier.STATS.contains(stat)) throw new IllegalArgumentException("no stat " + stat);
                        int sign = e.getValue() instanceof Number n ? (int) Math.signum(n.doubleValue()) : 0;
                        if (sign == 0) throw new IllegalArgumentException(stat + " must be 1 or -1");
                        res.put(stat, sign);
                    }
                }
                int colour = 0xC8A050;
                if (m.get("colour") instanceof String c && c.matches("#[0-9A-Fa-f]{6}")) colour = Integer.parseInt(c.substring(1), 16);
                else if (m.containsKey("colour")) throw new IllegalArgumentException("colour must be #RRGGBB");
                t.purposes.put(id, new Purpose(id, order, tags, res, colour));
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(t, errors);
    }
}
