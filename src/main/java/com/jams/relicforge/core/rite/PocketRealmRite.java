package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.realm.RealmSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Folds a piece of the world into a pocket (the Blanket Fort archetype). Casting a relic whose
 * delivery performs it ({@code fold}) lifts the space around you, a tent, box or dome of it, out of
 * the world and into a cell of the pocket dimension, and you go in with it; a threshold (the fort's
 * flap) stands where it was. Inside, cast again to step out; sneak-cast beside the threshold to fold
 * it back. Numbers and shapes are in {@link RealmSpec}; the layout rules in {@code core.realm}.
 *
 * <p>Parameters: width, height, depth (blocks), shape (tent, box, dome), rooms (pockets the relic
 * can hold at once), guests (allies who may come in), entry (threshold, or anywhere at Mythic),
 * sanctuary (share of max health healed a second inside), cooldown (seconds), capture (move or copy).
 * Standing alone (rf63) it holds a room and two guests more, heals twice as fast and comes back sooner.
 * joined (rf64, from the Mythic {@link #QUILTED} motif): each fold joins the earlier ones in one pocket.
 * regrow (rf64, 1 by default, 0 to turn it off): the world grows back over a moved space.
 * doorways (rf141, Fabled 2, Mythic 4, one more standing alone): doors in the world anchored to its rooms;
 * walk through one to step in, and a door inside anchored to it leads back out there.
 */
public final class PocketRealmRite implements RiteKind {
    public static final String ID = "pocket_realm";

    /** By tier from Rare: half-width, height, rooms, guests, sanctuary, cooldown. */
    static final int[] HALF_WIDTH = {3, 5, 7};
    static final int[] HEIGHT = {5, 7, 9};
    static final int[] ROOMS = {1, 2, 3};
    static final int[] GUESTS = {0, 2, 4};
    static final double[] SANCTUARY = {0.005, 0.01, 0.02};
    static final int[] COOLDOWN = {60, 45, 30};
    /** Doors in the world it may anchor to its rooms (rf141): none at Rare, then 2 and 4. */
    static final int[] DOORWAYS = {0, 2, 4};
    /** The Mythic motif that sews a fold relic's pockets into one (rf64): the Blanket Fort's own trick. */
    public static final String QUILTED = "quilted";
    /** The spacious modifier makes it this much wider and taller. */
    public static final double SPACIOUS = 1.5;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** A place you go: only a relic whose cast performs it. */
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
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean spacious = ctx.has("spacious");
        int half = HALF_WIDTH[t] + rng.fork("w").nextInt(0, 1);
        int halfDepth = HALF_WIDTH[t] + rng.fork("d").nextInt(0, 1);
        int height = HEIGHT[t] + rng.fork("h").nextInt(0, 1);
        if (spacious) {
            half = (int) Math.round(half * SPACIOUS);
            halfDepth = (int) Math.round(halfDepth * SPACIOUS);
            height = (int) Math.round(height * SPACIOUS);
        }
        half = Math.min(half, RealmSpec.MAX_HALF);
        halfDepth = Math.min(halfDepth, RealmSpec.MAX_HALF);
        height = Math.min(height, RealmSpec.MAX_HEIGHT);
        String shape = rng.fork("shape").pickWeighted(RealmSpec.SHAPES, s -> switch (s) {
            case RealmSpec.TENT -> 4;
            default -> 3;
        });
        String entry = ctx.rarity() == Rarity.MYTHIC ? RealmSpec.ANYWHERE : RealmSpec.THRESHOLD;
        boolean alone = ctx.standsAlone();
        return Rite.of(ID, Rite.CAST,
                "width", 2 * half + 1, "height", height, "depth", 2 * halfDepth + 1, "shape", shape,
                "rooms", ROOMS[t] + (alone ? 1 : 0), "guests", GUESTS[t] + (alone ? 2 : 0), "entry", entry,
                "sanctuary", SANCTUARY[t] * (alone ? 2 : 1),
                "cooldown", alone ? Math.round(COOLDOWN[t] * 0.75) : COOLDOWN[t], "capture", RealmSpec.MOVE,
                "joined", ctx.has(QUILTED) ? 1 : 0, "regrow", 1,
                "doorways", DOORWAYS[t] > 0 ? DOORWAYS[t] + (alone ? 1 : 0) : 0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        RealmSpec s = RealmSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast." + s.shape(), s.width(), s.height(), s.depth()));
        out.add(SignatureText.Line.rite(ID + ".return." + (s.regrows() ? "regrow" : s.capture())));
        out.add(SignatureText.Line.rite(ID + ".rooms", s.rooms(), s.guests()));
        if (s.joined() && s.rooms() > 1) out.add(SignatureText.Line.rite(ID + ".joined"));
        if (s.anywhere()) out.add(SignatureText.Line.rite(ID + ".anywhere"));
        if (s.anywhere() && s.rooms() > 1) out.add(SignatureText.Line.rite(ID + ".sneak_fold"));
        int doors = rite.integer("doorways", 0);
        if (doors > 0) out.add(SignatureText.Line.rite(ID + ".doorways", doors));
        if (s.sanctuary() > 0) out.add(SignatureText.Line.rite(ID + ".sanctuary", SignatureText.percent(s.sanctuary())));
        out.add(SignatureText.Line.rite(ID + ".cooldown", s.cooldownSeconds()));
        return out;
    }

    private static final Map<String, List<String>> NOUN = Map.of(
            RealmSpec.TENT, List.of("Fort", "Hideaway", "Pavilion"),
            RealmSpec.BOX, List.of("Den", "Cubby", "Back Room"),
            RealmSpec.DOME, List.of("Burrow", "Bubble", "Sanctum"));

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Folded", "Tucked", "Pocketed"),
            "void", List.of("Hollow", "Unlit", "Starless"),
            "psychic", List.of("Dreamt", "Imagined", "Daydream"),
            "earth", List.of("Buried", "Quarried", "Cellar"),
            "ice", List.of("Snowbound", "Igloo", "Frosted"));

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        String shape = rite.str("shape", RealmSpec.TENT);
        List<String> adjectives = new ArrayList<>(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Pocket", "Secret", "Spare")));
        if (shape.equals(RealmSpec.TENT)) adjectives.add("Blanket"); // a fort of blankets, as forts should be
        return "the " + rng.pick(adjectives) + " " + rng.pick(NOUN.get(shape));
    }

    // --- what a cast does (rf72) -----------------------------------------------------------------

    /** Actions a fold relic's cast can take. */
    public static final String LEAVE = "fold_leave", ENTER = "fold_enter", UNFOLD = "fold_unfold",
            ENTER_ANYWHERE = "fold_enter_anywhere", FOLD = "fold_new";

    /**
     * Where a fold relic's bearer stands, as far as a cast is concerned.
     *
     * @param inside        in a pocket
     * @param nearThreshold beside one of this relic's thresholds
     * @param hasPockets    this relic holds at least one pocket
     * @param anywhere      its pockets can be entered from anywhere (entry "anywhere", Mythic)
     */
    public record Where(boolean inside, boolean nearThreshold, boolean hasPockets, boolean anywhere) {}

    /**
     * What a cast could do from {@code w}, for {@link CastBindings#assign}. Inside, it steps out. By a
     * threshold, cast steps in and sneak-cast folds the space back. Anywhere else it folds a new space
     * (a full relic says so), unless it can step in from anywhere: then cast steps in and sneak-cast
     * folds, which is how a quilted relic sews on its next room.
     */
    public static List<Action> actions(Where w) {
        if (w.inside()) return List.of(Action.of(LEAVE, 5, Input.CAST, Input.SNEAK_CAST));
        if (w.nearThreshold()) return List.of(Action.of(ENTER, 4, Input.CAST), Action.of(UNFOLD, 4, Input.SNEAK_CAST));
        List<Action> out = new ArrayList<>();
        if (w.hasPockets() && w.anywhere()) out.add(Action.of(ENTER_ANYWHERE, 3, Input.CAST));
        out.add(Action.of(FOLD, 2, Input.CAST, Input.SNEAK_CAST));
        return out;
    }
}

