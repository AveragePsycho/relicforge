package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.FleshProgress;
import com.jams.relicforge.core.archivist.inside.GuardianState;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.HeartProgress;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.StacksState;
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
    /** Ring two's (the Stacks): its own doors, batteries, copying desks, wells and index stones. */
    final RingProgress stacks = RingProgress.stacks();
    /** Ring three's (the Scriptorium): folio doors, inkwells, quill racks, wells, and its seals (as index stones). */
    final RingProgress three = RingProgress.scriptorium();
    /** The Heart's fight in its chamber: the ledges, the cage, the tendrils cut, which form. */
    final HeartProgress heart = new HeartProgress();
    /** Ring two's ground: its falling stacks, margin notes and catalogue locks, pulled shelves, reshelving nudges. */
    final StacksState stacksGround = new StacksState();
    /** Ring one's obstacles: crust walls burnt through, cysts burst (FleshPlan). */
    final FleshProgress flesh = new FleshProgress();
    /** Each ring's guardian (G5A): asleep, awake at its last battery, or beaten; rings one to three. */
    final GuardianState[] guards = {new GuardianState(progress.battery.length), new GuardianState(stacks.battery.length),
            new GuardianState(three.battery.length)};
    {
        applyGuards();
    }
    /** When ring one's spoke opened (its lift runs from then on), or -1 while shut. */
    long spokeAt = -1;
    /** When ring two's spoke opened (its lift up to ring three runs from then on), or -1 while shut. */
    long twoSpokeAt = -1;
    /** When ring three's lift into the Heart's chamber started running, or -1. */
    long threeSpokeAt = -1;
    /** Ring one's own clock: ticks anyone has been inside. Doors, batteries and wells go by it. */
    long time;
    /** Taken ground grafted on, in slot order. */
    final List<Graft> grafts = new ArrayList<>();
    /** Taken cores already grafted (by their id), so none goes on twice. */
    final Set<Integer> grafted = new HashSet<>();
    /** Chunks (packed) that were saved while what they show changed: put right when they next load. */
    final Set<Long> pending = new HashSet<>();
    /** Which layout of ring two's bulkheads this world's blocks were laid with ({@link InsideWork#STACKS_LAYOUT}). */
    int stacksLayout;
    /** Which layout the rings' blocks were laid with ({@link InsideWork#SEEDED_LAYOUT}). */
    int layout;

    /** A taken core set into a graft slot: where, how wide and how deep its blocks go (they can be broken). */
    public record Graft(int slot, int core, int radius, int depth) {
        public int[] at() {
            List<int[]> slots = RingPlan.graftSlots();
            return slots.get(slot % slots.size());
        }
    }

    /** The view as the generator draws it, off the server thread. */
    private static volatile Snapshot shown = new Snapshot(new RingProgress(), RingProgress.stacks(), RingProgress.scriptorium(), new HeartProgress(), 0, new StacksState(),
            new FleshProgress());

    public static InsideState of(MinecraftServer server) {
        InsideState s = server.overworld().getDataStorage().computeIfAbsent(InsideState::load, InsideState::new, NAME);
        return s;
    }

    public RingProgress progress() {
        return progress;
    }

    /** Ring two's progress. */
    public RingProgress stacks() {
        return stacks;
    }

    /** Ring one's obstacles. */
    public FleshProgress flesh() {
        return flesh;
    }

    /** Ring three's progress. */
    public RingProgress three() {
        return three;
    }

    /** The Heart's fight in its chamber. */
    public HeartProgress heart() {
        return heart;
    }

    /** A ring's progress (1 ring one, 2 ring two, 3 ring three). */
    /** Ring {@code ring}'s guardian (1-3). */
    public GuardianState guard(int ring) {
        return guards[Math.max(1, Math.min(3, ring)) - 1];
    }

    /** Each ring's spoke held shut while its guardian stands. */
    void applyGuards() {
        for (int r = 1; r <= 3; r++) guard(r).apply(ring(r));
    }

    public RingProgress ring(int ring) {
        return ring == 3 ? three : ring == 2 ? stacks : progress;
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
        return new Snapshot(progress, stacks, three, heart, time, stacksGround, flesh);
    }

    /** Publishes the view for the generator. */
    void publish() {
        shown = new Snapshot(progress.copy(), stacks.copy(), three.copy(), heart.copy(), time, stacksGround.copy(), flesh.copy());
    }

    /** Off the server thread: the view as last published. */
    static InsidePlan.View shown() {
        return shown;
    }

    /** Everything back as it was before anyone went inside (the fight ended, or a test). */
    void reset() {
        RingProgress.copyInto(progress.fresh(), progress);
        progress.learned.clear();
        RingProgress.copyInto(stacks.fresh(), stacks);
        stacks.learned.clear();
        RingProgress.copyInto(three.fresh(), three);
        three.learned.clear();
        heart.reset();
        stacksGround.reset();
        flesh.reset();
        for (GuardianState g : guards) g.reset();
        applyGuards();
        spokeAt = -1;
        twoSpokeAt = -1;
        threeSpokeAt = -1;
        time = 0;
        setDirty();
    }

    /** The fight's state as blocks show it (pure; the progress is a copy when published). */
    record Snapshot(RingProgress p, RingProgress two, RingProgress tri, HeartProgress h, long time, StacksState sg, FleshProgress f) implements InsidePlan.View {
        public boolean clean(int d) { return p.districtClean(d); }
        public boolean doorOpen(int d) { return p.doorOpen[d]; }
        public int battery(int d, int i) { return InsidePlan.batteryLevel(p.battery(d, i)); }
        public boolean spawnerClean(int d, int i) { return p.spawnerClean(d, i); }
        public boolean eyeOpen(int d) { return p.eyeOpen[d]; }
        public int well(int d, int i) { return InsidePlan.wellLevel(p.well(d, i)); }
        public boolean padLit(int d) { return InsideState.padLit(time, d); }
        public boolean bridge(int d) { return p.bridge(d); }
        public boolean gatesOpen(int d) { return FleshPlan.gatesOpen(time); }
        public boolean crustBurnt(int d, int wall) { return f.burnt(d, wall); }
        public boolean cystBurst(int d, int i) { return f.burst(d, i, time); }
        public StacksPlan.View stacks() { return sg.over(new Stacks(two, time), time); }
        public ScriptoriumPlan.View three() { return new Scriptorium(tri, time); }
        public HeartPlan.View heart() { return h.view(); }
    }

    /** Ring two as blocks show it. */
    record Stacks(RingProgress p, long time) implements StacksPlan.View {
        public boolean clean(int d) { return p.districtClean(d); }
        public boolean doorOpen(int d) { return p.doorOpen[d]; }
        public int battery(int d, int i) { return InsidePlan.batteryLevel(p.battery(d, i)); }
        public boolean deskClean(int d, int i) { return p.spawnerClean(d, i); }
        public boolean eyeOpen(int d) { return p.eyeOpen[d]; }
        public int well(int d, int i) { return InsidePlan.wellLevel(p.well(d, i)); }
        public boolean indexLit(int d) { return p.indexLit[d]; }
        public boolean padLit(int d) { return InsideState.padLit(time, d + 3); }
    }

    /** Ring three as blocks show it (its pads lit on their own stagger; a seal is its index stone lit). */
    record Scriptorium(RingProgress p, long time) implements ScriptoriumPlan.View {
        public boolean clean(int d) { return p.districtClean(d); }
        public boolean doorOpen(int d) { return p.doorOpen[d]; }
        public int inkwell(int d, int i) { return InsidePlan.batteryLevel(p.battery(d, i)); }
        public boolean rackClean(int d, int i) { return p.spawnerClean(d, i); }
        public boolean eyeOpen(int d) { return p.eyeOpen[d]; }
        public int well(int d, int i) { return InsidePlan.wellLevel(p.well(d, i)); }
        public boolean sealed(int d) { return p.indexLit[d]; }
        public boolean padLit(int d) { return InsideState.padLit(time, d + 1); }
        public boolean gateOpen(int d, int i) { return p.gateOpen(d, i); }
    }

    // ---- saving -----------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putLong("Time", time);
        putRing(t, "", progress);
        putRing(t, "Two", stacks);
        putRing(t, "Three", three);
        t.putLong("SpokeAt", spokeAt);
        t.putLong("TwoSpokeAt", twoSpokeAt);
        t.putLong("ThreeSpokeAt", threeSpokeAt);
        t.putInt("HeartForm", heart.form);
        putDoubles(t, "HeartLedges", heart.ledge);
        t.putInt("HeartCracks", heart.cracks);
        t.putInt("HeartCut", heart.cutMask);
        t.putInt("HeartRecall", heart.recallStrength);
        t.putLong("HeartFormAt", heart.formAt);
        t.putInt("HeartBars", heart.bars);
        t.putIntArray("HeartRoom", heart.arena.save());
        ListTag g = new ListTag();
        for (Graft x : grafts) g.add(new net.minecraft.nbt.IntArrayTag(new int[] {x.slot, x.core, x.radius, x.depth}));
        t.put("Grafts", g);
        t.putIntArray("Grafted", grafted.stream().mapToInt(Integer::intValue).toArray());
        t.putLongArray("Pending", pending.stream().mapToLong(Long::longValue).toArray());
        t.putInt("Stacks", stacksLayout);
        t.putInt("Layout", layout);
        t.putByteArray("TwoLocks", bytes(stacksGround.lockOpen));
        t.putLongArray("TwoGround", stacksGround.times());
        t.putIntArray("TwoMarks", stacksGround.marks);
        t.putIntArray("TwoReshelve", stacksGround.reshelveBump);
        CompoundTag fl = new CompoundTag();
        putDoubles(fl, "CrustPoured", flesh.crustPoured);
        fl.putByteArray("CrustBurnt", bytes(flesh.crustBurnt));
        fl.putLongArray("Cysts", flesh.cystAt.clone());
        t.put("Flesh", fl);
        for (int r = 0; r < guards.length; r++) {
            GuardianState gd = guards[r];
            CompoundTag gt = new CompoundTag();
            gt.putInt("State", gd.state);
            gt.putInt("Guarded", gd.guarded);
            gt.putByteArray("LitAtWake", bytes(gd.litAtWake));
            gt.putLong("CalmUntil", gd.calmUntil);
            t.put("Guard" + (r + 1), gt);
        }
        return t;
    }

    private static InsideState load(CompoundTag t) {
        InsideState s = new InsideState();
        s.time = t.getLong("Time");
        getRing(t, "", s.progress);
        getRing(t, "Two", s.stacks);
        getRing(t, "Three", s.three);
        s.spokeAt = t.contains("SpokeAt") ? t.getLong("SpokeAt") : -1;
        s.twoSpokeAt = t.contains("TwoSpokeAt") ? t.getLong("TwoSpokeAt") : -1;
        s.threeSpokeAt = t.contains("ThreeSpokeAt") ? t.getLong("ThreeSpokeAt") : -1;
        s.heart.form = t.contains("HeartForm") ? t.getInt("HeartForm") : HeartProgress.NONE;
        getDoubles(t, "HeartLedges", s.heart.ledge);
        s.heart.cracks = t.getInt("HeartCracks");
        s.heart.cutMask = t.getInt("HeartCut");
        s.heart.recallStrength = t.getInt("HeartRecall");
        s.heart.formAt = t.getLong("HeartFormAt");
        s.heart.bars = t.contains("HeartBars") ? t.getInt("HeartBars") : HeartPlan.BARS;
        s.heart.arena.load(t.contains("HeartRoom") ? t.getIntArray("HeartRoom") : null);
        for (Tag x : t.getList("Grafts", Tag.TAG_INT_ARRAY)) {
            int[] v = ((net.minecraft.nbt.IntArrayTag) x).getAsIntArray();
            if (v.length >= 4) s.grafts.add(new Graft(v[0], v[1], v[2], v[3]));
        }
        for (int id : t.getIntArray("Grafted")) s.grafted.add(id);
        for (long c : t.getLongArray("Pending")) s.pending.add(c);
        s.stacksLayout = t.getInt("Stacks");
        s.layout = t.getInt("Layout");
        bools(t.getByteArray("TwoLocks"), s.stacksGround.lockOpen);
        s.stacksGround.times(t.getLongArray("TwoGround"));
        int[] marks = t.getIntArray("TwoMarks"), bump = t.getIntArray("TwoReshelve");
        System.arraycopy(marks, 0, s.stacksGround.marks, 0, Math.min(marks.length, s.stacksGround.marks.length));
        System.arraycopy(bump, 0, s.stacksGround.reshelveBump, 0, Math.min(bump.length, s.stacksGround.reshelveBump.length));
        CompoundTag fl = t.getCompound("Flesh");
        getDoubles(fl, "CrustPoured", s.flesh.crustPoured);
        bools(fl.getByteArray("CrustBurnt"), s.flesh.crustBurnt);
        long[] cysts = fl.getLongArray("Cysts");
        System.arraycopy(cysts, 0, s.flesh.cystAt, 0, Math.min(cysts.length, s.flesh.cystAt.length));
        for (int r = 0; r < s.guards.length; r++) {
            GuardianState g = s.guards[r];
            CompoundTag gt = t.getCompound("Guard" + (r + 1));
            g.state = gt.getInt("State");
            g.guarded = gt.contains("Guarded") ? gt.getInt("Guarded") : -1;
            bools(gt.getByteArray("LitAtWake"), g.litAtWake);
            g.calmUntil = gt.contains("CalmUntil") ? gt.getLong("CalmUntil") : -1;
        }
        s.applyGuards();
        return s;
    }

    /** A ring's progress under keys prefixed by {@code k} (ring one's have none, as they always did). */
    private static void putRing(CompoundTag t, String k, RingProgress p) {
        t.putByteArray(k + "Doors", bytes(p.doorOpen));
        t.putLongArray(k + "DoorAt", p.doorOpenedAt.clone());
        putDoubles(t, k + "DoorPoured", p.doorPoured);
        putDoubles(t, k + "Battery", p.battery);
        t.putByteArray(k + "Spawners", bytes(p.spawnerClean));
        putDoubles(t, k + "SpawnerPoured", p.spawnerPoured);
        t.putByteArray(k + "Eyes", bytes(p.eyeOpen));
        putDoubles(t, k + "EyePoured", p.eyePoured);
        putDoubles(t, k + "Wells", p.well);
        t.putByteArray(k + "Index", bytes(p.indexLit));
        putDoubles(t, k + "IndexPoured", p.indexPoured);
        t.putByteArray(k + "Gates", bytes(p.gateOpen));
        putDoubles(t, k + "GatePoured", p.gatePoured);
        t.putBoolean(k + "Spoke", p.spokeOpen);
        CompoundTag learned = new CompoundTag();
        for (Map.Entry<String, Double> e : p.learned.entrySet()) learned.putDouble(e.getKey(), e.getValue());
        t.put(k + "Learned", learned);
    }

    private static void getRing(CompoundTag t, String k, RingProgress p) {
        bools(t.getByteArray(k + "Doors"), p.doorOpen);
        long[] at = t.getLongArray(k + "DoorAt");
        System.arraycopy(at, 0, p.doorOpenedAt, 0, Math.min(at.length, p.doorOpenedAt.length));
        getDoubles(t, k + "DoorPoured", p.doorPoured);
        getDoubles(t, k + "Battery", p.battery);
        bools(t.getByteArray(k + "Spawners"), p.spawnerClean);
        getDoubles(t, k + "SpawnerPoured", p.spawnerPoured);
        bools(t.getByteArray(k + "Eyes"), p.eyeOpen);
        getDoubles(t, k + "EyePoured", p.eyePoured);
        if (t.contains(k + "Wells")) getDoubles(t, k + "Wells", p.well);
        bools(t.getByteArray(k + "Index"), p.indexLit);
        getDoubles(t, k + "IndexPoured", p.indexPoured);
        bools(t.getByteArray(k + "Gates"), p.gateOpen);
        getDoubles(t, k + "GatePoured", p.gatePoured);
        p.spokeOpen = t.getBoolean(k + "Spoke");
        CompoundTag learned = t.getCompound(k + "Learned");
        for (String key : learned.getAllKeys()) p.learned.put(key, learned.getDouble(key));
    }

    private static byte[] bytes(boolean[] v) {
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) b[i] = (byte) (v[i] ? 1 : 0);
        return b;
    }

    private static void bools(byte[] b, boolean[] into) {
        for (int i = 0; i < Math.min(b.length, into.length); i++) into[i] = b[i] != 0;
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
