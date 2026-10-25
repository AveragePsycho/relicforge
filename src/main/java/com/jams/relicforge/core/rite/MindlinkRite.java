package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.mind.MindlinkSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mindlink (cornerstone 38; project file relic-powers/cornerstone-rites-ideas-4.md): link minds. Allies, tamed creatures,
 * dominated ones and Crew-mates join the relic's web; linked minds hear when one of them is hurt, take a share of each
 * other's blows, pass on a little of each other's buffs, and (Fabled up) share sight: what is near one of them is seen
 * through walls by the rest. A cast speaks a thought to all of them; linked creatures go for what you look at. Links grow
 * stronger the longer they hold.
 *
 * <p>From Rare any relic can roll it (psychic leans to it, shadow a little). The {@code mind_reach} delivery
 * performs it on a cast; the {@code intrude} payload binds it (a hit links an enemy for a moment, against its will: you
 * see it through walls and what it means to go for). The {@code shared_pain} motif carries a hit on an intruded enemy to
 * the others; {@code wide_web} gives two links more and twice the reach.
 *
 * <p>Ranks: Rare 2 links; Fabled 5, and sight; Mythic 6, and one mind (sneak-cast at nothing linkable): for a few
 * seconds the web acts as one, every blow split among all of it, every linked creature on your target, every mind
 * hitting harder. Alone: a link more and a quarter more reach.
 *
 * <p>Parameters: links, range, pain (share), sight (0/1), one_mind (seconds), bonus (share), intrude (seconds).
 */
public final class MindlinkRite implements RiteKind {
    public static final String ID = "mindlink";
    public static final String DELIVERY = "mind_reach";
    /** Cast actions: send a thought; link or cut the aimed ally; one mind (Mythic). */
    public static final String THOUGHT = "mindlink_thought", LINK = "mindlink_link", ONE_MIND = "mindlink_one_mind";
    public static final String INTRUDE = "intrude", SHARED_PAIN = "shared_pain", WIDE_WEB = "wide_web";
    public static final double INTRUDE_SECONDS = 5;
    /** With one mind on the relic, a mind must stay under the crosshair this long before sneak-cast links or cuts it. */
    public static final int LINK_DWELL_TICKS = 6;

    static final int[] LINKS = {2, 5, 6};
    static final double[] RANGE = {32, 48, 64};
    static final double[] PAIN = {0.3, 0.3, 0.35};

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
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        // Psychic proper: sound reads as psychic too, but leans to Sonance instead.
        if (ctx.elements().contains(SonanceRite.SOUND)) return 0;
        if (ctx.hasElement("psychic")) w += 2;
        if (ctx.hasElement("shadow")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean wide = ctx.has(WIDE_WEB);
        int links = LINKS[t] + (alone ? 1 : 0) + (wide ? 2 : 0);
        double range = RANGE[t] * (alone ? 1.25 : 1) * (wide ? 2 : 1);
        double oneMind = t >= 2 ? 6 + rng.fork("one").nextInt(0, 2) : 0;
        return Rite.of(ID, ctx.castsAs(ID) ? Rite.CAST : Rite.HIT, "links", links, "range", range, "pain", PAIN[t], "sight", t >= 1,
                "one_mind", oneMind, "bonus", 0.2, "intrude", INTRUDE_SECONDS, "wide_web", wide);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        MindlinkSpec s = MindlinkSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        if (rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".cast", s.links(), SignatureText.amount(s.range())));
            out.add(SignatureText.Line.rite(ID + ".thought"));
            out.add(SignatureText.Line.rite(ID + ".share", SignatureText.percent(s.pain())));
            out.add(SignatureText.Line.rite(ID + ".grow"));
            if (s.sight()) out.add(SignatureText.Line.rite(ID + ".sight"));
            if (s.oneMind()) out.add(SignatureText.Line.rite(ID + ".one_mind", SignatureText.amount(s.oneMindTicks() / 20.0),
                    SignatureText.percent(s.oneMindBonus())));
        } else {
            out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", Rite.DEFAULT_HIT_CHANCE)),
                    SignatureText.amount(s.intrudeTicks() / 20.0)));
        }
        if (rite.flag("wide_web")) out.add(SignatureText.Line.rite(ID + ".wide_web"));
        return out;
    }

    /**
     * What a cast of a Mindlink relic could do now (cast.PressBindings): a thought; with an ally aimed at, link (or cut)
     * it; at Mythic otherwise, one mind. At Mythic "aimed at" means held under the crosshair for {@link #LINK_DWELL_TICKS}
     * (MindlinkService.linkTarget), so one mind isn't lost to an ally who crossed the aim.
     */
    public static List<Action> actions(boolean aimedLinkable, boolean oneMind) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(THOUGHT, 3, Input.CAST));
        if (aimedLinkable) out.add(Action.of(LINK, 3, Input.SNEAK_CAST));
        else if (oneMind) out.add(Action.of(ONE_MIND, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Shared", "Whispering", "Woven"),
            "sound", List.of("Echoing", "Humming", "Resonant"),
            "shadow", List.of("Silent", "Unspoken", "Hidden"));

    private static final List<String> NOUN = List.of("Web", "Thought", "Communion", "Chorus", "Mind", "Bond");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Linked", "Shared", "Joined"))) + " " + rng.pick(NOUN);
    }
}
