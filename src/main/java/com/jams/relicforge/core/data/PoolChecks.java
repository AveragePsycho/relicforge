package com.jams.relicforge.core.data;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import com.jams.relicforge.core.compose.MobRules;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.resource.ResourceSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Checks on an entry that need more than the entry itself (rf246), run once every file is read: the resources it
 * names must be entries of the pool, and the items, blocks, creatures and enchantments it names must be in the
 * game. Each of these used to load and then quietly do nothing (or, for a resource, make the relic free).
 */
public final class PoolChecks {
    private PoolChecks() {}

    /** Why {@code e} can't be used beside {@code resources} (by id) in a game that has {@code ids}, or null. */
    public static String problem(AxisEntry e, Map<String, ResourceSpec> resources, KnownIds ids) {
        String resource = ResourceRules.poolProblem(e, resources);
        if (resource != null) return resource;
        List<EffectSpec> all = new ArrayList<>(e.effects());
        for (MotifRule r : e.rules()) all.addAll(r.actions());
        all.addAll(e.element().hit().effects()); // rf255: an element's own hit and rider
        all.addAll(e.element().rider());
        for (EffectSpec fx : all) {
            String p = idProblem(fx, ids);
            if (p != null) return p;
        }
        return null;
    }

    /** Why an id {@code fx} (or an effect inside it) names isn't in the game, or null. Tags (#...) aren't checked. */
    static String idProblem(EffectSpec fx, KnownIds ids) {
        switch (fx.type()) {
            case "enchant" -> {
                String id = ItemRules.full(fx.str("enchantment", ""));
                if (!ids.has(KnownIds.Kind.ENCHANTMENT, id)) return "enchant names \"" + id + "\", which isn't an enchantment in the game";
            }
            case "give" -> {
                String id = ItemRules.full(fx.str("item", ""));
                if (!ids.has(KnownIds.Kind.ITEM, id)) return "give names \"" + id + "\", which isn't an item in the game";
            }
            case "transmute" -> {
                for (Map.Entry<String, String> en : ItemRules.into(fx).entrySet()) {
                    for (String w : List.of(en.getKey(), en.getValue())) {
                        if (w.startsWith("#")) continue;
                        String id = ItemRules.full(w);
                        if (!ids.has(KnownIds.Kind.ITEM, id)) return "transmute names \"" + id + "\", which isn't an item in the game";
                    }
                }
            }
            case "shape" -> {
                String id = MobRules.full(fx.str("entity", ""));
                if (!ids.has(KnownIds.Kind.ENTITY, id)) return "shape names \"" + id + "\", which isn't a creature in the game";
                for (String w : Conditions.words(fx.params().get("ignored_by"))) {
                    if (w.startsWith("#")) continue;
                    String other = MobRules.full(w);
                    if (!ids.has(KnownIds.Kind.ENTITY, other)) return "shape's ignored_by names \"" + other + "\", which isn't a creature in the game";
                }
            }
            case "reveal" -> {
                for (String w : Conditions.words(fx.params().get("blocks"))) {
                    if (w.startsWith("#")) continue;
                    String id = MobRules.full(w);
                    if (!ids.has(KnownIds.Kind.BLOCK, id)) return "reveal names \"" + id + "\", which isn't a block in the game";
                }
            }
            default -> {}
        }
        for (EffectSpec child : fx.children()) {
            String p = idProblem(child, ids);
            if (p != null) return p;
        }
        return null;
    }
}
