package com.jams.relicforge.cast;

import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneTheme;
import com.jams.relicforge.core.visual.SceneVerb;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Plan 04 (world effects): what the world does (a Department Head's move, a Vault trap, a Blight Works, a House
 * secret) shown as one {@link PowerCue#SCENE} cue, a verb in its place's look, drawn by client.vfx.SceneVfx instead of
 * vanilla particles sent from the server. Send at most one per source per tick; for something lasting, one every 4 to
 * 8 ticks (the client spreads it). Send from where the effect is, not from the boss: the cue only reaches players near a.
 */
public final class SceneFx {
    private SceneFx() {}

    /** The verb at a, at its default size and amount. */
    public static void play(ServerLevel level, SceneVerb verb, SceneLook look, Vec3 a) {
        play(level, verb, look, a, a, 1, 0);
    }

    /** The verb at a (b the same point), radius wide, at strength 0-15. */
    public static void play(ServerLevel level, SceneVerb verb, SceneLook look, Vec3 a, float radius, int strength) {
        play(level, verb, look, a, a, radius, strength);
    }

    /** The same in a colour of the thing's own, at a. */
    public static void tint(ServerLevel level, int rgb, SceneVerb verb, SceneLook look, Vec3 a, float radius, int strength) {
        tint(level, rgb, verb, look, a, a, radius, strength);
    }

    /** The verb from a (to b), radius wide, strength 0-15 (0 the default amount, 4 the same, 1 a quarter, 15 nearly four times). */
    public static void play(ServerLevel level, SceneVerb verb, SceneLook look, Vec3 a, Vec3 b, float radius, int strength) {
        tint(level, 0, verb, look, a, b, radius, strength);
    }

    /**
     * The same for one player only, at any distance they can see (what used to go out as a forced particle to one player:
     * a line only its owner sees, a far flare).
     */
    public static void tintTo(net.minecraft.server.level.ServerPlayer player, int rgb, SceneVerb verb, SceneLook look, Vec3 a, Vec3 b,
                              float radius, int strength) {
        com.jams.relicforge.network.VfxPacket packet = new com.jams.relicforge.network.VfxPacket(
                com.jams.relicforge.network.VfxPacket.Kind.CUE, rgb & 0xFFFFFFL, 0, "", java.util.List.of(), a, b, radius,
                PowerCue.SCENE.ordinal() + 256f * SceneTheme.encode(verb, look, strength));
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** The same in a colour of the thing's own (a Hive's): rgb replaces the look's body colours; 0 keeps them. */
    public static void tint(ServerLevel level, int rgb, SceneVerb verb, SceneLook look, Vec3 a, Vec3 b, float radius, int strength) {
        Visuals.tinted(level, rgb, PowerCue.SCENE, a, b, radius, SceneTheme.encode(verb, look, strength));
    }
}
