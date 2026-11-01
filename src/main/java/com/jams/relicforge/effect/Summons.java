package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.RelicLook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The {@code summon} primitive (rf204): creatures of any type called up by a power. A living summon is
 * its caster's for a while: it follows them, goes for whatever they fight (and never for them or their
 * allies), drops nothing, and fades when its time is up or its caster leaves. Each caster keeps at most
 * {@link Primitives#MAX_SUMMONS}; a new one sends the oldest away. Who owns which summon is kept in memory,
 * but each summon also carries a {@value #TAG} tag (owner, until), so one met after a restart (or a chunk
 * reloading it once its caster is gone or its time is up) is known and fades on sight.
 * Anything that isn't a creature (lightning, a fireball) simply arrives, and is gone after a restart or a
 * chunk reload; things that would leave real items behind (boats, minecarts, armour stands, falling
 * blocks) are never summoned.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Summons {
    private Summons() {}

    /** Marks a summon on the entity itself, so one met after a restart is known and sent away. */
    public static final String TAG = "RelicforgeSummon";
    /** Marks lightning a relic called down (rf254): it strikes no player the caster may not harm, and none of their allies. */
    static final String BOLT = "RelicforgeBolt";
    /** rf270: a bolt that spares its caster too ({@code "spare_caster": true}; sigil bolts struck at arm's length). */
    static final String SPARE = "RelicforgeBoltSpares";
    /** Marks a summoned thing that isn't a creature (it fades on its own clock, kept in memory only). */
    static final String THING = "RelicforgeSummonedThing";
    static final int MAX_COUNT = 6, MAX_SECONDS = 300;
    /** How far summons spread out round the point, and how far they stray before closing back in. */
    static final double SPREAD = 1.6, LEASH = 14, FAR = 28;
    /** Monsters this close that are after the caster turn on a taunting summon. */
    static final double TAUNT_RANGE = 16;

    private record Summon(UUID owner, long until, RelicLook look) {}

    private static final Map<UUID, Summon> SUMMONS = new HashMap<>();
    private static final Map<UUID, Deque<UUID>> BY_OWNER = new HashMap<>();
    private static final Set<String> WARNED = new HashSet<>();

    /** Whether {@code e} is one of {@code owner}'s summons. */
    public static boolean serves(Entity e, LivingEntity owner) {
        Summon s = SUMMONS.get(e.getUUID());
        return s != null && s.owner.equals(owner.getUUID());
    }

    /** rf298: whether {@code e} was called up by a power (known after a restart too, by the tag it carries). */
    public static boolean summoned(Entity e) {
        return SUMMONS.containsKey(e.getUUID()) || e.getPersistentData().contains(TAG);
    }

    /** Whose summon {@code e} is, or null. */
    @Nullable
    public static UUID ownerOf(Entity e) {
        Summon s = SUMMONS.get(e.getUUID());
        return s == null ? null : s.owner;
    }

    /** Calls up what {@code e} names; the creatures that arrived (strange side: Head Count dazes its twin). */
    public static java.util.List<LivingEntity> summon(CastContext ctx, EffectSpec e, Vec3 point, int ticks) {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        ServerLevel level = ctx.level();
        String id = e.str("entity", "");
        ResourceLocation rl = ResourceLocation.tryParse(id);
        EntityType<?> type = rl == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(rl);
        if (type == null || !ForgeRegistries.ENTITY_TYPES.containsKey(rl)) {
            if (WARNED.add(id)) RelicForge.LOGGER.warn("Unknown entity {} in a relic's summon", id);
            return out;
        }
        // Never a player, a boss, anything the world wouldn't let a spawn egg make, or a thing that breaks into items.
        if (type == EntityType.PLAYER || type.is(Tags.EntityTypes.BOSSES) || !type.canSummon()) {
            if (WARNED.add(id)) RelicForge.LOGGER.warn("Relics can't summon {}", id);
            return out;
        }
        LivingEntity caster = ctx.caster();
        Vec3 centre = e.target().equals("self") ? caster.position() : point;
        int count = Math.max(1, Math.min(MAX_COUNT, e.integer("count", 1)));
        int life = Math.max(20, Math.min(MAX_SECONDS * 20, ticks));
        boolean taunt = Boolean.TRUE.equals(e.params().get("taunt")) || e.num("taunt", 0) > 0;
        for (int i = 0; i < count; i++) {
            double a = (count == 1 ? 0 : 2 * Math.PI * i / count) + caster.getRandom().nextDouble() * 0.4;
            Vec3 at = count == 1 && !e.target().equals("self") ? centre
                    : centre.add(Math.cos(a) * SPREAD, 0, Math.sin(a) * SPREAD);
            Entity made = type.create(level);
            if (made == null) return out;
            if (dropsItself(made)) {
                if (WARNED.add(id)) RelicForge.LOGGER.warn("Relics can't summon {} (it would leave real items behind)", id);
                return out;
            }
            Vec3 stand = standing(level, made, at);
            made.moveTo(stand.x, stand.y, stand.z, caster.getYRot() + (float) Math.toDegrees(a), 0);
            if (made instanceof LightningBolt bolt) {
                if (ctx.player() != null) bolt.setCause(ctx.player());
                bolt.getPersistentData().putBoolean(BOLT, true); // rf254: it spares whoever the caster may not harm
                if (Boolean.TRUE.equals(e.params().get("spare_caster"))) bolt.getPersistentData().putBoolean(SPARE, true);
            } else if (made instanceof Mob mob) {
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(stand)), MobSpawnType.MOB_SUMMONED, null, null);
            }
            if (!level.addFreshEntity(made)) continue;
            if (made instanceof LivingEntity living) {
                bind(ctx, living, life, taunt);
                out.add(living);
            }
            else if (!(made instanceof LightningBolt)) {
                made.getPersistentData().putBoolean(THING, true); // never comes back from a save
                RelicScheduler.later(life, () -> {
                    if (!made.isRemoved()) made.discard();
                });
            }
            Visuals.summon(level, ctx.genome(), stand.add(0, made.getBbHeight() / 2, 0), true);
        }
        RelicSounds.play(level, centre.x, centre.y, centre.z, SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 0.7f, 1.2f);
        return out;
    }

    /**
     * Whether {@code e} is a thing that leaves real items behind when broken or landing (boats, minecarts,
     * armour stands, falling blocks, frames, items and experience themselves): a summon of one would be a dupe.
     */
    private static boolean dropsItself(Entity e) {
        return e instanceof net.minecraft.world.entity.vehicle.Boat || e instanceof net.minecraft.world.entity.vehicle.AbstractMinecart
                || e instanceof net.minecraft.world.entity.decoration.ArmorStand || e instanceof net.minecraft.world.entity.decoration.HangingEntity
                || e instanceof net.minecraft.world.entity.item.FallingBlockEntity || e instanceof net.minecraft.world.entity.item.ItemEntity
                || e instanceof net.minecraft.world.entity.ExperienceOrb;
    }

    /** Where a creature can stand near {@code at}: the ground under it, or {@code at} itself if it flies or swims there. */
    private static Vec3 standing(ServerLevel level, Entity e, Vec3 at) {
        BlockPos ground = TerrainSpikes.groundAt(level, BlockPos.containing(at));
        Vec3 spot = ground == null ? at : new Vec3(at.x, ground.getY(), at.z);
        AABB box = e.getType().getDimensions().makeBoundingBox(spot);
        return level.noCollision(box) ? spot : at;
    }

    private static void bind(CastContext ctx, LivingEntity summon, int life, boolean taunt) {
        LivingEntity owner = ctx.caster();
        life = com.jams.relicforge.leaf.margin.MarginKeys.summonLife(owner, life); // the Margin's Volatile Kin
        life = com.jams.relicforge.leaf.ascend.AscendWarden.summonLife(owner, life); // the Warden's Swarm Call
        long until = ctx.level().getGameTime() + life;
        SUMMONS.put(summon.getUUID(), new Summon(owner.getUUID(), until, RelicLook.of(ctx.genome())));
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Owner", owner.getUUID());
        tag.putLong("Until", until);
        summon.getPersistentData().put(TAG, tag);
        Deque<UUID> mine = BY_OWNER.computeIfAbsent(owner.getUUID(), k -> new ArrayDeque<>());
        mine.addLast(summon.getUUID());
        while (mine.size() > Primitives.MAX_SUMMONS + com.jams.relicforge.leaf.margin.MarginKeys.moreHands(owner)
                + com.jams.relicforge.leaf.ascend.AscendWarden.moreSummons(owner)) {
            UUID oldest = mine.pollFirst();
            if (ctx.level().getEntity(oldest) instanceof LivingEntity old) fade(old);
            SUMMONS.remove(oldest);
        }
        if (summon instanceof Mob mob) {
            mob.setPersistenceRequired(); // it leaves on its own clock, not the despawner's
            mob.setCanPickUpLoot(false); // whatever it picked up would vanish with it
            obey(mob, owner);
            if (taunt) {
                for (Mob foe : ctx.level().getEntitiesOfClass(Mob.class, summon.getBoundingBox().inflate(TAUNT_RANGE),
                        m -> m.getTarget() == owner && m != summon)) {
                    foe.setTarget(mob);
                }
            }
        }
    }

    /** Swaps a mob's own idea of who to fight for its owner's, and has it keep close. */
    private static void obey(Mob mob, LivingEntity owner) {
        mob.targetSelector.removeAllGoals(g -> true);
        mob.targetSelector.addGoal(1, new OwnersFoe(mob, owner.getUUID()));
        mob.goalSelector.addGoal(7, new KeepClose(mob, owner.getUUID()));
        if (mob.getTarget() != null && (mob.getTarget() == owner || Allies.of(owner, mob.getTarget()))) mob.setTarget(null);
    }

    /**
     * rf254: a relic's lightning (thunderhead, lightning rod, the tempest, a day of reckoning) never strikes a player the
     * caster may not harm (PvP off, the same team) or one of the caster's allies; the caster themselves it may.
     */
    @SubscribeEvent
    public static void struck(net.minecraftforge.event.entity.EntityStruckByLightningEvent event) {
        LightningBolt bolt = event.getLightning();
        if (!bolt.getPersistentData().getBoolean(BOLT) || !(event.getEntity() instanceof LivingEntity victim)) return;
        net.minecraft.server.level.ServerPlayer by = bolt.getCause();
        if (by == null) return;
        if (victim == by) {
            if (bolt.getPersistentData().getBoolean(SPARE)) event.setCanceled(true);
            return;
        }
        if (!Allies.foe(by, victim) || serves(victim, by)) event.setCanceled(true);
    }

    /** Fades a summon out (rf256): it comes apart into soul-light in the relic's colours, no body left behind. */
    static void fade(LivingEntity e) {
        if (e.isRemoved()) return;
        if (e.level() instanceof ServerLevel level) {
            Summon s = SUMMONS.get(e.getUUID());
            RelicLook look = s != null ? s.look : new RelicLook(0, 0, "", List.of());
            Visuals.cue(level, look, PowerCue.SUMMON_FADE, e.position(), e.position(), e.getBbHeight(), 0);
        }
        e.discard();
    }

    @Nullable
    private static LivingEntity owner(ServerLevel level, UUID id) {
        Entity e = level.getEntity(id);
        if (e instanceof LivingEntity l && l.isAlive()) return l;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
        return p != null && p.isAlive() && p.level() == level ? p : null;
    }

    // --- goals ------------------------------------------------------------------------------------

    /** Fights whatever the owner fights or whatever fights the owner; never the owner or their allies. */
    static final class OwnersFoe extends TargetGoal {
        private final UUID owner;
        private LivingEntity foe;

        OwnersFoe(Mob mob, UUID owner) {
            super(mob, false);
            this.owner = owner;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (!(mob.level() instanceof ServerLevel level)) return false;
            LivingEntity o = owner(level, owner);
            if (o == null) return false;
            foe = pick(o);
            return foe != null && foe != mob.getTarget();
        }

        private LivingEntity pick(LivingEntity o) {
            for (LivingEntity c : new LivingEntity[]{o.getLastHurtByMob(), o.getLastHurtMob(), o instanceof Mob m ? m.getTarget() : null}) {
                if (c != null && c != mob && c.isAlive() && !Allies.of(o, c) && Allies.pvp(o, c) && !serves(c, o) && c.distanceToSqr(mob) < FAR * FAR) return c;
            }
            // Otherwise, monsters close by that are after the owner (or after this summon).
            List<Mob> near = mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(10),
                    m -> m.isAlive() && (m.getTarget() == o || m.getTarget() == mob) && !Allies.of(o, m) && !serves(m, o));
            if (!near.isEmpty()) return near.get(0);
            if (o instanceof Enemy) return null;
            List<Mob> monsters = mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(8),
                    m -> m instanceof Enemy && m.isAlive() && !Allies.of(o, m) && !serves(m, o));
            return monsters.isEmpty() ? null : monsters.get(0);
        }

        @Override
        public void start() {
            mob.setTarget(foe);
            super.start();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive() || !(mob.level() instanceof ServerLevel level)) return false;
            LivingEntity o = owner(level, owner);
            return o != null && t != o && !Allies.of(o, t) && t.distanceToSqr(mob) < FAR * FAR;
        }
    }

    /** Stays near the owner when it isn't fighting; one that falls far behind is pulled back to their side. */
    static final class KeepClose extends Goal {
        private final Mob mob;
        private final UUID owner;
        private LivingEntity o;
        private int repath;

        KeepClose(Mob mob, UUID owner) {
            this.mob = mob;
            this.owner = owner;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || !(mob.level() instanceof ServerLevel level)) return false;
            o = owner(level, owner);
            return o != null && mob.distanceToSqr(o) > LEASH * LEASH / 4;
        }

        @Override
        public boolean canContinueToUse() {
            return mob.getTarget() == null && o != null && o.isAlive() && mob.distanceToSqr(o) > 9;
        }

        @Override
        public void tick() {
            mob.getLookControl().setLookAt(o, 10, mob.getMaxHeadXRot());
            if (mob.distanceToSqr(o) > FAR * FAR / 2) {
                Vec3 to = o.position().add(o.getLookAngle().multiply(-1.5, 0, -1.5));
                mob.teleportTo(to.x, o.getY(), to.z);
                mob.getNavigation().stop();
                return;
            }
            if (--repath <= 0) {
                repath = 10;
                mob.getNavigation().moveTo(o, 1.2);
            }
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    // --- events -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SUMMONS.isEmpty()) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % 10 != 0) return;
        List<UUID> gone = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            for (Map.Entry<UUID, Summon> s : SUMMONS.entrySet()) {
                if (!(level.getEntity(s.getKey()) instanceof LivingEntity e)) continue;
                LivingEntity owner = owner(level, s.getValue().owner);
                if (now >= s.getValue().until || owner == null) {
                    fade(e);
                    gone.add(s.getKey());
                } else {
                    // rf256: its binding shows (soul-fire at its feet, a thread to its owner) and it flickers as its time runs out.
                    Visuals.cue(level, s.getValue().look, PowerCue.SUMMON_BOUND, e.position(), owner.getBoundingBox().getCenter(),
                            e.getBbHeight(), (int) Math.min(100, s.getValue().until - now));
                }
            }
        }
        gone.forEach(Summons::forgetSummon);
    }

    /** A summon coming back into the world: still owned, it gets its orders back; otherwise it fades. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.loadedFromDisk() && event.getEntity().getPersistentData().getBoolean(THING)) {
            event.setCanceled(true); // its clock lived in memory only
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity e)) return;
        if (!e.getPersistentData().contains(TAG)) return;
        Summon s = SUMMONS.get(e.getUUID());
        if (s == null || !(event.getLevel() instanceof ServerLevel level) || level.getGameTime() >= s.until) {
            // Its caster's hold on it didn't survive a restart: it never really arrives.
            event.setCanceled(true);
            forgetSummon(e.getUUID());
            return;
        }
        LivingEntity o = owner(level, s.owner);
        if (e instanceof Mob mob && o != null) RelicScheduler.later(1, () -> obey(mob, o));
    }

    /** Summons never turn on their caster or the caster's allies. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        Summon s = SUMMONS.get(attacker.getUUID());
        if (s == null || !(attacker.level() instanceof ServerLevel level)) return;
        LivingEntity o = owner(level, s.owner);
        LivingEntity victim = event.getEntity();
        if (o != null && (victim == o || Allies.of(o, victim) || serves(victim, o))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getPersistentData().contains(TAG)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExperience(LivingExperienceDropEvent event) {
        if (event.getEntity().getPersistentData().contains(TAG)) event.setDroppedExperience(0);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        forgetSummon(e.getUUID());
        Deque<UUID> mine = BY_OWNER.remove(e.getUUID());
        if (mine == null || e.getServer() == null) return;
        // Forgotten as well as sent away, so ones in unloaded chunks fade when they load instead of coming back uncounted.
        for (ServerLevel level : e.getServer().getAllLevels()) dismiss(level, mine);
        mine.forEach(SUMMONS::remove);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Deque<UUID> mine = BY_OWNER.remove(event.getEntity().getUUID());
        if (mine == null || event.getEntity().getServer() == null) return;
        for (ServerLevel level : event.getEntity().getServer().getAllLevels()) dismiss(level, mine);
        mine.forEach(SUMMONS::remove);
    }

    private static void dismiss(ServerLevel level, Deque<UUID> mine) {
        for (UUID id : mine) if (level.getEntity(id) instanceof LivingEntity s) fade(s);
    }

    private static void forgetSummon(UUID id) {
        Summon s = SUMMONS.remove(id);
        if (s == null) return;
        Deque<UUID> mine = BY_OWNER.get(s.owner);
        if (mine != null) {
            mine.remove(id);
            if (mine.isEmpty()) BY_OWNER.remove(s.owner);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SUMMONS.clear();
        BY_OWNER.clear();
    }
}
