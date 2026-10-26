package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Traffic (Nether/End expansion 4.3, step 5; rev 3: a look only, nothing kept). Every trip a player makes between the
 * rooms runs as a pulse along one of that room's Strands, seen by whoever is in the Interstice: bright for a trip someone
 * took, dark for a Facsimile's drag. The server only says which room and which kind; the client picks the Strand.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Traffic {
    private Traffic() {}

    /** Players being dragged this tick (their next trip's pulse is dark). */
    private static final Map<UUID, Long> DRAGGED = new ConcurrentHashMap<>();

    /** A Facsimile is about to drag {@code p} through: the trip's pulse runs dark. */
    public static void dragged(ServerPlayer p) {
        DRAGGED.put(p.getUUID(), p.serverLevel().getGameTime());
    }

    /** The room a dimension is, or null (the End itself, the pocket, the dark between: not rooms the glue holds). */
    @Nullable
    public static Room room(ResourceKey<Level> dim) {
        if (dim.equals(Level.OVERWORLD)) return Room.OVERWORLD;
        if (dim.equals(Level.NETHER)) return Room.PLENUM;
        if (dim.equals(Breaches.ANNEX)) return Room.ANNEX;
        BackroomsLevels.Def d = BackroomsLevels.of(dim);
        if (d == null) return null;
        for (Room r : Room.values()) if (d.id().equals(r.level)) return r;
        return null;
    }

    @SubscribeEvent
    public static void onTrip(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Long at = DRAGGED.remove(p.getUUID());
        boolean dark = at != null && Math.abs(p.serverLevel().getGameTime() - at) <= 2;
        // The room they went into; failing that, the one they left.
        Room r = room(event.getTo());
        if (r == null) r = room(event.getFrom());
        if (r == null) return;
        pulse(p.server.getLevel(Level.END), r, dark, p.getRandom().nextLong());
    }

    /** A pulse along one of {@code room}'s Strands, for everyone in the Interstice. */
    public static void pulse(@Nullable ServerLevel end, Room room, boolean dark, long salt) {
        if (end == null || end.players().isEmpty() || !ServerConfig.intersticeStrands()) return;
        ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(() -> Level.END), new Pulse(room.ordinal(), dark, salt));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        DRAGGED.remove(event.getEntity().getUUID());
    }

    /** Server to client: a pulse on one of a room's Strands. */
    public record Pulse(int room, boolean dark, long salt) {
        public static void encode(Pulse msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.room);
            buf.writeBoolean(msg.dark);
            buf.writeLong(msg.salt);
        }

        public static Pulse decode(FriendlyByteBuf buf) {
            return new Pulse(buf.readVarInt(), buf.readBoolean(), buf.readLong());
        }

        public static void handle(Pulse msg, Supplier<NetworkEvent.Context> ctx) {
            if (msg.room < 0 || msg.room >= Room.values().length) return;
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.jams.relicforge.client.interstice.IntersticeClient.pulse(Room.values()[msg.room], msg.dark, msg.salt));
        }
    }
}
