package com.jams.relicforge.network;

import com.jams.relicforge.core.secret.Echo;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client (secrets step 9): an Echo to replay where it was done: the site, who stood where (and the skin their
 * head wears), what they did, and whether it's last season's (fainter).
 */
public record EchoPacket(BlockPos site, List<Actor> actors, List<Echo.Act> acts, boolean last) {
    /** A figure: whose head, the skin texture property (value, signature; empty for none), where they stood. */
    public record Actor(UUID id, String name, String skin, String signature, float dx, float dz) {}

    public static void encode(EchoPacket m, FriendlyByteBuf buf) {
        buf.writeBlockPos(m.site);
        buf.writeVarInt(m.actors.size());
        for (Actor a : m.actors) {
            buf.writeUUID(a.id());
            buf.writeUtf(a.name(), 16);
            buf.writeUtf(a.skin(), 32767);
            buf.writeUtf(a.signature(), 32767);
            buf.writeFloat(a.dx());
            buf.writeFloat(a.dz());
        }
        buf.writeVarInt(m.acts.size());
        for (Echo.Act a : m.acts) {
            buf.writeEnum(a.kind());
            buf.writeVarInt(a.actor());
            buf.writeVarIntArray(a.values());
        }
        buf.writeBoolean(m.last);
    }

    public static EchoPacket decode(FriendlyByteBuf buf) {
        BlockPos site = buf.readBlockPos();
        int n = Math.min(buf.readVarInt(), Echo.MOST_ACTORS);
        List<Actor> actors = new ArrayList<>();
        for (int i = 0; i < n; i++)
            actors.add(new Actor(buf.readUUID(), buf.readUtf(16), buf.readUtf(32767), buf.readUtf(32767), buf.readFloat(), buf.readFloat()));
        int k = Math.min(buf.readVarInt(), 64);
        List<Echo.Act> acts = new ArrayList<>();
        for (int i = 0; i < k; i++) acts.add(new Echo.Act(buf.readEnum(Echo.Kind.class), buf.readVarInt(), buf.readVarIntArray(64)));
        return new EchoPacket(site, actors, acts, buf.readBoolean());
    }

    public static void handle(EchoPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.secret.EchoReplay.play(msg));
        ctx.get().setPacketHandled(true);
    }
}
