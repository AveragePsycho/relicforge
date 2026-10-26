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
 * <p>A writ in the writ language ({@link #lang}, design automation/writ-language) is a glyph cut in each of its wall's
 * cells instead ({@link #cells}, each on its own slate lattice); its anchor is the keystone, on the keystone's face.
 */
public final class Writ {
    public final BlockPos anchor;
    public final Direction side;
    public final List<Stroke> strokes = new ArrayList<>();
    /** The writ language's: each cell's stroke (core.rune.works.WritGrid keys), as drawn on its slate. */
    public final java.util.Map<Long, Stroke> cells = new java.util.LinkedHashMap<>();
    /** The writ language's cells whose glyph heat has cracked (kept, to be recut along the carver's own stroke). */
    public final java.util.Set<Long> cracked = new java.util.LinkedHashSet<>();
    /** The writ language's great glyphs (deeds drawn across a whole block face): each face's top-left cell, which holds the stroke. */
    public final java.util.Set<Long> great = new java.util.LinkedHashSet<>();
    /** The writ language's cells stamped from a Writ Stencil rather than cut by hand (they cost more ink and never join). */
    public final java.util.Set<Long> stamped = new java.util.LinkedHashSet<>();
    /** Written in the writ language (a ring-and-spoke writ when false). */
    public boolean lang;

    public Writ(BlockPos anchor, Direction side) {
        this.anchor = anchor.immutable();
        this.side = side;
    }

    /** A writ-language writ, anchored on a keystone's face. */
    public static Writ lang(BlockPos keystone, Direction face) {
        Writ w = new Writ(keystone, face);
        w.lang = true;
        return w;
    }

    /** Nothing cut in it. */
    public boolean empty() {
        return lang ? cells.isEmpty() : strokes.isEmpty();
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
        if (lang) {
            t.putBoolean("Lang", true);
            ListTag cs = new ListTag();
            cells.forEach((k, st) -> {
                CompoundTag c = new CompoundTag();
                c.putLong("K", k);
                c.putString("S", st.encode());
                cs.add(c);
            });
            t.put("Cells", cs);
            if (!cracked.isEmpty()) t.putLongArray("Cracked", cracked.stream().mapToLong(Long::longValue).toArray());
            if (!great.isEmpty()) t.putLongArray("Great", great.stream().mapToLong(Long::longValue).toArray());
            if (!stamped.isEmpty()) t.putLongArray("Stamped", stamped.stream().mapToLong(Long::longValue).toArray());
        }
        return t;
    }

    public static Writ load(CompoundTag t) {
        Writ w = new Writ(BlockPos.of(t.getLong("Anchor")), Direction.from3DDataValue(t.getByte("Side")));
        for (Tag s : t.getList("Strokes", Tag.TAG_STRING)) {
            Stroke st = Stroke.decode(s.getAsString(), WritPanel.LINE_CHARS);
            if (st != null) w.strokes.add(st);
        }
        w.lang = t.getBoolean("Lang");
        for (Tag c : t.getList("Cells", Tag.TAG_COMPOUND)) {
            CompoundTag ct = (CompoundTag) c;
            Stroke st = Stroke.decode(ct.getString("S"), WritPanel.LINE_CHARS);
            if (st != null) w.cells.put(ct.getLong("K"), st);
        }
        for (long k : t.getLongArray("Cracked")) if (w.cells.containsKey(k)) w.cracked.add(k);
        for (long k : t.getLongArray("Great")) if (w.cells.containsKey(k)) w.great.add(k);
        for (long k : t.getLongArray("Stamped")) if (w.cells.containsKey(k)) w.stamped.add(k);
        return w;
    }
}
