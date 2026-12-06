package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.network.TransitPacket;
import com.jams.relicforge.network.WorksFxPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Runeworks as clients see it: stacks sliding along channels (small items riding the groove from face to face),
 * fluid trickling along troughs, a Crushing Wheel's or Millstone's disc turning proud of its blocks while it works,
 * and each module's work thrown off as particles and sound (grit off a wheel, splashes over a basin, sparks and smoke
 * up a kiln's flue, bits falling through a sifter, a press's slam, a mould's hiss, frost off a chiller, steam off a
 * still, a cauldron's bubbling). The real items moved on the server; this is only the show. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWorks {
    private ClientWorks() {}

    private static final int MAX = 200;
    private static final double RANGE = 48;
    private static final Random RANDOM = new Random();
    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);

    private record Transit(ItemStack stack, long born, int ticks, List<double[]> points) {
        Vec3 at(float age) {
            if (points.size() == 1) return new Vec3(points.get(0)[0], points.get(0)[1], points.get(0)[2]);
            double t = Math.max(0, Math.min(1, age / Math.max(1, ticks))) * (points.size() - 1);
            int i = Math.min(points.size() - 2, (int) Math.floor(t));
            double f = t - i;
            double[] a = points.get(i), b = points.get(i + 1);
            return new Vec3(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f);
        }
    }

    private static final List<Transit> TRANSITS = new ArrayList<>();

    /** Fluid running along a trough: a coloured trickle that follows the route over its ticks. */
    private record Flow(int colour, long born, int ticks, List<double[]> points) {}

    private static final List<Flow> FLOWS = new ArrayList<>();
    /** When each keystone last worked (pos * 6 + face), and its wheel's turn. */
    private static final Map<Long, Long> WORKED = new HashMap<>();
    private static final Map<Long, Float> TURN = new HashMap<>();
    private static float lastFrame;

    /** Ticks since the keystone at {@code pos, dir} last worked (large when it hasn't lately). */
    static float sinceWorked(BlockPos pos, Direction dir, float now) {
        return sinceWorked(pos.asLong() * 6 + dir.ordinal(), now);
    }

    /** {@link #sinceWorked(BlockPos, Direction, float)} by the keystone's key (pos * 6 + face, as ClientWrits keeps them). */
    static float sinceWorked(long key, float now) {
        Long at = WORKED.get(key);
        return at == null ? 1e6f : Math.max(0, now - at);
    }

    public static void transit(TransitPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || msg.item().isEmpty() || msg.points().length < 3) return;
        if (TRANSITS.size() >= MAX) TRANSITS.remove(0);
        TRANSITS.add(new Transit(msg.item(), level.getGameTime(), msg.ticks(), TransitPacket.unflat(msg.points())));
    }

    public static void flow(com.jams.relicforge.network.WorksFluidPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || msg.fluid().isEmpty() || msg.points().length < 3) return;
        if (FLOWS.size() >= MAX) FLOWS.remove(0);
        FLOWS.add(new Flow(com.jams.relicforge.client.WorksColours.of(msg.fluid()), level.getGameTime(), msg.ticks(), TransitPacket.unflat(msg.points())));
    }

    /** Each trickle's droplets: a few at its head and along what it has run over, in its colour. */
    private static void flows(ClientLevel level, Vec3 cam, float now) {
        if (FLOWS.isEmpty()) return;
        FLOWS.removeIf(f -> now - f.born > f.ticks + 10);
        for (Flow f : FLOWS) {
            float age = now - f.born;
            Transit path = new Transit(ItemStack.EMPTY, f.born, f.ticks, f.points);
            Vec3 head = path.at(age);
            if (head.distanceToSqr(cam) > RANGE * RANGE || RANDOM.nextFloat() > 0.6f) continue;
            org.joml.Vector3f rgb = new org.joml.Vector3f(((f.colour >> 16) & 255) / 255f, ((f.colour >> 8) & 255) / 255f, (f.colour & 255) / 255f);
            var dust = new net.minecraft.core.particles.DustParticleOptions(rgb, 0.7f);
            level.addParticle(dust, head.x, head.y, head.z, 0, 0, 0);
            Vec3 behind = path.at(age * RANDOM.nextFloat());
            level.addParticle(dust, behind.x, behind.y, behind.z, 0, 0, 0);
        }
    }

    public static void worked(WorksFxPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos pos = BlockPos.of(msg.pos());
        Direction dir = Direction.from3DDataValue(msg.face());
        WORKED.put(pos.asLong() * 6 + dir.ordinal(), level.getGameTime());
        ClientWorksShow.add(msg);
        Vec3 face = Vec3.atCenterOf(pos).add(dir.getStepX() * 0.55, dir.getStepY() * 0.55, dir.getStepZ() * 0.55);
        ItemStack item = msg.item();
        switch (msg.kind()) {
            case "crush" -> {
                for (int i = 0; i < 8 && !item.isEmpty(); i++) {
                    level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, item), face.x, face.y, face.z,
                            dir.getStepX() * 0.1 + (RANDOM.nextDouble() - 0.5) * 0.2, 0.1 + RANDOM.nextDouble() * 0.1,
                            dir.getStepZ() * 0.1 + (RANDOM.nextDouble() - 0.5) * 0.2);
                }
                level.playLocalSound(pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.25f, 0.6f + RANDOM.nextFloat() * 0.2f, false);
            }
            case "wash" -> {
                Vec3 pool = Vec3.atCenterOf(pos.relative(dir.getOpposite())).add(0, 0.45, 0);
                for (int i = 0; i < 10; i++) {
                    level.addParticle(i % 2 == 0 ? ParticleTypes.SPLASH : ParticleTypes.BUBBLE, pool.x + (RANDOM.nextDouble() - 0.5),
                            pool.y, pool.z + (RANDOM.nextDouble() - 0.5), 0, 0.05, 0);
                }
                level.playLocalSound(pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.15f, 1.4f, false);
            }
            case "sift" -> {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos g = pos.relative(d);
                    BlockState s = level.getBlockState(g);
                    if (!(s.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock)) continue;
                    for (int i = 0; i < 4 && !item.isEmpty(); i++) {
                        level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, item), g.getX() + RANDOM.nextDouble(), g.getY() - 0.05,
                                g.getZ() + RANDOM.nextDouble(), 0, -0.1, 0);
                    }
                }
                level.playLocalSound(pos, SoundEvents.SAND_STEP, SoundSource.BLOCKS, 0.3f, 1.3f, false);
            }
            case "kiln" -> {
                Vec3 top = Vec3.atCenterOf(pos.relative(dir.getOpposite()).above(Math.max(0, msg.size() - 1))).add(0, 0.5, 0);
                for (int i = 0; i < 6; i++) {
                    level.addParticle(i % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE, top.x + (RANDOM.nextDouble() - 0.5) * 0.5,
                            top.y, top.z + (RANDOM.nextDouble() - 0.5) * 0.5, 0, 0.06, 0);
                }
                Vec3 foot = Vec3.atCenterOf(pos.relative(dir.getOpposite()));
                level.addParticle(ParticleTypes.LAVA, foot.x, foot.y - 0.3, foot.z, 0, 0, 0);
                level.playLocalSound(pos, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.6f, 0.8f, false);
            }
            case "mill" -> {
                for (int i = 0; i < 6 && !item.isEmpty(); i++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2, r = msg.size() / 2.0;
                    level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, item), pos.getX() + 0.5 + Math.cos(a) * r, pos.getY() + 0.1,
                            pos.getZ() + 0.5 + Math.sin(a) * r, 0, -0.05, 0);
                }
                level.playLocalSound(pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.2f, 1.1f + RANDOM.nextFloat() * 0.2f, false);
            }
            case "press" -> {
                BlockPos gap = pos.below();
                for (int i = 0; i < 8; i++) {
                    level.addParticle(ParticleTypes.CRIT, gap.getX() + RANDOM.nextDouble(), gap.getY() + 0.1, gap.getZ() + RANDOM.nextDouble(),
                            (RANDOM.nextDouble() - 0.5) * 0.3, 0.05, (RANDOM.nextDouble() - 0.5) * 0.3);
                }
                level.playLocalSound(pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.15f, 0.7f + RANDOM.nextFloat() * 0.2f, false);
            }
            case "mould" -> {
                Vec3 mouth = Vec3.atCenterOf(pos).add(0, 0.6, 0);
                for (int i = 0; i < 6; i++) {
                    level.addParticle(ParticleTypes.SMOKE, mouth.x + (RANDOM.nextDouble() - 0.5) * 0.6, mouth.y, mouth.z + (RANDOM.nextDouble() - 0.5) * 0.6,
                            0, 0.04, 0);
                }
                level.playLocalSound(pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.2f, 1.4f, false);
            }
            case "chill" -> {
                for (int i = 0; i < 10; i++) {
                    level.addParticle(ParticleTypes.SNOWFLAKE, pos.getX() + RANDOM.nextDouble() * 3 - 1, pos.getY() + 1.1, pos.getZ() + RANDOM.nextDouble() * 3 - 1,
                            0, 0.02, 0);
                }
                level.playLocalSound(pos, SoundEvents.POWDER_SNOW_STEP, SoundSource.BLOCKS, 0.4f, 0.8f, false);
            }
            case "still" -> {
                Vec3 top = Vec3.atCenterOf(pos.above(Math.max(0, msg.size() - 1))).add(0, 0.6, 0);
                for (int i = 0; i < 6; i++) {
                    level.addParticle(ParticleTypes.CLOUD, top.x + (RANDOM.nextDouble() - 0.5) * 0.4, top.y, top.z + (RANDOM.nextDouble() - 0.5) * 0.4, 0, 0.05, 0);
                }
                level.playLocalSound(pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.3f, 0.7f, false);
            }
            case "cauldron" -> {
                Vec3 bowl = Vec3.atCenterOf(pos.relative(dir.getOpposite())).add(0, 0.3, 0);
                for (int i = 0; i < 10; i++) {
                    level.addParticle(i % 2 == 0 ? ParticleTypes.BUBBLE_POP : ParticleTypes.SPLASH, bowl.x + (RANDOM.nextDouble() - 0.5) * 1.2, bowl.y,
                            bowl.z + (RANDOM.nextDouble() - 0.5) * 1.2, 0, 0.04, 0);
                }
                if (!item.isEmpty()) level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, item), bowl.x, bowl.y + 0.3, bowl.z, 0, -0.1, 0);
                level.playLocalSound(pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.2f, 1.2f, false);
            }
            default -> { }
        }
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
        Vec3 cam = event.getCamera().getPosition();
        float now = level.getGameTime() + event.getPartialTick();
        float dt = Math.max(0, Math.min(5, now - lastFrame));
        lastFrame = now;
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        wheels(level, stack, buffers, cam, now, dt);
        flows(level, cam, now);
        if (TRANSITS.isEmpty()) return;
        TRANSITS.removeIf(t -> now - t.born > t.ticks + 1);
        for (Transit t : TRANSITS) {
            float age = now - t.born;
            Vec3 p = t.at(age);
            if (p.distanceToSqr(cam) > RANGE * RANGE) continue;
            stack.pushPose();
            stack.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            stack.mulPose(Axis.YP.rotationDegrees(age * 6));
            stack.scale(0.45f, 0.45f, 0.45f);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
            mc.getItemRenderer().renderStatic(t.stack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, stack, buffers, level, 0);
            stack.popPose();
        }
        buffers.endBatch();
    }

    /** Each formed Crushing Wheel's and Millstone's disc, turning while it works. */
    private static void wheels(ClientLevel level, PoseStack stack, MultiBufferSource.BufferSource buffers, Vec3 cam, float now, float dt) {
        VertexConsumer vc = null;
        for (ClientInscriptions.Face f : ClientInscriptions.modules()) {
            String kind = kind(f);
            if (f.pos().distToCenterSqr(cam) > RANGE * RANGE || !("crush".equals(kind) || "mill".equals(kind))) continue;
            BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, f.pos());
            if (state.isAir()) continue;
            long key = f.pos().asLong() * 6 + f.dir().ordinal();
            Long worked = WORKED.get(key);
            float turn = TURN.getOrDefault(key, 0f);
            if (worked != null && now - worked < 30) turn += dt * 4.5f;
            TURN.put(key, turn);
            if (vc == null) vc = buffers.getBuffer(BLOCKS);
            TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
            int light = LevelRenderer.getLightColor(level, f.pos().relative(f.dir()));
            disc(vc, stack, cam, f.pos(), f.dir(), f.size() / 2.0 - 0.12, turn, sprite, light);
        }
        if (vc != null) buffers.endBatch(BLOCKS);
    }

    private static final int SIDES = 24;
    private static final double PROUD = 0.07;

    /** A disc of the block's texture, {@code r} across from the keystone's middle, standing proud of the face and turned by {@code turn} degrees. */
    private static void disc(VertexConsumer vc, PoseStack stack, Vec3 cam, BlockPos pos, Direction dir, double r, float turn,
                             TextureAtlasSprite sprite, int light) {
        stack.pushPose();
        stack.translate(pos.getX() + 0.5 - cam.x, pos.getY() + 0.5 - cam.y, pos.getZ() + 0.5 - cam.z);
        stack.mulPose(dir.getRotation());
        // Now +y is out of the face; the disc lies in x-z at y = 0.5.
        stack.mulPose(Axis.YP.rotationDegrees(turn));
        Matrix4f m = stack.last().pose();
        Matrix3f n = stack.last().normal();
        float y0 = 0.5f + 0.002f, y1 = (float) (0.5 + PROUD);
        for (int i = 0; i < SIDES; i++) {
            double a0 = Math.PI * 2 * i / SIDES, a1 = Math.PI * 2 * (i + 1) / SIDES;
            float x0 = (float) (Math.cos(a0) * r), z0 = (float) (Math.sin(a0) * r), x1 = (float) (Math.cos(a1) * r), z1 = (float) (Math.sin(a1) * r);
            // The face: a fan slice (the centre doubled to make a quad).
            int c = 210;
            vert(vc, m, n, 0, y1, 0, sprite, 0.5f, 0.5f, c, light, 0, 1, 0);
            vert(vc, m, n, 0, y1, 0, sprite, 0.5f, 0.5f, c, light, 0, 1, 0);
            vert(vc, m, n, x1, y1, z1, sprite, (float) (0.5 + x1 / (2 * r)), (float) (0.5 + z1 / (2 * r)), c, light, 0, 1, 0);
            vert(vc, m, n, x0, y1, z0, sprite, (float) (0.5 + x0 / (2 * r)), (float) (0.5 + z0 / (2 * r)), c, light, 0, 1, 0);
            // The rim, darker, with notches every other side so the turning shows.
            int rim = i % 2 == 0 ? 120 : 160;
            float u0 = i / (float) SIDES, u1 = (i + 1) / (float) SIDES;
            vert(vc, m, n, x0, y0, z0, sprite, u0, 0.4f, rim, light, x0, 0, z0);
            vert(vc, m, n, x1, y0, z1, sprite, u1, 0.4f, rim, light, x1, 0, z1);
            vert(vc, m, n, x1, y1, z1, sprite, u1, 0.6f, rim, light, x1, 0, z1);
            vert(vc, m, n, x0, y1, z0, sprite, u0, 0.6f, rim, light, x0, 0, z0);
        }
        stack.popPose();
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, TextureAtlasSprite sprite, float u, float v,
                             int shade, int light, float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(shade, shade, shade, 255).uv(sprite.getU(u * 16), sprite.getV(v * 16))
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    private static final Map<String, String> KINDS = new HashMap<>();

    /** A keystone's module id, read off its runes. */
    static String kind(ClientInscriptions.Face f) {
        String key = String.join("|", f.strokes().stream().map(Stroke::encode).toList());
        return KINDS.computeIfAbsent(key, k -> {
            for (Stroke s : f.strokes()) {
                RuneDef r = RelicContent.runes().read(s);
                if (r != null && com.jams.relicforge.core.rune.works.ModuleKind.byId(r.type()) != null) return r.type();
            }
            return "";
        });
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            TRANSITS.clear();
            FLOWS.clear();
            WORKED.clear();
            TURN.clear();
            KINDS.clear();
        }
    }
}
