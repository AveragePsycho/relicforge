package com.jams.relicforge.backrooms;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * A lair's boss as {@link BossLairs} sees it (Abyss step 5): a Department Head, or the Abyss's Leviathan, which is built
 * on the same lairs but isn't a Facsimile. Its title, and whether someone is in its room.
 */
public interface LairBoss {
    Component title();

    /** Whether {@code e} is in its room (or its hunting ground), or within {@code margin} blocks of it. */
    boolean inRoom(Entity e, double margin);
}
