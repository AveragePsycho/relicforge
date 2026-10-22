package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.role.RoleLoadout;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ore sense and life sense, and reveals (rf225, client.form.ClientReveal): outlines drawn through walls, seen only by the wearer. Ores are tinted
 * by what they hold; creatures red if hostile, green if not, white for players. Ores are scanned
 * every half second; creatures are drawn where they are each frame.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SenseRenderer {
    private SenseRenderer() {}

    private static final int SCAN_EVERY = 10;
    private static final int MAX_ORES = 320;

    private record Ore(BlockPos pos, int color) {}

    private static List<Ore> ores = List.of();
    /** Our own buffer, so drawing late never flushes or disturbs the level renderer's. */
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(16384));

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            ores = List.of();
            return;
        }
        RoleLoadout l = ClientCoreState.loadout();
        // rf225: a reveal of ores or blocks (client.form.ClientReveal) scans beside ore sense.
        var reveal = com.jams.relicforge.client.form.ClientReveal.scan();
        boolean oreSense = l.has("ore_sense");
        if (!oreSense && reveal == null) {
            ores = List.of();
            return;
        }
        if (player.tickCount % SCAN_EVERY != 0 && !com.jams.relicforge.client.form.ClientReveal.takeRescan()) return;
        double oreR = oreSense ? l.magnitude("ore_sense") : 0, revealR = reveal != null ? reveal.radius() : 0;
        int r = (int) Math.ceil(Math.max(oreR, revealR));
        double r2 = Math.max(oreR, revealR) * Math.max(oreR, revealR);
        BlockPos center = player.blockPosition();
        Level level = player.level();
        List<Ore> found = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 > r2) continue;
                    p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (oreSense && d2 <= oreR * oreR && s.is(Tags.Blocks.ORES)) {
                        found.add(new Ore(p.immutable(), oreColor(s)));
                    } else if (reveal != null && d2 <= revealR * revealR && reveal.matches(s)) {
                        found.add(new Ore(p.immutable(), reveal.ores() ? oreColor(s) : reveal.color() & 0xFFFFFF));
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(o -> o.pos().distSqr(center)));
        ores = found.size() > MAX_ORES ? List.copyOf(found.subList(0, MAX_ORES)) : List.copyOf(found);
    }

    /** What colour an ore glows: from its name, so other mods' ores of the same metals match. */
    static int oreColor(BlockState s) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        String n = id == null ? "" : id.getPath();
        if (n.contains("diamond")) return 0x4FE3E0;
        if (n.contains("emerald")) return 0x3BE36A;
        if (n.contains("gold")) return 0xFFD23F;
        if (n.contains("iron")) return 0xD8AF93;
        if (n.contains("copper")) return 0xE07A3C;
        if (n.contains("coal")) return 0x5A5A5A;
        if (n.contains("redstone")) return 0xFF2A2A;
        if (n.contains("lapis")) return 0x2F5BFF;
        if (n.contains("quartz")) return 0xF2EEE6;
        if (n.contains("debris") || n.contains("netherite")) return 0x8A5A44;
        return 0xE05BFF;
    }

    private static final org.joml.Matrix4f view = new org.joml.Matrix4f();
    private static final org.joml.Matrix3f viewNormal = new org.joml.Matrix3f();
    private static boolean haveView;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !ShaderPacks.inShadowPass()) {
            view.set(event.getPoseStack().last().pose());
            viewNormal.set(event.getPoseStack().last().normal());
            haveView = true;
            return;
        }
        // After the whole level, Fabulous graphics' layer merge included: drawn earlier, the lines land in
        // the translucent layer and that merge puts them back behind the walls.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        RoleLoadout l = ClientCoreState.loadout();
        // rf122: a metamorph's many eyes see the living too.
        boolean eyes = com.jams.relicforge.client.shape.ClientShapes.seesLife();
        boolean life = l.has("life_sense") || eyes;
        // rf225: a reveal of creatures (client.form.ClientReveal) sees some or all of them, as far as it reaches.
        var reveal = com.jams.relicforge.client.form.ClientReveal.sight();
        if (ores.isEmpty() && !life && reveal == null) return;

        Vec3 cam = event.getCamera().getPosition();
        // The view is built from the camera here rather than taken from the event: at AFTER_LEVEL the
        // event's pose stack no longer carries the camera's rotation, which left the outlines turning
        // with the screen instead of sitting on what they mark.
        // rf483: the view is the one AFTER_PARTICLES saw this frame, so under a shader pack (which moves view bobbing
        // into that pose stack) the outlines bob with the world instead of holding still while it sways.
        PoseStack pose = new PoseStack();
        if (haveView) {
            pose.last().pose().set(view);
            pose.last().normal().set(viewNormal);
        } else {
            pose.mulPose(Axis.XP.rotationDegrees(event.getCamera().getXRot()));
            pose.mulPose(Axis.YP.rotationDegrees(event.getCamera().getYRot() + 180.0f));
        }
        MultiBufferSource.BufferSource buffers = BUFFERS;
        VertexConsumer lines = buffers.getBuffer(RelicRenderTypes.SEE_THROUGH_LINES);

        var scan = com.jams.relicforge.client.form.ClientReveal.scan();
        double oreRange = Math.max(1, Math.max(l.magnitude("ore_sense"), scan != null ? scan.radius() : 0));
        for (Ore o : ores) {
            double d = Math.sqrt(o.pos().distToCenterSqr(cam));
            float a = (float) Math.max(0.25, 0.9 - 0.6 * d / oreRange);
            box(pose, lines, new AABB(o.pos()).deflate(0.06).move(cam.reverse()), o.color(), a);
        }

        if (life || reveal != null) {
            double lifeRange = Math.max(l.has("life_sense") ? l.magnitude("life_sense") : 0,
                    eyes ? com.jams.relicforge.core.shape.ShapeRules.SIGHT_RANGE : 0);
            double revealRange = reveal != null ? reveal.radius() : 0;
            double range = Math.max(lifeRange, revealRange);
            float pt = event.getPartialTick();
            for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
                    e -> e != player && e.isAlive() && !e.isSpectator())) {
                double d2 = e.distanceToSqr(player);
                if (d2 > lifeRange * lifeRange && (reveal == null || d2 > revealRange * revealRange || !reveal.sees(e))) continue;
                Vec3 at = e.getPosition(pt);
                AABB box = e.getBoundingBox().move(at.subtract(e.position()));
                int color = e instanceof Player ? 0xFFFFFF : e instanceof Enemy ? 0xFF3B3B : 0x52E07A;
                double d = Math.sqrt(d2);
                box(pose, lines, box.move(cam.reverse()), color, (float) Math.max(0.3, 0.95 - 0.6 * d / range));
            }
        }
        // The render type's "no depth test" only skips turning the test on; the level renderer
        // leaves it on, so it has to be switched off here for the lines to show through walls.
        // Draw against a plain model-view (our pose already holds the whole view), whatever the
        // level renderer left there.
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        buffers.endBatch(RelicRenderTypes.SEE_THROUGH_LINES);
        RenderSystem.enableDepthTest();
        modelView.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private static void box(PoseStack pose, VertexConsumer lines, AABB box, int rgb, float alpha) {
        LevelRenderer.renderLineBox(pose, lines, box,
                ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha);
    }
}
