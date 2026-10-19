package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.covenant.CovenantSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Covenant (rf444): a cornerstone rite like necromancy and the fold. You win creatures over in taming trials
 * ({@code core.covenant.Trials}) and they join the relic's covenant as spirits: named, lasting companions that grow
 * their bond fighting beside you, keep their wounds, and die for good. From Fabled two spirits fuse into a new one on
 * the panel; at Mythic you can wear a called spirit as a mantle (its traits become yours, and it dies in your place),
 * and bosses can be tried for their worth.
 *
 * <p>How it differs from necromancy: necromancy takes from the dead, many at once, for a while, and a thrall is a
 * thing. A covenant is won from the living, one or two at a time, for keeps, and each spirit is someone you can lose.
 *
 * <p>Only the {@code covenant} delivery performs it. A cast calls the lead spirit, and the next while there's room
 * (then casting calls them back; sneak-cast does while there's still room); sneak-cast at a creature challenges it; a
 * Mythic sneak-cast with a spirit out wears it.
 *
 * <p>Parameters: capacity, called, power, fusion, mantle, worthy, inheritance, heirship ({@link CovenantSpec}).
 * Standing alone it holds one more spirit, a little stronger.
 */
public final class CovenantRite implements RiteKind {
    public static final String ID = "covenant";

    static final int[] CAPACITY = {2, 2, 3, 5, 7};
    static final int[] CALLED = {1, 1, 1, 2, 2};
    static final double[] POWER = {0.5, 0.55, 0.6, 0.7, 0.8};

    /** Press actions (rf72 bindings): call, recall, challenge, wear. */
    public static final String CALL = "covenant_call", RECALL = "covenant_recall", CHALLENGE = "covenant_challenge",
            MANTLE = "covenant_mantle";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        int capacity = CAPACITY[t] + (alone ? 1 : 0);
        int called = CALLED[t] + (ctx.has("kindred") ? 1 : 0);
        double power = POWER[t] + (alone ? 0.05 : 0) + rng.fork("power").nextDouble(-0.03, 0.03);
        boolean fusion = ctx.rarity().atLeast(Rarity.FABLED);
        boolean mythic = ctx.rarity() == Rarity.MYTHIC;
        boolean heir = ctx.has("inheritance");
        return Rite.of(ID, Rite.CAST, "capacity", capacity, "called", called, "power", Math.round(power * 1000) / 1000.0,
                "fusion", fusion, "mantle", mythic, "worthy", mythic, "inheritance", heir ? 1.0 : 0.5, "heirship", heir);
    }

    /**
     * What a press could do (rf72 bindings). Cast calls another spirit while there's room for one, else calls them all
     * back; with room and a spirit out, sneak-cast calls them back, below a challenge and a mantle.
     *
     * @param out    a spirit of this relic is out
     * @param more   another could be called (one is resting and the rite allows more out)
     * @param aimed  the bearer looks at a creature it could challenge
     * @param mantle the rite can wear a spirit (Mythic), one is out and the mantle is rested
     */
    public static List<Action> actions(boolean out, boolean more, boolean aimed, boolean mantle) {
        List<Action> a = new ArrayList<>();
        if (aimed) a.add(Action.of(CHALLENGE, 4, Input.SNEAK_CAST));
        if (out && mantle) a.add(Action.of(MANTLE, 3, Input.SNEAK_CAST));
        if (more) a.add(Action.of(CALL, 3, Input.CAST));
        if (out) a.add(more ? Action.of(RECALL, 2, Input.SNEAK_CAST) : Action.of(RECALL, 3, Input.CAST, Input.SNEAK_CAST));
        return a;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        CovenantSpec s = CovenantSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".trial"));
        out.add(SignatureText.Line.rite(ID + ".roster", s.capacity(), SignatureText.percent(s.power())));
        out.add(SignatureText.Line.rite(ID + ".call", s.called()));
        out.add(SignatureText.Line.rite(ID + ".death", SignatureText.percent(s.inheritance())));
        if (s.heirship()) out.add(SignatureText.Line.rite(ID + ".heirship"));
        if (s.fusion()) out.add(SignatureText.Line.rite(ID + ".fusion"));
        if (s.mantle()) out.add(SignatureText.Line.rite(ID + ".mantle", CovenantSpec.MANTLE_SECONDS));
        if (s.worthy()) out.add(SignatureText.Line.rite(ID + ".worthy"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "verdant", List.of("Wild", "Green", "Rooted"),
            "psychic", List.of("Sworn", "Dreaming", "Kindred"),
            "wind", List.of("Wandering", "Free", "Skyborn"),
            "water", List.of("Tidal", "Drifting", "Deep"),
            "lightning", List.of("Storm-sworn", "Bright", "Wild"),
            "fire", List.of("Hearth", "Ember", "Kindled"),
            "ice", List.of("Winter", "Pale", "Still"));

    private static final List<String> NOUN = List.of("Covenant", "Accord", "Menagerie", "Kinship", "Pact", "Company");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Sworn", "Gathered", "Faithful"))) + " " + rng.pick(NOUN);
    }
}
