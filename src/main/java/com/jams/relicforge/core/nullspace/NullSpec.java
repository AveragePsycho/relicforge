package com.jams.relicforge.core.nullspace;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Nullspace rite's numbers as the runtime reads them (rf445, {@link com.jams.relicforge.core.rite.NullspaceRite}).
 *
 * @param field         whether the relic carries the field (its cast toggles it: the {@code null_field} delivery)
 * @param radius        the field's reach, blocks from your chest
 * @param inner         the edge nothing coming at you crosses: where approach is stopped dead
 * @param slow          how much of an approach is taken away right at the inner edge (0 to 1)
 * @param blunt         share taken off a blow struck at you from inside the field
 * @param hush          how many kinds of thing the relic's Hush keeps
 * @param know          stops it takes for the field to know a kind
 * @param points        pull and push points that may stand at once (0 below Fabled)
 * @param pointRadius   a point's reach
 * @param pointSeconds  how long a point stands
 * @param pointCost     Mana a point costs
 * @param erase         Mythic: a pull and a push point placed together fuse into an erasure
 * @param refract       the refraction motif: your own shots bend round your points
 * @param poiseSeconds  seconds an unbroken field takes to reach full poise
 * @param poiseDiscount share of the field's upkeep full poise takes off
 * @param chance        for a relic whose hits open points (not a field): the chance a hit does
 */
public record NullSpec(boolean field, double radius, double inner, double slow, double blunt, int hush, int know,
                       int points, double pointRadius, int pointSeconds, double pointCost, boolean erase, boolean refract,
                       double poiseSeconds, double poiseDiscount, double chance) {

    public static NullSpec of(Rite rite) {
        return new NullSpec(rite.trigger().equals(Rite.CAST), rite.num("radius", 4), NullRules.INNER, rite.num("slow", 0.85),
                rite.num("blunt", 0.2), rite.integer("hush", 6), rite.integer("know", NullRules.KNOW), rite.integer("points", 0),
                rite.num("point_radius", 6), rite.integer("point_seconds", 6), rite.num("point_cost", 6), rite.integer("erase", 0) > 0,
                rite.integer("refract", 0) > 0, rite.num("poise", NullRules.POISE_SECONDS), rite.num("poise_discount", 0.6),
                rite.num("chance", 0.15));
    }
}
