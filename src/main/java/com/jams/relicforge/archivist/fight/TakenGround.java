package com.jams.relicforge.archivist.fight;

import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ground the arms have taken, kept: each core's blocks (without what was stored in them, which stays in the
 * journal for the Godbox), so one of its own arms can set a core back down, and the dark beyond the wall can drift it
 * as an island. One file per core under {@code <world>/data/relicforge_archivist/taken/}.
 */
public final class TakenGround {
    private TakenGround() {}

    private static final Logger LOG = LogUtils.getLogger();

    /** A core's blocks, each at x0+dx, y0+dy, z0+dz; {@link #pack} holds dx, dz (10 bits each) and dy (12 bits). */
    public record Snapshot(int x0, int y0, int z0, BlockState[] palette, int[] at, int[] state) {
        public int size() {
            return at.length;
        }

        public int dx(int i) {
            return at[i] & 1023;
        }

        public int dz(int i) {
            return (at[i] >> 10) & 1023;
        }

        public int dy(int i) {
            return (at[i] >>> 20) & 4095;
        }

        public BlockState state(int i) {
            return palette[state[i]];
        }

        /** The highest dy of any block. */
        public int height() {
            int h = 0;
            for (int i = 0; i < at.length; i++) h = Math.max(h, dy(i));
            return h;
        }
    }

    public static int pack(int dx, int dy, int dz) {
        return (dx & 1023) | ((dz & 1023) << 10) | ((dy & 4095) << 20);
    }

    /** Builds a snapshot a block at a time as a core is taken. */
    public static final class Builder {
        final int x0, y0, z0;
        final List<BlockState> palette = new ArrayList<>();
        final Map<BlockState, Integer> index = new HashMap<>();
        int[] at = new int[1024], state = new int[1024];
        int n;

        public Builder(int x0, int y0, int z0) {
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
        }

        public void add(int x, int y, int z, BlockState s) {
            if (n == at.length) {
                at = java.util.Arrays.copyOf(at, n * 2);
                state = java.util.Arrays.copyOf(state, n * 2);
            }
            at[n] = pack(x - x0, y - y0, z - z0);
            state[n] = index.computeIfAbsent(s, k -> {
                palette.add(k);
                return palette.size() - 1;
            });
            n++;
        }

        public Snapshot build() {
            return new Snapshot(x0, y0, z0, palette.toArray(new BlockState[0]), java.util.Arrays.copyOf(at, n), java.util.Arrays.copyOf(state, n));
        }
    }

    static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("relicforge_archivist").resolve("taken");
    }

    public static void save(MinecraftServer server, int id, Snapshot s) {
        CompoundTag t = new CompoundTag();
        t.putIntArray("Origin", new int[]{s.x0(), s.y0(), s.z0()});
        ListTag pal = new ListTag();
        for (BlockState b : s.palette()) pal.add(NbtUtils.writeBlockState(b));
        t.put("Palette", pal);
        t.putIntArray("At", s.at());
        t.putIntArray("State", s.state());
        try {
            Files.createDirectories(dir(server));
            NbtIo.writeCompressed(t, dir(server).resolve(id + ".nbt").toFile());
        } catch (IOException ex) {
            LOG.warn("Archivist: couldn't keep taken ground {}: {}", id, ex.toString());
        }
    }

    /** A core's blocks, or null if it was never kept. */
    @Nullable
    public static Snapshot load(MinecraftServer server, int id) {
        File f = dir(server).resolve(id + ".nbt").toFile();
        if (!f.exists()) return null;
        try {
            CompoundTag t = NbtIo.readCompressed(f);
            HolderGetter<Block> blocks = server.overworld().holderLookup(Registries.BLOCK);
            ListTag pal = t.getList("Palette", Tag.TAG_COMPOUND);
            BlockState[] palette = new BlockState[pal.size()];
            for (int i = 0; i < palette.length; i++) palette[i] = NbtUtils.readBlockState(blocks, pal.getCompound(i));
            int[] o = t.getIntArray("Origin");
            if (o.length != 3) return null;
            return new Snapshot(o[0], o[1], o[2], palette, t.getIntArray("At"), t.getIntArray("State"));
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Archivist: couldn't read taken ground {}: {}", id, ex.toString());
            return null;
        }
    }

    /** Forgets every kept core (after the Godbox). */
    public static void clear(MinecraftServer server) {
        File[] fs = dir(server).toFile().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (!f.delete()) LOG.warn("Archivist: couldn't delete {}", f.getName());
        }
    }
}
