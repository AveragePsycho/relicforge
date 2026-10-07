package com.jams.relicforge.core.compose;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Every tag a relic answers to, for {@link Scope}s: each entry's id and the tags it provides
 * (delivery, form, payloads, active motifs and modifiers, boon), plus
 * {@code element:<id>}, {@code role:<id>}, {@code trigger:<id>}, {@code rarity:<id>} and
 * {@code relic}, and {@code relic:<seed>} for this one relic (rf118, a bond or legacy's own gift). So a scope can name a delivery ("bolt"), a family ("projectile"), an element
 * ("element:fire") or a role ("role:reactive").
 */
public final class RelicTags {
    private RelicTags() {}

    public static Set<String> of(RelicGenome g, AxisPool pool) {
        Set<String> tags = new LinkedHashSet<>();
        tags.add("relic");
        tags.add("relic:" + g.seed());
        tags.add("rarity:" + g.rarity().id());
        add(pool, AxisType.DELIVERY, List.of(g.delivery()), tags);
        if (g.hasForm()) add(pool, AxisType.FORM, List.of(g.form()), tags);
        add(pool, AxisType.PAYLOAD, g.payloads(), tags);
        add(pool, AxisType.MOTIF, g.activeMotifs(), tags);
        add(pool, AxisType.MODIFIER, g.activeModifiers(), tags);
        if (!g.boon().isEmpty()) add(pool, AxisType.BOON, List.of(g.boon()), tags);
        for (String e : g.elements()) tags.add("element:" + e);
        for (String r : g.roles()) tags.add("role:" + r);
        if (!g.trigger().isEmpty()) tags.add("trigger:" + g.trigger());
        return tags;
    }

    private static void add(AxisPool pool, AxisType axis, List<String> ids, Set<String> into) {
        for (String id : ids) {
            if (id == null || id.isEmpty()) continue;
            into.add(id);
            pool.get(axis, id).ifPresent(e -> into.addAll(e.provides()));
        }
    }
}
