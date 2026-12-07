package com.jams.relicforge;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModCreativeTabs;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.registry.ModLootModifiers;
import com.jams.relicforge.registry.ModMenus;
import com.jams.relicforge.registry.ModParticles;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Entry point. Layout:
 *  core/      pure Java, no Minecraft: genomes, generation, fusion, forge evaluation (unit tested)
 *  registry/  DeferredRegisters and data keys
 *  item/      the Relic and Shard items and their NBT forms
 *  loot/      the global loot modifier that drops relics and shards
 *  variant/   the variant health layer
 *  spatial/   the Spatial Core capability: ten slots, Mana, Stamina, casting state
 *  cast/      server-side casting: targeting, payloads, placeholder visuals
 *  effect/    the effect runtime: afflictions, motifs, terrain, the task scheduler
 *  entity/    relic projectiles and the Facsimile
 *  bearer/    relic-bearing mobs: the capability, spawning, the casting goal
 *  block/     conjured terrain and the forge station
 *  menu/      container menus (forge station)
 *  network/   packets between client and server
 *  command/   /relicforge debug commands
 *  config/    the server config (Backrooms entry, the Annex, spawn rates) for server admins
 *  dimension/ our dimensions and portal-less travel to and from them (shared)
 *  realm/     fold realms: pocket space taken from the world (rf58)
 *  summon/    necromancy: thralls, remains and the ossuary (rf58)
 *  client/    client-only rendering
 */
@Mod(RelicForge.MODID)
public class RelicForge {
    public static final String MODID = "relicforge";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RelicForge(FMLJavaModLoadingContext context) {
        IEventBus modBus = context.getModEventBus();
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModEntities.ENTITIES.register(modBus);
        com.jams.relicforge.archivist.fight.FightRegistry.register(modBus); // the Archivist finale: Act 1 and the Godbox
        com.jams.relicforge.exo.ExoRegistry.register(modBus); // the Exosuit cornerstone: modules and schematics
        com.jams.relicforge.interstice.IntersticeRegistry.register(modBus); // the End as the Interstice: Strands, Seams, Stitches
        com.jams.relicforge.grove.GroveContent.register(modBus); // cornerstone: the Grove's plants
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        com.jams.relicforge.compat.create.CreateCompat.registries(modBus); // Create integration: the Governor Shaft, only with Create
        com.jams.relicforge.registry.ModVillagers.POI_TYPES.register(modBus); // rf228: the Ledger board's Warden
        com.jams.relicforge.registry.ModVillagers.PROFESSIONS.register(modBus);
        ModMenus.MENUS.register(modBus);
        ModLootModifiers.LOOT_MODIFIERS.register(modBus);
        ModLootModifiers.LOOT_FUNCTIONS.register(modBus);
        com.jams.relicforge.registry.ModRecipes.SERIALIZERS.register(modBus); // Runeworks: grit smelting
        com.jams.relicforge.registry.ModFluids.TYPES.register(modBus); // Runeworks step 3: molten metal, brew
        com.jams.relicforge.registry.ModFluids.FLUIDS.register(modBus);
        ModParticles.PARTICLES.register(modBus);
        com.jams.relicforge.registry.ModSounds.SOUNDS.register(modBus); // rf252: the forms' sounds
        ModAttributes.ATTRIBUTES.register(modBus);
        com.jams.relicforge.registry.ModEffects.EFFECTS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        com.jams.relicforge.archivist.writing.WritingRegistry.register(modBus); // the Archivist finale's rewards: Ink, Vellum, trophies
        com.jams.relicforge.dimension.ModDimensions.CHUNK_GENERATORS.register(modBus);
        java.util.Objects.requireNonNull(com.jams.relicforge.transcend.FallenLadderFeature.FALLEN_LADDER); // Transcendent's ruins, on the same register
        com.jams.relicforge.dome.DomeWallFeature.FEATURES.register(modBus); // rf333: the dome's wall
        com.jams.relicforge.plenum.PlenumRegistry.register(modBus); // Nether expansion step 1: the Plenum's Mains
        com.jams.relicforge.secret.lab.LabRegistry.register(modBus); // the Research Floor's alien lab (step 1)
        ModNetwork.register();
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e) -> com.jams.relicforge.compat.DistantHorizonsCompat.init()); // rf341
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(com.jams.relicforge.compat.create.CreateCompat::init)); // Create integration
        com.jams.relicforge.rank.SingularMythics.init(); // rf124: the singular-Mythics game rule
        com.jams.relicforge.blight.Blight.init(); // the Blight's spread game rule
        com.jams.relicforge.plague.ContagionService.init(); // cornerstone 20: whether plagues reach players and villagers
        com.jams.relicforge.swarm.SwarmService.init(); // the Swarm cornerstone's spreading game rule
        com.jams.relicforge.effect.SkyWorks.init(); // rf218: the sky powers' game rule
        com.jams.relicforge.realm.RealmService.init(); // registers the pocket dimension's keeper with DimensionTravel
        com.jams.relicforge.backrooms.Backrooms.init(); // the Backrooms generator and keeper
        com.jams.relicforge.blight.annex.Breaches.init(); // the Annex's generator and keeper (part 5)
        com.jams.relicforge.rune.WorksRuntime.init(); // Runeworks: Anchors' chunk tickets
        com.jams.relicforge.rune.Demesnes.init(); // rf412: the demesne dimension's keeper
        com.jams.relicforge.archivist.beyond.BeyondContent.init(); // Archivist Act 2: the dark between's generator, blocks, tenders, keeper
        com.jams.relicforge.archivist.setpieces.SetPieceContent.init(); // Archivist Act 3: the Archivist's near parts, falling ground
        com.jams.relicforge.archivist.inside.InsideContent.init(); // inside the Archivist: ring one's generator, keeper and boarding seat
        com.jams.relicforge.clay.ClayContent.init(); // the Clay Art cornerstone's clay figures
        context.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT)
            com.jams.relicforge.client.ui.SettingsScreen.register(context); // plan 08: the Mods list's Config button
        context.registerConfig(ModConfig.Type.SERVER, com.jams.relicforge.config.ServerConfig.SPEC); // per world: Backrooms, Annex, spawning
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
