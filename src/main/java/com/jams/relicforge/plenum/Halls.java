package com.jams.relicforge.plenum;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.plenum.Pressure;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.core.plenum.ValvePuzzle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Valve Hall at play (design 3.3; its layout is core.plenum.ValveHalls, its puzzle core.plenum.ValvePuzzle). The valve
 * wheels route pressure between the wall's pipes, their gauges reading it; a turn that would push a pipe past its gauge
 * vents steam at whoever turned it and snaps back. Every needle at the mark opens the seal into the control room, where the
 * master wheel holds the Main's pressure up for three days for everyone on it, and the Plant Cache gives each player their
 * own find once. A hall opened three days ago, with nobody in it, seals itself again with its wheels shut, for whoever
 * comes next. Nothing is said: the needles move, the steam hisses, the door grinds open.
 */
public final class Halls {
    private Halls() {}

    /** Ticks between turns of the wheels in one hall (a wheel takes a moment to turn). */
    static final int TURN_GAP = 10;
    /** How long the master wheel holds the Main's pressure up, and how long an opened hall stays open. */
    static final long HOLD = 72_000, RESEAL = 72_000;
    /** A vent's scald. */
    static final float VENT_DAMAGE = 4f;
    public static final ResourceLocation CACHE_LOOT = new ResourceLocation(RelicForge.MODID, "chests/plant_cache");

