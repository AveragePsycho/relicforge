package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreGait;
import net.minecraft.client.model.DrownedModel;
import net.minecraft.client.model.ZombieVillagerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gore: drowned and zombie villagers pose their arms after the humanoid pass; a hurt arm takes over again after that. */
@Mixin(value = {DrownedModel.class, ZombieVillagerModel.class}, remap = false)
public abstract class GoreZombieKinMixin {
    @Inject(method = {"setupAnim(Lnet/minecraft/world/entity/monster/Zombie;FFFFF)V", "m_6973_(Lnet/minecraft/world/entity/monster/Zombie;FFFFF)V"},
            at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$goreArms(Zombie entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
                                     float headPitch, CallbackInfo ci) {
        GoreGait.arms((HumanoidModel<?>) (Object) this, entity, ageInTicks);
    }
}
