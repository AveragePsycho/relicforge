package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModMenus;
import com.jams.relicforge.registry.ModParticles;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-side registration: renderers, colours and the forge station screen. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientRegistration {
    private ClientRegistration() {}

    /** Projectiles get a glowing core and ribbon trail; their particles come from RelicVfx.trail. */
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        if (com.jams.relicforge.compat.create.CreateCompat.installed()) com.jams.relicforge.compat.create.client.CreateKineticsClient.renderers(event); // the Governor Shaft
        event.registerEntityRenderer(ModEntities.RELIC_PROJECTILE.get(), com.jams.relicforge.client.vfx.RelicProjectileRenderer::new);
        event.registerEntityRenderer(ModEntities.FACSIMILE.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.SUNKEN_FACSIMILE.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.WINGED_FACSIMILE.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.BLOOMED.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.BLOOMED_PROXY.get(), NoopRenderer::new);   // W4: the crowd draws the body
        event.registerEntityRenderer(ModEntities.RISEN_COPY.get(), com.jams.relicforge.client.bloom.RisenCopyRenderer::new);
        event.registerEntityRenderer(ModEntities.MUTANT_FACSIMILE.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.DEPARTMENT_HEAD.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.WARD_KNOT.get(), com.jams.relicforge.client.fight.WardKnotRenderer::new);
        event.registerEntityRenderer(ModEntities.LEVIATHAN.get(), com.jams.relicforge.client.backrooms.LeviathanRenderer::new);
        event.registerEntityRenderer(ModEntities.MIMIC_FACSIMILE.get(), com.jams.relicforge.client.facsimile.FacsimileRenderer::new);
        event.registerEntityRenderer(ModEntities.FACSIMILE_SPIT.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_RESIN.get(), com.jams.relicforge.client.blight.BlightResinRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_SOVEREIGN.get(), com.jams.relicforge.client.blight.SovereignRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_HEGEMON.get(), com.jams.relicforge.client.blight.HegemonRenderer::new);
        event.registerEntityRenderer(ModEntities.ANNEX_CONSTRUCT.get(), com.jams.relicforge.client.blight.AnnexConstructRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_TENDER.get(), com.jams.relicforge.client.blight.TenderRenderer::new);
        // Also here (2026-12-07): the photo booth found thread_tender without a renderer at runtime although
        // ThreadTenderRenderer.ModEvents registers it; drawing one crashed the client. Registering twice is harmless.
        event.registerEntityRenderer(com.jams.relicforge.archivist.beyond.BeyondContent.TENDER.get(),
                com.jams.relicforge.client.archivist.beyond.ThreadTenderRenderer::new);
        event.registerEntityRenderer(ModEntities.HEGEMON_BUD.get(), com.jams.relicforge.client.blight.HegemonBudRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_CONSTRUCT.get(), com.jams.relicforge.client.blight.ConstructRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_SENTRY.get(), com.jams.relicforge.client.blight.SentryRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_SHARD.get(), com.jams.relicforge.client.blight.ShardRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_FLOW.get(), com.jams.relicforge.client.blight.FlowRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_RENDERING.get(), com.jams.relicforge.client.blight.RenderingRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_COPY.get(), com.jams.relicforge.client.blight.CopyRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_ECHO.get(), com.jams.relicforge.client.blight.EchoRenderer::new);
        event.registerEntityRenderer(ModEntities.BARGAINER.get(), com.jams.relicforge.client.blight.BargainerRenderer::new);
        event.registerEntityRenderer(ModEntities.BLIGHT_FILAMENT.get(), com.jams.relicforge.client.blight.FilamentRenderer::new);
        event.registerEntityRenderer(ModEntities.THROWN_FLASK.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.THROWN_NOISEMAKER.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.THROWN_SUNDRY.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.DOPPELGANGER.get(), com.jams.relicforge.client.DoppelgangerRenderer::new); // rf126
        event.registerEntityRenderer(ModEntities.MANIFEST_SPIRIT.get(), com.jams.relicforge.client.ManifestSpiritRenderer::new);
        // Quicksand (rf97d): drawn as the block it was, slumped and wet.
        // rf750 (forging rework): what the shelves, casting tables and Soul Fonts hold.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.SHELF.get(), com.jams.relicforge.client.workshop.HeldItemsRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.PARTS_RACK.get(), com.jams.relicforge.client.workshop.HeldItemsRenderer::new);
        // Plan 01 (living blocks): moving parts of the workshop's blocks (the part blocks and the station cores).
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.LIVING.get(), com.jams.relicforge.client.living.LivingRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.FOLD_MEMBRANE.get(), FoldMembraneRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.WORKSHOP_STATION.get(), com.jams.relicforge.client.living.LivingRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.CASTING_TABLE.get(), com.jams.relicforge.client.workshop.HeldItemsRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.SOUL_FONT.get(), com.jams.relicforge.client.workshop.HeldItemsRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.KILN_TANK.get(), com.jams.relicforge.client.workshop.KilnTankRenderer::new); // rf779d
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.QUICKSAND.get(),
                com.jams.relicforge.client.vfx.Sand.Renderer::new);
        // Vault dungeons step 2: a protected block's ghost, drawn as the block it was, pale and see-through.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.PRESERVED_GHOST.get(),
                com.jams.relicforge.client.conserve.PreservedGhostRenderer::new);
        // Secrets step 1: a region plaque, its wall and both faces' split-flap codes.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.REGION_PLAQUE.get(),
                com.jams.relicforge.client.backrooms.RegionPlaqueRenderer::new);
        // rf667: the Rosetta signage.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.HOUSE_SIGN.get(),
                com.jams.relicforge.client.secret.HouseSignRenderer::new);
        // Secrets step 6: a House Script notice's line.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.CLUE.get(),
                com.jams.relicforge.client.secret.ClueNoticeRenderer::new);
        // Secrets step 3: an Incident Board's pinned cards and red thread on its cork.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.INCIDENT_BOARD.get(),
                com.jams.relicforge.client.secret.IncidentBoardRenderer::new);
        // The Blight's rotors (rf205): the ring turns.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.HEGEMON_MODEL.get(),
                com.jams.relicforge.client.blight.ModelRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.BLIGHT_ROTOR.get(),
                com.jams.relicforge.client.blight.RotorRenderer::new);
        // The defences (rf214): the Ward's beams, the turrets' heads.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.BLIGHT_WARD.get(),
                com.jams.relicforge.client.blight.WardRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.BLIGHT_SPECIMEN.get(),
                com.jams.relicforge.client.blight.SpecimenRenderer::new);
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.BLIGHT_TURRET.get(),
                com.jams.relicforge.client.blight.TurretRenderer::new);
        // Create integration: the flange on a Coupling's coupled faces.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.COUPLING.get(),
                com.jams.relicforge.client.coupling.CouplingRenderer::new);
        // A Hold window (E2): the Annex through the pane.
        event.registerBlockEntityRenderer(com.jams.relicforge.registry.ModBlockEntities.BLIGHT_WINDOW.get(),
                com.jams.relicforge.client.blight.HoldWindowRenderer::new);
    }

    /**
     * Spikes take the colour of the element that raised them. Walls and ramparts aren't tinted (rf82): each
     * element has its own material, colour and all (tools/gen_conjured_blocks.py).
     */
    /** The Blight's veins draw joined to their neighbours (rf194): every vein state's model is wrapped. */
    @SubscribeEvent
    public static void wrapVeinModels(net.minecraftforge.client.event.ModelEvent.ModifyBakingResult event) {
        for (var state : ModBlocks.BLIGHT_VEIN.get().getStateDefinition().getPossibleStates()) {
            var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
            var model = event.getModels().get(key);
            if (model != null) event.getModels().put(key, new com.jams.relicforge.client.blight.VeinModel(model));
        }
        // rf205: connected plating, chitin drawn larger than a block, and glyph plates picking their glyph from their position.
        tile(event, ModBlocks.BLIGHT_PLATING.get(), com.jams.relicforge.client.blight.TiledModel.Mode.CONNECTED, 4);
        tile(event, ModBlocks.BLIGHT_CHITIN.get(), com.jams.relicforge.client.blight.TiledModel.Mode.LARGE, 2);
        tile(event, ModBlocks.BLIGHT_GLYPH.get(), com.jams.relicforge.client.blight.TiledModel.Mode.GLYPH, 4);
        // Create integration: a Coupling draws as the stone it holds.
        for (var state : ModBlocks.COUPLING.get().getStateDefinition().getPossibleStates()) {
            var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
            var model = event.getModels().get(key);
            if (model != null) event.getModels().put(key, new com.jams.relicforge.client.coupling.CouplingModel(model));
        }
        // rf252: a conjured item draws its relic's own form model when the form, written as data, has one.
        com.jams.relicforge.client.form.FormModels.wrap(event);
        // Assemblies step 3b: a forged piece draws from its core and the fittings it carries.
        com.jams.relicforge.client.workshop.ComposedModels.wrap(event);
        com.jams.relicforge.client.gun.GunModels.wrap(event); // Assemblies 4c: guns drawn from their parts
        com.jams.relicforge.client.workshop.WorkpieceModels.wrap(event); // workshop guidance T1/T3: a cast in its kind's shape
        // Bloom v3: the particulate film, drawn from one world-wide speck field blended across its neighbours.
        var films = new java.util.IdentityHashMap<net.minecraft.client.resources.model.BakedModel, net.minecraft.client.resources.model.BakedModel>();
        for (var state : com.jams.relicforge.bloom.dress.BloomBlocks.FILM.get().getStateDefinition().getPossibleStates()) {
            var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
            var model = event.getModels().get(key);
            if (model != null) event.getModels().put(key, films.computeIfAbsent(model, com.jams.relicforge.client.bloom.FilmModel::new));
        }
    }

    private static void tile(net.minecraftforge.client.event.ModelEvent.ModifyBakingResult event, net.minecraft.world.level.block.Block block,
                             com.jams.relicforge.client.blight.TiledModel.Mode mode, int cells) {
        var wrapped = new java.util.IdentityHashMap<net.minecraft.client.resources.model.BakedModel, net.minecraft.client.resources.model.BakedModel>();
        for (var state : block.getStateDefinition().getPossibleStates()) {
            var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
            var model = event.getModels().get(key);
            if (model != null) event.getModels().put(key, wrapped.computeIfAbsent(model, m -> new com.jams.relicforge.client.blight.TiledModel(m, mode, cells)));
        }
    }

    /** Workshop guidance T3: the Traveller card in a workpiece's tooltip. */
    @SubscribeEvent
    public static void registerTooltipCards(net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(com.jams.relicforge.item.TravellerTooltip.class, com.jams.relicforge.client.workshop.TravellerCard::new);
    }

    /** rf205: the rotor's turning ring is a model of its own. */
    @SubscribeEvent
    public static void registerAdditionalModels(net.minecraftforge.client.event.ModelEvent.RegisterAdditional event) {
        event.register(com.jams.relicforge.client.blight.RotorRenderer.RING);
        com.jams.relicforge.client.living.LivingRenderer.register(event); // plan 01: living blocks' moving parts
        com.jams.relicforge.client.form.FormModels.register(event); // rf252: the forms written as data
        com.jams.relicforge.client.workshop.ComposedModels.register(event); // Assemblies 3b: cores and fittings
        com.jams.relicforge.client.gun.GunModels.register(event); // Assemblies 4c: gun parts and frames
        com.jams.relicforge.client.workshop.WorkpieceModels.register(event); // workshop guidance: sprue and Traveller

    }

    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tintIndex) -> ElementStyle.ofIndex(state.getValue(RelicSpikeBlock.ELEMENT)).color(),
                ModBlocks.RELIC_SPIKE.get());
        // The forge workshop: metal trim in the tier's colour.
        event.register((state, level, pos, tintIndex) -> tintIndex != 0 || !state.hasProperty(com.jams.relicforge.block.StationTier.PROPERTY) ? -1
                        : state.getValue(com.jams.relicforge.block.StationTier.PROPERTY).color(),
                ModBlocks.workshop().toArray(net.minecraft.world.level.block.Block[]::new));
        // The Blight's blocks: their lit parts (tint 0) in the Hive's colour.
        event.register((state, level, pos, tintIndex) -> tintIndex != 0 ? -1 : com.jams.relicforge.blight.block.BlightBlocks.colour(state),
                ModBlocks.BLIGHT_HEART.get(), ModBlocks.BLIGHT_COMB.get(), ModBlocks.BLIGHT_VEIN.get(), ModBlocks.BLIGHT_COCOON.get(),
                ModBlocks.BLIGHT_SEAL.get(), ModBlocks.BLIGHT_KNOT.get(), ModBlocks.BLIGHT_LATTICE.get(), ModBlocks.BLIGHT_CONDUIT.get(),
                ModBlocks.BLIGHT_SUMMONS.get(), ModBlocks.BLIGHT_HEART_SEED.get());
        event.register((state, level, pos, tintIndex) -> tintIndex != 0 ? -1 : com.jams.relicforge.blight.block.BlightBlocks.colour(state),
                ModBlocks.blightAspected().toArray(net.minecraft.world.level.block.Block[]::new));
        // The Breach Gate: the seal's look in the Annex's blue.
        event.register((state, level, pos, tintIndex) -> tintIndex != 0 ? -1 : com.jams.relicforge.core.blight.Aspect.ANNEX.colour,
                ModBlocks.BREACH_GATE.get());
        // The Interstice's Stitch: the tear (tint 0) in its room's light, the staples (tint 1) in its fibre.
        event.register((state, level, pos, tintIndex) -> {
                    var room = state.getValue(com.jams.relicforge.interstice.RoomKind.PROPERTY).room();
                    return tintIndex == 0 ? room.glow : tintIndex == 1 ? room.fibre : -1;
                }, com.jams.relicforge.interstice.IntersticeRegistry.STITCH.get());
    }

    /** rf122: a metamorph relic's grafts ride every player model. */
    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer r) {
                r.addLayer(new com.jams.relicforge.client.shape.GraftLayer(r));
                r.addLayer(new com.jams.relicforge.client.rune.BodyRuneLayer<>(r));
                // The Blight's look on players too: what draws a fallen player's effigy Salvaged (rf219).
                com.jams.relicforge.client.blight.BlightLayer.insertFirst(r);
            }
        }
        // Armour and flesh awling: runes cut into any creature, and engraved on armour it wears.
        for (net.minecraft.world.entity.EntityType type : net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValues()) {
            net.minecraft.client.renderer.entity.EntityRenderer<?> renderer = event.getEntityRenderer(type);
            if (renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer r) {
                r.addLayer(new com.jams.relicforge.client.rune.BodyRuneLayer<>(r));
                // The Blight's look on any creature it has taken: first, so later layers follow its moved parts.
                com.jams.relicforge.client.blight.BlightLayer.insertFirst(r);
                // Gore: wounds and stumps on humanoids.
                com.jams.relicforge.client.gore.GoreLayer.add(r);
                // The rank glow on worn artifact armour (players, armour stands, mobs wearing it).
                if (r.getModel() instanceof net.minecraft.client.model.HumanoidModel<?>) {
                    r.addLayer(new com.jams.relicforge.client.armor.FittingArmorLayer<>(r)); // Assemblies 3c: its fittings
                    r.addLayer(new com.jams.relicforge.client.armor.ArtifactArmorGlowLayer<>(r));
                }
            }
        }
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer r) {
                r.addLayer(new com.jams.relicforge.client.armor.FittingArmorLayer<>(r));
                r.addLayer(new com.jams.relicforge.client.armor.ArtifactArmorGlowLayer<>(r));
            }
        }
    }

    /** Worn artifact armour's 3D models. */
    @SubscribeEvent
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        com.jams.relicforge.client.armor.ArtifactArmorModels.registerLayers(event);
    }

    @SubscribeEvent
    public static void registerReloadListeners(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                com.jams.relicforge.client.armor.ArtifactArmorModels.clear());
        // Support plates cache their block sprites (rf86).
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                com.jams.relicforge.client.vfx.SupportDraw.forget());
        // The advancement binder's toasts cache binder.json (rf471).
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                com.jams.relicforge.client.advancement.BinderEvents.forget());
    }

    /** Our sprites use Lodestone's particle class, so they take its colour, scale and render-type data. */
    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        for (var type : ModParticles.ALL) event.registerSpriteSet(type.get(), LodestoneWorldParticleType.Factory::new);
        // The specks suspended in water: vanilla's, but in the Abyss the colour of its dark water instead of their usual
        // violet (which read pink against the dark fog; Jams, Abyss step 3).
        event.registerSpriteSet(net.minecraft.core.particles.ParticleTypes.UNDERWATER, sprites -> {
            var vanilla = new net.minecraft.client.particle.SuspendedParticle.UnderwaterProvider(sprites);
            return (type, level, x, y, z, dx, dy, dz) -> {
                net.minecraft.client.particle.Particle p = vanilla.createParticle(type, level, x, y, z, dx, dy, dz);
                if (p != null && com.jams.relicforge.client.backrooms.AbyssClient.here(level)) {
                    float[] c = com.jams.relicforge.client.backrooms.AbyssClient.SPECKS;
                    p.setColor(c[0], c[1], c[2]);
                }
                return p;
            };
        });
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            com.jams.relicforge.client.vfx.AirDistortion.register();
            com.jams.relicforge.client.vfx.StillTimeShader.register(); // rf124
            com.jams.relicforge.client.glass.GlassShader.register(); // Looking-Glass
            com.jams.relicforge.compat.PonderCompat.setup(); // UI/UX design: Ponder scenes, when Ponder is installed
            MenuScreens.register(ModMenus.CORE.get(), CoreScreen::new);
            MenuScreens.register(ModMenus.POCKET.get(), com.jams.relicforge.client.pocket.PocketScreen::new);
            MenuScreens.register(ModMenus.ATHANOR.get(), com.jams.relicforge.client.alchemy.AthanorScreen::new);
            // Audit Q5 A (rf675): a held clock reads true in the Backrooms (their sky is fixed, so vanilla's spins), since
            // half the secrets there keep an hour.
            var clockTime = new net.minecraft.resources.ResourceLocation("time");
            var vanillaClock = net.minecraft.client.renderer.item.ItemProperties.getProperty(net.minecraft.world.item.Items.CLOCK, clockTime);
            net.minecraft.client.renderer.item.ItemProperties.register(net.minecraft.world.item.Items.CLOCK, clockTime,
                    (net.minecraft.client.renderer.item.ClampedItemPropertyFunction) (stack, level, entity, seed) -> {
                        net.minecraft.world.level.Level l = level != null ? level : entity != null ? entity.level() : null;
                        if (l == null || !com.jams.relicforge.backrooms.BackroomsLevels.is(l) && !com.jams.relicforge.secret.Sampler.is(l))
                            return vanillaClock == null ? 0f : vanillaClock.call(stack, level, entity, seed);
                        double d = net.minecraft.util.Mth.frac(l.getDayTime() / 24000.0 - 0.25);
                        double e = 0.5 - Math.cos(d * Math.PI) / 2.0;
                        return (float) ((d * 2.0 + e) / 3.0);
                    });
            // Thread D: a bloated tin's domed lid (tools/gen_city_goods.py *_bloated models).
            for (String tin : com.jams.relicforge.city.goods.CityGoods.TINS) {
                net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.city.goods.CityGoods.item(tin), RelicForge.id("bloated"),
                        (stack, level, entity, seed) -> com.jams.relicforge.city.goods.CityGoods.bloated(stack) ? 1f : 0f);
            }
            // A flask's model by its form (rf108): draught 0, splash 0.5, oil 1.
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.FLASK.get(), RelicForge.id("form"),
                    (stack, level, entity, seed) -> com.jams.relicforge.alchemy.BrewNbt.fromStack(stack)
                            .map(b -> b.form().ordinal() * 0.5f).orElse(0f));
            // A sealed flask wears its wax (rf114).
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.FLASK.get(), RelicForge.id("sealed"),
                    (stack, level, entity, seed) -> stack.getTagElement(com.jams.relicforge.alchemy.Seals.TAG) != null ? 1f : 0f);
            // rf767: a mold shows the piece it casts and a matrix its lean's channel (tools/gen_cast_molds.py): kind ordinal
            // + 1, lean index + 1 (Matrix.LEANS, then blank, then sundry), 0 for a blank mold.
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.MOLD.get(), RelicForge.id("cast"),
                    (stack, level, entity, seed) -> {
                        com.jams.relicforge.core.artifact.ArtifactKind k = com.jams.relicforge.item.MoldItem.kind(stack);
                        return k == null ? 0f : k.ordinal() + 1;
                    });
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.MATRIX.get(), RelicForge.id("cast"),
                    (stack, level, entity, seed) -> {
                        String l = com.jams.relicforge.item.MatrixItem.lean(stack);
                        int i = com.jams.relicforge.core.workshop.Matrix.LEANS.indexOf(l);
                        if (i < 0) i = com.jams.relicforge.core.workshop.Matrix.SUNDRY.equals(l) ? com.jams.relicforge.core.workshop.Matrix.LEANS.size() + 1
                                : com.jams.relicforge.core.workshop.Matrix.LEANS.size();
                        return i + 1;
                    });
            // The conjured bow draws back as you pull (frames from its model overrides); the shield raises when blocking.
            var bow = com.jams.relicforge.registry.ModItems.conjured("bow");
            net.minecraft.client.renderer.item.ItemProperties.register(bow, new net.minecraft.resources.ResourceLocation("pull"),
                    (stack, level, entity, seed) -> com.jams.relicforge.item.ConjuredBowItem.pull(stack, entity));
            net.minecraft.client.renderer.item.ItemProperties.register(bow, new net.minecraft.resources.ResourceLocation("pulling"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1f : 0f);
            // rf322: the Dowsing Compass's needle points at its last find (16 frames, tools/gen_artifact_models.py); it spins with none.
            net.minecraft.client.renderer.item.ItemProperties.register(
                    com.jams.relicforge.registry.ModItems.artifact(com.jams.relicforge.core.artifact.ArtifactKind.COMPASS),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "angle"),
                    new net.minecraft.client.renderer.item.CompassItemPropertyFunction(
                            (level, stack, entity) -> com.jams.relicforge.artifact.utility.DowsingCompass.target(stack)));
            // Assemblies step 2: a component is drawn with its own part's model (models/item/component.json overrides).
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.COMPONENT.get(),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "part"),
                    (stack, level, entity, seed) -> com.jams.relicforge.item.ComponentItem.modelIndex(stack));
            // Artifact bows draw back like vanilla's.
            var artifactBow = com.jams.relicforge.registry.ModItems.artifact(com.jams.relicforge.core.artifact.ArtifactKind.BOW);
            net.minecraft.client.renderer.item.ItemProperties.register(artifactBow, new net.minecraft.resources.ResourceLocation("pull"),
                    (stack, level, entity, seed) -> com.jams.relicforge.artifact.ArtifactBowItem.pull(stack, entity));
            net.minecraft.client.renderer.item.ItemProperties.register(artifactBow, new net.minecraft.resources.ResourceLocation("pulling"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1f : 0f);
            // rf270: a weapon grown by its Colossus stone is drawn bigger (artifact_<kind>_grown, tools/gen_artifact_models.py) ...
            for (var kind : com.jams.relicforge.core.artifact.ArtifactKind.values()) {
                if (!kind.melee() || kind.category != com.jams.relicforge.core.artifact.ArtifactCategory.WEAPON) continue;
                net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.artifact(kind),
                        new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "grown"),
                        (stack, level, entity, seed) -> com.jams.relicforge.sigil.SigilPowers.grown(stack) ? 1f : 0f);
            }
            // Sundries (S15): one wound with a Mainspring wears a winding key (models/item/sundry_<chassis>_wound.json).
            for (var sundry : com.jams.relicforge.registry.ModItems.SUNDRIES.values()) {
                net.minecraft.client.renderer.item.ItemProperties.register(sundry.get(),
                        new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "wound"),
                        (stack, level, entity, seed) -> com.jams.relicforge.sundry.SundryNbt.fromStack(stack).map(g -> g.wound() ? 1f : 0f).orElse(0f));
            }
            // A Blight-touched relic (the Annex, step 7c) wears lattice ribs (models/item/relic_touched.json, tools/gen_item_models.py).
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.RELIC.get(),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "touched"),
                    (stack, level, entity, seed) -> com.jams.relicforge.item.RelicNbt.fromStack(stack).map(g -> g.rank().hasGraft() ? 1f : 0f).orElse(0f));
            // Nether/End step 8: a boss evolution has its own look (relic_knotted 0.5, relic_ashen 1, tools/gen_item_models.py).
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.RELIC.get(),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "evolved"),
                    (stack, level, entity, seed) -> com.jams.relicforge.item.RelicNbt.fromStack(stack).map(g -> switch (com.jams.relicforge.core.rank.Evolutions.kind(g)) {
                        case com.jams.relicforge.core.rank.Evolutions.ASHEN -> 1f;
                        case com.jams.relicforge.core.rank.Evolutions.KNOTTED -> 0.5f;
                        default -> 0f;
                    }).orElse(0f));
            // Polish P10: a Ravenous Edge grows a stage per open branch (models/item/relic_ravenous_N.json, tools/gen_item_models.py).
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.RELIC.get(),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "ravenous"),
                    (stack, level, entity, seed) -> {
                        var tag = stack.getTag();
                        if (tag == null || !tag.contains(com.jams.relicforge.ravenous.RavenousService.TAG)) return 0f;
                        int open = com.jams.relicforge.core.ravenous.Hunger.fromJson(tag.getString(com.jams.relicforge.ravenous.RavenousService.TAG)).open().size();
                        return Math.min(5, open) / 5f;
                    });
            // ... and a Blighted sigil stone has its own lattice-seamed model.
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.SIGIL_STONE.get(),
                    new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "blighted"),
                    (stack, level, entity, seed) -> com.jams.relicforge.sigil.SigilStoneItem.blighted(stack));
            // Artifact armour icons by class (models/item/artifact_<slot>_<class>_<rank>.json, tools/gen_armor_model.py): 0 unmade, then ArmorClass order from 1 ...
            for (var kind : com.jams.relicforge.core.artifact.ArtifactKind.of(com.jams.relicforge.core.artifact.ArtifactCategory.ARMOR)) {
                net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.artifact(kind),
                        new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "armor_class"), (stack, level, entity, seed) -> {
                            var cls = com.jams.relicforge.artifact.ArtifactArmorItem.armorClass(stack);
                            return cls == null ? 0f : cls.ordinal() + 1;
                        });
                // ... and by rank (Rarity order from 0): each class and rank has its own model, its trim lit to match.
                net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.artifact(kind),
                        new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "rank"), (stack, level, entity, seed) ->
                                com.jams.relicforge.artifact.ArtifactNbt.fromStack(stack).map(g -> (float) g.rarity().ordinal()).orElse(0f));
            }
            net.minecraft.client.renderer.item.ItemProperties.register(com.jams.relicforge.registry.ModItems.conjured("shield"),
                    new net.minecraft.resources.ResourceLocation("blocking"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1f : 0f);
            // Workshop blocks in hand pick their tier's model (0 crude, 1 tempered, 2 resonant) from BlockStateTag.
            for (var block : com.jams.relicforge.registry.ModBlocks.workshop()) {
                net.minecraft.client.renderer.item.ItemProperties.register(block.asItem(),
                        new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, "tier"),
                        (stack, level, entity, seed) -> {
                            var tag = stack.getTagElement("BlockStateTag");
                            String tier = tag == null ? "" : tag.getString("tier");
                            for (var t : com.jams.relicforge.block.StationTier.values()) {
                                if (t.getSerializedName().equals(tier)) return t.ordinal();
                            }
                            return 0f;
                        });
            }
        });
    }
}
