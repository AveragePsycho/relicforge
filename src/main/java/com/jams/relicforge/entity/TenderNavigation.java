package com.jams.relicforge.entity;

import com.jams.relicforge.blight.block.BlightVentBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * A Tender's way finding (rf222): a wall climber's, with the Works' vents counted open, so it plans its way through the
 * walls where it can (it fits; nothing else does).
 */
public class TenderNavigation extends WallClimberNavigation {
    public TenderNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisited) {
        nodeEvaluator = new Nodes();
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, maxVisited);
    }

    static final class Nodes extends WalkNodeEvaluator {
        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z) {
            BlockPos p = new BlockPos(x, y, z);
            if (level.getBlockState(p).getBlock() instanceof BlightVentBlock) {
                // Walked through on its floor (a vent's always stands on one; if not, it drops through).
                BlockPos below = p.below();
                return level.getBlockState(below).getCollisionShape(level, below).isEmpty() ? BlockPathTypes.OPEN : BlockPathTypes.WALKABLE;
            }
            return super.getBlockPathType(level, x, y, z);
        }
    }
}
