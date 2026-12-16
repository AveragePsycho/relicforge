package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.Squeeze;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;

/**
 * A Facsimile's way about on foot: paths found at its squeezed size (core.facsimile.Squeeze), so
 * a gap its torso fits through is a way through. It squeezes down to take it (Facsimile#tickSqueeze).
 */
final class SqueezeNavigation extends GroundPathNavigation {
    SqueezeNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        nodeEvaluator = new Nodes();
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, maxVisitedNodes);
    }

    /** The same for a climber (it goes up walls, as a spider does, and through gaps its torso fits). */
    static final class Climbing extends WallClimberNavigation {
        Climbing(Mob mob, Level level) {
            super(mob, level);
        }

        @Override
        protected PathFinder createPathFinder(int maxVisitedNodes) {
            nodeEvaluator = new Nodes();
            nodeEvaluator.setCanPassDoors(true);
            return new PathFinder(nodeEvaluator, maxVisitedNodes);
        }
    }

    /** Walking nodes, with the room each needs taken from its squeezed size rather than its hitbox. */
    static final class Nodes extends WalkNodeEvaluator {
        /** A hunting Bloomed in a Bloom city: weak blocks (glass, wooden doors) are a way through it bashes open. */
        private boolean breach;
        @javax.annotation.Nullable
        private net.minecraft.server.level.ServerLevel breachLevel;

        @Override
        public void prepare(PathNavigationRegion region, Mob mob) {
            super.prepare(region, mob);
            breachLevel = com.jams.relicforge.bloom.BloomBreach.paths(mob);
            breach = breachLevel != null;
            if (mob instanceof Facsimile f) {
                Squeeze q = f.squeeze();
                if (q != null) {
                    entityWidth = Math.min(entityWidth, Mth.floor(q.width() + 1));
                    entityDepth = entityWidth;
                    entityHeight = Math.min(entityHeight, Mth.floor(q.height() + 1));
                }
            }
        }

        @Override
        public BlockPathTypes getBlockPathType(net.minecraft.world.level.BlockGetter level, int x, int y, int z) {
            BlockPathTypes t = super.getBlockPathType(level, x, y, z);
            if (!breach || breachLevel == null || mob.getPathfindingMalus(t) >= 0) return t;
            return com.jams.relicforge.bloom.BloomBreach.breakable(breachLevel, level.getBlockState(new BlockPos(x, y, z)), new BlockPos(x, y, z))
                    ? BlockPathTypes.BREACH : t;
        }

        /**
         * Minecraft only lets a mob step up into a spot if its whole hitbox, standing, has room over the
         * spot it steps from: so a window a step up in a wall was never a way through for anything tall.
         * Squeezed, it only needs room for its torso there.
         */
        @Override
        protected Node findAcceptedNode(int x, int y, int z, int jump, double floor, Direction dir, BlockPathTypes from) {
            Node node = super.findAcceptedNode(x, y, z, jump, floor, dir, from);
            if ((node != null && node.costMalus >= 0) || jump <= 0 || !(mob instanceof Facsimile f)) return node;
            Squeeze q = f.squeeze();
            if (q == null || getCachedBlockType(mob, x, y, z) != BlockPathTypes.BLOCKED) return node;
            Node up = super.findAcceptedNode(x, y + 1, z, jump - 1, floor, dir, from);
            if (up == null || up.costMalus < 0 || (up.type != BlockPathTypes.OPEN && up.type != BlockPathTypes.WALKABLE)) return node;
            double cx = x - dir.getStepX() + 0.5, cz = z - dir.getStepZ() + 0.5, r = q.width() / 2;
            double base = getFloorLevel(new BlockPos(up.x, up.y, up.z));
            AABB room = new AABB(cx - r, base + 0.001, cz - r, cx + r, base + q.height() - 0.002, cz + r);
            return mob.level().noCollision(mob, room) ? up : node;
        }
    }
}
