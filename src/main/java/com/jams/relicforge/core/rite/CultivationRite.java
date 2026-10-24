package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.cultivate.CultivateSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Cultivation (cornerstone 49, relic-powers/cornerstone-rites-ideas-5.md): realms and breakthroughs. Qi gathers while
 * you sit still in meditation (crouched, unmoving; faster beside others meditating) and from what you kill; when it is
 * full a breakthrough calls a heavenly tribulation down on you, lightning strike after strike that you must live
 * through without leaving the spot (allies close by share each strike; anyone else close is struck too). Each realm
 * hardens the body by the path you walk (core.cultivate.Cultivation, chosen on the G panel: body, sword or spirit) and
 * opens techniques, the readied one cast with the relic.
 *
 * <p>From Rare, the {@code cultivate} delivery performs it on a cast (its name leans on force, verdant and lightning);
 * the {@code qi_strike} payload, on any relic, lands a burst of qi that grows with the bearer's realm.
 *
 * <p>Ranks: Rare three realms, Fabled six, Mythic nine and then an ascension (a last tribulation of fifteen strikes),
 * after which the cultivator flies. Alone: half again the qi, a quarter more from each realm.
 *
 * <p>Parameters: cap, qi, boost, steady (0/1), tier (0-2).
 */
public final class CultivationRite implements RiteKind {
    public static final String ID = "cultivation";
    public static final String DELIVERY = "cultivate";
    /** Cast actions: perform the readied technique; break through. */
    public static final String TECHNIQUE = "cult_technique", BREAK = "cult_break";
    public static final String QI_STRIKE = "qi_strike", FOUNDATION = "foundation", STEADY_HEART = "steady_heart";
    public static final String TAG = "cultivate";
    /** qi_strike: its burst's share of a relic hit, how much more each realm makes it, and the qi it gathers. */
    public static final double QI_STRIKE_SHARE = 0.25, QI_STRIKE_PER_REALM = 0.1, QI_STRIKE_QI = 2;
    /** foundation: other relics' blows grow this much per realm. */
    public static final double FOUNDATION_PER_REALM = 0.04;
    /** Qi a second of meditation gathers at realm 0, and how much faster each realm makes it; the bonus per other meditator near. */
    public static final double MEDITATE_QI = 2, MEDITATE_GROWTH = 1.25, TOGETHER = 0.25;
    /** Blocks a cultivator may stray from where their tribulation began, and others share or catch a strike within. */
    public static final double TRIBULATION_REACH = 12, SHARE_REACH = 3, STRUCK_REACH = 4;

    static final int[] CAP = {3, 6, 9};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Only its own delivery performs it: the figures and the realms are worked by its casts. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("force")) w += 2;
        if (ctx.hasElement("verdant")) w += 1;
        if (ctx.hasElement("lightning")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        double qi = 1 + 0.05 * rng.fork("qi").nextInt(0, 2);
        double boost = 1;
        if (alone) {
            qi *= 1.5;
            boost *= 1.25;
        }
        return Rite.of(ID, Rite.CAST, "cap", CAP[t], "qi", round(qi), "boost", round(boost), "steady", ctx.has(STEADY_HEART), "tier", t,
                "foundation", ctx.has(FOUNDATION));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        CultivateSpec s = CultivateSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".realms", s.cap()));
        out.add(SignatureText.Line.rite(ID + ".qi"));
        out.add(SignatureText.Line.rite(ID + ".tribulation"));
        out.add(SignatureText.Line.rite(ID + ".paths"));
        out.add(SignatureText.Line.rite(ID + ".techniques"));
        if (s.qi() > 1.001) out.add(SignatureText.Line.rite(ID + ".more_qi", SignatureText.percent(s.qi() - 1)));
        if (s.boost() > 1.001) out.add(SignatureText.Line.rite(ID + ".boost", SignatureText.percent(s.boost() - 1)));
        if (s.steady()) out.add(SignatureText.Line.rite(ID + ".steady", SignatureText.percent(1 - CultivateSpec.STEADY)));
        if (s.mythic()) out.add(SignatureText.Line.rite(ID + ".ascension"));
        if (rite.flag("foundation")) out.add(SignatureText.Line.rite(ID + ".foundation", SignatureText.percent(FOUNDATION_PER_REALM)));
        return out;
    }

    /**
     * What a cast of a Cultivation relic could do right now (for cast.PressBindings): the readied technique on the cast;
     * a breakthrough on the sneak-cast while the qi is full.
     */
    public static List<Action> actions(boolean ready) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(TECHNIQUE, 3, Input.CAST));
        if (ready) out.add(Action.of(BREAK, 4, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "force", List.of("Unshaken", "Immovable", "Vajra"),
            "verdant", List.of("Evergreen", "Ten-Thousand-Year", "Rooted"),
            "lightning", List.of("Thunder-Tempered", "Heaven-Struck", "Tribulant"));

    private static final List<String> NOUN = List.of("Dao", "Meridian", "Golden Core", "Heart Sutra", "Path", "Foundation");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Heavenly", "Profound", "Boundless"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
