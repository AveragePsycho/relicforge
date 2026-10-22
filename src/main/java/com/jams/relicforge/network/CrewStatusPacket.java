package com.jams.relicforge.network;

import com.jams.relicforge.core.ui.StackEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client (Crews, G6A/G7A), four times a second: each online Crew-mate's bars and up to four lasting status
 * cells for the Crew frames, where they are for the edge pips ({@code placed} false in the Backrooms: you find each
 * other there by sound and sight), and whether they're down and being picked up.
 */
public record CrewStatusPacket(List<Status> members) {
    /**
     * @param dim        their dimension's id
     * @param downed     ticks before they bleed out (0: standing)
     * @param revive     how far a pick-up has got, 0 to 1
     */
    public record Status(UUID id, int entityId, float health, float maxHealth, float mana, float maxMana, float stamina, float maxStamina,
                         int level, String dim, boolean placed, double x, double y, double z, int downed, float revive, List<StackEntry> cells) {}

    private static final int MAX = 16, CELLS = 4;

    public static void encode(CrewStatusPacket msg, FriendlyByteBuf buf) {
        int n = Math.min(MAX, msg.members.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            Status s = msg.members.get(i);
            buf.writeUUID(s.id);
            buf.writeVarInt(s.entityId);
            buf.writeFloat(s.health);
            buf.writeFloat(s.maxHealth);
            buf.writeFloat(s.mana);
            buf.writeFloat(s.maxMana);
            buf.writeFloat(s.stamina);
            buf.writeFloat(s.maxStamina);
            buf.writeVarInt(s.level);
            buf.writeUtf(s.dim, 128);
            buf.writeBoolean(s.placed);
            if (s.placed) {
                buf.writeDouble(s.x);
                buf.writeDouble(s.y);
                buf.writeDouble(s.z);
            }
            buf.writeVarInt(s.downed);
            buf.writeFloat(s.revive);
            int c = Math.min(CELLS, s.cells.size());
            buf.writeVarInt(c);
            for (int k = 0; k < c; k++) StackSyncPacket.write(buf, s.cells.get(k));
        }
    }

    public static CrewStatusPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(MAX, buf.readVarInt());
        List<Status> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID id = buf.readUUID();
            int entityId = buf.readVarInt();
            float h = buf.readFloat(), mh = buf.readFloat(), m = buf.readFloat(), mm = buf.readFloat(), s = buf.readFloat(), ms = buf.readFloat();
            int level = buf.readVarInt();
            String dim = buf.readUtf(128);
            boolean placed = buf.readBoolean();
            double x = 0, y = 0, z = 0;
            if (placed) {
                x = buf.readDouble();
                y = buf.readDouble();
                z = buf.readDouble();
            }
            int downed = buf.readVarInt();
            float revive = buf.readFloat();
            int c = Math.min(CELLS, buf.readVarInt());
            List<StackEntry> cells = new ArrayList<>(c);
            for (int k = 0; k < c; k++) cells.add(StackSyncPacket.read(buf));
            out.add(new Status(id, entityId, h, mh, m, mm, s, ms, level, dim, placed, x, y, z, downed, revive, cells));
        }
        return new CrewStatusPacket(out);
    }

    public static void handle(CrewStatusPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.crew.ClientCrew.status(msg));
    }
}
