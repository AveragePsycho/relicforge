package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.rite.DomainRules;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.rite.DomainService;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * An established domain, drawn (rf91). Client only.
 * <ul>
 *   <li><b>Closing</b>: the shell's blocks grind up out of the ground row by row, the crown growing shut
 *       last ({@link ConjuredRise} ghosts, raised here from one packet rather than one per block), the
 *       ground heaving where the wall breaks through.</li>
 *   <li><b>The floor</b>: the ground inside plates over with hexagonal tiles of the relic's material
 *       (granite, magma, bone, copper, glass...), pushed up from the caster outward, and sinks back when
 *       it falls.</li>
 *   <li><b>The sure-hit</b>: a shard tears out of the wall (chips falling from where it was) and flies
 *       into its target, bursting into pieces of itself.</li>
 *   <li><b>Falling</b>: the shell comes down crown first in chunks of itself, flung outward if it was
 *       cracked open.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class DomainFx {
    private DomainFx() {}

    /** Floor tiles: centre to corner, gap included, and the spacing of their grid. */
    private static final double TILE = 0.6, TILE_DRAWN = 0.55;
    private static final int SINK_TICKS = 24;
    private static final int MAX_SHARDS = 64;

    private static final List<Dome> DOMES = new ArrayList<>();
    private static final List<Shard> SHARDS = new ArrayList<>();
    private static final List<Fall> FALLS = new ArrayList<>();

    // --- packets -----------------------------------------------------------------------------------

    public static void open(ClientLevel level, Vec3 corner, int radius, int ticks, List<String> elements) {
        String element = elements.isEmpty() ? "" : elements.get(0);
        BlockPos center = BlockPos.containing(corner.x + 0.5, corner.y + 0.5, corner.z + 0.5);
        DOMES.removeIf(d -> d.center.equals(center));
        long now = level.getGameTime();
        SupportDraw.Mat mat = SupportDraw.of(element);
        Dome dome = new Dome(center, radius, element, mat, now, now + ticks);
        DOMES.add(dome);
        Vec3 mid = Vec3.atBottomCenterOf(center);
        SupportDraw.play(level, mid, mat, SupportDraw.Cue.PLACE, 1.2f, 0.5f);
        if (!ClientConfig.physicalVfx()) return; // the blocks just appear
        int i = 0;
        for (DomainRules.Cell c : DomainRules.shell(radius)) {
            BlockPos pos = center.offset(c.dx(), c.dy(), c.dz());
            if (!level.getBlockState(pos).canBeReplaced()) continue;
            BlockState state = DomainService.state(element, c.crown());
            // Walls climb out of the row below; the crown grows shut in place.
            Vec3 from = c.dy() > 0 && !c.crown() ? new Vec3(0, -1, 0) : Vec3.ZERO;
            Runnable onMove = c.dy() == 0 && i++ % 2 == 0 ? () -> breakGround(level, pos) : null;
            ConjuredRise.start(level, pos, state, from, c.delay(), onMove);
        }
        dome.tiles.addAll(floor(level, center, radius));
    }

    public static void close(ClientLevel level, Vec3 corner, int radius, boolean shattered, List<String> elements) {
        BlockPos center = BlockPos.containing(corner.x + 0.5, corner.y + 0.5, corner.z + 0.5);
        long now = level.getGameTime();
        Dome dome = null;
        for (Dome d : DOMES) if (d.center.equals(center) && d.closing < 0) dome = d;
        SupportDraw.Mat mat = dome != null ? dome.mat : SupportDraw.of(elements.isEmpty() ? "" : elements.get(0));
        Vec3 mid = Vec3.atBottomCenterOf(center);
        if (dome == null) {
            // It never formed (it lost a clash): a ring of its material bursts out of the ground and falls.
            for (int k = 0; k < 28; k++) {
                double ang = k * Math.PI * 2 / 28;
                Vec3 at = mid.add(Math.cos(ang) * radius * 0.6, 0.3, Math.sin(ang) * radius * 0.6);
                SupportDraw.debris(level, mat, at, new Vec3(Math.cos(ang) * 0.12, 0.3 + Fx.RANDOM.nextDouble() * 0.2, Math.sin(ang) * 0.12),
                        0.16f + Fx.RANDOM.nextFloat() * 0.1f);
            }
            SupportDraw.play(level, mid, mat, SupportDraw.Cue.BREAK, 1.2f, 0.6f);
            return;
        }
        dome.closing = now;
        if (!ClientConfig.physicalVfx()) return;
        // The shell comes down crown first (the server takes its blocks away in the same order).
        int top = radius, n = 0;
        for (DomainRules.Cell c : DomainRules.shell(radius)) {
            if (c.dy() < 0 || (n++ % 3) != 0) continue;
            BlockPos pos = center.offset(c.dx(), c.dy(), c.dz());
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof RelicSpikeBlock)) continue;
            int when = (int) Math.round((top - c.dy()) / (double) Math.max(1, top) * 15);
            FALLS.add(new Fall(pos, state, now + 1 + when, shattered, mid));
        }
        level.playLocalSound(mid.x, mid.y + radius * 0.5, mid.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS,
                shattered ? 1.2f : 0.6f, 0.5f, false);
    }

    public static void strike(ClientLevel level, Vec3 from, Vec3 to, int flight, List<String> elements) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(to) > Rubble.RANGE * Rubble.RANGE) return;
        SupportDraw.Mat mat = null;
        for (Dome d : DOMES) if (d.closing < 0 && Vec3.atBottomCenterOf(d.center).distanceTo(to) < d.radius + 1) mat = d.mat;
        if (mat == null) mat = SupportDraw.of(elements.isEmpty() ? "" : elements.get(0));
        if (SHARDS.size() >= MAX_SHARDS) SHARDS.remove(0);
        SHARDS.add(new Shard(from, to, mat, level.getGameTime(), Math.max(2, flight)));
        // Torn out of the wall: chips of it fall from where it was.
        for (int k = 0; k < 3; k++) {
            SupportDraw.debris(level, mat, from.add(Fx.jitter(0.3), Fx.jitter(0.3), Fx.jitter(0.3)),
                    new Vec3(Fx.jitter(0.05), -0.05, Fx.jitter(0.05)), 0.08f + Fx.RANDOM.nextFloat() * 0.06f);
        }
        SupportDraw.play(level, from, mat, SupportDraw.Cue.HIT, 0.7f, 0.7f);
    }

    /** Where the wall breaks through the ground: chunks of it thrown up, and the turf heaving. */
    private static void breakGround(ClientLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState ground = level.getBlockState(below);
        if (!ground.isFaceSturdy(level, below, Direction.UP)) return;
        Vec3 foot = Vec3.atBottomCenterOf(pos);
        for (int k = 0; k < 2; k++) {
            double ang = Fx.RANDOM.nextDouble() * Math.PI * 2;
            Vec3 vel = new Vec3(Math.cos(ang) * 0.1, 0.22 + Fx.RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.1);
            Rubble.throwChunk(level, ground, below, foot.add(Math.cos(ang) * 0.45, 0.1, Math.sin(ang) * 0.45), vel,
                    0.12f + Fx.RANDOM.nextFloat() * 0.1f, 40 + Fx.RANDOM.nextInt(40));
        }
        if (Fx.RANDOM.nextFloat() < 0.4f) Heave.start(level, foot, 1.4f, 0.3f);
    }

    /**
     * The floor's tiles: a hexagonal grid over the ground inside, each tile laid on the top of whatever
     * it lands on, a little uneven, pushed up later the further it is from the centre.
     */
    private static List<Tile> floor(ClientLevel level, BlockPos center, int radius) {
        List<Tile> out = new ArrayList<>();
        double reach = radius - 1.2;
        double colStep = TILE * 1.5, rowStep = TILE * Math.sqrt(3);
        Vec3 mid = Vec3.atBottomCenterOf(center);
        int cols = (int) Math.ceil(reach / colStep), rows = (int) Math.ceil(reach / rowStep) + 1;
        for (int ci = -cols; ci <= cols; ci++) {
            for (int ri = -rows; ri <= rows; ri++) {
                double x = ci * colStep, z = ri * rowStep + ((ci & 1) != 0 ? rowStep / 2 : 0);
                double dist = Math.sqrt(x * x + z * z);
                if (dist > reach || Fx.RANDOM.nextFloat() < 0.04f) continue; // a few gaps, as if worn
                double wx = mid.x + x, wz = mid.z + z;
                Double top = surface(level, wx, center.getY(), wz);
                if (top == null) continue;
                Vec3 n = new Vec3(Fx.jitter(0.06), 1, Fx.jitter(0.06)).normalize();
                int delay = (int) Math.round(DomainRules.CLOSE_TICKS * 0.4 + dist * 1.6);
                out.add(new Tile(new Vec3(wx, top + 0.05 + Fx.jitter(0.015), wz), n, delay));
            }
        }
        return out;
    }

    /** The top of the ground under a point, near the domain's floor, or null if there's none to lay a tile on. */
    private static Double surface(ClientLevel level, double x, int y, double z) {
        for (int dy = 2; dy >= -4; dy--) {
            BlockPos pos = BlockPos.containing(x, y + dy, z);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            if (dy == 2) return null; // buried: something stands there
            return pos.getY() + shape.max(Direction.Axis.Y);
        }
        return null;
    }

    // --- ticking -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    private static void clear() {
        DOMES.clear();
        SHARDS.clear();
        FALLS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = level.getGameTime();
        DOMES.removeIf(d -> (d.closing >= 0 && now > d.closing + SINK_TICKS) || now > d.endsAt + 60);
        for (Shard s : SHARDS) {
            if (!s.landed && now >= s.start + s.flight) {
                s.landed = true;
                Vec3 dir = s.to.subtract(s.from).normalize();
                for (int k = 0; k < 5; k++) {
                    Vec3 vel = dir.scale(0.12).add(Fx.jitter(0.12), 0.1 + Fx.RANDOM.nextDouble() * 0.15, Fx.jitter(0.12));
                    SupportDraw.debris(level, s.mat, s.to.add(Fx.jitter(0.2), Fx.jitter(0.2), Fx.jitter(0.2)), vel,
                            0.07f + Fx.RANDOM.nextFloat() * 0.07f);
                }
                SupportDraw.play(level, s.to, s.mat, SupportDraw.Cue.BREAK, 0.8f, 1.1f);
            }
        }
        SHARDS.removeIf(s -> s.landed);
        int sounds = 0;
        for (Fall f : FALLS) {
            if (f.done || now < f.at) continue;
            f.done = true;
            Vec3 c = Vec3.atCenterOf(f.pos);
            Vec3 out = c.subtract(f.mid).normalize();
            for (int k = 0; k < 2; k++) {
                Vec3 vel = f.flung ? out.scale(0.18 + Fx.RANDOM.nextDouble() * 0.12).add(0, 0.12, 0)
                        : new Vec3(Fx.jitter(0.06), -0.02 - Fx.RANDOM.nextDouble() * 0.05, Fx.jitter(0.06)).add(out.scale(-0.03));
                Rubble.throwChunk(level, f.state, f.pos, c.add(Fx.jitter(0.3), Fx.jitter(0.3), Fx.jitter(0.3)), vel,
                        0.2f + Fx.RANDOM.nextFloat() * 0.18f, 30 + Fx.RANDOM.nextInt(40));
            }
            if (sounds++ < 2 && Fx.RANDOM.nextFloat() < 0.4f) {
                level.playLocalSound(c.x, c.y, c.z, f.state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8f,
                        0.6f + Fx.RANDOM.nextFloat() * 0.2f, false);
            }
        }
        FALLS.removeIf(f -> f.done);
    }

    // --- drawing -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (DOMES.isEmpty() && SHARDS.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float now = level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (int pass = 0; pass < 2; pass++) {
            boolean glass = pass == 1;
            VertexConsumer vc = buffers.getBuffer(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
            for (Dome d : DOMES) {
                if (d.mat.glass() != glass || Vec3.atCenterOf(d.center).distanceToSqr(cam) > (Rubble.RANGE + d.radius) * (Rubble.RANGE + d.radius)) continue;
                for (Tile t : d.tiles) t.render(level, vc, pose, cam, d, now);
            }
            for (Shard s : SHARDS) if (s.mat.glass() == glass) s.render(level, vc, pose, cam, now);
            buffers.endBatch(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
        }
    }

    private static final class Dome {
        final BlockPos center;
        final int radius;
        final String element;
        final SupportDraw.Mat mat;
        final long start, endsAt;
        final List<Tile> tiles = new ArrayList<>();
        long closing = -1;

        Dome(BlockPos center, int radius, String element, SupportDraw.Mat mat, long start, long endsAt) {
            this.center = center;
            this.radius = radius;
            this.element = element;
            this.mat = mat;
            this.start = start;
            this.endsAt = endsAt;
        }
    }

    /** One floor tile. */
    private record Tile(Vec3 at, Vec3 normal, int delay) {
        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Dome d, float now) {
            float age = now - d.start - delay;
            float up = ConjureMotion.progress(age);
            if (up <= 0) return;
            double drop = 0.3 * (1 - up);
            double scale = 1;
            if (d.closing >= 0) {
                double sink = Math.min(1, (now - d.closing) / SINK_TICKS);
                drop += 0.35 * sink;
                scale = 1 - 0.4 * sink;
            }
            Vec3 c = at.subtract(0, drop, 0);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(c.x, c.y + 0.2, c.z));
            SupportDraw.slab(vc, pose, cam, d.mat, light, 0.9f, c, normal, new Vec3(1, 0, 0), TILE_DRAWN * scale, 0.1, 6);
        }
    }

    /** A sure-hit shard in flight. */
    private static final class Shard {
        final Vec3 from, to;
        final SupportDraw.Mat mat;
        final long start;
        final int flight;
        final double spin = Fx.RANDOM.nextDouble() * Math.PI * 2;
        boolean landed;

        Shard(Vec3 from, Vec3 to, SupportDraw.Mat mat, long start, int flight) {
            this.from = from;
            this.to = to;
            this.mat = mat;
            this.start = start;
            this.flight = flight;
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float now) {
            double t = (now - start) / flight;
            if (t < 0 || t > 1) return;
            // It works loose for a moment, then flies faster and faster.
            double along = t < 0.15 ? 0 : Math.pow((t - 0.15) / 0.85, 1.6);
            Vec3 dir = to.subtract(from).normalize();
            Vec3 c = from.add(to.subtract(from).scale(along)).add(t < 0.15 ? dir.scale(-0.08 * t / 0.15) : Vec3.ZERO);
            Vec3 side = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0, 1, 0)).normalize() : new Vec3(1, 0, 0);
            Vec3 up = dir.cross(side).normalize();
            double a = spin + (now - start) * 0.9;
            Vec3 y = up.scale(Math.cos(a)).add(side.scale(Math.sin(a)));
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(c));
            SupportDraw.box(vc, pose, cam, mat, light, 0.95f, c, dir, y, 0.7, 0.22, 0.16);
        }
    }

    /** A piece of the shell coming down, at a set tick. */
    private static final class Fall {
        final BlockPos pos;
        final BlockState state;
        final long at;
        final boolean flung;
        final Vec3 mid;
        boolean done;

        Fall(BlockPos pos, BlockState state, long at, boolean flung, Vec3 mid) {
            this.pos = pos;
            this.state = state;
            this.at = at;
            this.flung = flung;
            this.mid = mid;
        }
    }
}
