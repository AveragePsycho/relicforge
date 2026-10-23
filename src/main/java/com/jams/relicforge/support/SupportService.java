package com.jams.relicforge.support;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.support.SupportRules;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.core.visual.ShellShape;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SupportPacket;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Support powers on the server: who a support power lands on (the ally you're looking at, see
 * {@link Allies#lookedAt}), barrier shells that soak damage, and the buffs relics hand out, which are
 * shown as tablets circling their bearer. Rules and numbers in {@link SupportRules}; the client side
 * is {@code client/vfx/Shells}.
 *
 * <p>Barriers live in memory only: they last seconds, so a restart simply drops them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SupportService {
    private SupportService() {}

    private static final class State {
        /** In the bearer's vanilla health points. */
        SupportRules.Barrier barrier;
        String element = "";
        long seed;
        /** Buffs by effect id, oldest first. */
        final Map<String, Buff> buffs = new LinkedHashMap<>();

        boolean empty(long now) {
            return (barrier == null || !barrier.up(now)) && buffs.isEmpty();
        }
    }

    private record Buff(MobEffect effect, String element, long until) {}

    private static final Map<LivingEntity, State> STATES = new WeakHashMap<>();
    /** Who each caster's support went to this tick, so every part of one firing agrees. */
    private static final Map<UUID, Focus> FOCUS = new HashMap<>();

    private record Focus(long tick, int seed, @Nullable LivingEntity ally) {}

    // --- who it lands on -----------------------------------------------------------------------

    /**
     * Who a firing's support lands on: the ally the caster is looking at, or the caster. Worked out once
     * per caster and tick. Echoes, afterimages and chained hits keep it on the caster.
     */
    public static LivingEntity focus(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        if (ctx.fromAfar() || ctx.depth() > 0 || ctx.echo()) return caster;
        long now = ctx.level().getGameTime();
        int seed = Long.hashCode(ctx.genome().seed());
        Focus f = FOCUS.get(caster.getUUID());
        if (f == null || f.tick() != now || f.seed() != seed) {
            f = new Focus(now, seed, Allies.lookedAt(caster));
            FOCUS.put(caster.getUUID(), f);
        }
        return f.ally() != null && f.ally().isAlive() ? f.ally() : caster;
    }

    /**
     * Everyone a "lands on you" support payload reaches: the focus, and for centred and zone powers
     * (auras, domains, rain) the caster's allies around the caster as well.
     */
    public static List<LivingEntity> recipients(CastContext ctx) {
        LivingEntity focus = focus(ctx);
        List<LivingEntity> out = new ArrayList<>();
        out.add(focus);
        if (spreads(ctx.genome())) {
            for (LivingEntity e : Allies.near(ctx.caster(), ctx.caster().position(), SupportRules.AREA_ALLY_RADIUS)) {
                if (!out.contains(e)) out.add(e);
            }
        }
        return out;
    }

    private static boolean spreads(RelicGenome g) {
        return RelicContent.pool().get(AxisType.DELIVERY, g.delivery())
                .map(e -> e.provides().contains("centered") || e.provides().contains("zone")).orElse(false);
    }

    /** Where a gift to {@code bearer} is thrown from: the caster's hand, or the bearer itself. */
    private static Vec3 giver(CastContext ctx, LivingEntity bearer) {
        return bearer == ctx.caster() ? bearer.position() : ctx.hand();
    }

    // --- barriers ------------------------------------------------------------------------------

    /**
     * Raises (or renews) a barrier worth {@code variantPoints} on {@code bearer} for {@code ticks}, made
     * of the relic's element.
     */
    public static void barrier(CastContext ctx, LivingEntity bearer, double variantPoints, int ticks) {
        if (variantPoints <= 0 || ticks <= 0 || !bearer.isAlive()) return;
        long now = bearer.level().getGameTime();
        State s = STATES.computeIfAbsent(bearer, k -> new State());
        SupportRules.Barrier before = s.barrier != null && s.barrier.up(now) ? s.barrier : null;
        double points = VariantHealth.toVanilla(bearer, variantPoints);
        SupportRules.Barrier after = SupportRules.raise(before, points, now + ticks, now);
        boolean grew = before == null || after.points() > before.points() + 1e-6 || after.capacity() != before.capacity();
        s.barrier = after;
        if (before == null || after.capacity() != before.capacity()) {
            RelicGenome g = ctx.genome();
            s.element = g.elements().isEmpty() ? "" : g.elements().get(0);
            s.seed = g.seed() ^ bearer.getUUID().getLeastSignificantBits();
        }
        send(bearer, s, grew ? SupportPacket.Event.RAISE : SupportPacket.Event.STATE, giver(ctx, bearer));
    }

    /** A breach (effect.Wounds) cracks {@code share} of a barrier away. Returns whether there was one up. */
    public static boolean crack(LivingEntity e, double share) {
        State s = STATES.get(e);
        long now = e.level().getGameTime();
        if (s == null || s.barrier == null || !s.barrier.up(now)) return false;
        s.barrier = new SupportRules.Barrier(s.barrier.points() * Math.max(0, 1 - share), s.barrier.capacity(), s.barrier.until());
        send(e, s, SupportPacket.Event.STATE, e.position());
        return true;
    }

    public static boolean hasBarrier(LivingEntity e) {
        State s = STATES.get(e);
        return s != null && s.barrier != null && s.barrier.up(e.level().getGameTime());
    }

    /** The barrier's row in the stack display, or null. */
    @Nullable
    public static StackEntry stackEntry(LivingEntity e) {
        State s = STATES.get(e);
        long now = e.level().getGameTime();
        if (s == null || s.barrier == null || !s.barrier.up(now)) return null;
        int tenths = Math.max(1, (int) Math.ceil(s.barrier.fraction() * 10 - 1e-9));
        int colour = ShellShape.material(s.element).rgb();
        return new StackEntry(StackEntry.Kind.BARRIER, 0, "shell", "", colour, tenths, 10, 0, (int) (s.barrier.until() - now), false);
    }

    /** Barriers soak what's left of a blow after armour and absorption. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || event.getAmount() <= 0) return;
        State s = STATES.get(e);
        long now = e.level().getGameTime();
        if (s == null || s.barrier == null || !s.barrier.up(now)) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        SupportRules.Soak soak = SupportRules.soak(s.barrier, event.getAmount());
        s.barrier = soak.after();
        event.setAmount((float) soak.through());
        Vec3 dir = Vec3.ZERO;
        Vec3 at = source.getSourcePosition();
        if (at != null) {
            Vec3 d = at.subtract(e.getBoundingBox().getCenter());
            if (d.lengthSqr() > 1e-4) dir = d.normalize();
        }
        if (soak.broke()) s.barrier = null;
        send(e, s, soak.broke() ? SupportPacket.Event.BREAK : SupportPacket.Event.HIT, dir);
    }

    // --- buffs ---------------------------------------------------------------------------------

    /** A relic gave {@code bearer} a helpful effect for {@code ticks}: show it as a tablet. */
    public static void buff(CastContext ctx, LivingEntity bearer, MobEffect effect, int ticks) {
        if (!effect.isBeneficial() || effect == MobEffects.INVISIBILITY || ticks <= 0) return; // a tablet would give the hidden away
        var key = ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (key == null) return;
        State s = STATES.computeIfAbsent(bearer, k -> new State());
        RelicGenome g = ctx.genome();
        String element = g.elements().isEmpty() ? "" : g.elements().get(0);
        long until = bearer.level().getGameTime() + ticks;
        Buff old = s.buffs.remove(key.toString());
        boolean fresh = old == null;
        s.buffs.put(key.toString(), new Buff(effect, element, Math.max(until, old == null ? 0 : old.until())));
        // Renewing a buff already shown changes nothing drawn; its end is tracked here.
        if (fresh) send(bearer, s, SupportPacket.Event.STATE, giver(ctx, bearer));
    }

    // --- upkeep and sync -----------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STATES.isEmpty()) return;
        List<LivingEntity> gone = new ArrayList<>();
        for (Map.Entry<LivingEntity, State> en : new ArrayList<>(STATES.entrySet())) {
            LivingEntity e = en.getKey();
            State s = en.getValue();
            if (e.isRemoved() || !e.isAlive()) {
                // A dying bearer's shell falls off rather than vanishing.
                if (!e.isRemoved() && s.barrier != null) send(e, s, SupportPacket.Event.FADE, e.position());
                gone.add(e);
                continue;
            }
            long now = e.level().getGameTime();
            if (s.barrier != null && !s.barrier.up(now)) {
                s.barrier = null;
                send(e, s, SupportPacket.Event.FADE, e.position());
            }
            if (e.tickCount % 10 == 0 && !s.buffs.isEmpty()) {
                boolean changed = false;
                for (Iterator<Buff> it = s.buffs.values().iterator(); it.hasNext(); ) {
                    Buff b = it.next();
                    if (now >= b.until() || !e.hasEffect(b.effect())) {
                        it.remove();
                        changed = true;
                    }
                }
                if (changed) send(e, s, SupportPacket.Event.STATE, e.position());
            }
            if (s.empty(now)) gone.add(e);
        }
        gone.forEach(STATES::remove);
        if (event.getServer().getTickCount() % 200 == 0) {
            long now = event.getServer().overworld().getGameTime();
            FOCUS.values().removeIf(f -> now - f.tick() > 20);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof LivingEntity e) || !(event.getEntity() instanceof ServerPlayer player)) return;
        State s = STATES.get(e);
        if (s == null || s.empty(e.level().getGameTime())) return;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet(e, s, SupportPacket.Event.STATE, e.position()));
    }

    /** The client forgets everything on a dimension change; tell the player what they still carry. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State s = STATES.get(player);
        if (s == null || s.empty(player.level().getGameTime())) return;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet(player, s, SupportPacket.Event.STATE, player.position()));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        STATES.clear();
        FOCUS.clear();
    }

    private static void send(LivingEntity e, State s, SupportPacket.Event event, Vec3 from) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), packet(e, s, event, from));
    }

    private static SupportPacket packet(LivingEntity e, State s, SupportPacket.Event event, Vec3 from) {
        long now = e.level().getGameTime();
        boolean up = s.barrier != null && s.barrier.up(now);
        List<SupportPacket.Buff> buffs = new ArrayList<>();
        List<Map.Entry<String, Buff>> all = new ArrayList<>(s.buffs.entrySet());
        // The newest few, if a creature somehow carries more than fit around it.
        for (int i = Math.max(0, all.size() - ShellShape.MAX_TABLETS); i < all.size(); i++) {
            Buff b = all.get(i).getValue();
            buffs.add(new SupportPacket.Buff(ShellShape.glyph(all.get(i).getKey()), b.element(), (int) Math.max(0, b.until() - now)));
        }
        return new SupportPacket(e.getId(), event, from, s.element, s.seed, up ? (float) s.barrier.fraction() : 0f,
                up ? (int) (s.barrier.until() - now) : 0, buffs);
    }
}
