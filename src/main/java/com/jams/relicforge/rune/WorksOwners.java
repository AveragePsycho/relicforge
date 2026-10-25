package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the server knows about the owners of things that keep chunks loaded (audit 2026-10-25, P3): when each was last
 * online, so an Anchor or Warband hold of someone long gone lets its chunks go (config chunkHolds.ownerIdleDays), and
 * whose works an admin has put to sleep ({@code /relicforge works sleep}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksOwners extends SavedData {
    private static final String NAME = "relicforge_works_owners";
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final Map<UUID, Long> seen = new HashMap<>();
    private final Set<UUID> asleep = new HashSet<>();

    private WorksOwners() {}

    static WorksOwners get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WorksOwners::load, WorksOwners::new, NAME);
    }

    /** When {@code owner} was last online (epoch ms), or null if never seen since this was kept. */
    public static Long lastSeen(MinecraftServer server, UUID owner) {
        return server.getPlayerList().getPlayer(owner) != null ? Long.valueOf(System.currentTimeMillis()) : get(server).seen.get(owner);
    }

    /**
     * Whether {@code owner} has been away so long their chunk holds let go. An owner not seen before counts from now: a
     * world from before this was kept doesn't drop everyone's Anchors at once.
     */
    public static boolean idle(MinecraftServer server, UUID owner) {
        int days = ServerConfig.ownerIdleDays();
        if (days <= 0 || server.getPlayerList().getPlayer(owner) != null) return false;
        WorksOwners d = get(server);
        Long t = d.seen.get(owner);
        long now = System.currentTimeMillis();
        if (t == null) {
            d.seen.put(owner, now);
            d.setDirty();
            return false;
        }
        return now - t > days * DAY_MS;
    }

    /** Whether an admin has put {@code owner}'s works to sleep. */
    public static boolean asleep(MinecraftServer server, UUID owner) {
        WorksOwners d = get(server);
        return !d.asleep.isEmpty() && d.asleep.contains(owner);
    }

    /** Puts {@code owner}'s works to sleep, or wakes them. Returns whether that changed anything. */
    public static boolean sleep(MinecraftServer server, UUID owner, boolean sleep) {
        WorksOwners d = get(server);
        boolean changed = sleep ? d.asleep.add(owner) : d.asleep.remove(owner);
        if (changed) d.setDirty();
        return changed;
    }

    public static Set<UUID> sleeping(MinecraftServer server) {
        return Set.copyOf(get(server).asleep);
    }

    private static void saw(MinecraftServer server, UUID owner) {
        WorksOwners d = get(server);
        d.seen.put(owner, System.currentTimeMillis());
        d.setDirty();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity().getServer() != null) saw(event.getEntity().getServer(), event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getServer() != null) saw(event.getEntity().getServer(), event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        // Every five minutes, so a crash doesn't leave the online looking long gone.
        if (server == null || server.getTickCount() % 6000 != 0) return;
        for (var p : server.getPlayerList().getPlayers()) saw(server, p.getUUID());
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        seen.forEach((id, t) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("Id", id);
            e.putLong("Seen", t);
            list.add(e);
        });
        tag.put("Seen", list);
        ListTag sl = new ListTag();
        for (UUID id : asleep) {
            CompoundTag e = new CompoundTag();
            e.putUUID("Id", id);
            sl.add(e);
        }
        tag.put("Asleep", sl);
        return tag;
    }

    static WorksOwners load(CompoundTag tag) {
        WorksOwners d = new WorksOwners();
        for (Tag t : tag.getList("Seen", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            d.seen.put(e.getUUID("Id"), e.getLong("Seen"));
        }
        for (Tag t : tag.getList("Asleep", Tag.TAG_COMPOUND)) d.asleep.add(((CompoundTag) t).getUUID("Id"));
        return d;
    }
}
