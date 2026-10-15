package com.jams.relicforge.core.relic;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Whether a relic's entries all fit together (moved out of the tests in rf126 so the Forge Heart can check what it
 * eats). The generator and forging only ever build coherent relics; this replays one's choices to prove it.
 */
public final class Coherence {
    private Coherence() {}

    /**
     * Replays the relic's choices in build order and returns null if every entry fitted the tags
     * accumulated before it, or a description of the first entry that didn't.
     */
    public static String firstIncoherence(AxisPool pool, RelicGenome g) {
        List<String> roles = g.roles();
        if (roles.size() > 2 || (roles.size() == 2 && !com.jams.relicforge.core.role.Roles.compatible(roles.get(0), roles.get(1)))) {
            return "roles " + roles + " can't share a relic";
        }
        if (roles.size() == 2 && !g.rarity().atLeast(com.jams.relicforge.core.relic.Rarity.RARE)) return "a hybrid below Rare: " + g;
        boolean delivered = com.jams.relicforge.core.role.Roles.needsDelivery(roles);
        if (delivered != g.hasDelivery()) return "roles " + roles + " with delivery '" + g.delivery() + "'";
        if (g.isReactive() == g.trigger().isEmpty()) return "trigger '" + g.trigger() + "' on roles " + roles;
        if (g.isPassive() == g.boon().isEmpty()) return "boon '" + g.boon() + "' on roles " + roles;
        Set<String> tags = new LinkedHashSet<>();
        if (delivered) {
            AxisEntry d = pool.require(AxisType.DELIVERY, g.delivery());
            if (!com.jams.relicforge.core.generation.RelicComposer.deliveryFitsRoles(d, roles)) return "delivery " + g.delivery() + " for roles " + roles;
            tags.addAll(d.provides());
        }
        String bad = (tags.contains("conjured") || tags.contains("orbiting")) == g.hasForm() ? null : "form '" + g.form() + "' on delivery " + g.delivery();
        if (bad == null && g.hasForm()) bad = check(pool, g, AxisType.FORM, List.of(g.form()), tags);
        for (String r : roles) tags.addAll(pool.require(AxisType.ROLE, r).provides());
        if (bad == null && !g.trigger().isEmpty()) bad = check(pool, g, AxisType.TRIGGER, List.of(g.trigger()), tags);
        if (bad == null && !g.boon().isEmpty()) bad = check(pool, g, AxisType.BOON, List.of(g.boon()), tags);
        if (bad == null) bad = check(pool, g, AxisType.PAYLOAD, g.payloads(), tags);
        if (bad == null) bad = check(pool, g, AxisType.MOTIF, g.motifs(), tags);
        if (delivered) {
            if (bad == null) bad = check(pool, g, AxisType.MODIFIER, g.modifiers(), tags);
        } else {
            if (!g.payloads().isEmpty()) return "a pure passive with payloads: " + g;
            for (String m : g.motifs()) {
                if (!com.jams.relicforge.core.generation.RelicComposer.isBoonMotif(pool.require(AxisType.MOTIF, m))) return "a pure passive with motif " + m + ": " + g;
            }
            if (g.motifs().size() > com.jams.relicforge.core.role.Roles.boonMotifSlots(g.rarity())) return "too many boon motifs: " + g;
            com.jams.relicforge.core.role.Boons.Spec spec = com.jams.relicforge.core.role.Boons.get(g.boon()).orElseThrow();
            for (String m : g.modifiers()) {
                if (!com.jams.relicforge.core.generation.RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, m), spec)) return "modifier " + m + " on boon " + g.boon();
            }
        }
        if (bad == null) bad = check(pool, g, AxisType.ELEMENT, g.elements(), tags);
        if (bad != null) return bad;
        for (Mutation m : g.dormant()) {
            if (m.kind() == Mutation.Kind.ADD_ENTRY) {
                AxisEntry e = pool.require(m.axis(), m.entryId());
                if (!e.fits(g.rarity(), tags)) return "mutation " + m.entryId() + " does not fit " + tags;
                tags.addAll(e.provides());
            }
        }
        return null;
    }

    private static String check(AxisPool pool, RelicGenome g, AxisType axis, List<String> ids, Set<String> tags) {
        for (String id : ids) {
            AxisEntry e = pool.require(axis, id);
            if (!e.fits(g.rarity(), tags)) return axis.id() + " " + id + " does not fit " + tags + " in " + g;
            tags.addAll(e.provides());
        }
        return null;
    }
}
