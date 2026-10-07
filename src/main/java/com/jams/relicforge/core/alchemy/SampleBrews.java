package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ready-made brews (rf108) for the creative tab, the debug command and the guide's pictures: each is what a Fine
 * brew of those weights would be, so they read exactly like brewed ones.
 */
public final class SampleBrews {
    private SampleBrews() {}

    public static Brew make(Form form, Rarity rarity, Base base, List<String> elements, Map<String, Double> weights) {
        List<BrewEffect> effects = Brewing.effects(rarity, base, elements, weights, Quality.FINE.scale(), false);
        double tox = Brewing.toxicity(rarity, base, 3, effects, 0.6, Quality.FINE);
        long seed = Seeds.ofString("sample/" + form.id() + "/" + rarity.id() + "/" + weights);
        return new Brew(seed, Brewing.name(form, effects), rarity, Quality.FINE, form, base, elements, effects, tox,
                Brewing.keepDays(0.6), "", "");
    }

    private static Map<String, Double> w(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return m;
    }

    /** One of each kind of thing a brew can do. */
    public static List<Brew> all() {
        List<Brew> out = new ArrayList<>();
        out.add(make(Form.DRAUGHT, Rarity.COMMON, Base.WATER, List.of(), w("mana", 3)));
        out.add(make(Form.DRAUGHT, Rarity.COMMON, Base.WATER, List.of(), w("stamina", 3)));
        out.add(make(Form.DRAUGHT, Rarity.UNCOMMON, Base.HONEY, List.of(), w("health", 4, "mend", 3)));
        out.add(make(Form.DRAUGHT, Rarity.RARE, Base.WATER, List.of("earth"), w("ward", 4, "shell", 3)));
        out.add(make(Form.DRAUGHT, Rarity.UNCOMMON, Base.SPIRIT, List.of("lightning"), w("quicken", 3, "keen", 3)));
        out.add(make(Form.DRAUGHT, Rarity.RARE, Base.WATER, List.of("fire"), w("might", 3, "fervor", 3)));
        out.add(make(Form.DRAUGHT, Rarity.UNCOMMON, Base.WATER, List.of("psychic"), w("intellect", 3, "mana_regen", 3)));
        out.add(make(Form.DRAUGHT, Rarity.COMMON, Base.WATER, List.of(), w("cleanse", 3)));
        out.add(make(Form.DRAUGHT, Rarity.COMMON, Base.WATER, List.of("water"), w("water_breathing", 3)));
        out.add(make(Form.DRAUGHT, Rarity.COMMON, Base.WATER, List.of(), w("night_vision", 3)));
        out.add(make(Form.SPLASH, Rarity.UNCOMMON, Base.WATER, List.of("necrotic"), w("rot", 4, "slow", 3)));
        out.add(make(Form.SPLASH, Rarity.UNCOMMON, Base.WATER, List.of("water"), w("health", 3, "mend", 3)));
        out.add(make(Form.OIL, Rarity.UNCOMMON, Base.HONEY, List.of("verdant"), w("bleed", 3, "sour", 3)));
        out.add(make(Form.OIL, Rarity.RARE, Base.WATER, List.of("corrosive"), w("shred", 3, "expose", 3)));
        return out;
    }
}
