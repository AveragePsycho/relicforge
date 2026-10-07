package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

import java.util.List;
import java.util.Objects;

/**
 * What a relic's rank gives it beyond slot counts (rf124): a Mythic's calamity, and a Fabled or Mythic
 * relic's bargain. Saved with the relic like its signature, so a later generator never changes it.
 *
 * @param calamity the Mythic calamity ({@link Calamities}), {@link Rite#NONE} below Mythic
 * @param bargain  the price it was made with ({@link Bargains}), "" for none
 */
public record RankTraits(Rite calamity, String bargain) {
    public static final RankTraits NONE = new RankTraits(Rite.NONE, "");

    public RankTraits {
        calamity = Objects.requireNonNullElse(calamity, Rite.NONE);
        bargain = Bargains.known(Objects.requireNonNullElse(bargain, "")) ? bargain : "";
    }

    /** Everything a freshly made relic of this rank rolls from its seed. */
    public static RankTraits roll(long seed, Rarity rarity, List<String> elements) {
        return new RankTraits(Calamities.roll(seed, rarity, elements), Bargains.roll(seed, rarity));
    }

    /**
     * A relic saved before rf124: a Mythic composes its calamity from the seed (every Mythic carries one),
     * but nothing takes on a price it wasn't made with.
     */
    public static RankTraits legacy(long seed, Rarity rarity, List<String> elements) {
        return new RankTraits(Calamities.roll(seed, rarity, elements, true), "");
    }

    public boolean hasCalamity() {
        return !calamity.none();
    }

    public boolean hasBargain() {
        return !bargain.isEmpty();
    }

    /** The same traits fitted to a rarity: a calamity only stays on a Mythic, a price only from Fabled. */
    public RankTraits fitted(Rarity rarity) {
        return new RankTraits(rarity == Rarity.MYTHIC ? calamity : Rite.NONE, rarity.atLeast(Rarity.FABLED) ? bargain : "");
    }
}
