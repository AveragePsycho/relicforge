package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.dream.DreamSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dreamwalker (cornerstone idea 25): put a creature to sleep and walk into its dream, a small arena in the pocket
 * dimension built from what it is (core.dream.DreamTheme), where its fears come at you in waves. Win and you take
 * something out: a memory (its loot), a weakness (it takes more harm for a while), or, once you've won a dream of its
 * kind before, its loyalty. Dream trophies (core.dream.DreamJournal) change what you can bring back. At night a
 * sleeping villager or ally can be visited instead, for a rested buff each. From Fabled a boss grown drowsy can be
 * walked into (its memory waits at the end, and its weakness is worth the most); at Mythic allies standing close walk in
 * with you.
 *
 * <p>Only the {@code dreamwalk} delivery binds it ({@code rite:dreamwalker}), so it is always cast. Standing alone, its
 * dreams last longer and give more.
 */
public final class DreamwalkerRite implements RiteKind {
    public static final String ID = "dreamwalker";
    public static final String DELIVERY = "dreamwalk";
    /** The modifier: longer dreams, weaker fears, a stronger shove, more taken out. */
    public static final String LUCID = "lucid";
    /** The motif: the relic's casts sometimes hurt every sleeper near through its dream, and send the drowsy under. */
    public static final String NIGHTMARE = "nightmare";
    /** The payload: what it hits grows drowsy, and falls asleep if it's badly hurt. */
    public static final String DROWSE = "drowse";

    static final int[] LULL_SECONDS = {4, 4, 6, 7, 8};
    static final int[] DREAM_SECONDS = {45, 45, 50, 60, 70};
    static final int[] WAVES = {2, 2, 2, 3, 3};
    static final int[] FEARS = {3, 3, 3, 4, 4};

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
        boolean lucid = ctx.has(LUCID);
        int dream = DREAM_SECONDS[t] + (alone ? 15 : 0) + (lucid ? 15 : 0);
        double reward = (1 + 0.15 * t) * (alone ? 1.25 : 1) * (lucid ? 1.2 : 1);
        return Rite.of(ID, Rite.CAST, "lull_seconds", LULL_SECONDS[t], "dream_seconds", dream, "waves", WAVES[t], "fears", FEARS[t],
                "fear_health", lucid ? 0.75 : 1.0, "reward", Math.round(reward * 100) / 100.0,
                "bosses", ctx.rarity().atLeast(Rarity.FABLED), "shared", ctx.rarity() == Rarity.MYTHIC, "lucid", lucid);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        DreamSpec s = DreamSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".lull", s.lullSeconds()));
        out.add(SignatureText.Line.rite(ID + ".dream", s.dreamSeconds(), s.waves(), s.fears()));
        out.add(SignatureText.Line.rite(ID + ".take", DreamSpec.memoryRolls(s.reward()), Math.round(DreamSpec.WEAKNESS_SECONDS * s.reward())));
        out.add(SignatureText.Line.rite(ID + ".trophies"));
        out.add(SignatureText.Line.rite(ID + ".visit", DreamSpec.VISIT_SECONDS));
        if (s.bosses()) out.add(SignatureText.Line.rite(ID + ".bosses"));
        if (s.shared()) out.add(SignatureText.Line.rite(ID + ".shared", DreamSpec.MAX_WALKERS - 1));
        if (s.lucid()) out.add(SignatureText.Line.rite(ID + ".lucid"));
        return out;
    }

    /** Outside a dream: cast lulls what you look at, or walks into its dream if it sleeps; sneak-cast visits a sleeper. */
    public static final String DREAM = "dream", VISIT = "visit";
    /** Inside one: cast shoves the fears back; sneak-cast wakes you (and anyone with you) empty-handed. */
    public static final String SHOVE = "shove", WAKE = "wake";

    /** A dreamwalker relic's actions now (core.cast.CastBindings). */
    public static List<CastBindings.Action> actions(boolean dreaming) {
        if (dreaming) return List.of(CastBindings.Action.of(SHOVE, 3, CastBindings.Input.CAST), CastBindings.Action.of(WAKE, 3, CastBindings.Input.SNEAK_CAST));
        return List.of(CastBindings.Action.of(DREAM, 3, CastBindings.Input.CAST), CastBindings.Action.of(VISIT, 3, CastBindings.Input.SNEAK_CAST));
    }

    private static final List<String> TITLE = List.of("Pillow", "Lantern", "Lullaby", "Censer", "Nightcap", "Veil");
    private static final List<String> OF = List.of("Deep Sleep", "the Dreamwalker", "Other Nights", "the Sandman", "Waking Dreams",
            "the Long Night");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
