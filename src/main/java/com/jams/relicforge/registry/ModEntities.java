package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.RelicProjectile;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {
    private ModEntities() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RelicForge.MODID);

    public static final RegistryObject<EntityType<RelicProjectile>> RELIC_PROJECTILE = ENTITIES.register("relic_projectile",
            () -> EntityType.Builder.<RelicProjectile>of(RelicProjectile::new, MobCategory.MISC)
                    .sized(0.35f, 0.35f)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build(RelicForge.id("relic_projectile").toString()));

    /** Sized for an average body; each one's real size comes from its parts (Facsimile.getDimensions). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Facsimile>> FACSIMILE = ENTITIES.register("facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Facsimile>of(com.jams.relicforge.entity.Facsimile::new, MobCategory.MONSTER)
                    .sized(0.7f, 2.2f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("facsimile").toString()));

    /** The Mutant Facsimile, a boss; sized for an average one, each one's real size from its body. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.MutantFacsimile>> MUTANT_FACSIMILE = ENTITIES.register("mutant_facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.MutantFacsimile>of(com.jams.relicforge.entity.MutantFacsimile::new, MobCategory.MONSTER)
                    .sized(2.2f, 4.5f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("mutant_facsimile").toString()));

    /** A Facsimile's spit gland's glob of acid. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.FacsimileSpit>> FACSIMILE_SPIT = ENTITIES.register("facsimile_spit",
            () -> EntityType.Builder.<com.jams.relicforge.entity.FacsimileSpit>of(com.jams.relicforge.entity.FacsimileSpit::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(RelicForge.id("facsimile_spit").toString()));

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
    public static final class Events {
        private Events() {}

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void attributes(net.minecraftforge.event.entity.EntityAttributeCreationEvent event) {
            event.put(FACSIMILE.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(MUTANT_FACSIMILE.get(), com.jams.relicforge.entity.MutantFacsimile.createAttributes().build());
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void spawnPlacements(net.minecraftforge.event.entity.SpawnPlacementRegisterEvent event) {
            event.register(FACSIMILE.get(), net.minecraft.world.entity.SpawnPlacements.Type.ON_GROUND,
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    com.jams.relicforge.entity.Facsimile::checkSpawnRules,
                    net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
    }
}
