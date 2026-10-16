package com.jams.relicforge.core.pocket;

import com.jams.relicforge.core.pocket.PocketFacets.Facet;
import com.jams.relicforge.core.pocket.PocketFacets.Part;
import com.jams.relicforge.core.relic.Rarity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Pocket's search: chips the player picked from the suggestions, plus whatever is typed. Every chip and every
 * typed term must match (AND). The typed grammar: {@code @fire} affinity or element, {@code #inferno} payload,
 * motif, modifier, role, delivery or form, {@code +cinders} affix, set or material, {@code rare+} a rarity floor,
 * {@code fabled} one rarity, {@code lv5+} a level floor, {@code kept} / {@code !kept}; any other word matches the
 * name or any part.
 */
public final class PocketQuery {
    public static final Set<Facet> AT = EnumSet.of(Facet.AFFINITY, Facet.ELEMENT);
    public static final Set<Facet> HASH = EnumSet.of(Facet.PAYLOAD, Facet.MOTIF, Facet.MODIFIER, Facet.ROLE, Facet.DELIVERY, Facet.FORM);
    public static final Set<Facet> PLUS = EnumSet.of(Facet.AFFIX, Facet.SET, Facet.MATERIAL);

    /** A chip: one facet, one exact part id. */
    public record Chip(Facet facet, String id, String label) {}

    private sealed interface Term permits Within, RarityAtLeast, RarityIs, LevelAtLeast, KeptIs, Text, Exact {}

    private record Within(Set<Facet> facets, String word) implements Term {}

    private record RarityAtLeast(int r) implements Term {}

    private record RarityIs(int r) implements Term {}

    private record LevelAtLeast(int l) implements Term {}

    private record KeptIs(boolean kept) implements Term {}

    private record Text(String word) implements Term {}

    private record Exact(Facet facet, String id) implements Term {}

    private final List<Term> terms = new ArrayList<>();

    private PocketQuery() {}

    public static PocketQuery of(List<Chip> chips, String typed) {
        PocketQuery q = new PocketQuery();
        for (Chip c : chips) q.terms.add(new Exact(c.facet(), c.id()));
        for (String raw : typed.trim().split("\\s+")) {
            String t = PocketFacets.norm(raw);
            if (t.isEmpty()) continue;
            q.terms.add(parse(t));
        }
        return q;
    }

    public boolean isEmpty() {
        return terms.isEmpty();
    }

    private static Term parse(String t) {
        char c = t.charAt(0);
        String rest = t.substring(1).trim();
        if (c == '@' && !rest.isEmpty()) return new Within(AT, rest);
        if (c == '#' && !rest.isEmpty()) return new Within(HASH, rest);
        if (c == '+' && !rest.isEmpty()) return new Within(PLUS, rest);
        if (t.equals("kept")) return new KeptIs(true);
        if (t.equals("!kept")) return new KeptIs(false);
        if (t.startsWith("lv")) {
            String n = t.substring(2).replace("+", "");
            try {
                return new LevelAtLeast(Integer.parseInt(n));
            } catch (NumberFormatException ignored) {
                // a word that happens to start with "lv"
            }
        }
        boolean floor = t.endsWith("+");
        String word = floor ? t.substring(0, t.length() - 1) : t;
        for (Rarity r : Rarity.values()) {
            if (r.id().equals(word)) return floor ? new RarityAtLeast(r.ordinal()) : new RarityIs(r.ordinal());
        }
        return new Text(t);
    }

    public boolean matches(PocketFacets f) {
        for (Term t : terms) if (!test(t, f)) return false;
        return true;
    }

    private static boolean test(Term t, PocketFacets f) {
        if (t instanceof Exact e) {
            for (Part p : f.of(e.facet())) if (p.id().equals(e.id())) return true;
            return false;
        }
        if (t instanceof Within w) {
            for (Facet k : w.facets()) for (Part p : f.of(k)) if (p.matches(w.word())) return true;
            return false;
        }
        if (t instanceof RarityAtLeast r) return f.rarity() >= r.r();
        if (t instanceof RarityIs r) return f.rarity() == r.r();
        if (t instanceof LevelAtLeast l) return f.level() >= l.l();
        if (t instanceof KeptIs k) return f.kept() == k.kept();
        String word = ((Text) t).word();
        if (PocketFacets.norm(f.name()).contains(word)) return true;
        for (List<Part> parts : f.parts().values()) for (Part p : parts) if (p.matches(word)) return true;
        return false;
    }

    /**
     * What a typed word could mean, for the drop-down: each facet part whose name holds the word, with how many
     * piles have it, most hits first, at most {@code max}. The plain-name reading is the caller's last row.
     */
    public static List<Suggestion> suggest(String typed, List<PocketFacets> piles, int max) {
        String word = PocketFacets.norm(typed);
        if (word.isEmpty() || "@#+".indexOf(word.charAt(0)) >= 0) return List.of();
        Map<String, Suggestion> found = new LinkedHashMap<>();
        for (PocketFacets f : piles) {
            for (Map.Entry<Facet, List<Part>> e : f.parts().entrySet()) {
                for (Part p : e.getValue()) {
                    if (!p.matches(word)) continue;
                    String key = e.getKey().id() + ":" + p.id();
                    Suggestion s = found.get(key);
                    found.put(key, new Suggestion(new Chip(e.getKey(), p.id(), p.label()), s == null ? 1 : s.hits() + 1));
                }
            }
        }
        List<Suggestion> out = new ArrayList<>(found.values());
        out.sort(Comparator.comparingInt((Suggestion s) -> -s.hits()).thenComparing(s -> s.chip().facet().ordinal())
                .thenComparing(s -> s.chip().label()));
        return out.size() > max ? out.subList(0, max) : out;
    }

    public record Suggestion(Chip chip, int hits) {}
}
