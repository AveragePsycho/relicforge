package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.city.CitySite;

/**
 * The Bloom's strains (zombie outbreak brief A, approved round 4): what the fungus grows on a body depends on where in a
 * city the body was taken. Homes, shops, offices, penthouses, garages and the open street grow Dwellers; hospitals Wards;
 * industrial sites Stacks; military bases Bulwarks and Quillgunners, half and half; the metro and sewers the Blind.
 */
public enum BloomStrain {
    DWELLER("dweller"), WARD("ward"), STACK("stack"), BULWARK("bulwark"), QUILLGUNNER("quill"), BLIND("blind");

    /** The key its parts are named by (tools/gen_infected.py). */
    public final String key;

    BloomStrain(String key) {
        this.key = key;
    }

    /** The strain a body taken at {@code site} grows; {@code roll} picks between a military base's two. */
    public static BloomStrain forSite(CitySite site, long roll) {
        return switch (site) {
            case HOSPITAL -> WARD;
            case INDUSTRIAL -> STACK;
            case MILITARY -> (roll & 1) == 0 ? BULWARK : QUILLGUNNER;
            case METRO, SEWER -> BLIND;
            default -> DWELLER;
        };
    }
}
