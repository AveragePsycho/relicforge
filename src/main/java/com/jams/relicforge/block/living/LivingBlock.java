package com.jams.relicforge.block.living;

/**
 * Plan 01 (living blocks): a block that gives itself a {@link LivingBlockEntity} so its moving parts can be drawn
 * (station parts, the Anvil Bed, the Mortar, the Alembic). The block entity type is valid for every block marked so,
 * and {@link LivingHeal} gives old placed ones theirs. Station cores keep their own block entity and are not marked.
 */
public interface LivingBlock {
}
