package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.juice.HurtTint;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pain (2026-12-06): a creature hurt by relic damage flashes in the element's colour instead of vanilla's red
 * ({@link HurtTint}). Every target is named twice, the Mojang name for the development run and the SRG name the game
 * uses once built (checked against MCPConfig 1.20.1's joined.tsrg: getOverlayCoords m_115338_, render m_7392_,
 * renderToBuffer m_7695_), with {@code remap = false} and {@code require = 0}: Relicforge builds without a mixin refmap,
 * and a name that doesn't match is skipped rather than stopping the game. If the colouring hooks don't take, the red
 * flash is left as it is.
 */
@Mixin(value = LivingEntityRenderer.class, remap = false)
public abstract class HurtTintMixin {
    @Inject(method = {"getOverlayCoords", "m_115338_"}, at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void relicforge$overlay(LivingEntity entity, float whiteness, CallbackInfoReturnable<Integer> cir) {
        Integer overlay = HurtTint.overlay(entity, whiteness);
        if (overlay != null) cir.setReturnValue(overlay);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 4, require = 0, remap = false)
    private float relicforge$red(float r) {
        return HurtTint.red(r);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 4, require = 0, remap = false)
    private float relicforge$redSrg(float r) {
        return HurtTint.red(r);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 5, require = 0, remap = false)
    private float relicforge$green(float g) {
        return HurtTint.green(g);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 5, require = 0, remap = false)
    private float relicforge$greenSrg(float g) {
        return HurtTint.green(g);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 6, require = 0, remap = false)
    private float relicforge$blue(float b) {
        return HurtTint.blue(b);
    }

    @ModifyArg(method = {"render", "m_7392_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            index = 6, require = 0, remap = false)
    private float relicforge$blueSrg(float b) {
        return HurtTint.blue(b);
    }
}
