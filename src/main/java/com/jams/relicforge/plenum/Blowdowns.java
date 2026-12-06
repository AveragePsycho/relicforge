package com.jams.relicforge.plenum;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blowdowns (design 3.2), the plant's public event. A Main a player has come near climbs back towards full; left at 90 or
 * more for {@link #FUSE} with a player near, it blows at one of its Junctions. For a few minutes the Junction is a hazard
 * and a prize: steam jets out of its floor on a rhythm you learn by watching (each jet's tell is the gauge needles
 * slamming and a rising whistle), Stokers pour out to fix it, mainsteel plate and Pressure Cores lie loose in the steam.
 * Relief valves burst up out of its corners; turn each one shut ({@link #TURNS} turns, under the jets) and the Main is
 * closed. Everyone who turned one gets their own share. Closed or not, the Main drops to 30 and stays quiet for three
 * days. No chat and no banner: the burst is heard a long way off.
 *
 * <p>A burst lives only while the server runs (a restart ends it with no shares); the Main was already marked quiet.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Blowdowns {
    private Blowdowns() {}

    /** At or above this a Main is close to bursting (the gauges' red). */
    static final double BURSTING = 90;
    /** How long it must stand there first. */
    static final long FUSE = 6000;
    /** How long a burst lasts if nobody shuts it, and how long the Main keeps quiet after. */
    static final long LASTS = 6000, QUIET = 72_000;
    /** What a blown Main drops to. */
    static final double AFTER = 30;
    /** Turns to shut one relief valve, a turn every half second at most. */
    static final int TURNS = 3, TURN_GAP = 10;
    /** The jets' rhythm: a cycle, two groups half a cycle apart, each whistling then firing. */
    static final int CYCLE = 80, TELL = 24, FIRE = 26;
    /** Stokers that pour out over a burst, one every so often. */
    static final int STOKERS = 4, STOKER_EVERY = 300;
    /** Loose plate and cores in the steam at the start; each helper's share. */
    static final int LOOSE_PLATE = 10, LOOSE_CORES = 2, SHARE_PLATE = 3;
    /** How near a player must be for a Main to blow, and to count as there for a share. */
    static final int NEAR = 96, SHARE_NEAR = 64;

    static final class Burst {
        final long edge;
        final BlockPos centre;
        final int lo, half;
        final long start;
        final List<BlockPos> jets = new ArrayList<>(), wheels = new ArrayList<>(), gauges = new ArrayList<>();
        final Map<BlockPos, Integer> turns = new HashMap<>();
        final Map<BlockPos, Long> lastTurn = new HashMap<>();
        final Set<UUID> helpers = new HashSet<>();
        int stokers;

        Burst(long edge, BlockPos centre, int lo, int half, long start) {
            this.edge = edge;
            this.centre = centre;
            this.lo = lo;
            this.half = half;
            this.start = start;
        }

        boolean shut() {
            for (BlockPos w : wheels) if (turns.getOrDefault(w, 0) < TURNS) return false;
            return true;
        }
    }

    private static final List<Burst> ACTIVE = new ArrayList<>();

    /** The ticker's look at a Main near {@code p}: whether it blows now. */
    static void consider(ServerLevel level, MainsData data, long seed, long now, Mains.Edge e, ServerPlayer p) {
        consider(level, data, seed, now, e, p, false);
    }

    private static void consider(ServerLevel level, MainsData data, long seed, long now, Mains.Edge e, ServerPlayer p, boolean forced) {
        if (!ServerConfig.plenumBlowdowns() || ACTIVE.size() >= 2 || !forced && now < data.quietUntil(e.id())) return;
        for (Burst b : ACTIVE) if (b.edge == e.id()) return;
        long since = data.aboveSince(seed, e.id(), now, BURSTING);
        if (!forced && (since < 0 || now - since < FUSE)) return;
        // The Junction at the end of it nearer the player.
        int ai = e.i(), aj = e.j(), bi = e.axis() == 0 ? e.i() + 1 : e.i(), bj = e.axis() == 0 ? e.j() : e.j() + 1;
        double da = sq(Mains.pointX(seed, ai) - p.getX(), Mains.pointZ(seed, aj) - p.getZ());
        double db = sq(Mains.pointX(seed, bi) - p.getX(), Mains.pointZ(seed, bj) - p.getZ());
        int i = da <= db ? ai : bi, j = da <= db ? aj : bj;
        BlockPos centre = new BlockPos(Mains.pointX(seed, i), 0, Mains.pointZ(seed, j));
        if (Math.min(da, db) > (double) NEAR * NEAR || !level.isLoaded(centre)) return;
        int[] span = Mains.junctionSpan(seed, i, j);
        int half = Mains.junctionHalf(seed, i, j);
        Burst b = new Burst(e.id(), centre.atY((span[0] + span[1]) / 2), span[0], half, now);
        if (!level.getBlockState(new BlockPos(centre.getX(), span[1], centre.getZ())).is(PlenumRegistry.HATCH.get())) return; // not built here
        data.quiet(e.id(), now + QUIET);
        start(level, b);
        ACTIVE.add(b);
        RelicForge.LOGGER.debug("Plenum: a Main blew at {}", b.centre);
    }

    private static double sq(double x, double z) {
        return x * x + z * z;
    }

    private static void start(ServerLevel level, Burst b) {
        RandomSource rng = level.getRandom();
        int cx = b.centre.getX(), cz = b.centre.getZ(), floor = b.lo + 1;
        // Jets in a ring round the floor's middle.
        int r = Math.max(2, b.half / 2);
        for (int k = 0; k < 6; k++) {
            double a = k * Math.PI / 3 + 0.3;
            b.jets.add(new BlockPos(cx + (int) Math.round(Math.cos(a) * r), floor, cz + (int) Math.round(Math.sin(a) * r)));
        }
        // Relief valves burst out at the corners, a wheel against the wall.
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                BlockPos at = new BlockPos(cx + sx * (b.half - 1), b.lo + 2, cz + sz * Math.max(2, b.half - 3));
                BlockPos wall = at.offset(sx, 0, 0);
                if (!level.getBlockState(at).isAir() || !Stokers.plant(level.getBlockState(wall))) continue;
                Direction face = sx > 0 ? Direction.WEST : Direction.EAST;
                level.setBlock(at, ModBlocks.VALVE_WHEEL.get().defaultBlockState()
                        .setValue(com.jams.relicforge.backrooms.BackroomsFixtureBlock.FACING, face), Block.UPDATE_ALL);
                b.wheels.add(at);
            }
        }
        // The Junction's own gauges, which slam with each tell.
        for (int s = -1; s <= 1; s += 2) {
            for (BlockPos g : List.of(new BlockPos(cx + s * b.half, b.centre.getY(), cz), new BlockPos(cx, b.centre.getY(), cz + s * b.half))) {
                if (level.getBlockState(g).getBlock() instanceof MainGaugeBlock) b.gauges.add(g);
            }
        }
        // Heard a long way off.
        level.playSound(null, b.centre, PlenumRegistry.BURST.get(), SoundSource.BLOCKS, 10f, 1f);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(cx + 0.5, b.centre.getY(), cz + 0.5), (float) Math.max(0.2, b.half * 0.4 * 1.5), 15); // was CLOUD
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(cx + 0.5, b.lo + 3 + 2 * b.half, cz + 0.5), 2.25f, 13); // was LARGE_SMOKE
        // Plate and cores torn loose.
        for (int k = 0; k < LOOSE_PLATE + LOOSE_CORES; k++) {
            ItemStack stack = k < LOOSE_CORES ? new ItemStack(PlenumRegistry.PRESSURE_CORE.get())
                    : new ItemStack(PlenumRegistry.PLATE.get().asItem(), 1 + rng.nextInt(2));
            double x = cx + 0.5 + (rng.nextDouble() - 0.5) * 2 * (b.half - 2), z = cz + 0.5 + (rng.nextDouble() - 0.5) * 2 * (b.half - 2);
            ItemEntity item = new ItemEntity(level, x, floor + 1.5, z, stack, (rng.nextDouble() - 0.5) * 0.3, 0.35, (rng.nextDouble() - 0.5) * 0.3);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
    }

    @SubscribeEvent
    public static void onStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty() || !(event.level instanceof ServerLevel level)
                || level.dimension() != Level.NETHER) return;
        long now = level.getGameTime();
        Iterator<Burst> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Burst b = it.next();
            boolean shut = b.shut() && !b.wheels.isEmpty();
            if (shut || now - b.start >= LASTS || !ServerConfig.plenumBlowdowns()) {
                end(level, b, shut);
                it.remove();
                continue;
            }
            if (!level.isLoaded(b.centre)) continue;
            jets(level, b, now);
            if (ServerConfig.plenumStokers() && b.stokers < STOKERS && (now - b.start) % STOKER_EVERY == 60) {
                RandomSource rng = level.getRandom();
                BlockPos at = new BlockPos(b.centre.getX() + rng.nextInt(2 * b.half - 3) - b.half + 2, b.lo + 1,
                        b.centre.getZ() + rng.nextInt(2 * b.half - 3) - b.half + 2);
                Facsimile f = Stokers.stoker(level, at, rng.nextLong());
                if (f != null) {
                    b.stokers++;
                    f.provoke(Stokers.PROVOKED);
                }
            }
        }
    }

    /** The jets: two groups half a cycle apart, each whistling (the gauges slamming), then firing. */
    private static void jets(ServerLevel level, Burst b, long now) {
        long t = now - b.start;
        for (int g = 0; g < 2; g++) {
            long phase = Math.floorMod(t + (long) g * CYCLE / 2, CYCLE);
            boolean shutHalf = b.wheels.size() > 1 && halfShut(b, g);
            if (shutHalf) continue; // the valves on its side are shut: these jets are dead
            if (phase == 0) {
                for (BlockPos gp : b.gauges) needle(level, gp, 4);
                BlockPos first = b.jets.get(g);
                level.playSound(null, first, PlenumRegistry.WHISTLE.get(), SoundSource.BLOCKS, 1.5f, 0.9f + 0.1f * g);
            }
            if (phase == TELL) {
                level.playSound(null, b.jets.get(g), PlenumRegistry.JET.get(), SoundSource.BLOCKS, 1.6f, 1f);
            }
            if (phase == TELL + FIRE) for (BlockPos gp : b.gauges) needle(level, gp, 2);
            if (phase < TELL || phase >= TELL + FIRE) {
                if (phase < TELL && phase % 4 == 0) {
                    for (int k = g; k < b.jets.size(); k += 2) {
                        BlockPos j = b.jets.get(k);
                        SceneFx.play(level, SceneVerb.RISE, SceneLook.PIPE_HEAT, new Vec3(j.getX() + 0.5, j.getY() + 0.1, j.getZ() + 0.5), 0.3f, 1); // was WHITE_ASH
                    }
                }
                continue;
            }
            for (int k = g; k < b.jets.size(); k += 2) {
                BlockPos j = b.jets.get(k);
                if (phase % 4 == 0) SceneFx.play(level, SceneVerb.JET, SceneLook.PIPE_HEAT, new Vec3(j.getX() + 0.5, j.getY() + 1.2, j.getZ() + 0.5),
                        new Vec3(j.getX() + 0.5, j.getY() + 4.5, j.getZ() + 0.5), 0.3f, 6); // was a CLOUD column every tick
                if (phase % 5 != 0) continue;
                AABB col = new AABB(j).expandTowards(0, 3.5, 0).inflate(0.2, 0, 0.2);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, col)) {
                    if (e instanceof Facsimile f && f.isStoker()) continue; // they're made for it
                    e.hurt(level.damageSources().hotFloor(), 3f);
                    e.push(0, 0.35, 0);
                    e.hurtMarked = true;
                }
            }
        }
    }

    /** Whether the relief valves on group {@code g}'s side (west for 0, east for 1) are all shut. */
    private static boolean halfShut(Burst b, int g) {
        boolean any = false;
        for (BlockPos w : b.wheels) {
            boolean side = (w.getX() < b.centre.getX()) == (g == 0);
            if (!side) continue;
            any = true;
            if (b.turns.getOrDefault(w, 0) < TURNS) return false;
        }
        return any;
    }

    private static void needle(ServerLevel level, BlockPos at, int v) {
        BlockState s = level.getBlockState(at);
        if (s.getBlock() instanceof MainGaugeBlock && s.getValue(MainGaugeBlock.LEVEL) != v) {
            level.setBlock(at, s.setValue(MainGaugeBlock.LEVEL, v), Block.UPDATE_CLIENTS);
        }
    }

    /** A wheel turned in the Nether (plenum.Halls): one of a burst's relief valves? Returns whether it was. */
    static boolean turned(ServerLevel level, BlockPos pos, Player player) {
        for (Burst b : ACTIVE) {
            if (!b.wheels.contains(pos)) continue;
            long now = level.getGameTime();
            if (now - b.lastTurn.getOrDefault(pos, Long.MIN_VALUE / 2) < TURN_GAP) return true;
            b.lastTurn.put(pos, now);
            int n = b.turns.getOrDefault(pos, 0);
            if (n >= TURNS) {
                level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.6f, 0.6f);
                return true;
            }
            b.turns.put(pos, n + 1);
            b.helpers.add(player.getUUID());
            Stokers.provoke(level, pos, player);
            boolean shut = n + 1 >= TURNS;
            level.playSound(null, pos, shut ? com.jams.relicforge.secret.BuildingSounds.HATCH : com.jams.relicforge.secret.BuildingSounds.HATCH, SoundSource.BLOCKS, 1f,
                    0.5f + 0.15f * (n + 1));
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5), 0.3f, Math.max(1, Math.min(15, (shut ? 4 : 10) / 3))); // was CLOUD
            return true;
        }
        return false;
    }

    /** The burst is over: the Main let down to 30, and (shut) each helper near gets their own share. */
    private static void end(ServerLevel level, Burst b, boolean shut) {
        MainsData data = MainsData.of(level);
        long now = level.getGameTime();
        data.set(level.getSeed(), b.edge, now, AFTER);
        for (BlockPos g : b.gauges) needle(level, g, 1);
        level.playSound(null, b.centre, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 3f, 0.4f);
        if (!shut) return;
        RandomSource rng = level.getRandom();
        for (UUID id : b.helpers) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || p.distanceToSqr(b.centre.getX(), b.centre.getY(), b.centre.getZ()) > (double) SHARE_NEAR * SHARE_NEAR) continue;
            com.jams.relicforge.interstice.NetherEndDeeds.award(p, "plenum/blowdown");
            List<ItemStack> share = new ArrayList<>();
            share.add(new ItemStack(PlenumRegistry.PRESSURE_CORE.get(), rng.nextInt(4) == 0 ? 2 : 1));
            share.add(new ItemStack(PlenumRegistry.PLATE.get().asItem(), SHARE_PLATE + rng.nextInt(3)));
            for (ItemStack s : share) if (!p.getInventory().add(s)) p.drop(s, false);
            level.playSound(null, p.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 0.7f);
        }
    }

    /** A Blowdown on the Main nearest {@code p}, now (the admin command). */
    public static boolean force(ServerLevel level, ServerPlayer p) {
        long seed = level.getSeed(), now = level.getGameTime();
        MainsData data = MainsData.of(level);
        for (Mains.Edge e : Mains.edgesNear(seed, p.getBlockX(), p.getBlockZ(), NEAR)) {
            int before = ACTIVE.size();
            consider(level, data, seed, now, e, p, true);
            if (ACTIVE.size() > before) return true;
        }
        return false;
    }
}
