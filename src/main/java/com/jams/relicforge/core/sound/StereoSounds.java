package com.jams.relicforge.core.sound;

import java.util.Set;

/**
 * Stereo samples played at a place in the world (rf477). OpenAL only places and fades mono sources; a stereo
 * sample plays at full volume in both ears however far away it starts, so a wind power's elytra rush or a
 * portal hum was heard at full strength by everyone the server sent it to (16 blocks per point of volume).
 * Vanilla keeps these files for sounds on the listener (the elytra on yourself, portal travel, UI clicks);
 * the mod borrows several of them for things out in the world. The client fades them by hand instead
 * ({@code client/StereoFalloff}), with the same straight-line falloff OpenAL gives a mono sound.
 */
public final class StereoSounds {
    private StereoSounds() {}

    /**
     * Every stereo vanilla 1.20.1 sample the mod plays, by sample location (the {@code sounds.json} name,
     * without {@code sounds/} and {@code .ogg}), read from each file's Vorbis header. Every other vanilla
     * sample the mod uses is mono; the mod's own samples are mono except its music (StereoSoundsTest).
     */
    public static final Set<String> FILES = Set.of(
            "minecraft:item/elytra/elytra_loop",
            "minecraft:portal/travel",
            "minecraft:portal/trigger",
            "minecraft:block/end_portal/endportal",
            "minecraft:block/bubble_column/upwards_inside",
            "minecraft:block/bubble_column/whirlpool_inside",
            "minecraft:ambient/underwater/enter1",
            "minecraft:ambient/underwater/enter2",
            "minecraft:ambient/underwater/enter3",
            "minecraft:ambient/underwater/additions/bubbles1",
            "minecraft:ambient/underwater/additions/bubbles2",
            "minecraft:ambient/underwater/additions/bubbles3",
            "minecraft:ambient/underwater/additions/bubbles4",
            "minecraft:ambient/underwater/additions/bubbles5",
            "minecraft:ambient/underwater/additions/bubbles6",
            "minecraft:ambient/underwater/additions/water1",
            "minecraft:ambient/underwater/additions/water2",
            "minecraft:minecart/inside",
            "minecraft:minecart/inside_underwater1",
            "minecraft:minecart/inside_underwater2",
            "minecraft:minecart/inside_underwater3",
            "minecraft:mob/guardian/curse",
            "minecraft:mob/wither/spawn",
            "minecraft:mob/enderdragon/end",
            "minecraft:random/click_stereo",
            "minecraft:ui/toast/challenge_complete");

    public static boolean isStereo(String sample) {
        return FILES.contains(sample);
    }

    /**
     * The share of its volume a sound keeps {@code distance} blocks from the listener: OpenAL's linear falloff
     * as Minecraft sets it up, silent at {@code max(volume, 1) * attenuationDistance} blocks.
     */
    public static float gain(double distance, float volume, int attenuationDistance) {
        double range = Math.max(volume, 1f) * Math.max(1, attenuationDistance);
        return (float) Math.max(0, Math.min(1, 1 - distance / range));
    }
}
