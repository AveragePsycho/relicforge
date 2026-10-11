package com.jams.relicforge.core.compose;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * A relic's own tweaks (rf213): the profile modifiers its entries carry ("costs 40% less", "waits half again as
 * long"), as a rule book merged into whatever book its profiles are worked out with. Every profile
 * (CastProfile, EffectProfile, RoleProfile) applies them, so a datapack modifier, payload, motif, form,
 * delivery, boon or trigger can change a relic's numbers without code.
 */
public final class RelicTweaks {
    private RelicTweaks() {}

    /** The entries of {@code g} that carry tweaks, in the order they apply. */
    public static List<AxisEntry> entries(RelicGenome g, AxisPool pool) {
        List<AxisEntry> out = new ArrayList<>();
        add(out, pool, AxisType.DELIVERY, g.delivery());
        if (g.hasForm()) add(out, pool, AxisType.FORM, g.form());
        for (String p : g.payloads()) add(out, pool, AxisType.PAYLOAD, p);
        for (String m : g.activeMotifs()) add(out, pool, AxisType.MOTIF, m);
        for (String m : g.activeModifiers()) add(out, pool, AxisType.MODIFIER, m);
        if (!g.boon().isEmpty()) add(out, pool, AxisType.BOON, g.boon());
        if (!g.trigger().isEmpty()) add(out, pool, AxisType.TRIGGER, g.trigger());
        return out;
    }

    private static void add(List<AxisEntry> out, AxisPool pool, AxisType axis, String id) {
        if (id == null || id.isEmpty()) return;
        pool.get(axis, id).filter(e -> !e.tweaks().isEmpty()).ifPresent(out::add);
    }

    /** {@code book} with the relic's own tweaks added. */
    public static RuleBook with(RuleBook book, RelicGenome g, AxisPool pool) {
        List<ProfileModifier> mods = new ArrayList<>();
        for (AxisEntry e : entries(g, pool)) for (ProfileModifier t : e.tweaks()) mods.add(t.at(g.rarity().ordinal()));
        return mods.isEmpty() ? book : book.plus(new RuleBook(List.of(), mods));
    }
}
