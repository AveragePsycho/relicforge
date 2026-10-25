package com.jams.relicforge.core.role;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Scaling;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Boons written as data (rf213). A boon entry with {@code effects} or {@code rules} is a whole boon: always
 * on while its passive relic is equipped (reserving its {@code "boon"} block's cost), it
 * <ul>
 *   <li>keeps its {@code effects} up on you (or you and your allies): {@link #HELD} kinds only, the lasting
 *   ones, renewed every second; attributes and resists lapse about 2 s after the relic comes off, status effects up to
 *   {@link #HELD_STATUS_SECONDS} s;</li>
 *   <li>runs its {@code rules} on {@code "interval"} (every {@code "seconds"}), with any primitive.</li>
 * </ul>
 * Numbers named in an effect's {@code "scales"} list grow with the boon's magnitude (its block's base,
 * per_tier and cap; rarity, level and potency raise it like any boon). Struck, block, landing and the other
 * reactive triggers stay with reactive relics. The runtime is role.DataBoonService.
 */
public final class DataBoons {
    private DataBoons() {}

    /** Effects a boon can keep up. */
    public static final Set<String> HELD = Set.of("attribute", "resist", "mob_effect");
    /** How long a held effect lasts past each renewal (status effects longer, so night vision doesn't flicker). */
    public static final int HELD_SECONDS = 2;
    public static final int HELD_STATUS_SECONDS = 13;
    /** Marks an effect as a boon's renewal, so the runtime draws and plays nothing for it. */
    public static final String HELD_FLAG = "held";
    /** Names the boon a held effect comes from (rf258), so whoever it's kept up on shows the boon on the stack display. */
    public static final String BOON_KEY = "held_boon";

    /** Why a boon entry can't be used, or null. */
    public static String problem(AxisEntry e) {
        String spec = Boons.dataProblem(e.boon());
        if (spec != null) return spec;
        for (EffectSpec fx : e.effects()) {
            if (!HELD.contains(fx.type())) return "a boon keeps up " + HELD + " effects; \"" + fx.type() + "\" belongs in an interval rule";
            String t = fx.target();
            if (!t.equals("self") && !t.equals("allies")) return "a boon's effects are on \"self\" or \"allies\"";
            for (String key : Conditions.words(fx.params().get("scales"))) {
                Object v = fx.params().get(key);
                if (!(v instanceof Number) && !Scaling.scaled(v)) return "a boon effect scales \"" + key + "\", which isn't one of its numbers";
            }
            String resist = resistProblem(fx, e.boon());
            if (resist != null) return resist;
        }
        // rf246: a "boon" block alone gives a new boon nothing to do.
        if (e.boon() != null && e.effects().isEmpty() && e.rules().isEmpty() && !Boons.ids().contains(e.id())) {
            return "a boon written as data needs \"effects\" it keeps up or \"rules\" it runs; a \"boon\" block alone does nothing";
        }
        for (MotifRule r : e.rules()) {
            if (!r.when().equals("interval")) {
                return "a boon's rules run on \"interval\" (reactive triggers like \"" + r.when() + "\" are for reactive relics)";
            }
        }
        return null;
    }

    /**
     * Why a resist a boon keeps up would turn into immunity, or null (rf246): a share the boon's magnitude grows must
     * stay below 1 at the boon's cap (and above -1, double damage), at every rarity and level.
     */
    private static String resistProblem(EffectSpec fx, Boons.Spec spec) {
        if (!fx.type().equals("resist") || !Conditions.words(fx.params().get("scales")).contains("share")) return null;
        double cap = spec == null ? 1 : spec.cap();
        for (Scaling.Scale at : Scaling.EXTREMES) {
            double share = Scaling.resolve(fx, at).num("share", 1) * cap;
            if (share >= 1 || share < -1) {
                return "a boon's resist share grows with its magnitude: share times the boon's cap (" + cap
                        + ") must stay below 1, or it's immunity";
            }
        }
        return null;
    }

    /** {@code fx} as it's kept up by a boon of {@code magnitude}: its scaled numbers grown, its time a short renewal. */
    public static EffectSpec held(EffectSpec fx, double magnitude) {
        return held(fx, magnitude, null);
    }

    /** As {@link #held(EffectSpec, double)}, marked as boon {@code boon}'s. */
    public static EffectSpec held(EffectSpec fx, double magnitude, String boon) {
        Map<String, Object> p = new LinkedHashMap<>(scaled(fx, magnitude).params());
        p.put("seconds", fx.type().equals("mob_effect") ? HELD_STATUS_SECONDS : HELD_SECONDS);
        p.put(HELD_FLAG, true);
        if (boon != null) p.put(BOON_KEY, boon);
        return new EffectSpec(fx.type(), p);
    }

    /** {@code fx} with the numbers its "scales" names multiplied by {@code magnitude}. */
    public static EffectSpec scaled(EffectSpec fx, double magnitude) {
        List<String> keys = Conditions.words(fx.params().get("scales"));
        if (keys.isEmpty()) return fx;
        Map<String, Object> p = new LinkedHashMap<>(fx.params());
        for (String k : keys) {
            if (p.get(k) instanceof Number n) p.put(k, n.doubleValue() * magnitude);
            else if (Scaling.scaled(p.get(k))) p.put(k, grown((Map<?, ?>) p.get(k), magnitude));
        }
        return new EffectSpec(fx.type(), p);
    }

    /**
     * A growing number ({@code {base, per_tier, per_level, min, max}}) times {@code magnitude}, still growing (rf246):
     * every part is multiplied, so it works out to magnitude times what it would have at any rarity and level
     * (magnitudes are never negative, so min stays below max).
     */
    private static Map<String, Object> grown(Map<?, ?> scaled, double magnitude) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> f : scaled.entrySet()) {
            out.put(String.valueOf(f.getKey()), f.getValue() instanceof Number n ? n.doubleValue() * magnitude : f.getValue());
        }
        return out;
    }

    /**
     * rf261: what a creature's interval rules can't do: the player-only primitives (the sky, items, shapes, taming, senses
     * and illusions, revival, data resources), restoring a pool a creature doesn't use, and summoning (a creature's helpers would be nobody's).
     */
    public static final Set<String> NOT_FOR_MOBS = Set.of("weather", "time", "steal", "transmute", "enchant", "repair", "give",
            "shape", "tame", "reveal", "scry", "decoy", "images", "revive", "spend", "gain", "aim", "restore", "drain", "recall",
            "teleport", "duel", "summon", "borrow");

    /** rf261: whether a relic-bearing creature can wear this data boon (and so may roll it): nothing in it is player-only. */
    public static boolean mobUsable(AxisEntry e) {
        if (e.effects().isEmpty() && e.rules().isEmpty()) return false;
        for (MotifRule r : e.rules()) {
            for (EffectSpec a : r.actions()) {
                if (NOT_FOR_MOBS.contains(a.type())) return false;
                for (EffectSpec c : a.children()) if (NOT_FOR_MOBS.contains(c.type())) return false;
            }
        }
        return true;
    }

    /** Seconds between firings of a boon's interval rule. */
    public static double every(MotifRule r) {
        return Math.max(1, r.cond("seconds", 5));
    }
}
