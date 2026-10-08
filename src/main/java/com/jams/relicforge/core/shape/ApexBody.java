package com.jams.relicforge.core.shape;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.List;

/**
 * The body a Mythic {@code metamorph} relic lets you become ({@link Shape#APEX}): a whole Facsimile, upright or
 * hunched, rolled from the relic's seed and grown from its shapes. Both arms are its first arms shape; a carapace,
 * hump, tendrils or eyes grow where its shapes put them; a rib maw splits its chest (it feeds); it wears your face on
 * a borrowed head; its skin is biomass. Always the same body for the same relic.
 */
public final class ApexBody {
    private ApexBody() {}

    /** Plans a player-driven body can walk in (it moves as you do: on two legs). */
    private static final List<String> PLANS = List.of("upright", "hunched");

    public static BodyGenome of(long relicSeed, List<Shape> shapes, BodyPool pool, int tint) {
        long seed = Seeds.combine(relicSeed, Seeds.ofString("metamorph/apex"));
        BodyGenome base = null;
        for (int i = 0; i < 64 && base == null; i++) {
            BodyGenome g = BodyGenerator.generate(pool, Seeds.combine(seed, i));
            if (PLANS.contains(g.plan()) && g.segments() <= 1) base = g;
        }
        if (base == null) base = BodyGenerator.generate(pool, seed);

        String arm = base.armL();
        for (Shape s : shapes) {
            if (s.slot == Shape.Slot.ARMS && pool.get(BodyPart.Slot.ARM, s.arm).isPresent()) {
                arm = s.arm;
                break;
            }
        }
        List<BodyGenome.Growth> growths = new ArrayList<>();
        add(pool, growths, "rib_maw", 0, "chest");
        // Hides first (they want the back), then what can grow anywhere.
        if (shapes.contains(Shape.CARAPACE)) {
            add(pool, growths, "carapace", 0, "back");
            add(pool, growths, "bone_spurs", -1, "crown");
        }
        if (shapes.contains(Shape.MUSCLEMASS)) add(pool, growths, "hump", 0, "back");
        if (shapes.contains(Shape.TENDRILS)) {
            add(pool, growths, "tendrils", 0, "side_l");
            add(pool, growths, "tendrils", 0, "side_r");
        }
        if (shapes.contains(Shape.MANY_EYES)) {
            add(pool, growths, "eye_cluster", -1, "crown");
            add(pool, growths, "eye_stalk", 0, "back");
        }
        String head = pool.get(BodyPart.Slot.HEAD, "borrowed").isPresent() ? "borrowed" : base.head();
        String skin = pool.get(BodyPart.Slot.SKIN, "biomass").isPresent() ? "biomass" : base.skin();
        String gait = base.gait().equals("stutter") || base.gait().equals("glide") ? "offbeat" : base.gait();
        // Legs it can run on: stilts would hold it far too tall and frail.
        String legL = "stilts".equals(base.legL()) ? "backward_knee" : base.legL();
        String legR = "stilts".equals(base.legR()) ? "backward_knee" : base.legR();
        // (rf147) The relic's own legs, if it grows any.
        for (Shape s : shapes) {
            if (s.slot == Shape.Slot.LEGS && pool.get(BodyPart.Slot.LEG, s.arm).isPresent()) {
                legL = s.arm;
                legR = s.arm;
                break;
            }
        }
        BodyGenome g = new BodyGenome(seed, base.plan(), base.torso(), 1, head, arm, arm, legL, legR, List.copyOf(growths),
                skin, gait, List.of(), 1.0, tint);
        // Scaled to stand ShapeRules.APEX_HEIGHT tall, whatever its legs and neck.
        double h = BodyAssembly.assemble(pool, g).heightBlocks();
        double scale = Math.max(ShapeRules.APEX_SCALE_MIN, Math.min(ShapeRules.APEX_SCALE_MAX, ShapeRules.APEX_HEIGHT / Math.max(0.5, h)));
        return new BodyGenome(seed, g.plan(), g.torso(), 1, head, arm, arm, g.legL(), g.legR(), g.growths(), skin, gait, List.of(), scale, tint);
    }

    private static void add(BodyPool pool, List<BodyGenome.Growth> into, String part, int segment, String socket) {
        if (pool.get(BodyPart.Slot.GROWTH, part).isEmpty()) return;
        for (BodyGenome.Growth g : into) if (g.segment() == segment && g.socket().equals(socket)) return; // one per socket
        into.add(new BodyGenome.Growth(part, segment, socket));
    }
}
