package com.jams.relicforge.core.rune.works;

/**
 * Every kind of module (Runeworks): a grand array that does one thing to whatever reaches it. A module is a
 * shape of frame blocks ({@link Shapes}) with its rune carved on one face, the keystone. Its id is the rune
 * type (core.rune.RuneTypes) that makes it.
 */
public enum ModuleKind {
    /** A disc of frame blocks, 3, 5 or 7 across, the keystone at its hub: coarse crushing (ore to grit). */
    CRUSH("crush", true),
    /** A trough of water walled and floored with frame blocks, the keystone on its outer wall: washing. */
    WASH("wash", true),
    /** A frame block with a mesh of trapdoors beside it over a drop: sifting by kind. */
    SIFT("sift", true),
    /** A chimney of frame blocks 3 to 6 tall round a flue, the keystone at its foot: heat, smelting, burning fuel into Mana. */
    KILN("kiln", true),
    /** A hollow of frame blocks: stores Mana. */
    CISTERN("cistern", false),
    /** A hollow Resonant box at least 3 by 3 by 3 inside, ringed with carved conduits: keeps its chunks loaded. */
    ANCHOR("anchor", false);

    public final String id;
    /** Takes items in and gives items out (its intakes and outflows work). */
    public final boolean handlesItems;

    ModuleKind(String id, boolean handlesItems) {
        this.id = id;
        this.handlesItems = handlesItems;
    }

    public static ModuleKind byId(String id) {
        for (ModuleKind k : values()) if (k.id.equals(id)) return k;
        return null;
    }
}
