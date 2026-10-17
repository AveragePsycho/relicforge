package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the dark between remembers (Act 2), kept with the overworld: each anchor's broken knots and whether it's cut,
 * every player's share of the Font, and how many pieces of taken ground have come to rest out here. The cut anchors are
 * mirrored in a static for the chunk generator and the threads' random ticks, which run off the server thread.
 */
public final class BeyondState extends SavedData {
    private static final String NAME = RelicForge.MODID + "_beyond";

    private final int[] broken = new int[BeyondMap.ANCHORS];
    private int cut;
    private final Map<UUID, Double> share = new HashMap<>();
    private int drifted;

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

    public double share(UUID player) {
        return share.getOrDefault(player, 0.0);
    }

    void setShare(UUID player, double v) {
        double c = Math.max(0, Math.min(1, v));
        if (c == share(player)) return;
        if (c <= 0) share.remove(player);
        else share.put(player, c);
        setDirty();
    }

    /** The next drift slot's number, counted up. */
    int nextDrift() {
        setDirty();
        return drifted++;
    }

    /** Test: everything back as it was before anyone came out here. */
    void reset() {
        java.util.Arrays.fill(broken, 0);
        cut = 0;
        cutNow = 0;
        share.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putIntArray("Broken", broken.clone());
        t.putInt("Cut", cut);
        CompoundTag s = new CompoundTag();
        share.forEach((k, v) -> s.putDouble(k.toString(), v));
        t.put("Share", s);
        t.putInt("Drifted", drifted);
        return t;
    }

    private static BeyondState load(CompoundTag t) {
        BeyondState s = new BeyondState();
        int[] b = t.getIntArray("Broken");
        System.arraycopy(b, 0, s.broken, 0, Math.min(b.length, s.broken.length));
        s.cut = t.getInt("Cut");
        CompoundTag sh = t.getCompound("Share");
        for (String k : sh.getAllKeys()) {
            try {
                s.share.put(UUID.fromString(k), sh.getDouble(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
        s.drifted = t.getInt("Drifted");
        return s;
    }
}
