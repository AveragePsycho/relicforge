package com.jams.relicforge.core.blight;

import java.util.Locale;

/**
 * What a place makes of the Blight: each aspect gives a Hive its one light colour (and, later, its Sovereigns,
 * set pieces and arenas). Picked from the dimension, the height and whether it's water. Design:
 * project files blight/blight-dungeons-design.md, section 2.
 */
public enum Aspect {
    OVERGROWN(0x9CFF3C),
    HOLLOW(0x46FFC8),
    ABYSSAL(0x3C6CFF),
    DROWNED(0x2CE8FF),
    CINDER(0xFF9628),
    VOID(0xB45CFF),
    WALLPAPER(0xE8E070),
    ENGINE(0xFFD23C),
    FURNACE(0xFF5A28),
    CHLORINE(0x8CFFF0),
    MANNEQUIN(0xFF8CC8),
    HOST(0xD2A0FF),
    LESSON(0xC8FF64),
    INDEX(0xF0DCA0),
    ECHO(0xFFFFFF),
    /** The Annex (part 5): a world the Blight finished, one Hive with one light, the protomolecule's blue. */
    ANNEX(0x2E9BFF);

    /** The hive colour, 0xRRGGBB. */
    public final int colour;

    Aspect(int colour) {
        this.colour = colour;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Aspect byId(String id) {
        for (Aspect a : values()) if (a.id().equals(id)) return a;
        return HOLLOW;
    }

    /**
     * The aspect of a place. {@code dimension} is the dimension's id ("minecraft:overworld", "relicforge:mall"),
     * {@code y} the height, {@code water} whether it's in an ocean or river (or submerged).
     */
    public static Aspect of(String dimension, double y, boolean water) {
        switch (dimension) {
            case "minecraft:the_nether": return CINDER;
            case "minecraft:the_end": return VOID;
            case "relicforge:backrooms": return WALLPAPER;
            case "relicforge:parkade": return ENGINE;
            case "relicforge:boiler_rooms": return FURNACE;
            case "relicforge:pool_rooms": return CHLORINE;
            case "relicforge:mall": return MANNEQUIN;
            case "relicforge:hotel": return HOST;
            case "relicforge:school": return LESSON;
            case "relicforge:library": return INDEX;
            case "relicforge:pocket": return ECHO;
            case "relicforge:annex": return ANNEX;
            case "minecraft:overworld": break;
            default: return HOLLOW; // other mods' dimensions, until a pack names an aspect for them
        }
        if (water) return DROWNED;
        if (y < -20) return ABYSSAL;
        if (y < 50) return HOLLOW;
        return OVERGROWN;
    }
}
