package com.jams.relicforge.archivist;

import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.core.archivist.PostDoc;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.research.Deed;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * The cured Archivist (design 7.3, rf423), the prelude thread's part: its post-doctoral research (deeds in a cured
 * world carry {@link PostDoc} tags), the Ledger's new voice ({@code JournalPage.cured}) and the Department Heads' mark
 * ({@code DepartmentHead.tick}). The Godbox moves the world to CURED; the sky's repair is the sky thread's.
 */
public final class Cured {
    private Cured() {}

    public static boolean is(MinecraftServer server) {
        return server != null && ArchivistState.of(server).stage() == Stage.CURED;
    }

    /** {@code d} as the cured Archivist reads it: the post-doctoral tags, where they apply. */
    public static Deed deed(ServerPlayer p, Deed d) {
        var k = p.level().dimension();
        return d.withTags(PostDoc.extra(is(p.getServer()), k == Level.OVERWORLD, k == Breaches.ANNEX, d.allTags()));
    }
}
