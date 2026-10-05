package com.jams.relicforge.client;

import com.jams.relicforge.core.ui.StackEntry;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the server says is stacking on each creature the player can see (rf71, {@link
 * com.jams.relicforge.network.StackSyncPacket}), with the timers counted down locally between packets.
 */
public final class ClientStacks {
    private ClientStacks() {}

    /** One entry as the client holds it. */
    public static final class Row {
        public final StackEntry entry;
        /** Game time the entry arrived, for counting its timer down. */
        final long received;
        /** Ticks on the timer when it was last refreshed: the full length of the timer bar. */
        final double ticksAtRefresh;
        /** When this entry first showed up and when it last became ready (wall clock ms), for the HUD's flourishes. */
        public final long firstSeen, readySince;

        Row(StackEntry entry, long received, double ticksAtRefresh, long firstSeen, long readySince) {
            this.entry = entry;
            this.received = received;
            this.ticksAtRefresh = ticksAtRefresh;
            this.firstSeen = firstSeen;
            this.readySince = readySince;
        }

        /** Ticks left on its timer now. */
        public double ticksLeft(long gameTime, float partialTick) {
            return Math.max(0, entry.ticksLeft() - (gameTime - received) - partialTick);
        }

        /** Share of its timer left, 0 to 1. */
        public double timeLeft(long gameTime, float partialTick) {
            return StackEntry.timeLeft(ticksLeft(gameTime, partialTick), ticksAtRefresh);
        }
    }

    private static final Map<Integer, List<Row>> BY_ENTITY = new HashMap<>();

    public static void accept(int entityId, List<StackEntry> entries) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (entries.isEmpty()) {
            BY_ENTITY.remove(entityId);
            return;
        }
        long now = mc.level.getGameTime();
        long ms = Util.getMillis();
        List<Row> old = BY_ENTITY.getOrDefault(entityId, List.of());
        List<Row> rows = new ArrayList<>(entries.size());
        for (StackEntry e : entries) {
            Row was = null;
            for (Row r : old) {
                if (r.entry.kind() == e.kind() && r.entry.key() == e.key()) {
                    was = r;
                    break;
                }
            }
            double atRefresh = e.ticksLeft();
            long firstSeen = ms, readySince = e.ready() ? ms : 0;
            if (was != null) {
                firstSeen = was.firstSeen;
                readySince = e.ready() ? (was.entry.ready() ? was.readySince : ms) : 0;
                // Still counting down from the same refresh: keep the bar's full length.
                if (e.ticksLeft() <= was.ticksLeft(now, 0) + 3) atRefresh = Math.max(was.ticksAtRefresh, e.ticksLeft());
            }
            rows.add(new Row(e, now, Math.max(1, atRefresh), firstSeen, readySince));
        }
        BY_ENTITY.put(entityId, rows);
    }

    public static List<Row> rows(int entityId) {
        return BY_ENTITY.getOrDefault(entityId, List.of());
    }

    public static Map<Integer, List<Row>> all() {
        return BY_ENTITY;
    }

    /** Forgets creatures that are no longer in the world (gone out of range, dead, unloaded). */
    public static void prune() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            BY_ENTITY.clear();
            return;
        }
        BY_ENTITY.keySet().removeIf(id -> {
            var e = mc.level.getEntity(id);
            return e == null || e.isRemoved();
        });
    }

    public static void clear() {
        BY_ENTITY.clear();
    }
}
