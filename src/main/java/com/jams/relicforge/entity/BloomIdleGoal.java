package com.jams.relicforge.entity;

import com.jams.relicforge.core.horde.IdleLife;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * What a full Bloomed does with no prey (I3-I6 A): the same activities its horde agent had, picked from its seed and the
 * clock ({@link IdleLife}), so a body keeps on doing what it was doing as it crosses between the crowd and the world.
 * Standing (sways, the odd look round), shuffling a step or two, wandering to a spot and back, milling along with others
 * near it at night, leaning on a wall. A player in sight it only turns its head to; a restless one takes a few steps
 * toward them. It wakes (hunts) by the usual senses, not here.
 */
final class BloomIdleGoal extends Goal {
    private final BloomedFacsimile f;
    private double homeX, homeZ;
    private long window = Long.MIN_VALUE;
    private int next;
    private Player watched;
    private int watchCheck;
    private Vec3 crowd;

    BloomIdleGoal(BloomedFacsimile f) {
        this.f = f;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return f.getTarget() == null && !f.isPassenger() && !f.isPuppet() && !f.isInWater();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        homeX = f.getX();
        homeZ = f.getZ();
        next = 0;
    }

    @Override
    public void stop() {
        f.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(f.level() instanceof ServerLevel level)) return;
        long seed = f.bodySeed(), time = level.getGameTime();
        int stage = f.kind().stage();
        byte act = IdleLife.activity(seed, time, com.jams.relicforge.horde.HordeService.night(level), stage);
        long w = IdleLife.windowAt(seed, time);
        if (w != window) {
            // A new stretch: what it does next starts from where it stands now.
            window = w;
            homeX = f.getX();
            homeZ = f.getZ();
            next = 0;
        }
        double restless = IdleLife.restless(seed);
        if (--watchCheck <= 0) {
            watchCheck = 20;
            Player p = level.getNearestPlayer(f, 32);
            watched = p != null && !p.isSpectator() && !p.isCreative() && f.hasLineOfSight(p) ? p : null;
        }
        if (watched != null) {
            // Something moving out there: the head turns to it; a restless one shuffles closer, slowly.
            f.getLookControl().setLookAt(watched, 10f, 30f);
            if (restless > 0.6 && --next <= 0) {
                next = 80 + (int) ((1 - restless) * 120);
                Vec3 to = watched.position().subtract(f.position());
                double d = to.horizontalDistance();
                if (d > 8) {
                    Vec3 step = f.position().add(to.scale(Math.min(4, d - 6) / d));
                    f.getNavigation().moveTo(step.x, step.y, step.z, 0.5);
                }
            }
            return;
        }
        if (--next > 0) return;
        switch (act) {
            case IdleLife.STAND -> {
                f.getNavigation().stop();
                // The odd slow look round.
                if (f.getRandom().nextInt(3) == 0) {
                    double a = f.getRandom().nextDouble() * Math.PI * 2;
                    f.getLookControl().setLookAt(f.getX() + Math.cos(a) * 6, f.getEyeY() - 0.5, f.getZ() + Math.sin(a) * 6, 6f, 20f);
                }
                next = 40 + f.getRandom().nextInt(60);
            }
            case IdleLife.SHUFFLE -> {
                int step = IdleLife.shuffleStep(seed, time);
                if (step != 0) {
                    double a = Math.toRadians(f.getYRot() + 90) + (f.getRandom().nextDouble() - 0.5) * 1.2;
                    double d = 1 + f.getRandom().nextDouble() * 1.5;
                    f.getNavigation().moveTo(f.getX() + Math.cos(a) * d * step, f.getY(), f.getZ() + Math.sin(a) * d * step, 0.45);
                } else f.getNavigation().stop();
                next = 50;
            }
            case IdleLife.WANDER -> {
                double[] g = IdleLife.goal(seed, w);
                double gx = homeX + g[0] * (0.5 + restless * 0.5), gz = homeZ + g[1] * (0.5 + restless * 0.5);
                if (f.distanceToSqr(gx, f.getY(), gz) > 4 && f.getNavigation().isDone()) {
                    BlockPos at = BlockPos.containing(gx, f.getY(), gz);
                    if (!f.getNavigation().moveTo(gx, ground(level, at), gz, 0.5)) {
                        Vec3 near = net.minecraft.world.entity.ai.util.LandRandomPos.getPosTowards(f, 10, 4, new Vec3(gx, f.getY(), gz));
                        if (near != null) f.getNavigation().moveTo(near.x, near.y, near.z, 0.5);
                    }
                }
                next = 60;
            }
            case IdleLife.MILL -> {
                // Drifting with the others round it, all one way for a while, closing up as they go.
                int rx = Math.floorDiv((int) f.getX(), IdleLife.REGION), rz = Math.floorDiv((int) f.getZ(), IdleLife.REGION);
                double a = IdleLife.groupHeading(rx, rz, time);
                double tx = f.getX() + Math.cos(a) * 5, tz = f.getZ() + Math.sin(a) * 5;
                crowd = centroid(level);
                if (crowd != null) {
                    tx += (crowd.x - f.getX()) * 0.4;
                    tz += (crowd.z - f.getZ()) * 0.4;
                }
                f.getNavigation().moveTo(tx, f.getY(), tz, 0.55);
                next = 40 + f.getRandom().nextInt(20);
            }
            case IdleLife.LEAN -> {
                // Slumped against a wall: find one beside it, or a spot by one close by.
                net.minecraft.core.Direction wall = wallBeside(level, f.blockPosition());
                if (wall != null) {
                    f.getNavigation().stop();
                    BlockPos b = f.blockPosition().relative(wall);
                    f.getLookControl().setLookAt(b.getX() + 0.5, f.getEyeY() - 0.3, b.getZ() + 0.5, 10f, 30f);
                    next = 10;
                } else {
                    BlockPos spot = wallSpot(level);
                    if (spot != null) f.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.45);
                    next = 60;
                }
            }
            default -> next = 40;
        }
    }

    private static double ground(ServerLevel level, BlockPos at) {
        BlockPos.MutableBlockPos m = at.mutable();
        for (int k = 0; k < 6 && level.isEmptyBlock(m.below()); k++) m.move(0, -1, 0);
        return m.getY();
    }

    /** The middle of the other Bloomed within 12 blocks, or null. */
    private Vec3 centroid(ServerLevel level) {
        java.util.List<BloomedFacsimile> near = level.getEntitiesOfClass(BloomedFacsimile.class, f.getBoundingBox().inflate(12, 4, 12),
                o -> o != f && o.isAlive());
        if (near.isEmpty()) return null;
        double x = 0, z = 0;
        for (BloomedFacsimile o : near) { x += o.getX(); z += o.getZ(); }
        return new Vec3(x / near.size(), f.getY(), z / near.size());
    }

    /** A solid block at chest height beside {@code p} (that it could lean on), or null. */
    private static net.minecraft.core.Direction wallBeside(ServerLevel level, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos b = p.relative(d).above();
            if (level.getBlockState(b).isCollisionShapeFullBlock(level, b)) return d;
        }
        return null;
    }

    /** A free stand by a wall within 6 blocks, or null. */
    private BlockPos wallSpot(ServerLevel level) {
        BlockPos at = f.blockPosition();
        for (int k = 0; k < 12; k++) {
            BlockPos p = at.offset(f.getRandom().nextInt(13) - 6, f.getRandom().nextInt(3) - 1, f.getRandom().nextInt(13) - 6);
            if (!level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())) continue;
            if (level.isEmptyBlock(p.below())) continue;
            if (wallBeside(level, p) != null) return p;
        }
        return null;
    }
}
