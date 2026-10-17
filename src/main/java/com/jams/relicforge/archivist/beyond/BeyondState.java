package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What the dark between remembers (Act 2), kept with the overworld: each anchor's broken knots and whether it's cut,
 * and how many pieces of taken ground have come to rest out here. A cut is also told to {@link ArchivistState} (whose
 * count the rest of the finale reads, and which keeps the Font's shares); the cut anchors are mirrored in a static for
 * the chunk generator and the threads' random ticks, which run off the server thread.
 */
public final class BeyondState extends SavedData {
    private static final String NAME = RelicForge.MODID + "_beyond";

    private final int[] broken = new int[BeyondMap.ANCHORS];
    private int cut;
    private int drifted;
    /** Act 1's taken cores already sent out here (by their id). */
    private final java.util.Set<Integer> cores = new java.util.HashSet<>();

    /** The cut anchors, for threads off the server thread (the generator draws a cut anchor's threads dead). */
    private static volatile int cutNow;

    public static BeyondState of(MinecraftServer server) {
        BeyondState s = server.overworld().getDataStorage().computeIfAbsent(BeyondState::load, BeyondState::new, NAME);
        cutNow = s.cut;
        return s;
    }

    /** Off the server thread: whether an anchor is cut, as last known. */
    public static boolean cutNow(int anchor) {
        return anchor >= 0 && anchor < BeyondMap.ANCHORS && (cutNow & (1 << anchor)) != 0;
    }

    public boolean cut(int anchor) {
        return (cut & (1 << anchor)) != 0;
    }

    public int cutMask() {
        return cut;
    }

    public int cutCount() {
        return Integer.bitCount(cut);
    }

    public int broken(int anchor) {
        return broken[anchor];
    }

    public int[] brokenMasks() {
        return broken.clone();
    }

    public int knotsLeft(int anchor) {
        return cut(anchor) ? 0 : BeyondRules.knotsLeft(broken[anchor]);
    }

    /** Marks a knot broken; true if that was the last of the anchor's (it is cut now). */
    boolean breakKnot(int anchor, int knot) {
        if (cut(anchor)) return false;
        broken[anchor] |= 1 << knot;
        setDirty();
        if (BeyondRules.knotsLeft(broken[anchor]) > 0) return false;
        cut |= 1 << anchor;
        cutNow = cut;
        return true;
    }

    /** A tender mended a knot. */
    void mendKnot(int anchor, int knot) {
        if (cut(anchor)) return;
        broken[anchor] &= ~(1 << knot);
        setDirty();
    }

    /** Test: sets an anchor cut or whole again (its knots with it). */
    void setCut(int anchor, boolean isCut) {
        if (isCut) {
            cut |= 1 << anchor;
            broken[anchor] = (1 << BeyondMap.KNOTS) - 1;
        } else {
            cut &= ~(1 << anchor);
            broken[anchor] = 0;
        }
        cutNow = cut;
        setDirty();
    }

    /** Whether taken core {@code id} has been sent out here yet; marks it sent. */
    boolean firstDrift(int id) {
        if (!cores.add(id)) return false;
        setDirty();
        return true;
    }

    /** The next drift slot's number, counted up. */
    int nextDrift() {
        setDirty();
        return drifted++;
    }

    /** Everything back as it was before anyone came out here (the fight ended, or a test). */
    void reset() {
        java.util.Arrays.fill(broken, 0);
        cut = 0;
        cutNow = 0;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putIntArray("Broken", broken.clone());
        t.putInt("Cut", cut);
        t.putInt("Drifted", drifted);
        t.putIntArray("Cores", cores.stream().mapToInt(Integer::intValue).toArray());
        return t;
    }

    private static BeyondState load(CompoundTag t) {
        BeyondState s = new BeyondState();
        int[] b = t.getIntArray("Broken");
        System.arraycopy(b, 0, s.broken, 0, Math.min(b.length, s.broken.length));
        s.cut = t.getInt("Cut");
        s.drifted = t.getInt("Drifted");
        for (int id : t.getIntArray("Cores")) s.cores.add(id);
        return s;
    }
}
