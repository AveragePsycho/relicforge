package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/**
 * The Heart's fight inside the sun-eye in the game's registers (blight/archivist-inside-design.md H4 again, three
 * forms): the Heart itself (caged, then fallen, then its last stand), its six tendrils, the seat in its hand, and the slabs it throws. Registered into the shared
 * registers when {@link #init} loads this class.
 */
public final class HeartContent {
    private HeartContent() {}

    public static final RegistryObject<EntityType<TheHeart>> HEART = ModEntities.ENTITIES.register("archivist_heart",
            () -> EntityType.Builder.<TheHeart>of(TheHeart::new, MobCategory.MONSTER)
                    .sized(2.6f, 4.6f).fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_heart").toString()));

    public static final RegistryObject<EntityType<HeartTendril>> TENDRIL = ModEntities.ENTITIES.register("archivist_heart_tendril",
            () -> EntityType.Builder.<HeartTendril>of(HeartTendril::new, MobCategory.MONSTER)
                    .sized(1.4f, 1.4f).fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_heart_tendril").toString()));

    /** The unseen seat in the Fallen's hand that whoever it grabs rides. */
    public static final RegistryObject<EntityType<GrabSeat>> GRAB_SEAT = ModEntities.ENTITIES.register("archivist_heart_grab_seat",
            () -> EntityType.Builder.<GrabSeat>of(GrabSeat::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).noSummon().fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_heart_grab_seat").toString()));

    /** A slab of iris plate the Fallen throws (Region 7, P4A). */
    public static final RegistryObject<EntityType<HeartSlab>> SLAB = ModEntities.ENTITIES.register("archivist_heart_slab",
            () -> EntityType.Builder.<HeartSlab>of(HeartSlab::new, MobCategory.MISC)
                    .sized(2.4f, 0.8f).noSummon().fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_heart_slab").toString()));

    /** Loads this class, so the registers hear of everything above. */
    public static void init() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(HEART.get(), TheHeart.createAttributes().build());
            event.put(TENDRIL.get(), HeartTendril.createAttributes().build());
        }
    }
}