    /** A valve wheel turned (backrooms.BackroomsFixtureBlock): in a Valve Hall or at a Blowdown. Returns whether it was one of those. */
    public static boolean turned(ServerLevel level, BlockPos pos, Player player) {
        if (level.dimension() != Level.NETHER || !ServerConfig.plenumMains()) return false;
        if (Blowdowns.turned(level, pos, player)) return true;
        long seed = level.getSeed();
        ValveHalls.Hall h = ValveHalls.at(seed, pos.getX(), pos.getY(), pos.getZ());
        if (h == null) return false;
        Integer flue = h.flueAt(pos.getX(), pos.getY(), pos.getZ());
        if (flue != null) {
            Incinerators.flue(level, h, flue, pos, player);
            return true;
        }
        Integer wheel = h.wheelAt(pos.getX(), pos.getY(), pos.getZ());
        if (wheel == null) return false;
        MainsData data = MainsData.of(level);
        MainsData.Hall st = data.hall(h.id());
        long now = level.getGameTime();
        if (now - st.lastTurn < TURN_GAP) return true;
        st.lastTurn = now;
        Stokers.provoke(level, pos, player);
        if (wheel == ValveHalls.MASTER) {
            master(level, data, h, pos, now);
            return true;
        }
        if (st.solvedAt >= 0) {
            // Open, the wall is dead: the wheel spins loose.
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.6f, 0.7f);
            return true;
        }
        ValvePuzzle p = h.puzzle(seed);
        int next = st.open ^ (1 << wheel);
        if (p.vents(next)) {
            vent(level, h, p, next, pos);
            data.setDirty();
            return true;
        }
        st.open = next;
        gauges(level, h, p, next);
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.HATCH, SoundSource.BLOCKS, 0.8f, 0.6f + 0.1f * Integer.bitCount(next));
        if (p.solved(next)) {
            st.solvedAt = now;
            seal(level, h, true);
            if (player instanceof ServerPlayer sp) com.jams.relicforge.interstice.NetherEndDeeds.award(sp, "plenum/valve_hall");
        }
        data.setDirty();
        return true;
    }

    /** Sets the valve wall's gauges to what wheels {@code open} put in each pipe. */
    static void gauges(ServerLevel level, ValveHalls.Hall h, ValvePuzzle p, int open) {
        for (int j = 0; j < h.valves(); j++) {
            int[] g = h.gauge(j);
            BlockPos at = new BlockPos(g[0], g[1], g[2]);
            BlockState s = level.getBlockState(at);
            int v = Math.max(0, Math.min(ValvePuzzle.MAX, p.level(open, j)));
            if (s.getBlock() instanceof MainGaugeBlock && s.getValue(MainGaugeBlock.LEVEL) != v) {
                level.setBlock(at, s.setValue(MainGaugeBlock.LEVEL, v), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** The turn would burst a pipe: it vents out of that pipe's gauge, scalding and shoving whoever is in front of the wall. */
    static void vent(ServerLevel level, ValveHalls.Hall h, ValvePuzzle p, int next, BlockPos wheel) {
        for (int j = 0; j < h.valves(); j++) {
            int v = p.level(next, j);
            if (v >= 0 && v <= ValvePuzzle.MAX) continue;
            int[] g = h.gauge(j);
            BlockPos at = new BlockPos(g[0], g[1], g[2]);
            BlockState s = level.getBlockState(at);
            Direction out = s.getBlock() instanceof MainGaugeBlock ? s.getValue(MainGaugeBlock.FACING) : Direction.UP;
            Vec3 from = Vec3.atCenterOf(at).add(out.getStepX() * 0.6, 0, out.getStepZ() * 0.6);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, from, 0.375f, 10); // was CLOUD
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(from.x, from.y - 1, from.z), 0.9f, 4); // was POOF
        }
        level.playSound(null, wheel, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 1.6f, 0.5f);
        level.playSound(null, wheel, com.jams.relicforge.secret.BuildingSounds.HATCH, SoundSource.BLOCKS, 1.0f, 0.45f);
        BlockState s = level.getBlockState(wheel);
        Direction out = s.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                ? s.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : Direction.UP;
        AABB front = new AABB(wheel).expandTowards(out.getStepX() * 3, 1, out.getStepZ() * 3).inflate(1.5, 0.5, 1.5);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, front)) {
            e.hurt(level.damageSources().hotFloor(), VENT_DAMAGE);
            e.push(out.getStepX() * 0.9, 0.25, out.getStepZ() * 0.9);
            e.hurtMarked = true;
        }
    }

    /** Opens (or shuts) the seal into the control room. */
    static void seal(ServerLevel level, ValveHalls.Hall h, boolean open) {
        int[] c = h.seal();
        BlockPos at = new BlockPos(c[0], c[1], c[2]);
        BlockState s = level.getBlockState(at);
        if (!s.is(PlenumRegistry.PRESSURE_SEAL.get())) return;
        level.setBlock(at, s.setValue(PressureSealBlock.OPEN, open), Block.UPDATE_ALL);
        if (open) {
            level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 1.4f, 0.4f);
            level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 1.2f, 0.7f);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), 0.9f, 13); // was CLOUD
        } else {
            level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 1.0f, 0.4f);
        }
    }

    /** The seal pushed open from underneath: the hall counts as opened (it reseals in time like any other). */
    static void pushSeal(ServerLevel level, BlockPos pos) {
        ValveHalls.Hall h = level.dimension() == Level.NETHER ? ValveHalls.at(level.getSeed(), pos.getX(), pos.getY(), pos.getZ()) : null;
        if (h == null) {
            level.setBlock(pos, level.getBlockState(pos).setValue(PressureSealBlock.OPEN, true), Block.UPDATE_ALL);
            return;
        }
        MainsData data = MainsData.of(level);
        data.hall(h.id()).solvedAt = level.getGameTime();
        data.setDirty();
        seal(level, h, true);
    }

    /** The master wheel: the Main's pressure held at 60 or more for three days, for everyone drawing on it. Once per hold. */
    static void master(ServerLevel level, MainsData data, ValveHalls.Hall h, BlockPos pos, long now) {
        if (now < data.floorUntil(h.id())) {
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.6f, 0.6f);
            return;
        }
        data.hold(h.id(), now + HOLD);
        long seed = level.getSeed();
        int band = Pressure.band(data.pressure(seed, h.id(), now));
        int[] g = h.gauge(ValveHalls.MASTER);
        BlockPos at = new BlockPos(g[0], g[1], g[2]);
        BlockState s = level.getBlockState(at);
        if (s.getBlock() instanceof MainGaugeBlock) level.setBlock(at, s.setValue(MainGaugeBlock.LEVEL, band), Block.UPDATE_CLIENTS);
        // The whole Main takes it up: a long groan through the steel overhead.
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 1.2f, 0.4f);
        level.playSound(null, pos.above(8), com.jams.relicforge.secret.BuildingSounds.RELAY, SoundSource.BLOCKS, 2.0f, 0.5f);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 5); // was CLOUD
    }

    /** A player opens a Plant Cache: their own find, once (a late joiner still finds it full). */
    static void openCache(ServerLevel level, BlockPos pos, ServerPlayer player) {
        MainsData data = MainsData.of(level);
        ValveHalls.Hall h = level.dimension() == Level.NETHER ? ValveHalls.at(level.getSeed(), pos.getX(), pos.getY(), pos.getZ()) : null;
        // One placed by hand (not in a hall) keeps its own book, by where it is.
        MainsData.Hall st = data.hall(h != null ? h.id() : pos.asLong() ^ 0x5CA5C0DEL);
        if (!st.opened.add(player.getUUID())) {
            level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.7f, 0.8f);
            return;
        }
        data.setDirty();
        com.jams.relicforge.interstice.NetherEndDeeds.award(player, "plenum/plant_cache");
        LootTable table = level.getServer().getLootData().getLootTable(CACHE_LOOT);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.THIS_ENTITY, player).withLuck(player.getLuck()).create(LootContextParamSets.CHEST);
        for (ItemStack stack : table.getRandomItems(params)) {
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.HATCH, SoundSource.BLOCKS, 1f, 0.6f);
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 0.4f, 1.4f);
    }

    /** The ticker's look round a player: halls opened long enough ago, with nobody in them, seal again with their wheels shut. */
    static void reseal(ServerLevel level, long seed, long now, ServerPlayer p) {
        MainsData data = MainsData.of(level);
        for (ValveHalls.Hall h : ValveHalls.near(seed, p.getBlockX(), p.getBlockZ(), 96)) {
            MainsData.Hall st = data.halls().get(h.id());
            if (st == null || st.solvedAt < 0 || now - st.solvedAt < RESEAL) continue;
            int[] c = h.seal();
            if (!level.isLoaded(new BlockPos(c[0], c[1], c[2]))) continue;
            AABB box = new AABB(h.x() - ValveHalls.HALF, h.bottom(), h.z() - ValveHalls.HALF, h.x() + ValveHalls.HALF + 1, h.top() + 2,
                    h.z() + ValveHalls.HALF + 1);
            if (!level.getEntitiesOfClass(Player.class, box).isEmpty()) continue;
            st.open = 0;
            st.solvedAt = -1;
            data.setDirty();
            gauges(level, h, h.puzzle(seed), 0);
            seal(level, h, false);
        }
    }
}
