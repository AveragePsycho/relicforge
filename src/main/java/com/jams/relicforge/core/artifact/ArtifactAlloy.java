package com.jams.relicforge.core.artifact;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A named alloy (rf490): a mix of materials in the right shares that takes a name and a property of its own
 * ({@link ArtifactProperty}). Nothing in game says what the recipes are: a smith finds one by trying, and the piece's
 * name says they did. File: {@code relicforge/artifact/alloy/<id>.json}.
 *
 * @param parts one per material in the mix, the base metal's included; a clutch of a named alloy has exactly as many
 *              materials as it has parts, each fitting a different part
 * @param words what the alloy is called on a piece ("Rose Gold"), in place of its base metal's word
 * @param tint  the alloy's own colour, the stripes on a piece drawn in it
 */
public record ArtifactAlloy(String id, String name, List<Part> parts, ArtifactProperty property, List<String> words, int tint) {
    public ArtifactAlloy {
        parts = List.copyOf(parts);
        words = List.copyOf(words);
    }

    /**
     * One material slot of the recipe.
     *
     * @param materials material ids, or "#set" for any material of that set ("#facsimile")
     * @param min       the least share of the clutch it may be (0..1)
     * @param max       the most
     */
    public record Part(List<String> materials, double min, double max) {
        public Part {
            materials = List.copyOf(materials);
        }

        public boolean fits(ArtifactMaterial m, double share) {
            if (share < min - 1e-9 || share > max + 1e-9) return false;
            return takes(m);
        }

        /** Whether this slot takes the material at all, whatever its share. */
        public boolean takes(ArtifactMaterial m) {
            for (String s : materials) {
                if (s.startsWith("#") ? s.substring(1).equals(m.set()) : s.equals(m.id())) return true;
            }
            return false;
        }

        /** How exactly it names its materials: an id counts more than a whole set. */
        int exactness() {
            int n = 0;
            for (String s : materials) n += s.startsWith("#") ? 1 : 4;
            return n / Math.max(1, materials.size());
        }
    }

    /** Whether a clutch of these materials at these shares (same order) makes this alloy. */
    public boolean matches(List<ArtifactMaterial> materials, List<Double> shares) {
        if (materials.size() != parts.size() || shares.size() != materials.size()) return false;
        return assign(materials, shares, 0, new boolean[parts.size()]);
    }

    /** Whether these materials would make this alloy at some shares: a near miss when {@link #matches} says no. */
    public boolean suits(List<ArtifactMaterial> materials) {
        if (materials.size() != parts.size()) return false;
        return suit(materials, 0, new boolean[parts.size()]);
    }

    private boolean suit(List<ArtifactMaterial> materials, int i, boolean[] used) {
        if (i == materials.size()) return true;
        for (int p = 0; p < parts.size(); p++) {
            if (used[p] || !parts.get(p).takes(materials.get(i))) continue;
            used[p] = true;
            if (suit(materials, i + 1, used)) return true;
            used[p] = false;
        }
        return false;
    }

    private boolean assign(List<ArtifactMaterial> materials, List<Double> shares, int i, boolean[] used) {
        if (i == materials.size()) return true;
        for (int p = 0; p < parts.size(); p++) {
            if (used[p] || !parts.get(p).fits(materials.get(i), shares.get(i))) continue;
            used[p] = true;
            if (assign(materials, shares, i + 1, used)) return true;
            used[p] = false;
        }
        return false;
    }

    /** How exact a recipe it is: the most exact one a clutch matches is the one it makes. */
    public int exactness() {
        int n = 0;
        for (Part p : parts) n += p.exactness();
        return n;
    }

    /** The named alloy a clutch makes, or null: the most exact recipe that matches, then the first by id. */
    public static ArtifactAlloy find(List<ArtifactAlloy> alloys, List<ArtifactMaterial> materials, List<Double> shares) {
        ArtifactAlloy best = null;
        for (ArtifactAlloy a : alloys) {
            if (!a.matches(materials, shares)) continue;
            if (best == null || a.exactness() > best.exactness()) best = a;
        }
        return best;
    }

    /** Every material id a recipe could take, with the pool's sets opened out (for the guide). */
    public List<String> materialIds(Map<String, ArtifactMaterial> pool) {
        List<String> out = new ArrayList<>();
        for (Part p : parts) {
            for (String s : p.materials()) {
                if (!s.startsWith("#")) {
                    if (!out.contains(s)) out.add(s);
                    continue;
                }
                for (ArtifactMaterial m : pool.values()) if (m.set().equals(s.substring(1)) && !out.contains(m.id())) out.add(m.id());
            }
        }
        return out;
    }
}
