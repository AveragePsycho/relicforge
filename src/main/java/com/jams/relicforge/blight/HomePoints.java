package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every player's respawn point (bed or anchor), kept while they're offline too (audit P12, finding 18): a Hive never
 * roots near someone's home while they're away, and the stale cleanup never counts a Hive by an offline player's bed as
 * forgotten. Updated as a spawn is set, and on login and logout.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HomePoints extends SavedData {
    private static final String NAME = RelicForge.MODID + "_home_points";

    public record Home(ResourceKey<Level> dim, BlockPos pos) {}

    private final Map<UUID, Home> homes = new HashMap<>();

    public static HomePoints of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(HomePoints::load, HomePoints::new, NAME);
    }

    private static HomePoints load(CompoundTag t) {
        HomePoints h = new HomePoints();
        for (Tag e : t.getList("Homes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            ResourceLocation dim = ResourceLocation.tryParse(c.getString("Dim"));
            if (dim == null || !c.hasUUID("Id")) continue;
            h.homes.put(c.getUUID("Id"), new Home(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(c.getLong("Pos"))));
        }
        return h;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag l = new ListTag();
        homes.forEach((id, h) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", id);
            c.putString("Dim", h.dim().location().toString());
            c.putLong("Pos", h.pos().asLong());
            l.add(c);
        });
        t.put("Homes", l);
        return t;
    }

    /** Every known home in {@code dim}, online players' and offline players' alike. */
    public static List<BlockPos> in(MinecraftServer server, ResourceKey<Level> dim) {
        Map<UUID, Home> all = new HashMap<>(of(server).homes);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            BlockPos pos = p.getRespawnPosition();
            if (pos == null) all.remove(p.getUUID());
            else all.put(p.getUUID(), new Home(p.getRespawnDimension(), pos));
        }
        List<BlockPos> out = new ArrayList<>();
        for (Home h : all.values()) if (h.dim().equals(dim)) out.add(h.pos());
        return out;
    }

    void set(UUID id, ResourceKey<Level> dim, BlockPos pos) {
        Home was = homes.get(id);
        if (pos == null) {
            if (homes.remove(id) != null) setDirty();
            return;
        }
        Home now = new Home(dim, pos.immutable());
        if (now.equals(was)) return;
        homes.put(id, now);
        setDirty();
    }

    static void note(ServerPlayer p) {
        of(p.server).set(p.getUUID(), p.getRespawnDimension(), p.getRespawnPosition());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSetSpawn(PlayerSetSpawnEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        of(p.server).set(p.getUUID(), event.getSpawnLevel(), event.getNewSpawn());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) note(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) note(p);
    }
}
