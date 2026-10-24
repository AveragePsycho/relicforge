package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.warband.WarbandSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Warband (cornerstone 33; project file relic-powers/cornerstone-rites-ideas-4.md): a commander. Recruit the living
 * (villagers who think well of you, iron and snow golems, wolves) and lead them: orders (guard me, hold there, advance
 * there), formations, ranks earned in fighting, kit handed over (sneak-use an item on a soldier). A fallen soldier is
 * gone; its name stays on the roster's roll of the fallen.
 *
 * <p>From Rare any relic can roll it (metal and force lean to it). The {@code muster} delivery performs it on a cast;
 * the {@code rally} payload binds it (your allies near what it hits go for it). The {@code battle_standard} motif makes
 * the banner's ground a place to fight from; {@code drillmaster} doubles what soldiers learn.
 *
 * <p>Ranks: Rare a squad of 4; Fabled 8, a banner planted where the company holds, and formations; Mythic 12, and the
 * company holds its banner while you're away (its ground stays loaded). Alone: two soldiers more.
 *
 * <p>Parameters: squad, banners (0/1), holds_away (0/1), xp (multiplier), standard (0/1).
 */
public final class WarbandRite implements RiteKind {
    public static final String ID = "warband";
    public static final String DELIVERY = "muster";
    /** Cast actions: give an order where you look; recruit the aimed creature. */
    public static final String COMMAND = "warband_command", RECRUIT = "warband_recruit";
    public static final String RALLY = "call_to_arms", BATTLE_STANDARD = "battle_standard", DRILLMASTER = "drillmaster";
    public static final double RALLY_RADIUS = 10;

    static final int[] SQUAD = {4, 8, 12};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It's led by casts: only a relic that's cast. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("metal")) w += 2;
        if (ctx.hasElement("force")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        int squad = SQUAD[t] + (ctx.standsAlone() ? 2 : 0);
        return Rite.of(ID, Rite.CAST, "squad", squad, "banners", t >= 1, "holds_away", t >= 2, "xp", ctx.has(DRILLMASTER) ? 2 : 1,
                "standard", ctx.has(BATTLE_STANDARD));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        WarbandSpec s = WarbandSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".recruit", s.squad()));
        out.add(SignatureText.Line.rite(ID + ".orders"));
        out.add(SignatureText.Line.rite(ID + ".ranks"));
        out.add(SignatureText.Line.rite(ID + ".fallen"));
        if (s.banners()) out.add(SignatureText.Line.rite(ID + ".banners"));
        if (s.holdsAway()) out.add(SignatureText.Line.rite(ID + ".holds"));
        if (s.standard()) out.add(SignatureText.Line.rite(ID + ".standard", SignatureText.percent(WarbandSpec.STANDARD_BONUS)));
        if (s.xpMult() > 1) out.add(SignatureText.Line.rite(ID + ".drillmaster"));
        return out;
    }

    /** What a cast of a Warband relic could do now (cast.PressBindings): an order; recruit with a recruit aimed at. */
    public static List<Action> actions(boolean recruitAimed) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(COMMAND, 3, Input.CAST));
        if (recruitAimed) out.add(Action.of(RECRUIT, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "metal", List.of("Iron", "Mailed", "Steel"),
            "force", List.of("Marching", "Unbroken", "Standing"));

    private static final List<String> NOUN = List.of("Warband", "Company", "Banner", "Muster", "Host", "Standard");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Loyal", "Sworn", "Free"))) + " " + rng.pick(NOUN);
    }
}
