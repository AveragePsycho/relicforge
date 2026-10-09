package com.jams.relicforge.client.workshop;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The smith's personal best at each crafting minigame (rf187), kept on this computer in
 * {@code config/relicforge-bests.properties}: it's the player's own skill, so it follows them from world to world.
 */
public final class Bests {
    private Bests() {}

    private static Properties props;

    private static Path file() {
        return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("relicforge-bests.properties");
    }

    private static Properties props() {
        if (props == null) {
            props = new Properties();
            Path f = file();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f)) {
                    props.load(r);
                } catch (IOException | IllegalArgumentException ignored) {
                }
            }
        }
        return props;
    }

    /** The best score at {@code game} so far, or -1 for none. */
    public static double best(String game) {
        try {
            return Double.parseDouble(props().getProperty(game, "-1"));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Records a score; true if it beat the old best (the first score at a game counts as one). */
    public static boolean record(String game, double score) {
        double old = best(game);
        if (score <= old) return false;
        props().setProperty(game, String.valueOf(Math.round(score * 1000) / 1000.0));
        try {
            Files.createDirectories(file().getParent());
        } catch (IOException ignored) {
        }
        try (Writer w = Files.newBufferedWriter(file())) {
            props().store(w, "Relicforge: personal bests at the crafting minigames");
        } catch (IOException ignored) {
        }
        return true;
    }
}
