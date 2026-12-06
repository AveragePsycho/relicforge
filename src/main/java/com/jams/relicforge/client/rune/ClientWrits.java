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
    record Shown(long chunk, BlockPos anchor, Direction side, int colour, Map<BlockPos, List<double[]>> pieces, List<WritScene.Beat> path,
                 List<WritScene.Cell> cells, List<WritLook.Part> parts, String dialect) {
        Shown(long chunk, BlockPos anchor, Direction side, int colour, Map<BlockPos, List<double[]>> pieces) {
            this(chunk, anchor, side, colour, pieces, List.of(), List.of(), List.of(), null);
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
            // P14b: a carve that leaves a word newly cracked gives a dry crack where the writ is.
            if (count(s, Writs.CRACKED) > (was == null ? 0 : count(was, Writs.CRACKED))) {
                Vec3 at = Vec3.atCenterOf(s.anchor());
                level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.DEEPSLATE_TILES_BREAK, net.minecraft.sounds.SoundSource.BLOCKS,
                        0.7f, 1.6f + RANDOM.nextFloat() * 0.2f, false);
                level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.POINTED_DRIPSTONE_LAND, net.minecraft.sounds.SoundSource.BLOCKS,
                        0.4f, 0.6f, false);
            }
            WritParticles.heated(level, was, s);
        }
        if (!now.isEmpty()) WRITS.put(key, now);
    }

    /** Ticks a working pulse takes to fade. */
    private static final float PULSE = 16;

    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    /** How many of a writ's pieces read {@code mark}. */
    private static int count(Shown w, int mark) {
        int n = 0;
        for (List<double[]> segs : w.pieces().values()) for (double[] seg : segs) if ((int) seg[4] == mark) n++;
        return n;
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
        List<WritScene.Beat> beats = WritScene.path(p[5]);
        String dialect = p.length > 6 && !p[6].isEmpty() ? p[6] : null;
        // The thread under the cartouches, the ligatures' bars over them.
        List<WritLook.Part> parts = new ArrayList<>(WritLook.thread(cells, beats, colour, dialect));
        parts.addAll(WritLook.parts(cells, colour));
        parts.addAll(WritLook.ligatures(cells, colour));
        parts.addAll(WritLook.great(cells, colour));
        return new Shown(chunk, anchor, side, colour, pieces, List.copyOf(beats), List.copyOf(cells), List.copyOf(parts), dialect);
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

    /** Every writ shown just now. */
    static List<Shown> shown() {
        List<Shown> out = new ArrayList<>();
        for (List<Shown> ws : WRITS.values()) out.addAll(ws);
        return out;
    }

    /** P14b: whether a writ shown just now has a piece on face {@code side} of {@code pos} (frame sigils step aside for it). */
    static boolean lies(BlockPos pos, Direction side) {
        for (List<Shown> ws : WRITS.values()) for (Shown w : ws) if (w.side() == side && w.pieces().containsKey(pos)) return true;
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
            BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, e.getKey());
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
        float nowT = level.getGameTime() + event.getPartialTick();
        for (Map.Entry<Long, List<Shown>> we : WRITS.entrySet()) for (Shown w : we.getValue()) {
            if (w.anchor().distToCenterSqr(cam) > RANGE * RANGE) continue;
            // P14b: the working pulse, the lit lines flaring toward white for a moment each time the module works.
            float pulse = Math.max(0, 1 - ClientWorks.sinceWorked(we.getKey(), nowT) / PULSE);
            int colour = pulse <= 0 ? w.colour() : mix(w.colour(), HOT, 0.55f * pulse);
            for (Map.Entry<BlockPos, List<double[]>> e : w.pieces().entrySet()) {
                BlockPos pos = e.getKey();
                BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, pos);
                if (state.isAir()) continue;
                ClientInscriptions.Face f = face(pos, w.side());
                Vec3 n = new Vec3(w.side().getStepX(), w.side().getStepY(), w.side().getStepZ());
                Vec3 toCam = cam.subtract(ClientInscriptions.at(f, 0.5, 0.5, 0));
                if (toCam.dot(n) <= 0) continue;
                double dist = Math.sqrt(toCam.lengthSqr());
                TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
                int light = LevelRenderer.getLightColor(level, pos.relative(w.side()));
                ClientInscriptions.grooves(blocks, last, cam, f, e.getValue(), sprite, light, ClientInscriptions.lift(dist), ClientInscriptions.step(dist));
                lit.add(new Object[] {f, e.getValue(), colour, light, dist, w.lang()});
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
            for (int mark : new int[] {Writs.BLOT, Writs.LIT, Writs.DIM, Writs.CRACKED, Writs.GUTTER, Writs.HOT}) {
                if (mark == Writs.GUTTER && !flame) continue;
                List<double[]> these = new ArrayList<>();
                for (double[] s : segs) if ((int) s[4] == mark) these.add(s);
                if (these.isEmpty()) continue;
                // P14b tells: a blot is a dark smear, a wrong word cracks with hairlines off its strokes.
                if (mark == Writs.BLOT) these = WritLook.smear(these);
                else if (mark == Writs.CRACKED) these.addAll(WritLook.cracks(these));
                int c = lang || mark == Writs.BLOT ? WritLook.fill(mark, colour)
                        : mark == Writs.LIT ? colour : mark == Writs.DIM ? DIM : mark == Writs.GUTTER ? GUTTER : mark == Writs.HOT ? HOT : CRACKED;
                ClientInscriptions.Face filled = new ClientInscriptions.Face(f.pos(), f.dir(), List.of(), 1, c, false, 0, false, (byte) 0, 0);
                // What the quill lit, and heat, glow in the dark as in daylight (lighting nothing round them).
                ClientInscriptions.fillGrooves(fill, last, cam, filled, these, WritLook.bright(mark) ? LightTexture.FULL_BRIGHT : light,
                        ClientInscriptions.lift(dist) + 3 * ClientInscriptions.step(dist), ClientInscriptions.step(dist));
            }
        }
        buffers.endBatch(FILL);
        // Cartouches, thread and bead over the grooves (core.rune.works.WritLook), by how near each writ is.
        WritFx.draw(buffers, event.getPoseStack(), cam, level, flame, (t + event.getPartialTick()) / 20.0, langWrits(cam));
    }

    // --- writs drawn outside the world (rf791) ---------------------------------------------------------

    /**
     * rf791: a writ-language writ drawn somewhere other than the level (a Ponder scene, its pose in the scene's block
     * space), as the world draws it: {@code cells} and {@code path} as rune.WritService.encodedLang sends them, the cell at
     * {@code cutting} (an index into them, -1 for none) only cut as far as {@code part} (0-1), its cartouche coming once
     * it's whole. Seen from about {@code dist} blocks, {@code time} in seconds for the quill's bead.
     */
    public static void drawWrit(MultiBufferSource buffers, PoseStack pose, net.minecraft.world.level.Level level, BlockPos anchor, Direction side, int colour,
                                String cells, String path, int cutting, double part, double time, double dist) {
        List<String> each = new ArrayList<>(cells.isEmpty() ? List.of() : List.of(cells.split("\\|")));
        String cut = cutting >= 0 && cutting < each.size() ? each.remove(cutting) : null;
        Shown w = parseLang(0, "L#" + anchor.asLong() + "#" + side.get3DDataValue() + "#" + colour + "#" + String.join("|", each) + "#" + path + "#");
        if (w == null) return;
        Map<BlockPos, List<double[]>> pieces = new LinkedHashMap<>(w.pieces());
        if (cut != null && part > 0) {
            // The glyph going in: its grooves as far along its dots as the cutting has got.
            List<WritScene.Cell> one = WritScene.cells(cut);
            if (!one.isEmpty()) {
                List<double[]> dots = one.get(0).dots();
                double total = 0;
                for (int i = 0; i + 1 < dots.size(); i++) total += Math.hypot(dots.get(i + 1)[0] - dots.get(i)[0], dots.get(i + 1)[1] - dots.get(i)[1]);
                double left = total * Math.min(1, part);
                var cell = WorksTerrain.cell(anchor);
                var face = WorksTerrain.side(side);
                for (int i = 0; i + 1 < dots.size() && left > 1e-6; i++) {
                    double[] a = dots.get(i), b = dots.get(i + 1);
                    double len = Math.hypot(b[0] - a[0], b[1] - a[1]), t = len < 1e-9 ? 1 : Math.min(1, left / len);
                    join(cell, face, a[0], a[1], a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, Writs.DIM, pieces);
                    left -= len;
                }
            }
        }
        PoseStack.Pose last = pose.last();
        VertexConsumer blocks = buffers.getBuffer(BLOCKS);
        double lift = ClientInscriptions.lift(dist), step = ClientInscriptions.step(dist);
        int light = LightTexture.FULL_BRIGHT;
        for (Map.Entry<BlockPos, List<double[]>> e : pieces.entrySet()) {
            BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, e.getKey());
            if (state.isAir()) continue;
            TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
            ClientInscriptions.grooves(blocks, last, Vec3.ZERO, face(e.getKey(), side), e.getValue(), sprite, light, lift, step);
        }
        VertexConsumer fill = buffers.getBuffer(FILL);
        for (Map.Entry<BlockPos, List<double[]>> e : pieces.entrySet()) {
            if (level.getBlockState(e.getKey()).isAir()) continue;
            for (int mark : new int[] {Writs.BLOT, Writs.LIT, Writs.DIM, Writs.CRACKED, Writs.GUTTER, Writs.HOT}) {
                List<double[]> these = new ArrayList<>();
                for (double[] seg : e.getValue()) if ((int) seg[4] == mark) these.add(seg);
                if (these.isEmpty()) continue;
                if (mark == Writs.BLOT) these = WritLook.smear(these);
                else if (mark == Writs.CRACKED) these.addAll(WritLook.cracks(these));
                ClientInscriptions.Face filled = new ClientInscriptions.Face(e.getKey(), side, List.of(), 1, WritLook.fill(mark, colour), false, 0, false, (byte) 0, 0);
                ClientInscriptions.fillGrooves(fill, last, Vec3.ZERO, filled, these, light, lift + 3 * step, step);
            }
        }
        WritFx.drawOne(buffers, pose, level, w, dist, time);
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
}
