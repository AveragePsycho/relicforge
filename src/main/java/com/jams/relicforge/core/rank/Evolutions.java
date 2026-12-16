package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Roles;

import java.util.ArrayList;
import java.util.List;

/**
 * Boss evolutions (Nether/End step 8, design 4b.4; Jams NE24 A). A Rare or better relic laid at a boss's altar as it is
 * summoned (the Wither's soul sand, up to {@link #WITHER_OFFERS}; the exit portal's bedrock by the Dragon's crystals, up
 * to {@link #DRAGON_OFFERS}) is borne and cast by the boss, and comes back to an owner who struck it evolved:
 * <ul>
 *   <li><b>Ashen</b> (the Wither): one thing burnt off, picked on a choice screen. The price ("ashen:bargain": the price
 *       goes, its {@link RankRules#BARGAIN_POWER} stays), one entry ("ashen:entry:&lt;id&gt;": that payload becomes
 *       {@link #ASH_ENTRY}, a hit of the relic's own element with a withering edge), or a third of a Mythic calamity's
 *       burnout ("ashen:burnout").</li>
 *   <li><b>Knotted</b> (the Dragon): tied to a partner relic in its owner's core ("knotted:&lt;seed&gt;"). Each of its
 *       casts also carries the partner's payloads at {@link #KNOT_SHARE}; the knot goes slack while the partner is out of
 *       the core, and a partner can be picked again at a Seam Gate for a Knot Scale.</li>
 * </ul>
 * An evolution not yet picked is just "ashen" or "knotted"; sneak-using the relic picks it. One per relic, ever. Stored
 * on {@link RankTraits#evolution()}, so it survives levelling and the Apotheosis Engine and is lost on forging.
 */
public final class Evolutions {
    private Evolutions() {}

    public static final String ASHEN = "ashen";
    public static final String KNOTTED = "knotted";
    /** The Bloom (E2 A): a serum through Rooting turned its first motif to a strain's (bloom.relic.BloomTaken). */
    public static final String BLOOM_TAKEN = "bloom_taken";
    /** The payload a burnt entry becomes (core.axis.DefaultAxisPool, origin "relicforge:ashen"). */
    public static final String ASH_ENTRY = "ashen_edge";
    public static final String BARGAIN = "bargain";
    public static final String BURNOUT = "burnout";
    public static final String ENTRY = "entry";

    public static final int WITHER_OFFERS = 3;
    public static final int DRAGON_OFFERS = 4;
    /** How far from the altar an offering may lie. */
    public static final double ALTAR_REACH = 3.5;
    /** The share of an Ashen calamity's burnout that is left. */
    public static final double BURNOUT_LEFT = 2.0 / 3.0;
    /** The power the partner's payloads ride a Knotted relic's casts at. */
    public static final double KNOT_SHARE = 0.5;

    /** Which boss evolves what: the Wither Ashen, the Dragon Knotted. */
    public static String of(String boss) {
        return boss.equals("dragon") ? KNOTTED : ASHEN;
    }

    public static int offers(String boss) {
        return boss.equals("dragon") ? DRAGON_OFFERS : WITHER_OFFERS;
    }

