package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.fight.CrackTravel;
import com.jams.relicforge.archivist.fight.FightData;
import com.jams.relicforge.archivist.fight.TakenGround;
import com.jams.relicforge.archivist.fight.WallCracks;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondRules;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The dark between (the Archivist finale's Act 2; blight/archivist-finale-design.md section 4, Jams F7A, W1 + W3): the
 * outside of the dish, its own dimension ({@link #LEVEL}). Cracks in the wall lead out ({@link #enter}, called by
 * whoever places the cracks), onto the gallery round the wall at the same place round the circle; falling into the dark
 * puts you back inside the wall ({@link #backToWall}). Out here you cut the Blight's anchors ({@link #knotBroken}),
 * fight the thread-tenders that mend them ({@link ThreadTender}), and take a share of the Font ({@link #inFont}) for
 * Act 3's Ascension ({@link #share}, {@link #spendShare}). And the Archivist fights back ({@link #interventions}): its
 * eyes drift out to find players, and its taken arms throw Blight spikes down at whoever it has noticed.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Beyond {
    private Beyond() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("dark_between"));

    /** After going through a crack or falling back, a player can't go out again for this long (ticks). */
    static final int TRAVEL_COOLDOWN = 60;
    private static final Map<UUID, Integer> LAST_TRAVEL = new HashMap<>();
    /** When each player last drew on the Font (server ticks). */
    private static final Map<UUID, Integer> LAST_DRAW = new HashMap<>();
    /** The last share sent to each player, to send again only when it moved. */
    private static final Map<UUID, Integer> SENT_SHARE = new HashMap<>();
    /** How far each player has drawn the Archivist's notice ({@link Reach}), and when a volley last came for them. */
    private static final Map<UUID, Double> REGARD = new HashMap<>();
    private static final Map<UUID, Integer> LAST_VOLLEY = new HashMap<>();
    /** Spikes still to be thrown: at whom, on which server tick, which of its volley, the volley's seed, the arm throwing. */
    private record Throw(UUID player, int at, int k, long seed, int arm) {}
    private static final List<Throw> THROWS = new java.util.ArrayList<>();

    static void init() {
        DimensionTravel.register(LEVEL, Beyond::rescue);
        // Act 1's rifts lead here
        CrackTravel.handler = Beyond::throughCrack;
    }

    /** Whether the cracks lead anywhere: only while the fight is on (Act 1 cracks the wall; Act 3 may go back out). */
    public static boolean open(MinecraftServer server) {
        return ArchivistState.of(server).stage().fighting();
    }

    public static boolean inside(Level level) {
        return level.dimension() == LEVEL;
    }

    // ---- going out and coming back --------------------------------------------------------------------------------

    /**
     * Takes a player out through a crack at {@code crack} (an overworld block in the wall): onto the gallery outside, at
     * the same place round the circle. False if the cracks don't lead anywhere yet, or they've only just come through.
     */
    public static boolean enter(ServerPlayer player, BlockPos crack) {
        MinecraftServer server = player.server;
        if (!open(server) || cooling(player)) return false;
        return send(player, crack.getX() + 0.5, crack.getZ() + 0.5);
    }

    /** Through one of Act 1's rifts, at {@code angle} round the wall (radians from +x). */
    static void throughCrack(ServerPlayer player, double angle) {
        if (cooling(player)) return;
        // rf439: from out here, a crack's rift takes you back in through it
        if (inside(player.level())) {
            backToWall(player);
            return;
        }
        if (!open(player.server) || !send(player, Math.cos(angle) * Dome.radius(), Math.sin(angle) * Dome.radius())) {
            player.displayClientMessage(Component.translatable("archivist.relicforge.rift_closed"), true);
            player.setDeltaMovement(new Vec3(-Math.cos(angle), 0.3, -Math.sin(angle)).scale(0.8));
            player.hurtMarked = true;
        }
    }

    /** Out to the gallery at the place round the circle of overworld column (x, z) (also the test command's way out). */
    public static boolean send(ServerPlayer player, double x, double z) {
        ServerLevel to = player.server.getLevel(LEVEL);
        if (to == null) return false;
        double[] at = BeyondMap.fromWall(x, z);
        BlockPos feet = BlockPos.containing(at[0], at[1], at[2]);
        land(to, feet);
        // facing out, away from the wall, into the dark
        float yaw = (float) Math.toDegrees(Math.atan2(at[2], at[0])) - 90f;
        if (!DimensionTravel.send(player, LEVEL, new Vec3(at[0], at[1], at[2]), yaw)) return false;
        LAST_TRAVEL.put(player.getUUID(), player.server.getTickCount());
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "beyond/beyond");
        to.playSound(null, feet, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2.0f, 0.5f);
        player.displayClientMessage(Component.translatable("message.relicforge.beyond.out"), true);
        sync(player);
        return true;
    }

    /** Makes sure there is gallery under the feet and room to stand (someone may have broken it). */
    static void land(ServerLevel level, BlockPos feet) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos floor = feet.offset(dx, -1, dz);
                if (level.getBlockState(floor).isAir()) level.setBlock(floor, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                for (int up = 0; up < 2; up++) {
                    BlockPos p = feet.offset(dx, up, dz);
                    BlockState s = level.getBlockState(p);
                    if (!s.isAir() && !s.is(BeyondContent.THREAD.get()) && s.getDestroySpeed(level, p) >= 0) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    static boolean cooling(ServerPlayer player) {
        Integer last = LAST_TRAVEL.get(player.getUUID());
        return last != null && player.server.getTickCount() - last < TRAVEL_COOLDOWN;
    }

    /**
     * Back inside the dish (F7A): set down on the apron in front of the open crack nearest to where they were out here
     * (or, with none open, a few blocks in front of the wall at the same place round the circle). Returns where they
     * were put.
     */
    public static Vec3 backToWall(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel overworld = server.overworld();
        if (!Dome.wall()) {
            // no wall to come back to: home the way they came
            DimensionTravel.returnHome(player);
            LAST_TRAVEL.put(player.getUUID(), server.getTickCount());
            return player.position();
        }
        int x, y, z;
        if (!WallCracks.open(server).isEmpty()) {
            BlockPos foot = WallCracks.returnPoint(overworld, Math.atan2(player.getZ(), player.getX()));
            x = foot.getX();
            y = foot.getY();
            z = foot.getZ();
        } else {
            double[] xz = BeyondMap.toWall(player.getX(), player.getZ(), Dome.radius(), 8);
            x = (int) Math.floor(xz[0]);
            z = (int) Math.floor(xz[1]);
            y = Dome.APRON_Y;
        }
        overworld.getChunk(x >> 4, z >> 4);
        if (!overworld.getBlockState(new BlockPos(x, y - 1, z)).isSolid() || !overworld.getBlockState(new BlockPos(x, y, z)).isAir())
            y = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
        player.stopRiding();
        player.resetFallDistance();
        player.teleportTo(overworld, at.x, at.y, at.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        DimensionTravel.clearReturn(player);
        LAST_TRAVEL.put(player.getUUID(), server.getTickCount());
        overworld.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.5f, 0.6f);
        player.displayClientMessage(Component.translatable("message.relicforge.beyond.fell"), true);
        return at;
    }

    /**
     * The keeper: falling out of the bottom puts you back inside the wall; logging in out here keeps you where you
     * were while the fight is on, and inside the wall once it isn't.
     */
    @Nullable
    static Vec3 rescue(ServerPlayer player) {
        if (player.getY() < BeyondMap.FALL_Y || !open(player.server)) return backToWall(player);
        return player.position();
    }

    // ---- anchors (W1) ---------------------------------------------------------------------------------------------

    /** Whether an anchor has been cut (Act 3 reads this before a set piece can free the arm it steers). */
    public static boolean anchorCut(MinecraftServer server, int anchor) {
        return BeyondState.of(server).cut(anchor);
    }

    /** Whether every thread steering {@code arm} (0 to 3, {@link BeyondMap#arm}) is cut, so the arm can be freed. */
    public static boolean armLoose(MinecraftServer server, int arm) {
        BeyondState s = BeyondState.of(server);
        int[] anchors = BeyondMap.anchorsOf(arm);
        if (anchors.length == 0) return false;
        for (int a : anchors) if (!s.cut(a)) return false;
        return true;
    }

    /** How many anchors are cut, 0 to {@link BeyondMap#ANCHORS} (the boss bar's "Threads" line counts down from it). */
    public static int anchorsCut(MinecraftServer server) {
        return BeyondState.of(server).cutCount();
    }

    /** A knot went (mined, blown up, burnt out): the anchor lashes, and if it was the last, the anchor is cut. */
    static void knotBroken(ServerLevel level, int anchor, int knot, BlockPos pos) {
        if (!inside(level)) return;
        BeyondState s = BeyondState.of(level.getServer());
        if (s.cut(anchor) || (s.broken(anchor) & (1 << knot)) != 0) return;
        boolean cut = s.breakKnot(anchor, knot);
        lash(level, anchor, pos);
        // it feels its knots go, and turns toward whoever is at them
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(12))) notice(p, Reach.REGARD_KNOT);
        if (cut) cut(level, anchor);
        syncAll(level.getServer());
    }

    /** Everyone near is thrown back off the anchor and hurt, and the threads shudder. */
    static void lash(ServerLevel level, int anchor, BlockPos pos) {
        int[] c = BeyondMap.anchor(anchor);
        Vec3 centre = new Vec3(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        double r = BeyondRules.LASH_RANGE;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(r))) {
            if (p.isCreative() || p.isSpectator()) continue;
            Vec3 away = p.position().subtract(centre);
            double d = away.length();
            if (d > r + BeyondMap.ANCHOR_R) continue;
            Vec3 push = away.normalize().scale(BeyondRules.LASH_PUSH).add(0, 0.45, 0);
            p.push(push.x, push.y, push.z);
            p.hurtMarked = true;
            p.hurt(level.damageSources().magic(), BeyondRules.LASH_DAMAGE);
        }
        level.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 3.0f, 0.6f);
        level.sendParticles(ParticleTypes.SONIC_BOOM, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0, 0, 0, 0);
    }

    /** An anchor is cut: its threads go dark, its veins with them, its tenders let go, and every player hears it. */
    static void cut(ServerLevel level, int anchor) {
        MinecraftServer server = level.getServer();
        darken(level, anchor);
        for (ThreadTender t : level.getEntitiesOfClass(ThreadTender.class, around(anchor, 160))) {
            if (t.anchor() == anchor) t.letGo();
        }
        int[] c = BeyondMap.anchor(anchor);
        level.playSound(null, c[0], c[1], c[2], SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 6.0f, 0.5f);
        level.playSound(null, c[0], c[1], c[2], SoundEvents.BEACON_DEACTIVATE, SoundSource.AMBIENT, 6.0f, 0.4f);
        ArchivistState.cutAnchor(server, anchor);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, around(anchor, 64))) {
            notice(p, Reach.REGARD_CUT);
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/anchor"); // whoever is at it when it goes
        }
        int left = BeyondMap.ANCHORS - BeyondState.of(server).cutCount();
        Component msg = Component.translatable(anchor == BeyondMap.HEART_ANCHOR ? "message.relicforge.beyond.cut_heart"
                : "message.relicforge.beyond.cut", left);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(msg);
    }

    /** Puts out a cut anchor's threads and veins wherever they are loaded (the rest go dark when next ticked or drawn). */
    static void darken(ServerLevel level, int anchor) {
        for (int[] v : BeyondPlan.threadBlocks(anchor)) {
            BlockPos p = new BlockPos(v[0], v[1], v[2]);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (s.is(BeyondContent.THREAD.get()) && s.getValue(ThreadBlock.LIT)) level.setBlock(p, s.setValue(ThreadBlock.LIT, false), 2);
        }
        int[] c = BeyondMap.anchor(anchor);
        int r = BeyondMap.ANCHOR_R;
        BlockPos centre = new BlockPos(c[0], c[1], c[2]);
        if (!level.isLoaded(centre)) return;
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
            BlockState s = level.getBlockState(p);
            if (s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_CONDUIT.get()) && s.getValue(com.jams.relicforge.blight.block.BlightConduitBlock.LIT))
                level.setBlock(p, s.setValue(com.jams.relicforge.blight.block.BlightConduitBlock.LIT, false), 2);
        }
    }

    static AABB around(int anchor, double r) {
        int[] c = BeyondMap.anchor(anchor);
        return new AABB(c[0] - r, c[1] - r, c[2] - r, c[0] + r, c[1] + r, c[2] + r);
    }

    /** A tender tied a knot back: the block returns and the anchor counts it. */
    static void mended(ServerLevel level, int anchor, int knot) {
        BeyondState s = BeyondState.of(level.getServer());
        if (s.cut(anchor) || (s.broken(anchor) & (1 << knot)) == 0) return;
        int[] k = BeyondPlan.knot(anchor, knot);
        level.setBlock(new BlockPos(k[0], k[1], k[2]), BeyondContent.KNOT.get().defaultBlockState()
                .setValue(KnotBlock.ANCHOR, anchor).setValue(KnotBlock.KNOT, knot), 3);
        s.mendKnot(anchor, knot);
        level.playSound(null, k[0], k[1], k[2], SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2.0f, 0.7f);
        syncAll(level.getServer());
    }

    /** Test: cut an anchor (or tie it back whole) as though it had happened in play. */
    public static void setCut(MinecraftServer server, int anchor, boolean cut) {
        BeyondState s = BeyondState.of(server);
        ServerLevel level = server.getLevel(LEVEL);
        if (cut) {
            if (s.cut(anchor)) return;
            s.setCut(anchor, true);
            ArchivistState.cutAnchor(server, anchor);
            if (level != null) cut(level, anchor);
        } else {
            s.setCut(anchor, false);
            ArchivistState.mendAnchor(server, anchor);
            if (level != null) relight(level, anchor);
        }
        syncAll(server);
    }

    /** Test: an anchor tied back whole: its threads, veins and knots as the generator made them, where loaded. */
    static void relight(ServerLevel level, int anchor) {
        for (int[] v : BeyondPlan.threadBlocks(anchor)) {
            BlockPos p = new BlockPos(v[0], v[1], v[2]);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (s.is(BeyondContent.THREAD.get())) level.setBlock(p, s.setValue(ThreadBlock.LIT, true), 2);
        }
        for (int k = 0; k < BeyondMap.KNOTS; k++) {
            int[] at = BeyondPlan.knot(anchor, k);
            BlockPos p = new BlockPos(at[0], at[1], at[2]);
            if (level.isLoaded(p)) level.setBlock(p, BeyondContent.KNOT.get().defaultBlockState().setValue(KnotBlock.ANCHOR, anchor).setValue(KnotBlock.KNOT, k), 2);
        }
        int[] c = BeyondMap.anchor(anchor);
        int r = BeyondMap.ANCHOR_R;
        BlockPos centre = new BlockPos(c[0], c[1], c[2]);
        if (!level.isLoaded(centre)) return;
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
            BlockState s = level.getBlockState(p);
            if (s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_CONDUIT.get()))
                level.setBlock(p, s.setValue(com.jams.relicforge.blight.block.BlightConduitBlock.LIT, true), 2);
        }
    }

    // ---- the Font (W3) --------------------------------------------------------------------------------------------

    /** A player's share of the Font, 0 to 1 (Act 3's Ascension spends it). */
    public static double share(MinecraftServer server, UUID player) {
        return ArchivistState.of(server).share(player);
    }

    /** How much of a share anyone can hold now (rises as anchors are cut). */
    public static double shareCap(MinecraftServer server) {
        return BeyondRules.shareCap(BeyondState.of(server).cutCount());
    }

    /** Spends up to {@code amount} of a player's share; returns what was spent. */
    public static double spendShare(ServerPlayer player, double amount) {
        double have = share(player.server, player.getUUID()), spent = Math.min(have, Math.max(0, amount));
        if (spent > 0) {
            ArchivistState.addShare(player.server, player.getUUID(), (float) -spent);
            sync(player);
        }
        return spent;
    }

    /** Test: sets a player's share. */
    public static void setShare(ServerPlayer player, double v) {
        ArchivistState.addShare(player.server, player.getUUID(), (float) (v - share(player.server, player.getUUID())));
        sync(player);
    }

    /** Standing in the Font's well: draw on it, once every half second. */
    static void inFont(ServerPlayer player) {
        MinecraftServer server = player.server;
        int now = server.getTickCount();
        Integer last = LAST_DRAW.get(player.getUUID());
        if (last != null && now - last < 10) return;
        LAST_DRAW.put(player.getUUID(), now);
        BeyondState s = BeyondState.of(server);
        double was = share(server, player.getUUID());
        double next = BeyondRules.draw(was, 0.5, s.cutCount());
        ServerLevel level = player.serverLevel();
        if (next > was) {
            ArchivistState.addShare(server, player.getUUID(), (float) (next - was));
            level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(), 6, 0.4, 0.6, 0.4, 0.02);
            if (was <= 0) player.displayClientMessage(Component.translatable("message.relicforge.beyond.font_first"), false);
            if (next >= BeyondRules.shareCap(s.cutCount()) - 1e-9) {
                level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.2f, 1.4f);
                player.displayClientMessage(Component.translatable("message.relicforge.beyond.font_full",
                        (int) Math.round(next * 100)), true);
            } else if (now % 40 < 10) {
                level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.6f + (float) next);
            }
            sync(player);
        } else if (now % 100 < 10) {
            player.displayClientMessage(Component.translatable("message.relicforge.beyond.font_held",
                    (int) Math.round(was * 100)), true);
        }
    }

    // ---- taken ground (Act 1 hands it on) -------------------------------------------------------------------------

    /** Ground waiting to be set down out here: where, and a queue of blocks. */
    private record Drift(BlockPos at, Deque<Map.Entry<BlockPos, BlockState>> blocks) {}
    private static final Deque<Drift> DRIFTS = new ArrayDeque<>();
    /** Blocks set down a tick. */
    static final int DRIFT_PER_TICK = 2048;

    /**
     * A piece of the overworld the Archivist took (Act 1's Taking) comes to rest out here: {@code blocks} keyed by
     * offsets from the piece's middle at its old surface. Set down a slice a tick at the next drift slot. Returns where.
     */
    public static BlockPos drift(MinecraftServer server, Map<BlockPos, BlockState> blocks) {
        int[] slot = BeyondMap.driftSlot(BeyondState.of(server).nextDrift());
        BlockPos at = new BlockPos(slot[0], slot[1], slot[2]);
        DRIFTS.add(new Drift(at, new ArrayDeque<>(blocks.entrySet())));
        return at;
    }

    /**
     * Act 1's taken ground comes out here (design Act 2, debris islands): each core an arm lifts out through the tear,
     * once its blocks are kept, is set down in the band as it was, one at a time.
     */
    static void takenCores(MinecraftServer server) {
        if (server.getLevel(LEVEL) == null) return;
        BeyondState s = BeyondState.of(server);
        for (FightData.Core c : FightData.of(server).cores) {
            if (!c.lifted || !s.firstDrift(c.id)) continue;
            TakenGround.Snapshot g = TakenGround.load(server, c.id);
            if (g == null || g.size() == 0) continue;
            long sx = 0, sz = 0;
            for (int i = 0; i < g.size(); i++) {
                sx += g.dx(i);
                sz += g.dz(i);
            }
            int cx = (int) (sx / g.size()), cz = (int) (sz / g.size());
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            for (int i = 0; i < g.size(); i++) {
                BlockState b = g.state(i);
                if (!b.isAir()) blocks.put(new BlockPos(g.dx(i) - cx, g.y0() + g.dy(i) - c.surface, g.dz(i) - cz), b);
            }
            drift(server, blocks);
            return;
        }
    }

    static void driftTick(MinecraftServer server) {
        if (DRIFTS.isEmpty()) return;
        ServerLevel level = server.getLevel(LEVEL);
        if (level == null) {
            DRIFTS.clear();
            return;
        }
        int budget = DRIFT_PER_TICK;
        while (budget > 0 && !DRIFTS.isEmpty()) {
            Drift d = DRIFTS.peek();
            while (budget-- > 0 && !d.blocks().isEmpty()) {
                Map.Entry<BlockPos, BlockState> e = d.blocks().poll();
                BlockPos p = d.at().offset(e.getKey());
                if (p.getY() < level.getMinBuildHeight() || p.getY() >= level.getMaxBuildHeight()) continue;
                level.setBlock(p, e.getValue(), 2 | 16);
            }
            if (d.blocks().isEmpty()) DRIFTS.poll();
        }
    }

    // ---- thread-tenders -------------------------------------------------------------------------------------------

    /** Wakes tenders round anchors that have players near: up to the cap, one at a time. */
    static void tenders(ServerLevel level) {
        BeyondState s = BeyondState.of(level.getServer());
        long now = level.getGameTime();
        for (int i = 0; i < BeyondMap.ANCHORS; i++) {
            if (s.cut(i)) continue;
            int[] c = BeyondMap.anchor(i);
            BlockPos centre = new BlockPos(c[0], c[1], c[2]);
            if (!level.isLoaded(centre)) continue;
            if (level.getNearestPlayer(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5, BeyondRules.TENDER_WAKE, p -> !p.isSpectator() && !((Player) p).isCreative()) == null) continue;
            // the first wakes at once; the rest come one every so often (this runs every 20 ticks)
            boolean due = (now + i * 37L) % BeyondRules.TENDER_EVERY < 20;
            if (!due && anyAt(level, i)) continue;
            final int anchor = i;
            List<ThreadTender> mine = level.getEntitiesOfClass(ThreadTender.class, around(i, 160), t -> t.anchor() == anchor && t.isAlive());
            int cap = BeyondRules.tenderCap(BeyondMap.KNOTS - s.knotsLeft(i));
            if (mine.size() >= cap) continue;
            ThreadTender t = BeyondContent.TENDER.get().create(level);
            if (t == null) continue;
            // out of the anchor's shell, on top of it
            t.moveTo(c[0] + 0.5, c[1] + BeyondMap.ANCHOR_R + 1, c[2] + 0.5, level.random.nextFloat() * 360, 0);
            t.bind(i);
            level.addFreshEntity(t);
            level.playSound(null, t.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 1.5f, 1.3f);
        }
    }

    private static boolean anyAt(ServerLevel level, int anchor) {
        return !level.getEntitiesOfClass(ThreadTender.class, around(anchor, 160), t -> t.anchor() == anchor).isEmpty();
    }

    // ---- the Archivist fights back ------------------------------------------------------------------------------------

    /** Adds to how much the Archivist has noticed a player. */
    static void notice(ServerPlayer p, double add) {
        if (p.isCreative() || p.isSpectator()) return;
        REGARD.merge(p.getUUID(), add, (a, b) -> Math.min(Reach.REGARD_FULL + 0.5, a + b));
    }

    /** An eye held a player in its stare to the end: they are marked, and its spikes will come. */
    static void seen(ServerPlayer p, WitnessEye eye) {
        notice(p, Reach.REGARD_STARE);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 240, 0, false, false));
        p.displayClientMessage(Component.translatable("message.relicforge.beyond.seen"), true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    /**
     * Every second while players are out here: their notice grows (away from the wall), eyes drift out to find them, and
     * a volley of spikes comes down on whoever has drawn enough of it.
     */
    static void interventions(ServerLevel level) {
        MinecraftServer server = level.getServer();
        int now = server.getTickCount();
        for (ServerPlayer p : level.players()) {
            if (p.isCreative() || p.isSpectator()) continue;
            UUID id = p.getUUID();
            double out = Math.hypot(p.getX(), p.getZ()) - BeyondMap.GALLERY_OUT;
            if (out < Reach.QUIET_NEAR_WALL) {
                REGARD.computeIfPresent(id, (k, v) -> v * 0.95);
                continue;
            }
            double r = Reach.regard(REGARD.getOrDefault(id, 0.0), 1, 0);
            REGARD.put(id, r);
            Integer last = LAST_VOLLEY.get(id);
            boolean rested = last == null || now - last > Reach.COOLDOWN;
            if (r >= Reach.REGARD_FULL && rested) {
                volley(p);
                REGARD.put(id, 0.0);
            }
            List<WitnessEye> eyes = level.getEntitiesOfClass(WitnessEye.class, p.getBoundingBox().inflate(48));
            if (eyes.size() < Reach.EYES_PER_PLAYER && level.random.nextDouble() < Reach.EYE_CHANCE) eye(p);
        }
    }

    /**
     * Sends a volley of spikes down at a player now (also the test command): from one of the taken arms whose anchors
     * still hold (the body itself once every arm is loose), a spike every {@link Reach#VOLLEY_GAP} ticks.
     */
    public static boolean volley(ServerPlayer p) {
        MinecraftServer server = p.server;
        java.util.List<Integer> arms = new java.util.ArrayList<>();
        for (int a = 0; a < 4; a++) if (!armLoose(server, a)) arms.add(a);
        int arm = arms.isEmpty() ? -1 : arms.get(p.getRandom().nextInt(arms.size()));
        int now = server.getTickCount();
        long seed = p.getRandom().nextLong();
        for (int k = 0; k < Reach.VOLLEY; k++) THROWS.add(new Throw(p.getUUID(), now + Reach.WARN + k * Reach.VOLLEY_GAP, k, seed, arm));
        LAST_VOLLEY.put(p.getUUID(), now);
        p.displayClientMessage(Component.translatable("message.relicforge.beyond.spikes"), true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 3f, 0.5f);
        return true;
    }

    /** Throws the spikes that are due. */
    static void throwTick(MinecraftServer server) {
        if (THROWS.isEmpty()) return;
        int now = server.getTickCount();
        ServerLevel level = server.getLevel(LEVEL);
        java.util.Iterator<Throw> it = THROWS.iterator();
        while (it.hasNext()) {
            Throw t = it.next();
            if (t.at() > now) continue;
            it.remove();
            ServerPlayer p = server.getPlayerList().getPlayer(t.player());
            if (level == null || p == null || p.level() != level || p.isSpectator()) continue;
            spike(level, p, t);
        }
    }

    private static void spike(ServerLevel level, ServerPlayer p, Throw t) {
        ArchivistState a = ArchivistState.of(level.getServer());
        double[] from = Reach.origin(a.tearX(), a.tearZ(), Dome.radius(), t.arm());
        // where they are headed by the time it comes down (it is a few seconds over the dome)
        double[] here = {p.getX(), p.getY(), p.getZ()};
        double flight = Reach.flight(from, Reach.pull(from, here), here, level.getMaxBuildHeight());
        double hx = Math.max(-8, Math.min(8, (p.getX() - p.xo) * flight * 0.7)), hz = Math.max(-8, Math.min(8, (p.getZ() - p.zo) * flight * 0.7));
        double[] land = Reach.landing(here, new double[] {hx, 0, hz}, t.k(), t.seed());
        Vec3 to = new Vec3(land[0], ground(level, land[0], p.getY(), land[2]), land[2]);
        BlightSpike s = BeyondContent.SPIKE.get().create(level);
        if (s == null) return;
        s.aim(new Vec3(from[0], from[1], from[2]), to);
        level.addFreshEntity(s);
    }

    /** The ground under a column, looking down from a little over {@code fromY}; or just under it, out over the dark. */
    private static double ground(ServerLevel level, double x, double fromY, double z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(fromY) + 2; y > fromY - 16 && y > level.getMinBuildHeight(); y--) {
            at.set(Math.floor(x), y - 1, Math.floor(z));
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return y;
        }
        return Math.floor(fromY);
    }

    /** A spike's thorned tip hurts whoever touches it. */
    static void thorns(ServerPlayer p) {
        AABB box = p.getBoundingBox().inflate(0.08);
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (p.level().getBlockState(at).is(com.jams.relicforge.registry.ModBlocks.BLIGHT_THORN.get())) {
                p.hurt(p.damageSources().cactus(), Reach.THORN_DAMAGE);
                return;
            }
        }
    }

    /** Sends an eye out of the dark to find a player (also the test command). */
    public static boolean eye(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        WitnessEye eye = BeyondContent.EYE.get().create(level);
        if (eye == null) return false;
        double a = level.random.nextDouble() * 2 * Math.PI;
        eye.moveTo(p.getX() + Math.cos(a) * Reach.EYE_ARRIVE, p.getEyeY() + 5, p.getZ() + Math.sin(a) * Reach.EYE_ARRIVE, 0, 0);
        level.addFreshEntity(eye);
        level.sendParticles(ParticleTypes.SCULK_SOUL, eye.getX(), eye.getY() + 0.5, eye.getZ(), 10, 0.3, 0.3, 0.3, 0.03);
        level.playSound(null, eye.blockPosition(), SoundEvents.ENDER_EYE_DEATH, SoundSource.HOSTILE, 1.5f, 0.4f);
        return true;
    }

    // ---- syncing ---------------------------------------------------------------------------------------------------

    public static void sync(ServerPlayer p) {
        BeyondState s = BeyondState.of(p.server);
        double share = share(p.server, p.getUUID());
        SENT_SHARE.put(p.getUUID(), (int) Math.round(share * 1000));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new BeyondPacket(s.brokenMasks(), share, BeyondRules.shareCap(s.cutCount())));
    }

    public static void syncAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p);
    }

    // ---- events ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        BeyondState.of(event.getServer());
        LAST_TRAVEL.clear();
        LAST_DRAW.clear();
        SENT_SHARE.clear();
        DRIFTS.clear();
        REGARD.clear();
        LAST_VOLLEY.clear();
        THROWS.clear();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        driftTick(server);
        throwTick(server);
        if (server.getTickCount() % 20 != 0) return;
        reconcile(server);
        if (server.getTickCount() % 100 == 0) takenCores(server);
        ServerLevel level = server.getLevel(LEVEL);
        if (level != null && !level.players().isEmpty()) {
            tenders(level);
            if (open(server)) interventions(level);
        }
    }

    /** Falling into the dark: back inside the wall before the void can have you. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || !inside(player.level())) return;
        if (player.getY() < BeyondMap.FALL_Y && !player.isSpectator()) {
            backToWall(player);
            return;
        }
        if (player.tickCount % 10 == 0 && !player.isCreative() && !player.isSpectator()) thorns(player);
        // the fight ended while they were out here: the dark lets them go
        if (player.tickCount % 100 == 0 && !open(player.server) && !player.isCreative()) backToWall(player);
    }

    /**
     * An anchor cut some other way (a set piece, a command) is cut out here too; and once the fight is over and its
     * anchors forgotten, every knot here is tied again.
     */
    static void reconcile(MinecraftServer server) {
        BeyondState s = BeyondState.of(server);
        int theirs = ArchivistState.of(server).anchorsCutMask();
        if (theirs == 0 && s.cutMask() != 0 && !open(server) && ArchivistState.of(server).stage() != Stage.AFTERMATH) {
            ServerLevel level = server.getLevel(LEVEL);
            for (int i = 0; i < BeyondMap.ANCHORS; i++) if (s.cut(i) && level != null) relight(level, i);
            s.reset();
            syncAll(server);
            return;
        }
        for (int i = 0; i < BeyondMap.ANCHORS; i++) if ((theirs & (1 << i)) != 0 && !s.cut(i)) setCut(server, i, true);
    }

    /** When the fight moves on, everyone's copy of the knots and shares is refreshed (and the dark tied up again once it ends). */
    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        reconcile(event.server());
        syncAll(event.server());
    }
}
