package com.jams.relicforge.core.artifact;

import java.util.List;
import java.util.Locale;

/**
 * Every shape an artifact can take. Each is one registered item; the genome says which base,
 * material and affixes it carries. {@link #slot} is where it's worn or held: the vanilla armour
 * slots, the main hand, or one of the Spatial Core's trinket slots (ring, amulet, charm).
 */
public enum ArtifactKind {
    HELMET(ArtifactCategory.ARMOR, "head"),
    CHESTPLATE(ArtifactCategory.ARMOR, "chest"),
    LEGGINGS(ArtifactCategory.ARMOR, "legs"),
    BOOTS(ArtifactCategory.ARMOR, "feet"),
    BLADE(ArtifactCategory.WEAPON, "mainhand"),
    BATTLEAXE(ArtifactCategory.WEAPON, "mainhand"),
    HAMMER(ArtifactCategory.WEAPON, "mainhand"),
    SPEAR(ArtifactCategory.WEAPON, "mainhand"),
    BOW(ArtifactCategory.WEAPON, "mainhand"),
    // The Better Combat archetypes (each has its moveset in data/relicforge/weapon_attributes).
    DAGGER(ArtifactCategory.WEAPON, "mainhand"),
    GREATSWORD(ArtifactCategory.WEAPON, "mainhand"),
    KATANA(ArtifactCategory.WEAPON, "mainhand"),
    RAPIER(ArtifactCategory.WEAPON, "mainhand"),
    SCYTHE(ArtifactCategory.WEAPON, "mainhand"),
    MACE(ArtifactCategory.WEAPON, "mainhand"),
    POLEARM(ArtifactCategory.WEAPON, "mainhand"),
    STAFF(ArtifactCategory.WEAPON, "mainhand"),
    CLAWS(ArtifactCategory.WEAPON, "mainhand"),
    PICKAXE(ArtifactCategory.TOOL, "mainhand"),
    SHOVEL(ArtifactCategory.TOOL, "mainhand"),
    HATCHET(ArtifactCategory.TOOL, "mainhand"),
    HOE(ArtifactCategory.TOOL, "mainhand"),
    /** Carves rune arrays into block faces (rf90, core.rune); mines stone slowly, like a chisel. */
    AWL(ArtifactCategory.TOOL, "mainhand"),
    RING(ArtifactCategory.TRINKET, "ring"),
    AMULET(ArtifactCategory.TRINKET, "amulet"),
    CHARM(ArtifactCategory.TRINKET, "charm"),
    /** rf322, utility: used on a wooden door, it opens onto the Backrooms for a moment (inside, onto the way home). */
    KEY(ArtifactCategory.UTILITY, "mainhand"),
    /** rf322, utility: raised, it shows disguised mimics, creatures through walls and wild rune traps nearby. */
    LANTERN(ArtifactCategory.UTILITY, "mainhand"),
    /** rf322, utility: points at the nearest Blight Hive, Hold or Backrooms seep. */
    COMPASS(ArtifactCategory.UTILITY, "mainhand"),
    /** Abyss step 3, utility: grown from Sunken Facsimile gills; used under water it gives back a breath, held it slows drowning. */
    REBREATHER(ArtifactCategory.UTILITY, "mainhand"),
    /**
     * Assemblies step 4: the Lockwork frame, a firearm's receiver in three sizes (its base: compact, standard, heavy).
     * The gun it becomes comes from the parts seated on it at the Assembly Bench (core.assembly).
     */
    LOCKWORK(ArtifactCategory.FRAME, "mainhand"),
    /** Assemblies step 5: the Bellows frame, a sprayer's body: a tank, a pump and a nozzle make it a flamethrower or a mister. */
    BELLOWS(ArtifactCategory.FRAME, "mainhand");

    public final ArtifactCategory category;
    public final String slot;

    ArtifactKind(ArtifactCategory category, String slot) {
        this.category = category;
        this.slot = slot;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean melee() {
        return category == ArtifactCategory.WEAPON && this != BOW || category == ArtifactCategory.TOOL;
    }

    /** Cuts in a sweep without Better Combat (vanilla's sword sweep): the bladed swingers. */
    public boolean sweeps() {
        return this == BLADE || this == GREATSWORD || this == KATANA || this == SCYTHE;
    }

    public boolean trinket() {
        return category == ArtifactCategory.TRINKET;
    }

    public boolean armor() {
        return category == ArtifactCategory.ARMOR;
    }

    /** Assemblies step 4: a frame, whose use comes from the parts seated on it (core.assembly), not from rolled affixes. */
    public boolean frame() {
        return category == ArtifactCategory.FRAME;
    }

    /**
     * Assemblies step 4: rolls no affixes and lends no material leanings or property (a utility piece, or a frame whose
     * character is its parts and runes).
     */
    public boolean plain() {
        return utility() || frame();
    }

    /** rf322: used for what it does; its durability is its charges, which come back by themselves. */
    public boolean utility() {
        return category == ArtifactCategory.UTILITY;
    }

    /** Takes durability (everything but trinkets). */
    public boolean wears() {
        return category != ArtifactCategory.TRINKET;
    }

    public static ArtifactKind byId(String id) {
        for (ArtifactKind k : values()) if (k.id().equals(id)) return k;
        return null;
    }

    public static List<ArtifactKind> of(ArtifactCategory c) {
        return java.util.Arrays.stream(values()).filter(k -> k.category == c).toList();
    }
}
