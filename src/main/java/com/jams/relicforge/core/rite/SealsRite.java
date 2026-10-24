package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.seal.SealSpec;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * Seals (cornerstone idea 26): store anything in a talisman and let it out later as it went in. Casting seals what you
 * aim at: a shot coming at you, a block or a pool of lava, from Fabled a worn-down creature, another's relic shot or a
 * lightning bolt that just fell, and at Mythic part of a boss's power for the fight (it hits softer while you hold
 * it, and the talisman lets that power out on whatever you aim it at). Sneak-cast lets out the chosen talisman where
 * you look. The talisman case is on the panel (core.seal.SealCase): talismans can be taken out as items, traded and
 * given, used by anyone, and put back.
 *
 * <p>Only the {@code seal} delivery binds it ({@code rite:seals}), so it is always cast. Standing alone, its case holds
 * two more and its seal is stronger.
 */
public final class SealsRite implements RiteKind {
    public static final String ID = "seals";
    public static final String DELIVERY = "seal";
    /** The modifier: a stronger seal and a slot more. */
    public static final String IRON_SEAL = "iron_seal";
    /** The motif: the relic's casts sometimes lay a talisman on the ground that springs on what comes near. */
    public static final String TRAP_SEAL = "trap_seal";
    /** The payload: what it hits is seal-marked, sealable from far off and sooner. */
    public static final String SEAL_MARK = "seal_mark";

    static final int[] SLOTS = {3, 3, 3, 4, 6};
    static final int[] STRENGTH = {4, 4, 4, 8, 14};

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
        boolean iron = ctx.has(IRON_SEAL);
        return Rite.of(ID, Rite.CAST, "slots", SLOTS[t] + (alone ? 2 : 0) + (iron ? 1 : 0), "strength", STRENGTH[t] + (alone ? 2 : 0) + (iron ? 4 : 0),
                "creatures", ctx.rarity().atLeast(Rarity.FABLED), "casts", ctx.rarity().atLeast(Rarity.FABLED), "bosses", ctx.rarity() == Rarity.MYTHIC,
                "iron", iron);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        SealSpec s = SealSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".seal", s.slots(), s.strength()));
        out.add(SignatureText.Line.rite(ID + ".release"));
        if (s.creatures()) out.add(SignatureText.Line.rite(ID + ".creatures", Math.round(s.strength() * SealSpec.HEALTH_PER)));
        if (s.casts()) out.add(SignatureText.Line.rite(ID + ".casts"));
        if (s.bosses()) out.add(SignatureText.Line.rite(ID + ".bosses", Math.round(SealSpec.BOSS_WEAKEN * 100), SealSpec.BOSS_SECONDS));
        out.add(SignatureText.Line.rite(ID + ".case"));
        if (s.iron()) out.add(SignatureText.Line.rite(ID + ".iron"));
        return out;
    }

    /** What a press does: cast seals what you aim at; sneak-cast lets out the chosen talisman. */
    public static final String SEAL = "seal", RELEASE = "release";

    /**
     * A seals relic's actions now (core.cast.CastBindings).
     *
     * @param holding the case holds a talisman to let out
     */
    public static List<CastBindings.Action> actions(boolean holding) {
        List<CastBindings.Action> out = new ArrayList<>();
        out.add(CastBindings.Action.of(SEAL, 3, CastBindings.Input.CAST));
        if (holding) out.add(CastBindings.Action.of(RELEASE, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Seal", "Talisman", "Ward", "Binding", "Ofuda", "Sigil");
    private static final List<String> OF = List.of("Holding", "the Kept Storm", "Stilled Things", "the Paper Prison", "Patience",
            "the Last Word");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
