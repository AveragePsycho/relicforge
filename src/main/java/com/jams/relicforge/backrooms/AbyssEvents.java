package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The Abyss's game side (Abyss step 1): the Pool Rooms' deep-end drains that pull you down into it, the loop for
 * everything that isn't a player (players go round through the level's fold, in {@link BackroomsEvents}), and keeping the
 * two copies of the shared band the same when someone changes one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AbyssEvents {
    private AbyssEvents() {}

    /** How far over a drain its pull is felt, and how hard it pulls (blocks per tick, down). */
    static final int PULL_REACH = 3;
    static final double PULL = 0.05;

    /** Blocks changed in a shared band this tick, copied to their twins once the change has happened. */
    private static final Map<ServerLevel, Set<BlockPos>> PENDING = new WeakHashMap<>();

    public static boolean abyss(Level level) {
        return level.dimension().equals(BackroomsLevels.ABYSS.key());
    }

    // ---- the way in: the deep end's drain ----------------------------------------------------------------------

    /**
     * Abyss step 5: whoever the Leviathan has swallowed can't just climb out (it spits them out, or they hit their way out).
     * Server only: the client is told about the spit by the passengers packet, which the tracker sends before the synced
     * HELD id, so a client-side check still saw them held, refused the dismount and left their camera riding it (rf532).
     */
    @SubscribeEvent
    public static void onDismount(net.minecraftforge.event.entity.EntityMountEvent event) {
        if (event.isDismounting() && !event.getLevel().isClientSide()
                && event.getEntityBeingMounted() instanceof com.jams.relicforge.entity.Leviathan lv && lv.isAlive()
                && !lv.isRemoved() && event.getEntityMounting().isAlive() && !lv.lets(event.getEntityMounting())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!player.level().dimension().equals(BackroomsLevels.POOL_ROOMS.key()) || !player.isInWater()) return;
        if (!com.jams.relicforge.config.ServerConfig.abyss()) return;   // (the drains don't pull with the Abyss shut)
        BlockPos feet = player.blockPosition();
        for (int d = 1; d <= PULL_REACH; d++) {
            if (!player.level().getBlockState(feet.below(d)).is(ModBlocks.DEEP_END_DRAIN.get())) continue;
            // Its pull: gentle a few blocks up, and it has you once you touch it.
            if (d == 1 && player.getY() - feet.getY() < 0.2) {
                down(player);
            } else {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x * 0.9, Math.min(v.y, 0) - PULL, v.z * 0.9);
                player.hurtMarked = true;
                if (player.tickCount % 20 == 0) player.level().playSound(null, feet, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.BLOCKS, 0.6f, 0.6f);
            }
            return;
        }
    }

    /** Through the drain, into the Abyss under a diving bell. */
    static void down(ServerPlayer player) {
        LevelPlan plan = BackroomsLevels.plan(BackroomsLevels.ABYSS.id());
        if (plan == null || player.server.getLevel(BackroomsLevels.ABYSS.key()) == null) return;
        player.level().playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.BLOCKS, 1.0f, 0.5f);
        Vec3 to = BackroomsLevels.arrival(BackroomsLevels.ABYSS, plan, player);
        if (!DimensionTravel.send(player, BackroomsLevels.ABYSS.key(), to, player.getYRot())) return;
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        player.displayClientMessage(Component.translatable("message.relicforge.backrooms.passage.abyss"), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 1.0f, 0.6f);
    }

    /** A deep-end drain block somewhere near the middle of the Pool Rooms (for the test command), or null. */
    @javax.annotation.Nullable
    public static BlockPos findDrain(long salt) {
        LevelPlan plan = BackroomsLevels.plan(BackroomsLevels.POOL_ROOMS.id());
        if (plan == null) return null;
        var epochs = BackroomsLevels.epochs(BackroomsLevels.POOL_ROOMS.id());
        java.util.Random r = new java.util.Random(salt);
        for (int tries = 0; tries < 12; tries++) {
            int rx = r.nextInt(7) - 3, rz = r.nextInt(7) - 3, span = plan.span();
            BlockPos[] found = {null};
            plan.fill(rx * span, rz * span, span, span, epochs, (x, y, z, tile) -> {
                if (found[0] == null && com.jams.relicforge.core.backrooms.Tile.kind(tile) == com.jams.relicforge.core.backrooms.Tile.DRAIN)
                    found[0] = new BlockPos(x, y, z);
            });
            if (found[0] != null) return found[0];
        }
        return null;
    }

    // ---- the Riser's lift (Abyss step 2) -----------------------------------------------------------------------

    /** How long a ride takes, in ticks, and how far from the controls you can stand and still be in the car. */
    static final int RIDE_TICKS = 50;
    /** How many ticks before the car arrives the dark comes in (it's gone as long after). */
    static final int FADE = 16;
    static final double CAR_REACH = 3.5;

    private record Ride(ServerLevel level, BlockPos controls, int dir, long arrives) {}

    private static final Map<java.util.UUID, Ride> RIDES = new java.util.HashMap<>();

    /**
     * The lift controls were pressed: the car groans, runs a while, and comes to the next landing up (or down), the same
     * landing, a little different. It's the same car at every landing, so the ride is a jump of one {@link AbyssLevel#LAYER}
     * while you stand in it (step out and it goes without you).
     */
    public static void callLift(ServerPlayer player, BlockPos controls, boolean up) {
        if (!(player.level() instanceof ServerLevel level) || !abyss(level) || RIDES.containsKey(player.getUUID())) return;
        RIDES.put(player.getUUID(), new Ride(level, controls.immutable(), up ? 1 : -1, level.getGameTime() + RIDE_TICKS));
        level.playSound(null, controls, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.6f);
        level.playSound(null, controls, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.8f, 0.4f);
    }

    /** Logging out mid-ride leaves the car behind (and the server forgets the ride, so nothing is held for the player). */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        RIDES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        RIDES.clear();
        PENDING.clear();
    }

    @SubscribeEvent
    public static void onRide(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        Ride ride = RIDES.get(player.getUUID());
        if (ride == null) return;
        if (player.level() != ride.level() || player.distanceToSqr(Vec3.atCenterOf(ride.controls())) > CAR_REACH * CAR_REACH) {
            RIDES.remove(player.getUUID()); // stepped out of the car
            return;
        }
        long left = ride.arrives() - ride.level().getGameTime();
        // The car on its way (Jams, after rf373: the minecart loop stacked on itself): short sounds that end before the
        // next one starts, the cables ticking past and a low clank now and then, heard by the rider only.
        if (left > 0) {
            if (left % 6 == 0) player.playNotifySound(SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.5f, 0.5f + 0.05f * (left % 3));
            if (left % 20 == 7) player.playNotifySound(SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.3f, 0.5f);
            // The landing lights going by: a dark moment either side of the jump, so the world doesn't snap round you.
            if (left == FADE) player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.BLINDNESS, FADE * 2, 0, false, false, false));
            // Swaying a little as it runs.
            if (left % 10 == 0) {
                player.setDeltaMovement(player.getDeltaMovement().add(0, 0.04, 0));
                player.hurtMarked = true;
            }
            return;
        }
        RIDES.remove(player.getUUID());
        double y = player.getY() + ride.dir() * AbyssLevel.LAYER;
        y += AbyssLevel.wrap(y);
        player.connection.teleport(player.getX(), y, player.getZ(), player.getYRot(), player.getXRot(),
                java.util.EnumSet.allOf(net.minecraft.world.entity.RelativeMovement.class));
        player.resetFallDistance();
        BlockPos at = BlockPos.containing(player.getX(), y, player.getZ());
        ride.level().playSound(null, at, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8f, 0.7f);
        ride.level().playSound(null, at, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.6f);
    }

    // ---- step 4: bubble vents, drowned escalators, a sunken pool's drain ----------------------------------------

    /** How hard a vent's current lifts you (blocks a tick, a tick), as fast as it carries you, and how much air it gives a tick. */
    static final double VENT_LIFT = 0.07, VENT_TOP_SPEED = 0.55;
    static final int VENT_BREATH = 6;
    /** How hard a drowned escalator carries you down its flight (blocks a tick, a tick), and as fast as it goes. */
    static final double ESCALATOR_PUSH = 0.03, ESCALATOR_SPEED = 0.18;
    /** Vents within this far of a player pour out bubbles they can see. */
    static final int VENT_SEEN = 40;

    @javax.annotation.Nullable
    public static AbyssLevel abyssPlan() {
        return BackroomsLevels.plan(BackroomsLevels.ABYSS.id()) instanceof AbyssLevel a ? a : null;
    }

    /**
     * In the Abyss: a sunken pool's drain pulls you down and out, up into the Pool Rooms (the way back); a bubble vent's
     * current carries you up its column, with air to breathe in the thick of it; a drowned escalator carries you down.
     */
    @SubscribeEvent
    public static void onAbyssTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!(player.level() instanceof ServerLevel level) || !abyss(level)) return;
        BlockPos feet = player.blockPosition();
        for (int d = 1; d <= PULL_REACH; d++) {
            if (!level.getBlockState(feet.below(d)).is(ModBlocks.DEEP_END_DRAIN.get())) continue;
            if (d == 1 && player.getY() - feet.getY() < 0.2) {
                backUp(player);
            } else {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x * 0.9, Math.min(v.y, 0) - PULL, v.z * 0.9);
                player.hurtMarked = true;
                if (player.tickCount % 20 == 0) level.playSound(null, feet, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.BLOCKS, 0.6f, 0.6f);
            }
            return;
        }
        AbyssLevel plan = abyssPlan();
        if (plan == null) return;
        var epochs = BackroomsLevels.epochs(BackroomsLevels.ABYSS.id());
        for (AbyssLevel.Thing t : plan.near(feet.getX(), feet.getZ(), 4, epochs)) {
            if (t.kind() != AbyssLevel.Kind.VENT) continue;
            double d = AbyssLevel.inVent(t, player.getX(), player.getY(), player.getZ());
            if (d < 0) continue;
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x * 0.92, Math.min(VENT_TOP_SPEED, Math.max(v.y, 0) + VENT_LIFT), v.z * 0.92);
            player.hurtMarked = true;
            player.resetFallDistance();
            if (d < AbyssLevel.VENT_AIR) player.setAirSupply(Math.min(player.getMaxAirSupply(), player.getAirSupply() + VENT_BREATH));
            if (player.tickCount % 15 == 0)
                level.playSound(null, feet, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 0.7f, 0.8f + level.getRandom().nextFloat() * 0.2f);
            return;
        }
        BlockState on = level.getBlockState(feet);
        if (!(on.getBlock() instanceof EscalatorBlock)) on = level.getBlockState(feet.below());
        if (on.getBlock() instanceof EscalatorBlock && on.getValue(net.minecraft.world.level.block.StairBlock.WATERLOGGED)) {
            // Still running, down: the way you'd climb it is the way it faces.
            net.minecraft.core.Direction down = on.getValue(net.minecraft.world.level.block.StairBlock.FACING).getOpposite();
            Vec3 v = player.getDeltaMovement();
            double along = v.x * down.getStepX() + v.z * down.getStepZ();
            if (along < ESCALATOR_SPEED) {
                player.setDeltaMovement(v.add(down.getStepX() * ESCALATOR_PUSH, -0.01, down.getStepZ() * ESCALATOR_PUSH));
                player.hurtMarked = true;
            }
        }
    }

    /** Down a sunken pool's drain: up into the Pool Rooms (the way back). */
    static void backUp(ServerPlayer player) {
        LevelPlan plan = BackroomsLevels.plan(BackroomsLevels.POOL_ROOMS.id());
        if (plan == null || player.server.getLevel(BackroomsLevels.POOL_ROOMS.key()) == null) return;
        player.level().playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.BLOCKS, 1.0f, 0.5f);
        Vec3 to = BackroomsLevels.arrival(BackroomsLevels.POOL_ROOMS, plan, player);
        if (!DimensionTravel.send(player, BackroomsLevels.POOL_ROOMS.key(), to, player.getYRot())) return;
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        player.displayClientMessage(Component.translatable("message.relicforge.backrooms.passage.pool_rooms"), true);
    }

    /** How often (ticks) the vents near players pour out bubbles. */
    static final int VENT_EVERY = 4;

    /**
     * Every few ticks: the vents near each player pour bubbles up their columns, where anyone near can see them. Two
     * particle packets a vent (a spread up the column and a boil at its mouth), each vent once however many are near.
     */
    static void ventBubbles(ServerLevel level) {
        AbyssLevel plan = abyssPlan();
        if (plan == null || level.getGameTime() % VENT_EVERY != 0 || level.players().isEmpty()) return;
        var epochs = BackroomsLevels.epochs(BackroomsLevels.ABYSS.id());
        Set<Long> done = new java.util.HashSet<>();
        for (ServerPlayer player : level.players()) {
            for (AbyssLevel.Thing t : plan.near(player.getBlockX(), player.getBlockZ(), VENT_SEEN, epochs)) {
                if (t.kind() != AbyssLevel.Kind.VENT || !done.add(t.seed())) continue;
                double cx = t.x() + 2.5, cz = t.z() + 2.5;
                if (Math.hypot(cx - player.getX(), cz - player.getZ()) > VENT_SEEN) continue;
                // The copy of it nearest the player, round the loop.
                double base = player.getY() + AbyssLevel.dy(player.getY(), t.y() + 2);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE_COLUMN_UP, cx, base + AbyssLevel.VENT_RISE / 2.0, cz,
                        24, 0.5, AbyssLevel.VENT_RISE / 4.0, 0.5, 0.02);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, cx, base + 0.3, cz, 10, 0.7, 0.2, 0.7, 0.05);
            }
        }
    }

    // ---- the loop, for everything else -----------------------------------------------------------------------

    /**
     * Anything loaded in the Abyss that swims (or sinks, or is thrown) past a fold line comes out at the other one, as
     * players do. A vehicle carries its riders round with it; riders wait for their vehicle.
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        Set<BlockPos> pending = PENDING.remove(level);
        if (pending != null) for (BlockPos p : pending) mirror(level, p);
        if (!abyss(level)) return;
        ventBubbles(level);
        if (level.getGameTime() % WRAP_EVERY == 0) wrapAll(level);
    }

    /** How often (ticks) things past a fold line are carried round: they move slowly in water, and there are 48 blocks past each line. */
    static final int WRAP_EVERY = 4;

    /**
     * Carries round whatever is past a fold line near a player. Only the two bands past the lines are searched, around
     * each player out to the simulation distance (nothing moves in chunks no one is near); the trip is straight up or
     * down its own chunk column, so where it lands is already loaded.
     */
    static void wrapAll(ServerLevel level) {
        if (level.players().isEmpty()) return;
        double reach = (level.getServer().getPlayerList().getSimulationDistance() + 1) * 16.0;
        Set<Entity> moving = new LinkedHashSet<>();
        for (ServerPlayer player : level.players()) {
            double x = player.getX(), z = player.getZ();
            for (net.minecraft.world.phys.AABB band : new net.minecraft.world.phys.AABB[] {
                    new net.minecraft.world.phys.AABB(x - reach, level.getMinBuildHeight() - 64, z - reach, x + reach, AbyssLevel.LOW, z + reach),
                    new net.minecraft.world.phys.AABB(x - reach, AbyssLevel.HIGH, z - reach, x + reach, level.getMaxBuildHeight() + 64, z + reach)}) {
                level.getEntities((Entity) null, band, AbyssEvents::wraps).forEach(moving::add);
            }
        }
        for (Entity e : moving) {
            double y = e.getY() + AbyssLevel.wrap(e.getY());
            if (!level.hasChunkAt(BlockPos.containing(e.getX(), y, e.getZ()))) continue;
            e.teleportTo(e.getX(), y, e.getZ());
            if (e instanceof Mob mob) mob.getNavigation().stop(); // its path was laid on the other side
        }
    }

    static boolean wraps(Entity e) {
        return !(e instanceof Player || e instanceof com.jams.relicforge.entity.Leviathan || e instanceof net.minecraftforge.entity.PartEntity<?>)
                && !e.isPassenger() && e.isAlive() && AbyssLevel.wrap(e.getY()) != 0;
    }

    // ---- the shared band: one block, two places ---------------------------------------------------------------

    /** Copies the block at {@code pos} to its twin in the other copy of the shared band, if it has one. */
    public static void mirror(ServerLevel level, BlockPos pos) {
        if (!abyss(level)) return;
        int ty = AbyssLevel.twin(pos.getY());
        if (ty == Integer.MIN_VALUE) return;
        BlockPos twin = new BlockPos(pos.getX(), ty, pos.getZ());
        BlockState s = level.getBlockState(pos);
        if (level.getBlockState(twin) != s) level.setBlock(twin, s, Block.UPDATE_ALL);
    }

    private static void later(ServerLevel level, BlockPos pos) {
        if (AbyssLevel.twin(pos.getY()) == Integer.MIN_VALUE) return;
        PENDING.computeIfAbsent(level, k -> new LinkedHashSet<>()).add(pos.immutable());
    }

    /**
     * Placing in a shared band: copied to its twin. Nothing with contents goes there (a chest at both ends would hold
     * different things, or the same things twice).
     */
    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !abyss(level)) return;
        BlockPos pos = event.getPos();
        if (AbyssLevel.twin(pos.getY()) == Integer.MIN_VALUE) return;
        if (event.getPlacedBlock().hasBlockEntity()) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.abyss.current"), true);
            return;
        }
        later(level, pos);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && abyss(level)) later(level, event.getPos());
    }

    @SubscribeEvent
    public static void onBlast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !abyss(level)) return;
        for (BlockPos p : event.getAffectedBlocks()) later(level, p);
    }
}
