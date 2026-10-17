package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.writing.WritingDraft;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The Archivist's rewards, registered on their own (the finale, section 8): Original Ink and Vellum, and the two trophies,
 * the Shard of the Sun and the Sealed Eye. Kept out of ModItems and ModBlocks so the finale's threads don't collide.
 */
public final class WritingRegistry {
    private WritingRegistry() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);
    public static final DeferredRegister<net.minecraft.world.level.block.Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RelicForge.MODID);

    public static final RegistryObject<WritingMaterialItem> ORIGINAL_INK = ITEMS.register("original_ink",
            () -> new WritingMaterialItem(WritingDraft.Kind.RELIC, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC).fireResistant()));
    public static final RegistryObject<WritingMaterialItem> VELLUM = ITEMS.register("vellum",
            () -> new WritingMaterialItem(WritingDraft.Kind.ARTIFACT, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC).fireResistant()));

    public static final RegistryObject<SunShardBlock> SUN_SHARD = BLOCKS.register("sun_shard",
            () -> new SunShardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(1.5f, 1200f)
                    .sound(SoundType.AMETHYST_CLUSTER).lightLevel(s -> 15).noOcclusion()));
    public static final RegistryObject<SealedEyeBlock> SEALED_EYE = BLOCKS.register("sealed_eye",
            () -> new SealedEyeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(1.5f, 1200f)
                    .sound(SoundType.BONE_BLOCK).lightLevel(s -> 3).noOcclusion().noCollission()));

    public static final RegistryObject<BlockItem> SUN_SHARD_ITEM = ITEMS.register("sun_shard",
            () -> new TrophyItem(SUN_SHARD.get(), "tooltip.relicforge.sun_shard", new Item.Properties().rarity(Rarity.EPIC).fireResistant()));
    public static final RegistryObject<BlockItem> SEALED_EYE_ITEM = ITEMS.register("sealed_eye",
            () -> new TrophyItem(SEALED_EYE.get(), "tooltip.relicforge.sealed_eye", new Item.Properties().rarity(Rarity.EPIC).fireResistant()));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<SunShardBlockEntity>> SUN_SHARD_BE = BLOCK_ENTITIES.register("sun_shard",
            () -> BlockEntityType.Builder.of(SunShardBlockEntity::new, SUN_SHARD.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<SealedEyeBlockEntity>> SEALED_EYE_BE = BLOCK_ENTITIES.register("sealed_eye",
            () -> BlockEntityType.Builder.of(SealedEyeBlockEntity::new, SEALED_EYE.get()).build(null));

    /** Called from mod construction. */
    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }

    /** A trophy's item: the block, with a line on what it is. */
    static class TrophyItem extends BlockItem {
        private final String tip;

        TrophyItem(net.minecraft.world.level.block.Block block, String tip, Properties properties) {
            super(block, properties);
            this.tip = tip;
        }

        @Override
        public void appendHoverText(net.minecraft.world.item.ItemStack stack, @javax.annotation.Nullable net.minecraft.world.level.Level level,
                                    java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
            com.jams.relicforge.item.RelicItem.wrap(tooltip, net.minecraft.network.chat.Component.translatable(tip).getString(), "",
                    net.minecraft.ChatFormatting.GRAY);
        }
    }
}
