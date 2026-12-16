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
 * near it at night, leaning on a wall; or, having heard something, going to see (N1). Noticing players is
 * {@link BloomSenseGoal}'s work.
 */
final class BloomIdleGoal extends Goal {
    private final BloomedFacsimile f;
    private double homeX, homeZ;
    private long window = Long.MIN_VALUE;
    private int next;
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
        double[] ap = f.alertPoint();
        if (ap != null) {
            // Heard something (N1): to the spot, then poking about round it until it gives up.
            if (--next > 0) return;
            double dx = ap[0] - f.getX(), dz = ap[1] - f.getZ();
            boolean searching = dx * dx + dz * dz < 9 || time - f.alertStart > 600;
            if (!searching) {
                f.getNavigation().moveTo(ap[0], f.getY(), ap[1], 0.7);
                next = 20;
            } else {
                double a = f.getRandom().nextDouble() * Math.PI * 2, r = 2 + f.getRandom().nextDouble() * 5;
                f.getNavigation().moveTo(ap[0] + Math.cos(a) * r, f.getY(), ap[1] + Math.sin(a) * r, 0.5);
                next = 50 + f.getRandom().nextInt(30);
            }
            return;
        }
        // (Noticing players is the senses' work: BloomSenseGoal turns its head over the suspicion beat.)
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
