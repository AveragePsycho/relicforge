package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.godbox.GodboxItem;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Act 1's and the Godbox's blocks, entity and item, in their own registers so the finale's threads don't collide. */
public final class FightRegistry {
    private FightRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RelicForge.MODID);

    public static final RegistryObject<RiftBlock> RIFT = BLOCKS.register("archivist_rift", () -> new RiftBlock(BlockBehaviour.Properties.of().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
            .mapColor(MapColor.COLOR_BLACK).noCollission().strength(-1, 3600000).noLootTable().lightLevel(s -> 11)
            .pushReaction(PushReaction.BLOCK).noOcclusion().sound(SoundType.AMETHYST)));
    public static final RegistryObject<StationBlock> STATION_HEART = BLOCKS.register("archivist_station_heart", () -> new StationBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(30, 1200).requiresCorrectToolForDrops().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .lightLevel(s -> 14).sound(SoundType.SCULK_CATALYST), true));
    public static final RegistryObject<StationBlock> STATION_NODE = BLOCKS.register("archivist_station_node", () -> new StationBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(6, 1200).requiresCorrectToolForDrops().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .lightLevel(s -> 10).sound(SoundType.AMETHYST), false));

    public static final RegistryObject<EntityType<FallingShard>> SHARD = ENTITIES.register("archivist_shard",
            () -> EntityType.Builder.<FallingShard>of(FallingShard::new, MobCategory.MISC)
                    .sized(1.2f, 1.2f).noSave().fireImmune().clientTrackingRange(16).updateInterval(2)
                    .build(RelicForge.id("archivist_shard").toString()));

    public static final RegistryObject<GodboxItem> GODBOX = ITEMS.register("godbox",
            () -> new GodboxItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
    }
}
