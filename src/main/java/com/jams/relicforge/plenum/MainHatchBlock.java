package com.jams.relicforge.plenum;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/**
 * A hatch in a Main's roof (design 3.1): a heavy trapdoor that opens by hand, into the hollow. Open, the Main's breath
 * comes up through it. A ring of frame blocks round one is a Plenum Tap (core.rune.works.Shapes.tap), which is how
 * WorksTerrain knows it: a TrapDoorBlock reads as a grate, and this one is also a hatch.
 */
public class MainHatchBlock extends TrapDoorBlock {
    /** Iron's sounds, but a hand opens it. */
    public static final BlockSetType MAINSTEEL = BlockSetType.register(new BlockSetType("relicforge_mainsteel", true, SoundType.NETHERITE_BLOCK,
            com.jams.relicforge.secret.BuildingSounds.HATCH, com.jams.relicforge.secret.BuildingSounds.HATCH, com.jams.relicforge.secret.BuildingSounds.HATCH, com.jams.relicforge.secret.BuildingSounds.HATCH,
            SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON, SoundEvents.STONE_BUTTON_CLICK_OFF,
            SoundEvents.STONE_BUTTON_CLICK_ON));

    public MainHatchBlock(Properties properties) {
        super(properties, MAINSTEEL);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource rng) {
        if (!state.getValue(OPEN) || rng.nextInt(6) != 0) return;
        double x = pos.getX() + 0.2 + rng.nextDouble() * 0.6, z = pos.getZ() + 0.2 + rng.nextDouble() * 0.6;
        com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(x, pos.getY() + 0.9, z), new Vec3(x, pos.getY() + 0.9, z).add((0) * 12, (0.08 + rng.nextDouble() * 0.06) * 12, (0) * 12), 0.3f, 1); // was CLOUD
        if (rng.nextInt(40) == 0) level.playLocalSound(pos, com.jams.relicforge.secret.BuildingSounds.STEAM, net.minecraft.sounds.SoundSource.BLOCKS, 0.25f, 0.6f, false);
    }
}
