package com.jams.relicforge.flight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.flight.FlightMotion;
import com.jams.relicforge.core.flight.FlightStyle;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.network.FlightPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * True Flight on the server (rf98). The client flies the player ({@code client.BoonInput}); the server
 * says who is up so everyone else draws their wings, charges Stamina each tick and for each wingbeat,
 * forgives the fall while it's paid for, and lands the flier when they touch down, swim, mount
 * something or run dry.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FlightService {
    private FlightService() {}

    /** The client asks to take off: only with the boon on and Stamina for a tick of it. */
    public static void start(ServerPlayer player, SpatialCore core) {
        RoleLoadout.Boon b = core.loadout().boon("flight");
        if (b == null || player.isPassenger() || player.isSpectator()
                || !core.pool(ResourceKind.STAMINA).canAfford(b.profile().costPerSecond() / 20.0)) {
            // Refused: the client already took off, so bring it down.
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), FlightPacket.stop(player.getId()));
            return;
        }
        core.setGliding(false);
        core.setClinging(false);
        core.setFlying(true);
        player.resetFallDistance();
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/flight");
        FlightPacket start = startPacket(player, core);
        if (start == null) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), start);
        sound(player, takeOffSound(FlightStyle.ALL.get(start.style())), 0.9f);
    }

    public static void stop(ServerPlayer player, SpatialCore core) {
        if (!core.flying()) return;
        core.setFlying(false);
        core.markStateDirty();
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), FlightPacket.stop(player.getId()));
    }

    /** A wingbeat: paid for here (or refused), and shown to everyone else. */
    public static void beat(ServerPlayer player, SpatialCore core) {
        if (!core.flying()) return;
        double paid = core.pool(ResourceKind.STAMINA).drain(FlightMotion.BEAT_COST);
        core.markStateDirty();
        if (paid < FlightMotion.BEAT_COST * 0.5) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), FlightPacket.beat(player.getId()));
        RoleLoadout.Boon b = core.loadout().boon("flight");
        RelicGenome g = b == null ? null : core.genome(b.slot());
        FlightStyle style = g == null ? FlightStyle.WINGS : FlightStyle.of(g.elements());
        if (style.winged()) sound(player, SoundEvents.ENDER_DRAGON_FLAP, 0.45f);
    }

    /** Each tick from {@code role.BoonService}: Stamina while up, and landing. */
    public static void tick(ServerPlayer player, SpatialCore core) {
        if (!core.flying()) return;
        core.tickFlight();
        RoleLoadout.Boon b = core.loadout().boon("flight");
        boolean landed = (player.onGround() && core.flightTicks() > FlightMotion.LAND_GRACE) || player.isInWater()
                || player.isInLava() || player.isPassenger() || player.isFallFlying() || player.isSpectator() || !player.isAlive();
        if (b == null || landed || !core.pool(ResourceKind.STAMINA).trySpend(b.profile().costPerSecond() / 20.0)) {
            stop(player, core);
            return;
        }
        player.resetFallDistance(); // only once this tick is paid for
    }

    @Nullable
    private static FlightPacket startPacket(ServerPlayer player, SpatialCore core) {
        RoleLoadout.Boon b = core.loadout().boon("flight");
        RelicGenome g = b == null ? null : core.genome(b.slot());
        if (g == null) return null;
        return new FlightPacket(player.getId(), FlightPacket.START, FlightStyle.ALL.indexOf(FlightStyle.of(g.elements())), g.seed(),
                g.rarity().ordinal(), g.elements());
    }

    private static SoundEvent takeOffSound(FlightStyle s) {
        return switch (s) {
            case WINGS, SOAR -> SoundEvents.ENDER_DRAGON_FLAP;
            case HOVER -> SoundEvents.ILLUSIONER_PREPARE_MIRROR;
        };
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume,
                0.9f + player.getRandom().nextFloat() * 0.25f);
    }

    // --- watchers ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer flier) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        SpatialCore.get(flier).ifPresent(core -> {
            if (!core.flying()) return;
            FlightPacket start = startPacket(flier, core);
            if (start != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), start);
        });
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> stop(p, core));
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> stop(p, core));
    }
}
