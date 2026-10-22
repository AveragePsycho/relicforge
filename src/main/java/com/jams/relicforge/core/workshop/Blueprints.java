package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Blueprints: a drawn-up base (a heavy warplate rather than any chestpiece, a zweihander rather than any greatsword).
 * The anvil's pattern picks an artifact's kind; a blueprint in the smith's inventory, spent at the anvil, picks its
 * base too, which is otherwise rolled. A blueprint never touches rank: it only leads a work already of the base's
 * least rank or better, so it is no route to Fabled (see Grading.intoFabled, rf325).
 *
 * <p>On the wire the anvil offers a blueprint as {@code "<kind>/<base>"} beside the plain kind ids, and the client
 * sends the same string back.
 */
public final class Blueprints {
    private Blueprints() {}

    public static final char SEP = '/';

    /** The anvil's option for leading {@code kind} with the blueprint for {@code base}. */
    public static String option(ArtifactKind kind, String base) {
        return kind.id() + SEP + base;
    }

    /** The kind part of an anvil option ("chestplate" for "chestplate/heavy_warplate"; the whole id without a blueprint). */
    public static String kind(String option) {
        int at = option.indexOf(SEP);
        return at < 0 ? option : option.substring(0, at);
    }

    /** The blueprint's base in an anvil option, or "" for none. */
    public static String base(String option) {
        int at = option.indexOf(SEP);
        return at < 0 ? "" : option.substring(at + 1);
    }

    /** Whether the blueprint for {@code b} can lead a {@code kind} work of rank {@code rarity}. */
    public static boolean fits(ArtifactBase b, ArtifactKind kind, Rarity rarity) {
        return b.kind() == kind && rarity.atLeast(b.minRarity());
    }

    /**
     * The bases blueprints are drawn up for: gear (not utility pieces, which only come from loot), of a kind with more
     * than one base, since a blueprint for the only base there is would choose nothing. {@code category} null: any.
     */
    public static List<ArtifactBase> drawable(ArtifactPool pool, ArtifactCategory category) {
        return pool.bases().stream()
                .filter(b -> ArtifactCategory.gear().contains(b.kind().category))
                .filter(b -> category == null || b.kind().category == category)
                .filter(b -> pool.bases(b.kind()).size() > 1)
                .toList();
    }

    /** One base for a found blueprint, weighted like the bases themselves, or null when none can be drawn. */
    public static ArtifactBase draw(ArtifactPool pool, ArtifactCategory category, SeededRandom rng) {
        return rng.pickWeighted(drawable(pool, category), ArtifactBase::weight);
    }
}
