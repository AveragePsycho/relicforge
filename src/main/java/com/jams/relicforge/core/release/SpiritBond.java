package com.jams.relicforge.core.release;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Release relic has won from its spirit (core.rite.ReleaseRite): the highest stage learned, the duels won and
 * lost, the techniques each stage has taught, which ones its presses use, and when the spirit will fight again. It is
 * the relic's own collection, kept on its stack as JSON, so it travels with the relic. Immutable.
 *
 * @param learned   the highest stage learned (0 sealed, 1 the Release, 2 the Full Release, 3 Union)
 * @param release   techniques the Release has taught, in the order learned
 * @param full      the Full Release's
 * @param union     Union's
 * @param primary   the Release's cast technique ("" for its first)
 * @param secondary the Release's sneak-cast technique ("" for none: sneak-cast seals the blade)
 * @param fullPick  the Full Release's cast technique ("" for its first)
 * @param restUntil game time the spirit will fight again after beating you
 */
public record SpiritBond(int learned, int wins, int losses, List<String> release, List<String> full, List<String> union,
                         String primary, String secondary, String fullPick, long restUntil) {
    public static final SpiritBond NEW = new SpiritBond(0, 0, 0, List.of(), List.of(), List.of(), "", "", "", 0);

    public SpiritBond {
        learned = Math.max(0, Math.min(ReleaseRules.UNION, learned));
        release = List.copyOf(release);
        full = List.copyOf(full);
        union = List.copyOf(union);
        primary = primary == null ? "" : primary;
        secondary = secondary == null ? "" : secondary;
        fullPick = fullPick == null ? "" : fullPick;
    }

    /** Whether the spirit has told you its name (you've beaten it once). */
    public boolean named() {
        return wins > 0;
    }

    public List<String> techniques(int stage) {
        return switch (stage) {
            case ReleaseRules.RELEASE -> release;
            case ReleaseRules.FULL -> full;
            case ReleaseRules.UNION -> union;
            default -> List.of();
        };
    }

    /** The Release's cast technique. */
    public String primaryArt() {
        return release.contains(primary) ? primary : release.isEmpty() ? "" : release.get(0);
    }

    /** The Release's sneak-cast technique, or "" (sneak-cast seals). */
    public String secondaryArt() {
        return release.contains(secondary) && !secondary.equals(primaryArt()) ? secondary : "";
    }

    public String fullArt() {
        return full.contains(fullPick) ? fullPick : full.isEmpty() ? "" : full.get(0);
    }

    public String unionArt() {
        return union.isEmpty() ? "" : union.get(0);
    }

    public boolean resting(long now) {
        return now < restUntil;
    }

    /**
     * The stage a spar would teach another technique of: the highest learned one with a slot free and something left
     * to learn, or 0 for none.
     */
    public int sparStage(boolean alone) {
        for (int s = learned; s >= ReleaseRules.RELEASE; s--) {
            List<String> have = techniques(s);
            if (have.size() < ReleaseRules.slots(s, alone) && have.size() < ReleaseRules.arts(s).size()) return s;
        }
        return 0;
    }

    /**
     * After beating the spirit at {@code stage}: a new stage is learned with {@code first} (the rite's own technique for
     * it), or a spar teaches one more of the stage's techniques, picked from what's left by the relic's seed and the
     * duels won so far.
     */
    public SpiritBond won(int stage, String first, long seed, boolean alone) {
        List<String> have = new ArrayList<>(techniques(stage));
        int nowLearned = learned;
        if (stage > learned) {
            nowLearned = stage;
            if (!have.contains(first) && !first.isEmpty()) have.add(first);
        } else {
            List<String> left = new ArrayList<>();
            for (String a : ReleaseRules.arts(stage)) if (!have.contains(a)) left.add(a);
            if (!left.isEmpty() && have.size() < ReleaseRules.slots(stage, alone)) {
                have.add(new SeededRandom(seed ^ (0x5EA1L * (wins + 1))).fork("spar:" + stage).pick(left));
            }
        }
        return with(stage, have, nowLearned, wins + 1, losses, restUntil);
    }

    /** After the spirit beat you: it rests until {@code until}. */
    public SpiritBond lost(long until) {
        return new SpiritBond(learned, wins, losses + 1, release, full, union, primary, secondary, fullPick, until);
    }

    public SpiritBond withPrimary(String art) {
        return new SpiritBond(learned, wins, losses, release, full, union, art, secondary.equals(art) ? "" : secondary, fullPick, restUntil);
    }

    public SpiritBond withSecondary(String art) {
        return new SpiritBond(learned, wins, losses, release, full, union, primary, art, fullPick, restUntil);
    }

    public SpiritBond withFull(String art) {
        return new SpiritBond(learned, wins, losses, release, full, union, primary, secondary, art, restUntil);
    }

    private SpiritBond with(int stage, List<String> arts, int learned, int wins, int losses, long rest) {
        return new SpiritBond(learned, wins, losses, stage == ReleaseRules.RELEASE ? arts : release, stage == ReleaseRules.FULL ? arts : full,
                stage == ReleaseRules.UNION ? arts : union, primary, secondary, fullPick, rest);
    }

    // --- saving -------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("learned", (double) learned);
        m.put("wins", (double) wins);
        m.put("losses", (double) losses);
        m.put("release", release);
        m.put("full", full);
        m.put("union", union);
        m.put("primary", primary);
        m.put("secondary", secondary);
        m.put("fullPick", fullPick);
        m.put("rest", (double) restUntil);
        return Json.write(m);
    }

    public static SpiritBond fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            return new SpiritBond(num(m, "learned"), num(m, "wins"), num(m, "losses"), strings(m.get("release"), ReleaseRules.RELEASE_ARTS),
                    strings(m.get("full"), ReleaseRules.FULL_ARTS), strings(m.get("union"), ReleaseRules.UNION_ARTS),
                    str(m, "primary"), str(m, "secondary"), str(m, "fullPick"),
                    m.get("rest") instanceof Number n ? n.longValue() : 0L);
        } catch (RuntimeException e) {
            return NEW;
        }
    }

    private static int num(Map<String, Object> m, String key) {
        return m.get(key) instanceof Number n ? n.intValue() : 0;
    }

    private static String str(Map<String, Object> m, String key) {
        return m.get(key) instanceof String s ? s : "";
    }

    /** Only techniques that stage can teach (a pack or an older version can't smuggle in another art). */
    private static List<String> strings(Object o, List<String> allowed) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object v : l) if (v instanceof String s && allowed.contains(s) && !out.contains(s)) out.add(s);
        return out;
    }
}
