package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.Canvas;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.render.DefaultSuperRenderTypeBuffer;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * rf788 (Jams 2026-11-08: Ponder scenes play inside the guide): a Ponder scene played in a box on a guide page
 * ({@code core.guide.visual.ScenePlayer}). The scene is Ponder's own (compiled from its storyboard, ticked and drawn by
 * Ponder), drawn the way PonderUI draws its scene, scaled into the box. Its speech bubbles aren't drawn (they're laid
 * out for a whole screen): the page writes the scene's current line beside the box instead ({@link PonderScenes#caption}).
 *
 * <p>This leans on Ponder's foundation classes (PonderScene, its transform), not only its API. Only {@link PonderCompat}
 * reaches it, behind a guard: if a newer Ponder moves them, the page falls back to its turning build.
 */
final class PonderGuide implements Canvas.Scene {
    private static final Vector3f LIGHT_0 = new Vector3f(-0.2F, 1.0F, 0.7F).normalize(), LIGHT_1 = new Vector3f(0.2F, 1.0F, -0.7F).normalize();
    /** The size of screen the scene is laid out for before it's scaled into the box (about Ponder's own view). */
    private static final int VIEW_W = 350, VIEW_H = 260;

    private final PonderScene scene;

    private PonderGuide(PonderScene scene) {
        this.scene = scene;
    }

    /** The Relicforge scene {@code id} ("build_lathe"), compiled fresh, or null if there's none. */
    static PonderGuide open(String id) {
        ResourceLocation want = RelicForge.id(id);
        String component = component(id);
        if (component == null) return null;
        List<PonderScene> scenes = PonderIndex.getSceneAccess().compile(RelicForge.id(component));
        for (PonderScene s : scenes) {
            if (!want.equals(s.getId())) continue;
            s.begin();
            return new PonderGuide(s);
        }
        return null;
    }

    /** The block a scene is filed under (its first component). */
    private static String component(String id) {
        for (var d : com.jams.relicforge.core.guide.demo.BuildDemo.scenes()) if (d.id().equals(id)) return d.component();
        return null;
    }

    @Override
    public void tick() {
        PonderUI.ponderTicks++;
        scene.tick();
    }

    @Override
    public void idle() {
        scene.getTransform().tick();
    }

    @Override
    public int time() {
        return scene.getCurrentTime();
    }

    @Override
    public int length() {
        return Math.max(1, scene.getTotalTime());
    }

    @Override
    public int[] keyframes() {
        int[] out = new int[scene.getKeyframeCount()];
        for (int i = 0; i < out.length; i++) out[i] = scene.getKeyframeTime(i);
        return out;
    }

    @Override
    public void seek(int time) {
        if (time < scene.getCurrentTime()) scene.begin();
        if (time > 0) scene.seekToTime(Math.min(time, length()));
    }

    @Override
    public void turn(int quarters) {
        LerpedFloat yaw = scene.getTransform().yRotation;
        yaw.chase(yaw.getChaseTarget() + 90 * quarters, .1f, LerpedFloat.Chaser.EXP);
    }

    @Override
    public String caption() {
        return PonderScenes.caption(scene);
    }

    /** Draws the scene into the box (GUI coordinates under the graphics' pose), clipped to it. */
    void draw(GuiGraphics g, int x, int y, int w, int h, float pt, float guiScale) {
        g.enableScissor((int) Math.floor(x * guiScale), (int) Math.floor(y * guiScale), (int) Math.ceil((x + w) * guiScale), (int) Math.ceil((y + h) * guiScale));
        SuperRenderTypeBuffer buffer = DefaultSuperRenderTypeBuffer.getInstance();
        PoseStack ps = g.pose();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setupLevelDiffuseLighting(LIGHT_0, LIGHT_1, ps.last().pose());
        // As PonderUI: depth room in front of the GUI, outside the pose so vertex sorting stays right.
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        projection.translate(0, 0, 800);
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        ps.pushPose();
        ps.translate(0, 0, -800);
        float k = Math.min(w / (float) VIEW_W, h / (float) VIEW_H);
        ps.translate(x + w / 2f, y + h / 2f, 0);
        ps.scale(k, k, k);
        ps.translate(-VIEW_W / 2f, -VIEW_H / 2f, 0);
        PonderScene.SceneTransform transform = scene.getTransform();
        transform.updateScreenParams(VIEW_W, VIEW_H, 0);
        transform.apply(ps, pt);
        transform.updateSceneRVE(pt);
        scene.renderScene(buffer, g, pt);
        buffer.draw();
        ps.popPose();
        RenderSystem.restoreProjectionMatrix();
        Lighting.setupFor3DItems();
        g.disableScissor();
    }
}
