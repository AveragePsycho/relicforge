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

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Act 3's own state, kept on the overworld beside the finale's ({@link com.jams.relicforge.archivist.ArchivistState}):
 * which set piece is on, its clock (which only runs while someone is online), each piece's progress, which of the four
 * blighted arms are freed, and who took part.
 */
public final class ReturnData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_archivist_return";

    public SetPiece piece = SetPiece.FINGERS;
    public boolean begun;
    public long clock, pieceAt;
    /** The taken arms (0 to 3, as the dark between numbers them) freed in Act 3, a bit each. */
    public int freedMask;
    public final Set<UUID> took = new LinkedHashSet<>();

    // the Fingers
    /** The arm the finger on comes from (-1 between fingers), and what it's doing ({@link Fingers#LANDING} ...). */
    public int arm = -1, fState = -1;
    public long fStateAt;
    /** Its tip, the ground there, the way it drags (radians), where it's dragging to and how far it's come. */
    public double tipX, tipZ, yaw;
    public int groundY, targetX, targetZ, dragged;
    /** Its sway at the tip now (blocks), the seams broken (a bit each), fingers severed and needed. */
    public double buck;
    public int seamsBroken, severed, needed, eyesStruck;
    /** The pose its blocks were last fully built to {kx, ky, kz, yaw, buck} (empty: none), and every block it set. */
    public double[] built = new double[0];
    public final java.util.Set<Long> placed = new java.util.HashSet<>();
    /** Who has hold of it (an Ascended player), the last beat they pressed on, beats they missed. */
    public UUID gripper;
    public long gripBeat = Long.MIN_VALUE;
    public int misses;
    /** Until when it hangs still from a parry, when its next flick and swat are due, and who the swat is at. */
    public long staggerUntil, swatAt = Long.MIN_VALUE, nextSwat, nextFlick;
    public UUID swatTarget;
    /** The stare: when it began (warning first), the line it sweeps from {x0, z0} to {x1, z1}, when the next is due. */
    public long stareAt = Long.MIN_VALUE, nextStare;
    public double stareX0, stareZ0, stareX1, stareZ1;
    /** The lean-in: until when, which of its eyes in reach are broken (a bit each), and whom its eye snapped to. */
    public long leanUntil = Long.MIN_VALUE;
    public int leanEyes;
    public double lookX, lookY, lookZ;
    public long lookUntil = Long.MIN_VALUE, flinchAt = Long.MIN_VALUE;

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
        piece = SetPiece.FINGERS;
        begun = false;
        clock = pieceAt = 0;
        freedMask = 0;
        took.clear();
        arm = fState = -1;
        dragged = seamsBroken = severed = needed = eyesStruck = 0;
        buck = 0;
        built = new double[0];
        placed.clear();
        gripper = null;
        gripBeat = Long.MIN_VALUE;
        misses = 0;
        staggerUntil = nextSwat = nextFlick = nextStare = 0;
        swatAt = stareAt = leanUntil = lookUntil = flinchAt = Long.MIN_VALUE;
        swatTarget = null;
        leanEyes = 0;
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
        t.putInt("FState", fState);
        t.putLong("FStateAt", fStateAt);
        t.putIntArray("Finger", new int[] {groundY, targetX, targetZ, dragged, seamsBroken, severed, needed, leanEyes, misses, eyesStruck});
        ListTag at = new ListTag();
        for (double v : new double[] {tipX, tipZ, yaw, buck, stareX0, stareZ0, stareX1, stareZ1, lookX, lookY, lookZ})
            at.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        t.put("FingerAt", at);
        ListTag b = new ListTag();
        for (double v : built) b.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        t.put("Built", b);
        t.putLongArray("Clocks", new long[] {staggerUntil, swatAt, nextSwat, nextFlick, stareAt, nextStare, leanUntil, lookUntil, gripBeat});
        long[] pl = new long[placed.size()];
        int n = 0;
        for (long l : placed) pl[n++] = l;
        t.put("Placed", new LongArrayTag(pl));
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
        d.piece = p == null ? SetPiece.FINGERS : p;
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
        d.arm = t.contains("FState") ? t.getInt("Arm") : -1;
        d.fState = t.contains("FState") ? t.getInt("FState") : -1;
        d.fStateAt = t.getLong("FStateAt");
        int[] f = t.getIntArray("Finger");
        if (f.length == 10) {
            d.groundY = f[0];
            d.targetX = f[1];
            d.targetZ = f[2];
            d.dragged = f[3];
            d.seamsBroken = f[4];
            d.severed = f[5];
            d.needed = f[6];
            d.leanEyes = f[7];
            d.misses = f[8];
            d.eyesStruck = f[9];
        }
        ListTag at = t.getList("FingerAt", Tag.TAG_DOUBLE);
        if (at.size() == 11) {
            d.tipX = at.getDouble(0);
            d.tipZ = at.getDouble(1);
            d.yaw = at.getDouble(2);
            d.buck = at.getDouble(3);
            d.stareX0 = at.getDouble(4);
            d.stareZ0 = at.getDouble(5);
            d.stareX1 = at.getDouble(6);
            d.stareZ1 = at.getDouble(7);
            d.lookX = at.getDouble(8);
            d.lookY = at.getDouble(9);
            d.lookZ = at.getDouble(10);
        }
        ListTag b = t.getList("Built", Tag.TAG_DOUBLE);
        d.built = new double[b.size()];
        for (int i = 0; i < b.size(); i++) d.built[i] = b.getDouble(i);
        long[] c = t.getLongArray("Clocks");
        if (c.length == 9) {
            d.staggerUntil = c[0];
            d.swatAt = c[1];
            d.nextSwat = c[2];
            d.nextFlick = c[3];
            d.stareAt = c[4];
            d.nextStare = c[5];
            d.leanUntil = c[6];
            d.lookUntil = c[7];
            d.gripBeat = c[8];
        }
        for (long l : t.getLongArray("Placed")) d.placed.add(l);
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
