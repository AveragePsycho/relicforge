package com.jams.relicforge.client.workshop;

import com.jams.relicforge.block.StationTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/**
 * The tier's item floating over an upgraded Hearth or Resonance Altar: a flat diamond (Tempered) or
 * netherite ingot (Resonant) bobbing above the block, full-bright. Within {@link #FACE_RANGE} blocks it
 * turns to face the player; further off it slowly spins. The other stations show an emblem instead
 * (tools/gen_station_tiers.py).
 */
public class StationGemRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private static final Set<String> FLOATING = Set.of("relic_forge", "resonance_altar");
    private static final double FACE_RANGE = 7;

    private final net.minecraft.client.renderer.entity.ItemRenderer items;

    public StationGemRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    @Override
    public void render(T be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.hasProperty(StationTier.PROPERTY) || be.getLevel() == null) return;
        StationTier tier = state.getValue(StationTier.PROPERTY);
        if (tier == StationTier.CRUDE || !FLOATING.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath())) return;
        ItemStack stack = new ItemStack(tier == StationTier.TEMPERED ? Items.DIAMOND : Items.NETHERITE_INGOT);
        float t = (be.getLevel().getGameTime() % 24000L) + partialTick;
        var pos = be.getBlockPos();
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dx = eye.x - (pos.getX() + 0.5), dy = eye.y - (pos.getY() + 1.4), dz = eye.z - (pos.getZ() + 0.5);
        float yaw = dx * dx + dy * dy + dz * dz <= FACE_RANGE * FACE_RANGE
                ? (float) Math.toDegrees(Math.atan2(dx, dz)) : (t * 2f) % 360;
        pose.pushPose();
        pose.translate(0.5, 1.4 + Math.sin(t * 0.1) * 0.06, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.scale(0.5f, 0.5f, 0.5f);
        items.renderStatic(stack, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                pose, buffers, be.getLevel(), (int) pos.asLong());
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
