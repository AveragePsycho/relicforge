package com.jams.relicforge.secret;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.HouseMains;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.secret.lab.LineValveBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The House's Mana mains running (Jams 2026-11-04, "a working lab" step 1; laid by core.secret.HouseMains). Once a
 * second while anyone is on the floor (frozen otherwise), the boiler halls make Mana, the specimen column keeps it and
 * the branches carry it to the wings whose mains valves are open. The column's water stands as high as the floor's
 * Mana; each run of conduit glows blue while it carries any and goes dark when it doesn't; a valve is lit while its
 * branch runs. Turning a valve shuts that wing's branch for the rest of the shift, and the House notices.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FloorMains {
    private FloorMains() {}

    static final class State extends SavedData {
        int epoch = -1;
        final HouseMains.Grid grid = new HouseMains.Grid(HouseMains.COLUMN_START);
        /** Step 2: the four boilers; the shift their hoppers were last stocked for (-1 none). */
        final HouseMains.Boiler[] boilers = {new HouseMains.Boiler(), new HouseMains.Boiler(), new HouseMains.Boiler(), new HouseMains.Boiler()};
        final int[] stocked = {-1, -1, -1, -1};
        /** Step 5: the faces of players' grooves found drawing on the mains this shift (the shift takes them away). */
        final java.util.Set<FaceKey> taps = new java.util.LinkedHashSet<>();

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Epoch", epoch);
            tag.putDouble("Column", grid.column);
            long[] b = new long[8];
            byte[] shut = new byte[8];
            for (int s = 0; s < 8; s++) {
                b[s] = Double.doubleToLongBits(grid.branch[s]);
                shut[s] = (byte) (grid.shut[s] ? 1 : 0);
            }
            tag.putLongArray("Branches", b);
            tag.putByteArray("Shut", shut);
            for (int i = 0; i < 4; i++) {
                CompoundTag b2 = new CompoundTag();
                b2.putDouble("Charge", boilers[i].charge);
                b2.putDouble("Heat", boilers[i].heat);
                b2.putBoolean("Cracked", boilers[i].cracked);
                b2.putInt("Stocked", stocked[i]);
                tag.put("Boiler" + i, b2);
            }
            long[] tp = new long[taps.size() * 2];
            int k = 0;
            for (FaceKey f : taps) { tp[k++] = f.pos().asLong(); tp[k++] = f.face(); }
            tag.putLongArray("Taps", tp);
            return tag;
        }

        static State load(CompoundTag tag) {
            State s = new State();
            s.epoch = tag.getInt("Epoch");
            if (tag.contains("Column")) s.grid.column = tag.getDouble("Column");
            long[] b = tag.getLongArray("Branches");
            byte[] shut = tag.getByteArray("Shut");
            for (int i = 0; i < 8; i++) {
                if (i < b.length) s.grid.branch[i] = Double.longBitsToDouble(b[i]);
                if (i < shut.length) s.grid.shut[i] = shut[i] != 0;
            }
            for (int i = 0; i < 4; i++) {
                CompoundTag b2 = tag.getCompound("Boiler" + i);
                s.boilers[i].charge = b2.getDouble("Charge");
                s.boilers[i].heat = b2.getDouble("Heat");
                s.boilers[i].cracked = b2.getBoolean("Cracked");
                s.stocked[i] = b2.contains("Stocked") ? b2.getInt("Stocked") : -1;
            }
            long[] tp = tag.getLongArray("Taps");
            for (int k = 0; k + 1 < tp.length; k += 2) s.taps.add(new FaceKey(BlockPos.of(tp[k]), (int) tp[k + 1]));
            return s;
        }
    }

    static State of(ServerLevel level) {
        State s = level.getDataStorage().computeIfAbsent(State::load, State::new, "relicforge_house_mains");
        int epoch = Security.of(level).epoch;
        if (s.epoch != epoch) {
            // The building's shift: every valve is turned back on with the new wings.
            s.epoch = epoch;
            java.util.Arrays.fill(s.grid.shut, false);
            java.util.Arrays.fill(CUT_BY, null);
            // ... and a cracked boiler is mended, cooled, and waits to be stocked.
            for (HouseMains.Boiler b : s.boilers) {
                b.cracked = false;
                b.heat = 0;
            }
            // ... and every tap players cut into the mains is gone with the old wall (step 5).
            untap(level, s);
            s.setDirty();
            forget();
        }
        return s;
    }

    // --- taps ("a working lab" step 5; M2 A) -----------------------------------------------------------------

    /** A face: a block and a side (Direction's 3D value). */
    public record FaceKey(BlockPos pos, int face) {}

    /**
     * A run of a player's grooves into the House's mains: the run of the mains it draws on ({@code segment}), what it may
     * draw this Runeworks cycle, where it is, and the player's faces that touch the House's.
     */
    public record Tap(int segment, double offer, BlockPos at, List<FaceKey> touching) {}

    /** What one tap may draw a second. */
    public static final double TAP_RATE = 12;
    /** A tap rouses Security this often at most (ticks). */
    static final int TAP_ROUSE = 1200;

    private static Map<FaceKey, Integer> conduits;
    private static ResearchPlan conduitPlan;

    /** Every House conduit face on the floor (world positions), and the run of the mains it's on. */
    private static Map<FaceKey, Integer> conduits() {
        if (conduitPlan != ResearchPlan.PLAN || conduits == null) {
            Map<FaceKey, Integer> m = new HashMap<>();
            for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings)
                if (c.role() == com.jams.relicforge.core.secret.HouseArrays.Role.CONDUIT)
                    m.put(new FaceKey(ResearchFloor.ORIGIN.offset(c.x(), c.y(), c.z()), c.face()), c.cell());
            conduits = m;
            conduitPlan = ResearchPlan.PLAN;
        }
        return conduits;
    }

    /**
     * Whether conduit network {@code net} (Runeworks faces) joins a lit run of the House's mains to a player's own
     * grooves; if so, what it may draw this cycle. Null otherwise (or on any other level).
     */
    public static Tap tap(ServerLevel level, java.util.Set<com.jams.relicforge.core.rune.works.Cell.Face> net, com.jams.relicforge.rune.InscriptionData data) {
        if (!ResearchFloor.is(level) || ResearchPlan.PLAN.layout == null) return null;
        Map<FaceKey, Integer> house = conduits();
        int seg = -1;
        List<FaceKey> mine = new ArrayList<>();
        for (var f : net) {
            BlockPos pos = com.jams.relicforge.rune.WorksTerrain.pos(f.cell());
            Direction d = com.jams.relicforge.rune.WorksTerrain.dir(f.side());
            var ins = data.get(pos, d);
            if (ins == null) continue;
            if (ins.house()) {
                Integer sg = house.get(new FaceKey(pos, d.get3DDataValue()));
                if (sg != null && (seg < 0 || lit(sg) && !lit(seg))) seg = sg;
            } else mine.add(new FaceKey(pos, d.get3DDataValue()));
        }
        if (seg < 0 || mine.isEmpty() || !lit(seg)) return null;
        // The player's faces up against the House's (within a block of one).
        List<FaceKey> touching = new ArrayList<>();
        for (FaceKey f : mine) {
            boolean near = false;
            for (int dx = -1; dx <= 1 && !near; dx++) for (int dy = -1; dy <= 1 && !near; dy++) for (int dz = -1; dz <= 1 && !near; dz++)
                for (int k = 0; k < 6 && !near; k++) near = house.containsKey(new FaceKey(f.pos().offset(dx, dy, dz), k));
            if (near) touching.add(f);
        }
        if (touching.isEmpty()) return null;
        State s = of(level);
        double have = seg < 8 ? s.grid.branch[seg] : s.grid.column;
        double offer = Math.min(TAP_RATE * com.jams.relicforge.core.rune.works.WorksRules.CYCLE_TICKS / 20.0, have);
        return offer <= 1e-6 ? null : new Tap(seg, offer, touching.get(0).pos(), touching);
    }

    /** Where each tap last roused Security (this server's memory). */
    private static final Map<BlockPos, Long> ROUSED = new HashMap<>();

    /** Tap {@code t} drew {@code taken} off the mains: the House is short that much, and notices. */
    public static void siphon(ServerLevel level, Tap t, double taken) {
        State s = of(level);
        if (t.segment() < 8) s.grid.branch[t.segment()] = Math.max(0, s.grid.branch[t.segment()] - taken);
        else s.grid.column = Math.max(0, s.grid.column - taken);
        s.taps.addAll(t.touching());
        s.setDirty();
        long now = level.getGameTime();
        Long last = ROUSED.get(t.at());
        if (level.random.nextInt(4) == 0) level.playSound(null, t.at(), BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 0.4f, 1.4f);
        if (last != null && now - last < TAP_ROUSE) return;
        ROUSED.put(t.at(), now);
        Player near = level.getNearestPlayer(t.at().getX() + 0.5, t.at().getY() + 0.5, t.at().getZ() + 0.5, 24, false);
        if (near != null) Security.rouse(level, t.at(), near);
        for (net.minecraft.server.level.ServerPlayer p : level.players())
            if (!p.isSpectator() && p.blockPosition().closerThan(t.at(), 24)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "incidents/house_tap");
    }

    /** The building's shift: every player groove found drawing on the mains is gone. */
    private static void untap(ServerLevel level, State s) {
        if (s.taps.isEmpty()) return;
        var data = com.jams.relicforge.rune.InscriptionData.get(level);
        for (FaceKey f : s.taps) {
            Direction d = Direction.from3DDataValue(f.face());
            var ins = data.get(f.pos(), d);
            if (ins == null || ins.house()) continue;
            data.remove(f.pos(), d);
            if (level.isLoaded(f.pos())) com.jams.relicforge.rune.InscriptionService.sync(level, f.pos(), d);
        }
        s.taps.clear();
        ROUSED.clear();
    }

    // --- what's shown (this server's memory: worked out afresh after a restart) -----------------------

    /** Whether each segment (0-7 a branch, 8 the trunk) was last shown lit; -1 unknown. */
    private static final int[] SHOWN = new int[HouseMains.SEGMENTS];
    private static int shownLevel = Integer.MIN_VALUE;
    private static final boolean[] LIT = new boolean[HouseMains.SEGMENTS];
    /** Each boiler's heat and crack, as last settled (for HouseRunes' look on its keystone).
     *  Declared before the static block below: forget() fills it, and Java runs field initializers in order. */
    private static final int[] BOILER_LOOK = new int[4];

    static {
        forget();
    }

    /** The plan changed or the shift came round: show everything afresh. */
    static void forget() {
        java.util.Arrays.fill(SHOWN, -1);
        java.util.Arrays.fill(LIT, true);
        shownLevel = Integer.MIN_VALUE;
        java.util.Arrays.fill(BOILER_LOOK, -1);
    }

    /** Whether a run of the mains carries Mana (as last settled): for HouseRunes' look. */
    static boolean lit(int segment) {
        return segment >= 0 && segment < LIT.length ? LIT[segment] : true;
    }

    /** Whether socket {@code s}'s wing has Mana (true on any other floor, or before the mains have settled). */
    public static boolean powered(ServerLevel level, int socket) {
        if (!ResearchFloor.is(level) || socket < 0 || socket >= 8) return true;
        return of(level).grid.powered(socket);
    }

    /** Whether the Core itself has Mana: the column isn't dry (true on any other floor). */
    public static boolean coreLive(ServerLevel level) {
        return !ResearchFloor.is(level) || of(level).grid.column > 1;
    }

    /** Who last turned each wing's mains valve this shift (this server's memory; "" if nobody, or the boilers ran dry). */
    private static final String[] CUT_BY = new String[8];

    static String cutBy(int socket) {
        return socket >= 0 && socket < 8 && CUT_BY[socket] != null ? CUT_BY[socket] : "";
    }

    /** The socket whose tile holds floor position (x, z), or -1 (the Core, a street). */
    public static int socketAt(int x, int z) {
        FloorLayout l = ResearchPlan.PLAN.layout;
        if (l == null) return -1;
        int span = FloorLayout.TILE + FloorLayout.STREET;
        int col = Math.floorDiv(x, span), row = Math.floorDiv(z, span);
        if (Math.floorMod(x, span) >= FloorLayout.TILE || Math.floorMod(z, span) >= FloorLayout.TILE) return -1;
        for (FloorLayout.Socket s : l.sockets) if (s.col() == col && s.row() == row) return s.index();
        return -1;
    }

    // --- once a second ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        if (ResearchPlan.PLAN.layout == null || level.getGameTime() % 20 != 7 || level.players().isEmpty()) return;
        State s = of(level);
        double[] load = new double[8];
        java.util.Arrays.fill(load, HouseMains.BASE_LOAD);
        for (ResearchPlan.Line l : ResearchPlan.PLAN.lines) {
            int[] b = l.box();
            int sock = socketAt((b[0] + b[3]) / 2, (b[2] + b[5]) / 2);
            if (sock >= 0) load[sock] += HouseMains.LINE_LOAD;
        }
        for (ResearchPlan.Works w : ResearchPlan.PLAN.works) {
            int sock = FloorWorks.socket(w);
            if (sock >= 0) load[sock] += HouseMains.worksLoad(w.kind());
        }
        double making = 0;
        for (int b = 0; b < ResearchPlan.PLAN.boilers.size() && b < 4; b++) {
            MADE[b] = boil(level, s, b);
            making += MADE[b];
        }
        lastMaking = making;
        HouseMains.second(s.grid, making, load);
        s.setDirty();
        show(level, s, making);
    }

    // --- the boilers (step 2) ------------------------------------------------------------------------------

    /** What each boiler made last second, and all of them together. */
    private static final double[] MADE = new double[4];
    private static double lastMaking;

    private static BlockPos at(int[] b, int dx, int dy, int dz) {
        return ResearchFloor.ORIGIN.offset(b[0] + dx, b[1] + dy, b[2] + dz);
    }

    private static net.minecraft.world.level.block.entity.HopperBlockEntity hopper(ServerLevel level, BlockPos p) {
        return level.isLoaded(p) && level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity h ? h : null;
    }

    /**
     * One second of boiler {@code b}: stocked afresh each shift, takes the next burnable thing from its hoppers (a cake,
     * or whatever a Kiln burns: ichor, shards, relics), heats when they're overfull and cracks when it's too hot.
     */
    private static double boil(ServerLevel level, State s, int b) {
        int[] o = ResearchPlan.PLAN.boilers.get(b);
        HouseMains.Boiler boiler = s.boilers[b];
        var hoppers = new java.util.ArrayList<net.minecraft.world.level.block.entity.HopperBlockEntity>(2);
        for (int dz : new int[] {-2, 2}) {
            var h = hopper(level, at(o, 0, 0, dz));
            if (h != null) hoppers.add(h);
        }
        if (s.stocked[b] != s.epoch && hoppers.size() == 2) {
            for (var h : hoppers) {
                int have = 0;
                for (int i = 0; i < h.getContainerSize(); i++) if (h.getItem(i).is(LabRegistry.ICHOR_CAKE.get())) have += h.getItem(i).getCount();
                if (have < HouseMains.STOCK) {
                    net.minecraft.world.item.ItemStack left = new net.minecraft.world.item.ItemStack(LabRegistry.ICHOR_CAKE.get(), HouseMains.STOCK - have);
                    for (int i = 0; i < h.getContainerSize() && !left.isEmpty(); i++) {
                        net.minecraft.world.item.ItemStack in = h.getItem(i);
                        if (in.isEmpty()) { h.setItem(i, left); left = net.minecraft.world.item.ItemStack.EMPTY; }
                        else if (net.minecraft.world.item.ItemStack.isSameItemSameTags(in, left)) { in.grow(left.getCount()); left = net.minecraft.world.item.ItemStack.EMPTY; }
                    }
                    h.setChanged();
                }
            }
            s.stocked[b] = s.epoch;
        }
        // What's in its hoppers that burns, and the first of it.
        int stocked = 0;
        net.minecraft.world.item.ItemStack next = null;
        net.minecraft.world.level.block.entity.HopperBlockEntity from = null;
        int slot = -1;
        for (var h : hoppers) for (int i = 0; i < h.getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack in = h.getItem(i);
            if (in.isEmpty()) continue;
            double mana = com.jams.relicforge.rune.WorksRuntime.kilnMana(in);
            if (mana <= 0) continue;
            stocked += in.getCount();
            if (next == null) { next = in; from = h; slot = i; }
        }
        boolean wasHot = boiler.hot(), wasCracked = boiler.cracked;
        double nextFuel = next == null ? 0 : com.jams.relicforge.rune.WorksRuntime.kilnMana(next);
        double[] r = HouseMains.burn(boiler, nextFuel, stocked);
        if (r[1] > 0 && from != null) {
            from.getItem(slot).shrink(1);
            from.setChanged();
        }
        BlockPos flue = at(o, 0, 5, 0);
        if (level.isLoaded(flue)) {
            if (boiler.hot() && level.getGameTime() % 60 < 20) {
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(flue.getX() + 0.5, flue.getY() - 3, flue.getZ() + 0.5), 1.8f, 2); // was CLOUD
                level.playSound(null, flue, BuildingSounds.STEAM, SoundSource.BLOCKS, 0.7f, 0.8f);
            }
            if (boiler.cracked && !wasCracked) crack(level, o);
        }
        int look = boiler.cracked ? 3 : boiler.hot() ? 2 : r[0] > 0 ? 1 : 0;
        if (look != BOILER_LOOK[b] || wasHot != boiler.hot()) {
            BOILER_LOOK[b] = look;
            HouseRunes.boiler(level, b);
        }
        return r[0];
    }

    /** A boiler run too hot cracks: a burst of scalding steam round it, and the House notices. */
    private static void crack(ServerLevel level, int[] o) {
        BlockPos c = at(o, 0, 1, 0);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5), 3.75f, 15); // was CLOUD
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(c.getX() + 0.5, c.getY() + 3, c.getZ() + 0.5), 1.5f, 10); // was LARGE_SMOKE
        level.playSound(null, c, BuildingSounds.CRACK, SoundSource.BLOCKS, 1.6f, 0.6f);
        level.playSound(null, c, BuildingSounds.STEAM, SoundSource.BLOCKS, 2f, 0.5f);
        Player culprit = null;
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(c.getCenter()) > 36) continue;
            p.hurt(level.damageSources().hotFloor(), 8);
            culprit = p;
        }
        if (culprit == null) culprit = level.getNearestPlayer(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 32, false);
        if (culprit != null) Security.rouse(level, c, culprit);
    }

    /** A boiler's keystone as HouseRunes draws it: 0 cold, 1 burning, 2 running hot, 3 cracked. */
    static int boilerLook(int b) {
        return b >= 0 && b < BOILER_LOOK.length ? BOILER_LOOK[b] : 0;
    }

    /** Brings the conduits, valves and column into line with the mains, changing only what changed. */
    private static void show(ServerLevel level, State s, double making) {
        boolean live = s.grid.live(making);
        for (int seg = 0; seg < HouseMains.SEGMENTS; seg++) {
            boolean on = seg == HouseMains.TRUNK ? live : seg > HouseMains.TRUNK ? MADE[seg - HouseMains.BOILER] > 0 : s.grid.powered(seg);
            LIT[seg] = on;
            if (SHOWN[seg] == (on ? 1 : 0)) continue;
            boolean first = SHOWN[seg] < 0;
            SHOWN[seg] = on ? 1 : 0;
            HouseRunes.mains(level, seg);
            if (seg < HouseMains.TRUNK) valve(level, seg, on, !first);
        }
        column(level, s);
    }

    private static void valve(ServerLevel level, int socket, boolean lit, boolean audible) {
        for (HouseMains.Valve v : ResearchPlan.PLAN.mainValves) {
            if (v.socket() != socket) continue;
            BlockPos p = ResearchFloor.ORIGIN.offset(v.x(), v.y(), v.z());
            if (!level.isLoaded(p)) continue;
            BlockState st = level.getBlockState(p);
            if (st.is(LabRegistry.MAIN_VALVE.get()) && st.getValue(LineValveBlock.LIT) != lit)
                level.setBlock(p, st.setValue(LineValveBlock.LIT, lit), Block.UPDATE_CLIENTS);
            if (audible) level.playSound(null, p, lit ? BuildingSounds.HUM_BACK : BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 0.8f, 0.7f);
        }
    }

    /** The specimen column's water stands as high as the floor's Mana (never below its first block). */
    private static void column(ServerLevel level, State s) {
        int[] c = ResearchPlan.PLAN.column;
        if (c == null) return;
        int lo = ResearchPlan.FLOOR + 1, hi = 21;
        int top = lo + (int) Math.round(HouseMains.fill(s.grid) * (hi - lo));
        if (top == shownLevel) return;
        BlockPos base = ResearchFloor.ORIGIN.offset(c[0], 0, c[1]);
        if (!level.isLoaded(base)) return;
        shownLevel = top;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (Math.abs(dx) + Math.abs(dz) > 5) continue;
            for (int y = lo + 1; y <= hi; y++) {
                BlockPos p = base.offset(dx, y, dz);
                BlockState st = level.getBlockState(p);
                boolean wet = !st.getFluidState().isEmpty();
                if (y <= top && !wet && st.isAir()) level.setBlock(p, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
                else if (y > top && wet) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    // --- the valves --------------------------------------------------------------------------------------

    /** Someone turned the mains valve at {@code pos}: that wing's branch is shut for the rest of the shift. */
    public static void turn(ServerLevel level, BlockPos pos, Player player) {
        if (!ResearchFloor.is(level)) return;
        State s = of(level);
        for (HouseMains.Valve v : ResearchPlan.PLAN.mainValves) {
            if (!ResearchFloor.ORIGIN.offset(v.x(), v.y(), v.z()).equals(pos)) continue;
            if (s.grid.shut[v.socket()]) {
                level.playSound(null, pos, BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.3f, 0.5f);
                return;
            }
            s.grid.shut[v.socket()] = true;
            CUT_BY[v.socket()] = player.getGameProfile().getName();
            s.grid.branch[v.socket()] = 0;
            s.setDirty();
            level.playSound(null, pos, BuildingSounds.GRIND, SoundSource.BLOCKS, 1f, 0.4f);
            SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5), 0.45f, 4); // was ELECTRIC_SPARK
            show(level, s, lastMaking);
            Security.rouse(level, pos, player);
            return;
        }
    }
}
