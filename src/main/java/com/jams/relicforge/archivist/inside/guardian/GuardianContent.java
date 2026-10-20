package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;

/** The three ring guardians in the game's registers (G6A): the Phagocyte, the Curator and the Scrivener. */
public final class GuardianContent {
    private GuardianContent() {}

    public static final RegistryObject<EntityType<Phagocyte>> PHAGOCYTE = ModEntities.ENTITIES.register("archivist_phagocyte",
            () -> EntityType.Builder.<Phagocyte>of(Phagocyte::new, MobCategory.MONSTER)
                    .sized(5.5f, 5.5f).fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_phagocyte").toString()));

    public static final RegistryObject<EntityType<Curator>> CURATOR = ModEntities.ENTITIES.register("archivist_curator",
            () -> EntityType.Builder.<Curator>of(Curator::new, MobCategory.MONSTER)
                    .sized(3.0f, 9.5f).fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_curator").toString()));

    public static final RegistryObject<EntityType<Scrivener>> SCRIVENER = ModEntities.ENTITIES.register("archivist_scrivener",
            () -> EntityType.Builder.<Scrivener>of(Scrivener::new, MobCategory.MONSTER)
                    .sized(5.0f, 6.0f).fireImmune().clientTrackingRange(16).updateInterval(1)
                    .build(RelicForge.id("archivist_scrivener").toString()));

    /** A new (unplaced) guardian for ring {@code ring}. */
    @Nullable
    public static Guardian create(ServerLevel level, int ring) {
        return switch (ring) {
            case 2 -> CURATOR.get().create(level);
            case 3 -> SCRIVENER.get().create(level);
            default -> PHAGOCYTE.get().create(level);
        };
    }

    /** Loads this class, so the registers hear of everything above. */
    public static void init() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
            event.put(PHAGOCYTE.get(), Phagocyte.createAttributes().build());
            event.put(CURATOR.get(), Curator.createAttributes().build());
            event.put(SCRIVENER.get(), Scrivener.createAttributes().build());
        }
    }
}
