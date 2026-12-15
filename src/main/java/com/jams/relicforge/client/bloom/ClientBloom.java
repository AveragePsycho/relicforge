package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.infected.BloomInfection;
import com.jams.relicforge.network.BloomStatePacket;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the client knows of the Bloom on each entity it sees ({@link BloomStatePacket}): a player's level (for the tells
 * drawn on them: Rooting's shoulder brackets, thread A) and whether a creature is turning or has turned (its growths).
 * Only the level, never the value.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientBloom {
    private ClientBloom() {}

    private static final Int2ByteOpenHashMap STATES = new Int2ByteOpenHashMap();

    static {
        // Thread A draws Rooting's shoulder brackets on whoever this says.
        RootingBrackets.SHOWN = p -> level(p.getId()) == BloomInfection.Level.ROOTING;
    }

    public static void accept(int entityId, byte state) {
        if (state == 0) STATES.remove(entityId);
        else STATES.put(entityId, state);
    }

    /** A player's Bloom level by entity id (CLEAR if unknown). */
    public static BloomInfection.Level level(int entityId) {
        byte s = STATES.get(entityId);
        return s >= 0 && s <= 3 ? BloomInfection.Level.of(s) : BloomInfection.Level.CLEAR;
    }

    /** A creature that has turned (thread A grows its growths on it). */
    public static boolean turned(int entityId) {
        return STATES.get(entityId) == BloomStatePacket.TURNED;
    }

    /** A creature staggering as it turns. */
    public static boolean turning(int entityId) {
        return STATES.get(entityId) == BloomStatePacket.TURNING;
    }

    /** Entity ids are reused: forget one when it leaves (the server sends it again when it is seen again). */
    @SubscribeEvent
    public static void left(net.minecraftforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) STATES.remove(event.getEntity().getId());
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }
}
