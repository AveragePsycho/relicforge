package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.AirDistortion;
import com.jams.relicforge.network.VanishPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Invisibility on the client (rf100): a vanished player isn't drawn at all, armour and held items
 * included. What gives them away is physical: the air bends round them as they move (the rf79 shader),
 * and they leave footprints pressed into sand, snow, gravel and mud. Truesight sees them whole
 * ({@link ClientTruesight}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientVanish {
    private ClientVanish() {}

    private static final class Walker {
        int lastStep;
        Vec3 lastShimmer = Vec3.ZERO;
    }

    private record Print(double x, double y, double z, double yaw, int side, int rgb, long born) {}

    private static final Map<Integer, Walker> HIDDEN = new HashMap<>();
    private static final List<Print> PRINTS = new ArrayList<>();
    private static final int PRINT_TICKS = 300, MAX_PRINTS = 200;

    public static void apply(VanishPacket msg) {
        if (msg.hidden()) HIDDEN.putIfAbsent(msg.entityId(), new Walker());
        else HIDDEN.remove(msg.entityId());
    }

    public static boolean hidden(Entity e) {
        return HIDDEN.containsKey(e.getId());
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        HIDDEN.clear();
        PRINTS.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        if (HIDDEN.containsKey(p.getId()) && !ClientTruesight.sees(p)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        PRINTS.removeIf(p -> now - p.born > PRINT_TICKS);
        if (HIDDEN.isEmpty()) return;
        for (var en : HIDDEN.entrySet()) {
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Walker w = en.getValue();
            // The shimmer: a small bend in the air where the body passes.
            Vec3 chest = p.position().add(0, p.getBbHeight() * 0.55, 0);
            if (chest.distanceToSqr(w.lastShimmer) > 0.6 * 0.6) {
                w.lastShimmer = chest;
                if (p != mc.player || !mc.options.getCameraType().isFirstPerson()) AirDistortion.wave(chest, 0.7f, 0.12f, false);
            }
            step(mc.level, p, w, now);
        }
    }

    /** Each footfall on soft ground presses a print into it. */
    private static void step(ClientLevel level, Player p, Walker w, long now) {
        if (!p.onGround()) return;
        int step = (int) Math.floor(p.walkAnimation.position() * 0.6662 / Math.PI);
        if (step == w.lastStep) return;
        w.lastStep = step;
        if (p.walkAnimation.speed() < 0.15f) return;
        int side = (step & 1) == 0 ? 1 : -1;
        double yaw = Math.toRadians(p.yBodyRot);
        double rx = -Math.cos(yaw) * 0.13 * side, rz = -Math.sin(yaw) * 0.13 * side;
        Vec3 foot = p.position().add(rx, 0, rz);
        BlockPos below = BlockPos.containing(foot.x, foot.y - 0.05, foot.z);
        BlockState ground = level.getBlockState(below);
        BlockState at = level.getBlockState(BlockPos.containing(foot));
        BlockState soft = at.is(Blocks.SNOW) ? at : ground;
        if (!soft(soft)) return;
        double top = soft.is(Blocks.SNOW) ? BlockPos.containing(foot).getY() + soft.getCollisionShape(level, BlockPos.containing(foot)).max(net.minecraft.core.Direction.Axis.Y)
                : below.getY() + 1;
        int rgb = soft.getMapColor(level, below).col;
        if (PRINTS.size() >= MAX_PRINTS) PRINTS.remove(0);
        PRINTS.add(new Print(foot.x, top + 0.012, foot.z, p.yBodyRot, side, rgb, now));
    }

    private static boolean soft(BlockState s) {
        return s.is(BlockTags.SAND) || s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.GRAVEL)
                || s.is(Blocks.MUD) || s.is(Blocks.CLAY) || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.FARMLAND)
                || s.is(Blocks.SUSPICIOUS_SAND) || s.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || PRINTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        long now = mc.level.getGameTime();
        for (Print p : PRINTS) {
            if (cam.distanceToSqr(p.x, p.y, p.z) > 48 * 48) continue;
            float fade = (float) Math.min(1, (PRINT_TICKS - (now - p.born)) / 60.0);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x, p.y + 0.5, p.z));
            FormDraw d = new FormDraw(pose, buffers, cam, camera, light, 0);
            int rgb = darker(p.rgb);
            double yaw = Math.toRadians(p.yaw);
            double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
            // A sole and a heel, pressed in a shade darker than the ground.
            print(d, p, fx, fz, rx, rz, 0.06, 0.10, 0.055, rgb, 0.55f * fade);
            print(d, p, fx, fz, rx, rz, -0.11, -0.03, 0.045, rgb, 0.55f * fade);
        }
        buffers.endBatch(ClientForms.LIT);
    }

    private static void print(FormDraw d, Print p, double fx, double fz, double rx, double rz, double from, double to, double half,
                              int rgb, float alpha) {
        double[] a = {p.x + fx * from - rx * half, p.y, p.z + fz * from - rz * half};
        double[] b = {p.x + fx * from + rx * half, p.y, p.z + fz * from + rz * half};
        double[] c = {p.x + fx * to + rx * half * 0.85, p.y, p.z + fz * to + rz * half * 0.85};
        double[] e = {p.x + fx * to - rx * half * 0.85, p.y, p.z + fz * to - rz * half * 0.85};
        d.quad(a, b, c, e, rgb, alpha);
    }

    private static int darker(int rgb) {
        int r = (int) (((rgb >> 16) & 0xFF) * 0.55), g = (int) (((rgb >> 8) & 0xFF) * 0.55), b = (int) ((rgb & 0xFF) * 0.55);
        return (r << 16) | (g << 8) | b;
    }
}
