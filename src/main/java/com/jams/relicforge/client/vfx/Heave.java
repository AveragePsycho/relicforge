package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.GroundMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The ground heaving (rf73): a ring travelling out from an impact lifts the surface blocks it passes
 * and tips them away from the hit, then lets them drop back. The real blocks never move; a copy of
 * each is drawn lifted out of it (with the level's own tint and light), so nothing is broken and
 * nothing needs restoring. Profile in {@link GroundMotion#lift}. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Heave {
    private Heave() {}

    private static final int MAX_HEAVES = 8;
    /** Under this lift a copy would z-fight the real block, so it isn't drawn. */
    private static final float MIN_LIFT = 0.03f;
    private static final List<Wave> ACTIVE = new ArrayList<>();

    /** Heaves the ground around {@code center} (on the surface) out to {@code radius}. */
    public static void start(ClientLevel level, Vec3 center, float radius, float amplitude) {
        if (amplitude <= 0 || radius < 1.2f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(center) > Rubble.RANGE * Rubble.RANGE) return;
        radius = Math.min(radius, 6f);
        List<Cell> cells = new ArrayList<>();
        int r = Mth.ceil(radius);
        int baseY = Mth.floor(center.y - 0.5);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(), above = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int x = Mth.floor(center.x) + dx, z = Mth.floor(center.z) + dz;
                double dist = Math.hypot(x + 0.5 - center.x, z + 0.5 - center.z);
                if (dist > radius || dist < GroundMotion.HEAVE_INNER) continue;
                // The surface block of this column near the impact's height: solid, with open air above.
                for (int y = baseY + 2; y >= baseY - 2; y--) {
                    p.set(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (s.getRenderShape() != RenderShape.MODEL || !s.isSolidRender(level, p) || s.hasBlockEntity()) continue;
                    above.set(x, y + 1, z);
                    if (level.getBlockState(above).isCollisionShapeFullBlock(level, above)) break;
                    // Lean away from the impact, with a little wobble per block so the ring isn't too neat.
                    Vector3f out = new Vector3f((float) (x + 0.5 - center.x), 0, (float) (z + 0.5 - center.z)).normalize();
                    float jitter = Mth.sin(x * 12.9898f + z * 78.233f) * 0.5f;
                    Vector3f axis = new Vector3f(0, 1, 0).cross(out).add(jitter * 0.4f, 0, -jitter * 0.4f).normalize();
                    cells.add(new Cell(p.immutable(), s, (float) dist, axis, 1 + jitter * 0.5f));
                    break;
                }
            }
        }
        if (cells.isEmpty()) return;
        if (ACTIVE.size() >= MAX_HEAVES) ACTIVE.remove(0);
        ACTIVE.add(new Wave(level.getGameTime(), radius, amplitude, cells));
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
        Iterator<Wave> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            float age = now - w.born;
            if (age > GroundMotion.heaveLife(w.radius) || age < -2) {
                it.remove();
                continue;
            }
            for (Cell c : w.cells) {
                float lift = GroundMotion.lift(c.dist, age, w.radius, w.amplitude);
                if (lift < MIN_LIFT) continue;
                // The real block may have been broken meanwhile.
                if (level.getBlockState(c.pos) != c.state) continue;
                stack.pushPose();
                stack.translate(c.pos.getX() - cam.x + 0.5, c.pos.getY() - cam.y + 0.5 + lift, c.pos.getZ() - cam.z + 0.5);
                stack.mulPose(new Quaternionf().rotateAxis(lift * GroundMotion.TILT_PER_LIFT * c.tiltScale, c.axis));
                stack.translate(-0.5, -0.5, -0.5);
                BakedModel model = blocks.getBlockModel(c.state);
                random.setSeed(c.state.getSeed(c.pos));
                for (RenderType chunkType : model.getRenderTypes(c.state, random, ModelData.EMPTY)) {
                    RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                    used.add(type);
                    // Real level and position: the copy gets the block's own biome tint and light.
                    blocks.renderBatched(c.state, c.pos, level, stack, buffers.getBuffer(type), false, random, ModelData.EMPTY, chunkType);
                }
                stack.popPose();
            }
        }
        for (RenderType type : used) buffers.endBatch(type);
    }

    private record Cell(BlockPos pos, BlockState state, float dist, Vector3f axis, float tiltScale) {}

    private record Wave(long born, float radius, float amplitude, List<Cell> cells) {}
}
