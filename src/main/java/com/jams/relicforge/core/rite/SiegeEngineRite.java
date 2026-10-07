package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Siege engine, a Fabled set piece (rf127, idea F11): casting raises a war machine of conjured blocks where you
 * aim, which stands for a while. Cast again within reach of it, or have anyone sneak-use it, and it fires where they
 * look: a ballista looses a heavy bolt of the relic's payloads; a trebuchet (earth, force, fire and ice relics)
 * hurls a boulder of its material that lands in a blast. Its ammunition is the relic's payload. Only the
 * {@code siege_engine} delivery performs it.
 *
 * <p>Parameters: seconds (how long it stands), share (relic hits a shot), reload (ticks between shots), kind
 * (0 ballista, 1 trebuchet).
 */
public final class SiegeEngineRite implements RiteKind {
    public static final String ID = "siege_engine";

    /** Elements whose engine is a trebuchet. */
    public static final Set<String> TREBUCHET = Set.of("earth", "force", "fire", "ice");
    /** How close you must stand to work it. */
    public static final double CREW_REACH = 4;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.FABLED;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int seconds = 45 + 15 * rng.fork("seconds").nextInt(0, 2);                          // 45 to 60
        boolean treb = TREBUCHET.contains(ctx.leadElement());
        double share = Math.round(rng.fork("share").nextDouble(2.0, 2.6) * (treb ? 1.2 : 1) * 1000) / 1000.0;
        int reload = treb ? 50 : 30;
        return Rite.of(ID, Rite.CAST, "seconds", seconds, "share", share, "reload", reload, "kind", treb ? 1 : 0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        boolean treb = rite.integer("kind", 0) == 1;
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + (treb ? ".raise_trebuchet" : ".raise_ballista"), rite.integer("seconds", 45)));
        out.add(SignatureText.Line.rite(ID + (treb ? ".fire_trebuchet" : ".fire_ballista"),
                String.format(Locale.ROOT, "%.0f", rite.num("share", 2) * refDamage), StasisRite.fmt(rite.integer("reload", 30) / 20.0)));
        out.add(SignatureText.Line.rite(ID + ".crew"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "earth", List.of("Stone", "Quarry", "Rampart"),
            "fire", List.of("Burning", "Molten", "Ember"),
            "ice", List.of("Frost", "Rime", "Glacier"),
            "force", List.of("Iron", "Ram", "Breaker"));

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        boolean treb = rite.integer("kind", 0) == 1;
        String noun = treb ? rng.pick(List.of("Trebuchet", "Mangonel", "Catapult")) : rng.pick(List.of("Ballista", "Scorpion", "Bolt-thrower"));
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("War", "Siege", "Great"))) + " " + noun;
    }
}
