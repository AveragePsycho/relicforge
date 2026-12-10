package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreCorpses;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gore impact pass step 5: a creature whose body is kept (GoreCorpses) doesn't vanish in vanilla's puff of smoke when
 * the server takes it away (entity event 60); it lies there and sinks. Named twice, Mojang and SRG (handleEntityEvent
 * m_7822_), {@code remap = false}, {@code require = 0}: if it doesn't take, the puff just shows as before.
 */
@Mixin(value = LivingEntity.class, remap = false)
public abstract class GoreNoPoofMixin {
    @Inject(method = {"handleEntityEvent(B)V", "m_7822_(B)V"}, at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void relicforge$noPoof(byte id, CallbackInfo ci) {
        if (id == 60 && GoreCorpses.keeps((LivingEntity) (Object) this)) ci.cancel();
    }
}
