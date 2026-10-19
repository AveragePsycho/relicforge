package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.mimicry.MimicryRules;
import com.jams.relicforge.core.mimicry.MimicrySpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mimicry, a cornerstone rite (rf443, relic-powers/cornerstone-rites-ideas.md idea 2): watch a creature use a move with
 * the relic equipped and, after a few sightings, the relic copies it into its library ({@code core.mimicry.Library}).
 * A few copies are readied at a time, picked on the relic's panel; a cast fires the current one and a sneak-cast steps
 * on to the next and fires that. Copies grow in mastery as they're used.
 *
 * <p>Rare copies creatures; Fabled bosses (their moves are trophies) and other players' relics too; Mythic readies five
 * and fuses two mastered copies into a new move. Standing alone it keeps more, readies one more and learns faster.
 *
 * <p>Triggers: cast (the {@code mimic} delivery fires the readied copies) or hit (any other relic bound to it: a hit
 * may answer with the current copy, at the creature it hit). Parameters are {@link MimicrySpec}'s, plus chance.
 */
public final class MimicryRite implements RiteKind {
    public static final String ID = "mimicry";

    static final int[] LIBRARY = {4, 4, 6, 9, 12};

    /** Rite actions (core.cast.CastBindings): a cast fires the current copy, a sneak-cast steps on and fires the next. */
    public static final String COPY = "mimic_copy", NEXT = "mimic_next";

    /** What a cast could do with {@code readied} copies readied: stepping on only means something with two or more. */
    public static List<com.jams.relicforge.core.cast.CastBindings.Action> actions(int readied) {
        var copy = com.jams.relicforge.core.cast.CastBindings.Action.of(COPY, 10, com.jams.relicforge.core.cast.CastBindings.Input.CAST);
        if (readied < 2) return List.of(copy);
        return List.of(copy, com.jams.relicforge.core.cast.CastBindings.Action.of(NEXT, 9, com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST));
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast to fire its copies, or hits to answer with them. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 2;
        if (ctx.hasElement("spatial")) w += 1;
        if (ctx.hasElement("shadow")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        boolean mythic = ctx.rarity().atLeast(Rarity.MYTHIC);
        String trigger = ctx.castsAs(ID) ? Rite.CAST : Rite.HIT;
        int library = LIBRARY[t] + (alone ? 3 : 0);
        int readied = (mythic ? 5 : 3) + (alone ? 1 : 0);
        int sightings = 3 - (alone ? 1 : 0);
        int range = 16 + 4 * t;
        double power = Math.min(1.1, 0.8 + 0.05 * t + (alone ? 0.1 : 0) + rng.fork("power").nextDouble(-0.03, 0.03));
        double chance = Math.min(0.35, 0.15 + 0.03 * t);
        return Rite.of(ID, trigger, "library", library, "readied", readied, "sightings", sightings, "range", range,
                "power", Math.round(power * 1000) / 1000.0, "bosses", ctx.rarity().atLeast(Rarity.FABLED) ? 1 : 0,
                "fuse", mythic ? 1 : 0, "chance", trigger.equals(Rite.HIT) ? chance : 0.0, "cooldown", trigger.equals(Rite.HIT) ? 3.0 : 0.0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        MimicrySpec s = MimicrySpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + (s.bosses() ? ".watch_bosses" : ".watch"), s.sightings(), (int) s.range()));
        if (rite.trigger().equals(Rite.CAST)) out.add(SignatureText.Line.rite(ID + ".cast", s.readied()));
        else out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.15)), s.readied()));
        out.add(SignatureText.Line.rite(ID + ".library", s.library(), SignatureText.percent(s.power())));
        out.add(SignatureText.Line.rite(ID + ".mastery", MimicryRules.MASTERY_MAX));
        if (s.fuse()) out.add(SignatureText.Line.rite(ID + ".fuse", MimicryRules.FUSE_MASTERY, MimicryRules.FUSED_MAX));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Mirrored", "Borrowed", "Echoing"),
            "spatial", List.of("Folded", "Second", "Reflected"),
            "shadow", List.of("Stolen", "Shadowed", "Pilfered"));

    private static final List<String> NOUN = List.of("Mimic", "Copybook", "Understudy", "Echo", "Mirror", "Counterfeit");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Watchful", "Borrowed", "Learned"))) + " " + rng.pick(NOUN);
    }
}
