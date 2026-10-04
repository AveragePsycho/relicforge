package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Artifact bases, materials, affixes and sets to and from their datapack JSON. Every field is
 * optional; "disabled": true removes an entry. Examples are in DESIGN.md (depth pass, step 3) and
 * the mod's own files under data/relicforge/relicforge/artifact/.
 */
public final class ArtifactJson {
    private ArtifactJson() {}

    // --- reading ----------------------------------------------------------------------------

    public static ArtifactBase base(String id, Map<String, Object> j) {
        ArtifactKind kind = ArtifactKind.byId(str(j, "kind", ""));
        if (kind == null) throw new IllegalArgumentException("unknown \"kind\": " + j.get("kind"));
        return new ArtifactBase(id, kind, weight(j), rarity(j), numbers(j.get("numbers")), StatLine.readAll(j.get("implicits")),
                strings(j.get("words")), new LinkedHashSet<>(strings(j.get("tags"))));
    }

    public static ArtifactMaterial material(String id, Map<String, Object> j) {
        Set<ArtifactCategory> cats = categories(j.get("categories"));
        return new ArtifactMaterial(id, weight(j), rarity(j), numbers(j.get("numbers")), StatLine.readAll(j.get("leanings")),
                cats, new LinkedHashSet<>(strings(j.get("sources"))), strings(j.get("elements")), str(j, "set", ""),
                str(j, "repair", ""), tint(j.get("tint")), strings(j.get("words")));
    }

    public static ArtifactAffix affix(String id, Map<String, Object> j) {
        Set<ArtifactKind> kinds = EnumSet.noneOf(ArtifactKind.class);
        for (String k : strings(j.get("kinds"))) {
            ArtifactKind kind = ArtifactKind.byId(k);
            if (kind == null) throw new IllegalArgumentException("unknown kind: " + k);
            kinds.add(kind);
        }
        List<MotifRule> rules = AxisJson.readRules(j.get("rules"));
        for (MotifRule r : rules) {
            String p = AxisJson.problem(r);
            if (p != null) throw new IllegalArgumentException(p);
        }
        return new ArtifactAffix(id, ArtifactAffix.Kind.byId(str(j, "kind", "stat")), weight(j), rarity(j), categories(j.get("categories")),
                kinds, StatLine.readAll(j.get("stats")), modifiers(j.get("modifiers")), rules, str(j, "prefix", ""), str(j, "suffix", ""));
    }

