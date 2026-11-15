package com.jams.relicforge.registry;

import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.common.util.ForgeSoundType;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

/**
 * Plan 07 (block feel): the mod's own block sound sets, so its blocks sound like the mod (tools/gen_block_sounds.py writes
 * the sounds; ModSounds.BLOCK registers them). Timber benches keep vanilla WOOD and plain iron vanilla METAL.
 */
public final class ModSoundTypes {
    private ModSoundTypes() {}

    /** Dense fired brick: the kiln family, chimney, casting basin and table. */
    public static final ForgeSoundType SEARED = set("seared");
    /** Small brass fittings: faucet, valves, draw plate, ratchet, loupe stand. */
    public static final ForgeSoundType BRASSWARE = set("brassware");
    /** Backrooms and Hotel carpet. */
    public static final ForgeSoundType OFFICE_CARPET = set("office_carpet");
    /** Ceiling tiles, wallpaper panels, partition boards. */
    public static final ForgeSoundType CEILING_TILE = set("ceiling_tile");
    /** Blight chitin, comb, Works casings. */
    public static final ForgeSoundType CHITIN = set("chitin");
    /** Lab glass: alembic, flasks, drip cooler, loupes. */
    public static final ForgeSoundType GLASSWARE = set("glassware");

    private static ForgeSoundType set(String name) {
        return new ForgeSoundType(1.0f, 1.0f, event(name, "break"), event(name, "step"), event(name, "place"),
                event(name, "hit"), event(name, "fall"));
    }

    private static Supplier<SoundEvent> event(String set, String kind) {
        String key = set + "." + kind;
        return () -> {
            RegistryObject<SoundEvent> r = ModSounds.BLOCK.get(key);
            if (r == null) throw new IllegalStateException("tools/gen_block_sounds.py has not declared block." + key);
            return r.get();
        };
    }
}
