package com.jams.relicforge.core.martial;

import com.jams.relicforge.core.artifact.ArtifactKind;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * What a martial art is swung with (Better Combat's weapon kinds, plus bare fists). The runtime reads it off the
 * held item: an artifact's kind, a conjured weapon's form, or a vanilla sword, axe or trident. Each art favours a
 * few of them ({@link MartialArt#affinity}); anything else still works at the plain numbers.
 */
public enum WeaponClass {
    FISTS(0.0), BLADE(0.9), BATTLEAXE(0.9), HAMMER(0.8), SPEAR(1.4), DAGGER(0.55), GREATSWORD(1.35), KATANA(1.05),
    RAPIER(1.0), SCYTHE(1.25), MACE(0.8), POLEARM(1.5), STAFF(1.3), CLAWS(0.35), HATCHET(0.6),
    /** Something in hand that isn't a weapon (a pickaxe, a torch): swung like a short club. */
    OTHER(0.5);

    /** How far the weapon reaches past the hand, in blocks (for swing trails and reach). */
    public final double length;

    WeaponClass(double length) {
        this.length = length;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Extra reach over a bare-handed strike: long weapons hit further. */
    public double reachBonus() {
        return Math.max(0, length - 0.6) * 0.8;
    }

    /** The weapon class an artifact kind swings as, or OTHER for tools and trinkets that aren't weapons. */
    public static WeaponClass of(ArtifactKind kind) {
        return switch (kind) {
            case BLADE -> BLADE;
            case BATTLEAXE -> BATTLEAXE;
            case HAMMER -> HAMMER;
            case SPEAR -> SPEAR;
            case DAGGER -> DAGGER;
            case GREATSWORD -> GREATSWORD;
            case KATANA -> KATANA;
            case RAPIER -> RAPIER;
            case SCYTHE -> SCYTHE;
            case MACE -> MACE;
            case POLEARM -> POLEARM;
            case STAFF -> STAFF;
            case CLAWS -> CLAWS;
            case HATCHET -> HATCHET;
            default -> OTHER;
        };
    }

    /** A conjured weapon's form as a weapon class (the gauntlet is a fist); null for forms that aren't swung. */
    @Nullable
    public static WeaponClass ofForm(String form) {
        return switch (form) {
            case "blade" -> BLADE;
            case "greataxe" -> BATTLEAXE;
            case "hammer" -> HAMMER;
            case "spear" -> SPEAR;
            case "dagger" -> DAGGER;
            case "greatsword" -> GREATSWORD;
            case "katana" -> KATANA;
            case "rapier" -> RAPIER;
            case "scythe" -> SCYTHE;
            case "mace" -> MACE;
            case "halberd" -> POLEARM;
            case "staff" -> STAFF;
            case "claws" -> CLAWS;
            case "gauntlet" -> FISTS;
            default -> null;
        };
    }

    public static WeaponClass byOrdinal(int i) {
        WeaponClass[] all = values();
        return i >= 0 && i < all.length ? all[i] : FISTS;
    }
}
