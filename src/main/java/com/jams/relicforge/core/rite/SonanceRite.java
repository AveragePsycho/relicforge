package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sonance, a cornerstone rite (idea 17, sound and frequency): every kind of creature and block rings at its own note
 * (core.sonance.Notes). The relic learns notes by hearing them and keeps them in its tuning library on the stack
 * (core.sonance.TuningLibrary, panel page "Tunings").
 *
 * <p>Cast through the {@code sonar} delivery:
 * <ul>
 *   <li><b>ping</b> (cast): a sonar pulse shows every creature around, and the blocks the library knows, through walls;
 *       it listens to whatever you look at (a creature or a block), one hearing toward learning it.</li>
 *   <li><b>strike</b> (sneak-cast, once a note is set on the panel): plays the chord. Creatures of a struck kind
 *       nearby take sonic damage and are stunned; blocks of a struck kind shatter. Rare plays one note;
 *       Fabled chords of two, Mythic of three, harder the more consonant they are.</li>
 *   <li><b>the world's note</b> (Mythic, sneak-cast once struck chords have filled the resonance): a quake that hurts
 *       and throws everything around and shatters every kind the library knows.</li>
 * </ul>
 * Every creature the bearer hurts, by any means, is heard too. On any other relic (bound by the {@code resonate} payload, or by
 * affinity) a hit sometimes rings the target's note: its kin nearby are hurt and stunned, twice as often for a kind
 * the library knows.
 *
 * <p>Standing alone it keeps two more tunings, strikes a quarter harder and a block wider, and rings half as often again.
 * The {@code perfect_pitch} modifier learns from one hearing, holds four more tunings and strikes a fifth harder; the
 * {@code echo} motif makes every strike ring a second time, at half strength.
 */
public final class SonanceRite implements RiteKind {
    public static final String ID = "sonance";
    public static final String DELIVERY = "sonar";
    /** Press actions (core.cast.CastBindings). */
    public static final String PING = "sonance_ping", STRIKE = "sonance_strike", WORLD = "sonance_world";
    public static final String PERFECT_PITCH = "perfect_pitch", ECHO = "echo";
    static final String SOUND = "sound";

    /** By tier from Rare. */
    static final int[] LIBRARY = {6, 10, 16};
    static final int[] CHORD = {1, 2, 3};
    static final int[] PING_RADIUS = {16, 20, 24};
    static final int[] PING_SECONDS = {6, 8, 10};
    static final int[] RADIUS = {6, 7, 8};
    static final double[] SHARE = {0.6, 0.7, 0.8};
    static final double[] STUN = {1.5, 2.0, 2.5};
    static final int[] BLOCKS = {12, 20, 32};
    /** The hardest block a strike shatters (stone is 1.5, iron ore 3, obsidian 50). */
    static final double[] HARDNESS = {3, 5, 50};
    static final double[] HIT_CHANCE = {0.15, 0.18, 0.22};
    static final int[] HIT_RADIUS = {6, 7, 8};
    static final double[] HIT_SHARE = {0.4, 0.5, 0.6};
    static final double[] HIT_COOLDOWN = {4, 3.5, 3};
    /** Hearings that teach a tuning. */
    public static final int NEED = 3;
    /** The world's note (Mythic). */
    public static final int QUAKE_RADIUS = 14;
    public static final double QUAKE_SHARE = 1.5;
    /** Resonance a strike that hits a struck kind builds (100 fills it). */
    public static final int RESONANCE_PER_STRIKE = 25;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast or hits to hear anything: a pure passive can't. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        // Sound is written as data, like psychic (so ElementBook reads it as psychic, and every psychic rite pulls at it too):
        // look for it by name, and lean hard, so a sound relic still most often becomes a Sonance one.
        if (ctx.elements().contains(SOUND) || ctx.hasElement(SOUND)) w += 8;
        if (ctx.hasElement("metal")) w += 1;
        if (ctx.hasElement("earth")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean pitch = ctx.has(PERFECT_PITCH);
        int library = LIBRARY[t] + (pitch ? 4 : 0) + (alone ? 2 : 0);
        int need = pitch ? 1 : NEED;
        if (ctx.castsAs(ID)) {
            double share = SHARE[t] + rng.fork("share").nextDouble(-0.05, 0.05);
            if (alone) share *= 1.25;
            if (pitch) share *= 1.2;
            return Rite.of(ID, Rite.CAST, "library", library, "need", need, "chord", CHORD[t],
                    "ping_radius", PING_RADIUS[t], "ping_seconds", PING_SECONDS[t],
                    "radius", RADIUS[t] + (alone ? 1 : 0), "share", round(share), "stun", STUN[t],
                    "blocks", BLOCKS[t], "hardness", HARDNESS[t],
                    "world", t == 2 ? 1 : 0, "echo", ctx.has(ECHO) ? 1 : 0);
        }
        double chance = HIT_CHANCE[t] * (alone ? 1.5 : 1);
        double share = HIT_SHARE[t] + rng.fork("share").nextDouble(-0.05, 0.05);
        if (pitch) share *= 1.2;
        return Rite.of(ID, Rite.HIT, "library", library, "need", need, "chance", round(chance), "radius", HIT_RADIUS[t],
                "share", round(share), "stun", 1.0, "cooldown", HIT_COOLDOWN[t], "echo", ctx.has(ECHO) ? 1 : 0);
    }

