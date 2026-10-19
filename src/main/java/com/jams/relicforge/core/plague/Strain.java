package com.jams.relicforge.core.plague;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A Contagion relic's plague as it stands (core.rite.ContagionRite): the tier of each symptom and each way to spread,
 * the points its hosts have earned and not yet spent, how many creatures it has taken in all, and (Mythic) whether
 * the pandemic is on. The relic's rite rolls where it starts ({@link #base}); from Fabled up the owner evolves it on the
 * relic panel, one tier at a time ({@link #evolve}). Saved per owner and relic (plague.StrainBook) as {@link #encode}.
 *
 * @param symptoms tiers 1..{@link PlagueRules#MAX_TIER} by symptom id (missing: tier 0)
 * @param vectors  tiers by way to spread
 * @param points   earned and not yet spent (fractions from a lone rite's bonus carry over)
 * @param infected creatures it has taken in all
 * @param pandemic Mythic: the pandemic is on
 */
public record Strain(Map<String, Integer> symptoms, Map<String, Integer> vectors, double points, int infected, boolean pandemic) {
    public Strain {
        symptoms = clean(symptoms);
        vectors = clean(vectors);
        points = Math.max(0, points);
        infected = Math.max(0, infected);
    }

    private static Map<String, Integer> clean(Map<String, Integer> m) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (m != null) {
            for (Map.Entry<String, Integer> e : m.entrySet()) {
                int t = e.getValue() == null ? 0 : Math.max(0, Math.min(PlagueRules.MAX_TIER, e.getValue()));
                if (t > 0) out.put(e.getKey(), t);
            }
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** The tier of a symptom or way to spread (0: it hasn't got it). */
    public int tier(String id) {
        Integer t = PlagueRules.symptom(id) ? symptoms.get(id) : vectors.get(id);
        return t == null ? 0 : t;
    }

    /** Points the next tier of {@code id} costs, or -1 at the top or for an unknown id. */
    public int nextCost(String id) {
        if (!PlagueRules.symptom(id) && !PlagueRules.vector(id)) return -1;
        return PlagueRules.cost(tier(id));
    }

    public boolean canEvolve(String id) {
        int c = nextCost(id);
        return c > 0 && points + 1e-9 >= c;
    }

    /** The strain with {@code id} one tier up, its cost paid; null if it can't afford it or is at the top. */
    public Strain evolve(String id) {
        if (!canEvolve(id)) return null;
        int c = nextCost(id);
        Map<String, Integer> s = new LinkedHashMap<>(symptoms), v = new LinkedHashMap<>(vectors);
        (PlagueRules.symptom(id) ? s : v).put(id, tier(id) + 1);
        return new Strain(s, v, points - c, infected, pandemic);
    }

    /** A new host was taken: {@code earned} more points (one, or more for a lone rite). */
    public Strain caught(double earned) {
        return new Strain(symptoms, vectors, points + Math.max(0, earned), infected + 1, pandemic);
    }

    public Strain withPandemic(boolean on) {
        return new Strain(symptoms, vectors, points, infected, on);
    }

    /** Points spent evolving it from {@code base}. */
    public int spentFrom(Strain base) {
        int s = 0;
        for (String id : PlagueRules.SYMPTOMS) s += PlagueRules.spent(base.tier(id), tier(id));
        for (String id : PlagueRules.VECTORS) s += PlagueRules.spent(base.tier(id), tier(id));
        return s;
    }

    /** Back to {@code base}, with half of what was spent evolving it refunded (rounded down); count and pandemic kept. */
    public Strain resetTo(Strain base) {
        return new Strain(base.symptoms, base.vectors, points + spentFrom(base) / 2, infected, pandemic);
    }

    /**
     * Keeps everything {@code base} has at least as high as it rolled (a strain saved before its relic was reforged, or
     * from an older version, never drops below what the rite gives).
     */
    public Strain atLeast(Strain base) {
        Map<String, Integer> s = new LinkedHashMap<>(symptoms), v = new LinkedHashMap<>(vectors);
        base.symptoms.forEach((k, t) -> s.merge(k, t, Math::max));
        base.vectors.forEach((k, t) -> v.merge(k, t, Math::max));
        return new Strain(s, v, points, infected, pandemic);
    }

    // --- text ---------------------------------------------------------------------------------------

    /** "rot:2,fever:1" for a map of tiers. */
    public static String tiers(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (b.length() > 0) b.append(',');
            b.append(e.getKey()).append(':').append(e.getValue());
        }
        return b.toString();
    }

    /** The reverse of {@link #tiers}, keeping only known ids. */
    public static Map<String, Integer> tiers(String s, boolean symptoms) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(",")) {
            int c = part.indexOf(':');
            String id = (c < 0 ? part : part.substring(0, c)).trim();
            if (symptoms ? !PlagueRules.symptom(id) : !PlagueRules.vector(id)) continue;
            int t = 1;
            if (c >= 0) {
                try {
                    t = Integer.parseInt(part.substring(c + 1).trim());
                } catch (NumberFormatException e) {
                    continue;
                }
            }
            out.merge(id, t, Math::max);
        }
        return out;
    }

    /** The strain a rite starts with (its {@code symptoms} and {@code vectors} params). */
    public static Strain base(String symptoms, String vectors) {
        return new Strain(tiers(symptoms, true), tiers(vectors, false), 0, 0, false);
    }

    public String encode() {
        return "s=" + tiers(symptoms) + ";v=" + tiers(vectors) + ";p=" + String.format(Locale.ROOT, "%.2f", points) + ";n=" + infected
                + ";x=" + (pandemic ? 1 : 0);
    }

    /** The reverse of {@link #encode}; anything unreadable comes back as {@code fallback}'s value. */
    public static Strain decode(String text, Strain fallback) {
        if (text == null || text.isEmpty()) return fallback;
        String s = null, v = null;
        double p = fallback.points;
        int n = fallback.infected;
        boolean x = fallback.pandemic;
        for (String part : text.split(";")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String k = part.substring(0, eq), val = part.substring(eq + 1);
            try {
                switch (k) {
                    case "s" -> s = val;
                    case "v" -> v = val;
                    case "p" -> p = Double.parseDouble(val);
                    case "n" -> n = Integer.parseInt(val);
                    case "x" -> x = val.equals("1");
                    default -> { }
                }
            } catch (NumberFormatException ignored) {
                // keep the fallback's
            }
        }
        return new Strain(s == null ? fallback.symptoms : tiers(s, true), v == null ? fallback.vectors : tiers(v, false), p, n, x);
    }
}
