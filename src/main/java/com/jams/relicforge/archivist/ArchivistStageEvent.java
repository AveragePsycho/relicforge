package com.jams.relicforge.archivist;

import com.jams.relicforge.core.archivist.Stage;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the Forge bus whenever the world's finale stage changes ({@link ArchivistState#stage(MinecraftServer, Stage)}),
 * including jumps by command, so each part of the finale (the opening, the dark beyond the wall, the set pieces, the
 * Godbox) can start or stop its own work. {@link #from} may be later than {@link #to} after a test jump back.
 */
public final class ArchivistStageEvent extends Event {
    private final MinecraftServer server;
    private final Stage from, to;

    public ArchivistStageEvent(MinecraftServer server, Stage from, Stage to) {
        this.server = server;
        this.from = from;
        this.to = to;
    }

    public MinecraftServer server() {
        return server;
    }

    public Stage from() {
        return from;
    }

    public Stage to() {
        return to;
    }
}
