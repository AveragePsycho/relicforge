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
}
