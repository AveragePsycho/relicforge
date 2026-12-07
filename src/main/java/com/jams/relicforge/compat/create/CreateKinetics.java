package com.jams.relicforge.compat.create;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.rune.Governors;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Create integration, layer 2: the blocks that are Create kinetic blocks, registered only when Create is installed
 * (CreateCompat.registries), since their classes extend Create's. So far the Governor Shaft.
 */
public final class CreateKinetics {
    private CreateKinetics() {}

    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RelicForge.MODID);

    public static final RegistryObject<GovernorShaftBlock> GOVERNOR_SHAFT = BLOCKS.register("governor_shaft",
            () -> new GovernorShaftBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f, 6f)
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.NORMAL)));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<GovernorShaftBlockEntity>> GOVERNOR_SHAFT_BE = BLOCK_ENTITIES.register("governor_shaft",
            () -> BlockEntityType.Builder.of((pos, state) -> new GovernorShaftBlockEntity(CreateKinetics.GOVERNOR_SHAFT_BE.get(), pos, state),
                    GOVERNOR_SHAFT.get()).build(null));

    private static final ResourceLocation SHAFT = new ResourceLocation(CreateCompat.MODID, "shaft");

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }

    /** At common setup: the Governors turn Governor Shafts. */
    static void hook() {
        Governors.driver(CreateKinetics::at);
    }

    /** Create's plain shaft. */
    static BlockState shaft() {
        Block b = ForgeRegistries.BLOCKS.getValue(SHAFT);
        return b == null ? Blocks.AIR.defaultBlockState() : b.defaultBlockState();
    }

    /** Create's plain shaft along {@code axis}, or null if it has no axis (a Create we don't match). */
    static BlockState shaft(Direction.Axis axis) {
        BlockState s = shaft();
        return s.hasProperty(BlockStateProperties.AXIS) ? s.setValue(BlockStateProperties.AXIS, axis) : null;
    }

    /**
     * The Governor Shaft against a keystone face: one already there facing out of it, or a plain shaft along that axis
     * swapped for one (keeping its place in the shaft line). Null when there's neither.
     */
    private static Governors.Shaft at(ServerLevel level, BlockPos key, Direction face) {
        BlockPos at = key.relative(face);
        if (!level.isLoaded(at)) return null;
        BlockState state = level.getBlockState(at);
        if (state.is(GOVERNOR_SHAFT.get())) {
            if (state.getValue(DirectionalKineticBlock.FACING) != face) return null;
            return level.getBlockEntity(at) instanceof GovernorShaftBlockEntity be ? be : null;
        }
        if (!state.is(shaft().getBlock()) || !state.hasProperty(BlockStateProperties.AXIS)
                || state.getValue(BlockStateProperties.AXIS) != face.getAxis()) return null;
        level.setBlockAndUpdate(at, GOVERNOR_SHAFT.get().defaultBlockState().setValue(DirectionalKineticBlock.FACING, face));
        return level.getBlockEntity(at) instanceof GovernorShaftBlockEntity be ? be : null;
    }
}
