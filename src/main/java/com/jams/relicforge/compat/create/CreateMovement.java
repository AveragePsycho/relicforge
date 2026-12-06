package com.jams.relicforge.compat.create;

import com.jams.relicforge.rune.InscriptionData;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import net.minecraft.server.level.ServerLevel;

/**
 * Step A of the Create design: a carved block never joins a contraption. Carvings are kept by world position
 * ({@link InscriptionData}), not on the block, so a carved block lifted by a bearing or piston would leave its carving
 * behind on whatever took its place. Refusing the block stops the contraption assembling, and Create outlines the
 * block that held it back, which is the tell.
 * <p>
 * Unbreakable blocks (the Backrooms, Vaults, Annex, arenas) need nothing here: Create already refuses any block that
 * can't be broken.
 */
final class CreateMovement {
    private CreateMovement() {}

    static void register() {
        BlockMovementChecks.registerMovementAllowedCheck((state, level, pos) ->
                level instanceof ServerLevel sl && InscriptionData.get(sl).carved(pos) ? CheckResult.FAIL : CheckResult.PASS);
    }
}
