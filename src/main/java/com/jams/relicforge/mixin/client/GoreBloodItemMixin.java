package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreBlood;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gore impact pass step 7: a weapon that drew blood shows it (GoreBlood), in first person and in other creatures'
 * hands alike: both are drawn through ItemInHandRenderer.renderItem. Named twice, Mojang and SRG (m_269530_),
 * {@code remap = false}, {@code require = 0}: if it doesn't take, weapons just stay clean.
 */
@Mixin(value = ItemInHandRenderer.class, remap = false)
public abstract class GoreBloodItemMixin {
    @Inject(method = {
            "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_269530_(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"},
            at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$blood(LivingEntity entity, ItemStack stack, ItemDisplayContext ctx, boolean leftHand, PoseStack pose,
                                  MultiBufferSource buffers, int light, CallbackInfo ci) {
        GoreBlood.drawOn(entity, stack, ctx, leftHand, pose, buffers, light);
    }
}
