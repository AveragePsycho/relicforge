package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreGait;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gore (2026-12-10): after a humanoid's own animation is worked out, its wounded limbs take over from it (limp,
 * drag, hop, crawl, a broken arm hanging; {@link GoreGait}). Named twice, Mojang and SRG (setupAnim m_6973_, from
 * MCPConfig 1.20.1's joined.tsrg), {@code remap = false}, {@code require = 0}, as HurtTintMixin: if it doesn't take,
 * the creature just walks as it always did.
 */
@Mixin(value = HumanoidModel.class, remap = false)
public abstract class GoreAnimMixin {
    @Inject(method = {"setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", "m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"},
            at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$gore(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
                                 float headPitch, CallbackInfo ci) {
        GoreGait.after((HumanoidModel<?>) (Object) this, entity, limbSwing, limbSwingAmount, ageInTicks);
    }
}
