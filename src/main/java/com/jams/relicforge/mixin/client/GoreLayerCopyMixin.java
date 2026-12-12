package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.gore.GoreBodies;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Gore (Jams playtest 2026-12-10): layers that draw a copy of the body through RenderLayer's shared helper (a
 * drowned's outer skin, a stray's clothes, many mods' layers) get the body's wounds as well ({@link GoreBodies#layer}):
 * missing parts gone from the copy, a carved part's cover taken off so the wound shows. Mojang + SRG names
 * (coloredCutoutModelCopyLayerRender m_117359_, setupAnim m_6973_), {@code remap = false}, {@code require = 0}.
 */
@Mixin(value = RenderLayer.class, remap = false)
public abstract class GoreLayerCopyMixin {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = {"coloredCutoutModelCopyLayerRender", "m_117359_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"), require = 0, remap = false)
    private static void relicforge$gore(net.minecraft.client.model.EntityModel model, net.minecraft.world.entity.Entity e, float swing, float amount,
                                        float age, float yaw, float pitch) {
        model.setupAnim(e, swing, amount, age, yaw, pitch);
        GoreBodies.layer(model, e, age);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = {"coloredCutoutModelCopyLayerRender", "m_117359_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;m_6973_(Lnet/minecraft/world/entity/Entity;FFFFF)V"), require = 0, remap = false)
    private static void relicforge$goreSrg(net.minecraft.client.model.EntityModel model, net.minecraft.world.entity.Entity e, float swing, float amount,
                                           float age, float yaw, float pitch) {
        relicforge$gore(model, e, swing, amount, age, yaw, pitch);
    }

    /** Then the copy's carved parts, holed like the body's, in this layer's own texture ({@link GoreBodies#cover}). */
    @Redirect(method = {"renderColoredCutoutModel", "m_117376_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void relicforge$cover(net.minecraft.client.model.EntityModel model, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc,
                                    int light, int overlay, float r, float g, float b, float a) {
        model.renderToBuffer(pose, vc, light, overlay, r, g, b, a);
        GoreBodies.cover(model, pose, vc, light, overlay, r, g, b);
    }

    @Redirect(method = {"renderColoredCutoutModel", "m_117376_"}, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/client/model/EntityModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"), require = 0, remap = false)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void relicforge$coverSrg(net.minecraft.client.model.EntityModel model, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc,
                                       int light, int overlay, float r, float g, float b, float a) {
        relicforge$cover(model, pose, vc, light, overlay, r, g, b, a);
    }
}
