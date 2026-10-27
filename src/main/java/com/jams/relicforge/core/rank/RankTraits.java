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
 * @param graft    the Annex's touch ({@link Grafts}, step 7c), "" for none: any rank may carry one
 * @param transcendent whether the relic went through the Transcendence rite ({@link Transcendence}): a Mythic
 *                 shown and played as the rank above it. Only a Mythic keeps it
 * @param evolution a boss evolution ({@link Evolutions}, Nether/End step 8): "ashen..." from the Wither, "knotted..."
 *                 from the Dragon, "" for none. It survives levelling and the Apotheosis Engine; forging loses it
 */
public record RankTraits(Rite calamity, String bargain, String graft, boolean transcendent, String evolution) {
    public static final RankTraits NONE = new RankTraits(Rite.NONE, "");

    public RankTraits {
        calamity = Objects.requireNonNullElse(calamity, Rite.NONE);
        bargain = Bargains.known(Objects.requireNonNullElse(bargain, "")) ? bargain : "";
        graft = Grafts.known(Objects.requireNonNullElse(graft, "")) ? graft : "";
        evolution = Evolutions.known(Objects.requireNonNullElse(evolution, "")) ? evolution : "";
    }

    public RankTraits(Rite calamity, String bargain, String graft, boolean transcendent) {
        this(calamity, bargain, graft, transcendent, "");
    }

    public RankTraits(Rite calamity, String bargain, String graft) {
        this(calamity, bargain, graft, false);
    }

    public RankTraits(Rite calamity, String bargain) {
        this(calamity, bargain, "");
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

    /** Whether the Blight has touched it (the Annex, step 7c). */
    public boolean hasGraft() {
        return !graft.isEmpty();
    }

    /** The same traits, touched with {@code graft}. */
    public RankTraits withGraft(String graft) {
        return new RankTraits(calamity, bargain, graft, transcendent, evolution);
    }

    /** The same traits, made Transcendent (the rite's end). */
    public RankTraits transcended() {
        return new RankTraits(calamity, bargain, graft, true, evolution);
    }

    /** Whether a boss has evolved it (picked or not yet). */
    public boolean evolved() {
        return !evolution.isEmpty();
    }

    /** The same traits with {@code evolution} (a boss evolution, or "" for none). */
    public RankTraits withEvolution(String evolution) {
        return new RankTraits(calamity, bargain, graft, transcendent, evolution);
    }

    /** The same traits with the price burnt off (an Ashen relic's pick: the price goes, its power stays). */
    public RankTraits withoutBargain() {
        return new RankTraits(calamity, "", graft, transcendent, evolution);
    }

    /**
     * The same traits fitted to a rarity: a calamity and Transcendence only stay on a Mythic, a price only from Fabled;
     * a touch stays.
     */
    public RankTraits fitted(Rarity rarity) {
        boolean mythic = rarity == Rarity.MYTHIC;
        return new RankTraits(mythic ? calamity : Rite.NONE, rarity.atLeast(Rarity.FABLED) ? bargain : "", graft, mythic && transcendent, evolution);
    }
}
