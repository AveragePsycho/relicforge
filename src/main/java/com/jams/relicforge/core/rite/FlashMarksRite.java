package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.flash.FlashSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * Flash Marks (cornerstone idea 30): cast throws a marked blade. It sticks where it lands, in a wall or in a creature
 * (an ally takes the mark unhurt), and sneak-cast flashes you to the mark nearest your look. A foe's mark is spent
 * with a strike as you arrive behind it. On the panel you ink the weapon in your hand, so whoever carries it is a mark
 * you can always reach, and you can pick the next flash's mark there. From Fabled, allies touching you flash with you.
 * At Mythic a mark picked on the panel can be in another world.
 *
 * <p>Only the {@code flash_marks} delivery binds it ({@code rite:flash_marks}), so it is always cast. Standing alone,
 * it keeps two more marks.
 */
public final class FlashMarksRite implements RiteKind {
    public static final String ID = "flash_marks";
    public static final String DELIVERY = "flash_marks";
    /** The modifier: more marks and inks, and marks last twice as long. */
    public static final String MANY_MARKS = "many_marks";
    /** The motif: a cast now and then leaves an afterimage that strikes round where you stood. */
    public static final String AFTERIMAGE = "flash_image";
    /** The payload: you flash to just behind what it hits. */
    public static final String FLASH_MARK = "flash_mark";

    static final int[] MARKS = {3, 3, 3, 5, 7};
    static final int[] SECONDS = {60, 60, 60, 120, 300};
    static final int[] INKS = {1, 1, 1, 2, 3};
    static final int[] REACH = {48, 48, 48, 96, 256};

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
        boolean many = ctx.has(MANY_MARKS);
        return Rite.of(ID, Rite.CAST, "marks", MARKS[t] + (ctx.standsAlone() ? 2 : 0) + (many ? 3 : 0), "seconds", SECONDS[t] * (many ? 2 : 1),
                "inks", INKS[t] + (many ? 1 : 0), "reach", REACH[t], "carry", ctx.rarity().atLeast(Rarity.FABLED),
                "worlds", ctx.rarity() == Rarity.MYTHIC, "many", many);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        FlashSpec s = FlashSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".throw", AtlasRite.num(refDamage * FlashSpec.BLADE_SHARE), s.marks(), s.seconds()));
        out.add(SignatureText.Line.rite(ID + ".flash", s.reach(), AtlasRite.num(refDamage * FlashSpec.STRIKE_SHARE)));
        out.add(SignatureText.Line.rite(ID + ".ink", s.inks()));
        if (s.carry()) out.add(SignatureText.Line.rite(ID + ".carry"));
        if (s.worlds()) out.add(SignatureText.Line.rite(ID + ".worlds"));
        if (s.many()) out.add(SignatureText.Line.rite(ID + ".many"));
        return out;
    }

    /** What a press does: cast throws a marked blade, sneak-cast flashes to a mark. */
    public static final String THROW = "throw", FLASH = "flash";

    /** A Flash Marks relic's actions (core.cast.CastBindings). */
    public static List<CastBindings.Action> actions() {
        List<CastBindings.Action> out = new ArrayList<>();
        out.add(CastBindings.Action.of(THROW, 3, CastBindings.Input.CAST));
        out.add(CastBindings.Action.of(FLASH, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Mark", "Kunai", "Seal", "Brand", "Flash", "Sign");
    private static final List<String> OF = List.of("the Yellow Flash", "Every Place", "the Thrown Blade", "the Instant", "Two Places", "the Waiting Mark");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
