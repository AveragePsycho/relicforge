package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: a creature's support state (barrier shell and buff tablets), with what just happened
 * to it so the client can animate it. Sent to the creature and everyone tracking it.
 *
 * @param event    what happened (STATE when nothing in particular did)
 * @param from     RAISE and STATE: where the plates or tablets are thrown from (the giver's hand),
 *                 or the bearer's own position when it raised them itself; HIT and BREAK: the
 *                 direction of the blow (bearer toward attacker), zero for none
 * @param element  the barrier's element (its material)
 * @param seed     the barrier's seed (the turn of its plates)
 * @param fraction the barrier's strength left, 0 for none
 * @param buffs    the buffs to show as tablets
 */
public record SupportPacket(int entityId, Event event, Vec3 from, String element, long seed, float fraction, int ticksLeft,
                            List<Buff> buffs) {

    public enum Event { STATE, RAISE, HIT, BREAK, FADE }

    /** One buff tablet: the glyph carved on it, the element it's made of, and how long it has left. */
    public record Buff(String glyph, String element, int ticksLeft) {}

    private static final Event[] EVENTS = Event.values();
    private static final int MAX_BUFFS = 8;

    public static void encode(SupportPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.event.ordinal());
        buf.writeDouble(msg.from.x);
        buf.writeDouble(msg.from.y);
        buf.writeDouble(msg.from.z);
        buf.writeUtf(msg.element, 32);
        buf.writeLong(msg.seed);
        buf.writeFloat(msg.fraction);
        buf.writeVarInt(msg.ticksLeft);
        int n = Math.min(MAX_BUFFS, msg.buffs.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            Buff b = msg.buffs.get(i);
            buf.writeUtf(b.glyph(), 32);
            buf.writeUtf(b.element(), 32);
            buf.writeVarInt(b.ticksLeft());
        }
    }

    public static SupportPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        Event event = EVENTS[Math.floorMod(buf.readByte(), EVENTS.length)];
        Vec3 from = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        String element = buf.readUtf(32);
        long seed = buf.readLong();
        float fraction = buf.readFloat();
        int ticks = buf.readVarInt();
        int n = Math.min(MAX_BUFFS, buf.readVarInt());
        List<Buff> buffs = new ArrayList<>(n);
        for (int i = 0; i < n; i++) buffs.add(new Buff(buf.readUtf(32), buf.readUtf(32), buf.readVarInt()));
        return new SupportPacket(id, event, from, element, seed, fraction, ticks, buffs);
    }

    public static void handle(SupportPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.Shells.accept(msg));
    }
}
