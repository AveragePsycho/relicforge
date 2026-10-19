package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What ring one remembers (blight/archivist-inside-design.md I11A), kept with the overworld: where the fight stands
 * ({@link RingProgress}), the ring's own clock (it runs while anyone is inside), the taken ground grafted onto it, and
 * the chunks still to be put right when they next load. The view the blocks show is mirrored in a static for the chunk
 * generator, which runs off the server thread.
 */
public final class InsideState extends SavedData {
    private static final String NAME = RelicForge.MODID + "_inside";

    final RingProgress progress = new RingProgress();
    /** Ring one's own clock: ticks anyone has been inside. Doors, batteries and wells go by it. */
    long time;
    /** Taken ground grafted on, in slot order. */
    final List<Graft> grafts = new ArrayList<>();
    /** Taken cores already grafted (by their id), so none goes on twice. */
    final Set<Integer> grafted = new HashSet<>();
    /** Chunks (packed) that were saved while what they show changed: put right when they next load. */
    final Set<Long> pending = new HashSet<>();
    /** Which layout of ring two's bulkheads this world's blocks were laid with ({@link InsideWork#STACKS_LAYOUT}). */
    int stacks;

    /** A taken core set into a graft slot: where, how wide and how deep its blocks go (they can be broken). */
    public record Graft(int slot, int core, int radius, int depth) {
        public int[] at() {
            List<int[]> slots = RingPlan.graftSlots();
            return slots.get(slot % slots.size());
        }
    }

    /** The view as the generator draws it, off the server thread. */
    private static volatile Snapshot shown = new Snapshot(new RingProgress(), 0);

    public static InsideState of(MinecraftServer server) {
        InsideState s = server.overworld().getDataStorage().computeIfAbsent(InsideState::load, InsideState::new, NAME);
        return s;
    }

    public RingProgress progress() {
        return progress;
    }

    public long time() {
        return time;
    }

    public List<Graft> grafts() {
        return grafts;
    }

    /** Whether district d's put-back pad is lit now (each district's in turn, staggered round the ring). */
    public boolean padLit(int d) {
        return InsideState.padLit(time, d);
    }

    static boolean padLit(long time, int d) {
        return Math.floorMod(time + d * 137L, InsideRules.PAD_EVERY) < InsideRules.PAD_LIT;
    }

    /** The next slot a graft goes in. */
    int nextSlot() {
        return grafts.size();
    }

    /** The view the blocks should show now. */
    public InsidePlan.View view() {
        return new Snapshot(progress, time);
    }

    /** Publishes the view for the generator. */
    void publish() {
        shown = new Snapshot(copy(progress), time);
    }

    /** Off the server thread: the view as last published. */
    static InsidePlan.View shown() {
        return shown;
    }

    /** Everything back as it was before anyone went inside (the fight ended, or a test). */
    void reset() {
        RingProgress fresh = new RingProgress();
        copyInto(fresh, progress);
        progress.learned.clear();
        time = 0;
        setDirty();
    }

    static RingProgress copy(RingProgress p) {
        RingProgress c = new RingProgress();
        copyInto(p, c);
        c.learned.putAll(p.learned);
        return c;
    }

    private static void copyInto(RingProgress from, RingProgress to) {
        System.arraycopy(from.doorOpen, 0, to.doorOpen, 0, from.doorOpen.length);
        System.arraycopy(from.doorOpenedAt, 0, to.doorOpenedAt, 0, from.doorOpenedAt.length);
        System.arraycopy(from.doorPoured, 0, to.doorPoured, 0, from.doorPoured.length);
        System.arraycopy(from.battery, 0, to.battery, 0, from.battery.length);
        System.arraycopy(from.spawnerClean, 0, to.spawnerClean, 0, from.spawnerClean.length);
        System.arraycopy(from.spawnerPoured, 0, to.spawnerPoured, 0, from.spawnerPoured.length);
        System.arraycopy(from.eyeOpen, 0, to.eyeOpen, 0, from.eyeOpen.length);
        System.arraycopy(from.eyePoured, 0, to.eyePoured, 0, from.eyePoured.length);
        System.arraycopy(from.well, 0, to.well, 0, from.well.length);
        to.spokeOpen = from.spokeOpen;
    }

    /** The fight's state as blocks show it (pure; the progress is a copy when published). */
    record Snapshot(RingProgress p, long time) implements InsidePlan.View {
        public boolean clean(int d) { return p.districtClean(d); }
        public boolean doorOpen(int d) { return p.doorOpen[d]; }
        public int battery(int d, int i) { return InsidePlan.batteryLevel(p.battery(d, i)); }
        public boolean spawnerClean(int d, int i) { return p.spawnerClean(d, i); }
        public boolean eyeOpen(int d) { return p.eyeOpen[d]; }
        public int well(int d, int i) { return InsidePlan.wellLevel(p.well(d, i)); }
        public boolean padLit(int d) { return InsideState.padLit(time, d); }
        public boolean bridge(int d) { return p.bridge(d); }
    }

