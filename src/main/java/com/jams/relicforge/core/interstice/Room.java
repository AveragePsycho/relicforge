package com.jams.relicforge.core.interstice;

import java.util.Locale;

/**
 * The rooms of the building a Strand can be tied to (Nether/End expansion 4.1): every Strand in the Interstice runs to
 * one of these, and its fibre and bindings take that room's colours and materials. Never the pocket, the Demesne, the
 * Witness rite's space or the dark between: those aren't rooms the glue holds (4.2).
 *
 * <p>{@link #fibre}, {@link #binding} and {@link #glow} are the colours the far web layer, the ripples and the previews
 * draw with; the block textures (tools/gen_interstice_blocks.py) are painted from the same numbers.
 */
public enum Room {
    /** Grass and bark: the overworld's Strand. */
    OVERWORLD(null, 0x5E8F36, 0x6B4A2B, 0xBFF07A),
    /** Mainsteel and brass: the Plenum's (the Nether). */
    PLENUM(null, 0x3A3C42, 0xB08A3C, 0xFF8A3A),
    /** Yellow wallpaper and troffer-white: Level 0. */
    LOBBY("lobby", 0xC9B45A, 0xEDEBDD, 0xFFF3B0),
    /** Bare concrete and hazard paint. */
    PARKADE("parkade", 0x8A8A86, 0xD9B21E, 0xFFB347),
    /** Sooty brick and copper pipe. */
    BOILER_ROOMS("boiler_rooms", 0x7A3B2A, 0xB8733E, 0xFF6A2A),
    /** Chlorine tile. */
    POOL_ROOMS("pool_rooms", 0xD8EEF0, 0x4FB7C4, 0x9FF6FF),
    /** Terrazzo and shopfront neon. */
    MALL("mall", 0xCDB79A, 0xC2457A, 0xFF7FC4),
    /** Burgundy carpet and gilt. */
    HOTEL("hotel", 0x6E1F2C, 0xC7A24A, 0xFFD27A),
    /** Locker green and chalk. */
    SCHOOL("school", 0x4C6B4A, 0xE6E0CC, 0xD6FFB0),
    /** Oxblood leather and parchment. */
    LIBRARY("library", 0x5A2A22, 0xD8C79E, 0xFFE6A8),
    /** Kelp green and wet black: the Abyss. */
    ABYSS("abyss", 0x2F5B3A, 0x15191C, 0x5CFFC8),
    /** Ribbed lattice: the Annex, the Blight's own room. */
    ANNEX(null, 0x242A33, 0x3C4654, 0x2E9BFF);

    /** The Backrooms level this room is (its BackroomsLevels id), or null for the overworld, the Plenum and the Annex. */
    public final String level;
    public final int fibre, binding, glow;

    Room(String level, int fibre, int binding, int glow) {
        this.level = level;
        this.fibre = fibre;
        this.binding = binding;
        this.glow = glow;
    }

    /** The blockstate value and lang key part. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean backrooms() {
        return level != null;
    }

    public static Room byId(String id) {
        for (Room r : values()) if (r.id().equals(id)) return r;
        return null;
    }
}
