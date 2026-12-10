package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreGait;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PiglinModel;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gore: skeletons and piglins pose their arms after the humanoid pass; a hurt arm takes over again after them. */
@Mixin(value = {SkeletonModel.class, PiglinModel.class}, remap = false)
public abstract class GoreArmsMixin {
    @Inject(method = {"setupAnim(Lnet/minecraft/world/entity/Mob;FFFFF)V", "m_6973_(Lnet/minecraft/world/entity/Mob;FFFFF)V"},
            at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$goreArms(Mob entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
                                     float headPitch, CallbackInfo ci) {
        GoreGait.arms((HumanoidModel<?>) (Object) this, entity, ageInTicks);
    }
}
