package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.release.ReleaseRules;
import com.jams.relicforge.core.release.SpiritNames;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * Release (Jams 2026-10-19): a sealed blade with a spirit inside, a cornerstone a whole build grows round, like
 * necromancy and the fold. Casting draws the sealed blade. Each stage of its release is learned by beating its spirit in
 * a duel (runtime release.SpiritTrials, from the relic's spirit page), and then the blade can be released: it changes
 * shape, you hit harder and move faster for a while, and its presses become the techniques its duels taught you (the
 * martial arts, swung with the blade). Rare learns the Release, Fabled the Full Release (a great change, armour and a
 * long rest), and Mythic Union, a third stage nobody else gets that changes the rules: the spirit fights beside you and
 * the blade's blows hold the release open.
 *
 * <p>What it collects is the {@link com.jams.relicforge.core.release.SpiritBond}: stages, duels and techniques, chosen
 * on the panel. Other relics' entries only matter beside it: modifiers {@code quick_release} and
 * {@code sustained_release} on the blade itself, the {@code kindred_edge} motif and the {@code spirit_cut} payload on
 * the rest of the kit. Numbers are in {@link ReleaseRules}.
 *
 * <p>Parameters: form, release_form, full_form (the blade's three shapes), release_art, full_art, union_art (the first
 * technique each stage teaches), release_seconds, full_seconds, union_seconds, power (extra damage on top of the
 * stage's), stages (the highest it can learn), name and call (the spirit's), quick and sustained (the modifiers), alone.
 */
public final class ReleaseRite implements RiteKind {
    public static final String ID = "release";
    public static final String DELIVERY = "release";

    /** Press actions (core.cast.CastBindings). */
    public static final String DRAW = "release_draw", RELEASE = "release_release", FULL = "release_full", UNION = "release_union",
            TECH = "release_tech", TECH_SECOND = "release_tech_second", TECH_FULL = "release_tech_full", TECH_UNION = "release_tech_union",
            SEAL = "release_seal";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Only the release delivery performs it: a blade that isn't drawn has nothing to release. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        String element = ctx.leadElement();
        boolean alone = ctx.standsAlone(), quick = ctx.has("quick_release"), sustained = ctx.has("sustained_release");
        double length = (alone ? ReleaseRules.ALONE_LENGTH : 1.0) * (sustained ? ReleaseRules.SUSTAINED : 1.0);
        int above = Math.max(0, t - Rarity.RARE.ordinal());
        int stages = ReleaseRules.maxStage(t);
        String form = rng.fork("form").pick(ReleaseRules.sealedForms(element));
        List<String> released = new ArrayList<>(ReleaseRules.releaseForms(element));
        if (released.size() > 1) released.remove(form); // it changes shape when it wakes
        String releaseForm = rng.fork("release_form").pick(released);
        SeededRandom full = rng.fork("full_form");
        String fullForm = full.chance(0.3) ? full.pick(List.of("katana", "blade"))
                : full.pick(List.of("greatsword", "greataxe", "scythe", "hammer", "halberd"));
        double releaseSeconds = (30 + 5 * above + rng.fork("release_seconds").nextInt(0, 5)) * length;
        double fullSeconds = (20 + 4 * above + rng.fork("full_seconds").nextInt(0, 4)) * length;
        double unionSeconds = 24 * length;
        double power = round(0.05 * above + (alone ? 0.1 : 0) + rng.fork("power").nextDouble(0, 0.05));
        String releaseArt = rng.fork("release_art").pick(ReleaseRules.RELEASE_ARTS);
        String fullArt = rng.fork("full_art").pick(ReleaseRules.FULL_ARTS);
        SeededRandom spirit = new SeededRandom(ctx.seed()).fork("spirit");
        return Rite.of(ID, Rite.CAST, "form", form, "release_form", releaseForm, "full_form", fullForm,
                "release_art", releaseArt, "full_art", fullArt, "union_art", ReleaseRules.UNION_ARTS.get(0),
                "release_seconds", round(releaseSeconds), "full_seconds", round(fullSeconds), "union_seconds", round(unionSeconds),
                "power", power, "stages", stages, "name", SpiritNames.name(element, spirit), "call", SpiritNames.call(element, spirit),
                "quick", quick, "sustained", sustained, "alone", alone);
    }

    // --- reading a rite -----------------------------------------------------------------------------

    /** The blade's shape at {@code stage}. */
    public static String form(Rite rite, int stage) {
        return switch (stage) {
            case ReleaseRules.RELEASE -> rite.str("release_form", "greatsword");
            case ReleaseRules.FULL, ReleaseRules.UNION -> rite.str("full_form", "greatsword");
            default -> rite.str("form", "katana");
        };
    }

    /** Ticks {@code stage} lasts. */
    public static int ticks(Rite rite, int stage) {
        return ReleaseRules.stageTicks(stage, rite.num("release_seconds", 30), rite.num("full_seconds", 20), rite.num("union_seconds", 24));
    }

    /** The extra share of attack damage at {@code stage}. */
    public static double damage(Rite rite, int stage) {
        return stage <= 0 ? 0 : ReleaseRules.DAMAGE[Math.min(stage, ReleaseRules.UNION)] + rite.num("power", 0);
    }

    public static int stages(Rite rite) {
        return Math.max(0, Math.min(ReleaseRules.UNION, rite.integer("stages", 1)));
    }

    /** The technique a stage teaches first. */
    public static String firstArt(Rite rite, int stage) {
        return switch (stage) {
            case ReleaseRules.RELEASE -> rite.str("release_art", ReleaseRules.RELEASE_ARTS.get(0));
            case ReleaseRules.FULL -> rite.str("full_art", ReleaseRules.FULL_ARTS.get(0));
            case ReleaseRules.UNION -> rite.str("union_art", ReleaseRules.UNION_ARTS.get(0));
            default -> "";
        };
    }

    // --- presses ------------------------------------------------------------------------------------

    /**
     * Where a press finds the blade.
     *
     * @param active    the stage released now (0: sealed)
     * @param drawn     the sealed blade is in hand
     * @param learned   the highest stage learned
     * @param rested    the blade may be released again (sealed only)
     * @param quick     quick_release: it releases straight from the sheath
     * @param secondary the Release has a second technique chosen
     */
    public record Press(int active, boolean drawn, int learned, boolean rested, boolean quick, boolean secondary) {}

    /**
     * What a press could do (for CastBindings.assign). Sealed: cast draws the blade, or releases it once a stage is
     * learned and it's in hand (or quick); sneak-cast goes straight to the Full Release. Released: cast is the stage's
     * technique, and sneak-cast climbs to the next stage you know, else the Release's second technique, else seals it
     * (in the Full Release, short of Union, sneak-cast is the Release's second technique, or its first).
     */
    public static List<Action> actions(Press p) {
        List<Action> out = new ArrayList<>();
        switch (p.active()) {
            case ReleaseRules.RELEASE -> {
                out.add(Action.of(TECH, 6, Input.CAST));
                if (p.learned() >= ReleaseRules.FULL) out.add(Action.of(FULL, 5, Input.SNEAK_CAST));
                else if (p.secondary()) out.add(Action.of(TECH_SECOND, 5, Input.SNEAK_CAST));
                else out.add(Action.of(SEAL, 4, Input.SNEAK_CAST));
            }
            case ReleaseRules.FULL -> {
                out.add(Action.of(TECH_FULL, 6, Input.CAST));
                if (p.learned() >= ReleaseRules.UNION) out.add(Action.of(UNION, 5, Input.SNEAK_CAST));
                // The Release's second technique lives here once sneak-cast climbs out of the Release.
                else out.add(Action.of(p.secondary() ? TECH_SECOND : TECH, 5, Input.SNEAK_CAST));
            }
            case ReleaseRules.UNION -> {
                out.add(Action.of(TECH_UNION, 6, Input.CAST));
                out.add(Action.of(TECH_FULL, 5, Input.SNEAK_CAST));
            }
            default -> {
                boolean ready = p.learned() >= ReleaseRules.RELEASE && p.rested() && (p.drawn() || p.quick());
                if (ready) out.add(Action.of(RELEASE, 6, Input.CAST));
                if (ready && p.learned() >= ReleaseRules.FULL) out.add(Action.of(FULL, 5, Input.SNEAK_CAST));
                // Drawing (or drawing again, for a fresh blade) takes whatever press is left.
                if (!p.drawn() || !ready) out.add(Action.of(DRAW, 3, Input.CAST, Input.SNEAK_CAST));
            }
        }
        return out;
    }

    // --- words --------------------------------------------------------------------------------------

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int stages = stages(rite);
        out.add(SignatureText.Line.rite(ID + ".cast", formName(form(rite, 0))));
        out.add(SignatureText.Line.rite(ID + ".duel"));
        if (stages >= ReleaseRules.RELEASE) out.add(SignatureText.Line.rite(ID + ".release", ReleaseRules.STAGE_LEVEL[1],
                formName(form(rite, 1)), secs(ticks(rite, 1)), SignatureText.percent(damage(rite, 1)),
                SignatureText.percent(ReleaseRules.SPEED[1]), restSecs(rite, 1)));
        if (stages >= ReleaseRules.FULL) out.add(SignatureText.Line.rite(ID + ".full", ReleaseRules.STAGE_LEVEL[2],
                formName(form(rite, 2)), secs(ticks(rite, 2)), SignatureText.percent(damage(rite, 2)),
                Math.round(ReleaseRules.ARMOR[2]), secs(exhaustion(rite)), restSecs(rite, 2)));
        if (stages >= ReleaseRules.UNION) out.add(SignatureText.Line.rite(ID + ".union", ReleaseRules.STAGE_LEVEL[3],
                secs(ticks(rite, 3)), SignatureText.percent(damage(rite, 3)), secs(ReleaseRules.UNION_EXTEND_TICKS),
                Math.round(ReleaseRules.UNION_CAP)));
        out.add(SignatureText.Line.rite(ID + ".techniques", ReleaseRules.slots(1, rite.flag("alone"))));
        if (rite.flag("quick")) out.add(SignatureText.Line.rite(ID + ".quick", SignatureText.percent(1 - ReleaseRules.QUICK_REST)));
        if (rite.flag("sustained")) out.add(SignatureText.Line.rite(ID + ".sustained", SignatureText.percent(ReleaseRules.SUSTAINED - 1)));
        return out;
    }

    /** Exhaustion after a Full Release or Union. */
    public static int exhaustion(Rite rite) {
        return rite.flag("sustained") ? ReleaseRules.EXHAUSTION_TICKS / 2 : ReleaseRules.EXHAUSTION_TICKS;
    }

    private static long restSecs(Rite rite, int stage) {
        return Math.round(ReleaseRules.restTicks(stage, rite.flag("quick")) / 20.0);
    }

    private static long secs(int ticks) {
        return Math.round(ticks / 20.0);
    }

    /** A form's name for a line ("Greatsword"): lines carry plain arguments. */
    static String formName(String form) {
        return form.isEmpty() ? form : Character.toUpperCase(form.charAt(0)) + form.substring(1);
    }

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return SpiritNames.sealedName(rng);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
