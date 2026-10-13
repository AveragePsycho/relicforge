package com.jams.relicforge.client;

import com.jams.relicforge.client.blight.HegemonRenderer;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.client.model.data.ModelData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Model trophy as an item (polish package 17): its plinth with the Hegemon it holds on top, turning slowly as on
 * the block (ModelRenderer), so in a hand, a slot or an item frame it shows what it is instead of an empty plinth. A
 * blank Model (no genome) is the plinth alone. The item's model is builtin/entity; the block item hands Forge
 * {@link #EXTENSIONS} from its initializeClient.
 */
public final class BlightModelItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static BlightModelItemRenderer instance;

    public static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (instance == null) {
                Minecraft mc = Minecraft.getInstance();
                instance = new BlightModelItemRenderer(mc);
            }
            return instance;
        }
    };

    /** Parsed genomes by their tag, so a stack in view isn't re-read every frame; a few dozen at most. */
    private final Map<CompoundTag, HegemonGenome> parsed = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CompoundTag, HegemonGenome> eldest) {
            return size() > 32;
        }
    };

    private BlightModelItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().renderSingleBlock(ModBlocks.BLIGHT_MODEL.get().defaultBlockState(), pose, buffers, light,
                OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        HegemonGenome g = genome(stack);
        if (g == null) return;
        float time = mc.level == null ? 0 : mc.level.getGameTime() + mc.getFrameTime();
        pose.pushPose();
        pose.translate(0.5, 0.25, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.6f));
        HegemonRenderer.model(g, pose, buffers, light, time, 0.85f);
        pose.popPose();
    }

    private HegemonGenome genome(ItemStack stack) {
        CompoundTag be = stack.getTagElement("BlockEntityTag");
        if (be == null || !be.contains("Genome")) return null;
        CompoundTag t = be.getCompound("Genome");
        HegemonGenome g = parsed.get(t);
        if (g == null && !parsed.containsKey(t)) {
            try {
                g = BlightHegemon.read(t);
            } catch (RuntimeException e) {
                g = null; // a damaged tag shows the plinth alone rather than crashing every frame
            }
            parsed.put(t.copy(), g);
        }
        return g;
    }
}
