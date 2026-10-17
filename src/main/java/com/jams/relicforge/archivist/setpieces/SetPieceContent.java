package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/** What Act 3 adds to the game's registers: the Archivist's near parts and the falling taken ground. */
public final class SetPieceContent {
    private SetPieceContent() {}

    public static final RegistryObject<EntityType<ArchivistPart>> PART = ModEntities.ENTITIES.register("archivist_part",
            () -> EntityType.Builder.<ArchivistPart>of(ArchivistPart::new, MobCategory.MISC)
                    .sized(2f, 2f).fireImmune().clientTrackingRange(32).updateInterval(2)
                    .build(RelicForge.id("archivist_part").toString()));

    public static final RegistryObject<EntityType<FallingCore>> CORE = ModEntities.ENTITIES.register("archivist_falling_core",
            () -> EntityType.Builder.<FallingCore>of(FallingCore::new, MobCategory.MISC)
                    .sized(3f, 3f).noSave().fireImmune().clientTrackingRange(32).updateInterval(1)
                    .build(RelicForge.id("archivist_falling_core").toString()));

    /** Loads this class, so the registers hear of everything above. */
    public static void init() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(PART.get(), ArchivistPart.createAttributes().build());
        }
    }
}
