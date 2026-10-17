package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Act 3's own state, kept on the overworld beside the finale's ({@link com.jams.relicforge.archivist.ArchivistState}):
 * which set piece is on, its clock (which only runs while someone is online), each piece's progress, which of the four
 * blighted arms are freed, and who took part.
 */
public final class ReturnData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_archivist_return";

    public SetPiece piece = SetPiece.REACH;
    public boolean begun;
    public long clock, pieceAt;
    /** The taken arms (0 to 3, as the dark between numbers them) freed in Act 3, a bit each. */
    public int freedMask;
    public final Set<UUID> took = new LinkedHashSet<>();

    // the Reach
    public int arm = -1;
    public int wristX, wristY, wristZ, targetX, targetZ, dragged;
    public int seamsBroken;
    public boolean pinned;
    /** The arm's blocks as last built: its wrist, its rise and its beat (to rebuild it), and every block actually set. */
    public int builtX, builtY, builtZ, builtRise;
    public long builtBeat = Long.MIN_VALUE;
    public final List<Long> armPlaced = new ArrayList<>();

    // the Rim
    public double meter;
    public final int[] pillarX = new int[2], pillarZ = new int[2];
    public int climbersSent;

    // the Falling Sky
    public final int[] limbHits = new int[4];

    // the Wheels
    public int ring;
    public int eyesBroken;
    public int ringY;

    // the Heart
    public boolean recalled;
    public int recallStrength;

    public static ReturnData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ReturnData::load, ReturnData::new, NAME);
    }

    public boolean freed(int arm) {
        return arm >= 0 && arm < 4 && (freedMask & (1 << arm)) != 0;
    }

    public int freedCount() {
        return Integer.bitCount(freedMask & 15);
    }

    /** Back to before the Return: everything forgotten but who took part (the fight's rewards still owe them). */
    public void reset() {
        piece = SetPiece.REACH;
        begun = false;
        clock = pieceAt = 0;
        freedMask = 0;
        took.clear();
        arm = -1;
        dragged = seamsBroken = 0;
        pinned = false;
        builtBeat = Long.MIN_VALUE;
        armPlaced.clear();
        meter = 0;
        climbersSent = 0;
        java.util.Arrays.fill(limbHits, 0);
        ring = eyesBroken = ringY = 0;
        recalled = false;
        recallStrength = 0;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putString("Piece", piece.id());
        t.putBoolean("Begun", begun);
        t.putLong("Clock", clock);
        t.putLong("PieceAt", pieceAt);
        t.putInt("Freed", freedMask);
        ListTag tk = new ListTag();
        for (UUID u : took) tk.add(StringTag.valueOf(u.toString()));
        t.put("Took", tk);
        t.putInt("Arm", arm);
        t.putIntArray("Wrist", new int[] {wristX, wristY, wristZ, targetX, targetZ, dragged, seamsBroken, pinned ? 1 : 0});
        t.putIntArray("Built", new int[] {builtX, builtY, builtZ, builtRise});
        t.putLong("BuiltBeat", builtBeat);
        long[] placed = new long[armPlaced.size()];
        for (int i = 0; i < placed.length; i++) placed[i] = armPlaced.get(i);
        t.put("ArmPlaced", new LongArrayTag(placed));
        t.putDouble("Meter", meter);
        t.putIntArray("PillarX", pillarX);
        t.putIntArray("PillarZ", pillarZ);
        t.putInt("Climbers", climbersSent);
        t.putIntArray("LimbHits", limbHits);
        t.putIntArray("Ring", new int[] {ring, eyesBroken, ringY});
        t.putBoolean("Recalled", recalled);
        t.putInt("Recall", recallStrength);
        return t;
    }

    private static ReturnData load(CompoundTag t) {
        ReturnData d = new ReturnData();
        SetPiece p = SetPiece.byId(t.getString("Piece"));
        d.piece = p == null ? SetPiece.REACH : p;
        d.begun = t.getBoolean("Begun");
        d.clock = t.getLong("Clock");
        d.pieceAt = t.getLong("PieceAt");
        d.freedMask = t.getInt("Freed");
        for (Tag x : t.getList("Took", Tag.TAG_STRING)) {
            try {
                d.took.add(UUID.fromString(x.getAsString()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        d.arm = t.contains("Arm") ? t.getInt("Arm") : -1;
        int[] w = t.getIntArray("Wrist");
        if (w.length == 8) {
            d.wristX = w[0];
            d.wristY = w[1];
            d.wristZ = w[2];
            d.targetX = w[3];
            d.targetZ = w[4];
            d.dragged = w[5];
            d.seamsBroken = w[6];
            d.pinned = w[7] != 0;
        }
        int[] b = t.getIntArray("Built");
        if (b.length == 4) {
            d.builtX = b[0];
            d.builtY = b[1];
            d.builtZ = b[2];
            d.builtRise = b[3];
        }
        d.builtBeat = t.contains("BuiltBeat") ? t.getLong("BuiltBeat") : Long.MIN_VALUE;
        for (long l : t.getLongArray("ArmPlaced")) d.armPlaced.add(l);
        d.meter = t.getDouble("Meter");
        int[] px = t.getIntArray("PillarX"), pz = t.getIntArray("PillarZ");
        for (int i = 0; i < 2 && i < px.length && i < pz.length; i++) {
            d.pillarX[i] = px[i];
            d.pillarZ[i] = pz[i];
        }
        d.climbersSent = t.getInt("Climbers");
        int[] lh = t.getIntArray("LimbHits");
        for (int i = 0; i < 4 && i < lh.length; i++) d.limbHits[i] = lh[i];
        int[] r = t.getIntArray("Ring");
        if (r.length == 3) {
            d.ring = r[0];
            d.eyesBroken = r[1];
            d.ringY = r[2];
        }
        d.recalled = t.getBoolean("Recalled");
        d.recallStrength = t.getInt("Recall");
        return d;
    }
}
