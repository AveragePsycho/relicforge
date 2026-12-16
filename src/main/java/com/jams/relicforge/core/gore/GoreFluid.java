package com.jams.relicforge.core.gore;

/**
 * What runs out of a creature's wounds (design: fluids and stains). Picked on the server from the creature (see
 * gore.GorePlans) and sent with its limb state, so every client shows the same. {@code drips}: whether a Broken or
 * missing limb keeps dripping.
 */
public enum GoreFluid {
    /** Ordinary blood, dark when it pools. */
    RED(0x8E0A12, true),
    /** The rotting undead: thick, brown-black, slow. */
    ROT(0x3E1A10, true),
    /** Bones: a puff of chalky dust and chips, nothing runs. */
    DUST(0xD8D2BE, false),
    FACSIMILE(0xB04A8C, true),
    BLIGHT(0x6B7A1E, true),
    ENDER(0x5A1E7A, true),
    NETHER(0xD4430E, true),
    BRINE(0x2E5E7E, true),
    /** Nothing at all (constructs). */
    NONE(0x000000, false),
    /** Creepers: green sap gritty with gunpowder, and a puff of grey smoke out of every wound. */
    POWDER(0x3F6B2A, true),
    /** The Bloom: no blood left, only a thick ochre sap full of spores that puff out of every wound. (Last: sent by ordinal.) */
    SPORE(0x6E5C30, true);

    private final int rgb;
    private final boolean drips;

    GoreFluid(int rgb, boolean drips) {
        this.rgb = rgb;
        this.drips = drips;
    }

    public int rgb() {
        return rgb;
    }

    public boolean drips() {
        return drips && this != NONE;
    }

    private static final GoreFluid[] ALL = values();

    public static GoreFluid of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : RED;
    }
}
