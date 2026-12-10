package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.blight.Aspect;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.relic.Rarity;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The artifacts the mod ships (depth pass, step 3). Written out as the mod's own datapack by
 * ExportShippedData; DataPoolTest fails until the shipped files match. Numbers are at iron:
 * a material's "power" scales damage, armour and its leanings.
 */
public final class DefaultArtifactPool {
    private DefaultArtifactPool() {}

    /** Every gear category (rf322: not utility, which a material or affix names when it means it). */
    private static final Set<ArtifactCategory> ALL = ArtifactCategory.gear();
    private static final Set<ArtifactCategory> UTILITY = EnumSet.of(ArtifactCategory.UTILITY);
    private static final Set<ArtifactCategory> ARMOR = EnumSet.of(ArtifactCategory.ARMOR);
    private static final Set<ArtifactCategory> WEAPON = EnumSet.of(ArtifactCategory.WEAPON);
    private static final Set<ArtifactCategory> TRINKET = EnumSet.of(ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> GEAR = EnumSet.of(ArtifactCategory.ARMOR, ArtifactCategory.WEAPON, ArtifactCategory.TOOL);
    private static final Set<ArtifactCategory> ARMOR_TRINKET = EnumSet.of(ArtifactCategory.ARMOR, ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> WEAPON_TRINKET = EnumSet.of(ArtifactCategory.WEAPON, ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> NOT_TOOL = EnumSet.of(ArtifactCategory.ARMOR, ArtifactCategory.WEAPON, ArtifactCategory.TRINKET);

    public static ArtifactPool create() {
        Map<String, ArtifactBase> bases = new TreeMap<>();
        Map<String, ArtifactMaterial> materials = new TreeMap<>();
        Map<String, ArtifactAffix> affixes = new TreeMap<>();
        Map<String, ArtifactSet> sets = new TreeMap<>();
        bases(bases);
        materials(materials);
        affixes(affixes);
        sets(sets);
        Map<String, SigilDef> sigils = new TreeMap<>();
        DefaultSigils.create(sigils);
        Map<String, ArtifactAlloy> alloys = new TreeMap<>();
        DefaultAlloys.alloys(alloys);
        return new ArtifactPool(bases, materials, affixes, sets, sigils, alloys);
    }

    // --- bases ------------------------------------------------------------------------------

    private static void bases(Map<String, ArtifactBase> b) {
        // Armour, by class (ArmorClass, in its "class:" tag). Light classes trade armour for stats:
        // cloth for casting, leather for movement; heavy plate is the toughest, for a burden.
        // Full sets at iron: cloth 5.5, leather 8.5, chain 12, scale 14, plate 17, heavy plate 17 (+5 toughness).
        armour(b, "cloth_hood", ArtifactKind.HELMET, ArmorClass.CLOTH, nums("armor", 1, "durability", 110),
                lines(StatLine.of("intellect", 1, 2), StatLine.of("cooldown_recovery", 0.01, 0.02)), "Hood", "Cowl");
        armour(b, "cloth_robe", ArtifactKind.CHESTPLATE, ArmorClass.CLOTH, nums("armor", 2, "durability", 160),
                lines(StatLine.of("intellect", 1, 3), StatLine.of("mana_regen", 0.04, 0.08)), "Robe", "Vestments");
        armour(b, "cloth_trousers", ArtifactKind.LEGGINGS, ArmorClass.CLOTH, nums("armor", 1.5, "durability", 150),
                lines(StatLine.of("spirit", 1, 2), StatLine.of("max_mana", 4, 8)), "Trousers", "Wraps");
        armour(b, "cloth_slippers", ArtifactKind.BOOTS, ArmorClass.CLOTH, nums("armor", 1, "durability", 130),
                lines(StatLine.of("spirit", 1, 2), StatLine.of("move_speed", 0.01, 0.02)), "Slippers", "Shoes");
        armour(b, "leather_cap", ArtifactKind.HELMET, ArmorClass.LEATHER, nums("armor", 1.5, "durability", 120),
                lines(StatLine.of("finesse", 1, 2)), "Cap", "Skullcap");
        armour(b, "leather_jerkin", ArtifactKind.CHESTPLATE, ArmorClass.LEATHER, nums("armor", 3, "durability", 175),
                lines(StatLine.of("finesse", 1, 2), StatLine.of("crit_chance", 0.01, 0.02)), "Jerkin", "Tunic");
        armour(b, "leather_breeches", ArtifactKind.LEGGINGS, ArmorClass.LEATHER, nums("armor", 2.5, "durability", 165),
                lines(StatLine.of("finesse", 1, 2), StatLine.of("max_stamina", 4, 8)), "Breeches", "Trews");
        armour(b, "leather_treads", ArtifactKind.BOOTS, ArmorClass.LEATHER, nums("armor", 1.5, "durability", 145),
                lines(StatLine.of("move_speed", 0.02, 0.04), StatLine.of("stamina_regen", 0.03, 0.06)), "Treads", "Footwraps");
        armour(b, "chain_coif", ArtifactKind.HELMET, ArmorClass.CHAIN, nums("armor", 2, "durability", 155),
                lines(StatLine.of("vitality", 1, 2)), "Mail Coif", "Aventail");
        armour(b, "chain_shirt", ArtifactKind.CHESTPLATE, ArmorClass.CHAIN, nums("armor", 5, "durability", 230),
                lines(StatLine.of("vitality", 1, 2), StatLine.of("resolve", 1, 2)), "Mail Shirt", "Byrnie");
        armour(b, "chain_leggings", ArtifactKind.LEGGINGS, ArmorClass.CHAIN, nums("armor", 3.5, "durability", 215),
                lines(StatLine.of("vitality", 1, 2)), "Mail Leggings", "Mail Hose");
        armour(b, "chain_boots", ArtifactKind.BOOTS, ArmorClass.CHAIN, nums("armor", 1.5, "durability", 190),
                lines(StatLine.of("resolve", 1, 2)), "Mail Boots", "Mail Shoes");
        // Scale leans on Finesse, plate on Resolve.
        armour(b, "scale_coif", ArtifactKind.HELMET, ArmorClass.SCALE, nums("armor", 2, "durability", 150), lines(StatLine.of("finesse", 1, 2)), "Coif", "Hood");
        armour(b, "scale_hauberk", ArtifactKind.CHESTPLATE, ArmorClass.SCALE, nums("armor", 5.5, "durability", 225), lines(StatLine.of("finesse", 1, 3)), "Hauberk", "Brigandine");
        armour(b, "scale_chausses", ArtifactKind.LEGGINGS, ArmorClass.SCALE, nums("armor", 4.5, "durability", 210), lines(StatLine.of("finesse", 1, 2)), "Chausses", "Leggings");
        armour(b, "scale_boots", ArtifactKind.BOOTS, ArmorClass.SCALE, nums("armor", 2, "durability", 180), lines(StatLine.of("move_speed", 0.02, 0.04)), "Boots", "Striders");
        armour(b, "plate_helm", ArtifactKind.HELMET, ArmorClass.PLATE, nums("armor", 2.5, "durability", 165), lines(StatLine.of("resolve", 1, 2)), "Helm", "Barbute");
        armour(b, "plate_cuirass", ArtifactKind.CHESTPLATE, ArmorClass.PLATE, nums("armor", 6.5, "durability", 240), lines(StatLine.of("resolve", 1, 3)), "Cuirass", "Breastplate");
        armour(b, "plate_greaves", ArtifactKind.LEGGINGS, ArmorClass.PLATE, nums("armor", 5.5, "durability", 225), lines(StatLine.of("resolve", 1, 2)), "Greaves", "Tassets");
        armour(b, "plate_sabatons", ArtifactKind.BOOTS, ArmorClass.PLATE, nums("armor", 2.5, "durability", 195), lines(StatLine.of("resolve", 1, 2)), "Sabatons", "Stompers");
        // Heavy plate: as much armour as plate (vanilla caps armour at 30, and a Mythic netherite
        // plate set already nears it) but far more toughness, knockback resistance and a share of
        // damage resisted, for a burden: 10% slower and 15% slower Stamina for the full set
        // (better work sits lighter).
        armour(b, "heavy_greathelm", ArtifactKind.HELMET, ArmorClass.HEAVY,
                nums("armor", 2.5, "toughness", 1, "knockback", 0.025, "move_speed", -0.02, "stamina_regen", -0.03, "durability", 190),
                lines(StatLine.of("resolve", 1, 3)), "Greathelm", "Armet");
        armour(b, "heavy_warplate", ArtifactKind.CHESTPLATE, ArmorClass.HEAVY,
                nums("armor", 6.5, "toughness", 1.5, "knockback", 0.05, "move_speed", -0.03, "stamina_regen", -0.05, "durability", 280),
                lines(StatLine.of("resolve", 1, 3), StatLine.of("resistance", 0.01, 0.02)), "Warplate", "Harness");
        armour(b, "heavy_cuisses", ArtifactKind.LEGGINGS, ArmorClass.HEAVY,
                nums("armor", 5.5, "toughness", 1.5, "knockback", 0.05, "move_speed", -0.03, "stamina_regen", -0.04, "durability", 265),
                lines(StatLine.of("resolve", 1, 2), StatLine.of("resistance", 0.01, 0.02)), "Cuisses", "Legplates");
        armour(b, "heavy_sabatons", ArtifactKind.BOOTS, ArmorClass.HEAVY,
                nums("armor", 2.5, "toughness", 1, "knockback", 0.025, "move_speed", -0.02, "stamina_regen", -0.03, "durability", 220),
                lines(StatLine.of("vitality", 1, 2)), "Warboots", "Solerets");
        // Weapons. Damage is the tooltip's attack damage at iron; speed is attacks per second.
        base(b, "longsword", ArtifactKind.BLADE, nums("damage", 6, "speed", 1.6, "durability", 250), lines(StatLine.of("might", 1, 2)), "Longsword", "Blade");
        base(b, "sabre", ArtifactKind.BLADE, nums("damage", 5.5, "speed", 1.8, "durability", 230), lines(StatLine.of("crit_chance", 0.02, 0.04)), "Sabre", "Falchion");
        base(b, "broadaxe", ArtifactKind.BATTLEAXE, nums("damage", 8.5, "speed", 0.95, "durability", 250), lines(StatLine.of("armor_pen", 0.04, 0.08)), "Broadaxe", "Battleaxe");
        base(b, "bearded_axe", ArtifactKind.BATTLEAXE, nums("damage", 8, "speed", 1.0, "durability", 260), lines(StatLine.of("might", 1, 2)), "Bearded Axe", "Waraxe");
        base(b, "warhammer", ArtifactKind.HAMMER, nums("damage", 9, "speed", 0.8, "knockback", 1, "durability", 300), lines(StatLine.of("resolve", 1, 2)), "Warhammer", "Hammer");
        base(b, "maul", ArtifactKind.HAMMER, nums("damage", 10, "speed", 0.7, "knockback", 1.5, "durability", 320), lines(StatLine.of("might", 1, 3)), "Maul", "Sledge");
        base(b, "spear", ArtifactKind.SPEAR, nums("damage", 5.5, "speed", 1.3, "reach", 1.0, "durability", 240), lines(StatLine.of("finesse", 1, 2)), "Spear", "Pike");
        base(b, "glaive", ArtifactKind.SPEAR, nums("damage", 6.5, "speed", 1.1, "reach", 0.75, "durability", 250), lines(StatLine.of("might", 1, 2)), "Glaive", "Halberd");
        base(b, "longbow", ArtifactKind.BOW, nums("damage", 1.15, "durability", 384), lines(StatLine.of("crit_chance", 0.02, 0.03)), "Longbow", "Warbow");
        base(b, "recurve", ArtifactKind.BOW, nums("damage", 1.0, "durability", 384), lines(StatLine.of("finesse", 1, 3)), "Recurve", "Shortbow");
        // The Better Combat archetypes. Their movesets (reach, arcs, two hands) come from Better
        // Combat when it's installed; these numbers keep them distinct without it.
        base(b, "dirk", ArtifactKind.DAGGER, nums("damage", 4, "speed", 2.2, "durability", 200), lines(StatLine.of("crit_chance", 0.02, 0.04)), "Dirk", "Dagger");
        base(b, "stiletto", ArtifactKind.DAGGER, nums("damage", 3.5, "speed", 2.4, "durability", 180), lines(StatLine.of("armor_pen", 0.04, 0.08)), "Stiletto", "Kris");
        base(b, "claymore", ArtifactKind.GREATSWORD, nums("damage", 9, "speed", 0.9, "knockback", 0.5, "durability", 300), lines(StatLine.of("might", 1, 3)), "Claymore", "Greatsword");
        base(b, "zweihander", ArtifactKind.GREATSWORD, nums("damage", 8.5, "speed", 1.0, "reach", 0.5, "durability", 290), lines(StatLine.of("resolve", 1, 2)), "Zweihander", "Flamberge");
        base(b, "katana", ArtifactKind.KATANA, nums("damage", 6, "speed", 1.6, "durability", 240), lines(StatLine.of("crit_damage", 0.05, 0.1)), "Katana", "Uchigatana");
        base(b, "odachi", ArtifactKind.KATANA, nums("damage", 7.5, "speed", 1.3, "reach", 0.5, "durability", 250), lines(StatLine.of("finesse", 1, 2)), "Odachi", "Nodachi");
        base(b, "rapier", ArtifactKind.RAPIER, nums("damage", 4.5, "speed", 2.0, "reach", 0.5, "durability", 220), lines(StatLine.of("crit_chance", 0.02, 0.04)), "Rapier", "Smallsword");
        base(b, "estoc", ArtifactKind.RAPIER, nums("damage", 5, "speed", 1.8, "reach", 0.5, "durability", 230), lines(StatLine.of("armor_pen", 0.04, 0.08)), "Estoc", "Tuck");
        base(b, "war_scythe", ArtifactKind.SCYTHE, nums("damage", 7.5, "speed", 1.0, "reach", 1.0, "durability", 260), lines(StatLine.of("might", 1, 2)), "War Scythe", "Scythe");
        base(b, "reaper", ArtifactKind.SCYTHE, nums("damage", 7, "speed", 1.1, "reach", 1.0, "durability", 250), lines(StatLine.of("healing_power", 0.03, 0.06)), "Reaper", "Harvester");
        base(b, "flanged_mace", ArtifactKind.MACE, nums("damage", 7, "speed", 1.2, "durability", 280), lines(StatLine.of("armor_pen", 0.04, 0.08)), "Mace", "Cudgel");
        base(b, "morningstar", ArtifactKind.MACE, nums("damage", 7.5, "speed", 1.1, "knockback", 0.5, "durability", 270), lines(StatLine.of("crit_damage", 0.05, 0.1)), "Morningstar", "Spiked Mace");
        base(b, "halberd", ArtifactKind.POLEARM, nums("damage", 8, "speed", 0.9, "reach", 1.0, "durability", 270), lines(StatLine.of("might", 1, 2)), "Halberd", "Poleaxe");
        base(b, "bardiche", ArtifactKind.POLEARM, nums("damage", 8.5, "speed", 0.85, "reach", 0.75, "durability", 260), lines(StatLine.of("armor_pen", 0.04, 0.08)), "Bardiche", "Voulge");
        base(b, "quarterstaff", ArtifactKind.STAFF, nums("damage", 5, "speed", 1.5, "reach", 0.5, "durability", 220), lines(StatLine.of("finesse", 1, 2)), "Quarterstaff", "Staff");
        base(b, "warstaff", ArtifactKind.STAFF, nums("damage", 5.5, "speed", 1.3, "reach", 0.5, "durability", 230), lines(StatLine.of("intellect", 1, 2)), "Battlestaff", "Warstaff");
        base(b, "katars", ArtifactKind.CLAWS, nums("damage", 4.5, "speed", 2.0, "durability", 210), lines(StatLine.of("attack_speed", 0.03, 0.06)), "Katars", "Punch Daggers");
        base(b, "tiger_claws", ArtifactKind.CLAWS, nums("damage", 4, "speed", 2.2, "durability", 200), lines(StatLine.of("crit_chance", 0.02, 0.04)), "Claws", "Talons");
        // Tools.
        base(b, "pick", ArtifactKind.PICKAXE, nums("damage", 4, "speed", 1.2, "durability", 250), lines(), "Pickaxe", "Pick");
        base(b, "spade", ArtifactKind.SHOVEL, nums("damage", 4.5, "speed", 1.0, "durability", 250), lines(), "Shovel", "Spade");
        base(b, "hatchet", ArtifactKind.HATCHET, nums("damage", 8, "speed", 0.9, "durability", 250), lines(), "Hatchet", "Felling Axe");
        base(b, "scythe_hoe", ArtifactKind.HOE, nums("damage", 1, "speed", 3, "durability", 250), lines(), "Hoe", "Sickle");
        // rf90: awls carve rune arrays (core.rune.Awl: material tier, rarity as rank, awl_* affixes open families).
        base(b, "scribing_awl", ArtifactKind.AWL, nums("damage", 2.5, "speed", 1.6, "durability", 300), lines(StatLine.of("intellect", 1, 2)), "Awl", "Scribe");
        base(b, "graver", ArtifactKind.AWL, nums("damage", 3, "speed", 1.4, "durability", 280), lines(StatLine.of("finesse", 1, 2)), "Graver", "Burin");
        // Trinkets: each leans on one attribute.
        base(b, "band", ArtifactKind.RING, nums(), lines(StatLine.of("finesse", 2, 4)), "Band", "Loop");
        base(b, "signet", ArtifactKind.RING, nums(), lines(StatLine.of("intellect", 2, 4)), "Signet", "Seal");
        base(b, "pendant", ArtifactKind.AMULET, nums(), lines(StatLine.of("spirit", 2, 4)), "Pendant", "Locket");
        base(b, "torc", ArtifactKind.AMULET, nums(), lines(StatLine.of("vitality", 2, 4)), "Torc", "Gorget");
        base(b, "talisman", ArtifactKind.CHARM, nums(), lines(StatLine.of("resolve", 2, 4)), "Talisman", "Ward");
        base(b, "idol", ArtifactKind.CHARM, nums(), lines(StatLine.of("might", 2, 4)), "Idol", "Fetish");
        // rf322, utility (numbers at iron, Fine): charges, seconds for one to come back, reach in blocks, seconds it lasts.
        // The key opens a door onto the Backrooms (or the way home) for a moment; it is never common.
        b.put("staff_key", new ArtifactBase("staff_key", ArtifactKind.KEY, 5, Rarity.UNCOMMON,
                nums("charges", 2, "recharge", 900, "duration", 8), List.of(), List.of("Staff Key", "Pass Key"), Set.of()));
        base(b, "sodium_lantern", ArtifactKind.LANTERN, nums("charges", 4, "recharge", 120, "range", 20, "duration", 10), List.of(),
                "Sodium Lantern", "Night Lamp");
        base(b, "dowsing_compass", ArtifactKind.COMPASS, nums("charges", 6, "recharge", 60, "range", 768), List.of(),
                "Dowsing Compass", "Lodestar");
        // Abyss step 3: grown from Sunken Facsimile gills (only gills make one, ArtifactMaterial.GILLS). "air" is a breath:
        // what a use gives back of vanilla's 300 (about half, at gills' power).
        base(b, "gill_rebreather", ArtifactKind.REBREATHER, nums("charges", 3, "recharge", 90, "air", 140), List.of(),
                "Rebreather", "Gill Mask");
        // Assemblies step 4: Lockwork frames, one base per size (core.assembly.FrameSize). Forged on purpose only; what the
        // gun does comes from the parts seated on it, so the frame carries only its durability.
        for (String size : List.of("compact", "standard", "heavy")) {
            b.put("lockwork_" + size, new ArtifactBase("lockwork_" + size, ArtifactKind.LOCKWORK, 5, Rarity.COMMON,
                    nums("durability", size.equals("compact") ? 320 : size.equals("standard") ? 400 : 520), List.of(),
                    List.of(size.equals("compact") ? "Sidearm Frame" : size.equals("standard") ? "Lockwork Frame" : "Heavy Frame",
                            size.equals("compact") ? "Pistol Frame" : size.equals("standard") ? "Receiver" : "Gun Carriage"), Set.of()));
        }
        // Assemblies step 5: the Bellows frame, one size.
        b.put("bellows", new ArtifactBase("bellows", ArtifactKind.BELLOWS, 5, Rarity.COMMON, nums("durability", 380), List.of(),
                List.of("Bellows Frame", "Sprayer"), Set.of()));
    }

    // --- materials --------------------------------------------------------------------------

    /**
     * rf322: what utility pieces are made of: the metals, Ichor (a Blight-sensing compass), and the Fixtures that fit
     * (the keys, the lens's light, the gauge's needle). Department Head keys come out better than iron ones. Abyss step 3:
     * a Sunken Facsimile's gills, which make the Rebreather and nothing else (ArtifactMaterial.fits).
     */
    public static final List<String> UTILITY_MATERIALS = List.of("copper", "iron", "gold", "diamond", "netherite", "blight_ichor",
            "headlight_lens", "pressure_gauge", "hotel_room_key", "locker_key", "facsimile_gill");

    /** Assemblies step 4: what a frame is forged from: the metals that take a bore. */
    public static final List<String> FRAME_MATERIALS = List.of("copper", "iron", "gold", "netherite");

    private static void materials(Map<String, ArtifactMaterial> m) {
        materials0(m);
        for (String id : UTILITY_MATERIALS) {
            ArtifactMaterial a = m.get(id);
            Set<ArtifactCategory> cats = EnumSet.copyOf(a.categories());
            cats.add(ArtifactCategory.UTILITY);
            m.put(id, new ArtifactMaterial(a.id(), a.weight(), a.minRarity(), a.numbers(), a.leanings(), cats, a.sources(), a.elements(), a.set(),
                    a.repair(), a.tint(), a.words()));
        }
        // Assemblies step 4: the metals a Lockwork frame is forged from.
        for (String id : FRAME_MATERIALS) {
            ArtifactMaterial a = m.get(id);
            Set<ArtifactCategory> cats = EnumSet.copyOf(a.categories());
            cats.add(ArtifactCategory.FRAME);
            m.put(id, new ArtifactMaterial(a.id(), a.weight(), a.minRarity(), a.numbers(), a.leanings(), cats, a.sources(), a.elements(), a.set(),
                    a.repair(), a.tint(), a.words()));
        }
        DefaultAlloys.properties(m); // rf490
    }

    private static void materials0(Map<String, ArtifactMaterial> m) {
        Set<String> common = Set.of("bearer", "facsimile", "mutant");
        material(m, "copper", 10, Rarity.COMMON, GEAR, Set.of("bearer"), "", "verdigris", "minecraft:copper_ingot", 0xC8734A,
                nums("power", 0.85, "durability", 0.8, "tool_durability", 0.7, "mining_speed", 5, "tier", 1),
                lines(StatLine.of("finesse", 1, 2)), "Copper");
        material(m, "iron", 14, Rarity.COMMON, GEAR, common, "", "ironclad", "minecraft:iron_ingot", 0xD8D8D8,
                nums("power", 1, "durability", 1, "tool_durability", 1, "mining_speed", 6, "tier", 2),
                lines(StatLine.of("resolve", 1, 2)), "Iron");
        material(m, "gold", 6, Rarity.COMMON, ALL, Set.of("bearer"), "", "gilded", "minecraft:gold_ingot", 0xF2C94C,
                nums("power", 0.7, "durability", 0.47, "tool_durability", 0.3, "mining_speed", 12, "tier", 1),
                lines(StatLine.of("spirit", 2, 3)), "Gilded", "Golden");
        material(m, "diamond", 5, Rarity.UNCOMMON, GEAR, common, "", "adamant", "minecraft:diamond", 0x6FE3E0,
                nums("power", 1.2, "durability", 2.2, "tool_durability", 6.24, "toughness", 2, "mining_speed", 8, "tier", 3),
                lines(StatLine.of("vitality", 1, 3)), "Diamond", "Adamant");
        material(m, "netherite", 2, Rarity.RARE, GEAR, Set.of("bearer", "mutant"), "", "ashen", "minecraft:netherite_ingot", 0x4A3F44,
                nums("power", 1.33, "durability", 2.47, "tool_durability", 8.1, "toughness", 3, "knockback", 0.1, "mining_speed", 9, "tier", 4),
                lines(StatLine.of("might", 2, 3)), "Netherite", "Ashen");
        material(m, "amethyst", 7, Rarity.COMMON, TRINKET, Set.of("bearer"), "", "resonant", "minecraft:amethyst_shard", 0xA77BDB,
                nums("power", 1), lines(StatLine.of("intellect", 2, 4)), "Amethyst", "Resonant");
        material(m, "emerald", 5, Rarity.COMMON, TRINKET, Set.of("bearer"), "", "verdant", "minecraft:emerald", 0x3FCF6A,
                nums("power", 1), lines(StatLine.of("spirit", 2, 3), StatLine.of("healing_power", 0.03, 0.06)), "Emerald", "Verdant");
        material(m, "quartz", 6, Rarity.COMMON, TRINKET, Set.of("bearer"), "", "pale", "minecraft:quartz", 0xEDE6DD,
                nums("power", 1), lines(StatLine.of("finesse", 2, 3)), "Quartz", "Pale");
        material(m, "relic_shard", 6, Rarity.UNCOMMON, ALL, common, "*", "attuned", "relicforge:relic_shard", 0xB07CFF,
                nums("power", 1.15, "durability", 1.8, "tool_durability", 4.5, "toughness", 1, "mining_speed", 8, "tier", 3),
                lines(StatLine.of("{element}_power", 0.04, 0.08)), "{Element}-forged", "{Element}glass");
        material(m, "facsimile_plate", 9, Rarity.COMMON, GEAR, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_plate", 0x8E8A7E,
                nums("power", 1.2, "durability", 2.0, "tool_durability", 5, "toughness", 1.5, "mining_speed", 8, "tier", 3),
                lines(StatLine.of("vitality", 2, 3)), "Plated", "Facsimile");
        material(m, "facsimile_sinew", 7, Rarity.COMMON, EnumSet.of(ArtifactCategory.WEAPON, ArtifactCategory.TRINKET), Set.of("facsimile", "mutant"), "",
                "facsimile", "relicforge:facsimile_sinew", 0xB5675A,
                nums("power", 1.1, "tool_durability", 4), lines(StatLine.of("finesse", 2, 4)), "Sinew", "Corded");
        material(m, "facsimile_tooth", 7, Rarity.COMMON, WEAPON_TRINKET, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_tooth", 0xE9E2C8,
                nums("power", 1.2, "tool_durability", 4.5), lines(StatLine.of("crit_chance", 0.02, 0.04), StatLine.of("armor_pen", 0.03, 0.06)),
                "Toothed", "Fanged");
        material(m, "facsimile_eye", 5, Rarity.UNCOMMON, TRINKET, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_eye", 0x7FC8B4,
                nums("power", 1.15), lines(StatLine.of("crit_chance", 0.03, 0.05), StatLine.of("intellect", 1, 2)), "Watching", "Eyed");
        // rf49: from the newer growths (wings, gills, fins, rib maws, blisters, cords).
        material(m, "facsimile_membrane", 4, Rarity.COMMON, ARMOR_TRINKET, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_membrane", 0x8A5E58,
                nums("power", 1.05, "durability", 1.6), lines(StatLine.of("move_speed", 0.03, 0.06), StatLine.of("finesse", 1, 2)), "Winged", "Membrane");
        material(m, "facsimile_gill", 4, Rarity.COMMON, TRINKET, Set.of("facsimile", "mutant"), "water", "facsimile", "relicforge:facsimile_gill", 0x9DB3AA,
                nums("power", 1.1), lines(StatLine.of("water_power", 0.04, 0.08), StatLine.of("stamina_regen", 0.08, 0.15)), "Gilled", "Gill");
        material(m, "facsimile_fin", 4, Rarity.COMMON, WEAPON_TRINKET, Set.of("facsimile", "mutant"), "water", "facsimile", "relicforge:facsimile_fin", 0xC9BFA4,
                nums("power", 1.15, "tool_durability", 4), lines(StatLine.of("attack_speed", 0.04, 0.08), StatLine.of("finesse", 1, 3)), "Finned", "Finray");
        material(m, "facsimile_rib", 5, Rarity.COMMON, GEAR, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_rib", 0xD8CDB0,
                nums("power", 1.25, "durability", 2.1, "tool_durability", 5.5, "toughness", 1, "mining_speed", 8, "tier", 3),
                lines(StatLine.of("might", 1, 3), StatLine.of("healing_power", 0.03, 0.06)), "Ribbed", "Ribcage");
        material(m, "facsimile_bile", 4, Rarity.COMMON, TRINKET, Set.of("facsimile", "mutant"), "corrosive", "facsimile", "relicforge:facsimile_bile", 0xB3B34E,
                nums("power", 1.1), lines(StatLine.of("corrosive_power", 0.05, 0.09), StatLine.of("status_resist", 0.03, 0.06)), "Bilious", "Bile");
        material(m, "facsimile_cord", 4, Rarity.COMMON, WEAPON_TRINKET, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_cord", 0x9C3A44,
                nums("power", 1.1, "tool_durability", 4), lines(StatLine.of("crit_damage", 0.06, 0.12), StatLine.of("spirit", 1, 2)), "Umbilical", "Tethered");
        // rf54: the sea's (Sunken Facsimiles: fish and eels, up to a megalodon).
        material(m, "facsimile_fang", 5, Rarity.COMMON, WEAPON_TRINKET, Set.of("facsimile", "mutant"), "", "facsimile", "relicforge:facsimile_fang", 0xF1ECDA,
                nums("power", 1.2, "tool_durability", 4.5), lines(StatLine.of("crit_damage", 0.05, 0.1), StatLine.of("armor_pen", 0.04, 0.07)),
                "Serrated", "Sharktooth");
        material(m, "facsimile_scale", 5, Rarity.COMMON, ARMOR, Set.of("facsimile", "mutant"), "water", "facsimile", "relicforge:facsimile_scale", 0x9AA7B4,
                nums("power", 1.15, "durability", 2.2, "toughness", 1.5), lines(StatLine.of("vitality", 1, 2), StatLine.of("water_power", 0.03, 0.06)),
                "Scaled", "Sharkskin");
        material(m, "facsimile_fluke", 4, Rarity.COMMON, WEAPON_TRINKET, Set.of("facsimile", "mutant"), "water", "facsimile", "relicforge:facsimile_fluke", 0x7E8C99,
                nums("power", 1.1, "tool_durability", 4), lines(StatLine.of("move_speed", 0.04, 0.07), StatLine.of("stamina_regen", 0.08, 0.14)),
                "Fluked", "Tailfin");
        material(m, "facsimile_lure", 3, Rarity.UNCOMMON, TRINKET, Set.of("facsimile", "mutant"), "psychic", "facsimile", "relicforge:facsimile_lure", 0x9FF2DD,
                nums("power", 1.2), lines(StatLine.of("intellect", 1, 3), StatLine.of("crit_chance", 0.02, 0.04)), "Luring", "Lantern");
        material(m, "facsimile_barbel", 4, Rarity.COMMON, TRINKET, Set.of("facsimile", "mutant"), "earth", "facsimile", "relicforge:facsimile_barbel", 0x8F8466,
                nums("power", 1.1), lines(StatLine.of("spirit", 1, 3), StatLine.of("status_resist", 0.03, 0.06)), "Whiskered", "Barbeled");
        material(m, "megalodon_jaw", 2, Rarity.RARE, GEAR, Set.of("facsimile", "mutant"), "water", "facsimile", "relicforge:megalodon_jaw", 0xE4DCC0,
                nums("power", 1.4, "durability", 2.6, "tool_durability", 9, "toughness", 2.5, "knockback", 0.1, "mining_speed", 10, "tier", 4),
                lines(StatLine.of("might", 2, 4), StatLine.of("crit_damage", 0.1, 0.18)), "Megalodon", "Abyssal");
        material(m, "mutant_carapace", 6, Rarity.UNCOMMON, GEAR, Set.of("mutant"), "", "mutant", "relicforge:mutant_carapace", 0x5D7A3A,
                nums("power", 1.4, "durability", 2.6, "tool_durability", 9, "toughness", 3, "knockback", 0.1, "mining_speed", 10, "tier", 4),
                lines(StatLine.of("might", 2, 4)), "Mutant", "Carapace");
        material(m, "mutant_heart", 4, Rarity.UNCOMMON, TRINKET, Set.of("mutant"), "", "mutant", "relicforge:mutant_heart", 0xA3243B,
                nums("power", 1.4), lines(StatLine.of("vitality", 3, 5), StatLine.of("health_regen", 0.2, 0.4)), "Heartbound", "Throbbing");
        // The Blight, step 5: what blighted creatures bleed.
        material(m, "blight_ichor", 6, Rarity.UNCOMMON, ALL, Set.of("blight"), "", "hive", "relicforge:blight_ichor", 0x1E2A26,
                nums("power", 1.3, "durability", 2.2, "tool_durability", 7, "toughness", 2, "mining_speed", 9, "tier", 4),
                lines(StatLine.of("might", 2, 4), StatLine.of("health_regen", 0.1, 0.25)), "Ichor", "Hivebound");
        // A Hegemon's Kernel (rf230): the core it died on, the one tier 5 material.
        // Abyss step 6: the Leviathan's jaw, its trophy (the megalodon's, grown past all reason). Only ever off a Leviathan.
        material(m, "leviathan_jaw", 1, Rarity.RARE, GEAR, Set.of("leviathan"), "water", "facsimile", "relicforge:leviathan_jaw", 0xCFC6A6,
                nums("power", 1.4, "durability", 2.8, "tool_durability", 10, "toughness", 3, "knockback", 0.15, "mining_speed", 11, "tier", 4),
                lines(StatLine.of("might", 3, 5), StatLine.of("water_power", 0.05, 0.09)), "Leviathan", "Intake");
        material(m, "hegemon_kernel", 1, Rarity.FABLED, ALL, Set.of("hegemon"), "", "hive", "relicforge:hegemon_kernel", 0x5FB0FF,
                nums("power", 1.4, "durability", 3.2, "tool_durability", 12, "toughness", 4, "knockback", 0.15, "mining_speed", 12, "tier", 5),
                lines(StatLine.of("might", 3, 6), StatLine.of("spirit", 3, 6), StatLine.of("health_regen", 0.2, 0.4)), "Kernel", "Unmade");
        regalia(m);
        // The Annex's Lattice Ingot (part 5, step 7): the one tier 6 material, found only there, its own set. Its power stays
        // the Kernel's (more would carry armour past vanilla's cap of 30); it is tougher, lasts longer and leans harder.
        material(m, "annex_lattice", 1, Rarity.FABLED, ALL, Set.of("annex"), "", "lattice", "relicforge:lattice_ingot", 0x7FD8FF,
                nums("power", 1.4, "durability", 3.8, "tool_durability", 14, "toughness", 5, "knockback", 0.15, "mining_speed", 13, "tier", 6),
                lines(StatLine.of("might", 4, 7), StatLine.of("spirit", 4, 7), StatLine.of("element_power", 0.04, 0.08)), "Lattice", "Annexed");
        fixtures(m);
        netherEnd(m);
    }

    /**
     * Nether/End step 7 (design 5.2): the two tier 4 materials of the Plenum and the Interstice, Mainsteel (plate salvaged
     * off the Mains: heavy and heat-proof) and strand fibre (cut from a Strand), and the Nether's and the End's own things
     * that go into their named alloys as minors. Nothing rolls any of them ("plenum", "interstice"): they are forged.
     */
    private static void netherEnd(Map<String, ArtifactMaterial> m) {
        Set<String> plenum = Set.of("plenum"), interstice = Set.of("interstice");
        material(m, "mainsteel", 3, Rarity.RARE, GEAR, plenum, "", "ashen", "relicforge:mainsteel_plate", 0x6E6A66,
                nums("power", 1.3, "durability", 2.9, "tool_durability", 9, "toughness", 3, "knockback", 0.2, "mining_speed", 8, "tier", 4),
                lines(StatLine.of("might", 2, 4), StatLine.of("fire_resistance", 0.05, 0.1)), "Mainsteel", "Plant-Rolled");
        material(m, "strand_fibre", 3, Rarity.RARE, ALL, interstice, "void", "pale", "relicforge:strand_fibre", 0xA9AEB8,
                nums("power", 1.3, "durability", 2.3, "tool_durability", 7, "toughness", 1.5, "mining_speed", 10, "tier", 4),
                lines(StatLine.of("finesse", 2, 4), StatLine.of("move_speed", 0.03, 0.06)), "Strand", "Glue-Spun");
        material(m, "blaze_rod", 2, Rarity.UNCOMMON, TRINKET, plenum, "fire", "ashen", "minecraft:blaze_rod", 0xF2B33D,
                nums("power", 1.2), lines(StatLine.of("fire_power", 0.04, 0.08)), "Blazing", "Rodded");
        material(m, "ghast_tear", 2, Rarity.UNCOMMON, TRINKET, plenum, "", "pale", "minecraft:ghast_tear", 0xD9EEF0,
                nums("power", 1.15), lines(StatLine.of("health_regen", 0.15, 0.3)), "Weeping", "Tearful");
        material(m, "magma_cream", 2, Rarity.UNCOMMON, TRINKET, plenum, "fire", "ashen", "minecraft:magma_cream", 0xE0782A,
                nums("power", 1.15), lines(StatLine.of("fire_resistance", 0.05, 0.1)), "Molten", "Creamed");
        material(m, "crying_obsidian", 2, Rarity.UNCOMMON, TRINKET, plenum, "", "ashen", "minecraft:crying_obsidian", 0x4B2A78,
                nums("power", 1.2), lines(StatLine.of("toughness", 0.03, 0.06)), "Crying", "Obsidian");
        material(m, "shulker_shell", 2, Rarity.UNCOMMON, TRINKET, interstice, "spatial", "pale", "minecraft:shulker_shell", 0x9A6F9C,
                nums("power", 1.2), lines(StatLine.of("resistance", 0.02, 0.04)), "Shelled", "Shulker");
        material(m, "chorus_fruit", 2, Rarity.UNCOMMON, TRINKET, interstice, "spatial", "pale", "minecraft:chorus_fruit", 0x8E6A9A,
                nums("power", 1.15), lines(StatLine.of("spatial_power", 0.04, 0.08)), "Chorus", "Blinking");
        material(m, "purpur", 2, Rarity.UNCOMMON, TRINKET, interstice, "", "pale", "minecraft:purpur_block", 0xA77BA8,
                nums("power", 1.15), lines(StatLine.of("intellect", 1, 3)), "Purpur", "Citied");
        material(m, "dragon_breath", 1, Rarity.RARE, TRINKET, interstice, "void", "pale", "minecraft:dragon_breath", 0xC25BC4,
                nums("power", 1.25), lines(StatLine.of("void_power", 0.05, 0.09)), "Draconic", "Breath-Bottled");
        material(m, "phantom_membrane", 2, Rarity.UNCOMMON, TRINKET, interstice, "", "pale", "minecraft:phantom_membrane", 0xB8C6C0,
                nums("power", 1.1), lines(StatLine.of("move_speed", 0.03, 0.05)), "Phantom", "Night-Winged");
        // Step 8 (design 4b): the bosses' own. Knot Scale off the Dragon, one per striker, a third tier 5 door (Rare at
        // most, as the Regalia: the Kernel stays the sure way to Fabled); Incinerator Ash off the Wither, tier 4 (Wither
        // farms are well known). Nothing rolls them ("dragon", "wither").
        material(m, "knot_scale", 1, Rarity.RARE, ALL, Set.of("dragon"), "void", "pale", "relicforge:knot_scale", 0x5A3A72,
                nums("power", 1.35, "durability", 3.0, "tool_durability", 11, "toughness", 3.5, "knockback", 0.15, "mining_speed", 12, "tier", 5),
                lines(StatLine.of("spatial_power", 0.05, 0.09), StatLine.of("void_power", 0.04, 0.08)), "Keeper's", "Knot-Scaled");
        material(m, "incinerator_ash", 2, Rarity.RARE, GEAR, Set.of("wither"), "fire", "ashen", "relicforge:incinerator_ash", 0x5C5856,
                nums("power", 1.3, "durability", 2.6, "tool_durability", 9, "toughness", 2.5, "knockback", 0.1, "mining_speed", 10, "tier", 4),
                lines(StatLine.of("fire_power", 0.04, 0.08), StatLine.of("fire_resistance", 0.05, 0.1)), "Cindered", "Incinerated");
    }

    /**
     * Mid-game D1: Sovereign Regalia, one material per Aspect, off a Sovereign of that Aspect's Hold (a piece for each
     * player who struck it). Tier 5 under the Kernel: its mining, a little less of everything else, and Rare at most, so
     * the Kernel stays the one sure way to a Fabled piece. The Hive's set, like ichor and the Kernel; each leans the way
     * its Hold fights. Nothing rolls them (source {@link com.jams.relicforge.core.blight.Regalia#SOURCE}).
     */
    private static void regalia(Map<String, ArtifactMaterial> m) {
        regal(m, Aspect.OVERGROWN, 0x9CFF3C, "Briarcrown", StatLine.of("verdant_power", 0.05, 0.09), StatLine.of("vitality", 2, 4));
        regal(m, Aspect.HOLLOW, 0x46FFC8, "Hollowcrown", StatLine.of("earth_power", 0.05, 0.09), StatLine.of("resolve", 2, 4));
        regal(m, Aspect.ABYSSAL, 0x3C6CFF, "Deepcrown", StatLine.of("necrotic_power", 0.05, 0.09), StatLine.of("armor_pen", 0.04, 0.07));
        regal(m, Aspect.DROWNED, 0x2CE8FF, "Tidecrown", StatLine.of("water_power", 0.05, 0.09), StatLine.of("stamina_regen", 0.1, 0.18));
        regal(m, Aspect.CINDER, 0xFF9628, "Ashcrown", StatLine.of("fire_power", 0.05, 0.09), StatLine.of("might", 2, 4));
        regal(m, Aspect.VOID, 0xB45CFF, "Voidcrown", StatLine.of("void_power", 0.05, 0.09), StatLine.of("intellect", 2, 4));
        regal(m, Aspect.WALLPAPER, 0xE8E070, "Papercrown", StatLine.of("psychic_power", 0.05, 0.09), StatLine.of("status_resist", 0.04, 0.07));
        regal(m, Aspect.ENGINE, 0xFFD23C, "Gearcrown", StatLine.of("force_power", 0.05, 0.09), StatLine.of("attack_speed", 0.04, 0.07));
        regal(m, Aspect.FURNACE, 0xFF5A28, "Slagcrown", StatLine.of("fire_power", 0.04, 0.07), StatLine.of("crit_damage", 0.08, 0.15));
        regal(m, Aspect.CHLORINE, 0x8CFFF0, "Tilecrown", StatLine.of("corrosive_power", 0.05, 0.09), StatLine.of("health_regen", 0.15, 0.3));
        regal(m, Aspect.MANNEQUIN, 0xFF8CC8, "Poised", StatLine.of("finesse", 2, 4), StatLine.of("move_speed", 0.04, 0.07));
        regal(m, Aspect.HOST, 0xD2A0FF, "Hostcrown", StatLine.of("spirit", 2, 4), StatLine.of("healing_power", 0.05, 0.09));
        regal(m, Aspect.LESSON, 0xC8FF64, "Learned", StatLine.of("intellect", 2, 4), StatLine.of("cooldown_recovery", 0.03, 0.05));
        regal(m, Aspect.INDEX, 0xF0DCA0, "Indexed", StatLine.of("spatial_power", 0.05, 0.09), StatLine.of("max_mana", 4, 8));
        regal(m, Aspect.ECHO, 0xFFFFFF, "Echoing", StatLine.of("spatial_power", 0.04, 0.07), StatLine.of("crit_chance", 0.03, 0.05));
        regal(m, Aspect.ANNEX, 0x2E9BFF, "Annexed", StatLine.of("lightning_power", 0.05, 0.09), StatLine.of("element_power", 0.03, 0.05));
    }

    private static void regal(Map<String, ArtifactMaterial> m, Aspect aspect, int tint, String word, StatLine... leanings) {
        String id = com.jams.relicforge.core.blight.Regalia.id(aspect);
        String name = aspect.id().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + aspect.id().substring(1);
        material(m, id, 1, Rarity.RARE, ALL, Set.of(com.jams.relicforge.core.blight.Regalia.SOURCE), "", "hive", "relicforge:" + id, tint,
                nums("power", 1.35, "durability", 3.0, "tool_durability", 11, "toughness", 3.5, "knockback", 0.15, "mining_speed", 12, "tier", 5),
                lines(leanings), name, word);
    }

    /** The source the Fixtures come from: nothing rolls it, so they're only ever forged (or asked for by name). */
    public static final String DEPARTMENT_HEAD = "department_head";

    /**
     * rf292 (Backrooms bosses, step 5): the Fixtures, one material per Backrooms level, each off that level's Department
     * Head. Tier 3 (diamond's mining), modest power growing a little with the boss (1.1 the Lobby's, 1.15 the first
     * three levels', 1.2 the Mall and Hotel's, 1.25 the School and Library's), each leaning the way its room fights; at
     * least the rank of the boss's own relics. All one set, Fixtures, which counts levels and gives each level's material
     * its own perk (rf321). They never drop off anything else (source {@link #DEPARTMENT_HEAD}).
     */
    private static void fixtures(Map<String, ArtifactMaterial> m) {
        Set<String> src = Set.of(DEPARTMENT_HEAD);
        // The Lobby: a stained ceiling tile. Plating that hums: you stop noticing what's done to you.
        material(m, "ceiling_tile_scrap", 1, Rarity.UNCOMMON, ARMOR_TRINKET, src, "", "fixtures", "relicforge:ceiling_tile_scrap", 0xD9CC9A,
                nums("power", 1.1, "durability", 1.7, "toughness", 0.5),
                lines(StatLine.of("status_resist", 0.03, 0.06), StatLine.of("lightning_power", 0.03, 0.06)), "Drop-Ceiling", "Tiled");
        // The Parkade: a headlight lens. High beams: you see the gap.
        material(m, "headlight_lens", 1, Rarity.RARE, WEAPON_TRINKET, src, "", "fixtures", "relicforge:headlight_lens", 0xF3E3A0,
                nums("power", 1.15, "tool_durability", 4.5),
                lines(StatLine.of("crit_chance", 0.02, 0.04), StatLine.of("force_power", 0.03, 0.06)), "High-Beam", "Headlit");
        // The Boiler Rooms: a brass pressure gauge, the one piece of the line built to last. Gear that runs hot.
        material(m, "pressure_gauge", 1, Rarity.RARE, GEAR, src, "", "fixtures", "relicforge:pressure_gauge", 0xB58A4C,
                nums("power", 1.15, "durability", 1.9, "tool_durability", 5, "toughness", 1, "mining_speed", 8, "tier", 3),
                lines(StatLine.of("might", 1, 2), StatLine.of("fire_power", 0.03, 0.06)), "Pressurised", "Gauged");
        // The Pool Rooms: a lane-rope float. Keeps you up and keeps you going.
        material(m, "lane_rope_float", 1, Rarity.RARE, ARMOR_TRINKET, src, "", "fixtures", "relicforge:lane_rope_float", 0xD8483E,
                nums("power", 1.15, "durability", 1.7),
                lines(StatLine.of("water_power", 0.03, 0.06), StatLine.of("stamina_regen", 0.06, 0.12)), "Buoyed", "Lane-Roped");
        // The Mall: a mannequin's hand. Quick fingers.
        material(m, "mannequin_hand", 1, Rarity.RARE, WEAPON_TRINKET, src, "", "fixtures", "relicforge:mannequin_hand", 0xE6D2BC,
                nums("power", 1.2, "tool_durability", 4.5),
                lines(StatLine.of("finesse", 1, 3), StatLine.of("attack_speed", 0.03, 0.06)), "Display", "Mannequin");
        // The Hotel: a brass room key. Late check-out.
        material(m, "hotel_room_key", 1, Rarity.RARE, TRINKET, src, "", "fixtures", "relicforge:hotel_room_key", 0xC9A445,
                nums("power", 1.2), lines(StatLine.of("void_power", 0.04, 0.07), StatLine.of("health_regen", 0.1, 0.2)), "Brass-Keyed", "Checked-In");
        // The School: a locker key on a lanyard. A hall pass, and you're never late.
        material(m, "locker_key", 1, Rarity.RARE, TRINKET, src, "", "fixtures", "relicforge:locker_key", 0x8D979F,
                nums("power", 1.25), lines(StatLine.of("resolve", 1, 3), StatLine.of("move_speed", 0.03, 0.05)), "Hall-Pass", "Lockered");
        // The Library: a library card. Read up, and it all comes back sooner.
        material(m, "library_card", 1, Rarity.RARE, TRINKET, src, "", "fixtures", "relicforge:library_card", 0xE4D9B8,
                nums("power", 1.25), lines(StatLine.of("intellect", 1, 3), StatLine.of("cooldown_recovery", 0.03, 0.05)), "Catalogued", "Overdue");
        // Abyss step 6: the Abyss: a plate of the Leviathan's baleen, the filter it eats through. Gives under pressure.
        material(m, "leviathan_baleen", 1, Rarity.RARE, ARMOR_TRINKET, src, "", "fixtures", "relicforge:leviathan_baleen", 0x3F3A34,
                nums("power", 1.25, "durability", 1.8, "toughness", 1),
                lines(StatLine.of("water_power", 0.04, 0.07), StatLine.of("vitality", 1, 3)), "Baleen", "Filter-Fed");
    }

    /** rf292: the Fixtures' material ids, Lobby first, in the levels' order. */
    public static final List<String> FIXTURES = List.of("ceiling_tile_scrap", "headlight_lens", "pressure_gauge", "lane_rope_float", "mannequin_hand",
            "hotel_room_key", "locker_key", "library_card", "leviathan_baleen");

    // --- affixes ----------------------------------------------------------------------------

    private static void affixes(Map<String, ArtifactAffix> a) {
        utilityAffixes(a);
        affixes0(a);
    }

    /** rf322: utility affixes, which work on the piece's own numbers (ArtifactProfile.UTILITY_STATS). */
    private static void utilityAffixes(Map<String, ArtifactAffix> a) {
        stat(a, "utility_plentiful", 10, UTILITY, "Plentiful", "", StatLine.of("utility_charges", 0.25, 0.5));
        stat(a, "utility_ready", 10, UTILITY, "Ready", "", StatLine.of("utility_recharge", 0.15, 0.3));
        affix(a, "utility_far_seeing", ArtifactAffix.Kind.STAT, 8, Rarity.COMMON, UTILITY, EnumSet.of(ArtifactKind.LANTERN, ArtifactKind.COMPASS),
                "Far-Seeing", "", List.of(StatLine.of("utility_range", 0.2, 0.4)), List.of(), List.of());
        affix(a, "utility_long_burning", ArtifactAffix.Kind.STAT, 8, Rarity.COMMON, UTILITY, EnumSet.of(ArtifactKind.KEY, ArtifactKind.LANTERN),
                "Long-Burning", "", List.of(StatLine.of("utility_duration", 0.2, 0.4)), List.of(), List.of());
        // Abyss step 3: a Rebreather's breath goes further (Plentiful and Ready fit it as they fit every utility piece).
        affix(a, "utility_deep_lungs", ArtifactAffix.Kind.STAT, 8, Rarity.COMMON, UTILITY, EnumSet.of(ArtifactKind.REBREATHER),
                "Deep-Lunged", "", List.of(StatLine.of("utility_air", 0.2, 0.4)), List.of(), List.of());
    }

    private static void affixes0(Map<String, ArtifactAffix> a) {
        // Stat affixes: the attributes.
        stat(a, "mighty", 10, ALL, "Mighty", "", StatLine.of("might", 2, 5));
        stat(a, "deft", 10, ALL, "Deft", "", StatLine.of("finesse", 2, 5));
        stat(a, "hale", 10, ALL, "Hale", "", StatLine.of("vitality", 2, 5));
        stat(a, "learned", 10, ALL, "Learned", "", StatLine.of("intellect", 2, 5));
        stat(a, "spirited", 10, ALL, "Spirited", "", StatLine.of("spirit", 2, 5));
        stat(a, "resolute", 10, ALL, "Resolute", "", StatLine.of("resolve", 2, 5));
        // Offence.
        stat(a, "keen", 7, WEAPON_TRINKET, "Keen", "", StatLine.of("crit_chance", 0.02, 0.05));
        stat(a, "cruel", 6, WEAPON_TRINKET, "Cruel", "", StatLine.of("crit_damage", 0.08, 0.2));
        stat(a, "piercing", 6, WEAPON, "Piercing", "", StatLine.of("armor_pen", 0.04, 0.09));
        stat(a, "brutal", 7, WEAPON, "Brutal", "", StatLine.of("melee_damage", 0.05, 0.1));
        stat(a, "quick", 6, WEAPON, "Quick", "", StatLine.of("attack_speed", 0.05, 0.1));
        stat(a, "arcane", 6, ARMOR_TRINKET, "Arcane", "", StatLine.of("element_power", 0.04, 0.08));
        stat(a, "elemental", 8, NOT_TOOL, "{Element}-touched", "", StatLine.of("{element}_power", 0.06, 0.12));
        stat(a, "physical", 5, WEAPON_TRINKET, "Heavy", "", StatLine.of("physical_power", 0.05, 0.1));
        // Defence.
        stat(a, "warded", 7, ARMOR_TRINKET, "", "of {Element} Warding", StatLine.of("{element}_resistance", 0.08, 0.15));
        stat(a, "bulwark", 6, ARMOR, "Bulwark", "", StatLine.of("resistance", 0.03, 0.06));
        stat(a, "steadfast", 6, ARMOR_TRINKET, "Steadfast", "", StatLine.of("status_resist", 0.05, 0.1));
        stat(a, "reinforced", 6, ARMOR, "Reinforced", "", StatLine.of("armor", 1, 2));
        stat(a, "dense", 5, ARMOR, "Dense", "", StatLine.of("toughness", 0.05, 0.1));
        // Recovery.
        stat(a, "of_haste", 6, ARMOR_TRINKET, "", "of Haste", StatLine.of("cooldown_recovery", 0.03, 0.06));
        stat(a, "of_mending", 5, ARMOR_TRINKET, "", "of Mending", StatLine.of("healing_power", 0.05, 0.1));
        stat(a, "of_the_well", 6, ARMOR_TRINKET, "", "of the Well", StatLine.of("max_mana", 10, 25));
        stat(a, "of_flow", 5, ARMOR_TRINKET, "", "of Flow", StatLine.of("mana_regen", 0.1, 0.2));
        stat(a, "of_endurance", 6, ALL, "", "of Endurance", StatLine.of("max_stamina", 10, 20));
        stat(a, "of_renewal", 4, ARMOR_TRINKET, "", "of Renewal", StatLine.of("health_regen", 0.2, 0.5));
        stat(a, "of_reflex", 5, ARMOR_TRINKET, "", "of Reflex", StatLine.of("reactive_recovery", 0.04, 0.08));
        stat(a, "of_grace", 5, ARMOR_TRINKET, "", "of Grace", StatLine.of("boon_efficiency", 0.04, 0.08));
        // Flaws: never rolled, only added by the forge workshop for poor work (a sloppy forging or a brittle quench).
        stat(a, "flaw_cracked", 1, ALL, "Cracked", "", StatLine.of("vitality", -3, -1));
        stat(a, "flaw_warped", 1, ALL, "Warped", "", StatLine.of("finesse", -3, -1));
        stat(a, "flaw_dull", 1, ALL, "Dull", "", StatLine.of("might", -3, -1));
        stat(a, "flaw_clouded", 1, ALL, "Clouded", "", StatLine.of("intellect", -3, -1));
        stat(a, "flaw_brittle", 1, ALL, "Brittle", "", StatLine.of("resolve", -3, -1));
        affix(a, "of_striding", ArtifactAffix.Kind.STAT, 6, Rarity.COMMON, ARMOR_TRINKET, EnumSet.of(ArtifactKind.BOOTS, ArtifactKind.CHARM), "",
                "of Striding", lines(StatLine.of("move_speed", 0.03, 0.06)), List.of(), List.of());

        // Relic affixes: the wearer's relics, by tag.
        relicMod(a, "kindling", 6, Rarity.UNCOMMON, NOT_TOOL, "Kindling", "", ProfileModifier.multiply("damage", 1.15, Scope.anyOf("element:{element}")));
        relicMod(a, "of_recurrence", 5, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Recurrence", ProfileModifier.multiply("cooldown", 0.88, Scope.anyOf("relic")));
        relicMod(a, "of_thrift", 5, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Thrift", ProfileModifier.multiply("cost", 0.85, Scope.anyOf("relic")));
        relicMod(a, "of_volleys", 4, Rarity.RARE, WEAPON_TRINKET, "", "of Volleys", ProfileModifier.add("targets", 1, Scope.anyOf("projectile")));
        relicMod(a, "of_reach", 5, Rarity.UNCOMMON, WEAPON_TRINKET, "", "of Reach", ProfileModifier.multiply("range", 1.25, Scope.anyOf("projectile", "channel")));
        relicMod(a, "of_breadth", 5, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Breadth", ProfileModifier.multiply("radius", 1.25, Scope.anyOf("area", "zone", "ground")));
        relicMod(a, "of_lingering", 5, Rarity.UNCOMMON, NOT_TOOL, "", "of Lingering", ProfileModifier.multiply("stack_duration", 1.4, Scope.ALL));
        relicMod(a, "of_the_brink", 3, Rarity.RARE, NOT_TOOL, "", "of the Brink", ProfileModifier.add("threshold", -1, Scope.ALL));
        relicMod(a, "of_ruin", 2, Rarity.FABLED, WEAPON_TRINKET, "", "of Ruin", ProfileModifier.add("stacks_per_hit", 1, Scope.anyOf("element:{element}")));
        relicMod(a, "of_vigilance", 5, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Vigilance", ProfileModifier.multiply("trigger_cooldown", 0.8, Scope.anyOf("role:reactive")));
        relicMod(a, "of_blessing", 5, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Blessing", ProfileModifier.multiply("boon_magnitude", 1.2, Scope.anyOf("role:passive")));
        relicMod(a, "of_deep_wells", 4, Rarity.UNCOMMON, ARMOR_TRINKET, "", "of Deep Wells", ProfileModifier.multiply("reserve", 0.8, Scope.anyOf("role:passive")));
        // rf257: shot stats (core.cast.ProjectileSpec.BOOK_STATS) for the wearer's real shots. A boomerang already passes
        // through everything, a clinging shot sticks to the first thing it meets, and a returning one never bursts.
        relicMod(a, "of_ricochets", 4, Rarity.UNCOMMON, WEAPON_TRINKET, "", "of Ricochets",
                ProfileModifier.add("bounces", 1, new Scope(Set.of("missile"), Set.of(), Set.of("clings"))));
        relicMod(a, "of_splinters", 4, Rarity.UNCOMMON, WEAPON_TRINKET, "", "of Splinters",
                ProfileModifier.add("fragments", 2, new Scope(Set.of("missile"), Set.of(), Set.of("returns"))));
        relicMod(a, "of_skewering", 4, Rarity.UNCOMMON, WEAPON_TRINKET, "", "of Skewering",
                ProfileModifier.add("pierce", 1, new Scope(Set.of("missile"), Set.of(), Set.of("pierces_all", "clings"))));
        relicRule(a, "of_harvest", 4, Rarity.UNCOMMON, WEAPON_TRINKET, "", "of Harvest",
                new MotifRule("kill", Map.of(), List.of(EffectSpec.of("restore", "resource", "mana", "share", 0.1)), Scope.anyOf("relic")));
        relicRule(a, "festering", 4, Rarity.RARE, WEAPON_TRINKET, "Festering", "",
                new MotifRule("crit", Map.of(), List.of(EffectSpec.of("add_stacks", "amount", 1)), Scope.anyOf("element:{element}")));
        relicRule(a, "of_retaliation", 3, Rarity.RARE, ARMOR, "", "of Retaliation",
                new MotifRule("struck", Map.of("chance", 0.25), List.of(EffectSpec.of("cast_relic", "power", 0.5)), Scope.anyOf("relic")));

        // Gear affixes: the piece itself.
        gear(a, "of_hindering", 6, Rarity.COMMON, WEAPON, "", "of Hindering",
                rule("hit", Map.of("chance", 0.15), EffectSpec.of("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 1)));
        gear(a, "of_cinders", 5, Rarity.COMMON, WEAPON, "", "of Cinders", rule("hit", Map.of("chance", 0.12), EffectSpec.of("ignite", "seconds", 3)));
        gear(a, "of_affliction", 4, Rarity.UNCOMMON, WEAPON, "", "of {Element} Affliction",
                rule("hit", Map.of("chance", 0.25), EffectSpec.of("add_stacks", "amount", 1)));
        gear(a, "of_feasting", 5, Rarity.UNCOMMON, WEAPON, "", "of Feasting", rule("kill", Map.of(), EffectSpec.of("heal", "share", 0.3, "target", "self")));
        gear(a, "of_shattering", 3, Rarity.RARE, WEAPON, "", "of Shattering",
                rule("crit", Map.of(), EffectSpec.of("area", "radius", 2.5, "effects", List.of(EffectSpec.of("damage", "share", 0.5)))));
        gear(a, "of_repulsion", 5, Rarity.COMMON, ARMOR, "", "of Repulsion", rule("struck", Map.of("chance", 0.2), EffectSpec.of("knockback", "strength", 1.5)));
        gear(a, "of_snaring", 4, Rarity.UNCOMMON, ARMOR, "", "of Snaring", rule("struck", Map.of("chance", 0.15), EffectSpec.of("root", "seconds", 2)));
        gear(a, "of_last_stand", 3, Rarity.RARE, ARMOR_TRINKET, "", "of Last Stand",
                rule("low_health", Map.of("cooldown", 60), EffectSpec.of("ward", "share", 1.0, "seconds", 8, "target", "self")));
        affix(a, "of_impact", ArtifactAffix.Kind.GEAR, 5, Rarity.UNCOMMON, ARMOR, EnumSet.of(ArtifactKind.BOOTS), "", "of Impact", lines(), List.of(),
                List.of(rule("landing", Map.of(), EffectSpec.of("area", "radius", 3, "effects",
                        List.of(EffectSpec.of("damage", "share", 0.5), EffectSpec.of("knockback", "strength", 1))))));
        // rf90: an awl's rune families (core.rune.Awl.of reads the "awl_" ids). Stat affixes, so each lends a line too.
        Set<ArtifactCategory> tool = EnumSet.of(ArtifactCategory.TOOL);
        affix(a, "awl_wright", ArtifactAffix.Kind.STAT, 8, Rarity.COMMON, tool, EnumSet.of(ArtifactKind.AWL), "Wright's", "",
                List.of(StatLine.of("intellect", 1, 2)), List.of(), List.of());
        affix(a, "awl_verdant", ArtifactAffix.Kind.STAT, 7, Rarity.COMMON, tool, EnumSet.of(ArtifactKind.AWL), "", "of the Green Hand",
                List.of(StatLine.of("spirit", 1, 2)), List.of(), List.of());
        affix(a, "awl_lapidary", ArtifactAffix.Kind.STAT, 6, Rarity.UNCOMMON, tool, EnumSet.of(ArtifactKind.AWL), "Lapidary's", "",
                List.of(StatLine.of("finesse", 1, 2)), List.of(), List.of());
        // Flesh awling: only a Sanguine awl cuts runes into living bodies (core.rune.BodyRunes).
        affix(a, "awl_sanguine", ArtifactAffix.Kind.STAT, 4, Rarity.RARE, tool, EnumSet.of(ArtifactKind.AWL), "Sanguine", "",
                List.of(StatLine.of("vitality", 1, 2)), List.of(), List.of());
        gear(a, "of_the_sprinter", 4, Rarity.COMMON, ARMOR, "", "of the Sprinter",
                rule("sprint_start", Map.of("cooldown", 10), EffectSpec.of("mob_effect", "effect", "minecraft:speed", "seconds", 4, "amplifier", 0, "target", "self")));
        gear(a, "of_vigor", 4, Rarity.UNCOMMON, TRINKET, "", "of Vigor", rule("interval", Map.of("seconds", 10), EffectSpec.of("heal", "share", 0.08, "target", "self")));
        gear(a, "of_the_aegis", 4, Rarity.UNCOMMON, TRINKET, "", "of the Aegis", rule("block", Map.of(), EffectSpec.of("ward", "share", 0.4, "seconds", 6, "target", "self")));
        gear(a, "of_momentum", 4, Rarity.UNCOMMON, TRINKET, "", "of Momentum", rule("boon_used", Map.of(), EffectSpec.of("restore", "resource", "stamina", "share", 0.2)));
        gear(a, "of_the_wind", 4, Rarity.UNCOMMON, EnumSet.of(ArtifactCategory.ARMOR, ArtifactCategory.TRINKET), "", "of the Wind",
                rule("dodge", Map.of(), EffectSpec.of("mob_effect", "effect", "minecraft:invisibility", "seconds", 2, "amplifier", 0, "target", "self")));
        // rf261: affixes that use the newer conditions and primitives, some naming the look of their flash ("cue", core.visual.ProcTheme).
        gear(a, "of_smiting", 4, Rarity.UNCOMMON, WEAPON, "", "of Smiting",
                rule("hit", Map.of("target", "undead"), EffectSpec.of("damage", "share", 0.5, "cue", "holy")));
        gear(a, "of_ambush", 4, Rarity.UNCOMMON, WEAPON, "", "of Ambush",
                rule("hit", Map.of("target", "behind"), EffectSpec.of("damage", "share", 0.6, "cue", "shadow")));
        gear(a, "of_provocation", 4, Rarity.UNCOMMON, ARMOR, "", "of Provocation",
                rule("struck", Map.of("chance", 0.3), EffectSpec.of("taunt", "seconds", 6, "cue", "wilds")));
        gear(a, "of_farsight", 3, Rarity.RARE, TRINKET, "", "of Farsight",
                rule("interval", Map.of("seconds", 20), EffectSpec.of("reveal", "what", "monsters", "radius", 24, "seconds", 8, "target", "self", "cue", "farsight")));
        gear(a, "of_the_phoenix", 2, Rarity.RARE, ARMOR_TRINKET, "", "of the Phoenix",
                rule("low_health", Map.of("cooldown", 300), EffectSpec.of("undying", "seconds", 6, "health", 0.3, "target", "self", "cue", "fire")));
        gear(a, "of_fury", 4, Rarity.UNCOMMON, WEAPON, "", "of Fury",
                rule("hit", Map.of(), EffectSpec.of("gain", "resource", "rage", "amount", 3, "target", "self")));
        gear(a, "of_midas", 2, Rarity.RARE, WEAPON, "", "of Midas",
                rule("kill", Map.of("chance", 0.1), EffectSpec.of("transmute", "radius", 2, "cue", "sun", "into", ordered(
                        "minecraft:rotten_flesh", "minecraft:gold_nugget", "minecraft:bone", "minecraft:gold_nugget",
                        "minecraft:iron_nugget", "minecraft:gold_nugget", "minecraft:iron_ingot", "minecraft:gold_ingot"))));
    }

    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    // --- sets -------------------------------------------------------------------------------

    private static void sets(Map<String, ArtifactSet> s) {
        set(s, "verdigris", "Verdigris",
                bonus(lines(StatLine.fixed("finesse", 3))),
                bonus(lines(StatLine.fixed("move_speed", 0.05)), mods(ProfileModifier.multiply("cooldown", 0.92, Scope.ALL))));
        set(s, "ironclad", "Ironclad",
                bonus(lines(StatLine.fixed("resolve", 3))),
                // rf261: and blasts barely move you (kept up, quietly, every second).
                new ArtifactSet.Bonus(lines(StatLine.fixed("resistance", 0.06), StatLine.fixed("armor", 2)), List.of(),
                        List.of(rule("interval", Map.of("seconds", 1), EffectSpec.of("resist", "damage", List.of("explosion"), "share", 0.5,
                                "seconds", 2, "target", "self", "held", true)))));
        set(s, "gilded", "Gilded",
                bonus(lines(StatLine.fixed("spirit", 4))),
                bonus(lines(StatLine.fixed("healing_power", 0.15)), mods(ProfileModifier.multiply("reserve", 0.85, Scope.ALL))));
        set(s, "adamant", "Adamant",
                bonus(lines(StatLine.fixed("vitality", 4))),
                // rf261: and once a minute, a killing blow leaves you standing.
                new ArtifactSet.Bonus(lines(StatLine.fixed("toughness", 0.15), StatLine.fixed("status_resist", 0.1)), List.of(),
                        List.of(rule("interval", Map.of("seconds", 60), EffectSpec.of("undying", "seconds", 60, "health", 0.25, "target", "self", "cue", "holy")))));
        set(s, "ashen", "Ashen",
                bonus(lines(StatLine.fixed("might", 5))),
                new ArtifactSet.Bonus(lines(StatLine.fixed("melee_damage", 0.12)), List.of(),
                        List.of(rule("struck", Map.of("chance", 0.3), EffectSpec.of("ignite", "seconds", 4)))));
        set(s, "resonant", "Resonant",
                bonus(lines(StatLine.fixed("intellect", 4))),
                bonus(lines(StatLine.fixed("element_power", 0.1)), mods(ProfileModifier.multiply("cooldown", 0.9, Scope.ALL))));
        set(s, "verdant", "Verdant",
                bonus(lines(StatLine.fixed("spirit", 3), StatLine.fixed("health_regen", 0.3))),
                new ArtifactSet.Bonus(List.of(), List.of(), List.of(rule("kill", Map.of(), EffectSpec.of("heal", "share", 0.2, "target", "self")))));
        set(s, "pale", "Pale",
                bonus(lines(StatLine.fixed("finesse", 4))),
                // rf261: and at night every blow cuts deeper.
                new ArtifactSet.Bonus(lines(StatLine.fixed("crit_chance", 0.05), StatLine.fixed("crit_damage", 0.15)), List.of(),
                        List.of(rule("hit", Map.of("world", "night"), EffectSpec.of("damage", "share", 0.4, "cue", "moon")))));
        set(s, "attuned", "{Element}forged",
                bonus(lines(StatLine.fixed("{element}_power", 0.1))),
                bonus(lines(StatLine.fixed("{element}_resistance", 0.2)),
                        mods(ProfileModifier.multiply("damage", 1.15, Scope.anyOf("element:{element}")),
                                ProfileModifier.multiply("stack_duration", 1.3, Scope.anyOf("element:{element}")))));
        set(s, "facsimile", "Facsimile's Mantle",
                bonus(lines(StatLine.fixed("vitality", 3), StatLine.fixed("might", 3))),
                new ArtifactSet.Bonus(List.of(), List.of(), List.of(rule("struck", Map.of("chance", 0.25),
                        EffectSpec.of("area", "radius", 3, "effects", List.of(EffectSpec.of("damage", "share", 0.6)))))));
        set(s, "mutant", "Mutant Hide",
                bonus(lines(StatLine.fixed("might", 4), StatLine.fixed("vitality", 4))),
                new ArtifactSet.Bonus(lines(StatLine.fixed("toughness", 0.2)), List.of(),
                        List.of(rule("kill", Map.of(), EffectSpec.of("heal", "share", 0.4, "target", "self")))));
        // The Annex's (step 7): two pieces hit harder, four leave lattice that bursts where you strike.
        set(s, "lattice", "Latticed",
                bonus(lines(StatLine.fixed("might", 5), StatLine.fixed("spirit", 5), StatLine.fixed("element_power", 0.05))),
                new ArtifactSet.Bonus(List.of(), List.of(), List.of(rule("hit", Map.of("chance", 0.25),
                        EffectSpec.of("area", "radius", 3, "effects", List.of(EffectSpec.of("damage", "share", 0.4)))))));
        set(s, "hive", "Hivebound",
                bonus(lines(StatLine.fixed("might", 4), StatLine.fixed("health_regen", 0.2))),
                new ArtifactSet.Bonus(List.of(), List.of(), List.of(rule("struck", Map.of("chance", 0.3),
                        EffectSpec.of("area", "radius", 4, "effects", List.of(EffectSpec.of("damage", "share", 0.5)))))));
        // rf292: the Backrooms' Department Heads' materials. rf321 (Jams: per-level perks): it counts levels, not pieces, and
        // each level's material carries its own perk while worn; four levels make you staff, all eight hold the keys.
        Map<String, ArtifactSet.Bonus> levels = new LinkedHashMap<>();
        // The Lobby: you stop noticing what's done to you.
        levels.put("ceiling_tile_scrap", new ArtifactSet.Bonus(lines(StatLine.fixed("status_resist", 0.08)), List.of(),
                List.of(rule("struck", ordered("chance", 0.2, "cooldown", 20), EffectSpec.of("cleanse", "target", "self")))));
        // The Parkade: high beams; in the dark you see the gap.
        levels.put("headlight_lens", new ArtifactSet.Bonus(lines(StatLine.fixed("crit_chance", 0.03)), List.of(),
                List.of(rule("hit", Map.of("light_below", 8), EffectSpec.of("damage", "share", 0.3)))));
        // The Boiler Rooms: near the end, the pressure blows off.
        levels.put("pressure_gauge", new ArtifactSet.Bonus(List.of(), List.of(),
                List.of(rule("low_health", Map.of("cooldown", 45), EffectSpec.of("area", "radius", 4, "effects",
                        List.of(EffectSpec.of("knockback", "strength", 1.5), EffectSpec.of("ignite", "seconds", 3)))))));
        // The Pool Rooms: a float when you're going under.
        levels.put("lane_rope_float", new ArtifactSet.Bonus(List.of(), List.of(),
                List.of(rule("low_health", Map.of("cooldown", 60), EffectSpec.of("ward", "share", 0.5, "seconds", 8, "target", "self")))));
        // The Mall: step aside and leave a mannequin where you stood.
        levels.put("mannequin_hand", new ArtifactSet.Bonus(List.of(), List.of(),
                List.of(rule("dodge", Map.of("cooldown", 20), EffectSpec.of("decoy", "seconds", 6, "radius", 8, "hits", 2, "target", "self")))));
        // The Hotel: late check-out; rest, and each kill tops you up.
        levels.put("hotel_room_key", new ArtifactSet.Bonus(lines(StatLine.fixed("health_regen", 0.25)), List.of(),
                List.of(rule("kill", Map.of(), EffectSpec.of("heal", "share", 0.15, "target", "self")))));
        // The School: never late.
        levels.put("locker_key", new ArtifactSet.Bonus(lines(StatLine.fixed("move_speed", 0.04), StatLine.fixed("stamina_regen", 0.1)),
                List.of(), List.of()));
        // The Library: read up, and it all comes back sooner.
        levels.put("library_card", new ArtifactSet.Bonus(List.of(), mods(ProfileModifier.multiply("cooldown", 0.94, Scope.ALL)), List.of()));
        // The Abyss: under water you keep your breath, and see a little way into the dark.
        levels.put("leviathan_baleen", new ArtifactSet.Bonus(List.of(), List.of(),
                List.of(rule("interval", ordered("seconds", 5, "self", "underwater"),
                        EffectSpec.of("mob_effect", "effect", "minecraft:water_breathing", "seconds", 7, "amplifier", 0, "target", "self"),
                        EffectSpec.of("mob_effect", "effect", "minecraft:night_vision", "seconds", 16, "amplifier", 0, "target", "self")))));
        Map<Integer, ArtifactSet.Bonus> staff = new LinkedHashMap<>();
        staff.put(4, bonus(lines(StatLine.fixed("vitality", 4), StatLine.fixed("resolve", 4))));
        staff.put(8, new ArtifactSet.Bonus(lines(StatLine.fixed("toughness", 0.15)), List.of(),
                List.of(rule("hit", Map.of("dimension", "relicforge:backrooms"), EffectSpec.of("damage", "share", 0.3)),
                        rule("interval", Map.of("seconds", 90), EffectSpec.of("undying", "seconds", 60, "health", 0.3, "target", "self")))));
        s.put("fixtures", new ArtifactSet("fixtures", "Fixtures", staff, true, levels));
    }

    // --- builders ---------------------------------------------------------------------------

    private static Map<String, Double> nums(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return m;
    }

    private static List<StatLine> lines(StatLine... l) {
        return List.of(l);
    }

    private static List<ProfileModifier> mods(ProfileModifier... m) {
        return List.of(m);
    }

    private static MotifRule rule(String when, Map<String, Object> conds, EffectSpec... actions) {
        return new MotifRule(when, conds, List.of(actions));
    }

    private static void base(Map<String, ArtifactBase> b, String id, ArtifactKind kind, Map<String, Double> numbers, List<StatLine> implicits,
                             String... words) {
        b.put(id, new ArtifactBase(id, kind, 5, Rarity.COMMON, numbers, implicits, List.of(words), Set.of()));
    }

    private static void armour(Map<String, ArtifactBase> b, String id, ArtifactKind kind, ArmorClass cls, Map<String, Double> numbers,
                               List<StatLine> implicits, String... words) {
        b.put(id, new ArtifactBase(id, kind, 5, Rarity.COMMON, numbers, implicits, List.of(words), Set.of(cls.tag())));
    }

    private static void material(Map<String, ArtifactMaterial> m, String id, int weight, Rarity min, Set<ArtifactCategory> cats,
                                 Set<String> sources, String elements, String set, String repair, int tint, Map<String, Double> numbers,
                                 List<StatLine> leanings, String... words) {
        m.put(id, new ArtifactMaterial(id, weight, min, numbers, leanings, cats, sources, elements.isEmpty() ? List.of() : List.of(elements),
                set, repair, tint, List.of(words)));
    }

    private static void affix(Map<String, ArtifactAffix> a, String id, ArtifactAffix.Kind kind, int weight, Rarity min, Set<ArtifactCategory> cats,
                              Set<ArtifactKind> kinds, String prefix, String suffix, List<StatLine> stats, List<ProfileModifier> mods,
                              List<MotifRule> rules) {
        a.put(id, new ArtifactAffix(id, kind, weight, min, cats, kinds, stats, mods, rules, prefix, suffix));
    }

    private static void stat(Map<String, ArtifactAffix> a, String id, int weight, Set<ArtifactCategory> cats, String prefix, String suffix,
                             StatLine... stats) {
        affix(a, id, ArtifactAffix.Kind.STAT, weight, Rarity.COMMON, cats, Set.of(), prefix, suffix, List.of(stats), List.of(), List.of());
    }

    private static void relicMod(Map<String, ArtifactAffix> a, String id, int weight, Rarity min, Set<ArtifactCategory> cats, String prefix,
                                 String suffix, ProfileModifier... mods) {
        affix(a, id, ArtifactAffix.Kind.RELIC, weight, min, cats, Set.of(), prefix, suffix, List.of(), List.of(mods), List.of());
    }

    private static void relicRule(Map<String, ArtifactAffix> a, String id, int weight, Rarity min, Set<ArtifactCategory> cats, String prefix,
                                  String suffix, MotifRule... rules) {
        affix(a, id, ArtifactAffix.Kind.RELIC, weight, min, cats, Set.of(), prefix, suffix, List.of(), List.of(), List.of(rules));
    }

    private static void gear(Map<String, ArtifactAffix> a, String id, int weight, Rarity min, Set<ArtifactCategory> cats, String prefix,
                             String suffix, MotifRule... rules) {
        affix(a, id, ArtifactAffix.Kind.GEAR, weight, min, cats, Set.of(), prefix, suffix, List.of(), List.of(), List.of(rules));
    }

    private static ArtifactSet.Bonus bonus(List<StatLine> stats) {
        return new ArtifactSet.Bonus(stats, List.of(), List.of());
    }

    private static ArtifactSet.Bonus bonus(List<StatLine> stats, List<ProfileModifier> mods) {
        return new ArtifactSet.Bonus(stats, mods, List.of());
    }

    private static void set(Map<String, ArtifactSet> s, String id, String name, ArtifactSet.Bonus two, ArtifactSet.Bonus four) {
        s.put(id, new ArtifactSet(id, name, Map.of(2, two, 4, four)));
    }
}
