package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritLook;
import com.jams.relicforge.core.rune.works.WritPanel;
import com.jams.relicforge.core.rune.works.WritScene;
import com.jams.relicforge.core.rune.works.Writs;
import com.jams.relicforge.rune.WorksTerrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Writs in the world (design automation/inscriptions/writs-design.md): the lines cut across a module's wall, drawn as
 * grooves block by block (a line crosses a seam like any other point), each lit by how it reads: the module's colour
 * where it's right, dull amber where it's the right kind but not right, a dark rust where it's wrong; blots and lines
 * not yet joined up stay bare stone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWrits {
    private ClientWrits() {}

    /** One writ: its keystone's chunk, the faces it lies on, and each block's piece of it as (u0, v0, u1, v1, mark). */
    record Shown(long chunk, BlockPos anchor, Direction side, int colour, Map<BlockPos, List<double[]>> pieces, List<double[]> path,
                 List<WritScene.Cell> cells, List<WritLook.Part> parts) {
        Shown(long chunk, BlockPos anchor, Direction side, int colour, Map<BlockPos, List<double[]>> pieces) {
            this(chunk, anchor, side, colour, pieces, List.of(), List.of(), List.of());
        }

        /** Whether it's a writ-language writ (cells in cartouches) rather than an old writ's lines. */
        boolean lang() {
            return !cells.isEmpty();
        }
    }

    /** Writs by their keystone (pos * 6 + face): a module's one, or a grand work's crown and folios. */
    private static final Map<Long, List<Shown>> WRITS = new HashMap<>();
    private static final double RANGE = 48;
    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final RenderType FILL = RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE);
    private static final Random RANDOM = new Random();
    private static final int DIM = 0x8A7448, CRACKED = 0x6E2A1E, GUTTER = 0xFFB060, HOT = 0xFFF4E2;

    static long key(BlockPos pos, Direction dir) {
        return pos.asLong() * 6 + dir.ordinal();
    }

    /** A keystone's writs arrived ("~" between; empty: it has none); {@code fresh}, they changed in view, so new lines throw chips. */
    static void receive(ClientLevel level, long chunk, BlockPos keyPos, Direction keyFace, String encoded, boolean fresh) {
        long key = key(keyPos, keyFace);
        List<Shown> old = WRITS.remove(key);
        if (encoded == null || encoded.isEmpty()) return;
        List<Shown> now = new ArrayList<>();
        for (String one : encoded.split("~")) {
            Shown s = parse(chunk, one);
            if (s == null) continue;
            now.add(s);
            if (!fresh) continue;
            Shown was = null;
            if (old != null) for (Shown o : old) if (o.anchor().equals(s.anchor()) && o.side() == s.side()) was = o;
            int had = was == null ? 0 : was.pieces().values().stream().mapToInt(List::size).sum();
            int has = s.pieces().values().stream().mapToInt(List::size).sum();
            if (has > had) chips(level, s, 2);
        }
        if (!now.isEmpty()) WRITS.put(key, now);
    }

    private static Shown parse(long chunk, String encoded) {
        if (encoded.startsWith("L#")) return parseLang(chunk, encoded);
        String[] p = encoded.split("#", 5);
        if (p.length < 4) return null;
        BlockPos anchor;
        Direction side;
        int colour;
        try {
            anchor = BlockPos.of(Long.parseLong(p[0]));
            side = Direction.from3DDataValue(Integer.parseInt(p[1]));
            colour = Integer.parseInt(p[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        String marks = p[3];
        List<Stroke> strokes = new ArrayList<>();
        if (p.length > 4 && !p[4].isEmpty()) {
            for (String s : p[4].split("\\|")) {
                Stroke st = Stroke.decode(s, WritPanel.LINE_CHARS);
                if (st != null) strokes.add(st);
            }
        }
        Map<BlockPos, List<double[]>> pieces = new LinkedHashMap<>();
        for (int i = 0; i < strokes.size(); i++) {
            int mark = i < marks.length() ? marks.charAt(i) - '0' : Writs.DARK;
            cut(anchor, side, strokes.get(i), mark, pieces);
        }
        return new Shown(chunk, anchor, side, colour, pieces);
    }

    /**
     * A writ-language writ (WritService.encodedLang, core.rune.works.WritScene): each cell's glyph scaled into its quarter of
     * its block's face, its cartouche and glow (WritLook), and the quill's last path as wall points, cell centres in order.
     */
    private static Shown parseLang(long chunk, String encoded) {
        String[] p = encoded.split("#", -1);
        if (p.length < 6) return null;
        BlockPos anchor;
        Direction side;
        int colour;
        try {
            anchor = BlockPos.of(Long.parseLong(p[1]));
            side = Direction.from3DDataValue(Integer.parseInt(p[2]));
            colour = Integer.parseInt(p[3]);
        } catch (NumberFormatException e) {
            return null;
        }
        var cell = WorksTerrain.cell(anchor);
        var face = WorksTerrain.side(side);
        List<WritScene.Cell> cells = WritScene.cells(p[4]);
        Map<BlockPos, List<double[]>> pieces = new LinkedHashMap<>();
        // Each cell's stroke and where its first and last dots land on the wall (wall u, v), to join ligatures after.
        Map<Long, Stroke> strokes = new LinkedHashMap<>();
        Map<Long, double[]> ends = new HashMap<>();
        Map<Long, Integer> marks = new HashMap<>();
        java.util.Set<Long> great = new java.util.HashSet<>();
        for (WritScene.Cell c : cells) {
            List<double[]> dots = c.dots();
            for (int i = 0; i + 1 < dots.size(); i++) {
                double[] x = dots.get(i), y = dots.get(i + 1);
                join(cell, face, x[0], x[1], y[0], y[1], c.mark(), pieces);
            }
            long key = com.jams.relicforge.core.rune.works.WritGrid.key(c.col(), c.row());
            double[] first = dots.get(0), lastDot = dots.get(dots.size() - 1);
            strokes.put(key, c.stroke());
            marks.put(key, c.mark());
            if (c.great()) great.add(key);
            ends.put(key, new double[] {first[0], first[1], lastDot[0], lastDot[1]});
        }
        // Ligatures: a groove runs from one glyph's last dot on into the next glyph's first.
        java.util.Set<Long> joinable = new java.util.HashSet<>();
        marks.forEach((k, m) -> {
            if (m != Writs.DARK && m != Writs.CRACKED) joinable.add(k);
        });
        com.jams.relicforge.core.rune.works.WritJoins.ligatures(strokes, joinable, com.jams.relicforge.core.rune.works.WritJoins.covered(great), java.util.Set.of())
                .forEach((from, to) -> {
                    double[] x = ends.get(from), y = ends.get(to);
                    join(cell, face, x[2], x[3], y[0], y[1], marks.get(from), pieces);
                });
        List<double[]> path = new ArrayList<>();
        // Each beat's flask (grade, -1 for none, and how far it has cooled) colours the spark there.
        for (WritScene.Beat b : WritScene.path(p[5])) path.add(new double[] {b.u(), b.v(), b.grade(), b.cool()});
        return new Shown(chunk, anchor, side, colour, pieces, List.copyOf(path), List.copyOf(cells), WritLook.parts(cells, colour));
    }

    /** A straight groove from wall point (u0, v0) to (u1, v1), split at the seam between blocks if it crosses one. */
    private static void join(com.jams.relicforge.core.rune.works.Cell cell, com.jams.relicforge.core.rune.works.Side face, double u0, double v0, double u1, double v1, int mark, Map<BlockPos, List<double[]>> out) {
        List<Double> ts = new ArrayList<>(List.of(0.0, 1.0));
        double[] a = {u0, v0}, b = {u1, v1};
        for (int axis = 0; axis < 2; axis++) {
            double lo = Math.min(a[axis], b[axis]), hi = Math.max(a[axis], b[axis]);
            for (double k = Math.floor(lo) + 1; k < hi; k++) ts.add((k - a[axis]) / (b[axis] - a[axis]));
        }
        ts.sort(null);
        for (int k = 0; k + 1 < ts.size(); k++) {
            double t0 = ts.get(k), t1 = ts.get(k + 1);
            if (t1 - t0 < 1e-6) continue;
            double tm = (t0 + t1) / 2;
            var spot = WritLattice.spot(a[0] + (b[0] - a[0]) * tm, a[1] + (b[1] - a[1]) * tm);
            BlockPos pos = WorksTerrain.pos(WritLattice.cell(cell, face, spot));
            out.computeIfAbsent(pos, x -> new ArrayList<>()).add(new double[] {
                    a[0] + (b[0] - a[0]) * t0 - spot.a(), a[1] + (b[1] - a[1]) * t0 - spot.b(),
                    a[0] + (b[0] - a[0]) * t1 - spot.a(), a[1] + (b[1] - a[1]) * t1 - spot.b(), mark});
        }
    }

    /** {@code s} split at the seams between blocks, each piece in its block's own face coordinates. */
    private static void cut(BlockPos anchor, Direction side, Stroke s, int mark, Map<BlockPos, List<double[]>> out) {
        var cell = WorksTerrain.cell(anchor);
        var face = WorksTerrain.side(side);
        for (int i = 0; i + 1 < s.points().size(); i++) {
            double[] a = WritLattice.uv(s.points().get(i)), b = WritLattice.uv(s.points().get(i + 1));
            List<Double> ts = new ArrayList<>(List.of(0.0, 1.0));
            for (int axis = 0; axis < 2; axis++) {
                double lo = Math.min(a[axis], b[axis]), hi = Math.max(a[axis], b[axis]);
                for (double k = Math.floor(lo) + 1; k < hi; k++) ts.add((k - a[axis]) / (b[axis] - a[axis]));
            }
            ts.sort(null);
            for (int k = 0; k + 1 < ts.size(); k++) {
                double t0 = ts.get(k), t1 = ts.get(k + 1);
                if (t1 - t0 < 1e-6) continue;
                double tm = (t0 + t1) / 2;
                var spot = WritLattice.spot(a[0] + (b[0] - a[0]) * tm, a[1] + (b[1] - a[1]) * tm);
                BlockPos pos = WorksTerrain.pos(WritLattice.cell(cell, face, spot));
                out.computeIfAbsent(pos, x -> new ArrayList<>()).add(new double[] {
                        a[0] + (b[0] - a[0]) * t0 - spot.a(), a[1] + (b[1] - a[1]) * t0 - spot.b(),
                        a[0] + (b[0] - a[0]) * t1 - spot.a(), a[1] + (b[1] - a[1]) * t1 - spot.b(), mark});
            }
        }
    }

    /** Whether a writ lies over {@code pos}'s face {@code dir} (a keystone under its own writ's seal shows the seal alone). */
    static boolean covers(BlockPos pos, Direction dir) {
        for (List<Shown> ws : WRITS.values()) for (Shown w : ws) if (w.side() == dir && w.anchor().equals(pos)) return true;
        return false;
    }

    static void unload(long chunk) {
        WRITS.values().removeIf(ws -> !ws.isEmpty() && ws.get(0).chunk() == chunk);
    }

    static void clear() {
        WRITS.clear();
    }

    private static void chips(ClientLevel level, Shown w, int budgetPerBlock) {
        for (Map.Entry<BlockPos, List<double[]>> e : w.pieces().entrySet()) {
            BlockState state = level.getBlockState(e.getKey());
            if (state.isAir()) continue;
            ClientInscriptions.Face f = face(e.getKey(), w.side());
            for (int k = 0; k < budgetPerBlock; k++) {
                double[] seg = e.getValue().get(RANDOM.nextInt(e.getValue().size()));
                double t = RANDOM.nextDouble();
                Vec3 p = ClientInscriptions.at(f, seg[0] + (seg[2] - seg[0]) * t, seg[1] + (seg[3] - seg[1]) * t, 0.04);
                Vec3 out = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
                Vec3 vel = out.scale(0.06 + RANDOM.nextDouble() * 0.08)
                        .add((RANDOM.nextDouble() - 0.5) * 0.12, 0.04 + RANDOM.nextDouble() * 0.06, (RANDOM.nextDouble() - 0.5) * 0.12);
                Rubble.throwChunk(level, state, e.getKey(), p, vel, 0.035f + RANDOM.nextFloat() * 0.035f, 10 + RANDOM.nextInt(20));
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x, p.y, p.z, vel.x, vel.y, vel.z);
            }
        }
    }

    private static ClientInscriptions.Face face(BlockPos pos, Direction dir) {
        return new ClientInscriptions.Face(pos, dir, List.of(), 0, 0, false, 0, false, (byte) 0, 0);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || WRITS.isEmpty()) return;
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose last = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer blocks = buffers.getBuffer(BLOCKS);
        List<Object[]> lit = new ArrayList<>();
        for (List<Shown> ws : WRITS.values()) for (Shown w : ws) {
            if (w.anchor().distToCenterSqr(cam) > RANGE * RANGE) continue;
            for (Map.Entry<BlockPos, List<double[]>> e : w.pieces().entrySet()) {
                BlockPos pos = e.getKey();
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) continue;
                ClientInscriptions.Face f = face(pos, w.side());
                Vec3 n = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
                Vec3 toCam = cam.subtract(ClientInscriptions.at(f, 0.5, 0.5, 0));
                if (toCam.dot(n) <= 0) continue;
                double dist = Math.sqrt(toCam.lengthSqr());
                TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
                int light = LevelRenderer.getLightColor(level, pos.relative(w.side()));
                ClientInscriptions.grooves(blocks, last, cam, f, e.getValue(), sprite, light, ClientInscriptions.lift(dist), ClientInscriptions.step(dist));
                lit.add(new Object[] {f, e.getValue(), w.colour(), light, dist, w.lang()});
            }
        }
        buffers.endBatch(BLOCKS);
        if (lit.isEmpty()) return;
        VertexConsumer fill = buffers.getBuffer(FILL);
        // A guttering word (a grand work's waking rite) flickers like a candle about to go out.
        long t = level.getGameTime();
        boolean flame = ((t * 7 + (t >> 2) * 13) % 5) < 3;
        for (Object[] o : lit) {
            ClientInscriptions.Face f = (ClientInscriptions.Face) o[0];
            @SuppressWarnings("unchecked") List<double[]> segs = (List<double[]>) o[1];
            int colour = (int) o[2], light = (int) o[3];
            double dist = (double) o[4];
            boolean lang = (boolean) o[5];
            for (int mark : new int[] {Writs.LIT, Writs.DIM, Writs.CRACKED, Writs.GUTTER, Writs.HOT}) {
                if (mark == Writs.GUTTER && !flame) continue;
                List<double[]> these = new ArrayList<>();
                for (double[] s : segs) if ((int) s[4] == mark) these.add(s);
                if (these.isEmpty()) continue;
                int c = lang ? WritLook.fill(mark, colour)
                        : mark == Writs.LIT ? colour : mark == Writs.DIM ? DIM : mark == Writs.GUTTER ? GUTTER : mark == Writs.HOT ? HOT : CRACKED;
                ClientInscriptions.Face filled = new ClientInscriptions.Face(f.pos(), f.dir(), List.of(), 1, c, false, 0, false, (byte) 0, 0);
                // What the quill lit, and heat, glow in the dark as in daylight (lighting nothing round them).
                ClientInscriptions.fillGrooves(fill, last, cam, filled, these, WritLook.bright(mark) ? LightTexture.FULL_BRIGHT : light,
                        ClientInscriptions.lift(dist) + 3 * ClientInscriptions.step(dist), ClientInscriptions.step(dist));
            }
        }
        sparks(fill, last, cam, level, event.getPartialTick());
        buffers.endBatch(FILL);
        // Cartouches and glow over the grooves (core.rune.works.WritLook), by how near each writ is.
        WritFx.draw(buffers, last, cam, level, flame, langWrits(cam));
    }

    /** The writ-language writs worth drawing from {@code cam}, each with how far it is. */
    private static List<Object[]> langWrits(Vec3 cam) {
        List<Object[]> out = new ArrayList<>();
        for (List<Shown> ws : WRITS.values()) for (Shown w : ws) {
            if (!w.lang()) continue;
            double d = Math.sqrt(w.anchor().distToCenterSqr(cam));
            if (d <= RANGE) out.add(new Object[] {w, d});
        }
        return out;
    }

    /** Beats a second the spark runs the quill's last path at. */
    private static final double SPARK_BEATS = 6;

    /** A spark running each writ-language writ's last path, beat by beat, the way its quill went. */
    private static void sparks(VertexConsumer fill, PoseStack.Pose last, Vec3 cam, ClientLevel level, float partial) {
        double time = (level.getGameTime() + partial) / 20.0 * SPARK_BEATS;
        for (List<Shown> ws : WRITS.values()) for (Shown w : ws) {
            List<double[]> path = w.path();
            if (path.size() < 2 || w.anchor().distToCenterSqr(cam) > RANGE * RANGE) continue;
            // A beat's rest at the end before it runs again.
            double at = time % (path.size() + 2);
            if (at >= path.size() - 1) continue;
            int i = (int) at;
            double f = at - i;
            double[] a = path.get(i), b = path.get(i + 1);
            double u = a[0] + (b[0] - a[0]) * f, v = a[1] + (b[1] - a[1]) * f;
            double du = b[0] - a[0], dv = b[1] - a[1], len = Math.hypot(du, dv);
            if (len < 1e-6) continue;
            du /= len;
            dv /= len;
            var spot = WritLattice.spot(u, v);
            BlockPos pos = WorksTerrain.pos(WritLattice.cell(WorksTerrain.cell(w.anchor()), WorksTerrain.side(w.side()), spot));
            if (level.getBlockState(pos).isAir()) continue;
            // A flask carried runs the spark hot to white to blue as it cools, longer for each grade.
            int grade = (int) b[2];
            double lu = u - spot.a(), lv = v - spot.b(), tail = 0.16 * com.jams.relicforge.core.rune.works.WritPage.threadWidth(grade);
            List<double[]> seg = List.of(new double[] {lu - du * tail, lv - dv * tail, lu, lv, Writs.LIT});
            Vec3 n = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
            ClientInscriptions.Face f0 = face(pos, w.side());
            Vec3 toCam = cam.subtract(ClientInscriptions.at(f0, 0.5, 0.5, 0));
            if (toCam.dot(n) <= 0) continue;
            double dist = Math.sqrt(toCam.lengthSqr());
            int bright = com.jams.relicforge.core.rune.works.WritPage.thread(grade, b[3], 0xFFF4D0);
            ClientInscriptions.Face lit = new ClientInscriptions.Face(pos, w.side(), List.of(), 1, bright, false, 0, false, (byte) 0, 0);
            ClientInscriptions.fillGrooves(fill, last, cam, lit, seg, LightTexture.FULL_BRIGHT,
                    ClientInscriptions.lift(dist) + 5 * ClientInscriptions.step(dist), ClientInscriptions.step(dist));
        }
    }
}
