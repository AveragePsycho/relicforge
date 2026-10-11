package com.jams.relicforge.core.role;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;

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

    /** Why a boon entry can't be used, or null. */
    public static String problem(AxisEntry e) {
        String spec = Boons.dataProblem(e.boon());
        if (spec != null) return spec;
        for (EffectSpec fx : e.effects()) {
            if (!HELD.contains(fx.type())) return "a boon keeps up " + HELD + " effects; \"" + fx.type() + "\" belongs in an interval rule";
            String t = fx.target();
            if (!t.equals("self") && !t.equals("allies")) return "a boon's effects are on \"self\" or \"allies\"";
            for (String key : Conditions.words(fx.params().get("scales"))) {
                if (!(fx.params().get(key) instanceof Number)) return "a boon effect scales \"" + key + "\", which isn't one of its numbers";
            }
        }
        for (MotifRule r : e.rules()) {
            if (!r.when().equals("interval")) {
                return "a boon's rules run on \"interval\" (reactive triggers like \"" + r.when() + "\" are for reactive relics)";
            }
        }
        return null;
    }

    /** {@code fx} as it's kept up by a boon of {@code magnitude}: its scaled numbers grown, its time a short renewal. */
    public static EffectSpec held(EffectSpec fx, double magnitude) {
        Map<String, Object> p = new LinkedHashMap<>(scaled(fx, magnitude).params());
        p.put("seconds", fx.type().equals("mob_effect") ? HELD_STATUS_SECONDS : HELD_SECONDS);
        p.put(HELD_FLAG, true);
        return new EffectSpec(fx.type(), p);
    }

    /** {@code fx} with the numbers its "scales" names multiplied by {@code magnitude}. */
    public static EffectSpec scaled(EffectSpec fx, double magnitude) {
        List<String> keys = Conditions.words(fx.params().get("scales"));
        if (keys.isEmpty()) return fx;
        Map<String, Object> p = new LinkedHashMap<>(fx.params());
        for (String k : keys) if (p.get(k) instanceof Number n) p.put(k, n.doubleValue() * magnitude);
        return new EffectSpec(fx.type(), p);
    }

    /** Seconds between firings of a boon's interval rule. */
    public static double every(MotifRule r) {
        return Math.max(1, r.cond("seconds", 5));
    }
}
