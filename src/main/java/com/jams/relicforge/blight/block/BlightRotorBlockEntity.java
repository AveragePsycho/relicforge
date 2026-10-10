package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A rotor's block entity: it holds nothing; it is there so the ring can be drawn turning (client RotorRenderer). */
public class BlightRotorBlockEntity extends BlockEntity {
    public BlightRotorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_ROTOR.get(), pos, state);
    }

    /**
     * Which way it turns: +1 or -1, from the parity of its position across its axis, so rotors side by side turn
     * opposite ways and read as meshing, and rotors on one axle turn together.
     */
    public static int sense(BlockPos pos, net.minecraft.core.Direction.Axis axis) {
        int across = switch (axis) {
            case X -> pos.getY() + pos.getZ();
            case Y -> pos.getX() + pos.getZ();
            case Z -> pos.getX() + pos.getY();
        };
        return (across & 1) == 0 ? 1 : -1;
    }
}
