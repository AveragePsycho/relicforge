package com.jams.relicforge.client.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.archivist.ReachPath;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A core of ground lifting away (Act 1, "Taking"). The moment an arm closes on the ground the server says which
 * columns go ({@code FightPacket.CAPTURE}); before they do, this copies the core's outside blocks out of the client's
 * own world (with their real light and tint) into a mesh kept on the GPU, and draws it rising out of the crater, slowly
 * at first, turning a little, up through the tear. The real blocks are gone by then; nothing here touches the world.
 * Only cores within sight are copied (the client has to have their chunks).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class LiftedGround {
    private static final Map<RenderType, BufferBuilder> BUILDERS = new HashMap<>();
    private LiftedGround() {}

    /** How long it takes to rise how far, and the most blocks one copy will hold. */
    static final float RISE = 560, HEIGHT = 640;
    static final int MOST = 60000;

    /** A core lifting: its id, its corner (x, lowest y, z), its size, when it started, and its mesh per layer. */
    public static final class Lift {
        public final int id;
        public final double x, y, z;
        public final int width, depth, height;
        public final long start;
        final Map<RenderType, VertexBuffer> mesh;

        Lift(int id, double x, double y, double z, int width, int depth, int height, long start, Map<RenderType, VertexBuffer> mesh) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.height = height;
            this.start = start;
            this.mesh = mesh;
        }

        /** How far it has risen, in blocks. */
        public double risen(long now, float partial) {
            float t = Math.max(0, (now - start + partial) / RISE);
            return HEIGHT * Math.pow(t, 2.4);
        }

        void close() {
            for (VertexBuffer vb : mesh.values()) vb.close();
            mesh.clear();
        }
    }

    private static final List<Lift> LIFTS = new ArrayList<>();

    public static List<Lift> lifts() {
        return List.copyOf(LIFTS);
    }

    static void clear() {
        for (Lift l : LIFTS) l.close();
        LIFTS.clear();
    }

    /** {@code ints}: id, box x0, z0, width, depth, top y, then each column's bottom y (Integer.MIN_VALUE: not taken). */
    static void capture(int[] ints, long start) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || ints.length < 6) return;
        int id = ints[0], x0 = ints[1], z0 = ints[2], w = ints[3], d = ints[4], top = ints[5];
        if (ints.length < 6 + w * d) return;
        int bottom = Integer.MAX_VALUE;
        for (int i = 0; i < w * d; i++) if (ints[6 + i] != Integer.MIN_VALUE) bottom = Math.min(bottom, ints[6 + i]);
        if (bottom == Integer.MAX_VALUE || top < bottom) return;
        int h = top - bottom + 1;
        if (!level.hasChunk(x0 >> 4, z0 >> 4) && !level.hasChunk((x0 + w) >> 4, (z0 + d) >> 4)) return;
        BlockState[] states = new BlockState[w * d * h];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < d; j++) {
                int b = ints[6 + j * w + i];
                if (b == Integer.MIN_VALUE || !level.hasChunk((x0 + i) >> 4, (z0 + j) >> 4)) continue;
                for (int y = b; y <= top; y++) {
                    BlockState s = level.getBlockState(p.set(x0 + i, y, z0 + j));
                    if (!s.isAir()) states[(y - bottom) * w * d + j * w + i] = s;
                }
            }
        }
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        RandomSource random = RandomSource.create();
        for (BufferBuilder old : BUILDERS.values()) if (old.building()) old.end().release(); // a capture cut short
        Map<RenderType, BufferBuilder> builders = new HashMap<>();
        PoseStack pose = new PoseStack();
        int drawn = 0;
        for (int y = 0; y < h && drawn < MOST; y++) {
            for (int j = 0; j < d; j++) {
                for (int i = 0; i < w; i++) {
                    BlockState s = states[y * w * d + j * w + i];
                    if (s == null || s.getRenderShape() != RenderShape.MODEL || !open(states, w, d, h, i, y, j)) continue;
                    p.set(x0 + i, bottom + y, z0 + j);
                    BakedModel model = blocks.getBlockModel(s);
                    random.setSeed(s.getSeed(p));
                    for (RenderType layer : model.getRenderTypes(s, random, ModelData.EMPTY)) {
                        BufferBuilder b = builders.computeIfAbsent(layer, k -> {
                            // one builder per layer for the whole game: a BufferBuilder's memory is never handed back
                            BufferBuilder nb = BUILDERS.computeIfAbsent(k, kk -> new BufferBuilder(1 << 16));
                            nb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                            return nb;
                        });
                        pose.pushPose();
                        pose.translate(i, y, j);
                        // the real place, while the blocks are still there: their own light and tint
                        blocks.renderBatched(s, p, level, pose, b, false, random, ModelData.EMPTY, layer);
                        pose.popPose();
                    }
                    drawn++;
                }
            }
        }
        Map<RenderType, VertexBuffer> mesh = new HashMap<>();
        for (Map.Entry<RenderType, BufferBuilder> e : builders.entrySet()) {
            BufferBuilder.RenderedBuffer r = e.getValue().end();
            if (r.isEmpty()) {
                r.release();
                continue;
            }
            VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
            vb.bind();
            vb.upload(r);
            VertexBuffer.unbind();
            mesh.put(e.getKey(), vb);
        }
        if (mesh.isEmpty()) return;
        LIFTS.add(new Lift(id, x0, bottom, z0, w, d, h, start, mesh));
    }

    /** Whether a copied block shows: any side open to air, or to the edge of what was taken. */
    private static boolean open(BlockState[] s, int w, int d, int h, int i, int y, int j) {
        if (i == 0 || j == 0 || y == 0 || i == w - 1 || j == d - 1 || y == h - 1) return true;
        int at = y * w * d + j * w + i;
        return s[at - 1] == null || s[at + 1] == null || s[at - w] == null || s[at + w] == null
                || s[at - w * d] == null || s[at + w * d] == null
                || !s[at - 1].canOcclude() || !s[at + 1].canOcclude() || !s[at - w].canOcclude() || !s[at + w].canOcclude()
                || !s[at - w * d].canOcclude() || !s[at + w * d].canOcclude();
    }

    /** The taking reach that tapped this core: one come down on it, acting when it was captured. */
    static FightClient.Reach reachFor(Lift l) {
        double mx = l.x + l.width / 2.0, mz = l.z + l.depth / 2.0;
        for (FightClient.Reach r : FightClient.reaches()) {
            if (r.kind() != 0 || Math.abs(r.start() + r.lower() - l.start) > 60) continue;
            if (Math.abs(r.x() - mx) <= l.width / 2.0 + 4 && Math.abs(r.z() - mz) <= l.depth / 2.0 + 4) return r;
        }
        return null;
    }

    /**
     * How lift {@code l}, {@code age} ticks old and carried {@code by} blocks, is placed round its corner (l.x, l.y, l.z):
     * risen or hanging from its reach, turning slowly and tipping a little as it goes about its middle, roots trailing.
     */
    private static Matrix4f turn(Lift l, float age, double[] by) {
        float k = Math.min(1, age / RISE);
        return new Matrix4f()
                .translate((float) (l.width / 2.0 + by[0]), (float) by[1], (float) (l.depth / 2.0 + by[2]))
                .rotateY(k * k * 0.6f + (l.id % 5) * 0.1f * k)
                .rotateX(0.12f * k * ((l.id & 1) == 0 ? 1 : -1))
                .translate(-l.width / 2.0f, 0, -l.depth / 2.0f);
    }

    /**
     * Where the point (x, y, z) of lifted core {@code id}, as it stood before the lift, is drawn now (world blocks), with
     * exactly {@link #render}'s carry and turn; null when that lift isn't drawn (never copied here, or gone). For a
     * boarder's seat ({@code archivist.inside.BoardingSeat#follow}), so the rider is carried with the ground they stood on.
     */
    public static Vec3 carry(int id, double x, double y, double z, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        long now = mc.level.getGameTime();
        for (Lift l : LIFTS) {
            if (l.id != id) continue;
            float age = now - l.start + partial;
            if (age > RISE * 1.25f || age < -40) return null;
            double[] by = {0, l.risen(now, partial), 0};
            FightClient.Reach reach = reachFor(l);
            if (reach != null) {
                by = ReachPath.carried(reach, now, partial);
                if (by == null) return null;
            }
            Vector3f p = turn(l, age, by).transformPosition(new Vector3f((float) (x - l.x), (float) (y - l.y), (float) (z - l.z)));
            return new Vec3(l.x + p.x, l.y + p.y, l.z + p.z);
        }
        return null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || LIFTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        var it = LIFTS.iterator();
        while (it.hasNext()) {
            Lift l = it.next();
            float age = now - l.start + partial;
            if (age > RISE * 1.25f || age < -40) {
                l.close();
                it.remove();
                continue;
            }
            // rf438: it hangs from the fingertip that tapped it, all the way up and out of the dome
            double[] by = {0, l.risen(now, partial), 0};
            FightClient.Reach reach = reachFor(l);
            if (reach != null) {
                by = ReachPath.carried(reach, now, partial);
                if (by == null) {
                    l.close();
                    it.remove();
                    continue;
                }
            }
            Matrix4f mv = new Matrix4f(event.getPoseStack().last().pose());
            mv.translate((float) (l.x - cam.x), (float) (l.y - cam.y), (float) (l.z - cam.z)).mul(turn(l, age, by));
            for (RenderType layer : RenderType.chunkBufferLayers()) {
                VertexBuffer vb = l.mesh.get(layer);
                if (vb == null) continue;
                layer.setupRenderState();
                ShaderInstance shader = RenderSystem.getShader();
                if (shader != null) {
                    if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0f, 0f, 0f);
                    vb.bind();
                    vb.drawWithShader(mv, event.getProjectionMatrix(), shader);
                    VertexBuffer.unbind();
                }
                layer.clearRenderState();
            }
        }
    }
}
