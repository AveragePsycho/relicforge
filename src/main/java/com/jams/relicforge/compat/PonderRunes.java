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
    void groove(BlockPos pos, Direction dir, double[][] lines, double drawn) {
        Cut c = cut(pos, dir);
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
    }
}
