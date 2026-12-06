package com.simibubi.create.content.contraptions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Stand-in for the offline compile check only (see README.md): the parts of Create's transform Relicforge calls. */
public class StructureTransform {
    public BlockPos apply(BlockPos localPos) {
        return localPos;
    }

    public Direction mirrorFacing(Direction facing) {
        return facing;
    }

    public Direction rotateFacing(Direction facing) {
        return facing;
    }
}
