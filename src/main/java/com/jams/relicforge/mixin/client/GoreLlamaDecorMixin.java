package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreBodies;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Gore (Jams playtest 2026-12-10: sheep wool out of step with the body): A llama's carpet draws its own copy of the
 * body, posed by its own setupAnim. Right after that, the copy gets the same wounds as the body
 * ({@link GoreBodies#layer}): lost parts hidden or cut to a stub, broken legs and head posed the same. Mojang + SRG
 * names (render m_6494_, setupAnim m_6973_), {@code remap = false}, {@code require = 0}, as GoreAnyGaitMixin.
 */
@Mixin(value = net.minecraft.client.renderer.entity.layers.LlamaDecorLayer.class, remap = false)
public abstract class GoreLlamaDecorMixin {
    @Redirect(method = {"render", "m_6494_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/LlamaModel;setupAnim(Lnet/minecraft/world/entity/animal/horse/AbstractChestedHorse;FFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void relicforge$gore(net.minecraft.client.model.LlamaModel model, net.minecraft.world.entity.animal.horse.AbstractChestedHorse e, float swing, float amount, float age, float yaw, float pitch) {
        model.setupAnim(e, swing, amount, age, yaw, pitch);
        GoreBodies.layer(model, e, age);
    }

    @Redirect(method = {"render", "m_6494_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/LlamaModel;m_6973_(Lnet/minecraft/world/entity/animal/horse/AbstractChestedHorse;FFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void relicforge$goreSrg(net.minecraft.client.model.LlamaModel model, net.minecraft.world.entity.animal.horse.AbstractChestedHorse e, float swing, float amount, float age, float yaw, float pitch) {
        relicforge$gore(model, e, swing, amount, age, yaw, pitch);
    }

    /** Then the copy's carved parts, holed like the body's, in this layer's own texture ({@link GoreBodies#cover}). */
    @Redirect(method = {"render", "m_6494_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/LlamaModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void relicforge$cover(net.minecraft.client.model.LlamaModel model, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc,
                                    int light, int overlay, float r, float g, float b, float a) {
        model.renderToBuffer(pose, vc, light, overlay, r, g, b, a);
        GoreBodies.cover(model, pose, vc, light, overlay, r, g, b);
    }

    @Redirect(method = {"render", "m_6494_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/LlamaModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void relicforge$coverSrg(net.minecraft.client.model.LlamaModel model, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc,
                                       int light, int overlay, float r, float g, float b, float a) {
        relicforge$cover(model, pose, vc, light, overlay, r, g, b, a);
    }
}
