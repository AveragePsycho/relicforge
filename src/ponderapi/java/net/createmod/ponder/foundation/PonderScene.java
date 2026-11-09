package net.createmod.ponder.foundation;

import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public class PonderScene {
	public void begin() {}

	public void tick() {}

	public void seekToTime(int time) {}

	public int getCurrentTime() {
		return 0;
	}

	public int getTotalTime() {
		return 0;
	}

	public int getKeyframeCount() {
		return 0;
	}

	public int getKeyframeTime(int index) {
		return 0;
	}

	public boolean isFinished() {
		return false;
	}

	public ResourceLocation getId() {
		throw new UnsupportedOperationException("stand-in");
	}

	public net.createmod.ponder.api.level.PonderLevel getWorld() {
		throw new UnsupportedOperationException("stand-in");
	}

	public SceneTransform getTransform() {
		throw new UnsupportedOperationException("stand-in");
	}

	public void addElement(net.createmod.ponder.api.element.PonderElement e) {}

	public void renderScene(SuperRenderTypeBuffer buffer, GuiGraphics graphics, float pt) {}

	public class SceneTransform {
		public LerpedFloat xRotation, yRotation;

		public void updateScreenParams(int width, int height, double offset) {}

		public PoseStack apply(PoseStack ms, float pt) {
			return ms;
		}

		public void updateSceneRVE(float pt) {}

		public net.minecraft.world.phys.Vec3 screenToScene(double x, double y, int depth, float pt) {
			throw new UnsupportedOperationException("stand-in");
		}

		public void tick() {}
	}
}
