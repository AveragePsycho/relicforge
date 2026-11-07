package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;

import java.util.Locale;

/**
 * rf750 step 2 (forging rework): the finishing pass a cast piece gets after the quench, by what it is (Jams, Q3 A and
 * Q6 A): an edge at the Grindstone Mill ({@link GrindGame}), armour planished and riveted at the Armourer's Stand
 * ({@link PlanishGame}), a blunt head balanced and dressed at the Balance Beam ({@link BalanceGame}). Bows, staves,
 * trinkets and utility pieces have no finishing pass yet (their fittings come in a later step).
 */
public enum Finish {
    EDGE, ARMOR, BLUNT;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Finish byId(String id) {
        for (Finish f : values()) if (f.id().equals(id)) return f;
        return null;
    }

    /** The pass a kind of piece gets, or null for none. */
    public static Finish of(ArtifactKind kind) {
        if (kind == null) return null;
        return switch (kind) {
            case BLADE, BATTLEAXE, SPEAR, DAGGER, GREATSWORD, KATANA, RAPIER, SCYTHE, POLEARM, CLAWS,
                 PICKAXE, SHOVEL, HATCHET, HOE, AWL -> EDGE;
            case HELMET, CHESTPLATE, LEGGINGS, BOOTS -> ARMOR;
            case HAMMER, MACE -> BLUNT;
            default -> null;
        };
    }
}
