package com.jams.relicforge.withheld;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.Reserves;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each built Vault's record (Vault dungeons design, step 1): its box's blocks as they stood once it was built, block
 * entities too. The box is claimed in {@link Reserves}, so the world's own redrawing steps round it; and whatever gets
 * in anyway (a neighbouring chunk drawn later, a retrofit, another mod) is put back from the record the first time
 * each of its chunks loads in a server session. What players placed there is left alone, and a block of the same
 * kind in another state (a door swung open) counts as the same. A season turn (a new roll) clears the records with the
 * Vaults themselves.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class VaultRecords extends SavedData {
    static final String NAME = "relicforge_vault_records";
    /** Ticks after a chunk loads before it's checked (so the world's own later passes have run first). */
    static final int SETTLE = 40;

    /** One Vault's record. */
    static final class Record {
        ResourceLocation dim;
        Reserves.Box box;
        final List<BlockState> palette = new ArrayList<>();
        int[] states;
        /** Block entities by index into the box. */
        final Map<Integer, CompoundTag> entities = new HashMap<>();

        int index(int x, int y, int z) {
            int w = box.maxX() - box.minX() + 1, d = box.maxZ() - box.minZ() + 1;
            return (x - box.minX()) + w * ((z - box.minZ()) + d * (y - box.minY()));
        }
    }

    int roll = -1;
    final Map<Suite, Record> records = new EnumMap<>(Suite.class);
    /** Chunks already seen to this session ("dim|chunk"). */
    private static final Set<String> DONE = ConcurrentHashMap.newKeySet();

    public static VaultRecords of(MinecraftServer server) {
        VaultRecords d = server.overworld().getDataStorage().computeIfAbsent(VaultRecords::load, VaultRecords::new, NAME);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.records.clear();
            d.setDirty();
            publish(d);
        }
        return d;
    }

    static boolean has(MinecraftServer server, Suite s) {
        return of(server).records.containsKey(s);
    }

    /** Records the box round a just-built Vault and claims it. */
    static void record(ServerLevel level, Suite s, @Nullable Reserves.Box box) {
        if (box == null || box.volume() > Reserves.MOST) return;
        VaultRecords d = of(level.getServer());
        Record rec = new Record();
        rec.dim = level.dimension().location();
        rec.box = box;
        rec.states = new int[box.volume()];
        Map<BlockState, Integer> ids = new HashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = box.minY(); y <= box.maxY(); y++)
            for (int z = box.minZ(); z <= box.maxZ(); z++)
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    p.set(x, y, z);
                    BlockState st = level.getBlockState(p);
                    int id = ids.computeIfAbsent(st, k -> {
                        rec.palette.add(k);
                        return rec.palette.size() - 1;
                    });
                    int i = rec.index(x, y, z);
                    rec.states[i] = id;
                    if (st.hasBlockEntity()) {
                        BlockEntity be = level.getBlockEntity(p);
                        if (be != null) rec.entities.put(i, be.saveWithoutMetadata());
                    }
                }
        d.records.put(s, rec);
        d.setDirty();
        Reserves.put(rec.dim.toString(), s.name(), box);
        // The chunks it was just built in are as recorded.
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) DONE.add(rec.dim + "|" + net.minecraft.world.level.ChunkPos.asLong(cx, cz));
    }

    /** Forgets a Vault's record and its claim (it's being built somewhere else). */
    static void forget(MinecraftServer server, Suite s) {
        VaultRecords d = of(server);
        if (d.records.remove(s) != null) d.setDirty();
        Reserves.remove(s.name());
    }

    /** Puts back, in chunk cx, cz, what of each record there isn't as recorded. Returns blocks put back. */
    static int restamp(ServerLevel level, int cx, int cz) {
        VaultRecords d = of(level.getServer());
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        ResourceLocation dim = level.dimension().location();
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Record rec : d.records.values()) {
            if (!rec.dim.equals(dim) || !rec.box.inChunk(cx, cz)) continue;
            Reserves.Box b = rec.box;
            int x0 = Math.max(b.minX(), cx << 4), x1 = Math.min(b.maxX(), (cx << 4) + 15);
            int z0 = Math.max(b.minZ(), cz << 4), z1 = Math.min(b.maxZ(), (cz << 4) + 15);
            for (int y = b.minY(); y <= b.maxY(); y++)
                for (int z = z0; z <= z1; z++)
                    for (int x = x0; x <= x1; x++) {
                        p.set(x, y, z);
                        int i = rec.index(x, y, z);
                        BlockState want = rec.palette.get(rec.states[i]);
                        BlockState have = level.getBlockState(p);
                        if (have.getBlock() == want.getBlock() || placed.placed(p)) continue;
                        level.setBlock(p, want, Block.UPDATE_CLIENTS);
                        CompoundTag be = rec.entities.get(i);
                        if (be != null) {
                            BlockEntity e = level.getBlockEntity(p);
                            if (e != null) e.load(be.copy());
                        }
                        n++;
                    }
        }
        return n;
    }

    // --- events ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        String dim = level.dimension().location().toString();
        int cx = chunk.getPos().x, cz = chunk.getPos().z;
        if (!Reserves.anyInChunk(dim, cx, cz)) return;
        String key = level.dimension().location() + "|" + chunk.getPos().toLong();
        if (DONE.contains(key)) return;
        MinecraftServer server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + SETTLE, () -> {
            if (!level.hasChunk(cx, cz) || !DONE.add(key)) return;
            restamp(level, cx, cz);
        }));
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        DONE.clear();
        publish(of(event.getServer()));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        Reserves.clear();
        DONE.clear();
    }

    private static void publish(VaultRecords d) {
        Reserves.clear();
        for (Map.Entry<Suite, Record> e : d.records.entrySet()) Reserves.put(e.getValue().dim.toString(), e.getKey().name(), e.getValue().box);
    }

    /** The level a record stands in, or null. */
    @Nullable
    static ServerLevel level(MinecraftServer server, ResourceLocation dim) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
    }

    // --- saving ---------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        CompoundTag all = new CompoundTag();
        for (Map.Entry<Suite, Record> e : records.entrySet()) {
            Record r = e.getValue();
            CompoundTag t = new CompoundTag();
            t.putString("Dim", r.dim.toString());
            Reserves.Box b = r.box;
            t.putIntArray("Box", new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()});
            ListTag pal = new ListTag();
            for (BlockState s : r.palette) pal.add(NbtUtils.writeBlockState(s));
            t.put("Palette", pal);
            t.putIntArray("States", r.states);
            CompoundTag bes = new CompoundTag();
            for (Map.Entry<Integer, CompoundTag> be : r.entities.entrySet()) bes.put(Integer.toString(be.getKey()), be.getValue());
            t.put("Entities", bes);
            all.put(e.getKey().name(), t);
        }
        tag.put("Records", all);
        return tag;
    }

    static VaultRecords load(CompoundTag tag) {
        VaultRecords d = new VaultRecords();
        d.roll = tag.getInt("Roll");
        CompoundTag all = tag.getCompound("Records");
        var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        for (String k : all.getAllKeys()) {
            Suite s;
            try {
                s = Suite.valueOf(k);
            } catch (IllegalArgumentException e) {
                continue;
            }
            CompoundTag t = all.getCompound(k);
            int[] b = t.getIntArray("Box");
            if (b.length != 6) continue;
            Record r = new Record();
            r.dim = new ResourceLocation(t.getString("Dim"));
            r.box = new Reserves.Box(b[0], b[1], b[2], b[3], b[4], b[5]);
            for (Tag p : t.getList("Palette", Tag.TAG_COMPOUND)) r.palette.add(NbtUtils.readBlockState(blocks, (CompoundTag) p));
            r.states = t.getIntArray("States");
            if (r.states.length != r.box.volume() || r.palette.isEmpty()) continue;
            boolean ok = true;
            for (int st : r.states) if (st < 0 || st >= r.palette.size()) { ok = false; break; }
            if (!ok) continue;
            CompoundTag bes = t.getCompound("Entities");
            for (String i : bes.getAllKeys()) {
                try {
                    r.entities.put(Integer.parseInt(i), bes.getCompound(i));
                } catch (NumberFormatException ignored) {
                    // A broken entry: that block entity just isn't put back.
                }
            }
            d.records.put(s, r);
        }
        return d;
    }
}
