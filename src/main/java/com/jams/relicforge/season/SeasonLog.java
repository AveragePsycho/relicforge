package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Every season wipe, undo and turn, one line each in {@code <world>/relicforge/seasons/log.txt} and the console. */
final class SeasonLog {
    private SeasonLog() {}

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static void write(MinecraftServer server, String line) {
        String l = "[" + LocalDateTime.now().format(WHEN) + "] season " + SeasonData.of(server).season() + ": " + line;
        RelicForge.LOGGER.info("[Relicforge] {}", l);
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("relicforge").resolve("seasons").resolve("log.txt");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, l + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            RelicForge.LOGGER.warn("[Relicforge] season: couldn't write the log", e);
        }
    }
}
