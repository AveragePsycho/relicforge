package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreGait;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gore (2026-12-10): pose layers for any model that isn't a humanoid (animals, spiders, golems...). Right after the
 * renderer has run the model's own setupAnim, and before it draws, the wounded legs and head take over and the whole
 * figure leans for its gait ({@link GoreGait#anyModel}): one hook for every model, no per-mob mixin. Named twice,
 * Mojang and SRG (render m_7392_, setupAnim m_6973_, MCPConfig 1.20.1 joined.tsrg), {@code remap = false},
 * {@code require = 0}, as HurtTintMixin: if it doesn't take, wounded animals walk as they always did.
 */
@Mixin(value = LivingEntityRenderer.class, remap = false)
public abstract class GoreAnyGaitMixin {
    @Inject(method = {"render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_7392_(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"},
            at = @At(value = "INVOKE", shift = At.Shift.AFTER, remap = false,
                    target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"),
            require = 0, remap = false)
    private void relicforge$goreGait(LivingEntity entity, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light,
                                     CallbackInfo ci) {
        GoreGait.anyModel(((LivingEntityRenderer<?, ?>) (Object) this).getModel(), entity, partialTicks, pose);
    }

    @Inject(method = {"render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_7392_(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"},
            at = @At(value = "INVOKE", shift = At.Shift.AFTER, remap = false,
                    target = "Lnet/minecraft/client/model/EntityModel;m_6973_(Lnet/minecraft/world/entity/Entity;FFFFF)V"),
            require = 0, remap = false)
    private void relicforge$goreGaitSrg(LivingEntity entity, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light,
                                        CallbackInfo ci) {
        GoreGait.anyModel(((LivingEntityRenderer<?, ?>) (Object) this).getModel(), entity, partialTicks, pose);
    }
}
