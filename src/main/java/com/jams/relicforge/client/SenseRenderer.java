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
 * Ore sense and life sense: outlines drawn through walls, seen only by the wearer. Ores are tinted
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
        if (!l.has("ore_sense")) {
            ores = List.of();
            return;
        }
        if (player.tickCount % SCAN_EVERY != 0) return;
        int r = (int) Math.ceil(l.magnitude("ore_sense"));
        double r2 = l.magnitude("ore_sense") * l.magnitude("ore_sense");
        BlockPos center = player.blockPosition();
        Level level = player.level();
        List<Ore> found = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = level.getBlockState(p);
                    if (!s.is(Tags.Blocks.ORES)) continue;
                    found.add(new Ore(p.immutable(), oreColor(s)));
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

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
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
        if (ores.isEmpty() && !life) return;

        Vec3 cam = event.getCamera().getPosition();
        // The view is built from the camera here rather than taken from the event: at AFTER_LEVEL the
        // event's pose stack no longer carries the camera's rotation, which left the outlines turning
        // with the screen instead of sitting on what they mark.
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.XP.rotationDegrees(event.getCamera().getXRot()));
        pose.mulPose(Axis.YP.rotationDegrees(event.getCamera().getYRot() + 180.0f));
        MultiBufferSource.BufferSource buffers = BUFFERS;
        VertexConsumer lines = buffers.getBuffer(RelicRenderTypes.SEE_THROUGH_LINES);

        double oreRange = Math.max(1, l.magnitude("ore_sense"));
        for (Ore o : ores) {
            double d = Math.sqrt(o.pos().distToCenterSqr(cam));
            float a = (float) Math.max(0.25, 0.9 - 0.6 * d / oreRange);
            box(pose, lines, new AABB(o.pos()).deflate(0.06).move(cam.reverse()), o.color(), a);
        }

        if (life) {
            double range = Math.max(l.has("life_sense") ? l.magnitude("life_sense") : 0,
                    eyes ? com.jams.relicforge.core.shape.ShapeRules.SIGHT_RANGE : 0);
            float pt = event.getPartialTick();
            for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
                    e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= range * range)) {
                Vec3 at = e.getPosition(pt);
                AABB box = e.getBoundingBox().move(at.subtract(e.position()));
                int color = e instanceof Player ? 0xFFFFFF : e instanceof Enemy ? 0xFF3B3B : 0x52E07A;
                double d = Math.sqrt(e.distanceToSqr(player));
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
