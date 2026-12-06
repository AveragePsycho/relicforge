package com.simibubi.create.api.contraption;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Stand-in for Create's BlockMovementChecks (src/createapi/README.md): only what compat/create calls. */
public class BlockMovementChecks {
    public static void registerMovementAllowedCheck(MovementAllowedCheck check) {
        throw new UnsupportedOperationException("stand-in");
    }

    @FunctionalInterface
    public interface MovementAllowedCheck {
        CheckResult isMovementAllowed(BlockState state, Level world, BlockPos pos);
    }

    public enum CheckResult {
        SUCCESS, FAIL, PASS
    }
}
