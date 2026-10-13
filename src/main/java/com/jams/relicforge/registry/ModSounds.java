package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mod's own sound events. rf252: each form written as data has its own sound (core.conjure.FormSpec "sound"),
 * synthesised by tools/gen_form_sounds.py. (The Backrooms' sounds play from their biomes and need no event here.)
 */
public final class ModSounds {
    private ModSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RelicForge.MODID);

    /** The forms' sounds, by form id: {@code relicforge:form.<id>}. */
    public static final List<String> FORMS = List.of("nodachi", "war_fan", "hatchet", "caltrops", "earthsplitter", "kusarigama", "sai",
            "cestus", "throwing_knives", "shuriken", "bear_trap", "minefield");

    public static final Map<String, RegistryObject<SoundEvent>> FORM = new LinkedHashMap<>();

    static {
        for (String f : FORMS) {
            FORM.put(f, SOUNDS.register("form." + f, () -> SoundEvent.createVariableRangeEvent(RelicForge.id("form." + f))));
        }
    }

    /**
     * Polish package 11: the Department Heads' cues (core.backrooms.boss.BossCues): each subtitled cue's own event and the
     * quiet wrappers its other layers play through, by event name ({@code boss.<cue>}, {@code boss.layer.<sound>}).
     */
    public static final Map<String, RegistryObject<SoundEvent>> BOSS = new LinkedHashMap<>();

    static {
        for (String e : com.jams.relicforge.core.backrooms.boss.BossCues.events()) {
            BOSS.put(e, SOUNDS.register(e, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(e))));
        }
    }
}
