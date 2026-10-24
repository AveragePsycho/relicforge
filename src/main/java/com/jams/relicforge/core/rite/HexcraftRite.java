package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.hex.HexSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Hexcraft (cornerstone 42, relic-powers/cornerstone-rites-ideas-5.md): dolls and effigies. Hits take locks of what they
 * strike (hair, a scale, a tooth; heart's blood from something near death), and a lock is made into an effigy on the
 * relic's shelf (core.hex.Hex, its panel page on G). What's done to the effigy happens to its creature wherever it is in
 * reach: pin it, burn it, soak it, bind its legs, curse it. Better material makes a stronger link; a boss's effigy is rare
 * and crumbles fast, a player's is weak and wears through in two acts.
 *
 * <p>From Rare, any relic can roll it (necrotic leans to it most, void a little); the {@code hex_doll}
 * delivery performs it on a cast and the {@code lock_of_hair} payload binds it. Cast, the doll works the readied effigy
 * with the readied act; sneak-cast snips a tooth from the creature you look at up close (on a Mythic doll with nothing in
 * reach, it makes an effigy of the place you stand). On any other relic its hits take locks by chance and the effigies
 * are worked from the panel.
 *
 * <p>Ranks: Rare pins and burns, three effigies, 48 blocks; Fabled soaks, binds and lays whole curses (frailty, wasting,
 * dread), five effigies, 160 blocks; Mythic seven, anywhere in the dimension, and effigies of a place. Alone: two more
 * effigies, a quarter stronger links, half again the charges.
 *
 * <p>Parameters: shelf, link, range (-1 anywhere), charges (multiplier), chance (own hits' lock chance), fabled (0/1),
 * place (Mythic place effigy radius), cooldown (between hit locks).
 */
public final class HexcraftRite implements RiteKind {
    public static final String ID = "hexcraft";
    /** The rite delivery whose cast works an effigy. */
    public static final String DELIVERY = "hex_doll";
    /** Cast actions: work the readied effigy, snip a lock (or, Mythic, shape the place). */
    public static final String WORK = "hex_work", SNIP = "hex_snip";
    /** Payload, motif and modifier ids. */
    public static final String LOCK_OF_HAIR = "lock_of_hair", SYMPATHY = "sympathy", STRONG_LINK = "strong_link";
    /** The tag every Hexcraft entry provides, which the motif and modifier require. */
    public static final String TAG = "hex";

    /** By tier from Rare. */
    static final int[] SHELF = {3, 5, 7};
    static final int[] RANGE = {48, 160, -1};
    static final int[] PLACE = {0, 0, 8};
    /** The relic's own hits' chance to take a lock, when it isn't a doll. */
    static final double LOCK_CHANCE = 0.25;
    /** Blocks a snip reaches. */
    public static final double SNIP_REACH = 5;
    /** Sympathy: kin within this many blocks of an effigy's creature share what's done to it, at this share. */
    public static final double SYMPATHY_RADIUS = 10, SYMPATHY_SHARE = 0.5;
    public static final int SYMPATHY_KIN = 4;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Anything that strikes can take a lock, and a passive relic still keeps a shelf. */
    @Override
    public boolean fits(RiteContext ctx) {
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("necrotic")) w += 2;
        if (ctx.hasElement("void")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean strong = ctx.has(STRONG_LINK);
        boolean cast = ctx.castsAs(ID);
        int shelf = SHELF[t] + (alone ? 2 : 0);
        double link = 1 + 0.05 * rng.fork("link").nextInt(0, 2);
        int range = RANGE[t];
        double charges = 1;
        if (alone) {
            link *= 1.25;
            charges *= 1.5;
        }
        if (strong) {
            link *= 1.5;
            charges *= 1.3;
            if (range > 0) range *= 2;
        }
        return Rite.of(ID, cast ? Rite.CAST : Rite.HIT, "shelf", shelf, "link", round(link), "range", range, "charges", round(charges),
                "chance", cast ? 0 : LOCK_CHANCE, "fabled", t >= 1, "place", PLACE[t], "cooldown", cast ? 0 : 2,
                "sympathy", ctx.has(SYMPATHY));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        HexSpec s = HexSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".shelf", s.shelf()));
        if (s.lockChance() > 0) out.add(SignatureText.Line.rite(ID + ".hits", SignatureText.percent(s.lockChance())));
        else out.add(SignatureText.Line.rite(ID + ".doll"));
        out.add(s.range() < 0 ? SignatureText.Line.rite(ID + ".anywhere") : SignatureText.Line.rite(ID + ".range", s.range()));
        if (s.link() > 1.001) out.add(SignatureText.Line.rite(ID + ".link", SignatureText.percent(s.link() - 1)));
        out.add(SignatureText.Line.rite(s.fabled() ? ID + ".acts_fabled" : ID + ".acts_rare"));
        out.add(SignatureText.Line.rite(ID + ".wear"));
        if (s.mythic()) out.add(SignatureText.Line.rite(ID + ".place", s.placeRadius()));
        if (rite.flag("sympathy")) out.add(SignatureText.Line.rite(ID + ".sympathy", SYMPATHY_KIN,
                SignatureText.whole(SYMPATHY_RADIUS), SignatureText.percent(SYMPATHY_SHARE)));
        return out;
    }

    /**
     * What a cast of a Hexcraft doll could do right now (for cast.PressBindings): with something on the shelf, the cast
     * works it; sneak-cast always snips (or shapes the place). With an empty shelf a plain cast snips too (the handler
     * reads no action as a snip).
     */
    public static List<Action> actions(boolean shelved) {
        List<Action> out = new ArrayList<>();
        if (shelved) out.add(Action.of(WORK, 3, Input.CAST));
        out.add(Action.of(SNIP, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "necrotic", List.of("Grave", "Bone", "Wicker"),
            "blood", List.of("Bloodied", "Pricked", "Red"),
            "void", List.of("Hollow", "Faceless", "Empty"),
            "psychic", List.of("Whispering", "Dreaming", "Watching"));

    private static final List<String> NOUN = List.of("Poppet", "Effigy", "Doll", "Mommet", "Fetish", "Likeness");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Stitched", "Pinned", "Wicked"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
