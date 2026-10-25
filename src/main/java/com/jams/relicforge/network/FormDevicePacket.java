package com.jams.relicforge.network;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Server to client (rf252): a trap written as data (core.conjure.FormSpec) standing on the ground as its own model:
 * caltrops scattered, a bear trap set, a mine of a minefield. SET shows it (re-sent each second with the ticks it has
 * left, so someone arriving later sees it), SPRUNG shows it going off (its "_sprung" model a moment, if it has one),
 * GONE takes it away. The relic rides along so the model takes its colours. P7b: FLY shows a thrown form written as data (a
 * Saw Blade, a Life Ring) flying flat and spinning as its own model, and MOVE (no relic) moves it on each tick.
 */
public record FormDevicePacket(int id, CompoundTag relic, Vec3 at, float yaw, int ticks, byte state) {
    public static final byte SET = 0, SPRUNG = 1, GONE = 2, FLY = 3, MOVE = 4;
    private static final double VIEW_RANGE = 48;
    private static final AtomicInteger NEXT = new AtomicInteger(1);

    public static int nextId() {
        return NEXT.getAndIncrement();
    }

    public static void send(ServerLevel level, int id, RelicGenome g, Vec3 at, float yaw, int ticks, byte state) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(at.x, at.y, at.z, VIEW_RANGE, level.dimension())),
                new FormDevicePacket(id, state == GONE || state == MOVE ? new CompoundTag() : RelicNbt.write(g), at, yaw, ticks, state));
    }

    /** P7b: a flying form's next place and turn (sent each tick, so without the relic). */
    public static void move(ServerLevel level, int id, Vec3 at, float spin, int ticks) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(at.x, at.y, at.z, VIEW_RANGE, level.dimension())),
                new FormDevicePacket(id, new CompoundTag(), at, spin, ticks, MOVE));
    }

    public static void encode(FormDevicePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.id);
        buf.writeNbt(msg.relic);
        buf.writeDouble(msg.at.x);
        buf.writeDouble(msg.at.y);
        buf.writeDouble(msg.at.z);
        buf.writeFloat(msg.yaw);
        buf.writeVarInt(msg.ticks);
        buf.writeByte(msg.state);
    }

    public static FormDevicePacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        CompoundTag relic = buf.readNbt();
        Vec3 at = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return new FormDevicePacket(id, relic == null ? new CompoundTag() : relic, at, buf.readFloat(), buf.readVarInt(), buf.readByte());
    }

    public static void handle(FormDevicePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.FormDevices.receive(msg));
    }
}
