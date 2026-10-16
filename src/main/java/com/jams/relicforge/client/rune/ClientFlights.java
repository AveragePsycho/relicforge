package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.network.MachineFxPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What machine arrays move, seen moving (rf102): ferried, reaped, sown and crafted items arc through the
 * air from where they were to where they went, tumbling, and land with a puff; a signal is a chip of the
 * carved block flicked to the array that hears it, which clacks off its face and drops as rubble. The
 * real items moved at once on the server; these are only the show. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientFlights {
    private ClientFlights() {}

    private static final int MAX = 120;
    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static final Random RANDOM = new Random();

    private record Flight(byte kind, Vec3 from, Vec3 to, ItemStack stack, BlockState block, long born, int ticks, double arc, float spin) {
        Vec3 at(float age) {
            double t = Math.max(0, Math.min(1, age / ticks));
            return from.lerp(to, t).add(0, arc * 4 * t * (1 - t), 0);
        }
    }

    public static void receive(MachineFxPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        double d = msg.from().distanceTo(msg.to());
        BlockState block = msg.kind() == MachineFxPacket.SIGNAL ? Block.stateById(msg.block()) : null;
        ItemStack stack = block != null ? new ItemStack(block.getBlock().asItem()) : msg.stack();
        if (stack.isEmpty()) return;
        boolean chip = msg.kind() == MachineFxPacket.SIGNAL;
        int ticks = (int) Math.max(8, Math.min(26, 6 + d * (chip ? 1.1 : 1.6)));
        double arc = chip ? 0.15 + d * 0.06 : 0.3 + d * 0.12;
        if (FLIGHTS.size() >= MAX) FLIGHTS.remove(0);
        FLIGHTS.add(new Flight(msg.kind(), msg.from(), msg.to(), stack, block, level.getGameTime(), ticks, arc, RANDOM.nextFloat() * 360));
        if (chip) level.playLocalSound(BlockPos.containing(msg.from()), SoundEvents.CALCITE_HIT, SoundSource.BLOCKS, 0.6f, 1.6f, false);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FLIGHTS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        FLIGHTS.removeIf(f -> {
            if (now - f.born < f.ticks) return false;
            land(level, f);
            return true;
        });
    }

    private static void land(ClientLevel level, Flight f) {
        BlockPos at = BlockPos.containing(f.to);
        if (f.block != null) {
            // The chip clacks off the hearing face and drops.
            Vec3 back = f.from.subtract(f.to).normalize().scale(0.08);
            Rubble.throwChunk(level, f.block, at, f.to, back.add(0, 0.12, 0), 0.12f, 30);
            level.playLocalSound(at, f.block.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.7f, 1.4f, false);
            return;
        }
        for (int i = 0; i < 5; i++) {
            level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, f.stack), f.to.x, f.to.y, f.to.z,
                    (RANDOM.nextDouble() - 0.5) * 0.12, RANDOM.nextDouble() * 0.12, (RANDOM.nextDouble() - 0.5) * 0.12);
        }
        level.playLocalSound(at, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.25f, 0.8f + RANDOM.nextFloat() * 0.6f, false);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || FLIGHTS.isEmpty()) return;
        // Oculus runs the block stages again for its shadow pass, in the shadow's pose: drawn there, the cuts
        // could land out in the air in the next frame (rf359).
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        float now = level.getGameTime() + event.getPartialTick();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (Flight f : FLIGHTS) {
            float age = now - f.born;
            Vec3 p = f.at(age);
            stack.pushPose();
            stack.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            stack.mulPose(Axis.YP.rotationDegrees(f.spin + age * 24));
            stack.mulPose(Axis.XP.rotationDegrees(age * (f.block != null ? 40 : 14)));
            float s = f.block != null ? 0.45f : 0.9f;
            stack.scale(s, s, s);
            stack.translate(0, -0.125, 0);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
            mc.getItemRenderer().renderStatic(f.stack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, stack, buffers, level, 0);
            stack.popPose();
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) FLIGHTS.clear();
    }
}
