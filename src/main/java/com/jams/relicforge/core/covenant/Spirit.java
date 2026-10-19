package com.jams.relicforge.core.covenant;

import com.jams.relicforge.core.summon.Remains;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One spirit in a covenant (rf446): a creature that lost a taming trial to you and chose to stay. Unlike a thrall it
 * is someone: it has a name, keeps its wounds between callings, grows its bond as it fights beside you, and when it
 * dies it is gone for good.
 *
 * @param id      its number within its covenant (never reused)
 * @param epithet the name it took ("Briar")
 * @param remains what it was, as necromancy keeps it: its kind, size, habitat and (a Facsimile's, or a fused
 *                spirit's) body
 * @param kin     a fused spirit's second kind, as a translation key ("" for one tamed in a trial)
 * @param traits  what it is good at ({@link SpiritTraits})
 * @param bond    bond earned fighting beside you ({@link #level()})
 * @param vigour  the share of its health it has (wounds carry over between callings and mend in the relic)
 * @param fused   how many fusions made it (0: tamed in a trial)
 */
public record Spirit(int id, String epithet, Remains remains, String kin, List<String> traits, double bond, double vigour, int fused) {

    /** Bond needed for each bond level (index = level). */
    public static final int[] LEVELS = {0, 20, 50, 100, 170, 260, 380, 530, 720, 950, 1250};
    public static final int MAX_LEVEL = LEVELS.length - 1;
    /** Each bond level adds this share to its health and attack. */
    public static final double PER_LEVEL = 0.06;

    public Spirit {
        epithet = epithet == null ? "" : epithet;
        kin = kin == null ? "" : kin;
        traits = List.copyOf(traits);
        bond = Math.max(0, bond);
        vigour = Math.max(0, Math.min(1, vigour));
        fused = Math.max(0, fused);
    }

    /** Its bond level, 0 to {@link #MAX_LEVEL}. */
    public int level() {
        int l = 0;
        while (l < MAX_LEVEL && bond >= LEVELS[l + 1]) l++;
        return l;
    }

    /** How far it is through its current bond level, 0 to 1 (1 at the top). */
    public double toNext() {
        int l = level();
        if (l >= MAX_LEVEL) return 1;
        return (bond - LEVELS[l]) / (double) (LEVELS[l + 1] - LEVELS[l]);
    }

    /** Its health and attack multiplier from its bond. */
    public double bondScale() {
        return 1 + PER_LEVEL * level();
    }

    public Spirit withBond(double b) {
        return new Spirit(id, epithet, remains, kin, traits, b, vigour, fused);
    }

    public Spirit withVigour(double v) {
        return new Spirit(id, epithet, remains, kin, traits, bond, v, fused);
    }

    public Spirit withTraits(List<String> t) {
        return new Spirit(id, epithet, remains, kin, t, bond, vigour, fused);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("epithet", epithet);
        m.put("remains", remains.toMap());
        if (!kin.isEmpty()) m.put("kin", kin);
        m.put("traits", new ArrayList<Object>(traits));
        m.put("bond", bond);
        m.put("vigour", vigour);
        if (fused > 0) m.put("fused", fused);
        return m;
    }

    public static Spirit fromMap(Map<?, ?> m) {
        List<String> traits = new ArrayList<>();
        if (m.get("traits") instanceof List<?> l) for (Object o : l) if (o instanceof String s && SpiritTraits.ALL.contains(s)) traits.add(s);
        Remains r = m.get("remains") instanceof Map<?, ?> rm ? Remains.fromMap(rm) : Remains.fromMap(Map.of());
        return new Spirit(num(m, "id", 0).intValue(), m.get("epithet") instanceof String s ? s : "", r,
                m.get("kin") instanceof String k ? k : "", traits, num(m, "bond", 0).doubleValue(), num(m, "vigour", 1).doubleValue(),
                num(m, "fused", 0).intValue());
    }

    private static Number num(Map<?, ?> m, String k, double fallback) {
        return m.get(k) instanceof Number n ? n : fallback;
    }
}
