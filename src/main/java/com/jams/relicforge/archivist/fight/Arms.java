package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.core.archivist.fight.Pace;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Archivist's arms reaching into the dish in Act 1. Each reach lowers from the tear for a while, does its work when
 * it gets there (takes a core, sets one down, plants a field station, splits the wall), and draws back. The arms
 * themselves are drawn by the sky (the far body); this keeps where each one is reaching, and tells clients.
 * Not saved: a reach under way at a restart just doesn't finish its draw back, and whatever it was doing is picked up
 * again from {@link FightData}.
 */
public final class Arms {
    private Arms() {}

    public static final int TAKE = 0, PUT_BACK = 1, DROP = 2, CRACK = 3;
    /** How long an arm draws back after it has done its work (FightClient.Reach#phase keeps in step; Jams 2026-10-19: slower, so boarders ride it). */
    static final long RISE = 360;

    public static final class Reach {
        public final int id, kind;
        public final double x, z;
        public final int groundY, size, payload;
        public final long start, lower;
        public final boolean blighted;
        boolean acted;

        Reach(int id, int kind, double x, double z, int groundY, long start, long lower, boolean blighted, int size, int payload) {
            this.id = id;
            this.kind = kind;
            this.x = x;
            this.z = z;
            this.groundY = groundY;
            this.start = start;
            this.lower = lower;
            this.blighted = blighted;
            this.size = size;
            this.payload = payload;
        }
    }

    private static final List<Reach> ACTIVE = new ArrayList<>();
    private static int nextId = 1;

    /** An arm starts down toward (x, groundY, z), {@code lower} ticks from now it acts. */
    static Reach reach(ServerLevel level, int kind, double x, double z, int groundY, long lower, boolean blighted, int size, int payload) {
        Reach r = new Reach(nextId++, kind, x, z, groundY, level.getGameTime(), lower, blighted, size, payload);
        ACTIVE.add(r);
        sync(level.getServer(), FightData.of(level.getServer()));
        return r;
    }

    public static List<Reach> active() {
        return List.copyOf(ACTIVE);
    }

    /** Arms that have arrived and not yet acted are handed to {@code act}; spent ones are let go. */
    static void tick(ServerLevel level, java.util.function.Consumer<Reach> act) {
        long now = level.getGameTime();
        boolean changed = false;
        Iterator<Reach> it = ACTIVE.iterator();
        List<Reach> due = new ArrayList<>();
        while (it.hasNext()) {
            Reach r = it.next();
            if (!r.acted && now - r.start >= r.lower) {
                r.acted = true;
                due.add(r);
            }
            if (now - r.start > r.lower + RISE) {
                it.remove();
                changed = true;
            }
        }
        for (Reach r : due) act.accept(r);
        if (changed) sync(level.getServer(), FightData.of(level.getServer()));
    }

    static void clear() {
        ACTIVE.clear();
    }

    static FightPacket packet(FightData d) {
        int n = ACTIVE.size();
        int[] ints = new int[n * 8];
        long[] longs = new long[n];
        for (int i = 0; i < n; i++) {
            Reach r = ACTIVE.get(i);
            int o = i * 8;
            ints[o] = r.id;
            ints[o + 1] = r.kind;
            ints[o + 2] = (int) Math.floor(r.x);
            ints[o + 3] = (int) Math.floor(r.z);
            ints[o + 4] = r.groundY;
            ints[o + 5] = (int) r.lower;
            ints[o + 6] = r.blighted ? 1 : 0;
            ints[o + 7] = r.size;
            longs[i] = r.start;
        }
        return new FightPacket(FightPacket.ARMS, ints, longs, 0, Pace.tear(d.strikes));
    }

    static void sync(MinecraftServer server, FightData d) {
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet(d));
    }

    static void sync(ServerPlayer p, FightData d) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet(d));
    }
}
