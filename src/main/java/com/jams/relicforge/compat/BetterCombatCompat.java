package com.jams.relicforge.compat;

import net.minecraftforge.fml.ModList;

/**
 * Optional Better Combat support. The integration itself is data only: each melee form has a
 * weapon_attributes file (data/relicforge/weapon_attributes/conjured_*.json) giving it a Better
 * Combat moveset, which Better Combat reads if it's installed and nothing reads if it isn't.
 *
 * In code we only step aside where both mods would do the same job: Better Combat's swings
 * already reach further and cut in arcs, so with it installed conjured weapons drop their own
 * reach bonus and the greataxe's cleave, and form effects fire once per swing however many
 * creatures the swing hits.
 */
public final class BetterCombatCompat {
    private BetterCombatCompat() {}

    public static final String MODID = "bettercombat";
    private static Boolean loaded;

    public static boolean loaded() {
        if (loaded == null) loaded = ModList.get() != null && ModList.get().isLoaded(MODID);
        return loaded;
    }
}
