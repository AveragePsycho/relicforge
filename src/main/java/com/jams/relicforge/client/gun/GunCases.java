package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.workshop.Frames;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Spent cases (Jams 2026-12-15, mockups/rounds approved; they were a flat gold nugget particle): a small 3D case of the
 * gun's kind flipped out of the port, tumbling, bouncing once or twice where it lands and lying there a moment before it
 * shrinks away. Client-only and capped; nothing is kept or sent.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GunCases {
    private GunCases() {}

    /** Model px to blocks: a rifle case comes out about 0.13 blocks long. */
    static final float SCALE = 0.3f;
    private static final int CAP = 64, LIFE = 70, SHRINK = 10;
    private static final RandomSource R = RandomSource.create();

    private static final class Case {
        final String kind;
        Vec3 pos, prev, vel;
        float yaw, pitch, roll, prevPitch, prevRoll, spinP, spinR;
        int age;
        boolean resting;

        Case(String kind, Vec3 pos, Vec3 vel, float yaw) {
            this.kind = kind;
            this.pos = this.prev = pos;
            this.vel = vel;
            this.yaw = yaw;
        }
    }

    private static final List<Case> CASES = new ArrayList<>();

    /** The case a gun throws, by its report class: pistol, rifle, heavy or shell; null for a coil gun (no case). */
    @Nullable
    public static String kindOf(ItemStack stack) {
        var p = Frames.profile(stack);
        if (p == null) return null;
        return switch (com.jams.relicforge.gun.GunService.soundClass(p, stack)) {
            case "coil" -> null;
            case "heavy" -> "heavy";
            case "shotgun" -> "shell";
            case "compact" -> "pistol";
            default -> "rifle";
        };
    }

    @Nullable
    static String kindOf(@Nullable Entity shooter) {
        return shooter instanceof LivingEntity le ? kindOf(le.getMainHandItem()) : null;
    }

    /** Throws a case from {@code at}, out to the {@code right} and up, the way {@code dir} points the gun. */
    static void eject(ClientLevel level, String kind, Vec3 at, Vec3 dir, Vec3 right) {
        if (CASES.size() >= CAP) CASES.remove(0);
        Vec3 v = right.scale(0.13 + R.nextDouble() * 0.06).add(0, 0.13 + R.nextDouble() * 0.06, 0).add(dir.scale(-0.03 + R.nextDouble() * 0.02));
        // lies across the bore, mouth forward-right, as it leaves the port
        float yaw = (float) (Mth.atan2(dir.x, dir.z) * Mth.RAD_TO_DEG) + 90 + (R.nextFloat() - 0.5f) * 30;
        Case c = new Case(kind, at, v, -yaw);
        c.spinP = 28 + R.nextFloat() * 30;
        c.spinR = (R.nextFloat() - 0.5f) * 40;
        CASES.add(c);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASES.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().isPaused()) {
            if (level == null) CASES.clear();
            return;
        }
        for (Iterator<Case> it = CASES.iterator(); it.hasNext(); ) {
            Case c = it.next();
            if (++c.age > LIFE) {
                it.remove();
                continue;
            }
            c.prev = c.pos;
            c.prevPitch = c.pitch;
            c.prevRoll = c.roll;
            if (c.resting) continue;
            c.vel = c.vel.add(0, -0.045, 0).scale(0.98);
            Vec3 next = c.pos.add(c.vel);
            double floor = floorAt(level, next);
            if (next.y <= floor + 0.03 && c.vel.y < 0) {
                next = new Vec3(next.x, floor + 0.03, next.z);
                if (c.vel.y > -0.12) {
                    // settled: lies on its side
                    c.resting = true;
                    c.pitch = Math.round(c.pitch / 180f) * 180f;
                    c.roll = 0;
                    c.vel = Vec3.ZERO;
                } else {
                    c.vel = new Vec3(c.vel.x * 0.55, -c.vel.y * 0.35, c.vel.z * 0.55);
                    c.spinP *= -0.5f;
                    c.spinR *= 0.5f;
                }
            } else if (hitsWall(level, next)) {
                c.vel = new Vec3(-c.vel.x * 0.3, c.vel.y, -c.vel.z * 0.3);
                next = c.pos.add(0, c.vel.y, 0);
            }
            c.pos = next;
            c.pitch += c.spinP;
            c.roll += c.spinR;
        }
    }

    /** The top of what's under {@code p} within its own block or the one below, or far down if nothing. */
    private static double floorAt(ClientLevel level, Vec3 p) {
        BlockPos at = BlockPos.containing(p);
        for (BlockPos b : new BlockPos[]{at, at.below()}) {
            VoxelShape s = level.getBlockState(b).getCollisionShape(level, b);
            if (s.isEmpty()) continue;
            double top = b.getY() + s.max(net.minecraft.core.Direction.Axis.Y);
            if (top <= p.y + 0.25) return top;
        }
        return -1e9;
    }

    private static boolean hitsWall(ClientLevel level, Vec3 p) {
        BlockPos b = BlockPos.containing(p);
        VoxelShape s = level.getBlockState(b).getCollisionShape(level, b);
        return !s.isEmpty() && b.getY() + s.max(net.minecraft.core.Direction.Axis.Y) > p.y + 0.05;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CASES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (Case c : CASES) {
            List<BakedQuad> quads = GunModels.roundQuads(c.kind, false);
            if (quads.isEmpty()) continue;
            Vec3 p = c.prev.lerp(c.pos, pt);
            float k = c.age > LIFE - SHRINK ? Math.max(0, (LIFE - c.age - pt) / SHRINK) : 1;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p));
            ps.pushPose();
            ps.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            ps.mulPose(Axis.YP.rotationDegrees(c.yaw));
            ps.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(pt, c.prevPitch, c.pitch)));
            ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, c.prevRoll, c.roll)));
            ps.scale(SCALE * k, SCALE * k, SCALE * k);
            ps.translate(-0.5, -0.5, -0.5);
            for (BakedQuad q : quads) vc.putBulkData(ps.last(), q, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
            ps.popPose();
        }
        buffers.endBatch(Sheets.cutoutBlockSheet());
    }
}
