package com.jams.relicforge.journey;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.journey.JourneyReport;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code /relicforge journey report} (ops): prints the journey funnel from every player's file ({@link Journeys}) and
 * saves the same text as {@code report.txt} beside them. Its own class, off the {@link com.jams.relicforge.command.RelicCommand}
 * merge hotspot; Brigadier joins it under the same {@code relicforge} root.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class JourneyCommand {
    private JourneyCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("journey").then(Commands.literal("report").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    List<String> lines = JourneyReport.lines(JourneyReport.build(load(server)));
                    for (String line : lines) c.getSource().sendSuccess(() -> Component.literal(line), false);
                    Path out = Journeys.dir(server).resolve("report.txt");
                    try {
                        Files.createDirectories(out.getParent());
                        Files.write(out, lines, StandardCharsets.UTF_8);
                        c.getSource().sendSuccess(() -> Component.literal("Saved to " + server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                                .relativize(out)), false);
                    } catch (IOException e) {
                        c.getSource().sendFailure(Component.literal("Could not save report.txt: " + e));
                    }
                    return lines.size();
                }))));
    }

    /** Every player's lines, by file name. */
    static Map<String, List<String>> load(MinecraftServer server) {
        Map<String, List<String>> out = new TreeMap<>();
        Path dir = Journeys.dir(server);
        if (!Files.isDirectory(dir)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.jsonl")) {
            for (Path f : files) out.put(f.getFileName().toString(), Journeys.read(f));
        } catch (IOException e) {
            RelicForge.LOGGER.warn("[Relicforge] journey: could not list {}: {}", dir, e.toString());
        }
        return out;
    }
}
