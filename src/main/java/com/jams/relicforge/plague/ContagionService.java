package com.jams.relicforge.plague;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.BlightBrewEffects;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.plague.PlagueRules;
import com.jams.relicforge.core.plague.Strain;
import com.jams.relicforge.core.plague.StrainPanel;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ContagionRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.support.Allies;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contagion in play (cornerstone 20, core.rite.ContagionRite). An outbreak is one player's strain loose in the world:
 * the creatures carrying it (hosts), each until it recovers. Every second each host suffers the strain's symptoms and
 * tries to pass it on by the strain's ways to spread; blows (touch) and wounds (blood) pass it on as they land. Every
 * new host earns the strain points ({@link StrainBook}), which the relic panel spends from Fabled up.
 *
 * <p>Who never catches it: the owner, their allies, pets, thralls and servants, armour stands, anything warded by
 * Blightward (a dose cures a host on its next pulse and keeps it clean for two minutes), and players and villagers
 * unless the {@code relicforgeContagionPeople} game rule is on (players then only where PvP allows). A host that recovers
 * can't catch the same strain for a minute. An outbreak needs its owner online and in the same dimension; hosts
 * elsewhere wait, and an owner who logs out ends it. In memory only: a restart or an unloaded chunk ends an infection.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ContagionService {
    private ContagionService() {}

    /** Whether a strain can spread to players (where PvP allows) and villagers (game rule, off). */
    public static final GameRules.Key<GameRules.BooleanValue> PEOPLE = GameRules.register("relicforgeContagionPeople",
            GameRules.Category.MOBS, GameRules.BooleanValue.create(false));

    /** Loads the game rule (called once from mod construction so it's registered before worlds load). */
    public static void init() {}

    static final class Outbreak {
        final UUID owner;
        final long relic;
        CastContext ctx;
        Rite rite;
        Strain strain;
        Strain base;
        final List<Host> hosts = new ArrayList<>();
        long flareReady;

        Outbreak(UUID owner, long relic) {
            this.owner = owner;
            this.relic = relic;
        }

        int cap() {
            return PlagueRules.cap(rite.integer("hosts", 8), strain.pandemic());
        }
    }

    static final class Host {
        final LivingEntity entity;
        final Outbreak outbreak;
        final long endsAt;
        long wakesAt;
        /** Whether it woke from a dormant stage (its symptoms then bite harder). */
        final boolean dormant;

        Host(LivingEntity entity, Outbreak outbreak, long endsAt, long wakesAt) {
            this.entity = entity;
            this.outbreak = outbreak;
            this.endsAt = endsAt;
            this.wakesAt = wakesAt;
            this.dormant = wakesAt > 0;
        }

        boolean asleep(long now) {
            return now < wakesAt;
        }
    }

    private static final Map<String, Outbreak> OUTBREAKS = new ConcurrentHashMap<>();
    /** One strain per host, by entity UUID. */
    private static final Map<UUID, Host> HOSTS = new ConcurrentHashMap<>();
    /** Who recovered from which outbreak, until when (game time). */
    private static final Map<UUID, Map<String, Long>> IMMUNE = new ConcurrentHashMap<>();
    /** Cured by Blightward: safe from every strain until then. */
    private static final Map<UUID, Long> WARDED = new ConcurrentHashMap<>();
    /** Bursts of hosts that died, run on the next ticks (never inside the death that set them off, so no chain recurses). */
    private static final java.util.ArrayDeque<Burst> BURSTS = new java.util.ArrayDeque<>();
    /** Most queued bursts run in one tick. */
    private static final int BURSTS_PER_TICK = 8;
    /** Hosts that died this tick (their burst is queued already: a kill trigger mustn't burst them again). */
    private static final Map<UUID, Long> DIED = new ConcurrentHashMap<>();
    /** Set while the strain itself hurts a host, so its own symptoms don't count as wounds or blows. */
    private static boolean selfHarm;

    /** A dead host's burst: blood spatter (radius, most), and the outbreak motif's damage and burst. */
    private record Burst(Outbreak outbreak, ServerLevel level, Vec3 at, double bloodRadius, boolean outbreakMotif) {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            if (ContagionRite.FLARE.equals(action)) {
                flare(ctx, p, rite);
                return Targeting.Hit.none();
            }
            return sow(ctx, p, rite);
        }

        /** A sowing aimed at nobody, a flare still resting or with no host near: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (ContagionRite.FLARE.equals(action)) {
                Outbreak o = OUTBREAKS.get(StrainBook.key(player.getUUID(), genome.seed()));
                if (o == null) return Component.translatable("message.relicforge.rite.contagion.no_hosts");
                long now = player.level().getGameTime();
                if (now < o.flareReady) {
                    return Component.translatable("message.relicforge.rite.contagion.flare_rest", (int) Math.ceil((o.flareReady - now) / 20.0));
                }
                double r2 = PlagueRules.FLARE_RADIUS * PlagueRules.FLARE_RADIUS;
                for (Host h : o.hosts) {
                    if (h.entity.isAlive() && h.entity.level() == player.level() && h.entity.distanceToSqr(player) <= r2) return null;
                }
                return Component.translatable("message.relicforge.rite.contagion.no_hosts");
            }
            // A creature aimed at that can't catch it still takes the relic's payloads: only nobody at all is refused.
            CastContext ctx = CastContext.of(player, genome, 1.0);
            Vec3 eye = ctx.eye();
            return Targeting.alongRay(ctx, eye, Targeting.blockEnd(ctx, eye, ctx.look(), PlagueRules.SOW_RANGE)).isEmpty()
                    ? Component.translatable("message.relicforge.rite.contagion.nothing") : null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Outbreak o = OUTBREAKS.get(StrainBook.key(player.getUUID(), genome.seed()));
            return ContagionRite.actions(rite.flag("evolve"), o != null && !o.hosts.isEmpty());
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!(ctx.caster() instanceof ServerPlayer) || subject == null) return;
            Outbreak o = outbreak(ctx, rite);
            if (trigger.equals(Rite.KILL) || trigger.equals(Rite.MARKED)) {
                // What dies carrying it (or killed by it) bursts over what's around it; a host that died already burst.
                Long died = DIED.get(subject.getUUID());
                if (died != null && died == subject.level().getGameTime()) return;
                burst(o, subject.level(), subject.getBoundingBox().getCenter(), subject, PlagueRules.OUTBREAK_RADIUS, 3);
            } else {
                infect(o, subject, ctx.caster().getEyePosition());
            }
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            Strain base = ContagionRite.base(rite);
            Strain strain = StrainBook.get(player.server).of(player.getUUID(), genome.seed(), base);
            Outbreak o = OUTBREAKS.get(StrainBook.key(player.getUUID(), genome.seed()));
            double ref = CastContext.of(player, genome, 1.0).profile().damage();
            return StrainPanel.page(genome.signature().name(), rite, strain, base, o == null ? 0 : o.hosts.size(), ref);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            ContagionService.apply(player, genome, rite, action);
        }
    };

    // --- the outbreak --------------------------------------------------------------------------------

    /** This player's outbreak of this relic's strain, made or refreshed with the latest cast. */
    static Outbreak outbreak(CastContext ctx, Rite rite) {
        LivingEntity owner = ctx.caster();
        String key = StrainBook.key(owner.getUUID(), ctx.genome().seed());
        Outbreak o = OUTBREAKS.computeIfAbsent(key, k -> new Outbreak(owner.getUUID(), ctx.genome().seed()));
        o.ctx = ctx.withIntensity(1.0);
        o.rite = rite;
        o.base = ContagionRite.base(rite);
        if (owner.getServer() != null) o.strain = StrainBook.get(owner.getServer()).of(owner.getUUID(), ctx.genome().seed(), o.base);
        else if (o.strain == null) o.strain = o.base;
        return o;
    }

    /** The cast: the creature you aim at catches it (and the relic's payloads land on it). */
    static Targeting.Hit sow(CastContext ctx, ServerPlayer player, Rite rite) {
        Outbreak o = outbreak(ctx, rite);
        Vec3 eye = ctx.eye();
        Vec3 end = Targeting.blockEnd(ctx, eye, ctx.look(), PlagueRules.SOW_RANGE);
        List<LivingEntity> along = Targeting.alongRay(ctx, eye, end);
        trail(ctx.level(), o, Targeting.handPos(player), along.isEmpty() ? end : along.get(0).getBoundingBox().getCenter(), 10);
        RelicSounds.play(ctx.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.7f, 0.6f);
        if (along.isEmpty()) {
            refuse(player, Component.translatable("message.relicforge.rite.contagion.nothing"));
            return Targeting.Hit.none();
        }
        LivingEntity target = along.get(0);
        String why = refusal(o, target);
        if (why != null) refuse(player, Component.translatable(why));
        else if (infect(o, target, Targeting.handPos(player))) {
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/contagion");
            tell(player, Component.translatable("message.relicforge.rite.contagion.sown", target.getDisplayName(), ctx.genome().signature().name(),
                    o.hosts.size(), o.cap()).withStyle(ChatFormatting.GREEN));
        }
        return new Targeting.Hit(List.of(target), target.getBoundingBox().getCenter(), 1.0, false);
    }

    /** Sneak-cast, Fabled up: every host near you flares (its symptoms bite twice as hard, once) and sheds the strain. */
    static void flare(CastContext ctx, ServerPlayer player, Rite rite) {
        Outbreak o = outbreak(ctx, rite);
        long now = ctx.level().getGameTime();
        if (now < o.flareReady) {
            refuse(player, Component.translatable("message.relicforge.rite.contagion.flare_rest", (int) Math.ceil((o.flareReady - now) / 20.0)));
            return;
        }
        int n = 0;
        double r2 = PlagueRules.FLARE_RADIUS * PlagueRules.FLARE_RADIUS;
        for (Host h : List.copyOf(o.hosts)) {
            if (!h.entity.isAlive() || h.entity.level() != ctx.level() || h.entity.distanceToSqr(player) > r2) continue;
            h.wakesAt = 0;
            symptoms(o, h, now, PlagueRules.FLARE_POWER);
            if (h.entity.isAlive()) spread(o, h, now);
            Vec3 mid = h.entity.getBoundingBox().getCenter();
            puff(ctx.level(), o, mid, 14, 0.5);
            n++;
        }
        if (n == 0) {
            refuse(player, Component.translatable("message.relicforge.rite.contagion.no_hosts"));
            return;
        }
        o.flareReady = now + PlagueRules.FLARE_REST * 20L;
        RelicSounds.play(ctx.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.9f, 1.4f);
        tell(player, Component.translatable("message.relicforge.rite.contagion.flared", n).withStyle(ChatFormatting.GREEN));
    }

    /** The patient_zero payload: what the relic hits catches its strain. */
    public static void infectFrom(CastContext ctx, LivingEntity target) {
        Rite rite = ctx.genome().signature().rite();
        if (!(ctx.caster() instanceof ServerPlayer) || !rite.kind().equals(ContagionRite.ID) || target == null || !target.isAlive()) return;
        infect(outbreak(ctx, rite), target, ctx.caster().getEyePosition());
    }

    /** Why {@code e} can't catch {@code o}'s strain (a translation key), or null if it can. */
    @Nullable
    static String refusal(Outbreak o, LivingEntity e) {
        if (!e.isAlive() || e.isSpectator()) return "message.relicforge.rite.contagion.nothing";
        Host h = HOSTS.get(e.getUUID());
        if (h != null) return h.outbreak == o ? "message.relicforge.rite.contagion.already" : "message.relicforge.rite.contagion.taken";
        long now = e.level().getGameTime();
        if (BlightBrewEffects.ward(e) >= 0 || WARDED.getOrDefault(e.getUUID(), Long.MIN_VALUE) > now) return "message.relicforge.rite.contagion.warded";
        Long until = IMMUNE.getOrDefault(e.getUUID(), Map.of()).get(StrainBook.key(o.owner, o.relic));
        if (until != null && until > now) return "message.relicforge.rite.contagion.immune";
        LivingEntity owner = o.ctx.caster();
        boolean people = e.level().getGameRules().getBoolean(PEOPLE);
        PlagueRules.Kind kind = kind(owner, e);
        if (!PlagueRules.mayCatch(kind, people, pvp(owner, e))) {
            return kind == PlagueRules.Kind.PLAYER || kind == PlagueRules.Kind.VILLAGER || kind == PlagueRules.Kind.OWNED
                    ? "message.relicforge.rite.contagion.people" : "message.relicforge.rite.contagion.spared";
        }
        if (o.hosts.size() >= o.cap()) return "message.relicforge.rite.contagion.full";
        return null;
    }

    static PlagueRules.Kind kind(LivingEntity owner, LivingEntity e) {
        if (e == owner) return PlagueRules.Kind.FRIEND;
        if (e instanceof ArmorStand) return PlagueRules.Kind.UNLIVING;
        if (e instanceof Player) return PlagueRules.Kind.PLAYER;
        if (e instanceof Npc) return PlagueRules.Kind.VILLAGER;
        // Horses, llamas and the like are owned without being TamableAnimals; another player's are theirs to lose.
        UUID keeper = keeper(e);
        if (owner.getUUID().equals(keeper)) return PlagueRules.Kind.FRIEND;
        if (Allies.of(owner, e)) return PlagueRules.Kind.FRIEND;
        if (keeper != null) return PlagueRules.Kind.OWNED;
        if (EffectPrimitives.boss(e)) return PlagueRules.Kind.BOSS;
        return PlagueRules.Kind.CREATURE;
    }

    /** The player who owns {@code e} (a pet, a mount, a thrall), or null. */
    @Nullable
    static UUID keeper(LivingEntity e) {
        if (e instanceof net.minecraft.world.entity.OwnableEntity own && own.getOwnerUUID() != null) return own.getOwnerUUID();
        if (e instanceof com.jams.relicforge.entity.Facsimile f && f.thrallOwner() != null) return f.thrallOwner();
        return null;
    }

    /**
     * Whether the owner may harm {@code e}'s player side: a player (PvP on and not on an allied team), or a pet or thrall whose
     * owner is such a player and online. Anything else passes.
     */
    static boolean pvp(LivingEntity owner, LivingEntity e) {
        Player victim = e instanceof Player p ? p : null;
        UUID keeper = victim == null ? keeper(e) : null;
        if (keeper != null && e.getServer() != null) victim = e.getServer().getPlayerList().getPlayer(keeper);
        if (victim == null) return keeper == null;
        if (victim == owner) return false;
        return Allies.pvp(owner, victim) && !owner.isAlliedTo(victim);
    }

    /** {@code e} catches {@code o}'s strain, if it can. */
    static boolean infect(Outbreak o, LivingEntity e, Vec3 from) {
        if (refusal(o, e) != null) return false;
        long now = e.level().getGameTime();
        int dormant = Math.max(0, o.rite.integer("dormant", 0));
        Host h = new Host(e, o, now + o.rite.integer("seconds", 20) * 20L, dormant > 0 ? now + dormant * 20L : 0);
        o.hosts.add(h);
        HOSTS.put(e.getUUID(), h);
        save(o, o.strain.caught(o.rite.num("points", 1)));
        if (e.level() instanceof ServerLevel level) {
            // A dormant infection goes in unseen; anything else shows where it came from.
            if (dormant <= 0) {
                trail(level, o, from, e.getBoundingBox().getCenter(), 6);
                RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.HOSTILE, 0.6f, 0.5f);
            }
        }
        return true;
    }

    static void save(Outbreak o, Strain s) {
        o.strain = s;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) StrainBook.get(server).put(o.owner, o.relic, s);
    }

    /** Everything within {@code radius} of {@code at} catches it, up to {@code most} (unless it can't). */
    static void burst(Outbreak o, net.minecraft.world.level.Level lvl, Vec3 c, @Nullable LivingEntity at, double radius, int most) {
        if (!(lvl instanceof ServerLevel level)) return;
        puff(level, o, c, 24, radius * 0.4);
        int n = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius), x -> x != at && x.isAlive())) {
            if (n >= most) break;
            if (e.getBoundingBox().getCenter().distanceToSqr(c) > radius * radius) continue;
            if (infect(o, e, c)) n++;
        }
    }

    /** Cures a host (it keeps a minute's immunity to this strain). */
    static void recover(Host h, long now) {
        h.outbreak.hosts.remove(h);
        HOSTS.remove(h.entity.getUUID(), h);
        IMMUNE.computeIfAbsent(h.entity.getUUID(), k -> new ConcurrentHashMap<>())
                .put(StrainBook.key(h.outbreak.owner, h.outbreak.relic), now + PlagueRules.IMMUNE_SECONDS * 20L);
    }

    // --- every tick ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || OUTBREAKS.isEmpty()) return;
        for (int i = 0; i < BURSTS_PER_TICK && !BURSTS.isEmpty(); i++) runBurst(BURSTS.poll());
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.overworld().getGameTime() % 1200 == 0) forgetOld(server.overworld().getGameTime());
        Iterator<Map.Entry<String, Outbreak>> it = OUTBREAKS.entrySet().iterator();
        while (it.hasNext()) {
            Outbreak o = it.next().getValue();
            LivingEntity owner = o.ctx.caster();
            if (owner.isRemoved()) {
                // Logged out ends it; a player who died and respawned keeps it, in their new body.
                ServerPlayer back = ServerLifecycleHooks.getCurrentServer() == null ? null
                        : ServerLifecycleHooks.getCurrentServer().getPlayerList().getPlayer(o.owner);
                if (back == null) {
                    end(o);
                    it.remove();
                    continue;
                }
                o.ctx = CastContext.of(back, o.ctx.genome(), 1.0);
            }
            if (o.hosts.isEmpty()) continue;
            ServerLevel level = o.ctx.level();
            long now = level.getGameTime();
            for (Host h : List.copyOf(o.hosts)) {
                LivingEntity e = h.entity;
                if (e.isRemoved() || !e.isAlive()) {
                    // Unloaded with its chunk (or gone): it comes back clean, but not straight back into the strain.
                    recover(h, now);
                    continue;
                }
                if (now >= h.endsAt) {
                    recover(h, now);
                    continue;
                }
                // Hosts in another dimension than their owner wait.
                if (e.level() != o.ctx.caster().level()) continue;
                if ((now + (e.getId() & 15)) % PlagueRules.PULSE != 0) continue;
                if (BlightBrewEffects.ward(e) >= 0) {
                    recover(h, now);
                    WARDED.put(e.getUUID(), now + PlagueRules.WARD_IMMUNE_SECONDS * 20L);
                    puff((ServerLevel) e.level(), o, e.getBoundingBox().getCenter(), 10, 0.4);
                    continue;
                }
                symptoms(o, h, now, 1.0);
                if (e.isAlive()) spread(o, h, now);
            }
        }
    }

    /** One pulse of the strain's symptoms on {@code h}, {@code boost} times as strong. */
    static void symptoms(Outbreak o, Host h, long now, double boost) {
        if (h.asleep(now)) return;
        LivingEntity e = h.entity;
        if (!(e.level() instanceof ServerLevel level)) return;
        Strain s = o.strain;
        boolean boss = EffectPrimitives.boss(e);
        double mult = o.rite.num("power", 1) * boost * (h.dormant ? PlagueRules.DORMANT_POWER : 1) * (boss ? PlagueRules.BOSS_SHARE : 1);
        double ref = o.ctx.profile().damage();
        int rot = s.tier(PlagueRules.ROT), fever = s.tier(PlagueRules.FEVER);
        if (rot > 0) hurt(o, e, ElementStyle.of(o.ctx.genome().elements().isEmpty() ? "" : o.ctx.genome().elements().get(0)).damage(),
                ref * PlagueRules.rotShare(rot) * mult);
        if (fever > 0) {
            hurt(o, e, ModDamageTypes.SCALDING, ref * PlagueRules.feverShare(fever) * mult);
            effect(e, MobEffects.WEAKNESS, PlagueRules.feverWeakness(fever));
        }
        effect(e, ModEffects.VULNERABLE.get(), PlagueRules.wasting(s.tier(PlagueRules.WASTING)));
        effect(e, MobEffects.MOVEMENT_SLOWDOWN, PlagueRules.lethargy(s.tier(PlagueRules.LETHARGY)));
        int mad = s.tier(PlagueRules.MADNESS);
        if (mad > 0 && !boss && e instanceof Mob mob && level.getRandom().nextDouble() < PlagueRules.madness(mad) * Math.min(1.5, boost)) {
            LivingEntity victim = nearestOther(o, mob);
            if (victim != null) {
                mob.setTarget(victim);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER, e.getX(), e.getY() + e.getBbHeight() + 0.3,
                        e.getZ(), 1, 0.1, 0.1, 0.1, 0);
            }
        }
        puff(level, o, e.position().add(0, e.getBbHeight() * 0.7, 0), 3, e.getBbWidth() * 0.4);
    }

    private static void hurt(Outbreak o, LivingEntity e, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type,
                             double amount) {
        if (amount <= 0) return;
        // No attacker: a sick creature doesn't know who made it sick, so it doesn't come for you; your kill still counts.
        if (o.ctx.caster() instanceof Player p) e.setLastHurtByPlayer(p);
        // A player host keeps the frames a real blow gave it; a creature's are cleared so the tick lands.
        int frames = e.invulnerableTime;
        e.invulnerableTime = 0;
        selfHarm = true;
        try {
            // Symptoms are damage over time: they never confirm as a blow (rf442).
            com.jams.relicforge.juice.Juice.quietly(() -> VariantHealth.hurt(e, ModDamageTypes.source(e.level(), type, null), amount));
        } finally {
            selfHarm = false;
            if (e instanceof Player) e.invulnerableTime = Math.max(e.invulnerableTime, frames);
        }
    }

    private static void effect(LivingEntity e, MobEffect effect, int amplifier) {
        if (amplifier < 0) return;
        MobEffectInstance have = e.getEffect(effect);
        if (have != null && have.getAmplifier() > amplifier && have.getDuration() > 30) return;
        e.addEffect(new MobEffectInstance(effect, 30, amplifier, true, false));
    }

    /** The creature a mad host turns on: the nearest that isn't its owner's friend, nor a player or villager the rule spares. */
    @Nullable
    private static LivingEntity nearestOther(Outbreak o, Mob mob) {
        LivingEntity owner = o.ctx.caster();
        boolean people = mob.level().getGameRules().getBoolean(PEOPLE);
        LivingEntity best = null;
        double bestD = PlagueRules.MADNESS_REACH * PlagueRules.MADNESS_REACH;
        for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(PlagueRules.MADNESS_REACH),
                x -> x != mob && x.isAlive() && !x.isSpectator())) {
            PlagueRules.Kind k = kind(owner, e);
            if (!PlagueRules.mayCatch(k, people, pvp(owner, e))) continue;
            double d = e.distanceToSqr(mob);
            if (d < bestD) {
                best = e;
                bestD = d;
            }
        }
        return best;
    }

    /** One pulse of {@code h} passing the strain on, by air, by brushing past and by water. */
    static void spread(Outbreak o, Host h, long now) {
        LivingEntity e = h.entity;
        Strain s = o.strain;
        boolean pan = s.pandemic(), asleep = h.asleep(now);
        double air = PlagueRules.reach(PlagueRules.airReach(s.tier(PlagueRules.AIR)), pan);
        double touch = s.tier(PlagueRules.TOUCH) > 0 ? PlagueRules.TOUCH_REACH : 0;
        boolean wet = e.isInWaterOrRain();
        double water = wet ? PlagueRules.reach(PlagueRules.waterReach(s.tier(PlagueRules.WATER)), pan) : 0;
        double reach = Math.max(air, Math.max(touch, water));
        if (reach <= 0 || o.hosts.size() >= o.cap()) return;
        int budget = pan ? PlagueRules.PANDEMIC_SPREADS : PlagueRules.SPREADS_PER_PULSE;
        Vec3 c = e.getBoundingBox().getCenter();
        for (LivingEntity x : e.level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(reach),
                x -> x != e && !HOSTS.containsKey(x.getUUID()))) {
            if (budget <= 0) break;
            double d = Math.sqrt(x.getBoundingBox().getCenter().distanceToSqr(c));
            double miss = 1;
            if (d <= air) miss *= 1 - PlagueRules.chance(PlagueRules.airChance(s.tier(PlagueRules.AIR)), pan, asleep);
            if (d <= touch) miss *= 1 - PlagueRules.chance(PlagueRules.brushChance(s.tier(PlagueRules.TOUCH)), pan, asleep);
            if (d <= water && x.isInWaterOrRain()) miss *= 1 - PlagueRules.chance(PlagueRules.waterChance(s.tier(PlagueRules.WATER)), pan, asleep);
            if (miss >= 1 || e.level().getRandom().nextDouble() < miss) continue;
            if (infect(o, x, c)) budget--;
        }
    }

    // --- blows, wounds and deaths ---------------------------------------------------------------------

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (HOSTS.isEmpty() || selfHarm) return;
        LivingEntity hurt = event.getEntity();
        if (hurt.level().isClientSide) return;
        Entity direct = event.getSource().getDirectEntity();
        LivingEntity striker = direct instanceof LivingEntity l ? l : null;
        long now = hurt.level().getGameTime();
        // Touch: a blow passes it on, from host to struck or struck host to striker.
        if (striker != null && striker != hurt) {
            Host from = HOSTS.get(striker.getUUID());
            if (from != null) touched(from, hurt, now);
            Host to = HOSTS.get(hurt.getUUID());
            if (to != null) touched(to, striker, now);
        }
        // Blood: a wounded host spatters what's near.
        Host h = HOSTS.get(hurt.getUUID());
        if (h != null && event.getAmount() >= 1) {
            int blood = h.outbreak.strain.tier(PlagueRules.BLOOD);
            if (blood > 0) spatter(h.outbreak, hurt, PlagueRules.reach(PlagueRules.bloodReach(blood), h.outbreak.strain.pandemic()),
                    PlagueRules.chance(PlagueRules.bloodChance(blood), h.outbreak.strain.pandemic(), h.asleep(now)));
        }
    }

    private static void touched(Host h, LivingEntity other, long now) {
        int t = h.outbreak.strain.tier(PlagueRules.TOUCH);
        if (t <= 0) return;
        if (other.level().getRandom().nextDouble() < PlagueRules.chance(PlagueRules.touchChance(t), h.outbreak.strain.pandemic(), h.asleep(now))) {
            infect(h.outbreak, other, h.entity.getBoundingBox().getCenter());
        }
    }

    private static void spatter(Outbreak o, LivingEntity host, double radius, double chance) {
        Vec3 c = host.getBoundingBox().getCenter();
        int budget = PlagueRules.SPREADS_PER_PULSE;
        for (LivingEntity e : host.level().getEntitiesOfClass(LivingEntity.class, host.getBoundingBox().inflate(radius),
                x -> x != host && !HOSTS.containsKey(x.getUUID()))) {
            if (budget <= 0) break;
            if (e.getBoundingBox().getCenter().distanceToSqr(c) > radius * radius) continue;
            if (host.level().getRandom().nextDouble() < chance && infect(o, e, c)) budget--;
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (HOSTS.isEmpty()) return;
        LivingEntity dead = event.getEntity();
        Host h = HOSTS.get(dead.getUUID());
        if (h == null || !(dead.level() instanceof ServerLevel level)) return;
        Outbreak o = h.outbreak;
        o.hosts.remove(h);
        HOSTS.remove(dead.getUUID(), h);
        DIED.put(dead.getUUID(), level.getGameTime());
        // Blood: everything in the spatter of a dying host catches it. Outbreak: it bursts, and the burst hurts. Both wait for
        // the tick, so a death the burst causes queues its own instead of recursing.
        int blood = o.strain.tier(PlagueRules.BLOOD);
        double bloodRadius = blood > 0 ? PlagueRules.reach(PlagueRules.bloodReach(blood), o.strain.pandemic()) + 1 : 0;
        boolean motif = o.rite.flag("outbreak");
        if (bloodRadius > 0 || motif) BURSTS.add(new Burst(o, level, dead.getBoundingBox().getCenter(), bloodRadius, motif));
    }

    private static void runBurst(Burst b) {
        Outbreak o = b.outbreak();
        if (!OUTBREAKS.containsValue(o)) return;
        ServerLevel level = b.level();
        Vec3 c = b.at();
        if (b.bloodRadius() > 0) burst(o, level, c, null, b.bloodRadius(), 4);
        if (!b.outbreakMotif()) return;
        double r = PlagueRules.OUTBREAK_RADIUS;
        LivingEntity owner = o.ctx.caster();
        boolean people = level.getGameRules().getBoolean(PEOPLE);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r), x -> x.isAlive() && !x.isSpectator())) {
            if (e.getBoundingBox().getCenter().distanceToSqr(c) > r * r) continue;
            if (!PlagueRules.mayCatch(kind(owner, e), people, pvp(owner, e))) continue;
            hurt(o, e, ModDamageTypes.CORROSIVE, o.ctx.profile().damage() * PlagueRules.OUTBREAK_SHARE);
        }
        burst(o, level, c, null, r, 8);
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.SLIME_DEATH, SoundSource.HOSTILE, 1.0f, 0.5f);
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        OUTBREAKS.clear();
        HOSTS.clear();
        IMMUNE.clear();
        WARDED.clear();
        BURSTS.clear();
        DIED.clear();
    }

    // --- the panel -----------------------------------------------------------------------------------

    static void apply(ServerPlayer player, RelicGenome genome, Rite rite, PanelAction action) {
        Strain base = ContagionRite.base(rite);
        StrainBook book = StrainBook.get(player.server);
        Strain strain = book.of(player.getUUID(), genome.seed(), base);
        StrainPanel.Change change = StrainPanel.apply(rite, strain, base, action);
        if (change == null) return;
        Outbreak o = OUTBREAKS.get(StrainBook.key(player.getUUID(), genome.seed()));
        if (change.what().equals(StrainPanel.PURGE)) {
            if (o == null || o.hosts.isEmpty()) return;
            long now = player.level().getGameTime();
            int n = o.hosts.size();
            for (Host h : List.copyOf(o.hosts)) recover(h, now);
            tell(player, Component.translatable("message.relicforge.rite.contagion.purged", n));
            return;
        }
        Strain next = StrainPanel.changed(strain, base, change);
        book.put(player.getUUID(), genome.seed(), next);
        if (o != null) o.strain = next;
        switch (change.what()) {
            case StrainPanel.EVOLVE -> {
                tell(player, Component.translatable("message.relicforge.rite.contagion.evolved",
                        Component.translatable("panel.relicforge.plague.name." + change.value()), ContagionRite.roman(next.tier(change.value())))
                        .withStyle(ChatFormatting.GREEN));
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            case StrainPanel.PANDEMIC -> {
                boolean on = next.pandemic();
                if (on) com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/contagion_mythic");
                tell(player, Component.translatable(on ? "message.relicforge.rite.contagion.pandemic_on" : "message.relicforge.rite.contagion.pandemic_off")
                        .withStyle(on ? ChatFormatting.RED : ChatFormatting.GRAY));
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(),
                        on ? SoundEvents.WITHER_AMBIENT : SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, on ? 0.5f : 1.0f);
            }
            case StrainPanel.RESET -> tell(player, Component.translatable("message.relicforge.rite.contagion.reset"));
            default -> {}
        }
    }

    // --- bits ----------------------------------------------------------------------------------------

    /** Every host recovers (its owner left). */
    private static void end(Outbreak o) {
        long now = o.ctx.level().getGameTime();
        for (Host h : List.copyOf(o.hosts)) recover(h, now);
    }

    private static void forgetOld(long now) {
        WARDED.values().removeIf(t -> t <= now);
        DIED.values().removeIf(t -> t < now);
        IMMUNE.values().forEach(m -> m.values().removeIf(t -> t <= now));
        IMMUNE.values().removeIf(Map::isEmpty);
    }

    /** Whether {@code e} carries a strain (for other systems: Jade, tooltips). */
    public static boolean infected(LivingEntity e) {
        return HOSTS.containsKey(e.getUUID());
    }

    private static Vector3f color(Outbreak o) {
        if (o.strain != null && o.strain.pandemic()) return new Vector3f(0.75f, 0.2f, 0.15f);
        String lead = o.ctx.genome().elements().isEmpty() ? "" : o.ctx.genome().elements().get(0);
        int rgb = ElementStyle.of(lead).color();
        // Every strain reads as sickly: its element's colour pulled toward a bilious green.
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        return new Vector3f(r * 0.45f + 0.62f * 0.55f, g * 0.45f + 0.76f * 0.55f, b * 0.45f + 0.29f * 0.55f);
    }

    private static void puff(ServerLevel level, Outbreak o, Vec3 at, int count, double spread) {
        level.sendParticles(new DustParticleOptions(color(o), 1.1f), at.x, at.y, at.z, count, spread, spread * 0.6, spread, 0.01);
    }

    private static void trail(ServerLevel level, Outbreak o, Vec3 from, Vec3 to, int steps) {
        DustParticleOptions dust = new DustParticleOptions(color(o), 0.9f);
        for (int i = 0; i <= steps; i++) {
            Vec3 p = from.lerp(to, i / (double) steps);
            level.sendParticles(dust, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    private static void tell(ServerPlayer player, Component c) {
        player.displayClientMessage(c, true);
    }

    /** A press that did nothing: why, with the refused thunk (Juice). */
    private static void refuse(ServerPlayer player, Component why) {
        com.jams.relicforge.juice.Juice.refused(player, why);
    }
}