    // ---- saving -----------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag t) {
        RingProgress p = progress;
        t.putLong("Time", time);
        byte[] doors = new byte[p.doorOpen.length];
        for (int i = 0; i < doors.length; i++) doors[i] = (byte) (p.doorOpen[i] ? 1 : 0);
        t.putByteArray("Doors", doors);
        t.putLongArray("DoorAt", p.doorOpenedAt.clone());
        putDoubles(t, "DoorPoured", p.doorPoured);
        putDoubles(t, "Battery", p.battery);
        byte[] spawners = new byte[p.spawnerClean.length];
        for (int i = 0; i < spawners.length; i++) spawners[i] = (byte) (p.spawnerClean[i] ? 1 : 0);
        t.putByteArray("Spawners", spawners);
        putDoubles(t, "SpawnerPoured", p.spawnerPoured);
        byte[] eyes = new byte[p.eyeOpen.length];
        for (int i = 0; i < eyes.length; i++) eyes[i] = (byte) (p.eyeOpen[i] ? 1 : 0);
        t.putByteArray("Eyes", eyes);
        putDoubles(t, "EyePoured", p.eyePoured);
        putDoubles(t, "Wells", p.well);
        t.putBoolean("Spoke", p.spokeOpen);
        CompoundTag learned = new CompoundTag();
        for (Map.Entry<String, Double> e : p.learned.entrySet()) learned.putDouble(e.getKey(), e.getValue());
        t.put("Learned", learned);
        ListTag g = new ListTag();
        for (Graft x : grafts) g.add(new net.minecraft.nbt.IntArrayTag(new int[] {x.slot, x.core, x.radius, x.depth}));
        t.put("Grafts", g);
        t.putIntArray("Grafted", grafted.stream().mapToInt(Integer::intValue).toArray());
        t.putLongArray("Pending", pending.stream().mapToLong(Long::longValue).toArray());
        t.putInt("Stacks", stacks);
        return t;
    }

    private static InsideState load(CompoundTag t) {
        InsideState s = new InsideState();
        RingProgress p = s.progress;
        s.time = t.getLong("Time");
        byte[] doors = t.getByteArray("Doors");
        for (int i = 0; i < Math.min(doors.length, p.doorOpen.length); i++) p.doorOpen[i] = doors[i] != 0;
        long[] at = t.getLongArray("DoorAt");
        System.arraycopy(at, 0, p.doorOpenedAt, 0, Math.min(at.length, p.doorOpenedAt.length));
        getDoubles(t, "DoorPoured", p.doorPoured);
        getDoubles(t, "Battery", p.battery);
        byte[] spawners = t.getByteArray("Spawners");
        for (int i = 0; i < Math.min(spawners.length, p.spawnerClean.length); i++) p.spawnerClean[i] = spawners[i] != 0;
        getDoubles(t, "SpawnerPoured", p.spawnerPoured);
        byte[] eyes = t.getByteArray("Eyes");
        for (int i = 0; i < Math.min(eyes.length, p.eyeOpen.length); i++) p.eyeOpen[i] = eyes[i] != 0;
        getDoubles(t, "EyePoured", p.eyePoured);
        if (t.contains("Wells")) getDoubles(t, "Wells", p.well);
        p.spokeOpen = t.getBoolean("Spoke");
        CompoundTag learned = t.getCompound("Learned");
        for (String k : learned.getAllKeys()) p.learned.put(k, learned.getDouble(k));
        for (Tag x : t.getList("Grafts", Tag.TAG_INT_ARRAY)) {
            int[] v = ((net.minecraft.nbt.IntArrayTag) x).getAsIntArray();
            if (v.length >= 4) s.grafts.add(new Graft(v[0], v[1], v[2], v[3]));
        }
        for (int id : t.getIntArray("Grafted")) s.grafted.add(id);
        for (long c : t.getLongArray("Pending")) s.pending.add(c);
        s.stacks = t.getInt("Stacks");
        return s;
    }

    private static void putDoubles(CompoundTag t, String key, double[] v) {
        ListTag l = new ListTag();
        for (double d : v) l.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        t.put(key, l);
    }

    private static void getDoubles(CompoundTag t, String key, double[] into) {
        ListTag l = t.getList(key, Tag.TAG_DOUBLE);
        for (int i = 0; i < Math.min(l.size(), into.length); i++) into[i] = l.getDouble(i);
    }
}
