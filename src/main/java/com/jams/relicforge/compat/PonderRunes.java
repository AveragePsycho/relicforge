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
 * rf789 (Runic Awling in Ponder): the runes cut into a Ponder scene's blocks. Runes aren't blocks, so the scene keeps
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
        float fill;
        int colour;

        Cut(BlockPos pos, Direction dir, BlockState state) {
            this.pos = pos;
            this.dir = dir;
            this.state = state;
        }
    }

    private final Map<Long, Cut> cuts = new LinkedHashMap<>();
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

    /** The face's grooves {@code fill} full of {@code colour} (ARGB). */
    void pour(BlockPos pos, Direction dir, float fill, int colour) {
        Cut c = cut(pos, dir);
        c.fill = fill;
        c.colour = colour;
    }

    @Override
    public void renderFirst(PonderLevel world, MultiBufferSource buffer, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLayer(PonderLevel world, MultiBufferSource buffer, RenderType type, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLast(PonderLevel world, MultiBufferSource buffer, GuiGraphics graphics, float pt) {
        var pose = graphics.pose().last();
        for (Cut c : cuts.values()) {
            // A face is drawn stroke by stroke: the finished ones whole, the one being cut as far as the awl has gone.
            for (int i = 0; i < c.strokes.size(); i++) {
                List<Stroke> one = List.of(c.strokes.get(i));
                ClientInscriptions.drawCut(buffer, pose, c.pos, c.dir, one, c.drawn.get(i), c.fill, c.colour, c.state, LightTexture.FULL_BRIGHT, 6);
            }
        }
    }
}
