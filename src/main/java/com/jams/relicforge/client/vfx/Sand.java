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
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Quicksand on the client (rf97d): each loose block drawn as the block it was, the top layer slumped
 * a little below the ground around it and heaving in a slow swell, under a wet sheen; the odd clod
 * welling up and sinking, a quiet gulp now and then. A local player jumping in it climbs.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID, value = net.minecraftforge.api.distmarker.Dist.CLIENT)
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

    /** Loose blocks this client knows of (QuicksandBlockEntity.onLoad adds them); drawn in {@link #render}. */
    private static final java.util.Set<QuicksandBlockEntity> LIVE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    public static void track(QuicksandBlockEntity q) {
        LIVE.add(q);
    }

    /**
     * Each loose block drawn as the block it was, in the same pass and the same way the heaving turf is
     * (Heave: a copy of the real block's model at its real position, lit by the level), the top layer
     * slumped and swelling, under a wet sheen. Drawing it from the block entity renderer showed nothing
     * in game, so it isn't drawn there.
     */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || LIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        double time = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        java.util.Set<RenderType> used = new java.util.HashSet<>();
        java.util.List<double[]> sheens = new java.util.ArrayList<>();
        java.util.Iterator<QuicksandBlockEntity> it = LIVE.iterator();
        while (it.hasNext()) {
            QuicksandBlockEntity q = it.next();
            BlockPos pos = q.getBlockPos();
            if (q.isRemoved() || q.getLevel() != level || level.getBlockEntity(pos) != q) {
                it.remove();
                continue;
            }
            if (pos.distToCenterSqr(cam) > 64 * 64) continue;
            BlockState state = q.original();
            boolean top = !q.buried();
            double slump = top ? QuicksandRules.slump(pos.getX(), pos.getZ(), time, time - q.born()) : 0;
            stack.pushPose();
            stack.translate(pos.getX() - cam.x, pos.getY() - cam.y - slump, pos.getZ() - cam.z);
            BakedModel model = blocks.getBlockModel(state);
            RANDOM.setSeed(state.getSeed(pos));
            for (RenderType chunkType : model.getRenderTypes(state, RANDOM, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                used.add(type);
                blocks.renderBatched(state, pos, level, stack, buffers.getBuffer(type), false, RANDOM, ModelData.EMPTY, chunkType);
            }
            stack.popPose();
            if (top) sheens.add(new double[]{pos.getX(), pos.getY() - slump, pos.getZ()});
        }
        for (RenderType type : used) buffers.endBatch(type);
        if (sheens.isEmpty()) return;
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (double[] s : sheens) {
            BlockPos pos = BlockPos.containing(s[0], s[1] + 1.5, s[2]);
            stack.pushPose();
            stack.translate(s[0] - cam.x, s[1] - cam.y, s[2] - cam.z);
            sheen(stack, vc, net.minecraft.client.renderer.LevelRenderer.getLightColor(level, pos), pos, time);
            stack.popPose();
        }
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    private static final RandomSource RANDOM = RandomSource.create();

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

    /** Kept registered so the block stays an animated block entity; all drawing happens in {@link #render}. */
    public static final class Renderer implements BlockEntityRenderer<QuicksandBlockEntity> {
        public Renderer(BlockEntityRendererProvider.Context context) {}

        @Override
        public void render(QuicksandBlockEntity q, float pt, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
            track(q);
        }

        @Override
        public boolean shouldRenderOffScreen(QuicksandBlockEntity q) {
            return false;
        }
    }
}
