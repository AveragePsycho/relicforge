package com.jams.relicforge.client.crowd.flywheel;

import dev.engine_room.flywheel.api.visual.Effect;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.world.level.LevelAccessor;

/**
 * The crowd's hook into Flywheel (horde rework W3): a level-wide effect whose visual only hands over the visualization
 * context. Bodies are not entities, so the crowd keeps its own instances and writes them before Flywheel's frame
 * starts. Flywheel calls {@link #visualize} and the visual's {@code delete} on its own worker threads (when the render
 * origin moves, the backend changes or the level goes), hence the volatile fields; each new context bumps
 * {@link #generation} so the backend drops instances that belonged to the old one.
 */
final class CrowdEffect implements Effect {
    final LevelAccessor level;
    private volatile VisualizationContext ctx;
    private volatile int generation;

    CrowdEffect(LevelAccessor level) {
        this.level = level;
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    /** The live context, or null before Flywheel has visualized the effect (or after it took it down). */
    VisualizationContext context() {
        return ctx;
    }

    int generation() {
        return generation;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext context, float partialTick) {
        generation++;
        ctx = context;
        return new Visual(context);
    }

    private final class Visual implements EffectVisual<CrowdEffect> {
        private final VisualizationContext mine;

        Visual(VisualizationContext mine) {
            this.mine = mine;
        }

        @Override
        public void update(float partialTick) {
        }

        @Override
        public void delete() {
            // Flywheel deletes the instances itself (it clears or drops the instancers); forget the context.
            if (ctx == mine) {
                generation++;
                ctx = null;
            }
        }
    }
}
