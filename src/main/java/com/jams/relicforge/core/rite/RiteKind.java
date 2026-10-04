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
 *
 * <p>Since rf61 a rite may also <b>stand alone</b>: the signature is the rite and nothing else, with no
 * affliction or blessing stacks around it ({@link #aloneChance}). {@link #compose} sees that in
 * {@link RiteContext#standsAlone()}: it can't use the marked or consume triggers, and since it has the
 * whole budget to itself it should come out stronger.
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
     * Chance the rite stands alone when it joins a relic (rf61), if it {@link #fits} one with no stacks.
     * A kind that only makes sense with stacks can return 0.
     */
    default double aloneChance() {
        return Rites.ALONE_CHANCE;
    }

    /**
     * Rolls its parameters. With {@link RiteContext#standsAlone()} it has the whole signature budget
     * to itself, and only the triggers that don't need stacks.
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
