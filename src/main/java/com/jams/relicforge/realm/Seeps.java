package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.FreshGround;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Scraps of the Backrooms that seeped into the world where a fold took the ground (rf153). They don't
 * stay: after {@link FreshGround#SEEP_TICKS} (once nobody is inside) the world grows over them with new
 * ground, like any other fold's hole. Kept in the overworld's data so a restart doesn't strand one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Seeps extends SavedData {
    static final String NAME = RelicForge.MODID + "_seeps";
    /** How often seeps are checked, and how long one waits when someone is in it. */
    static final int CHECK = 200, WAIT = 1200;

    /** One seep: where, what seeded it, when it goes, and every position it took. */
    record Seep(ResourceKey<Level> dimension, long seed, long expires, long[] positions) {}

    private final List<Seep> seeps = new ArrayList<>();
    /** Players whose next fold seeps whatever the odds (an op's test). */
    private static final Set<UUID> FORCED = ConcurrentHashMap.newKeySet();

    public static void forceNext(ServerPlayer player) {
        FORCED.add(player.getUUID());
    }

    /** Whether this fold's ground seeps: rarely, mostly for Fabled and Mythic relics. */
    static boolean rolls(ServerPlayer player, Rarity rarity) {
        return FORCED.remove(player.getUUID()) || player.getRandom().nextDouble() < FreshGround.seepChance(rarity);
    }

    static Seeps get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Seeps::load, Seeps::new, NAME);
    }

    void add(ServerLevel level, long seed, List<BlockPos> positions) {
        long[] packed = new long[positions.size()];
        for (int i = 0; i < packed.length; i++) packed[i] = positions.get(i).asLong();
        seeps.add(new Seep(level.dimension(), seed, level.getServer().overworld().getGameTime() + FreshGround.SEEP_TICKS, packed));
        setDirty();
    }

    /** rf322 (the Dowsing Compass): the nearest block of a standing seep in this dimension within {@code range}, or null. */
    public static BlockPos nearest(net.minecraft.server.level.ServerLevel level, BlockPos at, double range) {
        BlockPos best = null;
        double bestD = range * range;
        for (Seep s : get(level.getServer()).seeps) {
            if (!s.dimension().equals(level.dimension())) continue;
            for (long l : s.positions()) {
                BlockPos p = BlockPos.of(l);
                double d = p.distSqr(at);
                if (d <= bestD) {
                    bestD = d;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Drops any seep in this ground (rf237: a room folded back over it), so it never fades over the room. */
    void forget(ResourceKey<Level> dimension, java.util.Set<BlockPos> ground) {
        if (seeps.removeIf(s -> s.dimension().equals(dimension)
                && java.util.Arrays.stream(s.positions()).anyMatch(p -> ground.contains(BlockPos.of(p))))) {
            setDirty();
        }
    }

    /** What a seep is made of: what fading it may take away again (and nothing else). */
    static boolean seepBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.BACKROOMS_CARPET.get() || b == ModBlocks.BACKROOMS_CEILING.get() || b == ModBlocks.BACKROOMS_WALLPAPER.get()
                || b == ModBlocks.FLUORESCENT_PANEL.get() || b == ModBlocks.OFFICE_DOOR.get();
    }

    /** Seeps past their time fade, once their ground is loaded and nobody is standing in them. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server == null || server.getTickCount() % CHECK != 0) return;
        Seeps data = get(server);
        if (data.seeps.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (int i = data.seeps.size() - 1; i >= 0; i--) {
            Seep s = data.seeps.get(i);
            if (now < s.expires()) continue;
            ServerLevel level = server.getLevel(s.dimension());
            if (level == null || s.positions().length == 0) {
                data.seeps.remove(i);
                data.setDirty();
                continue;
            }
            List<BlockPos> positions = new ArrayList<>(s.positions().length);
            for (long p : s.positions()) positions.add(BlockPos.of(p));
            AABB box = new AABB(positions.get(0));
            for (BlockPos p : positions) box = box.minmax(new AABB(p));
            if (!level.hasChunkAt(BlockPos.containing(box.getCenter()))) continue;
            if (!level.getEntitiesOfClass(ServerPlayer.class, box.inflate(2)).isEmpty()) {
                data.seeps.set(i, new Seep(s.dimension(), s.seed(), now + WAIT, s.positions()));
                data.setDirty();
                continue;
            }
            data.seeps.remove(i);
            data.setDirty();
            RealmService.fade(level, positions, s.seed());
        }
    }

    static Seeps load(CompoundTag tag) {
        Seeps data = new Seeps();
        ListTag list = tag.getList("seeps", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("dimension"));
            if (dim == null) continue;
            data.seeps.add(new Seep(ResourceKey.create(Registries.DIMENSION, dim), t.getLong("seed"), t.getLong("expires"), t.getLongArray("positions")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Seep s : seeps) {
            CompoundTag t = new CompoundTag();
            t.putString("dimension", s.dimension().location().toString());
            t.putLong("seed", s.seed());
            t.putLong("expires", s.expires());
            t.put("positions", new LongArrayTag(s.positions()));
            list.add(t);
        }
        tag.put("seeps", list);
        return tag;
    }
}
