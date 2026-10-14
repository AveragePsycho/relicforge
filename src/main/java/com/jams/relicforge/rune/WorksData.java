package com.jams.relicforge.rune;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Items sliding along channels in one level (Runeworks): each is a stack bound for an Intake, arriving at a set
 * game time. They're queued records, not entities; clients are shown the nearest few moving (TransitPacket).
 * Saved, so a stack mid-channel isn't lost to a restart.
 */
public final class WorksData extends SavedData {
    private static final String NAME = "relicforge_works";

    /** A stack on its way: from an Outflow face to an Intake face, arriving at {@code arrive}. */
    public static final class Transit {
        final ItemStack stack;
        final BlockPos fromPos, toPos;
        final Direction fromFace, toFace;
        final long arrive;

        Transit(ItemStack stack, BlockPos fromPos, Direction fromFace, BlockPos toPos, Direction toFace, long arrive) {
            this.stack = stack;
            this.fromPos = fromPos;
            this.fromFace = fromFace;
            this.toPos = toPos;
            this.toFace = toFace;
            this.arrive = arrive;
        }

        long from() {
            return ArrayRuntime.id(fromPos, fromFace);
        }

        long to() {
            return ArrayRuntime.id(toPos, toFace);
        }
    }

    final List<Transit> transits = new ArrayList<>();

    public static WorksData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WorksData::load, WorksData::new, NAME);
    }

    void add(Transit t) {
        transits.add(t);
        setDirty();
    }

    /** Transits due by {@code now}, taken off the list. */
    List<Transit> due(long now) {
        List<Transit> out = new ArrayList<>();
        transits.removeIf(t -> {
            if (t.arrive > now) return false;
            out.add(t);
            return true;
        });
        if (!out.isEmpty()) setDirty();
        return out;
    }

    /** Items on their way to each Intake (by face id), and leaving each Outflow. */
    Map<Long, Integer> bound() {
        Map<Long, Integer> m = new HashMap<>();
        for (Transit t : transits) m.merge(t.to(), t.stack.getCount(), Integer::sum);
        return m;
    }

    Map<Long, Integer> leaving() {
        Map<Long, Integer> m = new HashMap<>();
        for (Transit t : transits) m.merge(t.from(), t.stack.getCount(), Integer::sum);
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Transit t : transits) {
            CompoundTag e = new CompoundTag();
            e.put("Item", t.stack.save(new CompoundTag()));
            e.putLong("From", t.fromPos.asLong());
            e.putByte("FromFace", (byte) t.fromFace.get3DDataValue());
            e.putLong("To", t.toPos.asLong());
            e.putByte("ToFace", (byte) t.toFace.get3DDataValue());
            e.putLong("Arrive", t.arrive);
            list.add(e);
        }
        tag.put("Transits", list);
        return tag;
    }

    public static WorksData load(CompoundTag tag) {
        WorksData d = new WorksData();
        for (Tag x : tag.getList("Transits", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            ItemStack s = ItemStack.of(e.getCompound("Item"));
            if (s.isEmpty()) continue;
            d.transits.add(new Transit(s, BlockPos.of(e.getLong("From")), Direction.from3DDataValue(e.getByte("FromFace")),
                    BlockPos.of(e.getLong("To")), Direction.from3DDataValue(e.getByte("ToFace")), e.getLong("Arrive")));
        }
        return d;
    }
}
