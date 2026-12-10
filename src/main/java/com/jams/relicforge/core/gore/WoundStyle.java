package com.jams.relicforge.core.gore;

import java.util.Locale;

/**
 * How a blow's wound looks (gore impact pass, section 8; Jams V14/V15 A): the weapon or relic delivery that dealt it,
 * apart from its {@link WoundFamily} (which decides what it does to the limb). Sent with each hit (a byte), never
 * stored in the packed limb state, so there can be as many as wanted. {@link #FAMILY} is "no style of its own": the
 * family's plain wound.
 */
public enum WoundStyle {
    FAMILY,
    // --- weapons ---
    /** Sword, katana: one long slash at the swing's angle, deepest in the middle. */
    SLASH,
    /** Greatsword, claymore: a wide, deep cleave that bites through an edge. */
    CLEAVE,
    /** Axe: a V-shaped chop, deeper than wide, bone at the bottom. */
    CHOP,
    /** Dagger, rapier: narrow deep stab holes, several. */
    STAB,
    /** Spear, polearm: a punch-through hole, out the far side on a big blow. */
    PUNCTURE,
    /** Trident: three holes in a row. */
    TRIDENT,
    /** Mace, hammer, shovel, staff: a crater with a cracked rim. */
    CRATER,
    /** Pickaxe: one deep spike hole inside a small crater. */
    SPIKE,
    /** Hoe, scythe, sickle: a hooked gash with a flap of skin. */
    HOOK,
    /** Claws: three parallel rakes. */
    RAKE,
    /** Fists: shallow bruise dents; a split lip on the head. */
    BRUISE,
    /** Arrow: a hole with the shaft left in. */
    ARROW,
    /** Crossbow bolt: deeper, shaft left in. */
    BOLT,
    // --- relic deliveries ---
    /** Beam, lance: a straight tunnel bored along the line, walls glowing for a while. */
    BORE,
    /** Bolt, missile, shot: small craters with the element's residue. */
    PELLETS,
    /** The rivet gun: a hole with a rivet head stuck in. */
    RIVET,
    /** Blast, nova, eruption: chunks blown off the side facing it. */
    BLOWOUT,
    /** Slash, arc, wave: several thin cuts at angles. */
    NICKS,
    /** thousand_cuts: dozens of one-pixel nicks all over. */
    THOUSAND_NICKS,
    /** Cone, breath, aura, zone: the element's surface spread over the facing side, no holes. */
    SURFACE,
    /** Chain, arc: branching scars. */
    BRANCH,
    /** Impale, thrown weapon: the conjured weapon stays lodged in the element's colour. */
    LODGED,
    /** Grab, shove, heavy blow: crush dents. */
    DENTS,
    /** Spatial: a clean flat slice. */
    SLICE,
    /** cut_and_paste: a patch of skin swapped with another face's. */
    SWAP,
    /** Void: cube-shaped bites erased, black edges. */
    ERASE,
    /** Summons: bite marks, rows of small holes. */
    BITE,
    /** A gun's round: a small clean hole going in. */
    BULLET,
    /** Where a round, a bolt or a spear came out the far side: bigger, ragged, flesh pushed out. */
    EXIT;

    private static final WoundStyle[] ALL = values();

    public static WoundStyle of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : FAMILY;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** By name (a tag path), or null. */
    public static WoundStyle byKey(String key) {
        for (WoundStyle s : ALL) if (s.key().equals(key)) return s;
        return null;
    }

    /**
     * How many limbs a blow of this style passes clean through (Jams playtest 2026-12-10: over-penetration), from
     * how big it was ({@code share} of max health) and whether it carried on out of the body ({@code through}: a gun's
     * round that went on to the next creature). Each one passed leaves an exit wound on its far side and the next
     * limb on the line takes an entry.
     */
    public int passes(double share, boolean through) {
        return switch (this) {
            case BULLET -> through ? 8 : share >= 0.2 ? 1 : 0;
            case BORE -> 8;
            case PUNCTURE, BOLT -> through ? 8 : share >= 0.35 ? 1 : 0;
            case ARROW, TRIDENT, STAB, LODGED -> through ? 8 : share >= 0.6 ? 1 : 0;
            default -> 0;
        };
    }

    /** Whether something is left sticking out of the wound (drawn on top of the carving). */
    public boolean lodges() {
        return this == ARROW || this == BOLT || this == RIVET || this == LODGED;
    }

