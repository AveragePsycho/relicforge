package com.jams.relicforge.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Plan 07 (block feel): turns and mirrors every direction and axis property a state has, for blocks that declare their
 * own facing on a plain Block, so a structure or schematic turned on placing turns them with it (as vanilla's
 * directional blocks already do). Two halves that point at each other still do after a turn: both turn the same way.
 */
public final class Turn {
    private Turn() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.NONE) return state;
        for (Property<?> p : state.getProperties()) {
            if (p.getValueClass() == Direction.class) {
                Direction d = (Direction) state.getValue(p);
                Direction to = rotation.rotate(d);
                if (p.getPossibleValues().contains(to)) state = state.setValue((Property) p, to);
            } else if (p.getValueClass() == Direction.Axis.class && rotation != Rotation.CLOCKWISE_180) {
                Direction.Axis a = (Direction.Axis) state.getValue(p);
                Direction.Axis to = a == Direction.Axis.X ? Direction.Axis.Z : a == Direction.Axis.Z ? Direction.Axis.X : a;
                if (p.getPossibleValues().contains(to)) state = state.setValue((Property) p, to);
            }
        }
        return state;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        for (Property<?> p : state.getProperties()) {
            if (p.getValueClass() == Direction.class) {
                Direction to = mirror.mirror((Direction) state.getValue(p));
                if (p.getPossibleValues().contains(to)) state = state.setValue((Property) p, to);
            }
        }
        return state;
    }
}
