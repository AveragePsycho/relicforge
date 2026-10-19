package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.relic.Rarity;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The modules an Exosuit is built from, each forged at the workshop from an Exo Schematic and metal (the anvil's pattern
 * picks which). What one does at grade 1 is in {@link ExoRules}; a module's grade comes from the metal's rank and how well
 * it was forged ({@link ModuleStack#grade}).
 */
public enum ExoModule {
    /** Armour plates. */
    PLATING(0x9AA3AE, false, Rarity.COMMON, ExoSlot.CHEST, ExoSlot.ARMS, ExoSlot.LEGS),
    /** Leg servos: quicker, higher, and falls that don't hurt. */
    SERVOS(0x6FC3D8, false, Rarity.COMMON, ExoSlot.LEGS),
    /** An arm-mounted shield that turns aside blows from the front, warming the suit. */
    SHIELD(0x7FA8FF, false, Rarity.COMMON, ExoSlot.ARMS),
    /** Fins that shed heat faster. */
    HEAT_SINK(0x5ED6B4, false, Rarity.COMMON, ExoSlot.CHEST, ExoSlot.BACK),
    /** A blade along the forearm: punches cut. */
    BLADE(0xE0E4EA, false, Rarity.COMMON, ExoSlot.ARMS),
    /** A drone that hovers at the shoulder and patches you up, for heat. */
    DRONE(0x8CE07A, false, Rarity.COMMON, ExoSlot.BACK, ExoSlot.SHOULDER_R, ExoSlot.SHOULDER_L),
    /** Back thrusters: flight, paid in heat (Fabled suits and up). */
    THRUSTERS(0xFF9A3C, false, Rarity.FABLED, ExoSlot.BACK),
    /** A chest beam: a press burns a line through everything ahead, carrying the relic's payloads. */
    BEAM(0xFF5A6E, true, Rarity.FABLED, ExoSlot.CHEST),
    /** Shoulder launchers: a press looses a spread of missiles at what you look at. */
    LAUNCHER(0xFFD24A, true, Rarity.FABLED, ExoSlot.SHOULDER_R, ExoSlot.SHOULDER_L);

    /** Its paint on the suit and the item. */
    public final int colour;
    /** Whether a press fires it. */
    public final boolean weapon;
    /** The lowest rank of suit that can fit it (thrusters and weapons need Fabled). */
    public final Rarity suit;
    private final Set<ExoSlot> slots;

    ExoModule(int colour, boolean weapon, Rarity suit, ExoSlot first, ExoSlot... more) {
        this.colour = colour;
        this.weapon = weapon;
        this.suit = suit;
        this.slots = EnumSet.of(first, more);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ExoModule byId(String id) {
        for (ExoModule m : values()) if (m.id().equals(id)) return m;
        return null;
    }

    public boolean fits(ExoSlot slot) {
        return slots.contains(slot);
    }

    public Set<ExoSlot> slots() {
        return slots;
    }

    /** Every module's id, in order: the anvil's patterns for a module forging. */
    public static List<String> ids() {
        List<String> out = new java.util.ArrayList<>();
        for (ExoModule m : values()) out.add(m.id());
        return out;
    }

    /** The lang key of its name. */
    public String langKey() {
        return "exo.relicforge.module." + id();
    }
}
