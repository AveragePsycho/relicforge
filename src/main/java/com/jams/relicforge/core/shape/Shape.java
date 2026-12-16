package com.jams.relicforge.core.shape;

import java.util.List;
import java.util.Optional;

/**
 * The shapes a {@code metamorph} relic can grow your body into (designed with Jams, 2026-10-07): each is one or more
 * Facsimile parts grafted onto you. Shapes sit in four slots worn at once, as Prototype runs an offensive power, a
 * defensive one and a way of seeing together (legs joined them in rf147, Jams's ask):
 * <ul>
 *   <li><b>arms</b> replace both forearms (only while your main hand is empty: your hands are the weapon);</li>
 *   <li><b>hide</b> grows over your torso, back or forearm;</li>
 *   <li><b>senses</b> open on your head and shoulders;</li>
 *   <li><b>legs</b> replace both legs from the hip: how you run, jump, land and climb.</li>
 * </ul>
 * {@code arm} is the limb part grafted on: an arm part onto both shoulders (or, for a hide that lives on one arm, the
 * part its piece is taken from), or for legs a leg part onto both hips; {@code growths} are growth parts as {@code part@where}, where is a {@link GraftPlace} (the head's crown,
 * temples or nape, the back or chest, a shoulder or its cap). A shape's affinity is its parts' own affinity lists put
 * together (see {@link ShapeRoll}).
 *
 * @param graftWidth  how much thicker the grafted arm is drawn than the part (a Facsimile arm is 2 pixels, yours 4)
 * @param graftLength how much shorter or longer than the part it is drawn; 0 for legs, which are fitted so their feet
 *                    stand exactly where yours do ({@link #LEG_DROP})
 */
public enum Shape {
    CLAWS("claws", Slot.ARMS, "claws", Roots.ARMS, 1.8, 0.62),
    BLADE("blade", Slot.ARMS, "blade", Roots.ARMS, 1.8, 0.6),
    HAMMERFIST("hammerfist", Slot.ARMS, "hammerfist", Roots.ARMS, 0.95, 0.62),
    WHIPFIST("whipfist", Slot.ARMS, "whipfist", Roots.ARMS, 1.8, 0.62),
    TENDRILS("tendrils", Slot.ARMS, "grasping", with(Roots.ARMS, "tendrils@back"), 1.7, 0.6),
    CARAPACE("carapace", Slot.HIDE, "", List.of("carapace@back", "carapace@chest", "pauldron@shoulder_cap_l", "pauldron@shoulder_cap_r"), 1, 1),
    BONE_SHIELD("bone_shield", Slot.HIDE, "bone_shield", List.of(), 1.6, 0.62),
    MUSCLEMASS("musclemass", Slot.HIDE, "swollen", with(Roots.ARMS, "hump@back"), 1.0, 0.62),
    MANY_EYES("many_eyes", Slot.SENSES, "", List.of("eye_spread@temple_l", "eye_spread@temple_r", "eye_spread@nape", "eye_stalk@upper_back"), 1, 1),
    // rf147: metamorphic legs. Hindlegs run and leap; pillars won't be moved and land like a meteor; clingers climb walls.
    HINDLEGS("hindlegs", Slot.LEGS, "backward_knee", List.of("sinew_roots@hip_l", "sinew_roots@hip_r"), 1.3, 0),
    PILLARS("pillars", Slot.LEGS, "stumps", List.of("sinew_roots@hip_l", "sinew_roots@hip_r"), 0.9, 0),
    CLINGERS("clingers", Slot.LEGS, "hand_feet", List.of("sinew_roots@hip_l", "sinew_roots@hip_r"), 1.3, 0),
    // The Bloom's (zombie outbreak thread E): only on a relic carrying one of its strains' entries (ShapeRoll).
    // A Bulwark's club fists slam; a Quillgunner's spore barrel bursts quills and puffballs; a Bulwark's bracket shell on
    // the back; a cap hood on the head that hears in the dark.
    CLUB_FISTS("club_fists", Slot.ARMS, "inf_arm_military_club_overgrown", Roots.ARMS, 1.2, 0.7),
    SPORE_BARREL("spore_barrel", Slot.ARMS, "inf_arm_military_barrel2_overgrown", Roots.ARMS, 1.2, 0.7),
    BRACKET_SHELL("bracket_shell", Slot.HIDE, "", List.of("inf_bulwark2_overgrown_t0@shell"), 1, 1),
    BLOOM_CROWN("bloom_crown", Slot.SENSES, "", List.of("inf_dweller3_overgrown_h0@crown", "inf_dweller3_overgrown_h1@crown"), 1, 1);

    public enum Slot { ARMS, HIDE, SENSES, LEGS }

    /** Sinew roots where grafted arms meet the torso, front and back of each shoulder (rf147; a holder, so the constants can use it). */
    private static final class Roots {
        static final List<String> ARMS = List.of("sinew_roots@collar_l", "sinew_roots@collar_r", "sinew_roots@blade_l", "sinew_roots@blade_r");
    }

    private static List<String> with(List<String> a, String... more) {
        List<String> out = new java.util.ArrayList<>(a);
        out.addAll(List.of(more));
        return List.copyOf(out);
    }

    /** How far a grafted leg reaches below the hip, pixels: a player's leg, so the feet stand on the ground. */
    public static final double LEG_DROP = 12;

    public final String id;
    public final Slot slot;
    public final String arm;
    public final List<String> growths;
    public final double graftWidth, graftLength;

    Shape(String id, Slot slot, String arm, List<String> growths, double graftWidth, double graftLength) {
        this.id = id;
        this.slot = slot;
        this.arm = arm;
        this.growths = growths;
        this.graftWidth = graftWidth;
        this.graftLength = graftLength;
    }

    /** The Mythic full-body shape: not a slot, a whole Facsimile body for a while (see {@link ApexBody}). */
    public static final String APEX = "apex";

    public static Optional<Shape> byId(String id) {
        for (Shape s : values()) if (s.id.equals(id)) return Optional.of(s);
        return Optional.empty();
    }

    /** Every part this shape is made of, by slot ("arm", "leg" or "growth") and id: what its affinity is read from. */
    public List<String[]> parts() {
        List<String[]> out = new java.util.ArrayList<>();
        if (!arm.isEmpty()) out.add(new String[]{limbSlot(), arm});
        for (String g : growths) out.add(new String[]{"growth", g.substring(0, g.indexOf('@'))});
        return out;
    }

    /** The Facsimile part slot its limb comes from: "leg" for legs, else "arm". */
    public String limbSlot() {
        return slot == Slot.LEGS ? "leg" : "arm";
    }

    /** The Bloom's shapes: rolled only on a relic with a Bloom strain's entry. */
    public boolean bloom() {
        return this == CLUB_FISTS || this == SPORE_BARREL || this == BRACKET_SHELL || this == BLOOM_CROWN;
    }

    /** Whether this hide lives on your off arm alone (the bone shield), so it is drawn there and not over arms. */
    public boolean onOffArm() {
        return this == BONE_SHIELD;
    }
}
