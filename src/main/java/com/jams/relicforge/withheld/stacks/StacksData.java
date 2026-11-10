package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Each Vault's wing in the Stacks (Vault dungeons step 4): which growth stands (a fresh layout each time its guardian
 * comes back), the rooms' boxes (to clear before the next), where you arrive, its House Conservator, and which fall of
 * its guardian it was grown after. Cleared with the roll.
 */
public final class StacksData extends SavedData {
    static final String NAME = "relicforge_stacks";

    static final class Wing {
        /** How many times it's been grown (its seed counts it). */
        int growth;
        /** The kit version (Stacks.KIT) it was grown from. */
        int kit;
        boolean built;
        /** The guardian's fall (Withheld.downAt) it was last grown after. */
        long grownAfter;
        BlockPos entry = BlockPos.ZERO;
        @Nullable
        BlockPos conservator;
        /** Where its guardian wakes: the middle of its arena's floor. */
        @Nullable
        BlockPos arena;
        /** {minX, minY, minZ, maxX, maxY, maxZ} round it, and each room's box the same way. */
        int[] bounds = new int[6];
        final List<int[]> rooms = new ArrayList<>();
    }

    int roll = -1;
    final Map<Suite, Wing> wings = new EnumMap<>(Suite.class);

    public static StacksData of(MinecraftServer server) {
        StacksData d = server.overworld().getDataStorage().computeIfAbsent(StacksData::load, StacksData::new, NAME);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.wings.clear();
            d.setDirty();
        }
        return d;
    }

    Wing wing(Suite s) {
        return wings.computeIfAbsent(s, k -> new Wing());
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        CompoundTag all = new CompoundTag();
        for (Map.Entry<Suite, Wing> e : wings.entrySet()) {
            Wing w = e.getValue();
            CompoundTag t = new CompoundTag();
            t.putInt("Growth", w.growth);
            t.putInt("Kit", w.kit);
            t.putBoolean("Built", w.built);
            t.putLong("GrownAfter", w.grownAfter);
            t.putLong("Entry", w.entry.asLong());
            if (w.conservator != null) t.putLong("Conservator", w.conservator.asLong());
            if (w.arena != null) t.putLong("Arena", w.arena.asLong());
            t.putIntArray("Bounds", w.bounds);
            ListTag rooms = new ListTag();
            for (int[] r : w.rooms) rooms.add(new net.minecraft.nbt.IntArrayTag(r));
            t.put("Rooms", rooms);
            all.put(e.getKey().name(), t);
        }
        tag.put("Wings", all);
        return tag;
    }

    static StacksData load(CompoundTag tag) {
        StacksData d = new StacksData();
        d.roll = tag.getInt("Roll");
        CompoundTag all = tag.getCompound("Wings");
        for (String k : all.getAllKeys()) {
            Suite s;
            try {
                s = Suite.valueOf(k);
            } catch (IllegalArgumentException e) {
                continue;
            }
            CompoundTag t = all.getCompound(k);
            Wing w = new Wing();
            w.growth = t.getInt("Growth");
            w.kit = t.getInt("Kit");
            w.built = t.getBoolean("Built");
            w.grownAfter = t.getLong("GrownAfter");
            w.entry = BlockPos.of(t.getLong("Entry"));
            w.conservator = t.contains("Conservator") ? BlockPos.of(t.getLong("Conservator")) : null;
            w.arena = t.contains("Arena") ? BlockPos.of(t.getLong("Arena")) : null;
            int[] b = t.getIntArray("Bounds");
            if (b.length == 6) w.bounds = b;
            for (Tag r : t.getList("Rooms", Tag.TAG_INT_ARRAY)) {
                int[] box = ((net.minecraft.nbt.IntArrayTag) r).getAsIntArray();
                if (box.length == 6) w.rooms.add(box);
            }
            d.wings.put(s, w);
        }
        return d;
    }
}
