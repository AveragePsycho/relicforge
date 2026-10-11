package com.jams.relicforge.client;

import net.minecraft.client.gui.screens.Screen;

/** Client-only queries for common code, reached through DistExecutor so servers never load this. */
public final class ClientHooks {
    private ClientHooks() {}

    /** The player at this client, or null before a world is joined. */
    public static net.minecraft.world.entity.player.Player localPlayer() {
        return net.minecraft.client.Minecraft.getInstance().player;
    }

    /** rf226: brought back by a revive (effect.Revival): the death screen is left behind. */
    public static void revived() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen) mc.setScreen(null);
    }

    public static boolean shiftDown() {
        return Screen.hasShiftDown();
    }

    /** The local player's level (rf239: tooltips show numbers that grow with level at it). */
    public static int level() {
        return Math.max(1, ClientStats.level());
    }

    /** A Mutant Facsimile's weight landing near the local player: the camera jolts, falling off with distance. */
    public static void mutantImpact(net.minecraft.world.entity.Entity mutant, float power, double range) {
        com.jams.relicforge.client.vfx.ScreenFx.impact(mutant.position(), 0x3A0E10, power, range);
    }
}
