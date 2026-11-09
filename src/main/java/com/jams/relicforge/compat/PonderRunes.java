package com.jams.relicforge.compat;

import com.jams.relicforge.client.rune.ClientInscriptions;
import com.jams.relicforge.core.rune.Stroke;
import net.createmod.ponder.api.element.PonderSceneElement;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * rf790 (Runic Awling in Ponder): the runes cut into a Ponder scene's blocks. Runes aren't blocks, so the scene keeps
 * them here and draws them over its schematic with the world's own groove drawing ({@link ClientInscriptions#drawCut}):
 * each face's strokes as far as they've been carved, its grooves filled with Mana as far as it's been poured.
 * {@link PonderScenes#play} adds one to each scene at its start and moves it along with instructions.
 */
final class PonderRunes extends PonderElementBase implements PonderSceneElement {
    /** One carved face: its strokes, how far each is cut (0-1), and its grooves' fill. */
    private static final class Cut {
        final BlockPos pos;
        final Direction dir;
        final BlockState state;
        final List<Stroke> strokes = new ArrayList<>();
        final List<Double> drawn = new ArrayList<>();
        /** rf792: a groove's lines (u0, v0, u1, v1), and how far they're cut. */
        final List<double[]> lines = new ArrayList<>();
        double linesDrawn;
        /** rf795: what the grooves are (a rune id like channel, a glyph id like num_1), or null. */
        String word;
        float fill;
        int colour;

        Cut(BlockPos pos, Direction dir, BlockState state) {
            this.pos = pos;
            this.dir = dir;
            this.state = state;
        }
    }

    /** rf791: a writ across a wall, round its keystone: its cells as the world gets them, and the one being cut. */
    private static final class Writ {
        final BlockPos anchor;
        final Direction side;
        String cells = "", path = "";
        int colour, cutting = -1;
        double part;

        Writ(BlockPos anchor, Direction side) {
            this.anchor = anchor;
            this.side = side;
        }
    }

    private final Map<Long, Cut> cuts = new LinkedHashMap<>();
    private final Map<Long, Writ> writs = new LinkedHashMap<>();
    private int age;
    private final Map<BlockPos, BlockState> blocks;

    PonderRunes(Map<BlockPos, BlockState> blocks) {
        this.blocks = blocks;
    }

    private Cut cut(BlockPos pos, Direction dir) {
        return cuts.computeIfAbsent(pos.asLong() * 6 + dir.ordinal(),
                k -> new Cut(pos, dir, blocks.getOrDefault(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())));
    }

    /** {@code stroke} cut into the face as far as {@code drawn}; a stroke not yet there starts. */
    void carve(BlockPos pos, Direction dir, Stroke stroke, double drawn) {
        Cut c = cut(pos, dir);
        int i = c.strokes.indexOf(stroke);
        if (i < 0) {
            c.strokes.add(stroke);
            c.drawn.add(drawn);
        } else c.drawn.set(i, drawn);
    }

    /** rf792: a groove's {@code lines} cut into the face as far as {@code drawn} (0-1), beside any rune on it. */
    void groove(BlockPos pos, Direction dir, double[][] lines, double drawn, String word) {
        Cut c = cut(pos, dir);
        if (word != null) c.word = word;
        if (c.lines.isEmpty()) for (double[] l : lines) c.lines.add(l);
        c.linesDrawn = drawn;
    }

    /** The face's grooves {@code fill} full of {@code colour} (ARGB). */
    void pour(BlockPos pos, Direction dir, float fill, int colour) {
        Cut c = cut(pos, dir);
        c.fill = fill;
        c.colour = colour;
    }

    /**
     * rf791: the writ round the keystone at {@code anchor}, face {@code side}, reads {@code cells} and {@code path} (as
     * rune.WritService.encodedLang sends them), the cell at {@code cutting} (-1 none) cut as far as {@code part}. The
     * keystone's own rune goes under the writ's seal, as in the world.
     */
    void writ(BlockPos anchor, Direction side, String cells, String path, int colour, int cutting, double part) {
        Writ w = writs.computeIfAbsent(anchor.asLong() * 6 + side.ordinal(), k -> new Writ(anchor, side));
        w.cells = cells;
        w.path = path;
        w.colour = colour;
        w.cutting = cutting;
        w.part = part;
    }

    /** rf795: what Ponder's identify mode points at on a carved face: its runes (the nearest at {@code near}) and grooves. */
    record FaceLook(List<Stroke> strokes, int near, String word) {}

    /** rf795: ... or on a writ: its cells, the one under the cursor ({@code cell}, -1 none), the wall spot (u, v) it hit. */
    record WritLook(String cells, int cell, double u, double v) {}

    /** The carved face or writ cell lit while identify mode points at it: a face key, and a cell (-1 the whole face). */
    private long hoverKey = Long.MIN_VALUE;
    private int hoverCell = -1;

    /**
     * rf795: what the ray {@code from}-{@code to} (scene space) points at on {@code hovered}, the block Ponder's identify mode
     * picked: a {@link WritLook}, a {@link FaceLook}, or null. Lights what it found until the next call.
     */
    Object look(double[] from, double[] to, BlockPos hovered) {
        hoverKey = Long.MIN_VALUE;
        hoverCell = -1;
        if (hovered == null) return null;
        Object best = null;
        double bestT = Double.MAX_VALUE;
        for (Map.Entry<Long, Writ> e : writs.entrySet()) {
            Writ w = e.getValue();
            double[] hit = com.jams.relicforge.core.guide.demo.Inspect.onFace(from, to, new int[] {w.anchor.getX(), w.anchor.getY(), w.anchor.getZ()},
                    w.side.getSerializedName());
            if (hit == null || hit[2] >= bestT || !on(hit, hovered)) continue;
            var cells = com.jams.relicforge.core.rune.works.WritScene.cells(w.cells);
            // Only a hit on the writ's own wall: a cell there, or a block face holding one.
            int at = com.jams.relicforge.core.guide.demo.Inspect.cellAt(cells, hit[0], hit[1]);
            boolean onWall = at >= 0;
            for (var c : cells) {
                double[] k = c.corner();
                if (Math.floor(k[0]) == Math.floor(hit[0]) && Math.floor(k[1]) == Math.floor(hit[1])) onWall = true;
            }
            if (!onWall) continue;
            bestT = hit[2];
            best = new WritLook(w.cells, at, hit[0], hit[1]);
            hoverKey = e.getKey();
            hoverCell = at;
        }
        for (Map.Entry<Long, Cut> e : cuts.entrySet()) {
            Cut c = e.getValue();
            if (writs.containsKey(e.getKey()) || (c.strokes.isEmpty() && c.word == null)) continue;
            double[] hit = com.jams.relicforge.core.guide.demo.Inspect.onFace(from, to, new int[] {c.pos.getX(), c.pos.getY(), c.pos.getZ()},
                    c.dir.getSerializedName());
            if (hit == null || hit[2] >= bestT || !on(hit, hovered) || hit[0] < 0 || hit[0] > 1 || hit[1] < 0 || hit[1] > 1) continue;
            bestT = hit[2];
            best = new FaceLook(List.copyOf(c.strokes), com.jams.relicforge.core.guide.demo.Inspect.strokeAt(c.strokes, hit[0], hit[1]), c.word);
            hoverKey = e.getKey();
            hoverCell = -1;
        }
        return best;
    }

    /** Stops lighting anything. */
    void unlook() {
        hoverKey = Long.MIN_VALUE;
        hoverCell = -1;
    }

    private static boolean on(double[] hit, BlockPos hovered) {
        return (int) hit[3] == hovered.getX() && (int) hit[4] == hovered.getY() && (int) hit[5] == hovered.getZ();
    }

    @Override
    public void tick(net.createmod.ponder.foundation.PonderScene scene) {
        age++;
    }

    @Override
    public void renderFirst(PonderLevel world, MultiBufferSource buffer, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLayer(PonderLevel world, MultiBufferSource buffer, RenderType type, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLast(PonderLevel world, MultiBufferSource buffer, GuiGraphics graphics, float pt) {
        var pose = graphics.pose().last();
        for (Cut c : cuts.values()) {
            if (writs.containsKey(c.pos.asLong() * 6 + c.dir.ordinal())) continue;
            // The block as the scene has it (the base plate's stone too), for the groove walls' texture.
            BlockState there = world.getBlockState(c.pos);
            BlockState state = there.isAir() ? c.state : there;
            // A face is drawn stroke by stroke: the finished ones whole, the one being cut as far as the awl has gone.
            for (int i = 0; i < c.strokes.size(); i++) {
                List<Stroke> one = List.of(c.strokes.get(i));
                ClientInscriptions.drawCut(buffer, pose, c.pos, c.dir, one, c.drawn.get(i), c.fill, c.colour, state, LightTexture.FULL_BRIGHT, 6);
            }
            if (!c.lines.isEmpty())
                ClientInscriptions.drawLines(buffer, pose, c.pos, c.dir, c.lines, c.linesDrawn, c.fill, c.colour, state, LightTexture.FULL_BRIGHT, 6);
        }
        for (Writ w : writs.values())
            com.jams.relicforge.client.rune.ClientWrits.drawWrit(buffer, graphics.pose(), world, w.anchor, w.side, w.colour, w.cells, w.path, w.cutting, w.part,
                    (age + pt) / 20.0, 6);
        drawHover(buffer, graphics.pose().last());
    }

    /** rf795: a thin bright square round what identify mode points at: the writ cell, or the carved face. */
    private void drawHover(MultiBufferSource buffer, com.mojang.blaze3d.vertex.PoseStack.Pose pose) {
        if (hoverKey == Long.MIN_VALUE) return;
        BlockPos pos;
        Direction dir;
        double u0 = 0, v0 = 0, span = 1;
        Writ w = writs.get(hoverKey);
        if (w != null) {
            if (hoverCell < 0) return;
            var cells = com.jams.relicforge.core.rune.works.WritScene.cells(w.cells);
            if (hoverCell >= cells.size()) return;
            double[] k = cells.get(hoverCell).corner();
            u0 = k[0];
            v0 = k[1];
            span = cells.get(hoverCell).span();
            pos = w.anchor;
            dir = w.side;
        } else {
            Cut c = cuts.get(hoverKey);
            if (c == null) return;
            pos = c.pos;
            dir = c.dir;
        }
        String face = dir.getSerializedName();
        double lift = 0.012;
        double[][] corners = {{u0, v0}, {u0 + span, v0}, {u0 + span, v0 + span}, {u0, v0 + span}};
        var lines = buffer.getBuffer(RenderType.lines());
        for (int i = 0; i < 4; i++) {
            double[] a = com.jams.relicforge.core.rune.Slate.point(face, corners[i][0], corners[i][1]);
            double[] b = com.jams.relicforge.core.rune.Slate.point(face, corners[(i + 1) % 4][0], corners[(i + 1) % 4][1]);
            float ax = (float) (pos.getX() + a[0] + dir.getStepX() * lift), ay = (float) (pos.getY() + a[1] + dir.getStepY() * lift),
                    az = (float) (pos.getZ() + a[2] + dir.getStepZ() * lift);
            float bx = (float) (pos.getX() + b[0] + dir.getStepX() * lift), by = (float) (pos.getY() + b[1] + dir.getStepY() * lift),
                    bz = (float) (pos.getZ() + b[2] + dir.getStepZ() * lift);
            float nx = bx - ax, ny = by - ay, nz = bz - az, len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) continue;
            lines.vertex(pose.pose(), ax, ay, az).color(1f, 0.85f, 0.45f, 1f).normal(pose.normal(), nx / len, ny / len, nz / len).endVertex();
            lines.vertex(pose.pose(), bx, by, bz).color(1f, 0.85f, 0.45f, 1f).normal(pose.normal(), nx / len, ny / len, nz / len).endVertex();
        }
    }
}
