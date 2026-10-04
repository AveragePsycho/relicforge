package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.Squeeze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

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
        @Override
        public void prepare(PathNavigationRegion region, Mob mob) {
            super.prepare(region, mob);
            if (mob instanceof Facsimile f) {
                Squeeze q = f.squeeze();
                if (q != null) {
                    entityWidth = Math.min(entityWidth, Mth.floor(q.width() + 1));
                    entityDepth = entityWidth;
                    entityHeight = Math.min(entityHeight, Mth.floor(q.height() + 1));
                }
            }
        }
    }
}
