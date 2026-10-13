package com.jams.relicforge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** The wheels' feedback sounds: a click when a pick is made, a soft tick as the pointer crosses onto a wedge. */
public final class UiSounds {
    private UiSounds() {}

    public static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.6f));
    }

    /** Quiet, and a little higher the further round the wheel the wedge is, so sweeping it reads as a scale. */
    public static void tick(int index, int count) {
        float pitch = 1.3f + 0.5f * index / Math.max(1, count - 1);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.18f));
    }
}
