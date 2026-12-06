package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightSleeperBlock;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Tender;
import com.jams.relicforge.entity.BlightConstruct;
import com.jams.relicforge.entity.BlightTender;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Hive's Tenders at work (rf211; part 4, the Works, step 3; project file blight/blight-works-design.md section 8).
 * Sleepers are blocks in its walls (logged per Hive); every couple of seconds the Hive looks at what needs doing and
 * hands it out, to a Tender already awake or by waking the nearest sleeper as the kind the work needs (Jams's answers
 * 44A to 48A):
 * <ul>
 * <li>Menders mend the Works once they have stood (the builder only raises them; after that, kill the Menders and
 *     repairs stop), scaffold first then the block; they also take apart creatures that die in the territory.</li>
 * <li>Lancets go for intruders the Hive has noticed: dart in, strike, dart away; a struck player is marked.</li>
 * <li>Porters carry: items left lying in the territory, things from chests nobody is guarding, the remains the
 *     Menders have taken apart (food for the Hive), and new sleepers and Seers from the Foundry to the walls.</li>
 * <li>Seers cling under the Works' overhangs and watch; one that sees you long enough makes the Hive notice you.</li>
 * <li>Sealers plug breaches in the Works with resin while someone is near (Menders replace the resin later).</li>
 * <li>Noticed, the walls round you open at once (the swarm), Lancets first. Six or more fold into each other: a
 *     Warden-sized construct round a Lancet swarm, a plug over a wide breach, a bridge over a gap in a Tender's way.</li>
 * </ul>
 * Done, a Tender walks to the nearest Blight wall and folds back into it (it becomes a sleeper there).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Tenders {
    private Tenders() {}

    /** What a Tender is doing. */
    public enum Type { NONE, REPAIR, SEAL, ATTACK, FETCH, STEAL, RENDER, SALVAGE, DELIVER, KIT, HOME, ASSEMBLE, WATCH, TAKE, HAUL }

    /** A Tender's task (not saved: after a reload it starts idle and goes home). */
    public static final class Task {
        public Type type = Type.NONE;
        public BlockPos pos;
        public Part part;
        public UUID target;
        public int ticks;
        Salvage salvage;
        boolean seerKit;

        void set(Type t, BlockPos p) {
            type = t;
            pos = p == null ? null : p.immutable();
            part = null;
            target = null;
            ticks = 0;
            salvage = null;
        }

        /** What it is working on, so two aren't sent to the same thing. */
        Object key() {
            return switch (type) {
                case REPAIR, SEAL, STEAL, KIT, TAKE -> pos == null ? null : pos.asLong();
                case FETCH -> target;
                case RENDER, SALVAGE -> salvage;
                default -> null;
            };
        }
    }

    /** A creature that died in the territory, waiting to be taken apart and carried off. */
    static final class Salvage {
        final BlockPos pos;
        final String type;
        final int food;
        final long at;
        boolean rendered;

        Salvage(BlockPos pos, String type, int food, long at) {
            this.pos = pos;
            this.type = type;
            this.food = food;
            this.at = at;
        }
    }

    /** Six or more Tenders folding into each other. */
    enum Fold { CONSTRUCT, PLUG, BRIDGE }

    static final class Assembly {
        final Fold kind;
        final Vec3 at;
        final List<UUID> members = new ArrayList<>();
        final long start;
        /** A plug's cells; a bridge's far end. */
        final List<BlockPos> cells = new ArrayList<>();
        UUID foe;

        Assembly(Fold kind, Vec3 at, long start) {
            this.kind = kind;
            this.at = at;
            this.start = start;
        }
    }

    /** A bridge of folded Tenders: its blocks, and when it comes apart into Tenders again. */
    record Bridge(List<BlockPos> blocks, int tenders, long until) {}

    /** What a Hive is keeping track of for its Tenders (not saved; worked out again as it goes). */
    static final class State {
        final Map<Long, Part> repairs = new HashMap<>();
        final Map<UUID, Long> noticed = new HashMap<>();
        final List<Salvage> salvage = new ArrayList<>();
        final List<Assembly> assemblies = new ArrayList<>();
        final List<Bridge> bridges = new ArrayList<>();
        final Set<Long> bridgeAsks = new HashSet<>();
        long chestAt, takeAt;
    }

    private static final Map<Long, State> STATES = new HashMap<>();
    private static final int MAX_REPAIRS = 256;

    static State state(Hives.Hive h) {
        return STATES.computeIfAbsent(h.id, k -> new State());
    }

    // --- the Works tell it what's broken ----------------------------------------------------------------------

    /** A stood Work is missing a block: a Mender's job (a Sealer's first if someone is near and it's a hole). */
    static void repair(Hives.Hive h, BlockPos pos, Part part) {
        State st = state(h);
        if (st.repairs.size() < MAX_REPAIRS || st.repairs.containsKey(pos.asLong())) st.repairs.put(pos.asLong(), part);
    }

    /** Who the Hive has noticed, and until when (rf214: what its defences fire at). */
    static Map<UUID, Long> noticed(Hives.Hive h) {
        State st = STATES.get(h.id);
        return st == null ? Map.of() : java.util.Collections.unmodifiableMap(st.noticed);
    }

    static void fixed(Hives.Hive h, BlockPos pos) {
        State st = STATES.get(h.id);
        if (st != null) st.repairs.remove(pos.asLong());
    }

    // --- sleepers -----------------------------------------------------------------------------------------------

    static void addSleeper(Hives.Hive h, BlockPos pos) {
        h.sleepers.add(pos.asLong());
    }

    /** A sleeper block is gone (woken, broken, replaced): it leaves its Hive's log. */
    public static void sleeperGone(ServerLevel level, BlockPos pos) {
        Hives hs = Hives.of(level);
        for (Hives.Hive h : hs.all()) {
            if (h.sleepers.remove(pos.asLong())) {
                hs.setDirty();
                return;
            }
        }
    }

    /** Wakes the sleeper nearest {@code near} (within {@code reach}) as a Tender of {@code kind}; null if none can. */
    static BlightTender wake(ServerLevel level, Hives.Hive h, Tender.Kind kind, BlockPos near, double reach, int strain) {
        long best = Long.MIN_VALUE;
        double bd = reach * reach;
        List<Long> dead = new ArrayList<>();
        for (long l : h.sleepers) {
            BlockPos p = BlockPos.of(l);
            double d = p.distSqr(near);
            if (d > bd) continue;
            if (!level.isLoaded(p)) continue;
            if (!asleep(level.getBlockState(p))) {
                dead.add(l);
                continue;
            }
            if (face(level, p, kind) == null) continue;
            bd = d;
            best = l;
        }
        for (long l : dead) h.sleepers.remove(l);
        if (best == Long.MIN_VALUE) return null;
        return wakeAt(level, h, BlockPos.of(best), kind, strain);
    }

    /** The open face a Tender can come out of (up and sideways first; Seers out of ceilings). */
    static Direction face(ServerLevel level, BlockPos p, Tender.Kind kind) {
        Direction[] order = kind == Tender.Kind.SEER ? new Direction[]{Direction.DOWN}
                : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};
        for (Direction d : order) {
            BlockPos a = p.relative(d);
            if (level.getBlockState(a).getCollisionShape(level, a).isEmpty() && level.getFluidState(a).isEmpty()) return d;
        }
        return null;
    }

    static BlightTender wakeAt(ServerLevel level, Hives.Hive h, BlockPos p, Tender.Kind kind, int strain) {
        Direction d = face(level, p, kind);
        if (d == null) return null;
        BlockState was = level.getBlockState(p);
        int arms = was.hasProperty(BlightSleeperBlock.ARMS) ? was.getValue(BlightSleeperBlock.ARMS) : HiveWorks.plan(h).order();
        // It leaves its panel behind as an empty socket, and comes back to it (rf222).
        level.setBlock(p, was.setValue(BlightSleeperBlock.EMPTY, true), 3);
        h.sleepers.remove(p.asLong());
        BlightTender t = spawn(level, h, Vec3.atBottomCenterOf(p.relative(d)), kind, arms, d, strain);
        if (t != null) t.home = p.immutable();
        return t;
    }

    /** A sleeper with its Tender in it. */
    static boolean asleep(BlockState s) {
        return s.is(ModBlocks.BLIGHT_SLEEPER.get()) && !s.getValue(BlightSleeperBlock.EMPTY);
    }

    /** A sleeper's socket with its Tender out (rf222). */
    static boolean socket(BlockState s) {
        return s.is(ModBlocks.BLIGHT_SLEEPER.get()) && s.getValue(BlightSleeperBlock.EMPTY);
    }

    static BlightTender spawn(ServerLevel level, Hives.Hive h, Vec3 at, Tender.Kind kind, int arms, Direction face, int strain) {
        BlightTender t = ModEntities.BLIGHT_TENDER.get().create(level);
        if (t == null) return null;
        double y = face == Direction.DOWN && kind == Tender.Kind.SEER ? at.y + 1 - t.getBbHeight() : at.y;
        t.moveTo(at.x, y, at.z, level.getRandom().nextFloat() * 360, 0);
        t.setup(kind, arms, h.aspect.colour, h.id, face);
        Blight.sovereign(t, strain, h.aspect, h.id);
        if (!level.addFreshEntity(t)) return null;
        level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 0.7f, 1.4f);
        SceneFx.tint(level, h.aspect.colour, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(at.x, at.y + 0.3, at.z), 0.375f, 2); // was dust(h.aspect.colour)
        return t;
    }

    /** Debug (/relicforge blight tenders KIND): one Tender of the Hive, standing at {@code at}. */
    public static BlightTender debugSpawn(ServerLevel level, Hives.Hive h, Vec3 at, Tender.Kind kind) {
        BlightTender t = spawn(level, h, at, kind, HiveWorks.plan(h).order(), kind == Tender.Kind.SEER ? Direction.DOWN : Direction.UP,
                h.strain(level.getGameTime()));
        if (t != null && kind != Tender.Kind.SEER) t.fold(0);
        return t;
    }

    // --- every couple of seconds: handing out the work --------------------------------------------------------

    /** The Tenders of a Hive that are awake now. */
    static List<BlightTender> awake(ServerLevel level, Hives.Hive h) {
        double r = h.radius() + 48;
        return level.getEntitiesOfClass(BlightTender.class, new AABB(h.heart).inflate(r, 96, r), t -> t.hive == h.id && t.isAlive());
    }

    static void tick(ServerLevel level, Hives hs, Hives.Hive h, long now, int strain) {
        State st = state(h);
        List<BlightTender> awake = awake(level, h);
        int cap = Math.max(4, Math.round(Tender.awakeCap(strain) * (1 - 0.25f * BlightLoad.tier()))); // fewer on a strained server
        Set<Object> taken = new HashSet<>();
        for (BlightTender t : awake) {
            Object k = t.task.key();
            if (k != null) taken.add(k);
        }
        int[] wakes = {6};
        // Seers: its first watchers once its Apex stands; after that only the Foundry's Porters bring new ones.
        Hives.Hive hive = h;
        if (!h.seersPlaced && h.works.get(HivePlan.Kind.APEX) != null && h.works.get(HivePlan.Kind.APEX).stood()) {
            List<BlockPos> posts = HiveWorks.posts(level, h);
            for (int i = 0; i < Math.min(Tender.seers(strain), posts.size()); i++) seer(level, h, posts.get(i), strain);
            h.seersPlaced = true;
            hs.setDirty();
        }
        st.noticed.values().removeIf(t -> t < now);
        assemblies(level, hs, h, st, now, strain);
        bridges(level, h, st, now, strain);
        // Intruders it has noticed: Lancets on each.
        for (Map.Entry<UUID, Long> e : st.noticed.entrySet()) {
            if (!(level.getEntity(e.getKey()) instanceof Player p) || !p.isAlive() || p.isCreative() || p.isSpectator()
                    || p.distanceToSqr(Vec3.atCenterOf(h.heart)) > sq(h.radius() + 24)) continue;
            int want = Math.min(12, 4 + strain / 20), have = 0;
            for (BlightTender t : awake) if (t.task.type == Type.ATTACK && p.getUUID().equals(t.task.target)) have++;
            for (; have < want; have++) {
                BlightTender t = find(awake, Tender.Kind.LANCET, p.blockPosition(), 32);
                if (t == null && awake.size() < cap && wakes[0]-- > 0) {
                    t = wake(level, h, Tender.Kind.LANCET, p.blockPosition(), 24, strain);
                    if (t != null) awake.add(t);
                }
                if (t == null) break;
                t.task.set(Type.ATTACK, null);
                t.task.target = p.getUUID();
                t.setTarget(p);
            }
            construct(level, h, st, awake, p, now, strain);
        }
        // Breaches near someone: Sealers plug them; wide ones get a plug of folded Tenders.
        plugs(level, h, st, awake, now);
        for (Map.Entry<Long, Part> e : st.repairs.entrySet()) {
            BlockPos p = BlockPos.of(e.getKey());
            if (taken.contains(e.getKey()) || !level.isLoaded(p)) continue;
            boolean hole = level.getBlockState(p).isAir() && wall(e.getValue());
            boolean someone = level.getNearestPlayer(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 24, e2 -> !((Player) e2).isCreative() && !e2.isSpectator()) != null;
            Tender.Kind kind = hole && someone ? Tender.Kind.SEALER : Tender.Kind.MENDER;
            BlightTender t = hire(level, h, awake, kind, p, cap, wakes, strain);
            if (t == null) continue;
            t.task.set(kind == Tender.Kind.SEALER ? Type.SEAL : Type.REPAIR, p);
            t.task.part = e.getValue();
            taken.add(e.getKey());
        }
        // Things left lying in the territory: Porters take them.
        double r = h.radius();
        int fetches = 3;
        for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new AABB(h.heart).inflate(r, HiveGrowth.HEIGHT, r),
                i -> i.getAge() >= 60 && h.holds(i.getX(), i.getY(), i.getZ()))) {
            if (fetches <= 0) break;
            if (taken.contains(it.getUUID()) || level.getNearestPlayer(it, 4) != null) continue;
            BlightTender t = hire(level, h, awake, Tender.Kind.PORTER, it.blockPosition(), cap, wakes, strain);
            if (t == null) break;
            t.task.set(Type.FETCH, it.blockPosition());
            t.task.target = it.getUUID();
            taken.add(it.getUUID());
            fetches--;
        }
        // Now and then, a chest nobody is guarding (Jams's answer 46A; off since the tone-down, T9A).
        if (TAKES_FROM_PLAYERS && now >= st.chestAt) {
            st.chestAt = now + 1200;
            BlockPos chest = chest(level, h);
            if (chest != null && !taken.contains(chest.asLong())) {
                BlightTender t = hire(level, h, awake, Tender.Kind.PORTER, chest, cap, wakes, strain);
                if (t != null) t.task.set(Type.STEAL, chest);
            }
        }
        // What players built here, taken apart a block at a time and carried to the Index (rf219).
        if (TAKES_FROM_PLAYERS && now >= st.takeAt && !h.placed.isEmpty()) {
            st.takeAt = now + TAKE_EVERY;
            int tries = 0, sent = 0;
            var it = h.placed.iterator();
            List<Long> gone = new ArrayList<>();
            while (it.hasNext() && tries++ < 16 && sent < TAKE_AT_ONCE) {
                long l = it.nextLong();
                BlockPos p = BlockPos.of(l);
                if (!level.isLoaded(p)) continue;
                if (!takeable(level, p)) {
                    gone.add(l);
                    continue;
                }
                if (taken.contains(l) || level.getNearestPlayer(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 12, false) != null) continue;
                BlightTender t = hire(level, h, awake, Tender.Kind.PORTER, p, cap, wakes, strain);
                if (t == null) break;
                t.task.set(Type.TAKE, p);
                taken.add(l);
                sent++;
            }
            for (long l : gone) h.placed.remove(l);
            if (!gone.isEmpty()) hs.setDirty();
        }
        // Salvage crews: a Mender takes the dead apart, a Porter carries it off.
        st.salvage.removeIf(s -> now - s.at > 3600);
        for (Salvage s : st.salvage) {
            if (taken.contains(s)) continue;
            Tender.Kind kind = s.rendered ? Tender.Kind.PORTER : Tender.Kind.MENDER;
            BlightTender t = hire(level, h, awake, kind, s.pos, cap, wakes, strain);
            if (t == null) continue;
            t.task.set(s.rendered ? Type.SALVAGE : Type.RENDER, s.pos);
            t.task.salvage = s;
            taken.add(s);
        }
        // The Foundry prints new sleepers and Seers; Porters carry them to the walls.
        if (HiveWorks.ready(h, HivePlan.Kind.FOUNDRY) && now >= h.kitAt) {
            h.kitAt = now + HivePlan.FOUNDRY_EVERY / 2;
            hs.setDirty();
            kit(level, h, awake, strain);
        }
    }

    private static boolean wall(Part p) {
        return p == Part.PLATE || p == Part.GLYPH || p == Part.GRILLE || p == Part.PILLAR || p == Part.CHITIN || p == Part.MEMBRANE;
    }

    /** An idle Tender of a kind near {@code near}, or a sleeper woken as one (within the cap). */
    private static BlightTender hire(ServerLevel level, Hives.Hive h, List<BlightTender> awake, Tender.Kind kind, BlockPos near, int cap,
                                     int[] wakes, int strain) {
        BlightTender t = find(awake, kind, near, 48);
        if (t == null && awake.size() < cap && wakes[0] > 0) {
            t = wake(level, h, kind, near, 32, strain);
            if (t != null) {
                wakes[0]--;
                awake.add(t);
            }
        }
        return t;
    }

    private static BlightTender find(List<BlightTender> awake, Tender.Kind kind, BlockPos near, double reach) {
        BlightTender best = null;
        double bd = reach * reach;
        for (BlightTender t : awake) {
            if (t.kind() != kind || t.folding() < 0 || !(t.task.type == Type.NONE || t.task.type == Type.HOME)) continue;
            double d = t.blockPosition().distSqr(near);
            if (d < bd) {
                bd = d;
                best = t;
            }
        }
        return best;
    }

    private static BlockPos chest(ServerLevel level, Hives.Hive h) {
        int r = h.radius();
        List<BlockPos> found = new ArrayList<>();
        for (int cx = (h.heart.getX() - r) >> 4; cx <= (h.heart.getX() + r) >> 4; cx++) {
            for (int cz = (h.heart.getZ() - r) >> 4; cz <= (h.heart.getZ() + r) >> 4; cz++) {
                LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
                if (c == null) continue;
                for (BlockEntity be : c.getBlockEntities().values()) {
                    BlockPos p = be.getBlockPos();
                    if (!(be instanceof Container con) || con.isEmpty() || !h.holds(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)) continue;
                    if (level.getNearestPlayer(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 16, false) != null) continue;
                    found.add(p.immutable());
                }
            }
        }
        return found.isEmpty() ? null : found.get(level.getRandom().nextInt(found.size()));
    }

    /** The Foundry has a new sleeper or Seer for a Porter to carry out. */
    private static void kit(ServerLevel level, Hives.Hive h, List<BlightTender> awake, int strain) {
        long seers = awake.stream().filter(t -> t.kind() == Tender.Kind.SEER).count();
        BlockPos to = null;
        boolean seer = false;
        if (seers < Tender.seers(strain)) {
            for (BlockPos p : HiveWorks.posts(level, h)) {
                boolean watched = awake.stream().anyMatch(t -> t.kind() == Tender.Kind.SEER && t.blockPosition().closerThan(p, 3));
                if (!watched) {
                    to = p;
                    seer = true;
                    break;
                }
            }
        }
        if (to == null && h.sleepers.size() < h.sleeperTarget) to = HiveWorks.wall(level, h, level.getRandom());
        if (to == null) return;
        HiveWorks.Work f = h.works.get(HivePlan.Kind.FOUNDRY);
        HivePlan.Site s = HiveWorks.plan(h).site(HivePlan.Kind.FOUNDRY);
        int[] b = HivePlan.printBed();
        BlockPos bed = h.heart.offset(s.x() + b[0], f.y + b[1], s.z() + b[2]);
        BlightTender t = spawn(level, h, Vec3.atBottomCenterOf(bed), Tender.Kind.PORTER, HiveWorks.plan(h).order(), Direction.UP, strain);
        if (t == null) return;
        t.carry(new ItemStack(ModBlocks.BLIGHT_SLEEPER.get()));
        t.task.set(Type.KIT, to);
        t.task.seerKit = seer;
    }

    /** A Seer clinging under {@code post} (the open cell under an overhang). */
    static BlightTender seer(ServerLevel level, Hives.Hive h, BlockPos post, int strain) {
        BlightTender t = spawn(level, h, Vec3.atBottomCenterOf(post), Tender.Kind.SEER, HiveWorks.plan(h).order(), Direction.DOWN, strain);
        if (t != null) t.task.set(Type.WATCH, post);
        return t;
    }

    // --- noticing and the swarm ---------------------------------------------------------------------------------

    /** The Hive has noticed {@code p}: every sleeper near them opens at once, Lancets first. */
    public static void notice(ServerLevel level, Hives.Hive h, Player p) {
        if (p.isCreative() || p.isSpectator()) return;
        State st = state(h);
        long now = level.getGameTime();
        boolean fresh = !st.noticed.containsKey(p.getUUID());
        st.noticed.put(p.getUUID(), now + 1200);
        if (!fresh) return;
        // The moment it notices (rf217): everything stops for two beats, then turns on them.
        if (now - h.hushAt > com.jams.relicforge.core.blight.works.Notice.AGAIN) HiveMind.hush(level, h, p);
        int strain = h.strain(now);
        List<BlightTender> awake = awake(level, h);
        int room = Math.max(4, Math.round(Tender.awakeCap(strain) * (1 - 0.25f * BlightLoad.tier()))) - awake.size();
        List<BlockPos> near = new ArrayList<>();
        for (long l : h.sleepers) {
            BlockPos q = BlockPos.of(l);
            if (q.closerToCenterThan(p.position(), Tender.SWARM)) near.add(q);
        }
        near.sort(java.util.Comparator.comparingDouble(q -> q.distToCenterSqr(p.position())));
        int i = 0;
        for (BlockPos q : near) {
            if (room-- <= 0) break;
            if (!asleep(level.getBlockState(q))) continue;
            Tender.Kind kind = Tender.swarmKind(i++);
            BlightTender t = wakeAt(level, h, q, kind, strain);
            if (t != null && kind == Tender.Kind.LANCET) {
                t.task.set(Type.ATTACK, null);
                t.task.target = p.getUUID();
                t.setTarget(p);
            }
        }
        if (i > 0) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 2.5f, 0.6f);
            level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 2f, 0.7f);
        }
    }

    /** A Tender was hit by a player: the Hive notices them. */
    public static void struck(ServerLevel level, BlightTender t, Player p) {
        Hives.Hive h = Hives.of(level).byId(t.hive);
        if (h != null) notice(level, h, p);
    }

    /** Breaking the Works' blocks in a territory is loud: the Hive notices. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !HiveWorks.works(event.getState())) return;
        BlockPos p = event.getPos();
        Hives.Hive h = Hives.of(level).at(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        if (h != null && !h.works.isEmpty()) notice(level, h, event.getPlayer());
        if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "works");
        // A shelf of the Index broken open (rf216): some of what it took spills out. (The Index can stand past the
        // territory's edge, so its nearest Hive.)
        if (h == null) h = Hives.of(level).nearest(p);
        if (h != null && !h.hoard.isEmpty() && HiveWorks.shelf(h, p)) {
            for (int i = 0; i < SHELF_SPILL && !h.hoard.isEmpty(); i++) {
                ItemStack st = h.hoard.remove(level.getRandom().nextInt(h.hoard.size()));
                level.addFreshEntity(new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, st));
            }
            Hives.of(level).setDirty();
            level.playSound(null, p, SoundEvents.SCULK_CATALYST_BREAK, SoundSource.HOSTILE, 1, 0.7f);
        }
    }

    /** Stacks a broken Index shelf spills (rf216). */
    static final int SHELF_SPILL = 3;

    // --- salvage ------------------------------------------------------------------------------------------------

    /** A creature died in the territory, not the Hive's kill: its Menders and Porters come for what's left. */
    static void salvage(ServerLevel level, Hives.Hive h, Mob mob) {
        if (h.works.isEmpty()) return;
        State st = state(h);
        if (st.salvage.size() >= 16) return;
        st.salvage.add(new Salvage(mob.blockPosition().immutable(), EntityType.getKey(mob.getType()).toString(),
                Math.max(1, HiveGrowth.food(mob.getMaxHealth()) / 2), level.getGameTime()));
    }

    // --- one Tender, every tick ---------------------------------------------------------------------------------

    public static void think(ServerLevel level, BlightTender t) {
        if (t.crucible >= 0) {
            CrucibleWorks.think(level, t); // a Crucible's Mender or Lancet (rf263)
            return;
        }
        long now = level.getGameTime();
        Hives.Hive mine = Hives.of(level).byId(t.hive);
        if (mine != null && HiveMind.hushed(level, mine)) {
            // Its Hive's hush (rf217): it stops mid-step with everything else.
            t.getNavigation().stop();
            t.setDeltaMovement(0, Math.min(0, t.getDeltaMovement().y), 0);
            return;
        }
        if (t.folding() != 0) {
            t.getNavigation().stop();
            if (!t.foldDone()) return;
            if (t.folding() > 0) {
                t.fold(0);
                if (!t.clinging() && t.face() != Direction.UP) t.face(Direction.UP);
            } else {
                folded(level, t);
                return;
            }
        }
        Hives.Hive h = Hives.of(level).byId(t.hive);
        if (h == null) {
            // Its Hive is dead: it comes apart.
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(t.getX(), t.getY() + 0.2, t.getZ()), 0.3f, 2); // was SMOKE
            t.discard();
            return;
        }
        // It clicks on the beat while it moves; a whole corridor of them in unison.
        if (now % Tender.BEAT == 0 && t.getDeltaMovement().horizontalDistanceSqr() > 1e-4) {
            level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.HOSTILE, 0.35f, 1.6f);
        }
        Task task = t.task;
        if (task.type != Type.ATTACK && task.type != Type.ASSEMBLE) t.act(Math.max(0, t.act() - 0.1f));
        switch (task.type) {
            case NONE -> {
                if (t.kind() == Tender.Kind.SEER) {
                    task.set(Type.WATCH, t.blockPosition());
                } else if (++t.idle > 100) {
                    task.set(Type.HOME, null);
                }
            }
            case REPAIR -> repairing(level, h, t, task);
            case SEAL -> sealing(level, h, t, task);
            case ATTACK -> attacking(level, h, t, task);
            case FETCH -> fetching(level, h, t, task);
            case STEAL -> stealing(level, h, t, task);
            case TAKE -> taking(level, h, t, task);
            case RENDER -> rendering(level, h, t, task);
            case SALVAGE -> salvaging(level, h, t, task);
            case DELIVER -> delivering(level, h, t, task);
            case KIT -> placingKit(level, h, t, task);
            case HOME -> homing(level, h, t, task);
            case HAUL -> hauling(t, task);
            case WATCH -> watching(level, h, t, task);
            case ASSEMBLE -> {
                if (task.pos != null) go(t, task.pos, 1.3);
            }
        }
    }

    /** Back into the walls, now (rf224: a Hold floor whose Knot was cut). */
    static void sendHome(BlightTender t) {
        if (t.kind() == Tender.Kind.SEER || t.folding() < 0) return;
        t.task.set(Type.HOME, null);
        t.setTarget(null);
        t.getNavigation().stop();
    }

    /**
     * A Porter hauling along a Hold floor (rf224; the design section 8 "Hauling the Hold"): out of a wall by one room,
     * along the walkways to another with a block of comb, then home. So a floor looks busy before you meet its
     * creatures.
     */
    static void haul(ServerLevel level, Hives.Hive h, BlockPos from, BlockPos to) {
        BlightTender t = wake(level, h, Tender.Kind.PORTER, from, 14, h.strain(level.getGameTime()));
        if (t == null) return;
        t.carry(new ItemStack(ModBlocks.BLIGHT_COMB.get()));
        t.task.set(Type.HAUL, to);
    }

    private static void hauling(BlightTender t, Task task) {
        if (task.pos == null || reach(t, task.pos, 2.5, 0.9) || t.stuck > 160 || ++task.ticks > 2400) {
            t.carry(ItemStack.EMPTY);
            done(t);
        }
    }

    private static void done(BlightTender t) {
        t.task.set(Type.NONE, null);
        t.idle = 0;
        t.worked = 0;
        t.stuck = 0;
        t.getNavigation().stop();
    }

    /** Walks toward pos; true once within reach. Counts how long it's been stuck. */
    private static boolean reach(BlightTender t, BlockPos pos, double reach, double speed) {
        if (t.distanceToSqr(Vec3.atCenterOf(pos)) <= reach * reach) {
            t.getNavigation().stop();
            t.stuck = 0;
            return true;
        }
        go(t, pos, speed);
        return false;
    }

    private static void go(BlightTender t, BlockPos pos, double speed) {
        if (t.getNavigation().isDone() || t.tickCount % 20 == 0) {
            boolean ok = t.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, speed);
            if (!ok || t.getNavigation().isDone()) t.stuck++;
        }
    }

    private static void repairing(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        int a = h.aspect.ordinal();
        if (!level.isLoaded(task.pos) || HiveWorks.right(level, task.pos, task.part, a)) {
            fixed(h, task.pos);
            done(t);
            return;
        }
        if (!reach(t, task.pos, 2.6, 1.0)) {
            if (t.stuck > 80) askBridge(level, h, t, task.pos);
            if (t.stuck > 160) done(t);
            return;
        }
        t.getLookControl().setLookAt(Vec3.atCenterOf(task.pos));
        t.worked++;
        t.act(0.5f + 0.5f * (float) Math.sin(t.worked * 0.6));
        if (t.worked % 3 == 0) thread(level, t, task.pos, h.aspect.colour);
        BlockState s = level.getBlockState(task.pos);
        if (HiveWorks.guarded(level, task.pos, s) || com.jams.relicforge.realm.PlacedBlocks.get(level).spared(task.pos)) {
            done(t);
            return;
        }
        if (t.worked == 15 && task.part.scaffolded() && !s.is(ModBlocks.BLIGHT_TRUSS.get())) {
            HiveWorks.set(level, task.pos, task.part, a, true);
            level.playSound(null, task.pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.HOSTILE, 0.5f, 0.8f);
        } else if (t.worked >= 30) {
            HiveWorks.set(level, task.pos, task.part, a, false);
            level.playSound(null, task.pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.HOSTILE, 0.6f, 0.6f);
            fixed(h, task.pos);
            done(t);
        }
    }

    private static void sealing(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (!level.getBlockState(task.pos).isAir() || com.jams.relicforge.realm.PlacedBlocks.get(level).settled(task.pos)) {
            done(t);
            return;
        }
        if (!reach(t, task.pos, 2.8, 1.2)) {
            if (t.stuck > 120) done(t);
            return;
        }
        t.getLookControl().setLookAt(Vec3.atCenterOf(task.pos));
        t.act(1);
        if (++t.worked % 3 == 0) SceneFx.play(level, SceneVerb.DRIP, SceneLook.CHITIN, new Vec3(task.pos.getX() + 0.5, task.pos.getY() + 0.5, task.pos.getZ() + 0.5), 0.45f, 1); // was FALLING_HONEY
        if (t.worked >= 10) {
            level.setBlock(task.pos, ModBlocks.BLIGHT_RESIN.get().defaultBlockState(), 3);
            level.playSound(null, task.pos, SoundEvents.HONEY_BLOCK_PLACE, SoundSource.HOSTILE, 1, 0.6f);
            done(t);
        }
    }

    private static void attacking(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        Entity e = task.target == null ? null : level.getEntity(task.target);
        if (!(e instanceof Player p) || !p.isAlive() || p.isCreative() || p.isSpectator()
                || p.distanceToSqr(Vec3.atCenterOf(h.heart)) > sq(h.radius() + 32)) {
            t.setTarget(null);
            done(t);
            return;
        }
        t.getLookControl().setLookAt(p);
        if (task.ticks > 0) {
            // Darting away after a strike.
            task.ticks--;
            if (task.ticks % 10 == 9) {
                Vec3 away = t.position().subtract(p.position()).normalize().scale(4).add(t.position());
                t.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
            }
            t.act(Math.max(0, t.act() - 0.1f));
            return;
        }
        if (t.worked > 0) {
            // In the air on its dart: a strike if it reaches them.
            t.worked++;
            if (t.getBoundingBox().inflate(0.35).intersects(p.getBoundingBox())) {
                if (p.hurt(t.damageSources().mobAttack(t), Tender.strike(h.strain(level.getGameTime())))) {
                    p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0, false, false));
                    p.getPersistentData().putLong(MARKED, level.getGameTime() + 200);
                }
                level.playSound(null, t.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 0.6f, 1.6f);
                t.worked = 0;
                task.ticks = 20 + level.getRandom().nextInt(20);
            } else if (t.worked > 20) {
                t.worked = 0;
                task.ticks = 10;
            }
            return;
        }
        double d = t.distanceTo(p);
        if (d > 2.4) {
            if (t.getNavigation().isDone() || t.tickCount % 10 == 0) t.getNavigation().moveTo(p, 1.4);
            t.act(0);
            return;
        }
        if (t.onGround() || t.onClimbable()) {
            t.getNavigation().stop();
            Vec3 dir = p.position().add(0, p.getBbHeight() * 0.5, 0).subtract(t.position()).normalize();
            t.setDeltaMovement(dir.x * 0.6, 0.3 + Math.max(0, dir.y) * 0.3, dir.z * 0.6);
            t.act(1);
            t.worked = 1;
            level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.HOSTILE, 0.6f, 1.8f);
        }
    }

    /** In persistent data: until when a player struck by a Lancet is marked (turrets lead their shots, step 4). */
    public static final String MARKED = "relicforge_blight_marked";

    private static void fetching(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        Entity e = level.getEntity(task.target);
        if (!(e instanceof ItemEntity it) || !it.isAlive()) {
            done(t);
            return;
        }
        if (t.distanceToSqr(it) > 1.6) {
            if (t.getNavigation().isDone() || t.tickCount % 20 == 0) t.getNavigation().moveTo(it, 1.1);
            if (++t.stuck > 300) done(t);
            return;
        }
        t.carry(it.getItem());
        it.discard();
        level.playSound(null, t.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 0.5f, 0.6f);
        t.task.set(Type.DELIVER, h.heart);
    }

    private static void stealing(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (!reach(t, task.pos, 2.0, 1.0)) {
            if (t.stuck > 200) done(t);
            return;
        }
        if (level.getNearestPlayer(t, 16) != null || !(level.getBlockEntity(task.pos) instanceof Container con)) {
            done(t);
            return;
        }
        List<Integer> full = new ArrayList<>();
        for (int i = 0; i < con.getContainerSize(); i++) if (!con.getItem(i).isEmpty()) full.add(i);
        if (full.isEmpty()) {
            done(t);
            return;
        }
        ItemStack took = con.removeItemNoUpdate(full.get(level.getRandom().nextInt(full.size())));
        con.setChanged();
        t.carry(took);
        level.playSound(null, task.pos, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5f, 0.6f);
        t.task.set(Type.DELIVER, h.heart);
    }

    /**
     * Whether Porters steal from chests and take players' blocks apart (rf219, Jams's answer 46A). Off since the
     * tone-down (blight/blight-tone-down-design.md T9A): they carry only what's left lying and the Blight's own dead.
     */
    static final boolean TAKES_FROM_PLAYERS = false;

    /** How often a Hive sends Porters for player blocks, and how many at once (rf219). */
    static final int TAKE_EVERY = 160, TAKE_AT_ONCE = 2;

    /** Whether a logged player block is still there to take: not air or liquid, not its own, breakable, no full chest. */
    static boolean takeable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || !s.getFluidState().isEmpty() && s.getCollisionShape(level, p).isEmpty() || HiveWorks.works(s)) return false;
        if (s.getDestroySpeed(level, p) < 0) return false;
        return !(level.getBlockEntity(p) instanceof Container con) || con.isEmpty();
    }

    private static void taking(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (!reach(t, task.pos, 2.2, 1.0)) {
            if (t.stuck > 200) done(t);
            return;
        }
        if (level.getNearestPlayer(t, 8) != null || !takeable(level, task.pos)) {
            done(t);
            return;
        }
        // It works the block loose for a moment first, then lifts it out whole.
        t.worked++;
        t.act(0.5f + 0.5f * (float) Math.sin(t.worked * 0.9));
        if (t.worked % 5 == 0) level.destroyBlockProgress(t.getId(), task.pos, Math.min(9, t.worked / 3));
        if (t.worked < 30) return;
        level.destroyBlockProgress(t.getId(), task.pos, -1);
        BlockState s = level.getBlockState(task.pos);
        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(task.pos);
        if (be instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) Echoes.readSign(level, h, sign);
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(s, level, task.pos, be);
        ItemStack carry = drops.isEmpty() ? new ItemStack(s.getBlock().asItem()) : drops.get(0);
        for (int i = 1; i < drops.size(); i++) hoard(h, drops.get(i));
        level.levelEvent(2001, task.pos, net.minecraft.world.level.block.Block.getId(s));
        level.removeBlock(task.pos, false);
        h.placed.remove(task.pos.asLong());
        Hives.of(level).setDirty();
        if (carry.isEmpty()) {
            done(t);
            return;
        }
        t.carry(carry);
        t.task.set(Type.DELIVER, h.heart);
    }

    private static void rendering(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        Salvage s = task.salvage;
        if (s == null || !state(h).salvage.contains(s)) {
            done(t);
            return;
        }
        if (!reach(t, s.pos, 1.8, 1.0)) {
            if (t.stuck > 200) done(t);
            return;
        }
        t.worked++;
        t.act(0.5f + 0.5f * (float) Math.sin(t.worked * 0.8));
        if (t.worked % 4 == 0) {
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.CHITIN, new Vec3(s.pos.getX() + 0.5, s.pos.getY() + 0.2, s.pos.getZ() + 0.5), 0.3f, 1); // was CRIT
            level.playSound(null, s.pos, SoundEvents.SCULK_BLOCK_STEP, SoundSource.HOSTILE, 0.5f, 0.6f);
        }
        if (t.worked >= 40) {
            s.rendered = true;
            done(t);
        }
    }

    private static void salvaging(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        Salvage s = task.salvage;
        if (s == null || !state(h).salvage.contains(s)) {
            done(t);
            return;
        }
        if (!reach(t, s.pos, 1.6, 1.0)) {
            if (t.stuck > 200) done(t);
            return;
        }
        state(h).salvage.remove(s);
        t.carry(new ItemStack(Items.BONE_BLOCK));
        t.remains = s.type;
        t.remainsFood = s.food;
        t.task.set(Type.DELIVER, h.heart);
    }

    private static void delivering(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        double near = HivePlan.apexApron(HiveWorks.plan(h).order(), HiveWorks.plan(h).proportion()) + 1.5;
        BlockPos to = h.heart;
        // Things taken go to the Index while it stands (rf216), to its court; remains still go to the Heart.
        BlockPos court = t.remains.isEmpty() ? HiveWorks.indexCourt(h) : null;
        // Remains go to the Siphon (rf219), to be taken apart over its bore.
        BlockPos pit = t.remains.isEmpty() ? null : HiveWorks.renderSpot(h);
        if (court != null) {
            to = court;
            near = 4.5;
        } else if (pit != null) {
            to = pit;
            near = 6;
        }
        Vec3 c = Vec3.atBottomCenterOf(to);
        if (t.position().subtract(c).horizontalDistanceSqr() > near * near || Math.abs(t.getY() - c.y) > 10) {
            go(t, to, 1.0);
            if (t.stuck > 400) {
                drop(level, t);
                done(t);
            }
            return;
        }
        ItemStack s = t.carried();
        if (!t.remains.isEmpty()) {
            h.food += t.remainsFood;
            h.ate(t.remains);
            if (pit != null) HiveWorks.render(level, h, t.remains, new net.minecraft.nbt.CompoundTag());
            t.remains = "";
            t.remainsFood = 0;
        } else if (!s.isEmpty()) {
            Echoes.readBook(level, h, s);
            hoard(h, s);
        }
        t.carry(ItemStack.EMPTY);
        Hives.of(level).setDirty();
        level.playSound(null, t.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 0.6f, 1.2f);
        done(t);
    }

    static void hoard(Hives.Hive h, ItemStack s) {
        for (ItemStack o : h.hoard) {
            if (ItemStack.isSameItemSameTags(o, s) && o.getCount() < o.getMaxStackSize()) {
                int move = Math.min(s.getCount(), o.getMaxStackSize() - o.getCount());
                o.grow(move);
                s.shrink(move);
                if (s.isEmpty()) return;
            }
        }
        if (h.hoard.size() < 256) h.hoard.add(s.copy());
    }

    private static void placingKit(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (!reach(t, task.pos, 2.6, 1.0)) {
            if (t.stuck > 400) {
                t.carry(ItemStack.EMPTY);
                done(t);
            }
            return;
        }
        int strain = h.strain(level.getGameTime());
        if (task.seerKit) {
            if (level.getBlockState(task.pos).isAir()) seer(level, h, task.pos, strain);
        } else if (level.getBlockState(task.pos).is(ModBlocks.BLIGHT_PLATING.get())) {
            level.setBlock(task.pos, sleeperState(h, HiveWorks.plan(h).order()), 3);
            addSleeper(h, task.pos);
        }
        level.playSound(null, task.pos, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 0.8f, 0.7f);
        t.carry(ItemStack.EMPTY);
        Hives.of(level).setDirty();
        done(t);
    }

    static BlockState sleeperState(Hives.Hive h, int arms) {
        return ModBlocks.BLIGHT_SLEEPER.get().defaultBlockState().setValue(BlightBlocks.ASPECT, h.aspect.ordinal())
                .setValue(BlightSleeperBlock.ARMS, Math.max(3, Math.min(7, arms)));
    }

    /**
     * Done: back to the socket it came out of (rf222), along the vents if they're the way; failing that (its socket
     * broken, taken or out of reach) to the nearest empty socket, or the nearest Blight wall it can fold into.
     */
    private static void homing(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (!t.carried().isEmpty()) {
            task.set(Type.DELIVER, h.heart);
            return;
        }
        if (task.pos == null) {
            if (t.home != null && level.isLoaded(t.home) && socket(level.getBlockState(t.home)) && openFace(level, t.home) != null) {
                task.pos = t.home;
            } else {
                t.home = null;
                if (t.tickCount % 10 != 0) return;
                task.pos = wallNear(level, t, 8);
            }
            if (task.pos == null) {
                if (++task.ticks > 20) go(t, h.heart, 1.0); // none near: head for the Hive
                return;
            }
        }
        BlockPos wall = task.pos;
        if (!fits(level.getBlockState(wall))) {
            if (wall.equals(t.home)) t.home = null;
            task.pos = null;
            return;
        }
        Direction d = openFace(level, wall);
        if (d == null) {
            if (wall.equals(t.home)) t.home = null;
            task.pos = null;
            return;
        }
        BlockPos stand = wall.relative(d);
        if (!reach(t, stand, 1.1, 1.0)) {
            if (t.stuck > 120) {
                if (wall.equals(t.home)) t.home = null; // it can't get home: any wall will do
                task.pos = null;
                t.stuck = 0;
            }
            return;
        }
        Vec3 at = Vec3.atBottomCenterOf(stand);
        t.moveTo(at.x, d == Direction.DOWN ? stand.getY() + 1 - t.getBbHeight() : at.y, at.z, t.getYRot(), 0);
        t.face(d);
        t.fold(-1);
    }

    /** Its fold into the wall is done: its socket fills again (or the wall block becomes a sleeper), and it is gone. */
    private static void folded(ServerLevel level, BlightTender t) {
        Hives.Hive h = Hives.of(level).byId(t.hive);
        BlockPos wall = t.blockPosition().relative(t.face().getOpposite());
        BlockState was = level.getBlockState(wall);
        if (h != null && fits(was)) {
            level.setBlock(wall, socket(was) ? was.setValue(BlightSleeperBlock.EMPTY, false) : sleeperState(h, t.arms()), 3);
            addSleeper(h, wall);
            Hives.of(level).setDirty();
        }
        drop(level, t);
        level.playSound(null, wall, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 0.6f, 1.3f);
        t.discard();
    }

    /** Where a Tender can fold in: an empty socket, or a Blight wall. */
    static boolean fits(BlockState s) {
        return socket(s) || foldable(s);
    }

    /** A Blight wall a Tender can fold into: plating, glyph plates, chitin. */
    static boolean foldable(BlockState s) {
        return s.is(ModBlocks.BLIGHT_PLATING.get()) || s.is(ModBlocks.BLIGHT_GLYPH.get()) || s.is(ModBlocks.BLIGHT_CHITIN.get());
    }

    private static Direction openFace(ServerLevel level, BlockPos wall) {
        for (Direction d : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos a = wall.relative(d);
            if (level.getBlockState(a).getCollisionShape(level, a).isEmpty() && level.getFluidState(a).isEmpty()) return d;
        }
        return null;
    }

    private static BlockPos wallNear(ServerLevel level, BlightTender t, int r) {
        BlockPos o = t.blockPosition(), best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-r, -3, -r), o.offset(r, 3, r))) {
            BlockState s = level.getBlockState(p);
            if (!fits(s) || openFace(level, p) == null) continue;
            double d = p.distSqr(o) - (socket(s) ? 1000 : 0); // an empty socket before bare wall
            if (d < bd) {
                bd = d;
                best = p.immutable();
            }
        }
        return best;
    }

    private static void watching(ServerLevel level, Hives.Hive h, BlightTender t, Task task) {
        if (t.tickCount % 5 != 0) return;
        Player seen = null;
        for (Player p : level.players()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
            double range = p.isShiftKeyDown() ? Tender.SEE / 2.0 : Tender.SEE;
            if (p.isInvisible()) range /= 4;
            if (p.distanceToSqr(t) > range * range || !t.hasLineOfSight(p)) continue;
            seen = p;
            break;
        }
        if (seen == null) {
            task.ticks = Math.max(0, task.ticks - 5);
            t.setYHeadRot(t.getYHeadRot() + 6); // it turns, looking
            t.act(0);
            return;
        }
        t.getLookControl().setLookAt(seen);
        task.ticks += 5;
        t.act(Math.min(1, task.ticks / (float) Tender.NOTICE));
        if (task.ticks >= Tender.NOTICE) {
            task.ticks = 0;
            Long known = state(h).noticed.get(seen.getUUID());
            if (known != null) {
                state(h).noticed.put(seen.getUUID(), Math.max(known, level.getGameTime() + 1200)); // still watched
                return;
            }
            level.playSound(null, t.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.2f, 1.4f);
            notice(level, h, seen);
        }
    }

    /** What it carries falls when it dies or gives up. */
    private static void drop(ServerLevel level, BlightTender t) {
        ItemStack s = t.carried();
        if (!s.isEmpty() && t.remains.isEmpty() && !s.is(ModBlocks.BLIGHT_SLEEPER.get().asItem())) {
            level.addFreshEntity(new ItemEntity(level, t.getX(), t.getY() + 0.3, t.getZ(), s.copy()));
        }
        t.carry(ItemStack.EMPTY);
    }

    public static void died(ServerLevel level, BlightTender t) {
        drop(level, t);
        if (t.crucible >= 0) {
            CrucibleWorks.tenderDied(level, t);
            return;
        }
        // Its socket seals over (rf222): the panel closes to plain plating.
        Hives.Hive h = Hives.of(level).byId(t.hive);
        if (h != null && t.home != null && level.isLoaded(t.home) && socket(level.getBlockState(t.home))) {
            level.setBlock(t.home, HiveWorks.block(Part.PLATE, h.aspect.ordinal()), 3);
            level.playSound(null, t.home, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 0.4f, 0.7f);
        }
    }

    /** A construct broken: it comes apart into Tenders again, half of what went into it, Lancets on whoever broke it. */
    public static void shatter(ServerLevel level, BlightConstruct c, LivingEntity by) {
        Hives.Hive h = Hives.of(level).byId(c.hive);
        if (h == null) return;
        int strain = h.strain(level.getGameTime());
        for (int i = 0; i < Math.max(1, c.parts() / 2); i++) {
            Vec3 at = c.position().add((level.getRandom().nextDouble() - 0.5) * 1.6, c.getBbHeight() * level.getRandom().nextDouble() * 0.6,
                    (level.getRandom().nextDouble() - 0.5) * 1.6);
            BlightTender t = spawn(level, h, at, Tender.Kind.LANCET, c.arms(), Direction.UP, strain);
            if (t == null) continue;
            t.fold(0);
            if (by instanceof Player p && t.hostileTo(p)) {
                t.task.set(Type.ATTACK, p.blockPosition());
                t.task.target = p.getUUID();
            }
        }
    }

    // --- Assembly (Jams's answer 47A) -------------------------------------------------------------------------

    /** Six or more Lancets on one intruder fold into a Warden-sized construct. */
    private static void construct(ServerLevel level, Hives.Hive h, State st, List<BlightTender> awake, Player p, long now, int strain) {
        if (strain < 20 || st.assemblies.stream().anyMatch(a -> a.kind == Fold.CONSTRUCT)) return;
        if (!level.getEntitiesOfClass(BlightConstruct.class, p.getBoundingBox().inflate(48), c -> c.hive == h.id).isEmpty()) return;
        List<BlightTender> on = new ArrayList<>();
        for (BlightTender t : awake) {
            if (t.task.type == Type.ATTACK && p.getUUID().equals(t.task.target) && t.distanceToSqr(p) < 144) on.add(t);
        }
        if (on.size() < Tender.ASSEMBLY) return;
        Vec3 c = Vec3.ZERO;
        for (BlightTender t : on) c = c.add(t.position());
        c = c.scale(1.0 / on.size());
        Assembly a = new Assembly(Fold.CONSTRUCT, c, now);
        a.foe = p.getUUID();
        for (BlightTender t : on.subList(0, Math.min(12, on.size()))) {
            t.task.set(Type.ASSEMBLE, BlockPos.containing(c));
            a.members.add(t.getUUID());
        }
        st.assemblies.add(a);
    }

    /** A wide breach with someone near: six Tenders fold into a plug over it. */
    private static void plugs(ServerLevel level, Hives.Hive h, State st, List<BlightTender> awake, long now) {
        if (st.assemblies.stream().anyMatch(a -> a.kind == Fold.PLUG)) return;
        for (long l : st.repairs.keySet()) {
            BlockPos p = BlockPos.of(l);
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) continue;
            List<BlockPos> cluster = new ArrayList<>();
            for (long m : st.repairs.keySet()) {
                BlockPos q = BlockPos.of(m);
                if (q.distManhattan(p) <= 3 && level.getBlockState(q).isAir() && wall(st.repairs.get(m))) cluster.add(q);
            }
            if (cluster.size() < 6) continue;
            if (level.getNearestPlayer(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 24, false) == null) continue;
            List<BlightTender> free = new ArrayList<>();
            for (BlightTender t : awake) {
                if (t.kind() != Tender.Kind.SEER && t.kind() != Tender.Kind.LANCET && t.folding() >= 0
                        && (t.task.type == Type.NONE || t.task.type == Type.HOME || t.task.type == Type.SEAL || t.task.type == Type.REPAIR)
                        && t.blockPosition().closerThan(p, 32)) free.add(t);
            }
            if (free.size() < Tender.ASSEMBLY) return;
            Assembly a = new Assembly(Fold.PLUG, Vec3.atCenterOf(p), now);
            a.cells.addAll(cluster);
            free.sort(java.util.Comparator.comparingDouble(t -> t.distanceToSqr(Vec3.atCenterOf(p))));
            for (BlightTender t : free.subList(0, Tender.ASSEMBLY)) {
                t.task.set(Type.ASSEMBLE, p);
                a.members.add(t.getUUID());
            }
            st.assemblies.add(a);
            return;
        }
    }

    /** A Tender's way to its work is cut by a gap: the Hive may bridge it. */
    private static void askBridge(ServerLevel level, Hives.Hive h, BlightTender t, BlockPos to) {
        State st = state(h);
        BlockPos from = t.blockPosition();
        if (Math.abs(to.getY() - from.getY()) > 2 || from.distSqr(to) > 14 * 14 || from.distSqr(to) < 9) return;
        if (st.assemblies.stream().anyMatch(a -> a.kind == Fold.BRIDGE) || !st.bridgeAsks.add(to.asLong())) return;
        List<BlightTender> free = new ArrayList<>();
        for (BlightTender o : awake(level, h)) {
            if (o != t && o.kind() != Tender.Kind.SEER && o.kind() != Tender.Kind.LANCET && o.folding() >= 0
                    && (o.task.type == Type.NONE || o.task.type == Type.HOME) && o.blockPosition().closerThan(from, 24)) free.add(o);
        }
        if (free.size() < Tender.ASSEMBLY) return;
        Assembly a = new Assembly(Fold.BRIDGE, Vec3.atBottomCenterOf(from), level.getGameTime());
        a.cells.add(to.immutable());
        for (BlightTender o : free.subList(0, Tender.ASSEMBLY)) {
            o.task.set(Type.ASSEMBLE, from);
            a.members.add(o.getUUID());
        }
        st.assemblies.add(a);
    }

    private static void assemblies(ServerLevel level, Hives hs, Hives.Hive h, State st, long now, int strain) {
        for (Iterator<Assembly> it = st.assemblies.iterator(); it.hasNext(); ) {
            Assembly a = it.next();
            List<BlightTender> there = new ArrayList<>(), coming = new ArrayList<>();
            for (UUID u : a.members) {
                if (level.getEntity(u) instanceof BlightTender t && t.isAlive() && t.task.type == Type.ASSEMBLE) {
                    (t.position().closerThan(a.at, 2.2) ? there : coming).add(t);
                }
            }
            boolean timeUp = now - a.start > 160;
            if (there.size() + coming.size() < Tender.ASSEMBLY) {
                for (BlightTender t : there) done(t);
                for (BlightTender t : coming) done(t);
                it.remove();
                continue;
            }
            if (there.size() < Tender.ASSEMBLY && !timeUp) {
                for (BlightTender t : there) t.act(1);
                continue;
            }
            List<BlightTender> parts = there.size() >= Tender.ASSEMBLY ? there : new ArrayList<>(there) {{ addAll(coming); }};
            for (BlightTender t : parts) {
                SceneFx.tint(level, h.aspect.colour, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(t.getX(), t.getY() + 0.2, t.getZ()), 0.2f, 1); // was dust(h.aspect.colour)
                t.discard();
            }
            for (BlightTender t : coming) if (!parts.contains(t)) done(t);
            level.playSound(null, BlockPos.containing(a.at), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 2f, 0.5f);
            int arms = HiveWorks.plan(h).order();
            switch (a.kind) {
                case CONSTRUCT -> {
                    BlightConstruct c = ModEntities.BLIGHT_CONSTRUCT.get().create(level);
                    if (c != null) {
                        c.moveTo(a.at.x, a.at.y, a.at.z, level.getRandom().nextFloat() * 360, 0);
                        c.setup(parts.size(), arms, h.aspect.colour, h.id, strain);
                        Blight.sovereign(c, strain, h.aspect, h.id);
                        if (a.foe != null && level.getEntity(a.foe) instanceof Player p) c.setTarget(p);
                        level.addFreshEntity(c);
                        level.playSound(null, c.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 1.4f);
                    }
                }
                case PLUG -> {
                    for (BlockPos p : a.cells) {
                        if (level.getBlockState(p).isAir()) level.setBlock(p, ModBlocks.BLIGHT_RESIN.get().defaultBlockState(), 3);
                    }
                    level.playSound(null, BlockPos.containing(a.at), SoundEvents.HONEY_BLOCK_PLACE, SoundSource.HOSTILE, 2f, 0.5f);
                }
                case BRIDGE -> {
                    BlockPos from = BlockPos.containing(a.at), to = a.cells.get(0);
                    List<BlockPos> blocks = new ArrayList<>();
                    Vec3 d = Vec3.atBottomCenterOf(to).subtract(Vec3.atBottomCenterOf(from));
                    int steps = (int) Math.ceil(d.horizontalDistance() * 2);
                    BlockState g = ModBlocks.BLIGHT_GANTRY.get().defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF,
                                    net.minecraft.world.level.block.state.properties.Half.TOP);
                    for (int i = 0; i <= steps; i++) {
                        Vec3 q = Vec3.atBottomCenterOf(from).add(d.scale(i / (double) Math.max(1, steps)));
                        BlockPos b = BlockPos.containing(q.x, from.getY() - 1, q.z);
                        if (level.getBlockState(b).isAir() && !blocks.contains(b)) {
                            level.setBlock(b, g, 3);
                            blocks.add(b.immutable());
                        }
                    }
                    st.bridges.add(new Bridge(blocks, parts.size(), now + 1200));
                }
            }
            it.remove();
        }
    }

    /** A bridge's time is up: it comes apart into Tenders again. */
    private static void bridges(ServerLevel level, Hives.Hive h, State st, long now, int strain) {
        for (Iterator<Bridge> it = st.bridges.iterator(); it.hasNext(); ) {
            Bridge b = it.next();
            if (now < b.until()) continue;
            it.remove();
            for (BlockPos p : b.blocks()) if (level.getBlockState(p).is(ModBlocks.BLIGHT_GANTRY.get())) level.removeBlock(p, false);
            if (b.blocks().isEmpty()) continue;
            BlockPos at = b.blocks().get(0).above();
            for (int i = 0; i < b.tenders(); i++) {
                BlightTender t = spawn(level, h, Vec3.atBottomCenterOf(at), Tender.Kind.MENDER, HiveWorks.plan(h).order(), Direction.UP, strain);
                if (t != null) t.task.set(Type.HOME, null);
            }
        }
        if (st.bridgeAsks.size() > 64) st.bridgeAsks.clear();
    }

    // --- the Hive dies -----------------------------------------------------------------------------------------

    /** Its Tenders fall apart, its sleepers recede with its walls, its hoard spills at the Heart. */
    static void collapse(ServerLevel level, Hives hs, Hives.Hive h) {
        for (BlightTender t : awake(level, h)) {
            drop(level, t);
            t.discard();
        }
        double r = h.radius() + 48;
        for (BlightConstruct c : level.getEntitiesOfClass(BlightConstruct.class, new AABB(h.heart).inflate(r, 96, r), c -> c.hive == h.id)) c.discard();
        for (long l : h.sleepers) hs.recede(BlockPos.of(l));
        h.sleepers.clear();
        State st = STATES.remove(h.id);
        if (st != null) {
            for (Bridge b : st.bridges) for (BlockPos p : b.blocks()) hs.recede(p);
        }
        Vec3 c = Vec3.atCenterOf(h.heart);
        for (ItemStack s : h.hoard) level.addFreshEntity(new ItemEntity(level, c.x, c.y, c.z, s.copy()));
        h.hoard.clear();
    }

    /** Debug: what the Hive's Tenders are up to. */
    public static String report(ServerLevel level, Hives.Hive h) {
        State st = state(h);
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        for (BlightTender t : awake(level, h)) kinds.merge(t.kind().name().toLowerCase(java.util.Locale.ROOT) + "/" + t.task.type.name().toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
        return h.sleepers.size() + " sleeping, awake " + kinds + ", " + st.repairs.size() + " to mend, " + st.noticed.size() + " noticed, "
                + h.hoard.size() + " stacks hoarded";
    }

    // --- helpers -------------------------------------------------------------------------------------------------

    private static double sq(double d) {
        return d * d;
    }

    static DustParticleOptions dust(int c) {
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 0.8f);
    }

    /** A Mender's thread of light from its needle to the block it draws back in. */
    private static void thread(ServerLevel level, BlightTender t, BlockPos to, int colour) {
        Vec3 a = t.position().add(t.getLookAngle().scale(0.3)).add(0, 0.15, 0), b = Vec3.atCenterOf(to);
        SceneFx.tint(level, colour, SceneVerb.TRAIL, SceneLook.CHITIN, a, b, 0.3f, 1); // was a line of dust
    }

    /** For tests and the debug command: a woken Tender's NBT (unused but kept for symmetry with other systems). */
    static CompoundTag describe(BlightTender t) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Kind", t.kind().name());
        tag.putString("Task", t.task.type.name());
        return tag;
    }
}
