package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RelicForge.MODID);

    @SuppressWarnings("DataFlowIssue") // the type argument to build() is only used by datafixers; null is standard
    public static final RegistryObject<BlockEntityType<RelicForgeBlockEntity>> RELIC_FORGE = BLOCK_ENTITIES.register("relic_forge",
            () -> BlockEntityType.Builder.of(RelicForgeBlockEntity::new, ModBlocks.RELIC_FORGE.get()).build(null));
}
