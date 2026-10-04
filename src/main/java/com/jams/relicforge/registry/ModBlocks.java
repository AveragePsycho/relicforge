package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.block.RelicWallBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);

    /** The forge station, where relics are fused with a hand-tuned mana infusion. */
    public static final RegistryObject<RelicForgeBlock> RELIC_FORGE = BLOCKS.register("relic_forge",
            () -> new RelicForgeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(3.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> 7)));

    /** Conjured spike. No item form and no drops: it only exists because a relic made it. */
    public static final RegistryObject<RelicSpikeBlock> RELIC_SPIKE = BLOCKS.register("relic_spike",
            () -> new RelicSpikeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(0.6f)
                    .sound(SoundType.GLASS)
                    .noOcclusion()
                    .noLootTable()
                    .pushReaction(PushReaction.DESTROY)));

    /** Conjured wall segment from the wall delivery. Like spikes: no item, no drops, melts away. */
    public static final RegistryObject<RelicWallBlock> RELIC_WALL = BLOCKS.register("relic_wall",
            () -> new RelicWallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(1.5f)
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .noLootTable()
                    .lightLevel(state -> 6)
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .pushReaction(PushReaction.BLOCK), false));

    /** Opaque conjured masonry from the rampart delivery: blocks sight as well as movement. */
    public static final RegistryObject<RelicWallBlock> RELIC_RAMPART = BLOCKS.register("relic_rampart",
            () -> new RelicWallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(3.0f)
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .noLootTable()
                    .pushReaction(PushReaction.BLOCK), true));
}
