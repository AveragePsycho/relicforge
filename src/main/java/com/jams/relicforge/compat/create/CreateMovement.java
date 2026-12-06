package com.jams.relicforge.compat.create;

import com.jams.relicforge.rune.CarvingMoves;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import net.minecraft.server.level.ServerLevel;

/**
 * Which carved blocks a contraption may take (design C4 A). Carved blocks ride along, their carvings carried by
 * {@code mixin/compat/CreateContraptionCarvingsMixin} ({@link CarvingMoves}); what is tied to a fixed place (grand works,
 * Anchors, writs) refuses, and Create outlines the block that held the contraption back, which is the tell.
 * <p>
 * Unbreakable blocks (the Backrooms, Vaults, Annex, arenas) need nothing here: Create already refuses any block that
 * can't be broken.
 */
final class CreateMovement {
    private CreateMovement() {}

    static void register() {
        BlockMovementChecks.registerMovementAllowedCheck((state, level, pos) ->
                level instanceof ServerLevel sl && CarvingMoves.pinned(sl, pos) ? CheckResult.FAIL : CheckResult.PASS);
    }
}
