package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.resource.ResourceSpec;
import com.jams.relicforge.core.resource.ResourceStore;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ResourcesPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Data resources in play (rf238, core.resource.ResourceRules): they tick, fill from what their bearer does, are paid
 * as relics go off, and sync to the HUD. Players only: a creature casting a relic that spends one casts it free, and
 * gains nothing.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Resources {
    private Resources() {}

    private static final int SYNC_INTERVAL = 4;
    private static final Set<String> WARNED = new HashSet<>();
    /** The pool {@link #WARNED} is about: a reload starts the warnings over. */
    private static Object warnedFor;

    /**
     * The resource {@code id} is, or null (an id no entry has: said once a pool in the log, then left alone). Loading
     * refuses entries that name a missing resource (rf246), so this only happens to relics made under an older pool.
     */
    @Nullable
    public static ResourceSpec spec(String id) {
        var pool = RelicContent.pool();
        ResourceSpec s = pool.get(AxisType.RESOURCE, id).map(AxisEntry::resource).filter(r -> !r.isEmpty()).orElse(null);
        if (s == null) {
            if (warnedFor != pool) {
                warnedFor = pool;
                WARNED.clear();
            }
            if (WARNED.add(id)) RelicForge.LOGGER.warn("A relic uses the resource \"{}\", but no resource entry has that id", id);
        }
        return s;
    }

    public static Component name(String id, ResourceSpec spec) {
        Component c = Component.translatableWithFallback(ResourceSpec.langKey(id), spec.displayName(id));
        return spec.color() >= 0 ? c.copy().withStyle(st -> st.withColor(TextColor.fromRgb(spec.color()))) : c;
    }

    /** What {@code p} holds of {@code id} for the relic {@code seed} (NaN when there's no such resource). */
    public static double held(Player p, String id, long seed) {
        ResourceSpec spec = spec(id);
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (spec == null || core == null) return Double.NaN;
        return core.resources().get(ResourceRules.key(id, spec, seed), spec);
    }

    // --- paying -----------------------------------------------------------------------------

    /**
     * Pays the spend effects of {@code genome} that go off on {@code press}: how much stronger the cast is for them
     * (1 for none), or -1 when it can't go off, having said why. With {@code dry} nothing is taken: a check before the
     * relic's own cost (and before a charge, a hold or an aim begins; then {@code press} is null and only the spends
     * every press makes count). A relic one of whose resources overheated can't go off at all.
     */
    public static double pay(ServerPlayer player, SpatialCore core, RelicGenome genome, @Nullable PressRules.Press press, boolean dry) {
        ResourceStore store = core.resources();
        for (String id : ResourceRules.uses(genome, RelicContent.pool())) {
            ResourceSpec spec = spec(id);
            if (spec == null) continue;
            int locked = store.locked(ResourceRules.key(id, spec, genome.seed()));
            if (locked > 0) {
                player.displayClientMessage(Component.translatable("message.relicforge.resource.overheated", name(id, spec),
                        String.format(Locale.ROOT, "%.1f", locked / 20.0)).withStyle(ChatFormatting.RED), true);
                return -1;
            }
        }
        List<EffectSpec> spends = new ArrayList<>();
        var scale = new com.jams.relicforge.core.compose.Scaling.Scale(com.jams.relicforge.core.rank.Transcendence.tier(genome), CastContext.level(player));
        for (EffectSpec e : ResourceRules.spends(com.jams.relicforge.core.compose.Scaling.resolve(EffectPrimitives.payloadEffects(genome), scale))) {
            if (press == null ? !PressRules.gated(e) : PressRules.fires(e, press) && PressRules.paysOn(e, press)) spends.add(e);
        }
        // Everything is checked before anything is taken, so a cast that can't pay its second spend keeps its first.
        java.util.Map<String, Double> wanted = new java.util.LinkedHashMap<>();
        for (EffectSpec e : spends) {
            String id = e.str("resource", "");
            ResourceSpec spec = spec(id);
            if (spec == null) continue;
            String key = ResourceRules.key(id, spec, genome.seed());
            double left = store.get(key, spec) - wanted.getOrDefault(key, 0.0);
            double cost = ResourceRules.cost(e, left);
            if (cost < 0) {
                player.displayClientMessage(Component.translatable("message.relicforge.not_enough", name(id, spec)), true);
                return -1;
            }
            wanted.merge(key, cost, Double::sum);
        }
        if (dry) return 1;
        double power = 1;
        for (EffectSpec e : spends) {
            String id = e.str("resource", "");
            ResourceSpec spec = spec(id);
            if (spec == null) continue;
            String key = ResourceRules.key(id, spec, genome.seed());
            double cost = ResourceRules.cost(e, store.get(key, spec));
            if (cost < 0 || !store.spend(key, spec, cost)) return -1; // checked above: can't happen
            if (ResourceRules.all(e)) power *= ResourceRules.power(cost, e.num("power_per", 0));
            // rf256: it bursts out of the chest in its colour (all of it at once throws a ring).
            if (cost > 0) Visuals.resource(player.serverLevel(), color(spec), PowerCue.RESOURCE_SPEND, chest(player), ResourceRules.all(e) ? 1 : 0);
        }
        if (!spends.isEmpty()) core.markResourcesDirty();
        return Math.min(ResourceRules.MAX_POWER, power);
    }

    // --- gaining ----------------------------------------------------------------------------

    /** The gain effect: the caster gains amount of a resource (for the casting relic, when each relic has its own). */
    public static void gain(CastContext ctx, EffectSpec e) {
        if (!(ctx.caster() instanceof ServerPlayer p)) return;
        String id = e.str("resource", "");
        ResourceSpec spec = spec(id);
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (spec == null || core == null) return;
        add(p, core, id, spec, ResourceRules.key(id, spec, ctx.genome().seed()), e.num("amount", 1));
    }

    /** rf256: when each player last showed a gain, so a flurry of hits doesn't send a cue each. */
    private static final java.util.Map<ServerPlayer, Integer> LAST_GAIN = new java.util.WeakHashMap<>();

    private static int color(ResourceSpec spec) {
        return spec.color() >= 0 ? spec.color() : 0xC8C8D8;
    }

    private static net.minecraft.world.phys.Vec3 chest(Player p) {
        return p.position().add(0, p.getBbHeight() * 0.62, 0);
    }

    private static void add(ServerPlayer p, SpatialCore core, String id, ResourceSpec spec, String key, double amount) {
        double before = core.resources().get(key, spec);
        boolean overheated = core.resources().gain(key, spec, amount);
        double after = core.resources().get(key, spec);
        if (after != before) core.markResourcesDirty();
        if (overheated) {
            p.displayClientMessage(Component.translatable("message.relicforge.resource.overheat", name(id, spec),
                    String.format(Locale.ROOT, "%.0f", spec.overheat())).withStyle(ChatFormatting.GOLD), true);
            Visuals.resource(p.serverLevel(), color(spec), PowerCue.OVERHEAT, chest(p), 0); // rf256: steam, embers, a hiss
            return;
        }
        // rf256: filling up shows. The top flares once; otherwise a few motes, at most every few ticks.
        if (after >= spec.max() - 1e-9 && before < spec.max() - 1e-9) {
            Visuals.resource(p.serverLevel(), color(spec), PowerCue.RESOURCE_FULL, chest(p), 0);
        } else if (after > before && (spec.pips() ? Math.floor(after) > Math.floor(before) : after - before >= 1)) {
            Integer last = LAST_GAIN.get(p);
            if (last == null || p.tickCount - last >= 6 || p.tickCount < last) {
                LAST_GAIN.put(p, p.tickCount);
                Visuals.resource(p.serverLevel(), color(spec), PowerCue.RESOURCE_GAIN, chest(p), 0);
            }
        }
    }

    /** What the player did ({@link ResourceRules#EVENTS}): every resource in use that gains from it does. */
    public static void event(ServerPlayer p, String event) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core == null || core.resourceKeys().isEmpty()) return;
        for (String key : core.resourceKeys()) {
            String id = ResourceRules.idOf(key);
            ResourceSpec spec = spec(id);
            if (spec != null && spec.gain(event) > 0) add(p, core, id, spec, key, spec.gain(event));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0 || event.getEntity().level().isClientSide()) return;
        LivingEntity hurt = event.getEntity();
        if (hurt instanceof ServerPlayer p) event(p, "struck");
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != hurt) event(p, "hit");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != event.getEntity()) event(p, "kill");
    }

    // --- ticking ----------------------------------------------------------------------------

    /** Once a tick: every resource in use regens, fades or vents; the HUD hears of it a few times a second. */
    public static void tick(ServerPlayer player, SpatialCore core) {
        ResourceStore store = core.resources();
        boolean moved = false;
        for (String key : core.resourceKeys()) {
            String id = ResourceRules.idOf(key);
            ResourceSpec spec = spec(id);
            if (spec == null) continue;
            double before = store.get(key, spec);
            moved |= store.tick(key, spec);
            if (store.locked(key) > 0 && player.tickCount % 5 == 0) {
                Visuals.resource(player.serverLevel(), color(spec), PowerCue.VENTING, chest(player), 0); // rf256
            } else if (spec.pips() && Math.floor(store.get(key, spec)) > Math.floor(before)) {
                // rf256: a charge coming back (pips that refill on their own) shows as it does.
                Visuals.resource(player.serverLevel(), color(spec), store.get(key, spec) >= spec.max() - 1e-9
                        ? PowerCue.RESOURCE_FULL : PowerCue.RESOURCE_GAIN, chest(player), 0);
            }
        }
        // rf251: an overheated relic taken out of the core still cools down, rather than staying locked until it's back.
        for (String key : List.copyOf(store.keys())) {
            if (store.locked(key) <= 0 || core.resourceKeys().contains(key)) continue;
            ResourceSpec spec = spec(ResourceRules.idOf(key));
            if (spec != null) moved |= store.tick(key, spec);
        }
        if (moved) core.markResourcesDirty();
        if (player.tickCount % SYNC_INTERVAL == 0 && core.consumeResourcesDirty()) send(player, core);
    }

    public static void send(ServerPlayer player, SpatialCore core) {
        List<ResourcesPacket.Entry> out = new ArrayList<>();
        for (String key : core.resourceKeys()) {
            ResourceSpec spec = spec(ResourceRules.idOf(key));
            if (spec != null) out.add(new ResourcesPacket.Entry(key, (float) core.resources().get(key, spec), core.resources().locked(key)));
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ResourcesPacket(out));
    }

    /** Sets what a player holds (the /relicforge resource command). */
    public static boolean set(ServerPlayer p, String id, double value) {
        ResourceSpec spec = spec(id);
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (spec == null || core == null) return false;
        for (String key : core.resourceKeys()) if (ResourceRules.idOf(key).equals(id)) core.resources().set(key, spec, value);
        if (!spec.perRelic()) core.resources().set(id, spec, value);
        core.markResourcesDirty();
        return true;
    }
}
