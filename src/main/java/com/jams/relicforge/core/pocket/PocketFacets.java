package com.jams.relicforge.core.pocket;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the Pocket's search can know about one pile: its name, rarity, level, Kept flag, and the parts it is made of
 * (a shard's affinities, a relic's elements, payloads and motifs, an artifact's affixes and set...), each by id and
 * by the name the tooltips show, so a search works in any language.
 */
public record PocketFacets(String name, int rarity, int level, boolean kept, Map<Facet, List<Part>> parts) {
    /** The kinds of part a search can name; {@link #sigil} is what a typed term starts with to mean it. */
    public enum Facet {
        AFFINITY('@'), ELEMENT('@'),
        PAYLOAD('#'), MOTIF('#'), MODIFIER('#'), ROLE('#'), DELIVERY('#'), FORM('#'),
        AFFIX('+'), SET('+'), MATERIAL('+');

        public final char sigil;

        Facet(char sigil) {
            this.sigil = sigil;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Part(String id, String label) {
        boolean matches(String word) {
            return norm(id).contains(word) || norm(label).contains(word);
        }
    }

    public PocketFacets {
        name = name == null ? "" : name;
        EnumMap<Facet, List<Part>> copy = new EnumMap<>(Facet.class);
        if (parts != null) parts.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        parts = copy;
    }

    public List<Part> of(Facet f) {
        return parts.getOrDefault(f, List.of());
    }

    /** Lower-case, with underscores and dashes read as spaces, so "flame_imbue" and "Flame Imbue" meet. */
    public static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ').trim();
    }

    public static Builder builder(String name) {
        return new Builder(name);
    }

    public static final class Builder {
        private final String name;
        private int rarity = -1, level;
        private boolean kept;
        private final EnumMap<Facet, List<Part>> parts = new EnumMap<>(Facet.class);

        Builder(String name) {
            this.name = name;
        }

        public Builder rarity(int r) {
            rarity = r;
            return this;
        }

        public Builder level(int l) {
            level = l;
            return this;
        }

        public Builder kept(boolean k) {
            kept = k;
            return this;
        }

        public Builder add(Facet f, String id, String label) {
            if (id == null || id.isEmpty()) return this;
            parts.computeIfAbsent(f, k -> new ArrayList<>()).add(new Part(id, label == null || label.isEmpty() ? id : label));
            return this;
        }

        public PocketFacets build() {
            return new PocketFacets(name, rarity, level, kept, parts);
        }
    }
}
