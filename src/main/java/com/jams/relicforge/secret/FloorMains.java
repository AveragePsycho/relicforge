package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.HouseMains;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.secret.lab.LineValveBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
            s.setDirty();
            forget();
        }
        return s;
    }

    // --- what's shown (this server's memory: worked out afresh after a restart) -----------------------

    /** Whether each segment (0-7 a branch, 8 the trunk) was last shown lit; -1 unknown. */
    private static final int[] SHOWN = new int[HouseMains.TRUNK + 1];
    private static int shownLevel = Integer.MIN_VALUE;
    private static boolean trunkLive = true;
    private static final boolean[] LIT = new boolean[HouseMains.TRUNK + 1];

    static {
        forget();
    }

    /** The plan changed or the shift came round: show everything afresh. */
    static void forget() {
        java.util.Arrays.fill(SHOWN, -1);
        java.util.Arrays.fill(LIT, true);
        shownLevel = Integer.MIN_VALUE;
        trunkLive = true;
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
        double making = ResearchPlan.PLAN.boilers.size() * HouseMains.BOILER_RATE;
        HouseMains.second(s.grid, making, load);
        s.setDirty();
        show(level, s, making);
    }

    /** Brings the conduits, valves and column into line with the mains, changing only what changed. */
    private static void show(ServerLevel level, State s, double making) {
        boolean live = s.grid.live(making);
        for (int seg = 0; seg <= HouseMains.TRUNK; seg++) {
            boolean on = seg == HouseMains.TRUNK ? live : s.grid.powered(seg);
            LIT[seg] = on;
            if (SHOWN[seg] == (on ? 1 : 0)) continue;
            boolean first = SHOWN[seg] < 0;
            SHOWN[seg] = on ? 1 : 0;
            HouseRunes.mains(level, seg);
            if (seg < HouseMains.TRUNK) valve(level, seg, on, !first);
        }
        trunkLive = live;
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
            s.grid.branch[v.socket()] = 0;
            s.setDirty();
            level.playSound(null, pos, BuildingSounds.GRIND, SoundSource.BLOCKS, 1f, 0.4f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.05);
            show(level, s, ResearchPlan.PLAN.boilers.size() * HouseMains.BOILER_RATE);
            Security.rouse(level, pos, player);
            return;
        }
    }
}
