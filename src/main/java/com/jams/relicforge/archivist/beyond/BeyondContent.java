package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.serialization.Codec;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/**
 * What the dark between adds to the game's registers (Act 2): its generator, the threads, knots and the Font's light,
 * the thread-tenders, and the Archivist's eyes and spikes that come for players out here. Registered into the shared
 * registers when {@link #init} loads this class.
 */
public final class BeyondContent {
    private BeyondContent() {}

    public static final RegistryObject<Codec<? extends ChunkGenerator>> GENERATOR =
            ModDimensions.CHUNK_GENERATORS.register("dark_between", () -> BeyondChunkGenerator.CODEC);

    /** A thread: walkable, unbreakable, lit until its anchor is cut. */
    public static final RegistryObject<ThreadBlock> THREAD = ModBlocks.BLOCKS.register("beyond_thread",
            () -> new ThreadBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(-1f, 3_600_000f).sound(SoundType.SCULK_VEIN).lightLevel(ThreadBlock::light)
                    .pushReaction(PushReaction.BLOCK).noLootTable().randomTicks()));
    /** An anchor's knot: break them all to cut it. */
    public static final RegistryObject<KnotBlock> KNOT = ModBlocks.BLOCKS.register("anchor_knot",
            () -> new KnotBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(com.jams.relicforge.core.archivist.beyond.BeyondRules.KNOT_HARDNESS, 1200f)
                    .sound(SoundType.SCULK_SHRIEKER).lightLevel(s -> 12).pushReaction(PushReaction.BLOCK).noLootTable().noOcclusion()));
    /** The light in the Font's well. */
    public static final RegistryObject<FontBlock> FONT = ModBlocks.BLOCKS.register("font_light",
            () -> new FontBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(-1f, 3_600_000f)
                    .sound(SoundType.AMETHYST).lightLevel(s -> 15).noCollission().noOcclusion()
                    .pushReaction(PushReaction.BLOCK).noLootTable()));

    /** A thread-tender: the Blight's mender of threads, a long-legged crawler. */
    public static final RegistryObject<EntityType<ThreadTender>> TENDER = ModEntities.ENTITIES.register("thread_tender",
            () -> EntityType.Builder.<ThreadTender>of(ThreadTender::new, MobCategory.MONSTER)
                    .sized(1.4f, 0.9f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(RelicForge.id("thread_tender").toString()));

    /** A Blight spike thrown down out of the sky by one of the Archivist's taken arms. */
    public static final RegistryObject<EntityType<BlightSpike>> SPIKE = ModEntities.ENTITIES.register("blight_spike",
            () -> EntityType.Builder.<BlightSpike>of(BlightSpike::new, MobCategory.MISC)
                    .sized(1.2f, 1.2f)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build(RelicForge.id("blight_spike").toString()));

    /** An eye of the Witness: finds players out here for the Archivist. */
    public static final RegistryObject<EntityType<WitnessEye>> EYE = ModEntities.ENTITIES.register("witness_eye",
            () -> EntityType.Builder.<WitnessEye>of(WitnessEye::new, MobCategory.MONSTER)
                    .sized(1.2f, 1.2f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(RelicForge.id("witness_eye").toString()));

    /** Loads this class (so the registers hear of everything above) and the dimension's keeper. */
    public static void init() {
        Beyond.init();
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(TENDER.get(), ThreadTender.createAttributes().build());
            event.put(EYE.get(), WitnessEye.createAttributes().build());
        }
    }
}
