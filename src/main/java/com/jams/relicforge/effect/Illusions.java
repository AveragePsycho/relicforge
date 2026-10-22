package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.RelicLook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.ProcTheme;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.network.ImagesPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.RevealPacket;
import com.jams.relicforge.network.ScryPacket;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Senses and illusions in play (rf225, core.compose.IllusionRules). Players only.
 * <ul>
 *   <li>reveal: the client is told what to outline and for how long (client.SenseRenderer draws it beside ore and
 *   life sense);</li>
 *   <li>scry: the client's view moves into the creature hit (client.form.ClientScry), which also ends it;</li>
 *   <li>decoy: a Doppelganger made a decoy, which the creatures hunting you are lured onto (effect.Allegiance);</li>
 *   <li>images: kept here in memory, drawn by client.form.ClientImages; a blow at you may strike one instead.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Illusions {
    private Illusions() {}

    @Nullable
    private static ServerPlayer player(CastContext ctx) {
        return ctx.caster() instanceof ServerPlayer p && ctx.player() == p ? p : null;
    }

    private static int color(CastContext ctx) {
        var g = ctx.genome();
        return VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    // --- reveal ------------------------------------------------------------------------------------

    public static void reveal(CastContext ctx, EffectSpec e, int ticks) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        String what = IllusionRules.what(e);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new RevealPacket(what, (float) IllusionRules.radius(e),
                Math.max(20, ticks), what.equals("blocks") ? IllusionRules.blocks(e) : List.of(), color(ctx)));
        // rf270: a held reveal (a Hive Sight helmet, every few seconds) refreshes quietly, without the pulse.
        if (!Boolean.TRUE.equals(e.params().get(com.jams.relicforge.core.role.DataBoons.HELD_FLAG))) {
            Visuals.cue(ctx, PowerCue.REVEAL, p.getEyePosition(), p.getEyePosition(), (float) IllusionRules.radius(e), 0);
        }
        // rf258: what you're seeing through walls, and for how long, on your stack row.
        Statuses.show(ctx, p, com.jams.relicforge.core.ui.LastingStatus.REVEAL, Math.max(20, ticks), null,
                com.jams.relicforge.core.ui.LastingStatus.revealArg(what));
    }

    /**
     * Marks single creatures for one player alone (rf495): they sense them through walls for {@code ticks}, in the same
     * look as a reveal (client.SenseRenderer), where the vanilla glow would have lit them for everyone. {@code color} tints
     * them (0: their own colours).
     */
    public static void mark(ServerPlayer p, java.util.Collection<? extends net.minecraft.world.entity.Entity> marked, int ticks,
                            int color) {
        if (marked.isEmpty()) return;
        List<String> ids = new java.util.ArrayList<>();
        for (var e : marked) ids.add(Integer.toString(e.getId()));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new RevealPacket("marked", 0, Math.max(20, ticks), ids, color));
    }

    // --- scry --------------------------------------------------------------------------------------

    public static void scry(CastContext ctx, @Nullable LivingEntity target, int ticks) {
        ServerPlayer p = player(ctx);
        if (p == null || target == null || target == p || !target.isAlive()) return;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new ScryPacket(target.getId(), Math.max(20, ticks)));
        Visuals.cue(ctx, PowerCue.SCRY, p.getEyePosition(), target.getEyePosition(), 0, 0);
        RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    // --- decoy -------------------------------------------------------------------------------------

    public static void decoy(CastContext ctx, EffectSpec e, Vec3 at, int ticks) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        ServerLevel level = ctx.level();
        int count = Math.max(1, Math.min(IllusionRules.MAX_DECOY_COUNT, e.integer("count", 1)));
        // A few at a time: the oldest go for new ones.
        List<Doppelganger> mine = level.getEntitiesOfClass(Doppelganger.class, p.getBoundingBox().inflate(96),
                d -> d.decoy() && d.ownerId().map(p.getUUID()::equals).orElse(false));
        mine.sort(Comparator.comparingInt(d -> -d.tickCount));
        for (int i = 0; i < mine.size() + count - IllusionRules.decoyCap(count); i++) shatter(mine.get(i));

        // rf260: with a count they stand in a ring round where it lands (hall_of_mirrors), the first facing you.
        List<Doppelganger> raised = new java.util.ArrayList<>();
        double yaw = Math.toRadians(p.getYRot());
        for (int i = 0; i < count; i++) {
            double[] o = IllusionRules.decoyOffset(i, count, yaw);
            Doppelganger d = raise(ctx, p, e, at.add(o[0], 0, o[1]), ticks);
            if (d != null) raised.add(d);
        }
        if (raised.isEmpty()) return;

        double r = e.num("radius", 10);
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(r + IllusionRules.DECOY_RING),
                m -> (Allegiance.target(m) == p || m instanceof Enemy && Allegiance.target(m) == null)
                        && !Summons.serves(m, p) && !com.jams.relicforge.support.Allies.of(p, m))) {
            Doppelganger near = raised.stream().min(Comparator.comparingDouble(m::distanceToSqr)).orElseThrow();
            if (m.distanceToSqr(near) <= r * r) Allegiance.lure(m, near, Math.max(20, ticks));
        }
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.1f, count > 1 ? 0.8f : 1.0f);
        if (count > 1) RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.3f);
    }

    /** One double of {@code p}, standing near {@code at}, wearing what they wear: null if none could be made. */
    @Nullable
    private static Doppelganger raise(CastContext ctx, ServerPlayer p, EffectSpec e, Vec3 at, int ticks) {
        ServerLevel level = ctx.level();
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return null;
        Vec3 spot = standing(level, d, at);
        d.moveTo(spot.x, spot.y, spot.z, p.getYRot(), 0);
        d.setYHeadRot(p.getYHeadRot());
        d.setYBodyRot(p.yBodyRot);
        d.bind(p, Math.max(20, ticks), 0);
        d.makeDecoy(e.integer("hits", 1));
        d.getPersistentData().put(LOOK, RelicLook.of(ctx.genome()).save()); // rf256: it breaks in the relic's colours
        // It wears what you wear, for the look of it: it drops none of it (Doppelganger drop chances are 0).
        for (EquipmentSlot s : EquipmentSlot.values()) d.setItemSlot(s, p.getItemBySlot(s).copy());
        var hp = d.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(p.getMaxHealth());
        d.setHealth(p.getHealth());
        d.setCustomName(p.getDisplayName());
        level.addFreshEntity(d);
        Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, ctx.genome(), spot, p.position(), d.getBbHeight(), 1);
        return d;
    }

    /** Where a double can stand near {@code at}: on the ground under it, else {@code at}. */
    private static Vec3 standing(ServerLevel level, LivingEntity e, Vec3 at) {
        var ground = TerrainSpikes.groundAt(level, net.minecraft.core.BlockPos.containing(at));
        Vec3 spot = ground == null ? at : new Vec3(at.x, ground.getY(), at.z);
        return level.noCollision(e.getType().getDimensions().makeBoundingBox(spot)) ? spot : at;
    }

    /** Where a decoy keeps the look of the relic that made it (rf256). */
    private static final String LOOK = "RelicforgeLook";

    private static RelicLook look(Doppelganger d) {
        return d.getPersistentData().contains(LOOK) ? RelicLook.load(d.getPersistentData().getCompound(LOOK))
                : new RelicLook(0, 0, "", List.of());
    }

    /** A blow lands on a decoy that still stands: it wavers like ink. */
    public static void flicker(Doppelganger d) {
        if (!(d.level() instanceof ServerLevel level)) return;
        Vec3 mid = d.getBoundingBox().getCenter();
        Visuals.cue(level, look(d), PowerCue.PROC, mid, mid, d.getBbWidth(), ProcTheme.SHADOW.ordinal());
        RelicSounds.play(level, d.getX(), d.getY(), d.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 1f, 0.8f);
    }

    /** A decoy breaks (struck through, its time up or its caster gone): it comes apart like glass, and is gone. */
    public static void shatter(Doppelganger d) {
        if (d.isRemoved()) return;
        if (d.level() instanceof ServerLevel level) {
            // rf256: the doppelganger's own dissolve (rank.Doppelgangers), in the colours of the relic that made it.
            RelicLook look = look(d);
            Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, look.seed(), look.rarity(), look.delivery(), look.elements(),
                    d.position(), d.position(), d.getBbHeight(), 0);
            RelicSounds.play(level, d.getX(), d.getY(), d.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.6f, 1.5f);
        }
        d.discard();
    }

    // --- images ------------------------------------------------------------------------------------

    private static final class Images {
        int count;
        final long until;
        final RelicLook look;

        Images(int count, long until, RelicLook look) {
            this.count = count;
            this.until = until;
            this.look = look;
        }
    }

    private static final Map<UUID, Images> IMAGES = new HashMap<>();

    public static void images(CastContext ctx, EffectSpec e, int ticks) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        int count = Math.max(1, Math.min(IllusionRules.MAX_IMAGES, e.integer("count", 3)));
        Images im = new Images(count, ctx.level().getGameTime() + Math.max(20, ticks), RelicLook.of(ctx.genome()));
        IMAGES.put(p.getUUID(), im);
        send(p, im);
        Visuals.cue(ctx, PowerCue.IMAGES, p.position(), p.position(), count, 0);
    }

    private static ImagesPacket packet(ServerPlayer p, @Nullable Images im) {
        if (im == null || im.count <= 0) return new ImagesPacket(p.getId(), 0, 0, 0);
        VisualProfile v = VisualProfile.of(im.look.seed(), im.look.elements(), im.look.delivery(), im.look.rarity());
        return new ImagesPacket(p.getId(), im.count, v.primary(), v.highlight());
    }

    private static void send(ServerPlayer p, Images im) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p, im));
    }

    private static void end(ServerPlayer p) {
        if (IMAGES.remove(p.getUUID()) != null) send(p, null);
    }

    /** A blow from a creature or a shot may strike an image instead: it breaks, and the blow is spent. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Images im = IMAGES.get(p.getUUID());
        var source = event.getSource();
        if (im == null || im.count <= 0 || source.getEntity() == null && source.getDirectEntity() == null
                || source.getEntity() == p || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        // A blow that would come to nothing anyway (creative, the frames after a hit) costs no image.
        if (p.isInvulnerableTo(source) || p.getAbilities().invulnerable || p.invulnerableTime > 10) return;
        if (p.getRandom().nextDouble() >= IllusionRules.deflectChance(im.count)) return;
        event.setCanceled(true);
        ServerLevel level = p.serverLevel();
        // The image that breaks is the one nearest the blow, where the client draws it.
        Vec3 from = source.getDirectEntity() != null ? source.getDirectEntity().position() : source.getEntity().position();
        double[] best = null;
        for (int i = 0; i < im.count; i++) {
            double[] o = IllusionRules.imageOffset(i, im.count, level.getGameTime());
            if (best == null || from.distanceToSqr(p.getX() + o[0], p.getY(), p.getZ() + o[1])
                    < from.distanceToSqr(p.getX() + best[0], p.getY(), p.getZ() + best[1])) best = o;
        }
        double x = p.getX() + best[0], z = p.getZ() + best[1];
        // rf256: the image comes apart as a doppelganger does, in the relic's colours.
        Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, im.look.seed(), im.look.rarity(), im.look.delivery(), im.look.elements(),
                new Vec3(x, p.getY(), z), p.position(), p.getBbHeight(), 0);
        if (--im.count <= 0) end(p);
        else send(p, im);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        Images im = IMAGES.get(p.getUUID());
        if (im != null && (im.until <= p.level().getGameTime() || !p.isAlive() || p.isSpectator())) end(p);
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer p && event.getEntity() instanceof ServerPlayer watcher) {
            // Always: a watcher who left range while the images broke still has them drawn until told.
            Images im = IMAGES.get(p.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(p, im));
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
        IMAGES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        IMAGES.clear();
    }
}
