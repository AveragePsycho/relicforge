package com.jams.relicforge.client.vfx;

import com.jams.relicforge.block.QuicksandBlockEntity;
import com.jams.relicforge.core.control.QuicksandRules;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.stats.StatValues;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Quicksand on the client (rf96d): each loose block drawn as the block it was, the top layer slumped
 * a little below the ground around it and heaving in a slow swell, under a wet sheen; the odd clod
 * welling up and sinking, a quiet gulp now and then. A local player jumping in it climbs.
 */
public final class Sand {
    private Sand() {}

    /** The local player inside: jumping hauls them up, faster with Might. */
    public static void inside(LivingEntity e, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (e != mc.player || mc.player.input == null || !mc.player.input.jumping) return;
        double might = StatValues.attributes(e).getOrDefault(Attribute.MIGHT, 0.0);
        e.setPos(e.getX(), e.getY() + QuicksandRules.climb(might), e.getZ());
    }

    /** From the block's random display tick: a clod wells up and sinks back; sometimes a gulp. */
    public static void bubble(Level level, BlockPos pos, RandomSource random) {
        if (!(level instanceof ClientLevel cl) || !(level.getBlockEntity(pos) instanceof QuicksandBlockEntity q) || q.buried()) return;
        if (random.nextInt(2) == 0) {
            Vec3 at = new Vec3(pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 0.9, pos.getZ() + 0.2 + random.nextDouble() * 0.6);
            Rubble.throwChunk(cl, q.original(), pos, at, new Vec3(0, 0.06 + random.nextDouble() * 0.05, 0), 0.06f + random.nextFloat() * 0.06f, 8);
        }
        if (random.nextInt(25) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, SoundEvents.MUD_STEP, SoundSource.BLOCKS,
                    0.35f, 0.5f + random.nextFloat() * 0.2f, false);
        }
    }

    public static final class Renderer implements BlockEntityRenderer<QuicksandBlockEntity> {
        private final BlockRenderDispatcher blocks;
        private final RandomSource random = RandomSource.create();

        public Renderer(BlockEntityRendererProvider.Context context) {
            this.blocks = context.getBlockRenderDispatcher();
        }

        @Override
        public void render(QuicksandBlockEntity q, float pt, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
            Level level = q.getLevel();
            if (level == null) return;
            BlockPos pos = q.getBlockPos();
            BlockState state = q.original();
            boolean top = !q.buried();
            double time = level.getGameTime() + pt;
            double slump = top ? QuicksandRules.slump(pos.getX(), pos.getZ(), time, time - q.born()) : 0;
            stack.pushPose();
            stack.translate(0, -slump, 0);
            BakedModel model = blocks.getBlockModel(state);
            random.setSeed(state.getSeed(pos));
            for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                // The real level and position: its own biome tint and light.
                blocks.renderBatched(state, pos, level, stack, buffers.getBuffer(type), true, random, ModelData.EMPTY, chunkType);
            }
            if (top) sheen(stack, buffers.getBuffer(RelicRenderTypes.GLASSY), light, pos, time);
            stack.popPose();
        }

        /** A thin dark wet film over the top, its gloss coming and going with the swell. */
        private static void sheen(PoseStack stack, VertexConsumer vc, int light, BlockPos pos, double time) {
            PoseStack.Pose p = stack.last();
            Matrix4f m = p.pose();
            Matrix3f n = p.normal();
            float y = 1.004f;
            int alpha = (int) (70 + 30 * Math.sin(time * 0.1 + pos.getX() * 0.7 + pos.getZ() * 1.1));
            int r = 46, g = 36, b = 26;
            float[][] c = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
            for (float[] k : c) {
                vc.vertex(m, k[0], y, k[1]).color(r, g, b, alpha).uv(k[0], k[1]).overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(light).normal(n, 0, 1, 0).endVertex();
            }
        }

        @Override
        public boolean shouldRenderOffScreen(QuicksandBlockEntity q) {
            return false;
        }
    }
}
