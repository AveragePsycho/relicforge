package com.jams.relicforge.data;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.network.AxisSyncPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Loads the axis pools from datapacks: every {@code data/<namespace>/relicforge/<axis>/*.json}
 * and {@code data/<namespace>/relicforge/synergies/*.json} (see core.data.PoolLoader for the
 * format), and the Facsimile's parts under {@code relicforge/facsimile/} (core.facsimile.BodyPool), and the artifacts under {@code relicforge/artifact/} (core.artifact.ArtifactPool). The mod's own content ships the same way, so a pack can override or disable any of it.
 * After a load the files are sent to every client, which rebuilds the same pool (names,
 * explanations and cast numbers are worked out on both sides).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AxisDataLoader extends SimplePreparableReloadListener<List<PoolLoader.RawFile>> {
    public static final String ROOT = "relicforge";

    /** The files behind the live pool, for syncing to players who join later. */
    private static volatile List<PoolLoader.RawFile> current = List.of();

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new AxisDataLoader());
    }

    @Override
    protected List<PoolLoader.RawFile> prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Map<ResourceLocation, net.minecraft.server.packs.resources.Resource> found =
                manager.listResources(ROOT, rl -> rl.getPath().endsWith(".json"));
        found.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> {
                    ResourceLocation rl = e.getKey();
                    try (BufferedReader r = e.getValue().openAsReader()) {
                        String text = r.lines().collect(Collectors.joining("\n"));
                        if (text.length() > AxisSyncPacket.MAX_FILE_CHARS) {
                            RelicForge.LOGGER.error("Relic data {} is too large ({} characters); skipped", rl, text.length());
                            return;
                        }
                        files.add(new PoolLoader.RawFile(rl.getNamespace(), rl.getPath().substring(ROOT.length() + 1), text));
                    } catch (IOException ex) {
                        RelicForge.LOGGER.error("Couldn't read relic data {}: {}", rl, ex.toString());
                    }
                });
        return files;
    }

    @Override
    protected void apply(List<PoolLoader.RawFile> files, ResourceManager manager, ProfilerFiller profiler) {
        if (applyFiles(files, "datapacks")) current = List.copyOf(files);
    }

    /** The game's registries, for the ids relic data names (rf246): an unknown item or creature is refused at load. */
    private static final com.jams.relicforge.core.data.KnownIds REGISTRIES = (kind, id) -> {
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (rl == null) return false;
        return switch (kind) {
            case ITEM -> net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(rl);
            case BLOCK -> net.minecraftforge.registries.ForgeRegistries.BLOCKS.containsKey(rl);
            case ENTITY -> net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.containsKey(rl);
            case ENCHANTMENT -> net.minecraftforge.registries.ForgeRegistries.ENCHANTMENTS.containsKey(rl);
        };
    };

    /** Builds and installs the pool; keeps the old one if the new one can't roll a relic. Shared with the client. */
    public static boolean applyFiles(List<PoolLoader.RawFile> files, String from) {
        // The Facsimile's parts ride along in the same files (relicforge/facsimile/...).
        com.jams.relicforge.core.facsimile.BodyPool.Result bodies = com.jams.relicforge.core.facsimile.BodyPool.load(files);
        for (String error : bodies.errors()) RelicForge.LOGGER.error("Facsimile part error: {}", error);
        if (bodies.pool().complete()) {
            RelicContent.installBodies(bodies.pool());
            RelicForge.LOGGER.info("Loaded {} Facsimile parts from {}", bodies.pool().size(), from);
        } else {
            RelicForge.LOGGER.error("Facsimile parts from {} are missing a plan, torso, head, skin, gait or quirk; keeping the previous set", from);
        }
        // Artifacts too (relicforge/artifact/...).
        com.jams.relicforge.core.artifact.ArtifactPool.Result artifacts = com.jams.relicforge.core.artifact.ArtifactPool.load(files);
        for (String error : artifacts.errors()) RelicForge.LOGGER.error("Artifact data error: {}", error);
        if (!artifacts.pool().isEmpty()) {
            RelicContent.installArtifacts(artifacts.pool());
            RelicForge.LOGGER.info("Loaded {} artifact entries from {}", artifacts.pool().size(), from);
        } else {
            RelicForge.LOGGER.error("Artifact data from {} has no bases or materials; keeping the previous set", from);
        }
        PoolLoader.Result result = PoolLoader.load(files, REGISTRIES);
        for (String error : result.errors()) RelicForge.LOGGER.error("Relic data error: {}", error);
        if (result.pool().entries(AxisType.DELIVERY).isEmpty() || result.pool().entries(AxisType.PAYLOAD).isEmpty()
                || result.pool().entries(AxisType.ELEMENT).isEmpty()) {
            RelicForge.LOGGER.error("Relic data from {} has no deliveries, payloads or elements; keeping the previous pool", from);
            return false;
        }
        // Sundries (design v2.1): set pieces (relicforge/sundry/*.json) and entry lines saying what a sundry may roll.
        for (String error : com.jams.relicforge.sundry.Sundries.install(files)) RelicForge.LOGGER.error("Sundry data error: {}", error);
        // Signature rites (rf58): datapack kinds (relicforge/rite/*.json), and which entries carry which rite.
        com.jams.relicforge.core.rite.RiteData.Result rites = com.jams.relicforge.core.rite.RiteData.load(files);
        for (String error : rites.errors()) RelicForge.LOGGER.error("Rite data error: {}", error);
        com.jams.relicforge.core.rite.Rites.installData(rites.kinds());
        com.jams.relicforge.core.rite.Rites.bind(result.pool());
        // Runes for Runic Awling (rf85): relicforge/rune/*.json.
        com.jams.relicforge.core.rune.RuneData.Result runes = com.jams.relicforge.core.rune.RuneData.load(files);
        for (String error : runes.errors()) RelicForge.LOGGER.error("Rune data error: {}", error);
        RelicContent.installRunes(runes.book());
        // Runeworks' processes: relicforge/process/<operation>/*.json, byproduct/*.json, burn/*.json.
        com.jams.relicforge.core.rune.works.ProcessBook.Result processes = com.jams.relicforge.core.rune.works.ProcessBook.load(files);
        for (String error : processes.errors()) RelicForge.LOGGER.error("Runeworks process data error: {}", error);
        RelicContent.installProcesses(processes.book());
        // Runeworks step 3: focus bends, relicforge/works_focus/<element>.json.
        com.jams.relicforge.core.rune.works.FocusTable.Result focus = com.jams.relicforge.core.rune.works.FocusTable.load(files);
        for (String error : focus.errors()) RelicForge.LOGGER.error("Runeworks focus data error: {}", error);
        RelicContent.installFocusTable(focus.table());
        // Writs: each module's words, relicforge/writ/<module>.json, and the writ's own marks, writ_mark/<id>.json.
        com.jams.relicforge.core.rune.works.WritBook.Result writs = com.jams.relicforge.core.rune.works.WritBook.load(files);
        for (String error : writs.errors()) RelicForge.LOGGER.error("Writ data error: {}", error);
        RelicContent.installWrits(writs.book());
        com.jams.relicforge.rune.WorksCrafting.clear(); // recipes may have changed
        // Emblems: the purposes relics share, relicforge/purpose/<id>.json.
        com.jams.relicforge.core.emblem.PurposeTable.Result purposes = com.jams.relicforge.core.emblem.PurposeTable.load(files);
        for (String error : purposes.errors()) RelicForge.LOGGER.error("Purpose data error: {}", error);
        RelicContent.installPurposes(purposes.table());
        // Wild traps (rf148): relicforge/rune_trap/*.json and rune_trap_site/*.json.
        com.jams.relicforge.core.rune.TrapData.Result traps = com.jams.relicforge.core.rune.TrapData.load(files);
        for (String error : traps.errors()) RelicForge.LOGGER.error("Rune trap data error: {}", error);
        RelicContent.installTraps(traps.data());
        // Reagents for alchemy (rf106): relicforge/reagent/*.json.
        com.jams.relicforge.core.alchemy.ReagentBook.Result reagents = com.jams.relicforge.core.alchemy.ReagentBook.load(files);
        for (String error : reagents.errors()) RelicForge.LOGGER.error("Reagent data error: {}", error);
        RelicContent.installReagents(reagents.book());
        // Title themes for Research (rf398): relicforge/title/*.json.
        com.jams.relicforge.core.research.TitleTheme.Result titles = com.jams.relicforge.core.research.TitleTheme.load(files);
        for (String error : titles.errors()) RelicForge.LOGGER.error("Title theme error: {}", error);
        RelicContent.installTitles(titles.themes());
        // Advancements the Ledger takes note of (rf402): relicforge/deed/*.json.
        com.jams.relicforge.core.research.DeedRule.Result deeds = com.jams.relicforge.core.research.DeedRule.load(files);
        for (String error : deeds.errors()) RelicForge.LOGGER.error("Research deed error: {}", error);
        RelicContent.installDeeds(deeds.byAdvancement());
        RelicContent.install(result.pool(), result.synergies());
        RelicForge.LOGGER.info("Loaded {} relic axis entries and {} data rites from {}", result.entries(), rites.kinds().size(), from);
        return true;
    }

    /** Joining players (and everyone, after /reload) get the files behind the live pool. */
    @SubscribeEvent
    public static void onSync(OnDatapackSyncEvent event) {
        // After /reload, boons and reserves are worked out again from the new pool.
        if (event.getPlayer() == null) {
            for (net.minecraft.server.level.ServerPlayer p : event.getPlayerList().getPlayers()) {
                com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::refreshLoadout);
            }
        }
        if (current.isEmpty()) return;
        for (AxisSyncPacket packet : AxisSyncPacket.chunks(current)) {
            if (event.getPlayer() != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), packet);
            else ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet);
        }
    }
}
