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
 * rf312: the forms' events, and the mob voices' subtitle-less layer wrappers and subtitle carriers
 * (entity.MobVoice), are registered from sounds.json itself, so a new one is a sounds.json entry and nothing else.
 */
public final class ModSounds {
    private ModSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RelicForge.MODID);

    /** The forms' sounds, by form id: {@code relicforge:form.<id>}, every one sounds.json declares. */
    public static final List<String> FORMS = com.jams.relicforge.entity.MobVoice.declared("form.").stream()
            .map(n -> n.substring("form.".length())).toList();

    public static final Map<String, RegistryObject<SoundEvent>> FORM = new LinkedHashMap<>();

    static {
        for (String f : FORMS) {
            FORM.put(f, SOUNDS.register("form." + f, () -> SoundEvent.createVariableRangeEvent(RelicForge.id("form." + f))));
        }
        com.jams.relicforge.entity.MobVoice.register(SOUNDS);
        com.jams.relicforge.bloom.dress.BloomSounds.register(SOUNDS); // outbreak thread G
        // Polish P6: every element's own cast and impact (client.vfx.ElementLook, tools/gen_element_sounds.py), every
        // Backrooms level's own doors (backrooms.LevelDoors) and the Archivist's own cues (archivist.ArchivistSounds).
        for (String e : java.util.stream.Stream.of("element.", "door.", "archivist.", "blight.", "shape.", "behemoth.", "cornerstone.")
                .flatMap(prefix -> com.jams.relicforge.entity.MobVoice.declared(prefix).stream()).toList()) {
            SOUNDS.register(e, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(e)));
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

    /** Bloom infection (2026-12-15): a player's cough at Taking and Rooting, heard by others and by the Bloomed. */
    public static final RegistryObject<SoundEvent> BLOOM_COUGH = SOUNDS.register("bloom.cough",
            () -> SoundEvent.createVariableRangeEvent(RelicForge.id("bloom.cough")));

    /** Polish 14: the sting when a player comes back out of one of our dimensions (tools/gen_dimension_music.py). */
    public static final RegistryObject<SoundEvent> TRAVEL_HOME = SOUNDS.register("travel.home",
            () -> SoundEvent.createVariableRangeEvent(RelicForge.id("travel.home")));

    /**
     * rf442, the juice pass (client.juice, tools/gen_juice_sounds.py): the caster's hit and kill confirms, a refused press,
     * a relic off cooldown, an overcharge filling, drops landing and picked up by rank, banners, sets, wear and breaks.
     */
    public static final List<String> JUICE_NAMES = List.of("hit", "hit_heavy", "crit", "kill", "refuse", "ready", "charge_tick",
            "charge_full", "draw_ready", "drop_rare", "drop_fabled", "drop_mythic", "pickup_uncommon", "pickup_rare",
            "pickup_fabled", "pickup_mythic", "banner", "set_on", "set_off", "warn", "shatter", "satchel_rustle", "seal_break", "card_deal",
            "writ_tick", "writ_take", "writ_deed", "writ_give", "writ_cycle", "writ_gate", "writ_ring", "writ_crack", "writ_cut", "writ_lift", "writ_scratch");

    /** {@code relicforge:juice.<name>}, by name. */
    public static final Map<String, RegistryObject<SoundEvent>> JUICE = new LinkedHashMap<>();

    static {
        for (String n : JUICE_NAMES) JUICE.put(n, SOUNDS.register("juice." + n, () -> SoundEvent.createVariableRangeEvent(RelicForge.id("juice." + n))));
    }

    /**
     * The workshop's own sounds (tools/gen_forge_sounds.py): {@code relicforge:forge.<name>}, every one sounds.json
     * declares under "forge.". The station games, the kiln and the pours play them in place of vanilla sounds.
     */
    public static final Map<String, RegistryObject<SoundEvent>> FORGE = new LinkedHashMap<>();

    static {
        for (String n : com.jams.relicforge.entity.MobVoice.declared("forge.")) {
            FORGE.put(n.substring("forge.".length()), SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(n))));
        }
    }

    /**
     * Plan 07 (block feel): the six own block sound sets (tools/gen_block_sounds.py), {@code relicforge:block.<set>.<kind>},
     * every one sounds.json declares under "block."; registry.ModSoundTypes builds SoundTypes from them.
     */
    public static final Map<String, RegistryObject<SoundEvent>> BLOCK = new LinkedHashMap<>();

    static {
        for (String n : com.jams.relicforge.entity.MobVoice.declared("block.")) {
            BLOCK.put(n.substring("block.".length()), SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(n))));
        }
    }

    /** A workshop sound by name ({@code forge.<name>} in sounds.json). */
    /** The guns' own sounds (tools/gen_gun_sounds.py): {@code relicforge:gun.<name>}, every one sounds.json declares. */
    public static final Map<String, RegistryObject<SoundEvent>> GUN = new LinkedHashMap<>();

    static {
        for (String n : com.jams.relicforge.entity.MobVoice.declared("gun.")) {
            GUN.put(n.substring("gun.".length()), SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(n))));
        }
    }

    /** A gun sound by name (shot_rifle, mag_in, ...). */
    public static SoundEvent gun(String name) {
        RegistryObject<SoundEvent> r = GUN.get(name);
        return r != null && r.isPresent() ? r.get() : SoundEvent.createVariableRangeEvent(RelicForge.id("gun." + name));
    }

    public static SoundEvent forge(String name) {
        RegistryObject<SoundEvent> r = FORGE.get(name);
        return r != null && r.isPresent() ? r.get() : SoundEvent.createVariableRangeEvent(RelicForge.id("forge." + name));
    }

    /** A juice sound by name (one of {@link #JUICE_NAMES}). */
    public static SoundEvent juice(String name) {
        return JUICE.get(name).get();
    }

    /**
     * P7b: the Backrooms floor deliveries' own sounds (client.vfx.DeliveryLooks), {@code relicforge:look.<name>}: subtitled
     * wrappers round vanilla sounds, every one sounds.json declares under "look.".
     */
    public static final Map<String, RegistryObject<SoundEvent>> LOOK = new LinkedHashMap<>();

    static {
        for (String n : com.jams.relicforge.entity.MobVoice.declared("look.")) {
            LOOK.put(n.substring("look.".length()), SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(n))));
        }
    }

    /** A delivery look's sound by name ({@code look.<name>} in sounds.json). */
    public static SoundEvent look(String name) {
        RegistryObject<SoundEvent> r = LOOK.get(name);
        return r != null && r.isPresent() ? r.get() : SoundEvent.createVariableRangeEvent(RelicForge.id("look." + name));
    }

    // --- polish package 10: the Department Heads' own voices, a Head's defeat, a Mutant heard from far off --------------

    /** Each Department Head's role (core.backrooms.boss.BossSheet.role) and the kinds of its voice; each kind has a "_layer". */
    public static final List<String> HEAD_ROLES = List.of("custodian", "attendant", "foreman", "lifeguard", "floorwalker",
            "night_manager", "principal", "archivist", "leviathan", "head_of_security");
    public static final List<String> HEAD_KINDS = List.of("ambient", "ambient_layer", "hurt", "hurt_layer", "death", "death_layer");

    /** {@code relicforge:department_head.<role>.<kind>}, by "role.kind". */
    public static final Map<String, RegistryObject<SoundEvent>> HEAD = new LinkedHashMap<>();

    static {
        for (String r : HEAD_ROLES)
            for (String k : HEAD_KINDS) HEAD.put(r + "." + k, variable("department_head." + r + "." + k));
    }

    public static final RegistryObject<SoundEvent> HEAD_DEFEAT = variable("department_head.defeat");
    public static final RegistryObject<SoundEvent> HEAD_DEFEAT_LAYER = variable("department_head.defeat_layer");
    public static final RegistryObject<SoundEvent> MUTANT_FAR = variable("mutant.far");
    public static final RegistryObject<SoundEvent> MUTANT_FAR_LAYER = variable("mutant.far_layer");

    private static RegistryObject<SoundEvent> variable(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(name)));
    }

    /** A Department Head's voice of one kind, or null for a role or kind it hasn't got. */
    @javax.annotation.Nullable
    public static SoundEvent headVoice(String role, String kind) {
        RegistryObject<SoundEvent> o = HEAD.get(role + "." + kind);
        return o == null ? null : o.get();
    }

    /** Polish: the Leviathan's own call, heard across its hunting ground (tools/gen_leviathan_sounds.py). */
    public static final RegistryObject<SoundEvent> LEVIATHAN_CALL = variable("leviathan.call");

    /** rf318: falling into the Backrooms (tools/gen_backrooms_arrival.py). */
    public static final RegistryObject<SoundEvent> BACKROOMS_ARRIVAL =
            SOUNDS.register("backrooms.arrival", () -> SoundEvent.createVariableRangeEvent(RelicForge.id("backrooms.arrival")));
    /** rf473: a player's Overtime reaching Lights out in the Backrooms (tools/gen_backrooms_overtime.py). */
    public static final RegistryObject<SoundEvent> BACKROOMS_LIGHTS_OUT =
            SOUNDS.register("backrooms.lights_out", () -> SoundEvent.createVariableRangeEvent(RelicForge.id("backrooms.lights_out")));
}
