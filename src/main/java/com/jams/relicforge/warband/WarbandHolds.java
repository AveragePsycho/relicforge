package com.jams.relicforge.warband;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.rune.ChunkHolds;
import com.jams.relicforge.rune.WorksOwners;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mythic Warband holds (audit 2026-10-25, P3, finding 10 H1): the ground round a held banner kept loaded by Forge chunk
 * tickets, one per hold, recorded here with its owner, so they're counted in the owner's chunk budget
 * ({@link ChunkHolds}), dropped at load when no record stands behind them, let go when the owner is long gone
 * (chunkHolds.ownerIdleDays) or the relic is no longer worn, and never touch another mod's or an admin's forced chunks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WarbandHolds extends SavedData {
    private static final String NAME = "relicforge_warband_holds";
    /** How long a hold outlives its relic going unworn (a swap, a death, a login before the core loads). */
    private static final long GRACE_TICKS = 600;

    /** One hold: whose, which relic, and the banner's chunk. */
    record Hold(UUID owner, long seed, String dim, int cx, int cz) {
        UUID id() {
            return id(owner, seed);
        }

        static UUID id(UUID owner, long seed) {
            return UUID.nameUUIDFromBytes(("relicforge:warband_hold:" + owner + ":" + seed).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A hold a worn relic wants now: its seed and the banner's place. */
    record Want(long seed, String dim, int x, int z) {}

    private final Map<UUID, Hold> holds = new HashMap<>();
    /** Holds whose relic wasn't worn at the last look, and since when (not saved). */
    private final Map<UUID, Long> missing = new HashMap<>();

    private WarbandHolds() {}

    static WarbandHolds get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WarbandHolds::load, WarbandHolds::new, NAME);
    }

    /** Chunks {@code owner}'s Warband holds keep loaded now. */
    public static int heldChunks(UUID owner) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return 0;
        int n = 0;
        for (Hold h : get(server).holds.values()) if (h.owner().equals(owner)) n += ChunkHolds.SITE;
        return n;
    }

    /** Every hold standing now, for {@code /relicforge works anchors}: its dimension, chunk and owner. */
    public static List<Object[]> all(MinecraftServer server) {
        List<Object[]> out = new ArrayList<>();
        for (Hold h : get(server).holds.values()) out.add(new Object[] {h.dim(), new ChunkPos(h.cx(), h.cz()), h.owner()});
        return out;
    }

    /**
     * Brings {@code p}'s holds up to what their worn Warband relics want: a new or moved banner's ground is held (within
     * the chunk budget), a hold no relic wants any more lets go once it has been unwanted a while.
     */
    static void sync(ServerPlayer p, List<Want> wants, java.util.Set<Long> worn) {
        MinecraftServer server = p.server;
        WarbandHolds d = get(server);
        UUID owner = p.getUUID();
        long now = server.getTickCount();
        Map<UUID, Want> wanted = new HashMap<>();
        if (ServerConfig.warbandHolds()) for (Want w : wants) wanted.put(Hold.id(owner, w.seed()), w);
        for (Hold h : List.copyOf(d.holds.values())) {
            if (!h.owner().equals(owner)) continue;
            Want w = wanted.get(h.id());
            if (w != null && w.dim().equals(h.dim()) && (w.x() >> 4) == h.cx() && (w.z() >> 4) == h.cz()) {
                d.missing.remove(h.id());
                continue;
            }
            // Moved or no longer holding: let go now. Unworn: let go after a grace.
            if (w == null && !worn.contains(h.seed()) && now - d.missing.computeIfAbsent(h.id(), k -> now) < GRACE_TICKS) continue;
            d.release(server, h);
        }
        for (Map.Entry<UUID, Want> e : wanted.entrySet()) {
            if (d.holds.containsKey(e.getKey())) continue;
            Want w = e.getValue();
            if (!ChunkHolds.fits(owner, ChunkHolds.SITE)) continue;
            Hold h = new Hold(owner, w.seed(), w.dim(), w.x() >> 4, w.z() >> 4);
            ServerLevel level = level(server, h.dim());
            if (level == null) continue;
            d.holds.put(h.id(), h);
            d.setDirty();
            tickets(level, h, true);
            unforceLegacy(level, h);
        }
    }

    /** Lets every hold of an owner go at once (an admin's {@code works sleep}); returns how many. */
    public static int releaseAll(MinecraftServer server, UUID owner) {
        WarbandHolds d = get(server);
        int n = 0;
        for (Hold h : List.copyOf(d.holds.values())) {
            if (!h.owner().equals(owner)) continue;
            d.release(server, h);
            n++;
        }
        return n;
    }

    private void release(MinecraftServer server, Hold h) {
        holds.remove(h.id());
        missing.remove(h.id());
        setDirty();
        ServerLevel level = level(server, h.dim());
        if (level != null) tickets(level, h, false);
    }

    private static void tickets(ServerLevel level, Hold h, boolean add) {
        int r = WarbandService.HOLD_CHUNKS;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) ForgeChunkManager.forceChunk(level, RelicForge.MODID, h.id(), h.cx() + dx, h.cz() + dz, add, true);
    }

    /**
     * Builds before these holds forced the banner's chunks with vanilla's own flag, which nothing ever cleared. A hold
     * taken over from one clears it (its ticket keeps the chunks loaded now).
     */
    private static void unforceLegacy(ServerLevel level, Hold h) {
        int r = WarbandService.HOLD_CHUNKS;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (level.getForcedChunks().contains(ChunkPos.asLong(h.cx() + dx, h.cz() + dz))) level.setChunkForced(h.cx() + dx, h.cz() + dz, false);
            }
        }
    }

    @Nullable
    private static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** At load (from the mod's one ticket callback, rune.WorksRuntime): tickets no standing hold explains are dropped. */
    public static void validate(ServerLevel level, ForgeChunkManager.TicketHelper helper) {
        WarbandHolds d = get(level.getServer());
        String dim = level.dimension().location().toString();
        for (UUID id : List.copyOf(helper.getEntityTickets().keySet())) {
            Hold h = d.holds.get(id);
            if (h == null || !h.dim().equals(dim) || !ServerConfig.warbandHolds()) helper.removeAllTickets(id);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % 200 != 0) return;
        WarbandHolds d = get(server);
        if (d.holds.isEmpty()) return;
        // Owners long gone, or put to sleep by an admin, or holds turned off: their ground goes. They hold again when back.
        for (Hold h : List.copyOf(d.holds.values())) {
            if (!ServerConfig.warbandHolds() || WorksOwners.idle(server, h.owner()) || WorksOwners.asleep(server, h.owner())) d.release(server, h);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Hold h : holds.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", h.owner());
            t.putLong("Seed", h.seed());
            t.putString("Dim", h.dim());
            t.putInt("X", h.cx());
            t.putInt("Z", h.cz());
            list.add(t);
        }
        tag.put("Holds", list);
        return tag;
    }

    static WarbandHolds load(CompoundTag tag) {
        WarbandHolds d = new WarbandHolds();
        for (Tag e : tag.getList("Holds", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) e;
            Hold h = new Hold(t.getUUID("Owner"), t.getLong("Seed"), t.getString("Dim"), t.getInt("X"), t.getInt("Z"));
            d.holds.put(h.id(), h);
        }
        return d;
    }
}
