package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Conjured blocks on their way into place (rf82). The server only sets a block once it has arrived
 * ({@link ConjureMotion#placeDelay}); until then a copy of it is drawn travelling there: pushed up out
 * of the ground (the ground hides the part still below it), slid out of the block behind it along a
 * bridge, or grown from a seed for a dome. Drawn like {@link Heave}'s lifted blocks, with the level's
 * light at the block's place. The copy stops being drawn as soon as the real block is there.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ConjuredRise {
    private ConjuredRise() {}

    private static final int MAX_GHOSTS = 900; // an established domain raises several hundred at once (rf91)
    private static final List<Ghost> ACTIVE = new ArrayList<>();

    /**
     * A block of {@code state} arriving at {@code pos}, starting {@code delay} ticks from now from
     * {@code from} (an offset from its place, in blocks), or growing in place if {@code from} is zero.
     */
    public static void start(ClientLevel level, BlockPos pos, BlockState state, Vec3 from, int delay, Runnable onMove) {
        if (state.getRenderShape() != RenderShape.MODEL) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(Vec3.atCenterOf(pos)) > 96 * 96) return;
        if (ACTIVE.size() >= MAX_GHOSTS) ACTIVE.remove(0);
        ACTIVE.add(new Ghost(pos, state, from, level.getGameTime() + delay, onMove));
    }

    /** Runs each block's start-of-move effect (dust, rubble, sound) on the tick it starts to move. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            ACTIVE.clear();
            return;
        }
        long now = level.getGameTime();
        for (Ghost g : List.copyOf(ACTIVE)) {
            if (g.onMove != null && now >= g.start) {
                Runnable r = g.onMove;
                g.onMove = null;
                r.run();
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float now = level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        RandomSource random = RandomSource.create();
        Set<RenderType> used = new HashSet<>();
        Iterator<Ghost> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Ghost g = it.next();
            float age = now - g.start;
            // Arrived (the real block took over), or never placed (something stood there): gone.
            if (level.getBlockState(g.pos) == g.state || age > ConjureMotion.ARRIVE_TICKS + 20) {
                it.remove();
                continue;
            }
            if (age < 0) continue;
            float t = 1 - ConjureMotion.progress(Math.min(age, ConjureMotion.ARRIVE_TICKS));
            stack.pushPose();
            stack.translate(g.pos.getX() - cam.x, g.pos.getY() - cam.y, g.pos.getZ() - cam.z);
            if (g.grows) {
                float s = ConjureMotion.scale(age);
                stack.translate(0.5, 0.5, 0.5);
                stack.scale(s, s, s);
                stack.translate(-0.5, -0.5, -0.5);
            } else {
                stack.translate(g.from.x * t, g.from.y * t, g.from.z * t);
            }
            BakedModel model = blocks.getBlockModel(g.state);
            random.setSeed(g.state.getSeed(g.pos));
            for (RenderType chunkType : model.getRenderTypes(g.state, random, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                used.add(type);
                blocks.renderBatched(g.state, g.pos, level, stack, buffers.getBuffer(type), false, random, ModelData.EMPTY, chunkType);
            }
            stack.popPose();
        }
        for (RenderType type : used) buffers.endBatch(type);
    }

    private static final class Ghost {
        final BlockPos pos;
        final BlockState state;
        final Vec3 from;
        final boolean grows;
        final long start;
        Runnable onMove;

        Ghost(BlockPos pos, BlockState state, Vec3 from, long start, Runnable onMove) {
            this.onMove = onMove;
            this.pos = pos;
            this.state = state;
            this.from = from;
            this.grows = from.lengthSqr() < 1e-6;
            this.start = start;
        }
    }
}
