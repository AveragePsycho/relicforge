package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/**
 * Ring one's white blood cells in the game's registers (blight/archivist-inside-design.md I4A): Engulfers, Swarmers,
 * Markers, Lancers, Menders and Scribes; ring two's (R3A), Echoes and Censors; and ring three's (T3A), Redactors and
 * Quills, with the pools of ink Quills leave. Registered into the shared registers when {@link #init} loads this class.
 */
public final class CellContent {
    private CellContent() {}

    public static final RegistryObject<EntityType<Engulfer>> ENGULFER = ModEntities.ENTITIES.register("cell_engulfer",
            () -> EntityType.Builder.<Engulfer>of(Engulfer::new, MobCategory.MONSTER)
                    .sized(4.4f, 5.0f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("cell_engulfer").toString()));

    public static final RegistryObject<EntityType<Swarmer>> SWARMER = ModEntities.ENTITIES.register("cell_swarmer",
            () -> EntityType.Builder.<Swarmer>of(Swarmer::new, MobCategory.MONSTER)
                    .sized(0.9f, 1.1f).fireImmune().clientTrackingRange(8)
                    .build(RelicForge.id("cell_swarmer").toString()));

    public static final RegistryObject<EntityType<Marker>> MARKER = ModEntities.ENTITIES.register("cell_marker",
            () -> EntityType.Builder.<Marker>of(Marker::new, MobCategory.MONSTER)
                    .sized(0.9f, 2.4f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("cell_marker").toString()));

    public static final RegistryObject<EntityType<Lancer>> LANCER = ModEntities.ENTITIES.register("cell_lancer",
            () -> EntityType.Builder.<Lancer>of(Lancer::new, MobCategory.MONSTER)
                    .sized(1.2f, 3.9f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("cell_lancer").toString()));

    public static final RegistryObject<EntityType<Mender>> MENDER = ModEntities.ENTITIES.register("cell_mender",
            () -> EntityType.Builder.<Mender>of(Mender::new, MobCategory.MONSTER)
                    .sized(1.4f, 0.9f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("cell_mender").toString()));

    public static final RegistryObject<EntityType<Scribe>> SCRIBE = ModEntities.ENTITIES.register("cell_scribe",
            () -> EntityType.Builder.<Scribe>of(Scribe::new, MobCategory.MONSTER)
                    .sized(2.0f, 2.7f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("cell_scribe").toString()));

    public static final RegistryObject<EntityType<Echo>> ECHO = ModEntities.ENTITIES.register("echo",
            () -> EntityType.Builder.<Echo>of(Echo::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.9f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("echo").toString()));

    public static final RegistryObject<EntityType<Censor>> CENSOR = ModEntities.ENTITIES.register("censor",
            () -> EntityType.Builder.<Censor>of(Censor::new, MobCategory.MONSTER)
                    .sized(1.9f, 2.2f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("censor").toString()));

    public static final RegistryObject<EntityType<Redactor>> REDACTOR = ModEntities.ENTITIES.register("redactor",
            () -> EntityType.Builder.<Redactor>of(Redactor::new, MobCategory.MONSTER)
                    .sized(3.4f, 2.7f).fireImmune().clientTrackingRange(10)
                    .build(RelicForge.id("redactor").toString()));

    public static final RegistryObject<EntityType<Quill>> QUILL = ModEntities.ENTITIES.register("quill",
            () -> EntityType.Builder.<Quill>of(Quill::new, MobCategory.MONSTER)
                    .sized(1.2f, 0.8f).fireImmune().clientTrackingRange(10).updateInterval(2)
                    .build(RelicForge.id("quill").toString()));

    public static final RegistryObject<EntityType<InkPool>> INK_POOL = ModEntities.ENTITIES.register("ink_pool",
            () -> EntityType.Builder.<InkPool>of(InkPool::new, MobCategory.MISC)
                    .sized(3.2f, 0.1f).noSave().fireImmune().clientTrackingRange(8).updateInterval(20)
                    .build(RelicForge.id("ink_pool").toString()));

    /** The type that makes a cell of {@code kind}. */
    public static EntityType<? extends Cell> type(CellMix.Kind kind) {
        return switch (kind) {
            case ENGULFER -> ENGULFER.get();
            case SWARMER -> SWARMER.get();
            case MARKER -> MARKER.get();
            case LANCER -> LANCER.get();
            case MENDER -> MENDER.get();
            case SCRIBE -> SCRIBE.get();
            case ECHO -> ECHO.get();
            case CENSOR -> CENSOR.get();
            case REDACTOR -> REDACTOR.get();
            case QUILL -> QUILL.get();
        };
    }

    /** Loads this class, so the registers hear of everything above. */
    public static void init() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(ENGULFER.get(), Engulfer.createAttributes().build());
            event.put(SWARMER.get(), Swarmer.createAttributes().build());
            event.put(MARKER.get(), Marker.createAttributes().build());
            event.put(LANCER.get(), Lancer.createAttributes().build());
            event.put(MENDER.get(), Mender.createAttributes().build());
            event.put(SCRIBE.get(), Scribe.createAttributes().build());
            event.put(ECHO.get(), Echo.createAttributes().build());
            event.put(CENSOR.get(), Censor.createAttributes().build());
            event.put(REDACTOR.get(), Redactor.createAttributes().build());
            event.put(QUILL.get(), Quill.createAttributes().build());
        }
    }
}
