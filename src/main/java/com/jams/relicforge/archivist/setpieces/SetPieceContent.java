package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/** What Act 3 adds to the game's registers: the Archivist's near parts, the falling taken ground, the Font's motes and the giants' shoulder seats. */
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

    public static final RegistryObject<EntityType<FontMote>> MOTE = ModEntities.ENTITIES.register("archivist_font_mote",
            () -> EntityType.Builder.<FontMote>of(FontMote::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f).noSave().fireImmune().clientTrackingRange(10).updateInterval(5)
                    .build(RelicForge.id("archivist_font_mote").toString()));

    public static final RegistryObject<EntityType<ShoulderSeat>> SEAT = ModEntities.ENTITIES.register("archivist_shoulder_seat",
            () -> EntityType.Builder.<ShoulderSeat>of(ShoulderSeat::new, MobCategory.MISC)
                    .sized(0.6f, 0.4f).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_shoulder_seat").toString()));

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
