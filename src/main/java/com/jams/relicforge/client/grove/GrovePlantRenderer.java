package com.jams.relicforge.client.grove;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.grove.GroveSpec;
import com.jams.relicforge.grove.GroveContent;
import com.jams.relicforge.grove.GrovePlant;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;

/**
 * Draws a Grove plant from vanilla block models, cut and stacked into its species' shape: brambles of mangrove roots and
 * berry bushes for a thorn wall, a birch-and-azalea healing tree, a melon pod on a moss stem that turns to the foe it
 * spits at, an oak with a wide crown, a cactus, ice spikes, a chorus spire, a hum-lily's glowing bulb, and for a Mythic
 * relic a World Tree of dark oak and blossom. A seedling is a sprout in turned earth; once it works it stands as its
 * species, growing to its whole size, swaying a little, and a crossed plant carries blooms of its graft in its crown.
 */
public class GrovePlantRenderer extends EntityRenderer<GrovePlant> {
    /**
     * One piece of a plant: a block model scaled to a box standing on (x, y, z) (block units, its whole size), turned
     * {@code yaw} and leaning {@code tilt} degrees, swaying {@code sway} degrees in the wind, lit full bright if
     * {@code glow}, turned to the pod's aim if {@code aims}.
     */
    record Part(BlockState state, float x, float y, float z, float sx, float sy, float sz, float yaw, float tilt, float sway,
                boolean glow, boolean aims) {
        static Part of(BlockState s, double x, double y, double z, double sx, double sy, double sz) {
            return new Part(s, (float) x, (float) y, (float) z, (float) sx, (float) sy, (float) sz, 0, 0, 0, false, false);
        }

        Part turned(double yaw, double tilt) {
            return new Part(state, x, y, z, sx, sy, sz, (float) yaw, (float) tilt, sway, glow, aims);
        }

        Part swaying(double deg) {
            return new Part(state, x, y, z, sx, sy, sz, yaw, tilt, (float) deg, glow, aims);
        }

        Part lit() {
            return new Part(state, x, y, z, sx, sy, sz, yaw, tilt, sway, true, aims);
        }

        Part aimed() {
            return new Part(state, x, y, z, sx, sy, sz, yaw, tilt, sway, glow, true);
        }
    }

