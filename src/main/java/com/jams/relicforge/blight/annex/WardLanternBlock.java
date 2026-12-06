package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.Aspect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * A Ward Lantern (part 5, section 7.5; step 2): set down in the Annex, it makes a bubble the Annex ignores for two
 * minutes (no creatures come in, nothing you build there is taken, and nothing prints for you while you're in it): time
 * to bandage, sort the haul and plan. One per region at a time; it burns out and is gone. Anywhere else it's a lamp.
 */
public class WardLanternBlock extends LanternBlock {
    public WardLanternBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel sl && sl.dimension().equals(Breaches.ANNEX))
            Breaches.of(sl.getServer()).light(sl, pos, placer instanceof ServerPlayer p ? p : null, stack);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.dimension().equals(Breaches.ANNEX)) return;
        int c = Aspect.ANNEX.colour;
        // The bubble's edge, a few motes at a time.
        for (int i = 0; i < 3; i++) {
            double a = random.nextDouble() * Math.PI * 2, b = Math.acos(random.nextDouble() * 2 - 1);
            double r = com.jams.relicforge.core.blight.annex.AnnexRules.LANTERN_RADIUS;
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RING, SceneLook.MILL_SPARK, new Vec3(pos.getX() + 0.5 + r * Math.sin(b) * Math.cos(a), pos.getY() + 0.5 + Math.abs(r * Math.cos(b)), pos.getZ() + 0.5 + r * Math.sin(b) * Math.sin(a)), new Vec3(pos.getX() + 0.5 + r * Math.sin(b) * Math.cos(a), pos.getY() + 0.5 + Math.abs(r * Math.cos(b)), pos.getZ() + 0.5 + r * Math.sin(b) * Math.sin(a)).add((0) * 12, (0) * 12, (0) * 12), 0.3f, 1); // was dust
        }
        if (random.nextInt(3) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.MILL_SPARK, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was SOUL_FIRE_FLAME
    }
}
