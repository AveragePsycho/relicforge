package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.VisibleShifts;
import com.jams.relicforge.network.ShiftPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * The client's half of a Backrooms shift in sight (backrooms.VisibleShifts). The warning sifts ceiling dust down the
 * lines that will move. The move draws every block on its way: what's leaving sinks into the floor (or lifts into the
 * ceiling), what's coming rises out of the floor (or lowers from it), each when the wave reaches it, eased in and out.
 * The real blocks are air meanwhile; a block that's arriving is drawn until the real one is there. Nothing here touches
 * the world.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ShiftClient {
    private ShiftClient() {}

    /** A ghost: where it stands, what it is, whether it's arriving, how far it travels (+ up), when it starts. */
    record Ghost(BlockPos pos, BlockState state, boolean arriving, int travel, long start) {}

    /** Dust falling over a column until {@code until}: x, z, the ceiling's underside y. */
    record Dust(int x, int z, int y, BlockState ceiling, long until) {}

    private static final List<Ghost> GHOSTS = new ArrayList<>();
    private static final List<Dust> DUST = new ArrayList<>();
    /** How long an arrived ghost waits for its real block before giving up. */
    static final int LINGER = 40;

    public static void receive(int kind, int[] ints, long[] positions) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long now = level.getGameTime();
        if (kind == ShiftPacket.WARN && ints.length >= 6) {
            int ceiling = ints[5];
            for (int i = 6; i + 1 < ints.length; i += 2) {
                BlockState c = level.getBlockState(new BlockPos(ints[i], ceiling, ints[i + 1]));
                if (c.isAir()) continue;
                DUST.add(new Dust(ints[i], ints[i + 1], ceiling, c, now + VisibleShifts.WARN + VisibleShifts.MOVE / 2));
            }
        } else if (kind == ShiftPacket.MOVE) {
            int n = Math.min(positions.length, ints.length / 4);
            for (int i = 0; i < n; i++) {
                BlockPos p = BlockPos.of(positions[i]);
                BlockState from = Block.stateById(ints[i * 4]), to = Block.stateById(ints[i * 4 + 1]);
                int travel = ints[i * 4 + 2];
                long start = now + ints[i * 4 + 3];
                if (travel == 0) continue;
                if (!from.isAir()) GHOSTS.add(new Ghost(p, from, false, travel, start));
                if (!to.isAir()) GHOSTS.add(new Ghost(p, to, true, travel, start));
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            GHOSTS.clear();
            DUST.clear();
            return;
        }
        long now = level.getGameTime();
        DUST.removeIf(d -> now > d.until());
        for (Dust d : DUST) {
            if (level.random.nextFloat() > 0.35f) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, d.ceiling()),
                    d.x() + level.random.nextDouble(), d.y() - 0.05, d.z() + level.random.nextDouble(), 0, 0, 0);
        }
        GHOSTS.removeIf(g -> {
            long end = g.start() + VisibleShifts.TRAVEL;
            if (!g.arriving()) return now > end;
            return now > end + LINGER || (now > end && level.getBlockState(g.pos()) == g.state());
        });
    }

    /** Eased 0..1 over the ghost's own move. */
    private static float progress(Ghost g, long now, float partial) {
        float t = (now - g.start() + partial) / VisibleShifts.TRAVEL;
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long now = level.getGameTime();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        for (Ghost g : GHOSTS) {
            if (g.state().getRenderShape() != RenderShape.MODEL) continue;
            float k = progress(g, now, partial);
            // Leaving: from where it stood to inside the floor (or ceiling). Arriving: the other way.
            float off = g.travel() * (g.arriving() ? 1 - k : k);
            if (g.arriving() && now < g.start()) off = g.travel(); // still hidden in the floor
            int light = LevelRenderer.getLightColor(level, g.pos());
            pose.pushPose();
            pose.translate(g.pos().getX() - cam.x, g.pos().getY() + off - cam.y, g.pos().getZ() - cam.z);
            blocks.renderSingleBlock(g.state(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        buffers.endBatch();
    }
}
