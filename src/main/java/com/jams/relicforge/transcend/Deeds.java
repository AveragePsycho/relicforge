package com.jams.relicforge.transcend;

import com.jams.relicforge.core.rank.EmpyreanArray.House;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What makes a Tithe fresh (Transcendent, design 4A): a Witness's Tithe only counts for a rite if its bearer, or a
 * Crew-mate who was there, struck that house's boss since their last rite. Each player's deeds are kept with them (they
 * outlive death): the houses whose boss they have helped bring down since, and when. A rite spends them.
 */
public final class Deeds {
    private Deeds() {}

    static final String KEY = "relicforge_transcend_deeds";

    /** {@code struck} (whoever hurt the boss) and their Crew-mates near {@code at} have a fresh deed of {@code house}. */
    public static void struck(ServerLevel level, House house, Collection<UUID> struck, Vec3 at) {
        List<ServerPlayer> hit = new ArrayList<>();
        for (UUID u : struck) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null) hit.add(p);
        }
        mark(com.jams.relicforge.blight.spine.Spine.present(hit, at), house, level.getServer().overworld().getGameTime());
    }

    /** Everyone in {@code players} (they were all in the fight) and their Crew-mates near them have a fresh deed. */
    public static void present(Collection<ServerPlayer> players, House house) {
        if (players.isEmpty()) return;
        long now = players.iterator().next().server.overworld().getGameTime();
        mark(com.jams.relicforge.blight.spine.Spine.presentAround(players), house, now);
    }

    private static void mark(Collection<ServerPlayer> players, House house, long now) {
        for (ServerPlayer p : players) {
            CompoundTag kept = kept(p);
            CompoundTag d = kept.getCompound(KEY);
            d.putLong(house.id(), now);
            kept.put(KEY, d);
            p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        }
    }

    /** Whether {@code p} has a fresh deed of {@code house}. */
    public static boolean fresh(ServerPlayer p, House house) {
        return kept(p).getCompound(KEY).contains(house.id());
    }

    /** A rite has begun on {@code p}'s deeds: every house's is spent. */
    public static void spend(ServerPlayer p) {
        CompoundTag kept = kept(p);
        kept.remove(KEY);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** For tests and admins: every house's deed, fresh. */
    public static void grantAll(ServerPlayer p) {
        for (House h : House.values()) mark(List.of(p), h, p.server.overworld().getGameTime());
    }

    private static CompoundTag kept(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }
}
