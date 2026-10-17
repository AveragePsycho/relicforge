package com.jams.relicforge.archivist.godbox;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The cured Archivist (design 7.3, F10 answer A): once the Godbox has put the world back, the Blight in the overworld
 * goes dormant. Hives already standing can still be fought and cleared, but none spread, dig in or take root, and no
 * new Convergence gathers; the Annex and the Underbelly stay endless. (The Ledger's new voice and the new research
 * belong to the prelude's part of the finale; the sky mends itself from the stage.)
 */
public final class Cure {
    private Cure() {}

    /** Whether the Blight sleeps in this level: the overworld, once the Archivist is cured. */
    public static boolean dormant(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && ArchivistState.of(level.getServer()).stage() == Stage.CURED;
    }
}
