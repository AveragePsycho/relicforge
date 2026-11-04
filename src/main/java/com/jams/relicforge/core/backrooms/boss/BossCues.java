package com.jams.relicforge.core.backrooms.boss;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a Department Head sounds like (polish package 11): every tell and landing is a cue of two or three vanilla sounds
 * stacked, pitched and some landing a few ticks late (as Facsimiles' voices are), never one stock sound on its own. Each
 * layer plays through the mod's own sound event, so subtitles read what the boss is doing ("The Custodian rearranges the
 * room") rather than the vanilla sound's name ("Beacon hums"): a cue's first layer is its own event,
 * {@code relicforge:boss.<cue>}, carrying the cue's subtitle; every other layer is a quiet wrapper with none,
 * {@code relicforge:boss.layer.<the vanilla sound, dots as underscores>}. A cue without a subtitle (a beat repeated inside
 * a tell) is all wrappers. Data only: {@code entity.boss.Tells} plays them; sounds.json and the subtitles in en_us.json
 * are checked against this table by BossCuesTest.
 */
public final class BossCues {
    private BossCues() {}

    /** One layer: a vanilla sound event's id (as in its sounds.json, "block.beacon.ambient"), how loud, its pitch, ticks late. */
    public record Layer(String sound, float volume, float pitch, int delay) {}

    /** A cue: its id ("lobby.rearrange"), whether it has a subtitle of its own, and its layers (the first leads). */
    public record Cue(String id, boolean subtitled, List<Layer> layers) {
        /** The event its first layer plays through. */
        public String lead() {
            return subtitled ? "boss." + id : layer(layers.get(0).sound());
        }

        /** The event layer {@code i} plays through. */
        public String event(int i) {
            return i == 0 ? lead() : layer(layers.get(i).sound());
        }

        public String subtitleKey() {
            return "subtitles.relicforge.boss." + id;
        }
    }

    /** The quiet wrapper a vanilla sound plays through as a layer. */
    public static String layer(String vanilla) {
        return "boss.layer." + vanilla.replace('.', '_');
    }

    private static final Map<String, Cue> CUES = new LinkedHashMap<>();

    private static Layer l(String sound, double volume, double pitch, int delay) {
        return new Layer(sound, (float) volume, (float) pitch, delay);
    }

    private static Layer l(String sound, double volume, double pitch) {
        return l(sound, volume, pitch, 0);
    }

    /** A cue with a subtitle of its own. */
    private static void say(String id, Layer... layers) {
        CUES.put(id, new Cue(id, true, List.of(layers)));
    }

    /** A cue without one (a beat that repeats inside a tell already named). */
    private static void beat(String id, Layer... layers) {
        CUES.put(id, new Cue(id, false, List.of(layers)));
    }

    static {
        // --- the Lobby: the Custodian ---------------------------------------------------------------------------
        say("lobby.rearrange", l("block.beacon.ambient", 1.0, 1.06), l("block.piston.contract", 0.6, 0.5, 4), l("block.scaffolding.place", 0.5, 0.6, 9));
        say("lobby.rearrange_land", l("block.piston.extend", 1.0, 0.5), l("block.deepslate.place", 0.8, 0.6, 1), l("block.wood.place", 0.6, 0.5, 3));
        say("lobby.lights_out", l("block.redstone_torch.burnout", 0.9, 0.7), l("block.beacon.ambient", 0.6, 0.5, 2), l("block.lever.click", 0.5, 0.5, 8));
        say("lobby.lights_out_land", l("block.beacon.deactivate", 1.0, 0.5), l("block.redstone_torch.burnout", 0.7, 0.5, 1), l("block.glass.hit", 0.5, 0.5, 2));
        say("lobby.damp", l("block.pointed_dripstone.drip_water", 1.0, 0.6), l("block.bubble_column.upwards_ambient", 0.5, 0.5, 4), l("block.wet_grass.step", 0.6, 0.5, 8));
        say("lobby.damp_land", l("item.bucket.empty", 1.0, 0.5), l("entity.generic.splash", 0.5, 0.6, 2), l("block.wet_grass.break", 0.6, 0.5, 4));
        say("lobby.hum", l("block.beacon.power_select", 1.0, 0.5), l("block.beacon.ambient", 0.8, 0.5), l("entity.warden.heartbeat", 0.5, 0.6, 6));
        say("lobby.hum_land", l("block.beacon.activate", 1.0, 0.5), l("block.respawn_anchor.deplete", 0.6, 0.6, 1), l("entity.warden.heartbeat", 0.7, 0.5, 3));
        say("lobby.noclip", l("entity.enderman.ambient", 0.9, 0.5), l("block.respawn_anchor.charge", 0.5, 0.6, 4), l("block.wool.break", 0.5, 0.5, 9));
        say("lobby.noclip_land", l("entity.enderman.teleport", 1.0, 0.5), l("block.wool.break", 0.8, 0.5, 1), l("entity.warden.attack_impact", 0.4, 0.8, 2));
        // rf724: the hunt in the dark, the press, the ceiling coming down, Reply All.
        say("lobby.hunt", l("block.beacon.power_select", 0.9, 1.6), l("block.redstone_torch.burnout", 0.6, 1.2, 2), l("block.wool.step", 0.6, 0.6, 6));
        say("lobby.hunt_strike", l("entity.player.attack.strong", 1.0, 0.6), l("block.glass.break", 0.6, 0.7, 1), l("entity.warden.attack_impact", 0.5, 0.9, 2));
        say("lobby.press", l("block.piston.contract", 1.0, 0.5), l("block.beacon.ambient", 0.8, 0.9), l("block.scaffolding.place", 0.6, 0.5, 6));
        beat("lobby.press_step", l("block.piston.extend", 0.8, 0.6), l("block.deepslate.place", 0.6, 0.5, 1));
        say("lobby.press_hit", l("entity.player.hurt_sweet_berry_bush", 0.8, 0.5), l("block.anvil.place", 0.4, 0.6, 1));
        say("lobby.ceiling", l("block.scaffolding.break", 0.9, 0.5), l("block.pointed_dripstone.drip_water", 0.8, 0.7, 4), l("block.wood.hit", 0.5, 0.5, 9));
        say("lobby.ceiling_land", l("block.wool.break", 1.0, 0.5), l("block.glass.break", 0.6, 0.6, 1), l("entity.generic.splash", 0.5, 0.7, 3));
        say("lobby.reply_all", l("block.wooden_door.open", 1.0, 0.6), l("block.wooden_door.open", 0.8, 0.75, 5), l("block.note_block.chime", 0.5, 0.6, 10));
        say("lobby.reply_all_land", l("block.wooden_door.close", 1.0, 0.55), l("entity.enderman.ambient", 0.4, 0.6, 3));

        // --- the Parkade: the Attendant -------------------------------------------------------------------------
        say("parkade.high_beams", l("block.lever.click", 0.8, 0.5), l("block.beacon.deactivate", 0.8, 0.6, 1), l("entity.ravager.ambient", 0.6, 0.5, 5));
        say("parkade.high_beams_lock", l("entity.ravager.roar", 0.7, 0.9), l("block.piston.contract", 0.6, 0.5, 1), l("entity.minecart.riding", 0.4, 1.4, 2));
        say("parkade.high_beams_land", l("entity.ravager.roar", 1.0, 0.7), l("block.note_block.didgeridoo", 0.8, 0.6), l("entity.minecart.riding", 0.6, 1.6, 2));
        say("parkade.run_over", l("block.anvil.land", 1.0, 0.7), l("entity.iron_golem.damage", 0.6, 0.6, 1), l("entity.player.attack.knockback", 0.6, 0.5, 1));
        say("parkade.barrier", l("block.iron_trapdoor.open", 1.0, 0.5), l("block.chain.place", 0.6, 0.6, 3), l("block.piston.contract", 0.4, 0.7, 6));
        say("parkade.barrier_land", l("entity.player.attack.sweep", 1.0, 0.5), l("block.piston.extend", 0.5, 0.8), l("block.iron_trapdoor.close", 0.6, 0.6, 3));
        say("parkade.barrier_hit", l("block.iron_trapdoor.close", 0.9, 0.6), l("entity.player.attack.knockback", 0.6, 0.6));
        say("parkade.pay_and_display", l("block.note_block.bit", 1.0, 1.4), l("block.dispenser.dispense", 0.6, 1.2, 4));
        beat("parkade.ticket_beep", l("block.note_block.bit", 0.7, 1.2));
        say("parkade.ticketed", l("entity.villager.work_cartographer", 1.0, 0.8), l("item.book.page_turn", 0.6, 1.4, 2), l("block.note_block.bit", 0.5, 1.8, 3));
        beat("parkade.fine_tick", l("block.note_block.hat", 0.6, 1.5));
        say("parkade.fine", l("block.anvil.place", 0.8, 1.6), l("block.note_block.bit", 0.8, 0.6), l("entity.villager.no", 0.5, 0.6, 3));
        say("parkade.car_alarm", l("block.note_block.pling", 1.0, 1.6), l("block.note_block.bit", 0.6, 1.1, 3));
        beat("parkade.alarm_chirp", l("block.note_block.pling", 0.7, 1.6), l("block.note_block.bit", 0.4, 1.2, 1));
        say("parkade.car_unfolds", l("entity.iron_golem.repair", 1.0, 0.6), l("block.anvil.use", 0.5, 0.5, 3), l("block.chain.break", 0.6, 0.5, 6));
        say("parkade.exhaust", l("entity.ravager.roar", 0.8, 0.5), l("entity.minecart.riding", 0.5, 0.6, 2), l("block.fire.extinguish", 0.4, 0.5, 6));
        say("parkade.exhaust_land", l("item.firecharge.use", 1.0, 0.5), l("block.fire.extinguish", 0.6, 0.5, 2), l("entity.blaze.shoot", 0.4, 0.5, 4));

        // --- the Boiler Rooms: the Foreman ----------------------------------------------------------------------
        say("boiler.line_speed", l("event.raid.horn", 0.9, 1.4), l("block.piston.contract", 0.5, 0.6, 6));
        beat("boiler.klaxon", l("event.raid.horn", 0.8, 1.4));
        say("boiler.line_speed_land", l("entity.minecart.riding", 1.0, 1.6), l("block.piston.extend", 0.9, 0.5), l("block.grindstone.use", 0.6, 0.6, 2));
        say("boiler.stamp", l("block.piston.contract", 1.0, 0.5), l("block.chain.place", 0.6, 0.5, 4), l("block.iron_door.close", 0.4, 0.5, 10));
        say("boiler.stamp_land", l("block.anvil.land", 1.0, 0.5), l("block.piston.extend", 1.0, 0.5), l("entity.generic.explode", 0.4, 0.8, 1));
        say("boiler.scald", l("block.iron_door.close", 0.9, 0.5), l("block.fire.extinguish", 0.4, 1.6, 6));
        beat("boiler.knock", l("block.iron_door.close", 0.5, 0.6), l("block.metal.hit", 0.4, 0.5, 1));
        say("boiler.scald_land", l("block.fire.extinguish", 1.0, 0.5), l("block.lava.extinguish", 1.0, 0.6), l("block.fire.extinguish", 0.6, 0.8, 3));
        say("boiler.batch", l("block.chain.place", 1.0, 0.5), l("block.chain.hit", 0.7, 0.6, 5), l("block.chain.step", 0.5, 0.5, 12));
        say("boiler.batch_land", l("block.chain.break", 1.0, 0.5), l("block.chain.hit", 0.6, 0.6, 2));
        say("boiler.form_drops", l("block.honey_block.fall", 1.0, 0.5), l("block.wool.fall", 0.7, 0.5), l("entity.zombie_villager.ambient", 0.4, 0.5, 6));
        say("boiler.gauge_rising", l("block.bell.use", 0.8, 1.0), l("block.fire.extinguish", 0.4, 1.4, 2));
        say("boiler.gauge_danger", l("block.bell.use", 1.0, 0.7), l("block.bell.use", 0.7, 0.75, 6), l("block.fire.extinguish", 0.6, 1.2, 2));
        say("boiler.red_line", l("event.raid.horn", 1.0, 1.8), l("block.lava.extinguish", 0.5, 1.4, 2));
        say("boiler.blast", l("entity.generic.explode", 1.0, 0.6), l("block.lava.extinguish", 1.0, 0.5), l("block.fire.extinguish", 0.8, 0.5, 3));
        say("boiler.valve", l("block.fire.extinguish", 1.0, 0.6), l("block.lava.extinguish", 0.8, 0.5, 1), l("block.iron_trapdoor.close", 0.5, 0.6));

        // --- the Pool Rooms: the Lifeguard ----------------------------------------------------------------------
        say("pool.undertow", l("block.bubble_column.whirlpool_ambient", 1.0, 0.5), l("block.bubble_column.whirlpool_inside", 0.6, 0.5, 6));
        beat("pool.gurgle", l("block.bubble_column.whirlpool_inside", 0.7, 0.5));
        say("pool.undertow_land", l("block.bubble_column.whirlpool_inside", 1.0, 0.5), l("ambient.underwater.enter", 0.7, 0.5, 2));
        say("pool.whistle", l("entity.puffer_fish.blow_up", 0.8, 0.5), l("block.note_block.flute", 0.5, 1.4, 4));
        say("pool.whistle_land", l("block.note_block.flute", 1.0, 1.9), l("block.note_block.flute", 1.0, 2.0), l("entity.puffer_fish.blow_out", 0.6, 0.6, 1));
        say("pool.lane_rope", l("entity.fishing_bobber.throw", 1.0, 0.5), l("block.wool.place", 0.5, 0.6, 3));
        say("pool.lane_rope_land", l("entity.fishing_bobber.retrieve", 1.0, 0.6), l("entity.leash_knot.place", 0.7, 0.6, 1), l("entity.generic.splash", 0.5, 0.8, 3));
        say("pool.belly_flop", l("block.ladder.step", 1.0, 0.5), l("block.wood.step", 0.8, 0.5, 4), l("block.ladder.step", 0.8, 0.55, 9));
        say("pool.dive", l("entity.player.splash.high_speed", 1.0, 0.5), l("entity.phantom.flap", 0.6, 0.5));
        say("pool.belly_flop_land", l("entity.generic.splash", 1.0, 0.5), l("entity.generic.explode", 0.5, 0.6), l("entity.player.splash", 0.8, 0.5, 2));
        say("pool.quiet", l("block.conduit.deactivate", 1.0, 0.6), l("ambient.underwater.enter", 0.6, 0.6, 4));
        say("pool.quiet_land", l("entity.player.splash", 1.0, 0.5), l("ambient.underwater.loop.additions", 0.6, 0.5, 2));
        say("pool.flood", l("item.bucket.empty", 1.0, 0.5), l("ambient.underwater.enter", 1.0, 0.6), l("block.bubble_column.upwards_ambient", 0.7, 0.5, 4));
        say("pool.drain", l("block.bubble_column.whirlpool_ambient", 1.0, 0.5), l("item.bucket.fill", 0.8, 0.5, 2));

        // --- the Mall: the Floorwalker --------------------------------------------------------------------------
        say("mall.knot_drop", l("block.chain.step", 1.0, 0.6), l("block.tripwire.click_on", 0.6, 0.5, 2));
        beat("mall.track_rattle", l("block.chain.step", 0.8, 0.6));
        say("mall.grab", l("entity.zombie.attack_iron_door", 0.9, 0.7), l("entity.player.attack.strong", 0.6, 0.6), l("block.tripwire.click_off", 0.5, 0.6, 2));
        say("mall.grab_miss", l("entity.player.attack.weak", 0.9, 0.7), l("block.tripwire.click_off", 0.5, 0.6, 1));
        say("mall.string_cut", l("block.tripwire.detach", 1.0, 0.6), l("entity.armor_stand.break", 0.6, 0.8, 1));
        say("mall.string_attach", l("block.tripwire.attach", 1.0, 0.6), l("entity.armor_stand.place", 0.6, 0.6, 2));
        say("mall.display", l("block.note_block.bass", 1.0, 0.5), l("block.note_block.bass", 0.7, 0.5, 6));
        say("mall.display_land", l("block.note_block.chime", 1.0, 0.5), l("entity.armor_stand.place", 0.7, 0.5, 2));
        say("mall.closing_time", l("block.note_block.bell", 1.0, 1.0), l("block.note_block.bell", 0.8, 0.8, 8));
        beat("mall.chime", l("block.note_block.bell", 0.8, 1.0));
        say("mall.shutters", l("block.iron_door.close", 1.0, 0.5), l("block.chain.place", 0.8, 0.6), l("block.iron_trapdoor.close", 0.8, 0.5, 2));
        say("mall.clearance", l("entity.armor_stand.place", 1.0, 0.5), l("entity.armor_stand.hit", 0.6, 0.6, 4));
        say("mall.clearance_land", l("entity.armor_stand.hit", 1.0, 0.6), l("entity.armor_stand.fall", 0.7, 0.5, 2));
        say("mall.escalator", l("entity.minecart.riding", 1.0, 0.6), l("block.piston.contract", 0.5, 0.6, 3));
        say("mall.escalator_land", l("block.piston.extend", 1.0, 0.5), l("entity.minecart.riding", 0.7, 0.8, 2));
        say("mall.mark_down", l("block.note_block.hat", 1.0, 0.6), l("block.lever.click", 0.6, 1.4, 3));
        beat("mall.price_click", l("block.note_block.hat", 0.6, 1.4));
        say("mall.marked", l("item.crossbow.shoot", 0.9, 1.6), l("block.lever.click", 0.6, 1.8), l("block.note_block.bit", 0.5, 0.8, 2));
        say("mall.pa", l("block.note_block.bell", 1.0, 1.0), l("block.note_block.chime", 0.5, 0.8, 3));

        // --- the Hotel: the Night Manager -----------------------------------------------------------------------
        say("hotel.room_service", l("block.wooden_door.open", 1.0, 0.6), l("block.wooden_door.close", 0.6, 0.5, 6));
        say("hotel.service_bell", l("block.note_block.bell", 1.0, 1.5), l("block.bell.use", 0.3, 1.8));
        say("hotel.room_service_land", l("block.wooden_door.open", 1.0, 0.6), l("entity.zombie.attack_wooden_door", 0.7, 0.7), l("block.note_block.bell", 0.8, 1.0, 1));
        say("hotel.do_not_disturb", l("item.book.page_turn", 1.0, 0.6), l("block.wooden_door.close", 0.4, 0.8, 5));
        say("hotel.hush", l("block.wooden_door.close", 1.0, 0.5), l("entity.warden.listening", 0.5, 1.2, 1));
        say("hotel.check_out", l("block.wooden_door.open", 1.0, 0.5), l("block.chain.place", 0.4, 0.6, 4));
        say("hotel.checked_out", l("block.wooden_door.close", 1.0, 0.7), l("block.wooden_door.open", 0.8, 0.7, 2), l("entity.player.attack.knockback", 0.6, 0.6));
        say("hotel.phone", l("block.note_block.bell", 0.8, 2.0), l("block.note_block.bit", 0.3, 1.8));
        say("hotel.guests", l("block.wooden_door.open", 1.0, 0.7), l("entity.zombie_villager.ambient", 0.5, 0.6, 4));
        say("hotel.lights_down", l("block.chain.place", 1.0, 0.5), l("block.redstone_torch.burnout", 0.6, 0.8, 3));
        say("hotel.chain_creak", l("block.chain.hit", 0.8, 0.6), l("block.chain.step", 0.5, 0.5, 2));
        beat("hotel.flicker", l("block.redstone_torch.burnout", 0.5, 0.8));
        say("hotel.lights_down_land", l("block.beacon.deactivate", 1.0, 0.5), l("block.redstone_torch.burnout", 0.6, 0.6, 1));
        say("hotel.chandelier", l("block.glass.break", 1.0, 0.6), l("block.anvil.land", 0.8, 0.8), l("block.chain.break", 0.8, 0.6, 1));

        // --- the School: the Principal --------------------------------------------------------------------------
        say("school.pa", l("entity.generic.extinguish_fire", 0.8, 0.5), l("block.note_block.chime", 0.3, 0.5, 2));
        beat("school.chime", l("block.note_block.chime", 1.0, 1.0));
        say("school.bell", l("block.bell.use", 1.0, 0.9), l("block.bell.resonate", 0.5, 0.9, 2));
        say("school.walls", l("block.piston.extend", 1.0, 0.5), l("block.deepslate.place", 0.8, 0.6, 1));
        say("school.bell_land", l("block.bell.use", 1.0, 1.2), l("entity.zombie.attack_wooden_door", 0.6, 0.7), l("block.wooden_door.open", 0.6, 0.6));
        say("school.detention", l("block.iron_door.open", 1.0, 0.6), l("block.iron_trapdoor.open", 0.5, 0.5, 4));
        beat("school.locker_rattle", l("block.chain.hit", 0.8, 0.6));
        say("school.detained", l("block.iron_door.close", 1.0, 0.6), l("block.iron_trapdoor.close", 0.7, 0.5, 1));
        beat("school.squeeze", l("block.iron_door.close", 0.6, 0.5), l("block.metal.hit", 0.5, 0.5, 1));
        say("school.released", l("block.iron_door.open", 0.8, 0.7), l("block.iron_trapdoor.open", 0.5, 0.7, 1));
        say("school.dodgeball", l("block.slime_block.fall", 0.9, 0.7), l("entity.slime.squish", 0.4, 0.6, 1));
        beat("school.thunk", l("block.slime_block.fall", 0.7, 0.8), l("entity.slime.squish", 0.3, 0.7, 1));
        say("school.dodgeball_throw", l("entity.snowball.throw", 1.0, 0.5), l("entity.player.attack.sweep", 0.5, 0.7));
        say("school.roll_call", l("block.note_block.bell", 1.0, 0.7), l("block.note_block.chime", 0.6, 0.7, 4));
        beat("school.drum", l("block.note_block.basedrum", 0.7, 0.5));
        say("school.pop_quiz", l("block.note_block.hat", 1.0, 1.4), l("item.book.page_turn", 0.6, 1.2, 3));
        beat("school.tick", l("block.note_block.hat", 0.7, 1.4));
        say("school.pencils_down", l("block.note_block.bell", 1.0, 0.5), l("block.note_block.snare", 0.7, 0.6, 2));

        // --- the Library: the Archivist -------------------------------------------------------------------------
        say("library.shush", l("entity.cat.hiss", 1.0, 0.5), l("block.fire.extinguish", 0.4, 1.5, 4));
        beat("library.hiss", l("entity.cat.hiss", 0.8, 0.5));
        say("library.shushed", l("entity.cat.hiss", 1.0, 0.5), l("block.fire.extinguish", 0.6, 1.2), l("block.wool.place", 0.5, 0.5, 2));
        say("library.hush_blow", l("item.book.put", 1.0, 0.5), l("entity.player.attack.strong", 0.6, 0.6));
        say("library.card_fan", l("block.chiseled_bookshelf.pickup", 1.0, 0.6), l("block.chiseled_bookshelf.insert", 0.6, 1.4, 5));
        beat("library.riffle", l("block.chiseled_bookshelf.insert", 0.7, 1.4));
        say("library.cards", l("item.book.page_turn", 1.0, 1.8), l("entity.player.attack.sweep", 0.7, 1.6));
        say("library.avalanche", l("block.wood.break", 0.9, 0.5), l("block.chiseled_bookshelf.hit", 0.6, 0.5, 3));
        beat("library.creak", l("block.wood.break", 0.7, 0.5), l("block.chiseled_bookshelf.step", 0.5, 0.5, 2));
        say("library.avalanche_land", l("block.wood.break", 1.0, 0.5), l("entity.zombie.break_wooden_door", 0.7, 0.6), l("block.chiseled_bookshelf.fall", 1.0, 0.5, 2));
        say("library.overdue", l("block.anvil.land", 0.4, 1.8), l("item.book.put", 0.6, 0.8, 1));
        beat("library.stamp", l("block.anvil.land", 0.4, 1.8));
        say("library.fined", l("block.anvil.land", 0.7, 1.6), l("item.book.put", 0.7, 0.6), l("block.note_block.bit", 0.4, 0.5, 3));
        say("library.paid", l("entity.experience_orb.pickup", 0.8, 0.8), l("item.book.put", 0.6, 1.2, 1));
        say("library.rewrite", l("item.book.page_turn", 1.0, 0.8), l("block.enchantment_table.use", 0.6, 0.7, 6));
        beat("library.page", l("item.book.page_turn", 0.7, 0.9));
        say("library.rewritten", l("entity.illusioner.cast_spell", 1.0, 0.8), l("block.enchantment_table.use", 0.7, 0.6, 1));
        say("library.heard", l("item.book.put", 1.0, 0.5), l("entity.warden.listening", 0.4, 1.2, 1));
        beat("library.lost", l("item.book.page_turn", 0.6, 0.6));
        beat("library.book_drop", l("item.book.put", 0.5, 0.7));

        // --- the Abyss: the Leviathan (polish: its raw vanilla sounds and their subtitles gave way to these) -------------
        say("abyss.lunge", l("entity.elder_guardian.curse", 1.0, 0.5), l("entity.warden.roar", 0.7, 0.5, 3), l("block.conduit.activate", 0.5, 0.5, 8));
        say("abyss.rush", l("entity.player.splash.high_speed", 1.0, 0.5), l("entity.dolphin.swim", 0.8, 0.5), l("entity.ravager.roar", 0.5, 0.6, 2));
        say("abyss.bite", l("entity.ravager.attack", 1.0, 0.5), l("entity.player.attack.strong", 0.6, 0.5), l("block.anvil.land", 0.3, 0.6, 1));
        say("abyss.coil", l("entity.elder_guardian.hurt", 0.9, 0.5), l("block.chain.place", 0.7, 0.5, 3), l("entity.guardian.attack", 0.5, 0.5, 8));
        say("abyss.crush", l("block.anvil.land", 1.0, 0.5), l("entity.player.hurt_drown", 0.8, 0.6, 1), l("block.chain.break", 0.7, 0.5, 2));
        say("abyss.coil_miss", l("entity.elder_guardian.flop", 1.0, 0.5), l("block.chain.hit", 0.6, 0.5, 2));
        say("abyss.dive", l("entity.player.splash.high_speed", 0.9, 0.5), l("entity.elder_guardian.ambient", 0.6, 0.5, 4));
        say("abyss.resurface", l("entity.elder_guardian.curse", 1.0, 0.5), l("ambient.underwater.enter", 0.7, 0.5, 2), l("entity.warden.roar", 0.5, 0.6, 5));
        say("abyss.call_tell", l("block.beacon.power_select", 0.8, 0.5), l("entity.elder_guardian.ambient", 0.8, 0.5, 6), l("block.conduit.ambient", 0.6, 0.5, 12));
        say("abyss.burst", l("block.bubble_column.upwards_inside", 1.0, 0.6), l("entity.puffer_fish.blow_out", 0.6, 0.5), l("block.bubble_column.upwards_inside", 0.6, 0.8, 3));
        say("abyss.suction", l("block.beacon.activate", 1.0, 0.5), l("block.conduit.activate", 0.7, 0.5, 2), l("block.bubble_column.whirlpool_ambient", 0.8, 0.5, 6));
        beat("abyss.impeller", l("block.bubble_column.whirlpool_inside", 0.8, 0.5), l("block.beacon.ambient", 0.5, 0.5));
        say("abyss.lights_tell", l("entity.elder_guardian.ambient", 0.8, 0.6), l("block.redstone_torch.burnout", 0.5, 0.6, 6));
        say("abyss.lights_out", l("block.glass.break", 1.0, 0.5), l("entity.ravager.attack", 0.8, 0.5, 1), l("block.beacon.deactivate", 0.6, 0.5, 3));
        say("abyss.tear_tell", l("entity.ravager.roar", 0.9, 0.5), l("block.chain.hit", 0.6, 0.5, 6));
        say("abyss.tear", l("entity.zombie.break_wooden_door", 1.0, 0.5), l("block.deepslate.break", 0.8, 0.5, 1), l("entity.generic.explode", 0.4, 0.7, 2));
        say("abyss.swallow", l("entity.generic.eat", 1.0, 0.5), l("entity.warden.sonic_charge", 0.7, 0.5, 2), l("ambient.underwater.enter", 0.6, 0.5, 4));
        beat("abyss.heartbeat", l("entity.warden.heartbeat", 1.0, 0.5));
        say("abyss.spit", l("entity.player.splash.high_speed", 1.0, 0.5), l("entity.ravager.stunned", 0.7, 0.5, 2));
        say("abyss.roar", l("entity.warden.roar", 1.0, 0.5), l("entity.elder_guardian.curse", 1.0, 0.5), l("block.bell.resonate", 0.5, 0.5, 6));
        say("abyss.valve", l("block.iron_door.close", 1.0, 0.5), l("block.bubble_column.upwards_ambient", 0.6, 0.5, 2));

        // --- the Research Floor: the Head of Security (plan 3) ------------------------------------------------------
        say("research.lockdown", l("block.note_block.didgeridoo", 1.0, 0.6), l("block.beacon.deactivate", 0.7, 0.8, 4), l("block.note_block.didgeridoo", 0.9, 0.75, 10));
        say("research.lockdown_land", l("block.iron_door.close", 1.0, 0.5), l("block.anvil.land", 0.6, 0.6, 1), l("block.chain.place", 0.7, 0.5, 3));
        say("research.sweep", l("block.beacon.power_select", 1.0, 1.2), l("block.lever.click", 0.6, 0.6, 2), l("block.beacon.ambient", 0.6, 1.4, 6));
        say("research.sweep_land", l("block.beacon.activate", 1.0, 1.4), l("entity.guardian.attack", 0.7, 1.2, 1));
        say("research.arc", l("block.respawn_anchor.charge", 1.0, 1.2), l("block.amethyst_block.resonate", 0.6, 1.6, 4), l("block.beacon.ambient", 0.6, 1.8, 8));
        say("research.arc_land", l("entity.lightning_bolt.impact", 0.9, 1.4), l("block.respawn_anchor.deplete", 0.6, 1.4, 1));
        say("research.suppress", l("block.iron_trapdoor.open", 1.0, 0.6), l("block.piston.contract", 0.6, 1.2, 3), l("item.crossbow.loading_middle", 0.7, 0.8, 8));
        beat("research.suppress_shot", l("item.crossbow.shoot", 0.9, 1.4), l("block.dispenser.dispense", 0.6, 1.6));
        say("research.deploy", l("block.note_block.bit", 1.0, 0.7), l("block.note_block.bit", 0.9, 1.0, 4), l("block.note_block.bit", 0.9, 0.7, 8));
        say("research.deploy_land", l("block.beacon.activate", 0.9, 1.6), l("block.piston.extend", 0.7, 0.8, 1), l("entity.iron_golem.repair", 0.7, 1.2, 3));
    }

    public static Cue get(String id) {
        Cue c = CUES.get(id);
        if (c == null) throw new IllegalArgumentException("no boss cue " + id);
        return c;
    }

    public static Map<String, Cue> all() {
        return Collections.unmodifiableMap(CUES);
    }

    /** Every vanilla sound some cue uses as a layer (not its lead): each has a quiet wrapper. */
    public static Set<String> layerSounds() {
        Set<String> out = new LinkedHashSet<>();
        for (Cue c : CUES.values()) {
            for (int i = c.subtitled() ? 1 : 0; i < c.layers().size(); i++) out.add(c.layers().get(i).sound());
        }
        return out;
    }

    /** Every event the cues need registered (relicforge:...), each subtitled cue's then the wrappers. */
    public static List<String> events() {
        List<String> out = new ArrayList<>();
        for (Cue c : CUES.values()) if (c.subtitled()) out.add(c.lead());
        for (String s : layerSounds()) out.add(layer(s));
        return out;
    }
}