    /** What a press can do now: ping always; strike once a chord is set; the world's note when resonance is full. */
    public static List<Action> actions(boolean chordSet, boolean worldReady) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(PING, 3, Input.CAST));
        if (worldReady) out.add(Action.of(WORLD, 4, Input.SNEAK_CAST));
        if (chordSet) out.add(Action.of(STRIKE, 2, Input.SNEAK_CAST, Input.CAST));
        return out;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int need = rite.integer("need", NEED);
        if (rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".ping", rite.integer("ping_radius", 16), rite.integer("ping_seconds", 6)));
            out.add(SignatureText.Line.rite(need <= 1 ? ID + ".listen_once" : ID + ".listen", need));
            out.add(SignatureText.Line.rite(ID + ".library", rite.integer("library", 6)));
            out.add(SignatureText.Line.rite(ID + ".strike", rite.integer("radius", 6),
                    String.format(Locale.ROOT, "%.0f", rite.num("share", 0.6) * refDamage), String.format(Locale.ROOT, "%.1f", rite.num("stun", 1.5))));
            out.add(SignatureText.Line.rite(ID + ".shatter." + hardness(rite.num("hardness", 3)), rite.integer("blocks", 12)));
            int chord = rite.integer("chord", 1);
            if (chord > 1) out.add(SignatureText.Line.rite(ID + ".chord", chord));
            if (rite.integer("world", 0) > 0) {
                out.add(SignatureText.Line.rite(ID + ".world", 100 / RESONANCE_PER_STRIKE, QUAKE_RADIUS,
                        String.format(Locale.ROOT, "%.0f", QUAKE_SHARE * refDamage)));
            }
        } else {
            out.add(SignatureText.Line.rite(ID + ".hit", String.format(Locale.ROOT, "%.0f", rite.num("chance", 0.15) * 100),
                    rite.integer("radius", 6), String.format(Locale.ROOT, "%.0f", rite.num("share", 0.4) * refDamage)));
            out.add(SignatureText.Line.rite(ID + ".hit_known", rite.integer("library", 6), need));
        }
        if (rite.integer("echo", 0) > 0) out.add(SignatureText.Line.rite(ID + ".echo"));
        if (rite.cooldownSeconds() > 0) out.add(SignatureText.Line.rite("cooldown", String.format(Locale.ROOT, "%.1f", rite.num("cooldown", 0))));
        return out;
    }

    /** The hardest a strike breaks, for its line: up to ores, up to iron blocks, up to obsidian. */
    static String hardness(double h) {
        return h >= 50 ? "obsidian" : h >= 5 ? "metal" : "ore";
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "sound", List.of("Ringing", "Keening", "Humming"),
            "metal", List.of("Brazen", "Bell-Bright", "Tolling"),
            "earth", List.of("Rumbling", "Deep", "Groaning"),
            "psychic", List.of("Whispering", "Dreaming", "Murmuring"),
            "lightning", List.of("Crackling", "Buzzing", "Singing"));

    private static final List<String> NOUN = List.of("Chorus", "Resonance", "Tuning Fork", "Overtone", "Cantor", "Sounding");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        String lead = !ctx.elements().isEmpty() && ctx.elements().get(0).equals(SOUND) ? SOUND : ctx.leadElement();
        return "the " + rng.pick(ADJECTIVE.getOrDefault(lead, List.of("Singing", "Struck", "Sounding"))) + " "
                + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
