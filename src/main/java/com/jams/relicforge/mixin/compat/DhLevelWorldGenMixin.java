package com.jams.relicforge.mixin.compat;

import com.jams.relicforge.compat.DistantHorizonsCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Distant Horizons asks each of its levels every tick whether to run distant generation there ({@code shouldDoWorldGen},
 * a per-level switch DH's API doesn't offer). In the Backrooms levels the answer is no unless the server config says
 * otherwise ({@link DistantHorizonsCompat#generationOff}). The server-side level covers single player and DH running
 * on a server; the client level covers a client asking a DH server for far terrain. Only applies when DH is installed
 * ({@code @Pseudo}); checked against DH 3.3.3, where these core classes are shared by both loaders (no {@code _forge}).
 */
@Pseudo
@Mixin(targets = {
        "com.seibel.distanthorizons.core.level.AbstractDhServerLevel",
        "com.seibel.distanthorizons.core.level.DhClientLevel"
}, remap = false)
public abstract class DhLevelWorldGenMixin {
    @Inject(method = "shouldDoWorldGen", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void relicforge$noBackroomsGen(CallbackInfoReturnable<Boolean> cir) {
        if (DistantHorizonsCompat.generationOff(this)) cir.setReturnValue(false);
    }
}
