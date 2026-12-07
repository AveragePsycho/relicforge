package com.jams.relicforge.compat.create;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** What the client side of the Create integration reads from {@link CreateKinetics} (which keeps its parts package-private). */
public final class CreateKineticsAccess {
    private CreateKineticsAccess() {}

    public static BlockEntityType<GovernorShaftBlockEntity> governorShaft() {
        return CreateKinetics.GOVERNOR_SHAFT_BE.get();
    }

    public static BlockState shaft(Direction.Axis axis) {
        return CreateKinetics.shaft(axis);
    }
}
