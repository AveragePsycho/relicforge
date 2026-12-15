package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.MobVoice;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The Bloom's own sounds (outbreak thread G, tools/gen_bloom_sounds.py): growth, ambience, the Bloomed's voices by stage,
 * the answering calls. Every {@code bloom.*} event sounds.json declares is registered (bar {@code bloom.cough}, which
 * ModSounds has had since the infection thread).
 */
public final class BloomSounds {
    private BloomSounds() {}

    static final Map<String, RegistryObject<SoundEvent>> ALL = new LinkedHashMap<>();

    /** Called from ModSounds' static block. */
    public static void register(DeferredRegister<SoundEvent> sounds) {
        for (String name : MobVoice.declared("bloom.")) {
            if (name.equals("bloom.cough")) continue;
            ALL.put(name, sounds.register(name, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(name))));
        }
    }

    /** The event {@code bloom.<name>}; null if sounds.json has no such event. */
    public static SoundEvent get(String name) {
        RegistryObject<SoundEvent> r = ALL.get("bloom." + name);
        return r == null ? null : r.get();
    }

    private static Supplier<SoundEvent> of(String name) {
        return () -> get(name);
    }

    public static final Supplier<SoundEvent> CURTAIN_RUSTLE = of("curtain_rustle");
    public static final Supplier<SoundEvent> SAC_BURST = of("sac_burst");
    public static final Supplier<SoundEvent> PUFFBALL_POP = of("puffball_pop");
    public static final Supplier<SoundEvent> STALK_FLARE = of("stalk_flare");
    public static final Supplier<SoundEvent> STALK_VENT = of("stalk_vent");
}
