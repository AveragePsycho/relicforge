package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.item.ConjuredBowItem;
import com.jams.relicforge.item.ConjuredDeviceItem;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.item.ConjuredThrowableItem;
import com.jams.relicforge.item.ConjuredWeaponItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicShardItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);

    /** One item type for every relic; what it does lives in its NBT genome. */
    public static final RegistryObject<RelicItem> RELIC = ITEMS.register("relic",
            () -> new RelicItem(new Item.Properties().stacksTo(1)));

    /** Emblems: several same-purpose relics, time-locked into one item that takes one Spatial Core slot. */
    public static final RegistryObject<com.jams.relicforge.item.EmblemItem> EMBLEM = ITEMS.register("emblem",
            () -> new com.jams.relicforge.item.EmblemItem(new Item.Properties().stacksTo(1)));
    /** An emblem's blank (Emblems step 3): cast in a Mould from molten metal, bound at a Concord. */
    public static final RegistryObject<com.jams.relicforge.item.EmblemBlankItem> EMBLEM_BLANK = ITEMS.register("emblem_blank",
            () -> new com.jams.relicforge.item.EmblemBlankItem(new Item.Properties().stacksTo(16)));

    /** Shards stack per rarity and creature affinity; ten of a rarity fuse into a relic. */
    public static final RegistryObject<RelicShardItem> RELIC_SHARD = ITEMS.register("relic_shard",
            () -> new RelicShardItem(new Item.Properties()));

    /**
     * Conjured forms, one item each so every form has its own look (the genome in NBT decides the
     * rest). Wielded forms hold one; throwables, traps and structures stack as charges.
     */
    public static final Map<String, RegistryObject<? extends ConjuredItem>> CONJURED = new LinkedHashMap<>();

    static {
        for (String f : List.of("blade", "greataxe", "hammer", "spear", "chakram", "shield", "gauntlet",
                "dagger", "greatsword", "katana", "rapier", "scythe", "mace", "halberd", "staff", "claws")) {
            CONJURED.put(f, ITEMS.register("conjured_" + f, () -> new ConjuredWeaponItem(conjured(1), f)));
        }
        CONJURED.put("bow", ITEMS.register("conjured_bow", () -> new ConjuredBowItem(conjured(1), "bow")));
        for (String f : List.of("javelin", "harpoon", "flask", "grenade")) {
            CONJURED.put(f, ITEMS.register("conjured_" + f, () -> new ConjuredThrowableItem(conjured(16), f)));
        }
        for (String f : List.of("glyph", "mine", "totem", "snare", "pillar", "barricade", "bridge", "dome")) {
            CONJURED.put(f, ITEMS.register("conjured_" + f, () -> new ConjuredDeviceItem(conjured(16), f)));
        }
    }

    private static Item.Properties conjured(int stack) {
        return new Item.Properties().stacksTo(stack).fireResistant().rarity(net.minecraft.world.item.Rarity.UNCOMMON);
    }

    /** The item for a form, or null for an unknown form. */
    @Nullable
    public static Item conjured(String form) {
        RegistryObject<? extends ConjuredItem> ro = CONJURED.get(form);
        // rf242: a form written as data is the item of the built-in form it's made like (core.conjure.FormSpec).
        if (ro == null) ro = CONJURED.get(com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), form));
        return ro == null ? null : ro.get();
    }

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> FACSIMILE_SPAWN_EGG = ITEMS.register("facsimile_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.FACSIMILE, 0xD9CDB4, 0x5A1E22, new Item.Properties()));

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> SUNKEN_FACSIMILE_SPAWN_EGG = ITEMS.register("sunken_facsimile_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.SUNKEN_FACSIMILE, 0x9DB0A6, 0x23434A, new Item.Properties()));

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> WINGED_FACSIMILE_SPAWN_EGG = ITEMS.register("winged_facsimile_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.WINGED_FACSIMILE, 0xD9CDB4, 0x7A5450, new Item.Properties()));

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> BLOOMED_SPAWN_EGG = ITEMS.register("bloomed_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.BLOOMED, 0xB4B898, 0x8A3A26, new Item.Properties()));

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> MIMIC_FACSIMILE_SPAWN_EGG = ITEMS.register("mimic_facsimile_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.MIMIC_FACSIMILE, 0x7F7F7F, 0x4AEDD9, new Item.Properties()));
    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> MUTANT_FACSIMILE_SPAWN_EGG = ITEMS.register("mutant_facsimile_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.MUTANT_FACSIMILE, 0x7A2A2A, 0x1A0A0C, new Item.Properties()));

    public static final RegistryObject<net.minecraftforge.common.ForgeSpawnEggItem> DEPARTMENT_HEAD_SPAWN_EGG = ITEMS.register("department_head_spawn_egg",
            () -> new net.minecraftforge.common.ForgeSpawnEggItem(ModEntities.DEPARTMENT_HEAD, 0xC9B458, 0x5A4E2A, new Item.Properties()));

    // Polish package 18: eggs for the mobs that need setting up (a strain, a genome, an owner); see item.SpawnEggSetups.
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BLIGHT_TENDER_SPAWN_EGG = setupEgg("blight_tender",
            ModEntities.BLIGHT_TENDER, 0x2A3430, 0x7FE0C0, com.jams.relicforge.item.SpawnEggSetups::tender);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BLIGHT_CONSTRUCT_SPAWN_EGG = setupEgg("blight_construct",
            ModEntities.BLIGHT_CONSTRUCT, 0x1E2A26, 0x4FB89A, com.jams.relicforge.item.SpawnEggSetups::construct);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BLIGHT_SENTRY_SPAWN_EGG = setupEgg("blight_sentry",
            ModEntities.BLIGHT_SENTRY, 0x3A4440, 0xD8F070, com.jams.relicforge.item.SpawnEggSetups::sentry);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BLIGHT_SOVEREIGN_SPAWN_EGG = setupEgg("blight_sovereign",
            ModEntities.BLIGHT_SOVEREIGN, 0x14201C, 0xC03A4A, com.jams.relicforge.item.SpawnEggSetups::sovereign);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BLIGHT_HEGEMON_SPAWN_EGG = setupEgg("blight_hegemon",
            ModEntities.BLIGHT_HEGEMON, 0x0E1416, 0x5FB0FF, com.jams.relicforge.item.SpawnEggSetups::hegemon);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> ANNEX_CONSTRUCT_SPAWN_EGG = setupEgg("annex_construct",
            ModEntities.ANNEX_CONSTRUCT, 0x8C8A84, 0x5FB0FF, com.jams.relicforge.item.SpawnEggSetups::annexConstruct);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> BARGAINER_SPAWN_EGG = setupEgg("bargainer",
            ModEntities.BARGAINER, 0x3B2E4A, 0x9FF2DD, com.jams.relicforge.item.SpawnEggSetups::bargainer);
    public static final RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> DOPPELGANGER_SPAWN_EGG = setupEgg("doppelganger",
            ModEntities.DOPPELGANGER, 0x6E6A78, 0xB07CFF, com.jams.relicforge.item.SpawnEggSetups::doppelganger);

    private static RegistryObject<com.jams.relicforge.item.SetupSpawnEggItem> setupEgg(String mob,
            java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.Mob>> type,
            int background, int highlight, com.jams.relicforge.item.SetupSpawnEggItem.Spawner spawner) {
        return ITEMS.register(mob + "_spawn_egg", () -> new com.jams.relicforge.item.SetupSpawnEggItem(type, background, highlight, new Item.Properties(), spawner));
    }

    /**
     * rf279 (Backrooms bosses): a Department Head's name badge, a scrap of the Lobby's ceiling, and the Lobby's Requisition.
     * rf292: each level's material is a BossMaterialItem, and a Fixtures artifact material (core DefaultArtifactPool.fixtures).
     */
    public static final RegistryObject<com.jams.relicforge.item.BossKeepsakeItem> NAME_BADGE = ITEMS.register("name_badge",
            () -> new com.jams.relicforge.item.BossKeepsakeItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<Item> CEILING_TILE_SCRAP = ITEMS.register("ceiling_tile_scrap",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    /** rf485 (build-aware difficulty, D7A): a Formal Complaint, filed with a Department Head for a harder fight and more pay. */
    public static final RegistryObject<Item> FORMAL_COMPLAINT = ITEMS.register("formal_complaint",
            () -> new com.jams.relicforge.item.ComplaintItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_LOBBY = ITEMS.register("requisition_lobby",
            () -> new com.jams.relicforge.item.RequisitionItem("lobby", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf282: the Lifeguard's material (a length of lane rope, its floats on it), and the Pool Rooms' Requisition. */
    public static final RegistryObject<Item> LANE_ROPE_FLOAT = ITEMS.register("lane_rope_float",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_POOL_ROOMS = ITEMS.register("requisition_pool_rooms",
            () -> new com.jams.relicforge.item.RequisitionItem("pool_rooms", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf282: the Parkade's: a headlight lens off the Attendant, and its Requisition. */
    public static final RegistryObject<Item> HEADLIGHT_LENS = ITEMS.register("headlight_lens",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_PARKADE = ITEMS.register("requisition_parkade",
            () -> new com.jams.relicforge.item.RequisitionItem("parkade", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf282: the Foreman's pressure gauge and the Boiler Rooms' Requisition. */
    public static final RegistryObject<Item> PRESSURE_GAUGE = ITEMS.register("pressure_gauge",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_BOILER_ROOMS = ITEMS.register("requisition_boiler_rooms",
            () -> new com.jams.relicforge.item.RequisitionItem("boiler_rooms", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf289: the Night Manager's brass room key and the Hotel's Requisition. */
    public static final RegistryObject<Item> HOTEL_ROOM_KEY = ITEMS.register("hotel_room_key",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_HOTEL = ITEMS.register("requisition_hotel",
            () -> new com.jams.relicforge.item.RequisitionItem("hotel", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf289: the Mall's: a mannequin's hand off one of the Floorwalker's puppets, and its Requisition. */
    public static final RegistryObject<Item> MANNEQUIN_HAND = ITEMS.register("mannequin_hand",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_MALL = ITEMS.register("requisition_mall",
            () -> new com.jams.relicforge.item.RequisitionItem("mall", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf291: the Library's: the Archivist's library card, and its Requisition. */
    public static final RegistryObject<Item> LIBRARY_CARD = ITEMS.register("library_card",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    /** rf418: a torn page of the Archivist's journal, from an Under-Archivist in the finale's prelude. */
    public static final RegistryObject<Item> ARCHIVIST_PAGE = ITEMS.register("archivist_page",
            () -> new com.jams.relicforge.archivist.ArchivistPageItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_LIBRARY = ITEMS.register("requisition_library",
            () -> new com.jams.relicforge.item.RequisitionItem("library", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** rf291: the Principal's locker key and the School's Requisition. */
    public static final RegistryObject<Item> LOCKER_KEY = ITEMS.register("locker_key",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_SCHOOL = ITEMS.register("requisition_school",
            () -> new com.jams.relicforge.item.RequisitionItem("school", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));

    /** Plan 3: the Head of Security's keycard (its material; swiped in the Security hall it wakes the Head early). */
    public static final RegistryObject<Item> SECURITY_KEYCARD = ITEMS.register("security_keycard",
            () -> new com.jams.relicforge.secret.SecurityKeycardItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));

    /** Abyss step 6: the Leviathan's baleen, the Abyss's Requisition, and its jaw (its trophy). */
    public static final RegistryObject<Item> LEVIATHAN_BALEEN = ITEMS.register("leviathan_baleen",
            () -> new com.jams.relicforge.item.BossMaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<com.jams.relicforge.item.RequisitionItem> REQUISITION_ABYSS = ITEMS.register("requisition_abyss",
            () -> new com.jams.relicforge.item.RequisitionItem("abyss", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final RegistryObject<Item> LEVIATHAN_JAW = ITEMS.register("leviathan_jaw",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));

    /** What's left of a Facsimile: the stuff of an effigy. */
    public static final RegistryObject<Item> FACSIMILE_REMAINS = ITEMS.register("facsimile_remains",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));

    /** Summons a Mutant Facsimile, set down in the dark. */
    public static final RegistryObject<com.jams.relicforge.item.MutantEffigyItem> MUTANT_EFFIGY = ITEMS.register("mutant_effigy",
            () -> new com.jams.relicforge.item.MutantEffigyItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));

    /** Takes back every attribute point to spend again. */
    public static final RegistryObject<com.jams.relicforge.item.AssimilationTonicItem> ASSIMILATION_TONIC = ITEMS.register("assimilation_tonic",
            () -> new com.jams.relicforge.item.AssimilationTonicItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));

    /**
     * Artifacts (depth pass, step 3): one item per kind, the genome in NBT says the rest. Armour is
     * vanilla-shaped and tinted per piece; weapons and tools take their numbers from the genome.
     */
    public static final Map<com.jams.relicforge.core.artifact.ArtifactKind, RegistryObject<Item>> ARTIFACTS =
            new java.util.EnumMap<>(com.jams.relicforge.core.artifact.ArtifactKind.class);

    static {
        for (com.jams.relicforge.core.artifact.ArtifactKind k : com.jams.relicforge.core.artifact.ArtifactKind.values()) {
            ARTIFACTS.put(k, ITEMS.register("artifact_" + k.id(), () -> artifactItem(k)));
        }
    }

    private static Item artifactItem(com.jams.relicforge.core.artifact.ArtifactKind k) {
        Item.Properties wears = new Item.Properties().durability(500);
        return switch (k) {
            case HELMET -> new com.jams.relicforge.artifact.ArtifactArmorItem(k, net.minecraft.world.item.ArmorItem.Type.HELMET, wears);
            case CHESTPLATE -> new com.jams.relicforge.artifact.ArtifactArmorItem(k, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE, wears);
            case LEGGINGS -> new com.jams.relicforge.artifact.ArtifactArmorItem(k, net.minecraft.world.item.ArmorItem.Type.LEGGINGS, wears);
            case BOOTS -> new com.jams.relicforge.artifact.ArtifactArmorItem(k, net.minecraft.world.item.ArmorItem.Type.BOOTS, wears);
            case BLADE, HAMMER, SPEAR, DAGGER, GREATSWORD, KATANA, RAPIER, SCYTHE, MACE, POLEARM, STAFF, CLAWS ->
                    new com.jams.relicforge.artifact.ArtifactMeleeItem(k, wears);
            case BATTLEAXE, HATCHET -> new com.jams.relicforge.artifact.ArtifactAxeItem(k, wears);
            case PICKAXE -> new com.jams.relicforge.artifact.ArtifactPickaxeItem(k, wears);
            case SHOVEL -> new com.jams.relicforge.artifact.ArtifactShovelItem(k, wears);
            case HOE -> new com.jams.relicforge.artifact.ArtifactHoeItem(k, wears);
            case AWL -> new com.jams.relicforge.artifact.ArtifactAwlItem(k, wears);
            case BOW -> new com.jams.relicforge.artifact.ArtifactBowItem(wears);
            case RING, AMULET, CHARM -> new com.jams.relicforge.artifact.ArtifactTrinketItem(k, new Item.Properties().stacksTo(1));
            case KEY, LANTERN, COMPASS, REBREATHER -> new com.jams.relicforge.artifact.ArtifactUtilityItem(k, wears); // rf322, Abyss step 3
            case LOCKWORK, BELLOWS -> new com.jams.relicforge.artifact.ArtifactFrameItem(k, wears); // Assemblies steps 4-5
        };
    }

    public static Item artifact(com.jams.relicforge.core.artifact.ArtifactKind kind) {
        return ARTIFACTS.get(kind).get();
    }

    /** What Facsimiles and the Mutant leave behind besides remains: the stuff of artifacts. */
    public static final RegistryObject<Item> FACSIMILE_PLATE = ITEMS.register("facsimile_plate", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_SINEW = ITEMS.register("facsimile_sinew", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_TOOTH = ITEMS.register("facsimile_tooth", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_EYE = ITEMS.register("facsimile_eye", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    /** rf49: what the newer growths leave behind (each growth has its own loot table, facsimile_parts/<part>). */
    public static final RegistryObject<Item> FACSIMILE_MEMBRANE = ITEMS.register("facsimile_membrane", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_GILL = ITEMS.register("facsimile_gill", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_FIN = ITEMS.register("facsimile_fin", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_RIB = ITEMS.register("facsimile_rib", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_BILE = ITEMS.register("facsimile_bile", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_CORD = ITEMS.register("facsimile_cord", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    // rf54: the sea's (a Sunken Facsimile's fangs, scales, tail, lure and whiskers; a megalodon's jaw).
    public static final RegistryObject<Item> FACSIMILE_FANG = ITEMS.register("facsimile_fang", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_SCALE = ITEMS.register("facsimile_scale", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_FLUKE = ITEMS.register("facsimile_fluke", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_LURE = ITEMS.register("facsimile_lure", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> FACSIMILE_BARBEL = ITEMS.register("facsimile_barbel", () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties()));
    public static final RegistryObject<Item> MEGALODON_JAW = ITEMS.register("megalodon_jaw",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final RegistryObject<Item> MUTANT_CARAPACE = ITEMS.register("mutant_carapace",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<Item> MUTANT_HEART = ITEMS.register("mutant_heart",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));

    /** Alchemy (rf108): a flask of a brew, drunk, thrown or wiped on a weapon by its form. */
    public static final RegistryObject<com.jams.relicforge.item.FlaskItem> FLASK = ITEMS.register("flask",
            () -> new com.jams.relicforge.item.FlaskItem(new Item.Properties().stacksTo(16)));

    public static final RegistryObject<BlockItem> RELIC_FORGE = ITEMS.register("relic_forge",
            () -> new BlockItem(ModBlocks.RELIC_FORGE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BELLOWS_FURNACE = ITEMS.register("bellows_furnace",
            () -> new BlockItem(ModBlocks.BELLOWS_FURNACE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FORGE_ANVIL = ITEMS.register("forge_anvil",
            () -> new BlockItem(ModBlocks.FORGE_ANVIL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> RESONANCE_ALTAR = ITEMS.register("resonance_altar",
            () -> new BlockItem(ModBlocks.RESONANCE_ALTAR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> QUENCH_TROUGH = ITEMS.register("quench_trough",
            () -> new BlockItem(ModBlocks.QUENCH_TROUGH.get(), new Item.Properties()));
    /** Vault dungeons step 2: the House's Conservator, Font and conduit, for building dungeon rooms (operator tab only). */
    public static final RegistryObject<BlockItem> HOUSE_CONSERVATOR = ITEMS.register("house_conservator",
            () -> new BlockItem(ModBlocks.HOUSE_CONSERVATOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HOUSE_FONT = ITEMS.register("house_font",
            () -> new BlockItem(ModBlocks.HOUSE_FONT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HOUSE_CONDUIT = ITEMS.register("house_conduit",
            () -> new BlockItem(ModBlocks.HOUSE_CONDUIT.get(), new Item.Properties()));
    /** Vault dungeons step 4: a wing's gate (operator tab) and the keys found in it (one growth only). */
    public static final RegistryObject<BlockItem> STACKS_GATE = ITEMS.register("stacks_gate",
            () -> new BlockItem(ModBlocks.STACKS_GATE.get(), new Item.Properties()));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.StacksKeyItem> STACKS_KEY = ITEMS.register("stacks_key",
            () -> new com.jams.relicforge.withheld.stacks.StacksKeyItem(new Item.Properties().stacksTo(1)));
    /** Vault dungeons step 5: the Fly Loft's puzzle pieces (operator tab). */
    public static final RegistryObject<BlockItem> SANDBAG = ITEMS.register("sandbag", () -> new BlockItem(ModBlocks.SANDBAG.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PIN_RAIL = ITEMS.register("pin_rail", () -> new BlockItem(ModBlocks.PIN_RAIL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> ARBOR = ITEMS.register("arbor", () -> new BlockItem(ModBlocks.ARBOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FLY_DOOR = ITEMS.register("fly_door", () -> new BlockItem(ModBlocks.FLY_DOOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FLY_DECK = ITEMS.register("fly_deck", () -> new BlockItem(ModBlocks.FLY_DECK.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HAND_LINE = ITEMS.register("hand_line", () -> new BlockItem(ModBlocks.HAND_LINE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> SHEETING = ITEMS.register("sheeting", () -> new BlockItem(ModBlocks.SHEETING.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PIPE_GRATE = ITEMS.register("pipe_grate", () -> new BlockItem(ModBlocks.PIPE_GRATE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> WOVEN_SCREEN = ITEMS.register("woven_screen", () -> new BlockItem(ModBlocks.WOVEN_SCREEN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FILING_SHUTTER = ITEMS.register("filing_shutter", () -> new BlockItem(ModBlocks.FILING_SHUTTER.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> SIGNOFF_SHEET = ITEMS.register("signoff_sheet", () -> new BlockItem(ModBlocks.SIGNOFF_SHEET.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> VALVE = ITEMS.register("valve", () -> new BlockItem(ModBlocks.VALVE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> STRAND_PEG = ITEMS.register("strand_peg", () -> new BlockItem(ModBlocks.STRAND_PEG.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BALLAST_COCK = ITEMS.register("ballast_cock", () -> new BlockItem(ModBlocks.BALLAST_COCK.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CONVEYOR = ITEMS.register("conveyor", () -> new BlockItem(ModBlocks.CONVEYOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PRESS = ITEMS.register("press", () -> new BlockItem(ModBlocks.PRESS.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PRESS_HEAD = ITEMS.register("press_head", () -> new BlockItem(ModBlocks.PRESS_HEAD.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HOUSE_LAMP = ITEMS.register("wing_lamp", () -> new BlockItem(ModBlocks.HOUSE_LAMP.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HOUSE_TILE = ITEMS.register("house_tile", () -> new BlockItem(ModBlocks.HOUSE_TILE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FALSE_TILE = ITEMS.register("false_tile", () -> new BlockItem(ModBlocks.FALSE_TILE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> DART_SLOT = ITEMS.register("dart_slot", () -> new BlockItem(ModBlocks.DART_SLOT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> MUSTER_PLATE = ITEMS.register("muster_plate", () -> new BlockItem(ModBlocks.MUSTER_PLATE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> STAFF_KETTLE = ITEMS.register("staff_kettle", () -> new BlockItem(ModBlocks.STAFF_KETTLE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> DUST_SHEET = ITEMS.register("dust_sheet", () -> new BlockItem(ModBlocks.DUST_SHEET.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CELL_PLATE = ITEMS.register("cell_plate", () -> new BlockItem(ModBlocks.CELL_PLATE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> DRAWER = ITEMS.register("drawer", () -> new BlockItem(ModBlocks.DRAWER.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> DRAWER_HANDLE = ITEMS.register("drawer_handle", () -> new BlockItem(ModBlocks.DRAWER_HANDLE.get(), new Item.Properties()));
    // rf750 (forging rework): the multiblock stations' parts, and the mold.
    public static final RegistryObject<BlockItem> SOUL_FONT = ITEMS.register("soul_font", () -> new BlockItem(ModBlocks.SOUL_FONT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> GRINDSTONE_MILL = ITEMS.register("grindstone_mill", () -> new BlockItem(ModBlocks.GRINDSTONE_MILL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> ARMOURERS_STAND = ITEMS.register("armourers_stand", () -> new BlockItem(ModBlocks.ARMOURERS_STAND.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BALANCE_BEAM = ITEMS.register("balance_beam", () -> new BlockItem(ModBlocks.BALANCE_BEAM.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> JEWELLERS_BENCH = ITEMS.register("jewellers_bench", () -> new BlockItem(ModBlocks.JEWELLERS_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> INLAY_BENCH = ITEMS.register("inlay_bench", () -> new BlockItem(ModBlocks.INLAY_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> WIRE_BENCH = ITEMS.register("wire_bench", () -> new BlockItem(ModBlocks.WIRE_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FORGE_SHELF = ITEMS.register("forge_shelf", () -> new BlockItem(ModBlocks.SHELF.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CASTING_TABLE = ITEMS.register("casting_table", () -> new BlockItem(ModBlocks.CASTING_TABLE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PATTERN_BENCH = ITEMS.register("pattern_bench", () -> new BlockItem(ModBlocks.PATTERN_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FORGE_CHIMNEY = ITEMS.register("forge_chimney", () -> new BlockItem(ModBlocks.CHIMNEY.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> HAMMER_RACK = ITEMS.register("hammer_rack", () -> new BlockItem(ModBlocks.HAMMER_RACK.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> STATION_BRACE = ITEMS.register("station_brace", () -> new BlockItem(ModBlocks.STATION_BRACE.get(), new Item.Properties()));
    /** Expandable stations: the station body blocks. */
    public static final RegistryObject<BlockItem> ANVIL_BED = ITEMS.register("anvil_bed", () -> new BlockItem(ModBlocks.ANVIL_BED.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> AXLE_FRAME = ITEMS.register("axle_frame", () -> new BlockItem(ModBlocks.AXLE_FRAME.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> PLANISHING_FLOOR = ITEMS.register("planishing_floor", () -> new BlockItem(ModBlocks.PLANISHING_FLOOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BEAM_SPAN = ITEMS.register("beam_span", () -> new BlockItem(ModBlocks.BEAM_SPAN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> LATHE_BED = ITEMS.register("lathe_bed", () -> new BlockItem(ModBlocks.LATHE_BED.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FRAME_RAIL = ITEMS.register("frame_rail", () -> new BlockItem(ModBlocks.FRAME_RAIL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BENCH_SECTION = ITEMS.register("bench_section", () -> new BlockItem(ModBlocks.BENCH_SECTION.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> LAPIDARY_BOARD = ITEMS.register("lapidary_board", () -> new BlockItem(ModBlocks.LAPIDARY_BOARD.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> DRAW_RUN = ITEMS.register("draw_run", () -> new BlockItem(ModBlocks.DRAW_RUN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> INLAY_DESK = ITEMS.register("inlay_desk", () -> new BlockItem(ModBlocks.INLAY_DESK.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CIRCLE_FLOOR = ITEMS.register("circle_floor", () -> new BlockItem(ModBlocks.CIRCLE_FLOOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FONT_RIM = ITEMS.register("font_rim", () -> new BlockItem(ModBlocks.FONT_RIM.get(), new Item.Properties()));
    /** Expandable stations: the station body blocks. */
    public static final RegistryObject<BlockItem> POUR_CHANNEL = ITEMS.register("pour_channel", () -> new BlockItem(ModBlocks.POUR_CHANNEL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> KILN_DRAIN = ITEMS.register("kiln_drain", () -> new BlockItem(ModBlocks.KILN_DRAIN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> KILN_TANK = ITEMS.register("kiln_tank", () -> new BlockItem(ModBlocks.KILN_TANK.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> KILN_DUCT = ITEMS.register("kiln_duct", () -> new BlockItem(ModBlocks.KILN_DUCT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CASTING_BASIN = ITEMS.register("casting_basin", () -> new BlockItem(ModBlocks.CASTING_BASIN.get(), new Item.Properties()));
    /** rf775: shows where a station's parts could go. */
    public static final RegistryObject<com.jams.relicforge.item.SmithsSquareItem> SMITHS_SQUARE = ITEMS.register("smiths_square",
            () -> new com.jams.relicforge.item.SmithsSquareItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<com.jams.relicforge.item.IngotMoldItem> INGOT_MOLD = ITEMS.register("ingot_mold",
            () -> new com.jams.relicforge.item.IngotMoldItem(new Item.Properties().stacksTo(16)));
    public static final RegistryObject<BlockItem> FAUCET = ITEMS.register("faucet", () -> new BlockItem(ModBlocks.FAUCET.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> OUTPUT_SPOUT = ITEMS.register("output_spout", () -> new BlockItem(ModBlocks.OUTPUT_SPOUT.get(), new Item.Properties()));
    /** Assemblies step 2: a component (item.ComponentItem), a component mold, and cast shot. */
    public static final RegistryObject<com.jams.relicforge.item.ComponentItem> COMPONENT = ITEMS.register("component",
            () -> new com.jams.relicforge.item.ComponentItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<com.jams.relicforge.item.PartMoldItem> PART_MOLD = ITEMS.register("part_mold",
            () -> new com.jams.relicforge.item.PartMoldItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<com.jams.relicforge.item.CastShotItem> CAST_SHOT = ITEMS.register("cast_shot",
            () -> new com.jams.relicforge.item.CastShotItem(new Item.Properties().stacksTo(64)));
    /** rf753 (forging rework step 3): a fitting (item.FittingItem), and the fitting stations. */
    public static final RegistryObject<com.jams.relicforge.item.FittingItem> FITTING = ITEMS.register("fitting",
            () -> new com.jams.relicforge.item.FittingItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<BlockItem> LATHE = ITEMS.register("lathe", () -> new BlockItem(ModBlocks.LATHE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> STITCHING_FRAME = ITEMS.register("stitching_frame", () -> new BlockItem(ModBlocks.STITCHING_FRAME.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> FITTERS_BENCH = ITEMS.register("fitters_bench", () -> new BlockItem(ModBlocks.FITTERS_BENCH.get(), new Item.Properties()));
    public static final RegistryObject<com.jams.relicforge.item.MoldItem> MOLD = ITEMS.register("mold",
            () -> new com.jams.relicforge.item.MoldItem(new Item.Properties().stacksTo(1)));
    /** Relic forging rework: a relic's matrix (item.MatrixItem), and a matrix pattern found in the wild. */
    public static final RegistryObject<com.jams.relicforge.item.MatrixItem> MATRIX = ITEMS.register("matrix",
            () -> new com.jams.relicforge.item.MatrixItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> MATRIX_PATTERN = ITEMS.register("matrix_pattern",
            () -> new com.jams.relicforge.item.MatrixPatternItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    // The alchemy lab (rf113).
    public static final RegistryObject<BlockItem> ATHANOR = ITEMS.register("athanor", () -> new BlockItem(ModBlocks.ATHANOR.get(), new Item.Properties()));
    /** Hive ichor: what blighted creatures bleed; an alchemy reagent and an artifact material. */
    public static final RegistryObject<Item> BLIGHT_ICHOR = ITEMS.register("blight_ichor",
            () -> new com.jams.relicforge.item.MaterialItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<BlockItem> BLIGHT_HEART = ITEMS.register("blight_heart", () -> new BlockItem(ModBlocks.BLIGHT_HEART.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_CHITIN = ITEMS.register("blight_chitin", () -> new BlockItem(ModBlocks.BLIGHT_CHITIN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_COMB = ITEMS.register("blight_comb", () -> new BlockItem(ModBlocks.BLIGHT_COMB.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_RESIN = ITEMS.register("blight_resin", () -> new BlockItem(ModBlocks.BLIGHT_RESIN.get(), new Item.Properties()));
    // The Works' block set (rf205).
    public static final RegistryObject<BlockItem> BLIGHT_PLATING = ITEMS.register("blight_plating", () -> new BlockItem(ModBlocks.BLIGHT_PLATING.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_CHITIN_STAIRS = ITEMS.register("blight_chitin_stairs", () -> new BlockItem(ModBlocks.BLIGHT_CHITIN_STAIRS.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_CHITIN_SLAB = ITEMS.register("blight_chitin_slab", () -> new BlockItem(ModBlocks.BLIGHT_CHITIN_SLAB.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_CHITIN_WALL = ITEMS.register("blight_chitin_wall", () -> new BlockItem(ModBlocks.BLIGHT_CHITIN_WALL.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_PILLAR = ITEMS.register("blight_pillar", () -> new BlockItem(ModBlocks.BLIGHT_PILLAR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_TRUSS = ITEMS.register("blight_truss", () -> new BlockItem(ModBlocks.BLIGHT_TRUSS.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_STRUT = ITEMS.register("blight_strut", () -> new BlockItem(ModBlocks.BLIGHT_STRUT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_GANTRY = ITEMS.register("blight_gantry", () -> new BlockItem(ModBlocks.BLIGHT_GANTRY.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_PIPE = ITEMS.register("blight_pipe", () -> new BlockItem(ModBlocks.BLIGHT_PIPE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_MEMBRANE = ITEMS.register("blight_membrane", () -> new BlockItem(ModBlocks.BLIGHT_MEMBRANE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_GLYPH = ITEMS.register("blight_glyph", () -> new BlockItem(ModBlocks.BLIGHT_GLYPH.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_GRILLE = ITEMS.register("blight_grille", () -> new BlockItem(ModBlocks.BLIGHT_GRILLE.get(), new Item.Properties()));
    public static final RegistryObject<Item> HEGEMON_KERNEL = ITEMS.register("hegemon_kernel",
            () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                                            java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
                    tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.hegemon_kernel.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
                }

                @Override
                public boolean isFoil(net.minecraft.world.item.ItemStack stack) {
                    return true;
                }
            });
    /**
     * Transcendent step 2: a splinter of an empty Throne in the Underbelly, left for everyone in the Crucible when the
     * Hegemon under it is unmade. A Witness Spire of the Annex stands on one, and takes another as its Tithe.
     */
    public static final RegistryObject<Item> THRONE_SLIVER = ITEMS.register("throne_sliver",
            () -> new Item(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                                            java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
                    tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.throne_sliver.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            });
    /** A Heart Seed (tone-down T3A): dropped by a broken Heart; planted, a Hive roots there after a night. */
    public static final RegistryObject<Item> HEART_SEED = ITEMS.register("heart_seed",
            () -> new com.jams.relicforge.item.HeartSeedItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
    /** Gore: a boss's part trophy, from its part trophy table when a part first breaks (gore.BossParts). */
    public static final RegistryObject<Item> BOSS_TROPHY = ITEMS.register("boss_trophy",
            () -> new com.jams.relicforge.item.BossTrophyItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
    /** A Kernel shard (rf263): broken off a Hegemon's core or plate; fires its hall's lenses, or seals a cut conduit. */
    public static final RegistryObject<Item> HEGEMON_KERNEL_SHARD = ITEMS.register("hegemon_kernel_shard",
            () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE).fireResistant()) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                                            java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
                    tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.hegemon_kernel_shard.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            });
    /** Mid-game D1: a Sovereign's Regalia, one per Aspect (core.blight.Regalia), a tier 5 forging material. */
    public static final Map<com.jams.relicforge.core.blight.Aspect, RegistryObject<Item>> REGALIA =
            new java.util.EnumMap<>(com.jams.relicforge.core.blight.Aspect.class);

    static {
        for (com.jams.relicforge.core.blight.Aspect a : com.jams.relicforge.core.blight.Aspect.values()) {
            REGALIA.put(a, ITEMS.register(com.jams.relicforge.core.blight.Regalia.id(a),
                    () -> new com.jams.relicforge.item.RegaliaItem(a, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant())));
        }
    }

    /** Mid-game E1: a torn page about the Blight's coming (blight.TornPages), read into the Smith's Guide. */
    public static final RegistryObject<com.jams.relicforge.item.TornPageItem> TORN_PAGE = ITEMS.register("torn_page",
            () -> new com.jams.relicforge.item.TornPageItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    /** The Withheld Index: a Vault cabinet's card, pressed to a Forge Anvil (withheld.IndexCardItem). */
    public static final RegistryObject<com.jams.relicforge.withheld.IndexCardItem> INDEX_CARD = ITEMS.register("index_card",
            () -> new com.jams.relicforge.withheld.IndexCardItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));
    /** Backrooms audit D: a staff memo found searching a floor's fixtures, read into the Smith's Guide's Staff Memos. */
    public static final RegistryObject<com.jams.relicforge.item.StaffMemoItem> STAFF_MEMO = ITEMS.register("staff_memo",
            () -> new com.jams.relicforge.item.StaffMemoItem(new Item.Properties().stacksTo(1)));
    /** Backrooms audit D: each floor's provision (core.backrooms.Scavenging), by item id, Lobby first. */
    public static final java.util.Map<String, RegistryObject<com.jams.relicforge.item.ProvisionItem>> PROVISIONS = provisions();

    private static java.util.Map<String, RegistryObject<com.jams.relicforge.item.ProvisionItem>> provisions() {
        java.util.Map<String, RegistryObject<com.jams.relicforge.item.ProvisionItem>> out = new java.util.LinkedHashMap<>();
        for (var pr : com.jams.relicforge.core.backrooms.Scavenging.provisions()) {
            out.put(pr.item(), ITEMS.register(pr.item(), () -> new com.jams.relicforge.item.ProvisionItem(pr, new Item.Properties().stacksTo(16))));
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** Zombie outbreak thread D: the Ground Zero city goods (city.goods.CityGoods), by id, food then medicine then salvage. */
    public static final java.util.Map<String, RegistryObject<Item>> CITY_GOODS = com.jams.relicforge.city.goods.CityGoods.register(ITEMS);
    /** Sneaking past the Bloom (N7): thrown to make a noise where they land. A bottle shatters, a brick is kept. */
    public static final RegistryObject<Item> EMPTY_BOTTLE = ITEMS.register("empty_bottle",
            () -> new com.jams.relicforge.horde.NoisemakerItem(new Item.Properties().stacksTo(16), 24, 0.6f, true));
    public static final RegistryObject<Item> LOOSE_BRICK = ITEMS.register("loose_brick",
            () -> new com.jams.relicforge.horde.NoisemakerItem(new Item.Properties().stacksTo(16), 16, 0.45f, false));
    public static final RegistryObject<BlockItem> BARRICADE_BOARDS = ITEMS.register("barricade_boards",
            () -> new BlockItem(ModBlocks.BARRICADE_BOARDS.get(), new Item.Properties()));

    /**
     * Sundries (design v2.1, S1-S16 all A): one item per chassis, the relic it fires in its NBT (sundry.SundryNbt). Named
     * sundry_figurine, sundry_packet and so on.
     */
    public static final java.util.Map<com.jams.relicforge.core.sundry.Chassis, RegistryObject<com.jams.relicforge.sundry.SundryItem>> SUNDRIES = sundries();

    private static java.util.Map<com.jams.relicforge.core.sundry.Chassis, RegistryObject<com.jams.relicforge.sundry.SundryItem>> sundries() {
        java.util.Map<com.jams.relicforge.core.sundry.Chassis, RegistryObject<com.jams.relicforge.sundry.SundryItem>> out =
                new java.util.EnumMap<>(com.jams.relicforge.core.sundry.Chassis.class);
        for (var c : com.jams.relicforge.core.sundry.Chassis.values()) {
            out.put(c, ITEMS.register("sundry_" + c.id(), () -> new com.jams.relicforge.sundry.SundryItem(c, new Item.Properties().stacksTo(1))));
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** The Mainspring (S15 A, S16 A): a rare boss drop, its rank rolled; at the Hearth it makes one sundry that lasts. */
    public static final RegistryObject<com.jams.relicforge.sundry.MainspringItem> MAINSPRING = ITEMS.register("mainspring",
            () -> new com.jams.relicforge.sundry.MainspringItem(new Item.Properties().stacksTo(1).fireResistant()));

    /** A sigil stone (rf270, sigil.SigilStoneItem): set into an artifact at an anvil, single use. */
    public static final RegistryObject<com.jams.relicforge.sigil.SigilStoneItem> SIGIL_STONE = ITEMS.register("sigil_stone",
            () -> new com.jams.relicforge.sigil.SigilStoneItem(new Item.Properties().stacksTo(1).fireResistant()));
    public static final RegistryObject<BlockItem> HEGEMON_MODEL = ITEMS.register("blight_model", () -> new BlockItem(ModBlocks.BLIGHT_MODEL.get(), new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)) {
                // Polish package 17: drawn with its Hegemon on the plinth (client/BlightModelItemRenderer).
                @Override
                public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
                    consumer.accept(com.jams.relicforge.client.BlightModelItemRenderer.EXTENSIONS);
                }
            });
    // The Annex (part 5).
    public static final RegistryObject<BlockItem> BREACH_GATE = ITEMS.register("breach_gate", () -> new BlockItem(ModBlocks.BREACH_GATE.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final RegistryObject<Item> BREACH_KEY = ITEMS.register("breach_key",
            () -> new com.jams.relicforge.blight.annex.BreachKeyItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
    public static final RegistryObject<BlockItem> WARD_LANTERN = ITEMS.register("ward_lantern",
            () -> new BlockItem(ModBlocks.WARD_LANTERN.get(), new Item.Properties().stacksTo(4).rarity(net.minecraft.world.item.Rarity.RARE)) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                                            java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
                    tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.ward_lantern.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            });
    /** Sub-space Pocket upgrades (pocket.PocketSeamItem): Tempered (2,500 items), then Resonant (5,000). */
    public static final RegistryObject<Item> POCKET_SEAM = ITEMS.register("pocket_seam",
            () -> new com.jams.relicforge.pocket.PocketSeamItem(1, new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<Item> RESONANT_POCKET_SEAM = ITEMS.register("resonant_pocket_seam",
            () -> new com.jams.relicforge.pocket.PocketSeamItem(2, new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE).fireResistant()));
    /** A Lattice Ingot (the Annex, step 7): the Annex's own artifact material, tier 6, found nowhere else. */
    public static final RegistryObject<Item> LATTICE_INGOT = ITEMS.register("lattice_ingot",
            () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                                            java.util.List<net.minecraft.network.chat.Component> tip, net.minecraft.world.item.TooltipFlag flag) {
                    tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.lattice_ingot.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
                }

                @Override
                public boolean isFoil(net.minecraft.world.item.ItemStack stack) {
                    return true;
                }
            });
    public static final RegistryObject<Item> KEY_IMPRINT = ITEMS.register("key_imprint",
            () -> new com.jams.relicforge.blight.annex.KeyImprintItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final RegistryObject<Item> RECALL_FLARE = ITEMS.register("recall_flare",
            () -> new com.jams.relicforge.blight.annex.RecallFlareItem(new Item.Properties().stacksTo(4).rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final RegistryObject<BlockItem> LEDGER_BOARD = ITEMS.register("ledger_board", () -> new BlockItem(ModBlocks.LEDGER_BOARD.get(), new Item.Properties()));
    /** Research (rf398): the satchel the Ledger pays research in, and the slip filed at a board for Renown. */
    public static final RegistryObject<Item> RESEARCH_SATCHEL = ITEMS.register("research_satchel",
            () -> new com.jams.relicforge.research.ResearchSatchelItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    public static final RegistryObject<Item> RESEARCH_SLIP = ITEMS.register("research_slip",
            () -> new com.jams.relicforge.research.ResearchSlipItem(new Item.Properties().stacksTo(64)));
    /** New Leaf step 6: Inkstones set in the Margin's Wells, and Erasure Slips that pay for an Erasure. Page turners only. */
    public static final RegistryObject<Item> INKSTONE = ITEMS.register("inkstone",
            () -> new com.jams.relicforge.leaf.margin.InkstoneItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> ERASURE_SLIP = ITEMS.register("erasure_slip",
            () -> new Item(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    /** New Leaf step 6c: Quires stitched in the Margin's Bindings. */
    public static final RegistryObject<Item> QUIRE = ITEMS.register("quire",
            () -> new com.jams.relicforge.leaf.margin.QuireItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<BlockItem> BLIGHT_VENT = ITEMS.register("blight_vent", () -> new BlockItem(ModBlocks.BLIGHT_VENT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_LENS = ITEMS.register("blight_lens", () -> new BlockItem(ModBlocks.BLIGHT_LENS.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_WARD = ITEMS.register("blight_ward", () -> new BlockItem(ModBlocks.BLIGHT_WARD.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_TURRET = ITEMS.register("blight_turret", () -> new BlockItem(ModBlocks.BLIGHT_TURRET.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_MORTAR = ITEMS.register("blight_mortar", () -> new BlockItem(ModBlocks.BLIGHT_MORTAR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_PORT = ITEMS.register("blight_port", () -> new BlockItem(ModBlocks.BLIGHT_PORT.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_THORN = ITEMS.register("blight_thorn", () -> new BlockItem(ModBlocks.BLIGHT_THORN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_TETHER = ITEMS.register("blight_tether", () -> new BlockItem(ModBlocks.BLIGHT_TETHER.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_BODY = ITEMS.register("blight_body", () -> new BlockItem(ModBlocks.BLIGHT_BODY.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_SPECIMEN = ITEMS.register("blight_specimen", () -> new BlockItem(ModBlocks.BLIGHT_SPECIMEN.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_SHIELD = ITEMS.register("blight_shield", () -> new BlockItem(ModBlocks.BLIGHT_SHIELD.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_ROTOR = ITEMS.register("blight_rotor", () -> new BlockItem(ModBlocks.BLIGHT_ROTOR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> BLIGHT_SLEEPER = ITEMS.register("blight_sleeper", () -> new BlockItem(ModBlocks.BLIGHT_SLEEPER.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> MORTAR = ITEMS.register("mortar", () -> new BlockItem(ModBlocks.MORTAR.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> CRUCIBLE = ITEMS.register("crucible", () -> new BlockItem(ModBlocks.CRUCIBLE.get(), new Item.Properties()));
    /** Secrets step 3: the self-filling Casebook, and the Incident Board its cards go up on. */
    public static final RegistryObject<com.jams.relicforge.item.CasebookItem> CASEBOOK = ITEMS.register("casebook",
            () -> new com.jams.relicforge.item.CasebookItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<BlockItem> INCIDENT_BOARD = ITEMS.register("incident_board",
            () -> new BlockItem(ModBlocks.INCIDENT_BOARD.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> ALEMBIC = ITEMS.register("alembic", () -> new BlockItem(ModBlocks.ALEMBIC.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> SEALING_BENCH = ITEMS.register("sealing_bench",
            () -> new BlockItem(ModBlocks.SEALING_BENCH.get(), new Item.Properties()));
    /** The brew in progress, carried between the lab's stations (rf113). */
    public static final RegistryObject<com.jams.relicforge.item.BrewVesselItem> BREW_VESSEL = ITEMS.register("brew_vessel",
            () -> new com.jams.relicforge.item.BrewVesselItem(new Item.Properties().stacksTo(1)));
    /** The forging in progress: hot, glowing, carried between the workshop's stations with tongs. */
    public static final RegistryObject<com.jams.relicforge.item.WorkpieceItem> WORKPIECE = ITEMS.register("workpiece",
            () -> new com.jams.relicforge.item.WorkpieceItem(new Item.Properties().stacksTo(1).fireResistant()));
    /** Hold them to carry a hot workpiece without burning your hands. */
    public static final RegistryObject<Item> FORGE_TONGS = ITEMS.register("forge_tongs",
            () -> new com.jams.relicforge.item.TongsItem(new Item.Properties().stacksTo(1)));
    /** Spent at a station to widen that stage's timing window (see WorkshopService). */
    public static final RegistryObject<Item> FORGE_FLUX = ITEMS.register("forge_flux",
            () -> new com.jams.relicforge.item.FluxItem(new Item.Properties()));
    /** Spent when the smith walks away from a stage's minigame, so the stage can be played again (rf486, WorkshopService.abandon). */
    public static final RegistryObject<Item> PHOENIX_CINDER = ITEMS.register("phoenix_cinder",
            () -> new com.jams.relicforge.item.PhoenixCinderItem(new Item.Properties().stacksTo(16).fireResistant()
                    .rarity(net.minecraft.world.item.Rarity.RARE)));
    /** A Blueprint (item.BlueprintItem): one artifact base drawn up, spent at the Forge Anvil to choose the work's base. */
    public static final RegistryObject<Item> BLUEPRINT = ITEMS.register("blueprint",
            () -> new com.jams.relicforge.item.BlueprintItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
    /** The Smith's Guide: every new player gets one; /relicforge guide gives another. */
    public static final RegistryObject<Item> SMITHS_GUIDE = ITEMS.register("smiths_guide",
            () -> new com.jams.relicforge.item.GuideItem(new Item.Properties().stacksTo(1)));
    // Runeworks' ore states: grit, washed grit, slurry (the metal is in their NBT).
    public static final RegistryObject<Item> GRIT = ITEMS.register("grit", () -> new com.jams.relicforge.item.GritItem(new Item.Properties()));
    public static final RegistryObject<Item> WASHED_GRIT = ITEMS.register("washed_grit",
            () -> new com.jams.relicforge.item.GritItem(new Item.Properties()));
    public static final RegistryObject<Item> SLURRY = ITEMS.register("slurry", () -> new com.jams.relicforge.item.GritItem(new Item.Properties()));
    /** Runeworks step 3: a Millstone's fine dust, and a Cauldron's purified dust (both smelt back to their metal). */
    public static final RegistryObject<Item> DUST = ITEMS.register("dust", () -> new com.jams.relicforge.item.GritItem(new Item.Properties()));
    public static final RegistryObject<Item> PURE_DUST = ITEMS.register("pure_dust", () -> new com.jams.relicforge.item.GritItem(new Item.Properties()));
    /** Runeworks step 5: paper and charcoal, to copy carved faces (a whole module's) and carve them again elsewhere. */
    public static final RegistryObject<Item> RUBBING = ITEMS.register("rubbing", () -> new com.jams.relicforge.item.RubbingItem(new Item.Properties()));
    /** A Writ Stencil (design automation/writ-language): stamps glyphs its holder has cut once, for ink. */
    public static final RegistryObject<Item> WRIT_STENCIL = ITEMS.register("writ_stencil", () -> new com.jams.relicforge.item.WritStencilItem(new Item.Properties()));
    /** A Writ Leaf (item.WritLeafItem): one of this world's lost words of a grand work's writ, from endgame loot. */
    public static final RegistryObject<Item> WRIT_LEAF = ITEMS.register("writ_leaf",
            () -> new com.jams.relicforge.item.WritLeafItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));
    /** A Bearing (grand works, rf403): a place fixed for a Lodestar Gate to tear open onto. */
    public static final RegistryObject<Item> BEARING = ITEMS.register("bearing", () -> new com.jams.relicforge.item.BearingItem(new Item.Properties().stacksTo(16)));
    /** Looking-Glass (Mythic): a boss trapped in a mirror for good; use it to send its reflection out as a decoy. */
    public static final RegistryObject<Item> TRAPPED_REFLECTION = ITEMS.register("trapped_reflection",
            () -> new com.jams.relicforge.glass.TrappedReflectionItem(new Item.Properties()));
    /** Seals (cornerstone 26): a talisman taken out of a Seals relic's case, holding what it sealed; use it to let that out. */
    public static final RegistryObject<Item> SEAL_TALISMAN = ITEMS.register("seal_talisman",
            () -> new com.jams.relicforge.seal.SealTalismanItem(new Item.Properties()));

    static {
        StationPartBlocks.items(); // rf765: the station part blocks' items
        DecorBlocks.items(); // plan 05: the decor palette and the Swatches
        com.jams.relicforge.bloom.dress.BloomBlocks.items(); // outbreak thread G: the Bloom's growth
    }
}
