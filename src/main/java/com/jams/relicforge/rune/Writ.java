package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPanel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * A module's writ (design automation/inscriptions/writs-design.md): the lines cut across its wall, on one lattice
 * centred on the anchor block's face (the face its first line was cut from). Kept on the module's keystone inscription.
 */
public final class Writ {
    public final BlockPos anchor;
    public final Direction side;
    public final List<Stroke> strokes = new ArrayList<>();

    public Writ(BlockPos anchor, Direction side) {
        this.anchor = anchor.immutable();
        this.side = side;
    }

    public Cell cell() {
        return WorksTerrain.cell(anchor);
    }

    /** The block spot {@code s} of its wall is. */
    public BlockPos pos(WritLattice.Spot s) {
        return WorksTerrain.pos(WritLattice.cell(cell(), WorksTerrain.side(side), s));
    }

    /** The spot {@code pos} is on its wall, or null when it's out of the wall's plane. */
    public WritLattice.Spot spot(BlockPos pos) {
        return WritLattice.spot(cell(), WorksTerrain.side(side), WorksTerrain.cell(pos));
    }

    /** Whether any line runs over block {@code pos}. */
    public boolean touches(BlockPos pos, Stroke s) {
        WritLattice.Spot at = spot(pos);
        if (at == null) return false;
        for (int i = 0; i < s.points().size(); i++) {
            double[] p = WritLattice.uv(s.points().get(i));
            if (WritLattice.spot(p[0], p[1]).equals(at)) return true;
            if (i > 0) {
                double[] q = WritLattice.uv(s.points().get(i - 1));
                if (WritLattice.spot((p[0] + q[0]) / 2, (p[1] + q[1]) / 2).equals(at)) return true;
            }
        }
        return false;
    }

    /** The lines as the client needs them: each encoded, "|" between. */
    public String encoded() {
        return String.join("|", strokes.stream().map(Stroke::encode).toList());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("Anchor", anchor.asLong());
        t.putByte("Side", (byte) side.get3DDataValue());
        ListTag list = new ListTag();
        for (Stroke s : strokes) list.add(StringTag.valueOf(s.encode()));
        t.put("Strokes", list);
        return t;
    }

    public static Writ load(CompoundTag t) {
        Writ w = new Writ(BlockPos.of(t.getLong("Anchor")), Direction.from3DDataValue(t.getByte("Side")));
        for (Tag s : t.getList("Strokes", Tag.TAG_STRING)) {
            Stroke st = Stroke.decode(s.getAsString(), WritPanel.LINE_CHARS);
            if (st != null) w.strokes.add(st);
        }
        return w;
    }
}
