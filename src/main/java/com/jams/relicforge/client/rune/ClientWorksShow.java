package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.network.WorksFxPacket;
import com.jams.relicforge.rune.WorksTerrain;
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
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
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
 * Machines visibly at work (Runeworks polish, rf355). Each cycle a module works, the thing it worked is shown being
 * worked where the work happens: ground small on a wheel's hub, bobbing in a basin, swallowed by a kiln's flue,
 * squashed under a press's ram (its head slamming down into the gap), swirling round a cauldron, cast up out of a
 * mould, turning over an Etcher's table in a ring of runes with beams from its frame, rising over a Reliquary's centre
 * with a beam from each pillar, broken under a Bore's spinning ring of light at the foot of its shaft, lifted off a
 * Reaper's plot along a beam back to its keystone. The real work happened on the server; this is the show.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWorksShow {
    private ClientWorksShow() {}

    private static final double RANGE = 40;
    /** How long one cycle's show lasts (a cycle is a second). */
    private static final float LASTS = 22;
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final Random RANDOM = new Random();
    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static RenderType beam, ring;

    private record Show(ModuleKind kind, BlockPos pos, Direction dir, int size, ItemStack item, BlockPos target, long born, int count) {}

    private static final Map<Long, Show> SHOWS = new HashMap<>();

    static void add(WorksFxPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        ModuleKind kind = ModuleKind.byId(msg.kind());
        if (level == null || kind == null) return;
        BlockPos pos = BlockPos.of(msg.pos());
        Direction dir = Direction.from3DDataValue(msg.face());
        BlockPos target = msg.target() == WorksFxPacket.NO_TARGET ? null : BlockPos.of(msg.target());
        SHOWS.put(pos.asLong() * 6 + dir.ordinal(), new Show(kind, pos, dir, msg.size(), msg.item(), target, level.getGameTime(), msg.count()));
        if (kind == ModuleKind.BORE && target != null && !msg.item().isEmpty()) {
            Vec3 c = Vec3.atCenterOf(target);
            for (int i = 0; i < 12; i++) {
                level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, msg.item()), c.x + (RANDOM.nextDouble() - 0.5),
                        c.y + (RANDOM.nextDouble() - 0.5), c.z + (RANDOM.nextDouble() - 0.5), 0, 0.12, 0);
            }
            level.playLocalSound(target, net.minecraft.sounds.SoundEvents.STONE_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 0.8f, false);
        }
        if (kind == ModuleKind.REAPER && target != null) {
            Vec3 c = Vec3.atCenterOf(target);
            for (int i = 0; i < 8; i++) {
                level.addParticle(ParticleTypes.HAPPY_VILLAGER, c.x + (RANDOM.nextDouble() - 0.5), c.y + RANDOM.nextDouble() * 0.5,
                        c.z + (RANDOM.nextDouble() - 0.5), 0, 0.05, 0);
            }
            level.playLocalSound(target, net.minecraft.sounds.SoundEvents.CROP_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1f, false);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SHOWS.isEmpty()) return;
        // Oculus runs the block stages again for its shadow pass, in the shadow's pose: drawn there, the cuts
        // could land out in the air in the next frame (rf359).
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float now = level.getGameTime() + event.getPartialTick();
        SHOWS.values().removeIf(s -> now - s.born > LASTS || now < s.born - 40);
        if (SHOWS.isEmpty()) return;
        if (beam == null) {
            beam = RelicRenderTypes.additive(new ResourceLocation(RelicForge.MODID, "textures/vfx/beam.png"));
            ring = RelicRenderTypes.additive(new ResourceLocation(RelicForge.MODID, "textures/vfx/ring.png"));
        }
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (Show s : SHOWS.values()) {
            if (s.pos.distToCenterSqr(cam) > RANGE * RANGE) continue;
            float t = Math.max(0, Math.min(1, (now - s.born) / LASTS));
            show(level, mc, stack, buffers, cam, s, t, now);
        }
        buffers.endBatch(BLOCKS);
        buffers.endBatch();
        // The additive glows last, over what they light.
        PEN = new Pen(buffers.getBuffer(beam), stack.last().pose(), cam);
        for (Runnable r : PENDING_BEAMS) r.run();
        PENDING_BEAMS.clear();
        buffers.endBatch(beam);
        VertexConsumer rv = buffers.getBuffer(ring);
        PEN = new Pen(rv, stack.last().pose(), cam);
        for (Runnable r : PENDING_RINGS) r.run();
        PENDING_RINGS.clear();
        buffers.endBatch(ring);
        PEN = null;
    }

    private static Pen PEN;
    private static final List<Runnable> PENDING_BEAMS = new ArrayList<>(), PENDING_RINGS = new ArrayList<>();

    private static void beamLater(Vec3 a, Vec3 b, double w, int colour, int alpha) {
        PENDING_BEAMS.add(() -> PEN.beam(a, b, w, colour, alpha));
    }

    private static void ringLater(Vec3 centre, Direction normal, double r, float turn, int colour, int alpha) {
        PENDING_RINGS.add(() -> PEN.ring(centre, normal, r, turn, colour, alpha));
    }

    private static void show(ClientLevel level, Minecraft mc, PoseStack stack, MultiBufferSource.BufferSource buffers, Vec3 cam, Show s, float t,
                             float now) {
        Direction out = s.dir, in = s.dir.getOpposite();
        Vec3 face = Vec3.atCenterOf(s.pos).add(out.getStepX() * 0.5, out.getStepY() * 0.5, out.getStepZ() * 0.5);
        int colour = FrameGlyphs.colour(s.kind);
        float fade = t < 0.8f ? 1 : (1 - t) / 0.2f;
        switch (s.kind) {
            case CRUSH, MILL -> {
                // Ground away on the hub as the wheel turns.
                Vec3 hub = face.add(out.getStepX() * 0.3, out.getStepY() * 0.3, out.getStepZ() * 0.3);
                item(mc, level, stack, buffers, cam, s.item, hub, 0.55f * (1 - 0.75f * t), now * 18, 0);
            }
            case WASH -> {
                Vec3 pool = Vec3.atCenterOf(s.pos.relative(in)).add(0, 0.2 + 0.08 * Math.sin(now * 0.4), 0);
                item(mc, level, stack, buffers, cam, s.item, pool, 0.5f, now * 4, 20 * (float) Math.sin(now * 0.3));
            }
            case SIFT -> {
                Vec3 top = face.add(0, 0.4 - t * 0.9, 0);
                item(mc, level, stack, buffers, cam, s.item, top, 0.45f * (1 - t * 0.5f), now * 10, 0);
            }
            case KILN -> {
                // Swallowed into the flue's foot, glowing as it goes.
                Vec3 foot = Vec3.atCenterOf(s.pos.relative(in));
                Vec3 at = face.lerp(foot, Math.min(1, t * 1.6));
                item(mc, level, stack, buffers, cam, s.item, at, 0.5f * (1 - t * 0.6f), now * 8, 0);
                beamLater(foot.add(0, -0.4, 0), foot.add(0, Math.max(1, s.size) - 0.5, 0), 0.5, colour, (int) (90 * fade));
            }
            case PRESS -> {
                // The ram's head slams into the gap, the work squashed flat under it.
                float drop = t < 0.25f ? t / 0.25f : t < 0.45f ? 1 : Math.max(0, 1 - (t - 0.45f) / 0.4f);
                drop = drop * drop;
                BlockPos gap = s.pos.below();
                // Under each block of the ram: the keystone's and the frame joined to it over the gap.
                for (BlockPos r : ram(level, s.pos)) ramHead(level, mc, stack, buffers, cam, r, r.below(), drop);
                ItemStack it = s.item;
                if (!it.isEmpty()) {
                    stack.pushPose();
                    Vec3 bed = Vec3.atCenterOf(gap).add(0, -0.35, 0);
                    stack.translate(bed.x - cam.x, bed.y - cam.y, bed.z - cam.z);
                    stack.scale(0.5f, 0.5f * (1 - 0.8f * drop), 0.5f);
                    mc.getItemRenderer().renderStatic(it, ItemDisplayContext.GROUND, LevelRenderer.getLightColor(level, gap),
                            OverlayTexture.NO_OVERLAY, stack, buffers, level, 0);
                    stack.popPose();
                }
            }
            case MOULD -> {
                // Cast: the piece rises out of the mould, hot.
                Vec3 mouth = Vec3.atCenterOf(s.pos).add(0, 0.55 + t * 0.5, 0);
                item(mc, level, stack, buffers, cam, s.item, mouth, 0.45f, now * 6, 0);
                ringLater(Vec3.atCenterOf(s.pos).add(0, 0.52, 0), Direction.UP, 0.45 + t * 0.2, now * 3, colour, (int) (160 * fade));
            }
            case CHILL -> {
                Vec3 core = face.add(0, 0.35 + t * 0.3, 0);
                item(mc, level, stack, buffers, cam, s.item, core, 0.45f, now * 3, 0);
                ringLater(face.add(0, 0.05, 0), Direction.UP, 0.4 + t * 1.2, -now * 2, colour, (int) (150 * fade));
            }
            case STILL -> {
                Vec3 top = Vec3.atCenterOf(s.pos.above(Math.max(0, s.size - 1))).add(0, 0.7 + t * 0.3, 0);
                beamLater(Vec3.atCenterOf(s.pos), top, 0.35, colour, (int) (110 * fade));
                item(mc, level, stack, buffers, cam, s.item, top, 0.4f, now * 6, 0);
            }
            case CAULDRON -> {
                Vec3 bowl = Vec3.atCenterOf(s.pos.relative(in)).add(0, 0.35 - t * 0.25, 0);
                double a = now * 0.25;
                Vec3 at = bowl.add(Math.cos(a) * 0.45, 0, Math.sin(a) * 0.45);
                item(mc, level, stack, buffers, cam, s.item, at, 0.45f * (1 - t * 0.5f), now * 9, 0);
                ringLater(bowl.add(0, 0.12, 0), Direction.UP, 0.8, now * 4, colour, (int) (120 * fade));
            }
            case ETCHER -> {
                // Turning over the table in a ring of runes, a beam from each side of the frame.
                BlockPos table = s.pos.relative(in);
                Vec3 over = Vec3.atCenterOf(table).add(0, 0.95 + 0.06 * Math.sin(now * 0.2), 0);
                item(mc, level, stack, buffers, cam, s.item, over, 0.55f, now * 5, 0);
                ringLater(over.add(0, -0.15, 0), Direction.UP, 0.55, now * 6, colour, (int) (200 * fade));
                ringLater(over.add(0, -0.15, 0), Direction.UP, 0.32, -now * 9, colour, (int) (150 * fade));
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos side = table.relative(d);
                    if (WorksTerrain.tierOf(com.jams.relicforge.block.coupling.CouplingBlock.seen(level, side)) < 0) continue;
                    beamLater(Vec3.atCenterOf(side).add(0, 0.5, 0), over, 0.12, colour, (int) (170 * fade));
                }
            }
            case RELIQUARY -> {
                BlockPos centre = s.pos.relative(in, 2);
                Vec3 over = Vec3.atCenterOf(centre).add(0, 1.2 + t * 0.4, 0);
                item(mc, level, stack, buffers, cam, s.item, over, 0.6f, now * 4, 0);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos foot = centre.relative(d, 2);
                    int h = 0;
                    while (h < 4 && WorksTerrain.tierOf(com.jams.relicforge.block.coupling.CouplingBlock.seen(level, foot.above(h))) >= 0) h++;
                    if (h == 0) continue;
                    beamLater(Vec3.atCenterOf(foot.above(h - 1)).add(0, 0.5, 0), over, 0.14, colour, (int) (190 * fade));
                }
                ringLater(over, Direction.UP, 0.7, now * 5, colour, (int) (160 * fade));
            }
            case BORE -> {
                if (s.target == null) break;
                // A ring of light spins at the foot of the shaft, a beam down to it from the hole.
                Vec3 foot = Vec3.atCenterOf(s.target).add(0, 0.52, 0);
                Vec3 hole = new Vec3(foot.x, s.pos.getY() + 0.5, foot.z);
                ringLater(foot, Direction.UP, 0.48 + 0.05 * Math.sin(now), now * 14, colour, (int) (220 * fade));
                ringLater(foot.add(0, 0.25, 0), Direction.UP, 0.3, -now * 20, colour, (int) (160 * fade));
                beamLater(hole, foot, 0.3, colour, (int) (120 * fade));
            }
            case REAPER -> {
                if (s.target == null) break;
                // What it reaped lifts off the plot and rides a beam back to the keystone.
                Vec3 plot = Vec3.atCenterOf(s.target);
                Vec3 at = plot.add(0, t * 0.6, 0).lerp(face, Math.max(0, (t - 0.35f) / 0.65f));
                item(mc, level, stack, buffers, cam, s.item, at, 0.45f, now * 8, 0);
                beamLater(plot, face, 0.1, colour, (int) (150 * fade));
                ringLater(Vec3.atBottomCenterOf(s.target).add(0, 0.05, 0), Direction.UP, 0.3 + t * 0.4, now * 4, colour, (int) (180 * fade));
            }
            default -> { }
        }
    }

    /** An item drawn at {@code at}, {@code scale} big, turned {@code spin} degrees round and tipped {@code tip}. */
    private static void item(Minecraft mc, ClientLevel level, PoseStack stack, MultiBufferSource buffers, Vec3 cam, ItemStack it, Vec3 at,
                             float scale, float spin, float tip) {
        if (it.isEmpty() || scale <= 0.01f) return;
        stack.pushPose();
        stack.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        stack.mulPose(Axis.YP.rotationDegrees(spin));
        if (tip != 0) stack.mulPose(Axis.XP.rotationDegrees(tip));
        stack.scale(scale, scale, scale);
        int light = Math.max(LevelRenderer.getLightColor(level, BlockPos.containing(at)), 0xB000B0);
        mc.getItemRenderer().renderStatic(it, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, stack, buffers, level, 0);
        stack.popPose();
    }

    /** The most ram blocks a press's head is drawn under (a big press's whole ram). */
    private static final int MAX_RAM = 9;

    /**
     * A press's ram: the keystone and the frame blocks joined to it level with it that have air under them, flooded
     * out from the keystone so a neighbouring machine's frame isn't taken for the ram.
     */
    private static List<BlockPos> ram(ClientLevel level, BlockPos key) {
        List<BlockPos> out = new ArrayList<>();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        todo.add(key);
        seen.add(key);
        while (!todo.isEmpty() && out.size() < MAX_RAM) {
            BlockPos r = todo.poll();
            out.add(r);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = r.relative(d);
                if (!seen.add(n)) continue;
                if (WorksTerrain.tierOf(com.jams.relicforge.block.coupling.CouplingBlock.seen(level, n)) < 0 || !level.getBlockState(n.below()).isAir()) continue;
                todo.add(n);
            }
        }
        return out;
    }

    /** A press's ram head: a slab of its own block coming down out of the ram into the gap. */
    private static void ramHead(ClientLevel level, Minecraft mc, PoseStack stack, MultiBufferSource buffers, Vec3 cam, BlockPos ram, BlockPos gap,
                                float drop) {
        BlockState state = level.getBlockState(ram);
        if (state.isAir()) return;
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
        VertexConsumer vc = buffers.getBuffer(BLOCKS);
        int light = LevelRenderer.getLightColor(level, gap);
        double top = gap.getY() + 1 - 0.002, bottom = top - 0.15 - drop * 0.7;
        box(vc, stack, cam, gap.getX() + 0.06, bottom, gap.getZ() + 0.06, gap.getX() + 0.94, top, gap.getZ() + 0.94, sprite, light);
    }

    private static void box(VertexConsumer vc, PoseStack stack, Vec3 cam, double x0, double y0, double z0, double x1, double y1, double z1,
                            TextureAtlasSprite sp, int light) {
        Matrix4f m = stack.last().pose();
        Matrix3f n = stack.last().normal();
        float a = (float) (x0 - cam.x), b = (float) (y0 - cam.y), c = (float) (z0 - cam.z);
        float d = (float) (x1 - cam.x), e = (float) (y1 - cam.y), f = (float) (z1 - cam.z);
        // Bottom (the face that strikes), then the four sides.
        quad(vc, m, n, sp, light, 170, 0, -1, 0, a, b, c, d, b, c, d, b, f, a, b, f);
        quad(vc, m, n, sp, light, 200, 0, 0, -1, a, b, c, a, e, c, d, e, c, d, b, c);
        quad(vc, m, n, sp, light, 200, 0, 0, 1, a, b, f, d, b, f, d, e, f, a, e, f);
        quad(vc, m, n, sp, light, 185, -1, 0, 0, a, b, c, a, b, f, a, e, f, a, e, c);
        quad(vc, m, n, sp, light, 185, 1, 0, 0, d, b, c, d, e, c, d, e, f, d, b, f);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite sp, int light, int shade, float nx, float ny, float nz,
                             float... p) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(shade, shade, shade, 255).uv(sp.getU(uv[i][0] * 16), sp.getV(uv[i][1] * 16))
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    /** Additive beams and rings, drawn with the camera's position taken off. */
    private record Pen(VertexConsumer vc, Matrix4f m, Vec3 cam) {
        /** A beam from {@code a} to {@code b}, {@code w} wide, turned to face the camera. */
        void beam(Vec3 a, Vec3 b, double w, int colour, int alpha) {
            if (alpha <= 0) return;
            Vec3 along = b.subtract(a);
            Vec3 mid = a.add(b).scale(0.5);
            Vec3 across = along.cross(cam.subtract(mid));
            if (across.lengthSqr() < 1e-8) return;
            across = across.normalize().scale(w / 2);
            put(a.subtract(across), 0, 0, colour, alpha);
            put(b.subtract(across), 1, 0, colour, alpha);
            put(b.add(across), 1, 1, colour, alpha);
            put(a.add(across), 0, 1, colour, alpha);
        }

        /** A flat ring texture lying across {@code normal} at {@code centre}, {@code r} out, turned {@code turn} degrees. */
        void ring(Vec3 centre, Direction normal, double r, float turn, int colour, int alpha) {
            if (alpha <= 0) return;
            double a = Math.toRadians(turn);
            Vec3 u, v;
            if (normal.getAxis() == Direction.Axis.Y) {
                u = new Vec3(Math.cos(a), 0, Math.sin(a));
                v = new Vec3(-Math.sin(a), 0, Math.cos(a));
            } else if (normal.getAxis() == Direction.Axis.X) {
                u = new Vec3(0, Math.cos(a), Math.sin(a));
                v = new Vec3(0, -Math.sin(a), Math.cos(a));
            } else {
                u = new Vec3(Math.cos(a), Math.sin(a), 0);
                v = new Vec3(-Math.sin(a), Math.cos(a), 0);
            }
            u = u.scale(r);
            v = v.scale(r);
            put(centre.subtract(u).subtract(v), 0, 0, colour, alpha);
            put(centre.add(u).subtract(v), 1, 0, colour, alpha);
            put(centre.add(u).add(v), 1, 1, colour, alpha);
            put(centre.subtract(u).add(v), 0, 1, colour, alpha);
        }

        private void put(Vec3 p, float u, float v, int colour, int alpha) {
            vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
                    .color((colour >> 16) & 255, (colour >> 8) & 255, colour & 255, Math.min(255, alpha)).uv(u, v).uv2(FULL_BRIGHT).endVertex();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            SHOWS.clear();
            PENDING_BEAMS.clear();
            PENDING_RINGS.clear();
        }
    }
}
