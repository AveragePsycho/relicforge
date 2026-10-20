package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.serialization.Codec;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.registries.RegistryObject;

/**
 * What the inside of the Archivist adds to the game's registers (blight/archivist-inside-design.md): ring one's
 * generator and the Archivist's own blocks ({@link InsideBlocks}). Its cells register themselves
 * ({@code archivist.inside.cells}). Registered into the shared registers when {@link #init} loads this class.
 */
public final class InsideContent {
    private InsideContent() {}

    public static final RegistryObject<Codec<? extends ChunkGenerator>> GENERATOR =
            ModDimensions.CHUNK_GENERATORS.register("witness", () -> InsideChunkGenerator.CODEC);

    /** The unseen seat a boarder rides up on. */
    public static final RegistryObject<EntityType<BoardingSeat>> SEAT = ModEntities.ENTITIES.register("archivist_boarding_seat",
            () -> EntityType.Builder.<BoardingSeat>of(BoardingSeat::new, MobCategory.MISC)
                    .sized(0.6f, 0.4f).noSave().noSummon().fireImmune().clientTrackingRange(32).updateInterval(1)
                    .build(RelicForge.id("archivist_boarding_seat").toString()));

    /** Loads this class (so the registers hear of everything above) and the dimension's keeper. */
    public static void init() {
        InsideBlocks.init();
        Inside.init();
        com.jams.relicforge.archivist.inside.cells.CellContent.init();
        com.jams.relicforge.archivist.inside.heart.HeartContent.init();
        com.jams.relicforge.archivist.inside.guardian.GuardianContent.init();
    }
}
