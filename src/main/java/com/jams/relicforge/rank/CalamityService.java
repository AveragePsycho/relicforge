package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.rank.Calamities;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unleashing a Mythic relic's calamity (rf124): its own key (Unleash, B by default) on the selected
 * relic. It costs {@link RankRules#CALAMITY_COST} of the relic's resource pool, rests
 * {@link RankRules#restSeconds} from the unleash, and when it ends every relic its caster holds burns
 * out for {@link RankRules#burnoutSeconds} (Domain Expansion's burnout, reused). Players only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CalamityService {
    private CalamityService() {}

    private static final Map<String, CalamityHandler> HANDLERS = new ConcurrentHashMap<>();
    /** Calamities under way: (player, relic seed). One at a time per player. */
    private static final Set<UUID> RUNNING = ConcurrentHashMap.newKeySet();
    /** Calamities a Mythic sundry let loose: nobody chose them, so they end without the burnout. */
    private static final Set<UUID> LOOSE = ConcurrentHashMap.newKeySet();
    /** Where each player's rests are kept (persistent data, copied across death). */
    private static final String REST_KEY = "relicforge_calamity_rest";

    static {
        register(com.jams.relicforge.core.rank.WorldStopCalamity.ID, WorldStop.HANDLER);
        register(com.jams.relicforge.core.rank.StarfallCalamity.ID, Starfall.HANDLER);
        register(com.jams.relicforge.core.rank.ArmouryCalamity.ID, Armoury.HANDLER);
        // rf125
        register(com.jams.relicforge.core.rank.SingularityCalamity.ID, Singularity.HANDLER);
        register(com.jams.relicforge.core.rank.UnboundCalamity.ID, Unbound.HANDLER);
        register(com.jams.relicforge.core.rank.PantheonCalamity.ID, Pantheon.HANDLER);
        register(com.jams.relicforge.core.rank.BlightCalamity.ID, Blight.HANDLER); // rf126
        register(com.jams.relicforge.core.rank.SecondSkyCalamity.ID, SecondSky.HANDLER);
        register(com.jams.relicforge.core.rank.UndoingCalamity.ID, Undoing.HANDLER); // rf127
        register(com.jams.relicforge.core.rank.BehemothCalamity.ID, Behemoth.HANDLER);
    }

    public static void register(String kind, CalamityHandler handler) {
        HANDLERS.put(kind, handler);
    }

    public static void unleash(ServerPlayer player, SpatialCore core, int slot) {
        RelicGenome g = core.genome(slot);
        CastProfile profile = core.profile(slot);
        if (g == null || profile == null) {
            bar(player, Component.translatable("message.relicforge.empty_slot", com.jams.relicforge.core.emblem.Seats.slot(slot) + 1), ChatFormatting.GRAY);
            return;
        }
        Rite calamity = g.rank().calamity();
        CalamityHandler handler = HANDLERS.get(calamity.kind());
        if (calamity.none() && TwinBond.unleash(player, core, slot)) return; // rf127: a twin's bond
        if (calamity.none() || handler == null) {
            bar(player, Component.translatable("message.relicforge.calamity.none", g.name()), ChatFormatting.GRAY);
            return;
        }
        if (RUNNING.contains(player.getUUID())) {
            bar(player, Component.translatable("message.relicforge.calamity.running"), ChatFormatting.GRAY);
            return;
        }
        if (com.jams.relicforge.effect.NullZones.nullified(player)) {
            bar(player, Component.translatable("message.relicforge.nullified"), ChatFormatting.DARK_GRAY);
            return;
        }
        if (com.jams.relicforge.effect.NullZones.silenced(player)) { // rf289
            bar(player, Component.translatable("message.relicforge.silenced"), ChatFormatting.DARK_GRAY);
            return;
        }
        if (SingularMythics.quiet(player.server, g)) {
            bar(player, Component.translatable("message.relicforge.calamity.quiet", Calamities.name(calamity)), ChatFormatting.DARK_PURPLE);
            return;
        }
        long now = player.level().getGameTime();
        long ready = restUntil(player, g.seed());
        if (ready > now) {
            bar(player, Component.translatable("message.relicforge.calamity.resting", Calamities.name(calamity), (ready - now + 19) / 20),
                    ChatFormatting.GRAY);
            return;
        }
        if (core.cooldown(slot) > 0) {
            bar(player, Component.translatable("message.relicforge.cooldown", g.name(),
                    String.format(java.util.Locale.ROOT, "%.1f", core.cooldown(slot) / 20.0)), ChatFormatting.GRAY);
            return;
        }
        ResourcePool pool = core.pool(profile.resource());
        double cost = SpatialCore.max(player, profile.resource()) * RankRules.CALAMITY_COST;
        if (!pool.trySpend(cost)) {
            bar(player, Component.translatable("message.relicforge.not_enough",
                    Component.translatable("resource.relicforge." + profile.resource().name().toLowerCase(java.util.Locale.ROOT))), ChatFormatting.RED);
            return;
        }
        core.markStateDirty();
        com.jams.relicforge.form.FormService.breakForm(player, slot, true);
        com.jams.relicforge.stealth.Vanish.reveal(player, slot);
        CastContext ctx = CastContext.of(player, g, profile, 1.0, false, 0);
        RUNNING.add(player.getUUID());
        boolean started;
        try {
            started = handler.unleash(ctx, calamity);
        } catch (RuntimeException e) {
            RelicForge.LOGGER.error("Calamity {} failed", calamity.kind(), e);
            started = false;
        }
        if (!started) {
            RUNNING.remove(player.getUUID());
            pool.set(pool.current() + cost, SpatialCore.max(player, profile.resource()));
            core.markStateDirty();
            return;
        }
        setRest(player, g.seed(), now + RankRules.restSeconds(g) * 20L);
        announce(player, g, calamity);
    }

    /**
     * Sundries (S11 A): a Mythic sundry used again before it has every use back lets its calamity loose. Nobody chose it,
     * so it costs nothing, skips the rest and ends without the burnout; it doesn't go off where calamities can't (a null zone, silence, one running,
     * a singular Mythic quieted). True if it went off.
     */
    public static boolean unleashLoose(ServerPlayer player, RelicGenome g) {
        Rite calamity = g.rank().calamity();
        CalamityHandler handler = HANDLERS.get(calamity.kind());
        if (calamity.none() || handler == null || RUNNING.contains(player.getUUID())) return false;
        if (com.jams.relicforge.effect.NullZones.nullified(player) || com.jams.relicforge.effect.NullZones.silenced(player)) return false;
        if (SingularMythics.quiet(player.server, g)) return false;
        CastContext ctx = CastContext.of(player, g, CastProfile.of(g, com.jams.relicforge.RelicContent.pool()), 1.0, false, 0);
        RUNNING.add(player.getUUID());
        LOOSE.add(player.getUUID());
        boolean started;
        try {
            started = handler.unleash(ctx, calamity);
        } catch (RuntimeException e) {
            RelicForge.LOGGER.error("Calamity {} failed", calamity.kind(), e);
            started = false;
        }
        if (!started) {
            RUNNING.remove(player.getUUID());
            LOOSE.remove(player.getUUID());
            return false;
        }
        announce(player, g, calamity);
        return true;
    }

    /** A calamity is over: every relic its caster holds burns out (next tick, past any cooldown set this tick). */
    public static void ended(ServerPlayer player, RelicGenome g) {
        RUNNING.remove(player.getUUID());
        if (LOOSE.remove(player.getUUID())) return; // a sundry's: no burnout
        int ticks = RankRules.burnoutSeconds(g) * 20;
        RelicScheduler.later(1, () -> SpatialCore.get(player).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) core.setCooldown(i, Math.max(core.cooldown(i), ticks));
            if (!player.isRemoved()) {
                bar(player, Component.translatable("message.relicforge.calamity.burnout", ticks / 20), ChatFormatting.DARK_RED);
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.PLAYERS, 0.6f, 0.6f);
            }
        }));
    }

    public static boolean running(ServerPlayer player) {
        return RUNNING.contains(player.getUUID());
    }

    private static void announce(ServerPlayer player, RelicGenome g, Rite calamity) {
        Component title = Component.translatable("title.relicforge.calamity").withStyle(ChatFormatting.GOLD);
        Component name = Component.literal(Calamities.name(calamity)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        for (ServerPlayer sp : player.serverLevel().getEntitiesOfClass(ServerPlayer.class, new AABB(player.blockPosition()).inflate(48))) {
            sp.connection.send(new ClientboundSetTitlesAnimationPacket(4, 30, 10));
            sp.connection.send(new ClientboundSetSubtitleTextPacket(name));
            sp.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }

    // --- rests ---------------------------------------------------------------------------------

    /** Every calamity rest is over at once (rf152: /relicforge refill). */
    public static void clearRests(ServerPlayer p) {
        p.getPersistentData().remove(REST_KEY);
    }

    private static long restUntil(ServerPlayer p, long seed) {
        CompoundTag t = p.getPersistentData().getCompound(REST_KEY);
        return t.getLong(Long.toHexString(seed));
    }

    private static void setRest(ServerPlayer p, long seed, long until) {
        CompoundTag t = p.getPersistentData().getCompound(REST_KEY);
        long now = p.level().getGameTime();
        for (String k : Set.copyOf(t.getAllKeys())) if (t.getLong(k) <= now) t.remove(k); // drop rests already over
        t.putLong(Long.toHexString(seed), until);
        p.getPersistentData().put(REST_KEY, t);
    }

    /** Rests survive death (persistent data doesn't copy by itself). */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(REST_KEY)) event.getEntity().getPersistentData().put(REST_KEY, old.getCompound(REST_KEY).copy());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        RUNNING.remove(event.getEntity().getUUID());
        LOOSE.remove(event.getEntity().getUUID());
    }

    static void bar(ServerPlayer p, Component message, ChatFormatting colour) {
        p.displayClientMessage(message.copy().withStyle(colour), true);
    }
}
