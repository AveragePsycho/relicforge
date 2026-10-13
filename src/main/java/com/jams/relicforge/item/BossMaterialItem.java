package com.jams.relicforge.item;

/**
 * A Department Head's material (rf292, Backrooms bosses step 5): a piece of its room it was wearing (a ceiling tile, a
 * headlight lens, a room key...). A Fixtures artifact material (core {@code DefaultArtifactPool.fixtures}), and what
 * its level's Requisition is made with. The tooltip says where it came from and what it's for.
 */
public class BossMaterialItem extends MaterialItem {
    public BossMaterialItem(Properties properties) {
        super(properties, "item.relicforge.boss_material.use");
    }
}
