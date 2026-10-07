package com.jams.relicforge.core.shape;

import java.util.List;
import java.util.Optional;

/**
 * The shapes a {@code metamorph} relic can grow your body into (designed with Jams, 2026-10-07): each is one or more
 * Facsimile parts grafted onto you. Shapes sit in three slots worn at once, as Prototype runs an offensive power, a
 * defensive one and a way of seeing together:
 * <ul>
 *   <li><b>arms</b> replace both forearms (only while your main hand is empty: your hands are the weapon);</li>
 *   <li><b>hide</b> grows over your torso, back or forearm;</li>
 *   <li><b>senses</b> open on your head and shoulders.</li>
 * </ul>
 * {@code arm} is the arm part grafted onto both shoulders (or, for a hide that lives on one arm, the part its piece is
 * taken from); {@code growths} are growth parts as {@code part@where}, where is a {@link GraftPlace} (the head's crown,
 * temples or nape, the back or chest, a shoulder or its cap). A shape's affinity is its parts' own affinity lists put
 * together (see {@link ShapeRoll}).
 *
 * @param graftWidth  how much thicker the grafted arm is drawn than the part (a Facsimile arm is 2 pixels, yours 4)
 * @param graftLength how much shorter or longer than the part it is drawn
 */
public enum Shape {
    CLAWS("claws", Slot.ARMS, "claws", List.of(), 1.8, 0.62),
    BLADE("blade", Slot.ARMS, "blade", List.of(), 1.8, 0.6),
    HAMMERFIST("hammerfist", Slot.ARMS, "hammerfist", List.of(), 0.95, 0.62),
    WHIPFIST("whipfist", Slot.ARMS, "whipfist", List.of(), 1.8, 0.62),
    TENDRILS("tendrils", Slot.ARMS, "grasping", List.of("tendrils@back"), 1.7, 0.6),
    CARAPACE("carapace", Slot.HIDE, "", List.of("carapace@back", "carapace@chest", "pauldron@shoulder_cap_l", "pauldron@shoulder_cap_r"), 1, 1),
    BONE_SHIELD("bone_shield", Slot.HIDE, "bone_shield", List.of(), 1.6, 0.62),
    MUSCLEMASS("musclemass", Slot.HIDE, "swollen", List.of("hump@back"), 1.0, 0.62),
    MANY_EYES("many_eyes", Slot.SENSES, "", List.of("eye_spread@temple_l", "eye_spread@temple_r", "eye_spread@nape", "eye_stalk@upper_back"), 1, 1);

    public enum Slot { ARMS, HIDE, SENSES }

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

    /** Every part this shape is made of, by slot ("arm" or "growth") and id: what its affinity is read from. */
    public List<String[]> parts() {
        List<String[]> out = new java.util.ArrayList<>();
        if (!arm.isEmpty()) out.add(new String[]{"arm", arm});
        for (String g : growths) out.add(new String[]{"growth", g.substring(0, g.indexOf('@'))});
        return out;
    }

    /** Whether this hide lives on your off arm alone (the bone shield), so it is drawn there and not over arms. */
    public boolean onOffArm() {
        return this == BONE_SHIELD;
    }
}