    /** A Better Combat weapon category (its weapon_attributes "category"), or null for one it doesn't know. */
    public static WoundStyle forCategory(String category) {
        if (category == null || category.isEmpty()) return null;
        String c = category.toLowerCase(Locale.ROOT);
        if (c.contains("claymore") || c.contains("greatsword") || c.contains("great_sword")) return CLEAVE;
        if (c.contains("axe") || c.contains("hatchet")) return CHOP;
        if (c.contains("dagger") || c.contains("rapier") || c.contains("sai") || c.contains("knife")) return STAB;
        if (c.contains("trident")) return TRIDENT;
        if (c.contains("spear") || c.contains("lance") || c.contains("polearm") || c.contains("halberd") || c.contains("glaive") || c.contains("pike")) return PUNCTURE;
        if (c.contains("mace") || c.contains("hammer") || c.contains("club") || c.contains("staff") || c.contains("wand") || c.contains("flail")) return CRATER;
        if (c.contains("pickaxe") || c.contains("pick")) return SPIKE;
        if (c.contains("scythe") || c.contains("sickle") || c.contains("hoe")) return HOOK;
        if (c.contains("claw") || c.contains("gauntlet")) return RAKE;
        if (c.contains("fist") || c.contains("knuckle")) return BRUISE;
        if (c.contains("sword") || c.contains("katana") || c.contains("blade") || c.contains("cutlass") || c.contains("saber") || c.contains("sabre")) return SLASH;
        return null;
    }

    /**
     * A relic delivery by its id (and the shape it fires as, lower case: beam, projectile, cone...), or null to leave
     * the family's plain wound.
     */
    public static WoundStyle forDelivery(String id, String shape) {
        String d = id == null ? "" : id.toLowerCase(Locale.ROOT);
        switch (d) {
            case "thousand_cuts" -> { return THOUSAND_NICKS; }
            case "rivet_gun" -> { return RIVET; }
            case "cut_and_paste" -> { return SWAP; }
            case "impale", "thrown_spear", "weapon_throw", "orbiting_constructs" -> { return LODGED; }
            case "fold", "inversion", "resize" -> { return SLICE; }
            case "null_field", "vanish" -> { return ERASE; }
            case "familiar", "swarm", "raise_dead", "sentinel" -> { return BITE; }
            case "grab", "kinesis", "heavy_blow", "ram_raid", "pneumatic", "telekinesis", "grapple" -> { return DENTS; }
            case "chain", "forking_chain", "arc_relay", "call_storm" -> { return BRANCH; }
            default -> { }
        }
        if (d.contains("lance") || d.contains("beam") || d.contains("railshot") || d.contains("prism") || d.contains("ray")) return BORE;
        if (d.contains("nova") || d.contains("meteor") || d.contains("cataclysm") || d.contains("charge") || d.contains("orb") || d.contains("erupt")) return BLOWOUT;
        if (d.contains("arc") || d.contains("wave") || d.contains("cleave") || d.contains("dance") || d.contains("rend") || d.contains("slash")) return NICKS;
        if (d.contains("cone") || d.contains("breath") || d.contains("aura") || d.contains("zone") || d.contains("domain") || d.contains("rain")) return SURFACE;
        if (d.contains("bolt") || d.contains("missile") || d.contains("shot") || d.contains("storm")) return PELLETS;
        String s = shape == null ? "" : shape.toLowerCase(Locale.ROOT);
        return switch (s) {
            case "beam", "hitscan" -> BORE;
            case "projectile" -> PELLETS;
            case "area_at_point", "around_self" -> BLOWOUT;
            case "cone" -> SURFACE;
            case "arc", "martial", "dash" -> NICKS;
            case "summon", "rite" -> BITE;
            case "grapple", "telekinesis", "kinesis" -> DENTS;
            default -> null;
        };
    }

    /** What an element adds to a relic wound (its lower-case id), as a surface material, or null for none. */
    public static WoundMarks.Mat elementMat(String element) {
        if (element == null) return null;
        return switch (element) {
            case "fire", "radiance", "radiant" -> WoundMarks.Mat.CHAR;
            case "ice", "frost" -> WoundMarks.Mat.ICE;
            case "lightning" -> WoundMarks.Mat.CHAR;
            case "corrosive", "necrotic", "poison" -> WoundMarks.Mat.ROT;
            case "shadow", "void", "umbral" -> WoundMarks.Mat.DARK;
            case "verdant", "nature" -> WoundMarks.Mat.SPROUT;
            case "earth", "metal" -> WoundMarks.Mat.BONE;
            default -> null;
        };
    }
}
