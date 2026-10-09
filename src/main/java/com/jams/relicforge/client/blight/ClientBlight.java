package com.jams.relicforge.client.blight;

import com.jams.relicforge.network.BlightPacket;
import com.jams.relicforge.RelicForge;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The client's copy of which creatures are blighted, for {@link BlightLayer}. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientBlight {
    private ClientBlight() {}

    /** stage: {@code core.blight.Strain}'s INFECTED, BLIGHTED or DEEP. colour 0xRRGGBB. */
    public record Look(int stage, int strain, long seed, long hive, int colour) {}

    private static final Int2ObjectOpenHashMap<Look> LOOKS = new Int2ObjectOpenHashMap<>();

    static {
        // Common code (a Facsimile's own rig) asks which Hive a creature steps to.
        com.jams.relicforge.blight.Blight.clientHive = e -> {
            Look l = LOOKS.get(e.getId());
            return l == null || l.stage() < com.jams.relicforge.core.blight.Strain.BLIGHTED ? Long.MIN_VALUE : l.hive();
        };
    }

    public static void apply(BlightPacket msg) {
        if (msg.stage() <= 0) LOOKS.remove(msg.entityId());
        else LOOKS.put(msg.entityId(), new Look(msg.stage(), msg.strain(), msg.seed(), msg.hive(), msg.colour()));
    }

    public static Look get(int entityId) {
        return LOOKS.isEmpty() ? null : LOOKS.get(entityId);
    }

    public static void forget(int entityId) {
        LOOKS.remove(entityId);
    }

    public static void clear() {
        LOOKS.clear();
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            LOOKS.remove(event.getEntity().getId());
        BlightFacsimile.forget(event.getEntity().getId());
        BlightMangler.forget(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LOOKS.clear();
        BlightTextures.clear();
        BlightMangler.clear();
        BlightFacsimile.clear();
    }
}
