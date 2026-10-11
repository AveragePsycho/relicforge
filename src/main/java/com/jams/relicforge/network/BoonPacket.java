package com.jams.relicforge.network;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * A movement boon used on the client (which moves the player): the server charges its Stamina and
 * forgives the fall. Gliding and clinging are switched on and off and burn Stamina each tick on the
 * server ({@code role.BoonService}). The server only charges for boons the player actually has on.
 */
public record BoonPacket(Action action, float dx, float dy, float dz) {
    public enum Action { DOUBLE_JUMP, DASH, GLIDE_START, GLIDE_STOP, CLING_START, CLING_STOP, KICK, FLIGHT_START, FLIGHT_STOP, BEAT }

    /** No direction (jumps, stops). */
    public BoonPacket(Action action) {
        this(action, 0, 0, 0);
    }

    /** With a direction for the visuals: the dash, the kick-off, the wall's normal. */
    public BoonPacket(Action action, Vec3 dir) {
        this(action, (float) dir.x, (float) dir.y, (float) dir.z);
    }

    public static void encode(BoonPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.action);
        buf.writeFloat(msg.dx);
        buf.writeFloat(msg.dy);
        buf.writeFloat(msg.dz);
    }

    public static BoonPacket decode(FriendlyByteBuf buf) {
        return new BoonPacket(buf.readEnum(Action.class), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    private Vec3 dir() {
        Vec3 d = new Vec3(dx, dy, dz);
        if (!Double.isFinite(d.lengthSqr())) return Vec3.ZERO;
        return d.lengthSqr() > 4 ? d.normalize() : d; // only ever a direction: never trust a long one
    }

    public static void handle(BoonPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        SpatialCore.get(player).ifPresent(core -> {
            RoleLoadout l = core.loadout();
            switch (msg.action) {
                case DOUBLE_JUMP -> {
                    if (spend(player, core, l.boon("double_jump"))) {
                        show(player, core, l.boon("double_jump"), BoonCue.DOUBLE_JUMP, Vec3.ZERO);
                        com.jams.relicforge.artifact.ArtifactRules.fire(player, "boon_used", null, null);
                    }
                }
                case DASH -> {
                    if (spend(player, core, l.boon("dash"))) {
                        show(player, core, l.boon("dash"), BoonCue.DASH, msg.dir());
                        com.jams.relicforge.artifact.ArtifactRules.fire(player, "boon_used", null, null);
                        com.jams.relicforge.artifact.ArtifactRules.fire(player, "dodge", null, null);
                        com.jams.relicforge.role.ReactiveService.dodged(player, null);
                    }
                }
                // Starting is free; each tick of it is paid for (and only then forgives the fall) in BoonService.
                case GLIDE_START -> {
                    if (sustainable(core, l.boon("glide"))) {
                        core.setGliding(true);
                        core.setClinging(false);
                    }
                }
                case CLING_START -> {
                    if (sustainable(core, l.boon("wall_cling"))) {
                        core.setClingNormal(msg.dir());
                        core.setClinging(true);
                        core.setGliding(false);
                    }
                }
                case GLIDE_STOP -> core.setGliding(false);
                case CLING_STOP -> core.setClinging(false);
                // True Flight (rf98): flight.FlightService checks, charges and tells everyone else.
                case FLIGHT_START -> com.jams.relicforge.flight.FlightService.start(player, core);
                case FLIGHT_STOP -> com.jams.relicforge.flight.FlightService.stop(player, core);
                case BEAT -> com.jams.relicforge.flight.FlightService.beat(player, core);
                case KICK -> {
                    if (core.clinging()) show(player, core, l.boon("wall_cling"), BoonCue.KICK, msg.dir());
                    core.setClinging(false);
                }
            }
        });
    }

    private static boolean sustainable(SpatialCore core, RoleLoadout.Boon boon) {
        return boon != null && core.pool(ResourceKind.STAMINA).canAfford(boon.profile().costPerSecond() / 20.0);
    }

    /** Shows a movement boon to everyone nearby but the mover, whose client drew it already. */
    private static void show(ServerPlayer player, SpatialCore core, RoleLoadout.Boon boon, BoonCue cue, Vec3 dir) {
        if (boon == null || player.isInvisible()) return;
        RelicGenome g = core.genome(boon.slot());
        if (g != null) Visuals.boon(player.serverLevel(), g, cue, player.position(), dir, (float) boon.magnitude(), player);
    }

    /**
     * Takes what a per-use boon costs (or what's left: the client checked first, a few ticks behind).
     * Returns whether it was paid for well enough to count.
     */
    private static boolean spend(ServerPlayer player, SpatialCore core, RoleLoadout.Boon boon) {
        if (boon == null) return false;
        double cost = boon.profile().useCost();
        double paid = core.pool(ResourceKind.STAMINA).drain(cost);
        core.markStateDirty();
        if (paid < cost * 0.5) return false; // a jump that couldn't be paid for doesn't save you
        player.resetFallDistance();
        return true;
    }
}
