package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Assemblies Q7 A: strain. Every rune adds some; opposed runes on touching parts (the same part, or a part and the one
 * it hangs off) add more; loose seats and scavenged parts add a little. The frame's rank sets the budget. Over it the
 * piece still works but misfires (it sputters, smokes, the barrel glows); far over it, the part that strains most can
 * crack and lose its runes. Nothing is told in text: the bench's gauge and the piece itself are the tells.
 */
public record Strain(double total, double budget, Map<String, Double> bySlot, String worst) {
    public static final double RUNE = 1.0;
    public static final double BROKEN_RUNE = 0.5;
    public static final double OPPOSED = 1.5;
    public static final double SCAVENGED = 0.5;
    /** Over this share of the budget a shot can crack the part that strains most. */
    public static final double CRACK_OVER = 1.5;

    public static double budget(Rarity r, FrameSize size) {
        int base = switch (r) {
            case COMMON -> 3;
            case UNCOMMON -> 4;
            case RARE -> 6;
            case FABLED -> 8;
            case MYTHIC -> 11;
        };
        return base + size.budget;
    }

    public static Strain of(Assembly a) {
        Map<String, Double> by = new LinkedHashMap<>();
        for (Map.Entry<String, Part> e : a.parts().entrySet()) {
            Part p = e.getValue();
            double s = 0;
            for (Cut c : p.runes()) s += c.broken() ? BROKEN_RUNE : RUNE;
            if (p.seat() != null) s += p.seat().strain;
            if (p.scavenged()) s += SCAVENGED;
            for (int i = 0; i < p.runes().size(); i++)
                for (int j = i + 1; j < p.runes().size(); j++)
                    if (Runes.opposed(p.runes().get(i).rune(), p.runes().get(j).rune())) s += OPPOSED;
            Part up = a.parent(e.getKey());
            if (up != null) for (Cut c : p.runes()) for (Cut d : up.runes()) if (Runes.opposed(c.rune(), d.rune())) s += OPPOSED;
            if (p.kind() == PartKind.SEAT && EnchantSeat.clashes(p)) s += budget(a.rank(), a.size());
            by.put(e.getKey(), s);
        }
        double total = 0, top = -1;
        String worst = "";
        for (Map.Entry<String, Double> e : by.entrySet()) {
            total += e.getValue();
            if (e.getValue() > top) {
                top = e.getValue();
                worst = e.getKey();
            }
        }
        return new Strain(total, budget(a.rank(), a.size()), by, worst);
    }

    /** Strain as a share of the budget (1 = at the budget). */
    public double ratio() {
        return budget <= 0 ? 0 : total / budget;
    }

    public boolean over() {
        return total > budget + 1e-9;
    }

    /** The chance a shot (blow, spray tick) misfires: none within budget, rising to half far over it. */
    public double misfire() {
        return over() ? Math.min(0.5, (ratio() - 1) * 0.6) : 0;
    }

    /** The chance a shot cracks the part that strains most, once far over budget. */
    public double crack() {
        return ratio() > CRACK_OVER ? Math.min(0.05, (ratio() - CRACK_OVER) * 0.02) : 0;
    }
}
