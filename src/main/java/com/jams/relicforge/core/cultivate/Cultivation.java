package com.jams.relicforge.core.cultivate;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a Cultivation relic's bearer stands (core.rite.CultivationRite), kept on its stack: the qi gathered toward the
 * next breakthrough, the realm, the path walked, the readied technique, and whether they have ascended. Pure and
 * immutable.
 *
 * <p>The rules:
 * <ul>
 *   <li>Qi fills toward the next realm's {@link #need}; it holds there until a breakthrough.</li>
 *   <li>A breakthrough is a tribulation of {@link #strikes} lightning strikes; surviving it raises the realm and spends
 *       the qi, failing it (dying, fleeing) loses half the qi.</li>
 *   <li>The first path is free; walking another costs all the qi gathered.</li>
 *   <li>A Mythic relic at the top realm with full qi may ascend instead.</li>
 * </ul>
 */
public record Cultivation(double qi, int realm, String path, String readied, boolean ascended) {

    public static final Cultivation EMPTY = new Cultivation(0, 0, "", Technique.QI_PALM.id(), false);

    public Cultivation {
        qi = Math.max(0, qi);
        realm = Math.max(0, Math.min(CultivateSpec.TOP, realm));
        path = path == null || CultivatePath.byId(path) == null ? "" : path;
        readied = readied == null || Technique.byId(readied) == null ? Technique.QI_PALM.id() : readied;
    }

    /** Qi to break through out of {@code realm}. */
    public static int need(int realm) {
        return (int) Math.round(100 * Math.pow(1.6, realm));
    }

    public int need() {
        return need(realm);
    }

    public CultivatePath walked() {
        return CultivatePath.byId(path);
    }

    /** Fitted to {@code spec}: no realm past its cap, qi no more than the next breakthrough takes. */
    public Cultivation fitted(CultivateSpec spec) {
        int r = Math.min(realm, spec.cap());
        boolean asc = ascended && spec.mythic() && r >= CultivateSpec.TOP;
        Cultivation c = new Cultivation(Math.min(qi, need(r)), r, path, readied, asc);
        Technique t = Technique.byId(c.readied);
        return t != null && t.opens(c.realm, c.walked()) ? c : c.withReadied(Technique.QI_PALM);
    }

    /** {@code amount} qi gathered (the relic's multiplier on it), up to the next breakthrough's need. */
    public Cultivation gain(double amount, CultivateSpec spec) {
        if (amount <= 0 || ascended) return this;
        return new Cultivation(Math.min(need(), qi + amount * spec.qi()), realm, path, readied, ascended);
    }

    /** Whether the qi is full and a breakthrough (or the ascension) may be tried. */
    public boolean ready(CultivateSpec spec) {
        if (ascended || qi < need()) return false;
        return realm < spec.cap() || ascending(spec);
    }

    /** Whether the next breakthrough is the ascension. */
    public boolean ascending(CultivateSpec spec) {
        return spec.mythic() && realm >= CultivateSpec.TOP && !ascended;
    }

    /** Strikes the next tribulation brings. */
    public int strikes(CultivateSpec spec) {
        return ascending(spec) ? CultivateSpec.ASCENSION_STRIKES : 3 + realm;
    }

    /** The tribulation survived: one realm up (or ascended), the qi spent. */
    public Cultivation brokeThrough(CultivateSpec spec) {
        if (ascending(spec)) return new Cultivation(0, realm, path, readied, true);
        return new Cultivation(0, Math.min(spec.cap(), realm + 1), path, readied, false);
    }

    /** The tribulation failed: half the qi lost. */
    public Cultivation failed() {
        return new Cultivation(qi * 0.5, realm, path, readied, ascended);
    }

    /** Walking {@code p}: free the first time, all the qi after; the same path again is nothing. */
    public Cultivation withPath(CultivatePath p) {
        if (p == null || p.id().equals(path)) return this;
        Cultivation c = new Cultivation(path.isEmpty() ? qi : 0, realm, p.id(), readied, ascended);
        Technique t = Technique.byId(readied);
        return t != null && t.opens(realm, p) ? c : c.withReadied(Technique.QI_PALM);
    }

    public Cultivation withReadied(Technique t) {
        return new Cultivation(qi, realm, path, t.id(), ascended);
    }

    public Technique readiedTechnique() {
        return Technique.byId(readied);
    }

    /** The techniques known now. */
    public List<Technique> techniques() {
        List<Technique> out = new ArrayList<>();
        for (Technique t : Technique.values()) if (t.opens(realm, walked())) out.add(t);
        return out;
    }

    // --- what the realm gives the body -------------------------------------------------------------------------

    /**
     * What realm and path give: extra health (points), armour, toughness, knockback resistance (0-1), and shares more
     * blow damage, swing speed, walking speed and technique damage.
     */
    public record Gains(double health, double armor, double toughness, double knockback, double damage, double swing, double speed,
                        double technique) {
        public static final Gains NONE = new Gains(0, 0, 0, 0, 0, 0, 0, 0);
    }

    public Gains gains(CultivateSpec spec) {
        if (realm <= 0) return Gains.NONE;
        double k = spec.boost() * (ascended ? 1.25 : 1);
        double r = realm;
        CultivatePath p = walked();
        double health = 2 * r, armor = 0, tough = 0, kb = 0, damage = 0.02 * r, swing = 0, speed = 0.01 * r, tech = 0.03 * r;
        if (p == CultivatePath.BODY) {
            health += 2 * r;
            armor = r;
            tough = 0.5 * r;
            kb = 0.03 * r;
        } else if (p == CultivatePath.SWORD) {
            damage += 0.04 * r;
            swing = 0.03 * r;
        } else if (p == CultivatePath.SPIRIT) {
            speed += 0.02 * r;
            tech += 0.05 * r;
        }
        return new Gains(health * k, armor * k, tough * k, Math.min(0.6, kb * k), damage * k, swing * k, speed * k, tech * k);
    }

    // --- saving --------------------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("qi", Math.round(qi * 100) / 100.0);
        m.put("realm", (double) realm);
        if (!path.isEmpty()) m.put("path", path);
        m.put("readied", readied);
        if (ascended) m.put("ascended", true);
        return Json.write(m);
    }

    public static Cultivation fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            return new Cultivation(m.get("qi") instanceof Number n ? n.doubleValue() : 0, m.get("realm") instanceof Number n ? n.intValue() : 0,
                    m.get("path") instanceof String s ? s : "", m.get("readied") instanceof String s ? s : "", Boolean.TRUE.equals(m.get("ascended")));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