    private static final BlockState BERRIES = Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);

    static final Map<String, List<Part>> LOOKS = Map.ofEntries(
            Map.entry("thorn", List.of(
                    Part.of(Blocks.ROOTED_DIRT.defaultBlockState(), 0, 0, 0, 1.1, 0.15, 0.55),
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), 0, 0, 0, 1.0, 1.0, 0.42),
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), 0, 0.95, 0, 0.96, 0.9, 0.38).turned(3, 0),
                    Part.of(BERRIES, -0.32, 0.1, 0.12, 0.55, 1.0, 0.5).swaying(2),
                    Part.of(BERRIES, 0.3, 0.15, -0.1, 0.55, 1.1, 0.5).swaying(2),
                    Part.of(BERRIES, 0, 1.0, 0, 0.6, 0.95, 0.5).swaying(3),
                    Part.of(Blocks.DEAD_BUSH.defaultBlockState(), -0.25, 1.7, 0, 0.5, 0.45, 0.5).swaying(4),
                    Part.of(Blocks.DEAD_BUSH.defaultBlockState(), 0.28, 1.65, 0, 0.45, 0.5, 0.45).swaying(4))),
            Map.entry("mend", List.of(
                    Part.of(Blocks.MOSS_CARPET.defaultBlockState(), 0, 0, 0, 1.0, 1, 1.0),
                    Part.of(Blocks.STRIPPED_BIRCH_LOG.defaultBlockState(), 0, 0, 0, 0.22, 1.35, 0.22),
                    Part.of(Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState(), 0, 1.05, 0, 1.3, 0.85, 1.3).swaying(2),
                    Part.of(Blocks.AZALEA_LEAVES.defaultBlockState(), 0.22, 1.7, -0.1, 0.8, 0.55, 0.8).swaying(3),
                    Part.of(Blocks.SPORE_BLOSSOM.defaultBlockState(), -0.45, 0.55, 0.3, 0.5, 0.5, 0.5).turned(0, 180).swaying(5))),
            Map.entry("spitter", List.of(
                    Part.of(Blocks.MOSS_CARPET.defaultBlockState(), 0, 0, 0, 0.9, 1, 0.9),
                    Part.of(Blocks.MOSS_BLOCK.defaultBlockState(), 0, 0, 0, 0.18, 0.8, 0.18).swaying(3),
                    Part.of(Blocks.MELON.defaultBlockState(), 0, 0.72, 0, 0.62, 0.55, 0.62).aimed(),
                    Part.of(Blocks.RED_MUSHROOM_BLOCK.defaultBlockState(), 0, 0.84, 0.3, 0.42, 0.22, 0.12).aimed(),
                    Part.of(Blocks.BIG_DRIPLEAF.defaultBlockState(), 0.25, 0, 0.15, 0.6, 0.55, 0.6).turned(40, 0).swaying(4))),
            Map.entry("ward", List.of(
                    Part.of(Blocks.OAK_LOG.defaultBlockState(), 0, 0, 0, 0.45, 1.6, 0.45),
                    Part.of(Blocks.OAK_LEAVES.defaultBlockState(), 0, 1.25, 0, 2.0, 0.9, 2.0).swaying(1.5),
                    Part.of(Blocks.OAK_LEAVES.defaultBlockState(), 0.1, 2.05, -0.1, 1.25, 0.6, 1.25).swaying(2))),
            Map.entry("cactus", List.of(
                    Part.of(Blocks.SAND.defaultBlockState(), 0, 0, 0, 0.9, 0.08, 0.9),
                    Part.of(Blocks.CACTUS.defaultBlockState(), 0, 0, 0, 0.55, 1.4, 0.55),
                    Part.of(Blocks.CACTUS.defaultBlockState(), 0.36, 0.5, 0, 0.3, 0.24, 0.3),
                    Part.of(Blocks.CACTUS.defaultBlockState(), 0.44, 0.6, 0, 0.24, 0.5, 0.24),
                    Part.of(Blocks.CACTUS.defaultBlockState(), -0.34, 0.75, 0, 0.26, 0.22, 0.26),
                    Part.of(Blocks.CACTUS.defaultBlockState(), -0.42, 0.85, 0, 0.22, 0.38, 0.22))),
            Map.entry("frost", List.of(
                    Part.of(Blocks.SNOW_BLOCK.defaultBlockState(), 0, 0, 0, 0.9, 0.2, 0.9),
                    Part.of(Blocks.BLUE_ICE.defaultBlockState(), 0, 0.1, 0, 0.24, 1.35, 0.24),
                    Part.of(Blocks.BLUE_ICE.defaultBlockState(), 0.2, 0.1, 0.1, 0.18, 0.9, 0.18).turned(30, 16),
                    Part.of(Blocks.BLUE_ICE.defaultBlockState(), -0.2, 0.1, -0.1, 0.18, 1.0, 0.18).turned(-60, -14),
                    Part.of(Blocks.PACKED_ICE.defaultBlockState(), 0, 1.25, 0, 0.55, 0.18, 0.55).turned(45, 0))),
            Map.entry("snare", List.of(
                    Part.of(Blocks.MOSS_BLOCK.defaultBlockState(), 0, 0, 0, 0.8, 0.3, 0.8),
                    Part.of(Blocks.JUNGLE_LOG.defaultBlockState(), 0.15, 0.2, 0, 0.15, 1.2, 0.15).turned(0, 12).swaying(2),
                    Part.of(Blocks.JUNGLE_LOG.defaultBlockState(), -0.15, 0.2, 0.05, 0.15, 1.1, 0.15).turned(90, -12).swaying(2),
                    Part.of(Blocks.JUNGLE_LEAVES.defaultBlockState(), 0, 1.1, 0, 0.95, 0.5, 0.95).swaying(3),
                    Part.of(Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.NORTH, true)
                            .setValue(net.minecraft.world.level.block.VineBlock.EAST, true), 0, 0.3, 0, 0.9, 0.8, 0.9).swaying(4))),
            Map.entry("bog", List.of(
                    Part.of(Blocks.MUD.defaultBlockState(), 0, 0, 0, 1.0, 0.12, 1.0),
                    Part.of(Blocks.LILY_PAD.defaultBlockState(), 0, 0.12, 0, 1.3, 1, 1.3),
                    Part.of(Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState(), 0, 0.12, 0, 0.5, 0.6, 0.5).swaying(2),
                    Part.of(Blocks.SLIME_BLOCK.defaultBlockState(), 0.3, 0.12, -0.2, 0.25, 0.25, 0.25))),
            Map.entry("spore", List.of(
                    Part.of(Blocks.MUSHROOM_STEM.defaultBlockState(), 0, 0, 0, 0.3, 0.9, 0.3),
                    Part.of(Blocks.RED_MUSHROOM_BLOCK.defaultBlockState(), 0, 0.85, 0, 1.1, 0.35, 1.1).swaying(1.5),
                    Part.of(Blocks.RED_MUSHROOM_BLOCK.defaultBlockState(), 0, 1.15, 0, 0.6, 0.22, 0.6).swaying(1.5),
                    Part.of(Blocks.BROWN_MUSHROOM.defaultBlockState(), 0.3, 0, 0.2, 0.5, 0.5, 0.5))),
            Map.entry("kelp", List.of(
                    Part.of(Blocks.PRISMARINE.defaultBlockState(), 0, 0, 0, 0.8, 0.15, 0.8),
                    Part.of(Blocks.DRIED_KELP_BLOCK.defaultBlockState(), 0, 0.1, 0, 0.15, 1.6, 0.15).swaying(6),
                    Part.of(Blocks.DRIED_KELP_BLOCK.defaultBlockState(), 0.2, 0.1, 0.15, 0.12, 1.2, 0.12).swaying(7),
                    Part.of(Blocks.DRIED_KELP_BLOCK.defaultBlockState(), -0.2, 0.1, -0.1, 0.12, 1.4, 0.12).swaying(5),
                    Part.of(Blocks.SEA_LANTERN.defaultBlockState(), 0, 1.65, 0, 0.22, 0.22, 0.22).swaying(6).lit())),
            Map.entry("ember", List.of(
                    Part.of(Blocks.NETHERRACK.defaultBlockState(), 0, 0, 0, 0.8, 0.15, 0.8),
                    Part.of(Blocks.CRIMSON_STEM.defaultBlockState(), 0, 0, 0, 0.3, 1.2, 0.3),
                    Part.of(Blocks.NETHER_WART_BLOCK.defaultBlockState(), 0, 1.0, 0, 0.9, 0.6, 0.9).swaying(1.5),
                    Part.of(Blocks.SHROOMLIGHT.defaultBlockState(), 0.35, 0.8, 0.1, 0.25, 0.25, 0.25).lit(),
                    Part.of(Blocks.SHROOMLIGHT.defaultBlockState(), -0.3, 1.1, -0.2, 0.2, 0.2, 0.2).lit())),
            Map.entry("chorus", List.of(
                    Part.of(Blocks.END_STONE.defaultBlockState(), 0, 0, 0, 0.7, 0.12, 0.7),
                    Part.of(Blocks.CHORUS_PLANT.defaultBlockState(), 0, 0, 0, 0.45, 0.6, 0.45),
                    Part.of(Blocks.CHORUS_PLANT.defaultBlockState(), 0, 0.6, 0, 0.4, 0.6, 0.4).swaying(2),
                    Part.of(Blocks.CHORUS_PLANT.defaultBlockState(), 0.32, 0.9, 0, 0.3, 0.3, 0.3).swaying(2),
                    Part.of(Blocks.CHORUS_PLANT.defaultBlockState(), 0, 1.2, 0, 0.35, 0.5, 0.35).swaying(3),
                    Part.of(Blocks.CHORUS_FLOWER.defaultBlockState(), 0, 1.7, 0, 0.4, 0.4, 0.4).swaying(3).lit())),
            Map.entry("lamp", List.of(
                    Part.of(Blocks.MOSS_CARPET.defaultBlockState(), 0, 0, 0, 0.7, 1, 0.7),
                    Part.of(Blocks.WHITE_CONCRETE.defaultBlockState(), 0, 0, 0, 0.12, 1.4, 0.12).swaying(2),
                    Part.of(Blocks.YELLOW_CONCRETE.defaultBlockState(), 0, 0.6, 0.15, 0.4, 0.04, 0.25).turned(0, 20).swaying(2),
                    Part.of(Blocks.OCHRE_FROGLIGHT.defaultBlockState(), 0, 1.3, 0, 0.4, 0.4, 0.4).swaying(2).lit())),
            Map.entry("chitin", List.of(
                    Part.of(Blocks.SCULK.defaultBlockState(), 0, 0, 0, 0.8, 0.2, 0.8),
                    Part.of(Blocks.BONE_BLOCK.defaultBlockState(), 0, 0, 0, 0.3, 1.1, 0.3),
                    Part.of(Blocks.BONE_BLOCK.defaultBlockState(), 0.25, 0.4, 0, 0.12, 0.6, 0.12).turned(0, 25),
                    Part.of(Blocks.SCULK.defaultBlockState(), 0, 1.0, 0, 0.8, 0.45, 0.8).swaying(1),
                    Part.of(Blocks.SCULK_CATALYST.defaultBlockState(), 0, 1.4, 0, 0.35, 0.3, 0.35).lit())),
            Map.entry("tree", List.of(
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), 0.75, 0, 0, 1.0, 0.7, 0.5).turned(0, 0),
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), -0.75, 0, 0, 1.0, 0.7, 0.5).turned(0, 0),
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), 0, 0, 0.75, 0.5, 0.7, 1.0),
                    Part.of(Blocks.MANGROVE_ROOTS.defaultBlockState(), 0, 0, -0.75, 0.5, 0.7, 1.0),
                    Part.of(Blocks.DARK_OAK_LOG.defaultBlockState(), 0, 0, 0, 1.0, 4.2, 1.0),
                    Part.of(Blocks.DARK_OAK_LOG.defaultBlockState(), 0.8, 2.6, 0, 0.4, 1.4, 0.4).turned(0, -35),
                    Part.of(Blocks.DARK_OAK_LOG.defaultBlockState(), -0.7, 2.9, 0.3, 0.35, 1.2, 0.35).turned(70, -35),
                    Part.of(Blocks.AZALEA_LEAVES.defaultBlockState(), 0, 3.5, 0, 4.6, 1.6, 4.6).swaying(1),
                    Part.of(Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState(), 0.2, 4.8, -0.2, 3.3, 1.2, 3.3).swaying(1.2),
                    Part.of(Blocks.CHERRY_LEAVES.defaultBlockState(), 0.6, 5.7, -0.3, 2.0, 0.8, 2.0).swaying(1.5),
                    Part.of(Blocks.OCHRE_FROGLIGHT.defaultBlockState(), 1.6, 3.4, 0.6, 0.25, 0.25, 0.25).lit(),
                    Part.of(Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState(), -1.4, 3.6, -0.9, 0.25, 0.25, 0.25).lit(),
                    Part.of(Blocks.VERDANT_FROGLIGHT.defaultBlockState(), 0.4, 3.3, 1.7, 0.25, 0.25, 0.25).lit())));

    /** A graft's blooms: the block it shows in its host's crown. */
    static final Map<String, BlockState> BLOOM = Map.ofEntries(
            Map.entry("thorn", BERRIES), Map.entry("mend", Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState()),
            Map.entry("spitter", Blocks.MELON.defaultBlockState()), Map.entry("ward", Blocks.OAK_LEAVES.defaultBlockState()),
            Map.entry("cactus", Blocks.CACTUS.defaultBlockState()), Map.entry("frost", Blocks.BLUE_ICE.defaultBlockState()),
            Map.entry("snare", Blocks.JUNGLE_LEAVES.defaultBlockState()), Map.entry("bog", Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState()),
            Map.entry("spore", Blocks.RED_MUSHROOM_BLOCK.defaultBlockState()), Map.entry("kelp", Blocks.SEA_LANTERN.defaultBlockState()),
            Map.entry("ember", Blocks.SHROOMLIGHT.defaultBlockState()), Map.entry("chorus", Blocks.CHORUS_FLOWER.defaultBlockState()),
            Map.entry("lamp", Blocks.OCHRE_FROGLIGHT.defaultBlockState()), Map.entry("chitin", Blocks.SCULK.defaultBlockState()));

    public GrovePlantRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.4f;
    }

    /**
     * A seedling (not working yet) is a sprout on a patch of turned earth, so it reads as "still growing" at a glance;
     * at {@link GroveSpec#ACT_FROM} it comes up as its species, at half its size.
     */
    static final List<Part> SEEDLING = List.of(
            Part.of(Blocks.ROOTED_DIRT.defaultBlockState(), 0, 0, 0, 0.7, 0.06, 0.7),
            Part.of(Blocks.OAK_SAPLING.defaultBlockState(), 0, 0.04, 0, 0.8, 0.8, 0.8).swaying(4),
            Part.of(Blocks.MOSS_CARPET.defaultBlockState(), 0.18, 0.04, -0.15, 0.3, 1, 0.3));
    static final List<Part> TREE_SEEDLING = List.of(
            Part.of(Blocks.ROOTED_DIRT.defaultBlockState(), 0, 0, 0, 1.2, 0.08, 1.2),
            Part.of(Blocks.DARK_OAK_SAPLING.defaultBlockState(), 0, 0.06, 0, 1.3, 1.3, 1.3).swaying(3),
            Part.of(Blocks.VERDANT_FROGLIGHT.defaultBlockState(), 0.3, 0.06, 0.25, 0.14, 0.14, 0.14).lit());

    @Override
    public void render(GrovePlant e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        float phase = (e.getId() % 17) * 0.7f;
        float wind = Mth.sin(t * 0.05f + phase);
        if (e.growth() < GroveSpec.ACT_FROM) {
            // A sprout swelling from half to whole size as it nears coming up.
            float sprout = 0.5f + 0.5f * e.growth() / (float) GroveSpec.ACT_FROM;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
            pose.scale(sprout, sprout, sprout);
            for (Part p : e.tree() ? TREE_SEEDLING : SEEDLING) draw(p, pose, buffers, light, wind, 0);
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
            return;
        }
        List<Part> parts = LOOKS.getOrDefault(e.tree() ? "tree" : e.species(), LOOKS.get("thorn"));
        float s = GrovePlant.scale(e.growth());
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        // A wall keeps its width while it grows up; everything else grows whole.
        boolean wall = !e.tree() && e.species().equals("thorn");
        pose.scale(wall ? Math.max(0.6f, s) : s, s, wall ? Math.max(0.6f, s) : s);
        float top = 0;
        for (Part p : parts) {
            draw(p, pose, buffers, light, wind, e.aim() - e.getYRot());
            top = Math.max(top, p.y() + p.sy() * 0.6f);
        }
        if (!e.graft().isEmpty() && !e.tree()) {
            BlockState bloom = BLOOM.get(e.graft());
            if (bloom != null) {
                draw(Part.of(bloom, 0.32, top - 0.15, 0.2, 0.28, 0.28, 0.28).swaying(3), pose, buffers, light, wind, 0);
                draw(Part.of(bloom, -0.3, top - 0.3, -0.22, 0.24, 0.24, 0.24).swaying(3), pose, buffers, light, wind, 0);
            }
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void draw(Part p, PoseStack pose, MultiBufferSource buffers, int light, float wind, float aim) {
        pose.pushPose();
        if (p.aims()) pose.mulPose(Axis.YP.rotationDegrees(-aim));
        pose.translate(p.x(), p.y(), p.z());
        if (p.sway() != 0) {
            pose.mulPose(Axis.ZP.rotationDegrees(wind * p.sway()));
            pose.mulPose(Axis.XP.rotationDegrees(wind * p.sway() * 0.6f));
        }
        if (p.yaw() != 0) pose.mulPose(Axis.YP.rotationDegrees(p.yaw()));
        if (p.tilt() != 0) pose.mulPose(Axis.ZP.rotationDegrees(p.tilt()));
        pose.scale(p.sx(), p.sy(), p.sz());
        pose.translate(-0.5, 0, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(p.state(), pose, buffers, p.glow() ? LightTexture.FULL_BRIGHT : light,
                OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(GrovePlant e) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    /** Registers the renderer. */
    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(GroveContent.PLANT.get(), GrovePlantRenderer::new);
        }
    }
}
