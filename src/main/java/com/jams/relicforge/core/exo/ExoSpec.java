package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

/**
 * An Exosuit rite's numbers, read from its {@link Rite} (core.rite.ExosuitRite rolls them).
 *
 * @param suit  the suit's rank (the relic's): Rare a partial suit, Fabled thrusters and weapons, Mythic a mode
 * @param rack  how many modules the relic carries
 * @param power what its weapons hit for, as a multiple of their grade-1 share
 * @param vent  heat it sheds each second by itself, beside the heat resource's own fading
 * @param light the light_frame modifier: half the armour, cooler, quicker
 * @param mode  Mythic only: {@link #SIEGE} or {@link #PHANTOM} ("" for none)
 */
public record ExoSpec(Rarity suit, int rack, double power, double vent, boolean light, String mode) {
    public static final String SIEGE = "siege", PHANTOM = "phantom";
    public static final java.util.List<String> MODES = java.util.List.of(SIEGE, PHANTOM);

    public static ExoSpec of(Rite rite) {
        int rank = Math.max(Rarity.RARE.ordinal(), Math.min(Rarity.MYTHIC.ordinal(), rite.integer("rank", Rarity.RARE.ordinal())));
        String mode = rite.str("mode", "");
        return new ExoSpec(Rarity.values()[rank], Math.max(1, rite.integer("rack", 4)), rite.num("power", 1), rite.num("vent", 3),
                rite.flag("light"), MODES.contains(mode) ? mode : "");
    }

    /** The slots this suit opens, in order. */
    public java.util.List<ExoSlot> slots() {
        java.util.List<ExoSlot> out = new java.util.ArrayList<>();
        for (ExoSlot s : ExoSlot.values()) if (suit.atLeast(s.opens)) out.add(s);
        return out;
    }
}
