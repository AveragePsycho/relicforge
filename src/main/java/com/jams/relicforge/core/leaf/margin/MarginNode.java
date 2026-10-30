package com.jams.relicforge.core.leaf.margin;

import java.util.Map;

/**
 * One place on the Margin (New Leaf depth pass, 2026-10-29, Jams all A): a Stroke on the road, a Gloss, a Hand, a
 * Rubric, a Seal, a Well (Inkstone socket), a Binding (Quire socket), an Incipit (where a player starts writing), or a
 * place a Quire grafts on beyond its Binding.
 *
 * @param index  its place in {@link MarginWeb#nodes()}
 * @param key    stable save key ("s.might.spine.2", "g.iron_palm", "r.one_well", "incipit.might")
 * @param kind   what it is
 * @param sector 0-5 (Might, Finesse, Vitality, Intellect, Spirit, Resolve), -1 for the hub and the Gutter
 * @param x      page position (web units, the Gutter at 0,0)
 * @param y      page position
 * @param stats  what a lit Stroke gives (empty for the other kinds: their effects live in {@link MarginContent})
 */
public record MarginNode(int index, String key, Kind kind, int sector, double x, double y, Map<String, Double> stats) {
    public enum Kind {
        INCIPIT, STROKE, GLOSS, HAND, RUBRIC, SEAL, WELL, BINDING,
        /** A Quire's grafted Stroke and notable Gloss: there only while a Quire big enough is stitched in their Binding. */
        GRAFT, GRAFT_GLOSS;

        /** Rubrics and Seals: rule changes, held under the page's keystone cap. */
        public boolean keystone() {
            return this == RUBRIC || this == SEAL;
        }
    }

    /** The content id after the kind prefix ("iron_palm" for "g.iron_palm"). */
    public String id() {
        int dot = key.indexOf('.');
        return dot < 0 ? key : key.substring(dot + 1);
    }
}
