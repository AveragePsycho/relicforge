package com.jams.relicforge.plenum;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * The plant's staff (design 3.4): Stokers, Facsimiles dressed for the plant (core.plenum.StokerBodies), and pipework
 * mimics. They turn up only near Mains and in Valve Halls, under their own count (never the vanilla monster cap), and
 * never near anything players built, so the Nether away from the plant stays itself and farms keep their rates.
 * A Stoker minds the plant and leaves you be until you touch it (break its steel, open a hatch, turn a wheel, strike
 * one of them); then the ones near come to put it right, and that includes you.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Stokers {
    private Stokers() {}

    /** How near a player Stokers are counted, and kept to. */
    static final int NEAR = 64;
    /** Most Stokers round one player by a Main; in a Valve Hall. */
    static final int CAP = 3, HALL_CAP = 5;
    /** The chance, each look round a player (MainsTicker, every 5 s), that one turns up. */
    static final double CHANCE = 0.2;
    /** The chance what turns up is a pipework mimic instead. */
    static final double MIMIC_CHANCE = 0.25;
    /** Never this near a block a player placed. */
    static final int CLEAR = 32;
    /** How long a touch keeps them roused, and how far it carries. */
    static final int PROVOKED = 2400, HEARD = 24;

    /** Whether a block is the plant's (a Main's, or a Valve Hall's). */
    public static boolean plant(BlockState s) {
        return s.is(PlenumRegistry.PLATE.get()) || s.is(PlenumRegistry.BAND.get()) || s.is(PlenumRegistry.SEAM.get())
                || s.is(PlenumRegistry.HATCH.get()) || s.is(PlenumRegistry.GAUGE.get()) || s.is(PlenumRegistry.CASING.get())
                || s.is(PlenumRegistry.HALL_GAUGE.get()) || s.is(ModBlocks.BOILER.get()) || s.is(ModBlocks.VALVE_WHEEL.get())
                || s.is(ModBlocks.WALL_PIPES.get()) || s.is(ModBlocks.STEAM_VENT.get());
    }

    /** Someone touched the plant at {@code pos}: the Stokers in earshot come for them. */
    public static void provoke(ServerLevel level, BlockPos pos, @Nullable Player by) {
        if (level.dimension() != Level.NETHER) return;
        for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, new AABB(pos).inflate(HEARD), Facsimile::isStoker)) {
            f.provoke(PROVOKED);
            if (by != null && !by.isCreative() && !by.isSpectator() && f.getTarget() == null) f.setTarget(by);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && plant(event.getState())) provoke(level, event.getPos(), event.getPlayer());
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof Facsimile f && f.isStoker() && f.level() instanceof ServerLevel level
                && event.getSource().getEntity() instanceof Player p) {
            provoke(level, f.blockPosition(), p);
        }
    }

    /** A look round {@code p} (MainsTicker): now and then a Stoker or a pipework mimic turns up near the plant. */
    static void tick(ServerLevel level, long seed, ServerPlayer p) {
        if (!ServerConfig.plenumStokers() || p.isSpectator()) return;
        RandomSource rng = level.getRandom();
        if (rng.nextDouble() >= CHANCE) return;
        int x = p.getBlockX(), z = p.getBlockZ();
        List<ValveHalls.Hall> halls = ValveHalls.near(seed, x, z, 24);
        boolean byMain = !Mains.edgesNear(seed, x, z, 32).isEmpty();
        if (halls.isEmpty() && !byMain) return;
        AABB round = p.getBoundingBox().inflate(NEAR);
        int staff = level.getEntitiesOfClass(Facsimile.class, round, f -> f.isStoker() || f instanceof MimicFacsimile m && m.inPlant()).size();
        if (staff >= (halls.isEmpty() ? CAP : HALL_CAP)) return;
        BlockPos at = halls.isEmpty() ? onMain(level, seed, p, rng) : inHall(level, halls.get(rng.nextInt(halls.size())), p, rng);
        if (at == null) return;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).anyIn(at.getX() - CLEAR, at.getZ() - CLEAR, at.getX() + CLEAR, at.getZ() + CLEAR)) return;
        if (rng.nextDouble() < MIMIC_CHANCE) mimic(level, at);
        else stoker(level, at, rng.nextLong());
    }

    /** A spot on a Main's roof 16 to 40 blocks off, open over it; or null. */
    @Nullable
    private static BlockPos onMain(ServerLevel level, long seed, ServerPlayer p, RandomSource rng) {
        for (int tries = 0; tries < 4; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, d = 16 + rng.nextDouble() * 24;
            int[] roof = Mains.nearestRoof(seed, p.getBlockX() + (int) (Math.cos(a) * d), p.getBlockZ() + (int) (Math.sin(a) * d), 12);
            if (roof == null) continue;
            BlockPos at = new BlockPos(roof[0], roof[1], roof[2]);
            if (stands(level, at) && at.distSqr(p.blockPosition()) >= 12 * 12) return at;
        }
        return null;
    }

    /** A spot on a floor of the hall, not within 8 blocks of the player; or null. */
    @Nullable
    private static BlockPos inHall(ServerLevel level, ValveHalls.Hall h, ServerPlayer p, RandomSource rng) {
        for (int tries = 0; tries < 6; tries++) {
            int k = rng.nextInt(h.rooms());
            int a = rng.nextInt(9) - 4, b = rng.nextInt(9) - 4;
            BlockPos at = new BlockPos(h.bx(a, b), h.floor(k) + 1, h.bz(a, b));
            if (stands(level, at) && at.distSqr(p.blockPosition()) >= 8 * 8) return at;
        }
        return null;
    }

    private static boolean stands(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) return false;
        BlockState below = level.getBlockState(at.below());
        return level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && level.getBlockState(at.above(2)).isAir()
                && below.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP);
    }

    /** A Stoker at {@code at}. */
    @Nullable
    public static Facsimile stoker(ServerLevel level, BlockPos at, long seed) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.makeStoker(seed);
        if (!level.noCollision(f)) {
            f.discard();
            return null;
        }
        level.addFreshEntity(f);
        return f;
    }

    /** A pipework mimic hidden at or round {@code at}, already in its disguise; null if no plant disguise fits there. */
    @Nullable
    public static MimicFacsimile mimic(ServerLevel level, BlockPos at) {
        MimicFacsimile m = ModEntities.MIMIC_FACSIMILE.get().create(level);
        if (m == null) return null;
        m.growInPlant();
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.NATURAL, null, null);
        if (!m.disguised()) {
            m.discard();
            return null;
        }
        level.addFreshEntity(m);
        return m;
    }

    /**
     * A calm Stoker's work: it walks to a piece of plant near it and works at it a while, the clank of it carrying.
     * Nobody tells you what they're doing; you hear it.
     */
    public static final class WorkGoal extends Goal {
        private final Facsimile f;
        @Nullable
        private BlockPos at;
        private int left;

        public WorkGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!f.isStoker() || !f.calmStoker() || f.getTarget() != null || f.getRandom().nextInt(80) != 0) return false;
            at = find();
            return at != null;
        }

        @Override
        public boolean canContinueToUse() {
            return at != null && left > 0 && f.calmStoker() && f.getTarget() == null && plant(f.level().getBlockState(at));
        }

        @Override
        public void start() {
            left = 160 + f.getRandom().nextInt(160);
            f.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.8);
        }

        @Override
        public void stop() {
            at = null;
            f.getNavigation().stop();
        }

        @Override
        public void tick() {
            left--;
            Vec3 c = Vec3.atCenterOf(at);
            f.getLookControl().setLookAt(c.x, c.y, c.z);
            if (f.distanceToSqr(c) > 3.2 * 3.2) {
                if (f.getNavigation().isDone()) f.getNavigation().moveTo(c.x, at.getY(), c.z, 0.8);
                return;
            }
            f.getNavigation().stop();
            if (left % 24 == 0) {
                f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                f.level().playSound(null, at, f.getRandom().nextInt(3) == 0 ? com.jams.relicforge.secret.BuildingSounds.SETTLE : com.jams.relicforge.secret.BuildingSounds.HATCH,
                        SoundSource.HOSTILE, 0.35f, 0.55f + f.getRandom().nextFloat() * 0.3f);
            }
        }

        /** A piece of plant within 10 blocks, by a few looks. */
        @Nullable
        private BlockPos find() {
            BlockPos home = f.blockPosition();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int tries = 0; tries < 16; tries++) {
                m.set(home.getX() + f.getRandom().nextInt(21) - 10, home.getY() + f.getRandom().nextInt(7) - 3, home.getZ() + f.getRandom().nextInt(21) - 10);
                if (!f.level().isLoaded(m)) continue;
                BlockState s = f.level().getBlockState(m);
                if (plant(s) && !s.is(PlenumRegistry.PLATE.get())) return m.immutable();
            }
            return null;
        }
    }
}
