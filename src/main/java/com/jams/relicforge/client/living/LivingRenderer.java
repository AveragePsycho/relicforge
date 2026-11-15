package com.jams.relicforge.client.living;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.living.LivingSpec;
import com.jams.relicforge.core.living.LivingSpecs;
import com.jams.relicforge.core.living.PartSpec;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;

import java.util.HashMap;
import java.util.Map;

/**
 * Plan 01 (living blocks): draws a living block's moving parts (block/&lt;id&gt;__&lt;part&gt;) over its static model, each
 * turned by the block's facing, then pivoted, swung, slid or squashed about its pivot by {@link ClientLiving}'s state.
 * Registered for the living part blocks and the station cores; a block with no spec draws nothing. In the guide or in a
 * Ponder scene (not the player's world), and beyond 48 blocks, the parts are drawn at rest, never hidden.
 */
public class LivingRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private static final Map<String, ResourceLocation> MODELS = new HashMap<>();
    private final RandomSource random = RandomSource.create();

    public LivingRenderer(BlockEntityRendererProvider.Context context) {}

    /** Every part model, loaded with the others (ClientRegistration.registerAdditionalModels). */
    public static void register(ModelEvent.RegisterAdditional event) {
        for (String m : LivingSpecs.models()) event.register(model(m));
    }

    static ResourceLocation model(String name) {
        return MODELS.computeIfAbsent(name, n -> new ResourceLocation(RelicForge.MODID, "block/" + n));
    }

    @Override
    public void render(T be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        ClientLiving.Live live = ClientLiving.of(be);
        LivingSpec spec = live != null ? live.spec : ClientLiving.spec(state);
        if (spec == null) return;
        boolean moving = live != null && Vec3.atCenterOf(be.getBlockPos())
                .distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) <= ClientLiving.NEAR * ClientLiving.NEAR;
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < spec.parts().size(); i++) {
            PartSpec p = spec.parts().get(i);
            // Beyond 48 blocks the state is frozen (ClientLiving stops ticking it): draw it where it stopped.
            double value = live == null ? 0 : live.parts[i].value(moving ? partial : 1f);
            BakedModel model = mc.getModelManager().getModel(model(spec.model(p, tier(state))));
            pose.pushPose();
            place(pose, state, p, value);
            if (be.getLevel() != null && live != null) {
                // Lit and shaded like the block itself (as a piston's moving head is).
                mc.getBlockRenderer().getModelRenderer().tesselateWithoutAO(be.getLevel(), model, state, be.getBlockPos(), pose,
                        buffers.getBuffer(RenderType.cutout()), false, random, 42L, overlay, ModelData.EMPTY, RenderType.cutout());
            } else {
                float[] c = tint(state);
                mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), state, model,
                        c[0], c[1], c[2], light, overlay, ModelData.EMPTY, RenderType.cutout());
            }
            pose.popPose();
        }
    }

    /** The tier's model suffix (block.StationTier): "" for crude and for blocks without tiers. */
    static String tier(BlockState state) {
        if (!state.hasProperty(com.jams.relicforge.block.StationTier.PROPERTY)) return "";
        return switch (state.getValue(com.jams.relicforge.block.StationTier.PROPERTY)) {
            case CRUDE -> "";
            case TEMPERED -> "_tempered";
            case RESONANT -> "_resonant";
        };
    }

    /** The block's tint (an anvil's metal) for drawing outside the world, where no level gives it. */
    static float[] tint(BlockState state) {
        int c = -1;
        try {
            c = Minecraft.getInstance().getBlockColors().getColor(state, null, null, 0);
        } catch (RuntimeException ignored) {
            // a colour handler that needs a level: draw it untinted
        }
        if (c == -1) return new float[]{1f, 1f, 1f};
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    /** Turns the pose by the block's facing, then moves the part about its pivot by {@code value}. */
    static void place(PoseStack pose, BlockState state, PartSpec p, double value) {
        Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-ClientLiving.yRot(facing)));
        pose.translate(-0.5, 0, -0.5);
        if (value == 0) return;
        float px = (float) (p.px() / 16), py = (float) (p.py() / 16), pz = (float) (p.pz() / 16);
        pose.translate(px, py, pz);
        switch (p.motion()) {
            case TURN, SWING, STEP -> pose.mulPose(switch (p.axis()) {
                case X -> Axis.XP.rotationDegrees((float) value);
                case Y -> Axis.YP.rotationDegrees((float) value);
                case Z -> Axis.ZP.rotationDegrees((float) value);
            });
            case SLIDE -> {
                float d = (float) (value / 16);
                pose.translate(p.axis() == PartSpec.Axis.X ? d : 0, p.axis() == PartSpec.Axis.Y ? d : 0, p.axis() == PartSpec.Axis.Z ? d : 0);
            }
            case SQUASH -> {
                float s = (float) Math.max(0.05, 1 - value);
                pose.scale(p.axis() == PartSpec.Axis.X ? s : 1, p.axis() == PartSpec.Axis.Y ? s : 1, p.axis() == PartSpec.Axis.Z ? s : 1);
            }
        }
        pose.translate(-px, -py, -pz);
    }

    /**
     * The guide's drawing of a block (client.guide.GuideBlocks): the parts at rest over the static model, so a living
     * block shows whole on a page as it does in the world. Does nothing for a block that doesn't move.
     */
    public static void drawAtRest(BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LivingSpec spec = ClientLiving.spec(state);
        if (spec == null) return;
        Minecraft mc = Minecraft.getInstance();
        float[] c = tint(state);
        for (PartSpec p : spec.parts()) {
            pose.pushPose();
            place(pose, state, p, 0);
            mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), state,
                    mc.getModelManager().getModel(model(spec.model(p, tier(state)))), c[0], c[1], c[2], light, overlay, ModelData.EMPTY, RenderType.cutout());
            pose.popPose();
        }
    }

    @Override
    public int getViewDistance() {
        // As far as chunks are drawn, so a part never vanishes while its block still shows.
        return 256;
    }
}