    /** Whether a saved evolution reads as one ("ashen", "ashen:bargain", "knotted:-123"...). */
    public static boolean known(String evolution) {
        if (evolution.isEmpty() || evolution.equals(BLOOM_TAKEN)) return true;
        String[] p = evolution.split(":", 3);
        if (p[0].equals(ASHEN)) {
            if (p.length == 1) return true;
            return p[1].equals(BARGAIN) || p[1].equals(BURNOUT) || (p[1].equals(ENTRY) && p.length == 3);
        }
        if (p[0].equals(KNOTTED)) {
            if (p.length == 1) return true;
            if (p.length != 2) return false;
            try {
                Long.parseLong(p[1]);
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    /** "ashen", "knotted" or "". */
    public static String kind(RelicGenome g) {
        String e = g.rank().evolution();
        int c = e.indexOf(':');
        return c < 0 ? e : e.substring(0, c);
    }

    /** Whether its evolution is still to be picked. */
    public static boolean unpicked(RelicGenome g) {
        String e = g.rank().evolution();
        return e.equals(ASHEN) || e.equals(KNOTTED);
    }

    public static boolean ashen(RelicGenome g, String what) {
        return g.rank().evolution().equals(ASHEN + ":" + what) || (what.equals(ENTRY) && g.rank().evolution().startsWith(ASHEN + ":" + ENTRY + ":"));
    }

    /** The payload an Ashen relic's pick burnt to ash, or "". */
    public static String burntEntry(RelicGenome g) {
        String e = g.rank().evolution();
        String prefix = ASHEN + ":" + ENTRY + ":";
        return e.startsWith(prefix) ? e.substring(prefix.length()) : "";
    }

    /** A Knotted relic's partner's seed, or 0 (not Knotted, or not yet tied). */
    public static long partner(RelicGenome g) {
        String e = g.rank().evolution();
        if (!e.startsWith(KNOTTED + ":")) return 0;
        try {
            return Long.parseLong(e.substring(KNOTTED.length() + 1));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** Whether {@code g} may be laid at {@code boss}'s altar: Rare or better, never evolved, and something to evolve. */
    public static boolean offerable(RelicGenome g, String boss) {
        if (!g.rarity().atLeast(Rarity.RARE) || g.rank().evolved()) return false;
        return boss.equals("dragon") ? casts(g) : !ashenChoices(g).isEmpty();
    }

    /** Whether it casts at all (a Knotted relic carries its partner on its casts). */
    public static boolean casts(RelicGenome g) {
        return g.roles().contains(Roles.ACTIVE) || g.roles().contains(Roles.REACTIVE);
    }

    /** What an Ashen relic may burn off: its price, each payload but ash, a Mythic calamity's burnout. In that order. */
    public static List<String> ashenChoices(RelicGenome g) {
        List<String> out = new ArrayList<>();
        if (g.rank().hasBargain()) out.add(BARGAIN);
        for (String p : g.payloads()) if (!p.equals(ASH_ENTRY) && !out.contains(ENTRY + ":" + p)) out.add(ENTRY + ":" + p);
        if (g.rank().hasCalamity()) out.add(BURNOUT);
        return out;
    }

    /** {@code g} with one Ashen choice ({@link #ashenChoices}) burnt off. */
    public static RelicGenome burn(RelicGenome g, String choice) {
        if (choice.equals(BARGAIN)) return g.withRank(g.rank().withoutBargain().withEvolution(ASHEN + ":" + BARGAIN));
        if (choice.equals(BURNOUT)) return g.withRank(g.rank().withEvolution(ASHEN + ":" + BURNOUT));
        String id = choice.substring(ENTRY.length() + 1);
        List<String> payloads = new ArrayList<>(g.payloads());
        int i = payloads.indexOf(id);
        if (i < 0) throw new IllegalArgumentException("no payload " + id);
        payloads.set(i, ASH_ENTRY);
        if (payloads.lastIndexOf(ASH_ENTRY) != i) payloads.remove(i); // ash already there: the burnt one just goes
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), payloads, g.motifs(), g.modifiers(),
                g.elements(), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(),
                g.rank().withEvolution(ASHEN + ":" + ENTRY + ":" + id));
    }

    /** Whether {@code partner} may be tied to Knotted {@code g}: another relic, carrying payloads. */
    public static boolean tieable(RelicGenome g, RelicGenome partner) {
        return partner.seed() != g.seed() && !partner.payloads().isEmpty();
    }

    /** {@code g} tied to {@code partner}. */
    public static RelicGenome tie(RelicGenome g, RelicGenome partner) {
        return g.withRank(g.rank().withEvolution(KNOTTED + ":" + partner.seed()));
    }

    /** {@code g}'s evolution given but not picked ({@link #of} the boss). */
    public static RelicGenome evolve(RelicGenome g, String boss) {
        return g.withRank(g.rank().withEvolution(of(boss)));
    }
}
