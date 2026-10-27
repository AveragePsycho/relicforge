package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The sundry pool (S2 A): the relic axis entries that make sense without a Spatial Core behind them, so a sundry is rolled
 * by the ordinary relic generator from a narrower pool. Default rules decide most of it; any entry file can add
 * {@code "sundry": false} (never on a sundry), {@code "sundry": true} (on one even where the rules say no) and
 * {@code "sundry_weight": 12} (its weight on sundries).
 *
 * <p>Out by default: cornerstone rites ({@code rite_cast}), Stamina arts ({@code martial}, S9 A), toggles, presses a held
 * item can't make (kits, aims, holds, sneak moves), data resources, boons that need the client or the core (a ration's boon
 * is lent like a choir's, so only the server-side ones), and triggers no armed fuse hears.
 */
public final class SundryPool {
    private SundryPool() {}

    /** Delivery tags that need a Spatial Core seat, Stamina arts or a toggle. */
    public static final Set<String> DELIVERY_OUT = Set.of("rite_cast", "martial", "toggle", "sneak_bound", "warband_cast", "wielded");
    /** Deliveries that turn you into something or ride something: they keep state a sundry has nowhere to hold. */
    public static final Set<String> DELIVERY_DENY = Set.of("possession", "metamorph", "exosuit", "self_transform", "siege_engine",
            "manifest", "dreamwalk", "domain_expansion", "fold", "looking_glass", "mimic", "covenant", "cultivate", "umbral",
            "survey", "world_shaper", "waymark", "kinesis", "orbiting_constructs", "familiar", "doppelganger");
    /** Payload tags that need a seat (a realm, a rite, a stance held between casts). */
    public static final Set<String> PAYLOAD_OUT = Set.of("realm", "rite", PressRules.SNEAK_MOVE_TAG, "stance");
    /** Boons a ration can lend for a while: the ones the server applies from a lent loadout (BoonService's choir side). */
    public static final Set<String> RATION_BOONS = Set.of("swiftness", "stride", "long_reach", "bulwark", "night_sight", "gills",
            "fireproof", "magnetism", "lantern");
    /** What an armed fuse hears (the moments gear rules hear too, ArtifactRules.fire). */
    public static final Set<String> FUSE_EVENTS = Set.of("struck", "low_health", "landing", "sprint_start", "dodge");

    /** A datapack's say on one entry: in or out (null to leave it to the rules), and its weight on sundries (0 for its own). */
    public record Override(Boolean in, int weight) {}

    /** "axis/id" of every entry file that has a "sundry" or "sundry_weight" line. */
    public static Map<String, Override> overrides(List<PoolLoader.RawFile> files) {
        Map<String, Override> out = new LinkedHashMap<>();
        for (PoolLoader.RawFile f : files) {
            String path = f.path();
            int slash = path.indexOf('/');
            if (slash < 0 || !path.endsWith(".json") || !f.text().contains("\"sundry")) continue;
            AxisType axis = AxisJson.axisOfFolder(path.substring(0, slash));
            if (axis == null) continue;
            String name = path.substring(slash + 1, path.length() - 5);
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            Map<String, Object> j;
            try {
                j = Json.parseObject(f.text());
            } catch (RuntimeException e) {
                continue; // PoolLoader reports it
            }
            Boolean in = j.get("sundry") instanceof Boolean b ? b : null;
            int w = j.get("sundry_weight") instanceof Number n ? Math.max(0, n.intValue()) : 0;
            if (in != null || w > 0) out.put(axis.id() + "/" + id, new Override(in, w));
        }
        return out;
    }

    /** {@code full} narrowed to what sundries may roll, in the same order (so rolls stay seeded). */
    public static AxisPool of(AxisPool full, Map<String, Override> overrides) {
        AxisPool out = new AxisPool();
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : full.entries(axis)) {
                Override o = overrides.getOrDefault(axis.id() + "/" + e.id(), new Override(null, 0));
                boolean in = o.in() != null ? o.in() : allowed(e);
                if (!in) continue;
                out.add(o.weight() > 0 && o.weight() != e.weight() ? reweigh(e, o.weight()) : e);
            }
        }
        return out;
    }

    public static AxisPool of(AxisPool full) {
        return of(full, Collections.emptyMap());
    }

    /** The default rules for one entry. */
    public static boolean allowed(AxisEntry e) {
        return switch (e.axis()) {
            case DELIVERY -> Collections.disjoint(e.provides(), DELIVERY_OUT) && !DELIVERY_DENY.contains(e.id());
            case PAYLOAD -> Collections.disjoint(e.provides(), PAYLOAD_OUT) && !PressRules.pressed(e.effects())
                    && !mentionsResource(e);
            case BOON -> RATION_BOONS.contains(e.id());
            case TRIGGER -> FUSE_EVENTS.contains(eventOf(e));
            case RESOURCE -> false;
            default -> true;
        };
    }

    /** What a trigger entry answers: its settings' "on", else its own id (a built-in trigger). */
    static String eventOf(AxisEntry e) {
        return e.trigger().isEmpty() || e.trigger().on().isEmpty() ? e.id() : e.trigger().on();
    }

    /** A payload that gains or spends a data resource (heat, blood...): those live in the core. */
    private static boolean mentionsResource(AxisEntry e) {
        for (var s : e.effects()) if (s.params().containsKey("resource")) return true;
        return false;
    }

    private static AxisEntry reweigh(AxisEntry e, int weight) {
        return new AxisEntry(e.id(), e.axis(), weight, e.minRarity(), e.provides(), e.requiresAny(), e.excludes(), e.words(),
                e.effects(), e.rules(), e.description(), e.projectile(), e.element(), e.tweaks(), e.boon(), e.resource(),
                e.settings(), e.trigger(), e.conjure(), e.origin());
    }
}
