package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * A sundry's body (Jams, 2026-10-27, S1-S16 all A): the thing you hold, decided by what its relic genome rolled. The first
 * match down {@link #of} wins, so a summon that also blasts is a figurine and a self ward that also heals is a stone.
 * Each body is a model family, a use animation and a sound; what it fires is always the genome, as a relic of its rank.
 */
public enum Chassis {
    /** Summons and fighting constructs: set it down and it grows into what it calls. */
    FIGURINE,
    /** Blocks and structures (walls, domes, bridges, traps): throw it and it bursts into the shape where it lands. */
    PACKET,
    /** A shot or blast aimed away from you: thrown, it flies as the delivery's own projectile. */
    CHARGE,
    /** A boon for a while, or a lasting buff on yourself: eaten. */
    RATION,
    /** A reactive relic: armed once, it fires when its trigger does, carried anywhere in the inventory. */
    FUSE,
    /** Everything centred on you (cleanse, heal, ward, blink, recall): crushed in your fist. */
    STONE,
    /** A beam, cone or channel: held, a use spent every few seconds held. */
    LENS,
    /** Senses and calls (sense, war cry, sonar): rung. */
    BELL;

    /** Deliveries that raise something where they land, whatever their payloads do. */
    public static final Set<String> PACKET_DELIVERIES = Set.of("wall", "rampart", "conjured_structure", "conjured_trap", "ground_trap",
            "thornring", "limpet_mine");

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Chassis byId(String id) {
        for (Chassis c : values()) if (c.id().equals(id)) return c;
        return null;
    }

    /** Thrown bodies leave the hand: a packet bursts where it lands, a charge flies as its shot. */
    public boolean thrown() {
        return this == PACKET || this == CHARGE;
    }

    /** The body {@code g} rolls into, or null if nothing fits (the roll is tried again). */
    public static Chassis of(RelicGenome g, AxisPool pool) {
        if (g.isReactive() && !g.isActive()) return g.trigger().isEmpty() ? null : FUSE;
        if (g.isPassive() && !g.isActive()) return g.boon().isEmpty() || !SundryPool.RATION_BOONS.contains(g.boon()) ? null : RATION;
        if (!g.isActive() || g.delivery().isEmpty()) return null;
        Set<String> tags = tags(g, pool);
        Set<String> effects = effectTypes(g, pool);
        CastProfile profile = CastProfile.of(g, pool);
        if (profile.mode() == CastMode.TOGGLE) return null;
        if (profile.mode() == CastMode.CHANNEL) return LENS;
        if (effects.contains("summon") || tags.contains("summon") || tags.contains("turret")) return FIGURINE;
        if (effects.contains("set_block") || tags.contains("placeable") || tags.contains("earthwork") || tags.contains("trap")
                || PACKET_DELIVERIES.contains(g.delivery())) return PACKET;
        // A payload that only ever lands on its caster (featherfall, a ward) is about you whatever carries it.
        boolean onSelf = onSelf(g, pool);
        if (onSelf && tags.contains("buff")) return RATION;
        boolean self = onSelf || tags.contains("centered") || tags.contains("self_only") || tags.contains("aura");
        if (!self && (tags.contains("projectile") || tags.contains("missile") || tags.contains("area"))) return CHARGE;
        if (tags.contains("buff") && tags.contains("self_only")) return RATION;
        if (tags.contains("sense") || tags.contains("warcry") || "warcry".equals(g.delivery()) || "sonar".equals(g.delivery())
                || "pa_system".equals(g.delivery())) return BELL;
        return STONE;
    }

    /** Everything the genome's parts provide: its delivery, form, payloads, trigger and boon. */
    public static Set<String> tags(RelicGenome g, AxisPool pool) {
        Set<String> t = new LinkedHashSet<>();
        add(t, pool, AxisType.DELIVERY, g.delivery());
        if (!g.form().isEmpty()) add(t, pool, AxisType.FORM, g.form());
        for (String p : g.payloads()) add(t, pool, AxisType.PAYLOAD, p);
        if (!g.trigger().isEmpty()) add(t, pool, AxisType.TRIGGER, g.trigger());
        if (!g.boon().isEmpty()) add(t, pool, AxisType.BOON, g.boon());
        return t;
    }

    /** The effect primitives its payloads are written in ("summon", "set_block", "cleanse"...). */
    public static Set<String> effectTypes(RelicGenome g, AxisPool pool) {
        Set<String> t = new LinkedHashSet<>();
        for (String p : g.payloads()) {
            pool.get(AxisType.PAYLOAD, p).ifPresent(e -> {
                for (EffectSpec s : e.effects()) t.add(s.type());
            });
        }
        return t;
    }

    /** Whether every effect of every payload lands on the caster (target "self"), so the delivery only carries it. */
    public static boolean onSelf(RelicGenome g, AxisPool pool) {
        boolean any = false;
        for (String p : g.payloads()) {
            var e = pool.get(AxisType.PAYLOAD, p).orElse(null);
            if (e == null || e.effects().isEmpty()) return false;
            for (EffectSpec s : e.effects()) {
                if (!"self".equals(s.params().get("target"))) return false;
                any = true;
            }
        }
        return any;
    }

    private static void add(Set<String> out, AxisPool pool, AxisType axis, String id) {
        pool.get(axis, id).ifPresent(e -> out.addAll(e.provides()));
    }
}
