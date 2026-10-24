package com.jams.relicforge.clay;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.ClayFigure;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

/**
 * What the Clay Art cornerstone adds to the game's registers: the clay figure. Registered into the shared registers when
 * {@link #init} loads this class.
 */
public final class ClayContent {
    private ClayContent() {}

    public static final RegistryObject<EntityType<ClayFigure>> FIGURE = ModEntities.ENTITIES.register("clay_figure",
            () -> EntityType.Builder.<ClayFigure>of(ClayFigure::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f)
                    .noSave()
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build(RelicForge.id("clay_figure").toString()));

    /** Loads this class, so the registers hear of everything above. */
    public static void init() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(FIGURE.get(), ClayFigure.createAttributes().build());
        }
    }
}
