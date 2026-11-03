package com.jams.relicforge.core.backrooms;

import java.util.Set;

/**
 * Polish P6: the Backrooms levels' music tracks (relicforge sound event paths) that the client plays from a spot in the
 * level rather than in the ears (client/backrooms/LevelScore). Their files are mono and carry 64 blocks.
 */
public final class LevelMusic {
    private LevelMusic() {}

    public static final Set<String> PLACED = Set.of("music.backrooms", "music.pool_rooms", "music.hotel", "music.mall",
            "music.school", "music.parkade", "music.library", "music.boiler_rooms", "music.research_floor",
            "music.off_plan", "music.abyss");

    /** The levels' own mood sounds (tools/gen_level_moods.py), placed 8-28 blocks off. */
    public static final java.util.List<String> MOOD_LEVELS = java.util.List.of("lobby", "pool_rooms", "hotel", "mall", "school",
            "parkade", "library", "boiler_rooms", "research_floor", "off_plan");

    public static boolean mood(String path) {
        return path.startsWith("mood.") && MOOD_LEVELS.contains(path.substring("mood.".length()));
    }

    /** The levels whose doors have their own sounds (backrooms.LevelDoors, tools/gen_level_doors.py). */
    public static final java.util.List<String> DOOR_LEVELS = java.util.List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall",
            "hotel", "school", "library", "abyss", "off_plan");
}
