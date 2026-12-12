package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreAim;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gore precise aiming (Jams 2026-12-11): after the game picks what the crosshair is on, creatures with a body plan are
 * picked again by their limbs as drawn ({@link GoreAim}). Mojang + SRG names (pick m_109087_), {@code remap = false},
 * {@code require = 0}: if it doesn't take, aiming is the game's own box pick.
 */
@Mixin(value = net.minecraft.client.renderer.GameRenderer.class, remap = false)
public abstract class GoreAimMixin {
    @Inject(method = {"pick(F)V", "m_109087_(F)V"}, at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$goreAim(float partial, CallbackInfo ci) {
        GoreAim.afterPick(partial);
    }
}
