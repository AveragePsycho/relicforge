package com.jams.relicforge.core.data;

/**
 * The game's registries, as datapack loading sees them (rf246): whether an item, block, creature or enchantment id
 * exists. Pure, so the loader stays testable; the Minecraft side hands over one backed by the real registries.
 */
@FunctionalInterface
public interface KnownIds {
    enum Kind { ITEM, BLOCK, ENTITY, ENCHANTMENT }

    /** Whether {@code id} (a full id, like minecraft:stone) is registered as a {@code kind}. */
    boolean has(Kind kind, String id);

    /** Every id is known: for tests and tools that load data without the game. */
    KnownIds ANY = (kind, id) -> true;
}
