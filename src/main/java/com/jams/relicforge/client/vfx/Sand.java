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
 * Quicksand on the client (rf97d): each loose block drawn as the block it was, the top layer slumped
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
            drawBlock(q, state, pos, level, stack, buffers);
            if (top) sheen(stack, buffers.getBuffer(RelicRenderTypes.GLASSY), light, pos, time);
            stack.popPose();
        }

        /**
         * The block it was, quad by quad (the way orbiting boulders are drawn), each face lit from the space
         * it faces. Faces against solid ground or other sand are left out; nothing hides the rest.
         */
        private void drawBlock(QuicksandBlockEntity q, BlockState state, BlockPos pos, Level level, PoseStack stack, MultiBufferSource buffers) {
            BakedModel model = blocks.getBlockModel(state);
            net.minecraft.client.color.block.BlockColors colors = Minecraft.getInstance().getBlockColors();
            int tint = colors.getColor(state, level, pos, 0);
            float tr = tint == -1 ? 1f : ((tint >> 16) & 255) / 255f, tg = tint == -1 ? 1f : ((tint >> 8) & 255) / 255f,
                    tb = tint == -1 ? 1f : (tint & 255) / 255f;
            random.setSeed(state.getSeed(pos));
            for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                VertexConsumer vc = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(chunkType, false));
                for (net.minecraft.core.Direction dir : DIRECTIONS) {
                    if (dir != null && hidden(level, pos.relative(dir))) continue;
                    BlockPos lit = dir == null ? pos.above() : pos.relative(dir);
                    int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, lit);
                    random.setSeed(state.getSeed(pos));
                    for (net.minecraft.client.renderer.block.model.BakedQuad quad : model.getQuads(state, dir, random, ModelData.EMPTY, chunkType)) {
                        float shade = level.getShade(quad.getDirection(), quad.isShade());
                        boolean tinted = quad.isTinted();
                        vc.putBulkData(stack.last(), quad, (tinted ? tr : 1f) * shade, (tinted ? tg : 1f) * shade, (tinted ? tb : 1f) * shade,
                                1f, light, OverlayTexture.NO_OVERLAY, false);
                    }
                }
            }
        }

        private static final net.minecraft.core.Direction[] DIRECTIONS = {null, net.minecraft.core.Direction.DOWN,
                net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH,
                net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST};

        /** A face against solid ground or more sand can't be seen. */
        private static boolean hidden(Level level, BlockPos next) {
            BlockState s = level.getBlockState(next);
            return s.is(com.jams.relicforge.registry.ModBlocks.QUICKSAND.get()) || s.canOcclude();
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
