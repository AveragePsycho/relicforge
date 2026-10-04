package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;

/**
 * One kind of complex signature effect. A kind decides when it fits a relic, rolls its parameters and
 * explains them; the Minecraft layer registers a handler under the same id that carries it out
 * (rite.RiteHandlers). To add a kind: implement this, {@link Rites#register} it, add its lang lines
 * ({@code rite.relicforge.<id>.*}), and register its handler. Simpler kinds need no code at all:
 * a datapack can write one as data ({@link ComposedRiteKind}).
 *
 * <p>Kinds join a relic in two ways (see {@link Rites#roll}):
 * <ul>
 *   <li><b>bound</b>: an entry on the relic provides the tag {@code rite:<id>} (the fold delivery,
 *       the reanimate payload...). The kind is then always rolled if the rarity allows it.</li>
 *   <li><b>affinity</b>: otherwise, from Rare up, a kind with a positive {@link #affinity} (usually
 *       from the relic's elements) may join by chance.</li>
 * </ul>
 */
public interface RiteKind {
    String id();

    /** Lowest rarity it can join. */
    default Rarity minRarity() {
        return Rarity.COMMON;
    }

    /** Whether it can be composed on this relic at all (a bound kind that can't is left out). */
    boolean fits(RiteContext ctx);

    /** Weight when no entry binds it (0: never by affinity). */
    default int affinity(RiteContext ctx) {
        return 0;
    }

    /** Share of the signature's budget it takes from the stacks' facets and consume rule. */
    default double cost() {
        return 0.3;
    }

    /**
     * Rolls its parameters.
     * @param budget the signature's rarity budget ({@code SignatureParts.BUDGET}), for kinds that scale with it
     */
    Rite compose(RiteContext ctx, SeededRandom rng, double budget);

    /** Plain-language lines with real numbers (keys {@code rite.relicforge.<id>.*}). */
    List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage);

    /**
     * A name for the whole signature, or null to keep the one its stacks would give. A rite is the
     * heart of a signature that has one, so built-in kinds name it ("the Folded Fort").
     */
    default String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return null;
    }
}
