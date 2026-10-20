package com.jams.relicforge.umbral;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.UmbralRite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.umbral.ShadowHold;
import com.jams.relicforge.core.umbral.ShadowHoldPanel;
import com.jams.relicforge.core.umbral.UmbralSpec;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.DominionService;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Umbral in play (core.rite.UmbralRite): living in shadows.
 *
 * <ul>
 *   <li><b>Sink:</b> cast standing somewhere dark enough (the rite's {@code dark} light level, or a nightfall or eclipse
 *       patch) and you sink into your shadow: unseen, quick, dropped by whatever hunts you. Light finds you (step into a
 *       brighter spot), a blow, a swing of your own or the time running out bring you up.</li>
 *   <li><b>Come up:</b> cast again; looking at a creature the dark reaches (connected darkness, up to {@code reach}), you
 *       come up out of its shadow, behind it, and the cast's payloads land on it. The first blow within two seconds of
 *       coming up is an ambush ({@link UmbralSpec#AMBUSH}).</li>
 *   <li><b>The hold</b> (Fabled up, the relic panel's shadow page): stacks, and creatures swallowed whole with a
 *       sneak-cast once they're worn down (or shadow-bound, or your own pet). They rise as servants out of any dark spot
 *       (sneak-cast, or the panel), fight for you as a dominated creature does (rite.DominionService), grow with what they
 *       kill and sink back when their time is up; one that falls sinks back wounded and rests.</li>
 *   <li><b>Eclipse</b> (Mythic): sneak-cast while sunk swallows the light around you; inside it everything is dark, your
 *       foes lose sight of you, and you can stay sunk as long as it lasts.</li>
 * </ul>
 * Sunk players, ambushes, patches and servants live in memory; a servant out when the server stops sinks back the next
 * time its creature is loaded (its hold entry keeps it as it was when it rose, so nothing is lost).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class UmbralService {
    private UmbralService() {}

    /** On the relic stack: the shadow's hold as JSON (core.umbral.ShadowHold). */
    public static final String HOLD = "RelicShadowHold";
    /** On a servant: its owner, relic and key in the hold. */
    private static final String SHADE = "RelicforgeShade";
    /** On a shadow-bound creature: game time until its shadow is pinned. */
    private static final String BOUND = "RelicforgeShadowBound";
    /** A servant's bond boost, never saved (transient). */
    private static final UUID BOND_HEALTH = UUID.fromString("4f1f6a52-7d55-4a43-9a0c-1f2d6c0b5e11");
    private static final UUID BOND_ATTACK = UUID.fromString("9b0b8f7e-3e0e-4c35-8b6c-4e3b1f2e7a22");
    /** Creatures near a nightfall see no further than this; nothing hunts a sunk player from further than this. */
    static final double BLIND_SIGHT = 4, SUNK_NOTICE = 1.5;
    private static final int MAX_PATCHES = 64;

    private record Sunk(long seed, ResourceKey<Level> dimension, long until, int dark) {}

    /** A patch of night: a nightfall where a hit landed, or an eclipse. */
    private record Patch(ResourceKey<Level> dimension, Vec3 at, double radius, long until, UUID owner, boolean eclipse) {
        boolean holds(Level level, Vec3 p) {
            return level.dimension().equals(dimension) && level.getGameTime() < until && p.distanceToSqr(at) <= radius * radius;
        }
    }

    /** A creature out of the hold; {@code until} is when it sinks back (a little before its dominion bond runs out). */
    private record Servant(Mob mob, UUID owner, long seed, String key, long until) {}

    private static final Map<UUID, Sunk> SUNK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> AMBUSH = new ConcurrentHashMap<>();
    /** player|relic to the game time its next eclipse may come. */
    private static final Map<String, Long> ECLIPSE_AT = new ConcurrentHashMap<>();
    private static final List<Patch> PATCHES = new CopyOnWriteArrayList<>();
    private static final Map<UUID, Servant> SERVANTS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            UmbralSpec spec = UmbralSpec.of(rite);
            String action = PressBindings.taken(p, ctx.genome());
            if (action == null) action = sunk(p) ? UmbralRite.EMERGE : UmbralRite.SINK;
            return switch (action) {
                case UmbralRite.EMERGE -> emerge(ctx, p, spec);
                case UmbralRite.ECLIPSE -> {
                    eclipse(ctx, p, spec);
                    yield Targeting.Hit.none();
                }
                case UmbralRite.SWALLOW -> {
                    LivingEntity aimed = aimed(p, UmbralSpec.SWALLOW_RANGE);
                    if (aimed != null) swallow(p, ctx.genome(), spec, aimed);
                    yield Targeting.Hit.none();
                }
                case UmbralRite.RAISE -> {
                    raise(p, ctx.genome(), spec, null, aimedSpot(p, 12));
                    yield Targeting.Hit.none();
                }
                default -> {
                    sink(ctx, p, spec);
                    yield Targeting.Hit.none();
                }
            };
        }

        /**
         * Sinking in the light, coming up behind a creature the dark doesn't reach or with no room behind it, raising a
         * servant where it's bright: refused before it's paid for.
         */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            UmbralSpec spec = UmbralSpec.of(rite);
            ServerLevel level = player.serverLevel();
            if (action == null) action = sunk(player) ? UmbralRite.EMERGE : UmbralRite.SINK;
            return switch (action) {
                case UmbralRite.EMERGE -> {
                    LivingEntity target = aimed(player, spec.reach());
                    if (target == null) yield null; // up where you are
                    if (!connected(level, spec, player.position(), target.position())) {
                        yield Component.translatable("message.relicforge.umbral.unconnected", target.getDisplayName());
                    }
                    yield behind(level, player, target) == null
                            ? Component.translatable("message.relicforge.umbral.no_room", target.getDisplayName()) : null;
                }
                case UmbralRite.RAISE -> {
                    Vec3 at = aimedSpot(player, 12);
                    yield at == null || !dark(level, at, spec.dark())
                            ? Component.translatable("message.relicforge.umbral.raise_dark", spec.dark()) : null;
                }
                case UmbralRite.ECLIPSE, UmbralRite.SWALLOW -> null; // only offered when they'd work
                default -> dark(level, player.position(), spec.dark()) ? null
                        : Component.translatable("message.relicforge.umbral.bright", level.getMaxLocalRawBrightness(player.blockPosition()), spec.dark());
            };
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            UmbralSpec spec = UmbralSpec.of(rite);
            boolean under = sunk(player);
            boolean swallow = false, raise = false;
            if (!under && spec.creatures() > 0) {
                ShadowHold hold = hold(ThrallService.relicStack(player, genome.seed()));
                if (hold.creatures().size() < spec.creatures()) {
                    LivingEntity aimed = aimed(player, UmbralSpec.SWALLOW_RANGE);
                    swallow = aimed != null && takeable(player, spec, aimed);
                }
                raise = hold.next(player.level().getGameTime()) != null;
            }
            boolean eclipse = under && spec.eclipse() && player.level().getGameTime() >= ECLIPSE_AT.getOrDefault(key(player, genome), 0L);
            return UmbralRite.actions(new UmbralRite.Where(under, swallow, raise, eclipse));
        }

        /** A relic that leans into the dark without casting it: a hit swallows the worn-down, or steps you through its shadow. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!trigger.equals(Rite.HIT) || !subject.isAlive()) return;
            UmbralSpec spec = UmbralSpec.of(rite);
            LivingEntity caster = ctx.caster();
            if (caster instanceof ServerPlayer p && spec.creatures() > 0 && takeable(p, spec, subject)) {
                swallow(p, ctx.genome(), spec, subject);
                return;
            }
            if (!dark(ctx.level(), caster.position(), spec.dark())) return;
            if (caster.distanceTo(subject) > spec.reach() || !connected(ctx.level(), spec, caster.position(), subject.position())) return;
            Vec3 from = caster.position();
            Vec3 to = behind(ctx.level(), caster, subject);
            if (to == null) return;
            step(caster, subject, to);
            Visuals.blink(ctx, from, to, 1.0);
            if (caster instanceof ServerPlayer p) AMBUSH.put(p.getUUID(), p.level().getGameTime() + UmbralSpec.AMBUSH_TICKS);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            ItemStack hand = player.getMainHandItem();
            return ShadowHoldPanel.page(hold(stack), UmbralSpec.of(rite), player.level().getGameTime(), stashable(hand));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            UmbralSpec spec = UmbralSpec.of(rite);
            ShadowHold hold = hold(stack);
            ShadowHoldPanel.Change c = ShadowHoldPanel.apply(hold, action);
            if (!c.hold().equals(hold)) setHold(player, stack, c.hold());
            switch (c.verb()) {
                case "stash" -> stash(player, stack, spec);
                case "take" -> take(player, stack, Integer.parseInt(c.arg()));
                case "raise" -> raise(player, genome, spec, c.arg(), dark(player.serverLevel(), player.position(), spec.dark())
                        ? player.position() : aimedSpot(player, 12));
                case "call" -> callBack(player, stack, c.arg());
                case "free" -> free(player, stack, c.arg());
                default -> { }
            }
        }
    };

    // --- the dark --------------------------------------------------------------------------------------------------------

    /** Whether {@code at} is dark enough for a threshold of {@code threshold}: low light, or a nightfall or eclipse. */
    public static boolean dark(Level level, Vec3 at, int threshold) {
        return level.getMaxLocalRawBrightness(BlockPos.containing(at.x, at.y + 0.1, at.z)) <= threshold || patched(level, at);
    }

    private static boolean patched(Level level, Vec3 at) {
        for (Patch p : PATCHES) if (p.holds(level, at)) return true;
        return false;
    }

    /** Whether the dark runs unbroken (one lamp in eight let through) from one spot to another, sampled a block apart. */
    static boolean connected(Level level, UmbralSpec spec, Vec3 from, Vec3 to) {
        int n = Math.max(1, (int) Math.ceil(from.distanceTo(to)));
        int[] lights = new int[n + 1];
        boolean[] patched = new boolean[n + 1];
        for (int i = 0; i <= n; i++) {
            Vec3 at = from.lerp(to, i / (double) n);
            lights[i] = level.getMaxLocalRawBrightness(BlockPos.containing(at.x, at.y + 0.1, at.z));
            patched[i] = patched(level, at);
        }
        return spec.connected(lights, patched);
    }

    // --- sinking and coming up -------------------------------------------------------------------------------------------

    public static boolean sunk(LivingEntity e) {
        return e instanceof ServerPlayer && SUNK.containsKey(e.getUUID());
    }

    private static void sink(CastContext ctx, ServerPlayer p, UmbralSpec spec) {
        ServerLevel level = p.serverLevel();
        if (!dark(level, p.position(), spec.dark())) {
            int light = level.getMaxLocalRawBrightness(p.blockPosition());
            refuse(p, Component.translatable("message.relicforge.umbral.bright", light, spec.dark()));
            return;
        }
        if (p.isPassenger()) p.stopRiding();
        SUNK.put(p.getUUID(), new Sunk(ctx.genome().seed(), level.dimension(), level.getGameTime() + Math.round(spec.seconds() * 20), spec.dark()));
        p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
        hide(p, true);
        shake(p, SUNK_NOTICE);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/umbral");
        Visuals.send(level, VfxPacket.Kind.SLIP, ctx.genome(), p.position(), new Vec3(0, -1, 0), p.getBbHeight(), 2);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.0f, 0.5f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.AMBIENT_CAVE.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
    }

    /**
     * Comes up: behind the creature looked at when the dark reaches it (its payloads then land on it), else where you are.
     * A creature the dark doesn't reach keeps you under, so you can look for another.
     */
    private static Targeting.Hit emerge(CastContext ctx, ServerPlayer p, UmbralSpec spec) {
        ServerLevel level = p.serverLevel();
        LivingEntity target = aimed(p, spec.reach());
        if (target == null) {
            surface(p, null);
            return Targeting.Hit.none();
        }
        Vec3 from = p.position();
        if (!connected(level, spec, from, target.position())) {
            refuse(p, Component.translatable("message.relicforge.umbral.unconnected", target.getDisplayName()));
            return Targeting.Hit.none();
        }
        Vec3 to = behind(level, p, target);
        if (to == null) {
            refuse(p, Component.translatable("message.relicforge.umbral.no_room", target.getDisplayName()));
            return Targeting.Hit.none();
        }
        step(p, target, to);
        Visuals.blink(ctx, from, to, 1.0);
        surface(p, null);
        return new Targeting.Hit(List.of(target), target.position(), 1.0, false);
    }

    /** Up out of the dark; {@code why} says what brought you up (null: you chose to). The first blow after is an ambush. */
    private static void surface(ServerPlayer p, @Nullable String why) {
        Sunk s = SUNK.remove(p.getUUID());
        if (s == null) return;
        if (!com.jams.relicforge.stealth.Vanish.hidden(p)) {
            p.removeEffect(MobEffects.INVISIBILITY);
            hide(p, false);
        }
        p.removeEffect(MobEffects.MOVEMENT_SPEED);
        AMBUSH.put(p.getUUID(), p.level().getGameTime() + UmbralSpec.AMBUSH_TICKS);
        RelicGenome g = genomeOf(p, s.seed());
        if (g != null) Visuals.send(p.serverLevel(), VfxPacket.Kind.SLIP, g, p.position(), new Vec3(0, 1, 0), p.getBbHeight(), 1);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f);
        if (why != null) bar(p, Component.translatable("message.relicforge.umbral." + why));
    }

    /** Where to come up behind {@code target}: behind its back, else beside it; null when there's no room. */
    @Nullable
    private static Vec3 behind(Level level, LivingEntity mover, LivingEntity target) {
        Vec3 facing = Vec3.directionFromRotation(0, target.getYRot());
        double gap = target.getBbWidth() / 2 + mover.getBbWidth() / 2 + 0.4;
        Vec3 side = new Vec3(-facing.z, 0, facing.x);
        for (Vec3 dir : List.of(facing.reverse(), side, side.reverse(), mover.position().subtract(target.position()).multiply(1, 0, 1))) {
            if (dir.lengthSqr() < 1e-4) continue;
            Vec3 at = target.position().add(dir.normalize().scale(gap));
            for (double dy : new double[] {0, 1, -1}) {
                Vec3 spot = at.add(0, dy, 0);
                AABB box = mover.getBoundingBox().move(spot.subtract(mover.position()));
                BlockPos below = BlockPos.containing(spot.x, spot.y - 0.5, spot.z);
                if (level.noCollision(mover, box) && !level.getBlockState(below).getCollisionShape(level, below).isEmpty()) return spot;
            }
        }
        return null;
    }

    /** Moves {@code mover} to {@code to}, facing {@code target}. */
    private static void step(LivingEntity mover, LivingEntity target, Vec3 to) {
        Vec3 d = target.getEyePosition().subtract(to.add(0, mover.getEyeHeight(), 0));
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        if (mover.isPassenger()) mover.stopRiding();
        if (mover instanceof ServerPlayer sp) sp.teleportTo(sp.serverLevel(), to.x, to.y, to.z, yaw, pitch);
        else {
            mover.teleportTo(to.x, to.y, to.z);
            mover.setYRot(yaw);
            mover.setYHeadRot(yaw);
        }
        mover.setDeltaMovement(Vec3.ZERO);
        mover.fallDistance = 0;
        RelicSounds.play(mover.level(), to.x, to.y, to.z, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.1f, 0.5f);
    }

    /** Hides the sunk player whole, armour and held items too, as a vanish relic does (client.form.ClientVanish). */
    private static void hide(ServerPlayer p, boolean hidden) {
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new com.jams.relicforge.network.VanishPacket(p.getId(), hidden));
    }

    /** Whatever hunts {@code p} from further than {@code notice} loses them. */
    private static void shake(ServerPlayer p, double notice) {
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) {
            if (m.distanceTo(p) > notice) {
                m.setTarget(null);
                m.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // --- the eclipse and nightfall ---------------------------------------------------------------------------------------

    private static void eclipse(CastContext ctx, ServerPlayer p, UmbralSpec spec) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        String key = key(p, ctx.genome());
        if (!spec.eclipse() || now < ECLIPSE_AT.getOrDefault(key, 0L)) return;
        ECLIPSE_AT.put(key, now + Math.round(spec.eclipseRest() * 20));
        long until = now + Math.round(spec.eclipseSeconds() * 20);
        addPatch(new Patch(level.dimension(), p.position(), spec.eclipseRadius(), until, p.getUUID(), true));
        // Inside your own eclipse you stay under as long as it lasts.
        SUNK.computeIfPresent(p.getUUID(), (k, s) -> new Sunk(s.seed(), s.dimension(), Math.max(s.until(), until), s.dark()));
        Visuals.send(level, VfxPacket.Kind.SWIRL, ctx.genome(), p.position(), p.position().add(0, 3, 0), (float) spec.eclipseRadius(), 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.6f, 0.4f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4f, 0.6f);
        bar(p, Component.translatable("message.relicforge.umbral.eclipse"));
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/umbral_mythic");
    }

    /** The nightfall primitive: a patch of night at {@code at}. */
    public static void nightfall(CastContext ctx, Vec3 at, double radius, int ticks) {
        ServerLevel level = ctx.level();
        addPatch(new Patch(level.dimension(), at, Math.max(1, radius), level.getGameTime() + Math.max(20, ticks), ctx.caster().getUUID(), false));
        level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.5, at.z, 18, radius * 0.4, 0.3, radius * 0.4, 0.02);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 0.7f, 0.6f);
    }

    private static void addPatch(Patch p) {
        PATCHES.add(p);
        while (PATCHES.size() > MAX_PATCHES) PATCHES.remove(0);
    }

    /** The shadow_bind primitive: {@code target}'s shadow is pinned for {@code ticks} (the root is the primitive's). */
    public static void bind(LivingEntity target, int ticks) {
        target.getPersistentData().putLong(BOUND, target.level().getGameTime() + ticks);
        if (target.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, target.getX(), target.getY() + 0.1, target.getZ(), 12,
                    target.getBbWidth() * 0.5, 0.05, target.getBbWidth() * 0.5, 0.01);
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.SCULK_VEIN_PLACE, SoundSource.PLAYERS, 1.0f, 0.5f);
        }
    }

    public static boolean bound(LivingEntity e) {
        return e.getPersistentData().getLong(BOUND) > e.level().getGameTime();
    }

    // --- the hold: creatures ---------------------------------------------------------------------------------------------

    /** Whether {@code p}'s shadow can swallow {@code e}: a creature that isn't a boss, a player or anyone else's. */
    static boolean takeable(ServerPlayer p, UmbralSpec spec, LivingEntity e) {
        if (!(e instanceof Mob mob) || !mob.isAlive() || mob.getType().is(Tags.EntityTypes.BOSSES) || EffectPrimitives.boss(mob)) return false;
        if (mob instanceof Facsimile f && (f.isThrall() || f.isMinion())) return false;
        if (SERVANTS.containsKey(mob.getUUID())) return false;
        LivingEntity master = DominionService.master(mob);
        if (master != null && master != p) return false;
        if (mob instanceof TamableAnimal pet && pet.isTame()) return pet.isOwnedBy(p) && spec.creatures() > 0 && mob.getMaxHealth() <= spec.swallowMax();
        return mob.distanceTo(p) <= UmbralSpec.SWALLOW_RANGE + mob.getBbWidth()
                && spec.swallowable(mob.getHealth(), mob.getMaxHealth(), bound(mob));
    }

    private static void swallow(ServerPlayer p, RelicGenome genome, UmbralSpec spec, LivingEntity e) {
        if (!takeable(p, spec, e) || !(e instanceof Mob mob)) return;
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        mob.getPersistentData().remove(BOUND);
        mob.ejectPassengers();
        mob.stopRiding();
        mob.dropLeash(true, true);
        mob.setTarget(null);
        CompoundTag data = new CompoundTag();
        mob.saveWithoutId(data);
        data.remove("UUID");
        var id = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (id == null) return;
        ShadowHold.Kept kept = new ShadowHold.Kept(Long.toHexString(mob.getUUID().getLeastSignificantBits() ^ p.level().getGameTime()),
                id.toString(), mob.getType().getDescriptionId(), mob.hasCustomName() ? mob.getCustomName().getString() : "",
                mob.getHealth(), mob.getMaxHealth(), 0, data.toString(), "", 0);
        ShadowHold next = hold(stack).withCreature(kept, spec.creatures());
        if (next == null) {
            refuse(p, Component.translatable("message.relicforge.umbral.full"));
            return;
        }
        setHold(p, stack, next);
        ServerLevel level = p.serverLevel();
        Visuals.send(level, VfxPacket.Kind.SLIP, genome, mob.position(), new Vec3(0, -1, 0), mob.getBbHeight(), 2);
        level.sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(), 24,
                mob.getBbWidth() * 0.4, mob.getBbHeight() * 0.4, mob.getBbWidth() * 0.4, 0.02);
        RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 0.9f, 1.4f);
        bar(p, Component.translatable("message.relicforge.umbral.swallowed", mob.getDisplayName()));
        mob.discard();
    }

    /**
     * Raises {@code key} (null: the next ready one) as a servant at {@code at}, which must be dark.
     */
    private static void raise(ServerPlayer p, RelicGenome genome, UmbralSpec spec, @Nullable String key, @Nullable Vec3 at) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        ShadowHold hold = hold(stack);
        ShadowHold.Kept k = key == null ? hold.next(now) : hold.creature(key);
        if (k == null || k.isOut() || !k.rested(now)) return;
        if (at == null || !dark(level, at, spec.dark())) {
            refuse(p, Component.translatable("message.relicforge.umbral.raise_dark", spec.dark()));
            return;
        }
        Mob mob = spawn(level, k, at, p.getYRot());
        if (mob == null) {
            refuse(p, Component.translatable("message.relicforge.umbral.raise_failed"));
            return;
        }
        double boost = UmbralSpec.bondBoost(k.kills());
        if (boost > 1) {
            boostAttr(mob.getAttribute(Attributes.MAX_HEALTH), BOND_HEALTH, boost);
            boostAttr(mob.getAttribute(Attributes.ATTACK_DAMAGE), BOND_ATTACK, boost);
        }
        CompoundTag shade = new CompoundTag();
        shade.putUUID("Owner", p.getUUID());
        shade.putLong("Relic", genome.seed());
        shade.putString("Key", k.key());
        mob.getPersistentData().put(SHADE, shade);
        mob.setPersistenceRequired();
        int ticks = (int) Math.round(spec.servantSeconds() * 20);
        SERVANTS.put(mob.getUUID(), new Servant(mob, p.getUUID(), genome.seed(), k.key(), now + ticks));
        level.addFreshEntity(mob);
        // It fights for you as a dominated creature does; the bond outlasts it by a second so it sinks back before the
        // bond would let it go. Your own pet needs no bond: it follows you anyway.
        if (!(mob instanceof TamableAnimal pet && pet.isOwnedBy(p))) DominionService.bind(p, genome, mob, ticks + 20);
        setHold(p, stack, hold.with(k.key(), k.sentOut(mob.getStringUUID())));
        Visuals.send(level, VfxPacket.Kind.SLIP, genome, at, new Vec3(0, 1, 0), mob.getBbHeight(), 1);
        level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.2, at.z, 20, mob.getBbWidth() * 0.5, 0.1, mob.getBbWidth() * 0.5, 0.03);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    private static void boostAttr(@Nullable AttributeInstance a, UUID id, double boost) {
        if (a == null || a.getModifier(id) != null) return;
        a.addTransientModifier(new AttributeModifier(id, "relicforge umbral bond", boost - 1, AttributeModifier.Operation.MULTIPLY_BASE));
    }

    /** The creature {@code k} back in the world at {@code at}, not yet added; null if its data no longer makes one. */
    @Nullable
    private static Mob spawn(ServerLevel level, ShadowHold.Kept k, Vec3 at, float yaw) {
        CompoundTag tag;
        try {
            tag = TagParser.parseTag(k.data());
        } catch (Exception e) {
            return null;
        }
        tag.putString("id", k.type());
        tag.remove("UUID");
        tag.remove("Passengers");
        Entity e = EntityType.loadEntityRecursive(tag, level, en -> {
            en.moveTo(at.x, at.y, at.z, yaw, 0);
            return en;
        });
        if (!(e instanceof Mob mob)) {
            if (e != null) e.discard();
            return null;
        }
        mob.getPersistentData().remove(SHADE);
        mob.getPersistentData().remove(BOUND);
        return mob;
    }

    /** A servant sinks back into its owner's hold; {@code fell}: it was struck down, so it comes back wounded and rests. */
    private static void sinkBack(Mob mob, boolean fell) {
        Servant s = SERVANTS.remove(mob.getUUID());
        CompoundTag shade = mob.getPersistentData().getCompound(SHADE);
        UUID owner = s != null ? s.owner() : shade.hasUUID("Owner") ? shade.getUUID("Owner") : null;
        long seed = s != null ? s.seed() : shade.getLong("Relic");
        MinecraftServer server = mob.getServer();
        ServerPlayer p = owner == null || server == null ? null : server.getPlayerList().getPlayer(owner);
        ItemStack stack = p == null ? ItemStack.EMPTY : ThrallService.relicStack(p, seed);
        ShadowHold hold = stack.isEmpty() ? null : hold(stack);
        ShadowHold.Kept k = hold == null ? null : hold.servingAs(mob.getStringUUID());
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + 0.2, mob.getZ(), 16, mob.getBbWidth() * 0.4, 0.1,
                    mob.getBbWidth() * 0.4, 0.02);
            RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.8f, 0.5f);
        }
        if (k != null) {
            unboost(mob);
            mob.getPersistentData().remove(SHADE);
            mob.setTarget(null);
            float health = fell ? mob.getMaxHealth() / 2 : mob.getHealth();
            mob.setHealth(Math.max(1, health));
            mob.clearFire();
            mob.removeAllEffects();
            CompoundTag data = new CompoundTag();
            mob.saveWithoutId(data);
            data.remove("UUID");
            long rest = fell ? mob.level().getGameTime() + UmbralSpec.FALLEN_REST * 20L : 0;
            setHold(p, stack, hold.with(k.key(), k.back(mob.getHealth(), data.toString(), rest)));
            if (fell) bar(p, Component.translatable("message.relicforge.umbral.fell", mob.getDisplayName(), UmbralSpec.FALLEN_REST));
        }
        // Without its owner's hold at hand it still sinks: the hold kept it as it was when it rose (Call back restores that).
        mob.discard();
    }

    private static void unboost(Mob mob) {
        AttributeInstance h = mob.getAttribute(Attributes.MAX_HEALTH);
        if (h != null) h.removeModifier(BOND_HEALTH);
        AttributeInstance a = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (a != null) a.removeModifier(BOND_ATTACK);
    }

    /** The panel's Call back: the servant sinks back; one that can't be found comes back as it was when it rose. */
    private static void callBack(ServerPlayer p, ItemStack stack, String key) {
        ShadowHold hold = hold(stack);
        ShadowHold.Kept k = hold.creature(key);
        if (k == null || !k.isOut()) return;
        UUID id;
        try {
            id = UUID.fromString(k.out());
        } catch (IllegalArgumentException e) {
            id = null;
        }
        Servant s = id == null ? null : SERVANTS.get(id);
        if (s != null && s.mob().isAlive() && !s.mob().isRemoved()) {
            sinkBack(s.mob(), false);
            return;
        }
        setHold(p, stack, hold.with(key, k.back(k.health(), k.data(), 0)));
    }

    /** The panel's Let go: the creature walks out of your shadow at your feet, free, and the hold forgets it. */
    private static void free(ServerPlayer p, ItemStack stack, String key) {
        ShadowHold hold = hold(stack);
        ShadowHold.Kept k = hold.creature(key);
        if (k == null || k.isOut()) return;
        Mob mob = spawn(p.serverLevel(), k, p.position(), p.getYRot());
        if (mob == null) return;
        p.serverLevel().addFreshEntity(mob);
        setHold(p, stack, hold.with(key, null));
        p.serverLevel().sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY() + 0.2, p.getZ(), 16, 0.4, 0.1, 0.4, 0.02);
    }

    // --- the hold: items -------------------------------------------------------------------------------------------------

    /** What can sink into a shadow: anything but a relic (a relic's shadow can't hold another relic and its shadow). */
    private static boolean stashable(ItemStack s) {
        return !s.isEmpty() && RelicNbt.fromStack(s).isEmpty();
    }

    private static void stash(ServerPlayer p, ItemStack relic, UmbralSpec spec) {
        ItemStack hand = p.getMainHandItem();
        if (!stashable(hand) || hand == relic) return;
        var id = ForgeRegistries.ITEMS.getKey(hand.getItem());
        if (id == null) return;
        ShadowHold.Item item = new ShadowHold.Item(id.toString(), hand.getCount(), hand.getDescriptionId(),
                hand.hasCustomHoverName() ? hand.getHoverName().getString() : "", hand.save(new CompoundTag()).toString());
        ShadowHold next = hold(relic).withItem(item, spec.items());
        if (next == null) return;
        setHold(p, relic, next);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.7f, 1.3f);
    }

    private static void take(ServerPlayer p, ItemStack relic, int index) {
        ShadowHold hold = hold(relic);
        if (index < 0 || index >= hold.items().size()) return;
        ItemStack out;
        try {
            out = ItemStack.of(TagParser.parseTag(hold.items().get(index).data()));
        } catch (Exception e) {
            out = ItemStack.EMPTY;
        }
        setHold(p, relic, hold.withoutItem(index));
        if (out.isEmpty()) return;
        if (!p.getInventory().add(out)) p.drop(out, false);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 0.7f, 1.3f);
    }

    public static ShadowHold hold(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(HOLD) ? ShadowHold.EMPTY : ShadowHold.fromJson(tag.getString(HOLD));
    }

    private static void setHold(ServerPlayer p, ItemStack stack, ShadowHold hold) {
        if (hold.isEmpty() && hold.ready().isEmpty()) stack.removeTagKey(HOLD);
        else stack.getOrCreateTag().putString(HOLD, hold.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    // --- helpers ---------------------------------------------------------------------------------------------------------

    /** The living thing {@code p} looks at within {@code range}, in sight. */
    @Nullable
    static LivingEntity aimed(ServerPlayer p, double range) {
        Level level = p.level();
        Vec3 eye = p.getEyePosition();
        Vec3 far = eye.add(p.getLookAngle().scale(range));
        BlockHitResult block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 to = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(level, p, eye, to, new AABB(eye, to).inflate(1),
                e -> e != p && e.isAlive() && !e.isSpectator() && Targeting.living(e) != null, 0.3f);
        return ent == null ? null : Targeting.living(ent.getEntity());
    }

    /** The top of the block {@code p} looks at within {@code range}, or null. */
    @Nullable
    private static Vec3 aimedSpot(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (hit.getType() == HitResult.Type.MISS) return null;
        BlockPos on = hit.getBlockPos().relative(hit.getDirection());
        return Vec3.atBottomCenterOf(on);
    }

    @Nullable
    private static RelicGenome genomeOf(ServerPlayer p, long seed) {
        return RelicNbt.fromStack(ThrallService.relicStack(p, seed)).orElse(null);
    }

    private static String key(ServerPlayer p, RelicGenome g) {
        return p.getUUID() + "|" + g.seed();
    }

    private static void bar(@Nullable ServerPlayer p, Component message) {
        if (p != null) p.displayClientMessage(message.copy().withStyle(ChatFormatting.DARK_PURPLE), true);
    }

    /** A press that did nothing: why, with the refused thunk (Juice). */
    private static void refuse(ServerPlayer p, Component why) {
        com.jams.relicforge.juice.Juice.refused(p, why.copy().withStyle(ChatFormatting.DARK_PURPLE));
    }

    // --- events ----------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Sunk s = SUNK.get(p.getUUID());
        if (s == null) return;
        long now = p.level().getGameTime();
        if (!p.isAlive() || p.isSpectator() || !p.level().dimension().equals(s.dimension()) || genomeOf(p, s.seed()) == null) {
            surface(p, null);
            return;
        }
        if (!dark(p.level(), p.position(), s.dark())) {
            surface(p, "light");
            return;
        }
        if (now >= s.until()) {
            surface(p, "time");
            return;
        }
        if (p.tickCount % 10 == 0) {
            p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 1, false, false, false));
            shake(p, SUNK_NOTICE);
        }
        // A shadow sliding over the floor: the only sign of you.
        if (p.tickCount % 2 == 0) {
            p.serverLevel().sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY() + 0.05, p.getZ(), 2, 0.3, 0.0, 0.3, 0.0);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (!PATCHES.isEmpty() && tick % 10 == 0) tickPatches(server);
        if (SERVANTS.isEmpty()) return;
        for (Iterator<Servant> it = SERVANTS.values().iterator(); it.hasNext(); ) {
            Servant s = it.next();
            Mob mob = s.mob();
            if (mob.isRemoved()) {
                // Unloaded with its chunk: it sinks back when it's loaded again (onJoin).
                it.remove();
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(s.owner());
            if (owner == null || !owner.isAlive() || owner.level() != mob.level() || mob.level().getGameTime() >= s.until()) {
                sinkBack(mob, false);
                continue;
            }
            if (mob.tickCount % 10 == 0 && mob.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + 0.05, mob.getZ(), 2,
                        mob.getBbWidth() * 0.4, 0.0, mob.getBbWidth() * 0.4, 0.0);
            }
        }
    }

    /** Nightfall and eclipse: creatures inside see only what's close; an eclipse darkens foes' eyes and draws its edge. */
    private static void tickPatches(MinecraftServer server) {
        long now = -1;
        List<Patch> gone = new ArrayList<>();
        for (Patch patch : PATCHES) {
            ServerLevel level = server.getLevel(patch.dimension());
            if (level == null || level.getGameTime() >= patch.until()) {
                gone.add(patch);
                continue;
            }
            Entity ownerEntity = level.getEntity(patch.owner());
            LivingEntity owner = ownerEntity instanceof LivingEntity le ? le : null;
            AABB box = new AABB(patch.at(), patch.at()).inflate(patch.radius(), 4, patch.radius());
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && patch.holds(level, e.position()))) {
                if (owner != null && (e == owner || !com.jams.relicforge.support.Allies.foe(owner, e))) continue;
                if (e instanceof Mob m && m.getTarget() != null && m.distanceTo(m.getTarget()) > BLIND_SIGHT) {
                    m.setTarget(null);
                    m.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
                }
                if (patch.eclipse() || e instanceof Player) e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, true));
            }
            int puffs = patch.eclipse() ? 24 : 6;
            for (int i = 0; i < puffs; i++) {
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                double r = patch.eclipse() ? patch.radius() : patch.radius() * level.getRandom().nextDouble();
                level.sendParticles(patch.eclipse() ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SQUID_INK,
                        patch.at().x + Math.cos(a) * r, patch.at().y + 0.3 + level.getRandom().nextDouble() * (patch.eclipse() ? 3 : 0.6),
                        patch.at().z + Math.sin(a) * r, 1, 0, 0.02, 0, 0.0);
            }
        }
        PATCHES.removeAll(gone);
    }

    /** Sunk, nothing hunts you from further than a step or two. */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer p && SUNK.containsKey(p.getUUID())
                && event.getEntity().distanceTo(p) > SUNK_NOTICE) {
            event.setCanceled(true);
        }
    }

    /** A blow brings you up; your first blow after coming up is an ambush. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity hurt = event.getEntity();
        if (hurt instanceof ServerPlayer p && SUNK.containsKey(p.getUUID())) surface(p, "struck");
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != hurt) {
            Long until = AMBUSH.remove(p.getUUID());
            if (until != null && p.level().getGameTime() <= until) {
                event.setAmount(event.getAmount() * (float) UmbralSpec.AMBUSH);
                if (hurt.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.SQUID_INK, hurt.getX(), hurt.getY() + hurt.getBbHeight() * 0.6, hurt.getZ(), 10,
                            0.2, 0.2, 0.2, 0.05);
                }
            }
        }
    }

    /** Swinging from the dark brings you up first. */
    @SubscribeEvent
    public static void onMelee(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && SUNK.containsKey(p.getUUID())) surface(p, null);
    }

    /** A servant struck down sinks back wounded; a servant's kill deepens its bond. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        if (dead instanceof Mob mob && SERVANTS.containsKey(mob.getUUID())) {
            event.setCanceled(true);
            mob.setHealth(1);
            sinkBack(mob, true);
            return;
        }
        Servant s = event.getSource().getEntity() instanceof Mob killer ? SERVANTS.get(killer.getUUID()) : null;
        if (s != null) {
            Mob killer = s.mob();
            ServerPlayer p = dead.getServer() == null ? null : dead.getServer().getPlayerList().getPlayer(s.owner());
            ItemStack stack = p == null ? ItemStack.EMPTY : ThrallService.relicStack(p, s.seed());
            if (stack.isEmpty()) return;
            ShadowHold hold = hold(stack);
            ShadowHold.Kept k = hold.creature(s.key());
            if (k != null) {
                int before = UmbralSpec.bond(k.kills());
                setHold(p, stack, hold.with(k.key(), k.withKill()));
                if (UmbralSpec.bond(k.kills() + 1) > before) {
                    bar(p, Component.translatable("message.relicforge.umbral.bond", killer.getDisplayName(), UmbralSpec.bond(k.kills() + 1)));
                }
            }
        }
    }

    /** A servant loaded back (after a restart or with its chunk) sinks back into its hold, or rejoins if it's still out. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob) || !mob.getPersistentData().contains(SHADE)) return;
        Servant s = SERVANTS.get(mob.getUUID());
        if (s != null) {
            if (s.mob() != mob) SERVANTS.put(mob.getUUID(), new Servant(mob, s.owner(), s.seed(), s.key(), s.until()));
            return;
        }
        // Not one we know: let it finish joining, then send it home.
        com.jams.relicforge.effect.RelicScheduler.later(1, () -> {
            if (mob.isAlive() && !mob.isRemoved()) sinkBack(mob, false);
        });
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer p && SUNK.containsKey(p.getUUID()) && event.getEntity() instanceof ServerPlayer watcher) {
            com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> watcher),
                    new com.jams.relicforge.network.VanishPacket(p.getId(), true));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            surface(p, null);
            for (Servant s : List.copyOf(SERVANTS.values())) if (s.owner().equals(p.getUUID()) && !s.mob().isRemoved()) sinkBack(s.mob(), false);
        }
        AMBUSH.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SUNK.clear();
        AMBUSH.clear();
        ECLIPSE_AT.clear();
        PATCHES.clear();
        SERVANTS.clear();
    }
}
