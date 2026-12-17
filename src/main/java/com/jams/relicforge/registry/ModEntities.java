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
    /** A Facsimile of the deep water: a fish built from the sea's own mangled parts (Facsimile#variant). Spawns in the sea and rivers. */
    /** A Facsimile of the deep water: always grown gills, often a fin (Facsimile#variant). Spawns in the sea and rivers. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Facsimile>> SUNKEN_FACSIMILE = ENTITIES.register("sunken_facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Facsimile>of(com.jams.relicforge.entity.Facsimile::new, MobCategory.MONSTER)
                    .sized(0.7f, 2.2f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("sunken_facsimile").toString()));

    /** A Facsimile of the heights: always grown wings. Spawns high on the peaks and over the badlands. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Facsimile>> WINGED_FACSIMILE = ENTITIES.register("winged_facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Facsimile>of(com.jams.relicforge.entity.Facsimile::new, MobCategory.MONSTER)
                    .sized(0.7f, 2.2f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("winged_facsimile").toString()));

    /** The Mutant Facsimile, a boss; sized for an average one, each one's real size from its body. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.MutantFacsimile>> MUTANT_FACSIMILE = ENTITIES.register("mutant_facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.MutantFacsimile>of(com.jams.relicforge.entity.MutantFacsimile::new, MobCategory.MONSTER)
                    .sized(2.2f, 4.5f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("mutant_facsimile").toString()));

    /** A Department Head (rf279): a Backrooms level's boss, a Mutant Facsimile built out of its level. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.DepartmentHead>> DEPARTMENT_HEAD = ENTITIES.register("department_head",
            () -> EntityType.Builder.<com.jams.relicforge.entity.DepartmentHead>of(com.jams.relicforge.entity.DepartmentHead::new, MobCategory.MONSTER)
                    .sized(2.2f, 4.5f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("department_head").toString()));

    /** One of the Bloomed (outbreak thread A): a city body the Bloom took, built from the kind in its seed (BloomedFacsimile). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BloomedFacsimile>> BLOOMED = ENTITIES.register("bloomed",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BloomedFacsimile>of(com.jams.relicforge.entity.BloomedFacsimile::new, MobCategory.MONSTER)
                    .sized(0.7f, 2.0f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("bloomed").toString()));

    /**
     * A crowd body's hit proxy (horde rework W4, BloomedProxy): an invisible hitbox following one horde agent. Never
     * drawn, never saved, no AI; MISC so it counts against no spawn cap; the server never sends it moving (the client
     * snaps it to the drawn body).
     */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BloomedProxy>> BLOOMED_PROXY = ENTITIES.register("bloomed_proxy",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BloomedProxy>of(com.jams.relicforge.entity.BloomedProxy::new, MobCategory.MISC)
                    .sized(0.6f, 1.9f)
                    .clientTrackingRange(3)
                    .updateInterval(Integer.MAX_VALUE)
                    .setShouldReceiveVelocityUpdates(false)
                    .noSummon()
                    .noSave()
                    .build(RelicForge.id("bloomed_proxy").toString()));

    /** The risen copy of a player who died with the Bloom in them in a city (outbreak thread A, RisenCopy). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.RisenCopy>> RISEN_COPY = ENTITIES.register("risen_copy",
            () -> EntityType.Builder.<com.jams.relicforge.entity.RisenCopy>of(com.jams.relicforge.entity.RisenCopy::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("risen_copy").toString()));

    /** A Facsimile that sits still as a few blocks copied from around it, and comes out when you get close (MimicFacsimile). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.MimicFacsimile>> MIMIC_FACSIMILE = ENTITIES.register("mimic_facsimile",
            () -> EntityType.Builder.<com.jams.relicforge.entity.MimicFacsimile>of(com.jams.relicforge.entity.MimicFacsimile::new, MobCategory.MONSTER)
                    .sized(0.98f, 2.0f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("mimic_facsimile").toString()));

    /** A Facsimile's spit gland's glob of acid. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.FacsimileSpit>> FACSIMILE_SPIT = ENTITIES.register("facsimile_spit",
            () -> EntityType.Builder.<com.jams.relicforge.entity.FacsimileSpit>of(com.jams.relicforge.entity.FacsimileSpit::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(RelicForge.id("facsimile_spit").toString()));

    /** What the Bloomed throw and shoot: globs, sacs, pods, quills, puffballs (outbreak thread E). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BloomShot>> BLOOM_SHOT = ENTITIES.register("bloom_shot",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BloomShot>of(com.jams.relicforge.entity.BloomShot::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(6)
                    .updateInterval(5)
                    .build(RelicForge.id("bloom_shot").toString()));

    /** A blighted creature's glob of burning resin (its RESIN mutation). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightResin>> BLIGHT_RESIN = ENTITIES.register("blight_resin",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightResin>of(com.jams.relicforge.entity.BlightResin::new, MobCategory.MISC)
                    .sized(0.3f, 0.3f)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build(RelicForge.id("blight_resin").toString()));

    /** A thrown splash flask (alchemy, rf108). */
    /** Sneaking past the Bloom (N7): a thrown empty bottle or brick, a noise where it lands. */
    public static final RegistryObject<EntityType<com.jams.relicforge.horde.ThrownNoisemaker>> THROWN_NOISEMAKER = ENTITIES.register("thrown_noisemaker",
            () -> EntityType.Builder.<com.jams.relicforge.horde.ThrownNoisemaker>of(com.jams.relicforge.horde.ThrownNoisemaker::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build("thrown_noisemaker"));
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.ThrownFlask>> THROWN_FLASK = ENTITIES.register("thrown_flask",
            () -> EntityType.Builder.<com.jams.relicforge.entity.ThrownFlask>of(com.jams.relicforge.entity.ThrownFlask::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(RelicForge.id("thrown_flask").toString()));

    /** A thrown sundry packet (sundries): bursts into its relic's shape where it lands. */
    public static final RegistryObject<EntityType<com.jams.relicforge.sundry.ThrownSundry>> THROWN_SUNDRY = ENTITIES.register("thrown_sundry",
            () -> EntityType.Builder.<com.jams.relicforge.sundry.ThrownSundry>of(com.jams.relicforge.sundry.ThrownSundry::new, MobCategory.MISC)
                    .sized(0.3f, 0.3f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build(RelicForge.id("thrown_sundry").toString()));

    /** A Blight Sovereign (part 2, step 2): sized for a start, each one's real size from its host and strain. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightSovereign>> BLIGHT_SOVEREIGN = ENTITIES.register("blight_sovereign",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightSovereign>of(com.jams.relicforge.entity.BlightSovereign::new, MobCategory.MONSTER)
                    .sized(3f, 8f)
                    .fireImmune()
                    .clientTrackingRange(16)
                    .build(RelicForge.id("blight_sovereign").toString()));

    /** An Annex Construct (part 5, step 4c): its real size is its grown body; this box is a start. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.AnnexConstruct>> ANNEX_CONSTRUCT = ENTITIES.register("annex_construct",
            () -> EntityType.Builder.<com.jams.relicforge.entity.AnnexConstruct>of(com.jams.relicforge.entity.AnnexConstruct::new, MobCategory.MONSTER)
                    .sized(1.5f, 2f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("annex_construct").toString()));

    /** The Leviathan (Abyss step 5): the Abyss's Department Head; its real reach is its links' hitboxes, this box is its head. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Leviathan>> LEVIATHAN = ENTITIES.register("leviathan",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Leviathan>of(com.jams.relicforge.entity.Leviathan::new, MobCategory.MONSTER)
                    .sized(4f, 4f)
                    .fireImmune()
                    .clientTrackingRange(16)
                    .updateInterval(1) // every tick: its links follow its head, and its hitboxes with them
                    .build(RelicForge.id("leviathan").toString()));

    /** A Blight Hegemon (part 3, step 2): its real reach is its posed parts; this box is only its middle. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightHegemon>> BLIGHT_HEGEMON = ENTITIES.register("blight_hegemon",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightHegemon>of(com.jams.relicforge.entity.BlightHegemon::new, MobCategory.MONSTER)
                    .sized(2f, 2f)
                    .fireImmune()
                    .clientTrackingRange(20)
                    .updateInterval(1) // every tick: its posed parts follow its body closely, and its hitboxes with them
                    .build(RelicForge.id("blight_hegemon").toString()));

    /** A Hegemon's bud out on a Recursion (rf263): a small construct of the bud's own subtree. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.HegemonBud>> HEGEMON_BUD = ENTITIES.register("hegemon_bud",
            () -> EntityType.Builder.<com.jams.relicforge.entity.HegemonBud>of(com.jams.relicforge.entity.HegemonBud::new, MobCategory.MONSTER)
                    .sized(0.9f, 0.9f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("hegemon_bud").toString()));

    /** A Tender (rf211, the Works step 3): half a block across, folded flat in the Hive's walls until there's work. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightTender>> BLIGHT_TENDER = ENTITIES.register("blight_tender",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightTender>of(com.jams.relicforge.entity.BlightTender::new, MobCategory.MONSTER)
                    .sized(0.5f, 0.4f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("blight_tender").toString()));

    /** A construct (rf211): six or more Lancets folded into one Warden-sized body. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightConstruct>> BLIGHT_CONSTRUCT = ENTITIES.register("blight_construct",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightConstruct>of(com.jams.relicforge.entity.BlightConstruct::new, MobCategory.MONSTER)
                    .sized(0.9f, 2.9f)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .build(RelicForge.id("blight_construct").toString()));

    /** A sentry (rf214, the Works step 4): a lit core in two rings, printed at the Apex's gallery ports. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightSentry>> BLIGHT_SENTRY = ENTITIES.register("blight_sentry",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightSentry>of(com.jams.relicforge.entity.BlightSentry::new, MobCategory.MONSTER)
                    .sized(0.7f, 0.7f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(RelicForge.id("blight_sentry").toString()));

    /** A mortar's shard (rf214): lobbed in a fixed arc, a ring of light where it lands. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightShard>> BLIGHT_SHARD = ENTITIES.register("blight_shard",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightShard>of(com.jams.relicforge.entity.BlightShard::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f)
                    .noSave()
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .build(RelicForge.id("blight_shard").toString()));

    /** A pulse along a conduit (rf216): a collar of light sliding along the pipe, now and then with a block in it. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightFlow>> BLIGHT_FLOW = ENTITIES.register("blight_flow",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightFlow>of(com.jams.relicforge.entity.BlightFlow::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .noSave()
                    .fireImmune()
                    .clientTrackingRange(6)
                    .updateInterval(40)
                    .build(RelicForge.id("blight_flow").toString()));

    /** A printed copy of a player who died in a territory (rf219): walks their routes, mines where they mined. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightCopy>> BLIGHT_COPY = ENTITIES.register("blight_copy",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightCopy>of(com.jams.relicforge.entity.BlightCopy::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("blight_copy").toString()));

    /** The Bargainer (rf232): a wanderer trading for ichor, with his book of the big contracts. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Bargainer>> BARGAINER = ENTITIES.register("bargainer",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Bargainer>of(com.jams.relicforge.entity.Bargainer::new, MobCategory.CREATURE)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("bargainer").toString()));

    /** An echo of a villager in a taken village (rf221): a lattice silhouette keeping their routine. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightEcho>> BLIGHT_ECHO = ENTITIES.register("blight_echo",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightEcho>of(com.jams.relicforge.entity.BlightEcho::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .noSave()
                    .clientTrackingRange(8)
                    .build(RelicForge.id("blight_echo").toString()));

    /** A creature taken apart over a Siphon's bore (rf219): drawn as an exploded diagram, its pieces filed away. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightRendering>> BLIGHT_RENDERING = ENTITIES.register("blight_rendering",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightRendering>of(com.jams.relicforge.entity.BlightRendering::new, MobCategory.MISC)
                    .sized(1f, 2f)
                    .noSave()
                    .fireImmune()
                    .clientTrackingRange(6)
                    .updateInterval(100)
                    .build(RelicForge.id("blight_rendering").toString()));

    /** A tether post's filament (rf214): roots whoever it holds until its knot is struck. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.BlightFilament>> BLIGHT_FILAMENT = ENTITIES.register("blight_filament",
            () -> EntityType.Builder.<com.jams.relicforge.entity.BlightFilament>of(com.jams.relicforge.entity.BlightFilament::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .noSave()
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build(RelicForge.id("blight_filament").toString()));

    /** A double of a player, fighting beside them for a while (rf126, the Doppelganger set piece). */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.Doppelganger>> DOPPELGANGER = ENTITIES.register("doppelganger",
            () -> EntityType.Builder.<com.jams.relicforge.entity.Doppelganger>of(com.jams.relicforge.entity.Doppelganger::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(10)
                    .build(RelicForge.id("doppelganger").toString()));

    /** A Manifest spirit (the Manifest cornerstone): floats at its owner's shoulder and fights with them. */
    public static final RegistryObject<EntityType<com.jams.relicforge.entity.ManifestSpirit>> MANIFEST_SPIRIT = ENTITIES.register("manifest_spirit",
            () -> EntityType.Builder.<com.jams.relicforge.entity.ManifestSpirit>of(com.jams.relicforge.entity.ManifestSpirit::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build(RelicForge.id("manifest_spirit").toString()));

    /** rf511: a knot holding a boss's phase ward up (fight.WardKnot). */
    public static final RegistryObject<EntityType<com.jams.relicforge.fight.WardKnot>> WARD_KNOT = ENTITIES.register("ward_knot",
            () -> EntityType.Builder.<com.jams.relicforge.fight.WardKnot>of(com.jams.relicforge.fight.WardKnot::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .build(RelicForge.id("ward_knot").toString()));

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
    public static final class Events {
        private Events() {}

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void attributes(net.minecraftforge.event.entity.EntityAttributeCreationEvent event) {
            event.put(FACSIMILE.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(SUNKEN_FACSIMILE.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(WINGED_FACSIMILE.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(MUTANT_FACSIMILE.get(), com.jams.relicforge.entity.MutantFacsimile.createAttributes().build());
            event.put(DEPARTMENT_HEAD.get(), com.jams.relicforge.entity.DepartmentHead.createAttributes().build());
            event.put(WARD_KNOT.get(), com.jams.relicforge.fight.WardKnot.createAttributes().build());
            event.put(LEVIATHAN.get(), com.jams.relicforge.entity.Leviathan.createAttributes().build());
            event.put(BLIGHT_SOVEREIGN.get(), com.jams.relicforge.entity.BlightSovereign.createAttributes().build());
            event.put(BLIGHT_HEGEMON.get(), com.jams.relicforge.entity.BlightHegemon.createAttributes().build());
            event.put(ANNEX_CONSTRUCT.get(), com.jams.relicforge.entity.AnnexConstruct.createAttributes().build());
            event.put(MIMIC_FACSIMILE.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(BLOOMED.get(), com.jams.relicforge.entity.Facsimile.createAttributes().build());
            event.put(BLOOMED_PROXY.get(), com.jams.relicforge.entity.BloomedProxy.createAttributes().build());
            event.put(RISEN_COPY.get(), com.jams.relicforge.entity.RisenCopy.createAttributes().build());
            event.put(BLIGHT_TENDER.get(), com.jams.relicforge.entity.BlightTender.createAttributes().build());
            event.put(HEGEMON_BUD.get(), com.jams.relicforge.entity.HegemonBud.createAttributes().build());
            event.put(BLIGHT_COPY.get(), com.jams.relicforge.entity.BlightCopy.createAttributes().build());
            event.put(BLIGHT_ECHO.get(), com.jams.relicforge.entity.BlightEcho.createAttributes().build());
            event.put(BARGAINER.get(), com.jams.relicforge.entity.Bargainer.createAttributes().build());
            event.put(BLIGHT_CONSTRUCT.get(), com.jams.relicforge.entity.BlightConstruct.createAttributes().build());
            event.put(BLIGHT_SENTRY.get(), com.jams.relicforge.entity.BlightSentry.createAttributes().build());
            event.put(DOPPELGANGER.get(), com.jams.relicforge.entity.Doppelganger.createAttributes().build());
            event.put(MANIFEST_SPIRIT.get(), com.jams.relicforge.entity.ManifestSpirit.createAttributes().build());
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void spawnPlacements(net.minecraftforge.event.entity.SpawnPlacementRegisterEvent event) {
            event.register(FACSIMILE.get(), net.minecraft.world.entity.SpawnPlacements.Type.ON_GROUND,
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    com.jams.relicforge.entity.Facsimile::checkSpawnRules,
                    net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
            event.register(SUNKEN_FACSIMILE.get(), net.minecraft.world.entity.SpawnPlacements.Type.IN_WATER,
                    net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR,
                    com.jams.relicforge.entity.Facsimile::checkSunkenSpawnRules,
                    net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
            event.register(WINGED_FACSIMILE.get(), net.minecraft.world.entity.SpawnPlacements.Type.ON_GROUND,
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    com.jams.relicforge.entity.Facsimile::checkWingedSpawnRules,
                    net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
            event.register(MIMIC_FACSIMILE.get(), net.minecraft.world.entity.SpawnPlacements.Type.ON_GROUND,
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    com.jams.relicforge.entity.MimicFacsimile::checkMimicSpawnRules,
                    net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
    }
}
