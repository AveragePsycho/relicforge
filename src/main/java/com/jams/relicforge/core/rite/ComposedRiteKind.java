package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A rite kind written as data, so a pack can add complex signature effects without code. It lives in
 * {@code data/<namespace>/relicforge/rite/<id>.json}:
 * <pre>
 * {
 *   "min_rarity": "rare",
 *   "cost": 0.25,
 *   "affinity": {"element:spatial": 3, "element:void": 1},
 *   "triggers": ["kill", "marked"],
 *   "params": {"radius": [3, 5], "seconds": {"base": 2, "per_tier": 0.5, "spread": 0.5}},
 *   "do": {"kill": [{"type": "gravity_well", "radius": "$radius", "seconds": "$seconds", "target": "point"}]},
 *   "alone": {"radius": 1.25, "seconds": 1.5},
 *   "names": ["the Sundering Rift"],
 *   "lines": ["Whatever it kills tears open a rift that drags in everything within $radius blocks for $seconds s."]
 * }
 * </pre>
 * <ul>
 *   <li>{@code affinity}: weights from the relic's elements ({@code element:<id>}) or entry ids; an
 *       entry tagged {@code rite:<id>} binds it outright (see {@link Rites}).</li>
 *   <li>{@code triggers}: which of kill, marked (afflictions only), consume, hit, fatal and cast it may
 *       use; cast is used only when the relic's delivery is bound to it. Hit fires on a relic hit with
 *       the rite's {@code chance} param; fatal fires instead of the bearer's death. Any trigger but
 *       cast waits {@code cooldown} seconds between firings when it has that param.</li>
 *   <li>{@code params}: a number is fixed; {@code [lo, hi]} rolls between; {@code {base, per_tier,
 *       spread}} grows with rarity (tier 0 at Common) and wobbles by up to spread.</li>
 *   <li>{@code do}: effect primitives per trigger ({@code "*"} for any), exactly as payloads write them
 *       (core.compose.Primitives); a string {@code "$name"} stands for a rolled parameter.</li>
 *   <li>{@code alone} (rf63): multipliers for numeric params when the rite stands alone, with no
 *       stacks around it (it then has the whole budget); a kind with only marked or consume triggers
 *       never stands alone.</li>
 *   <li>{@code aloneChance}: chance it stands alone when it joins a relic (default
 *       {@link Rites#ALONE_CHANCE}).</li>
 *   <li>{@code lines}: the explanation, with {@code $name} filled in; a list, or an object of lists by
 *       trigger ({@code "*"} for any).</li>
 * </ul>
 */
public final class ComposedRiteKind implements RiteKind {
    private final String id;
    private final Rarity minRarity;
    private final double cost;
    private final Map<String, Integer> affinity;
    private final List<String> triggers;
    private final Map<String, Object> params;
    private final Map<String, List<EffectSpec>> stages;
    private final List<String> names;
    private final Map<String, List<String>> lines;
    private final Map<String, Double> alone;
    private final double aloneChance;

    public ComposedRiteKind(String id, Rarity minRarity, double cost, Map<String, Integer> affinity, List<String> triggers,
                            Map<String, Object> params, Map<String, List<EffectSpec>> stages, List<String> names, List<String> lines) {
        this(id, minRarity, cost, affinity, triggers, params, stages, names, Map.of("*", lines), Map.of(), Rites.ALONE_CHANCE);
    }

    /**
     * @param lines       explanation lines by trigger ("*" for any)
     * @param alone       param multipliers when it stands alone (rf63)
     * @param aloneChance chance it stands alone
     */
    public ComposedRiteKind(String id, Rarity minRarity, double cost, Map<String, Integer> affinity, List<String> triggers,
                            Map<String, Object> params, Map<String, List<EffectSpec>> stages, List<String> names,
                            Map<String, List<String>> lines, Map<String, Double> alone, double aloneChance) {
        this.id = id;
        this.minRarity = minRarity;
        this.cost = Math.max(0, Math.min(0.6, cost));
        this.affinity = Map.copyOf(affinity);
        this.triggers = List.copyOf(triggers);
        this.params = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(params));
        Map<String, List<EffectSpec>> s = new LinkedHashMap<>();
        stages.forEach((k, v) -> s.put(k, List.copyOf(v)));
        this.stages = java.util.Collections.unmodifiableMap(s);
        this.names = List.copyOf(names);
        Map<String, List<String>> l = new LinkedHashMap<>();
        lines.forEach((k, v) -> {
            if (!v.isEmpty()) l.put(k, List.copyOf(v));
        });
        this.lines = java.util.Collections.unmodifiableMap(l);
        this.alone = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(alone));
        this.aloneChance = Math.max(0, Math.min(1, aloneChance));
    }

    public static final List<String> TRIGGERS = Rite.TRIGGERS;

    @Override
    public String id() {
        return id;
    }

    @Override
    public Rarity minRarity() {
        return minRarity;
    }

    @Override
    public double cost() {
        return cost;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return !allowed(ctx).isEmpty();
    }

    @Override
    public double aloneChance() {
        return aloneChance;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        for (Map.Entry<String, Integer> e : affinity.entrySet()) {
            String k = e.getKey();
            boolean hit = k.startsWith("element:") ? ctx.hasElement(k.substring(8)) : ctx.has(k);
            if (hit) w += Math.max(0, e.getValue());
        }
        return w;
    }

    private List<String> allowed(RiteContext ctx) {
        List<String> out = new ArrayList<>();
        for (String t : triggers) {
            if (!stages.containsKey(t) && !stages.containsKey("*")) continue;
            if (t.equals(Rite.CAST) && !ctx.castsAs(id)) continue;
            if (t.equals(Rite.MARKED) && !ctx.marks()) continue;
            if (t.equals(Rite.CONSUME) && !ctx.marks()) continue; // only an affliction spends stacks on a creature
            // Kills, hits and consumes come from the relic's own hits: a pure passive has none.
            if (!ctx.hasDelivery() && !t.equals(Rite.FATAL)) continue;
            out.add(t);
        }
        if (ctx.castsAs(id) && out.contains(Rite.CAST)) return List.of(Rite.CAST);
        return out;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        String trigger = rng.fork("trigger").pick(allowed(ctx));
        Map<String, Object> rolled = new LinkedHashMap<>();
        for (Map.Entry<String, Object> p : params.entrySet()) {
            Object v = roll(p.getValue(), ctx.tier(), rng.fork("param:" + p.getKey()));
            Double mult = alone.get(p.getKey());
            if (ctx.standsAlone() && mult != null && v instanceof Double d) v = round(d * mult);
            rolled.put(p.getKey(), v);
        }
        return new Rite(id, trigger, rolled);
    }

    static Object roll(Object spec, int tier, SeededRandom rng) {
        if (spec instanceof Number n) return n.doubleValue();
        if (spec instanceof String s) return s;
        if (spec instanceof List<?> l && l.size() == 2 && l.get(0) instanceof Number lo && l.get(1) instanceof Number hi) {
            return round(rng.nextDouble(lo.doubleValue(), hi.doubleValue()));
        }
        if (spec instanceof Map<?, ?> m) {
            double base = m.get("base") instanceof Number b ? b.doubleValue() : 0;
            double per = m.get("per_tier") instanceof Number p ? p.doubleValue() : 0;
            double spread = m.get("spread") instanceof Number s ? s.doubleValue() : 0;
            return round(base + per * tier + (spread > 0 ? rng.nextDouble(-spread, spread) : 0));
        }
        return 0.0;
    }

    /** The effects to run when the rite fires on {@code trigger}, with its parameters filled in. */
    public List<EffectSpec> effects(Rite rite, String trigger) {
        List<EffectSpec> list = stages.getOrDefault(trigger, stages.getOrDefault("*", List.of()));
        return fill(list, rite);
    }

    static List<EffectSpec> fill(List<EffectSpec> list, Rite rite) {
        List<EffectSpec> out = new ArrayList<>();
        for (EffectSpec e : list) {
            Map<String, Object> p = new LinkedHashMap<>();
            for (Map.Entry<String, Object> kv : e.params().entrySet()) {
                Object v = kv.getValue();
                if (kv.getKey().equals("effects")) v = fill(e.children(), rite);
                else if (v instanceof String s && s.startsWith("$") && rite.params().containsKey(s.substring(1))) {
                    v = rite.params().get(s.substring(1));
                }
                p.put(kv.getKey(), v);
            }
            out.add(new EffectSpec(e.type(), p));
        }
        return out;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        List<String> mine = lines.getOrDefault(rite.trigger(), lines.getOrDefault("*", List.of()));
        if (mine.isEmpty()) out.add(SignatureText.Line.rite("composed.generic." + rite.trigger(), signatureName));
        for (String l : mine) out.add(SignatureText.Line.rite("composed", text(l, rite, signatureName)));
        if (rite.cooldownSeconds() > 0) out.add(SignatureText.Line.rite("cooldown", number(rite.cooldownSeconds())));
        return out;
    }

    /** A line with {@code $name} parameters (and {@code $signature}) filled in. */
    static String text(String line, Rite rite, String signatureName) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (c == '$') {
                int j = i + 1;
                while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '_')) j++;
                String key = line.substring(i + 1, j);
                Object v = key.equals("signature") ? signatureName : rite.params().get(key);
                if (v != null && j > i + 1) {
                    sb.append(v instanceof Double d ? (key.endsWith("share") || key.equals("chance") ? SignatureText.percent(d) : number(d)) : v);
                    i = j;
                    continue;
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    static String number(double d) {
        if (Math.abs(d - Math.rint(d)) < 1e-9) return String.format(Locale.ROOT, "%.0f", d);
        return String.format(Locale.ROOT, "%.1f", d);
    }

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return names.isEmpty() ? null : rng.pick(names);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    // --- JSON ------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public static ComposedRiteKind read(String id, Map<String, Object> j) {
        Map<String, Integer> affinity = new LinkedHashMap<>();
        if (j.get("affinity") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                if (v instanceof Number n) affinity.put(String.valueOf(k), n.intValue());
            });
        }
        List<String> triggers = new ArrayList<>();
        if (j.get("triggers") instanceof List<?> l) for (Object o : l) if (TRIGGERS.contains(String.valueOf(o))) triggers.add(String.valueOf(o));
        if (triggers.isEmpty()) triggers.add(Rite.KILL);
        Map<String, Object> params = j.get("params") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        Map<String, List<EffectSpec>> stages = new LinkedHashMap<>();
        if (j.get("do") instanceof Map<?, ?> m) m.forEach((k, v) -> stages.put(String.valueOf(k), AxisJson.effects(v)));
        Rarity min = Rarity.byId(j.get("min_rarity") instanceof String s ? s : "rare");
        double cost = j.get("cost") instanceof Number n ? n.doubleValue() : 0.25;
        Map<String, List<String>> lines = new LinkedHashMap<>();
        if (j.get("lines") instanceof Map<?, ?> m) m.forEach((k, v) -> lines.put(String.valueOf(k), strings(v)));
        else lines.put("*", strings(j.get("lines")));
        Map<String, Double> alone = new LinkedHashMap<>();
        if (j.get("alone") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                if (v instanceof Number n) alone.put(String.valueOf(k), n.doubleValue());
            });
        }
        double aloneChance = j.get("aloneChance") instanceof Number n ? n.doubleValue() : Rites.ALONE_CHANCE;
        return new ComposedRiteKind(id, min, cost, affinity, triggers, params, stages, strings(j.get("names")), lines, alone, aloneChance);
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("min_rarity", minRarity.id());
        j.put("cost", cost);
        if (!affinity.isEmpty()) j.put("affinity", new java.util.TreeMap<>(affinity));
        j.put("triggers", triggers);
        if (!params.isEmpty()) j.put("params", params);
        Map<String, Object> d = new LinkedHashMap<>();
        stages.forEach((k, v) -> d.put(k, AxisJson.writeEffects(v)));
        j.put("do", d);
        if (!alone.isEmpty()) j.put("alone", alone);
        if (aloneChance != Rites.ALONE_CHANCE) j.put("aloneChance", aloneChance);
        if (!names.isEmpty()) j.put("names", names);
        if (lines.size() == 1 && lines.containsKey("*")) j.put("lines", lines.get("*"));
        else if (!lines.isEmpty()) j.put("lines", lines);
        return j;
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }
}
