package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactAwlItem;
import com.jams.relicforge.core.guide.visual.ShapeModels;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.rune.WorksTerrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holding an awl shows a ghost outline round each keystone that hasn't formed (rf391, the Runeworks plan's section 3):
 * the smallest shape it could complete, turned to face the way it's carved, from the Smith's Guide's own layouts
 * ({@link ShapeModels#ghost}). Frame blocks still to lay are outlined in the module's colour; water, grates, ice, fire
 * and a table it needs are outlined fainter. Blocks already standing there aren't outlined. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWorksGhosts {
    private ClientWorksGhosts() {}

    /** How near a keystone must be, and how many are shown at once (the nearest). */
    private static final double RANGE = 20;
    private static final int MOST = 4;

    private static final Map<ModuleKind, EnumMap<Side, List<ShapeModels.Ghost>>> GHOSTS = new HashMap<>();

    private static List<ShapeModels.Ghost> ghost(ModuleKind kind, Side side) {
        return GHOSTS.computeIfAbsent(kind, k -> new EnumMap<>(Side.class)).computeIfAbsent(side, s -> ShapeModels.ghost(kind, s));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof ArtifactAwlItem) && !(mc.player.getOffhandItem().getItem() instanceof ArtifactAwlItem)) return;
        Vec3 cam = event.getCamera().getPosition();
        organs(event, level, cam);
        List<ClientInscriptions.Face> near = new ArrayList<>();
        for (ClientInscriptions.Face f : ClientInscriptions.unformedModules()) {
            if (f.pos().distToCenterSqr(cam) <= RANGE * RANGE && ModuleKind.byId(ClientWorks.kind(f)) != null) near.add(f);
        }
        if (near.isEmpty()) return;
        near.sort(Comparator.comparingDouble(f -> f.pos().distToCenterSqr(cam)));
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        // A slow breath, so the outline reads as a hint rather than a block.
        float pulse = 0.55f + 0.25f * (float) Math.sin((level.getGameTime() + event.getPartialTick()) / 12.0);
        for (ClientInscriptions.Face f : near.subList(0, Math.min(MOST, near.size()))) {
            ModuleKind kind = ModuleKind.byId(ClientWorks.kind(f));
            int colour = FrameGlyphs.colour(kind);
            float r = ((colour >> 16) & 255) / 255f, g = ((colour >> 8) & 255) / 255f, b = (colour & 255) / 255f;
            for (ShapeModels.Ghost gh : ghost(kind, WorksTerrain.side(f.dir()))) {
                BlockPos at = f.pos().offset(gh.dx(), gh.dy(), gh.dz());
                boolean frame = gh.what() == '#';
                float[] hint = hint(gh.what());
                if (!frame && hint == null) continue;
                // A block already standing where a frame block goes is taken as laid (its tier is the slate's to judge).
                if (frame && !level.getBlockState(at).isAir()) continue;
                if (!frame && !level.getBlockState(at).isAir() && !level.getBlockState(at).liquid()) continue;
                AABB box = new AABB(at).deflate(frame ? 0.03 : 0.12).move(-cam.x, -cam.y, -cam.z);
                if (frame) LevelRenderer.renderLineBox(pose, lines, box, r, g, b, pulse);
                else LevelRenderer.renderLineBox(pose, lines, box, hint[0], hint[1], hint[2], pulse * 0.6f);
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    /**
     * A grand work's missing organs (audit finding 18), from the overlay packet: a faint Kiln-sized box at each side of
     * an Engine's foot short of one, and a pylon-tall column out at each empty eighth of its Halo with a thread back to
     * the keystone, so the awl teaches the build.
     */
    private static void organs(RenderLevelStageEvent event, ClientLevel level, Vec3 cam) {
        List<com.jams.relicforge.network.WorksOverlayPacket.Entry> entries = ClientWorksOverlay.fresh();
        if (entries.isEmpty()) return;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float pulse = 0.4f + 0.2f * (float) Math.sin((level.getGameTime() + event.getPartialTick()) / 14.0);
        boolean any = false;
        for (com.jams.relicforge.network.WorksOverlayPacket.Entry e : entries) {
            if (e.gaps().isEmpty()) continue;
            BlockPos key = BlockPos.of(e.pos());
            for (long[] gap : e.gaps()) {
                BlockPos at = BlockPos.of(gap[0]);
                any = true;
                if (gap[1] == com.jams.relicforge.network.WorksOverlayPacket.GAP_KILN) {
                    int colour = FrameGlyphs.colour(ModuleKind.KILN);
                    AABB box = new AABB(at.offset(-1, 0, -1), at.offset(2, 3, 2)).deflate(0.05).move(-cam.x, -cam.y, -cam.z);
                    LevelRenderer.renderLineBox(pose, lines, box, ((colour >> 16) & 255) / 255f, ((colour >> 8) & 255) / 255f, (colour & 255) / 255f, pulse);
                } else {
                    // A pylon: find the ground under the spot so the column stands on it.
                    BlockPos foot = at;
                    for (int d = 0; d < 12 && level.getBlockState(foot.below()).isAir(); d++) foot = foot.below();
                    for (int d = 0; d < 12 && !level.getBlockState(foot).isAir(); d++) foot = foot.above();
                    AABB box = new AABB(foot, foot.offset(1, 3, 1)).deflate(0.08).move(-cam.x, -cam.y, -cam.z);
                    LevelRenderer.renderLineBox(pose, lines, box, 0.95f, 0.88f, 0.62f, pulse);
                    thread(pose, lines, cam, key, foot.above(3), pulse * 0.5f);
                }
            }
        }
        if (any) buffers.endBatch(RenderType.lines());
    }

    /** A faint straight line from the keystone to a ghost. */
    private static void thread(PoseStack pose, VertexConsumer lines, Vec3 cam, BlockPos from, BlockPos to, float alpha) {
        float x0 = (float) (from.getX() + 0.5 - cam.x), y0 = (float) (from.getY() + 0.5 - cam.y), z0 = (float) (from.getZ() + 0.5 - cam.z);
        float x1 = (float) (to.getX() + 0.5 - cam.x), y1 = (float) (to.getY() - cam.y), z1 = (float) (to.getZ() + 0.5 - cam.z);
        float nx = x1 - x0, ny = y1 - y0, nz = z1 - z0, len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-3) return;
        nx /= len;
        ny /= len;
        nz /= len;
        var m = pose.last();
        lines.vertex(m.pose(), x0, y0, z0).color(0.95f, 0.88f, 0.62f, alpha).normal(m.normal(), nx, ny, nz).endVertex();
        lines.vertex(m.pose(), x1, y1, z1).color(0.95f, 0.88f, 0.62f, alpha).normal(m.normal(), nx, ny, nz).endVertex();
    }

    /** The outline colour of what else a shape needs ({@link ShapeModels}' layout marks), or null for what isn't shown. */
    private static float[] hint(char what) {
        return switch (what) {
            case '~' -> new float[] {0.25f, 0.46f, 0.89f};   // water
            case 'g' -> new float[] {0.42f, 0.29f, 0.16f};   // a trapdoor grate
            case 'i' -> new float[] {0.66f, 0.85f, 0.94f};   // ice
            case 'f' -> new float[] {0.91f, 0.45f, 0.17f};   // fire under it
            case 't' -> new float[] {0.54f, 0.35f, 0.19f};   // an Inscription Table
            case ShapeModels.TABLET -> new float[] {0.86f, 0.80f, 0.62f}; // the frame tablet a column's writ is cut on
            default -> null;
        };
    }
}
