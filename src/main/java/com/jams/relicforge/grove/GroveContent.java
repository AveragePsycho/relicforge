package com.jams.relicforge.grove;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The Grove's registrations (its plant entity), in their own register so the cornerstone threads don't collide. */
public final class GroveContent {
    private GroveContent() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RelicForge.MODID);

    public static final RegistryObject<EntityType<GrovePlant>> PLANT = ENTITIES.register("grove_plant",
            () -> EntityType.Builder.<GrovePlant>of(GrovePlant::new, MobCategory.MISC)
                    .sized(0.8f, 1.6f).fireImmune().clientTrackingRange(10).updateInterval(20)
                    .build(RelicForge.id("grove_plant").toString()));

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }
}
