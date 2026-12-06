package com.jams.relicforge.client;

import com.jams.relicforge.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Every screen's press and hover sounds (plan 08, house rule 3), so a press always answers and two screens of one family
 * sound alike. Instrument screens (walnut and brass): {@link #click} on a press, {@link #tick} as the pointer moves onto
 * something pressable. Document screens (paper, card, cork): {@link #page}, {@link #card}, {@link #pin} and
 * {@link #stamp}, all existing sounds, with {@link #tick} for hovers too.
 */
public final class UiSounds {
    private UiSounds() {}

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** A plate, lever or tab pressed. */
    public static void click(float pitch) {
        play(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.6f);
    }

    /** A press at its own loudness (the forging games' quieter Leave / Stay clicks). */
    public static void click(float pitch, float volume) {
        play(SoundEvents.UI_BUTTON_CLICK.value(), pitch, volume);
    }

    /** Quiet, and a little higher the further round the wheel the wedge is, so sweeping it reads as a scale. */
    public static void tick(int index, int count) {
        float pitch = 1.3f + 0.5f * index / Math.max(1, count - 1);
        play(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.18f);
    }

    /** The pointer moves onto one thing that can be pressed. */
    public static void hover() {
        tick(0, 1);
    }

    /** A page or tab of paper turned (the guide, the Ledger, a binder divider). */
    public static void page(float pitch) {
        page(pitch, 0.7f);
    }

    public static void page(float pitch, float volume) {
        play(SoundEvents.BOOK_PAGE_TURN, pitch, volume);
    }

    /** A card picked up, laid down or slid (the Casebook, the Incident Board). */
    public static void card(float pitch) {
        if (ModSounds.JUICE.containsKey("card_deal")) play(ModSounds.juice("card_deal"), pitch, 0.45f);
        else page(pitch);
    }

    /** A pin pushed into cork, or a thread tied off. */
    public static void pin(float pitch) {
        if (ModSounds.JUICE.containsKey("writ_tick")) play(ModSounds.juice("writ_tick"), 0.7f * pitch, 0.5f);
        else click(pitch);
    }

    /** A stamp or seal pressed onto paper. */
    public static void stamp(float pitch) {
        play(SoundEvents.BOOK_PUT, pitch, 0.8f);
    }

    /** A key on a steel plate pressed in (the seal panel, the lift dial). */
    public static void key(float pitch) {
        play(SoundEvents.STONE_BUTTON_CLICK_ON, pitch, 0.5f);
    }

    /** A lever on a plate thrown. */
    public static void lever(float pitch) {
        play(SoundEvents.LEVER_CLICK, pitch, 0.6f);
    }
}
