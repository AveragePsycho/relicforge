package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WritGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Carvings riding Create contraptions (Create integration, design C4 A, step B). Carvings are kept by world position, so
 * a carved block that moves takes its faces with it: lifted out of {@link InscriptionData} when the contraption takes
 * the block, carried in the contraption's save, and set down again, turned, where it lands. While carried they are in no
 * level's data, so the machine is asleep: dark glyphs, nothing worked. The machine re-forms where it lands.
 *
 * <p>What can't ride: anything tied to a fixed place. A grand work's keystone, an Anchor (its chunk tickets), a keystone
 * with a writ or folios (the writ's anchor and lines are world positions), and any block a writ's line runs over.
 */
public final class CarvingMoves {
    private CarvingMoves() {}

    /** Whether the block at {@code pos} must stay where it is. */
    public static boolean pinned(ServerLevel level, BlockPos pos) {
        InscriptionData data = InscriptionData.get(level);
        if (data.isEmpty()) return false;
        for (Direction d : Direction.values()) {
            Inscription ins = data.get(pos, d);
            if (ins == null) continue;
            if (ins.writ != null || !ins.folios.isEmpty()) return true;
            if (ins.worksRole() == Works.Role.MODULE) {
                ModuleKind kind = Works.module(ins.compiled().program());
                if (kind == null || kind.grand() || kind == ModuleKind.ANCHOR) return true;
            }
        }
        for (InscriptionData.Face f : WorksRuntime.nearby(data, pos)) {
            Inscription ins = f.inscription();
            if (ins.writ != null && runsOver(ins.writ, pos)) return true;
            for (Writ w : ins.folios) if (runsOver(w, pos)) return true;
        }
        return false;
    }

    private static boolean runsOver(Writ w, BlockPos pos) {
        if (w.lang) return w.cells.keySet().stream().anyMatch(k -> w.pos(WritGrid.spot(k)).equals(pos));
        return w.strokes.stream().anyMatch(s -> w.touches(pos, s));
    }

    /** Lifts every face carved on {@code pos} (nothing spills, nothing drops), or null when it has none. */
    public static ListTag lift(ServerLevel level, BlockPos pos) {
        InscriptionData data = InscriptionData.get(level);
        if (!data.carved(pos)) return null;
        List<InscriptionData.Face> faces = data.removeAll(pos);
        ListTag out = new ListTag();
        for (InscriptionData.Face f : faces) {
            CompoundTag t = f.inscription().save();
            t.putString("RfFace", f.face().getName());
            MovingWorks.mark(t, f.inscription(), pos);
            out.add(t);
            InscriptionService.sync(level, pos, f.face());
        }
        data.setDirty();
        return out;
    }

    /**
     * Sets carried faces down on {@code pos}, each face turned by {@code turn}. If the block didn't land (the
     * contraption dropped it), the carving is lost as if broken: its focus drops.
     */
    public static void land(ServerLevel level, BlockPos pos, ListTag faces, UnaryOperator<Direction> turn) {
        InscriptionData data = InscriptionData.get(level);
        boolean landed = !level.getBlockState(pos).isAir();
        for (Tag tag : faces) {
            if (!(tag instanceof CompoundTag t)) continue;
            Direction was = Direction.byName(t.getString("RfFace"));
            if (was == null) continue;
            Inscription ins = Inscription.load(t);
            if (!landed) {
                if (!ins.focus.isEmpty() && !ins.wild()) Block.popResource(level, pos, ins.focus);
                continue;
            }
            Direction now = turn.apply(was);
            data.put(pos, now, ins);
            InscriptionService.sync(level, pos, now);
        }
        data.setDirty();
    }
}