    public static ArtifactSet set(String id, Map<String, Object> j) {
        Map<Integer, ArtifactSet.Bonus> bonuses = new TreeMap<>();
        if (j.get("bonuses") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                int pieces;
                try {
                    pieces = Integer.parseInt(String.valueOf(e.getKey()));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("bonus keys are piece counts, not " + e.getKey());
                }
                if (!(e.getValue() instanceof Map<?, ?> b)) continue;
                List<MotifRule> rules = AxisJson.readRules(b.get("rules"));
                for (MotifRule r : rules) {
                    String p = AxisJson.problem(r);
                    if (p != null) throw new IllegalArgumentException(p);
                }
                bonuses.put(pieces, new ArtifactSet.Bonus(StatLine.readAll(b.get("stats")), modifiers(b.get("modifiers")), rules));
            }
        }
        return new ArtifactSet(id, str(j, "name", id), bonuses);
    }

    // --- writing ----------------------------------------------------------------------------

    public static Map<String, Object> write(ArtifactBase b) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("kind", b.kind().id());
        j.put("weight", b.weight());
        if (b.minRarity() != Rarity.COMMON) j.put("min_rarity", b.minRarity().id());
        j.put("numbers", new TreeMap<>(b.numbers()));
        if (!b.implicits().isEmpty()) j.put("implicits", StatLine.writeAll(b.implicits()));
        if (!b.words().isEmpty()) j.put("words", b.words());
        if (!b.tags().isEmpty()) j.put("tags", sorted(b.tags()));
        return j;
    }

    public static Map<String, Object> write(ArtifactMaterial m) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("weight", m.weight());
        if (m.minRarity() != Rarity.COMMON) j.put("min_rarity", m.minRarity().id());
        j.put("categories", m.categories().stream().map(ArtifactCategory::id).sorted().toList());
        if (!m.sources().isEmpty()) j.put("sources", sorted(m.sources()));
        j.put("numbers", new TreeMap<>(m.numbers()));
        if (!m.leanings().isEmpty()) j.put("leanings", StatLine.writeAll(m.leanings()));
        if (!m.elements().isEmpty()) j.put("elements", m.elements());
        if (!m.set().isEmpty()) j.put("set", m.set());
        if (!m.repair().isEmpty()) j.put("repair", m.repair());
        j.put("tint", String.format("#%06X", m.tint() & 0xFFFFFF));
        if (!m.words().isEmpty()) j.put("words", m.words());
        return j;
    }

    public static Map<String, Object> write(ArtifactAffix a) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("kind", a.kind().id());
        j.put("weight", a.weight());
        if (a.minRarity() != Rarity.COMMON) j.put("min_rarity", a.minRarity().id());
        j.put("categories", a.categories().stream().map(ArtifactCategory::id).sorted().toList());
        if (!a.kinds().isEmpty()) j.put("kinds", a.kinds().stream().map(ArtifactKind::id).sorted().toList());
        if (!a.prefix().isEmpty()) j.put("prefix", a.prefix());
        if (!a.suffix().isEmpty()) j.put("suffix", a.suffix());
        if (!a.stats().isEmpty()) j.put("stats", StatLine.writeAll(a.stats()));
        if (!a.modifiers().isEmpty()) j.put("modifiers", writeModifiers(a.modifiers()));
        if (!a.rules().isEmpty()) j.put("rules", AxisJson.writeRules(a.rules()));
        return j;
    }

    public static Map<String, Object> write(ArtifactSet s) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("name", s.name());
        Map<String, Object> bonuses = new LinkedHashMap<>();
        for (Map.Entry<Integer, ArtifactSet.Bonus> e : s.bonuses().entrySet()) {
            Map<String, Object> b = new LinkedHashMap<>();
            ArtifactSet.Bonus bonus = e.getValue();
            if (!bonus.stats().isEmpty()) b.put("stats", StatLine.writeAll(bonus.stats()));
            if (!bonus.modifiers().isEmpty()) b.put("modifiers", writeModifiers(bonus.modifiers()));
            if (!bonus.rules().isEmpty()) b.put("rules", AxisJson.writeRules(bonus.rules()));
            bonuses.put(String.valueOf(e.getKey()), b);
        }
        j.put("bonuses", bonuses);
        return j;
    }

    // --- helpers ----------------------------------------------------------------------------

    private static List<Object> writeModifiers(List<ProfileModifier> mods) {
        List<Object> out = new ArrayList<>();
        for (ProfileModifier m : mods) out.add(m.write());
        return out;
    }

    private static List<ProfileModifier> modifiers(Object v) {
        List<ProfileModifier> out = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> mm = (Map<String, Object>) m;
                ProfileModifier pm = ProfileModifier.read(mm);
                if (!ProfileModifier.STATS.contains(pm.stat())) throw new IllegalArgumentException("unknown modifier stat: " + pm.stat());
                out.add(pm);
            }
        }
        return out;
    }

    private static Set<ArtifactCategory> categories(Object v) {
        Set<ArtifactCategory> out = EnumSet.noneOf(ArtifactCategory.class);
        List<String> ids = strings(v);
        if (ids.isEmpty()) return EnumSet.allOf(ArtifactCategory.class);
        for (String id : ids) {
            ArtifactCategory c = ArtifactCategory.byId(id);
            if (c == null) throw new IllegalArgumentException("unknown category: " + id);
            out.add(c);
        }
        return out;
    }

    private static Map<String, Double> numbers(Object v) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (v instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) {
            if (e.getValue() instanceof Number n) out.put(String.valueOf(e.getKey()), n.doubleValue());
        }
        return out;
    }

    private static int tint(Object v) {
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) {
            String hex = s.startsWith("#") ? s.substring(1) : s;
            try {
                return Integer.parseInt(hex, 16);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad tint: " + s);
            }
        }
        return 0xFFFFFF;
    }

    private static int weight(Map<String, Object> j) {
        return j.get("weight") instanceof Number n ? (int) Math.round(n.doubleValue()) : 5;
    }

    private static Rarity rarity(Map<String, Object> j) {
        return Rarity.byId(str(j, "min_rarity", "common"));
    }

    private static String str(Map<String, Object> j, String k, String fallback) {
        return j.get(k) instanceof String s ? s : fallback;
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    private static List<String> sorted(Set<String> s) {
        List<String> l = new ArrayList<>(s);
        l.sort(String::compareTo);
        return l;
    }
}
