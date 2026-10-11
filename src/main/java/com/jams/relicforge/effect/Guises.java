package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.RelicLook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MobRules;
import com.jams.relicforge.core.ui.LastingStatus;
import com.jams.relicforge.network.GuisePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shapes (rf223, core.compose.MobRules): a player looks like a creature for a while (client.form.ClientGuises draws
 * it in their place, Truesight sees through it) and creatures of its kind, or those it names, leave them be. Strike
 * one of those and the cover is blown: the shape stays, but they come for you again. Their own body, reach and
 * hitbox stay their own; a payload gives a shape its gifts (speed, a status effect) alongside. In memory only:
 * dying, changing dimension or logging out ends it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Guises {
    private Guises() {}

    private static final class Guise {
        final String entity;
        final List<String> ignoredBy;
        final long until;
        final RelicLook look;
        boolean blown;

        Guise(String entity, List<String> ignoredBy, long until, RelicLook look) {
            this.entity = entity;
            this.ignoredBy = ignoredBy;
            this.until = until;
            this.look = look;
        }
    }

    private static final Map<UUID, Guise> GUISES = new HashMap<>();

    /** The shape {@code e} wears, or null. */
    @Nullable
    public static String shape(Entity e) {
        Guise g = GUISES.get(e.getUUID());
        return g == null ? null : g.entity;
    }

    public static void take(CastContext ctx, EffectSpec e, int ticks) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.player() != p) return; // players only
        String id = MobRules.full(e.str("entity", "minecraft:wolf"));
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(id));
        if (type == null || MobRules.NO_SHAPE.contains(id) || !(type.create(p.level()) instanceof LivingEntity)) return;
        Guise old = GUISES.get(p.getUUID());
        long until = p.level().getGameTime() + Math.max(20, ticks);
        Guise g = new Guise(id, MobRules.ignoredBy(e), until, RelicLook.of(ctx.genome()));
        // A fresh cast is a fresh cover; only a channel or toggle renewing the same shape keeps it blown.
        g.blown = ctx.sustained() && old != null && old.entity.equals(id) && old.blown;
        GUISES.put(p.getUUID(), g);
        // rf258: the shape and its time left on your own stack row (and over your head for those near).
        String kind = "#" + type.getDescriptionId();
        Statuses.show(p, SHAPE_KEY, g.blown ? LastingStatus.COVER_BLOWN : LastingStatus.SHAPE, Statuses.colour(ctx.genome()),
                (int) (until - p.level().getGameTime()), (g.blown ? LastingStatus.COVER_BLOWN : LastingStatus.SHAPE).text(kind),
                w -> GUISES.containsKey(w.getUUID()));
        if (!g.blown) shake(p, g);
        if (old == null || !old.entity.equals(id)) {
            send(p, id);
            puff(p.serverLevel(), p, g.look, true);
        }
    }

    private static void send(ServerPlayer p, String id) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new GuisePacket(p.getId(), id));
    }

    /** rf256: ink swallows the body as the shape goes on, and peels away as it comes off (PowerCueVfx, with its sound). */
    private static void puff(ServerLevel level, ServerPlayer p, RelicLook look, boolean takes) {
        Visuals.cue(level, look, PowerCue.SHAPE, p.getBoundingBox().getCenter(), p.position(), p.getBbHeight(), takes ? 1 : 0);
    }

    private static final String SHAPE_KEY = "shape";

    private static void end(ServerPlayer p) {
        Guise g = GUISES.remove(p.getUUID());
        if (g == null) return;
        Statuses.end(p, SHAPE_KEY);
        send(p, "");
        if (p.isAlive()) puff(p.serverLevel(), p, g.look, false);
    }

    /** Whether a creature of {@code mob}'s kind leaves {@code g} be. */
    private static boolean ignores(Guise g, LivingEntity mob) {
        String type = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()));
        List<String> tags = mob.getType().builtInRegistryHolder().tags().map(t -> t.location().toString()).toList();
        return MobRules.ignores(g.ignoredBy, type, tags);
    }

    /** Creatures that leave the shape be stop coming for it. */
    private static void shake(ServerPlayer p, Guise g) {
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> Allegiance.target(m) == p)) {
            if (!ignores(g, m)) continue;
            m.setTarget(null);
            m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            if (m instanceof Warden w) w.clearAnger(p);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        Guise g = GUISES.get(p.getUUID());
        if (g != null && (g.until <= p.level().getGameTime() || !p.isAlive() || p.isSpectator())) end(p);
    }

    @SubscribeEvent
    public static void target(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer p)) return;
        Guise g = GUISES.get(p.getUUID());
        if (g != null && !g.blown && ignores(g, event.getEntity())) event.setCanceled(true);
    }

    /**
     * rf260: an enderman doesn't take the stare of one wearing a shape it lets be (endermask) as a challenge, so it
     * neither screams nor comes for them; the target hook alone would still let it start the stare.
     */
    @SubscribeEvent
    public static void stared(net.minecraftforge.event.entity.living.EnderManAngerEvent event) {
        Guise g = GUISES.get(event.getPlayer().getUUID());
        if (g != null && !g.blown && ignores(g, event.getEntity())) event.setCanceled(true);
    }

    /** Striking one of those that leave you be blows your cover with them. */
    @SubscribeEvent
    public static void struck(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        Guise g = GUISES.get(p.getUUID());
        if (g != null && !g.blown && ignores(g, event.getEntity())) {
            g.blown = true;
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(g.entity));
            if (type != null) Statuses.change(p, SHAPE_KEY, LastingStatus.COVER_BLOWN, LastingStatus.COVER_BLOWN.text("#" + type.getDescriptionId()));
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.relicforge.mobs.cover_blown"), true);
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer p && event.getEntity() instanceof ServerPlayer watcher) {
            // Always: a watcher who left range while the shape ended still has it drawn until told.
            Guise g = GUISES.get(p.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new GuisePacket(p.getId(), g == null ? "" : g.entity));
        }
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p);
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GUISES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        GUISES.clear();
    }
}
