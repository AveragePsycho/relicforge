package com.jams.relicforge.dream;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.dream.DreamJournal;
import com.jams.relicforge.core.dream.DreamPanel;
import com.jams.relicforge.core.dream.DreamSpec;
import com.jams.relicforge.core.dream.DreamTheme;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DreamwalkerRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Dreamwalker in play (cornerstone idea 25, core.rite.DreamwalkerRite). Lulled creatures sleep where they stand
 * (stunned, their aim dropped, a "z" drifting up now and then) until their time is up or something hurts them. Walking
 * into one's dream builds a small round arena for it in the pocket dimension (west of the realm grid, north of the duel
 * strip: X 8192 on, Z -24576) and takes the walkers there through DimensionTravel, so a crash or a log-out finds them
 * home again. Its fears come in waves; clearing the last wins what the walkers came for, and everyone wakes where they
 * lay. The time running out, the sleeper waking, or every walker falling (a fall in a dream only wakes you) ends it
 * empty-handed. The trophy journal is on the relic's stack (core.dream.DreamJournal).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DreamService {
    private DreamService() {}

    /** The stack tag holding the trophy journal. */
    public static final String TAG = "RelicDreams";
    /** Fears carry this tag (no drops, no experience); a creature whose dream was walked keeps {@link #DREAMT}. */
    static final String FEAR = "relicforge_dream_fear", DREAMT = "RelicDreamt", VISITED = "RelicDreamVisit";
    static final int ARENA_X = 8192, ARENA_Y = 120, ARENA_Z = -24576, SPACING = 96, SLOTS = 32;
    /** Fears stand this far from the middle when they come. */
    static final double FEAR_RING = 8;
    /** Holds a sleeper's chunk while its dream is walked (let go by hand; never saved). */
    static final TicketType<ChunkPos> SLEEPER_TICKET = TicketType.create("relicforge_dream_sleeper", Comparator.comparingLong(ChunkPos::toLong));
    private static final AttributeModifier.Operation TOTAL = AttributeModifier.Operation.MULTIPLY_TOTAL;
    private static final UUID FEAR_HEALTH = UUID.fromString("5d2b8f8e-63a1-4f0c-9d47-2a7c1b3e9f15");

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            DreamSpec spec = DreamSpec.of(rite);
            Dream d = dreamOf(p.getUUID());
            if (d != null) {
                if (DreamwalkerRite.WAKE.equals(action)) wake(p.server, d, p.getUUID());
                else shove(p, ctx, spec);
            } else if (DreamwalkerRite.VISIT.equals(action)) {
                LivingEntity s = sleeperLookedAt(p);
                if (s != null) visit(p, ctx, s);
            } else {
                LivingEntity t = lookedAt(p);
                if (t == null) return Targeting.Hit.none();
                if (enterable(t, spec)) enter(p, ctx, spec, t);
                else lull(p, ctx, spec, t);
            }
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (dreamOf(player.getUUID()) != null) return null;
            DreamSpec spec = DreamSpec.of(rite);
            if (DreamwalkerRite.VISIT.equals(action)) {
                LivingEntity s = sleeperLookedAt(player);
                if (s == null) return Component.translatable("message.relicforge.dreamwalker.no_sleeper");
                if (visited(s)) return Component.translatable("message.relicforge.dreamwalker.visited");
                return null;
            }
            LivingEntity t = lookedAt(player);
            if (t == null) return Component.translatable("message.relicforge.dreamwalker.no_target");
            if (t instanceof Player) return Component.translatable("message.relicforge.dreamwalker.awake");
            if (EffectPrimitives.boss(t) && !spec.bosses()) return Component.translatable("message.relicforge.dreamwalker.too_strong");
            if (!enterable(t, spec)) return null; // a lull
            if (t.getPersistentData().getBoolean(DREAMT)) return Component.translatable("message.relicforge.dreamwalker.dreamt");
            if (DimensionTravel.ours(player.level().dimension())) return Component.translatable("message.relicforge.dreamwalker.here");
            if (freeSlot() < 0 || player.server.getLevel(ModDimensions.POCKET) == null) return Component.translatable("message.relicforge.dreamwalker.crowded");
            return null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return DreamwalkerRite.actions(dreamOf(player.getUUID()) != null);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return DreamPanel.page(DreamSpec.of(rite), journal(stack), status(player));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            if (action.widget().equals(DreamPanel.TAKE)) {
                if (dreamOf(player.getUUID()) == null) setJournal(player, stack, journal(stack).withTake(action.value()));
            } else if (action.widget().equals(DreamPanel.WAKE)) {
                Dream d = dreamOf(player.getUUID());
                if (d != null) wake(player.server, d, player.getUUID());
            }
        }
    };

    // --- the journal on the stack ----------------------------------------------------------------------

    public static DreamJournal journal(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? DreamJournal.NEW : DreamJournal.fromJson(tag.getString(TAG));
    }

    static void setJournal(Player p, ItemStack stack, DreamJournal j) {
        if (stack.isEmpty() || j.equals(journal(stack))) return;
        stack.getOrCreateTag().putString(TAG, j.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    // --- looking -------------------------------------------------------------------------------------

    /** The creature the bearer looks at within reach and in plain sight, allies and players PvP spares aside. */
    @Nullable
    static LivingEntity lookedAt(ServerPlayer p) {
        LivingEntity e = along(p, e2 -> !Allies.of(p, e2) || e2 instanceof AbstractVillager);
        return e instanceof Player && !Allies.pvp(p, e) ? null : e;
    }

    /** A sleeper the bearer may visit: a villager in its bed, or an ally asleep in theirs (being an ally is their leave). */
    @Nullable
    static LivingEntity sleeperLookedAt(ServerPlayer p) {
        return along(p, e -> e.isSleeping() && (e instanceof Villager || e instanceof Player && Allies.of(p, e)));
    }

    @Nullable
    private static LivingEntity along(ServerPlayer p, java.util.function.Predicate<LivingEntity> fits) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(DreamSpec.REACH));
        var wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getLocation();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity raw : p.level().getEntities(p, new AABB(eye, stop).inflate(1.0), e -> e.isPickable() || e instanceof LivingEntity)) {
            LivingEntity e = Targeting.living(raw);
            if (e == null || e == p || !e.isAlive() || e.isSpectator() || !fits.test(e)) continue;
            var hit = raw.getBoundingBox().inflate(0.3).clip(eye, stop);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    // --- sleep and drowsiness ---------------------------------------------------------------------------

    private record Sleeper(ResourceKey<Level> dim, long until) {}

    private static final Map<UUID, Sleeper> SLEEPERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DROWSY = new ConcurrentHashMap<>();
    /** Set while the nightmare motif hurts a sleeper, so its hurt doesn't wake it. */
    private static boolean nightmare;

    public static boolean asleep(LivingEntity e) {
        Sleeper s = SLEEPERS.get(e.getUUID());
        return s != null && s.until() > e.level().getGameTime();
    }

    public static boolean drowsy(LivingEntity e) {
        Long until = DROWSY.get(e.getUUID());
        return until != null && until > e.level().getGameTime();
    }

    /** Puts {@code e} to sleep for {@code ticks} (no player, no boss). */
    static void sleep(LivingEntity e, int ticks) {
        if (e instanceof Player || EffectPrimitives.boss(e) || !e.isAlive()) return;
        long until = e.level().getGameTime() + ticks;
        Sleeper had = SLEEPERS.get(e.getUUID());
        SLEEPERS.put(e.getUUID(), new Sleeper(e.level().dimension(), had == null ? until : Math.max(until, had.until())));
        DROWSY.remove(e.getUUID());
        hold(e);
    }

    private static void hold(LivingEntity e) {
        e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), 30, 0, false, false));
        if (e instanceof Mob m) {
            m.setTarget(null);
            m.getNavigation().stop();
        }
    }

    static void rouse(LivingEntity e) {
        if (SLEEPERS.remove(e.getUUID()) != null) e.removeEffect(ModEffects.STUNNED.get());
    }

    static void makeDrowsy(LivingEntity e, int ticks) {
        DROWSY.merge(e.getUUID(), e.level().getGameTime() + ticks, Math::max);
        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.min(ticks, e instanceof Player ? 40 : ticks), 0, false, true));
    }

    /** Whether a cast at {@code t} walks into its dream (it sleeps, or it's a drowsy boss and the relic reaches bosses). */
    static boolean enterable(LivingEntity t, DreamSpec spec) {
        if (t instanceof Player) return false;
        if (EffectPrimitives.boss(t)) return spec.bosses() && drowsy(t);
        return asleep(t) || t instanceof Villager v && v.isSleeping();
    }

    /** The cast at something awake: it falls asleep where it stands (a boss only grows drowsy). */
    static void lull(ServerPlayer p, CastContext ctx, DreamSpec spec, LivingEntity t) {
        if (t instanceof Player) return;
        ServerLevel level = p.serverLevel();
        int ticks = spec.lullSeconds() * 20;
        if (EffectPrimitives.boss(t)) {
            if (!spec.bosses()) return;
            makeDrowsy(t, ticks + 60);
        } else {
            sleep(t, ticks);
        }
        Visuals.send(level, VfxPacket.Kind.SWIRL, ctx.genome(), t.position().add(0, t.getBbHeight() + 0.3, 0), Vec3.ZERO, t.getBbWidth() * 0.6f + 0.3f, 1);
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), CornerstoneSounds.DREAM.cast(), SoundSource.PLAYERS, 1f, 0.5f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.DREAM.pulse(), SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    /** The drowse payload: drowsy for {@code ticks}, and asleep at once if it's badly hurt. */
    public static void drowse(LivingEntity target, LivingEntity by, int ticks) {
        if (target == by || !target.isAlive() || target instanceof Player && !Allies.pvp(by, target)) return;
        boolean low = target.getHealth() <= target.getMaxHealth() * DreamSpec.DROWSE_SLEEPS_BELOW;
        if (low && !(target instanceof Player) && !EffectPrimitives.boss(target)) sleep(target, ticks);
        else makeDrowsy(target, ticks);
    }

    /**
     * The nightmare motif: every sleeper (and drowsy creature) near the caster that's fair game is hurt through its
     * dream at {@code power} of the relic's damage, without waking; the drowsy go under.
     */
    public static void nightmare(CastContext ctx, double power) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo()) return;
        for (LivingEntity e : Targeting.around(ctx, p.position(), DreamSpec.NIGHTMARE_REACH)) {
            boolean sleeping = asleep(e);
            if (!sleeping && !drowsy(e) || Allies.of(p, e)) continue;
            nightmare = true;
            try {
                AfflictionService.damage(ctx, e, ctx.profile().damage() * power * ctx.intensity());
            } finally {
                nightmare = false;
            }
            Visuals.send(ctx.level(), VfxPacket.Kind.SWIRL, ctx.genome(), e.position().add(0, e.getBbHeight() + 0.3, 0), Vec3.ZERO, 0.5f, 2);
            if (!sleeping && !EffectPrimitives.boss(e)) sleep(e, 80);
        }
    }

    private static void tickSleepers(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, Sleeper>> it = SLEEPERS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Sleeper> en = it.next();
            ServerLevel level = server.getLevel(en.getValue().dim());
            Entity e = level == null ? null : level.getEntity(en.getKey());
            if (!(e instanceof LivingEntity le) || !le.isAlive()) {
                it.remove();
                continue;
            }
            if (en.getValue().until() <= level.getGameTime() && dreamOfSleeper(en.getKey()) == null) {
                it.remove();
                le.removeEffect(ModEffects.STUNNED.get());
                continue;
            }
            hold(le);
            if ((now + en.getKey().hashCode()) % 40 == 0) drift(level, le);
        }
        DROWSY.entrySet().removeIf(en -> en.getValue() < now - 200);
    }

    /** A "z" drifting up off a sleeper and fading. */
    private static void drift(ServerLevel level, LivingEntity e) {
        Vec3 at = e.position().add(0.2, e.getBbHeight() + 0.25, 0);
        var z = Props.text(level, at, Component.literal("z").withStyle(ChatFormatting.WHITE), 0.6f, true);
        if (z == null) return;
        Props.turn(z, new Quaternionf(), 1.1f, 20);
        RelicScheduler.later(10, () -> Props.move(z, at.add(0.15, 0.35, 0)));
        RelicScheduler.later(22, () -> Props.remove(z));
    }

    /** Hurting a sleeper wakes it, and ends any dream being walked in it; the nightmare motif's hurt doesn't. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (nightmare || e.level().isClientSide()) return;
        Dream walking = dreamOf(e.getUUID());
        if (walking != null) return; // a walker hurt in the dream: the dream's own business
        if (!SLEEPERS.containsKey(e.getUUID())) return;
        rouse(e);
        Dream d = dreamOfSleeper(e.getUUID());
        if (d != null) end(e.getServer(), d, false, "woken");
    }

    // --- visiting -------------------------------------------------------------------------------------------

    static boolean visited(LivingEntity sleeper) {
        return sleeper.getPersistentData().getLong(VISITED) == night(sleeper.level());
    }

    private static long night(Level level) {
        return (level.getDayTime() + 12000) / 24000 + 1;
    }

    /** A visit to a sleeper's dream: both rest easier, once a sleeper a night (a villager restocks too). */
    static void visit(ServerPlayer p, CastContext ctx, LivingEntity sleeper) {
        if (visited(sleeper)) return;
        sleeper.getPersistentData().putLong(VISITED, night(sleeper.level()));
        int ticks = DreamSpec.VISIT_SECONDS * 20;
        for (LivingEntity e : List.of(p, sleeper)) {
            e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400, 0, false, true));
            e.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, 1, false, true));
            e.addEffect(new MobEffectInstance(MobEffects.LUCK, ticks * 2, 0, false, true));
        }
        if (sleeper instanceof Villager v) {
            v.restock();
            v.getGossips().add(p.getUUID(), GossipType.MINOR_POSITIVE, 10);
        }
        ServerLevel level = p.serverLevel();
        Visuals.send(level, VfxPacket.Kind.SWIRL, ctx.genome(), sleeper.position().add(0, 0.8, 0), Vec3.ZERO, 0.8f, 1);
        Visuals.send(level, VfxPacket.Kind.HEAL, ctx.genome(), p.position().add(0, 1, 0), Vec3.ZERO, 0.8f, 1);
        RelicSounds.play(level, sleeper.getX(), sleeper.getY(), sleeper.getZ(), CornerstoneSounds.DREAM.pulse(), SoundSource.PLAYERS, 1f, 1.2f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
    }

    // --- dreams --------------------------------------------------------------------------------------------

    private static final class Dream {
        final int slot;
        final BlockPos center;
        final UUID owner;
        final long seed;
        final RelicGenome genome;
        final CastContext ctx;
        final DreamSpec spec;
        final DreamTheme theme;
        final Set<String> kinds;
        final String kind;
        final boolean boss;
        final String take;
        final double reward;
        final double fearHealth;
        final UUID sleeper;
        final ResourceKey<Level> sleeperDim;
        final ChunkPos held;
        final Map<String, Object> dreamerName;
        final double sleeperWidth;
        final Set<UUID> walkers = new java.util.LinkedHashSet<>();
        final Set<UUID> fears = new HashSet<>();
        final List<Entity> props = new ArrayList<>();
        final long until;
        int wave;
        long nextWave;

        Dream(int slot, ServerPlayer owner, CastContext ctx, DreamSpec spec, LivingEntity sleeper, DreamJournal journal, long now) {
            this.slot = slot;
            this.center = new BlockPos(ARENA_X + slot * SPACING, ARENA_Y, ARENA_Z);
            this.owner = owner.getUUID();
            this.seed = ctx.genome().seed();
            this.genome = ctx.genome();
            this.ctx = ctx.withIntensity(1.0);
            this.spec = spec;
            this.kinds = kindsOf(sleeper);
            this.theme = DreamTheme.of(kinds);
            this.kind = EntityType.getKey(sleeper.getType()).toString();
            this.boss = EffectPrimitives.boss(sleeper);
            this.take = journal.takeFor(kind, boss);
            this.reward = spec.rewardWith(journal.kinds());
            this.fearHealth = spec.fearHealthKnowing(journal.of(kind));
            this.sleeper = sleeper.getUUID();
            this.sleeperDim = sleeper.level().dimension();
            this.held = new ChunkPos(sleeper.blockPosition());
            this.dreamerName = sleeper.hasCustomName() ? Txt.lit(sleeper.getName().getString()) : Txt.of(sleeper.getType().getDescriptionId());
            this.sleeperWidth = sleeper.getBbWidth();
            this.until = now + spec.dreamSeconds() * 20L;
            this.nextWave = now + 50;
        }
    }

    private static final List<Dream> DREAMS = new ArrayList<>();

    @Nullable
    /** Whether {@code walker} walks a dream now (a death there only wakes them). */
    public static boolean dreaming(UUID walker) {
        return dreamOf(walker) != null;
    }

    private static Dream dreamOf(UUID walker) {
        for (Dream d : DREAMS) if (d.walkers.contains(walker)) return d;
        return null;
    }

    @Nullable
    private static Dream dreamOfSleeper(UUID sleeper) {
        for (Dream d : DREAMS) if (d.sleeper.equals(sleeper)) return d;
        return null;
    }

    /** Whether {@code e} is walking a dream now (other systems leave dreamers be where that matters). */
    public static boolean dreaming(Entity e) {
        return dreamOf(e.getUUID()) != null;
    }

    @Nullable
    static DreamPanel.Dreaming status(ServerPlayer p) {
        Dream d = dreamOf(p.getUUID());
        if (d == null) return null;
        long now = p.server.overworld().getGameTime();
        return new DreamPanel.Dreaming(d.theme.id(), d.dreamerName, Math.max(1, d.wave), d.spec.waves(), d.fears.size(),
                (int) Math.max(0, Math.ceil((d.until - now) / 20.0)));
    }

    /** What a creature is, for its dream (core.dream.DreamTheme). */
    static Set<String> kindsOf(LivingEntity e) {
        Set<String> out = new HashSet<>();
        MobType t = e.getMobType();
        if (t == MobType.UNDEAD) out.add(DreamTheme.UNDEAD);
        if (t == MobType.ARTHROPOD) out.add(DreamTheme.ARTHROPOD);
        if (t == MobType.WATER || e instanceof WaterAnimal) out.add(DreamTheme.AQUATIC);
        if (t == MobType.ILLAGER) out.add(DreamTheme.ILLAGER);
        if (e instanceof AbstractVillager) out.add(DreamTheme.VILLAGER);
        if (e instanceof Player) out.add(DreamTheme.PLAYER);
        if (e instanceof AbstractGolem) out.add(DreamTheme.GOLEM);
        if (e instanceof Animal) out.add(DreamTheme.ANIMAL);
        if (e instanceof EnderMan || e instanceof Endermite || e instanceof Shulker || e.getType() == EntityType.ENDER_DRAGON) out.add(DreamTheme.ENDER);
        if (e instanceof com.jams.relicforge.entity.Facsimile) out.add(DreamTheme.FACSIMILE);
        if (e.fireImmune() && !out.contains(DreamTheme.UNDEAD) || e.level().dimension() == Level.NETHER) out.add(DreamTheme.NETHER);
        return out;
    }

    /** Walks into {@code sleeper}'s dream, with allies standing close at Mythic. */
    static void enter(ServerPlayer p, CastContext ctx, DreamSpec spec, LivingEntity sleeper) {
        MinecraftServer server = p.server;
        ServerLevel arena = server.getLevel(ModDimensions.POCKET);
        int slot = freeSlot();
        if (arena == null || slot < 0 || DimensionTravel.ours(p.level().dimension()) || sleeper.getPersistentData().getBoolean(DREAMT)) return;
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        long now = server.overworld().getGameTime();
        Dream d = new Dream(slot, p, ctx, spec, sleeper, journal(stack), now);
        List<ServerPlayer> walkers = new ArrayList<>(List.of(p));
        if (spec.shared()) {
            for (ServerPlayer o : p.serverLevel().players()) {
                if (walkers.size() >= DreamSpec.MAX_WALKERS) break;
                if (o == p || o.distanceTo(p) > DreamSpec.PARTY_REACH || !Allies.takesAlong(p, o) || dreaming(o)
                        || com.jams.relicforge.effect.DuelService.duelling(o)) continue;
                walkers.add(o);
            }
        }
        forceChunks(arena, d, true);
        build(arena, d);
        ServerLevel from = p.serverLevel();
        from.getChunkSource().addRegionTicket(SLEEPER_TICKET, d.held, 2, d.held);
        int i = 0;
        for (ServerPlayer w : walkers) {
            Vec3 lay = w.position();
            Visuals.send(from, VfxPacket.Kind.SWIRL, ctx.genome(), lay.add(0, 1, 0), Vec3.ZERO, 0.9f, 1);
            double a = i++ * Math.PI * 2 / walkers.size();
            Vec3 at = Vec3.atBottomCenterOf(d.center).add(Math.cos(a) * 1.5, 0, Math.sin(a) * 1.5);
            if (!DimensionTravel.send(w, ModDimensions.POCKET, at, w.getYRot())) continue;
            w.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
            d.walkers.add(w.getUUID());
            RelicSounds.play(from, lay.x, lay.y, lay.z, CornerstoneSounds.DREAM.cast(), SoundSource.PLAYERS, 1f, 0.4f);
        }
        if (d.walkers.isEmpty()) {
            from.getChunkSource().removeRegionTicket(SLEEPER_TICKET, d.held, 2, d.held);
            teardown(arena, d);
            forceChunks(arena, d, false);
            return;
        }
        sleeper.getPersistentData().putBoolean(DREAMT, true);
        if (!d.boss) sleep(sleeper, spec.dreamSeconds() * 20 + 100);
        DREAMS.add(d);
        RelicSounds.play(arena, d.center.getX(), d.center.getY(), d.center.getZ(), SoundEvents.AMBIENT_CAVE.get(), SoundSource.AMBIENT, 1.2f, 0.6f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/dreamwalker");
        if (d.walkers.size() > 1) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/dreamwalker_mythic");
    }

    // --- the arena -----------------------------------------------------------------------------------------

    private static void build(ServerLevel level, Dream d) {
        java.util.Random rng = new java.util.Random(d.seed ^ d.sleeper.getLeastSignificantBits());
        int r = DreamTheme.RADIUS + 1;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                boolean inside = DreamTheme.floor(dx, dz);
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (inside) {
                    at.set(d.center.getX() + dx, d.center.getY() - 2, d.center.getZ() + dz);
                    level.setBlock(at, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    at.setY(d.center.getY() - 1);
                    level.setBlock(at, state(d.theme.floor().get(rng.nextInt(d.theme.floor().size()))), Block.UPDATE_CLIENTS);
                    if (dist > 3 && rng.nextDouble() < 0.07) {
                        at.setY(d.center.getY());
                        BlockState s = state(d.theme.scatter().get(rng.nextInt(d.theme.scatter().size())));
                        if (s.canSurvive(level, at)) level.setBlock(at, s, Block.UPDATE_CLIENTS);
                    }
                } else if (dist <= r + 0.5) {
                    for (int dy = -1; dy <= DreamTheme.WALL; dy++) {
                        at.set(d.center.getX() + dx, d.center.getY() + dy, d.center.getZ() + dz);
                        level.setBlock(at, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        // The tangle: pieces of what the dreamer is, hanging and turning slowly in the air.
        for (int i = 0; i < 10; i++) {
            double a = rng.nextDouble() * Math.PI * 2, dist = 4 + rng.nextDouble() * 7;
            Vec3 p = Vec3.atBottomCenterOf(d.center).add(Math.cos(a) * dist, 3 + rng.nextDouble() * 4, Math.sin(a) * dist);
            Quaternionf turn = new Quaternionf().rotateXYZ(rng.nextFloat() * 3, rng.nextFloat() * 3, rng.nextFloat() * 3);
            var prop = Props.block(level, p, state(d.theme.tangle().get(rng.nextInt(d.theme.tangle().size()))), 0.6f + rng.nextFloat() * 0.6f, turn, false);
            if (prop != null) d.props.add(prop);
        }
    }

    private static BlockState state(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Block b = key == null ? null : BuiltInRegistries.BLOCK.get(key);
        return b == null ? Blocks.STONE.defaultBlockState() : b.defaultBlockState();
    }

    private static void teardown(ServerLevel level, Dream d) {
        int r = DreamTheme.RADIUS + 2;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dy = -2; dy <= DreamTheme.WALL + 1; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    at.set(d.center.getX() + dx, d.center.getY() + dy, d.center.getZ() + dz);
                    if (!level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        for (Entity e : d.props) Props.remove(e);
        AABB box = new AABB(d.center).inflate(r + 2, 12, r + 2);
        for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) e.discard();
    }

    private static void forceChunks(ServerLevel level, Dream d, boolean force) {
        int r = DreamTheme.RADIUS + 2;
        for (int cx = (d.center.getX() - r) >> 4; cx <= (d.center.getX() + r) >> 4; cx++) {
            for (int cz = (d.center.getZ() - r) >> 4; cz <= (d.center.getZ() + r) >> 4; cz++) level.setChunkForced(cx, cz, force);
        }
    }

    private static int freeSlot() {
        for (int s = 0; s < SLOTS; s++) {
            final int slot = s;
            if (DREAMS.stream().noneMatch(d -> d.slot == slot)) return s;
        }
        return -1;
    }

    // --- the fight ------------------------------------------------------------------------------------------

    private static void tickDreams(MinecraftServer server) {
        ServerLevel arena = server.getLevel(ModDimensions.POCKET);
        long now = server.overworld().getGameTime();
        for (Dream d : new ArrayList<>(DREAMS)) {
            if (arena == null || now >= d.until) {
                end(server, d, false, "faded");
                continue;
            }
            // Walkers who left (logged out, or wandered off somehow) are out of it.
            d.walkers.removeIf(id -> {
                ServerPlayer w = server.getPlayerList().getPlayer(id);
                return w == null || w.level() != arena || w.distanceToSqr(Vec3.atBottomCenterOf(d.center)) > 30 * 30;
            });
            if (d.walkers.isEmpty()) {
                end(server, d, false, null);
                continue;
            }
            ServerLevel home = server.getLevel(d.sleeperDim);
            Entity sleeper = home == null ? null : home.getEntity(d.sleeper);
            if (!(sleeper instanceof LivingEntity s) || !s.isAlive()) {
                end(server, d, false, "woken");
                continue;
            }
            d.fears.removeIf(id -> !(arena.getEntity(id) instanceof LivingEntity f) || !f.isAlive());
            if (now % 20 == 0) aim(server, arena, d);
            if (d.fears.isEmpty() && now >= d.nextWave) {
                if (d.wave >= d.spec.waves()) {
                    end(server, d, true, null);
                    continue;
                }
                d.wave++;
                wave(arena, d, s);
                d.nextWave = now + 40;
            }
        }
    }

    /** The next wave of fears, round the edge; with the last of a boss's dream, its memory. */
    private static void wave(ServerLevel arena, Dream d, LivingEntity sleeper) {
        java.util.Random rng = new java.util.Random(d.seed + d.wave * 31L);
        int n = d.spec.fearsFor(d.walkers.size());
        double start = rng.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            String id = d.theme.fears().get(rng.nextInt(d.theme.fears().size()));
            Mob fear = spawn(arena, d, id, start + i * Math.PI * 2 / n, d.fearHealth);
            if (fear != null) fear.setCustomName(Component.translatable("entity.relicforge.dream_fear", fear.getType().getDescription()));
        }
        if (d.boss && d.wave == d.spec.waves()) {
            Mob memory = spawn(arena, d, DreamTheme.memory(d.kinds, d.sleeperWidth), start + Math.PI, 1);
            if (memory != null) {
                double hp = Math.max(60, Math.min(400, sleeper.getMaxHealth() * 0.35));
                var health = memory.getAttribute(Attributes.MAX_HEALTH);
                if (health != null) health.setBaseValue(hp);
                memory.setHealth((float) hp);
                memory.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 20 * 600, 1, false, false));
                memory.setGlowingTag(true);
                memory.setCustomName(Component.translatable("entity.relicforge.dream_memory", sleeper.getDisplayName()));
            }
        }
        RelicSounds.play(arena, d.center.getX(), d.center.getY(), d.center.getZ(), SoundEvents.WARDEN_NEARBY_CLOSER, SoundSource.HOSTILE, 1f, 0.7f + d.wave * 0.1f);
    }

    @Nullable
    private static Mob spawn(ServerLevel arena, Dream d, String id, double angle, double healthShare) {
        EntityType<?> type = EntityType.byString(id).orElse(null);
        if (type == null || !(type.create(arena) instanceof Mob mob)) return null;
        Vec3 at = Vec3.atBottomCenterOf(d.center).add(Math.cos(angle) * FEAR_RING, 0, Math.sin(angle) * FEAR_RING);
        mob.moveTo(at.x, at.y, at.z, (float) Math.toDegrees(angle) + 90, 0);
        mob.finalizeSpawn(arena, arena.getCurrentDifficultyAt(BlockPos.containing(at)), MobSpawnType.MOB_SUMMONED, null, null);
        mob.addTag(FEAR);
        mob.setPersistenceRequired();
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) mob.setDropChance(slot, 0);
        if (healthShare < 0.999) {
            var health = mob.getAttribute(Attributes.MAX_HEALTH);
            if (health != null) health.addPermanentModifier(new AttributeModifier(FEAR_HEALTH, "dream fear", healthShare - 1, TOTAL));
            mob.setHealth(mob.getMaxHealth());
        }
        if (!arena.addFreshEntity(mob)) return null;
        d.fears.add(mob.getUUID());
        Visuals.send(arena, VfxPacket.Kind.SUMMON, d.genome, at, Vec3.ZERO, mob.getBbWidth(), 1);
        return mob;
    }

    /** Every fear goes for the nearest walker (a wolf's anger set on them). */
    private static void aim(MinecraftServer server, ServerLevel arena, Dream d) {
        List<ServerPlayer> ws = new ArrayList<>();
        for (UUID id : d.walkers) {
            ServerPlayer w = server.getPlayerList().getPlayer(id);
            if (w != null && !w.isCreative() && !w.isSpectator()) ws.add(w);
        }
        if (ws.isEmpty()) return;
        for (UUID id : d.fears) {
            if (!(arena.getEntity(id) instanceof Mob m)) continue;
            ServerPlayer near = ws.stream().min(Comparator.comparingDouble(w -> w.distanceToSqr(m))).orElse(null);
            if (near == null) continue;
            if (m.getTarget() != near) m.setTarget(near);
            if (m instanceof NeutralMob angry) {
                angry.setPersistentAngerTarget(near.getUUID());
                angry.startPersistentAngerTimer();
            }
        }
    }

    /** In a dream, the cast shoves every fear round the walker back and hurts it. */
    static void shove(ServerPlayer p, CastContext ctx, DreamSpec spec) {
        Dream d = dreamOf(p.getUUID());
        if (d == null) return;
        ServerLevel level = p.serverLevel();
        double share = DreamSpec.SHOVE_SHARE * (spec.lucid() ? 1.5 : 1);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(DreamSpec.SHOVE_RADIUS),
                e -> d.fears.contains(e.getUUID()))) {
            Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-4) away = p.getLookAngle().multiply(1, 0, 1);
            away = away.normalize();
            e.push(away.x * 1.2, 0.35, away.z * 1.2);
            e.hurtMarked = true;
            AfflictionService.damage(ctx, e, ctx.profile().damage() * share);
        }
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), p.position().add(0, 0.1, 0), Vec3.ZERO, (float) DreamSpec.SHOVE_RADIUS, 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.DREAM.end(), SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    // --- waking ------------------------------------------------------------------------------------------------

    /** One walker wakes (the wake press, or a fall in the dream); the dream goes on for anyone left in it. */
    static void wake(MinecraftServer server, Dream d, UUID walker) {
        if (!d.walkers.remove(walker)) return;
        ServerPlayer w = server.getPlayerList().getPlayer(walker);
        if (w != null) sendHome(w, false);
        if (d.walkers.isEmpty()) end(server, d, false, null);
    }

    /** The dream ends: won (what was walked for is taken out), or not; everyone in it wakes where they lay. */
    static void end(MinecraftServer server, Dream d, boolean won, @Nullable String why) {
        if (!DREAMS.remove(d)) return;
        ServerLevel arena = server.getLevel(ModDimensions.POCKET);
        ServerLevel home = server.getLevel(d.sleeperDim);
        Entity sleeper = home == null ? null : home.getEntity(d.sleeper);
        ServerPlayer owner = server.getPlayerList().getPlayer(d.owner);
        List<ServerPlayer> walkers = new ArrayList<>();
        for (UUID id : d.walkers) {
            ServerPlayer w = server.getPlayerList().getPlayer(id);
            if (w != null) walkers.add(w);
        }
        for (ServerPlayer w : walkers) sendHome(w, won);
        if (won && owner != null) reward(owner, d, sleeper instanceof LivingEntity s && s.isAlive() ? s : null);
        // Those who walked in with the owner share the fight's experience (what was taken out is the owner's).
        if (won) for (ServerPlayer w : walkers) if (!w.getUUID().equals(d.owner)) ExperienceOrb.award(w.serverLevel(), w.position(), d.boss ? 40 : 10);
        if (!won && why != null) for (ServerPlayer w : walkers) Juice.refused(w, Component.translatable("message.relicforge.dreamwalker." + why).withStyle(ChatFormatting.GRAY));
        if (sleeper instanceof LivingEntity s) rouse(s);
        if (home != null) home.getChunkSource().removeRegionTicket(SLEEPER_TICKET, d.held, 2, d.held);
        if (arena != null) {
            teardown(arena, d);
            forceChunks(arena, d, false);
        }
    }

    private static void sendHome(ServerPlayer w, boolean won) {
        if (w.level().dimension().equals(ModDimensions.POCKET)) DimensionTravel.returnHome(w);
        if (!won) w.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false));
        w.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20, 0, false, false));
        RelicSounds.play(w.level(), w.getX(), w.getY(), w.getZ(), CornerstoneSounds.DREAM.cast(), SoundSource.PLAYERS, 1f, won ? 1.4f : 0.5f);
    }

    /** What the dream was walked for, taken out; and its trophy on the shelf. */
    private static void reward(ServerPlayer p, Dream d, @Nullable LivingEntity sleeper) {
        ItemStack stack = ThrallService.relicStack(p, d.seed);
        String took = d.take;
        if (sleeper != null) {
            switch (d.take) {
                case DreamJournal.WEAKNESS -> {
                    int ticks = (int) Math.round((d.boss ? DreamSpec.BOSS_WEAKNESS_SECONDS : DreamSpec.WEAKNESS_SECONDS) * 20 * d.reward);
                    sleeper.addEffect(new MobEffectInstance(ModEffects.VULNERABLE.get(), ticks, d.boss ? 1 : 0, false, true), p);
                }
                case DreamJournal.LOYALTY -> {
                    if (!loyal(p, d, sleeper)) took = memory(p, d, sleeper);
                }
                default -> took = memory(p, d, sleeper);
            }
        } else {
            took = memory(p, d, null);
        }
        if (!stack.isEmpty()) setJournal(p, stack, journal(stack).won(d.kind, d.boss));
        Juice.banner(p, Component.translatable("message.relicforge.dreamwalker.won"),
                Component.translatable("panel.relicforge.dreamwalker.take." + took), 0xA898E0, "banner");
    }

    /** A memory: the sleeper's loot as if it had died, a roll or more of it, and some experience; the name of what was taken. */
    private static String memory(ServerPlayer p, Dream d, @Nullable LivingEntity sleeper) {
        int rolls = d.boss ? 1 : DreamSpec.memoryRolls(d.reward);
        ExperienceOrb.award(p.serverLevel(), p.position(), (d.boss ? 40 : 6) * rolls);
        if (sleeper == null || sleeper instanceof Player || com.jams.relicforge.effect.ItemWorks.bound(sleeper)) return DreamJournal.MEMORY;
        ServerLevel level = (ServerLevel) sleeper.level();
        LootTable table = level.getServer().getLootData().getLootTable(sleeper.getLootTable());
        for (int i = 0; i < rolls; i++) {
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, sleeper)
                    .withParameter(LootContextParams.ORIGIN, sleeper.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(p))
                    .withOptionalParameter(LootContextParams.KILLER_ENTITY, p)
                    .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, p)
                    .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, p)
                    .withLuck(p.getLuck())
                    .create(LootContextParamSets.ENTITY);
            for (ItemStack s : table.getRandomItems(params)) {
                if (s.isEmpty()) continue;
                if (!p.getInventory().add(s)) {
                    ItemEntity drop = new ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), s);
                    drop.setDefaultPickUpDelay();
                    p.level().addFreshEntity(drop);
                }
            }
        }
        return DreamJournal.MEMORY;
    }

    /** Loyalty: a tameable creature is tamed, a villager thinks the world of you, anything else serves a while. */
    private static boolean loyal(ServerPlayer p, Dream d, LivingEntity sleeper) {
        if (d.boss) return false;
        if (sleeper instanceof TamableAnimal pet && !pet.isTame()) {
            pet.tame(p);
            pet.setOrderedToSit(false);
            return true;
        }
        if (sleeper instanceof AbstractHorse horse && !horse.isTamed()) {
            horse.tameWithName(p);
            return true;
        }
        if (sleeper instanceof Villager v) {
            v.getGossips().add(p.getUUID(), GossipType.MAJOR_POSITIVE, 20);
            return true;
        }
        if (sleeper instanceof Mob mob && !(mob instanceof TamableAnimal)) {
            com.jams.relicforge.rite.DominionService.bind(p, d.genome, mob, (int) Math.round(DreamSpec.LOYALTY_SECONDS * 20 * d.reward));
            return true;
        }
        return false;
    }

    // --- events ---------------------------------------------------------------------------------------------

    /** A fall in a dream only wakes you. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Dream d = dreamOf(p.getUUID());
        if (d == null) return;
        event.setCanceled(true);
        p.setHealth(Math.max(2, p.getMaxHealth() * 0.25f));
        p.removeAllEffects();
        wake(p.server, d, p.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getTags().contains(FEAR)) event.getDrops().clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExperience(LivingExperienceDropEvent event) {
        if (event.getEntity().getTags().contains(FEAR)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (!SLEEPERS.isEmpty() && server.getTickCount() % 5 == 0) tickSleepers(server);
        if (!DREAMS.isEmpty() && server.getTickCount() % 5 == 0) tickDreams(server);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Dream d = dreamOf(event.getEntity().getUUID());
        // Gone mid-dream: out of it. On their next login the pocket's keeper sends them home to where they lay.
        if (d != null) {
            d.walkers.remove(event.getEntity().getUUID());
            if (d.walkers.isEmpty()) end(event.getEntity().getServer(), d, false, null);
        }
    }

    /** rf295's lesson: a crash keeps forced chunks; no dream outlives a restart, so the strip's are let go on start. */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        ServerLevel arena = event.getServer().getLevel(ModDimensions.POCKET);
        if (arena == null) return;
        int minX = (ARENA_X - SPACING) >> 4, maxX = (ARENA_X + SLOTS * SPACING + SPACING) >> 4;
        int minZ = (ARENA_Z - SPACING) >> 4, maxZ = (ARENA_Z + SPACING) >> 4;
        for (long packed : arena.getForcedChunks().toLongArray()) {
            int cx = ChunkPos.getX(packed), cz = ChunkPos.getZ(packed);
            if (cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ) arena.setChunkForced(cx, cz, false);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Dream d : new ArrayList<>(DREAMS)) end(event.getServer(), d, false, null);
        DREAMS.clear();
        for (UUID id : SLEEPERS.keySet()) {
            for (ServerLevel l : event.getServer().getAllLevels()) if (l.getEntity(id) instanceof LivingEntity e) e.removeEffect(ModEffects.STUNNED.get());
        }
        SLEEPERS.clear();
        DROWSY.clear();
    }
}
