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
    /** When each alerted creature flares (client game time); it glares and holds still for a beat from then. */
    private static final it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap ALERTS = new it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap();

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

    public static void alert(com.jams.relicforge.network.BlightAlertPacket msg) {
        net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        if (ALERTS.size() > 512) ALERTS.clear();
        for (int i = 0; i < msg.ids().length; i++) ALERTS.put(msg.ids()[i], now + msg.delays()[i]);
    }

    /**
     * How far through its alert a creature is at {@code time} (client game time plus partial tick): 0 to 1 while it
     * glares, frozen, through the beat; -1 when it isn't alerted.
     */
    public static double alerted(int entityId, double time) {
        if (ALERTS.isEmpty() || !ALERTS.containsKey(entityId)) return -1;
        double f = (time - ALERTS.get(entityId)) / com.jams.relicforge.core.blight.Behaviour.FREEZE;
        if (f >= 1) {
            ALERTS.remove(entityId);
            return -1;
        }
        return f < 0 ? -1 : f;
    }

    public static Look get(int entityId) {
        return LOOKS.isEmpty() ? null : LOOKS.get(entityId);
    }

    public static void forget(int entityId) {
        LOOKS.remove(entityId);
        SKINS.remove(entityId);
    }

    /** Skins painted at a stage other than their look's (rf217): the Salvaged parts the Blight uses. */
    private static final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap SKINS = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();

    /** Paints a creature's skin at {@code stage} (one of core.blight.Strain's SALVAGED stages) whatever its look. */
    static void skin(int entityId, int stage) {
        SKINS.put(entityId, stage);
    }

    /** The stage its skin is painted at: its own, or the one {@link #skin} set. */
    static int skinStage(int entityId, int stage) {
        return SKINS.isEmpty() ? stage : SKINS.getOrDefault(entityId, stage);
    }

    /** A look for a creature the server doesn't know (an Amalgam's worn body, drawn by {@link BlightAmalgam}). */
    static void lend(int entityId, Look look) {
        LOOKS.put(entityId, look);
    }

    /** What a creature wears and whether it is a Hive Lord; {@code grown} how many bodies it started with. */
    public record Form(java.util.List<String> worn, int grown, boolean lord, boolean warden) {}

    private static final Int2ObjectOpenHashMap<Form> FORMS = new Int2ObjectOpenHashMap<>();

    public static void form(com.jams.relicforge.network.BlightFormPacket msg) {
        if (msg.worn().isEmpty() && !msg.lord() && !msg.warden()) FORMS.remove(msg.entityId());
        else FORMS.put(msg.entityId(), new Form(java.util.List.copyOf(msg.worn()), msg.grown(), msg.lord(), msg.warden()));
    }

    public static Form form(int entityId) {
        return FORMS.isEmpty() ? null : FORMS.get(entityId);
    }

    public static void clear() {
        LOOKS.clear();
        ALERTS.clear();
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            LOOKS.remove(event.getEntity().getId());
            ALERTS.remove(event.getEntity().getId());
            FORMS.remove(event.getEntity().getId());
            BlightFacsimile.forget(event.getEntity().getId());
            BlightMangler.forget(event.getEntity().getId());
            BlightAmalgam.forget(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        com.jams.relicforge.client.research.ClientResearch.clear();
        LOOKS.clear();
        ALERTS.clear();
        ClientHush.clear();
        FORMS.clear();
        BlightAmalgam.clear();
        BlightTextures.clear();
        BlightMangler.clear();
        BlightFacsimile.clear();
    }
}
