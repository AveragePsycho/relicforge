package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.Rubble;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Turret heads (rf94): built of the pillar's own top block (its texture on every face), a collar, a turning
 * head and a barrel. The head follows what the server says it watches with a short lag, sweeps slowly
 * when there's nothing, rises out of the block grinding when the turret wakes, and kicks back as it
 * fires (the barrel slides in, the head nods up, grit puffs from the mouth). The real block never moves.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientTurrets {
    private ClientTurrets() {}

    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final float TURN = 0.2f, RISE_TICKS = 18, RECOIL_TICKS = 8;
    /** Where the head turns, above the block's centre (rune.Turrets.PIVOT). */
    private static final float PIVOT = 0.84f;
    private static final Random RANDOM = new Random();
    private static final Map<Long, Head> HEADS = new HashMap<>();

    private static final class Head {
        float yaw, pitch, prevYaw, prevPitch;
        int watching = -1;
        long risenAt = Long.MIN_VALUE, firedAt = Long.MIN_VALUE;
    }

    private static Head head(long pos) {
        return HEADS.computeIfAbsent(pos, k -> {
            Head h = new Head();
            h.yaw = h.prevYaw = (float) (Math.floorMod(k * 2654435761L, 628L) / 100.0);
            return h;
        });
    }

    public static void watch(long pos, int entity) {
        head(pos).watching = entity;
    }

    /** The turret just woke: the head grinds up out of the block. */
    public static void rise(long pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Head h = head(pos);
        h.risenAt = level.getGameTime();
        BlockPos p = BlockPos.of(pos);
        BlockState state = level.getBlockState(p);
        if (state.isAir()) return;
        for (int i = 0; i < 10; i++) {
            Vec3 at = Vec3.atCenterOf(p).add((RANDOM.nextDouble() - 0.5) * 0.6, 0.52, (RANDOM.nextDouble() - 0.5) * 0.6);
            Rubble.throwChunk(level, state, p, at, new Vec3((RANDOM.nextDouble() - 0.5) * 0.15, 0.12 + RANDOM.nextDouble() * 0.1,
                    (RANDOM.nextDouble() - 0.5) * 0.15), 0.05f + RANDOM.nextFloat() * 0.05f, 20 + RANDOM.nextInt(20));
        }
        level.playLocalSound(p, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8f, 0.6f, false);
    }

    /** It fired: recoil and a puff from the mouth. */
    public static void recoil(long pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Head h = head(pos);
        h.firedAt = level.getGameTime();
        BlockPos p = BlockPos.of(pos);
        BlockState state = level.getBlockState(p);
        if (state.isAir()) return;
        Vec3 dir = dir(h.yaw, h.pitch);
        Vec3 mouth = Vec3.atCenterOf(p).add(0, PIVOT, 0).add(dir.scale(0.68));
        for (int i = 0; i < 6; i++) {
            Vec3 v = dir.scale(0.08 + RANDOM.nextDouble() * 0.08).add((RANDOM.nextDouble() - 0.5) * 0.05, RANDOM.nextDouble() * 0.04,
                    (RANDOM.nextDouble() - 0.5) * 0.05);
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), mouth.x, mouth.y, mouth.z, v.x, v.y, v.z);
        }
        level.addParticle(ParticleTypes.POOF, mouth.x, mouth.y, mouth.z, dir.x * 0.05, dir.y * 0.05, dir.z * 0.05);
        level.playLocalSound(p, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 1f, 0.5f, false);
    }

    private static Vec3 dir(float yaw, float pitch) {
        return new Vec3(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            HEADS.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Map.Entry<Long, Head> e : HEADS.entrySet()) {
            Head h = e.getValue();
            h.prevYaw = h.yaw;
            h.prevPitch = h.pitch;
            Entity t = h.watching < 0 ? null : mc.level.getEntity(h.watching);
            if (t != null && t.isAlive()) {
                Vec3 from = Vec3.atCenterOf(BlockPos.of(e.getKey())).add(0, PIVOT, 0);
                Vec3 d = t.position().add(0, t.getBbHeight() * 0.55, 0).subtract(from);
                float yaw = (float) Math.atan2(d.x, d.z);
                float pitch = (float) Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z));
                h.yaw += Mth.wrapDegrees((float) Math.toDegrees(yaw - h.yaw)) * Mth.DEG_TO_RAD * TURN;
                h.pitch += (Mth.clamp(pitch, -0.9f, 1.1f) - h.pitch) * TURN;
            } else {
                h.yaw += 0.012f;                       // a slow watchful sweep
                h.pitch += (0 - h.pitch) * 0.05f;
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) HEADS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) return;
        // Oculus runs the block stages again for its shadow pass, in the shadow's pose: drawn there, the cuts
        // could land out in the air in the next frame (rf359).
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Set<Long> seen = new HashSet<>();
        float pt = event.getPartialTick(), now = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = null;
        for (ClientInscriptions.Face f : ClientInscriptions.turrets()) {
            BlockPos pos = f.pos();
            if (pos.distToCenterSqr(cam) > 64 * 64) continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            seen.add(pos.asLong());
            if (vc == null) vc = buffers.getBuffer(BLOCKS);
            Head h = head(pos.asLong());
            TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
            int light = LevelRenderer.getLightColor(level, pos.above());
            float rise = h.risenAt == Long.MIN_VALUE ? 1 : Mth.clamp((now - h.risenAt) / RISE_TICKS, 0, 1);
            rise = 1 - (1 - rise) * (1 - rise);
            float since = now - h.firedAt, kick = h.firedAt == Long.MIN_VALUE || since > RECOIL_TICKS ? 0 : (float) Math.exp(-since / 2.5);
            float yaw = Mth.rotLerp(pt, h.prevYaw * Mth.RAD_TO_DEG, h.yaw * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            float pitch = Mth.lerp(pt, h.prevPitch, h.pitch) + kick * 0.12f;
            float sink = (1 - rise) * 0.5f;
            draw(vc, event.getPoseStack(), cam, pos, sprite, light, yaw, pitch, sink, kick);
        }
        if (vc != null) buffers.endBatch(BLOCKS);
        HEADS.entrySet().removeIf(e -> !seen.contains(e.getKey()) && e.getValue().watching < 0);
    }

    private static void draw(VertexConsumer vc, PoseStack stack, Vec3 cam, BlockPos pos, TextureAtlasSprite sprite, int light,
                             float yaw, float pitch, float sink, float kick) {
        stack.pushPose();
        stack.translate(pos.getX() + 0.5 - cam.x, pos.getY() + 0.5 - cam.y - sink, pos.getZ() + 0.5 - cam.z);
        // The collar, set into the top face.
        cube(vc, stack, -0.3f, 0.5f, -0.3f, 0.3f, 0.62f, 0.3f, sprite, light, 0.7f);
        stack.translate(0, PIVOT, 0);
        stack.mulPose(com.mojang.math.Axis.YP.rotation(yaw));
        stack.mulPose(com.mojang.math.Axis.XP.rotation(-pitch));
        // The head, a little squat; a brow over the barrel.
        cube(vc, stack, -0.3f, -0.22f, -0.3f, 0.3f, 0.2f, 0.3f, sprite, light, 1f);
        cube(vc, stack, -0.22f, 0.2f, -0.16f, 0.22f, 0.27f, 0.24f, sprite, light, 0.85f);
        // The barrel slides back into the head as it fires.
        float back = kick * 0.16f;
        cube(vc, stack, -0.1f, -0.1f, 0.2f - back, 0.1f, 0.1f, 0.62f - back, sprite, light, 0.9f);
        cube(vc, stack, -0.13f, -0.13f, 0.62f - back, 0.13f, 0.13f, 0.7f - back, sprite, light, 0.55f);
        stack.popPose();
    }

    /** A box textured with the block's face, its texture cut to the box's size; {@code shade} darkens it. */
    private static void cube(VertexConsumer vc, PoseStack stack, float x0, float y0, float z0, float x1, float y1, float z1,
                             TextureAtlasSprite sprite, int light, float shade) {
        PoseStack.Pose pose = stack.last();
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();
        float[][] faces = {
                // nx, ny, nz, then four corners
                {0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0},
                {0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1},
                {0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0},
                {0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1},
                {-1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0},
                {1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1}};
        int c = (int) (255 * shade);
        for (float[] f : faces) {
            // Texture: the face's two spanning axes, in sixteenths from its own corner, so each face shows a patch of the block.
            float amin = Float.MAX_VALUE, bmax = -Float.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                amin = Math.min(amin, f[0] != 0 ? f[5 + k * 3] : f[3 + k * 3]);
                bmax = Math.max(bmax, f[1] != 0 ? f[5 + k * 3] : f[4 + k * 3]);
            }
            for (int k = 0; k < 4; k++) {
                float x = f[3 + k * 3], y = f[4 + k * 3], z = f[5 + k * 3];
                float a = f[0] != 0 ? z : x, b = f[1] != 0 ? z : y;
                float u = sprite.getU(Mth.clamp((a - amin) * 16 + 2, 0, 16)), v = sprite.getV(Mth.clamp((bmax - b) * 16 + 2, 0, 16));
                vc.vertex(m, x, y, z).color(c, c, c, 255).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(n, f[0], f[1], f[2]).endVertex();
            }
        }
    }
}
