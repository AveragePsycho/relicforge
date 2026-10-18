package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.fight.Bleed;
import com.jams.relicforge.core.archivist.fight.CoreShape;
import com.jams.relicforge.core.archivist.fight.CrackShape;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Act 1's own record (the opening), kept on the overworld beside {@code ArchivistState}: the fight's clock, the blows
 * on the dome, every core of ground taken, the cracks in the wall, the bleeds and how far each has got, the field
 * stations and the Hives they spread. The blocks themselves are in the {@link DamageJournal}.
 */
public final class FightData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_archivist_opening";

    /** A core of ground an arm took (its blocks are kept in {@link TakenGround}). */
    public static final class Core {
        public int id;
        public CoreShape shape;
        /** The surface's height round its middle, and when it was taken (fight clock). */
        public int surface;
        public long at;
        /** Whether one of its own arms has since set it down (wrong way up) somewhere. */
        public boolean putBack;
        /** Whether it is all gone from the ground yet. */
        public boolean lifted;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putIntArray("Shape", new int[]{shape.cx(), shape.cz(), shape.radius(), shape.depth(), shape.seed()});
            t.putInt("Surface", surface);
            t.putLong("At", at);
            t.putBoolean("PutBack", putBack);
            t.putBoolean("Lifted", lifted);
            return t;
        }

        static Core load(CompoundTag t) {
            Core c = new Core();
            c.id = t.getInt("Id");
            int[] s = t.getIntArray("Shape");
            c.shape = s.length == 5 ? new CoreShape(s[0], s[1], s[2], s[3], s[4]) : new CoreShape(0, 0, 1, 1, 0);
            c.surface = t.getInt("Surface");
            c.at = t.getLong("At");
            c.putBack = t.getBoolean("PutBack");
            c.lifted = t.getBoolean("Lifted");
            return c;
        }
    }

    /** A crack in the wall: where round it (radians from +x), its shape, and the chunks already split open. */
    public static final class Crack {
        public int id;
        public double angle;
        public CrackShape shape;
        /** Whether the arm has struck and split it (its bleed started). */
        public boolean split;
        public final Set<Long> done = new HashSet<>();
        /** rf439: the chunks of the dark between's wall already split where this crack comes out. */
        public final Set<Long> doneBeyond = new HashSet<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putDouble("Angle", angle);
            t.putIntArray("Shape", new int[]{shape.u(), shape.height(), shape.width(), shape.seed()});
            t.putBoolean("Split", split);
            t.putLongArray("Done", done.stream().mapToLong(Long::longValue).toArray());
            t.putLongArray("DoneBeyond", doneBeyond.stream().mapToLong(Long::longValue).toArray());
            return t;
        }

        static Crack load(CompoundTag t) {
            Crack c = new Crack();
            c.id = t.getInt("Id");
            c.angle = t.getDouble("Angle");
            int[] s = t.getIntArray("Shape");
            c.shape = s.length == 4 ? new CrackShape(s[0], s[1], s[2], s[3]) : CrackShape.pick(0, 0);
            c.split = t.getBoolean("Split");
            for (long l : t.getLongArray("Done")) c.done.add(l);
            for (long l : t.getLongArray("DoneBeyond")) c.doneBeyond.add(l);
            return c;
        }
    }

    /** A Backrooms level bleeding in: its shape, how far it has got, its floor's height step by step. */
    public static final class Run {
        public int id;
        public Bleed bleed;
        public double reached;
        /** The floor's height for each 4-block step along it (a pool has one, at step 0). */
        public final Map<Integer, Integer> base = new HashMap<>();
        /** Chunks it reached while they weren't loaded: laid when they next are. */
        public final Set<Long> waiting = new HashSet<>();

        public boolean grown() {
            return reached >= bleed.length();
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putInt("Kind", bleed.kind());
            t.putDouble("Ox", bleed.ox());
            t.putDouble("Oz", bleed.oz());
            t.putDouble("Angle", bleed.angle());
            t.putInt("Length", bleed.length());
            t.putInt("Width", bleed.width());
            t.putInt("Seed", bleed.seed());
            t.putString("Level", bleed.level());
            t.putDouble("Reached", reached);
            CompoundTag b = new CompoundTag();
            base.forEach((k, v) -> b.putInt(Integer.toString(k), v));
            t.put("Base", b);
            t.putLongArray("Waiting", waiting.stream().mapToLong(Long::longValue).toArray());
            return t;
        }

        static Run load(CompoundTag t) {
            Run r = new Run();
            r.id = t.getInt("Id");
            r.bleed = new Bleed(t.getInt("Kind"), t.getDouble("Ox"), t.getDouble("Oz"), t.getDouble("Angle"), t.getInt("Length"),
                    t.getInt("Width"), t.getInt("Seed"), t.getString("Level"));
            r.reached = t.getDouble("Reached");
            CompoundTag b = t.getCompound("Base");
            for (String k : b.getAllKeys()) {
                try {
                    r.base.put(Integer.parseInt(k), b.getInt(k));
                } catch (NumberFormatException ignored) {
                }
            }
            for (long l : t.getLongArray("Waiting")) r.waiting.add(l);
            return r;
        }
    }

    /** A field station: its pod's middle, its seed, its heart, the nodes holding the heart, the Hive it spread. */
    public static final class Post {
        public int id;
        public BlockPos pod;
        public int seed;
        public BlockPos heart;
        public final List<BlockPos> nodes = new ArrayList<>();
        public long born;
        public boolean alive = true;
        public long hive = Long.MIN_VALUE;
        /** Blocks harvested so far (it stops at a cap). */
        public int harvested;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.put("Pod", NbtUtils.writeBlockPos(pod));
            t.putInt("Seed", seed);
            t.put("Heart", NbtUtils.writeBlockPos(heart));
            ListTag n = new ListTag();
            for (BlockPos p : nodes) n.add(NbtUtils.writeBlockPos(p));
            t.put("Nodes", n);
            t.putLong("Born", born);
            t.putBoolean("Alive", alive);
            t.putLong("Hive", hive);
            t.putInt("Harvested", harvested);
            return t;
        }

        static Post load(CompoundTag t) {
            Post p = new Post();
            p.id = t.getInt("Id");
            p.pod = NbtUtils.readBlockPos(t.getCompound("Pod"));
            p.seed = t.getInt("Seed");
            p.heart = NbtUtils.readBlockPos(t.getCompound("Heart"));
            for (Tag x : t.getList("Nodes", Tag.TAG_COMPOUND)) p.nodes.add(NbtUtils.readBlockPos((CompoundTag) x));
            p.born = t.getLong("Born");
            p.alive = t.getBoolean("Alive");
            p.hive = t.getLong("Hive");
            p.harvested = t.getInt("Harvested");
            return p;
        }
    }

    /** Whether Act 1 has begun in this world (it stays begun: the damage is real until the Godbox). */
    public boolean begun;
    /** The fight's clock: ticks with someone online since the first blow. */
    public long clock;
    public int strikes;
    public long lastStrike = Long.MIN_VALUE;
    public int taken;
    public long lastTake = Long.MIN_VALUE;
    public int dropped;
    public long lastStation = Long.MIN_VALUE;
    /** Hills its own arms have set back down. */
    public int putBacks;
    /** Where over the dish the dome was first struck (over the most people, or spawn). */
    public int tearX, tearZ;
    public int nextId = 1;
    public final List<Core> cores = new ArrayList<>();
    public final List<Crack> cracks = new ArrayList<>();
    public final List<Run> runs = new ArrayList<>();
    public final List<Post> posts = new ArrayList<>();
    /** Hives the field stations spread (the Godbox takes them away). */
    public final Set<Long> hives = new HashSet<>();

    public static FightData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FightData::load, FightData::new, NAME);
    }

    public int id() {
        setDirty();
        return nextId++;
    }

    public int standing() {
        int n = 0;
        for (Post p : posts) if (p.alive) n++;
        return n;
    }

    public Core core(int id) {
        for (Core c : cores) if (c.id == id) return c;
        return null;
    }

    /** Forgets everything (after the Godbox, or a test reset); the journal is cleared on its own. */
    public void reset() {
        begun = false;
        clock = 0;
        strikes = 0;
        lastStrike = Long.MIN_VALUE;
        taken = 0;
        lastTake = Long.MIN_VALUE;
        dropped = 0;
        lastStation = Long.MIN_VALUE;
        putBacks = 0;
        cores.clear();
        cracks.clear();
        runs.clear();
        posts.clear();
        hives.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putBoolean("Begun", begun);
        t.putLong("Clock", clock);
        t.putInt("Strikes", strikes);
        t.putLong("LastStrike", lastStrike);
        t.putInt("Taken", taken);
        t.putLong("LastTake", lastTake);
        t.putInt("Dropped", dropped);
        t.putLong("LastStation", lastStation);
        t.putInt("PutBacks", putBacks);
        t.putIntArray("Tear", new int[]{tearX, tearZ});
        t.putInt("NextId", nextId);
        ListTag cs = new ListTag();
        for (Core c : cores) cs.add(c.save());
        t.put("Cores", cs);
        ListTag ks = new ListTag();
        for (Crack c : cracks) ks.add(c.save());
        t.put("Cracks", ks);
        ListTag rs = new ListTag();
        for (Run r : runs) rs.add(r.save());
        t.put("Runs", rs);
        ListTag ps = new ListTag();
        for (Post p : posts) ps.add(p.save());
        t.put("Posts", ps);
        t.putLongArray("Hives", hives.stream().mapToLong(Long::longValue).toArray());
        return t;
    }

    private static FightData load(CompoundTag t) {
        FightData d = new FightData();
        d.begun = t.getBoolean("Begun");
        d.clock = t.getLong("Clock");
        d.strikes = t.getInt("Strikes");
        d.lastStrike = t.getLong("LastStrike");
        d.taken = t.getInt("Taken");
        d.lastTake = t.getLong("LastTake");
        d.dropped = t.getInt("Dropped");
        d.lastStation = t.getLong("LastStation");
        d.putBacks = t.getInt("PutBacks");
        int[] tear = t.getIntArray("Tear");
        if (tear.length == 2) {
            d.tearX = tear[0];
            d.tearZ = tear[1];
        }
        d.nextId = Math.max(1, t.getInt("NextId"));
        for (Tag x : t.getList("Cores", Tag.TAG_COMPOUND)) d.cores.add(Core.load((CompoundTag) x));
        for (Tag x : t.getList("Cracks", Tag.TAG_COMPOUND)) d.cracks.add(Crack.load((CompoundTag) x));
        for (Tag x : t.getList("Runs", Tag.TAG_COMPOUND)) d.runs.add(Run.load((CompoundTag) x));
        for (Tag x : t.getList("Posts", Tag.TAG_COMPOUND)) d.posts.add(Post.load((CompoundTag) x));
        for (long l : t.getLongArray("Hives")) d.hives.add(l);
        return d;
    }
}
