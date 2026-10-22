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
                str(j, "repair", ""), tint(j.get("tint")), strings(j.get("words")), property(id, j.get("property")));
    }

    /** A material's or named alloy's property (rf489): {"name", "stats", "modifiers", "rules"}; absent is none. */
    static ArtifactProperty property(String id, Object v) {
        if (!(v instanceof Map<?, ?> m)) return ArtifactProperty.NONE;
        @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) m;
        return new ArtifactProperty(str(p, "id", id), str(p, "name", id), StatLine.readAll(p.get("stats")), modifiers(p.get("modifiers")),
                checked(p.get("rules")));
    }

    /** A named alloy (rf489); see {@link ArtifactAlloy}. */
    public static ArtifactAlloy alloy(String id, Map<String, Object> j) {
        List<ArtifactAlloy.Part> parts = new ArrayList<>();
        if (j.get("parts") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> pj = (Map<String, Object>) m;
                List<String> mats = strings(pj.get("materials"));
                if (mats.isEmpty()) throw new IllegalArgumentException("an alloy part needs \"materials\"");
                double min = pj.get("min") instanceof Number n ? n.doubleValue() : 0, max = pj.get("max") instanceof Number n ? n.doubleValue() : 1;
                if (min > max) throw new IllegalArgumentException("an alloy part's \"min\" is over its \"max\"");
                parts.add(new ArtifactAlloy.Part(mats, min, max));
            }
        }
        if (parts.size() < 2 || parts.size() > Alloying.MAX_MATERIALS) {
            throw new IllegalArgumentException("an alloy has 2 to " + Alloying.MAX_MATERIALS + " parts, not " + parts.size());
        }
        return new ArtifactAlloy(id, str(j, "name", id), parts, property(id, j.get("property")), strings(j.get("words")), tint(j.get("tint")));
    }

    public static Map<String, Object> write(ArtifactAlloy a) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("name", a.name());
        List<Object> parts = new ArrayList<>();
        for (ArtifactAlloy.Part p : a.parts()) {
            Map<String, Object> pj = new LinkedHashMap<>();
            pj.put("materials", p.materials());
            pj.put("min", p.min());
            pj.put("max", p.max());
            parts.add(pj);
        }
        j.put("parts", parts);
        if (!a.property().isEmpty()) j.put("property", write(a.property(), a.id()));
        if (!a.words().isEmpty()) j.put("words", a.words());
        j.put("tint", String.format("#%06X", a.tint() & 0xFFFFFF));
        return j;
    }

    private static Map<String, Object> write(ArtifactProperty p, String owner) {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!p.id().equals(owner)) j.put("id", p.id());
        j.put("name", p.name());
        if (!p.stats().isEmpty()) j.put("stats", StatLine.writeAll(p.stats()));
        if (!p.modifiers().isEmpty()) j.put("modifiers", writeModifiers(p.modifiers()));
        if (!p.rules().isEmpty()) j.put("rules", AxisJson.writeRules(p.rules()));
        return j;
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
                if (e.getValue() instanceof Map<?, ?> b) bonuses.put(pieces, setBonus(b));
            }
        }
        String count = str(j, "count", "pieces");
        if (!count.equals("pieces") && !count.equals("materials")) {
            throw new IllegalArgumentException("\"count\" is \"pieces\" or \"materials\", not " + count);
        }
        Map<String, ArtifactSet.Bonus> materials = new LinkedHashMap<>();
        if (j.get("materials") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) if (e.getValue() instanceof Map<?, ?> b) materials.put(String.valueOf(e.getKey()), setBonus(b));
        }
        return new ArtifactSet(id, str(j, "name", id), bonuses, count.equals("materials"), materials);
    }

    private static ArtifactSet.Bonus setBonus(Map<?, ?> b) {
        List<MotifRule> rules = AxisJson.readRules(b.get("rules"));
        for (MotifRule r : rules) {
            String p = AxisJson.problem(r);
            if (p != null) throw new IllegalArgumentException(p);
        }
        return new ArtifactSet.Bonus(StatLine.readAll(b.get("stats")), modifiers(b.get("modifiers")), rules);
    }

    /** A sigil stone's sigil (rf270); see {@link SigilDef}. */
    public static SigilDef sigil(String id, Map<String, Object> j) {
        Set<ArtifactKind> kinds = kinds(j.get("kinds"));
        String power = str(j, "power", "");
        if (!power.isEmpty() && !SigilDef.POWERS.contains(power)) {
            throw new IllegalArgumentException("unknown \"power\": " + power + " (one of " + new java.util.TreeSet<>(SigilDef.POWERS) + ")");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        if (j.get("power_params") instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) params.put(String.valueOf(e.getKey()), e.getValue());
        List<SigilDef.Twist> twists = new ArrayList<>();
        if (j.get("twists") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> t = (Map<String, Object>) m;
                String tid = str(t, "id", "");
                if (tid.isEmpty()) throw new IllegalArgumentException("a twist needs an \"id\"");
                twists.add(new SigilDef.Twist(tid, str(t, "word", tid), weight(t), StatLine.readAll(t.get("stats")), modifiers(t.get("modifiers")),
                        checked(t.get("gear_rules")), checked(t.get("relic_rules"))));
            }
        }
        return new SigilDef(id, str(j, "name", id), weight(j), rarity(j), Boolean.TRUE.equals(j.get("blighted")), categories(j.get("categories")),
                kinds, tint(j.get("tint")), StatLine.readAll(j.get("stats")), modifiers(j.get("modifiers")), checked(j.get("gear_rules")),
                checked(j.get("relic_rules")), power, params, StatLine.readAll(j.get("costs")), twists);
    }

    private static Set<ArtifactKind> kinds(Object v) {
        Set<ArtifactKind> kinds = EnumSet.noneOf(ArtifactKind.class);
        for (String k : strings(v)) {
            ArtifactKind kind = ArtifactKind.byId(k);
            if (kind == null) throw new IllegalArgumentException("unknown kind: " + k);
            kinds.add(kind);
        }
        return kinds;
    }

    private static List<MotifRule> checked(Object v) {
        List<MotifRule> rules = AxisJson.readRules(v);
        for (MotifRule r : rules) {
            String p = AxisJson.problem(r);
            if (p != null) throw new IllegalArgumentException(p);
        }
        return rules;
    }

    // --- writing ----------------------------------------------------------------------------

    public static Map<String, Object> write(SigilDef d) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("name", d.name());
        j.put("weight", d.weight());
        if (d.minRarity() != Rarity.COMMON) j.put("min_rarity", d.minRarity().id());
        if (d.blighted()) j.put("blighted", true);
        j.put("categories", d.categories().stream().map(ArtifactCategory::id).sorted().toList());
        if (!d.kinds().isEmpty()) j.put("kinds", d.kinds().stream().map(ArtifactKind::id).sorted().toList());
        j.put("tint", String.format("#%06X", d.tint() & 0xFFFFFF));
        if (!d.stats().isEmpty()) j.put("stats", StatLine.writeAll(d.stats()));
        if (!d.modifiers().isEmpty()) j.put("modifiers", writeModifiers(d.modifiers()));
        if (!d.gearRules().isEmpty()) j.put("gear_rules", AxisJson.writeRules(d.gearRules()));
        if (!d.relicRules().isEmpty()) j.put("relic_rules", AxisJson.writeRules(d.relicRules()));
        if (!d.power().isEmpty()) j.put("power", d.power());
        if (!d.powerParams().isEmpty()) j.put("power_params", new TreeMap<>(d.powerParams()));
        if (!d.costs().isEmpty()) j.put("costs", StatLine.writeAll(d.costs()));
        if (!d.twists().isEmpty()) {
            List<Object> twists = new ArrayList<>();
            for (SigilDef.Twist t : d.twists()) {
                Map<String, Object> tj = new LinkedHashMap<>();
                tj.put("id", t.id());
                tj.put("word", t.word());
                tj.put("weight", t.weight());
                if (!t.stats().isEmpty()) tj.put("stats", StatLine.writeAll(t.stats()));
                if (!t.modifiers().isEmpty()) tj.put("modifiers", writeModifiers(t.modifiers()));
                if (!t.gearRules().isEmpty()) tj.put("gear_rules", AxisJson.writeRules(t.gearRules()));
                if (!t.relicRules().isEmpty()) tj.put("relic_rules", AxisJson.writeRules(t.relicRules()));
                twists.add(tj);
            }
            j.put("twists", twists);
        }
        return j;
    }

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
        if (!m.property().isEmpty()) j.put("property", write(m.property(), m.id()));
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
        if (s.byMaterial()) j.put("count", "materials");
        Map<String, Object> bonuses = new LinkedHashMap<>();
        for (Map.Entry<Integer, ArtifactSet.Bonus> e : s.bonuses().entrySet()) bonuses.put(String.valueOf(e.getKey()), write(e.getValue()));
        j.put("bonuses", bonuses);
        if (!s.materials().isEmpty()) {
            Map<String, Object> materials = new LinkedHashMap<>();
            for (Map.Entry<String, ArtifactSet.Bonus> e : s.materials().entrySet()) materials.put(e.getKey(), write(e.getValue()));
            j.put("materials", materials);
        }
        return j;
    }

    private static Map<String, Object> write(ArtifactSet.Bonus bonus) {
        Map<String, Object> b = new LinkedHashMap<>();
        if (!bonus.stats().isEmpty()) b.put("stats", StatLine.writeAll(bonus.stats()));
        if (!bonus.modifiers().isEmpty()) b.put("modifiers", writeModifiers(bonus.modifiers()));
        if (!bonus.rules().isEmpty()) b.put("rules", AxisJson.writeRules(bonus.rules()));
        return b;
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
        if (ids.isEmpty()) return EnumSet.copyOf(ArtifactCategory.gear()); // rf322: utility only when named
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
