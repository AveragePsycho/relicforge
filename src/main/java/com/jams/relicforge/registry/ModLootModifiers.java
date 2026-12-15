package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.loot.RelicDropModifier;
import com.mojang.serialization.Codec;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModLootModifiers {
    private ModLootModifiers() {}

    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, RelicForge.MODID);

    public static final RegistryObject<Codec<RelicDropModifier>> RELIC_DROPS =
            LOOT_MODIFIERS.register("relic_drops", RelicDropModifier.CODEC);

    public static final RegistryObject<Codec<com.jams.relicforge.loot.ArtifactDropModifier>> ARTIFACT_DROPS =
            LOOT_MODIFIERS.register("artifact_drops", com.jams.relicforge.loot.ArtifactDropModifier.CODEC);

    /** Loot functions: {@code relicforge:roll_artifact} (loot.RollArtifactFunction). Registered with the loot modifiers. */
    public static final DeferredRegister<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> LOOT_FUNCTIONS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.LOOT_FUNCTION_TYPE, RelicForge.MODID);

    public static final RegistryObject<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> ROLL_ARTIFACT =
            LOOT_FUNCTIONS.register("roll_artifact", () -> new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType(
                    new com.jams.relicforge.loot.RollArtifactFunction.Serializer()));

    /** {@code relicforge:roll_sigil} (rf270, loot.RollSigilFunction): a sigil stone. */
    public static final RegistryObject<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> ROLL_SIGIL =
            LOOT_FUNCTIONS.register("roll_sigil", () -> new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType(
                    new com.jams.relicforge.loot.RollSigilFunction.Serializer()));

    /** {@code relicforge:roll_sundry} (design v2.1, loot.RollSundryFunction): a sundry. */
    public static final RegistryObject<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> ROLL_SUNDRY =
            LOOT_FUNCTIONS.register("roll_sundry", () -> new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType(
                    new com.jams.relicforge.loot.RollSundryFunction.Serializer()));

    /** {@code relicforge:scavenged_part} (outbreak thread D, loot.ScavengedPartFunction): a scavenged component. */
    public static final RegistryObject<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> SCAVENGED_PART =
            LOOT_FUNCTIONS.register("scavenged_part", () -> new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType(
                    new com.jams.relicforge.loot.ScavengedPartFunction.Serializer()));

    /** {@code relicforge:roll_relic} (rf364, loot.RollRelicFunction): a relic, for packs' and mods' own tables. */
    public static final RegistryObject<net.minecraft.world.level.storage.loot.functions.LootItemFunctionType> ROLL_RELIC =
            LOOT_FUNCTIONS.register("roll_relic", () -> new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType(
                    new com.jams.relicforge.loot.RollRelicFunction.Serializer()));

    /** rf364: relics, artifacts, shards and utility artifacts in every mod's chests (loot.ChestLootModifier). */
    public static final RegistryObject<Codec<com.jams.relicforge.loot.ChestLootModifier>> CHEST_LOOT =
            LOOT_MODIFIERS.register("chest_loot", com.jams.relicforge.loot.ChestLootModifier.CODEC);

    /** rf322: utility artifacts in chests and from Department Heads (loot.UtilityLootModifier). */
    public static final RegistryObject<Codec<com.jams.relicforge.loot.UtilityLootModifier>> UTILITY_LOOT =
            LOOT_MODIFIERS.register("utility_loot", com.jams.relicforge.loot.UtilityLootModifier.CODEC);

    public static final RegistryObject<Codec<com.jams.relicforge.loot.SmeltingTouchModifier>> SMELTING_TOUCH =
            LOOT_MODIFIERS.register("smelting_touch", com.jams.relicforge.loot.SmeltingTouchModifier.CODEC);

    /** Zombie outbreak brief C: city containers also roll our survival goods tables (city.CityLootModifier). */
    public static final RegistryObject<Codec<com.jams.relicforge.city.CityLootModifier>> CITY_LOOT =
            LOOT_MODIFIERS.register("city_loot", com.jams.relicforge.city.CityLootModifier.CODEC);
}
